#!/usr/bin/env bash
# Requires Android SDK platform 35, Build Tools 35, JDK 17+ and an APK signing key.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
platform=${KADR_ANDROID_JAR:-"$sdk/platforms/android-35/android.jar"}
tools=${KADR_BUILD_TOOLS:-"$sdk/build-tools/35.0.0"}
output=${1:-"$PWD/Kadr-8.0.0-alpha10.apk"}
: "${KADR_KEYSTORE:?Set KADR_KEYSTORE to the signing keystore path}"
: "${KADR_SIGNING_PASSWORD:?Set KADR_SIGNING_PASSWORD in the environment}"
: "${KADR_KEY_ALIAS:=kadr}"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
src="$PWD/app/src/main"
mkdir -p "$work"/{gen,classes,dex}
assets="$src/assets"
if [ -n "${KADR_ASSETS:-}" ]; then
    assets="$KADR_ASSETS"
elif [ "${KADR_PREVIEW:-0}" = "1" ]; then
    assets="$work/assets"
    python3 tools/preview.py "$assets"
elif [ "${KADR_COMPACT:-0}" = "1" ]; then
    assets="$work/assets"
    python3 tools/compact.py "$assets"
fi

manifest="$src/AndroidManifest.xml"
if [ "${KADR_SIDE_BY_SIDE:-0}" = "1" ]; then
    manifest="$work/AndroidManifest.xml"
    sed -e 's/package="app.kadr.mobile"/package="app.kadr.preview80"/' -e 's/android:label="Кадр"/android:label="Кадр 8"/' "$src/AndroidManifest.xml" > "$manifest"
fi
"$tools/aapt2" compile --dir "$src/res" -o "$work/res.zip"
"$tools/aapt2" link -I "$platform" --manifest "$manifest" \
    --java "$work/gen" --extra-packages androidx.media3.exoplayer -A "$assets" -0 mp4 -o "$work/app.apk" "$work/res.zip"
find "$src/java" "$work/gen" -name '*.java' -print0 |
    xargs -0 javac -Xlint:-options --release 8 -classpath "$platform:$(printf '%s:' "$PWD"/libs/*.jar)" -d "$work/classes"
find "$work/classes" -name '*.class' -print0 |
    xargs -0 "$tools/d8" --min-api 26 --lib "$platform" --release --output "$work/dex" "$PWD"/libs/*.jar
(cd "$work/dex" && zip -q -0 "$work/app.apk" classes*.dex)
"$tools/zipalign" -f -P 16 4 "$work/app.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$KADR_KEYSTORE" --ks-key-alias "$KADR_KEY_ALIAS" \
    --ks-pass env:KADR_SIGNING_PASSWORD --out "$output" "$work/aligned.apk"
"$tools/apksigner" verify --verbose "$output"
