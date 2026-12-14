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
pub const TRIGGER_JS: &str = r#"(() => {
  const W = window;
  const now = () => Date.now();
  const host = (location.hostname || '').toLowerCase();
  if (!(host === 'muse.ai' || host.endsWith('.muse.ai'))) { W.__mmQuota = { state: 'login', ts: now(), reason: 'host' }; return; }
  if (document.readyState !== 'complete') { W.__mmQuota = { state: 'notready', ts: now() }; return; }
  if (W.__mmQuotaBusy && now() - W.__mmQuotaBusy < 40000) return;
  W.__mmQuotaBusy = now();
  W.__mmQuota = { state: 'pending', ts: now() };

  const ACTION_RE = /createServerReference\)\("([0-9a-f]{32,64})"[^)]*"fetchSubscriptionAction"\)/;
  const PRELOAD_RE = /\.A\((\d+)\)\.then\(\(\{preloadHatchSettingsData\b/;
  const FALLBACK_ID = '40e0249eeae158685b6a8d0c3b203f53dd4f2c7d63';
  const LS_KEY = '__mm_sub_action_id';
  const scanned = W.__mmScanned || (W.__mmScanned = new Set());

  const getTp = () => {
    const g = globalThis.TURBOPACK;
    if (!g || Array.isArray(g) || typeof g.push !== 'function') return null;
    if (!W.__mmTp) {
      try {
        g.push(['__mm_init__', 999999981, (ctx) => { W.__mmTp = ctx; }]);
        g.push(['__mm_run__', { otherChunks: [], runtimeModuleIds: [999999981] }]);
      } catch (_) {}
    }
    return W.__mmTp || null;
  };

  const scanScripts = async () => {
    let pre = null;
    for (const sc of Array.from(document.querySelectorAll('script[src*="/_next/static/"]'))) {
      if (!sc.src || scanned.has(sc.src)) continue;
      scanned.add(sc.src);
      let txt = '';
      try { txt = await fetch(sc.src, { cache: 'force-cache', credentials: 'same-origin' }).then((r) => r.text()); } catch (_) { continue; }
      const m = txt.match(ACTION_RE);
      if (m) return { aid: m[1], pre };
      const p = txt.match(PRELOAD_RE);
      if (p) pre = parseInt(p[1], 10);
    }
    return { aid: null, pre };
  };

  const findActionId = async (tp) => {
    let r = await scanScripts();
    if (r.aid) return r.aid;
    if (r.pre != null) W.__mmPreloadId = r.pre;
    if (tp && typeof tp.A === 'function' && W.__mmPreloadId != null && !W.__mmPreloaded) {
      W.__mmPreloaded = true;
      try { await tp.A(W.__mmPreloadId); } catch (_) {}
      r = await scanScripts();
      if (r.aid) return r.aid;
    }
    return null;
  };

  const getCallServer = (tp) => {
    if (!tp || !tp.c) return null;
    try {
      const vals = typeof tp.c.values === 'function' ? tp.c.values() : Object.values(tp.c);
      for (const m of vals) { if (m && m.exports && typeof m.exports.callServer === 'function') return m.exports.callServer; }
    } catch (_) {}
    return null;
  };

  const looksLikeSub = (n) => {
    if (!n || typeof n !== 'object') return false;
    const u = n.usage;
    return !!(u && typeof u === 'object' && ('state' in u || 'percentUsed' in u || 'percent_used' in u || 'quotaStatus' in u || 'quota_status' in u));
  };
  const findSub = (node, depth) => {
    if (!node || typeof node !== 'object' || depth > 7) return null;
    if (looksLikeSub(node)) return node;
    if (looksLikeSub(node.subscription)) return node.subscription;
    for (const k of Object.keys(node)) {
      const v = node[k];
      if (v && typeof v === 'object') { const f = findSub(v, depth + 1); if (f) return f; }
    }
    return null;
  };

  const str = (v) => (typeof v === 'string' ? v.trim() : '');
  const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : null);
  const mapSub = (s) => {
    const u = s.usage || {};
    const state = str(u.state);
    const qStatus = str(u.quotaStatus || u.quota_status);
    const rawPct = num(u.percentUsed) ?? num(u.percent_used);
    let used = null;
    if (state !== 'UNLIMITED' && rawPct !== null) used = Math.max(0, Math.min(100, Math.round(rawPct)));
    else if (qStatus === 'DEPLETED') used = 100;
    let reset = num(u.resetsAt) ?? num(u.resets_at);
    if (reset !== null) reset = reset > 100000000000 ? reset : reset * 1000;
    if (reset === null && typeof (u.resetsAt || u.resets_at) === 'string') {
      const t = Date.parse(u.resetsAt || u.resets_at); if (!Number.isNaN(t)) reset = t;
    }
    const subType = str(s.subscriptionType || s.subscription_type);
    const tierName = s.tier && typeof s.tier === 'object' ? str(s.tier.name) : '';
    const topVal = str(s.topupRowValueLabel || s.topup_row_value_label);
    const topBal = num(s.topupBalance) ?? num(s.topup_balance);
    const topTot = num(s.topupTotal) ?? num(s.topup_total);
    let extraUsed = null;
    if (topTot && topTot > 0 && topBal !== null) extraUsed = Math.max(0, Math.min(100, Math.round(((topTot - topBal) / topTot) * 100)));
    else if (topVal) { const mp = topVal.match(/(\d{1,3})\s*%/); if (mp) extraUsed = Math.max(0, Math.min(100, parseInt(mp[1], 10))); }
    const hasExtra = !!(topVal || (topTot && topTot > 0));
    return {
      planLabel: str(s.usageRowLabel || s.usage_row_label) || tierName || (subType === 'PAID' ? 'Paid plan' : subType === 'FREE' ? 'Free plan' : 'Plan'),
      planValue: str(s.usageRowValueLabel || s.usage_row_value_label),
      planSubtext: str(s.statusSubtitle || s.status_subtitle || s.usageRowFooter || s.usage_row_footer),
      planUsedPercent: used,
      resetsAtMs: reset,
      unlimited: state === 'UNLIMITED',
      depleted: qStatus === 'DEPLETED' || used === 100,
      extraLabel: hasExtra ? (str(s.topupRowLabel || s.topup_row_label) || 'Additional tokens') : '',
      extraValue: hasExtra ? topVal : '',
      extraSubtext: hasExtra ? str(s.topupRowFooter || s.topup_row_footer) : '',
      extraUsedPercent: hasExtra ? extraUsed : null,
    };
  };

  const parseRsc = (txt) => {
    for (const line of String(txt).split('\n')) {
      const i = line.indexOf(':');
      if (i <= 0 || i > 16) continue;
      const rest = line.slice(i + 1).trim();
      if (!(rest.startsWith('{') || rest.startsWith('['))) continue;
      try { const f = findSub(JSON.parse(rest), 0); if (f) return f; } catch (_) {}
    }
    return null;
  };

  const looksLoggedOut = () => {
    if (/^\/(login|signin|sign-in|signup|auth)\b/i.test(location.pathname)) return true;
    for (const el of Array.from(document.querySelectorAll('input[type="password"], input[type="email"]'))) {
      const r = el.getBoundingClientRect();
      if (r.width > 40 && r.height > 18) return true;
    }
    const txt = ((document.body && document.body.innerText) || '').slice(0, 4000);
    return !document.querySelector('textarea, [contenteditable="true"]') && /Log in to Muse|Log in or sign up|Continue with (email|Facebook|Instagram|Meta)|Masuk ke Muse/i.test(txt);
  };

  const AUTH_RE = /\b(401|403)\b|unauthenticated|unauthorized|authentication required|not logged in|login required|checkpoint/i;

  (async () => {
    try {
      const tp = getTp();
      let aid = null;
      try { aid = localStorage.getItem(LS_KEY); } catch (_) {}
      if (!aid) aid = await findActionId(tp);
      const ids = [];
      if (aid) ids.push(aid);
      if (!ids.includes(FALLBACK_ID)) ids.push(FALLBACK_ID);
      let sub = null, lastErr = '';
      const callServer = getCallServer(tp);
      for (const id of ids) {
        try {
          if (callServer) {
            const res = await callServer(id, [{ includeAgreement: true }]);
            sub = findSub(res, 0);
          } else {
            const r = await fetch(location.pathname || '/', {
              method: 'POST', credentials: 'include', cache: 'no-store',
              headers: { 'Accept': 'text/x-component', 'Next-Action': id, 'Content-Type': 'text/plain;charset=UTF-8' },
              body: JSON.stringify([{ includeAgreement: true }]),
            });
            if (r.status === 401 || r.status === 403) { lastErr = 'HTTP ' + r.status; break; }
            sub = parseRsc(await r.text());
          }
        } catch (e) { lastErr = String((e && (e.message || e)) || 'error'); }
        if (sub) { try { localStorage.setItem(LS_KEY, id); } catch (_) {} break; }
        if (id === aid) { try { localStorage.removeItem(LS_KEY); } catch (_) {} }
      }
      if (sub) W.__mmQuota = { state: 'ok', ts: now(), detail: mapSub(sub) };
      else if (AUTH_RE.test(lastErr) || looksLoggedOut()) W.__mmQuota = { state: 'login', ts: now() };
      else W.__mmQuota = { state: 'error', ts: now(), message: (lastErr || 'Data kuota tidak ditemukan').slice(0, 140) };
    } catch (e) {
      W.__mmQuota = { state: 'error', ts: now(), message: String((e && (e.message || e)) || 'error').slice(0, 140) };
    } finally {
      W.__mmQuotaBusy = 0;
    }
  })();
})();"#;

/// Membaca hasil terakhir dari halaman.
pub const READ_JS: &str = "JSON.stringify(window.__mmQuota || null)";

fn s(v: &Value, k: &str, max: usize) -> String {
  crate::store::clamp_text(v.get(k).and_then(Value::as_str).unwrap_or(""), max)
}

fn pct(v: &Value, k: &str) -> Option<u8> {
  v.get(k).and_then(Value::as_f64).map(|x| x.clamp(0.0, 100.0).round() as u8)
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
        "extraSubtext": "Never expires", "extraUsedPercent": 0
      }
    });
    match parse_read(&raw, 4000, 9000) {
      ReadOutcome::Ok(q) => {
        assert_eq!(q.plan_label, "Free plan");
        assert_eq!(q.plan_used_percent, Some(0));
        assert_eq!(q.extra_value, "0% used (1B tokens left)");
        assert_eq!(q.updated_ms, 9000);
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
