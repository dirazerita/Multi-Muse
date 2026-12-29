// Multi-Muse — panel pengelola
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id
"use strict";

const invoke = (cmd, args = {}) => window.__TAURI__.core.invoke(cmd, args);

const COLORS = [
  "#7c5cff", "#00c2a8", "#ff6b6b", "#ffb020", "#3aa0ff",
  "#e056fd", "#2ecc71", "#ff7f50", "#a0a7c4", "#1abc9c",
];

// Situs bawaan. Hanya Muse yang punya tampilan kuota.
const SITES = [
  ["Muse", "https://muse.ai/"],
  ["ChatGPT", "https://chatgpt.com/"],
  ["Gemini", "https://gemini.google.com/"],
  ["Claude", "https://claude.ai/"],
  ["Grok", "https://grok.com/"],
  ["Perplexity", "https://www.perplexity.ai/"],
  ["Copilot", "https://copilot.microsoft.com/"],
  ["DeepSeek", "https://chat.deepseek.com/"],
  ["Qwen", "https://chat.qwen.ai/"],
  ["Kimi", "https://www.kimi.com/"],
  ["Manus", "https://manus.im/"],
  ["Genspark", "https://www.genspark.ai/"],
  ["Poe", "https://poe.com/"],
  ["Meta AI", "https://www.meta.ai/"],
];

function hostOf(url) {
  try { return new URL(url).hostname.replace(/^www\./, ""); } catch (_) { return ""; }
}
function isMuse(url) {
  const h = hostOf(url);
  return h === "muse.ai" || h.endsWith(".muse.ai");
}
function siteName(url) {
  const h = hostOf(url);
  const hit = SITES.find(([, u]) => hostOf(u) === h);
  return hit ? hit[0] : h;
}

let state = null;
let filter = "";
let groupFilter = "";
// Urutan daftar: "" (bawaan), "desc" (token terbanyak), "asc" (token tersedikit).
let sortMode = "";
try { sortMode = localStorage.getItem("mm-sort") || ""; } catch (_) { /* abaikan */ }
if (!["", "desc", "asc"].includes(sortMode)) sortMode = "";
let overlayOn = false;
let menuForId = null;

const $ = (id) => document.getElementById(id);
const esc = (s) =>
  String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

function initials(label) {
  const parts = String(label || "?").trim().split(/\s+/).filter(Boolean);
  const s = parts.length >= 2 ? parts[0][0] + parts[1][0] : (parts[0] || "?").slice(0, 2);
  return s.toUpperCase();
}

// --------------------------------------------------------------- kuota
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"];
const DAYS = ["Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab"];

function fmtDate(ms) {
  const d = new Date(ms);
  if (Number.isNaN(d.getTime())) return "";
  return `${DAYS[d.getDay()]}, ${d.getDate()} ${MONTHS[d.getMonth()]}`;
}

// Penjelasan singkat dari pesan galat pembaca kuota.
function quotaErrorText(msg) {
  const m = String(msg || "").trim();
  if (/failed to fetch|networkerror|load failed|network|internet|ERR_/i.test(m)) return "koneksi ke Muse terputus.";
  if (/HTTP 5\d\d/.test(m)) return `server Muse sedang bermasalah (${m}).`;
  if (/HTTP 409/.test(m)) return "halaman akun ini sudah lama terbuka sehingga ditolak Muse (HTTP 409).";
  if (/HTTP 4\d\d/.test(m)) return `Muse menolak permintaan kuota (${m}).`;
  if (/tidak ditemukan|kosong/i.test(m)) return "Muse tidak mengirim data kuota.";
  if (/server action|unexpected response|failed to find/i.test(m)) return "Muse baru diperbarui.";
  return m ? `${m}.`.replace(/\.\.$/, ".") : "sebabnya tidak diketahui.";
}

function fmtAgo(ms) {
  if (!ms) return "";
  const diff = Math.max(0, Date.now() - ms);
  const m = Math.floor(diff / 60000);
  if (m < 1) return "baru saja";
  if (m < 60) return `${m} mnt lalu`;
  const h = Math.floor(m / 60);
  if (h < 24) return `${h} jam lalu`;
  const d = Math.floor(h / 24);
  return d === 1 ? "kemarin" : `${d} hari lalu`;
}

function level(pct, depleted) {
  if (depleted || pct >= 85) return "bad";
  if (pct >= 60) return "warn";
  return "";
}

// "0% used (1B tokens left)" → "1B tersisa"; teks lain dibiarkan apa adanya.
function extraText(q) {
  const v = q.extraValue || "";
  const m = v.match(/\(([^)]*?)\s*tokens?\s*left\)/i);
  if (m) return `${m[1]} tersisa`;
  return v;
}

// Sisa token tambahan sebuah akun: { n, approx, total } atau null.
// Data lama (sebelum v0.3.1) belum punya extraLeft, jadi dibaca dari teksnya.
function tokenInfo(q) {
  if (!q || !(q.updatedMs > 0)) return null;
  if (typeof q.extraLeft === "number" && Number.isFinite(q.extraLeft)) {
    return { n: q.extraLeft, approx: !!q.extraLeftApprox, total: typeof q.extraTotal === "number" ? q.extraTotal : null };
  }
  const m = (q.extraValue || "").match(/([\d][\d.,]*)\s*([KMBT])?\s*tokens?\s*left/i);
  if (!m) return null;
  const base = parseFloat(m[1].replace(/,/g, ""));
  if (!Number.isFinite(base)) return null;
  const mult = { K: 1e3, M: 1e6, B: 1e9, T: 1e12 }[(m[2] || "").toUpperCase()] || 1;
  return { n: Math.round(base * mult), approx: !!m[2], total: null };
}

// 1500000000 → "1,5 miliar"; 250000 → "250 ribu".
function fmtTokens(n) {
  const units = [[1e12, "triliun"], [1e9, "miliar"], [1e6, "juta"], [1e3, "ribu"]];
  for (const [v, name] of units) {
    if (n >= v) {
      const x = n / v;
      const digits = x < 10 ? 2 : x < 100 ? 1 : 0;
      return `${x.toLocaleString("id-ID", { maximumFractionDigits: digits })} ${name}`;
    }
  }
  return Math.round(n).toLocaleString("id-ID");
}

function fmtExact(n) {
  return Math.round(n).toLocaleString("id-ID");
}

// Warna jumlah token dibanding akun lain: banyak, sedang, sedikit, habis.
function tokenLevel(n, max) {
  if (n <= 0) return "none";
  if (!(max > 0)) return "high";
  const r = n / max;
  if (r >= 0.5) return "high";
  if (r >= 0.15) return "mid";
  return "low";
}

function maxTokens() {
  if (!state) return 0;
  let max = 0;
  for (const a of state.accounts) {
    const t = isMuse(a.url) ? tokenInfo(a.quota) : null;
    if (t && t.n > max) max = t.n;
  }
  return max;
}

function tokenLine(q, max) {
  const t = tokenInfo(q);
  if (!t) return "";
  const lvl = tokenLevel(t.n, max);
  const amount = t.n <= 0 ? "0" : `${t.approx ? "±" : ""}${fmtTokens(t.n)}`;
  const of = t.total ? ` dari ${fmtTokens(t.total)}` : "";
  const exact = t.approx ? `Sekitar ${fmtExact(t.n)} token (dibulatkan oleh Muse)` : `${fmtExact(t.n)} token${t.total ? " dari " + fmtExact(t.total) : ""}`;
  return `<div class="q-tokens ${lvl}" title="${esc(exact)}"><span class="tok-dot"></span><b>${esc(amount)}</b> token tersisa${esc(of)}</div>`;
}

function hasNumbers(q) {
  return !!q && (q.updatedMs > 0) && (q.planUsedPercent != null || q.unlimited || !!q.planValue);
}

function planBar(q, extraClass = "") {
  if (q.unlimited) return `<div class="q-bar ${extraClass}"><i style="width:100%"></i></div>`;
  if (q.planUsedPercent == null) return `<div class="q-bar unknown ${extraClass}"><i></i></div>`;
  const pct = q.planUsedPercent;
  return `<div class="q-bar ${level(pct, q.depleted)} ${extraClass}"><i style="width:${pct}%"></i></div>`;
}

function planValue(q) {
  if (q.unlimited) return { text: "Tanpa batas", cls: "" };
  if (q.planUsedPercent == null) return { text: q.planValue || "?", cls: "" };
  const pct = q.planUsedPercent;
  return { text: q.depleted ? "Habis" : `${pct}%`, cls: level(pct, q.depleted) };
}

function resetText(q) {
  if (q.resetsAtMs) return `Reset ${fmtDate(q.resetsAtMs)}`;
  return q.planSubtext || "";
}

function quotaHtml(a, max = 0) {
  const q = a.quota;
  const live = state.openIds.includes(a.id);
  const busy = (state.refreshingIds || []).includes(a.id);
  const shown = a.id === state.activeId || a.id === state.splitId;
  const stale = q && q.status === "error" && /HTTP 409/.test(q.message || "");
  const retryHint = !live ? "Tekan ⟳ untuk mencoba lagi."
    : stale ? (shown ? "Tekan ⟳ untuk memuat ulang halamannya." : "Halamannya dimuat ulang otomatis, atau tekan ⟳.")
    : "Dicoba lagi otomatis, atau tekan ⟳.";
  const btn = `<button class="q-refresh ${busy ? "spin" : ""}" data-refresh="${esc(a.id)}" title="${live ? "Baca ulang kuota akun ini" : "Muat akun ini di latar untuk membaca kuotanya"}">⟳</button>`;

  if (!hasNumbers(q)) {
    let msg, cls = "";
    if (busy) msg = "Membaca kuota…";
    else if (q && q.status === "login") { msg = "Belum login. Buka akun ini untuk masuk."; cls = "login"; }
    else if (q && q.status === "error") { msg = "Kuota belum terbaca."; cls = "err"; }
    else msg = live ? "Menunggu halaman Muse siap…" : "Kuota belum diketahui.";
    const title = q && q.status === "error" && q.message ? ` title="${esc(q.message)}"` : "";
    const why = q && q.status === "error" && !busy ? `<div class="q-err">Penyebab: ${esc(quotaErrorText(q.message))} ${esc(retryHint)}</div>` : "";
    return `<div class="quota"><div class="q-line"><span class="q-msg ${cls}"${title}>${esc(msg)}</span><span style="flex:1"></span>${btn}</div>${why}</div>`;
  }

  const v = planValue(q);
  const sub = [];
  const reset = resetText(q);
  if (reset) sub.push(esc(reset));
  if (q.status === "login") sub.push('<span class="q-msg login">perlu login ulang</span>');
  else if (busy) sub.push("memperbarui…");
  else if (q.status === "error") { /* dijelaskan di baris .q-err di bawah */ }
  else sub.push(esc(fmtAgo(q.updatedMs)));

  let extra = "";
  if (q.extraLabel || q.extraValue) {
    const ep = q.extraUsedPercent;
    const et = extraText(q);
    const tok = tokenLine(q, max);
    extra = `<div class="q-row">
      <div class="q-line"><span class="q-name" title="${esc(q.extraLabel)}${q.extraSubtext ? " · " + esc(q.extraSubtext) : ""}">${esc(q.extraLabel || "Token tambahan")}</span>
        <span class="q-val ${ep != null ? level(ep, false) : ""}">${esc(ep != null ? ep + "%" : "")}</span></div>
      ${ep != null ? `<div class="q-bar thin ${level(ep, false)}"><i style="width:${ep}%"></i></div>` : ""}
      ${tok ? tok : et ? `<div class="q-sub">${esc(et)}${q.extraSubtext ? `<span class="sep">·</span>${esc(q.extraSubtext)}` : ""}</div>` : ""}
    </div>`;
  }

  return `<div class="quota">
    <div class="q-row">
      <div class="q-line"><span class="q-name" title="${esc(q.planValue || "")}">${esc(q.planLabel || "Paket")}</span>
        <span class="q-val ${v.cls}">${esc(v.text)}</span>${btn}</div>
      ${planBar(q)}
      <div class="q-sub">${sub.join('<span class="sep">·</span>')}</div>
      ${q.status === "error" && !busy ? `<div class="q-err" title="${esc((q.message ? "Pesan asli: " + q.message + "\n" : "") + retryHint)}">Gagal diperbarui: ${esc(quotaErrorText(q.message))}${q.updatedMs ? ` Data terakhir: ${esc(fmtAgo(q.updatedMs))}.` : ""}${stale ? " " + esc(retryHint) : ""}</div>` : ""}
    </div>
    ${extra}
  </div>`;
}

function miniBar(a) {
  const q = a.quota;
  if (!hasNumbers(q) || q.planUsedPercent == null) return "";
  return `<span class="mini-q ${level(q.planUsedPercent, q.depleted)}"><i style="width:${q.planUsedPercent}%"></i></span>`;
}

