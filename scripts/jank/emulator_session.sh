#!/usr/bin/env bash
# Runs inside android-emulator-runner (emulator booted). Installs the APK under test and runs the scripted scenarios.
set -u
LABEL="${1:-}"
TRACE="${2:-false}"
AB="${3:-calm:set=calm_visuals=true}"
VISUAL="${4:-false}"
mkdir -p jank-out
adb wait-for-device
adb shell getprop ro.build.fingerprint | tee jank-out/device.txt
adb shell wm size | tee -a jank-out/device.txt
adb shell wm density | tee -a jank-out/device.txt
adb shell getprop ro.hardware.egl | tee -a jank-out/device.txt
adb install -r -g app-under-test.apk
EXTRA=""
if [ "$TRACE" = "true" ]; then EXTRA="--trace"; fi
if [ "$VISUAL" = "true" ]; then EXTRA="$EXTRA --visual"; fi
if [ -f app-base.apk ]; then EXTRA="$EXTRA --base-apk app-base.apk"; fi
timeout 3300 python3 scripts/jank/run.py --out jank-out --label "$LABEL" --ab "$AB" $EXTRA 2>&1 | tee jank-out/run.log
timeout 60 adb logcat -d -b crash > jank-out/crash.txt 2>/dev/null || true
timeout 60 adb logcat -d -t 3000 > jank-out/logcat.txt 2>/dev/null || true
exit 0
