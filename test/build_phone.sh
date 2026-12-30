#!/bin/bash
SDK="$(cygpath -m "$LOCALAPPDATA")/Android/Sdk"; J="/c/Program Files/Android/Android Studio/jbr/bin"; T="$(cygpath -m "$TEMP")/fptest"; mkdir -p "$T/c"
"$J/javac" -encoding UTF-8 -nowarn --release 8 -Xlint:-options -cp "$SDK/platforms/android-36.1/android.jar" -d "$T/c" src/tv/aktarici/*.java test/FakePhone.java "$(cygpath -m "$TEMP")/tv_aktarici_build/gen/tv/aktarici/R.java" 2>&1 | grep -v Note
"$J/java" -cp "$SDK/build-tools/36.1.0/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$SDK/platforms/android-36.1/android.jar" --output "$T/phone.jar" $(find "$T/c" -name '*.class')
export MSYS_NO_PATHCONV=1; timeout 20 "$SDK/platform-tools/adb.exe" -s emulator-5584 install -r Aktarici.apk; timeout 20 "$SDK/platform-tools/adb.exe" -s emulator-5584 push "$T/phone.jar" /data/local/tmp/ | tail -1
