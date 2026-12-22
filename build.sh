#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
export LC_ALL=C TZ=UTC
: "${JAVA_HOME:?Set JAVA_HOME to JDK 17 or newer}"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
export PATH="$JAVA_HOME/bin:$PATH"
platform="$ANDROID_HOME/platforms/${ANDROID_PLATFORM:-android-37.0}/android.jar"
tools="$ANDROID_HOME/build-tools/${ANDROID_BUILD_TOOLS:-36.0.0}"

if [[ ${1:-} == --sign && $# == 2 ]]; then
    signing=$(cd -- "$2" && pwd -P)
    source_dir=$(pwd -P)
    if [[ "$signing/" == "$source_dir/"* || ! -f "$signing/key.p12" || ! -f "$signing/password" ||
        -L "$signing/key.p12" || -L "$signing/password" ]]; then
        printf '%s\n' 'Use an external directory with key.p12 and password as regular files.' >&2
        exit 2
    fi
elif [[ $# != 0 ]]; then
    printf '%s\n' 'Usage: ./build.sh [--sign /path/to/private-signing-directory]' >&2
    exit 2
fi

test -r "$platform"
mkdir -p build
stage=$(mktemp -d "$PWD/build/.compile.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
mkdir "$stage/classes" "$stage/dex" "$stage/generated"
"$tools/aapt2" compile --dir res -o "$stage/resources.zip"
"$tools/aapt2" link -A assets -0 rmd -I "$platform" --manifest AndroidManifest.xml --java "$stage/generated" -o "$stage/base.apk" "$stage/resources.zip"
find src -type f -name '*.java' | sort > "$stage/sources"
find "$stage/generated" -type f -name '*.java' | sort | sed 's/.*/"&"/' >> "$stage/sources"
javac --release 17 -encoding UTF-8 -cp "$platform" -d "$stage/classes" "@$stage/sources"
jar --create --no-manifest --date=2000-01-01T00:00:00Z --file "$stage/classes.jar" -C "$stage/classes" .
"$tools/d8" --release --min-api 33 --lib "$platform" --output "$stage/dex" "$stage/classes.jar"
touch -t 200001010000 "$stage/dex"/classes*.dex
zip -qXj "$stage/base.apk" "$stage/dex"/classes*.dex
"$tools/zipalign" -f -P 16 4 "$stage/base.apk" "$stage/rinmado-unsigned.apk"
"$tools/zipalign" -c -P 16 4 "$stage/rinmado-unsigned.apk"
if [[ -n ${signing:-} ]]; then
    "$tools/apksigner" sign --ks "$signing/key.p12" --ks-key-alias rinmado \
        --ks-pass "file:$signing/password" --v4-signing-enabled false \
        --out "$stage/rinmado.apk" "$stage/rinmado-unsigned.apk"
    "$tools/apksigner" verify --verbose "$stage/rinmado.apk"
    mv "$stage/rinmado.apk" build/
fi
mv "$stage/rinmado-unsigned.apk" build/
