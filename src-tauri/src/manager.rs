//! Inti Multi-Muse: daftar akun, tampilan web per akun, dan tata letak.
//!
//! Aturan penguncian: thread utama (event loop) tidak pernah mengunci
//! `Mutex` di sini. Semua perubahan dijalankan dari perintah async atau
//! tugas latar, sehingga tidak ada deadlock saat membuat/memindah webview.

use crate::store::{self, Account, Paths, StoreFile};
use serde::Serialize;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::Duration;
use tauri::{AppHandle, LogicalPosition, LogicalSize, Manager, Webview, WebviewUrl};
use url::Url;

pub const HOME_URL: &str = "https://muse.ai/";
pub const MAIN_WINDOW: &str = "main";
pub const MANAGER_WEBVIEW: &str = "manager";

pub const SIDEBAR_WIDTH: f64 = 280.0;
pub const SIDEBAR_COLLAPSED_WIDTH: f64 = 68.0;
pub const TOPBAR_HEIGHT: f64 = 52.0;

pub const BRAND_LINE: &str = "Dibuat Oleh Harindra Darmawan · By Vibetool.Id";

/// Domain yang boleh membuka jendela pop-up di dalam sesi akun (biasanya
/// untuk proses login). Tautan lain dibuka di browser bawaan Windows.
const POPUP_HOST_SUFFIXES: &[&str] = &[
  "muse.ai",
  "meta.ai",
  "meta.com",
  "facebook.com",
  "fb.com",
  "messenger.com",
  "instagram.com",
  "accounts.google.com",
  "appleid.apple.com",
];

struct Inner {
  paths: Paths,
  store: StoreFile,
  active_id: Option<String>,
  /// account_id -> label webview yang sedang terbuka.
  open: HashMap<String, String>,
  /// Urutan akun terbuka, yang paling baru dipakai di depan.
  mru: Vec<String>,
  overlay: bool,
  label_counter: u64,
  notice: Option<String>,
}

pub struct AppManager {
  inner: Mutex<Inner>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Snapshot {
  pub version: String,
  pub brand: String,
  pub accounts: Vec<Account>,
  pub active_id: Option<String>,
  pub open_ids: Vec<String>,
  pub settings: store::Settings,
  pub data_dir: String,
  pub portable: bool,
  pub notice: Option<String>,
}

impl AppManager {
  pub fn new(paths: Paths) -> Arc<Self> {
    let store = store::load(&paths.store_path);
    let mgr = Arc::new(Self {
      inner: Mutex::new(Inner {
        paths,
        store,
        active_id: None,
        open: HashMap::new(),
        mru: Vec::new(),
        overlay: false,
        label_counter: 0,
        notice: None,
      }),
    });
    // Hapus profil yang tertunda dari sesi sebelumnya (sebelum ada webview).
    mgr.purge_pending_profiles(0);
    mgr
  }

  fn lock(&self) -> MutexGuard<'_, Inner> {
    self.inner.lock().unwrap_or_else(|p| p.into_inner())
  }

  pub fn ui_webview_dir(&self) -> PathBuf {
    self.lock().paths.ui_webview_dir.clone()
  }

  pub fn last_active_id(&self) -> Option<String> {
    self.lock().store.last_active_id.clone()
  }

  fn save_locked(st: &mut Inner) {
    if let Err(e) = store::save(&st.paths.store_path, &st.store) {
      st.notice = Some(format!("Gagal menyimpan data: {e}"));
    }
  }

  fn snapshot_locked(st: &Inner) -> Snapshot {
    let mut accounts = st.store.accounts.clone();
    // Akun yang disematkan tampil di atas, sisanya mengikuti urutan pengguna.
    accounts.sort_by_key(|a| !a.pinned);
    Snapshot {
      version: env!("CARGO_PKG_VERSION").into(),
      brand: BRAND_LINE.into(),
      accounts,
      active_id: st.active_id.clone(),
      open_ids: st.mru.clone(),
      settings: st.store.settings.clone(),
      data_dir: st.paths.data_dir.to_string_lossy().to_string(),
      portable: st.paths.portable,
      notice: st.notice.clone(),
    }
  }

  pub fn snapshot(&self) -> Snapshot {
    let mut st = self.lock();
    let snap = Self::snapshot_locked(&st);
    st.notice = None;
    snap
  }

  // ---------------------------------------------------------------- layout

  fn window_logical_size(app: &AppHandle) -> (f64, f64) {
    app
      .get_window(MAIN_WINDOW)
      .and_then(|w| {
        let sz = w.inner_size().ok()?;
        let sf = w.scale_factor().ok().unwrap_or(1.0).max(0.5);
        Some((sz.width as f64 / sf, sz.height as f64 / sf))
      })
      .unwrap_or((1360.0, 860.0))
  }

