# Results: history search in Blood

Measured on 2026-12-25 against `blood-search.md`. **Outcome: not switched; Rust stays the default.** The results are equal, but there was no real arm64 phone to time, and on emulated ARM three of the six queries are more than 5% slower, which decision 10 lets rule Blood out.

"Emulated ARM" below always means Android arm64 code under `qemu-aarch64` with Android's own libc and libm, on an x86-64 PC. It is not a phone.

## Versions
| | |
|---|---|
| Blood | 0.0.23, archive SHA-256 `22bc7b4896607dfc0d69dab91db54416b94367b81646e77d12054f682866ec9a`, checked by `build.sh`, run with `BLOOD_OFFLINE=1` |
| Rust | 1.97.0 (2d8144b78), pinned in `native/rust-toolchain.toml` |
| NDK | 29.0.14206865 (clang 21.0.0). C flags for the shim: `-Wall -Wextra -Werror`; linked with `-lm`; Blood's default optimization. `--opt 3` and `--lto thin` changed neither the size nor, beyond noise, the times |
| Rust for Android | `aarch64-linux-android29-clang` as linker, `lto`, one codegen unit, `panic = "abort"` (the same in the app and in `native/compare`) |
| PC | 4 cores, Intel Xeon 2.10 GHz, shared with other work; clang 18.1.3; qemu 8.2.2; OpenJDK 21 |

## Evidence
| Item | PC (x86-64) | Emulated ARM |
|---|---|---|
| Stop rule: C shim links and loads | passed | passed: `JNI_OnLoad` registers 5 calls, all 5 called through a stand-in JNI table |
| Stop rule: lowercase and trim, 6,672,384 strings covering every code point and 1,000,000 random, seed 88172645463325252 | passed | passed |
| Random operations, no difference | passed: 203,310 (seed 88172645463325252), 1,016,550 each (seeds 21 to 24) | passed: 1,016,550 each (seeds 61, 62, 63) |
| Fixed cases (`HistoryEdgeTest`, 10) and `HistoryTest` | passed on Rust and on Blood | not done: needs Android's Java |
| Trap in create, put and rank | passed, native and through Kotlin (`HistoryTrapTest`) | passed, native only |
| Address sanitizer | passed: 316,260 operations (seed 31) and 2,000 threads, no report | not done |
| Short-lived threads | passed: 100,000 threads, 5,376 KB after a fifth, 5,608 KB at the end | no difference from Rust, see below |
| Size, libraries, exports, 16 KB alignment (`native/check.sh`) | | passed |

- **Do the checks notice mistakes?** Of 12 deliberate mistakes in the Blood source, the random operations caught 11. The twelfth, a line break moving between address and title, is caught by `HistoryEdgeTest`. A deliberately wrong lowercase table was caught too.
- **Address sanitizer** needed a workaround: this PC lacks clang's runtime, so GCC 13's `libasan` stood in through a wrapper given as `BLOOD_CC`. It does work: a put claiming 9 bytes of an 8-byte address is reported. Leak detection was off. With the sanitizer's default settings its store of freed memory grows with each thread, so the thread run had that store turned off.
- **Threads on emulated ARM**: memory grows by about 29 KB a thread for Rust and for Blood alike (5,000 threads each: Rust 46,196 to 164,296 KB, Blood 194,016 to 312,088 KB from the second tenth to the last). The emulator keeps it, so this run can't show a small leak on ARM.
- **A broken index keeps its slot** by design, and there are 65,535 slots. The app opens one index per run.

## Size
| arm64 library | Bytes | gzip -9 |
|---|---|---|
| Rust | 327,656 | 174,141 |
| Blood | 186,224 | 101,930 |

Both need only `libc.so`, `libdl.so` and `libm.so`. Blood exports `JNI_OnLoad`, six `pineapple_*` and five `blood_*` names. Two builds of the same source are the same byte for byte (SHA-256 `adb1a525b4a1a793321b53a6ed26a6d790a599a7390c0518f9cef2ffad5f3cd6`) when `BLOOD_WORK` is the same; another `BLOOD_WORK` gives other bytes.

## Times
100,000 pages, limit 20, whole `rank` calls, Rust and Blood in turn. Milliseconds; the last column compares medians.

**Emulated ARM** (`-cpu cortex-a76`), 101 searches a query, 9 builds. Seed 7, and the difference again with seed 8:

