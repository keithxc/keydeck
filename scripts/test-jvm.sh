#!/usr/bin/env bash
# Host-only JUnit 4 runner; compatible with macOS's Bash 3.
set -euo pipefail

if [[ $# -ne 0 ]]; then
  echo "Usage: $0 (optional ANDROID_SDK_ROOT environment override)" >&2
  exit 2
fi
cd "$(dirname "${BASH_SOURCE[0]}")/.."
if [[ -f "../tools/build-paths.py" ]]; then
  BUILD_EXPORTS="$(python3 ../tools/build-paths.py --project keydeck --checkout "$PWD" --task jvm-tests --shell)" || exit 1
  eval "$BUILD_EXPORTS"
else
  BUILD_BASE="${KEYDECK_BUILD_ROOT:-${TMPDIR:-/tmp}/keydeck-build}"
  MYGIT_WORK_DIR="$BUILD_BASE/work"
  MYGIT_LOGS_DIR="$BUILD_BASE/logs"
  MYGIT_CACHE_DIR="$BUILD_BASE/cache"
fi

mkdir -p "$MYGIT_WORK_DIR" "$MYGIT_LOGS_DIR" "$MYGIT_CACHE_DIR/host-jars"
WORK="$(mktemp -d "$MYGIT_WORK_DIR/host-jvm.XXXXXX")"
LOG="$MYGIT_LOGS_DIR/${WORK##*/}.log"
CACHE="$MYGIT_CACHE_DIR/host-jars"

{
  echo "Work: $WORK"
  echo "Log: $LOG"
  mkdir -p "$WORK/main-classes" "$WORK/test-classes" "$WORK/tmp" "$WORK/home" "$WORK/cache"
  export TMPDIR="$WORK/tmp" TMP="$WORK/tmp" TEMP="$WORK/tmp"
  export XDG_CACHE_HOME="$WORK/cache"
  unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS JDK_JAVAC_OPTIONS
  JVM=(-XX:-UsePerfData "-Djava.io.tmpdir=$WORK/tmp" "-Duser.home=$WORK/home")
  COMPILER=(javac)
  for OPTION in "${JVM[@]}"; do COMPILER+=("-J$OPTION"); done
  COMPILER+=(-encoding UTF-8 -source 11 -target 11 -Xlint:-options)

  ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
  [[ -d "$ANDROID_SDK" ]] || ANDROID_SDK="$HOME/Android/Sdk"
  PLATFORM_JAR="$(ls -1 "$ANDROID_SDK"/platforms/android-*/android.jar | sort -V | tail -n 1)"
  echo "Android API jar: $PLATFORM_JAR"

  STAGED=""
  trap 'if [[ -n "$STAGED" ]]; then rm -f "$STAGED"; fi' EXIT
  checksum() {
    printf '%s  %s\n' "$2" "$1" | shasum -a 256 -c - >/dev/null
  }
  cache_jar() {
    local NAME="$1" COORDINATE="$2" SHA256="$3"
    if [[ -f "$CACHE/$NAME" ]] && checksum "$CACHE/$NAME" "$SHA256"; then
      return
    fi
    STAGED="$(mktemp "$CACHE/.$NAME.XXXXXX")"
    echo "Fetching: $NAME"
    curl -fsSL "https://repo.maven.apache.org/maven2/$COORDINATE/$NAME" -o "$STAGED"
    checksum "$STAGED" "$SHA256"
    mv -f "$STAGED" "$CACHE/$NAME"
    STAGED=""
  }
  cache_jar junit-4.13.2.jar junit/junit/4.13.2 \
    8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3
  cache_jar hamcrest-core-1.3.jar org/hamcrest/hamcrest-core/1.3 \
    66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9
  cache_jar icu4j-78.1.jar com/ibm/icu/icu4j/78.1 \
    bbb70d3be23110d7295823eee0c2e896ac3b619b3c0f26168f65eb972df51d2a
  CLASSPATH="$WORK/main-classes:$CACHE/junit-4.13.2.jar:$CACHE/hamcrest-core-1.3.jar:$CACHE/icu4j-78.1.jar:$PLATFORM_JAR"

  MAIN_SOURCES=() TEST_SOURCES=() TEST_CLASSES=()
  while IFS= read -r -d '' SOURCE; do
    MAIN_SOURCES+=("$SOURCE")
  done < <(find app/src/main/java -type f -name '*.java' -print0)
  while IFS= read -r -d '' SOURCE; do
    TEST_SOURCES+=("$SOURCE")
    if [[ "$SOURCE" == *Test.java ]]; then
      CLASS="${SOURCE#app/src/test/java/}"
      CLASS="${CLASS%.java}"
      TEST_CLASSES+=("${CLASS//\//.}")
    fi
  done < <(find app/src/test/java -type f -name '*.java' -print0 | LC_ALL=C sort -z)
  if [[ ${#MAIN_SOURCES[@]} -eq 0 || ${#TEST_CLASSES[@]} -eq 0 ]]; then
    echo "ERROR: Production Java sources and *Test.java classes are required." >&2
    exit 1
  fi

  echo "Compiling production Java..."
  "${COMPILER[@]}" -cp "$PLATFORM_JAR" -d "$WORK/main-classes" "${MAIN_SOURCES[@]}"
  echo "Compiling test Java..."
  "${COMPILER[@]}" -cp "$CLASSPATH" -d "$WORK/test-classes" "${TEST_SOURCES[@]}"
  java "${JVM[@]}" -cp "$WORK/test-classes:$CLASSPATH" org.junit.runner.JUnitCore "${TEST_CLASSES[@]}"
} 2>&1 | tee "$LOG"
