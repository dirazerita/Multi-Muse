// mm-gate: gerbang koneksi Multi-Muse.
//
// Dijalankan oleh aplikasi Multi-Muse (Windows dan Android). Membuka proxy
// HTTP di 127.0.0.1 yang dipakai semua tampilan akun, lalu meneruskannya
// lewat VLESS, VMess, SOCKS5, HTTP (inti Xray) atau tunnel SSH.
//
// Perintah:
//
//	mm-gate run     baris pertama stdin: {"port":..,"profile":{..}}; lalu
//	                perintah per baris ({"cmd":"check"}, {"cmd":"trust","fingerprint":..}).
//	                Keluar sendiri saat stdin ditutup (aplikasi berhenti).
//	mm-gate parse   stdin: satu tautan vless:// / vmess://; stdout: profil JSON.
//	mm-gate version
//
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id. Lisensi MIT.
package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

const Version = "1.0.0"

// Event dikirim ke aplikasi, satu JSON per baris di stdout.
type Event struct {
	Ev          string   `json:"ev"`
	State       string   `json:"state,omitempty"`
	Message     string   `json:"message,omitempty"`
	Port        int      `json:"port,omitempty"`
	IP          string   `json:"ip,omitempty"`
	Ms          int64    `json:"ms,omitempty"`
	OK          *bool    `json:"ok,omitempty"`
	Fingerprint string   `json:"fingerprint,omitempty"`
	Known       string   `json:"known,omitempty"`
	KeyType     string   `json:"keyType,omitempty"`
	Profile     *Profile `json:"profile,omitempty"`
}

var (
	evMu  sync.Mutex
	evOut io.Writer = os.Stdout
)

func emit(e Event) {
	b, _ := json.Marshal(e)
	evMu.Lock()
	defer evMu.Unlock()
	_, _ = evOut.Write(append(b, '\n'))
}

func boolp(b bool) *bool { return &b }

type runInput struct {
	Port     int      `json:"port"`
	Profile  *Profile `json:"profile"`
	DNS      []string `json:"dns"`
	CheckURL string   `json:"checkUrl"`
	// Hanya untuk uji otomatis: izinkan tujuan 127.0.0.1.
	TestAllowLoopback bool `json:"testAllowLoopback"`
}

func main() {
	if len(os.Args) < 2 {
		fmt.Fprintln(os.Stderr, "pakai: mm-gate run|parse|version")
		os.Exit(2)
	}
	switch os.Args[1] {
	case "run":
		os.Exit(cmdRun())
	case "parse":
		os.Exit(cmdParse())
	case "version":
		fmt.Println("mm-gate " + Version)
	default:
		fmt.Fprintln(os.Stderr, "perintah tidak dikenal")
		os.Exit(2)
	}
}

func cmdParse() int {
	b, err := io.ReadAll(io.LimitReader(os.Stdin, 64*1024))
	if err != nil {
		emit(Event{Ev: "parse", OK: boolp(false), Message: "Gagal membaca tautan."})
		return 1
	}
	p, err := ParseLink(string(b))
	if err != nil {
		emit(Event{Ev: "parse", OK: boolp(false), Message: err.Error()})
		return 0
	}
	emit(Event{Ev: "parse", OK: boolp(true), Profile: p})
	return 0
}

// useDNS memakai server DNS yang diberikan aplikasi (Android tidak punya
// /etc/resolv.conf, jadi resolver Go perlu ditunjukkan servernya).
func useDNS(servers []string) {
	var list []string
	for _, s := range servers {
		s = strings.TrimSpace(s)
		if ip := net.ParseIP(strings.Trim(s, "[]")); ip != nil {
			list = append(list, net.JoinHostPort(ip.String(), "53"))
		}
	}
	if len(list) == 0 {
		return
	}
	var i int
	var mu sync.Mutex
	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			mu.Lock()
			addr := list[i%len(list)]
			i++
			mu.Unlock()
			d := net.Dialer{Timeout: 5 * time.Second}
			return d.DialContext(ctx, network, addr)
		},
	}
}

