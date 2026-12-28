package main

import (
	"encoding/base64"
	"strings"
	"testing"
)

func TestParseLinks(t *testing.T) {
	u := "6c9a1f2e-4b3d-4e5f-8a7b-1c2d3e4f5a6b"
	ok := []struct {
		link string
		want Profile
	}{
		{"vless://" + u + "@sg.example.com:443?encryption=none&security=tls&sni=cdn.example.com&type=ws&host=cdn.example.com&path=%2Fvless%3Fed%3D2048#VPS%20SG",
			Profile{Kind: "vless", Host: "sg.example.com", Port: 443, Network: "ws", Security: "tls", SNI: "cdn.example.com", HostHeader: "cdn.example.com", Path: "/vless?ed=2048", Name: "VPS SG", Encryption: "none"}},
		{"vless://" + u + "@1.2.3.4:443?security=reality&sni=www.microsoft.com&fp=chrome&pbk=abcDEF123_-xyz&sid=0123ab&type=tcp&flow=xtls-rprx-vision",
			Profile{Kind: "vless", Host: "1.2.3.4", Port: 443, Network: "tcp", Security: "reality", PublicKey: "abcDEF123_-xyz", ShortID: "0123ab", Flow: "xtls-rprx-vision", Name: "VLESS 1.2.3.4"}},
		{"vless://" + u + "@[2001:db8::1]:8443?type=grpc&serviceName=svc&security=tls&mode=multi",
			Profile{Kind: "vless", Host: "2001:db8::1", Port: 8443, Network: "grpc", Service: "svc", Mode: "multi", Security: "tls"}},
		{"vless://" + u + "@h.example:80?type=xhttp&path=%2Fx&mode=packet-up&security=none",
			Profile{Kind: "vless", Host: "h.example", Port: 80, Network: "xhttp", Path: "/x", Mode: "packet-up", Security: "none"}},
		{"vless://" + u + "@h.example:80?type=httpupgrade&path=%2Fhu&host=a.b",
			Profile{Kind: "vless", Host: "h.example", Port: 80, Network: "httpupgrade", Path: "/hu", HostHeader: "a.b", Security: "none"}},
		{"vless://" + u + "@h.example:80?type=tcp&headerType=http&host=bug.com&path=%2F",
			Profile{Kind: "vless", Host: "h.example", Port: 80, Network: "tcp", HeaderType: "http", HostHeader: "bug.com"}},
		{"vmess://" + base64.StdEncoding.EncodeToString([]byte(`{"v":"2","ps":"Vmess SG","add":"vm.example.com","port":"443","id":"` + u + `","aid":"0","scy":"auto","net":"ws","type":"none","host":"vm.example.com","path":"/vmess","tls":"tls","sni":"vm.example.com"}`)),
			Profile{Kind: "vmess", Host: "vm.example.com", Port: 443, Network: "ws", Path: "/vmess", Security: "tls", Name: "Vmess SG", Cipher: "auto"}},
		// tanpa "v", port angka, base64 tanpa padding
		{"vmess://" + base64.RawStdEncoding.EncodeToString([]byte(`{"ps":"x","add":"a.example","port":8080,"id":"` + u + `","aid":0,"net":"tcp","type":"http","host":"bug.com","path":"/"}`)),
			Profile{Kind: "vmess", Host: "a.example", Port: 8080, Network: "tcp", HeaderType: "http", HostHeader: "bug.com", Cipher: "auto"}},
		{"vmess://" + base64.StdEncoding.EncodeToString([]byte(`{"add":"g.example","port":"443","id":"` + u + `","net":"grpc","path":"gsvc","type":"multi","tls":"tls"}`)),
			Profile{Kind: "vmess", Host: "g.example", Port: 443, Network: "grpc", Service: "gsvc", Mode: "multi", Security: "tls"}},
		{"vmess://" + u + "@v.example:443?type=ws&security=tls&path=%2Fp&encryption=auto#Std",
			Profile{Kind: "vmess", Host: "v.example", Port: 443, Network: "ws", Path: "/p", Security: "tls", Name: "Std"}},
		{"  VLESS://" + u + "@h.example:443?security=tls&type=tcp&allowInsecure=1  ",
			Profile{Kind: "vless", Host: "h.example", Port: 443, Security: "tls"}},
	}
	for _, c := range ok {
		p, err := ParseLink(c.link)
		if err != nil {
			t.Errorf("%s: %v", c.link, err)
			continue
		}
		w := c.want
		check := func(name, got, want string) {
			if want != "" && got != want {
				t.Errorf("%s: %s = %q, ingin %q", c.link[:20], name, got, want)
			}
		}
		check("kind", p.Kind, w.Kind)
		check("host", p.Host, w.Host)
		check("network", p.Network, w.Network)
		check("security", p.Security, w.Security)
		check("sni", p.SNI, w.SNI)
		check("hostHeader", p.HostHeader, w.HostHeader)
		check("path", p.Path, w.Path)
		check("service", p.Service, w.Service)
		check("mode", p.Mode, w.Mode)
		check("name", p.Name, w.Name)
		check("pbk", p.PublicKey, w.PublicKey)
		check("sid", p.ShortID, w.ShortID)
		check("flow", p.Flow, w.Flow)
		check("headerType", p.HeaderType, w.HeaderType)
		check("cipher", p.Cipher, w.Cipher)
		check("encryption", p.Encryption, w.Encryption)
		if p.Port != w.Port {
			t.Errorf("%s: port %d", c.link[:20], p.Port)
		}
		if p.UUID != u {
			t.Errorf("uuid %q", p.UUID)
		}
		if _, err := XrayConfig(p, 10808); err != nil {
			t.Errorf("config: %v", err)
		}
	}
	p, _ := ParseLink("vless://" + u + "@h.example:443?security=tls&type=tcp&allowInsecure=1")
	if len(p.Notes) == 0 || !strings.Contains(p.Notes[0], "allowInsecure") {
		t.Errorf("catatan allowInsecure hilang: %v", p.Notes)
	}

	bad := map[string]string{
		"":                                       "kosong",
		"https://example.com":                    "tidak dikenal",
		"trojan://x@h:443":                       "belum didukung",
		"vless://" + u + "@h.example:443?type=h2": "HTTP/2",
		"vless://" + u + "@h.example:443?type=quic": "QUIC",
		"vless://" + u + "@h.example:443?type=kcp":  "mKCP",
		"vless://" + u + "@h.example?type=tcp":      "Port",
		"vless://@h.example:443":                    "UUID",
		"vless://" + u + "@h.example:443?security=reality": "pbk",
		"vmess://" + base64.StdEncoding.EncodeToString([]byte(`{"add":"a","port":"1","id":"`+u+`","aid":"64"}`)): "alterId",
		"vmess://" + base64.StdEncoding.EncodeToString([]byte("auto:"+u+"@h.example:443")) + "?remarks=x&obfs=websocket": "Shadowrocket",
		"vmess://" + base64.StdEncoding.EncodeToString([]byte(`x = vmess, h.example, 443, chacha20-ietf-poly1305, "`+u+`"`)): "Shadowrocket",
		"vmess://%%%":                                "base64",
	}
	for link, want := range bad {
		_, err := ParseLink(link)
		if err == nil || !strings.Contains(err.Error(), want) {
			t.Errorf("%q: galat %v, ingin berisi %q", link, err, want)
		}
	}
}