  fn stage_rect(app: &AppHandle, collapsed: bool) -> (f64, f64, f64, f64) {
    let (w, h) = Self::window_logical_size(app);
    let left = if collapsed { SIDEBAR_COLLAPSED_WIDTH } else { SIDEBAR_WIDTH };
    (left, TOPBAR_HEIGHT, (w - left).max(160.0), (h - TOPBAR_HEIGHT).max(120.0))
  }

  fn apply_layout_locked(app: &AppHandle, st: &Inner) {
    let (w, h) = Self::window_logical_size(app);
    if let Some(mgr_wv) = app.get_webview(MANAGER_WEBVIEW) {
      let _ = mgr_wv.set_bounds(tauri::Rect {
        position: LogicalPosition::new(0.0, 0.0).into(),
        size: LogicalSize::new(w, h).into(),
      });
    }
    let (x, y, sw, sh) = Self::stage_rect(app, st.store.settings.sidebar_collapsed);
    for (acc_id, label) in st.open.iter() {
      let Some(wv) = app.get_webview(label) else { continue };
      let visible = !st.overlay && st.active_id.as_deref() == Some(acc_id.as_str());
      if visible {
        let _ = wv.set_bounds(tauri::Rect {
          position: LogicalPosition::new(x, y).into(),
          size: LogicalSize::new(sw, sh).into(),
        });
        let _ = wv.show();
      } else {
        let _ = wv.hide();
      }
    }
  }

  pub fn relayout(&self, app: &AppHandle) {
    let st = self.lock();
    Self::apply_layout_locked(app, &st);
  }

  fn active_webview_locked(app: &AppHandle, st: &Inner) -> Option<Webview> {
    let id = st.active_id.as_ref()?;
    let label = st.open.get(id)?;
    app.get_webview(label)
  }

  // ------------------------------------------------------------- accounts

  pub fn add_account(&self, label: &str, note: &str, color: &str) -> Result<String, String> {
    let label = store::clamp_text(label, 60);
    if label.is_empty() {
      return Err("Nama akun wajib diisi.".into());
    }
    let color = if store::is_valid_color(color) {
      color.to_string()
    } else {
      Account::default().color
    };
    let now = store::now_ms();
    let acc = Account {
      id: store::new_id(),
      profile_id: store::new_id(),
      label,
      note: store::clamp_text(note, 200),
      color,
      pinned: false,
      created_ms: now,
      last_used_ms: 0,
    };
    let id = acc.id.clone();
    let mut st = self.lock();
    st.store.accounts.push(acc);
    Self::save_locked(&mut st);
    Ok(id)
  }

  pub fn update_account(
    &self,
    id: &str,
    label: &str,
    note: &str,
    color: &str,
    pinned: bool,
  ) -> Result<(), String> {
    let label = store::clamp_text(label, 60);
    if label.is_empty() {
      return Err("Nama akun wajib diisi.".into());
    }
    let mut st = self.lock();
    let acc = st
      .store
      .accounts
      .iter_mut()
      .find(|a| a.id == id)
      .ok_or("Akun tidak ditemukan.")?;
    acc.label = label;
    acc.note = store::clamp_text(note, 200);
    if store::is_valid_color(color) {
      acc.color = color.to_string();
    }
    acc.pinned = pinned;
    Self::save_locked(&mut st);
    Ok(())
  }

  pub fn move_account(&self, id: &str, delta: i32) -> Result<(), String> {
    let mut st = self.lock();
    let len = st.store.accounts.len();
    let idx = st
      .store
      .accounts
      .iter()
      .position(|a| a.id == id)
      .ok_or("Akun tidak ditemukan.")?;
    let target = idx as i64 + delta as i64;
    if target < 0 || target >= len as i64 {
      return Ok(());
    }
    st.store.accounts.swap(idx, target as usize);
    Self::save_locked(&mut st);
    Ok(())
  }

