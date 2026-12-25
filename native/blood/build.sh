#!/bin/bash
# Builds libpineapple.so in Blood: build.sh android-arm64|linux-x64 OUT.so [blood build flags]
# BLOOD_ARCHIVE is the 0.0.23 release for Linux x86-64; nothing is downloaded.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
target=$1 out=$(realpath -m "$2"); shift 2
sha=22bc7b4896607dfc0d69dab91db54416b94367b81646e77d12054f682866ec9a
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/29.0.14206865}
work=${BLOOD_WORK:-$here/build}

if [ ! -x "$work/$sha/blood" ]; then
    echo "$sha  ${BLOOD_ARCHIVE:?set it to blood-0.0.23-linux-x86_64.tar.gz}" | sha256sum -c --quiet
    rm -rf "$work/$sha.part"; mkdir -p "$work/$sha.part"
    tar -xzf "$BLOOD_ARCHIVE" -C "$work/$sha.part"
    mv "$work/$sha.part" "$work/$sha"
fi

# A copy, so that the compiler's store stays out of the source tree and tests can add or replace a file.
stage=$(mktemp -d "$work/stage.XXXXXX"); trap 'rm -rf "$stage"' EXIT
cp -r "$here/package.blood" "$here/src" "$stage"
[ -z "${BLOOD_TEST:-}" ] || cp "$BLOOD_TEST" "$stage/src/"
# One self-contained header, the same for both targets.
cp "$ndk"/toolchains/llvm/prebuilt/*/sysroot/usr/include/jni.h "$stage/src/"
mkdir -p "$(dirname "$out")"
cd "$stage"
HOME=$work ANDROID_NDK_HOME=$ndk BLOOD_OFFLINE=1 "$work/$sha/blood" build pineapple --emit cdylib --target "$target" "$@" -o "$out"
