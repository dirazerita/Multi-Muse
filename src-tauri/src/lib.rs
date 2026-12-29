//! Multi-Muse — pengelola banyak akun Meta Muse (muse.ai) untuk Windows.
//! Dibuat Oleh Harindra Darmawan · By Vibetool.Id
//!
//! Terinspirasi dari muse-switcher (MIT, © 2026 muse-switcher contributors).

mod conn;
mod inject;
mod manager;
mod quota;
mod store;

use manager::{AppManager, Snapshot, MAIN_WINDOW, MANAGER_WEBVIEW};
use std::sync::Arc;
use tauri::{AppHandle, LogicalPosition, LogicalSize, State, Webview};

type Mgr<'a> = State<'a, Arc<AppManager>>;

/// Seperti `guard`, tetapi juga menolak saat aplikasi dikunci PIN.
fn guard_open(webview: &Webview, mgr: &Mgr<'_>) -> Result<(), String> {
  guard(webview)?;
  if mgr.is_locked() {
    Err("Multi-Muse sedang dikunci.".into())
  } else {
    Ok(())
  }
}

/// Hanya panel pengelola lokal yang boleh memanggil perintah aplikasi.
fn guard(webview: &Webview) -> Result<(), String> {
  if webview.label() == MANAGER_WEBVIEW {
    Ok(())
  } else {
    Err("Tidak diizinkan.".into())
  }
}

