#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ARCHIVE_INPUT="${SOURCE_ARCHIVE:-$ROOT_DIR/Apk_agent_pro.zip}"
DEST_INPUT="${APP_SOURCE_DIR:-$ROOT_DIR/app-source}"
SAFETY_SCRIPT="$ROOT_DIR/.github/scripts/archive_safety.py"

case "$ARCHIVE_INPUT" in
  /*) ARCHIVE="$ARCHIVE_INPUT" ;;
  *) ARCHIVE="$ROOT_DIR/$ARCHIVE_INPUT" ;;
esac
case "$DEST_INPUT" in
  /*) DEST="$DEST_INPUT" ;;
  *) DEST="$ROOT_DIR/$DEST_INPUT" ;;
esac

test -s "$ARCHIVE" || { echo "SOURCE_ARCHIVE_NOT_FOUND_OR_EMPTY=$ARCHIVE" >&2; exit 1; }
test -s "$SAFETY_SCRIPT" || { echo "ARCHIVE_SAFETY_SCRIPT_MISSING=$SAFETY_SCRIPT" >&2; exit 1; }

ARCHIVE_SHA="$(sha256sum "$ARCHIVE" | awk '{print $1}')"
MARKER="$DEST/.source-archive.sha256"
PROJECT="$DEST/Apk_agent_pro"

if [[ -e "$DEST" ]]; then
  test -d "$DEST" || { echo "APP_SOURCE_DESTINATION_NOT_DIRECTORY=$DEST" >&2; exit 1; }
  test -s "$MARKER" || { echo "APP_SOURCE_EXISTS_WITHOUT_MATERIALIZATION_MARKER=$DEST" >&2; exit 1; }
  RECORDED_SHA="$(tr -d '[:space:]' < "$MARKER")"
  [[ "$RECORDED_SHA" == "$ARCHIVE_SHA" ]] || {
    echo "APP_SOURCE_ARCHIVE_FINGERPRINT_MISMATCH expected=$ARCHIVE_SHA actual=$RECORDED_SHA" >&2
    exit 1
  }
  test -s "$PROJECT/settings.gradle.kts" || { echo "APP_SOURCE_REQUIRED_FILE_MISSING=settings.gradle.kts" >&2; exit 1; }
  test -s "$PROJECT/app/build.gradle.kts" || { echo "APP_SOURCE_REQUIRED_FILE_MISSING=app/build.gradle.kts" >&2; exit 1; }
  test -s "$PROJECT/gradlew" || { echo "APP_SOURCE_REQUIRED_FILE_MISSING=gradlew" >&2; exit 1; }
  echo "APP_SOURCE_ALREADY_MATERIALIZED=true"
  echo "APP_SOURCE_ARCHIVE_SHA256=$ARCHIVE_SHA"
  echo "APP_SOURCE_PROJECT=$PROJECT"
  exit 0
fi

mkdir -p "$(dirname -- "$DEST")"
STAGING="$(mktemp -d "$(dirname -- "$DEST")/.app-source-stage.XXXXXX")"
cleanup() { [[ -z "${STAGING:-}" ]] || rm -rf -- "$STAGING"; }
trap cleanup EXIT

python3 "$SAFETY_SCRIPT" --self-test
python3 "$SAFETY_SCRIPT" --archive "$ARCHIVE" --destination "$STAGING"

mapfile -t PROJECT_ROOTS < <(
  find "$STAGING" -mindepth 1 -maxdepth 1 -type d -name 'Apk_agent_pro' -print
)
[[ "${#PROJECT_ROOTS[@]}" -eq 1 ]] || {
  echo "CANONICAL_PROJECT_ROOT_COUNT=${#PROJECT_ROOTS[@]} expected=1" >&2
  exit 1
}
STAGED_PROJECT="${PROJECT_ROOTS[0]}"
for required in settings.gradle.kts build.gradle.kts gradlew app/build.gradle.kts app/src/main/AndroidManifest.xml; do
  test -s "$STAGED_PROJECT/$required" || {
    echo "CANONICAL_SOURCE_REQUIRED_FILE_MISSING=$required" >&2
    exit 1
  }
done

printf '%s\n' "$ARCHIVE_SHA" > "$STAGING/.source-archive.sha256"
mv -- "$STAGING" "$DEST"
STAGING=""
trap - EXIT

test -s "$MARKER"
test -s "$PROJECT/settings.gradle.kts"
test -s "$PROJECT/app/build.gradle.kts"
echo "APP_SOURCE_MATERIALIZATION_OK=true"
echo "APP_SOURCE_ARCHIVE_SHA256=$ARCHIVE_SHA"
echo "APP_SOURCE_PROJECT=$PROJECT"
