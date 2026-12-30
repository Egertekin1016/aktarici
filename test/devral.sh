#!/bin/bash
# Kullanim: test/devral.sh <apk> <cikti adi>  -> biri yansitirken saati farkli ikinci telefon baglanir
export MSYS_NO_PATHCONV=1; SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; T="$(cygpath -m "$TEMP")/fptest"
A() { timeout ${LIM:-8} "$SDK/platform-tools/adb.exe" -s emulator-5584 "$@"; }
R() { LIM=38 A shell "CLASSPATH=/data/local/tmp/phone.jar app_process / tv.aktarici.FakePhone $1 0 0 $2 30 2>&1" > "$T/$3.log" 2>&1 </dev/null; }
W() { for i in $(seq 40); do [ "$(A logcat -d -s Aktarici | grep -c baglandi)" -ge $1 ] && return; sleep 0.5; done; echo "baglanti $1 gelmedi"; }
A install -r "$1" | tail -1; A shell am force-stop tv.aktarici; A logcat -c; A shell am start -n tv.aktarici/.MainActivity >/dev/null; sleep 1
R 30 98765 t1 & W 1; R 12 500 t2 & W 2; sleep 6
A exec-out screencap -p > "$T/$2.png"
A logcat -d -v time -s Aktarici | sed -E 's/c2[^ ]+//' | grep -v 'goruntu ' | cut -c7-175 | grep -B2 -A7 -m1 ayrildi
A shell am force-stop tv.aktarici; kill %1 %2 2>/dev/null
