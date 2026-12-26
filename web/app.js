// Multi-Muse Web — dasbor akun
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id
"use strict";

const VERSION = "0.4.2";
const KEY = "multi-muse-web";
const COLORS = ["#7c5cff", "#00c2a8", "#ff6b6b", "#ffb020", "#3aa0ff", "#e056fd", "#2ecc71", "#ff7f50", "#a0a7c4", "#1abc9c"];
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

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const now = () => Date.now();
const newId = () => Math.random().toString(36).slice(2, 10) + now().toString(36).slice(-6);
const clamp = (s, n) => String(s == null ? "" : s).replace(/[\u0000-\u001f\u007f]/g, " ").trim().slice(0, n);
const clampMulti = (s, n) => String(s == null ? "" : s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, "").trim().slice(0, n);
const isColor = (c) => /^#[0-9a-fA-F]{6}$/.test(c || "");

function hostOf(url) { try { return new URL(url).hostname.replace(/^www\./, ""); } catch (_) { return ""; } }
function isMuse(url) { const h = hostOf(url); return h === "muse.ai" || h.endsWith(".muse.ai"); }
function siteName(url) { const h = hostOf(url); const s = SITES.find(([, u]) => hostOf(u) === h); return s ? s[0] : h; }

/** Hanya https, wajib ada host, tanpa nama pengguna/sandi di alamat. */
function normalizeUrl(raw) {
  let t = String(raw || "").trim();
  if (!t || t.length > 300) return null;
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(t)) t = "https://" + t;
  let u;
  try { u = new URL(t); } catch (_) { return null; }
  if (u.protocol !== "https:" || !u.hostname.includes(".") || u.username || u.password) return null;
  return u.href;
}

// ------------------------------------------------------------- penyimpanan

let data = load();
let groupFilter = "";
let query = "";
let sortMode = "";
try { sortMode = localStorage.getItem("mm-web-sort") || ""; } catch (_) { /* abaikan */ }
if (!["", "desc", "asc"].includes(sortMode)) sortMode = "";
let sync = { available: false, configured: false, setup: false, loggedIn: false, rev: 0, busy: false };

function blank() { return { accounts: [], cards: [], settings: { theme: "dark", hideNotice: false }, serverRev: 0 }; }

function sanitizeQuota(q) {
  if (!q || typeof q !== "object") return null;
  const pct = Number(q.planUsedPercent);
  const reset = Number(q.resetsAtMs);
  const upd = Number(q.updatedMs);
  return {
    planLabel: clamp(q.planLabel, 40),
    planUsedPercent: Number.isFinite(pct) && q.planUsedPercent !== null && q.planUsedPercent !== "" ? Math.max(0, Math.min(100, Math.round(pct))) : null,
    resetsAtMs: Number.isFinite(reset) && reset > 0 ? reset : null,
    extraValue: clamp(q.extraValue, 60),
    extraLeft: Number.isFinite(Number(q.extraLeft)) && q.extraLeft !== null && q.extraLeft !== "" && Number(q.extraLeft) >= 0 && Number(q.extraLeft) < 1e15 ? Math.round(Number(q.extraLeft)) : null,
    updatedMs: Number.isFinite(upd) && upd > 0 ? upd : 0,
  };
}

function sanitizeAccount(a, keepId) {
  if (!a || typeof a !== "object") return null;
  const label = clamp(a.label, 60);
  if (!label) return null;
  return {
    id: keepId && /^[A-Za-z0-9_-]{1,40}$/.test(a.id || "") ? a.id : newId(),
    label,
    note: clampMulti(a.note, 500),
    color: isColor(a.color) ? a.color : COLORS[0],
    pinned: !!a.pinned,
    url: normalizeUrl(a.url) || "https://muse.ai/",
    group: clamp(a.group, 30),
    createdMs: Number(a.createdMs) > 0 ? Number(a.createdMs) : now(),
    quota: sanitizeQuota(a.quota),
  };
}

function sanitizeCard(c, keepId) {
  if (!c || typeof c !== "object") return null;
  const title = clamp(c.title, 60), text = clampMulti(c.text, 8000);
  if (!title || !text) return null;
  return { id: keepId && /^[A-Za-z0-9_-]{1,40}$/.test(c.id || "") ? c.id : newId(), title, text };
}

function sanitizeData(d) {
  const out = blank();
  if (!d || typeof d !== "object") return out;
  const seen = new Set();
  for (const a of (Array.isArray(d.accounts) ? d.accounts : []).slice(0, 500)) {
    const x = sanitizeAccount(a, true);
    if (x && !seen.has(x.id)) { seen.add(x.id); out.accounts.push(x); }
  }
  for (const c of (Array.isArray(d.cards) ? d.cards : []).slice(0, 200)) {
    const x = sanitizeCard(c, true);
    if (x) out.cards.push(x);
  }
  const s = d.settings || {};
  out.settings.theme = s.theme === "light" ? "light" : "dark";
  out.settings.hideNotice = !!s.hideNotice;
  out.serverRev = Number(d.serverRev) || 0;
  return out;
}

