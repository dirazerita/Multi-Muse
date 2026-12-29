//! Inti Multi-Muse: daftar akun, tampilan web per akun, dan tata letak.
//!
//! Aturan penguncian: thread utama (event loop) tidak pernah mengunci
//! `Mutex` di sini. Semua perubahan dijalankan dari perintah async atau
//! tugas latar, sehingga tidak ada deadlock saat membuat/memindah webview.

use crate::conn::{ConnManager, ConnView};
use crate::quota::{self, ReadOutcome};
use crate::store::{self, Account, Paths, StoreFile};
use serde::Serialize;
use serde_json::Value;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::Duration;
use tauri::{AppHandle, Emitter, LogicalPosition, LogicalSize, Manager, Webview, WebviewUrl};
use url::Url;

pub const HOME_URL: &str = "https://muse.ai/";
pub const MAIN_WINDOW: &str = "main";
pub const MANAGER_WEBVIEW: &str = "manager";

pub const SIDEBAR_WIDTH: f64 = 280.0;
pub const SIDEBAR_COLLAPSED_WIDTH: f64 = 68.0;
/// Lajur menu ikon di paling kiri (tidak tampil di mode mini).
pub const RAIL_WIDTH: f64 = 72.0;
pub const TOPBAR_HEIGHT: f64 = 60.0;

pub const BRAND_LINE: &str = "Dibuat Oleh Harindra Darmawan · By Vibetool.Id";

/// Argumen WebView2 untuk tampilan akun yang memakai koneksi bersama.
/// Semua lalu lintas lewat proxy lokal; WebRTC tidak boleh lewat jalur lain.
fn proxy_browser_args(port: u16) -> String {
  format!(
    "--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection \
     --proxy-server=http://127.0.0.1:{port} \
     --force-webrtc-ip-handling-policy=disable_non_proxied_udp"
  )
}

/// Domain yang boleh membuka jendela pop-up di dalam sesi akun (biasanya
/// untuk proses login). Tautan lain dibuka di browser bawaan Windows.
const POPUP_HOST_SUFFIXES: &[&str] = &[
  "muse.ai",
  "openai.com",
  "login.microsoftonline.com",
  "login.live.com",
  "meta.ai",
  "meta.com",
  "facebook.com",
  "fb.com",
  "messenger.com",
  "instagram.com",
  "accounts.google.com",
  "appleid.apple.com",
];

/// Event ke panel pengelola bahwa data berubah (mis. kuota baru terbaca).
pub const STATE_EVENT: &str = "mm://state";

/// Jeda setelah webview dibuat sebelum kuota pertama dibaca.
const QUOTA_FIRST_DELAY_MS: i64 = 6_000;
/// Batas waktu menunggu hasil baca kuota.
const QUOTA_TIMEOUT_MS: i64 = 45_000;
/// Saat akun dibuka lagi, kuota dibaca ulang bila lebih tua dari ini.
const QUOTA_STALE_ON_SWITCH_MS: i64 = 120_000;
/// Jarak antara dua tampilan saat layar dibagi (tempat garis penggeser).
pub const SPLIT_GAP: f64 = 8.0;
/// Ukuran jendela mode mini.
const MINI_SIZE: (f64, f64) = (440.0, 720.0);
/// Batas salah PIN berturut-turut sebelum harus menunggu.
const PIN_MAX_TRIES: u32 = 5;
const PIN_WAIT_MS: i64 = 30_000;

struct MiniSaved {
  size: tauri::PhysicalSize<u32>,
  pos: Option<tauri::PhysicalPosition<i32>>,
  collapsed: bool,
}

#[derive(Default)]
struct QuotaJob {
  /// Sedang menunggu hasil sejak waktu ini.
  waiting_since: Option<i64>,
  last_ms: i64,
  force: bool,
  not_before: i64,
  retry_at: Option<i64>,
  /// Jumlah kegagalan berturut-turut, untuk jeda coba ulang.
  errors: u32,
  /// Terakhir kali halaman dimuat ulang karena kuota ditolak.
  reloaded_ms: i64,
}

/// Muse menjawab HTTP 409 untuk halaman yang sudah lama terbuka (dimuat
/// sebelum Muse diperbarui). Memuat ulang halaman akun memperbaikinya.
fn needs_reload(msg: &str) -> bool {
  msg.contains("HTTP 409")
}

/// Jarak minimum antar muat ulang otomatis untuk satu akun.
const QUOTA_RELOAD_GAP_MS: i64 = 10 * 60_000;

/// Jeda coba ulang setelah gagal: cepat dulu (gangguan sesaat biasanya
/// sudah hilang), lalu makin jarang.
fn error_retry_ms(errors: u32) -> i64 {
  match errors {
    0 | 1 => 20_000,
    2 => 60_000,
    3 => 120_000,
    _ => 300_000,
  }
}

struct Inner {
  paths: Paths,
  store: StoreFile,
  active_id: Option<String>,
  /// account_id -> label webview yang sedang terbuka.
  open: HashMap<String, String>,
  /// Urutan akun terbuka, yang paling baru dipakai di depan.
  mru: Vec<String>,
  overlay: bool,
  /// Halaman Beranda sedang tampil: semua tampilan akun disembunyikan.
  home: bool,
  label_counter: u64,
  notice: Option<String>,
  jobs: HashMap<String, QuotaJob>,
  /// Akun kedua yang tampil di kanan saat layar dibagi.
  split_id: Option<String>,
  /// Waktu webview tiap akun dibuat (untuk tidur otomatis).
  opened_ms: HashMap<String, i64>,
  locked: bool,
  pin_fails: u32,
  pin_wait_until: i64,
  mini: Option<MiniSaved>,
}

