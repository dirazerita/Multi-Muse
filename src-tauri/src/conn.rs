//! Koneksi bersama untuk semua akun: VLESS, VMess, Tunnel SSH, Proxy
//! SOCKS5 dan Proxy HTTP.
//!
//! Profil disimpan terenkripsi (Windows DPAPI, terikat ke pengguna Windows)
//! di `connections.dat`, terpisah dari data akun dan tidak ikut cadangan.
//! Program pendamping `mm-gate.exe` membuka proxy HTTP di 127.0.0.1 dan
//! semua tampilan akun memakai proxy itu. Saat koneksi aktif tidak ada
//! jalur langsung: bila koneksi putus, halaman Muse tidak dimuat.

use serde::Serialize;
use serde_json::{json, Map, Value};
use std::io::{BufRead, BufReader, Read, Write};
use std::path::PathBuf;
use std::process::{Child, ChildStdin, Command, Stdio};
use std::sync::{Arc, Mutex, MutexGuard};

const MAX_PROFILES: usize = 50;

#[derive(Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ProfileView {
  pub id: String,
  pub name: String,
  pub kind: String,
  pub host: String,
  pub port: u64,
  pub summary: String,
  pub user: String,
  pub has_password: bool,
  pub has_key: bool,
  pub host_key: String,
  pub notes: Vec<String>,
}

#[derive(Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct HostKeyAlert {
  pub profile_id: String,
  pub known: String,
  pub got: String,
}

#[derive(Clone, Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ConnView {
  pub profiles: Vec<ProfileView>,
  pub active_id: Option<String>,
  /// off | starting | connecting | online | offline | error
  pub state: String,
  pub message: String,
  pub ip: String,
  pub ms: u64,
  pub checked_ms: i64,
  pub port: u16,
  pub host_key_alert: Option<HostKeyAlert>,
  pub gate_missing: bool,
  pub log_tail: Vec<String>,
}

#[derive(Default)]
struct Data {
  profiles: Vec<Map<String, Value>>,
  active_id: Option<String>,
}

struct Inner {
  path: PathBuf,
  data: Data,
  child: Option<Child>,
  stdin: Option<ChildStdin>,
  /// Nomor run; event dari proses lama diabaikan.
  run: u64,
  port: u16,
  state: String,
  message: String,
  ip: String,
  ms: u64,
  checked_ms: i64,
  alert: Option<HostKeyAlert>,
  log_tail: Vec<String>,
  /// Muat ulang halaman akun saat pertama kali tersambung setelah mulai.
  reload_pending: bool,
}

type Notify = Box<dyn Fn(ConnSignal) + Send + Sync>;

pub struct ConnManager {
  inner: Mutex<Inner>,
  notify: Mutex<Option<Notify>>,
}

/// Perubahan yang perlu ditanggapi pengelola akun.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum ConnSignal {
  /// Tampilan panel perlu diperbarui.
  Changed,
  /// Port proxy berubah (aktif/nonaktif): tampilan akun harus dibuat ulang.
  ProxyChanged,
  /// Koneksi kembali tersambung: muat ulang halaman akun yang terbuka.
  Online,
}

fn s(m: &Map<String, Value>, k: &str) -> String {
  m.get(k).and_then(|v| v.as_str()).unwrap_or("").to_string()
}

fn kind_label(kind: &str) -> &'static str {
  match kind {
    "ssh" => "Tunnel SSH",
    "socks" => "Proxy SOCKS5",
    "http" => "Proxy HTTP",
    "vless" => "VLESS",
    "vmess" => "VMess",
    _ => "Koneksi",
  }
}