function load() {
  try { return sanitizeData(JSON.parse(localStorage.getItem(KEY) || "null")); } catch (_) { return blank(); }
}

/** Data yang dibagi ke server (tanpa pengaturan tampilan browser ini). */
function shared() { return { accounts: data.accounts, cards: data.cards }; }

function save(push = true) {
  try { localStorage.setItem(KEY, JSON.stringify(data)); } catch (e) { toast("Gagal menyimpan di browser: " + e.message, true); }
  render();
  if (push && sync.loggedIn) pushServer();
}

// ---------------------------------------------------------------- tampilan

function toast(msg, isError = false) {
  const t = $("toast");
  t.textContent = msg;
  t.classList.toggle("error", !!isError);
  t.classList.remove("hidden");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => t.classList.add("hidden"), isError ? 6000 : 2500);
}

function fmtDate(ms) {
  return new Date(ms).toLocaleString("id-ID", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });
}

function untilText(ms) {
  const d = ms - now();
  if (d <= 0) return "sudah lewat waktu reset";
  const h = Math.floor(d / 3600000), m = Math.floor((d % 3600000) / 60000);
  if (h >= 48) return `${Math.floor(h / 24)} hari lagi`;
  if (h >= 1) return `${h} jam ${m} menit lagi`;
  return `${m} menit lagi`;
}

function agoText(ms) {
  const s = Math.floor((now() - ms) / 1000);
  if (s < 60) return "baru saja";
  if (s < 3600) return `${Math.floor(s / 60)} menit lalu`;
  if (s < 86400) return `${Math.floor(s / 3600)} jam lalu`;
  return fmtDate(ms);
}

const level = (p) => (p == null ? "" : p >= 90 ? "bad" : p >= 70 ? "warn" : "");

// ---------------------------------------------------------------- token
// "1B", "250M", "1,5 miliar", "120 juta", "1500000" → angka. Huruf K/M/B/T
// mengikuti tampilan Muse (bahasa Inggris), jadi M = juta.
function parseTokens(raw) {
  const t = String(raw || "").trim().toLowerCase().replace(/tokens?|token|left|tersisa/g, "").trim();
  if (!t) return null;
  const m = t.match(/^([\d][\d.,]*)\s*(k|m|b|t|rb|ribu|jt|juta|miliar|milyar|triliun)?$/);
  if (!m) return null;
  let num = m[1];
  if (m[2]) num = num.replace(",", ".");                 // "1,5 miliar"
  else num = num.replace(/[.,](?=\d{3}(\D|$))/g, "");    // "1.500.000" atau "1,500,000"
  const base = parseFloat(num.replace(",", "."));
  if (!Number.isFinite(base) || base < 0) return null;
  const mult = { k: 1e3, rb: 1e3, ribu: 1e3, m: 1e6, jt: 1e6, juta: 1e6, b: 1e9, miliar: 1e9, milyar: 1e9, t: 1e12, triliun: 1e12 }[m[2] || ""] || 1;
  const n = Math.round(base * mult);
  return n < 1e15 ? n : null;
}

// Sisa token sebuah akun: dari isian "Sisa token", atau dari teks Muse
// seperti "0% used (1B tokens left)".
function tokensLeft(q) {
  if (!q) return null;
  if (typeof q.extraLeft === "number" && Number.isFinite(q.extraLeft)) return q.extraLeft;
  const m = String(q.extraValue || "").match(/([\d][\d.,]*)\s*([KMBT])?\s*tokens?\s*left/i);
  return m ? parseTokens(m[1] + (m[2] || "")) : null;
}

function fmtTokens(n) {
  const units = [[1e12, "triliun"], [1e9, "miliar"], [1e6, "juta"], [1e3, "ribu"]];
  for (const [v, name] of units) {
    if (n >= v) {
      const x = n / v;
      return `${x.toLocaleString("id-ID", { maximumFractionDigits: x < 10 ? 2 : x < 100 ? 1 : 0 })} ${name}`;
    }
  }
  return Math.round(n).toLocaleString("id-ID");
}

function tokenLevel(n, max) {
  if (n <= 0) return "none";
  if (!(max > 0)) return "high";
  return n / max >= 0.5 ? "high" : n / max >= 0.15 ? "mid" : "low";
}

