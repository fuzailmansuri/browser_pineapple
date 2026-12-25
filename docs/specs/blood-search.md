# Spec: history search in Blood

Status: accepted for building on this branch after a grilling. It is an experiment: "keep Rust" is a successful result.

## Problem
Suggestions must keep up with every key typed, and the owner wants our native code written in Blood wherever that works. Today it is Rust (`native/src/lib.rs`).

## Solution
The same history index and ranking, written in Blood, behind the same `History` interface in Kotlin. Someone typing sees no difference except, ideally, speed.

## What can move
- In scope: everything in `native/`: create, free, put, remove, tidy and rank.
- Not possible: the screens (Compose), Android calls and the web engine (GeckoView, prebuilt C++ and Rust).

## Decisions
1. Callers of `History` don't change. `History.kt` changes only for decision 6.
2. Results equal the Rust version's exactly, in order, **on the same platform**. Both call the platform's libm `log`: Rust itself differs by one unit in the last place between glibc and Android, so equality across platforms was never true. `std.f64.ln` is not used.
3. Lowercasing and trimming match the pinned rustc exactly. Tables for lowercase, final sigma and white space are generated from that rustc, and every code point is compared. `std.text.lower` (one character to one, Unicode 18) and `std.text.trim` (ASCII only) are not used.
4. Negative counts can arrive through an import that overflows. They behave as in Rust on that platform. The overflow is its own bug, not fixed here.
5. A small C shim may make the JNI calls. All index logic is in Blood.
6. A trap in Blood returns zero and skips cleanup, so after one the index is marked broken, never used again, and Kotlin falls back to `Suggest.rank`. Tested by forcing a trap in create, put and rank.
7. At the edge: null string, U+0000, emoji, a lone surrogate beside an emoji, use after close and closing twice each have a fixed case with Rust's present answer.
8. Emulator builds (x86_64) keep Rust. Each APK holds exactly one `libpineapple.so`, and the build fails if it is missing, because `History.kt` hides a library that won't load.
9. Blood is pinned to 0.0.23 by SHA-256 and builds offline. 0.0.22 is ruled out: it could give silent wrong results in nested loops. Rust is pinned with `rust-toolchain.toml`. NDK version and flags are recorded.
10. The app switches only if the results are equal and, **on a real arm64 phone**, no query's median is more than 5% slower than Rust. Emulated ARM can rule Blood out but never in. Without a phone, the answer is "not switched".
11. Nothing new may enter the APK unnoticed: size, needed libraries, exported symbols and 16 KB alignment are checked by a script.

**Stop rule:** abandon the port if the shim can't be linked for Android or lowercasing can't be made exact.

## Seams for tests
1. `History` in Kotlin: catches wrong order and JNI mistakes. Misses ARM-only faults.
2. The native index, driven by one random list of operations through both versions: catches any difference in results. Misses JNI mistakes.

## Evidence required
- At least 200,000 random operations with no difference, on the PC and as Android ARM code, seeds printed. The trial's earlier cases tested only the matching loop and don't count. Cases cover put, replace, remove, tidying past 1,000 pages, ties, limits (0, negative, above the number of matches), extreme times and counts.
- Fixed cases written by hand from this spec.
- Address sanitizer on the PC build where the toolchain allows it. It says nothing about ARM.
- Calls from many short-lived threads, watching memory.
- Timings of whole `rank` calls and of building the index: alternating order, median and 95th percentile. Queries: y, pin, news, youtube, zzz, kotlin/99.

## Out of scope
New search features, changes to ranking, and any other rewrite.