fn view_of(m: &Map<String, Value>) -> ProfileView {
  let kind = s(m, "kind");
  let mut parts: Vec<String> = Vec::new();
  if kind == "vless" || kind == "vmess" {
    let net = s(m, "network");
    parts.push(match net.as_str() {
      "ws" => "WebSocket".into(),
      "grpc" => "gRPC".into(),
      "httpupgrade" => "HTTPUpgrade".into(),
      "xhttp" => "XHTTP".into(),
      _ => {
        if s(m, "headerType") == "http" {
          "TCP + header HTTP".into()
        } else {
          "TCP".into()
        }
      }
    });
    let sec = s(m, "security");
    parts.push(match sec.as_str() {
      "tls" => "TLS".into(),
      "reality" => "REALITY".into(),
      _ => "tanpa TLS".into(),
    });
  } else if !s(m, "user").is_empty() {
    parts.push(format!("login {}", s(m, "user")));
  } else if kind != "ssh" {
    parts.push("tanpa login".into());
  }
  if kind == "ssh" {
    parts.push(if !s(m, "privateKey").is_empty() { "kunci privat".into() } else { "kata sandi".into() });
  }
  ProfileView {
    id: s(m, "id"),
    name: s(m, "name"),
    kind: kind.clone(),
    host: s(m, "host"),
    port: m.get("port").and_then(|v| v.as_u64()).unwrap_or(0),
    summary: format!("{} · {}", kind_label(&kind), parts.join(" · ")),
    user: s(m, "user"),
    has_password: !s(m, "password").is_empty(),
    has_key: !s(m, "privateKey").is_empty(),
    host_key: s(m, "hostKey"),
    notes: m
      .get("notes")
      .and_then(|v| v.as_array())
      .map(|a| a.iter().filter_map(|x| x.as_str().map(String::from)).collect())
      .unwrap_or_default(),
  }
}

/// Lokasi `mm-gate.exe`: di samping Multi-Muse.exe.
pub fn gate_path() -> Option<PathBuf> {
  let exe = std::env::current_exe().ok()?;
  let dir = exe.parent()?;
  let name = if cfg!(windows) { "mm-gate.exe" } else { "mm-gate" };
  let p = dir.join(name);
  if p.is_file() {
    Some(p)
  } else {
    None
  }
}

fn hidden(cmd: &mut Command) {
  #[cfg(windows)]
  {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    cmd.creation_flags(CREATE_NO_WINDOW);
  }
  #[cfg(not(windows))]
  let _ = cmd;
}

/// Cari port bebas di 127.0.0.1.
fn free_port() -> u16 {
  std::net::TcpListener::bind("127.0.0.1:0")
    .and_then(|l| l.local_addr())
    .map(|a| a.port())
    .unwrap_or(0)
}

fn port_free(port: u16) -> bool {
  port != 0 && std::net::TcpListener::bind(("127.0.0.1", port)).is_ok()
}

// ------------------------------------------------------------ enkripsi

#[cfg(windows)]
mod seal {
  use windows_sys::Win32::Foundation::LocalFree;
  use windows_sys::Win32::Security::Cryptography::{
    CryptProtectData, CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
  };

  const ENTROPY: &[u8] = b"Multi-Muse/connections/v1";

  fn blob(b: &[u8]) -> CRYPT_INTEGER_BLOB {
    CRYPT_INTEGER_BLOB { cbData: b.len() as u32, pbData: b.as_ptr() as *mut u8 }
  }

  pub fn seal(plain: &[u8]) -> Result<Vec<u8>, String> {
    let input = blob(plain);
    let entropy = blob(ENTROPY);
    let mut out = CRYPT_INTEGER_BLOB { cbData: 0, pbData: std::ptr::null_mut() };
    // SAFETY: penunjuk masukan sah selama panggilan; keluaran dibebaskan dengan LocalFree.
    let ok = unsafe {
      CryptProtectData(&input, std::ptr::null(), &entropy, std::ptr::null(), std::ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut out)
    };
    if ok == 0 || out.pbData.is_null() {
      return Err("Gagal mengenkripsi profil koneksi.".into());
    }
    let v = unsafe { std::slice::from_raw_parts(out.pbData, out.cbData as usize).to_vec() };
    unsafe { LocalFree(out.pbData as _) };
    Ok(v)
  }

