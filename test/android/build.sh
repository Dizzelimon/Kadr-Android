#!/usr/bin/env bash
# Separate test application, signed with the same key as the preview.
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{target,test,dex}
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
platform=${KADR_ANDROID_JAR:-"$sdk/platforms/android-35/android.jar"}
tools=${KADR_BUILD_TOOLS:-"$sdk/build-tools/35.0.0"}
cp="$platform:$(printf '%s:' libs/*.jar)"
javac -Xlint:-options --release 8 -encoding UTF-8 -cp "$cp" -d "$work/target" app/src/main/java/app/kadr/*.java
javac -Xlint:-options --release 8 -encoding UTF-8 -cp "$work/target:$cp" -d "$work/test" test/android/*.java
(cd "$work/target";zip -qr "$work/target.jar" .)
(cd "$work/test";zip -qr "$work/test.jar" .)
"$tools/aapt2" link -I "$platform" --manifest test/android/AndroidManifest.xml -o "$work/blank.apk"
deps=()
for file in libs/*.jar; do deps+=(--classpath "$file"); done
"$tools/d8" --min-api 26 --lib "$platform" --classpath "$work/target.jar" "${deps[@]}" --output "$work/dex" "$work/test.jar"
(cd "$work/dex";zip -q -0 "$work/blank.apk" classes*.dex)
"$tools/zipalign" -f 4 "$work/blank.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$KADR_KEYSTORE" --ks-key-alias "${KADR_KEY_ALIAS:-kadr}" --ks-pass env:KADR_SIGNING_PASSWORD --out "$1" "$work/aligned.apk"
