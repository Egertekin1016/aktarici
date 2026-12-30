#!/bin/bash
# Kullanim: test/onay.sh <izin|red|cevapsiz|ayni>  -> biri yansitirken ikinci telefon baglanir, kumanda taklidi cevap verir
export MSYS_NO_PATHCONV=1; SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; T="$(cygpath -m "$TEMP")/fptest"
A() { timeout ${LIM:-8} "$SDK/platform-tools/adb.exe" -s emulator-5584 "$@"; }
R() { LIM=45 A shell "CLASSPATH=/data/local/tmp/phone.jar app_process / tv.aktarici.FakePhone $1 0 0 $2 ${KLIP:-30} $3 2>&1" > "$T/$3.log" 2>&1 </dev/null; }
W() { for i in $(seq 50); do [ "$(A logcat -d -s Aktarici | grep -c "$1")" -ge $2 ] && return; sleep 0.4; done; echo "'$1' gelmedi"; }
A shell am force-stop tv.aktarici; A logcat -c; A shell am start -n tv.aktarici/.MainActivity >/dev/null; sleep 1
S2=500; [ "$1" = ayni ] && S2=98765
R 36 98765 Ege & W baglandi 1; R 5 $S2 Misafir &
case $1 in
  izin) W 'izin soruluyor' 1; sleep 1; A exec-out screencap -p > "$T/onay.png"; A shell "input keyevent 22; sleep 0.3; input keyevent 23"; W baglandi 2; sleep 2;;
  red) W 'izin soruluyor' 1; sleep 1; A shell input keyevent 23; sleep 3; A exec-out screencap -p > "$T/red.png";;
  cevapsiz) W 'izin soruluyor' 1; W 'verilmedi' 1; sleep 1;;
  ayni) W baglandi 2; sleep 2;;
esac
echo "### $1"; A logcat -d -v time -s Aktarici AndroidRuntime:E | grep -E 'izin|İzin|baglandi|ayrildi|FATAL' | cut -c7-110; A logcat -d -v time -s Aktarici | grep ' fps ' | tail -1 | cut -c7-110
A shell am force-stop tv.aktarici; kill %1 %2 2>/dev/null; sleep 1