| Query | Rust median | Rust p95 | Blood median | Blood p95 | Blood against Rust | Seed 8 |
|---|---|---|---|---|---|---|
| y | 36.706 | 38.619 | 26.298 | 28.105 | -28.4% | -25.6% |
| pin | 27.213 | 28.457 | 30.450 | 32.317 | **+11.9%** | **+13.2%** |
| news | 28.141 | 29.319 | 36.735 | 38.070 | **+30.5%** | **+28.6%** |
| youtube | 18.005 | 18.318 | 19.324 | 19.638 | **+7.3%** | **+6.7%** |
| zzz | 7.730 | 8.150 | 6.095 | 6.255 | -21.2% | -20.8% |
| kotlin/99 | 6.741 | 8.492 | 5.535 | 7.139 | -17.9% | -13.8% |
| build the index | 396.089 | 412.787 | 536.746 | 587.375 | +35.5% | +38.9% |

**PC**, seed 7, 201 searches a query, 11 builds:

| Query | Rust median | Rust p95 | Blood median | Blood p95 | Blood against Rust |
|---|---|---|---|---|---|
| y | 6.140 | 7.720 | 3.363 | 4.642 | -45.2% |
| pin | 3.343 | 3.417 | 2.772 | 2.822 | -17.1% |
| news | 3.563 | 3.645 | 3.179 | 3.246 | -10.8% |
| youtube | 2.471 | 2.536 | 1.804 | 1.871 | -27.0% |
| zzz | 0.393 | 0.416 | 0.357 | 0.394 | -9.3% |
| kotlin/99 | 0.667 | 0.714 | 0.644 | 0.691 | -3.4% |
| build the index | 56.654 | 83.063 | 58.219 | 81.129 | +2.8% |

- The two disagree on `pin`, `news` and `youtube`. Emulation costs instructions differently from a chip, so only a phone can say which is right.
- **The emulated processor was chosen after seeing results.** With qemu's default (`max`), building took 2,895 ms against Rust's 396 ms. Settings without pointer authentication, or with a cheap version of it, brought that to about 500 ms, so most of the gap was the emulator working out signatures. The queries differed little: `pin` +4.9%, `news` +21.7% with the default.
- `pin` and `youtube` move between runs: shorter runs of 10 to 20 searches gave +4.5% to +6.5% and -6.1% to +1.5%. `news` was slower in every run.
- Choosing the needle's two rarest bytes once per search instead of once per match was tried. It brought `news` to +8.0% but made `zzz` 171% and `kotlin/99` 129% slower, so it was dropped.

## Not checked
- **A real arm64 phone**: no speed, and no run inside Android's Java.
- **No APK was built**, with Rust or with Blood. `./gradlew -Pnative=blood :app:assembleRelease --dry-run` picks `buildBlood`, and with `-Pabi=x86_64` picks `buildRust`. The new check for exactly one `libpineapple.so` has never run, on a good APK or a bad one. It covers APKs, not app bundles.
- The app module was not compiled. `Store.kt` already handles a null from `rank`, by reading.
- `hostRust` in `core/build.gradle.kts` doesn't list `rust-toolchain.toml` as an input, so changing the pin alone won't rebuild the library used by the tests.

## Departures from the brief
- Adding `rust-toolchain.toml` made rustup download Rust 1.97.0 from Rust's servers by itself, though only github.com was allowed. It is the same compiler as the one already installed, and it stays in `~/.rustup/toolchains`. Anyone building with a different Rust will see the same download once.
- Gradle ran four times, not once: `:core:test` with Rust, `:core:test` with Blood, and the two dry runs above.

## Commands
`BLOOD_ARCHIVE` is the path of `blood-0.0.23-linux-x86_64.tar.gz`, and `ANDROID_HOME` is `/opt/android-sdk`.

```sh
# Libraries. BLOOD_TEST=lower and BLOOD_TEST=trap give the ones for the lowercase and trap checks.
native/blood/build.sh linux-x64 x64/libpineapple.so
native/blood/build.sh android-arm64 arm/libpineapple.so     # also runs native/check.sh
native/check.sh rust RUST_ARM64_LIBRARY

# In native/compare; for ARM add --target aarch64-linux-android
# and run it with: qemu-aarch64 -L ANDROID_ROOT -cpu cortex-a76
cargo build --release --locked --offline
compare tables | diff - ../blood/src/tables.blood
compare lower LOWER_LIBRARY 88172645463325252
compare operations LIBRARY 61 1000000
compare trap TRAP_LIBRARY
compare threads LIBRARY 100000
compare timing LIBRARY 7 100000 9 101

# Address sanitizer
BLOOD_CC=clang-with-libasan native/blood/build.sh linux-x64 asan.so --asan
LD_PRELOAD=libasan.so.8 ASAN_OPTIONS=detect_leaks=0 compare operations asan.so 31 300000
LD_PRELOAD=libasan.so.8 ASAN_OPTIONS=detect_leaks=0:quarantine_size_mb=0:thread_local_quarantine_size_kb=0 compare threads asan.so 2000

# Kotlin
./gradlew --offline :core:test
./gradlew --offline -Pnative=blood :core:test
```
