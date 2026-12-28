package main

// Profil koneksi dan pembaca tautan berbagi VLESS / VMess.
//
// Skema JSON profil ini dipakai bersama oleh aplikasi Windows (Rust) dan
// Android (Kotlin): aplikasi menyimpannya terenkripsi dan mengirimkannya ke
// gerbang lewat stdin. Gerbang tidak pernah menulis profil ke disk atau log.

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/url"
	"regexp"
	"strconv"
	"strings"
)

// Profile adalah satu jalur koneksi.
type Profile struct {
	ID   string `json:"id,omitempty"`
	Name string `json:"name,omitempty"`
	// vless | vmess | ssh | socks | http
	Kind string `json:"kind"`
	Host string `json:"host"`
	Port int    `json:"port"`

	// VLESS / VMess
	UUID       string `json:"uuid,omitempty"`
	Cipher     string `json:"cipher,omitempty"`     // VMess: auto, aes-128-gcm, chacha20-poly1305, none, zero
	Encryption string `json:"encryption,omitempty"` // VLESS: none atau VLESS Encryption
	Flow       string `json:"flow,omitempty"`
	Network    string `json:"network,omitempty"`    // tcp, ws, grpc, httpupgrade, xhttp
	HeaderType string `json:"headerType,omitempty"` // tcp: none | http
	Path       string `json:"path,omitempty"`
	HostHeader string `json:"hostHeader,omitempty"`
	Service    string `json:"serviceName,omitempty"`
	Mode       string `json:"mode,omitempty"`     // grpc: gun|multi, xhttp: auto|packet-up|stream-up|stream-one
	Extra      string `json:"extra,omitempty"`    // xhttp: JSON "extra"
	Security   string `json:"security,omitempty"` // none | tls | reality
	SNI        string `json:"sni,omitempty"`
	ALPN       string `json:"alpn,omitempty"`
	FP         string `json:"fingerprint,omitempty"`
	PinSHA256  string `json:"pinnedCert,omitempty"`
	VerifyName string `json:"verifyName,omitempty"`
	PublicKey  string `json:"publicKey,omitempty"`
	ShortID    string `json:"shortId,omitempty"`
	SpiderX    string `json:"spiderX,omitempty"`
	MLDSA65    string `json:"mldsa65Verify,omitempty"`

	// SSH / SOCKS5 / HTTP
	User       string `json:"user,omitempty"`
	Password   string `json:"password,omitempty"`
	PrivateKey string `json:"privateKey,omitempty"`
	Passphrase string `json:"passphrase,omitempty"`
	// Sidik jari kunci server SSH yang sudah dipercaya (SHA256:...).
	HostKey string `json:"hostKey,omitempty"`

	// Catatan untuk pengguna (mis. allowInsecure diabaikan).
	Notes []string `json:"notes,omitempty"`
}

var uuidRe = regexp.MustCompile(`^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$`)

// ParseLink membaca tautan vless:// atau vmess://.
func ParseLink(raw string) (*Profile, error) {
	s := strings.TrimSpace(raw)
	if s == "" {
		return nil, errors.New("Tautan kosong. Tempel tautan yang diawali vless:// atau vmess://.")
	}
	if len(s) > 16*1024 {
		return nil, errors.New("Tautan terlalu panjang.")
	}
	low := strings.ToLower(s)
	switch {
	case strings.HasPrefix(low, "vless://"):
		return parseStdLink("vless", s)
	case strings.HasPrefix(low, "vmess://"):
		return parseVmess(s)
	case strings.HasPrefix(low, "trojan://"), strings.HasPrefix(low, "ss://"), strings.HasPrefix(low, "ssr://"),
		strings.HasPrefix(low, "hysteria"), strings.HasPrefix(low, "tuic://"), strings.HasPrefix(low, "wireguard://"):
		return nil, errors.New("Jenis tautan ini belum didukung. Multi-Muse menerima tautan vless:// dan vmess://.")
	default:
		return nil, errors.New("Tautan tidak dikenal. Tempel tautan yang diawali vless:// atau vmess://.")
	}
}

