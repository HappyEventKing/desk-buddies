#!/usr/bin/env bash
set -euo pipefail
PROJECT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
TASK_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/.local/share/android-dev/sdk}}"
TASK_JDK="${DESK_JDK_HOME:-$HOME/.local/share/android-dev/jdk}"
if [[ ! -x "$TASK_JDK/bin/javac" ]]; then TASK_JDK="${JAVA_HOME:?Set DESK_JDK_HOME or JAVA_HOME to a JDK 17+ installation}"; fi
export JAVA_HOME="$TASK_JDK"
export PATH="$TASK_JDK/bin:$PATH"
TOOLS="$TASK_SDK/build-tools/36.0.0"
ANDROID_JAR="$TASK_SDK/platforms/android-36/android.jar"
APP_GRADLE="$PROJECT_DIR/app/build.gradle"
MIN_SDK="$(sed -nE 's/^[[:space:]]*minSdk[[:space:]]+([0-9]+).*$/\1/p' "$APP_GRADLE" | head -1)"
TARGET_SDK="$(sed -nE 's/^[[:space:]]*targetSdk[[:space:]]+([0-9]+).*$/\1/p' "$APP_GRADLE" | head -1)"
VERSION_CODE="$(sed -nE 's/^[[:space:]]*versionCode[[:space:]]+([0-9]+).*$/\1/p' "$APP_GRADLE" | head -1)"
VERSION_NAME="$(sed -nE "s/^[[:space:]]*versionName[[:space:]]+'([^']+)'.*$/\\1/p" "$APP_GRADLE" | head -1)"
[[ -n "$MIN_SDK" && -n "$TARGET_SDK" && -n "$VERSION_CODE" && -n "$VERSION_NAME" ]] || {
    echo "Could not read SDK/version settings from $APP_GRADLE" >&2; exit 1;
}
for required in "$TOOLS/aapt2" "$TOOLS/d8" "$TOOLS/apksigner" "$ANDROID_JAR"; do
    [[ -f "$required" ]] || { echo "Missing SDK component: $required" >&2; exit 1; }
done
OUT="$PROJECT_DIR/build"
BUILD_MODE="${1:-debug}"
if [[ "$BUILD_MODE" != debug && "$BUILD_MODE" != release ]]; then
    echo "Usage: bash scripts/build.sh [debug|release]" >&2; exit 2
fi
if [[ "$BUILD_MODE" == release ]]; then
    : "${DESK_RELEASE_KEYSTORE:?Set DESK_RELEASE_KEYSTORE to your release keystore}"
    : "${DESK_RELEASE_KEY_ALIAS:?Set DESK_RELEASE_KEY_ALIAS to your signing key alias}"
    : "${DESK_RELEASE_STORE_PASSWORD:?Set DESK_RELEASE_STORE_PASSWORD}"
    : "${DESK_RELEASE_KEY_PASSWORD:?Set DESK_RELEASE_KEY_PASSWORD}"
fi
mkdir -p "$OUT/classes" "$OUT/generated" "$OUT/dex"
find "$OUT/classes" "$OUT/generated" "$OUT/dex" -type f -delete
"$TOOLS/aapt2" compile --dir "$PROJECT_DIR/app/src/main/res" -o "$OUT/resources.zip"
DEBUG_OPTION=()
if [[ "$BUILD_MODE" == debug ]]; then DEBUG_OPTION+=(--debug-mode); fi
"$TOOLS/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
    --manifest "$PROJECT_DIR/app/src/main/AndroidManifest.xml" --java "$OUT/generated" "${DEBUG_OPTION[@]}" \
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
    "$OUT/resources.zip"
find "$PROJECT_DIR/app/src/main/java" "$OUT/generated" -name '*.java' > "$OUT/sources.txt"
"$TASK_JDK/bin/javac" --release 8 -encoding UTF-8 -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"
"$TASK_JDK/bin/jar" cf "$OUT/classes.jar" -C "$OUT/classes" .
"$TOOLS/d8" --lib "$ANDROID_JAR" --min-api 14 --output "$OUT/dex" "$OUT/classes.jar"
"$TASK_JDK/bin/jar" uf "$OUT/unsigned.apk" -C "$OUT/dex" classes.dex
"$TOOLS/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [[ "$BUILD_MODE" == debug ]]; then
    TASK_KEY_DIR="${DESK_KEY_DIR:-$HOME/.local/share/android-dev/keys}"
    mkdir -p "$TASK_KEY_DIR"
    if [[ ! -f "$TASK_KEY_DIR/desk-debug.keystore" ]]; then
        "$TASK_JDK/bin/keytool" -genkeypair -keystore "$TASK_KEY_DIR/desk-debug.keystore" -storepass android \
            -keypass android -alias androiddebugkey -dname 'CN=Desk Buddies Development' -keyalg RSA -keysize 2048 -validity 10000 >/dev/null
    fi
    "$TOOLS/apksigner" sign --ks "$TASK_KEY_DIR/desk-debug.keystore" --ks-pass pass:android \
        --key-pass pass:android --ks-key-alias androiddebugkey --out "$OUT/desk-buddies-debug.apk" "$OUT/aligned.apk"
else
    "$TOOLS/apksigner" sign --ks "$DESK_RELEASE_KEYSTORE" --ks-pass env:DESK_RELEASE_STORE_PASSWORD \
        --key-pass env:DESK_RELEASE_KEY_PASSWORD --ks-key-alias "$DESK_RELEASE_KEY_ALIAS" \
        --out "$OUT/desk-buddies-release.apk" "$OUT/aligned.apk"
fi
"$TOOLS/apksigner" verify --min-sdk-version 14 "$OUT/desk-buddies-$BUILD_MODE.apk"
echo "Built: $OUT/desk-buddies-$BUILD_MODE.apk"