pub struct AppManager {
  inner: Mutex<Inner>,
  pub conn: Arc<ConnManager>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Snapshot {
  pub version: String,
  pub brand: String,
  pub accounts: Vec<Account>,
  pub active_id: Option<String>,
  pub open_ids: Vec<String>,
  pub refreshing_ids: Vec<String>,
  pub split_id: Option<String>,
  pub locked: bool,
  pub has_pin: bool,
  pub mini: bool,
  pub home: bool,
  pub cards: Vec<store::Card>,
  pub settings: store::Settings,
  pub data_dir: String,
  pub portable: bool,
  pub notice: Option<String>,
  pub conn: ConnView,
}

impl AppManager {
  pub fn new(paths: Paths) -> Arc<Self> {
    let store = store::load(&paths.store_path);
    let conn = ConnManager::new(paths.data_dir.clone());
    ConnManager::register(&conn);
    let mgr = Arc::new(Self {
      conn,
      inner: Mutex::new(Inner {
        paths,
        store,
        active_id: None,
        open: HashMap::new(),
        mru: Vec::new(),
        overlay: false,
        home: true,
        label_counter: 0,
        notice: None,
        jobs: HashMap::new(),
        split_id: None,
        opened_ms: HashMap::new(),
        locked: false,
        pin_fails: 0,
        pin_wait_until: 0,
        mini: None,
      }),
    });
    // Hapus profil yang tertunda dari sesi sebelumnya (sebelum ada webview).
    mgr.purge_pending_profiles(0);
    {
      let mut st = mgr.lock();
      st.locked = !st.store.settings.pin_hash.is_empty();
    }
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
    let mut accounts = if st.locked { Vec::new() } else { st.store.accounts.clone() };
    // Akun yang disematkan tampil di atas, sisanya mengikuti urutan pengguna.
    accounts.sort_by_key(|a| !a.pinned);
    Snapshot {
      version: env!("CARGO_PKG_VERSION").into(),
      brand: BRAND_LINE.into(),
      accounts,
      active_id: st.active_id.clone(),
      open_ids: st.mru.clone(),
      refreshing_ids: st
        .jobs
        .iter()
        .filter(|(id, j)| j.waiting_since.is_some() || (j.force && st.open.contains_key(*id)))
        .map(|(id, _)| id.clone())
        .collect(),
      split_id: st.split_id.clone(),
      locked: st.locked,
      has_pin: !st.store.settings.pin_hash.is_empty(),
      mini: st.mini.is_some(),
      home: st.home && !st.locked,
      cards: if st.locked { Vec::new() } else { st.store.cards.clone() },
      settings: store::Settings {
        pin_hash: String::new(),
        pin_salt: String::new(),
        ..st.store.settings.clone()
      },
      data_dir: st.paths.data_dir.to_string_lossy().to_string(),
      portable: st.paths.portable,
      notice: st.notice.clone(),
      conn: ConnView::default(),
    }
  }