function sorted() {
  const base = data.accounts.slice().sort((a, b) => (b.pinned - a.pinned) || (a.createdMs - b.createdMs));
  if (!sortMode) return base;
  // Akun tanpa catatan token (atau bukan Muse) selalu di bawah.
  const keyed = base.map((a, i) => ({ a, i, k: isMuse(a.url) ? tokensLeft(a.quota) : null }));
  return keyed.sort((x, y) => {
    if (x.k === null && y.k === null) return x.i - y.i;
    if (x.k === null) return 1;
    if (y.k === null) return -1;
    return x.k !== y.k ? (sortMode === "asc" ? x.k - y.k : y.k - x.k) : x.i - y.i;
  }).map((x) => x.a);
}

function visible() {
  const q = query.trim().toLowerCase();
  return sorted().filter((a) => {
    if (groupFilter && a.group !== groupFilter) return false;
    if (!q) return true;
    return [a.label, a.note, a.group, siteName(a.url)].some((x) => (x || "").toLowerCase().includes(q));
  });
}

function quotaHtml(a, max = 0) {
  const q = a.quota;
  if (!q || (q.planUsedPercent == null && !q.resetsAtMs && !q.extraValue && q.extraLeft == null)) {
    return isMuse(a.url) ? `<div class="q"><div class="q-sub">Kuota belum dicatat. Tekan “Catat kuota” setelah melihat halaman Usage di Muse.</div></div>` : "";
  }
  const p = q.planUsedPercent;
  const lv = level(p);
  const resetPassed = q.resetsAtMs && q.resetsAtMs <= now();
  return `<div class="q">
    <div class="q-line"><span>${esc(q.planLabel || "Kuota")}</span><span class="q-val ${lv}">${p == null ? "–" : p + "% terpakai"}</span></div>
    ${p == null ? "" : `<div class="bar ${lv}"><i style="width:${Math.max(2, p)}%"></i></div>`}
    ${q.resetsAtMs ? `<div class="q-sub ${resetPassed ? "ready" : ""}">${resetPassed ? "Sudah lewat waktu reset (" + esc(fmtDate(q.resetsAtMs)) + "), catat ulang kuotanya" : "Reset " + esc(fmtDate(q.resetsAtMs)) + " · " + esc(untilText(q.resetsAtMs))}</div>` : ""}
    ${tokenHtml(q, max)}
    ${q.updatedMs ? `<div class="q-sub">Dicatat ${esc(agoText(q.updatedMs))}</div>` : ""}
  </div>`;
}

function tokenHtml(q, max) {
  const n = tokensLeft(q);
  if (n == null) return q.extraValue ? `<div class="q-sub">${esc(q.extraValue)}</div>` : "";
  return `<div class="q-tokens ${tokenLevel(n, max)}" title="${esc(Math.round(n).toLocaleString("id-ID"))} token"><span class="tok-dot"></span><b>${esc(n > 0 ? fmtTokens(n) : "0")}</b> token tersisa</div>`;
}

function render() {
  document.body.classList.toggle("light", data.settings.theme === "light");
  $("notice").classList.toggle("hidden", !!data.settings.hideNotice);
  $("foot-version").textContent = `Multi-Muse Web ${VERSION} · data tersimpan ${sync.loggedIn ? "di browser ini dan server kamu" : "di browser ini"}`;

  const groups = [...new Set(data.accounts.map((a) => a.group).filter(Boolean))].sort((a, b) => a.localeCompare(b));
  if (groupFilter && !groups.includes(groupFilter)) groupFilter = "";
  $("groups").innerHTML = groups.length
    ? [`<button class="chip ${groupFilter ? "" : "on"}" data-group="">Semua</button>`].concat(groups.map((g) => `<button class="chip ${g === groupFilter ? "on" : ""}" data-group="${esc(g)}">${esc(g)}</button>`)).join("")
    : "";

  const list0 = visible();
  const muse = data.accounts.filter((a) => isMuse(a.url));
  const noted = muse.filter((a) => a.quota && a.quota.planUsedPercent != null);
  const low = noted.filter((a) => a.quota.planUsedPercent < 70).length;
  const ready = muse.filter((a) => a.quota && a.quota.resetsAtMs && a.quota.resetsAtMs <= now()).length;
  const toks = muse.map((a) => tokensLeft(a.quota)).filter((n) => n != null);
  const max = toks.reduce((m, n) => Math.max(m, n), 0);
  $("sort").value = sortMode;
  $("summary").innerHTML = data.accounts.length
    ? `<div class="stat"><b>${data.accounts.length}</b><span>akun${list0.length !== data.accounts.length ? ` (${list0.length} tampil)` : ""}</span></div>
       <div class="stat"><b>${muse.length}</b><span>akun Muse</span></div>
       <div class="stat"><b>${low}</b><span>kuota masih longgar (&lt;70%)</span></div>
       <div class="stat"><b>${ready}</b><span>sudah lewat waktu reset</span></div>
       ${toks.length ? `<div class="stat"><b>${esc(fmtTokens(toks.reduce((s, n) => s + n, 0)))}</b><span>total sisa token (${toks.length} akun${toks.some((n) => n <= 0) ? ", " + toks.filter((n) => n <= 0).length + " habis" : ""})</span></div>` : ""}`
    : "";

  const list = visible();
  // Nomor tetap tiap akun = urutannya di daftar lengkap (bawaan).
  const numbers = new Map(data.accounts.slice().sort((a, b) => (b.pinned - a.pinned) || (a.createdMs - b.createdMs)).map((a, i) => [a.id, i + 1]));
  $("grid").innerHTML = list.length
    ? list.map((a) => `
      <article class="card" style="--c:${esc(a.color)}" data-id="${esc(a.id)}">
        <div class="card-head">
          <div class="avatar" style="background:${esc(a.color)}">${esc(a.label.slice(0, 1).toUpperCase())}<span class="num">${numbers.get(a.id)}</span></div>
          <div style="min-width:0;flex:1">
            <div class="card-title">${esc(a.label)}${a.pinned ? ' <span class="pin" title="Disematkan">★</span>' : ""}</div>
            <div class="card-sub"><span class="badge site">${esc(siteName(a.url))}</span>${a.group ? `<span class="badge">${esc(a.group)}</span>` : ""}</div>
          </div>
        </div>
        ${a.note ? `<div class="note">${esc(a.note)}</div>` : ""}
        ${quotaHtml(a, max)}
        <div class="card-actions">
          <a class="btn btn-sm btn-primary" href="${esc(a.url)}" target="_blank" rel="noopener noreferrer">Buka ↗</a>
          <button class="btn btn-sm" data-act="quota">Catat kuota</button>
          <button class="btn btn-sm" data-act="edit">Ubah</button>
          <button class="btn btn-sm btn-ghost" data-act="del" title="Hapus">✕</button>
        </div>
      </article>`).join("")
    : `<div class="empty">${data.accounts.length ? "Tidak ada akun yang cocok." : "Belum ada akun. Tekan “+ Tambah akun”, atau pulihkan file cadangan dari Multi-Muse Windows/Android di Pengaturan."}</div>`;

  $("sync-state").textContent = sync.busy ? "Menyinkronkan…" : sync.loggedIn ? "✓ Tersinkron ke server" : "";
}

