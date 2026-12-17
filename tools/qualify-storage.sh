#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# CI disposable emulator only. No uninstall/test actions on the user's phone.
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 || "$(adb shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]]
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 34
mkdir -p dist
rm -rf app/build/outputs/androidTest-results/connected
{
  gradle --no-daemon --max-workers=2 --stacktrace :app:connectedDebugAndroidTest
  python3 tools/check-storage-results.py
  # Debug and signed release use different keys. This is a disposable CI emulator.
  for package in mr.sedad.exporter.test mr.sedad.exporter; do
    if adb shell pm path "$package" | grep -Fq 'package:'; then
      adb uninstall "$package"
    fi
  done
} 2>&1 | tee dist/storage-instrumented.txt
bash tools/smoke-release.sh
