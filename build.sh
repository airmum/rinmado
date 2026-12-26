#!/usr/bin/env bash
# 旧 build.sh 互換のラッパー。Gradle で未署名 release APK を作り、--sign 時は apksigner で署名する。
#   bash build.sh
#   bash build.sh --sign /path/to/private-signing-directory   (key.p12 と password を含む外部ディレクトリ)
set -euo pipefail
cd -- "$(dirname -- "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
tools="$ANDROID_HOME/build-tools/${ANDROID_BUILD_TOOLS:-$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)}"
name="Rinmado"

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

./gradlew --quiet :app:assembleStandardRelease
unsigned=app/build/outputs/apk/standard/release/app-standard-release-unsigned.apk
test -f "$unsigned"
mkdir -p build
cp "$unsigned" "build/$name-unsigned.apk"
if [[ -n ${signing:-} ]]; then
    "$tools/apksigner" sign --ks "$signing/key.p12" --ks-key-alias rinmado \
        --ks-pass "file:$signing/password" --v4-signing-enabled false \
        --out "build/$name.apk" "build/$name-unsigned.apk"
    "$tools/apksigner" verify --verbose "build/$name.apk"
    printf 'SHA-256 (docs/releases.md に記録する): '
    shasum -a 256 "build/$name.apk" | cut -d' ' -f1
fi
