#!/usr/bin/env bash
set -euo pipefail
PKG=com.example.stage2demo
EVIDENCE=app/build/stage2-evidence
check() {
  local apk="$1" expected="$2" forbidden="$3" xml="$4"
  adb install -r "$apk"
  adb shell am force-stop "$PKG" || true
  adb shell am start -W -n "$PKG/.MainActivity"
  sleep 2
  adb shell uiautomator dump "/sdcard/$xml" >/dev/null
  adb shell cat "/sdcard/$xml" | grep -F "$expected"
  if [ -n "$forbidden" ]; then
    if adb shell cat "/sdcard/$xml" | grep -F "$forbidden"; then
      echo "Unexpected text found: $forbidden" >&2
      return 1
    fi
  fi
}
test -s "$EVIDENCE/stage2demo-original.apk"
test -s "$EVIDENCE/stage2demo-patched.apk"
check "$EVIDENCE/stage2demo-original.apk" "STAGE2_ORIGINAL_TEXT" "STAGE2_PATCHED_TEXT" "stage2-original.xml"
check "$EVIDENCE/stage2demo-patched.apk" "STAGE2_PATCHED_TEXT" "STAGE2_ORIGINAL_TEXT" "stage2-patched.xml"
echo "STAGE2_ORIGINAL_AND_PATCHED_DEMO_VISIBLE_TEXT_VERIFIED=true"
