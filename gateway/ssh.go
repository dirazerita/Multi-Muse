package main

// Tunnel SSH: satu sesi SSH ke server, lalu proxy HTTP lokal membuka kanal
// "direct-tcpip" untuk setiap sambungan. Kunci server diperiksa: kunci baru
// dilaporkan ke aplikasi untuk disimpan, kunci yang berubah ditolak.

import (
	"context"
	"errors"
	"net"
	"strings"
	"sync"
	"time"

	"golang.org/x/crypto/ssh"
)

type sshGate struct {
	p    *Profile
	emit func(Event)

	mu     sync.Mutex
	client *ssh.Client
	closed bool
	// Kunci server berubah: berhenti mencoba sampai aplikasi memutuskan.
	keyBlocked bool
	wake       chan struct{}
}

func newSSHGate(p *Profile, emit func(Event)) *sshGate {
	return &sshGate{p: p, emit: emit, wake: make(chan struct{}, 1)}
}

func (g *sshGate) authMethods() ([]ssh.AuthMethod, error) {
	var auth []ssh.AuthMethod
	if k := strings.TrimSpace(g.p.PrivateKey); k != "" {
		var signer ssh.Signer
		var err error
		if g.p.Passphrase != "" {
			signer, err = ssh.ParsePrivateKeyWithPassphrase([]byte(k), []byte(g.p.Passphrase))
		} else {
			signer, err = ssh.ParsePrivateKey([]byte(k))
		}
		if err != nil {
			var miss *ssh.PassphraseMissingError
			if errors.As(err, &miss) {
				return nil, errors.New("Kunci privat SSH memakai frasa sandi. Isi frasa sandinya.")
			}
			return nil, errors.New("Kunci privat SSH tidak bisa dibaca. Gunakan kunci format OpenSSH atau PEM.")
		}
		auth = append(auth, ssh.PublicKeys(signer))
	}
	if g.p.Password != "" {
		pw := g.p.Password
		auth = append(auth, ssh.Password(pw), ssh.KeyboardInteractive(func(_, _ string, qs []string, _ []bool) ([]string, error) {
			ans := make([]string, len(qs))
			for i := range ans {
				ans[i] = pw
			}
			return ans, nil
		}))
	}
	return auth, nil
}

type hostKeyChanged struct{ known, got string }

func (e *hostKeyChanged) Error() string { return "kunci server SSH berubah" }

func (g *sshGate) connect() (*ssh.Client, error) {
	auth, err := g.authMethods()
	if err != nil {
		return nil, err
	}
	cfg := &ssh.ClientConfig{
		User:    g.p.User,
		Auth:    auth,
		Timeout: 15 * time.Second,
		HostKeyCallback: func(_ string, _ net.Addr, key ssh.PublicKey) error {
			fp := ssh.FingerprintSHA256(key)
			known := strings.TrimSpace(g.p.HostKey)
			switch {
			case known == "":
				g.p.HostKey = fp
				g.emit(Event{Ev: "hostkey", State: "new", Fingerprint: fp, KeyType: key.Type()})
				return nil
			case known == fp:
				return nil
			default:
				return &hostKeyChanged{known: known, got: fp}
			}
		},
	}
	d := net.Dialer{Timeout: 15 * time.Second, KeepAlive: 30 * time.Second}
	conn, err := d.Dial("tcp", g.p.Address())
	if err != nil {
		return nil, err
	}
	c, chans, reqs, err := ssh.NewClientConn(conn, g.p.Address(), cfg)
	if err != nil {
		conn.Close()
		return nil, err
	}
	return ssh.NewClient(c, chans, reqs), nil
}