  pub fn snapshot(&self) -> Snapshot {
    let mut snap = {
      let mut st = self.lock();
      let snap = Self::snapshot_locked(&st);
      st.notice = None;
      snap
    };
    snap.conn = self.conn.view();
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

  fn stage_rect(app: &AppHandle, collapsed: bool, mini: bool) -> (f64, f64, f64, f64) {
    let (w, h) = Self::window_logical_size(app);
    let rail = if mini { 0.0 } else { RAIL_WIDTH };
    let left = rail + if collapsed { SIDEBAR_COLLAPSED_WIDTH } else { SIDEBAR_WIDTH };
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
    let (x, y, sw, sh) = Self::stage_rect(app, st.store.settings.sidebar_collapsed, st.mini.is_some());
    let split = st
      .split_id
      .as_ref()
      .filter(|id| st.open.contains_key(*id) && st.active_id.as_ref() != Some(*id));
    let (left_w, right_x, right_w) = match split {
      Some(_) => {
        let lw = ((sw - SPLIT_GAP) * st.store.settings.split_ratio).round().max(120.0);
        (lw, x + lw + SPLIT_GAP, (sw - lw - SPLIT_GAP).max(120.0))
      }
      None => (sw, 0.0, 0.0),
    };
    for (acc_id, label) in st.open.iter() {
      let Some(wv) = app.get_webview(label) else { continue };
      let rect = if st.overlay || st.locked || st.home {
        None
      } else if st.active_id.as_deref() == Some(acc_id.as_str()) {
        Some((x, left_w))
      } else if split == Some(acc_id) {
        Some((right_x, right_w))
      } else {
        None
      };
      match rect {
        Some((rx, rw)) => {
          let _ = wv.set_bounds(tauri::Rect {
            position: LogicalPosition::new(rx, y).into(),
            size: LogicalSize::new(rw, sh).into(),
          });
          let _ = wv.show();
        }
        None => {
          let _ = wv.hide();
        }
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

  pub fn add_account(&self, label: &str, note: &str, color: &str, url: &str, group: &str) -> Result<String, String> {
    let url = if url.trim().is_empty() {
      store::DEFAULT_SITE.to_string()
    } else {
      store::normalize_site_url(url).ok_or("Alamat situs harus diawali https:// dan berisi nama situs yang sah.")?
    };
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
      note: store::clamp_note(note),
      color,
      pinned: false,
      created_ms: now,
      last_used_ms: 0,
      quota: None,
      url,
      group: store::clamp_text(group, 30),
    };
    let id = acc.id.clone();
    let mut st = self.lock();
    st.store.accounts.push(acc);
    Self::save_locked(&mut st);
    Ok(id)
  }

  /// Ubah catatan satu akun saja (kosong = hapus catatan).
  pub fn set_note(&self, id: &str, note: &str) -> Result<(), String> {
    let mut st = self.lock();
    let acc = st
      .store
      .accounts
      .iter_mut()
      .find(|a| a.id == id)
      .ok_or("Akun tidak ditemukan.")?;
    acc.note = store::clamp_note(note);
    Self::save_locked(&mut st);
    Ok(())
  }

  #[allow(clippy::too_many_arguments)]
  pub fn update_account(
    &self,
    id: &str,
    label: &str,
    note: &str,
    color: &str,
    pinned: bool,
    url: Option<&str>,
    group: Option<&str>,
    app: &AppHandle,
  ) -> Result<(), String> {
    let label = store::clamp_text(label, 60);
    if label.is_empty() {
      return Err("Nama akun wajib diisi.".into());
    }
    let new_url = match url {
      Some(u) if !u.trim().is_empty() => Some(
        store::normalize_site_url(u).ok_or("Alamat situs harus diawali https:// dan berisi nama situs yang sah.")?,
      ),
      Some(_) => Some(store::DEFAULT_SITE.to_string()),
      None => None,
    };
    let mut st = self.lock();
    let acc = st
      .store
      .accounts
      .iter_mut()
      .find(|a| a.id == id)
      .ok_or("Akun tidak ditemukan.")?;
    acc.label = label;
    acc.note = store::clamp_note(note);
    if store::is_valid_color(color) {
      acc.color = color.to_string();
    }
    acc.pinned = pinned;
    if let Some(g) = group {
      acc.group = store::clamp_text(g, 30);
    }
    let mut site_changed = None;
    if let Some(u) = new_url {
      if u != acc.url {
        acc.url = u.clone();
        if !store::is_muse_url(&u) {
          acc.quota = None;
        }
        site_changed = Some(u);
      }
    }
    if let Some(u) = site_changed {
      // Pindahkan tampilan yang terbuka ke situs baru dan atur ulang kuota.
      if let Some(label) = st.open.get(id).cloned() {
        if let (Some(wv), Ok(parsed)) = (app.get_webview(&label), Url::parse(&u)) {
          let _ = wv.navigate(parsed);
        }
        if store::is_muse_url(&u) {
          st.jobs.insert(
            id.to_string(),
            QuotaJob { force: true, not_before: store::now_ms() + QUOTA_FIRST_DELAY_MS, ..Default::default() },
          );
        } else {
          st.jobs.remove(id);
        }
      }
    }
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

  /// Buat webview terisolasi untuk akun (tersembunyi dulu).
  fn create_webview_locked(app: &AppHandle, st: &mut Inner, acc: &Account, proxy_port: Option<u16>) -> Result<(), String> {
    let profile_dir = st
      .paths
      .profile_dir(&acc.profile_id)
      .ok_or("Folder profil tidak sah.")?;
    std::fs::create_dir_all(&profile_dir).map_err(|e| format!("Gagal membuat folder profil: {e}"))?;
    st.label_counter += 1;
    let label = format!("acc-{}", st.label_counter);
    let (x, y, w, h) = Self::stage_rect(app, st.store.settings.sidebar_collapsed, st.mini.is_some());
    let main = app
      .get_window(MAIN_WINDOW)
      .ok_or("Jendela utama tidak ditemukan.")?;
    let site = Url::parse(&acc.url).unwrap_or_else(|_| Url::parse(HOME_URL).expect("home url"));
    let site_host = site.host_str().unwrap_or("").to_ascii_lowercase();
    let mut builder = tauri::webview::WebviewBuilder::new(label.clone(), WebviewUrl::External(site))
    .data_directory(profile_dir);
    if let Some(port) = proxy_port {
      builder = builder.additional_browser_args(&proxy_browser_args(port));
    }
    let builder = builder
    .on_new_window(move |url, _features| {
      if is_popup_allowed(&url) || is_same_site(&url, &site_host) {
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
    st.open.insert(acc.id.clone(), label);
    let now = store::now_ms();
    st.opened_ms.insert(acc.id.clone(), now);
    if store::is_muse_url(&acc.url) {
      st.jobs.insert(
        acc.id.clone(),
        QuotaJob {
          force: true,
          not_before: now + QUOTA_FIRST_DELAY_MS,
          ..Default::default()
        },
      );
    }
    Ok(())
  }

  fn find_account(st: &Inner, id: &str) -> Result<Account, String> {
    st.store
      .accounts
      .iter()
      .find(|a| a.id == id)
      .cloned()
      .ok_or_else(|| "Akun tidak ditemukan.".to_string())
  }

  /// Tampilkan akun. Membuat webview terisolasi bila belum terbuka.
  pub fn switch_account(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
    self.switch_inner(app, id, true)
  }

  /// Buka akun terakhir saat aplikasi mulai, tanpa meninggalkan Beranda.
  /// Halamannya sudah dimuat di latar, jadi sekali klik langsung tampil.
  pub fn open_in_background(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
    self.switch_inner(app, id, false)
  }

  fn switch_inner(self: &Arc<Self>, app: &AppHandle, id: &str, show: bool) -> Result<(), String> {
    let mut st = self.lock();
    if st.locked {
      return Err("Multi-Muse sedang dikunci.".into());
    }
    let acc = Self::find_account(&st, id)?;
    // Memilih akun yang sedang di kanan layar bagi = tukar posisi.
    if st.split_id.as_deref() == Some(id) {
      st.split_id = st.active_id.clone();
    }
    if !st.open.contains_key(id) {
      Self::create_webview_locked(app, &mut st, &acc, self.conn.proxy_port())?;
    } else {
      let now = store::now_ms();
      if let Some(job) = st.jobs.get_mut(id) {
        if job.waiting_since.is_none() && now - job.last_ms > QUOTA_STALE_ON_SWITCH_MS {
          job.force = true;
        }
      }
    }

    st.mru.retain(|x| x != id);
    st.mru.insert(0, id.to_string());
    st.active_id = Some(id.to_string());
    st.overlay = false;
    if show {
      st.home = false;
    }
    if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == id) {
      a.last_used_ms = store::now_ms();
    }
    st.store.last_active_id = Some(id.to_string());
    Self::evict_locked(app, &mut st);
    Self::save_locked(&mut st);
    Self::apply_layout_locked(app, &st);
    if !st.home {
      if let Some(wv) = Self::active_webview_locked(app, &st) {
        let _ = wv.set_focus();
      }
    }
    Ok(())
  }

  /// Akun yang sedang tampil di layar (kiri atau kanan).
  fn is_visible_locked(st: &Inner, id: &str) -> bool {
    st.active_id.as_deref() == Some(id) || st.split_id.as_deref() == Some(id)
  }

  /// Muat ulang halaman akun lalu baca kuotanya lagi setelah halaman siap.
  fn reload_for_quota_locked(app: &AppHandle, st: &mut Inner, id: &str, now: i64) -> bool {
    let Some(label) = st.open.get(id).cloned() else { return false };
    let Some(wv) = app.get_webview(&label) else { return false };
    if wv.reload().is_err() {
      return false;
    }
    if let Some(job) = st.jobs.get_mut(id) {
      job.reloaded_ms = now;
      job.waiting_since = None;
      job.retry_at = None;
      job.force = true;
      job.not_before = now + QUOTA_FIRST_DELAY_MS;
    }
    true
  }

  /// Kuota akun ini terakhir ditolak karena halamannya usang.
  fn quota_stale_locked(st: &Inner, id: &str) -> bool {
    st.store
      .accounts
      .iter()
      .find(|a| a.id == id)
      .and_then(|a| a.quota.as_ref())
      .is_some_and(|q| q.status == "error" && needs_reload(&q.message))
  }

  /// Minta pembaruan kuota. Tanpa id: semua akun yang sedang terbuka.
  /// Dengan id untuk akun yang tertutup: akun dimuat di latar (tidak
  /// ditampilkan) supaya kuotanya bisa dibaca.
  pub fn refresh_quota(&self, app: &AppHandle, id: Option<&str>) -> Result<(), String> {
    let mut st = self.lock();
    let now = store::now_ms();
    match id {
      None => {
        // Halaman usang yang tidak sedang tampil langsung dimuat ulang.
        let stale: Vec<String> = st
          .open
          .keys()
          .filter(|a| !Self::is_visible_locked(&st, a) && Self::quota_stale_locked(&st, a))
          .cloned()
          .collect();
        for a in &stale {
          Self::reload_for_quota_locked(app, &mut st, a, now);
        }
        for job in st.jobs.values_mut() {
          if job.waiting_since.is_none() {
            job.force = true;
            job.retry_at = None;
          }
        }
      }
      Some(id) => {
        let acc = Self::find_account(&st, id)?;
        if !store::is_muse_url(&acc.url) {
          return Err("Kuota hanya tersedia untuk akun muse.ai.".into());
        }
        if !st.open.contains_key(id) {
          Self::create_webview_locked(app, &mut st, &acc, self.conn.proxy_port())?;
          let pos = st.mru.len().min(1);
          st.mru.insert(pos, id.to_string());
          Self::evict_except_locked(app, &mut st, Some(id));
          Self::apply_layout_locked(app, &st);
        } else if Self::quota_stale_locked(&st, id) {
          // Ditekan sendiri oleh pengguna: muat ulang walau sedang tampil.
          Self::reload_for_quota_locked(app, &mut st, id, now);
        } else if let Some(job) = st.jobs.get_mut(id) {
          if job.waiting_since.is_none() {
            job.force = true;
            job.retry_at = None;
          }
        }
      }
    }
    Ok(())
  }

  /// Satu putaran pembaruan kuota. Dipanggil berkala dari tugas latar.
  pub async fn quota_tick(&self, app: &AppHandle) {
    let now = store::now_ms();
    let mut triggers: Vec<String> = Vec::new();
    let mut reads: Vec<(String, String, i64)> = Vec::new();
    let mut changed = false;
    {
      let mut st = self.lock();
      let minutes = st.store.settings.quota_refresh_minutes;
      let interval = if minutes == 0 { i64::MAX } else { minutes as i64 * 60_000 };
      let open: Vec<(String, String)> = st.open.iter().map(|(a, l)| (a.clone(), l.clone())).collect();
      for (acc_id, label) in open {
        let Some(job) = st.jobs.get_mut(&acc_id) else { continue };
        if let Some(since) = job.waiting_since {
          if now - since > QUOTA_TIMEOUT_MS {
            job.waiting_since = None;
            job.last_ms = now;
            job.retry_at = Some(now + 15_000);
            changed = true;
          } else if now - since >= 2_500 {
            reads.push((acc_id, label, since));
          }
          continue;
        }
        if now < job.not_before {
          continue;
        }
        let due = job.force
          || job.retry_at.is_some_and(|r| now >= r)
          || (interval != i64::MAX && now.saturating_sub(job.last_ms) >= interval);
        if due {
          job.force = false;
          job.retry_at = None;
          job.waiting_since = Some(now);
          triggers.push(label);
          changed = true;
        }
      }
    }

    for label in &triggers {
      if let Some(wv) = app.get_webview(label) {
        let _ = wv.eval(quota::TRIGGER_JS);
      }
    }

    for (acc_id, label, since) in reads {
      let Some(wv) = app.get_webview(&label) else { continue };
      let Some(raw) = eval_json(&wv, quota::READ_JS).await else { continue };
      let outcome = quota::parse_read(&raw, since, store::now_ms());
      let mut st = self.lock();
      if !st.open.contains_key(&acc_id) {
        continue;
      }
      let now = store::now_ms();
      let finish = |st: &mut Inner, retry: Option<i64>, failed: bool| {
        if let Some(job) = st.jobs.get_mut(&acc_id) {
          job.waiting_since = None;
          job.last_ms = now;
          job.errors = if failed { job.errors.saturating_add(1) } else { 0 };
          job.retry_at = if failed { Some(now + error_retry_ms(job.errors)) } else { retry };
        }
      };
      match outcome {
        ReadOutcome::Pending => continue,
        ReadOutcome::NotReady => {
          if let Some(job) = st.jobs.get_mut(&acc_id) {
            job.waiting_since = None;
            job.not_before = now + 4_000;
            job.force = true;
          }
        }
        ReadOutcome::Ok(q) => {
          finish(&mut st, None, false);
          if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == acc_id) {
            a.quota = Some(q);
          }
          Self::save_locked(&mut st);
        }
        ReadOutcome::Login => {
          // Coba lagi lebih cepat: pengguna mungkin sedang login.
          finish(&mut st, Some(now + 60_000), false);
          if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == acc_id) {
            let mut q = a.quota.clone().unwrap_or_default();
            q.status = "login".into();
            q.message.clear();
            q.checked_ms = now;
            a.quota = Some(q);
          }
          Self::save_locked(&mut st);
        }
        ReadOutcome::Error(msg) => {
          finish(&mut st, None, true);
          let reload = needs_reload(&msg)
            && !Self::is_visible_locked(&st, &acc_id)
            && st.jobs.get(&acc_id).is_some_and(|j| now - j.reloaded_ms > QUOTA_RELOAD_GAP_MS)
            && Self::reload_for_quota_locked(app, &mut st, &acc_id, now);
          let errors = st.jobs.get(&acc_id).map_or(1, |j| j.errors);
          if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == acc_id) {
            let mut q = a.quota.clone().unwrap_or_default();
            // Kegagalan pertama setelah data terbaca baik tidak ditandai merah:
            // biasanya gangguan sesaat dan dicoba lagi 20 detik kemudian.
            if !(reload || (errors < 2 && q.status == "ok")) {
              q.status = "error".into();
              q.message = msg;
            }
            q.checked_ms = now;
            a.quota = Some(q);
          }
          Self::save_locked(&mut st);
        }
      }
      changed = true;
    }

    if changed {
      let _ = app.emit_to(MANAGER_WEBVIEW, STATE_EVENT, ());
    }
  }

  pub fn set_quota_interval(&self, minutes: u32) {
    let mut st = self.lock();
    st.store.settings.quota_refresh_minutes = if store::QUOTA_REFRESH_CHOICES.contains(&minutes) {
      minutes
    } else {
      store::DEFAULT_QUOTA_REFRESH_MINUTES
    };
    Self::save_locked(&mut st);
  }

  /// Tutup akun yang paling lama tidak dipakai bila melebihi batas memori.
  fn evict_locked(app: &AppHandle, st: &mut Inner) {
    Self::evict_except_locked(app, st, None);
  }

  /// Seperti `evict_locked`, tetapi `keep` (akun yang sedang dimuat di
  /// latar untuk membaca kuota) tidak ikut ditutup.
  fn evict_except_locked(app: &AppHandle, st: &mut Inner, keep: Option<&str>) {
    let max = st.store.settings.max_warm.clamp(1, store::MAX_WARM_LIMIT);
    let limit = if keep.is_some() { max + 1 } else { max };
    while st.mru.len() > limit {
      let Some(victim) = st
        .mru
        .iter()
        .rev()
        .find(|id| {
          st.active_id.as_deref() != Some(id.as_str())
            && st.split_id.as_deref() != Some(id.as_str())
            && keep != Some(id.as_str())
        })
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
    st.jobs.remove(id);
    st.opened_ms.remove(id);
    if st.split_id.as_deref() == Some(id) {
      st.split_id = None;
    }
    if st.active_id.as_deref() == Some(id) {
      st.active_id = None;
    }
  }

  /// Koneksi dinyalakan/dimatikan: tampilan akun dibuat ulang dengan atau
  /// tanpa proxy (pengaturan proxy WebView2 hanya bisa diatur saat dibuat).
  pub fn apply_proxy_change(self: &Arc<Self>, app: &AppHandle) {
    let (active, split) = {
      let mut st = self.lock();
      let active = st.active_id.clone();
      let split = st.split_id.clone();
      let ids: Vec<String> = st.open.keys().cloned().collect();
      for id in ids {
        Self::close_webview_locked(app, &mut st, &id);
      }
      Self::apply_layout_locked(app, &st);
      (active, split)
    };
    let _ = app.emit_to(MANAGER_WEBVIEW, STATE_EVENT, ());
    let me = Arc::clone(self);
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
      // Proses browser lama perlu sesaat untuk berhenti sebelum folder
      // profil yang sama bisa dibuka dengan pengaturan baru.
      if let Some(id) = active {
        for _ in 0..12 {
          tokio::time::sleep(Duration::from_millis(700)).await;
          if me.is_locked() || me.switch_account(&app, &id).is_ok() {
            break;
          }
        }
      }
      if let Some(id) = split {
        for _ in 0..12 {
          tokio::time::sleep(Duration::from_millis(700)).await;
          if me.is_locked() || me.set_split(&app, Some(&id)).is_ok() {
            break;
          }
        }
      }
      let _ = app.emit_to(MANAGER_WEBVIEW, STATE_EVENT, ());
    });
  }

  /// Muat ulang semua halaman akun yang terbuka (setelah koneksi siap).
  pub fn reload_open(&self, app: &AppHandle) {
    let st = self.lock();
    for label in st.open.values() {
      if let Some(wv) = app.get_webview(label) {
        let _ = wv.eval("location.reload()");
      }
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
        acc.quota = None;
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
    let home = st
      .active_id
      .as_ref()
      .and_then(|id| st.store.accounts.iter().find(|a| &a.id == id))
      .and_then(|a| Url::parse(&a.url).ok())
      .unwrap_or_else(|| Url::parse(HOME_URL).expect("home url"));
    let r = match action {
      "back" => wv.eval("history.back()"),
      "forward" => wv.eval("history.forward()"),
      "reload" => wv.reload(),
      "home" => wv.navigate(home),
      _ => return Err("Aksi tidak dikenal.".into()),
    };
    r.map_err(|e| e.to_string())
  }

  pub fn current_url(&self, app: &AppHandle) -> Result<String, String> {
    let st = self.lock();
    if st.locked {
      return Err("Multi-Muse sedang dikunci.".into());
    }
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

  /// Pindah antara halaman Beranda dan tampilan akun.
  pub fn set_home(&self, app: &AppHandle, on: bool) {
    let mut st = self.lock();
    st.home = on;
    Self::apply_layout_locked(app, &st);
    if !on {
      if let Some(wv) = Self::active_webview_locked(app, &st) {
        let _ = wv.set_focus();
      }
    }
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

  // ------------------------------------------------------------- layar bagi

  /// Tampilkan akun lain di kanan layar (atau `None` untuk menutup).
  pub fn set_split(&self, app: &AppHandle, id: Option<&str>) -> Result<(), String> {
    let mut st = self.lock();
    if st.locked {
      return Err("Multi-Muse sedang dikunci.".into());
    }
    match id {
      None => st.split_id = None,
      Some(id) => {
        if st.active_id.is_none() {
          return Err("Buka satu akun dulu, lalu pilih akun kedua.".into());
        }
        if st.active_id.as_deref() == Some(id) {
          return Err("Pilih akun yang berbeda untuk sisi kanan.".into());
        }
        let acc = Self::find_account(&st, id)?;
        if !st.open.contains_key(id) {
          Self::create_webview_locked(app, &mut st, &acc, self.conn.proxy_port())?;
        }
        st.mru.retain(|x| x != id);
        let pos = st.mru.len().min(1);
        st.mru.insert(pos, id.to_string());
        st.split_id = Some(id.to_string());
        if let Some(a) = st.store.accounts.iter_mut().find(|a| a.id == id) {
          a.last_used_ms = store::now_ms();
        }
        Self::evict_locked(app, &mut st);
      }
    }
    Self::apply_layout_locked(app, &st);
    Ok(())
  }

  pub fn set_split_ratio(&self, app: &AppHandle, ratio: f64, save: bool) {
    let mut st = self.lock();
    if !ratio.is_finite() {
      return;
    }
    st.store.settings.split_ratio = ratio.clamp(0.25, 0.75);
    if save {
      Self::save_locked(&mut st);
    }
    Self::apply_layout_locked(app, &st);
  }

  pub fn swap_split(&self, app: &AppHandle) {
    let mut st = self.lock();
    if let (Some(a), Some(b)) = (st.active_id.clone(), st.split_id.clone()) {
      st.active_id = Some(b.clone());
      st.split_id = Some(a);
      st.store.last_active_id = Some(b);
      Self::save_locked(&mut st);
      Self::apply_layout_locked(app, &st);
    }
  }

  /// Tutup semua tampilan akun dalam satu grup (sesi login tetap ada).
  /// Ganti nama grup untuk semua anggotanya. Nama baru kosong = hapus grup
  /// (akun tetap ada, hanya keluar dari grup).
  pub fn rename_group(&self, old: &str, new: &str) -> Result<(), String> {
    let old = store::clamp_text(old, 30);
    if old.is_empty() {
      return Err("Nama grup lama kosong.".into());
    }
    let new = store::clamp_text(new, 30);
    let mut st = self.lock();
    let mut n = 0;
    for a in st.store.accounts.iter_mut().filter(|a| a.group == old) {
      a.group = new.clone();
      n += 1;
    }
    if n == 0 {
      return Err("Grup tidak ditemukan.".into());
    }
    Self::save_locked(&mut st);
    Ok(())
  }

  /// Atur anggota grup: akun di [ids] masuk grup, anggota lama yang tidak
  /// dipilih dikeluarkan dari grup itu.
  pub fn set_group_members(&self, group: &str, ids: &[String]) -> Result<(), String> {
    let group = store::clamp_text(group, 30);
    if group.is_empty() {
      return Err("Nama grup wajib diisi.".into());
    }
    let mut st = self.lock();
    for a in st.store.accounts.iter_mut() {
      if ids.iter().any(|id| id == &a.id) {
        a.group = group.clone();
      } else if a.group == group {
        a.group.clear();
      }
    }
    Self::save_locked(&mut st);
    Ok(())
  }

  pub fn hibernate_group(&self, app: &AppHandle, group: &str) {
    let mut st = self.lock();
    let ids: Vec<String> = st
      .store
      .accounts
      .iter()
      .filter(|a| a.group == group && st.open.contains_key(&a.id))
      .map(|a| a.id.clone())
      .collect();
    for id in ids {
      Self::close_webview_locked(app, &mut st, &id);
    }
    Self::apply_layout_locked(app, &st);
  }

  /// Tidurkan akun yang lama tidak dipakai (bila diaktifkan di pengaturan).
  pub fn hibernate_tick(&self, app: &AppHandle) -> bool {
    let mut st = self.lock();
    let minutes = st.store.settings.hibernate_minutes;
    if minutes == 0 {
      return false;
    }
    let limit = minutes as i64 * 60_000;
    let now = store::now_ms();
    let victims: Vec<String> = st
      .open
      .keys()
      .filter(|id| st.active_id.as_ref() != Some(*id) && st.split_id.as_ref() != Some(*id))
      .filter(|id| {
        st.jobs
          .get(*id)
          .is_none_or(|j| j.waiting_since.is_none() && !j.force)
      })
      .filter(|id| {
        let used = st.store.accounts.iter().find(|a| &a.id == *id).map(|a| a.last_used_ms).unwrap_or(0);
        let opened = st.opened_ms.get(*id).copied().unwrap_or(0);
        now - used.max(opened) > limit
      })
      .cloned()
      .collect();
    if victims.is_empty() {
      return false;
    }
    for id in victims {
      Self::close_webview_locked(app, &mut st, &id);
    }
    Self::apply_layout_locked(app, &st);
    true
  }

  pub fn set_hibernate(&self, minutes: u32) {
    let mut st = self.lock();
    st.store.settings.hibernate_minutes = if store::HIBERNATE_CHOICES.contains(&minutes) { minutes } else { 0 };
    Self::save_locked(&mut st);
  }

  pub fn set_theme(&self, theme: &str) {
    let mut st = self.lock();
    st.store.settings.theme = if theme == "light" { "light".into() } else { "dark".into() };
    Self::save_locked(&mut st);
  }

  // ---------------------------------------------------------------- kunci PIN

  pub fn is_locked(&self) -> bool {
    self.lock().locked
  }

  fn hash_pin(salt: &str, pin: &str) -> String {
    use sha2::{Digest, Sha256};
    let mut h = Sha256::new();
    h.update(salt.as_bytes());
    h.update(b":");
    h.update(pin.as_bytes());
    h.finalize().iter().map(|b| format!("{b:02x}")).collect()
  }

  fn valid_pin(pin: &str) -> bool {
    (4..=12).contains(&pin.len()) && pin.chars().all(|c| c.is_ascii_digit())
  }

  /// Pasang, ganti atau hapus PIN. PIN lama wajib bila sudah ada.
  pub fn set_pin(&self, old: &str, new_pin: Option<&str>) -> Result<(), String> {
    let mut st = self.lock();
    let s = &st.store.settings;
    if !s.pin_hash.is_empty() && Self::hash_pin(&s.pin_salt, old) != s.pin_hash {
      return Err("PIN lama salah.".into());
    }
    match new_pin {
      Some(p) => {
        if !Self::valid_pin(p) {
          return Err("PIN harus 4 sampai 12 angka.".into());
        }
        let salt = store::new_id();
        st.store.settings.pin_hash = Self::hash_pin(&salt, p);
        st.store.settings.pin_salt = salt;
      }
      None => {
        st.store.settings.pin_hash.clear();
        st.store.settings.pin_salt.clear();
      }
    }
    Self::save_locked(&mut st);
    Ok(())
  }

  pub fn lock_now(&self, app: &AppHandle) -> Result<(), String> {
    let mut st = self.lock();
    if st.store.settings.pin_hash.is_empty() {
      return Err("Pasang PIN dulu di Pengaturan.".into());
    }
    st.locked = true;
    Self::apply_layout_locked(app, &st);
    Ok(())
  }

  pub fn unlock(&self, app: &AppHandle, pin: &str) -> Result<(), String> {
    let mut st = self.lock();
    let now = store::now_ms();
    if now < st.pin_wait_until {
      let secs = (st.pin_wait_until - now) / 1000 + 1;
      return Err(format!("Terlalu banyak percobaan. Coba lagi dalam {secs} detik."));
    }
    let ok = !st.store.settings.pin_hash.is_empty()
      && Self::hash_pin(&st.store.settings.pin_salt, pin) == st.store.settings.pin_hash;
    if !ok {
      st.pin_fails += 1;
      if st.pin_fails >= PIN_MAX_TRIES {
        st.pin_fails = 0;
        st.pin_wait_until = now + PIN_WAIT_MS;
      }
      return Err("PIN salah.".into());
    }
    st.pin_fails = 0;
    st.locked = false;
    Self::apply_layout_locked(app, &st);
    Ok(())
  }

  // ----------------------------------------------------------- kartu konteks

  pub fn save_card(&self, id: Option<&str>, title: &str, text: &str) -> Result<String, String> {
    let title = store::clamp_text(title, 60);
    let text = store::clamp_multiline(text, 8000);
    if title.is_empty() || text.is_empty() {
      return Err("Judul dan isi kartu wajib diisi.".into());
    }
    let mut st = self.lock();
    let id = match id {
      Some(id) => {
        let c = st.store.cards.iter_mut().find(|c| c.id == id).ok_or("Kartu tidak ditemukan.")?;
        c.title = title;
        c.text = text;
        id.to_string()
      }
      None => {
        if st.store.cards.len() >= 200 {
          return Err("Maksimal 200 kartu.".into());
        }
        let id = store::new_id();
        st.store.cards.push(store::Card { id: id.clone(), title, text });
        id
      }
    };
    Self::save_locked(&mut st);
    Ok(id)
  }

  pub fn delete_card(&self, id: &str) {
    let mut st = self.lock();
    st.store.cards.retain(|c| c.id != id);
    Self::save_locked(&mut st);
  }

  // --------------------------------------------------- isi teks / siaran prompt

  /// Isi teks ke kolom chat beberapa akun sekaligus. Akun yang belum
  /// terbuka dimuat di latar. `send` hanya bila pengguna memintanya.
  /// Mengembalikan jumlah akun yang berhasil dan daftar nama yang gagal.
  pub async fn insert_text(
    self: &Arc<Self>,
    app: &AppHandle,
    ids: Vec<String>,
    text: String,
    send: bool,
  ) -> Result<(usize, Vec<String>), String> {
    let text = store::clamp_multiline(&text, 8000);
    if text.is_empty() {
      return Err("Teks masih kosong.".into());
    }
    if ids.is_empty() {
      return Err("Pilih minimal satu akun.".into());
    }
    if ids.len() > 12 {
      return Err("Maksimal 12 akun sekaligus.".into());
    }
    let mut targets: Vec<(String, String)> = Vec::new();
    {
      let mut st = self.lock();
      if st.locked {
        return Err("Multi-Muse sedang dikunci.".into());
      }
      for id in &ids {
        let acc = Self::find_account(&st, id)?;
        if !st.open.contains_key(id) {
          Self::create_webview_locked(app, &mut st, &acc, self.conn.proxy_port())?;
          let pos = st.mru.len().min(1);
          st.mru.insert(pos, id.clone());
        }
        targets.push((st.open.get(id).cloned().unwrap_or_default(), acc.label.clone()));
      }
      // Jangan tutup akun tujuan selama teks belum terisi.
      let max = st.store.settings.max_warm.clamp(1, store::MAX_WARM_LIMIT).max(ids.len() + 1);
      while st.mru.len() > max {
        let Some(victim) = st
          .mru
          .iter()
          .rev()
          .find(|x| !ids.contains(x) && st.active_id.as_ref() != Some(*x) && st.split_id.as_ref() != Some(*x))
          .cloned()
        else {
          break;
        };
        Self::close_webview_locked(app, &mut st, &victim);
      }
      Self::apply_layout_locked(app, &st);
    }
    let script = crate::inject::insert_script(&text, send);
    let mut handles = Vec::new();
    for (i, (label, name)) in targets.into_iter().enumerate() {
      let app = app.clone();
      let script = script.clone();
      handles.push(tauri::async_runtime::spawn(async move {
        // Beri jeda kecil antarakun bila mengirim, supaya tidak serentak.
        if send {
          tokio::time::sleep(Duration::from_millis(1500 * i as u64)).await;
        }
        let deadline = store::now_ms() + 30_000;
        loop {
          if let Some(wv) = app.get_webview(&label) {
            if let Some(v) = eval_json(&wv, &script).await {
              match v.get("state").and_then(Value::as_str) {
                Some("done") => return (name, true),
                Some("error") => return (name, false),
                _ => {}
              }
            }
          } else {
            return (name, false);
          }
          if store::now_ms() > deadline {
            return (name, false);
          }
          tokio::time::sleep(Duration::from_millis(1500)).await;
        }
      }));
    }
    let mut ok = 0;
    let mut failed = Vec::new();
    for h in handles {
      match h.await {
        Ok((_, true)) => ok += 1,
        Ok((name, false)) => failed.push(name),
        Err(_) => failed.push("?".into()),
      }
    }
    Ok((ok, failed))
  }

  // ------------------------------------------------------- cadangan & pulihkan

  /// Simpan daftar akun, kartu dan pengaturan (tanpa data login dan PIN)
  /// ke folder `backups` di folder data, lalu buka foldernya.
  pub fn export_backup(&self) -> Result<String, String> {
    let st = self.lock();
    let accounts: Vec<Value> = st
      .store
      .accounts
      .iter()
      .map(|a| {
        serde_json::json!({
          "label": a.label, "note": a.note, "color": a.color, "pinned": a.pinned,
          "url": a.url, "group": a.group,
          "quota": a.quota.as_ref().filter(|q| q.updated_ms > 0).map(|q| serde_json::json!({
            "planLabel": q.plan_label, "planUsedPercent": q.plan_used_percent,
            "resetsAtMs": q.resets_at_ms, "extraValue": q.extra_value,
            "extraLeft": q.extra_left, "updatedMs": q.updated_ms
          })),
        })
      })
      .collect();
    let cards: Vec<Value> = st
      .store
      .cards
      .iter()
      .map(|c| serde_json::json!({ "title": c.title, "text": c.text }))
      .collect();
    let doc = serde_json::json!({
      "app": "multi-muse",
      "format": 1,
      "exportedMs": store::now_ms(),
      "accounts": accounts,
      "cards": cards,
    });
    let dir = st.paths.data_dir.join("backups");
    std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    let name = format!("multi-muse-cadangan-{}.json", store::now_ms());
    let path = dir.join(&name);
    let body = serde_json::to_string_pretty(&doc).map_err(|e| e.to_string())?;
    std::fs::write(&path, body).map_err(|e| format!("Gagal menulis cadangan: {e}"))?;
    #[cfg(windows)]
    {
      let _ = std::process::Command::new("explorer").arg(&dir).spawn();
    }
    Ok(path.to_string_lossy().to_string())
  }

  /// Tambahkan akun dan kartu dari file cadangan. Akun baru selalu dibuat
  /// dengan profil kosong (login dilakukan lagi).
  pub fn import_backup(&self, json: &str) -> Result<(usize, usize), String> {
    if json.len() > 5_000_000 {
      return Err("File cadangan terlalu besar.".into());
    }
    let v: Value = serde_json::from_str(json).map_err(|_| "File bukan cadangan Multi-Muse yang sah.")?;
    if v.get("app").and_then(Value::as_str) != Some("multi-muse") {
      return Err("File bukan cadangan Multi-Muse.".into());
    }
    let mut st = self.lock();
    let mut n_acc = 0;
    let now = store::now_ms();
    for a in v.get("accounts").and_then(Value::as_array).into_iter().flatten().take(500) {
      let label = store::clamp_text(a.get("label").and_then(Value::as_str).unwrap_or(""), 60);
      if label.is_empty() {
        continue;
      }
      let color = a.get("color").and_then(Value::as_str).filter(|c| store::is_valid_color(c));
      let url = a.get("url").and_then(Value::as_str).and_then(store::normalize_site_url);
      st.store.accounts.push(Account {
        id: store::new_id(),
        profile_id: store::new_id(),
        label,
        note: store::clamp_note(a.get("note").and_then(Value::as_str).unwrap_or("")),
        color: color.map(str::to_string).unwrap_or_else(|| Account::default().color),
        pinned: a.get("pinned").and_then(Value::as_bool).unwrap_or(false),
        created_ms: now,
        last_used_ms: 0,
        quota: None,
        url: url.unwrap_or_else(|| store::DEFAULT_SITE.into()),
        group: store::clamp_text(a.get("group").and_then(Value::as_str).unwrap_or(""), 30),
      });
      n_acc += 1;
    }
    let mut n_cards = 0;
    for c in v.get("cards").and_then(Value::as_array).into_iter().flatten().take(200) {
      if st.store.cards.len() >= 200 {
        break;
      }
      let title = store::clamp_text(c.get("title").and_then(Value::as_str).unwrap_or(""), 60);
      let text = store::clamp_multiline(c.get("text").and_then(Value::as_str).unwrap_or(""), 8000);
      if title.is_empty() || text.is_empty() {
        continue;
      }
      st.store.cards.push(store::Card { id: store::new_id(), title, text });
      n_cards += 1;
    }
    Self::save_locked(&mut st);
    Ok((n_acc, n_cards))
  }

  // ----------------------------------------------------------------- mode mini

  /// Jendela kecil yang selalu di atas. Ukuran semula dipulihkan saat keluar.
  pub fn set_mini(&self, app: &AppHandle, on: bool) -> Result<(), String> {
    let window = app.get_window(MAIN_WINDOW).ok_or("Jendela utama tidak ditemukan.")?;
    let mut st = self.lock();
    if on && st.mini.is_none() {
      let size = window.inner_size().map_err(|e| e.to_string())?;
      let pos = window.outer_position().ok();
      st.mini = Some(MiniSaved { size, pos, collapsed: st.store.settings.sidebar_collapsed });
      st.store.settings.sidebar_collapsed = true;
      st.home = false;
      let _ = window.unmaximize();
      let _ = window.set_min_size(Some(LogicalSize::new(360.0, 480.0)));
      let _ = window.set_size(LogicalSize::new(MINI_SIZE.0, MINI_SIZE.1));
      let _ = window.set_always_on_top(true);
    } else if !on {
      if let Some(saved) = st.mini.take() {
        st.store.settings.sidebar_collapsed = saved.collapsed;
        let _ = window.set_always_on_top(false);
        let _ = window.set_min_size(Some(LogicalSize::new(900.0, 600.0)));
        let _ = window.set_size(saved.size);
        if let Some(p) = saved.pos {
          let _ = window.set_position(p);
        }
      }
    }
    Self::save_locked(&mut st);
    drop(st);
    Ok(())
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

/// Jalankan skrip di halaman dan ambil hasilnya sebagai JSON. Callback
/// dari WebView2 berjalan di thread utama, jadi di sana hanya mengirim
/// lewat kanal tanpa mengunci apa pun.
async fn eval_json(wv: &Webview, js: &str) -> Option<Value> {
  let (tx, rx) = tokio::sync::oneshot::channel::<String>();
  let slot = Arc::new(Mutex::new(Some(tx)));
  let slot_cb = Arc::clone(&slot);
  wv.eval_with_callback(js, move |raw| {
    if let Some(sender) = slot_cb.lock().ok().and_then(|mut g| g.take()) {
      let _ = sender.send(raw);
    }
  })
  .ok()?;
  let raw = tokio::time::timeout(Duration::from_secs(5), rx).await.ok()?.ok()?;
  // ExecuteScript mengembalikan JSON dari nilai; nilai kita sendiri string JSON.
  let first: Value = serde_json::from_str(&raw).ok()?;
  match first {
    Value::String(inner) => serde_json::from_str(&inner).ok(),
    other => Some(other),
  }
}

/// Pop-up ke situs yang sama dengan situs akun (mis. login milik situs itu).
pub fn is_same_site(url: &Url, site_host: &str) -> bool {
  if url.scheme() != "https" || site_host.is_empty() {
    return false;
  }
  let Some(host) = url.host_str() else { return false };
  let host = host.to_ascii_lowercase();
  let base = site_host.strip_prefix("www.").unwrap_or(site_host);
  host == base || host.ends_with(&format!(".{base}"))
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

  #[test]
  fn same_site_rules() {
    let same = |u: &str, h: &str| is_same_site(&Url::parse(u).unwrap(), h);
    assert!(same("https://auth.chatgpt.com/x", "chatgpt.com"));
    assert!(same("https://chatgpt.com/", "www.chatgpt.com"));
    assert!(!same("https://evilchatgpt.com/", "chatgpt.com"));
    assert!(!same("http://chatgpt.com/", "chatgpt.com"));
  }
}
