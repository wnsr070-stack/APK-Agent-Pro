#!/usr/bin/env bash
set -euo pipefail

APK="\${1:?usage: run_stage3_emulator.sh <apk>}"
OUT="\${2:-app/build/stage3-evidence}"
PKG="com.example.stage2demo"
mkdir -p "$OUT"
test -s "$APK"

SDK="\${ANDROID_HOME:-/usr/local/lib/android/sdk}"
APKSIGNER="$SDK/build-tools/35.0.0/apksigner"
AAPT="$SDK/build-tools/35.0.0/aapt"
test -x "$APKSIGNER"
test -x "$AAPT"

"$APKSIGNER" verify --verbose --print-certs "$APK" > "$OUT/signature.txt"
"$AAPT" dump badging "$APK" > "$OUT/badging.txt"
sha256sum "$APK" | tee "$OUT/apk-sha256.txt"
grep -F "package: name='$PKG'" "$OUT/badging.txt"
grep -F "launchable-activity: name='com.example.stage2demo.MainActivity'" "$OUT/badging.txt"

adb install "$APK" | tee "$OUT/install.txt"
grep -F "Success" "$OUT/install.txt"
adb shell am force-stop "$PKG"
adb shell am start -W -n "$PKG/.MainActivity" | tee "$OUT/launch.txt"
grep -E "Status: ok|Complete" "$OUT/launch.txt"
adb shell dumpsys package "$PKG" > "$OUT/installed-package.txt"
adb shell dumpsys activity activities > "$OUT/activities.txt"
grep -F "$PKG" "$OUT/installed-package.txt"
grep -F "$PKG" "$OUT/activities.txt"

printf 'not-an-apk' > "$OUT/not-an-apk.apk"
set +e
adb install "$OUT/not-an-apk.apk" > "$OUT/invalid-install.txt" 2>&1
invalid_status=$?
set -e
test "$invalid_status" -ne 0
grep -E "INSTALL_PARSE_FAILED|Invalid APK|Failure" "$OUT/invalid-install.txt"

keytool -genkeypair -noprompt -keystore "$OUT/alternate.keystore" -storepass changeit \
  -alias alternate -keypass changeit -dname "CN=Stage3 Alternate,O=APK Agent,C=US" \
  -keyalg RSA -keysize 2048 -validity 3650
"$APKSIGNER" sign --ks "$OUT/alternate.keystore" --ks-pass pass:changeit \
  --key-pass pass:changeit --out "$OUT/signature-mismatch.apk" "$APK"
set +e
adb install -r "$OUT/signature-mismatch.apk" > "$OUT/signature-mismatch-install.txt" 2>&1
mismatch_status=$?
set -e
test "$mismatch_status" -ne 0
grep -F "INSTALL_FAILED_UPDATE_INCOMPATIBLE" "$OUT/signature-mismatch-install.txt"

{
  echo "STAGE3_APK_SHA256=$(sha256sum "$APK" | awk '{print $1}')"
  echo "STAGE3_PACKAGE=$PKG"
  grep "^package:" "$OUT/badging.txt"
  grep "^launchable-activity:" "$OUT/badging.txt"
  grep -E "Signer #1 certificate SHA-256 digest|Signer #1 certificate DN" "$OUT/signature.txt"
  echo "STAGE3_INSTALL=SUCCESS"
  echo "STAGE3_LAUNCH=SUCCESS"
  echo "STAGE3_INVALID_ARCHIVE_REJECTION=VERIFIED"
  echo "STAGE3_SIGNATURE_MISMATCH_REJECTION=VERIFIED"
} | tee "$OUT/stage3-identity-report.txt"

echo "STAGE3_INSTALL_LAUNCH_IDENTITY_ACCEPTANCE=PASSED"