func explainSSH(err error) string {
	var hk *hostKeyChanged
	if errors.As(err, &hk) {
		return "Kunci server SSH berubah sejak terakhir tersambung. Bisa jadi server dipasang ulang, atau ada pihak lain di tengah jalan. Sambungan dihentikan."
	}
	s := err.Error()
	switch {
	case strings.Contains(s, "unable to authenticate"), strings.Contains(s, "no supported methods remain"):
		return "Login SSH ditolak. Periksa nama pengguna, kata sandi atau kunci privat."
	case strings.Contains(s, "connection refused"):
		return "Server SSH menolak sambungan. Periksa alamat dan port."
	case strings.Contains(s, "i/o timeout"), strings.Contains(s, "deadline exceeded"):
		return "Server SSH tidak menjawab (waktu habis)."
	case strings.Contains(s, "no such host"):
		return "Nama server SSH tidak ditemukan."
	case strings.Contains(s, "Kunci privat"), strings.Contains(s, "frasa sandi"):
		return s
	}
	return "Gagal tersambung ke server SSH: " + s
}

// run menjaga sesi tetap tersambung sampai Close.
func (g *sshGate) run() {
	backoff := 2 * time.Second
	for {
		g.mu.Lock()
		if g.closed {
			g.mu.Unlock()
			return
		}
		blocked := g.keyBlocked
		g.mu.Unlock()
		if blocked {
			<-g.wake
			continue
		}
		g.emit(Event{Ev: "status", State: "connecting"})
		c, err := g.connect()
		if err != nil {
			var hk *hostKeyChanged
			if errors.As(err, &hk) {
				g.mu.Lock()
				g.keyBlocked = true
				g.mu.Unlock()
				g.emit(Event{Ev: "hostkey", State: "changed", Fingerprint: hk.got, Known: hk.known})
				g.emit(Event{Ev: "status", State: "offline", Message: explainSSH(err)})
				continue
			}
			g.emit(Event{Ev: "status", State: "offline", Message: explainSSH(err)})
			select {
			case <-time.After(backoff):
			case <-g.wake:
			}
			if backoff < 60*time.Second {
				backoff *= 2
			}
			continue
		}
		backoff = 2 * time.Second
		g.mu.Lock()
		if g.closed {
			g.mu.Unlock()
			c.Close()
			return
		}
		g.client = c
		g.mu.Unlock()
		g.emit(Event{Ev: "status", State: "online", Message: "Sesi SSH tersambung."})

		done := make(chan struct{})
		go func() {
			t := time.NewTicker(20 * time.Second)
			defer t.Stop()
			fails := 0
			for {
				select {
				case <-done:
					return
				case <-t.C:
					_, _, err := c.SendRequest("keepalive@openssh.com", true, nil)
					if err != nil {
						fails++
						if fails >= 2 {
							c.Close()
							return
						}
					} else {
						fails = 0
					}
				}
			}
		}()
		_ = c.Wait()
		close(done)
		g.mu.Lock()
		g.client = nil
		closed := g.closed
		g.mu.Unlock()
		if closed {
			return
		}
		g.emit(Event{Ev: "status", State: "offline", Message: "Sesi SSH terputus. Mencoba menyambung lagi..."})
	}
}

func (g *sshGate) Dial(ctx context.Context, addr string) (net.Conn, error) {
	g.mu.Lock()
	c := g.client
	g.mu.Unlock()
	if c == nil {
		return nil, errors.New("tunnel SSH belum tersambung")
	}
	type res struct {
		c   net.Conn
		err error
	}
	ch := make(chan res, 1)
	go func() {
		conn, err := c.Dial("tcp", addr)
		ch <- res{conn, err}
	}()
	select {
	case r := <-ch:
		return r.c, r.err
	case <-ctx.Done():
		go func() {
			if r := <-ch; r.c != nil {
				r.c.Close()
			}
		}()
		return nil, ctx.Err()
	}
}

// TrustKey menerima sidik jari baru dari aplikasi lalu mencoba lagi.
func (g *sshGate) TrustKey(fp string) {
	g.mu.Lock()
	g.p.HostKey = fp
	g.keyBlocked = false
	g.mu.Unlock()
	g.Kick()
}

// Kick meminta percobaan sambung segera.
func (g *sshGate) Kick() {
	select {
	case g.wake <- struct{}{}:
	default:
	}
}

func (g *sshGate) Close() {
	g.mu.Lock()
	g.closed = true
	c := g.client
	g.mu.Unlock()
	if c != nil {
		c.Close()
	}
	g.Kick()
}
