// Multi-Muse: pembaca kuota Muse (dipakai versi Windows dan Android).
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id
(() => {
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
    const scanned = W.__mmScanned || (W.__mmScanned = new Set());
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
    // Jumlah token. Teks Muse seperti "0% used (1.5B tokens left)" dibaca
    // dulu; angka asli (topupBalance) dipakai bila cocok dengan teks itu,
    // supaya satuan yang berbeda tidak salah tampil.
    let labelLeft = null, labelApprox = false;
    if (topVal) {
      const ml = topVal.match(/([\d][\d.,]*)\s*([KMBT])?\s*tokens?\s*left/i);
      if (ml) {
        const base = parseFloat(ml[1].replace(/,/g, ''));
        const mult = { K: 1e3, M: 1e6, B: 1e9, T: 1e12 }[(ml[2] || '').toUpperCase()] || 1;
        if (Number.isFinite(base)) { labelLeft = Math.round(base * mult); labelApprox = !!ml[2]; }
      }
    }
    const fits = (n) => labelLeft === null || (labelLeft === 0 ? n === 0 : n >= labelLeft * 0.5 && n <= labelLeft * 2);
    let left = null, leftApprox = false, total = null;
    if (topBal !== null && topBal >= 0 && fits(topBal)) {
      left = topBal;
      if (topTot !== null && topTot >= topBal && topTot > 0) total = topTot;
    } else if (labelLeft !== null) {
      left = labelLeft; leftApprox = labelApprox;
    }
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
      extraLeft: hasExtra ? left : null,
      extraTotal: hasExtra ? total : null,
      extraLeftApprox: hasExtra && left !== null ? leftApprox : false,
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

  const errText = (e) => String((e && (e.message || e)) || 'error').slice(0, 120);

  (async () => {
    try {
      const tp = getTp();
      const callServer = getCallServer(tp);
      let sub = null, lastErr = '', auth = false;
      const tried = new Set();

      // Satu percobaan dengan satu id: lewat callServer milik halaman, lalu
      // permintaan langsung bila cara pertama gagal.
      const tryId = async (id) => {
        tried.add(id);
        if (callServer) {
          try {
            const f = findSub(await callServer(id, [{ includeAgreement: true }]), 0);
            if (f) return f;
          } catch (e) { lastErr = errText(e); }
        }
        try {
          const r = await fetch(location.pathname || '/', {
            method: 'POST', credentials: 'include', cache: 'no-store',
            headers: { 'Accept': 'text/x-component', 'Next-Action': id, 'Content-Type': 'text/plain;charset=UTF-8' },
            body: JSON.stringify([{ includeAgreement: true }]),
          });
          if (r.status === 401 || r.status === 403) { auth = true; lastErr = 'HTTP ' + r.status; return null; }
          if (!r.ok) { lastErr = 'HTTP ' + r.status; return null; }
          const f = parseRsc(await r.text());
          if (!f) lastErr = 'Data kuota tidak ditemukan';
          return f;
        } catch (e) { lastErr = errText(e); return null; }
      };

      let aid = null, fresh = false;
      try { aid = localStorage.getItem(LS_KEY); } catch (_) {}
      if (!aid) { aid = await findActionId(tp); fresh = true; }
      const ids = [];
      if (aid) ids.push(aid);
      if (!ids.includes(FALLBACK_ID)) ids.push(FALLBACK_ID);
      for (const id of ids) {
        sub = await tryId(id);
        if (sub) { try { localStorage.setItem(LS_KEY, id); } catch (_) {} break; }
        if (auth) break;
      }
      // Id yang tersimpan bisa usang setelah Muse diperbarui: cari ulang
      // dari skrip halaman dan coba sekali lagi dalam putaran yang sama.
      if (!sub && !auth) {
        try { localStorage.removeItem(LS_KEY); } catch (_) {}
        if (!fresh) {
          W.__mmScanned = new Set();
          W.__mmPreloaded = false;
          const again = await findActionId(tp);
          if (again && !tried.has(again)) {
            sub = await tryId(again);
            if (sub) { try { localStorage.setItem(LS_KEY, again); } catch (_) {} }
          }
        }
      }
      if (sub) W.__mmQuota = { state: 'ok', ts: now(), detail: mapSub(sub) };
      else if (auth || AUTH_RE.test(lastErr) || looksLoggedOut()) W.__mmQuota = { state: 'login', ts: now() };
      else W.__mmQuota = { state: 'error', ts: now(), message: (lastErr || 'Data kuota tidak ditemukan').slice(0, 140) };
    } catch (e) {
      W.__mmQuota = { state: 'error', ts: now(), message: errText(e) };
    } finally {
      W.__mmQuotaBusy = 0;
    }
  })();
})();
