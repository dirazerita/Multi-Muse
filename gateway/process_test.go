package main

import (
	"bufio"
	"crypto/tls"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"testing"
	"time"
)

// Uji program mm-gate sebagai proses, persis seperti aplikasi memakainya.
func TestProcess(t *testing.T) {
	bin := filepath.Join(t.TempDir(), "mm-gate")
	if runtime.GOOS == "windows" {
		bin += ".exe"
	}
	if out, err := exec.Command("go", "build", "-o", bin, ".").CombinedOutput(); err != nil {
		t.Fatalf("build: %v %s", err, out)
	}
	probe := startProbe(t)
	s := startXrayServer(t, probe)
	httpsProbe := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { io.WriteString(w, "aman") }))
	defer httpsProbe.Close()

	// parse
	cmd := exec.Command(bin, "parse")
	cmd.Stdin = stringsReader(fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=none#Uji", testUUID, s.ports["vless-tcp"]))
	out, err := cmd.Output()
	if err != nil {
		t.Fatal(err)
	}
	var pe Event
	if err := json.Unmarshal(out, &pe); err != nil || pe.OK == nil || !*pe.OK || pe.Profile == nil || pe.Profile.Name != "Uji" {
		t.Fatalf("parse: %s", out)
	}

	sshPort, _ := startSSHServer(t, nil)
	for _, prof := range []*Profile{pe.Profile, {Kind: "http", Host: "127.0.0.1", Port: s.ports["http"], User: "u2", Password: "p2"},
		{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", Password: "rahasia"}} {
		port := freePort(t)
		cmd = exec.Command(bin, "run")
		stdin, _ := cmd.StdinPipe()
		stdout, _ := cmd.StdoutPipe()
		if err := cmd.Start(); err != nil {
			t.Fatal(err)
		}
		in, _ := json.Marshal(runInput{Port: port, Profile: prof, CheckURL: probeURL(probe), TestAllowLoopback: true})
		stdin.Write(append(in, '\n'))
		events := make(chan Event, 32)
		go func() {
			sc := bufio.NewScanner(stdout)
			for sc.Scan() {
				var e Event
				if json.Unmarshal(sc.Bytes(), &e) == nil {
					events <- e
				}
			}
			close(events)
		}()
		waitEv := func(pred func(Event) bool) Event {
			deadline := time.After(15 * time.Second)
			for {
				select {
				case e, ok := <-events:
					if !ok {
						t.Fatal("proses berhenti")
					}
					if pred(e) {
						return e
					}
				case <-deadline:
					t.Fatal("tidak ada event yang ditunggu")
				}
			}
		}
		waitEv(func(e Event) bool { return e.Ev == "ready" && e.Port == port })
		if prof.Kind == "ssh" {
			hk := waitEv(func(e Event) bool { return e.Ev == "hostkey" })
			if hk.State != "new" || hk.Fingerprint == "" {
				t.Fatalf("hostkey: %+v", hk)
			}
			waitEv(func(e Event) bool { return e.Ev == "status" && e.State == "online" })
			if ip := waitEv(func(e Event) bool { return e.Ev == "check" }); ip.IP != probeIP {
				t.Fatalf("ssh check: %+v", ip)
			}
		} else {
			on := waitEv(func(e Event) bool { return e.Ev == "status" && e.State == "online" })
			if on.IP != probeIP {
				t.Fatalf("status online tanpa IP: %+v", on)
			}
		}
		stdin.Write([]byte(`{"cmd":"check"}` + "\n"))
		ck := waitEv(func(e Event) bool { return e.Ev == "check" })
		if !*ck.OK || ck.IP != probeIP {
			t.Fatalf("check: %+v", ck)
		}
		// HTTPS lewat CONNECT, seperti halaman Muse.
		pu, _ := url.Parse("http://127.0.0.1:" + strconv.Itoa(port))
		cl := &http.Client{Timeout: 10 * time.Second, Transport: &http.Transport{Proxy: http.ProxyURL(pu), TLSClientConfig: &tls.Config{InsecureSkipVerify: true}}}
		resp, err := cl.Get(httpsProbe.URL)
		if err != nil {
			t.Fatalf("https lewat proxy: %v", err)
		}
		b, _ := io.ReadAll(resp.Body)
		resp.Body.Close()
		if string(b) != "aman" {
			t.Fatalf("https: %q", b)
		}
		// Aplikasi berhenti -> stdin tertutup -> gerbang ikut berhenti.
		stdin.Close()
		done := make(chan error, 1)
		go func() { done <- cmd.Wait() }()
		select {
		case <-done:
		case <-time.After(5 * time.Second):
			cmd.Process.Kill()
			t.Fatal("gerbang tidak berhenti saat stdin ditutup")
		}
	}
}

type sr struct {
	s string
	i int
}

func (r *sr) Read(p []byte) (int, error) {
	if r.i >= len(r.s) {
		return 0, io.EOF
	}
	n := copy(p, r.s[r.i:])
	r.i += n
	return n, nil
}
func stringsReader(s string) io.Reader { return &sr{s: s} }
