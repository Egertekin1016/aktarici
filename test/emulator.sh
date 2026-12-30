#!/bin/bash
# Kullanim: test/emulator.sh <saniye> <gecikme dalgalanmasi ms> <ses kaybi %> <cikti adi>
export MSYS_NO_PATHCONV=1
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; T="$(cygpath -m "$TEMP")/fptest"
A() { timeout ${LIM:-20} "$SDK/platform-tools/adb.exe" -s emulator-5584 "$@"; }
A shell am force-stop tv.aktarici; A logcat -c; A shell am start -W -n tv.aktarici/.MainActivity | grep -E 'Status|Error'; sleep 2
A exec-out screencap -p > "$T/$4-bekleme.png"
LIM=75 A shell "CLASSPATH=/data/local/tmp/phone.jar app_process / tv.aktarici.FakePhone $1 $2 $3 2>&1" & P=$!
for i in $(seq 40); do A logcat -d -s Aktarici | grep -q 'fps' && break; sleep 1; done
sleep $(($1 / 3)); A exec-out screencap -p > "$T/$4-yatay.png"; sleep $(($1 / 2)); A exec-out screencap -p > "$T/$4-dikey.png"
wait $P; sleep 1; A logcat -d -v time -s Aktarici AndroidRuntime:E | cut -c7-400 | tail -${LINES_OUT:-40}