// ------------------------------------------------------------------ dialog

function openModal(html, setup) {
  $("modal").innerHTML = html;
  $("modal-backdrop").classList.remove("hidden");
  if (setup) setup($("modal"));
}
function closeModal() { $("modal-backdrop").classList.add("hidden"); $("modal").innerHTML = ""; }

function confirmBox(title, body, yes, onYes, danger = true) {
  openModal(`<h2>${esc(title)}</h2><p>${esc(body)}</p>
    <div class="modal-actions"><button class="btn btn-ghost" id="m-no">Batal</button><button class="btn ${danger ? "btn-danger" : "btn-primary"}" id="m-yes">${esc(yes)}</button></div>`,
  (m) => { m.querySelector("#m-no").onclick = closeModal; m.querySelector("#m-yes").onclick = () => { closeModal(); onYes(); }; });
}

function accountDialog(acc) {
  const editing = !!acc;
  let color = acc ? acc.color : COLORS[data.accounts.length % COLORS.length];
  const preset = SITES.find(([, u]) => hostOf(u) === hostOf(acc ? acc.url : "https://muse.ai/"));
  const groups = [...new Set(data.accounts.map((a) => a.group).filter(Boolean))];
  openModal(`<h2>${editing ? "Ubah akun" : "Tambah akun"}</h2>
    <div class="field"><label for="f-label">Nama akun</label><input type="text" id="f-label" maxlength="60" value="${esc(acc ? acc.label : "")}" placeholder="Contoh: Kerja, Pribadi" /></div>
    <div class="field"><label for="f-site">Situs</label>
      <select id="f-site">${SITES.map(([n, u]) => `<option value="${esc(u)}" ${preset && preset[1] === u ? "selected" : ""}>${esc(n)}</option>`).join("")}<option value="custom" ${preset ? "" : "selected"}>Alamat lain…</option></select>
      <input type="text" id="f-url" class="${preset ? "hidden" : ""}" style="margin-top:8px" maxlength="300" placeholder="https://contoh.com/" value="${esc(acc && !preset ? acc.url : "")}" /></div>
    <div class="field"><label for="f-note">Catatan (opsional)</label><textarea id="f-note" rows="2" maxlength="500" placeholder="Contoh: email yang dipakai, tujuan akun">${esc(acc ? acc.note : "")}</textarea>
      <div class="small muted">Jangan simpan kata sandi di sini.</div></div>
    <div class="field"><label for="f-group">Grup (opsional)</label><input type="text" id="f-group" maxlength="30" list="f-groups" value="${esc(acc ? acc.group : groupFilter)}" />
      <datalist id="f-groups">${groups.map((g) => `<option value="${esc(g)}"></option>`).join("")}</datalist></div>
    <div class="field"><label>Warna</label><div class="colors">${COLORS.map((c) => `<button class="color ${c === color ? "on" : ""}" data-c="${c}" style="background:${c}" aria-label="${c}"></button>`).join("")}</div></div>
    <label class="check"><input type="checkbox" id="f-pin" ${acc && acc.pinned ? "checked" : ""}/> Sematkan di atas</label>
    <div class="modal-actions"><button class="btn btn-ghost" id="m-cancel">Batal</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
  (m) => {
    const site = m.querySelector("#f-site"), url = m.querySelector("#f-url");
    m.querySelector("#f-label").focus();
    site.onchange = () => { url.classList.toggle("hidden", site.value !== "custom"); if (site.value === "custom") url.focus(); };
    m.querySelector(".colors").onclick = (e) => {
      const b = e.target.closest("[data-c]"); if (!b) return;
      color = b.dataset.c;
      m.querySelectorAll(".color").forEach((x) => x.classList.toggle("on", x === b));
    };
    m.querySelector("#m-cancel").onclick = closeModal;
    m.querySelector("#m-save").onclick = () => {
      const label = clamp(m.querySelector("#f-label").value, 60);
      if (!label) { toast("Nama akun wajib diisi.", true); return; }
      const u = normalizeUrl(site.value === "custom" ? url.value : site.value);
      if (!u) { toast("Alamat situs harus https:// dan lengkap.", true); return; }
      const fields = { label, url: u, note: clampMulti(m.querySelector("#f-note").value, 500), group: clamp(m.querySelector("#f-group").value, 30), color, pinned: m.querySelector("#f-pin").checked };
      if (editing) Object.assign(acc, fields);
      else data.accounts.push(Object.assign({ id: newId(), createdMs: now(), quota: null }, fields));
      closeModal();
      save();
    };
  });
}

function toLocalInput(ms) {
  const d = new Date(ms);
  const p = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

function quotaDialog(acc) {
  const q = acc.quota || {};
  openModal(`<h2>Catat kuota: ${esc(acc.label)}</h2>
    <p>Buka akun di tab baru, lihat halaman Usage di Muse, lalu salin angkanya ke sini. Versi web tidak bisa membaca kuota otomatis karena tiap situs hanya bisa dibaca dari dalam sesinya sendiri.</p>
    <div class="row2">
      <div class="field"><label for="q-plan">Nama paket</label><input type="text" id="q-plan" maxlength="40" placeholder="Free plan" value="${esc(q.planLabel || "")}" /></div>
      <div class="field"><label for="q-pct">Terpakai (%)</label><input type="number" id="q-pct" min="0" max="100" step="1" value="${q.planUsedPercent == null ? "" : esc(q.planUsedPercent)}" /></div>
    </div>
    <div class="field"><label for="q-reset">Waktu reset</label><input type="datetime-local" id="q-reset" value="${q.resetsAtMs ? toLocalInput(q.resetsAtMs) : ""}" />
      <div class="small muted">Contoh dari Muse: “Weekly limit resets on Dec 21”.</div></div>
    <div class="row2">
      <div class="field"><label for="q-left">Sisa token</label><input type="text" id="q-left" maxlength="30" placeholder="1B, 250M, 1,5 miliar" value="${q.extraLeft != null ? esc(q.extraLeft) : ""}" /></div>
      <div class="field"><label for="q-extra">Teks token tambahan (opsional)</label><input type="text" id="q-extra" maxlength="60" placeholder="0% used (1B tokens left)" value="${esc(q.extraValue || "")}" /></div>
    </div>
    <div class="small muted">Sisa token dipakai untuk mengurutkan akun. Kalau dikosongkan, angkanya diambil dari teks seperti “(1B tokens left)”.</div>
    <div class="modal-actions"><button class="btn btn-ghost" id="m-clear">Kosongkan</button><button class="btn btn-ghost" id="m-cancel">Batal</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
  (m) => {
    m.querySelector("#q-pct").focus();
    m.querySelector("#m-cancel").onclick = closeModal;
    m.querySelector("#m-clear").onclick = () => { acc.quota = null; closeModal(); save(); };
    m.querySelector("#m-save").onclick = () => {
      const pctRaw = m.querySelector("#q-pct").value.trim();
      const pct = pctRaw === "" ? null : Math.max(0, Math.min(100, Math.round(Number(pctRaw))));
      if (pctRaw !== "" && !Number.isFinite(pct)) { toast("Persentase harus angka 0–100.", true); return; }
      const r = m.querySelector("#q-reset").value;
      const reset = r ? new Date(r).getTime() : null;
      const leftRaw = m.querySelector("#q-left").value.trim();
      const left = leftRaw === "" ? null : parseTokens(leftRaw);
      if (leftRaw !== "" && left === null) { toast("Sisa token tidak terbaca. Contoh: 1B, 250M, 1,5 miliar, atau 1500000.", true); return; }
      acc.quota = { planLabel: clamp(m.querySelector("#q-plan").value, 40), planUsedPercent: pct, resetsAtMs: Number.isFinite(reset) ? reset : null, extraValue: clamp(m.querySelector("#q-extra").value, 60), extraLeft: left, updatedMs: now() };
      closeModal();
      save();
    };
  });
}

