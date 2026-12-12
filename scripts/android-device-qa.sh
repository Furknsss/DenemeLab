#!/usr/bin/env bash
set -euo pipefail
mkdir -p qa-artifacts
adb shell wm size 1440x2304
adb shell wm density 240
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
adb shell wm size > qa-artifacts/display.txt
adb shell wm density >> qa-artifacts/display.txt
adb shell getprop ro.build.version.sdk >> qa-artifacts/display.txt
# Capture diagnostics even if an assertion fails.
status=0
bash ./gradlew :app:connectedDebugAndroidTest --no-daemon --no-configuration-cache --max-workers=2 || status=$?
adb logcat -d -t 4000 > qa-artifacts/instrumentation-logcat.txt || true
adb exec-out run-as com.denemelab.preview cat files/qa-ocr-review.png > qa-artifacts/ocr-review.png 2>/dev/null || rm -f qa-artifacts/ocr-review.png
for screen in black white graphite topics compare lab home archive statistics; do
  adb exec-out run-as com.denemelab.preview cat "files/qa-pro-$screen.png" > "qa-artifacts/pro-$screen.png" 2>/dev/null || rm -f "qa-artifacts/pro-$screen.png"
done
# Gradle can uninstall the tested APK after instrumentation; install again for full-app smoke.
bash ./gradlew :app:assembleDebug --no-daemon --no-configuration-cache --max-workers=2
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.denemelab.preview/.PremiumActivity | tee qa-artifacts/app-launch.txt
sleep 4
adb shell pidof com.denemelab.preview > qa-artifacts/app-pid.txt
adb exec-out screencap -p > qa-artifacts/app-landscape.png
adb shell uiautomator dump /sdcard/denemelab-ui.xml >/dev/null
adb pull /sdcard/denemelab-ui.xml qa-artifacts/app-landscape.xml >/dev/null
adb shell settings put system user_rotation 0
sleep 3
adb shell pidof com.denemelab.preview >> qa-artifacts/app-pid.txt
adb exec-out screencap -p > qa-artifacts/app-portrait.png
adb logcat -d -t 4000 > qa-artifacts/app-logcat.txt
exit "$status"
