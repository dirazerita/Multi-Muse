#!/usr/bin/env bash
# Gambar panel Multi-Muse Windows dengan data contoh, dirender Chrome headless.
# Bagian situs (muse.ai) tidak ikut, hanya panel pengelola di kiri.
set -eu
OUT=screenshots/desktop
PREV=$(mktemp -d)
mkdir -p "$OUT"
cp -r ui/. "$PREV/"
now=$(date +%s%3N)
cat > "$PREV/mock.js" <<JS
(function () {
  const now = $now, h = 3600000, d = 86400000;
  const q = (used, left, ago) => ({ status: "ok", message: "", planLabel: "Free plan", planValue: used + "% used", planSubtext: "", planUsedPercent: used,
    resetsAtMs: now + 2 * d, unlimited: false, depleted: false, extraLabel: "Additional tokens", extraValue: "", extraSubtext: "", extraUsedPercent: 0,
    extraLeft: left, extraTotal: null, extraLeftApprox: true, updatedMs: now - ago, checkedMs: now - ago });
  const names = [["Muse Kerja 01","Kerja"],["Muse Kerja 02","Kerja"],["Muse Kerja 03","Kerja"],["Muse Pribadi","Pribadi"],["Muse Klien A","Klien"],["Muse Klien B","Klien"],["Muse Baru",""]];
  const NOTES = ["Video bebas untuk klien A. Login pakai email kantor.", "", "Riset ide konten mingguan, jangan dipakai untuk video panjang karena kuotanya cepat habis.", "Pribadi"];
  const colors = ["#7c5cff","#00c2a8","#ffb020","#ff6b6b","#3aa0ff","#e056fd","#2ecc71"];
  let st = { version: "0.6.0", brand: "Multi-Muse", activeId: "a0", openIds: ["a0", "a2"], refreshingIds: [], splitId: null, locked: false, hasPin: false, mini: false, home: true,
    cards: [{ id: "k1", title: "Prompt video produk", text: "Buat video 9:16..." }, { id: "k2", title: "Gaya caption", text: "Santai, singkat" }],
    settings: { maxWarm: 3, quotaMinutes: 10, sidebarCollapsed: false, hibernateMinutes: 30, theme: location.hash === "#home-dark" ? "dark" : "light", splitRatio: 0.5 }, dataDir: "C:/Multi-Muse", portable: false, notice: null,
    accounts: names.map((n, i) => ({ id: "a" + i, label: n[0], note: NOTES[i] || "", color: colors[i], pinned: false, url: "https://muse.ai/", group: n[1], lastUsedMs: now - i * h,
      quota: q(10 * i, (i + 1) * 300000000, (i + 1) * 600000) })),
    conn: { activeId: "c1", state: "online", message: "", ip: "203.0.113.7", ms: 84, checkedMs: now, port: 50321, hostKeyAlert: null, gateMissing: false, logTail: [],
      profiles: [
        { id: "c1", name: "VPS SG", kind: "ssh", host: "sg.contoh.id", port: 22, summary: "Tunnel SSH · kata sandi", user: "muse", hasPassword: true, hasKey: false, hostKey: "SHA256:3Jx0nP4pQe8vYc0r9kM1sT2uV5wX7yZ8aB6cD4eF2gH", notes: [] },
        { id: "c2", name: "Proxy SOCKS lokal", kind: "socks", host: "192.168.1.20", port: 1080, summary: "Proxy SOCKS5 · tanpa login", user: "", hasPassword: false, hasKey: false, hostKey: "", notes: [] },
        { id: "c3", name: "VLESS SG", kind: "vless", host: "sg2.contoh.id", port: 443, summary: "VLESS · WebSocket · TLS", user: "", hasPassword: false, hasKey: false, hostKey: "", notes: [] },
        { id: "c4", name: "VMess JP", kind: "vmess", host: "jp.contoh.id", port: 443, summary: "VMess · gRPC · TLS", user: "", hasPassword: false, hasKey: false, hostKey: "", notes: [] },
        { id: "c5", name: "Proxy HTTP kantor", kind: "http", host: "proxy.kantor.id", port: 8080, summary: "Proxy HTTP · login muse", user: "muse", hasPassword: true, hasKey: false, hostKey: "", notes: [] } ] } };
  window.__TAURI__ = { core: { invoke: async (c, a) => {
    if (c === "rename_group") st = { ...st, accounts: st.accounts.map((x) => x.group === a.old ? { ...x, group: a.new } : x) };
    if (c === "set_group_members") st = { ...st, accounts: st.accounts.map((x) => a.ids.includes(x.id) ? { ...x, group: a.group } : (x.group === a.group ? { ...x, group: "" } : x)) };
    if (c === "set_home") st = { ...st, home: !!a.on };
    if (c === "switch_account") st = { ...st, home: false, activeId: a.id, openIds: [a.id, ...st.openIds.filter((x) => x !== a.id)] };
    if (c === "set_theme") st = { ...st, settings: { ...st.settings, theme: a.theme } };
    if (c === "set_note") st = { ...st, accounts: st.accounts.map((x) => x.id === a.id ? { ...x, note: a.note.trim() } : x) };
    if (c === "conn_use") st = { ...st, conn: { ...st.conn, activeId: a.id, state: a.id ? "connecting" : "off", ip: a.id ? "" : st.conn.ip } };
    return st;
  } }, event: { listen: async () => {} } };
})();
JS
cat > "$PREV/after.js" <<'JS'
setTimeout(() => {
  const k = location.hash.slice(1);
  if (!k.startsWith("home")) {
    state.home = false; render();
    // Pratinjau saja: di aplikasi, halaman situs akun tampil di area ini.
    const fake = document.createElement("div");
    fake.className = "fake-web";
    fake.innerHTML = "<div>Halaman muse.ai milik akun ini tampil di sini</div>";
    fake.style.cssText = "position:absolute;inset:0;display:grid;place-items:center;background:#fff;color:#8a86a8;font-size:15px;border-left:1px solid #e6e3f3";
    document.getElementById("stage").appendChild(fake);
    document.getElementById("loading").classList.add("hidden");
  }
  if (k === "groups") showGroups();
  if (k === "collapsed") { state.settings.sidebarCollapsed = true; render(); }
  if (k === "filter") { groupFilter = "Kerja"; render(); }
  if (k === "edit") editGroup("Kerja");
  if (k === "conn") showConn();
  if (k === "note") showNote(state.accounts[0]);
  if (k === "note-menu") openMenu("a1", document.querySelector('[data-more="a1"]'));
  if (k === "conn-ssh") editConn(state.conn.profiles[0], "ssh");
  if (k === "conn-vless") editConn(null, "vless");
  if (k === "conn-alert") { state.conn = { ...state.conn, state: "offline", ip: "", message: "Kunci server SSH berubah sejak terakhir tersambung. Sambungan dihentikan.",
    hostKeyAlert: { profileId: "c1", known: "SHA256:3Jx0nP4pQe8vYc0r9kM1sT2uV5wX7yZ8aB6cD4eF2gH", got: "SHA256:Qm9vZ2xlU2VydmVyS2V5Q2hhbmdlZEJ5QXR0YWNrZXI" } }; render(); showConn(); }
}, 300);
JS
sed -i 's#<script src="app.js"></script>#<script src="mock.js"></script><script src="app.js"></script><script src="after.js"></script>#' "$PREV/index.html"
CHROME=$(command -v google-chrome || command -v chromium || command -v chromium-browser)
for k in ${KEYS:-home home-laptop home-dark list collapsed filter groups edit conn conn-ssh conn-vless conn-alert note note-menu}; do
  size=1280,860
  [ "$k" = home ] && size=1600,1000
  [ "$k" = home-dark ] && size=1600,1000
  [ "$k" = home-laptop ] && size=1366,768
  "$CHROME" --headless=new --no-sandbox --disable-gpu --hide-scrollbars --window-size=$size \
    --virtual-time-budget=4000 --screenshot="$OUT/desktop-$k.png" "file://$PREV/index.html#$k" 2>/dev/null || true
  ls -l "$OUT/desktop-$k.png"
done