function renderCurrentQuota(active) {
  const el = $("current-quota");
  const q = active && active.quota;
  if (!active || !hasNumbers(q)) { el.classList.add("hidden"); return; }
  const v = planValue(q);
  const reset = resetText(q);
  const t = tokenInfo(q);
  const tok = t ? ` · <b class="cq-tok">${esc((t.approx && t.n > 0 ? "±" : "") + (t.n > 0 ? fmtTokens(t.n) : "0"))}</b> token` : "";
  el.innerHTML = `${planBar(q)}<span class="cq-text"><b class="q-val ${v.cls}">${esc(v.text)}</b> ${esc(q.planLabel || "")}${reset ? " · " + esc(reset) : ""}${tok}</span>`;
  el.title = `${q.planLabel || ""} ${q.planValue || ""}${q.extraValue ? "\n" + (q.extraLabel || "") + " " + q.extraValue : ""}\nDiperbarui ${fmtAgo(q.updatedMs)}`;
  el.classList.remove("hidden");
}

// --------------------------------------------------------------- toast
let toastTimer = null;
function toast(msg, isError = false) {
  const t = $("toast");
  t.textContent = msg;
  t.classList.toggle("error", !!isError);
  t.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add("hidden"), isError ? 5000 : 2200);
}

async function call(cmd, args) {
  try {
    const res = await invoke(cmd, args);
    if (res && typeof res === "object" && Array.isArray(res.accounts)) {
      state = res;
      render();
      if (res.notice) toast(res.notice, true);
    }
    return res;
  } catch (e) {
    toast(String(e), true);
    throw e;
  }
}

// -------------------------------------------------------------- overlay
// Halaman muse.ai adalah tampilan terpisah di atas panel ini. Saat dialog
// atau menu yang menutupi area itu terbuka, tampilan akun disembunyikan.
async function setOverlay(on) {
  if (overlayOn === on) return;
  overlayOn = on;
  try { await invoke("set_overlay", { on }); } catch (_) { /* abaikan */ }
}

// --------------------------------------------------------------- render
function visibleAccounts() {
  if (!state) return [];
  const q = filter.trim().toLowerCase();
  return state.accounts.filter((a) => {
    if (groupFilter && (a.group || "") !== groupFilter) return false;
    if (!q) return true;
    return a.label.toLowerCase().includes(q) || (a.note || "").toLowerCase().includes(q) ||
      (a.group || "").toLowerCase().includes(q) || siteName(a.url).toLowerCase().includes(q);
  });
}

function groupNames() {
  if (!state) return [];
  return [...new Set(state.accounts.map((a) => a.group || "").filter(Boolean))].sort((a, b) => a.localeCompare(b));
}

function groupCount(g) {
  return state ? state.accounts.filter((a) => (a.group || "") === g).length : 0;
}

// Bilah grup selalu tampil bila ada akun: Semua, tiap grup (dengan jumlah
// akunnya) dan tombol Grup untuk membuat, mengatur dan mengganti nama grup.
function renderGroups() {
  const el = $("group-bar");
  const groups = groupNames();
  if (groupFilter && !groups.includes(groupFilter)) groupFilter = "";
  if (!state || !state.accounts.length) { el.classList.add("hidden"); el.innerHTML = ""; return; }
  el.classList.remove("hidden");
  el.innerHTML = [`<button class="chip ${groupFilter ? "" : "on"}" data-group="">Semua <span class="chip-n">${state.accounts.length}</span></button>`]
    .concat(groups.map((g) => `<button class="chip ${g === groupFilter ? "on" : ""}" data-group="${esc(g)}" title="Tampilkan hanya akun di grup ${esc(g)}">${esc(g)} <span class="chip-n">${groupCount(g)}</span></button>`))
    .join("") +
    `<button class="chip ghost" data-manage-groups="1" title="Buat grup, atur akun di grup, ganti nama atau hapus grup">${groups.length ? "⚙ Grup" : "+ Buat grup"}</button>` +
    (groupFilter ? `<button class="chip ghost" data-sleep-group="${esc(groupFilter)}" title="Tutup semua akun di grup ini untuk menghemat memori">💤 Tidurkan grup</button>` : "");
}

// Akun tanpa data token (atau bukan Muse) selalu di bawah.
function sortAccounts(list) {
  if (!sortMode) return list;
  const key = (a) => {
    const t = isMuse(a.url) ? tokenInfo(a.quota) : null;
    return t ? t.n : null;
  };
  return list
    .map((a, i) => ({ a, i, k: key(a) }))
    .sort((x, y) => {
      if (x.k === null && y.k === null) return x.i - y.i;
      if (x.k === null) return 1;
      if (y.k === null) return -1;
      if (x.k !== y.k) return sortMode === "asc" ? x.k - y.k : y.k - x.k;
      return x.i - y.i;
    })
    .map((x) => x.a);
}

function renderSortBar(max) {
  const el = $("sort-bar");
  if (!el) return;
  const known = state.accounts.filter((a) => isMuse(a.url) && tokenInfo(a.quota));
  if (!known.length) { el.classList.add("hidden"); return; }
  el.classList.remove("hidden");
  const total = known.reduce((sum, a) => sum + tokenInfo(a.quota).n, 0);
  const approx = known.some((a) => tokenInfo(a.quota).approx);
  const empty = known.filter((a) => tokenInfo(a.quota).n <= 0).length;
  $("sort-select").value = sortMode;
  const tot = $("token-total");
  tot.innerHTML = `Total <b>${esc((approx ? "±" : "") + fmtTokens(total))}</b> token${empty ? ` · <span class="tok-empty">${empty} habis</span>` : ""}`;
  tot.title = `${fmtExact(total)} token tambahan dari ${known.length} akun${max > 0 ? "\nTerbanyak: " + fmtExact(max) : ""}`;
}

function render() {
  if (!state) return;
  $("app").classList.toggle("collapsed", !!state.settings.sidebarCollapsed);
  document.body.classList.toggle("light", state.settings.theme === "light");
  $("app").classList.toggle("mini", !!state.mini);
  $("app").classList.toggle("home", !!state.home && !state.mini && !state.locked);
  $("theme-ico").innerHTML = ico(state.settings.theme === "light" ? "moon" : "sun");
  renderLock();
  if (state.locked) return;
  renderRail();
  renderHome();
  renderGroups();
  renderConnPill();

  const list = $("account-list");
  const max = maxTokens();
  renderSortBar(max);
  const accounts = sortAccounts(visibleAccounts());
  const total = state.accounts.length;
  const countEl = $("list-count");
  countEl.textContent = !total ? "" : accounts.length === total ? `${total} akun` : `${accounts.length} dari ${total} akun`;
  countEl.title = total ? `Jumlah akun: ${total}` : "";
  if (state.accounts.length === 0) {
    list.innerHTML = `<div class="empty">Belum ada akun. Klik <strong>Tambah Akun</strong> untuk mulai.</div>`;
  } else if (accounts.length === 0) {
    list.innerHTML = `<div class="empty">Tidak ada akun yang cocok.</div>`;
  } else {
    list.innerHTML = accounts
      .map((a) => {
        const active = a.id === state.activeId;
        const live = state.openIds.includes(a.id);
        // Nomor tetap = urutan akun di daftar lengkap, juga saat dicari,
        // difilter grup atau diurutkan menurut token. Ctrl+1..9 memakai nomor ini.
        const pos = state.accounts.findIndex((x) => x.id === a.id) + 1;
        const num = `<span class="num${pos > 99 ? " wide" : ""}" title="Akun nomor ${pos}${pos <= 9 ? " (Ctrl+" + pos + ")" : ""}">${pos}</span>`;
        const muse = isMuse(a.url);
        const split = a.id === state.splitId;
        const badges = (muse ? "" : `<span class="site-badge">${esc(siteName(a.url))}</span>`) +
          (a.group ? `<span class="group-badge">${esc(a.group)}</span>` : "") +
          (split ? '<span class="split-badge" title="Tampil di sisi kanan">kanan</span>' : "");
        return `
        <div class="acc ${active ? "active" : ""}" data-id="${esc(a.id)}" title="${esc(a.label)}">
          <div class="avatar" style="background:${esc(a.color)}">${esc(initials(a.label))}${num}${live ? '<span class="live" title="Sedang terbuka"></span>' : ""}</div>
          ${muse ? miniBar(a) : ""}
          <div class="acc-text">
            <div class="acc-label">${esc(a.label)}${a.pinned ? '<span class="acc-pin" title="Disematkan">★</span>' : ""}</div>
            ${badges ? `<div class="badges">${badges}</div>` : ""}
            ${a.note
              ? `<button class="acc-note" data-note="${esc(a.id)}" title="${esc(a.note)}\n\nKlik untuk mengubah catatan"><span class="note-ico">📝</span><span class="note-text">${esc(a.note)}</span></button>`
              : `<button class="acc-note empty" data-note="${esc(a.id)}" title="Tulis untuk apa akun ini dibuat">+ Catatan</button>`}
            ${muse ? quotaHtml(a, max) : `<div class="q-msg site-msg">${live ? "Terbuka" : "Klik untuk membuka"} · ${esc(hostOf(a.url))}</div>`}
          </div>
          <button class="acc-more" data-more="${esc(a.id)}" title="Pilihan">⋯</button>
        </div>`;
      })
      .join("");
  }

  const active = state.accounts.find((a) => a.id === state.activeId);
  $("current-name").textContent = active ? active.label : "Belum ada akun dibuka";
  $("current-note").textContent = active ? (active.note || hostOf(active.url)).split("\n")[0] : "Pilih akun di panel kiri";
  $("current-dot").style.background = active ? active.color : "";
  renderCurrentQuota(active && isMuse(active.url) ? active : null);
  renderSplit();
  $("btn-refresh-all").classList.toggle("busy", (state.refreshingIds || []).length > 0);
  document.querySelectorAll("#nav button").forEach((b) => (b.disabled = !active));

  const home = !!state.home && !state.mini;
  $("home").classList.toggle("hidden", !home);
  $("welcome").classList.toggle("hidden", home || !!active);
  $("loading").classList.toggle("hidden", home || !active);
}

// ---------------------------------------------------------------- menu
function closeMenu() {
  $("menu").classList.add("hidden");
  menuForId = null;
  if ($("modal-backdrop").classList.contains("hidden")) setOverlay(false);
}

function openMenu(id, anchor) {
  const acc = state.accounts.find((a) => a.id === id);
  if (!acc) return;
  menuForId = id;
  const live = state.openIds.includes(id);
  const m = $("menu");
  m.innerHTML = `
    <button data-act="open">Buka</button>
    ${state.activeId && state.activeId !== id ? `<button data-act="split">${state.splitId === id ? "Tutup dari sisi kanan" : "Tampilkan di sisi kanan"}</button>` : ""}
    ${isMuse(acc.url) ? '<button data-act="quota">Segarkan kuota</button>' : ""}
    <button data-act="broadcast">Kirim teks ke akun ini…</button>
    <button data-act="note">${acc.note ? "Ubah catatan" : "Tulis catatan"}</button>
    <button data-act="edit">Ubah akun</button>
    <button data-act="pin">${acc.pinned ? "Lepas sematan" : "Sematkan di atas"}</button>
    <button data-act="up">Pindah ke atas</button>
    <button data-act="down">Pindah ke bawah</button>
    <hr />
    ${live ? '<button data-act="close">Tutup tampilan (hemat memori)</button>' : ""}
    <button data-act="logout">Keluar akun (hapus data login)</button>
    <button data-act="delete" class="danger">Hapus akun</button>`;
  m.classList.remove("hidden");
  const r = anchor.getBoundingClientRect();
  const mw = m.offsetWidth, mh = m.offsetHeight;
  const collapsed = !!state.settings.sidebarCollapsed;
  let left = collapsed ? r.right + 6 : Math.max(8, Math.min(r.right - mw, 280 - mw - 8));
  let top = r.bottom + 4;
  if (top + mh > window.innerHeight - 8) top = Math.max(8, r.top - mh - 4);
  m.style.left = left + "px";
  m.style.top = top + "px";
  // Saat panel diciutkan, menu menimpa area halaman muse.ai.
  if (collapsed) setOverlay(true);
}

async function menuAction(act, id) {
  const acc = state.accounts.find((a) => a.id === id);
  closeMenu();
  if (!acc) return;
  switch (act) {
    case "open": return call("switch_account", { id });
    case "quota": return refreshQuota(id);
    case "split": return call("set_split", { id: state.splitId === id ? null : id });
    case "broadcast": return showBroadcast([id]);
    case "edit": return showAccountDialog(acc);
    case "note": return showNote(acc);
    case "pin":
      return call("update_account", { id, label: acc.label, note: acc.note, color: acc.color, pinned: !acc.pinned });
    case "up": return call("move_account", { id, delta: -1 });
    case "down": return call("move_account", { id, delta: 1 });
    case "close": return call("close_account", { id });
    case "logout":
      return confirmDialog(
        `Keluar dari “${acc.label}”?`,
        "Semua data login dan cookie untuk akun ini akan dihapus dari komputer ini. Nama dan catatannya tetap tersimpan, dan kamu bisa login lagi kapan saja.",
        "Keluar akun",
        () => call("clear_session", { id }).then(() => toast("Data login dihapus"))
      );
    case "delete":
      return confirmDialog(
        `Hapus akun “${acc.label}”?`,
        "Akun ini akan dihapus dari daftar beserta seluruh data loginnya di komputer ini. Akun Muse-nya sendiri tidak terhapus.",
        "Hapus",
        () => call("delete_account", { id }).then(() => toast("Akun dihapus"))
      );
  }
}

