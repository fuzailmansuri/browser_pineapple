#!/bin/bash
# Fails if a libpineapple.so for arm64 phones holds anything unexpected: check.sh rust|blood LIBRARY
set -euo pipefail
readelf=$(ls "${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/29.0.14206865}"/toolchains/llvm/prebuilt/*/bin/llvm-readelf)
java=$(printf 'Java_app_pineapple_core_History_%s\n' create free put rank remove)
case $1 in
    rust) most=340000 needs="libc.so libdl.so libm.so"
        exports=$java ;;
    blood) most=200000 needs="libc.so libdl.so libm.so"
        exports="$java
blood_cdylib_last_trap
blood_last_trap_code
blood_last_trap_msg
blood_thread_enter
blood_thread_leave
$(printf 'pineapple_%s\n' create free hits put rank remove)" ;;
esac
same() { [ "$2" = "$3" ] || { printf '%s: expected\n%s\nbut found\n%s\n' "$1" "$2" "$3" >&2; exit 1; }; }

size=$(stat -c %s "$2")
[ "$size" -le "$most" ] || { echo "$2 has $size bytes, more than $most" >&2; exit 1; }
same machine AArch64 "$($readelf -hW "$2" | awk '/Machine:/ { print $2 }')"
same "needed libraries" "$needs" "$($readelf -dW "$2" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p' | sort | paste -sd' ')"
same exports "$exports" "$($readelf --dyn-syms -W "$2" | awk '$7 != "UND" && $5 ~ /GLOBAL|WEAK/ { sub(/@.*/, "", $8); print $8 }' | LC_ALL=C sort)"
same "page alignment" 0x4000 "$($readelf -lW "$2" | awk '$1 == "LOAD" { print $NF }' | sort -u)"
echo "$2: $size bytes, as expected"