function cardsDialog() {
  openModal(`<h2>Kartu teks</h2>
    <p>Simpan teks yang sering dipakai (profil, gaya tulisan, konteks proyek). Tekan Salin lalu tempel di kolom chat.</p>
    <div class="list">${data.cards.length ? data.cards.map((c) => `
      <div class="list-item" data-id="${esc(c.id)}"><div class="t">${esc(c.title)}</div><div class="x">${esc(c.text)}</div>
        <div class="card-actions"><button class="btn btn-sm" data-cact="copy">Salin</button><button class="btn btn-sm" data-cact="edit">Ubah</button><button class="btn btn-sm btn-ghost" data-cact="del">✕</button></div></div>`).join("") : '<div class="muted">Belum ada kartu.</div>'}</div>
    <div class="modal-actions"><button class="btn" id="m-new">+ Kartu baru</button><button class="btn btn-primary" id="m-close">Tutup</button></div>`,
  (m) => {
    m.querySelector("#m-close").onclick = closeModal;
    m.querySelector("#m-new").onclick = () => cardEdit(null);
    m.querySelector(".list").onclick = async (e) => {
      const b = e.target.closest("[data-cact]"); if (!b) return;
      const c = data.cards.find((x) => x.id === b.closest("[data-id]").dataset.id); if (!c) return;
      if (b.dataset.cact === "copy") {
        try { await navigator.clipboard.writeText(c.text); toast("Teks disalin"); } catch (_) { toast("Browser menolak menyalin. Pilih teksnya lalu salin manual.", true); }
      } else if (b.dataset.cact === "edit") cardEdit(c);
      else { data.cards = data.cards.filter((x) => x !== c); save(); cardsDialog(); }
    };
  });
}

