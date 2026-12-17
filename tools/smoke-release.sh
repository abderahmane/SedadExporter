#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
apk=dist/SedadExporter-0.3.2.apk
package=mr.sedad.exporter
# Dedicated disposable emulator; no Sedad installation or real data.
{
  test "${GITHUB_ACTIONS:-}" = true
  [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 || "$(adb shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]]
  test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 34
  (cd dist && sha256sum -c SHA256SUMS.txt)
  adb install "$apk"
  adb shell pm path "$package" | grep -F 'package:'
  adb shell am start -W -n "$package/.MainActivity" | tee /tmp/sedad-launch.txt
  grep -Eq '^Status: ok' /tmp/sedad-launch.txt
  sleep 3
  adb shell pidof "$package" | grep -Eq '[0-9]+'
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$package/"
  python3 tools/check-smoke-ui.py --full
  adb shell am force-stop "$package"
  adb install -r "$apk"
  adb shell am start -W -n "$package/.MainActivity" | tee /tmp/sedad-launch.txt
  grep -Eq '^Status: ok' /tmp/sedad-launch.txt
  sleep 3
  adb shell pidof "$package" | grep -Eq '[0-9]+'
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$package/"
  python3 tools/check-smoke-ui.py
  echo 'PASS: Android 14 fresh install, storage and consultation, same-APK reinstall and relaunch'
} 2>&1 | tee dist/emulator-smoke.txt
