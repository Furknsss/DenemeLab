#!/usr/bin/env bash
set -euo pipefail
mkdir -p qa-artifacts
# Tab S9 FE+ native pixel dimensions; density is an emulator approximation.
adb shell wm size 1600x2560
adb shell wm density 280
adb shell settings put system accelerometer_rotation 0
adb shell wm user-rotation lock 1
adb shell wm size > qa-artifacts/display.txt
adb shell wm density >> qa-artifacts/display.txt
adb shell getprop ro.build.version.sdk >> qa-artifacts/display.txt
adb shell 'rm -rf /sdcard/Download/denemelab-qa && mkdir -p /sdcard/Download/denemelab-qa'
status=0
bash ./gradlew :app:connectedDebugAndroidTest --no-daemon --no-configuration-cache --max-workers=2 || status=$?
adb logcat -d -t 4000 > qa-artifacts/instrumentation-logcat.txt || true
adb pull /sdcard/Download/denemelab-qa/. qa-artifacts/ || true
# The package may have been uninstalled by Gradle. The shell-owned screenshots persist.
bash ./gradlew :app:assembleDebug --no-daemon --no-configuration-cache --max-workers=2
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell wm user-rotation lock 1
adb shell am start -W -n com.denemelab.preview/.PremiumActivity | tee qa-artifacts/app-launch.txt
sleep 4
adb shell pidof com.denemelab.preview > qa-artifacts/app-pid.txt
adb exec-out screencap -p > qa-artifacts/app-landscape.png
adb shell uiautomator dump /sdcard/denemelab-ui.xml >/dev/null
adb pull /sdcard/denemelab-ui.xml qa-artifacts/app-landscape.xml >/dev/null
adb shell wm user-rotation lock 0
sleep 3
adb shell pidof com.denemelab.preview >> qa-artifacts/app-pid.txt
adb exec-out screencap -p > qa-artifacts/app-portrait.png
adb logcat -d -t 4000 > qa-artifacts/app-logcat.txt
# ADB may return a text error with exit status 0; require valid PNG signatures,
# dimensions and end markers. Missing captures are release-blocking.
python3 scripts/validate-qa-screenshots.py || status=1
exit "$status"