function cardEdit(card) {
  openModal(`<h2>${card ? "Ubah kartu" : "Kartu baru"}</h2>
    <div class="field"><label for="c-title">Judul</label><input type="text" id="c-title" maxlength="60" value="${esc(card ? card.title : "")}" /></div>
    <div class="field"><label for="c-text">Isi</label><textarea id="c-text" rows="8" maxlength="8000">${esc(card ? card.text : "")}</textarea></div>
    <div class="modal-actions"><button class="btn btn-ghost" id="m-back">Kembali</button><button class="btn btn-primary" id="m-save">Simpan</button></div>`,
  (m) => {
    m.querySelector("#c-title").focus();
    m.querySelector("#m-back").onclick = cardsDialog;
    m.querySelector("#m-save").onclick = () => {
      const x = sanitizeCard({ title: m.querySelector("#c-title").value, text: m.querySelector("#c-text").value }, false);
      if (!x) { toast("Judul dan isi wajib diisi.", true); return; }
      if (card) { card.title = x.title; card.text = x.text; }
      else if (data.cards.length >= 200) { toast("Maksimal 200 kartu.", true); return; }
      else data.cards.push(x);
      save();
      cardsDialog();
    };
  });
}

function settingsDialog() {
  const syncHtml = !sync.available
    ? `<p class="small">Sinkron ke server tidak aktif. Untuk memakai data yang sama di beberapa perangkat, unggah juga <b>api.php</b> dan buat <b>config.php</b> (lihat BACA-SAYA).</p>`
    : sync.loggedIn
      ? `<p class="small">Data tersinkron ke server kamu.</p><button class="btn" id="s-logout">Keluar dari sinkron</button>`
      : sync.setup
        ? `<p class="small">Buat kata sandi untuk sinkron (minimal 8 karakter). Setelah itu, ubah <b>allow_setup</b> di config.php menjadi <b>false</b>.</p>
           <div class="field"><input type="password" id="s-pass" autocomplete="new-password" placeholder="Kata sandi baru" /></div>
           <div class="field"><input type="password" id="s-pass2" autocomplete="new-password" placeholder="Ulangi kata sandi" /></div>
           <button class="btn btn-primary" id="s-setup">Buat kata sandi</button>`
        : sync.configured
          ? `<div class="field"><input type="password" id="s-pass" autocomplete="current-password" placeholder="Kata sandi sinkron" /></div><button class="btn btn-primary" id="s-login">Masuk</button>`
          : `<p class="small">api.php ditemukan, tapi config.php belum dibuat atau belum mengizinkan pembuatan kata sandi. Lihat BACA-SAYA.</p>`;
  openModal(`<h2>Pengaturan</h2>
    <div class="field"><label for="s-theme">Tema</label><select id="s-theme"><option value="dark">Gelap</option><option value="light" ${data.settings.theme === "light" ? "selected" : ""}>Terang</option></select></div>
    <label class="check"><input type="checkbox" id="s-notice" ${data.settings.hideNotice ? "" : "checked"} /> Tampilkan penjelasan versi web di atas</label>
    <hr class="sep" />
    <div class="field"><label>Cadangan</label>
      <div class="card-actions"><button class="btn" id="s-export">Simpan cadangan</button><button class="btn" id="s-import">Pulihkan dari file…</button></div>
      <input type="file" id="s-file" accept=".json,application/json" class="hidden" />
      <div class="small muted">Format sama dengan Multi-Muse Windows dan Android. Data login tidak pernah ada di file ini.</div></div>
    <hr class="sep" />
    <div class="field"><label>Sinkron ke server sendiri</label>${syncHtml}</div>
    <hr class="sep" />
    <p class="small">Multi-Muse Web ${VERSION}. Terinspirasi dari muse-switcher (MIT, © 2026 muse-switcher contributors) dan ide-ide MuseDesk; kode ditulis sendiri.<br />Dibuat Oleh <b>Harindra Darmawan</b> · By <b>Vibetool.Id</b></p>
    <div class="modal-actions"><button class="btn btn-primary" id="m-close">Selesai</button></div>`,
  (m) => {
    m.querySelector("#m-close").onclick = closeModal;
    m.querySelector("#s-theme").onchange = (e) => { data.settings.theme = e.target.value; save(false); };
    m.querySelector("#s-notice").onchange = (e) => { data.settings.hideNotice = !e.target.checked; save(false); };
    m.querySelector("#s-export").onclick = exportBackup;
    const file = m.querySelector("#s-file");
    m.querySelector("#s-import").onclick = () => file.click();
    file.onchange = async () => {
      const f = file.files && file.files[0]; if (!f) return;
      if (f.size > 5000000) { toast("File cadangan terlalu besar.", true); return; }
      try { importBackup(await f.text()); closeModal(); } catch (e) { toast(e.message, true); }
    };
    const on = (id, fn) => { const el = m.querySelector(id); if (el) el.onclick = fn; };
    on("#s-logout", async () => { await api("logout", {}).catch(() => {}); sync.loggedIn = false; closeModal(); render(); toast("Keluar dari sinkron. Data tetap ada di browser ini."); });
    on("#s-login", async () => {
      try { await api("login", { password: m.querySelector("#s-pass").value }); closeModal(); await afterLogin(); }
      catch (e) { toast(e.message, true); }
    });
    on("#s-setup", async () => {
      const a = m.querySelector("#s-pass").value, b = m.querySelector("#s-pass2").value;
      if (a.length < 8) { toast("Kata sandi minimal 8 karakter.", true); return; }
      if (a !== b) { toast("Kata sandi tidak sama.", true); return; }
      try { await api("setup", { password: a }); closeModal(); await afterLogin(); toast("Kata sandi dibuat. Ubah allow_setup di config.php menjadi false."); }
      catch (e) { toast(e.message, true); }
    });
  });
}

