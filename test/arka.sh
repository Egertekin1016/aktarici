#!/bin/bash
# Kullanim: test/arka.sh <allow|deny>  -> uygulama arkadayken (baska uygulama onde) telefon baglanir ve ayrilir
export MSYS_NO_PATHCONV=1; SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; T="$(cygpath -m "$TEMP")/fptest"
A() { timeout ${LIM:-8} "$SDK/platform-tools/adb.exe" -s emulator-5584 "$@"; }
F() { echo "$1: $(A shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -oE '[a-z.]+/[A-Za-z.]+')"; }
A shell am force-stop tv.aktarici; A shell appops set tv.aktarici SYSTEM_ALERT_WINDOW $1; A logcat -c; A shell am start -n tv.aktarici/.MainActivity >/dev/null; sleep 2
A shell am start -a android.settings.SETTINGS >/dev/null; sleep 12; F "once"   # Android'in 10 sn'lik muafiyeti bitsin
(LIM=40 A shell "CLASSPATH=/data/local/tmp/phone.jar app_process / tv.aktarici.FakePhone 8 0 0 500 30 Misafir 2>&1" > "$T/arka.log" 2>&1 </dev/null) &
for i in $(seq 40); do A logcat -d -s Aktarici | grep -qE ' fps |acilamadi' && break; sleep 0.4; done; sleep 2; F "bagliyken"; A exec-out screencap -p > "$T/arka-$1.png"
wait; sleep 2; F "bitince"; tail -1 "$T/arka.log" | cut -c1-80; echo "hizmet: $(A shell dumpsys activity services tv.aktarici | grep -c isForeground=true)"
A logcat -d -v time -s Aktarici | grep -E 'ekran|baglandi|ayrildi' | cut -c7-120; A logcat -d -v time -s Aktarici | grep ' fps ' | tail -1 | cut -c7-110
A logcat -d -b crash | grep -c 'Process: tv.aktarici'
