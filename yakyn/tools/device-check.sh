#!/usr/bin/env bash
# Installs the released app three times, as three people on one phone, and lets the device test use it.
# Everything it learns ends up in build/device.
set -uo pipefail
cd "$(dirname "$0")/.."
out=build/device
mkdir -p "$out"
status=0

adb logcat -c || true
adb logcat -G 8M || true
# The emulator's home screen tends to hang on slow machines and puts a dialog over everything.
adb shell pm disable-user --user 0 com.android.launcher3 >/dev/null 2>&1 || true
adb shell am force-stop com.android.launcher3 || true
adb shell settings put global hide_error_dialogs 1 || true
adb shell settings put secure immersive_mode_confirmations confirmed || true

adb install -r -t app/build/outputs/apk/release/app-release.apk || status=1
adb install -r -t app/build/outputs/apk/twin/app-twin.apk || status=1
adb install -r -t app/build/outputs/apk/third/app-third.apk || status=1
adb install -r -t device-test/build/outputs/apk/debug/device-test-debug.apk || status=1

timeout 1500 adb shell am instrument -w tm.yakyn.devicetest/androidx.test.runner.AndroidJUnitRunner | tee "$out/result.txt"
# "am instrument" exits with 0 even when tests fail, so read its summary instead.
grep -q '^OK (' "$out/result.txt" || status=1
adb pull /sdcard/Android/data/tm.yakyn.devicetest/files/screenshots "$out/" || true

adb shell pidof tm.yakyn || { echo "the app is not running any more"; status=1; }
adb shell dumpsys meminfo tm.yakyn > "$out/memory.txt" || true
adb logcat -d > "$out/logcat.txt"
if grep -E 'FATAL EXCEPTION|Fatal signal' "$out/logcat.txt"; then status=1; fi
grep -A 30 'FATAL EXCEPTION' "$out/logcat.txt" | head -80 || true
exit $status
