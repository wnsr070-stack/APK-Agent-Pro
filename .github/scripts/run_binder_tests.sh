#!/usr/bin/env bash
set -euo pipefail
WORKSPACE="${GITHUB_WORKSPACE:-$(pwd)}"
PROJECT_INPUT="${APP_SOURCE_DIR:-source/Apk_agent_pro}"
case "$PROJECT_INPUT" in
  /*) PROJECT="$PROJECT_INPUT" ;;
  *) PROJECT="$WORKSPACE/$PROJECT_INPUT" ;;
esac
cd "$PROJECT"
ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
TARGET_APK="memorytesttarget/build/outputs/apk/debug/memorytesttarget-debug.apk"
TARGET_PACKAGE="com.aistudio.apkagentpro.memorytarget"
test -s "$TARGET_APK"
adb install -r "$TARGET_APK"
adb shell pm path "$TARGET_PACKAGE" | grep -F "$TARGET_PACKAGE"
adb shell dumpsys package "$TARGET_PACKAGE" | grep -F "$TARGET_PACKAGE"
echo "MEMORY_TARGET_SEPARATE_APP_INSTALLED=true"
chmod +x gradlew
./gradlew --no-daemon --no-configuration-cache \
  --init-script ci-maven-mirror.init.gradle \
  --warning-mode all :app:connectedDebugAndroidTest
RESULTS="app/build/outputs/androidTest-results/connected/debug"
test -d "$RESULTS"
python3 - "$RESULTS" <<'PY'
import pathlib
import sys
import xml.etree.ElementTree as ET
root_dir = pathlib.Path(sys.argv[1])
files = sorted(root_dir.rglob("TEST-*.xml"))
if not files:
    raise SystemExit("MEMORY_TARGET_INSTRUMENTATION_XML_MISSING")
required = {
    ("com.example.MemoryTargetIpcInstrumentedTest", "readsAndWritesNamedValuesAcrossSeparateAppProcess"),
    ("com.example.MemoryTargetIpcInstrumentedTest", "rejectsMismatchedTargetAndRegionIdentity"),
}
passed = set()
bad = []
for path in files:
    root = ET.parse(path).getroot()
    for case in root.iter("testcase"):
        key = (case.get("classname", ""), case.get("name", ""))
        if any(case.find(tag) is not None for tag in ("failure", "error", "skipped")):
            bad.append((key, str(path)))
        else:
            passed.add(key)
missing = required - passed
print("MEMORY_TARGET_BINDER_REQUIRED_TESTS=" + repr(sorted(required)))
print("MEMORY_TARGET_BINDER_PASSED_TESTS=" + repr(sorted(passed & required)))
print("MEMORY_TARGET_BINDER_FAILED_TESTS=" + repr(bad))
print("MEMORY_TARGET_BINDER_MISSING_TESTS=" + repr(sorted(missing)))
if bad or missing:
    raise SystemExit("MEMORY_TARGET_BINDER_TESTS_NOT_VERIFIED")
PY
echo "MEMORY_TARGET_CROSS_APP_BINDER_VERIFIED=true"
