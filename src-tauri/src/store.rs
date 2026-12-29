//! Penyimpanan lokal Multi-Muse.
//!
//! Semua data disimpan sebagai satu file JSON di komputer pengguna.
//! Tidak ada data yang dikirim ke server mana pun.

use serde::{Deserialize, Serialize};
use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

pub const STORE_VERSION: u32 = 1;
pub const DEFAULT_MAX_WARM: usize = 3;
pub const MAX_WARM_LIMIT: usize = 8;

pub fn now_ms() -> i64 {
  SystemTime::now()
    .duration_since(UNIX_EPOCH)
    .map(|d| d.as_millis() as i64)
    .unwrap_or(0)
}

/// Satu akun Muse yang dikelola. `profile_id` menunjuk ke folder data
/// WebView2 yang terisolasi (cookie, localStorage, IndexedDB).
#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Account {
  pub id: String,
  pub profile_id: String,
  pub label: String,
  pub note: String,
  pub color: String,
  pub pinned: bool,
  pub created_ms: i64,
  pub last_used_ms: i64,
  /// Kuota/pemakaian terakhir yang terbaca dari sesi akun ini.
  pub quota: Option<crate::quota::Quota>,
  /// Situs yang dibuka akun ini. Bawaan muse.ai; bisa juga situs AI lain.
  pub url: String,
  /// Nama grup/ruang kerja (kosong = tanpa grup).
  pub group: String,
}

pub const DEFAULT_SITE: &str = "https://muse.ai/";

/// Rapikan alamat situs dari pengguna. Hanya https dengan nama host.
pub fn normalize_site_url(raw: &str) -> Option<String> {
  let t = raw.trim();
  if t.is_empty() {
    return None;
  }
  let with_scheme = if t.contains("://") { t.to_string() } else { format!("https://{t}") };
  let u = url::Url::parse(&with_scheme).ok()?;
  if u.scheme() != "https" || u.host_str().is_none_or(|h| h.is_empty()) || !u.username().is_empty() || u.password().is_some() {
    return None;
  }
  let s = u.to_string();
  if s.len() > 300 {
    return None;
  }
  Some(s)
}

/// Apakah alamat ini milik muse.ai (kuota hanya dibaca untuk Muse).
pub fn is_muse_url(raw: &str) -> bool {
  url::Url::parse(raw)
    .ok()
    .and_then(|u| u.host_str().map(|h| h.to_ascii_lowercase()))
    .is_some_and(|h| h == "muse.ai" || h.ends_with(".muse.ai"))
}

/// Kartu konteks: potongan teks yang bisa disisipkan ke kolom chat.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Card {
  pub id: String,
  pub title: String,
  pub text: String,
}

impl Default for Account {
  fn default() -> Self {
    Self {
      id: String::new(),
      profile_id: String::new(),
      label: String::new(),
      note: String::new(),
      color: "#7c5cff".into(),
      pinned: false,
      created_ms: 0,
      last_used_ms: 0,
      quota: None,
      url: DEFAULT_SITE.into(),
      group: String::new(),
    }
  }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Settings {
  /// Berapa banyak akun yang boleh tetap terbuka di memori sekaligus.
  pub max_warm: usize,
  pub sidebar_collapsed: bool,
  /// Selang pembaruan kuota otomatis untuk akun yang sedang terbuka
  /// (menit). 0 berarti hanya saat akun dibuka atau diminta manual.
  pub quota_refresh_minutes: u32,
  /// Tutup otomatis akun yang tidak dipakai selama sekian menit (0 = mati).
  pub hibernate_minutes: u32,
  /// "dark" atau "light".
  pub theme: String,
  /// Hash PIN kunci privasi (kosong = tanpa PIN).
  pub pin_hash: String,
  pub pin_salt: String,
  /// Lebar panel kiri saat layar dibagi (0.25–0.75).
  pub split_ratio: f64,
  /// Versi tampilan terakhir yang sudah diterapkan ke data ini. Tampilan
  /// baru (v0.6) memakai tema terang sebagai bawaan, sekali saja.
  pub ui_rev: u32,
}

pub const UI_REV: u32 = 2;

pub const HIBERNATE_CHOICES: &[u32] = &[0, 15, 30, 60, 120];

pub const QUOTA_REFRESH_CHOICES: &[u32] = &[0, 5, 10, 15, 30, 60];
pub const DEFAULT_QUOTA_REFRESH_MINUTES: u32 = 10;

impl Default for Settings {
  fn default() -> Self {
    Self {
      max_warm: DEFAULT_MAX_WARM,
      sidebar_collapsed: false,
      quota_refresh_minutes: DEFAULT_QUOTA_REFRESH_MINUTES,
      hibernate_minutes: 0,
      theme: "light".into(),
      pin_hash: String::new(),
      pin_salt: String::new(),
      split_ratio: 0.5,
      ui_rev: UI_REV,
    }
  }
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct StoreFile {
  pub version: u32,
  pub accounts: Vec<Account>,
  pub settings: Settings,
  pub last_active_id: Option<String>,
  /// Folder profil yang menunggu dihapus (mis. masih terkunci oleh WebView2).
  pub pending_delete: Vec<String>,
  pub cards: Vec<Card>,
}

/// Lokasi data aplikasi.
#[derive(Clone, Debug)]
pub struct Paths {
  pub data_dir: PathBuf,
  pub store_path: PathBuf,
  pub profiles_dir: PathBuf,
  pub ui_webview_dir: PathBuf,
  pub portable: bool,
}

impl Paths {
  /// Mode portable aktif bila di samping file .exe ada file `portable.flag`
  /// atau folder `MultiMuseData`. Selain itu data disimpan di
  /// `%LOCALAPPDATA%\MultiMuse`.
  pub fn detect() -> Self {
    let exe_dir = std::env::current_exe()
      .ok()
      .and_then(|p| p.parent().map(|d| d.to_path_buf()));
    let portable_dir = exe_dir.as_ref().and_then(|dir| {
      let flag = dir.join("portable.flag");
      let data = dir.join("MultiMuseData");
      if flag.exists() || data.is_dir() {
        Some(data)
      } else {
        None
      }
    });
    let (data_dir, portable) = match portable_dir {
      Some(d) => (d, true),
      None => (
        dirs::data_local_dir()
          .unwrap_or_else(|| PathBuf::from("."))
          .join("MultiMuse"),
        false,
      ),
    };
    let profiles_dir = data_dir.join("profiles");
    let ui_webview_dir = data_dir.join("ui-webview");
    let _ = fs::create_dir_all(&profiles_dir);
    let _ = fs::create_dir_all(&ui_webview_dir);
    Self {
      store_path: data_dir.join("multi-muse.json"),
      data_dir,
      profiles_dir,
      ui_webview_dir,
      portable,
    }
  }