// --------------------------------------------------------------- modals
function openModal(html, onReady) {
  closeMenu();
  $("modal").dataset.view = "";
  $("modal").innerHTML = html;
  $("modal-backdrop").classList.remove("hidden");
  setOverlay(true);
  if (onReady) onReady($("modal"));
}

function closeModal() {
  $("modal-backdrop").classList.add("hidden");
  $("modal").innerHTML = "";
  setOverlay(false);
}

function showAccountDialog(acc, presetUrl) {
  const editing = !!acc;
  let color = acc ? acc.color : COLORS[(state.accounts.length) % COLORS.length];
  openModal(
    `<h2>${editing ? "Ubah akun" : "Tambah akun"}</h2>
     ${editing ? "" : "<p>Setelah disimpan, halaman resmi situs itu akan terbuka. Login di sana seperti biasa. Sesi akun ini disimpan terpisah dari akun lain.</p>"}
     <div class="field"><label for="f-site">Situs</label>
       <select id="f-site">${SITES.map(([n, u]) => `<option value="${esc(u)}">${esc(n)}</option>`).join("")}<option value="custom">Alamat lain…</option></select>
       <input type="text" id="f-url" class="hidden" style="margin-top:8px" maxlength="300" placeholder="https://contoh.com/" />
       <div class="small">Kuota hanya bisa ditampilkan untuk akun Muse.</div></div>
     <div class="field"><label for="f-label">Nama akun</label>
       <input type="text" id="f-label" maxlength="60" placeholder="Contoh: Kerja, Pribadi, Klien A" value="${esc(acc ? acc.label : "")}" /></div>
     <div class="field"><label for="f-note">Catatan (opsional)</label>
       <textarea id="f-note" rows="3" maxlength="500" placeholder="Contoh: untuk video bebas klien A, email kantor">${esc(acc ? acc.note : "")}</textarea></div>
     <div class="field"><label for="f-group">Grup (opsional)</label>
       <input type="text" id="f-group" maxlength="30" list="f-groups" placeholder="Contoh: Kantor, Klien" value="${esc(acc ? acc.group || "" : groupFilter)}" />
       <datalist id="f-groups">${groupNames().map((g) => `<option value="${esc(g)}"></option>`).join("")}</datalist></div>
     <div class="field"><label>Warna</label>
       <div class="colors" id="f-colors">${COLORS.map(
         (c) => `<button type="button" class="color ${c === color ? "selected" : ""}" data-color="${c}" style="background:${c}" title="${c}"></button>`
       ).join("")}</div></div>
     ${editing ? `<label class="check"><input type="checkbox" id="f-pin" ${acc.pinned ? "checked" : ""}/> Sematkan di atas daftar</label>` : ""}
     <div class="modal-actions">
       <button class="btn btn-ghost" id="m-cancel">Batal</button>
       <button class="btn btn-primary" id="m-save">${editing ? "Simpan" : "Simpan &amp; buka"}</button>
     </div>`,
    (m) => {
      const label = m.querySelector("#f-label");
      label.focus();
      const site = m.querySelector("#f-site");
      const urlBox = m.querySelector("#f-url");
      const cur = acc ? acc.url : (presetUrl || "https://muse.ai/");
      const preset = SITES.find(([, u]) => hostOf(u) === hostOf(cur));
      if (preset) site.value = preset[1];
      else { site.value = "custom"; urlBox.value = cur; urlBox.classList.remove("hidden"); }
      site.onchange = () => {
        urlBox.classList.toggle("hidden", site.value !== "custom");
        if (site.value === "custom") urlBox.focus();
      };
      m.querySelector("#f-colors").addEventListener("click", (e) => {
        const b = e.target.closest("[data-color]");
        if (!b) return;
        color = b.dataset.color;
        m.querySelectorAll(".color").forEach((x) => x.classList.toggle("selected", x === b));
      });
      m.querySelector("#m-cancel").onclick = closeModal;
      const save = async () => {
        const name = label.value.trim();
        if (!name) { label.focus(); toast("Nama akun wajib diisi.", true); return; }
        const note = m.querySelector("#f-note").value;
        const group = m.querySelector("#f-group").value;
        const url = site.value === "custom" ? urlBox.value.trim() : site.value;
        if (site.value === "custom" && !url) { urlBox.focus(); toast("Isi alamat situsnya.", true); return; }
        try {
          if (editing) {
            const pinned = m.querySelector("#f-pin").checked;
            await call("update_account", { id: acc.id, label: name, note, color, pinned, url, group });
            closeModal();
          } else {
            await call("add_account", { label: name, note, color, open: true, url, group });
            closeModal();
          }
        } catch (_) { /* toast sudah tampil */ }
      };
      m.querySelector("#m-save").onclick = save;
      label.addEventListener("keydown", (e) => { if (e.key === "Enter") save(); });
    }
  );
}

function confirmDialog(title, body, okLabel, onOk) {
  openModal(
    `<h2>${esc(title)}</h2><p>${esc(body)}</p>
     <div class="modal-actions">
       <button class="btn btn-ghost" id="m-cancel">Batal</button>
       <button class="btn btn-danger" id="m-ok">${esc(okLabel)}</button>
     </div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector("#m-ok").onclick = async () => {
        closeModal();
        try { await onOk(); } catch (_) {}
      };
      m.querySelector("#m-cancel").focus();
    }
  );
}

function showSettings() {
  const s = state.settings;
  openModal(
    `<h2>Pengaturan</h2>
     <div class="field"><label for="f-warm">Jumlah akun yang tetap terbuka di memori (1–8)</label>
       <input type="number" id="f-warm" min="1" max="8" value="${esc(s.maxWarm)}" />
       <div class="small">Akun yang tetap terbuka bisa dibuka lagi lebih cepat, tapi memakai lebih banyak RAM. Akun yang paling lama tidak dipakai ditutup otomatis (login-nya tetap tersimpan).</div></div>
     <div class="field"><label for="f-qint">Perbarui kuota otomatis (akun yang sedang terbuka)</label>
       <select id="f-qint" class="select">
         ${[[0, "Mati (hanya saat dibuka atau diklik ⟳)"], [5, "Tiap 5 menit"], [10, "Tiap 10 menit"], [15, "Tiap 15 menit"], [30, "Tiap 30 menit"], [60, "Tiap 1 jam"]]
           .map(([v, t]) => `<option value="${v}" ${s.quotaRefreshMinutes === v ? "selected" : ""}>${t}</option>`).join("")}
       </select>
       <div class="small">Kuota dibaca dari halaman muse.ai milik tiap akun di komputer ini. Akun yang tertutup menampilkan angka terakhir yang tersimpan.</div></div>
     <div class="field"><label for="f-hib">Tidurkan akun yang tidak dipakai</label>
       <select id="f-hib">${[[0, "Mati"], [15, "Setelah 15 menit"], [30, "Setelah 30 menit"], [60, "Setelah 1 jam"], [120, "Setelah 2 jam"]]
         .map(([v, t]) => `<option value="${v}" ${s.hibernateMinutes === v ? "selected" : ""}>${t}</option>`).join("")}</select>
       <div class="small">Akun yang tidur ditutup dari memori; login-nya tetap tersimpan.</div></div>
     <div class="field"><label for="f-theme">Tema</label>
       <select id="f-theme"><option value="dark" ${s.theme !== "light" ? "selected" : ""}>Gelap</option><option value="light" ${s.theme === "light" ? "selected" : ""}>Terang</option></select></div>
     <div class="field"><label>Kunci privasi (PIN)</label>
       <div class="row-btns"><button class="btn" id="m-pin">${state.hasPin ? "Ganti atau hapus PIN" : "Pasang PIN"}</button>
       ${state.hasPin ? '<button class="btn" id="m-lock">Kunci sekarang</button>' : ""}</div>
       <div class="small">PIN menyembunyikan semua akun saat aplikasi dibuka atau dikunci (Ctrl+L).</div></div>
     <div class="field"><label>Cadangan</label>
       <div class="row-btns"><button class="btn" id="m-export">Simpan cadangan</button><button class="btn" id="m-import">Pulihkan dari file…</button></div>
       <input type="file" id="f-import" accept=".json,application/json" class="hidden" />
       <div class="small">Berisi daftar akun, grup, catatan dan kartu teks. Data login dan PIN tidak ikut, jadi setelah dipulihkan tiap akun perlu login lagi. File yang sama bisa dibuka di Multi-Muse versi web.</div></div>
     <div class="field"><label>Folder data ${state.portable ? "(mode portable)" : ""}</label>
       <div class="path">${esc(state.dataDir)}</div>
       <div class="small">Berisi daftar akun dan data login tiap akun. ${state.portable ? "Mode portable: semua data ikut di folder aplikasi." : "Hapus folder ini bila ingin menghapus semua data Multi-Muse."}</div></div>
     <div class="modal-actions">
       <button class="btn" id="m-folder">Buka folder data</button>
       <button class="btn btn-ghost" id="m-cancel">Batal</button>
       <button class="btn btn-primary" id="m-save">Simpan</button>
     </div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector("#m-folder").onclick = () => invoke("open_data_dir").catch((e) => toast(String(e), true));
      m.querySelector("#m-pin").onclick = showPinDialog;
      const lockBtn = m.querySelector("#m-lock");
      if (lockBtn) lockBtn.onclick = () => { closeModal(); lockNow(); };
      m.querySelector("#m-export").onclick = async () => {
        try { const p = await invoke("export_backup"); toast("Cadangan disimpan: " + p.split(/[\\/]/).pop()); }
        catch (e) { toast(String(e), true); }
      };
      const fileInput = m.querySelector("#f-import");
      m.querySelector("#m-import").onclick = () => fileInput.click();
      fileInput.onchange = async () => {
        const f = fileInput.files && fileInput.files[0];
        if (!f) return;
        try {
          const [na, nc] = await invoke("import_backup", { json: await f.text() });
          closeModal();
          await call("get_state");
          toast(`Dipulihkan: ${na} akun, ${nc} kartu. Login lagi di tiap akun.`);
        } catch (e) { toast(String(e), true); }
      };
      m.querySelector("#m-save").onclick = async () => {
        const v = Math.max(1, Math.min(8, parseInt(m.querySelector("#f-warm").value, 10) || 3));
        const qi = parseInt(m.querySelector("#f-qint").value, 10);
        const hib = parseInt(m.querySelector("#f-hib").value, 10) || 0;
        const theme = m.querySelector("#f-theme").value;
        closeModal();
        await call("set_max_warm", { maxWarm: v }).catch(() => {});
        await call("set_quota_interval", { minutes: Number.isFinite(qi) ? qi : 10 }).catch(() => {});
        await call("set_hibernate", { minutes: hib }).catch(() => {});
        await call("set_theme", { theme }).catch(() => {});
        toast("Pengaturan disimpan");
      };
    }
  );
}

function showAbout() {
  openModal(
    `<div class="about-head"><img src="logo.png" alt="" />
       <div><div class="name">Multi-Muse</div><div class="ver">Versi ${esc(state.version)} · Windows</div></div></div>
     <div class="brand-box">
       Dibuat Oleh <strong>Harindra Darmawan</strong><br />
       By <strong>Vibetool.Id</strong>
     </div>
     <p>Kelola banyak akun Meta Muse (muse.ai) dalam satu aplikasi. Setiap akun memakai profil WebView2 yang terpisah, login dilakukan di halaman resmi muse.ai, dan semua data tetap di komputer ini.</p>
     <p class="small">Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, percakapan otomatis antar-akun, persetujuan alat otomatis, agen CLI, proxy per akun, impor cookie dari browser, dan pemalsuan identitas browser. Fitur seperti itu berisiko melanggar aturan layanan atau membahayakan akun.</p>
     <p class="small">Terinspirasi dari proyek open source muse-switcher (lisensi MIT, © 2026 muse-switcher contributors) dan ide-ide MuseDesk; semua kode Multi-Muse ditulis sendiri. Multi-Muse dirilis dengan lisensi MIT. Muse dan Meta adalah merek milik Meta Platforms, Inc.; aplikasi ini tidak berafiliasi dengan Meta.</p>
     <div class="modal-actions"><button class="btn btn-primary" id="m-cancel">Tutup</button></div>`,
    (m) => (m.querySelector("#m-cancel").onclick = closeModal)
  );
}