  pub fn open(sealed: &[u8]) -> Result<Vec<u8>, String> {
    let input = blob(sealed);
    let entropy = blob(ENTROPY);
    let mut out = CRYPT_INTEGER_BLOB { cbData: 0, pbData: std::ptr::null_mut() };
    let ok = unsafe {
      CryptUnprotectData(&input, std::ptr::null_mut(), &entropy, std::ptr::null(), std::ptr::null(), CRYPTPROTECT_UI_FORBIDDEN, &mut out)
    };
    if ok == 0 || out.pbData.is_null() {
      return Err("Profil koneksi tidak bisa dibuka di pengguna Windows ini.".into());
    }
    let v = unsafe { std::slice::from_raw_parts(out.pbData, out.cbData as usize).to_vec() };
    unsafe { LocalFree(out.pbData as _) };
    Ok(v)
  }
}

#[cfg(not(windows))]
mod seal {
  // Hanya untuk pengembangan di luar Windows (tidak dirilis).
  pub fn seal(plain: &[u8]) -> Result<Vec<u8>, String> {
    Ok(plain.iter().map(|b| b ^ 0x5a).collect())
  }
  pub fn open(sealed: &[u8]) -> Result<Vec<u8>, String> {
    Ok(sealed.iter().map(|b| b ^ 0x5a).collect())
  }
}

const MAGIC: &[u8] = b"MMC1";

fn load(path: &PathBuf) -> (Data, Option<String>) {
  let Ok(raw) = std::fs::read(path) else {
    return (Data::default(), None);
  };
  if !raw.starts_with(MAGIC) {
    return (Data::default(), Some("File profil koneksi rusak; daftar koneksi dikosongkan.".into()));
  }
  match seal::open(&raw[MAGIC.len()..]) {
    Ok(plain) => {
      let v: Value = serde_json::from_slice(&plain).unwrap_or(Value::Null);
      let profiles = v
        .get("profiles")
        .and_then(|p| p.as_array())
        .map(|a| a.iter().filter_map(|x| x.as_object().cloned()).collect())
        .unwrap_or_default();
      let active_id = v.get("activeId").and_then(|x| x.as_str()).map(String::from);
      (Data { profiles, active_id }, None)
    }
    Err(e) => (Data::default(), Some(e)),
  }
}

fn save(path: &PathBuf, data: &Data) -> Result<(), String> {
  let plain = serde_json::to_vec(&json!({ "profiles": data.profiles, "activeId": data.active_id }))
    .map_err(|e| e.to_string())?;
  let mut out = MAGIC.to_vec();
  out.extend(seal::seal(&plain)?);
  let tmp = path.with_extension("tmp");
  std::fs::write(&tmp, &out).map_err(|e| format!("Gagal menyimpan profil koneksi: {e}"))?;
  std::fs::rename(&tmp, path).map_err(|e| format!("Gagal menyimpan profil koneksi: {e}"))
}

fn now_ms() -> i64 {
  std::time::SystemTime::now()
    .duration_since(std::time::UNIX_EPOCH)
    .map(|d| d.as_millis() as i64)
    .unwrap_or(0)
}

/// Bersihkan teks dari proses pendamping sebelum ditampilkan.
fn clean(sv: &str, max: usize) -> String {
  sv.chars().filter(|c| !c.is_control()).take(max).collect()
}

impl ConnManager {
  pub fn new(data_dir: PathBuf) -> Arc<Self> {
    let path = data_dir.join("connections.dat");
    let (data, err) = load(&path);
    Arc::new(Self {
      inner: Mutex::new(Inner {
        path,
        data,
        child: None,
        stdin: None,
        run: 0,
        port: 0,
        state: "off".into(),
        message: err.unwrap_or_default(),
        ip: String::new(),
        ms: 0,
        checked_ms: 0,
        alert: None,
        log_tail: Vec::new(),
        reload_pending: false,
      }),
      notify: Mutex::new(None),
    })
  }

  pub fn set_notify(&self, f: Box<dyn Fn(ConnSignal) + Send + Sync>) {
    *self.notify.lock().unwrap_or_else(|e| e.into_inner()) = Some(f);
  }

  fn signal(&self, sig: ConnSignal) {
    if let Some(f) = self.notify.lock().unwrap_or_else(|e| e.into_inner()).as_ref() {
      f(sig);
    }
  }

