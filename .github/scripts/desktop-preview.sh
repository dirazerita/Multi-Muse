#!/usr/bin/env bash
# Gambar panel Multi-Muse Windows dengan data contoh, dirender Chrome headless.
# Bagian situs (muse.ai) tidak ikut, hanya panel pengelola di kiri.
set -eu
OUT=screenshots/desktop
PREV=$(mktemp -d)
mkdir -p "$OUT"
cp ui/index.html ui/app.js ui/styles.css "$PREV/"
now=$(date +%s%3N)
cat > "$PREV/mock.js" <<JS
(function () {
  const now = $now, h = 3600000, d = 86400000;
  const q = (used, left, ago) => ({ status: "ok", message: "", planLabel: "Free plan", planValue: used + "% used", planSubtext: "", planUsedPercent: used,
    resetsAtMs: now + 2 * d, unlimited: false, depleted: false, extraLabel: "Additional tokens", extraValue: "", extraSubtext: "", extraUsedPercent: 0,
    extraLeft: left, extraTotal: null, extraLeftApprox: true, updatedMs: now - ago, checkedMs: now - ago });
  const names = [["Muse Kerja 01","Kerja"],["Muse Kerja 02","Kerja"],["Muse Kerja 03","Kerja"],["Muse Pribadi","Pribadi"],["Muse Klien A","Klien"],["Muse Klien B","Klien"],["Muse Baru",""]];
  const colors = ["#7c5cff","#00c2a8","#ffb020","#ff6b6b","#3aa0ff","#e056fd","#2ecc71"];
  let st = { version: "preview", brand: "Multi-Muse", activeId: null, openIds: [], refreshingIds: [], splitId: null, locked: false, hasPin: false, mini: false, cards: [],
    settings: { maxWarm: 3, quotaMinutes: 10, sidebarCollapsed: false, hibernateMinutes: 30, theme: "dark", splitRatio: 0.5 }, dataDir: "C:/Multi-Muse", portable: false, notice: null,
    accounts: names.map((n, i) => ({ id: "a" + i, label: n[0], note: "", color: colors[i], pinned: false, url: "https://muse.ai/", group: n[1], lastUsedMs: now - i * h,
      quota: q(10 * i, (i + 1) * 300000000, (i + 1) * 600000) })) };
  window.__TAURI__ = { core: { invoke: async (c, a) => {
    if (c === "rename_group") st = { ...st, accounts: st.accounts.map((x) => x.group === a.old ? { ...x, group: a.new } : x) };
    if (c === "set_group_members") st = { ...st, accounts: st.accounts.map((x) => a.ids.includes(x.id) ? { ...x, group: a.group } : (x.group === a.group ? { ...x, group: "" } : x)) };
    return st;
  } }, event: { listen: async () => {} } };
})();
JS
cat > "$PREV/after.js" <<'JS'
setTimeout(() => {
  const k = location.hash.slice(1);
  if (k === "groups") showGroups();
  if (k === "filter") { groupFilter = "Kerja"; render(); }
  if (k === "edit") editGroup("Kerja");
}, 300);
JS
sed -i 's#<script src="app.js"></script>#<script src="mock.js"></script><script src="app.js"></script><script src="after.js"></script>#' "$PREV/index.html"
CHROME=$(command -v google-chrome || command -v chromium || command -v chromium-browser)
for k in list filter groups edit; do
  "$CHROME" --headless=new --no-sandbox --disable-gpu --hide-scrollbars --window-size=1280,860 \
    --virtual-time-budget=4000 --screenshot="$OUT/desktop-$k.png" "file://$PREV/index.html#$k" 2>/dev/null || true
  ls -l "$OUT/desktop-$k.png"
done
