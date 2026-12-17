//! Membaca kuota/pemakaian Muse dari sesi akun itu sendiri.
//!
//! Skrip di bawah dijalankan di halaman muse.ai milik akun tersebut (profil
//! WebView2 terpisah), memanggil data langganan yang sama dengan panel
//! "Usage" di pengaturan Muse, lalu menyimpannya di variabel halaman.
//! Multi-Muse membacanya kembali secara lokal. Tidak ada data yang dikirim
//! ke pihak lain, dan hasilnya hanya ditampilkan, tidak pernah dipakai untuk
//! berpindah akun secara otomatis.
//!
//! Cara menemukan aksi `fetchSubscriptionAction` mengikuti pendekatan
//! muse-switcher (MIT, © 2026 muse-switcher contributors).

use serde::{Deserialize, Serialize};
use serde_json::Value;

/// Ringkasan kuota satu akun, disimpan di file data lokal.
#[derive(Clone, Debug, Default, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase", default)]
pub struct Quota {
  /// "ok", "login" (belum login), atau "error".
  pub status: String,
  pub message: String,
  pub plan_label: String,
  pub plan_value: String,
  pub plan_subtext: String,
  pub plan_used_percent: Option<u8>,
  pub resets_at_ms: Option<i64>,
  pub unlimited: bool,
  pub depleted: bool,
  pub extra_label: String,
  pub extra_value: String,
  pub extra_subtext: String,
  pub extra_used_percent: Option<u8>,
  /// Sisa token tambahan (angka dari Muse, atau dari teks "1B tokens left").
  pub extra_left: Option<f64>,
  /// Total token tambahan yang dimiliki, bila Muse memberikannya.
  pub extra_total: Option<f64>,
  /// `true` bila `extra_left` dibulatkan dari teks (mis. "1B").
  pub extra_left_approx: bool,
  /// Waktu data kuota terakhir berhasil dibaca.
  pub updated_ms: i64,
  /// Waktu terakhir dicoba (berhasil atau tidak).
  pub checked_ms: i64,
}

/// Hasil baca dari halaman.
#[allow(clippy::large_enum_variant)]
pub enum ReadOutcome {
  /// Belum ada hasil baru; tunggu.
  Pending,
  /// Halaman belum siap; coba lagi sebentar lagi.
  NotReady,
  Ok(Quota),
  Login,
  Error(String),
}

/// Memulai pembaruan kuota di halaman (tidak menunggu hasil).
pub const TRIGGER_JS: &str = include_str!("../../shared/quota-trigger.js");

/// Membaca hasil terakhir dari halaman.
pub const READ_JS: &str = "JSON.stringify(window.__mmQuota || null)";

fn s(v: &Value, k: &str, max: usize) -> String {
  crate::store::clamp_text(v.get(k).and_then(Value::as_str).unwrap_or(""), max)
}

fn pct(v: &Value, k: &str) -> Option<u8> {
  v.get(k).and_then(Value::as_f64).map(|x| x.clamp(0.0, 100.0).round() as u8)
}

/// Jumlah token: bilangan non-negatif yang masuk akal (di bawah 10^15).
fn tokens(v: &Value, k: &str) -> Option<f64> {
  v.get(k).and_then(Value::as_f64).filter(|x| x.is_finite() && *x >= 0.0 && *x < 1e15).map(f64::round)
}

