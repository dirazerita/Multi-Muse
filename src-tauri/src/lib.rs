//! Multi-Muse — pengelola banyak akun Meta Muse (muse.ai) untuk Windows.
//! Dibuat Oleh Harindra Darmawan · By Vibetool.Id
//!
//! Terinspirasi dari muse-switcher (MIT, © 2026 muse-switcher contributors).

mod manager;
mod quota;
mod store;

use manager::{AppManager, Snapshot, MAIN_WINDOW, MANAGER_WEBVIEW};
use std::sync::Arc;
use tauri::{AppHandle, LogicalPosition, LogicalSize, State, Webview};

type Mgr<'a> = State<'a, Arc<AppManager>>;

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
async fn add_account(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  label: String,
  note: String,
  color: String,
  open: bool,
) -> Result<Snapshot, String> {
  guard(&webview)?;
  let id = mgr.add_account(&label, &note, &color)?;
  if open {
    mgr.switch_account(&app, &id)?;
  }
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn update_account(
  webview: Webview,
  mgr: Mgr<'_>,
  id: String,
  label: String,
  note: String,
  color: String,
  pinned: bool,
) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.update_account(&id, &label, &note, &color, pinned)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn move_account(webview: Webview, mgr: Mgr<'_>, id: String, delta: i32) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.move_account(&id, delta)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn switch_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.switch_account(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn close_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.close_account(&app, &id);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn clear_session(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.clear_session(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn delete_account(app: AppHandle, webview: Webview, mgr: Mgr<'_>, id: String) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.delete_account(&app, &id)?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn navigate(app: AppHandle, webview: Webview, mgr: Mgr<'_>, action: String) -> Result<(), String> {
  guard(&webview)?;
  mgr.navigate(&app, &action)
}

#[tauri::command]
async fn current_url(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<String, String> {
  guard(&webview)?;
  mgr.current_url(&app)
}

#[tauri::command]
async fn open_in_browser(app: AppHandle, webview: Webview, mgr: Mgr<'_>) -> Result<(), String> {
  guard(&webview)?;
  mgr.open_current_in_browser(&app)
}

#[tauri::command]
async fn set_overlay(app: AppHandle, webview: Webview, mgr: Mgr<'_>, on: bool) -> Result<(), String> {
  guard(&webview)?;
  mgr.set_overlay(&app, on);
  Ok(())
}

#[tauri::command]
async fn set_sidebar_collapsed(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  collapsed: bool,
) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.set_sidebar_collapsed(&app, collapsed);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_max_warm(app: AppHandle, webview: Webview, mgr: Mgr<'_>, max_warm: usize) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.set_max_warm(&app, max_warm);
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn open_data_dir(webview: Webview, mgr: Mgr<'_>) -> Result<(), String> {
  guard(&webview)?;
  mgr.open_data_dir()
}

#[tauri::command]
async fn refresh_quota(
  app: AppHandle,
  webview: Webview,
  mgr: Mgr<'_>,
  id: Option<String>,
) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.refresh_quota(&app, id.as_deref())?;
  Ok(mgr.snapshot())
}

#[tauri::command]
async fn set_quota_interval(webview: Webview, mgr: Mgr<'_>, minutes: u32) -> Result<Snapshot, String> {
  guard(&webview)?;
  mgr.set_quota_interval(minutes);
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

      // Buka kembali akun terakhir yang dipakai.
      let app_boot = app.handle().clone();
      let mgr_boot = Arc::clone(&mgr);
      tauri::async_runtime::spawn(async move {
        mgr_boot.relayout(&app_boot);
        if let Some(id) = mgr_boot.last_active_id() {
          let _ = mgr_boot.switch_account(&app_boot, &id);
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
        }
      });
      Ok(())
    })
    .invoke_handler(tauri::generate_handler![
      get_state,
      add_account,
      update_account,
      move_account,
      switch_account,
      close_account,
      clear_session,
      delete_account,
      navigate,
      current_url,
      open_in_browser,
      set_overlay,
      set_sidebar_collapsed,
      set_max_warm,
      open_data_dir,
      refresh_quota,
      set_quota_interval,
    ])
    .run(tauri::generate_context!())
    .expect("Multi-Muse gagal dijalankan");
}
