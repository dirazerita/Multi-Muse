// Multi-Muse — panel pengelola
// Dibuat Oleh Harindra Darmawan · By Vibetool.Id
"use strict";

const invoke = (cmd, args = {}) => window.__TAURI__.core.invoke(cmd, args);

const COLORS = [
  "#7c5cff", "#00c2a8", "#ff6b6b", "#ffb020", "#3aa0ff",
  "#e056fd", "#2ecc71", "#ff7f50", "#a0a7c4", "#1abc9c",
];

let state = null;
let filter = "";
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
  if (!q) return state.accounts;
  return state.accounts.filter(
    (a) => a.label.toLowerCase().includes(q) || (a.note || "").toLowerCase().includes(q)
  );
}

function render() {
  if (!state) return;
  $("app").classList.toggle("collapsed", !!state.settings.sidebarCollapsed);

  const list = $("account-list");
  const accounts = visibleAccounts();
  if (state.accounts.length === 0) {
    list.innerHTML = `<div class="empty">Belum ada akun. Klik <strong>Tambah Akun</strong> untuk mulai.</div>`;
  } else if (accounts.length === 0) {
    list.innerHTML = `<div class="empty">Tidak ada akun yang cocok.</div>`;
  } else {
    list.innerHTML = accounts
      .map((a, i) => {
        const active = a.id === state.activeId;
        const live = state.openIds.includes(a.id);
        const num = filter ? "" : i < 9 ? `<span class="num">${i + 1}</span>` : "";
        return `
        <div class="acc ${active ? "active" : ""}" data-id="${esc(a.id)}" title="${esc(a.label)}${a.note ? " — " + esc(a.note) : ""}">
          <div class="avatar" style="background:${esc(a.color)}">${esc(initials(a.label))}${num}${live ? '<span class="live" title="Sedang terbuka"></span>' : ""}</div>
          <div class="acc-text">
            <div class="acc-label">${esc(a.label)}${a.pinned ? '<span class="acc-pin" title="Disematkan">★</span>' : ""}</div>
            <div class="acc-note">${esc(a.note || (live ? "Terbuka" : "Klik untuk membuka"))}</div>
          </div>
          <button class="acc-more" data-more="${esc(a.id)}" title="Pilihan">⋯</button>
        </div>`;
      })
      .join("");
  }

  const active = state.accounts.find((a) => a.id === state.activeId);
  $("current-name").textContent = active ? active.label : "Belum ada akun dibuka";
  $("current-note").textContent = active ? active.note || "muse.ai" : "Pilih akun di panel kiri";
  $("current-dot").style.background = active ? active.color : "";
  document.querySelectorAll("#nav button").forEach((b) => (b.disabled = !active));

  $("welcome").classList.toggle("hidden", !!active);
  $("loading").classList.toggle("hidden", !active);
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
    <button data-act="edit">Ubah nama &amp; catatan</button>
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
    case "edit": return showAccountDialog(acc);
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

function showAccountDialog(acc) {
  const editing = !!acc;
  let color = acc ? acc.color : COLORS[(state.accounts.length) % COLORS.length];
  openModal(
    `<h2>${editing ? "Ubah akun" : "Tambah akun Muse"}</h2>
     ${editing ? "" : "<p>Setelah disimpan, halaman resmi muse.ai akan terbuka. Login di sana seperti biasa. Sesi akun ini disimpan terpisah dari akun lain.</p>"}
     <div class="field"><label for="f-label">Nama akun</label>
       <input type="text" id="f-label" maxlength="60" placeholder="Contoh: Kerja, Pribadi, Klien A" value="${esc(acc ? acc.label : "")}" /></div>
     <div class="field"><label for="f-note">Catatan (opsional)</label>
       <textarea id="f-note" rows="2" maxlength="200" placeholder="Contoh: email yang dipakai, tujuan akun">${esc(acc ? acc.note : "")}</textarea></div>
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
        try {
          if (editing) {
            const pinned = m.querySelector("#f-pin").checked;
            await call("update_account", { id: acc.id, label: name, note, color, pinned });
            closeModal();
          } else {
            closeModal();
            await call("add_account", { label: name, note, color, open: true });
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
      m.querySelector("#m-save").onclick = async () => {
        const v = Math.max(1, Math.min(8, parseInt(m.querySelector("#f-warm").value, 10) || 3));
        closeModal();
        await call("set_max_warm", { maxWarm: v }).catch(() => {});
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
     <p class="small">Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, persetujuan alat otomatis, dan agen CLI. Fitur seperti itu berisiko melanggar aturan integritas akun Meta.</p>
     <p class="small">Terinspirasi dari proyek open source muse-switcher (lisensi MIT, © 2026 muse-switcher contributors). Multi-Muse dirilis dengan lisensi MIT. Muse dan Meta adalah merek milik Meta Platforms, Inc.; aplikasi ini tidak berafiliasi dengan Meta.</p>
     <div class="modal-actions"><button class="btn btn-primary" id="m-cancel">Tutup</button></div>`,
    (m) => (m.querySelector("#m-cancel").onclick = closeModal)
  );
}

// ---------------------------------------------------------------- events
function bind() {
  $("btn-add").onclick = () => showAccountDialog(null);
  $("btn-add-2").onclick = () => showAccountDialog(null);
  $("btn-settings").onclick = showSettings;
  $("btn-about").onclick = showAbout;
  $("btn-collapse").onclick = () =>
    call("set_sidebar_collapsed", { collapsed: !state.settings.sidebarCollapsed }).catch(() => {});

  $("search").addEventListener("input", (e) => { filter = e.target.value; render(); });

  $("account-list").addEventListener("click", (e) => {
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
    if (!$("modal-backdrop").classList.contains("hidden")) return;
    if (/^[1-9]$/.test(e.key)) {
      const acc = visibleAccounts()[Number(e.key) - 1];
      if (acc) { e.preventDefault(); call("switch_account", { id: acc.id }).catch(() => {}); }
    } else if (e.key.toLowerCase() === "n") {
      e.preventDefault(); showAccountDialog(null);
    } else if (e.key.toLowerCase() === "b") {
      e.preventDefault(); $("btn-collapse").click();
    } else if (e.key.toLowerCase() === "f") {
      e.preventDefault(); $("search").focus();
    }
  });

  // Matikan menu klik kanan bawaan di panel (kecuali kolom teks).
  document.addEventListener("contextmenu", (e) => {
    if (!e.target.closest("input, textarea")) e.preventDefault();
  });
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
  await call("get_state").catch(() => {});
  // Ambil ulang sekali setelah akun terakhir dibuka otomatis saat start.
  setTimeout(() => call("get_state").catch(() => {}), 1200);
});
