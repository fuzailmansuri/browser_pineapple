# Pineapple

A fast, one-handed Android browser with ad blocking built in.

- **Engine.** Mozilla GeckoView, the engine of Firefox for Android.
- **Ad blocking.** uBlock Origin, bundled and active before the first page loads.
- **Spaces.** Each has its own color, favorites and tabs, and can keep separate sign-ins.
- **One dock.** Tap to type, drag sideways to change tabs, drag up to see everything.
- **HDR viewer.** Photos and plain video files open in the display's HDR mode. HDR Boost adds highlights to normal photos.

## Build

    export ANDROID_HOME=/path/to/sdk      # platform 37.2
    ./gradlew :app:assembleRelease        # phones (arm64)
    ./gradlew -Pabi=x86_64 :app:assembleRelease   # emulators

Set `PINEAPPLE_KEYSTORE` and `PINEAPPLE_KEYSTORE_PASSWORD` to sign with the release key.

## Test

    ./gradlew :core:test :app:testDebugUnitTest

Screens are rendered to `app/build/screens`.

## Keeping it safe

A browser needs its engine's security updates. Raise `gecko` in `app/build.gradle.kts` at least every four weeks
(versions: https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-arm64-v8a/maven-metadata.xml) and rebuild.
uBlock Origin's version and checksum sit in the same file. Its filter lists update themselves.

## Limits

- Normal tabs do not show HDR. The HDR button opens the page in the HDR view, which uses Android's WebView with its own sign-ins and only basic ad blocking. Whether HDR appears there depends on the phone; the bar at the bottom reports it.
- No sync with Chrome or Firefox accounts.

## Third-party code

| Part | Licence |
| --- | --- |
| Mozilla GeckoView | MPL 2.0 |
| uBlock Origin | GPL 3.0 |
| AndroidX | Apache 2.0 |

Because it bundles uBlock Origin, distribute Pineapple under GPL 3.0 terms with its source.
