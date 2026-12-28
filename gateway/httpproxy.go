package main

// Proxy HTTP lokal kecil (CONNECT dan HTTP biasa) di atas fungsi dial,
// dipakai untuk tunnel SSH. Hanya mendengar di 127.0.0.1.

import (
	"context"
	"errors"
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

type dialFunc func(ctx context.Context, addr string) (net.Conn, error)

// blockedTarget menolak alamat loopback: halaman tidak boleh menjangkau
// layanan lokal di server lewat tunnel.
func blockedTarget(addr string) bool {
	host, _, err := net.SplitHostPort(addr)
	if err != nil {
		host = addr
	}
	host = strings.Trim(strings.ToLower(host), "[]")
	if host == "localhost" || strings.HasSuffix(host, ".localhost") {
		return true
	}
	if ip := net.ParseIP(host); ip != nil {
		return ip.IsLoopback() || ip.IsUnspecified()
	}
	return false
}

type localProxy struct {
	// Hanya untuk uji: izinkan tujuan loopback.
	allowLoopback bool
	dial          dialFunc
	tr            *http.Transport
	srv           *http.Server
}

var errBlocked = errors.New("alamat lokal ditolak")

var hopHeaders = []string{
	"Connection", "Proxy-Connection", "Keep-Alive", "Proxy-Authenticate",
	"Proxy-Authorization", "Te", "Trailer", "Transfer-Encoding", "Upgrade",
}

func newLocalProxy(dial dialFunc) *localProxy {
	lp := &localProxy{dial: dial}
	lp.tr = &http.Transport{
		Proxy: nil,
		DialContext: func(ctx context.Context, _, addr string) (net.Conn, error) {
			if !lp.allowLoopback && blockedTarget(addr) {
				return nil, errBlocked
			}
			return dial(ctx, addr)
		},
		MaxIdleConns:          32,
		IdleConnTimeout:       60 * time.Second,
		ResponseHeaderTimeout: 60 * time.Second,
	}
	lp.srv = &http.Server{Handler: lp, ReadHeaderTimeout: 30 * time.Second}
	return lp
}

func (lp *localProxy) Serve(ln net.Listener) error { return lp.srv.Serve(ln) }

func (lp *localProxy) Close() { _ = lp.srv.Close(); lp.tr.CloseIdleConnections() }

func (lp *localProxy) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method == http.MethodConnect {
		lp.connect(w, r)
		return
	}
	if r.URL == nil || !r.URL.IsAbs() || (r.URL.Scheme != "http") {
		http.Error(w, "Hanya proxy", http.StatusBadRequest)
		return
	}
	out := r.Clone(r.Context())
	out.RequestURI = ""
	for _, h := range hopHeaders {
		out.Header.Del(h)
	}
	resp, err := lp.tr.RoundTrip(out)
	if err != nil {
		http.Error(w, "Gerbang Multi-Muse: "+err.Error(), http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()
	for _, h := range hopHeaders {
		resp.Header.Del(h)
	}
	for k, vs := range resp.Header {
		for _, v := range vs {
			w.Header().Add(k, v)
		}
	}
	w.WriteHeader(resp.StatusCode)
	_, _ = io.Copy(w, resp.Body)
}

func (lp *localProxy) connect(w http.ResponseWriter, r *http.Request) {
	addr := r.Host
	if !strings.Contains(addr, ":") {
		addr += ":443"
	}
	if !lp.allowLoopback && blockedTarget(addr) {
		http.Error(w, "Gerbang Multi-Muse: alamat lokal ditolak", http.StatusForbidden)
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), 20*time.Second)
	upstream, err := lp.dial(ctx, addr)
	cancel()
	if err != nil {
		http.Error(w, "Gerbang Multi-Muse: "+err.Error(), http.StatusBadGateway)
		return
	}
	hj, ok := w.(http.Hijacker)
	if !ok {
		upstream.Close()
		http.Error(w, "tidak bisa", http.StatusInternalServerError)
		return
	}
	client, buf, err := hj.Hijack()
	if err != nil {
		upstream.Close()
		return
	}
	_, _ = client.Write([]byte("HTTP/1.1 200 Connection Established\r\n\r\n"))
	pipe(client, upstream, buf.Reader)
}

// pipe menyalin dua arah sampai salah satu sisi selesai.
func pipe(a net.Conn, b net.Conn, pending io.Reader) {
	var once sync.Once
	closeBoth := func() { a.Close(); b.Close() }
	done := make(chan struct{}, 2)
	go func() {
		if pending != nil {
			_, _ = io.Copy(b, pending) // isi buffer yang sudah terbaca, lalu sisanya
		} else {
			_, _ = io.Copy(b, a)
		}
		once.Do(closeBoth)
		done <- struct{}{}
	}()
	go func() {
		_, _ = io.Copy(a, b)
		once.Do(closeBoth)
		done <- struct{}{}
	}()
	<-done
	<-done
}