// parseStdLink membaca bentuk standar: scheme://uuid@host:port?param#nama
func parseStdLink(kind, s string) (*Profile, error) {
	u, err := url.Parse(s)
	if err != nil {
		return nil, fmt.Errorf("Tautan %s tidak bisa dibaca: %s", strings.ToUpper(kind), shortErr(err))
	}
	p := &Profile{Kind: kind}
	if u.User != nil {
		p.UUID = u.User.Username()
	}
	p.Host = strings.Trim(u.Hostname(), "[]")
	port, _ := strconv.Atoi(u.Port())
	p.Port = port
	p.Name = strings.TrimSpace(u.Fragment)
	q := u.Query()
	get := func(k string) string { return strings.TrimSpace(q.Get(k)) }

	p.Network = get("type")
	p.HeaderType = get("headerType")
	p.Path = get("path")
	p.HostHeader = get("host")
	p.Service = get("serviceName")
	p.Mode = get("mode")
	p.Extra = get("extra")
	p.Security = strings.ToLower(get("security"))
	p.SNI = get("sni")
	if p.SNI == "" {
		p.SNI = get("peer")
	}
	p.ALPN = get("alpn")
	p.FP = get("fp")
	p.PinSHA256 = get("pcs")
	p.VerifyName = get("vcn")
	p.PublicKey = get("pbk")
	if p.PublicKey == "" {
		p.PublicKey = get("password")
	}
	p.ShortID = get("sid")
	p.SpiderX = get("spx")
	p.MLDSA65 = get("pqv")
	p.Flow = get("flow")
	if kind == "vless" {
		p.Encryption = get("encryption")
	} else {
		p.Cipher = get("encryption")
		if p.Cipher == "" {
			p.Cipher = get("scy")
		}
	}
	if p.Network == "grpc" && p.Service == "" {
		p.Service = p.Path
		p.Path = ""
	}
	if insecure(get("allowInsecure")) || insecure(get("insecure")) {
		p.Notes = append(p.Notes, insecureNote)
	}
	if err := p.normalize(); err != nil {
		return nil, err
	}
	return p, nil
}

const insecureNote = "Tautan meminta pemeriksaan sertifikat dimatikan (allowInsecure). Xray sudah menghapus pilihan itu, jadi sertifikat server tetap diperiksa."

func insecure(v string) bool {
	v = strings.ToLower(v)
	return v == "1" || v == "true"
}

// vmessJSON adalah format v2rayN: vmess://BASE64(JSON).
type vmessJSON struct {
	V             any    `json:"v"`
	PS            string `json:"ps"`
	Add           string `json:"add"`
	Port          any    `json:"port"`
	ID            string `json:"id"`
	Aid           any    `json:"aid"`
	Scy           string `json:"scy"`
	Net           string `json:"net"`
	Type          string `json:"type"`
	Host          string `json:"host"`
	Path          string `json:"path"`
	TLS           string `json:"tls"`
	SNI           string `json:"sni"`
	ALPN          string `json:"alpn"`
	FP            string `json:"fp"`
	PBK           string `json:"pbk"`
	SID           string `json:"sid"`
	SPX           string `json:"spx"`
	Mode          string `json:"mode"`
	AllowInsecure any    `json:"allowInsecure"`
	Insecure      any    `json:"insecure"`
}

func anyString(v any) string {
	switch t := v.(type) {
	case nil:
		return ""
	case string:
		return strings.TrimSpace(t)
	case float64:
		return strconv.FormatInt(int64(t), 10)
	case bool:
		if t {
			return "1"
		}
		return "0"
	default:
		return fmt.Sprint(t)
	}
}

func decodeB64(s string) ([]byte, error) {
	s = strings.TrimSpace(s)
	s = strings.NewReplacer("\n", "", "\r", "", " ", "").Replace(s)
	for _, enc := range []*base64.Encoding{base64.StdEncoding, base64.RawStdEncoding, base64.URLEncoding, base64.RawURLEncoding} {
		if b, err := enc.DecodeString(s); err == nil {
			return b, nil
		}
	}
	return nil, errors.New("bukan base64")
}