  /// Tampilkan akun. Membuat webview terisolasi bila belum terbuka.
  pub fn switch_account(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
    let mut st = self.lock();
    let acc = st
      .store
      .accounts
      .iter()
      .find(|a| a.id == id)
      .cloned()
      .ok_or("Akun tidak ditemukan.")?;

    if !st.open.contains_key(id) {
      let profile_dir = st
        .paths
        .profile_dir(&acc.profile_id)
        .ok_or("Folder profil tidak sah.")?;
      std::fs::create_dir_all(&profile_dir).map_err(|e| format!("Gagal membuat folder profil: {e}"))?;
      st.label_counter += 1;
      let label = format!("acc-{}", st.label_counter);
      let (x, y, w, h) = Self::stage_rect(app, st.store.settings.sidebar_collapsed);
      let main = app
        .get_window(MAIN_WINDOW)
        .ok_or("Jendela utama tidak ditemukan.")?;
      let builder = tauri::webview::WebviewBuilder::new(
        label.clone(),
        WebviewUrl::External(Url::parse(HOME_URL).expect("home url")),
      )
      .data_directory(profile_dir)
      .on_new_window(|url, _features| {
        if is_popup_allowed(&url) {
          tauri::webview::NewWindowResponse::Allow
        } else {
          open_in_system_browser(&url);
          tauri::webview::NewWindowResponse::Deny
        }
      });
      let wv = main
        .add_child(builder, LogicalPosition::new(x, y), LogicalSize::new(w, h))
        .map_err(|e| format!("Gagal membuka akun: {e}"))?;
      let _ = wv.hide();
      st.open.insert(id.to_string(), label);
    }

    st.mru.retain(|x| x != id);
    st.mru.insert(0, id.to_string());
    st.active_id = Some(id.to_string());
    st.overlay = false;
    if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == id) {
      a.last_used_ms = store::now_ms();
    }
    st.store.last_active_id = Some(id.to_string());
    Self::evict_locked(app, &mut st);
    Self::save_locked(&mut st);
    Self::apply_layout_locked(app, &st);
    if let Some(wv) = Self::active_webview_locked(app, &st) {
      let _ = wv.set_focus();
    }
    Ok(())
  }

  /// Tutup akun yang paling lama tidak dipakai bila melebihi batas memori.
  fn evict_locked(app: &AppHandle, st: &mut Inner) {
    let max = st.store.settings.max_warm.clamp(1, store::MAX_WARM_LIMIT);
    while st.mru.len() > max {
      let Some(victim) = st
        .mru
        .iter()
        .rev()
        .find(|id| st.active_id.as_deref() != Some(id.as_str()))
        .cloned()
      else {
        break;
      };
      Self::close_webview_locked(app, st, &victim);
    }
  }

  fn close_webview_locked(app: &AppHandle, st: &mut Inner, id: &str) {
    if let Some(label) = st.open.remove(id) {
      if let Some(wv) = app.get_webview(&label) {
        let _ = wv.close();
      }
    }
    st.mru.retain(|x| x != id);
    if st.active_id.as_deref() == Some(id) {
      st.active_id = None;
    }
  }

  /// Tutup tampilan akun untuk membebaskan memori (sesi login tetap ada).
  pub fn close_account(&self, app: &AppHandle, id: &str) {
    let mut st = self.lock();
    Self::close_webview_locked(app, &mut st, id);
    Self::apply_layout_locked(app, &st);
  }

  /// Keluar dari akun: hapus seluruh data login untuk akun ini.
  pub fn clear_session(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
    {
      let mut st = self.lock();
      Self::close_webview_locked(app, &mut st, id);
      let old = {
        let acc = st
          .store
          .accounts
          .iter_mut()
          .find(|a| a.id == id)
          .ok_or("Akun tidak ditemukan.")?;
        std::mem::replace(&mut acc.profile_id, store::new_id())
      };
      st.store.pending_delete.push(old);
      Self::save_locked(&mut st);
      Self::apply_layout_locked(app, &st);
    }
    self.purge_pending_profiles_later();
    Ok(())
  }

  pub fn delete_account(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
    {
      let mut st = self.lock();
      Self::close_webview_locked(app, &mut st, id);
      let idx = st
        .store
        .accounts
        .iter()
        .position(|a| a.id == id)
        .ok_or("Akun tidak ditemukan.")?;
      let acc = st.store.accounts.remove(idx);
      st.store.pending_delete.push(acc.profile_id);
      if st.store.last_active_id.as_deref() == Some(id) {
        st.store.last_active_id = None;
      }
      Self::save_locked(&mut st);
      Self::apply_layout_locked(app, &st);
    }
    self.purge_pending_profiles_later();
    Ok(())
  }

  /// WebView2 melepas kunci folder profil beberapa saat setelah ditutup,
  /// jadi penghapusan dicoba ulang di latar belakang.
  fn purge_pending_profiles_later(self: &Arc<Self>) {
    let me = Arc::clone(self);
    std::thread::spawn(move || {
      for attempt in 0..6u64 {
        std::thread::sleep(Duration::from_millis(800 + attempt * 700));
        if me.purge_pending_profiles(attempt) {
          break;
        }
      }
    });
  }

  /// Mengembalikan `true` bila tidak ada lagi yang tertunda.
  fn purge_pending_profiles(&self, _attempt: u64) -> bool {
    let (pending, paths) = {
      let st = self.lock();
      (st.store.pending_delete.clone(), st.paths.clone())
    };
    if pending.is_empty() {
      return true;
    }
    let mut done = Vec::new();
    for pid in &pending {
      match paths.profile_dir(pid) {
        Some(dir) if dir.exists() => {
          if std::fs::remove_dir_all(&dir).is_ok() {
            done.push(pid.clone());
          }
        }
        _ => done.push(pid.clone()),
      }
    }
    let mut st = self.lock();
    st.store.pending_delete.retain(|p| !done.contains(p));
    let empty = st.store.pending_delete.is_empty();
    Self::save_locked(&mut st);
    empty
  }

  // ------------------------------------------------------------ navigation

  pub fn navigate(&self, app: &AppHandle, action: &str) -> Result<(), String> {
    let st = self.lock();
    let wv = Self::active_webview_locked(app, &st).ok_or("Belum ada akun yang dibuka.")?;
    let r = match action {
      "back" => wv.eval("history.back()"),
      "forward" => wv.eval("history.forward()"),
      "reload" => wv.reload(),
      "home" => wv.navigate(Url::parse(HOME_URL).expect("home url")),
      _ => return Err("Aksi tidak dikenal.".into()),
    };
    r.map_err(|e| e.to_string())
  }

  pub fn current_url(&self, app: &AppHandle) -> Result<String, String> {
    let st = self.lock();
    let wv = Self::active_webview_locked(app, &st).ok_or("Belum ada akun yang dibuka.")?;
    wv.url().map(|u| u.to_string()).map_err(|e| e.to_string())
  }

  pub fn open_current_in_browser(&self, app: &AppHandle) -> Result<(), String> {
    let url = self.current_url(app)?;
    let parsed = Url::parse(&url).map_err(|e| e.to_string())?;
    open_in_system_browser(&parsed);
    Ok(())
  }

  // ------------------------------------------------------------- settings

  pub fn set_overlay(&self, app: &AppHandle, on: bool) {
    let mut st = self.lock();
    st.overlay = on;
    Self::apply_layout_locked(app, &st);
  }

  pub fn set_sidebar_collapsed(&self, app: &AppHandle, collapsed: bool) {
    let mut st = self.lock();
    st.store.settings.sidebar_collapsed = collapsed;
    Self::save_locked(&mut st);
    Self::apply_layout_locked(app, &st);
  }

  pub fn set_max_warm(&self, app: &AppHandle, max_warm: usize) {
    let mut st = self.lock();
    st.store.settings.max_warm = max_warm.clamp(1, store::MAX_WARM_LIMIT);
    Self::evict_locked(app, &mut st);
    Self::save_locked(&mut st);
    Self::apply_layout_locked(app, &st);
  }

  pub fn open_data_dir(&self) -> Result<(), String> {
    let dir = self.lock().paths.data_dir.clone();
    #[cfg(windows)]
    {
      std::process::Command::new("explorer")
        .arg(&dir)
        .spawn()
        .map_err(|e| e.to_string())?;
    }
    #[cfg(not(windows))]
    {
      let _ = dir;
    }
    Ok(())
  }
}