func cmdRun() int {
	// Log Xray (bila ada) ke stderr; stdout khusus untuk event.
	evOut = os.Stdout
	os.Stdout = os.Stderr

	in := bufio.NewReaderSize(os.Stdin, 64*1024)
	line, err := in.ReadBytes('\n')
	if err != nil && len(line) == 0 {
		emit(Event{Ev: "fatal", Message: "Tidak ada konfigurasi."})
		return 1
	}
	var ri runInput
	if err := json.Unmarshal(line, &ri); err != nil || ri.Profile == nil {
		emit(Event{Ev: "fatal", Message: "Konfigurasi tidak sah."})
		return 1
	}
	p := ri.Profile
	if err := p.normalize(); err != nil {
		emit(Event{Ev: "fatal", Message: err.Error()})
		return 1
	}
	if ri.Port <= 0 || ri.Port > 65535 {
		emit(Event{Ev: "fatal", Message: "Port lokal tidak sah."})
		return 1
	}
	useDNS(ri.DNS)
	checkURL := ri.CheckURL
	if checkURL == "" {
		checkURL = defaultCheckURL
	}

	checker := &checker{port: ri.Port, url: checkURL}
	var closer func()
	var ssh *sshGate
	switch p.Kind {
	case "ssh":
		ln, err := net.Listen("tcp", net.JoinHostPort("127.0.0.1", strconv.Itoa(ri.Port)))
		if err != nil {
			emit(Event{Ev: "fatal", Message: "Port lokal " + strconv.Itoa(ri.Port) + " sedang dipakai."})
			return 1
		}
		ssh = newSSHGate(p, func(e Event) {
			emit(e)
			if e.Ev == "status" && e.State == "online" {
				go func() { emit(checker.run()) }()
			}
		})
		lp := newLocalProxy(ssh.Dial)
		lp.allowLoopback = ri.TestAllowLoopback
		go func() { _ = lp.Serve(ln) }()
		go ssh.run()
		closer = func() { lp.Close(); ssh.Close() }
	default:
		g, err := startXray(p, ri.Port, ri.TestAllowLoopback)
		if err != nil {
			emit(Event{Ev: "fatal", Message: explainXray(err)})
			return 1
		}
		closer = g.Close
	}
	emit(Event{Ev: "ready", Port: ri.Port})

	stop := make(chan struct{})
	// Pemeriksaan berkala: status online/offline untuk ditampilkan.
	go func() {
		if ssh != nil {
			// SSH melaporkan statusnya sendiri; periksa IP keluar sekali saat tersambung.
			return
		}
		emit(Event{Ev: "status", State: "connecting"})
		delay := 0 * time.Second
		for {
			select {
			case <-stop:
				return
			case <-time.After(delay):
			}
			ev := checker.run()
			if *ev.OK {
				emit(Event{Ev: "status", State: "online", IP: ev.IP, Ms: ev.Ms})
				delay = 120 * time.Second
			} else {
				emit(Event{Ev: "status", State: "offline", Message: ev.Message})
				delay = 20 * time.Second
			}
		}
	}()

	// Perintah dari aplikasi; stdin tertutup = aplikasi berhenti.
	for {
		line, err := in.ReadBytes('\n')
		if len(strings.TrimSpace(string(line))) > 0 {
			var c struct {
				Cmd         string `json:"cmd"`
				Fingerprint string `json:"fingerprint"`
			}
			if json.Unmarshal(line, &c) == nil {
				switch c.Cmd {
				case "check":
					go func() { emit(checker.run()) }()
				case "trust":
					if ssh != nil && strings.HasPrefix(c.Fingerprint, "SHA256:") {
						ssh.TrustKey(c.Fingerprint)
					}
				case "reconnect":
					if ssh != nil {
						ssh.Kick()
					}
				}
			}
		}
		if err != nil {
			break
		}
	}
	close(stop)
	closer()
	return 0
}

func explainXray(err error) string {
	s := err.Error()
	switch {
	case strings.Contains(s, "address already in use"), strings.Contains(s, "Only one usage"):
		return "Port lokal sedang dipakai program lain."
	case strings.Contains(s, "allowInsecure"):
		return "Tautan memakai allowInsecure yang sudah dihapus Xray."
	}
	if len(s) > 300 {
		s = s[:300]
	}
	return "Inti Xray gagal dijalankan: " + s
}

const defaultCheckURL = "https://api.ipify.org?format=json"

type checker struct {
	port int
	url  string
	mu   sync.Mutex
}

// run mengambil IP keluar lewat proxy lokal sendiri.
func (c *checker) run() Event {
	c.mu.Lock()
	defer c.mu.Unlock()
	proxyURL, _ := url.Parse("http://127.0.0.1:" + strconv.Itoa(c.port))
	cl := &http.Client{
		Timeout:   20 * time.Second,
		Transport: &http.Transport{Proxy: http.ProxyURL(proxyURL), DisableKeepAlives: true},
	}
	start := time.Now()
	resp, err := cl.Get(c.url)
	if err != nil {
		return Event{Ev: "check", OK: boolp(false), Message: explainCheck(err)}
	}
	defer resp.Body.Close()
	body, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
	ms := time.Since(start).Milliseconds()
	if resp.StatusCode != 200 {
		return Event{Ev: "check", OK: boolp(false), Message: "Server pemeriksa menjawab HTTP " + strconv.Itoa(resp.StatusCode) + "."}
	}
	ip := strings.TrimSpace(string(body))
	var j struct {
		IP string `json:"ip"`
	}
	if json.Unmarshal(body, &j) == nil && j.IP != "" {
		ip = j.IP
	}
	if net.ParseIP(ip) == nil {
		ip = ""
	}
	return Event{Ev: "check", OK: boolp(true), IP: ip, Ms: ms}
}

func explainCheck(err error) string {
	s := err.Error()
	var ne net.Error
	switch {
	case errors.As(err, &ne) && ne.Timeout():
		return "Tidak ada jawaban lewat koneksi ini (waktu habis). Periksa server dan tautannya."
	case strings.Contains(s, "connection refused"):
		return "Gerbang lokal belum siap."
	case strings.Contains(s, "certificate"):
		return "Sertifikat TLS server tidak sah."
	case strings.Contains(s, "EOF"), strings.Contains(s, "reset"):
		return "Server tidak bisa dihubungi atau menolak sambungan. Periksa apakah server menyala, lalu periksa UUID, path dan pengaturan TLS."
	case strings.Contains(s, "Bad Gateway"), strings.Contains(s, "502"):
		return "Server tujuan tidak terjangkau lewat koneksi ini."
	}
	if len(s) > 200 {
		s = s[:200]
	}
	return "Pemeriksaan gagal: " + s
}
