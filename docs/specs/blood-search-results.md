# Results: history search in Blood

Measured on 2026-12-25 against `blood-search.md`. **Outcome: not switched; Rust stays the default.** The results are equal, but there was no real arm64 phone to time, and on emulated ARM three of the six queries are more than 5% slower, which decision 10 lets rule Blood out.

"Emulated ARM" below always means Android arm64 code under `qemu-aarch64` with Android's own libc and libm, on an x86-64 PC. It is not a phone.

## Versions
| | |
|---|---|
| Blood | 0.0.23, archive SHA-256 `22bc7b4896607dfc0d69dab91db54416b94367b81646e77d12054f682866ec9a`, checked by `build.sh`, run with `BLOOD_OFFLINE=1` |
| Rust | 1.97.0 (2d8144b78), pinned in `native/rust-toolchain.toml` |
| NDK | 29.0.14206865 (clang 21.0.0). C flags for the shim: `-Wall -Wextra -Werror`; linked with `-lm`; Blood's default optimization. In the first version `--opt 3` and `--lto thin` changed neither the size nor, beyond noise, the times |
| Rust for Android | `aarch64-linux-android29-clang` as linker, `lto`, one codegen unit, `panic = "abort"` (the same in the app and in `native/compare`) |
| PC | 4 cores, Intel Xeon 2.10 GHz, shared with other work; clang 18.1.3; qemu 8.2.2; OpenJDK 21 |

## Evidence
All run again after the audit, on the final code.

| Item | PC (x86-64) | Emulated ARM |
|---|---|---|
| Stop rule: C shim links and loads | passed | passed |
| Stop rule: lowercase and trim, 6,672,384 strings covering every code point and 1,000,000 random, seed 88172645463325252 | passed | passed |
| Random operations, no difference | passed: 1,016,550 each (seeds 21 to 24), pages counted | passed: 1,016,550 each (seed 61 with pages counted, seed 62 on the shipped library), and 203,310 (seed 71) on the library taken out of the release APK |
| The calls from Java, with a stand-in for Java (`compare jni`) | passed | passed, also on the library from the APK |
| Fixed cases (`HistoryEdgeTest`, 11), `HistoryTest` and `HistoryLoadTest` | passed on Rust and on Blood | not done: needs Android's Java |
| Trap in create, put and rank | passed, native and through Kotlin (4 `HistoryTrap...Test` classes) | passed, native only |
| Address sanitizer | passed: 316,260 operations (seed 31), the calls from Java and 2,000 threads, no report | not done |
| Short-lived threads | passed: 100,000 threads, 5,504 KB after a fifth, 6,032 KB at the end (Rust: 5,036 and 5,144 KB) | no difference from Rust, see below |
| Size, libraries, exports, 16 KB alignment (`native/check.sh`) | | passed, also inside the APK |
| `:core:test` | passed: 30 tests with each of Rust and Blood | |
| `:app:testDebugUnitTest` | passed: 44 tests, 0 skipped. They run without the native library, so they cover the fallback | |

