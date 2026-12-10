#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MYGIT_ROOT="$(cd "$REPO_ROOT/.." && pwd)"

detect_sdk() {
  for candidate in "${ANDROID_SDK_ROOT:-}" "${ANDROID_HOME:-}" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    if [[ -n "$candidate" && -d "$candidate" ]]; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  return 1
}

ANDROID_SDK="$(detect_sdk || true)"
DEPLOY=0
SERIAL=""
SPLIT_Y=""
ACTIVATE_IME=0
SET_HOME=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --deploy) DEPLOY=1; shift ;;
    --serial|-s) SERIAL="$2"; shift 2 ;;
    --split-y) SPLIT_Y="$2"; shift 2 ;;
    --keep-ime) ACTIVATE_IME=0; shift ;;
    --set-home) SET_HOME=1; shift ;;
    --sdk) ANDROID_SDK="$2"; shift 2 ;;
    -h|--help)
      echo "Usage: $0 [--deploy] [--set-home] [--serial <id>] [--split-y 2090] [--keep-ime] [--sdk <sdk-dir>]"
      exit 0
      ;;
    *) echo "Unknown arg: $1" >&2; exit 2 ;;
  esac
done

BUILD_TOOLS_DIR="$(ls -1d "$ANDROID_SDK"/build-tools/* 2>/dev/null | sort -V | tail -n 1)"
PLATFORM_JAR="$(ls -1 "$ANDROID_SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n 1)"
ADB="$ANDROID_SDK/platform-tools/adb"

AAPT2="$BUILD_TOOLS_DIR/aapt2"
D8="$BUILD_TOOLS_DIR/d8"
ZIPALIGN="$BUILD_TOOLS_DIR/zipalign"
APKSIGNER="$BUILD_TOOLS_DIR/apksigner"

for tool in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER" "$PLATFORM_JAR"; do
  if [[ ! -e "$tool" ]]; then
    echo "ERROR: Missing Android SDK tool/file: $tool" >&2
    exit 1
  fi
done

if [[ -f "$MYGIT_ROOT/tools/build-paths.py" ]]; then
  BUILD_EXPORTS="$(python3 "$MYGIT_ROOT/tools/build-paths.py" --project keydeck --checkout "$REPO_ROOT" --task dev --shell)"
  eval "$BUILD_EXPORTS"
else
  BUILD_BASE="${KEYDECK_BUILD_ROOT:-${TMPDIR:-/tmp}/keydeck-build}"
  MYGIT_WORK_DIR="$BUILD_BASE/work"
  MYGIT_CACHE_DIR="$BUILD_BASE/cache"
  MYGIT_DIST_DIR="$BUILD_BASE/dist"
fi