// ---------------------------------------------------------------- events
function bind() {
  bindHome();
  $("btn-add").onclick = () => showAccountDialog(null);
  $("btn-add-2").onclick = () => showAccountDialog(null);
  $("btn-about").onclick = showAbout;
  $("btn-collapse").onclick = () =>
    call("set_sidebar_collapsed", { collapsed: !state.settings.sidebarCollapsed }).catch(() => {});

  $("search").addEventListener("input", (e) => { filter = e.target.value; render(); });
  $("sort-select").addEventListener("change", (e) => {
    sortMode = e.target.value;
    try { localStorage.setItem("mm-sort", sortMode); } catch (_) { /* abaikan */ }
    render();
  });

  $("btn-refresh-all").onclick = () => refreshQuota(null);
  $("btn-split").onclick = toggleSplit;
  $("btn-swap").onclick = () => call("swap_split").catch(() => {});
  $("conn-pill").onclick = () => showConn();
  $("btn-mini").onclick = toggleMini;
  $("btn-lock").onclick = lockNow;
  $("lock-go").onclick = tryUnlock;
  $("lock-pin").addEventListener("keydown", (e) => { if (e.key === "Enter") tryUnlock(); });
  $("group-bar").addEventListener("click", (e) => {
    const sleep = e.target.closest("[data-sleep-group]");
    if (sleep) { call("hibernate_group", { group: sleep.dataset.sleepGroup }).then(() => toast("Grup ditidurkan")).catch(() => {}); return; }
    if (e.target.closest("[data-manage-groups]")) { showGroups(); return; }
    const b = e.target.closest("[data-group]");
    if (b) { groupFilter = b.dataset.group; render(); }
  });
  bindSplitter();
  window.addEventListener("resize", () => { if (state && !state.locked) renderSplit(); });

  $("account-list").addEventListener("click", (e) => {
    const rf = e.target.closest("[data-refresh]");
    if (rf) {
      e.stopPropagation();
      refreshQuota(rf.dataset.refresh);
      return;
    }
    const nb = e.target.closest("[data-note]");
    if (nb) {
      e.stopPropagation();
      const acc = state.accounts.find((a) => a.id === nb.dataset.note);
      if (acc) showNote(acc);
      return;
    }
    const more = e.target.closest("[data-more]");
    if (more) {
      e.stopPropagation();
      if (menuForId === more.dataset.more) closeMenu();
      else openMenu(more.dataset.more, more);
      return;
    }
    const item = e.target.closest(".acc");
    if (item) call("switch_account", { id: item.dataset.id }).catch(() => {});
  });
  $("account-list").addEventListener("contextmenu", (e) => {
    const item = e.target.closest(".acc");
    if (!item) return;
    e.preventDefault();
    openMenu(item.dataset.id, item);
  });

  $("menu").addEventListener("click", (e) => {
    const b = e.target.closest("[data-act]");
    if (b && menuForId) menuAction(b.dataset.act, menuForId);
  });
  document.addEventListener("click", (e) => {
    if (!$("menu").classList.contains("hidden") && !e.target.closest("#menu")) closeMenu();
  });

  $("modal-backdrop").addEventListener("mousedown", (e) => {
    if (e.target === $("modal-backdrop")) closeModal();
  });

  document.querySelectorAll("[data-nav]").forEach((b) => {
    b.onclick = () => invoke("navigate", { action: b.dataset.nav }).catch((e) => toast(String(e), true));
  });
  $("btn-copy").onclick = async () => {
    try {
      const url = await invoke("current_url");
      await copyText(url);
      toast("Tautan disalin");
    } catch (e) { toast(String(e), true); }
  };
  $("btn-external").onclick = () =>
    invoke("open_in_browser").catch((e) => toast(String(e), true));

  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      if (!$("menu").classList.contains("hidden")) closeMenu();
      else if (!$("modal-backdrop").classList.contains("hidden")) closeModal();
      return;
    }
    if (!e.ctrlKey || e.altKey || e.metaKey) return;
    if (state && state.locked) return;
    if (!$("modal-backdrop").classList.contains("hidden")) return;
    if (e.key === "Tab") {
      const list = visibleAccounts();
      if (list.length > 1) {
        e.preventDefault();
        const i = list.findIndex((a) => a.id === state.activeId);
        const next = list[(i + (e.shiftKey ? list.length - 1 : 1)) % list.length];
        call("switch_account", { id: next.id }).catch(() => {});
      }
      return;
    }
    const k = e.key.toLowerCase();
    if (k === "k") { e.preventDefault(); showPalette(); return; }
    if (k === "l") { e.preventDefault(); lockNow(); return; }
    if (k === "m") { e.preventDefault(); toggleMini(); return; }
    if (e.key === "\\") { e.preventDefault(); toggleSplit(); return; }
    if (e.shiftKey && k === "b") { e.preventDefault(); showBroadcast(); return; }
    if (/^[1-9]$/.test(e.key)) {
      const acc = state.accounts[Number(e.key) - 1];
      if (acc) { e.preventDefault(); call("switch_account", { id: acc.id }).catch(() => {}); }
    } else if (e.key.toLowerCase() === "n") {
      e.preventDefault(); showAccountDialog(null);
    } else if (e.key.toLowerCase() === "b") {
      e.preventDefault(); $("btn-collapse").click();
    } else if (e.key.toLowerCase() === "f") {
      e.preventDefault();
      if (state.home) goAccounts().then(() => $("search").focus()); else $("search").focus();
    }
  });

  // Matikan menu klik kanan bawaan di panel (kecuali kolom teks).
  document.addEventListener("contextmenu", (e) => {
    if (!e.target.closest("input, textarea")) e.preventDefault();
  });
}

// ------------------------------------------------------------ layar bagi
function renderSplit() {
  const on = !!(state.splitId && state.activeId && state.openIds.includes(state.splitId));
  $("splitter").classList.toggle("hidden", !on);
  $("btn-split").classList.toggle("on", on);
  $("btn-swap").classList.toggle("hidden", !on);
  if (on) {
    const stage = $("stage").getBoundingClientRect();
    const gap = 8;
    const lw = Math.round((stage.width - gap) * state.settings.splitRatio);
    $("splitter").style.left = lw + "px";
    const right = state.accounts.find((a) => a.id === state.splitId);
    $("splitter").title = right ? `Kanan: ${right.label}. Seret untuk mengubah lebar.` : "";
  }
}

function bindSplitter() {
  const sp = $("splitter");
  let dragging = false, last = 0, pending = null;
  sp.addEventListener("mousedown", (e) => { dragging = true; sp.classList.add("drag"); e.preventDefault(); });
  window.addEventListener("mousemove", (e) => {
    if (!dragging) return;
    const stage = $("stage").getBoundingClientRect();
    const ratio = Math.max(0.25, Math.min(0.75, (e.clientX - stage.left) / stage.width));
    state.settings.splitRatio = ratio;
    sp.style.left = Math.round((stage.width - 8) * ratio) + "px";
    pending = ratio;
    const now = Date.now();
    if (now - last > 40) { last = now; invoke("set_split_ratio", { ratio, save: false }).catch(() => {}); }
  });
  window.addEventListener("mouseup", () => {
    if (!dragging) return;
    dragging = false;
    sp.classList.remove("drag");
    if (pending != null) invoke("set_split_ratio", { ratio: pending, save: true }).catch(() => {});
  });
}

function pickSplit() {
  const others = state.accounts.filter((a) => a.id !== state.activeId);
  if (!state.activeId) { toast("Buka satu akun dulu."); return; }
  if (!others.length) { toast("Tambahkan akun kedua untuk membagi layar."); return; }
  openModal(
    `<h2>Bagi layar</h2><p>Pilih akun yang tampil di sisi kanan.</p>
     <div class="pick-list">${others.map((a) => `<button class="pick" data-pick="${esc(a.id)}"><span class="dot" style="background:${esc(a.color)}"></span>${esc(a.label)}<span class="small">${esc(siteName(a.url))}</span></button>`).join("")}</div>
     <div class="modal-actions"><button class="btn btn-ghost" id="m-cancel">Batal</button></div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector(".pick-list").onclick = async (e) => {
        const b = e.target.closest("[data-pick]");
        if (!b) return;
        closeModal();
        await call("set_split", { id: b.dataset.pick }).catch(() => {});
      };
    }
  );
}

function toggleSplit() {
  if (state.splitId) call("set_split", { id: null }).catch(() => {});
  else pickSplit();
}

// --------------------------------------------------------------- kunci PIN
function renderLock() {
  const el = $("lock");
  el.classList.toggle("hidden", !state.locked);
  if (state.locked && !el.dataset.ready) {
    el.dataset.ready = "1";
    const input = $("lock-pin");
    input.value = "";
    setTimeout(() => input.focus(), 50);
  }
  if (!state.locked) el.dataset.ready = "";
}

async function tryUnlock() {
  const input = $("lock-pin");
  try {
    await call("unlock_app", { pin: input.value });
    input.value = "";
    $("lock-error").textContent = "";
  } catch (e) {
    $("lock-error").textContent = String(e);
    input.select();
  }
}

async function lockNow() {
  if (!state.hasPin) { toast("Pasang PIN dulu di Pengaturan."); return; }
  closeMenu();
  await call("lock_app").catch(() => {});
}

function showPinDialog() {
  const has = state.hasPin;
  openModal(
    `<h2>${has ? "Ganti atau hapus PIN" : "Pasang PIN"}</h2>
     ${has ? `<div class="field"><label for="p-old">PIN sekarang</label><input type="password" inputmode="numeric" id="p-old" maxlength="12" /></div>` : ""}
     <div class="field"><label for="p-new">PIN baru (4–12 angka)${has ? ", kosongkan untuk menghapus PIN" : ""}</label><input type="password" inputmode="numeric" id="p-new" maxlength="12" /></div>
     <div class="field"><label for="p-new2">Ulangi PIN baru</label><input type="password" inputmode="numeric" id="p-new2" maxlength="12" /></div>
     <p class="small">PIN disimpan sebagai hash di komputer ini. Jika lupa PIN, hapus file multi-muse.json di folder data (daftar akun ikut terhapus, data login tidak).</p>
     <div class="modal-actions"><button class="btn btn-ghost" id="m-cancel">Batal</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      (m.querySelector("#p-old") || m.querySelector("#p-new")).focus();
      m.querySelector("#m-save").onclick = async () => {
        const oldPin = has ? m.querySelector("#p-old").value : "";
        const a = m.querySelector("#p-new").value, b = m.querySelector("#p-new2").value;
        if (a !== b) { toast("PIN baru tidak sama.", true); return; }
        if (!has && !a) { toast("Isi PIN baru.", true); return; }
        try {
          await call("set_pin", { oldPin, newPin: a ? a : null });
          closeModal();
          toast(a ? "PIN disimpan" : "PIN dihapus");
        } catch (_) {}
      };
    }
  );
}

