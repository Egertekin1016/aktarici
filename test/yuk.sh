#!/bin/bash
# Kullanim: test/yuk.sh <apk> <mesgul dongu sayisi> [dalgalanma ms] [ses kaybi %]  -> yansitma basladiktan sonra islemciyi bogar
export MSYS_NO_PATHCONV=1; SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; T="$(cygpath -m "$TEMP")/fptest"
A() { timeout ${LIM:-12} "$SDK/platform-tools/adb.exe" -s emulator-5584 "$@"; }
A install -r "$1" | tail -1; A shell am force-stop tv.aktarici; A logcat -c; A shell am start -W -n tv.aktarici/.MainActivity | grep -E 'Error'
(LIM=50 A shell "CLASSPATH=/data/local/tmp/phone.jar app_process / tv.aktarici.FakePhone 16 ${3:-0} ${4:-0} 2>&1" > "$T/phone.log") &
for i in $(seq 50); do A logcat -d -s Aktarici | grep -q fps && break; sleep 0.4; done; sleep 2
[ "$2" -gt 0 ] && A shell "for i in \$(seq $2); do timeout 7 sh -c 'while :; do :; done' & done; wait"
wait; tail -1 "$T/phone.log" | cut -c1-90; A logcat -d -v time -s Aktarici | grep fps | sed -E 's/D\/Aktarici\([ 0-9]+\): //; s/c2[^ ]+//' | cut -c7-190
