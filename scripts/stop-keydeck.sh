#!/usr/bin/env bash
set -euo pipefail

ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
[[ -d "$ANDROID_SDK" ]] || ANDROID_SDK="$HOME/Android/Sdk"
ADB="$ANDROID_SDK/platform-tools/adb"
[[ -x "$ADB" ]] || ADB="$(command -v adb)"
SERIAL=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --serial|-s) SERIAL="$2"; shift 2 ;;
    *) echo "Unknown arg: $1" >&2; exit 2 ;;
  esac
done

ADB_ARGS=()
if [[ -n "$SERIAL" ]]; then
  ADB_ARGS=(-s "$SERIAL")
fi

"$ADB" "${ADB_ARGS[@]}" shell '
am start -n com.keithxc.keydeck/.ui.MainActivity --ez autostop true >/dev/null 2>&1 || true
sleep 0.3
if command -v toybox >/dev/null 2>&1; then
  printf "RESTORE_HOME\nRESTORE_IME\nSHUTDOWN\n" | toybox nc 127.0.0.1 42917 2>/dev/null || true
fi
if [ -f /data/local/tmp/keydeck_daemon.pid ]; then
  kill "$(cat /data/local/tmp/keydeck_daemon.pid)" 2>/dev/null || true
  rm -f /data/local/tmp/keydeck_daemon.pid
fi
'
echo "KeyDeck stopped and windows restored."