pub fn is_popup_allowed(url: &Url) -> bool {
  if url.scheme() == "about" {
    return true;
  }
  if url.scheme() != "https" {
    return false;
  }
  let Some(host) = url.host_str() else { return false };
  let host = host.to_ascii_lowercase();
  POPUP_HOST_SUFFIXES
    .iter()
    .any(|s| host == *s || host.ends_with(&format!(".{s}")))
}

/// Buka tautan http(s) di browser bawaan Windows.
pub fn open_in_system_browser(url: &Url) {
  if url.scheme() != "https" && url.scheme() != "http" {
    return;
  }
  #[cfg(windows)]
  {
    let _ = std::process::Command::new("rundll32")
      .arg("url.dll,FileProtocolHandler")
      .arg(url.as_str())
      .spawn();
  }
  #[cfg(not(windows))]
  {
    let _ = url;
  }
}

#[cfg(test)]
mod tests {
  use super::*;

  #[test]
  fn popup_rules() {
    let ok = |s: &str| is_popup_allowed(&Url::parse(s).unwrap());
    assert!(ok("https://muse.ai/login"));
    assert!(ok("https://www.facebook.com/dialog/oauth"));
    assert!(ok("https://auth.meta.com/x"));
    assert!(ok("about:blank"));
    assert!(!ok("https://evilmuse.ai/"));
    assert!(!ok("https://example.com/"));
    assert!(!ok("http://muse.ai/"));
    assert!(!ok("javascript:alert(1)"));
  }
}
