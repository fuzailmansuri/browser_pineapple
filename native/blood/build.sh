#!/bin/bash
# Builds libpineapple.so in Blood: build.sh android-arm64|linux-x64 OUT.so [blood build flags]
# BLOOD_ARCHIVE is the 0.0.23 release for Linux x86-64; nothing is downloaded.
# BLOOD_TEST=inside also exports the lowercasing and the number of pages; BLOOD_TEST=trap makes the letter Ω a division by zero.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
case ${BLOOD_TEST:-} in ""|inside|trap) ;; *) echo "BLOOD_TEST is inside or trap, not $BLOOD_TEST" >&2; exit 2 ;; esac
target=$1 out=$(realpath -m "$2"); shift 2
sha=22bc7b4896607dfc0d69dab91db54416b94367b81646e77d12054f682866ec9a
ndk=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/29.0.14206865}
work=$(realpath -m "${BLOOD_WORK:-$here/build}")

if [ ! -x "$work/$sha/blood" ]; then
    echo "$sha  ${BLOOD_ARCHIVE:?set it to blood-0.0.23-linux-x86_64.tar.gz}" | sha256sum -c --quiet
    rm -rf "$work/$sha.part"; mkdir -p "$work/$sha.part"
    tar -xzf "$BLOOD_ARCHIVE" -C "$work/$sha.part"
    mv "$work/$sha.part" "$work/$sha"
fi

# A copy, so that the compiler's store and changes for tests stay out of the source tree.
stage=$(mktemp -d "$work/stage.XXXXXX"); trap 'rm -rf "$stage"' EXIT
cp -r "$here/package.blood" "$here/src" "$stage"
case ${BLOOD_TEST:-} in
    inside) cp "$here/test/inside.blood" "$stage/src/" ;;
    trap) sed -i '/first: 0x3a3,/s/step: 1/step: 0/' "$stage/src/tables.blood"; grep -q 'step: 0' "$stage/src/tables.blood" ;;
esac
# One self-contained header, the same for both targets.
cp "$ndk"/toolchains/llvm/prebuilt/*/sysroot/usr/include/jni.h "$stage/src/"
mkdir -p "$(dirname "$out")"
cd "$stage"
HOME=$work ANDROID_NDK_HOME=$ndk BLOOD_OFFLINE=1 "$work/$sha/blood" build pineapple --emit cdylib --target "$target" "$@" -o "$out"
[ "$target" != android-arm64 ] || [ -n "${BLOOD_TEST:-}" ] || "$here/../check.sh" blood "$out"