/// Ubah hasil mentah dari `READ_JS` menjadi hasil terstruktur. `since_ms`
/// adalah waktu pemicu, supaya hasil lama tidak dianggap baru.
pub fn parse_read(raw: &Value, since_ms: i64, now_ms: i64) -> ReadOutcome {
  let Some(obj) = raw.as_object() else { return ReadOutcome::Pending };
  let ts = obj.get("ts").and_then(Value::as_i64).unwrap_or(0);
  let state = obj.get("state").and_then(Value::as_str).unwrap_or("");
  // Jam halaman dan jam aplikasi sama (satu komputer); beri sedikit toleransi.
  if ts + 2000 < since_ms {
    return ReadOutcome::Pending;
  }
  match state {
    "ok" => {
      let Some(d) = obj.get("detail") else { return ReadOutcome::Error("Data kuota kosong".into()) };
      let q = Quota {
        status: "ok".into(),
        message: String::new(),
        plan_label: s(d, "planLabel", 40),
        plan_value: s(d, "planValue", 60),
        plan_subtext: s(d, "planSubtext", 80),
        plan_used_percent: pct(d, "planUsedPercent"),
        resets_at_ms: d.get("resetsAtMs").and_then(Value::as_f64).map(|x| x as i64).filter(|x| *x > 0),
        unlimited: d.get("unlimited").and_then(Value::as_bool).unwrap_or(false),
        depleted: d.get("depleted").and_then(Value::as_bool).unwrap_or(false),
        extra_label: s(d, "extraLabel", 40),
        extra_value: s(d, "extraValue", 60),
        extra_subtext: s(d, "extraSubtext", 60),
        extra_used_percent: pct(d, "extraUsedPercent"),
        extra_left: tokens(d, "extraLeft"),
        extra_total: tokens(d, "extraTotal"),
        extra_left_approx: d.get("extraLeftApprox").and_then(Value::as_bool).unwrap_or(false),
        updated_ms: now_ms,
        checked_ms: now_ms,
      };
      ReadOutcome::Ok(q)
    }
    "login" => ReadOutcome::Login,
    "notready" => ReadOutcome::NotReady,
    "error" => ReadOutcome::Error(s(raw, "message", 140)),
    _ => ReadOutcome::Pending,
  }
}

#[cfg(test)]
mod tests {
  use super::*;
  use serde_json::json;

  #[test]
  fn parses_ok_result() {
    let raw = json!({
      "state": "ok", "ts": 5000,
      "detail": {
        "planLabel": "Free plan", "planValue": "0% used",
        "planSubtext": "Weekly limit resets on Dec 21", "planUsedPercent": 0,
        "resetsAtMs": 1797811200000i64, "unlimited": false, "depleted": false,
        "extraLabel": "Additional tokens", "extraValue": "0% used (1B tokens left)",
        "extraSubtext": "Never expires", "extraUsedPercent": 0,
        "extraLeft": 1000000000.0, "extraTotal": null, "extraLeftApprox": true
      }
    });
    match parse_read(&raw, 4000, 9000) {
      ReadOutcome::Ok(q) => {
        assert_eq!(q.plan_label, "Free plan");
        assert_eq!(q.plan_used_percent, Some(0));
        assert_eq!(q.extra_value, "0% used (1B tokens left)");
        assert_eq!(q.updated_ms, 9000);
        assert_eq!(q.extra_left, Some(1e9));
        assert_eq!(q.extra_total, None);
        assert!(q.extra_left_approx);
        assert_eq!(q.resets_at_ms, Some(1797811200000));
      }
      _ => panic!("expected ok"),
    }
  }

  #[test]
  fn old_results_are_pending() {
    let raw = json!({ "state": "ok", "ts": 1000, "detail": {} });
    assert!(matches!(parse_read(&raw, 10_000, 11_000), ReadOutcome::Pending));
    assert!(matches!(parse_read(&Value::Null, 0, 1), ReadOutcome::Pending));
  }

  #[test]
  fn login_and_error() {
    assert!(matches!(parse_read(&json!({"state":"login","ts":5}), 0, 9), ReadOutcome::Login));
    assert!(matches!(parse_read(&json!({"state":"notready","ts":5}), 0, 9), ReadOutcome::NotReady));
    match parse_read(&json!({"state":"error","ts":5,"message":"boom"}), 0, 9) {
      ReadOutcome::Error(m) => assert_eq!(m, "boom"),
      _ => panic!(),
    }
  }

  #[test]
  fn clamps_percent() {
    let raw = json!({"state":"ok","ts":5,"detail":{"planUsedPercent": 250, "extraUsedPercent": -3}});
    match parse_read(&raw, 0, 9) {
      ReadOutcome::Ok(q) => {
        assert_eq!(q.plan_used_percent, Some(100));
        assert_eq!(q.extra_used_percent, Some(0));
      }
      _ => panic!(),
    }
  }
}