func parseVmess(s string) (*Profile, error) {
	body := s[len("vmess://"):]
	// Bentuk standar baru: vmess://uuid@host:port?...
	if at := strings.Index(body, "@"); at > 0 && uuidRe.MatchString(strings.SplitN(body, "@", 2)[0]) {
		return parseStdLink("vmess", s)
	}
	b64 := body
	if i := strings.IndexAny(b64, "?#"); i >= 0 {
		b64 = b64[:i]
	}
	raw, err := decodeB64(b64)
	if err != nil {
		return nil, errors.New("Tautan VMess tidak bisa dibaca: isinya bukan base64 yang sah.")
	}
	text := strings.TrimSpace(string(raw))
	if !strings.HasPrefix(text, "{") {
		if strings.Contains(text, "@") || strings.Contains(text, "= vmess") || strings.Contains(text, "=vmess") {
			return nil, errors.New("Format VMess Shadowrocket/Quantumult tidak didukung. Minta tautan VMess format v2rayN (vmess:// berisi JSON) atau vmess://uuid@host:port.")
		}
		return nil, errors.New("Tautan VMess tidak bisa dibaca: isinya bukan JSON.")
	}
	var j vmessJSON
	if err := json.Unmarshal(raw, &j); err != nil {
		return nil, errors.New("Tautan VMess tidak bisa dibaca: JSON di dalamnya rusak.")
	}
	p := &Profile{Kind: "vmess"}
	p.Name = strings.TrimSpace(j.PS)
	p.Host = strings.Trim(strings.TrimSpace(j.Add), "[]")
	p.Port, _ = strconv.Atoi(anyString(j.Port))
	p.UUID = strings.TrimSpace(j.ID)
	if aid, _ := strconv.Atoi(anyString(j.Aid)); aid > 0 {
		return nil, errors.New("VMess dengan alterId lebih dari 0 (cara lama) sudah tidak didukung Xray. Minta tautan dengan alterId 0.")
	}
	p.Cipher = strings.TrimSpace(j.Scy)
	p.Network = strings.ToLower(strings.TrimSpace(j.Net))
	p.Security = strings.ToLower(strings.TrimSpace(j.TLS))
	p.SNI = strings.TrimSpace(j.SNI)
	p.ALPN = strings.TrimSpace(j.ALPN)
	p.FP = strings.TrimSpace(j.FP)
	p.PublicKey = strings.TrimSpace(j.PBK)
	p.ShortID = strings.TrimSpace(j.SID)
	p.SpiderX = strings.TrimSpace(j.SPX)
	host := strings.TrimSpace(j.Host)
	path := strings.TrimSpace(j.Path)
	typ := strings.ToLower(strings.TrimSpace(j.Type))
	switch p.Network {
	case "grpc":
		p.Service = path
		p.HostHeader = host
		if typ == "multi" {
			p.Mode = "multi"
		}
		if j.Mode != "" {
			p.Mode = j.Mode
		}
	case "xhttp", "splithttp":
		p.Path, p.HostHeader = path, host
		p.Mode = j.Mode
		if p.Mode == "" && typ != "" && typ != "none" {
			p.Mode = typ
		}
	default:
		p.Path, p.HostHeader = path, host
		p.HeaderType = typ
	}
	if insecure(anyString(j.AllowInsecure)) || insecure(anyString(j.Insecure)) {
		p.Notes = append(p.Notes, insecureNote)
	}
	if err := p.normalize(); err != nil {
		return nil, err
	}
	return p, nil
}

func shortErr(err error) string {
	var ue *url.Error
	if errors.As(err, &ue) {
		return ue.Err.Error()
	}
	return err.Error()
}

// normalize menyeragamkan nilai dan menolak yang pasti tidak jalan.
func (p *Profile) normalize() error {
	p.Kind = strings.ToLower(strings.TrimSpace(p.Kind))
	p.Host = strings.TrimSpace(p.Host)
	if p.Host == "" {
		return errors.New("Alamat server kosong.")
	}
	if strings.ContainsAny(p.Host, " /\\?#@") {
		return errors.New("Alamat server tidak sah.")
	}
	if p.Port <= 0 || p.Port > 65535 {
		return errors.New("Port server tidak sah (harus 1 sampai 65535).")
	}
	switch p.Kind {
	case "vless", "vmess":
		return p.normalizeXray()
	case "socks", "http":
		if (p.User == "") != (p.Password == "") {
			return errors.New("Isi nama pengguna dan kata sandi proxy, atau kosongkan keduanya.")
		}
		return nil
	case "ssh":
		if strings.TrimSpace(p.User) == "" {
			return errors.New("Nama pengguna SSH wajib diisi.")
		}
		if p.Password == "" && strings.TrimSpace(p.PrivateKey) == "" {
			return errors.New("Isi kata sandi SSH atau kunci privat.")
		}
		return nil
	default:
		return fmt.Errorf("Jenis koneksi tidak dikenal: %q.", p.Kind)
	}
}