#[tauri::command]
async fn get_state(webview: Webview, mgr: Mgr<'_>) -> Result<Snapshot, String> {
  guard(&webview)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
#[allow(clippy::too_many_arguments)]
async fn add_account(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  label: String,
  note: String,
  color: String,
  open: bool,
  url: Option<String>,
  group: Option<String>,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  let id = mgr.add_account(&label, &note, &color, url.as_deref().unwrap_or(""), group.as_deref().unwrap_or(""))?;
  if open {
    mgr.switch_account(&app, &id)?;
  }
  Ok(mgr.snapshot())
}

#[tauri::command]
#[allow(clippy::too_many_arguments)]
async fn update_account(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  id: String,
  label: String,
  note: String,
  color: String,
  pinned: bool,
  url: Option<String>,
  group: Option<String>,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.update_account(&id, &label, &note, &color, pinned, url.as_deref(), group.as_deref(), &app)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_note(webview: Webview, mgr: Mgr<'_>, id: String, note: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  if note.len() > 8 * 1024 {
    return Err("Catatan terlalu panjang.".into());
  }
  mgr.set_note(&id, &note)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn move_account(webview: Webview, mgr: Mgr<'_>, id: String, delta: i32) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.move_account(&id, delta)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn switch_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.switch_account(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn close_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.close_account(&app, &id);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn clear_session(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.clear_session(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn delete_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.delete_account(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn navigate(app: AppHandle, webview: Webview, mgr: Mgr<'_>, action: String) -> Result<(), String> {
  guard_open(&webview, &mgr)?;
  mgr.navigate(&app, &action)
}

#[tauri::command]
async fn current_url(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<String, String> {
  guard_open(&webview, &mgr)?;
  mgr.current_url(&app)
}

#[tauri::command]
async fn open_in_browser(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<(), String> {
  guard_open(&webview, &mgr)?;
  mgr.open_current_in_browser(&app)
}

#[tauri::command]
async fn set_overlay(app: AppHandle, webview: Webview, mgr: Mgr<'_>, on: bool) -> Result<(), String> {
  guard(&webview)?;
  mgr.set_overlay(&app, on);
  Ok(())
}

#[tauri::command]
async fn set_home(app: AppHandle, webview: Webview, mgr: Mgr<'_>, on: bool) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_home(&app, on);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_sidebar_collapsed(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  collapsed: bool,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_sidebar_collapsed(&app, collapsed);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_max_warm(app: AppHandle, webview: Webview, mgr: Mgr<'_>, max_warm: usize) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_max_warm(&app, max_warm);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn open_data_dir(webview: Webview, mgr: Mgr<'_>) -> Result<(), String> {
  guard_open(&webview, &mgr)?;
  mgr.open_data_dir()
}

#[tauri::command]
async fn refresh_quota(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  id: Option<String>,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.refresh_quota(&app, id.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_quota_interval(webview: Webview, mgr: Mgr<'_>, minutes: u32) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_quota_interval(minutes);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_split(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: Option<String>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_split(&app, id.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_split_ratio(app: AppHandle, webview: Webview, mgr: Mgr<'_>, ratio: f64, save: bool) -> Result<(), String> {
  guard_open(&webview, &mgr)?;
  mgr.set_split_ratio(&app, ratio, save);
  Ok(())
}

#[tauri::command]
async fn swap_split(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.swap_split(&app);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn rename_group(webview: Webview, mgr: Mgr<'_>, old: String, new: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.rename_group(&old, &new)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_group_members(webview: Webview, mgr: Mgr<'_>, group: String, ids: Vec<String>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  if ids.len() > 1000 {
    return Err("Terlalu banyak akun.".into());
  }
  mgr.set_group_members(&group, &ids)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn hibernate_group(app: AppHandle, webview: Webview, mgr: Mgr<'_>, group: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.hibernate_group(&app, &group);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_hibernate(webview: Webview, mgr: Mgr<'_>, minutes: u32) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_hibernate(minutes);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_theme(webview: Webview, mgr: Mgr<'_>, theme: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_theme(&theme);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_pin(webview: Webview, mgr: Mgr<'_>, old_pin: String, new_pin: Option<String>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_pin(&old_pin, new_pin.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn lock_app(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.lock_now(&app)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn unlock_app(app: AppHandle, webview: Webview, mgr: Mgr<'_>, pin: String) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.unlock(&app, &pin)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn save_card(
  webview: Webview,
  mgr: Mgr<'_>,
  id: Option<String>,
  title: String,
  text: String,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.save_card(id.as_deref(), &title, &text)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn delete_card(webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.delete_card(&id);
  Ok(mgr.snapshot())
}

#[derive(serde::Serialize)]
struct InsertResult {
  ok: usize,
  failed: Vec<String>,
}

#[tauri::command]
async fn insert_text(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  ids: Vec<String>,
  text: String,
  send: bool,
) -> Result<InsertResult, String> {
  guard_open(&webview, &mgr)?;
  let m = Arc::clone(&mgr);
  let (ok, failed) = m.insert_text(&app, ids, text, send).await?;
  Ok(InsertResult { ok, failed })
}

#[tauri::command]
async fn export_backup(webview: Webview, mgr: Mgr<'_>) -> Result<String, String> {
  guard_open(&webview, &mgr)?;
  mgr.export_backup()
}

#[tauri::command]
async fn import_backup(webview: Webview, mgr: Mgr<'_>, json: String) -> Result<(usize, usize), String> {
  guard_open(&webview, &mgr)?;
  mgr.import_backup(&json)
}

#[tauri::command]
async fn set_mini(app: AppHandle, webview: Webview, mgr: Mgr<'_>, on: bool) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.set_mini(&app, on)?;
  Ok(mgr.snapshot())
}

// ------------------------------------------------------------- koneksi

#[tauri::command]
async fn conn_add_link(webview: Webview, mgr: Mgr<'_>, link: String, name: String, id: Option<String>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  if link.len() > 16 * 1024 || name.len() > 200 {
    return Err("Isian terlalu panjang.".into());
  }
  mgr.conn.add_link(&link, &name, id.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
#[allow(clippy::too_many_arguments)]
async fn conn_save(
  webview: Webview,
  mgr: Mgr<'_>,
  id: Option<String>,
  kind: String,
  name: String,
  host: String,
  port: u32,
  user: String,
  password: String,
  private_key: String,
  passphrase: String,
) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.conn.save_manual(id.as_deref(), &kind, &name, &host, port, &user, &password, &private_key, &passphrase)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn conn_delete(webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.conn.delete(&id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn conn_use(webview: Webview, mgr: Mgr<'_>, id: Option<String>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.conn.set_active(id.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn conn_check(webview: Webview, mgr: Mgr<'_>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.conn.check()?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn conn_trust_key(webview: Webview, mgr: Mgr<'_>) -> Result<Snapshot, String> {
  guard_open(&webview, &mgr)?;
  mgr.conn.trust_host_key()?;
  Ok(mgr.snapshot())
}

pub fn run() {
  let paths = store::Paths::detect();
  let mgr = AppManager::new(paths);

  tauri::Builder::default()
    .manage(Arc::clone(&mgr))
    .setup(move |app| {
      let title = format!(
        "Multi-Muse v{} — {}",
        env!("CARGO_PKG_VERSION"),
        manager::BRAND_LINE
      );
      let mut wb = tauri::window::WindowBuilder::new(app, MAIN_WINDOW)
        .title(title)
        .inner_size(1360.0, 860.0)
        .min_inner_size(900.0, 600.0)
        .center();
      if let Some(icon) = app.default_window_icon() {
        wb = wb.icon(icon.clone())?;
      }
      let window = wb.build()?;

      let manager_builder =
        tauri::webview::WebviewBuilder::new(MANAGER_WEBVIEW, tauri::WebviewUrl::App("index.html".into()))
          .data_directory(mgr.ui_webview_dir())
          .disable_drag_drop_handler()
          .on_navigation(|url| {
            url.scheme() == "tauri"
              || url.domain() == Some("tauri.localhost")
              || url.host_str() == Some("tauri.localhost")
          });
      window.add_child(
        manager_builder,
        LogicalPosition::new(0.0, 0.0),
        LogicalSize::new(1360.0, 860.0),
      )?;

      // Event dari jendela berjalan di thread utama: jangan mengunci di sini,
      // cukup jadwalkan tata letak ulang di latar.
      let app_handle = app.handle().clone();
      let mgr_ev = Arc::clone(&mgr);
      window.on_window_event(move |event| {
        if matches!(
          event,
          tauri::WindowEvent::Resized(_) | tauri::WindowEvent::ScaleFactorChanged { .. }
        ) {
          let a = app_handle.clone();
          let m = Arc::clone(&mgr_ev);
          tauri::async_runtime::spawn(async move {
            m.relayout(&a);
          });
        }
      });

      // Koneksi bersama: tanggapi perubahan dari mm-gate.
      let app_conn = app.handle().clone();
      let mgr_conn = Arc::downgrade(&mgr);
      mgr.conn.set_notify(Box::new(move |sig| {
        let Some(m) = mgr_conn.upgrade() else { return };
        let a = app_conn.clone();
        match sig {
          conn::ConnSignal::Changed => {
            let _ = tauri::Emitter::emit_to(&a, MANAGER_WEBVIEW, manager::STATE_EVENT, ());
          }
          conn::ConnSignal::ProxyChanged => {
            tauri::async_runtime::spawn(async move { m.apply_proxy_change(&a) });
          }
          conn::ConnSignal::Online => {
            tauri::async_runtime::spawn(async move { m.reload_open(&a) });
          }
        }
      }));

      // Buka kembali akun terakhir yang dipakai.
      let app_boot = app.handle().clone();
      let mgr_boot = Arc::clone(&mgr);
      tauri::async_runtime::spawn(async move {
        // Koneksi aktif dijalankan dulu, supaya tampilan akun pertama sudah
        // memakai proxy (tidak pernah tersambung langsung).
        mgr_boot.conn.boot();
        mgr_boot.relayout(&app_boot);
        if let Some(id) = mgr_boot.last_active_id() {
          let _ = mgr_boot.open_in_background(&app_boot, &id);
        }
      });

      // Pembaca kuota: hanya membaca data pemakaian dari sesi tiap akun
      // yang sedang terbuka. Tidak pernah berpindah akun secara otomatis.
      let app_quota = app.handle().clone();
      let mgr_quota = Arc::clone(&mgr);
      tauri::async_runtime::spawn(async move {
        loop {
          tokio::time::sleep(std::time::Duration::from_secs(3)).await;
          mgr_quota.quota_tick(&app_quota).await;
          if mgr_quota.hibernate_tick(&app_quota) {
            let _ = tauri::Emitter::emit_to(&app_quota, MANAGER_WEBVIEW, manager::STATE_EVENT, ());
          }
        }
      });
      Ok(())
    })
    .invoke_handler(tauri::generate_handler![
      get_state,
      add_account,
      update_account,
      move_account,
      set_note,
      switch_account,
      close_account,
      clear_session,
      delete_account,
      navigate,
      current_url,
      open_in_browser,
      set_overlay,
      set_home,
      set_sidebar_collapsed,
      set_max_warm,
      open_data_dir,
      refresh_quota,
      set_quota_interval,
      set_split,
      set_split_ratio,
      swap_split,
      hibernate_group,
      rename_group,
      set_group_members,
      set_hibernate,
      set_theme,
      set_pin,
      lock_app,
      unlock_app,
      save_card,
      delete_card,
      insert_text,
      export_backup,
      import_backup,
      set_mini,
      conn_add_link,
      conn_save,
      conn_delete,
      conn_use,
      conn_check,
      conn_trust_key,
    ])
    .run(tauri::generate_context!())
    .expect("Multi-Muse gagal dijalankan");
}