  fn lock(&self) -> MutexGuard<'_, Inner> {
    self.inner.lock().unwrap_or_else(|e| e.into_inner())
  }

  /// Port proxy yang harus dipakai tampilan akun (None = langsung).
  pub fn proxy_port(&self) -> Option<u16> {
    let st = self.lock();
    if st.data.active_id.is_some() && st.port != 0 {
      Some(st.port)
    } else {
      None
    }
  }

  pub fn view(&self) -> ConnView {
    let st = self.lock();
    ConnView {
      profiles: st.data.profiles.iter().map(view_of).collect(),
      active_id: st.data.active_id.clone(),
      state: st.state.clone(),
      message: st.message.clone(),
      ip: st.ip.clone(),
      ms: st.ms,
      checked_ms: st.checked_ms,
      port: st.port,
      host_key_alert: st.alert.clone(),
      gate_missing: gate_path().is_none(),
      log_tail: st.log_tail.clone(),
    }
  }

  /// Baca tautan vless:// / vmess:// lewat mm-gate.
  pub fn parse_link(link: &str) -> Result<Map<String, Value>, String> {
    let gate = gate_path().ok_or("Komponen koneksi (mm-gate.exe) tidak ditemukan. Pasang ulang Multi-Muse.")?;
    let mut cmd = Command::new(gate);
    cmd.arg("parse").stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::null());
    hidden(&mut cmd);
    let mut child = cmd.spawn().map_err(|e| format!("Gagal menjalankan komponen koneksi: {e}"))?;
    if let Some(mut si) = child.stdin.take() {
      let _ = si.write_all(link.as_bytes());
    }
    let mut out = String::new();
    if let Some(mut so) = child.stdout.take() {
      let _ = so.read_to_string(&mut out);
    }
    let _ = child.wait();
    let v: Value = serde_json::from_str(out.trim()).map_err(|_| "Komponen koneksi tidak menjawab.".to_string())?;
    if v.get("ok").and_then(|x| x.as_bool()) == Some(true) {
      v.get("profile")
        .and_then(|p| p.as_object())
        .cloned()
        .ok_or_else(|| "Komponen koneksi tidak menjawab.".to_string())
    } else {
      Err(clean(v.get("message").and_then(|m| m.as_str()).unwrap_or("Tautan tidak bisa dibaca."), 300))
    }
  }

  /// Simpan profil dari tautan VLESS/VMess.
  pub fn add_link(&self, link: &str, name: &str, replace_id: Option<&str>) -> Result<String, String> {
    if link.trim().is_empty() {
      // Hanya ganti nama profil yang sudah ada.
      let id = replace_id.ok_or("Tempel tautannya dulu.")?;
      let name = name.trim();
      if name.is_empty() {
        return Err("Nama profil wajib diisi.".into());
      }
      let mut p = self
        .lock()
        .data
        .profiles
        .iter()
        .find(|p| s(p, "id") == id)
        .cloned()
        .ok_or("Profil koneksi tidak ditemukan.")?;
      p.insert("name".into(), Value::String(name.chars().take(80).collect()));
      return self.store_profile(p, Some(id));
    }
    let mut p = Self::parse_link(link)?;
    let name = name.trim();
    if !name.is_empty() {
      p.insert("name".into(), Value::String(name.chars().take(80).collect()));
    }
    self.store_profile(p, replace_id)
  }

  /// Simpan profil SSH / SOCKS5 / HTTP dari formulir. Kata sandi atau kunci
  /// yang dikosongkan saat mengubah profil berarti "tetap yang lama".
  #[allow(clippy::too_many_arguments)]
  pub fn save_manual(
    &self,
    id: Option<&str>,
    kind: &str,
    name: &str,
    host: &str,
    port: u32,
    user: &str,
    password: &str,
    private_key: &str,
    passphrase: &str,
  ) -> Result<String, String> {
    if !["ssh", "socks", "http"].contains(&kind) {
      return Err("Jenis koneksi tidak dikenal.".into());
    }
    let host = host.trim().trim_start_matches('[').trim_end_matches(']');
    if host.is_empty() || host.len() > 253 || host.contains(|c: char| c.is_whitespace() || "/\\?#@".contains(c)) {
      return Err("Alamat server tidak sah.".into());
    }
    if port == 0 || port > 65535 {
      return Err("Port harus 1 sampai 65535.".into());
    }
    let user = user.trim();
    if user.len() > 255 || password.len() > 1024 || private_key.len() > 16 * 1024 || passphrase.len() > 1024 {
      return Err("Isian terlalu panjang.".into());
    }
    let old = id.and_then(|id| {
      self
        .lock()
        .data
        .profiles
        .iter()
        .find(|p| s(p, "id") == id)
        .cloned()
    });
    let keep = |field: &str, val: &str| -> String {
      if val.is_empty() {
        old.as_ref().map(|o| s(o, field)).unwrap_or_default()
      } else {
        val.to_string()
      }
    };
    let mut m = Map::new();
    m.insert("kind".into(), json!(kind));
    let name = name.trim();
    let default_name = format!("{} {}", kind_label(kind), host);
    m.insert("name".into(), json!(if name.is_empty() { default_name } else { name.chars().take(80).collect() }));
    m.insert("host".into(), json!(host));
    m.insert("port".into(), json!(port));
    m.insert("user".into(), json!(user));
    let mut pw = keep("password", password);
    let mut key = String::new();
    if kind == "ssh" {
      key = keep("privateKey", private_key.trim());
      let pp = keep("passphrase", passphrase);
      if !key.is_empty() {
        m.insert("privateKey".into(), json!(key));
        if !pp.is_empty() {
          m.insert("passphrase".into(), json!(pp));
        }
      }
      // Kunci server tetap dipercaya selama alamat dan port sama.
      if let Some(o) = &old {
        if s(o, "host") == host && o.get("port").and_then(|v| v.as_u64()) == Some(port as u64) {
          let hk = s(o, "hostKey");
          if !hk.is_empty() {
            m.insert("hostKey".into(), json!(hk));
          }
        }
      }
      if user.is_empty() {
        return Err("Nama pengguna SSH wajib diisi.".into());
      }
      if pw.is_empty() && key.is_empty() {
        return Err("Isi kata sandi SSH atau tempel kunci privat.".into());
      }
    } else {
      if user.is_empty() {
        pw.clear();
      }
      if !user.is_empty() && pw.is_empty() {
        return Err("Isi kata sandi proxy, atau kosongkan nama pengguna.".into());
      }
    }
    let _ = key;
    if !pw.is_empty() {
      m.insert("password".into(), json!(pw));
    }
    self.store_profile(m, id)
  }

  fn store_profile(&self, mut p: Map<String, Value>, replace_id: Option<&str>) -> Result<String, String> {
    let restart;
    let id;
    {
      let mut st = self.lock();
      id = replace_id
        .filter(|rid| st.data.profiles.iter().any(|x| s(x, "id") == *rid))
        .map(String::from)
        .unwrap_or_else(|| uuid::Uuid::new_v4().to_string());
      p.insert("id".into(), json!(id));
      if let Some(pos) = st.data.profiles.iter().position(|x| s(x, "id") == id) {
        st.data.profiles[pos] = p;
      } else {
        if st.data.profiles.len() >= MAX_PROFILES {
          return Err(format!("Paling banyak {MAX_PROFILES} profil koneksi."));
        }
        st.data.profiles.push(p);
      }
      save(&st.path, &st.data)?;
      restart = st.data.active_id.as_deref() == Some(id.as_str());
    }
    if restart {
      self.start_active();
    }
    self.signal(ConnSignal::Changed);
    Ok(id)
  }

  pub fn delete(&self, id: &str) -> Result<(), String> {
    let was_active = {
      let mut st = self.lock();
      st.data.profiles.retain(|p| s(p, "id") != id);
      let was = st.data.active_id.as_deref() == Some(id);
      save(&st.path, &st.data)?;
      was
    };
    if was_active {
      self.set_active(None)?;
    }
    self.signal(ConnSignal::Changed);
    Ok(())
  }

  /// Pilih profil yang dipakai semua akun (None = langsung).
  pub fn set_active(&self, id: Option<&str>) -> Result<(), String> {
    let was_on;
    {
      let mut st = self.lock();
      if let Some(id) = id {
        if !st.data.profiles.iter().any(|p| s(p, "id") == id) {
          return Err("Profil koneksi tidak ditemukan.".into());
        }
      }
      was_on = st.data.active_id.is_some();
      st.data.active_id = id.map(String::from);
      st.alert = None;
      save(&st.path, &st.data)?;
    }
    if id.is_some() {
      self.start_active();
    } else {
      self.stop();
      let mut st = self.lock();
      st.state = "off".into();
      st.message.clear();
      st.ip.clear();
    }
    if was_on != id.is_some() {
      self.signal(ConnSignal::ProxyChanged);
    }
    self.signal(ConnSignal::Changed);
    Ok(())
  }

  fn stop_locked(st: &mut Inner) {
    st.run += 1;
    st.stdin = None; // stdin tertutup -> mm-gate berhenti sendiri
    if let Some(mut c) = st.child.take() {
      std::thread::spawn(move || {
        for _ in 0..30 {
          if let Ok(Some(_)) = c.try_wait() {
            return;
          }
          std::thread::sleep(std::time::Duration::from_millis(100));
        }
        let _ = c.kill();
        let _ = c.wait();
      });
    }
  }

  pub fn stop(&self) {
    let mut st = self.lock();
    Self::stop_locked(&mut st);
  }

  /// Jalankan (ulang) mm-gate untuk profil aktif.
  pub fn start_active(&self) {
    let proxy_changed;
    {
      let mut st = self.lock();
      Self::stop_locked(&mut st);
      let Some(active) = st.data.active_id.clone() else {
        return;
      };
      let Some(profile) = st.data.profiles.iter().find(|p| s(p, "id") == active).cloned() else {
        return;
      };
      st.ip.clear();
      st.ms = 0;
      st.alert = None;
      st.log_tail.clear();
      let Some(gate) = gate_path() else {
        st.state = "error".into();
        st.message = "Komponen koneksi (mm-gate.exe) tidak ditemukan. Pasang ulang Multi-Muse.".into();
        return;
      };
      // Port tetap selama aplikasi berjalan, supaya ganti profil cukup
      // memuat ulang halaman. Bila port lama terpakai, ambil yang baru.
      let old_port = st.port;
      if st.port == 0 {
        st.port = free_port();
      } else if !port_free(st.port) {
        // Port lama mungkin masih dipegang proses lama sesaat.
        std::thread::sleep(std::time::Duration::from_millis(400));
        if !port_free(st.port) {
          st.port = free_port();
        }
      }
      proxy_changed = old_port != 0 && old_port != st.port;
      let mut cmd = Command::new(gate);
      cmd.arg("run").stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::piped());
      hidden(&mut cmd);
      let mut child = match cmd.spawn() {
        Ok(c) => c,
        Err(e) => {
          st.state = "error".into();
          st.message = format!("Gagal menjalankan komponen koneksi: {e}");
          return;
        }
      };
      let input = json!({ "port": st.port, "profile": profile });
      let mut stdin = child.stdin.take();
      if let Some(si) = stdin.as_mut() {
        let mut line = serde_json::to_vec(&input).unwrap_or_default();
        line.push(b'\n');
        let _ = si.write_all(&line);
        let _ = si.flush();
      }
      st.run += 1;
      let run = st.run;
      st.state = "starting".into();
      st.message.clear();
      st.reload_pending = true;
      if let Some(out) = child.stdout.take() {
        let me = self.self_arc();
        std::thread::spawn(move || {
          for line in BufReader::new(out).lines() {
            let Ok(line) = line else { break };
            if let Some(me) = me.as_ref() {
              me.on_event(run, &line);
            }
          }
          if let Some(me) = me.as_ref() {
            me.on_exit(run);
          }
        });
      }
      if let Some(err) = child.stderr.take() {
        let me = self.self_arc();
        std::thread::spawn(move || {
          for line in BufReader::new(err).lines() {
            let Ok(line) = line else { break };
            if let Some(me) = me.as_ref() {
              let mut st = me.lock();
              if st.run == run && !line.contains("deprecated") {
                st.log_tail.push(clean(&line, 240));
                let n = st.log_tail.len();
                if n > 12 {
                  st.log_tail.drain(0..n - 12);
                }
              }
            }
          }
        });
      }
      st.child = Some(child);
      st.stdin = stdin;
    }
    if proxy_changed {
      self.signal(ConnSignal::ProxyChanged);
    }
    self.signal(ConnSignal::Changed);
  }

  fn self_arc(&self) -> Option<Arc<ConnManager>> {
    SELF.lock().unwrap_or_else(|e| e.into_inner()).as_ref().and_then(|w| w.upgrade())
  }

  pub fn register(me: &Arc<ConnManager>) {
    *SELF.lock().unwrap_or_else(|e| e.into_inner()) = Some(Arc::downgrade(me));
  }

  fn on_event(&self, run: u64, line: &str) {
    let Ok(v) = serde_json::from_str::<Value>(line) else { return };
    let ev = v.get("ev").and_then(|x| x.as_str()).unwrap_or("");
    let get = |k: &str| v.get(k).and_then(|x| x.as_str()).unwrap_or("").to_string();
    let mut sig = Some(ConnSignal::Changed);
    {
      let mut st = self.lock();
      if st.run != run {
        return;
      }
      match ev {
        "ready" => {
          st.state = "connecting".into();
        }
        "status" => {
          let state = get("state");
          let was_online = st.state == "online";
          st.message = clean(&get("message"), 300);
          if state == "online" {
            let ip = get("ip");
            if !ip.is_empty() {
              st.ip = clean(&ip, 64);
              st.ms = v.get("ms").and_then(|x| x.as_u64()).unwrap_or(0);
              st.checked_ms = now_ms();
            }
            if !was_online && st.reload_pending {
              st.reload_pending = false;
              sig = Some(ConnSignal::Online);
            }
          }
          if matches!(state.as_str(), "online" | "offline" | "connecting") {
            st.state = state;
          }
        }
        "check" => {
          st.checked_ms = now_ms();
          if v.get("ok").and_then(|x| x.as_bool()) == Some(true) {
            st.ip = clean(&get("ip"), 64);
            st.ms = v.get("ms").and_then(|x| x.as_u64()).unwrap_or(0);
            if st.state != "online" {
              st.state = "online".into();
              if st.reload_pending {
                st.reload_pending = false;
                sig = Some(ConnSignal::Online);
              }
            }
            st.message.clear();
          } else {
            st.message = clean(&get("message"), 300);
            if st.state == "online" {
              st.state = "offline".into();
            }
          }
        }
        "hostkey" => {
          let fp = clean(&get("fingerprint"), 120);
          let active = st.data.active_id.clone().unwrap_or_default();
          if get("state") == "new" {
            if let Some(p) = st.data.profiles.iter_mut().find(|p| s(p, "id") == active) {
              p.insert("hostKey".into(), json!(fp));
            }
            let path = st.path.clone();
            let _ = save(&path, &st.data);
          } else {
            st.alert = Some(HostKeyAlert { profile_id: active, known: clean(&get("known"), 120), got: fp });
          }
        }
        "fatal" => {
          st.state = "error".into();
          st.message = clean(&get("message"), 300);
        }
        _ => sig = None,
      }
    }
    if let Some(sg) = sig {
      if sg == ConnSignal::Online {
        self.signal(ConnSignal::Online);
      }
      self.signal(ConnSignal::Changed);
    }
  }

  fn on_exit(&self, run: u64) {
    {
      let mut st = self.lock();
      if st.run != run {
        return;
      }
      if st.state != "error" {
        st.state = "error".into();
        if st.message.is_empty() {
          st.message = "Komponen koneksi berhenti.".into();
        }
      }
      st.child = None;
      st.stdin = None;
    }
    self.signal(ConnSignal::Changed);
  }

  fn send(&self, cmd: Value) -> Result<(), String> {
    let mut st = self.lock();
    let Some(si) = st.stdin.as_mut() else {
      return Err("Koneksi belum berjalan.".into());
    };
    let mut line = serde_json::to_vec(&cmd).unwrap_or_default();
    line.push(b'\n');
    si.write_all(&line).and_then(|_| si.flush()).map_err(|_| "Koneksi belum berjalan.".to_string())
  }

  /// Periksa IP keluar sekarang.
  pub fn check(&self) -> Result<(), String> {
    let running = self.lock().stdin.is_some();
    if !running {
      if self.lock().data.active_id.is_some() {
        self.start_active();
        return Ok(());
      }
      return Err("Belum ada koneksi yang dipakai.".into());
    }
    self.send(json!({ "cmd": "check" }))
  }

  /// Percayai kunci server SSH yang baru.
  pub fn trust_host_key(&self) -> Result<(), String> {
    let (alert, path) = {
      let st = self.lock();
      (st.alert.clone(), st.path.clone())
    };
    let alert = alert.ok_or("Tidak ada peringatan kunci server.")?;
    {
      let mut st = self.lock();
      if let Some(p) = st.data.profiles.iter_mut().find(|p| s(p, "id") == alert.profile_id) {
        p.insert("hostKey".into(), json!(alert.got));
      }
      st.alert = None;
      save(&path, &st.data)?;
    }
    let _ = self.send(json!({ "cmd": "trust", "fingerprint": alert.got }));
    self.signal(ConnSignal::Changed);
    Ok(())
  }

  /// Dipanggil saat aplikasi mulai: jalankan profil aktif bila ada.
  pub fn boot(&self) {
    let has = self.lock().data.active_id.is_some();
    if has {
      {
        let mut st = self.lock();
        if st.port == 0 {
          st.port = free_port();
        }
      }
      self.start_active();
    }
  }
}