- **The release build.** One minified arm64 APK was built with `-Pnative=blood` and signed with a throwaway debug key. R8 deleted `History.remove` from it, and kept `create`, `free`, `put` and `rank` under their names, which the library exports. The first version registered all five in `JNI_OnLoad`, which fails as a whole when one is missing, so **Blood would never have loaded in a release**. `HistoryLoadTest` failed on that version and passes now.
- **The APK check** ran on that APK. Given hand-made ones, it refused an APK with no library, one with two, one with an unexpected export, one holding the Rust library in a Blood build, and a folder with no APK. It accepted the Rust library in a Rust build.
- **Emoji** reach the native code in four bytes on Android and in twice three on the PC. The random operations now send both; before the audit they sent only the second.
- **Do the checks notice mistakes?** 29 deliberate mistakes were tried in the Blood source and the shim. 27 were caught, among them all four the audit found slipping through: clean-up disabled, four-byte emoji not handled, `ReleaseStringUTFChars` removed, and a failed copy ignored. Two were **not caught**: a week 1 ms too long (2 ms too long is), and a stray space left in the text by a clean-up, which can't change an answer because a query never starts with a space.
- **Address sanitizer** needed a workaround: this PC lacks clang's runtime, so GCC 13's `libasan` stood in through a wrapper given as `BLOOD_CC`. It does work: a put claiming 9 bytes of an 8-byte address is reported. Leak detection was off. With the sanitizer's default settings its store of freed memory grows with each thread, so the thread run had that store turned off.
- **Threads on emulated ARM**: memory grows by about 29 KB a thread for Rust and for Blood alike (5,000 threads each: Rust 46,124 to 164,160 KB, Blood 193,792 to 311,560 KB from the second tenth to the last). The emulator keeps it, so this run can't show a small leak on ARM.
- **A broken index is never freed.** With 100,000 pages that is about 19 MB (the audit's figure). `Store.kt` drops its index after each import, forgotten page and cleared history, and would have opened and perhaps broken another each time. So the shim makes no new index after the first failure, and until the app restarts Kotlin uses `Suggest.rank`. One index is lost at most.

## Size
| arm64 library | Bytes | gzip -9 |
|---|---|---|
| Rust | 327,656 | 174,141 |
| Blood | 190,880 | 103,625 |

Both need only `libc.so`, `libdl.so` and `libm.so`. Both export the five `Java_app_pineapple_core_History_*`; Blood adds six `pineapple_*` and five `blood_*` names.

**To get the same bytes:** `native/blood/build.sh android-arm64 ANY_FOLDER/libpineapple.so` gives SHA-256 `2c64e0403887ce06be0889b1afd57797541f4c7d0a9926e6e9924ce55dab8f5a`. The file must be called `libpineapple.so`, because its name is stored inside. The output folder and `BLOOD_WORK` made no difference when changed (an earlier version of this page wrongly blamed `BLOOD_WORK`). Always the same here: the NDK in `/opt/android-sdk/ndk/29.0.14206865`, and `BLOOD_CPU` not set. Gradle's copy at `app/build/generated/jniLibs/buildBlood/arm64-v8a/libpineapple.so` is the same file; the one in the APK is 8 bytes shorter, as the Android build strips it.

## Times
100,000 pages, limit 20, whole `rank` calls, milliseconds. The last two columns compare medians, for seeds 7 and 8; slower by more than 5% is in bold. Rust and Blood take turns, and so does which of them goes first, for searches and for building. Both are built for the same processor in each table.

**Emulated ARM**, both for plain ARMv8.0-A, run with `-cpu cortex-a76`, 101 searches a query, 9 builds:

| Query | Rust median | Rust p95 | Blood median | Blood p95 | Blood against Rust | Seed 8 |
|---|---|---|---|---|---|---|
| y | 37.246 | 37.808 | 28.233 | 28.798 | -24.2% | -23.5% |
| pin | 27.803 | 28.195 | 31.434 | 31.876 | **+13.1%** | **+13.3%** |
| news | 28.137 | 28.759 | 37.111 | 37.951 | **+31.9%** | **+32.7%** |
| youtube | 16.436 | 17.512 | 17.369 | 18.445 | **+5.7%** | **+7.3%** |
| zzz | 7.667 | 7.754 | 5.774 | 5.915 | -24.7% | -25.2% |
| kotlin/99 | 8.310 | 8.525 | 6.664 | 6.977 | -19.8% | -18.6% |
| build the index | 307.592 | 308.452 | 426.074 | 431.632 | **+38.5%** | **+38.3%** |

**PC, both for baseline x86-64** (`BLOOD_CPU=generic`, `-C target-cpu=x86-64`), 201 searches a query, 11 builds:

| Query | Rust median | Rust p95 | Blood median | Blood p95 | Blood against Rust | Seed 8 |
|---|---|---|---|---|---|---|
| y | 6.012 | 6.208 | 3.463 | 3.592 | -42.4% | -43.5% |
| pin | 2.694 | 2.756 | 2.355 | 2.418 | -12.6% | -12.4% |
| news | 3.657 | 3.902 | 3.456 | 3.695 | -5.5% | -5.0% |
| youtube | 2.411 | 2.558 | 1.862 | 1.962 | -22.8% | -23.6% |
| zzz | 0.330 | 0.383 | 0.373 | 0.428 | **+13.1%** | **+16.3%** |
| kotlin/99 | 0.601 | 0.661 | 0.647 | 0.702 | **+7.6%** | **+8.0%** |
| build the index | 47.648 | 49.328 | 58.643 | 62.371 | **+23.1%** | **+23.2%** |

**PC, both with AVX2** (`BLOOD_CPU=x86-64-v3`, which is Blood's default, and `-C target-cpu=x86-64-v3`):

| Query | Rust median | Rust p95 | Blood median | Blood p95 | Blood against Rust | Seed 8 |
|---|---|---|---|---|---|---|
| y | 5.819 | 5.978 | 3.384 | 3.500 | -41.8% | -43.2% |
| pin | 3.347 | 3.462 | 2.788 | 2.883 | -16.7% | -18.1% |
| news | 3.603 | 3.775 | 3.230 | 3.357 | -10.4% | -11.0% |
| youtube | 2.430 | 2.526 | 1.813 | 1.880 | -25.4% | -26.7% |
| zzz | 0.386 | 0.468 | 0.364 | 0.439 | -5.8% | -8.1% |
| kotlin/99 | 0.663 | 0.717 | 0.655 | 0.707 | -1.3% | -4.6% |
| build the index | 47.277 | 51.078 | 55.714 | 57.034 | **+17.8%** | **+17.1%** |

- **Corrected after the audit.** The first PC table set Blood with AVX2 against Rust for baseline x86-64, gave Rust an extra copy of each string that the app doesn't make, and always built Rust's index first. It showed Blood ahead on all six queries. That holds only when both have AVX2; at baseline Rust is ahead on `zzz` and `kotlin/99`. Rust is ahead on building everywhere.
- Rust's `memchr` picks AVX2 while running if the processor has it, even in the baseline build.
- Emulation costs instructions differently from a chip, so only a phone can say how `pin`, `news` and `youtube` really compare.
- **The emulated processor was chosen after seeing results.** With qemu's default (`max`), the first version took 2,895 ms to build against Rust's 396 ms. Settings without pointer authentication, or with a cheap version of it, brought that to about 500 ms, so most of the gap was the emulator working out signatures. The queries differed little.
- Choosing the needle's two rarest bytes once per search instead of once per match was tried. It brought `news` to +8.0% but made `zzz` 171% and `kotlin/99` 129% slower, so it was dropped.
- Neither version's calls into Java are timed.

## A fault in the Rust version
When Java has no memory for the query's text, `GetStringUTFChars` returns null and leaves an exception waiting. Rust's `rank` takes that for an empty query (`unwrap_or_default`) and calls `NewLongArray` with the exception still waiting, which JNI forbids and which Android may answer by stopping the app. Found by reading `native/src/lib.rs` and `jni` 0.21.1, not by a test, and not changed. Blood's shim had the same fault; it now returns at once, and `compare jni` checks that.

## Not checked
- **A real arm64 phone**: no speed, and no run inside Android's Java. The release APK was built and read, never installed.
- No release APK with Rust was built since the APK check was added. The check accepted the Rust library in a hand-made APK.
- App bundles: the check covers APKs only.
- That APK lacks uBlock Origin: its download was replaced by an empty folder to stay off the network. **Don't hand it out.**

## Departures from the brief
- Adding `rust-toolchain.toml` made rustup download Rust 1.97.0 from Rust's servers by itself, though only github.com was allowed. It is the same compiler as the one already installed, and it stays in `~/.rustup/toolchains`. Anyone building with a different Rust will see the same download once.
- Before the audit Gradle ran four times, not once.

## Commands
`BLOOD_ARCHIVE` is the path of `blood-0.0.23-linux-x86_64.tar.gz`, and `ANDROID_HOME` is `/opt/android-sdk`.

```sh
# Libraries. BLOOD_TEST=inside and BLOOD_TEST=trap give the ones for INSIDE_LIBRARY and TRAP_LIBRARY.
native/blood/build.sh linux-x64 x64/libpineapple.so
native/blood/build.sh android-arm64 arm/libpineapple.so     # also runs native/check.sh
native/check.sh rust RUST_ARM64_LIBRARY

# In native/compare; for ARM add --target aarch64-linux-android
# and run it with: qemu-aarch64 -L ANDROID_ROOT -cpu cortex-a76
cargo build --release --locked --offline
compare tables | diff - ../blood/src/tables.blood
compare lower INSIDE_LIBRARY 88172645463325252
compare operations INSIDE_LIBRARY 61 1000000     # any library will do, but only this one has its pages counted
compare jni LIBRARY
compare trap TRAP_LIBRARY
compare threads LIBRARY 100000
compare timing LIBRARY 7 100000 9 101             # on the PC 11 201, with BLOOD_CPU and RUSTFLAGS as above

# Address sanitizer
BLOOD_CC=clang-with-libasan native/blood/build.sh linux-x64 asan.so --asan
LD_PRELOAD=libasan.so.8 ASAN_OPTIONS=detect_leaks=0 compare operations asan.so 31 300000
LD_PRELOAD=libasan.so.8 ASAN_OPTIONS=detect_leaks=0:quarantine_size_mb=0:thread_local_quarantine_size_kb=0 compare threads asan.so 2000

# Kotlin
./gradlew --offline :core:test
./gradlew --offline -Pnative=blood :core:test
./gradlew --offline :app:testDebugUnitTest
./gradlew --offline -Pnative=blood :app:assembleRelease
```
