#!/usr/bin/env bash
# Ambil gambar layar aplikasi Android di emulator CI dengan data contoh.
# Data contoh hanya dipakai di sini, tidak ikut ke dalam APK.
set -u
PKG=id.vibetool.multimuse
APK=ANDROID/app/build/outputs/apk/debug/app-debug.apk
OUT=ANDROID/screenshots
mkdir -p "$OUT"
# Sembunyikan dialog "aplikasi tidak merespons" dari peluncur emulator yang masih
# sibuk setelah menyala, supaya tidak menutupi gambar.
adb shell settings put global hide_error_dialogs 1
sleep 40
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
adb install -r "$APK"
now=$(date +%s%3N)
h=3600000
d=86400000
acc() { # urutan id nama warna grup situs kuota terakhir-dipakai keep-alive
  printf '{"id":"%s","label":"%s","note":"","color":"%s","pinned":false,"url":"%s","group":"%s","createdMs":%s,"lastUsedMs":%s,"keepAlive":%s,"quota":%s}' \
    "$2" "$3" "$4" "$6" "$5" "$((now - 30*d + $1))" "$8" "$9" "$7"
}
q() { # terpakai sisa-token reset umur status pesan
  printf '{"status":"%s","message":"%s","planLabel":"Free plan","planValue":"%s%% used","planSubtext":"","planUsedPercent":%s,"resetsAtMs":%s,"unlimited":false,"depleted":false,"extraLabel":"Additional tokens","extraValue":"","extraSubtext":"","extraUsedPercent":0,"extraLeft":%s,"extraTotal":null,"extraLeftApprox":true,"updatedMs":%s,"checkedMs":%s}' \
    "$5" "$6" "$1" "$1" "$3" "$2" "$((now - $4))" "$((now - $4))"
}
A1=$(acc 1 a1 "Muse Kerja 01" "#7c5cff" "Kerja" "https://muse.ai/" "$(q 12 3000000000 $((now + 2*d)) $((4*60000)) ok '')" $((now - 2*h)) false)
A2=$(acc 2 a2 "Muse Kerja 02" "#00c2a8" "Kerja" "https://muse.ai/" "$(q 64 1000000000 $((now + 2*d)) $((3*h)) ok '')" $((now - 5*h)) false)
A3=$(acc 3 a3 "Muse Pribadi" "#ff6b6b" "Pribadi" "https://muse.ai/" "$(q 0 250000000 $((now + 4*d)) $((21*h)) error 'HTTP 409')" $((now - 21*h)) false)
A4=$(acc 4 a4 "Claude Riset" "#3aa0ff" "Pribadi" "https://claude.ai/" "null" $((now - 2*d)) false)
A5=$(acc 5 a5 "Muse Baru" "#e056fd" "" "https://muse.ai/" '{"status":"login","message":"","updatedMs":0,"checkedMs":0}' 0 false)
# Akun tambahan supaya daftar panjang (14 akun) seperti di HP pengguna.
MORE=""
for i in 6 7 8 9 10 11 12 13 14; do
  colors=("#7c5cff" "#00c2a8" "#ffb020" "#3aa0ff" "#2ecc71" "#ff7f50" "#1abc9c" "#e056fd" "#a0a7c4")
  c=${colors[$((i % 9))]}
  A=$(acc $i "a$i" "Muse Akun $(printf %02d $i)" "$c" "Kerja" "https://muse.ai/" "$(q $((i * 5)) $((i * 40000000)) $((now + d)) $((i * h)) ok '')" $((now - i * h)) false)
  MORE="$MORE,$A"
done
cat > /tmp/seed.json <<JSON
{"format":1,"accounts":[$A1,$A2,$A3,$A4,$A5$MORE],"cards":[{"id":"c1","title":"Ringkas artikel","text":"Ringkas artikel berikut dalam 5 poin."}],"settings":{"quotaMinutes":10,"maxWarm":3,"lastActiveId":null,"sortMode":"","themeMode":"light","accent":0,"sound":false,"openLast":false}}
JSON
python3 -c "import json;json.load(open('/tmp/seed.json'))" || { echo "seed.json tidak sah"; cat /tmp/seed.json; exit 1; }
adb shell am force-stop $PKG
adb shell "run-as $PKG mkdir -p files"
adb shell "run-as $PKG sh -c 'cat > files/multi-muse.json'" < /tmp/seed.json
adb shell "run-as $PKG ls -l files"
shot() { # tab name
  adb shell am force-stop $PKG
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
  adb shell am start -W -n $PKG/.MainActivity --es tab "$1" >/dev/null
  sleep 6
  adb exec-out screencap -p > "$OUT/$2.png"
}
shot home 1-beranda
shot home 1-beranda
adb shell input swipe 540 1700 540 500 600
sleep 2
adb exec-out screencap -p > "$OUT/2-beranda-bawah.png"
shot accounts 3-akun
# Gulir ke tengah daftar: tombol mengambang muncul.
adb shell input swipe 540 1800 540 600 500
sleep 1
adb shell input swipe 540 1800 540 600 500
sleep 2
adb exec-out screencap -p > "$OUT/3b-akun-digulir.png"
# Ketuk "Ke akun terakhir" (dicari lewat uiautomator), lalu ambil gambar.
tap_desc() { tap_attr content-desc "$1"; }
tap_text() { tap_attr text "$1"; }
tap_attr() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml
  python3 - "$2" "$1" <<'PY'
import re, subprocess, sys
xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
m = re.search(r'%s="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % (re.escape(sys.argv[2]), re.escape(sys.argv[1])), xml)
if not m:
    print("tidak ditemukan:", sys.argv[1]); sys.exit(0)
x1, y1, x2, y2 = map(int, m.groups())
subprocess.run(["adb", "shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)])
print("ketuk", sys.argv[1], (x1 + x2) // 2, (y1 + y2) // 2)
PY
}
tap_desc "Ke akun terakhir"
sleep 3
adb exec-out screencap -p > "$OUT/3c-akun-terakhir.png"
# Menu Grup: bilah grup, saring satu grup, dan dialog Grup.
shot accounts 7-grup-bilah
tap_text "Pribadi 2"
sleep 2
adb exec-out screencap -p > "$OUT/8-grup-pribadi.png"
tap_desc "Kelola grup"
sleep 2
adb exec-out screencap -p > "$OUT/9-grup-dialog.png"
adb shell input keyevent KEYCODE_BACK
shot broadcast 4-kirim
shot compare 5-bandingkan
shot more 6-lainnya
ls -l "$OUT"