// ------------------------------------------------- kartu teks & kirim teks
// ------------------------------------------------------------------ grup
function showGroups() {
  const groups = groupNames();
  const ungrouped = state.accounts.filter((a) => !a.group).length;
  openModal(
    `<h2>Grup akun</h2>
     <p class="small">Kelompokkan akun ke dalam grup. Klik nama grup di sini atau di bilah grup untuk menampilkan hanya akun di grup itu.</p>
     <div class="cards groups">${groups.length ? groups.map((g) => `
       <div class="card-row" data-g="${esc(g)}">
         <div class="card-main"><div class="card-title">${esc(g)}</div>
           <div class="card-text">${groupCount(g)} akun: ${esc(state.accounts.filter((a) => a.group === g).map((a) => a.label).join(", ").slice(0, 160))}</div></div>
         <div class="card-acts">
           <button class="btn btn-sm btn-primary" data-gact="show">Tampilkan</button>
           <button class="btn btn-sm" data-gact="edit">Atur akun &amp; nama</button>
           <button class="btn btn-sm btn-ghost" data-gact="del">Hapus grup</button>
         </div>
       </div>`).join("") : '<div class="empty">Belum ada grup. Tekan “+ Grup baru”.</div>'}</div>
     <p class="small">${ungrouped} akun belum masuk grup.</p>
     <div class="modal-actions"><button class="btn" id="m-new">+ Grup baru</button><button class="btn btn-primary" id="m-cancel">Tutup</button></div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector("#m-new").onclick = () => editGroup(null);
      m.querySelector(".groups").onclick = (e) => {
        const b = e.target.closest("[data-gact]");
        if (!b) return;
        const g = b.closest("[data-g]").dataset.g;
        if (b.dataset.gact === "show") { groupFilter = g; closeModal(); render(); }
        else if (b.dataset.gact === "edit") editGroup(g);
        else if (b.dataset.gact === "del") {
          confirmDialog(`Hapus grup ${g}?`, `${groupCount(g)} akun di grup ini tetap ada, hanya keluar dari grup.`, "Hapus grup", async () => {
            await call("rename_group", { old: g, new: "" });
            if (groupFilter === g) { groupFilter = ""; render(); }
            showGroups();
          });
        }
      };
    }
  );
}

// Buat grup baru atau ubah grup: nama dan akun anggotanya.
function editGroup(group) {
  const pre = new Set(group ? state.accounts.filter((a) => a.group === group).map((a) => a.id) : []);
  openModal(
    `<h2>${group ? "Ubah grup" : "Grup baru"}</h2>
     <div class="field"><label for="g-name">Nama grup</label><input type="text" id="g-name" maxlength="30" placeholder="Contoh: Kerja, Klien A" value="${esc(group || "")}" /></div>
     <div class="field"><label>Akun di grup ini <span class="small" id="g-count"></span></label>
       <div class="pick-list checks">${state.accounts.map((a) => `<label class="check"><input type="checkbox" value="${esc(a.id)}" ${pre.has(a.id) ? "checked" : ""}/> <span class="dot" style="background:${esc(a.color)}"></span>${esc(a.label)} <span class="small">${a.group && a.group !== group ? "· sekarang di " + esc(a.group) : ""}</span></label>`).join("")}</div></div>
     <p class="small">Satu akun hanya masuk satu grup. Akun yang dicentang dari grup lain akan pindah ke grup ini.</p>
     <div class="modal-actions"><button class="btn btn-ghost" id="m-back">Kembali</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
    (m) => {
      const count = () => { m.querySelector("#g-count").textContent = `(${m.querySelectorAll(".checks input:checked").length} dipilih)`; };
      count();
      m.querySelector(".checks").onchange = count;
      m.querySelector("#m-back").onclick = showGroups;
      m.querySelector("#g-name").focus();
      m.querySelector("#m-save").onclick = async () => {
        const name = m.querySelector("#g-name").value.trim();
        const ids = Array.from(m.querySelectorAll(".checks input:checked")).map((x) => x.value);
        if (!name) { toast("Nama grup wajib diisi.", true); return; }
        if (!ids.length) { toast("Pilih minimal satu akun untuk grup ini.", true); return; }
        if (name !== group && groupNames().includes(name)) {
          toast(`Grup ${name} sudah ada. Pakai nama lain, atau atur akun lewat grup ${name}.`, true);
          return;
        }
        try {
          if (group && name !== group) {
            // Saringan ikut nama baru, supaya daftar tetap menampilkan grup ini.
            if (groupFilter === group) groupFilter = name;
            await call("rename_group", { old: group, new: name });
          }
          await call("set_group_members", { group: name, ids });
          toast(`Grup ${name} disimpan`);
          showGroups();
        } catch (_) { /* pesan sudah tampil */ }
      };
    }
  );
}

function showCards() {
  const cards = state.cards || [];
  const active = state.accounts.find((a) => a.id === state.activeId);
  openModal(
    `<h2>Kartu teks</h2>
     <p class="small">Simpan teks yang sering dipakai (profil, gaya tulisan, konteks proyek), lalu sisipkan ke kolom chat akun aktif dengan satu klik. Teks hanya diisi ke kolom, tidak langsung dikirim.</p>
     <div class="cards">${cards.length ? cards.map((c) => `
       <div class="card-row" data-card="${esc(c.id)}">
         <div class="card-main"><div class="card-title">${esc(c.title)}</div><div class="card-text">${esc(c.text.slice(0, 140))}</div></div>
         <div class="card-acts">
           <button class="btn btn-sm" data-cact="insert" ${active ? "" : "disabled"} title="${active ? "Sisipkan ke " + esc(active.label) : "Buka akun dulu"}">Sisipkan</button>
           <button class="btn btn-sm" data-cact="send" title="Kirim teks ini ke beberapa akun">Ke akun lain…</button>
           <button class="btn btn-sm" data-cact="edit">Ubah</button>
           <button class="btn btn-sm btn-ghost" data-cact="del" title="Hapus">✕</button>
         </div>
       </div>`).join("") : '<div class="empty">Belum ada kartu.</div>'}</div>
     <div class="modal-actions"><button class="btn" id="m-new">+ Kartu baru</button><button class="btn btn-primary" id="m-cancel">Tutup</button></div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector("#m-new").onclick = () => editCard(null);
      m.querySelector(".cards").onclick = async (e) => {
        const b = e.target.closest("[data-cact]");
        if (!b) return;
        const id = b.closest("[data-card]").dataset.card;
        const card = cards.find((c) => c.id === id);
        if (!card) return;
        if (b.dataset.cact === "insert") {
          closeModal();
          await sendText([state.activeId], card.text, false);
        } else if (b.dataset.cact === "send") {
          showBroadcast(null, card.text);
        } else if (b.dataset.cact === "edit") {
          editCard(card);
        } else if (b.dataset.cact === "del") {
          await call("delete_card", { id }).catch(() => {});
          showCards();
        }
      };
    }
  );
}

function editCard(card) {
  openModal(
    `<h2>${card ? "Ubah kartu" : "Kartu baru"}</h2>
     <div class="field"><label for="c-title">Judul</label><input type="text" id="c-title" maxlength="60" value="${esc(card ? card.title : "")}" /></div>
     <div class="field"><label for="c-text">Isi</label><textarea id="c-text" rows="8" maxlength="8000">${esc(card ? card.text : "")}</textarea></div>
     <div class="modal-actions"><button class="btn btn-ghost" id="m-cancel">Kembali</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
    (m) => {
      m.querySelector("#c-title").focus();
      m.querySelector("#m-cancel").onclick = showCards;
      m.querySelector("#m-save").onclick = async () => {
        try {
          await call("save_card", { id: card ? card.id : null, title: m.querySelector("#c-title").value, text: m.querySelector("#c-text").value });
          showCards();
        } catch (_) {}
      };
    }
  );
}

function showBroadcast(preIds, preText) {
  const pre = new Set(preIds || (state.activeId ? [state.activeId] : []));
  const cards = state.cards || [];
  openModal(
    `<h2>Kirim teks ke beberapa akun</h2>
     <p class="small">Teks diisi ke kolom chat tiap akun yang dipilih. Akun yang belum terbuka akan dimuat di latar. Maksimal 12 akun.</p>
     ${cards.length ? `<div class="field"><label for="b-card">Ambil dari kartu</label><select id="b-card"><option value="">Pilih kartu…</option>${cards.map((c) => `<option value="${esc(c.id)}">${esc(c.title)}</option>`).join("")}</select></div>` : ""}
     <div class="field"><label for="b-text">Teks</label><textarea id="b-text" rows="6" maxlength="8000">${esc(preText || "")}</textarea></div>
     <div class="field"><label>Akun tujuan</label>
       <div class="pick-list checks">${state.accounts.map((a) => `<label class="check"><input type="checkbox" value="${esc(a.id)}" ${pre.has(a.id) ? "checked" : ""}/> <span class="dot" style="background:${esc(a.color)}"></span>${esc(a.label)} <span class="small">${esc(siteName(a.url))}</span></label>`).join("")}</div></div>
     <label class="check"><input type="checkbox" id="b-send" /> Langsung kirim setelah diisi</label>
     <p class="small">Tanpa centang ini, teks hanya diisi dan kamu sendiri yang menekan kirim di tiap akun.</p>
     <div class="modal-actions"><button class="btn btn-ghost" id="m-cancel">Batal</button><button class="btn btn-primary" id="m-go">Isi teks</button></div>`,
    (m) => {
      m.querySelector("#m-cancel").onclick = closeModal;
      const sel = m.querySelector("#b-card");
      if (sel) sel.onchange = () => { const c = cards.find((x) => x.id === sel.value); if (c) m.querySelector("#b-text").value = c.text; };
      const sendBox = m.querySelector("#b-send");
      sendBox.onchange = () => { m.querySelector("#m-go").textContent = sendBox.checked ? "Isi & kirim" : "Isi teks"; };
      m.querySelector("#b-text").focus();
      m.querySelector("#m-go").onclick = async () => {
        const ids = Array.from(m.querySelectorAll(".checks input:checked")).map((x) => x.value);
        const text = m.querySelector("#b-text").value;
        if (!text.trim()) { toast("Teks masih kosong.", true); return; }
        if (!ids.length) { toast("Pilih minimal satu akun.", true); return; }
        closeModal();
        await sendText(ids, text, sendBox.checked);
      };
    }
  );
}

async function sendText(ids, text, send) {
  toast(ids.length > 1 ? `Mengisi teks ke ${ids.length} akun…` : "Mengisi teks…");
  try {
    const r = await invoke("insert_text", { ids, text, send });
    await call("get_state").catch(() => {});
    if (r.failed.length) toast(`Berhasil di ${r.ok} akun. Kolom chat tidak ditemukan di: ${r.failed.join(", ")}`, true);
    else toast(send ? `Terkirim ke ${r.ok} akun` : `Teks sudah diisi di ${r.ok} akun`);
  } catch (e) { toast(String(e), true); }
}

// --------------------------------------------------------- palet perintah
function showPalette() {
  const actions = [
    ["Beranda", goHome],
    ["Tambah akun", () => showAccountDialog(null)],
    ["Bagi layar", toggleSplit],
    ["Grup akun", showGroups],
    ["Koneksi (VLESS, VMess, SSH, SOCKS5, HTTP)", () => showConn()],
    ["Kartu teks", showCards],
    ["Kirim teks ke beberapa akun", () => showBroadcast()],
    ["Segarkan kuota", () => refreshQuota(null)],
    ["Mode mini", toggleMini],
    ["Kunci (PIN)", lockNow],
    ["Pengaturan", showSettings],
  ];
  openModal(
    `<input type="text" id="pal-q" class="pal-input" placeholder="Cari akun atau perintah…" autocomplete="off" />
     <div class="pal-list" id="pal-list"></div>`,
    (m) => {
      const q = m.querySelector("#pal-q");
      const list = m.querySelector("#pal-list");
      let items = [], sel = 0;
      const draw = () => {
        const t = q.value.trim().toLowerCase();
        items = state.accounts.filter((a) => !t || a.label.toLowerCase().includes(t) || (a.group || "").toLowerCase().includes(t))
          .map((a) => ({ label: a.label, sub: siteName(a.url) + (a.group ? " · " + a.group : ""), run: () => call("switch_account", { id: a.id }) }))
          .concat(actions.filter(([n]) => !t || n.toLowerCase().includes(t)).map(([n, f]) => ({ label: n, sub: "perintah", run: f })));
        sel = Math.min(sel, Math.max(0, items.length - 1));
        list.innerHTML = items.map((it, i) => `<button class="pal-item ${i === sel ? "on" : ""}" data-i="${i}"><span>${esc(it.label)}</span><span class="small">${esc(it.sub)}</span></button>`).join("") || '<div class="empty">Tidak ada yang cocok.</div>';
      };
      const run = (i) => { const it = items[i]; if (!it) return; closeModal(); Promise.resolve(it.run()).catch(() => {}); };
      q.addEventListener("input", () => { sel = 0; draw(); });
      q.addEventListener("keydown", (e) => {
        if (e.key === "ArrowDown") { sel = Math.min(items.length - 1, sel + 1); draw(); e.preventDefault(); }
        else if (e.key === "ArrowUp") { sel = Math.max(0, sel - 1); draw(); e.preventDefault(); }
        else if (e.key === "Enter") run(sel);
      });
      list.onclick = (e) => { const b = e.target.closest("[data-i]"); if (b) run(Number(b.dataset.i)); };
      draw();
      q.focus();
    }
  );
}

async function toggleMini() {
  await call("set_mini", { on: !state.mini }).catch(() => {});
}

async function refreshQuota(id) {
  if (!id && state && state.openIds.length === 0) {
    toast("Belum ada akun yang terbuka. Klik ⟳ di akun tertentu untuk membaca kuotanya.");
    return;
  }
  await call("refresh_quota", { id }).catch(() => {});
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
  } catch (_) {
    const ta = document.createElement("textarea");
    ta.value = text;
    document.body.appendChild(ta);
    ta.select();
    document.execCommand("copy");
    ta.remove();
  }
}

window.addEventListener("DOMContentLoaded", async () => {
  bind();
  // Aplikasi memberi tahu saat kuota baru terbaca.
  try {
    await window.__TAURI__.event.listen("mm://state", () => call("get_state").catch(() => {}));
  } catch (_) { /* abaikan */ }
  // Perbarui tulisan "x mnt lalu".
  setInterval(() => { if (state && $("menu").classList.contains("hidden")) render(); }, 30000);
  await call("get_state").catch(() => {});
  // Ambil ulang sekali setelah akun terakhir dibuka otomatis saat start.
  setTimeout(() => call("get_state").catch(() => {}), 1200);
});


// ------------------------------------------------------- tampilan v0.6
// Menu kiri (lajur ikon), halaman Beranda dan ilustrasi. Semua gambar di
// sini digambar sendiri sebagai SVG; tidak ada logo situs lain.

