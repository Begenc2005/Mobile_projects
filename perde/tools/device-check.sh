#!/usr/bin/env bash
# Runs the instrumented tests on the connected device, then installs the minified release build,
# starts it cold and plays a few keys. Everything it learns ends up in build/device.
set -uo pipefail
cd "$(dirname "$0")/.."
out=build/device
mkdir -p "$out"
status=0

adb logcat -c || true
# The emulator's home screen tends to hang on slow machines and puts a dialog over everything.
adb shell pm disable-user --user 0 com.android.launcher3 >/dev/null 2>&1 || true
adb shell am force-stop com.android.launcher3 || true
# Keep dialogs that are not ours (launcher hiccups, the one-time full screen hint) off the screen.
adb shell settings put global hide_error_dialogs 1 || true
adb shell settings put secure immersive_mode_confirmations confirmed || true

run_tests() { # apk, instrumentation target, name
  adb install -r -t "$1" >/dev/null || return 1
  timeout 900 adb shell am instrument -w "$2/androidx.test.runner.AndroidJUnitRunner" | tee "$out/$3.txt"
  # "am instrument" exits with 0 even when tests fail, so read its summary instead.
  grep -q '^OK (' "$out/$3.txt"
}

run_tests core-audio/build/outputs/apk/androidTest/debug/core-audio-debug-androidTest.apk \
  tm.perde.core.audio.test core-audio || status=1

adb install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null || status=1
run_tests app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk tm.perde.test app || status=1
adb pull /sdcard/Android/data/tm.perde/files/screenshots "$out/" || true

if ! adb get-state >/dev/null 2>&1; then
  echo "the device is gone"
  exit 1
fi

echo "== release build"
adb uninstall tm.perde >/dev/null || true
adb install app/build/outputs/apk/release/app-release.apk || status=1
for i in 1 2 3; do
  adb shell am force-stop tm.perde
  sleep 2
  adb shell am start -W -n tm.perde/.MainActivity | tee -a "$out/cold-start.txt"
  sleep 3
done
adb exec-out screencap -p > "$out/release-start.png"
# The app runs in landscape, so ask for the size as it is turned right now.
read -r width height <<<"$(adb shell dumpsys window displays | sed -n 's/.* cur=\([0-9]*\)x\([0-9]*\).*/\1 \2/p' | head -1)"
for step in 1 3 5; do adb shell input tap $((width * step / 8)) $((height * 90 / 100)); done
adb shell input swipe $((width / 5)) $((height * 90 / 100)) $((width * 4 / 5)) $((height * 90 / 100)) 900 &
sleep 0.7
adb exec-out screencap -p > "$out/release-glissando.png"
wait
sleep 1
adb exec-out screencap -p > "$out/release.png"
# Play a song in the release build the way a person would, finding buttons by their text.
tap_text() {
  local at=""
  for try in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    at=$(adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep "text=\"$1\"" | head -1 |
      sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
    [ -n "$at" ] && break
    sleep 3  # the ring that shows an instrument loading keeps the finder waiting as well
  done
  if [ -z "$at" ]; then echo "no \"$1\" on screen"; status=1; return; fi
  read -r x1 y1 x2 y2 <<<"$at"
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
  sleep 2
}
# The living scenes never let the window go idle, which the text finder waits for. With the system's
# animations off the app keeps still, as it does for everybody who prefers that.
adb shell settings put global animator_duration_scale 0
adb shell am force-stop tm.perde
adb shell am start -W -n tm.perde/.MainActivity >/dev/null
sleep 6
tap_text "Songs"
tap_text "Ode to Joy"
tap_text "Listen"
tap_text "Start"
for shot in 1 2 3; do sleep 2; adb exec-out screencap -p > "$out/release-song-$shot.png"; done
adb shell dumpsys media.audio_flinger > "$out/audio.txt" 2>&1 || true
adb shell input keyevent BACK
sleep 1
adb exec-out screencap -p > "$out/release-paused.png"
# The theme gallery in motion, scenes and all.
adb shell settings put global animator_duration_scale 1
adb shell am force-stop tm.perde
adb shell am start -W -n tm.perde/.MainActivity >/dev/null
sleep 6
adb exec-out screencap -p > "$out/release-open.png"
# The palette is the ninth icon from the right: 9 * 48 dp and the margin.
dpi=$(adb shell wm density | sed -n 's/.*: *//p' | tail -1 | tr -d '\r')
adb shell input tap $((width - 418 * dpi / 160)) $((height * 6 / 100))
sleep 4
for shot in 1 2 3; do
  adb exec-out screencap -p > "$out/release-gallery-$shot.png"
  adb shell input swipe $((width * 82 / 100)) $((height * 85 / 100)) $((width * 82 / 100)) $((height * 20 / 100)) 500
  sleep 2
done
# Every language of the release build, where unused texts have been removed. Android 13 and newer.
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]; then
  for language in ru tk tr; do
    adb shell am force-stop tm.perde
    adb shell cmd locale set-app-locales tm.perde --locales "$language"
    adb shell am start -W -n tm.perde/.MainActivity >/dev/null
    sleep 6
    adb exec-out screencap -p > "$out/release-$language.png"
  done
  adb shell cmd locale set-app-locales tm.perde --locales ""
fi
adb shell pidof tm.perde || { echo "release build is not running"; status=1; }

adb logcat -d > "$out/logcat.txt"
grep -E 'PerdeAudio|PerdeTest' "$out/logcat.txt" || true
# Other apps of the emulator crash now and then; only our own count.
if grep -A1 'FATAL EXCEPTION' "$out/logcat.txt" | grep 'Process: tm\.perde'; then status=1; fi
if grep -E 'Fatal signal.*(tm\.perde|\.perde)' "$out/logcat.txt"; then status=1; fi
exit $status
