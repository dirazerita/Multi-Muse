package main

// Jalur VLESS, VMess, SOCKS5 dan HTTP: inti Xray (di dalam proses ini)
// membuka proxy HTTP lokal di 127.0.0.1 dan meneruskan semua lalu lintas
// ke server yang dipilih. Tidak ada jalur "langsung": bila server tidak
// terjangkau, permintaan gagal.

import (
	"encoding/json"
	"strings"

	"github.com/xtls/xray-core/core"
)

type obj = map[string]any

func splitList(s string) []string {
	var out []string
	for _, v := range strings.Split(s, ",") {
		if v = strings.TrimSpace(v); v != "" {
			out = append(out, v)
		}
	}
	return out
}

func streamSettings(p *Profile) obj {
	ss := obj{}
	switch p.Network {
	case "tcp":
		ss["network"] = "tcp"
		if p.HeaderType == "http" {
			path := splitList(p.Path)
			if len(path) == 0 {
				path = []string{"/"}
			}
			req := obj{"path": path}
			if hosts := splitList(p.HostHeader); len(hosts) > 0 {
				req["headers"] = obj{"Host": hosts}
			}
			ss["tcpSettings"] = obj{"header": obj{"type": "http", "request": req}}
		}
	case "ws":
		ss["network"] = "ws"
		ws := obj{"path": orDefault(p.Path, "/")}
		if p.HostHeader != "" {
			ws["host"] = p.HostHeader
		}
		ss["wsSettings"] = ws
	case "grpc":
		ss["network"] = "grpc"
		g := obj{"serviceName": p.Service, "multiMode": p.Mode == "multi"}
		if p.HostHeader != "" {
			g["authority"] = p.HostHeader
		}
		ss["grpcSettings"] = g
	case "httpupgrade":
		ss["network"] = "httpupgrade"
		h := obj{"path": orDefault(p.Path, "/")}
		if p.HostHeader != "" {
			h["host"] = p.HostHeader
		}
		ss["httpupgradeSettings"] = h
	case "xhttp":
		ss["network"] = "xhttp"
		x := obj{"path": orDefault(p.Path, "/"), "mode": orDefault(p.Mode, "auto")}
		if p.HostHeader != "" {
			x["host"] = p.HostHeader
		}
		if p.Extra != "" {
			var extra any
			if json.Unmarshal([]byte(p.Extra), &extra) == nil {
				x["extra"] = extra
			}
		}
		ss["xhttpSettings"] = x
	}
	switch p.Security {
	case "tls":
		ss["security"] = "tls"
		t := obj{"fingerprint": orDefault(p.FP, "chrome")}
		sni := p.SNI
		if sni == "" && p.HostHeader != "" && !strings.Contains(p.HostHeader, ",") {
			sni = p.HostHeader
		}
		if sni != "" {
			t["serverName"] = sni
		}
		if a := splitList(p.ALPN); len(a) > 0 {
			t["alpn"] = a
		}
		if p.PinSHA256 != "" {
			t["pinnedPeerCertSha256"] = p.PinSHA256
		}
		if p.VerifyName != "" {
			t["verifyPeerCertByName"] = p.VerifyName
		}
		ss["tlsSettings"] = t
	case "reality":
		ss["security"] = "reality"
		r := obj{
			"fingerprint": orDefault(p.FP, "chrome"),
			"serverName":  p.SNI,
			"publicKey":   p.PublicKey,
			"shortId":     p.ShortID,
		}
		if p.SpiderX != "" {
			r["spiderX"] = p.SpiderX
		}
		if p.MLDSA65 != "" {
			r["mldsa65Verify"] = p.MLDSA65
		}
		ss["realitySettings"] = r
	}
	return ss
}

func orDefault(v, d string) string {
	if strings.TrimSpace(v) == "" {
		return d
	}
	return v
}

// XrayConfig membangun konfigurasi Xray untuk profil.
func XrayConfig(p *Profile, port int, allowLoopback bool) ([]byte, error) {
	var out obj
	switch p.Kind {
	case "vless":
		s := obj{"address": p.Host, "port": p.Port, "id": p.UUID, "encryption": p.Encryption}
		if p.Flow != "" {
			s["flow"] = p.Flow
		}
		out = obj{"tag": "proxy", "protocol": "vless", "settings": s, "streamSettings": streamSettings(p)}
	case "vmess":
		s := obj{"address": p.Host, "port": p.Port, "id": p.UUID, "security": p.Cipher}
		out = obj{"tag": "proxy", "protocol": "vmess", "settings": s, "streamSettings": streamSettings(p)}
	case "socks", "http":
		s := obj{"address": p.Host, "port": p.Port}
		if p.User != "" {
			s["user"] = p.User
			s["pass"] = p.Password
		}
		out = obj{"tag": "proxy", "protocol": p.Kind, "settings": s}
	}
	rules := []any{
		obj{"type": "field", "ip": []string{"127.0.0.0/8", "::1/128", "0.0.0.0/32"}, "outboundTag": "block"},
		obj{"type": "field", "domain": []string{"full:localhost"}, "outboundTag": "block"},
		obj{"type": "field", "inboundTag": []string{"in"}, "outboundTag": "proxy"},
	}
	if allowLoopback {
		rules = rules[2:]
	}
	cfg := obj{
		"log": obj{"loglevel": "warning", "access": "none", "dnsLog": false},
		"inbounds": []any{obj{
			"tag":      "in",
			"listen":   "127.0.0.1",
			"port":     port,
			"protocol": "http",
			"settings": obj{"allowTransparent": false},
		}},
		"outbounds": []any{out, obj{"tag": "block", "protocol": "blackhole"}},
		// Semua lalu lintas ke server terpilih; tanpa jalur langsung. Alamat
		// loopback ditolak, supaya halaman tidak bisa menjangkau layanan
		// lokal di server lewat proxy ini.
		"routing": obj{"domainStrategy": "AsIs", "rules": rules},
		"policy":  obj{"levels": obj{"0": obj{"handshake": 8, "connIdle": 300}}},
	}
	return json.Marshal(cfg)
}

type xrayGate struct {
	inst *core.Instance
}

func startXray(p *Profile, port int, allowLoopback bool) (*xrayGate, error) {
	cfg, err := XrayConfig(p, port, allowLoopback)
	if err != nil {
		return nil, err
	}
	inst, err := core.StartInstance("json", cfg)
	if err != nil {
		return nil, err
	}
	return &xrayGate{inst: inst}, nil
}

func (g *xrayGate) Close() {
	if g.inst != nil {
		_ = g.inst.Close()
	}
}