const ICONS = {
  home: '<path d="M3.5 11 12 4l8.5 7"/><path d="M5.5 9.8V20h4.5v-6h4v6h4.5V9.8"/>',
  users: '<circle cx="9" cy="8" r="3.4"/><path d="M2.8 20c.8-3.6 3.3-5.6 6.2-5.6s5.4 2 6.2 5.6"/><path d="M15.8 4.8a3.4 3.4 0 0 1 0 6.5"/><path d="M18 14.9c1.9.7 3 2.4 3.3 5.1"/>',
  split: '<rect x="3" y="4.5" width="18" height="15" rx="2.5"/><path d="M12 4.5v15"/>',
  broadcast: '<circle cx="12" cy="12" r="1.9"/><path d="M8.3 8.3a5.2 5.2 0 0 0 0 7.4"/><path d="M15.7 8.3a5.2 5.2 0 0 1 0 7.4"/><path d="M5.5 5.5a9.2 9.2 0 0 0 0 13"/><path d="M18.5 5.5a9.2 9.2 0 0 1 0 13"/>',
  book: '<path d="M12 6.6C10.2 5.1 7.7 4.6 4 4.6v13.8c3.7 0 6.2.5 8 2 1.8-1.5 4.3-2 8-2V4.6c-3.7 0-6.2.5-8 2z"/><path d="M12 6.6v13.8"/>',
  tag: '<path d="M3.5 12V4.6a1 1 0 0 1 1-1h7.4l8.4 8.4a1.4 1.4 0 0 1 0 2l-6.4 6.4a1.4 1.4 0 0 1-2 0z"/><circle cx="8.2" cy="8.2" r="1.4"/>',
  globe: '<circle cx="12" cy="12" r="8.8"/><path d="M3.2 12h17.6"/><path d="M12 3.2c2.4 2.5 3.6 5.4 3.6 8.8s-1.2 6.3-3.6 8.8c-2.4-2.5-3.6-5.4-3.6-8.8S9.6 5.7 12 3.2z"/>',
  gear: '<circle cx="12" cy="12" r="3.2"/><path d="M12 2.8v2.6M12 18.6v2.6M2.8 12h2.6M18.6 12h2.6M5.5 5.5l1.9 1.9M16.6 16.6l1.9 1.9M5.5 18.5l1.9-1.9M16.6 7.4l1.9-1.9"/>',
  lock: '<rect x="5" y="10.5" width="14" height="10" rx="2.2"/><path d="M8 10.5V7.6a4 4 0 0 1 8 0v2.9"/>',
  info: '<circle cx="12" cy="12" r="8.8"/><path d="M12 11v5.6"/><path d="M12 7.7v.1"/>',
  search: '<circle cx="11" cy="11" r="6.4"/><path d="m20 20-4.2-4.2"/>',
  moon: '<path d="M20 14.6A8 8 0 1 1 9.4 4a6.4 6.4 0 0 0 10.6 10.6z"/>',
  sun: '<circle cx="12" cy="12" r="3.8"/><path d="M12 2.6v2M12 19.4v2M2.6 12h2M19.4 12h2M5.4 5.4l1.4 1.4M17.2 17.2l1.4 1.4M5.4 18.6l1.4-1.4M17.2 6.8l1.4-1.4"/>',
  panel: '<rect x="3" y="4.5" width="18" height="15" rx="2.5"/><path d="M9 4.5v15"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
};
function ico(name, cls = "ico") {
  return `<svg class="${cls}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[name] || ""}</svg>`;
}

const NAV = [
  ["home", "Beranda", "home"],
  ["accounts", "Akun", "users"],
  ["split", "Bagi Layar", "split"],
  ["broadcast", "Kirim ke Banyak", "broadcast"],
  ["cards", "Kartu Teks", "book"],
  ["groups", "Grup", "tag"],
  ["conn", "Koneksi", "globe"],
  ["settings", "Pengaturan", "gear"],
];

function goHome() { return call("set_home", { on: true }).catch(() => {}); }
function goAccounts() { return call("set_home", { on: false }).catch(() => {}); }

async function navAction(key) {
  if (key === "home") return goHome();
  if (key === "accounts") return goAccounts();
  if (key === "split") { if (state.home) await goAccounts(); return toggleSplit(); }
  if (key === "broadcast") return showBroadcast();
  if (key === "cards") return showCards();
  if (key === "groups") return showGroups();
  if (key === "conn") return showConn();
  if (key === "settings") return showSettings();
}

function renderRail() {
  const cur = state.home ? "home" : "accounts";
  const el = $("rail-items");
  const html = NAV.map(([k, label, icon]) => {
    const on = k === cur || (k === "split" && !state.home && !!state.splitId);
    return `<button class="nav-item ${on ? "on" : ""}" data-go="${k}" title="${esc(label)}">${ico(icon)}<span class="nav-label">${esc(label)}</span>${
      k === "accounts" && state.accounts.length ? `<span class="nav-count">${state.accounts.length}</span>` : ""}</button>`;
  }).join("");
  if (el.dataset.html !== html) { el.innerHTML = html; el.dataset.html = html; }
  $("bc-ver").textContent = "Versi " + state.version;
}

// Ilustrasi kartu menu (200×140).
const ART = {
  accounts: `<rect x="44" y="34" width="112" height="30" rx="9" fill="#fff" opacity=".55"/>
    <rect x="34" y="52" width="132" height="34" rx="10" fill="#fff" opacity=".8"/>
    <rect x="24" y="74" width="152" height="40" rx="11" fill="#fff"/>
    <circle cx="46" cy="94" r="11" fill="#7c5cff"/><text x="46" y="98" font-size="11" font-weight="700" fill="#fff" text-anchor="middle">M</text>
    <rect x="64" y="86" width="62" height="6" rx="3" fill="#2b2650" opacity=".8"/><rect x="64" y="98" width="88" height="5" rx="2.5" fill="#3fd9c3"/>
    <circle cx="48" cy="69" r="8" fill="#00c2a8"/><rect x="62" y="65" width="54" height="5" rx="2.5" fill="#2b2650" opacity=".5"/>
    <circle cx="153" cy="30" r="5" fill="#ffd166"/><circle cx="30" cy="40" r="3" fill="#fff"/>`,
  split: `<rect x="22" y="26" width="156" height="94" rx="12" fill="#fff"/><rect x="22" y="26" width="156" height="14" rx="7" fill="#2b2650" opacity=".85"/>
    <circle cx="32" cy="33" r="2.5" fill="#ff6b6b"/><circle cx="40" cy="33" r="2.5" fill="#ffd166"/><circle cx="48" cy="33" r="2.5" fill="#2ecc71"/>
    <rect x="98" y="44" width="4" height="70" rx="2" fill="#8b5cf6"/>
    <rect x="30" y="50" width="56" height="12" rx="6" fill="#e7e2ff"/><rect x="40" y="68" width="48" height="12" rx="6" fill="#7c5cff"/><rect x="30" y="86" width="44" height="12" rx="6" fill="#e7e2ff"/>
    <rect x="110" y="50" width="56" height="12" rx="6" fill="#d9f7f2"/><rect x="120" y="68" width="48" height="12" rx="6" fill="#00c2a8"/><rect x="110" y="86" width="40" height="12" rx="6" fill="#d9f7f2"/>`,
  broadcast: `<circle cx="70" cy="76" r="30" fill="#fff"/><path d="M58 76l24-12-6 26-6-8z" fill="#7c5cff"/>
    <path d="M100 76h26M98 60l28-16M98 92l28 16" stroke="#fff" stroke-width="3" stroke-dasharray="4 5" stroke-linecap="round"/>
    <circle cx="146" cy="40" r="13" fill="#ff6b6b"/><circle cx="152" cy="76" r="13" fill="#00c2a8"/><circle cx="146" cy="112" r="13" fill="#ffb020"/>
    <text x="146" y="44" font-size="11" font-weight="700" fill="#fff" text-anchor="middle">A</text><text x="152" y="80" font-size="11" font-weight="700" fill="#fff" text-anchor="middle">B</text><text x="146" y="116" font-size="11" font-weight="700" fill="#fff" text-anchor="middle">C</text>
    <circle cx="30" cy="34" r="4" fill="#fff" opacity=".8"/>`,
  cards: `<rect x="58" y="22" width="90" height="62" rx="10" fill="#fff" opacity=".6" transform="rotate(8 103 53)"/>
    <rect x="46" y="34" width="104" height="72" rx="11" fill="#fff"/>
    <rect x="58" y="46" width="52" height="7" rx="3.5" fill="#2b2650" opacity=".85"/>
    <rect x="58" y="60" width="80" height="5" rx="2.5" fill="#b8b2d8"/><rect x="58" y="71" width="72" height="5" rx="2.5" fill="#b8b2d8"/><rect x="58" y="82" width="60" height="5" rx="2.5" fill="#b8b2d8"/>
    <rect x="120" y="92" width="44" height="22" rx="11" fill="#8b5cf6"/><text x="142" y="107" font-size="10" font-weight="700" fill="#fff" text-anchor="middle">Kirim</text>`,
  groups: `<path d="M30 46a8 8 0 0 1 8-8h30l9 9h62a8 8 0 0 1 8 8v52a8 8 0 0 1-8 8H38a8 8 0 0 1-8-8z" fill="#fff"/>
    <rect x="44" y="62" width="42" height="16" rx="8" fill="#7c5cff"/><rect x="92" y="62" width="40" height="16" rx="8" fill="#00c2a8"/>
    <rect x="44" y="84" width="34" height="16" rx="8" fill="#ffb020"/><rect x="84" y="84" width="48" height="16" rx="8" fill="#ff6b6b"/>
    <circle cx="160" cy="34" r="5" fill="#fff" opacity=".8"/>`,
  conn: `<circle cx="96" cy="74" r="40" fill="#fff"/><ellipse cx="96" cy="74" rx="18" ry="40" fill="none" stroke="#b8b2d8" stroke-width="3"/>
    <path d="M56 74h80M62 54h68M62 94h68" stroke="#b8b2d8" stroke-width="3"/>
    <path d="M140 66l18 6v13c0 11-8 18-18 22-10-4-18-11-18-22V72z" fill="#00c2a8"/><path d="M132 86l6 6 11-12" stroke="#fff" stroke-width="3.2" fill="none" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="40" cy="36" r="5" fill="#ffd166"/><circle cx="34" cy="108" r="3" fill="#fff"/>`,
};
const TILES = [
  ["accounts", "Akun", "linear-gradient(135deg,#c9d6ff,#e2d1ff)"],
  ["split", "Bagi Layar", "linear-gradient(135deg,#d7c6ff,#b7c8ff)"],
  ["broadcast", "Kirim ke Banyak", "linear-gradient(135deg,#bfb6ff,#9fc3ff)"],
  ["cards", "Kartu Teks", "linear-gradient(135deg,#ffe1c2,#e8c9ff)"],
  ["groups", "Grup", "linear-gradient(135deg,#c5f1e9,#c9d3ff)"],
  ["conn", "Koneksi", "linear-gradient(135deg,#b5ecf5,#c8c1ff)"],
];

const HERO_ART = `<svg viewBox="0 0 460 300" class="hero-svg" aria-hidden="true">
  <defs>
    <linearGradient id="hg-ring" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#5b8cff"/><stop offset=".55" stop-color="#a35cff"/><stop offset="1" stop-color="#ff9f43"/></linearGradient>
    <linearGradient id="hg-win" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff" stop-opacity=".22"/><stop offset="1" stop-color="#ffffff" stop-opacity=".08"/></linearGradient>
    <clipPath id="hg-clip"><circle cx="330" cy="150" r="62"/></clipPath>
  </defs>
  <circle cx="330" cy="150" r="128" fill="none" stroke="url(#hg-ring)" stroke-width="10" opacity=".9"/>
  <circle cx="330" cy="150" r="96" fill="none" stroke="#ffffff" stroke-opacity=".12" stroke-width="2" stroke-dasharray="3 9"/>
  <g transform="rotate(-8 150 120)">
    <rect x="70" y="56" width="168" height="112" rx="16" fill="url(#hg-win)" stroke="#fff" stroke-opacity=".25"/>
    <circle cx="96" cy="84" r="12" fill="#7c5cff"/><text x="96" y="88.5" font-size="12" font-weight="700" fill="#fff" text-anchor="middle">M</text>
    <rect x="116" y="77" width="74" height="7" rx="3.5" fill="#fff" opacity=".85"/><rect x="116" y="89" width="50" height="5" rx="2.5" fill="#fff" opacity=".45"/>
    <rect x="86" y="112" width="134" height="8" rx="4" fill="#fff" opacity=".15"/><rect x="86" y="112" width="96" height="8" rx="4" fill="#3fd9c3"/>
    <rect x="86" y="132" width="134" height="8" rx="4" fill="#fff" opacity=".15"/><rect x="86" y="132" width="52" height="8" rx="4" fill="#ffb020"/>
  </g>
  <g transform="rotate(6 160 220)">
    <rect x="96" y="176" width="150" height="80" rx="14" fill="url(#hg-win)" stroke="#fff" stroke-opacity=".25"/>
    <circle cx="120" cy="202" r="11" fill="#00c2a8"/><text x="120" y="206" font-size="11" font-weight="700" fill="#fff" text-anchor="middle">C</text>
    <rect x="138" y="196" width="80" height="6" rx="3" fill="#fff" opacity=".8"/><rect x="138" y="207" width="52" height="5" rx="2.5" fill="#fff" opacity=".4"/>
    <rect x="112" y="228" width="118" height="8" rx="4" fill="#fff" opacity=".15"/><rect x="112" y="228" width="70" height="8" rx="4" fill="#8b9dff"/>
  </g>
  <circle cx="330" cy="150" r="70" fill="#1b1442" stroke="#fff" stroke-opacity=".7" stroke-width="4"/>
  <image href="logo.png" x="276" y="96" width="108" height="108" clip-path="url(#hg-clip)"/>
  <circle cx="232" cy="40" r="4" fill="#ffd166"/><circle cx="430" cy="252" r="5" fill="#ff9f43"/><circle cx="420" cy="40" r="3" fill="#fff" opacity=".7"/><circle cx="60" cy="236" r="3" fill="#fff" opacity=".5"/>
  <path d="M446 104l3 8 8 3-8 3-3 8-3-8-8-3 8-3z" fill="#fff" opacity=".85"/><path d="M200 22l2 5 5 2-5 2-2 5-2-5-5-2 5-2z" fill="#fff" opacity=".7"/>
</svg>`;