static SELF: Mutex<Option<std::sync::Weak<ConnManager>>> = Mutex::new(None);


#[cfg(test)]
mod tests {
  use super::*;

  #[test]
  fn save_load_roundtrip_and_views_hide_secrets() {
    let dir = std::env::temp_dir().join(format!("mmconn-{}", uuid::Uuid::new_v4()));
    std::fs::create_dir_all(&dir).unwrap();
    let cm = ConnManager::new(dir.clone());
    let id = cm
      .save_manual(None, "ssh", "VPS SG", "sg.example.com", 22, "root", "rahasia", "", "")
      .unwrap();
    let id2 = cm.save_manual(None, "socks", "", "1.2.3.4", 1080, "", "", "", "").unwrap();
    // Ubah tanpa mengisi kata sandi = kata sandi lama tetap.
    cm.save_manual(Some(&id), "ssh", "VPS SG 2", "sg.example.com", 22, "root", "", "", "").unwrap();
    let raw = std::fs::read(dir.join("connections.dat")).unwrap();
    assert!(!String::from_utf8_lossy(&raw).contains("rahasia"));
    let cm2 = ConnManager::new(dir.clone());
    let v = cm2.view();
    assert_eq!(v.profiles.len(), 2);
    let p = v.profiles.iter().find(|p| p.id == id).unwrap();
    assert_eq!(p.name, "VPS SG 2");
    assert!(p.has_password);
    let json = serde_json::to_string(&v).unwrap();
    assert!(!json.contains("rahasia"));
    assert_eq!(v.profiles.iter().find(|p| p.id == id2).unwrap().name, "Proxy SOCKS5 1.2.3.4");
    assert!(cm2.save_manual(None, "socks", "", "1.2.3.4", 1080, "u", "", "", "").is_err());
    assert!(cm2.save_manual(None, "ssh", "", "h", 22, "", "x", "", "").is_err());
    assert!(cm2.save_manual(None, "http", "", "bad host", 80, "", "", "", "").is_err());
    cm2.delete(&id).unwrap();
    assert_eq!(ConnManager::new(dir.clone()).view().profiles.len(), 1);
    let _ = std::fs::remove_dir_all(dir);
  }
}