  /// Folder profil untuk satu id. Mengembalikan `None` bila id bukan UUID
  /// yang sah, supaya tidak pernah ada path di luar folder profil.
  pub fn profile_dir(&self, profile_id: &str) -> Option<PathBuf> {
    if is_valid_id(profile_id) {
      Some(self.profiles_dir.join(profile_id))
    } else {
      None
    }
  }
}

pub fn is_valid_id(id: &str) -> bool {
  uuid::Uuid::parse_str(id).is_ok() && !id.contains(['/', '\\', '.'])
}

pub fn new_id() -> String {
  uuid::Uuid::new_v4().to_string()
}

pub fn is_valid_color(c: &str) -> bool {
  let b = c.as_bytes();
  b.len() == 7 && b[0] == b'#' && b[1..].iter().all(|x| x.is_ascii_hexdigit())
}

pub fn load(path: &Path) -> StoreFile {
  let mut store: StoreFile = fs::read_to_string(path)
    .ok()
    .and_then(|s| serde_json::from_str(&s).ok())
    .unwrap_or_default();
  store.version = STORE_VERSION;
  // Buang entri rusak dan pastikan setiap akun punya id + profil yang sah.
  store.accounts.retain(|a| is_valid_id(&a.id));
  for a in store.accounts.iter_mut() {
    if !is_valid_id(&a.profile_id) {
      a.profile_id = new_id();
    }
    if !is_valid_color(&a.color) {
      a.color = Account::default().color;
    }
    a.label = clamp_text(&a.label, 60);
    if a.label.is_empty() {
      a.label = "Akun Muse".into();
    }
    a.note = clamp_note(&a.note);
    a.url = normalize_site_url(&a.url).unwrap_or_else(|| DEFAULT_SITE.into());
    a.group = clamp_text(&a.group, 30);
  }
  store.cards.retain(|c| is_valid_id(&c.id));
  for c in store.cards.iter_mut() {
    c.title = clamp_text(&c.title, 60);
    c.text = clamp_multiline(&c.text, 8000);
  }
  if !HIBERNATE_CHOICES.contains(&store.settings.hibernate_minutes) {
    store.settings.hibernate_minutes = 0;
  }
  if store.settings.ui_rev < UI_REV {
    store.settings.theme = "light".into();
    store.settings.ui_rev = UI_REV;
  }
  if store.settings.theme != "light" {
    store.settings.theme = "dark".into();
  }
  if !(0.25..=0.75).contains(&store.settings.split_ratio) {
    store.settings.split_ratio = 0.5;
  }
  store.pending_delete.retain(|id| is_valid_id(id));
  store.settings.max_warm = store.settings.max_warm.clamp(1, MAX_WARM_LIMIT);
  if !QUOTA_REFRESH_CHOICES.contains(&store.settings.quota_refresh_minutes) {
    store.settings.quota_refresh_minutes = DEFAULT_QUOTA_REFRESH_MINUTES;
  }
  if store
    .last_active_id
    .as_ref()
    .is_some_and(|id| !store.accounts.iter().any(|a| &a.id == id))
  {
    store.last_active_id = None;
  }
  store
}

/// Tulis atomik: tulis ke file sementara lalu ganti nama.
pub fn save(path: &Path, store: &StoreFile) -> std::io::Result<()> {
  if let Some(dir) = path.parent() {
    fs::create_dir_all(dir)?;
  }
  let tmp = path.with_extension("json.tmp");
  let data = serde_json::to_vec_pretty(store).map_err(std::io::Error::other)?;
  {
    let mut f = fs::File::create(&tmp)?;
    f.write_all(&data)?;
    f.sync_all()?;
  }
  fs::rename(&tmp, path)
}

pub fn clamp_text(s: &str, max_chars: usize) -> String {
  s.trim()
    .chars()
    .filter(|c| !c.is_control())
    .take(max_chars)
    .collect::<String>()
    .trim()
    .to_string()
}

/// Panjang maksimum catatan akun.
pub const NOTE_MAX: usize = 500;

/// Catatan akun: boleh beberapa baris (paling banyak 6), tanpa baris kosong
/// berlebih.
pub fn clamp_note(s: &str) -> String {
  let text = clamp_multiline(s, NOTE_MAX);
  let mut lines: Vec<&str> = text.lines().map(str::trim_end).collect();
  lines.dedup_by(|a, b| a.is_empty() && b.is_empty());
  lines.truncate(6);
  lines.join("\n").trim().to_string()
}

/// Seperti `clamp_text`, tetapi baris baru dan tab dipertahankan.
pub fn clamp_multiline(s: &str, max_chars: usize) -> String {
  s.replace("\r\n", "\n")
    .chars()
    .filter(|c| *c == '\n' || *c == '\t' || !c.is_control())
    .take(max_chars)
    .collect::<String>()
    .trim()
    .to_string()
}

#[cfg(test)]
mod tests {
  use super::*;