// Situs di baris "Situs AI": monogram warna sendiri, bukan logo situsnya.
const HOME_SITES = [
  ["Muse", "#7c5cff"], ["ChatGPT", "#10a37f"], ["Gemini", "#3a7bff"], ["Claude", "#d97757"],
  ["DeepSeek", "#4d6bfe"], ["Grok", "#2b2650"], ["Manus", "#e0a100"],
];

function lastAccount() {
  if (!state.accounts.length) return null;
  const act = state.accounts.find((a) => a.id === state.activeId);
  if (act) return act;
  return [...state.accounts].sort((a, b) => (b.lastUsedMs || 0) - (a.lastUsedMs || 0))[0];
}

function renderHome() {
  const el = $("home");
  if (!state.home || state.mini) { if (el.innerHTML) el.innerHTML = ""; return; }
  const accs = state.accounts;
  const last = lastAccount();
  const known = accs.filter((a) => isMuse(a.url) && tokenInfo(a.quota));
  const tokTotal = known.reduce((s, a) => s + tokenInfo(a.quota).n, 0);
  const approx = known.some((a) => tokenInfo(a.quota).approx);
  const profiles = (state.conn && state.conn.profiles) ? state.conn.profiles.length : 0;
  const stats = [
    [String(accs.length), "Akun", "accounts"],
    [String(state.openIds.length), "Sedang terbuka", "accounts"],
    [String(groupNames().length), "Grup", "groups"],
    [String((state.cards || []).length), "Kartu teks", "cards"],
    [String(profiles), "Profil koneksi", "conn"],
    known.length ? [(approx ? "±" : "") + fmtTokens(tokTotal), `Token tambahan (${known.length} akun)`, "accounts"] : ["–", "Token tambahan belum terbaca", "accounts"],
  ];
  const recent = [...accs].filter((a) => a.lastUsedMs).sort((a, b) => b.lastUsedMs - a.lastUsedMs).slice(0, 6);
  const max = maxTokens();
  const resume = !accs.length
    ? `<button class="btn-orange" data-act="add">${ico("plus")} Tambah akun pertama</button>`
    : `<button class="btn-orange" data-act="open" data-id="${esc(last.id)}" title="Buka ${esc(last.label)}">Lanjutkan: ${esc(last.label)}</button>
       <button class="btn-glass" data-act="add">${ico("plus")} Tambah Akun</button>`;
  el.innerHTML = `
    <div class="hero">
      <div class="hero-text">
        <span class="hero-chip">MULTI-MUSE · WINDOWS</span>
        <h1>Semua akun AI-mu.<br />Satu ruang kerja di PC.</h1>
        <p>Muse, ChatGPT, Gemini, Claude, DeepSeek, Grok dan lainnya, masing-masing dengan login sendiri. Pantau kuota semua akun Muse, bagi layar, dan kirim teks ke banyak akun sekaligus.</p>
        <div class="hero-btns">${resume}</div>
      </div>
      <div class="hero-art">${HERO_ART}</div>
    </div>
    <div class="stats">${stats.map(([n, l, go]) => `<button class="stat" data-go="${go}"><b>${esc(n)}</b><span>${esc(l)}</span></button>`).join("")}</div>
    <div class="tiles">${TILES.map(([k, label, bg]) => `<button class="tile" data-go="${k}" style="background:${bg}"><svg viewBox="0 0 200 140" aria-hidden="true">${ART[k]}</svg><span>${esc(label)}</span></button>`).join("")}</div>
    <div class="quick">
      <button class="q-btn grad" data-go="broadcast">${ico("broadcast")} Kirim ke Banyak</button>
      <button class="q-btn" data-act="add">${ico("plus")} Tambah Akun</button>
      <button class="q-btn" data-go="cards">${ico("book")} Kartu Teks</button>
      <button class="q-btn" data-go="groups">${ico("tag")} Grup</button>
      <button class="q-btn orange" data-go="split">${ico("split")} Bagi Layar</button>
    </div>
    <div class="sec-title">Situs AI</div>
    <div class="services">${HOME_SITES.map(([name, color]) => {
      const n = accs.filter((a) => siteName(a.url) === name).length;
      return `<div class="svc"><button class="svc-main" data-site="${esc(name)}" title="${n ? `Tampilkan ${n} akun ${esc(name)}` : `Belum ada akun ${esc(name)}`}"><span class="svc-ico" style="background:${color}">${esc(name[0])}</span><span class="svc-name">${esc(name)}</span>${n ? `<span class="svc-n">${n}</span>` : ""}</button><button class="svc-add" data-add-site="${esc(name)}" title="Tambah akun ${esc(name)}">+ Tambah</button></div>`;
    }).join("")}</div>
    ${recent.length ? `<div class="sec-title">Terakhir dipakai</div>
    <div class="recent">${recent.map((a) => {
      const pos = state.accounts.findIndex((x) => x.id === a.id) + 1;
      const t = isMuse(a.url) ? tokenInfo(a.quota) : null;
      const sub = a.note ? a.note.split("\n")[0] : siteName(a.url) + (a.group ? " · " + a.group : "");
      const live = state.openIds.includes(a.id);
      return `<button class="rc" data-act="open" data-id="${esc(a.id)}" title="Buka ${esc(a.label)}">
        <span class="avatar" style="background:${esc(a.color)}">${esc(initials(a.label))}<span class="num">${pos}</span>${live ? '<span class="live"></span>' : ""}</span>
        <span class="rc-text"><span class="rc-name">${esc(a.label)}</span><span class="rc-sub">${a.note ? "📝 " : ""}${esc(sub)}</span>
        ${t ? `<span class="rc-tok ${tokenLevel(t.n, max)}"><i></i>${esc((t.approx ? "±" : "") + fmtTokens(t.n))} token</span>` : ""}</span></button>`;
    }).join("")}</div>` : ""}
    <div class="home-foot">Dibuat Oleh <strong>Harindra Darmawan</strong> · By <strong>Vibetool.Id</strong> · Semua data tersimpan di komputer ini saja.</div>`;
}

function bindHome() {
  $("rail-items").addEventListener("click", (e) => {
    const b = e.target.closest("[data-go]");
    if (b) navAction(b.dataset.go);
  });
  $("home").addEventListener("click", (e) => {
    const add = e.target.closest("[data-add-site]");
    if (add) {
      const hit = SITES.find(([n]) => n === add.dataset.addSite);
      showAccountDialog(null, hit ? hit[1] : null);
      return;
    }
    const site = e.target.closest("[data-site]");
    if (site) {
      filter = site.dataset.site;
      $("search").value = filter;
      groupFilter = "";
      goAccounts();
      return;
    }
    const act = e.target.closest("[data-act]");
    if (act) {
      if (act.dataset.act === "add") showAccountDialog(null);
      if (act.dataset.act === "open") call("switch_account", { id: act.dataset.id }).catch(() => {});
      return;
    }
    const go = e.target.closest("[data-go]");
    if (go) navAction(go.dataset.go);
  });
  $("btn-search").onclick = showPalette;
  $("btn-theme").onclick = () => call("set_theme", { theme: state.settings.theme === "light" ? "dark" : "light" }).catch(() => {});
  $("btn-collapse-2").onclick = () => $("btn-collapse").click();
  $("btn-collapse").innerHTML = ico("panel");
  $("btn-collapse-2").innerHTML = ico("panel");
  $("btn-lock").innerHTML = ico("lock");
  $("btn-about").innerHTML = ico("info");
  document.querySelector('[data-ico="search"]').innerHTML = ico("search");
}

// ------------------------------------------------------------- koneksi
// Satu jalur koneksi untuk semua akun: VLESS, VMess, Tunnel SSH, Proxy
// SOCKS5 atau Proxy HTTP. Data rahasia (UUID, kata sandi, kunci) tidak
// pernah dikirim ke panel ini; aplikasi menyimpannya terenkripsi.

const CONN_KINDS = [
  ["ssh", "Tunnel SSH"],
  ["socks", "Proxy SOCKS5"],
  ["http", "Proxy HTTP"],
  ["vless", "VLESS"],
  ["vmess", "VMess"],
];
const CONN_PORT = { ssh: 22, socks: 1080, http: 8080 };
let connMode = null;

function connKindLabel(k) {
  return (CONN_KINDS.find(([x]) => x === k) || [k, k])[1];
}

function connActive() {
  const c = state && state.conn;
  if (!c || !c.activeId) return null;
  return c.profiles.find((p) => p.id === c.activeId) || null;
}

function connStatus() {
  const c = state.conn || {};
  const p = connActive();
  if (!p) return { cls: "off", title: "Langsung", line: "Tanpa koneksi tambahan. Akun tersambung langsung ke Muse." };
  switch (c.state) {
    case "online":
      return { cls: "ok", title: `Tersambung lewat ${p.name}`, line: (c.ip ? `IP keluar ${c.ip}` : "IP keluar belum terbaca") + (c.ms ? ` · ${c.ms} ms` : "") };
    case "starting":
    case "connecting":
      return { cls: "wait", title: `Menyambung ke ${p.name}…`, line: "Halaman Muse menunggu sampai koneksi siap." };
    default:
      return { cls: "bad", title: c.state === "error" ? `${p.name} gagal dijalankan` : `${p.name} terputus`, line: (c.message || "Koneksi belum tersambung.") + " Halaman Muse tidak dimuat langsung selama koneksi ini dipakai." };
  }
}

// Kunci ringkas status koneksi: dialog Koneksi digambar ulang bila berubah.
function connKey() {
  const c = state.conn || {};
  return [c.activeId, c.state, c.ip, c.ms, c.message, (c.profiles || []).length, c.hostKeyAlert ? c.hostKeyAlert.got : "", (c.logTail || []).length].join("|");
}

function renderConnPill() {
  const m = $("modal");
  if (m && m.dataset.view === "conn" && m.dataset.key !== connKey() && !m.querySelector("details[open]")) showConn();
  const el = $("conn-pill");
  if (!el || !state.conn) return;
  const st = connStatus();
  const p = connActive();
  el.className = "conn-pill " + st.cls;
  el.innerHTML = p
    ? `<span class="cdot"></span><span class="ctext">${esc(connKindLabel(p.kind))} · ${esc(p.name)}</span><span class="csub">${st.cls === "ok" ? esc(state.conn.ip || "tersambung") : st.cls === "wait" ? "menyambung…" : "terputus"}</span>`
    : `<span class="cdot"></span><span class="ctext">Koneksi: langsung</span><span class="csub">atur</span>`;
  el.title = st.title + " — " + st.line;
}