WORK="$MYGIT_WORK_DIR/apk-build"
RES_OUT="$WORK/res-flat"
GEN_SRC="$WORK/gen-src"
CLASSES="$WORK/classes"
DEX_OUT="$WORK/dex"
mkdir -p "$RES_OUT" "$GEN_SRC" "$CLASSES" "$DEX_OUT" "$MYGIT_CACHE_DIR" "$MYGIT_DIST_DIR"
rm -rf "$RES_OUT"/* "$GEN_SRC"/* "$CLASSES"/* "$DEX_OUT"/*

APP_MAIN="$REPO_ROOT/app/src/main"
VERSION="$(tr -d '[:space:]' < "$REPO_ROOT/VERSION")"
UNSIGNED_APK="$WORK/keydeck-unsigned.apk"
ALIGNED_APK="$WORK/keydeck-aligned.apk"
FINAL_APK="$MYGIT_DIST_DIR/keydeck-${VERSION}-debug.apk"
KEYSTORE="$MYGIT_CACHE_DIR/keydeck-debug.keystore"

echo "[1/5] Compiling Android resources..."
"$AAPT2" compile --dir "$APP_MAIN/res" -o "$RES_OUT/res.zip"
"$AAPT2" link \
  -I "$PLATFORM_JAR" \
  --manifest "$APP_MAIN/AndroidManifest.xml" \
  --java "$GEN_SRC" \
  -o "$UNSIGNED_APK" \
  "$RES_OUT/res.zip"

echo "[2/5] Compiling Java sources..."
JAVA_FILES=()
while IFS= read -r f; do
  JAVA_FILES+=("$f")
done < <(find "$APP_MAIN/java" "$GEN_SRC" -name '*.java' | sort)

javac \
  -source 11 -target 11 \
  -Xlint:-options -Xlint:-deprecation \
  -cp "$PLATFORM_JAR" \
  -d "$CLASSES" \
  "${JAVA_FILES[@]}"

echo "[3/5] Converting bytecode to DEX..."
CLASS_FILES=()
while IFS= read -r f; do
  CLASS_FILES+=("$f")
done < <(find "$CLASSES" -name '*.class' | sort)
"$D8" --min-api 31 --lib "$PLATFORM_JAR" --output "$DEX_OUT" "${CLASS_FILES[@]}"

echo "[4/5] Packaging, aligning, and signing APK..."
(cd "$DEX_OUT" && zip -q -u "$UNSIGNED_APK" classes.dex)
"$ZIPALIGN" -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"

if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias keydeckdebug \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=KeyDeck Debug,O=KeyDeck,C=US" >/dev/null 2>&1
fi

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --ks-key-alias keydeckdebug \
  --out "$FINAL_APK" \
  "$ALIGNED_APK"

echo "[5/5] Built signed APK: $FINAL_APK"

if [[ "$DEPLOY" -eq 0 ]]; then
  exit 0
fi

ADB_ARGS=()
if [[ -n "$SERIAL" ]]; then
  ADB_ARGS=(-s "$SERIAL")
fi

echo "[Deploy] Installing KeyDeck v${VERSION}..."
"$ADB" "${ADB_ARGS[@]}" install -r "$FINAL_APK"

echo "[Deploy] Granting overlay + notification permissions..."
"$ADB" "${ADB_ARGS[@]}" shell "
appops set com.keithxc.keydeck SYSTEM_ALERT_WINDOW allow
pm grant com.keithxc.keydeck android.permission.POST_NOTIFICATIONS 2>/dev/null || true
ime enable com.keithxc.keydeck/.ime.KeyDeckImeService
"

if [[ -z "$SPLIT_Y" ]]; then
  DISP_H="$("$ADB" "${ADB_ARGS[@]}" shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -n 1 | cut -dx -f2 | tr -d '\r')"
  if [[ -n "$DISP_H" && "$DISP_H" -gt 1000 ]]; then
    SPLIT_Y=$(( DISP_H * 67 / 100 ))
  else
    SPLIT_Y="2090"
  fi
fi

echo "[Deploy] Restarting KeyDeckDaemon (uid=2000, split-y=${SPLIT_Y})..."
"$ADB" "${ADB_ARGS[@]}" shell '
if [ -f /data/local/tmp/keydeck_daemon.pid ]; then
  kill "$(cat /data/local/tmp/keydeck_daemon.pid)" 2>/dev/null || true
  rm -f /data/local/tmp/keydeck_daemon.pid
fi
sleep 0.2
APK_PATH=$(pm path com.keithxc.keydeck | head -n 1 | cut -d: -f2 | tr -d "\r")
nohup env CLASSPATH="$APK_PATH" app_process /system/bin com.keithxc.keydeck.daemon.KeyDeckDaemon --enabled --split-y '"$SPLIT_Y"' >/data/local/tmp/keydeck_daemon.log 2>&1 </dev/null &
echo $! > /data/local/tmp/keydeck_daemon.pid
sleep 0.6
cat /data/local/tmp/keydeck_daemon.log | head -n 5
'

if [[ "$ACTIVATE_IME" -eq 1 ]]; then
  echo "[Deploy] Activating KeyDeck software IME..."
  "$ADB" "${ADB_ARGS[@]}" shell "ime set com.keithxc.keydeck/.ime.KeyDeckImeService"
else
  echo "[Deploy] Physical Keyboard Mode (UHID) active — using real Gboard/system IME with show_ime_with_hard_keyboard=0..."
  "$ADB" "${ADB_ARGS[@]}" shell "
    settings put secure show_ime_with_hard_keyboard 0
    ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
  "
fi

echo "[Deploy] Launching KeyDeck dashboard + Starting Resting Keyboard Deck..."
"$ADB" "${ADB_ARGS[@]}" shell "am start -n com.keithxc.keydeck/.ui.MainActivity --ez autostart true"

if [[ "$SET_HOME" -eq 1 ]]; then
  echo "[Deploy] Setting KeyDeck as default HOME launcher..."
  "$ADB" "${ADB_ARGS[@]}" shell "
    cmd role add-role-holder --user 0 android.app.role.HOME com.keithxc.keydeck
    sleep 0.5
    input keyevent 3
  "
fi
echo "[Deploy] Done!"