// --------------------------------------------------------------- cadangan

function exportBackup() {
  const doc = {
    app: "multi-muse", format: 1, exportedMs: now(),
    accounts: data.accounts.map((a) => ({ label: a.label, note: a.note, color: a.color, pinned: a.pinned, url: a.url, group: a.group, quota: a.quota })),
    cards: data.cards.map((c) => ({ title: c.title, text: c.text })),
  };
  const blob = new Blob([JSON.stringify(doc, null, 2)], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `multi-muse-cadangan-${now()}.json`;
  document.body.appendChild(a);
  a.click();
  setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
}

function importBackup(text) {
  let doc;
  try { doc = JSON.parse(text); } catch (_) { throw new Error("File bukan cadangan Multi-Muse yang sah."); }
  if (!doc || doc.app !== "multi-muse") throw new Error("File bukan cadangan Multi-Muse.");
  let na = 0, nc = 0;
  for (const a of (Array.isArray(doc.accounts) ? doc.accounts : []).slice(0, 500)) {
    const x = sanitizeAccount(a, false);
    if (x) { data.accounts.push(x); na++; }
  }
  for (const c of (Array.isArray(doc.cards) ? doc.cards : [])) {
    if (data.cards.length >= 200) break;
    const x = sanitizeCard(c, false);
    if (x) { data.cards.push(x); nc++; }
  }
  save();
  toast(`Dipulihkan: ${na} akun, ${nc} kartu.`);
}

// --------------------------------------------------- sinkron (opsional, PHP)

async function api(action, body) {
  const opts = { method: body ? "POST" : "GET", credentials: "same-origin", headers: { "X-Multi-Muse": "1" }, cache: "no-store" };
  if (body) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
  const res = await fetch("api.php?a=" + encodeURIComponent(action), opts);
  let json = null;
  try { json = await res.json(); } catch (_) { /* bukan JSON */ }
  if (!res.ok) {
    const err = new Error((json && json.error) || `Server menjawab ${res.status}`);
    err.status = res.status;
    err.rev = json && json.rev;
    throw err;
  }
  return json || {};
}

async function checkServer() {
  try {
    const s = await api("status");
    sync.available = true;
    sync.configured = !!s.configured;
    sync.setup = !!s.setup;
    sync.loggedIn = !!s.loggedIn;
    if (sync.loggedIn) await afterLogin(true);
  } catch (_) {
    sync.available = false; // tidak ada PHP / api.php: mode browser saja
  }
  render();
}

async function afterLogin(quiet) {
  sync.loggedIn = true;
  const r = await api("load");
  const serverEmpty = !r.rev;
  const localEmpty = !data.accounts.length && !data.cards.length;
  if (serverEmpty) {
    await pushServer(true);
    if (!quiet) toast("Sinkron aktif. Data browser ini sudah dikirim ke server.");
    return;
  }
  if (r.rev === data.serverRev || localEmpty) {
    applyServer(r);
    if (!quiet) toast("Sinkron aktif.");
    return;
  }
  confirmBox(
    "Data di server berbeda",
    "Server sudah berisi data dari perangkat lain. Pakai data server (data di browser ini diganti), atau timpa server dengan data browser ini?",
    "Pakai data server",
    () => applyServer(r),
    false,
  );
  const no = $("modal").querySelector("#m-no");
  no.textContent = "Timpa server";
  no.onclick = () => { closeModal(); pushServer(true); };
}

function applyServer(r) {
  const d = sanitizeData(r.data || {});
  data.accounts = d.accounts;
  data.cards = d.cards;
  data.serverRev = r.rev || 0;
  save(false);
}

async function pushServer(force) {
  if (sync.busy) { pushServer.again = true; return; }
  sync.busy = true;
  render();
  try {
    const r = await api("save", { baseRev: force ? -1 : data.serverRev, data: shared() });
    data.serverRev = r.rev;
    localStorage.setItem(KEY, JSON.stringify(data));
  } catch (e) {
    if (e.status === 409) {
      confirmBox("Data di server sudah berubah", "Ada perubahan dari perangkat lain. Ambil versi server (perubahan terakhir di sini hilang) atau timpa server?", "Ambil versi server", async () => applyServer(await api("load")), false);
      const no = $("modal").querySelector("#m-no");
      no.textContent = "Timpa server";
      no.onclick = () => { closeModal(); pushServer(true); };
    } else if (e.status === 401) {
      sync.loggedIn = false;
      toast("Sesi sinkron habis. Masuk lagi di Pengaturan.", true);
    } else {
      toast("Gagal sinkron: " + e.message, true);
    }
  } finally {
    sync.busy = false;
    render();
    if (pushServer.again) { pushServer.again = false; pushServer(); }
  }
}

// ------------------------------------------------------------------- mulai

function bind() {
  $("btn-add").onclick = () => accountDialog(null);
  $("btn-cards").onclick = cardsDialog;
  $("btn-settings").onclick = settingsDialog;
  $("notice-close").onclick = () => { data.settings.hideNotice = true; save(false); };
  $("search").addEventListener("input", (e) => { query = e.target.value; render(); });
  $("sort").addEventListener("change", (e) => {
    sortMode = e.target.value;
    try { localStorage.setItem("mm-web-sort", sortMode); } catch (_) { /* abaikan */ }
    render();
  });
  $("groups").onclick = (e) => { const b = e.target.closest("[data-group]"); if (b) { groupFilter = b.dataset.group; render(); } };
  $("grid").onclick = (e) => {
    const b = e.target.closest("[data-act]"); if (!b) return;
    const acc = data.accounts.find((a) => a.id === b.closest("[data-id]").dataset.id); if (!acc) return;
    if (b.dataset.act === "edit") accountDialog(acc);
    else if (b.dataset.act === "quota") quotaDialog(acc);
    else if (b.dataset.act === "del") confirmBox(`Hapus ${acc.label}?`, "Akun dihapus dari dasbor ini. Akun aslinya di situs tidak terpengaruh.", "Hapus", () => { data.accounts = data.accounts.filter((a) => a !== acc); save(); });
  };
  $("modal-backdrop").addEventListener("mousedown", (e) => { if (e.target.id === "modal-backdrop") closeModal(); });
  document.addEventListener("keydown", (e) => { if (e.key === "Escape") closeModal(); });
  window.addEventListener("storage", (e) => { if (e.key === KEY) { data = load(); render(); } });
  setInterval(render, 60000);
}

bind();
render();
checkServer();