func (p *Profile) normalizeXray() error {
	if !uuidRe.MatchString(p.UUID) {
		if p.UUID == "" {
			return errors.New("ID pengguna (UUID) kosong.")
		}
		// Xray juga menerima teks bebas 1–30 karakter sebagai ID (dipetakan ke UUID).
		if len(p.UUID) > 30 || strings.ContainsAny(p.UUID, " \t") {
			return errors.New("ID pengguna (UUID) tidak sah.")
		}
	}
	n := strings.ToLower(strings.TrimSpace(p.Network))
	switch n {
	case "", "tcp", "raw":
		n = "tcp"
	case "ws", "websocket":
		n = "ws"
	case "grpc", "gun":
		n = "grpc"
	case "httpupgrade":
	case "xhttp", "splithttp":
		n = "xhttp"
	case "h2", "http", "h3":
		return errors.New("Transport HTTP/2 sudah dihapus dari Xray. Minta tautan dengan transport XHTTP, WebSocket, gRPC atau TCP.")
	case "quic":
		return errors.New("Transport QUIC sudah dihapus dari Xray. Minta tautan dengan transport XHTTP, WebSocket, gRPC atau TCP.")
	case "kcp", "mkcp":
		return errors.New("Transport mKCP belum didukung Multi-Muse. Minta tautan dengan transport TCP, WebSocket, gRPC, HTTPUpgrade atau XHTTP.")
	default:
		return fmt.Errorf("Transport %q tidak dikenal.", p.Network)
	}
	p.Network = n
	p.HeaderType = strings.ToLower(strings.TrimSpace(p.HeaderType))
	if p.HeaderType == "none" || n != "tcp" {
		p.HeaderType = ""
	}
	if p.HeaderType != "" && p.HeaderType != "http" {
		return fmt.Errorf("Header TCP %q tidak didukung.", p.HeaderType)
	}
	switch p.Security {
	case "", "none":
		p.Security = "none"
	case "tls", "xtls":
		p.Security = "tls"
	case "reality":
		if p.PublicKey == "" {
			return errors.New("Tautan REALITY tidak berisi kunci publik (pbk).")
		}
		if n != "tcp" && n != "xhttp" && n != "grpc" {
			return errors.New("REALITY hanya jalan dengan transport TCP, XHTTP atau gRPC.")
		}
	default:
		return fmt.Errorf("Keamanan %q tidak dikenal.", p.Security)
	}
	if p.Kind == "vless" {
		if p.Encryption == "" {
			p.Encryption = "none"
		}
		if p.Flow != "" && p.Flow != "xtls-rprx-vision" && p.Flow != "xtls-rprx-vision-udp443" {
			return fmt.Errorf("Flow %q tidak didukung.", p.Flow)
		}
		if p.Flow != "" && (n != "tcp" || p.Security == "none") {
			// Vision hanya untuk TCP + TLS/REALITY; abaikan agar tetap bisa tersambung.
			p.Flow = ""
		}
		if p.Security == "none" && p.Encryption == "none" {
			p.Notes = append(p.Notes, "Koneksi VLESS ini tanpa TLS, jadi isinya tidak dienkripsi di jalan. Gunakan bila server memang dibuat begitu.")
		}
	} else {
		p.Encryption = ""
		p.Flow = ""
		switch p.Cipher {
		case "":
			p.Cipher = "auto"
		case "auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero":
		default:
			return fmt.Errorf("Enkripsi VMess %q tidak dikenal.", p.Cipher)
		}
	}
	if p.Name == "" {
		p.Name = strings.ToUpper(p.Kind) + " " + p.Host
	}
	if len(p.Name) > 80 {
		p.Name = p.Name[:80]
	}
	return nil
}

// Address mengembalikan host:port untuk dial.
func (p *Profile) Address() string {
	return net.JoinHostPort(p.Host, strconv.Itoa(p.Port))
}