function showConn() {
  const c = state.conn || { profiles: [] };
  const active = connActive();
  if (connMode === null) connMode = active ? active.kind : "";
  const st = connStatus();
  const list = c.profiles.filter((p) => !connMode || p.kind === connMode);
  const alert = c.hostKeyAlert;
  const modeChips = [["", "Semua"]].concat(CONN_KINDS).map(([k, n]) =>
    `<button class="chip ${connMode === k ? "on" : ""}" data-mode="${k}">${esc(n)}${k ? `<span class="chip-n">${c.profiles.filter((p) => p.kind === k).length}</span>` : ""}</button>`).join("");
  openModal(
    `<h2>Koneksi</h2>
     <p class="small">Satu jalur koneksi dipakai semua akun. Selama koneksi dipakai, halaman Muse hanya dimuat lewat jalur ini. Bila jalurnya putus, halaman tidak dimuat langsung.</p>
     <div class="conn-flow ${st.cls}">
       <div class="cf-node"><span class="cf-ico">🖥</span><span>Perangkat ini</span></div>
       <div class="cf-line"></div>
       <div class="cf-node"><span class="cf-ico">🛰</span><span>${active ? esc(active.name) : "Langsung"}</span></div>
       <div class="cf-line"></div>
       <div class="cf-node"><span class="cf-ico">↗</span><span>Muse</span></div>
     </div>
     <div class="conn-status ${st.cls}">
       <div><div class="cs-title"><span class="cdot"></span>${esc(st.title)}</div><div class="small">${esc(st.line)}</div></div>
       <div class="cs-acts">${active ? `<button class="btn btn-sm" id="c-check">Tes koneksi</button><button class="btn btn-sm btn-ghost" id="c-off">Matikan</button>` : ""}</div>
     </div>
     ${c.gateMissing ? '<p class="small warn">Komponen koneksi (mm-gate.exe) tidak ada di folder aplikasi. Pasang ulang Multi-Muse.</p>' : ""}
     ${alert ? `<div class="conn-alert"><strong>Kunci server SSH berubah.</strong>
        <div class="small">Sejak terakhir tersambung, server memberi kunci yang berbeda. Bisa jadi server dipasang ulang, atau ada pihak lain di tengah jalan. Sambungan dihentikan sampai kamu memutuskan.</div>
        <div class="small mono">Kunci lama: ${esc(alert.known)}<br>Kunci baru: ${esc(alert.got)}</div>
        <div class="modal-actions"><button class="btn btn-sm" id="c-trust">Percayai kunci baru</button></div></div>` : ""}
     <div class="field"><label>Mode koneksi</label><div class="chips conn-modes">${modeChips}</div></div>
     <div class="cards conn-list">${list.length ? list.map((p) => `
       <div class="card-row ${p.id === c.activeId ? "on" : ""}" data-pid="${esc(p.id)}">
         <div class="card-main"><div class="card-title">${esc(p.name)} ${p.id === c.activeId ? '<span class="group-badge">dipakai</span>' : ""}</div>
           <div class="card-text">${esc(p.summary)} · ${esc(p.host)}:${p.port}</div>
           ${(p.notes || []).map((n) => `<div class="small warn">${esc(n)}</div>`).join("")}</div>
         <div class="card-acts">
           ${p.id === c.activeId ? "" : '<button class="btn btn-sm btn-primary" data-cact="use">Pakai</button>'}
           <button class="btn btn-sm" data-cact="edit">Ubah</button>
           <button class="btn btn-sm btn-ghost" data-cact="del">Hapus</button>
         </div>
       </div>`).join("") : `<div class="empty">Belum ada profil ${connMode ? esc(connKindLabel(connMode)) : "koneksi"}. Tambahkan di bawah.</div>`}</div>
     <div class="field"><label>Tambah profil</label><div class="chips">${CONN_KINDS.map(([k, n]) => `<button class="chip ghost" data-add="${k}">+ ${esc(n)}</button>`).join("")}</div></div>
     ${(c.logTail || []).length && active ? `<details class="small"><summary>Detail teknis</summary><pre class="log">${esc(c.logTail.join("\n"))}</pre></details>` : ""}
     <p class="small">Profil disimpan terenkripsi untuk pengguna Windows ini dan tidak ikut file cadangan.</p>
     <div class="modal-actions">${active ? '<button class="btn btn-ghost" id="c-direct">Pakai langsung</button>' : ""}<button class="btn btn-primary" id="m-cancel">Tutup</button></div>`,
    (m) => {
      m.dataset.view = "conn";
      m.dataset.key = connKey();
      m.querySelector("#m-cancel").onclick = closeModal;
      const q = (sel) => m.querySelector(sel);
      if (q("#c-check")) q("#c-check").onclick = async () => { await call("conn_check").catch(() => {}); toast("Memeriksa koneksi…"); };
      const off = async () => { await call("conn_use", { id: null }).catch(() => {}); showConn(); };
      if (q("#c-off")) q("#c-off").onclick = off;
      if (q("#c-direct")) q("#c-direct").onclick = off;
      if (q("#c-trust")) q("#c-trust").onclick = async () => { await call("conn_trust_key").catch(() => {}); showConn(); };
      q(".conn-modes").onclick = (e) => { const b = e.target.closest("[data-mode]"); if (b) { connMode = b.dataset.mode; showConn(); } };
      m.querySelectorAll("[data-add]").forEach((b) => (b.onclick = () => editConn(null, b.dataset.add)));
      q(".conn-list").onclick = async (e) => {
        const b = e.target.closest("[data-cact]");
        if (!b) return;
        const id = b.closest("[data-pid]").dataset.pid;
        const p = c.profiles.find((x) => x.id === id);
        if (b.dataset.cact === "use") {
          await call("conn_use", { id }).catch(() => {});
          toast(`Semua akun kini lewat ${p.name}.`);
          showConn();
        } else if (b.dataset.cact === "edit") editConn(p, p.kind);
        else if (b.dataset.cact === "del") {
          confirmDialog(`Hapus profil ${p.name}?`, p.id === c.activeId ? "Profil ini sedang dipakai. Setelah dihapus, akun kembali tersambung langsung." : "Profil koneksi ini akan dihapus.", "Hapus", async () => {
            await call("conn_delete", { id }).catch(() => {});
            showConn();
          });
        }
      };
    }
  );
}

// Tambah atau ubah satu profil koneksi.
function editConn(p, kind) {
  const isLink = kind === "vless" || kind === "vmess";
  const title = (p ? "Ubah " : "Tambah ") + connKindLabel(kind);
  const back = () => showConn();
  if (isLink) {
    openModal(
      `<h2>${esc(title)}</h2>
       <div class="field"><label for="c-link">Tautan ${esc(connKindLabel(kind))}</label>
         <textarea id="c-link" rows="4" spellcheck="false" autocomplete="off" placeholder="${kind}://…"></textarea>
         <div class="small">${p ? "Kosongkan bila hanya mengganti nama. Tautan lama tidak ditampilkan karena berisi data rahasia." : `Tempel tautan ${kind}:// dari penyedia server. Transport yang didukung: TCP (juga dengan header HTTP), WebSocket, gRPC, HTTPUpgrade dan XHTTP, dengan TLS atau REALITY.`}</div></div>
       <div class="field"><label for="c-name">Nama profil</label><input type="text" id="c-name" maxlength="60" placeholder="Contoh: VPS SG" value="${esc(p ? p.name : "")}" /></div>
       <div class="modal-actions"><button class="btn btn-ghost" id="m-back">Kembali</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
      (m) => {
        m.querySelector("#m-back").onclick = back;
        m.querySelector("#c-link").focus();
        m.querySelector("#m-save").onclick = async () => {
          const link = m.querySelector("#c-link").value.trim();
          const name = m.querySelector("#c-name").value.trim();
          if (!link && !p) { toast("Tempel tautannya dulu.", true); return; }
          if (link && !link.toLowerCase().startsWith(kind + "://")) { toast(`Tautan ini bukan ${kind}://. Pilih jenis yang sesuai.`, true); return; }
          try {
            await call("conn_add_link", { link, name, id: p ? p.id : null });
            connMode = kind;
            showConn();
          } catch (_) { /* pesan sudah tampil */ }
        };
      }
    );
    return;
  }
  const ssh = kind === "ssh";
  openModal(
    `<h2>${esc(title)}</h2>
     <div class="field"><label for="c-name">Nama profil</label><input type="text" id="c-name" maxlength="60" placeholder="Contoh: VPS SG" value="${esc(p ? p.name : "")}" /></div>
     <div class="row2">
       <div class="field"><label for="c-host">Alamat server</label><input type="text" id="c-host" maxlength="253" placeholder="sg.contoh.com atau 1.2.3.4" value="${esc(p ? p.host : "")}" /></div>
       <div class="field"><label for="c-port">Port</label><input type="number" id="c-port" min="1" max="65535" value="${p ? p.port : CONN_PORT[kind]}" /></div>
     </div>
     <div class="row2">
       <div class="field"><label for="c-user">Nama pengguna${ssh ? "" : " (opsional)"}</label><input type="text" id="c-user" maxlength="255" autocomplete="off" value="${esc(p ? p.user : "")}" /></div>
       <div class="field"><label for="c-pass">Kata sandi${ssh ? "" : " (opsional)"}</label><input type="password" id="c-pass" maxlength="1024" autocomplete="new-password" placeholder="${p && p.hasPassword ? "tetap yang lama" : ""}" /></div>
     </div>
     ${ssh ? `<div class="field"><label for="c-key">Kunci privat (opsional, ganti kata sandi)</label>
         <textarea id="c-key" rows="3" spellcheck="false" autocomplete="off" placeholder="${p && p.hasKey ? "tetap kunci yang lama" : "-----BEGIN OPENSSH PRIVATE KEY-----"}"></textarea></div>
       <div class="field"><label for="c-pp">Frasa sandi kunci (bila ada)</label><input type="password" id="c-pp" maxlength="1024" autocomplete="new-password" /></div>
       <p class="small">${p && p.hostKey ? `Kunci server yang dipercaya: <span class="mono">${esc(p.hostKey)}</span>. Bila kunci server berubah, Multi-Muse berhenti dan bertanya dulu.` : "Kunci server dicatat saat pertama tersambung. Bila nanti berubah, Multi-Muse berhenti dan bertanya dulu."}</p>` : `<p class="small">${kind === "socks" ? "SOCKS5" : "Proxy HTTP"} dipakai untuk semua halaman, termasuk HTTPS.</p>`}
     <div class="modal-actions"><button class="btn btn-ghost" id="m-back">Kembali</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
    (m) => {
      m.querySelector("#m-back").onclick = back;
      m.querySelector(p ? "#c-name" : "#c-host").focus();
      m.querySelector("#m-save").onclick = async () => {
        const v = (id) => (m.querySelector(id) ? m.querySelector(id).value : "");
        const port = Number(v("#c-port"));
        if (!v("#c-host").trim()) { toast("Alamat server wajib diisi.", true); return; }
        if (!(port >= 1 && port <= 65535)) { toast("Port harus 1 sampai 65535.", true); return; }
        try {
          await call("conn_save", {
            id: p ? p.id : null, kind, name: v("#c-name"), host: v("#c-host").trim(), port,
            user: v("#c-user").trim(), password: v("#c-pass"), privateKey: v("#c-key"), passphrase: v("#c-pp"),
          });
          connMode = kind;
          showConn();
        } catch (_) { /* pesan sudah tampil */ }
      };
    }
  );
}


// ------------------------------------------------------------- catatan
// Catatan singkat per akun: untuk apa akun ini dibuat. Tampil di kartu
// akun, ikut dicari dan ikut file cadangan.
const NOTE_MAX = 500;

function showNote(acc) {
  openModal(
    `<h2>Catatan akun</h2>
     <p class="small"><span class="dot" style="display:inline-block;vertical-align:middle;background:${esc(acc.color)}"></span> <strong>${esc(acc.label)}</strong>${acc.group ? " · " + esc(acc.group) : ""}</p>
     <div class="field"><label for="n-text">Untuk apa akun ini dibuat? <span class="small" id="n-count"></span></label>
       <textarea id="n-text" rows="5" maxlength="${NOTE_MAX}" placeholder="Contoh: Video bebas untuk klien A. Login pakai email kantor. Jangan dipakai untuk riset.">${esc(acc.note || "")}</textarea></div>
     <p class="small">Catatan tampil di kartu akun, ikut dicari di kolom Cari akun, dan ikut tersimpan di file cadangan.</p>
     <div class="modal-actions">${acc.note ? '<button class="btn btn-ghost" id="n-clear">Hapus catatan</button>' : ""}<button class="btn" id="m-cancel">Batal</button><button class="btn btn-primary" id="n-save">Simpan</button></div>`,
    (m) => {
      const ta = m.querySelector("#n-text");
      const count = () => { m.querySelector("#n-count").textContent = `(${ta.value.length}/${NOTE_MAX})`; };
      count();
      ta.addEventListener("input", count);
      ta.focus();
      ta.setSelectionRange(ta.value.length, ta.value.length);
      const save = async (note) => {
        try {
          await call("set_note", { id: acc.id, note });
          closeModal();
          toast(note.trim() ? "Catatan disimpan" : "Catatan dihapus");
        } catch (_) { /* pesan sudah tampil */ }
      };
      m.querySelector("#m-cancel").onclick = closeModal;
      m.querySelector("#n-save").onclick = () => save(ta.value);
      if (m.querySelector("#n-clear")) m.querySelector("#n-clear").onclick = () => save("");
      ta.addEventListener("keydown", (e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); save(ta.value); } });
    }
  );
}
