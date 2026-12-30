from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
if not root.is_dir():
    raise SystemExit("P1_STANDALONE_SOURCE_ROOT_MISSING")

def edit(rel, replacements):
    path = root / rel
    if not path.is_file():
        raise SystemExit("P1_STANDALONE_REQUIRED_FILE_MISSING: " + rel)
    data = path.read_text(encoding="utf-8")
    original = data
    for old, new in replacements:
        if old in data:
            data = data.replace(old, new)
    if data != original:
        path.write_text(data, encoding="utf-8")
    return data

app = edit("app/build.gradle.kts", [
    ("import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy\n", ""),
    ("  alias(libs.plugins.google.services)\n", ""),
    ("googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }\n", ""),
    ("  // implementation(platform(libs.firebase.bom))\n", ""),
    ("  // implementation(libs.firebase.ai)\n", ""),
    ("  // implementation(libs.firebase.appcheck.recaptcha)\n", ""),
    ("  // implementation(libs.firebase.appcheck.debug)\n", ""),
])
if "google.services" in app or "googleServices" in app or "firebase" in app.lower():
    raise SystemExit("P1_STANDALONE_APP_GRADLE_STILL_REFERENCES_FIREBASE")

root_gradle = edit("build.gradle.kts", [
    ("  alias(libs.plugins.google.services) apply false\n", ""),
])
if "google.services" in root_gradle:
    raise SystemExit("P1_STANDALONE_ROOT_GRADLE_STILL_REFERENCES_GOOGLE_SERVICES")

catalog = edit("gradle/libs.versions.toml", [
    ('firebaseBom = "35.1.0"\n', ""),
    ('googleServices = "4.5.0"\n', ""),
    ('firebase-bom = { group = "com.google.firebase", name = "firebase-bom", version.ref = "firebaseBom" }\n', ""),
    ('firebase-ai = { group = "com.google.firebase", name = "firebase-ai" }\n', ""),
    ('firebase-appcheck-recaptcha = { group = "com.google.firebase", name = "firebase-appcheck-recaptcha" }\n', ""),
    ('firebase-appcheck-debug = { group = "com.google.firebase", name = "firebase-appcheck-debug" }\n', ""),
    ('firebase-firestore = { group = "com.google.firebase", name = "firebase-firestore" }\n', ""),
    ('firebase-auth = { group = "com.google.firebase", name = "firebase-auth" }\n', ""),
    ('google-services = { id = "com.google.gms.google-services", version.ref = "googleServices" }\n', ""),
])
if "google-services" in catalog or "firebase-" in catalog or "googleServices" in catalog:
    raise SystemExit("P1_STANDALONE_VERSION_CATALOG_STILL_REFERENCES_FIREBASE")

properties = edit("gradle.properties", [
    ("# Allow the google-services plugin to work even if the google-services.json is not present.\ngoogleServices.missing.passthrough=true\n", ""),
])
if "googleServices" in properties or "google-services" in properties:
    raise SystemExit("P1_STANDALONE_GRADLE_PROPERTIES_STILL_REFERENCES_GOOGLE_SERVICES")

vm = edit("app/src/main/java/com/example/ui/MainViewModel.kt", [
    ("outputDexFile = outDex", "outputDex = outDex"),
])
if "outputDexFile = outDex" in vm:
    raise SystemExit("P1_SMALI_OUTPUT_DEX_ARGUMENT_NOT_FIXED")
if "adaptiveApkExecutionPipeline.assembleSmali(" not in vm:
    raise SystemExit("P1_SMALI_PIPELINE_CALL_MISSING")

print("P1_FIREBASE_PLUGIN_REMOVED=true")
print("P1_FIREBASE_DEPENDENCY_CATALOG_REMOVED=true")
print("P1_GOOGLE_SERVICES_JSON_NO_LONGER_REQUIRED=true")
print("P1_SMALI_OUTPUT_DEX_ARGUMENT_FIXED=true")
