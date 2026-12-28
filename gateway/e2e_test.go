package main

// Uji ujung ke ujung dengan server sungguhan yang dijalankan di dalam tes:
// server Xray (VLESS/VMess/SOCKS5/HTTP, berbagai transport, TLS dan
// REALITY) dan server SSH kecil. Situs tujuan "probe.test" hanya dikenal
// oleh server-server itu, jadi jawaban yang benar membuktikan lalu lintas
// memang lewat koneksi yang dipilih.

import (
	"crypto/ecdh"
	"crypto/ecdsa"
	"crypto/ed25519"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"io"
	"math/big"
	"net"
	"net/http"
	"os"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/xtls/xray-core/core"
	"golang.org/x/crypto/ssh"
)

const testUUID = "6c9a1f2e-4b3d-4e5f-8a7b-1c2d3e4f5a6b"
const probeIP = "203.0.113.9"

func freePort(t *testing.T) int {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer ln.Close()
	return ln.Addr().(*net.TCPAddr).Port
}

// Situs tujuan: menjawab {"ip": probeIP}.
func startProbe(t *testing.T) int {
	port := freePort(t)
	ln, err := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(port))
	if err != nil {
		t.Fatal(err)
	}
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"ip":%q}`, probeIP)
	})}
	go srv.Serve(ln)
	t.Cleanup(func() { srv.Close() })
	return port
}

func selfSigned(t *testing.T, name string) (certPEM, keyPEM string, sum string) {
	key, _ := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	tpl := &x509.Certificate{
		SerialNumber: big.NewInt(time.Now().UnixNano()),
		Subject:      pkix.Name{CommonName: name},
		DNSNames:     []string{name},
		NotBefore:    time.Now().Add(-time.Hour),
		NotAfter:     time.Now().Add(24 * time.Hour),
		KeyUsage:     x509.KeyUsageDigitalSignature,
		ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
	}
	der, err := x509.CreateCertificate(rand.Reader, tpl, tpl, &key.PublicKey, key)
	if err != nil {
		t.Fatal(err)
	}
	kb, _ := x509.MarshalECPrivateKey(key)
	s := sha256.Sum256(der)
	return string(pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: der})),
		string(pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: kb})),
		hex.EncodeToString(s[:])
}

func lines(s string) []string { return strings.Split(strings.TrimSpace(s), "\n") }

type serverSet struct {
	ports map[string]int
	pin   string
	pbk   string
	sid   string
}

func startXrayServer(t *testing.T, probePort int) serverSet {
	cert, key, pin := selfSigned(t, "test.local")
	tlsS := map[string]any{"certificates": []any{map[string]any{"certificate": lines(cert), "key": lines(key)}}, "alpn": []string{"h2", "http/1.1"}}

	// Situs "tiruan" untuk REALITY.
	dstPort := freePort(t)
	tc, err := tls.X509KeyPair([]byte(cert), []byte(key))
	if err != nil {
		t.Fatal(err)
	}
	dl, err := tls.Listen("tcp", "127.0.0.1:"+strconv.Itoa(dstPort), &tls.Config{Certificates: []tls.Certificate{tc}, MinVersion: tls.VersionTLS13})
	if err != nil {
		t.Fatal(err)
	}
	go http.Serve(dl, http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { io.WriteString(w, "ok") }))
	t.Cleanup(func() { dl.Close() })

	priv, _ := ecdh.X25519().GenerateKey(rand.Reader)
	pbk := base64.RawURLEncoding.EncodeToString(priv.PublicKey().Bytes())
	sid := "a1b2c3d4"

	ports := map[string]int{}
	var inbounds []any
	add := func(name, proto string, settings, stream map[string]any) {
		p := freePort(t)
		ports[name] = p
		in := map[string]any{"listen": "127.0.0.1", "port": p, "protocol": proto, "settings": settings}
		if stream != nil {
			in["streamSettings"] = stream
		}
		inbounds = append(inbounds, in)
	}
	vless := func(flow string) map[string]any {
		c := map[string]any{"id": testUUID}
		if flow != "" {
			c["flow"] = flow
		}
		return map[string]any{"clients": []any{c}, "decryption": "none"}
	}
	vmess := map[string]any{"clients": []any{map[string]any{"id": testUUID}}}
	add("vless-tcp", "vless", vless(""), map[string]any{"network": "tcp"})
	add("vless-ws-tls", "vless", vless(""), map[string]any{"network": "ws", "wsSettings": map[string]any{"path": "/ws"}, "security": "tls", "tlsSettings": tlsS})
	add("vless-grpc-tls", "vless", vless(""), map[string]any{"network": "grpc", "grpcSettings": map[string]any{"serviceName": "gsvc"}, "security": "tls", "tlsSettings": tlsS})
	add("vless-hu", "vless", vless(""), map[string]any{"network": "httpupgrade", "httpupgradeSettings": map[string]any{"path": "/hu"}})
	add("vless-xhttp-tls", "vless", vless(""), map[string]any{"network": "xhttp", "xhttpSettings": map[string]any{"path": "/xh"}, "security": "tls", "tlsSettings": tlsS})
	add("vless-reality", "vless", vless("xtls-rprx-vision"), map[string]any{"network": "tcp", "security": "reality", "realitySettings": map[string]any{
		"target": "127.0.0.1:" + strconv.Itoa(dstPort), "serverNames": []string{"test.local"},
		"privateKey": base64.RawURLEncoding.EncodeToString(priv.Bytes()), "shortIds": []string{sid},
	}})
	add("vmess-tcp", "vmess", vmess, map[string]any{"network": "tcp"})
	add("vmess-ws", "vmess", vmess, map[string]any{"network": "ws", "wsSettings": map[string]any{"path": "/vm"}})
	add("vmess-tcp-http", "vmess", vmess, map[string]any{"network": "tcp", "tcpSettings": map[string]any{"header": map[string]any{"type": "http", "request": map[string]any{"path": []string{"/"}}}}})
	add("socks", "socks", map[string]any{"auth": "password", "accounts": []any{map[string]any{"user": "u1", "pass": "p1"}}}, nil)
	add("http", "http", map[string]any{"accounts": []any{map[string]any{"user": "u2", "pass": "p2"}}}, nil)

	cfg := map[string]any{
		"log":       map[string]any{"loglevel": "warning"},
		"dns":       map[string]any{"hosts": map[string]any{"probe.test": "127.0.0.1"}},
		"inbounds":  inbounds,
		"outbounds": []any{map[string]any{"protocol": "freedom", "settings": map[string]any{"finalRules": []any{map[string]any{"action": "allow", "ip": []string{"127.0.0.0/8"}}}}}},
	}
	b, _ := json.Marshal(cfg)
	inst, err := core.StartInstance("json", b)
	if err != nil {
		t.Fatalf("server xray: %v", err)
	}
	t.Cleanup(func() { inst.Close() })
	return serverSet{ports: ports, pin: pin, pbk: pbk, sid: sid}
}

func checkThrough(t *testing.T, port, probePort int) Event {
	c := &checker{port: port, url: probeURL(probePort)}
	var ev Event
	for i := 0; i < 20; i++ {
		ev = c.run()
		if *ev.OK {
			return ev
		}
		time.Sleep(250 * time.Millisecond)
	}
	return ev
}

func TestXrayModes(t *testing.T) {
	if h := os.Getenv("PROBE_HOST"); h != "" {
		probeHost = h
	}
	probe := startProbe(t)
	s := startXrayServer(t, probe)
	pin := "&pcs=" + s.pin
	vmessJSON := func(port int, net_, typ, path, tls string) string {
		j, _ := json.Marshal(map[string]any{"v": "2", "ps": "uji", "add": "127.0.0.1", "port": strconv.Itoa(port), "id": testUUID, "aid": "0", "scy": "auto", "net": net_, "type": typ, "path": path, "tls": tls})
		return "vmess://" + base64.StdEncoding.EncodeToString(j)
	}
	cases := []struct {
		name string
		link string
		prof *Profile
	}{
		{"vless-tcp", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=none#tcp", testUUID, s.ports["vless-tcp"]), nil},
		{"vless-ws-tls", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=ws&path=%%2Fws&security=tls&sni=test.local&allowInsecure=1%s#ws", testUUID, s.ports["vless-ws-tls"], pin), nil},
		{"vless-grpc-tls", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=grpc&serviceName=gsvc&security=tls&sni=test.local%s#grpc", testUUID, s.ports["vless-grpc-tls"], pin), nil},
		{"vless-hu", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=httpupgrade&path=%%2Fhu&security=none#hu", testUUID, s.ports["vless-hu"]), nil},
		{"vless-xhttp-tls", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=xhttp&path=%%2Fxh&mode=auto&security=tls&sni=test.local%s#xhttp", testUUID, s.ports["vless-xhttp-tls"], pin), nil},
		{"vless-reality", fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=reality&sni=test.local&fp=chrome&pbk=%s&sid=%s&flow=xtls-rprx-vision#reality", testUUID, s.ports["vless-reality"], s.pbk, s.sid), nil},
		{"vmess-tcp", vmessJSON(s.ports["vmess-tcp"], "tcp", "none", "", ""), nil},
		{"vmess-ws", vmessJSON(s.ports["vmess-ws"], "ws", "", "/vm", ""), nil},
		{"vmess-tcp-http", vmessJSON(s.ports["vmess-tcp-http"], "tcp", "http", "/", ""), nil},
		{"vmess-std", fmt.Sprintf("vmess://%s@127.0.0.1:%d?type=tcp&encryption=auto#std", testUUID, s.ports["vmess-tcp"]), nil},
		{"socks", "", &Profile{Kind: "socks", Host: "127.0.0.1", Port: s.ports["socks"], User: "u1", Password: "p1"}},
		{"http", "", &Profile{Kind: "http", Host: "127.0.0.1", Port: s.ports["http"], User: "u2", Password: "p2"}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			p := tc.prof
			if p == nil {
				var err error
				p, err = ParseLink(tc.link)
				if err != nil {
					t.Fatalf("parse: %v", err)
				}
			} else if err := p.normalize(); err != nil {
				t.Fatal(err)
			}
			port := freePort(t)
			g, err := startXray(p, port, true)
			if err != nil {
				t.Fatalf("start: %v", err)
			}
			defer g.Close()
			ev := checkThrough(t, port, probe)
			if !*ev.OK || ev.IP != probeIP {
				t.Fatalf("gagal lewat %s: %+v", tc.name, ev)
			}
			t.Logf("%s ok dalam %d ms", tc.name, ev.Ms)
		})
	}

	// Kata sandi salah: tidak boleh lolos, dan tidak ada jalur langsung.
	t.Run("socks-wrong-password", func(t *testing.T) {
		p := &Profile{Kind: "socks", Host: "127.0.0.1", Port: s.ports["socks"], User: "u1", Password: "salah"}
		port := freePort(t)
		g, err := startXray(p, port, true)
		if err != nil {
			t.Fatal(err)
		}
		defer g.Close()
		c := &checker{port: port, url: "http://probe.test:" + strconv.Itoa(probe) + "/"}
		if ev := c.run(); *ev.OK {
			t.Fatalf("seharusnya gagal: %+v", ev)
		}
	})
	t.Run("vless-wrong-uuid", func(t *testing.T) {
		p, _ := ParseLink(fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=none", "11111111-2222-3333-4444-555555555555", s.ports["vless-tcp"]))
		port := freePort(t)
		g, err := startXray(p, port, true)
		if err != nil {
			t.Fatal(err)
		}
		defer g.Close()
		c := &checker{port: port, url: "http://probe.test:" + strconv.Itoa(probe) + "/"}
		if ev := c.run(); *ev.OK {
			t.Fatalf("seharusnya gagal: %+v", ev)
		}
	})
	t.Run("loopback-blocked", func(t *testing.T) {
		p, _ := ParseLink(fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=none", testUUID, s.ports["vless-tcp"]))
		port := freePort(t)
		g, err := startXray(p, port, false)
		if err != nil {
			t.Fatal(err)
		}
		defer g.Close()
		c := &checker{port: port, url: probeURL(probe)}
		if ev := c.run(); *ev.OK {
			t.Fatalf("alamat loopback seharusnya ditolak: %+v", ev)
		}
	})
	t.Run("server-down", func(t *testing.T) {
		p, _ := ParseLink(fmt.Sprintf("vless://%s@127.0.0.1:%d?type=tcp&security=none", testUUID, freePort(t)))
		port := freePort(t)
		g, err := startXray(p, port, true)
		if err != nil {
			t.Fatal(err)
		}
		defer g.Close()
		c := &checker{port: port, url: "http://127.0.0.1:" + strconv.Itoa(probe) + "/"}
		if ev := c.run(); *ev.OK {
			t.Fatalf("server mati tapi tetap tembus (bocor langsung?): %+v", ev)
		}
	})
}

// Server SSH kecil: kata sandi atau kunci, meneruskan direct-tcpip;
// "probe.test" hanya dikenal di sini.
func startSSHServer(t *testing.T, authorized ssh.PublicKey) (int, ssh.Signer) {
	_, hk, _ := ed25519.GenerateKey(rand.Reader)
	signer, _ := ssh.NewSignerFromKey(hk)
	cfg := &ssh.ServerConfig{
		PasswordCallback: func(c ssh.ConnMetadata, pw []byte) (*ssh.Permissions, error) {
			if c.User() == "muse" && string(pw) == "rahasia" {
				return nil, nil
			}
			return nil, fmt.Errorf("salah")
		},
		PublicKeyCallback: func(c ssh.ConnMetadata, k ssh.PublicKey) (*ssh.Permissions, error) {
			if authorized != nil && string(k.Marshal()) == string(authorized.Marshal()) {
				return nil, nil
			}
			return nil, fmt.Errorf("salah")
		},
	}
	cfg.AddHostKey(signer)
	port := freePort(t)
	ln, err := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(port))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { ln.Close() })
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				sc, chans, reqs, err := ssh.NewServerConn(c, cfg)
				if err != nil {
					c.Close()
					return
				}
				defer sc.Close()
				go ssh.DiscardRequests(reqs)
				for nc := range chans {
					if nc.ChannelType() != "direct-tcpip" {
						nc.Reject(ssh.UnknownChannelType, "no")
						continue
					}
					var d struct {
						Host  string
						Port  uint32
						OHost string
						OPort uint32
					}
					ssh.Unmarshal(nc.ExtraData(), &d)
					host := d.Host
					if host == "probe.test" {
						host = "127.0.0.1"
					}
					up, err := net.Dial("tcp", net.JoinHostPort(host, strconv.Itoa(int(d.Port))))
					if err != nil {
						nc.Reject(ssh.ConnectionFailed, err.Error())
						continue
					}
					ch, rq, _ := nc.Accept()
					go ssh.DiscardRequests(rq)
					go func() {
						var wg sync.WaitGroup
						wg.Add(2)
						go func() { io.Copy(ch, up); ch.CloseWrite(); wg.Done() }()
						go func() { io.Copy(up, ch); up.(*net.TCPConn).CloseWrite(); wg.Done() }()
						wg.Wait()
						ch.Close()
						up.Close()
					}()
				}
			}(c)
		}
	}()
	return port, signer
}

type evLog struct {
	mu sync.Mutex
	ev []Event
}

func (l *evLog) add(e Event) { l.mu.Lock(); l.ev = append(l.ev, e); l.mu.Unlock() }
func (l *evLog) find(ev, state string) *Event {
	l.mu.Lock()
	defer l.mu.Unlock()
	for i := range l.ev {
		if l.ev[i].Ev == ev && (state == "" || l.ev[i].State == state) {
			e := l.ev[i]
			return &e
		}
	}
	return nil
}

func waitFor(t *testing.T, l *evLog, ev, state string) *Event {
	for i := 0; i < 100; i++ {
		if e := l.find(ev, state); e != nil {
			return e
		}
		time.Sleep(100 * time.Millisecond)
	}
	t.Fatalf("tidak ada event %s/%s: %+v", ev, state, l.ev)
	return nil
}

func runSSH(t *testing.T, p *Profile, probe int) (*evLog, *sshGate, int) {
	log := &evLog{}
	port := freePort(t)
	ln, err := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(port))
	if err != nil {
		t.Fatal(err)
	}
	g := newSSHGate(p, log.add)
	lp := newLocalProxy(g.Dial)
	lp.allowLoopback = true
	go lp.Serve(ln)
	go g.run()
	t.Cleanup(func() { lp.Close(); g.Close() })
	return log, g, port
}

func TestSSH(t *testing.T) {
	probe := startProbe(t)
	_, ck, _ := ed25519.GenerateKey(rand.Reader)
	clientSigner, _ := ssh.NewSignerFromKey(ck)
	sshPort, hostSigner := startSSHServer(t, clientSigner.PublicKey())
	hostFP := ssh.FingerprintSHA256(hostSigner.PublicKey())

	t.Run("password-and-new-hostkey", func(t *testing.T) {
		p := &Profile{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", Password: "rahasia"}
		if err := p.normalize(); err != nil {
			t.Fatal(err)
		}
		log, _, port := runSSH(t, p, probe)
		hk := waitFor(t, log, "hostkey", "new")
		if hk.Fingerprint != hostFP {
			t.Fatalf("sidik jari %s != %s", hk.Fingerprint, hostFP)
		}
		waitFor(t, log, "status", "online")
		ev := checkThrough(t, port, probe)
		if !*ev.OK || ev.IP != probeIP {
			t.Fatalf("SSH tidak tembus: %+v", ev)
		}
	})
	t.Run("private-key", func(t *testing.T) {
		pemBlock, _ := ssh.MarshalPrivateKeyWithPassphrase(ck, "", []byte("frasa"))
		p := &Profile{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", PrivateKey: string(pem.EncodeToMemory(pemBlock)), Passphrase: "frasa", HostKey: hostFP}
		if err := p.normalize(); err != nil {
			t.Fatal(err)
		}
		log, _, port := runSSH(t, p, probe)
		waitFor(t, log, "status", "online")
		if log.find("hostkey", "") != nil {
			t.Fatal("kunci yang sudah dikenal tidak boleh dilaporkan lagi")
		}
		ev := checkThrough(t, port, probe)
		if !*ev.OK || ev.IP != probeIP {
			t.Fatalf("SSH kunci tidak tembus: %+v", ev)
		}
	})
	t.Run("hostkey-changed-blocks", func(t *testing.T) {
		p := &Profile{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", Password: "rahasia", HostKey: "SHA256:kunciLamaYangBerbeda"}
		log, g, port := runSSH(t, p, probe)
		e := waitFor(t, log, "hostkey", "changed")
		if e.Fingerprint != hostFP || e.Known != "SHA256:kunciLamaYangBerbeda" {
			t.Fatalf("event salah: %+v", e)
		}
		c := &checker{port: port, url: "http://probe.test:" + strconv.Itoa(probe) + "/"}
		if ev := c.run(); *ev.OK {
			t.Fatal("kunci berubah tapi tetap tersambung")
		}
		g.TrustKey(hostFP)
		waitFor(t, log, "status", "online")
		if ev := checkThrough(t, port, probe); !*ev.OK {
			t.Fatalf("setelah dipercaya tetap gagal: %+v", ev)
		}
	})
	t.Run("wrong-password", func(t *testing.T) {
		p := &Profile{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", Password: "salah", HostKey: hostFP}
		log, _, port := runSSH(t, p, probe)
		e := waitFor(t, log, "status", "offline")
		if !strings.Contains(e.Message, "ditolak") {
			t.Fatalf("pesan: %q", e.Message)
		}
		c := &checker{port: port, url: "http://127.0.0.1:" + strconv.Itoa(probe) + "/"}
		if ev := c.run(); *ev.OK {
			t.Fatal("SSH gagal login tapi permintaan tetap tembus (bocor langsung?)")
		}
	})
}

var probeHost = "127.0.0.1"

func probeURL(port int) string { return "http://" + probeHost + ":" + strconv.Itoa(port) + "/" }

func TestSSHLoopbackBlocked(t *testing.T) {
	if !blockedTarget("127.0.0.1:80") || !blockedTarget("[::1]:443") || !blockedTarget("localhost:8080") || blockedTarget("muse.ai:443") || blockedTarget("10.0.0.5:22") {
		t.Fatal("blockedTarget salah")
	}
	probe := startProbe(t)
	sshPort, _ := startSSHServer(t, nil)
	p := &Profile{Kind: "ssh", Host: "127.0.0.1", Port: sshPort, User: "muse", Password: "rahasia"}
	log := &evLog{}
	port := freePort(t)
	ln, _ := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(port))
	g := newSSHGate(p, log.add)
	lp := newLocalProxy(g.Dial)
	go lp.Serve(ln)
	go g.run()
	defer func() { lp.Close(); g.Close() }()
	waitFor(t, log, "status", "online")
	c := &checker{port: port, url: probeURL(probe)}
	if ev := c.run(); *ev.OK {
		t.Fatalf("alamat loopback seharusnya ditolak lewat SSH: %+v", ev)
	}
}