  #[test]
  fn site_urls() {
    assert_eq!(normalize_site_url("chatgpt.com").as_deref(), Some("https://chatgpt.com/"));
    assert_eq!(normalize_site_url(" https://muse.ai ").as_deref(), Some("https://muse.ai/"));
    assert!(normalize_site_url("http://example.com").is_none());
    assert!(normalize_site_url("javascript:alert(1)").is_none());
    assert!(normalize_site_url("https://user:pw@example.com").is_none());
    assert!(normalize_site_url("").is_none());
    assert!(is_muse_url("https://www.muse.ai/chat"));
    assert!(!is_muse_url("https://notmuse.ai/"));
  }

  #[test]
  fn multiline_kept() {
    assert_eq!(clamp_multiline("  a\r\nb\u{0007}\tc ", 100), "a\nb\tc");
    assert_eq!(clamp_note(" Untuk video\r\n\n\n\nklien A "), "Untuk video\n\nklien A");
    assert_eq!(clamp_note("1\n2\n3\n4\n5\n6\n7\n8"), "1\n2\n3\n4\n5\n6");
    assert_eq!(clamp_note(&"x".repeat(900)).chars().count(), NOTE_MAX);
  }

  #[test]
  fn ids_must_be_uuids() {
    assert!(is_valid_id(&new_id()));
    assert!(!is_valid_id("../etc"));
    assert!(!is_valid_id(""));
    assert!(!is_valid_id("abc"));
  }

  #[test]
  fn colors() {
    assert!(is_valid_color("#a1B2c3"));
    assert!(!is_valid_color("red"));
    assert!(!is_valid_color("#12345"));
  }

  #[test]
  fn clamp() {
    assert_eq!(clamp_text("  halo\u{0007} dunia  ", 60), "halo dunia");
    assert_eq!(clamp_text("abcdef", 3), "abc");
  }

  #[test]
  fn roundtrip() {
    let dir = std::env::temp_dir().join(format!("mm-test-{}", new_id()));
    let path = dir.join("s.json");
    let mut s = StoreFile::default();
    s.accounts.push(Account {
      id: new_id(),
      profile_id: "bukan-uuid".into(),
      label: "Kerja".into(),
      ..Default::default()
    });
    s.settings.max_warm = 99;
    save(&path, &s).unwrap();
    let back = load(&path);
    assert_eq!(back.accounts.len(), 1);
    assert!(is_valid_id(&back.accounts[0].profile_id));
    assert_eq!(back.settings.max_warm, MAX_WARM_LIMIT);
    let _ = fs::remove_dir_all(dir);
  }
}
