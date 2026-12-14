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
}

pub const QUOTA_REFRESH_CHOICES: &[u32] = &[0, 5, 10, 15, 30, 60];
pub const DEFAULT_QUOTA_REFRESH_MINUTES: u32 = 10;

impl Default for Settings {
  fn default() -> Self {
    Self {
      max_warm: DEFAULT_MAX_WARM,
      sidebar_collapsed: false,
      quota_refresh_minutes: DEFAULT_QUOTA_REFRESH_MINUTES,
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
    a.note = clamp_text(&a.note, 200);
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

#[cfg(test)]
mod tests {
  use super::*;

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
