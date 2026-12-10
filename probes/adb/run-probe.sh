#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
MYGIT_ROOT="$(cd "$REPO_ROOT/.." && pwd)"

MODE="inspect"
SPLIT_Y="2120"
SERIAL=""
ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
[[ -d "$ANDROID_SDK" ]] || ANDROID_SDK="$HOME/Android/Sdk"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --mode) MODE="$2"; shift 2 ;;
    --split-y) SPLIT_Y="$2"; shift 2 ;;
    --serial|-s) SERIAL="$2"; shift 2 ;;
    --sdk) ANDROID_SDK="$2"; shift 2 ;;
    -h|--help)
      echo "Usage: $0 [--mode inspect|mode6|vd] [--split-y 2120] [--serial <adb-serial>] [--sdk <sdk-dir>]"
      exit 0
      ;;
    *) echo "Unknown arg: $1" >&2; exit 2 ;;
  esac
done

ADB="$ANDROID_SDK/platform-tools/adb"
if [[ ! -x "$ADB" ]]; then
  ADB="$(command -v adb || true)"
fi
if [[ -z "$ADB" || ! -x "$ADB" ]]; then
  echo "ERROR: adb not found (checked $ANDROID_SDK/platform-tools/adb and PATH)" >&2
  exit 1
fi

PLATFORM_JAR="$(ls -1 "$ANDROID_SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n 1)"
D8_BIN="$(ls -1 "$ANDROID_SDK"/build-tools/*/d8 2>/dev/null | sort -V | tail -n 1)"
if [[ -z "$PLATFORM_JAR" || -z "$D8_BIN" ]]; then
  echo "ERROR: android.jar or d8 not found under $ANDROID_SDK" >&2
  exit 1
fi

if [[ -f "$MYGIT_ROOT/tools/build-paths.py" ]]; then
  BUILD_EXPORTS="$(python3 "$MYGIT_ROOT/tools/build-paths.py" --project keydeck --checkout "$REPO_ROOT" --task adb-probe --shell)"
  eval "$BUILD_EXPORTS"
else
  MYGIT_WORK_DIR="${KEYDECK_BUILD_ROOT:-${TMPDIR:-/tmp}/keydeck-build}/probe-work"
fi

WORK_DIR="$MYGIT_WORK_DIR/probe-dex"
CLASSES_DIR="$WORK_DIR/classes"
mkdir -p "$CLASSES_DIR"

javac -cp "$PLATFORM_JAR" -d "$CLASSES_DIR" "$SCRIPT_DIR/KeyDeckProbe.java"
"$D8_BIN" --lib "$PLATFORM_JAR" --output "$WORK_DIR" "$CLASSES_DIR"/KeyDeckProbe*.class

ADB_ARGS=()
if [[ -n "$SERIAL" ]]; then
  ADB_ARGS=(-s "$SERIAL")
fi

REMOTE_DEX="/data/local/tmp/keydeck_probe.dex"
cleanup_remote() {
  "$ADB" "${ADB_ARGS[@]}" shell "rm -f '$REMOTE_DEX'" >/dev/null 2>&1 || true
}
trap cleanup_remote EXIT

"$ADB" "${ADB_ARGS[@]}" push "$WORK_DIR/classes.dex" "$REMOTE_DEX" >/dev/null
"$ADB" "${ADB_ARGS[@]}" shell "CLASSPATH='$REMOTE_DEX' app_process /system/bin KeyDeckProbe '$MODE' '$SPLIT_Y'"
