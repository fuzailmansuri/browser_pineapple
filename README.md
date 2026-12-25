<p align="center"><img src="docs/logo.png" width="140" alt="Pineapple logo"></p>
<h1 align="center">Pineapple</h1>
<p align="center">A fast, one-handed Android browser with ad blocking and an HDR video player built in.</p>
<p align="center"><img src="docs/start-tabs.png" width="200" alt="Start page"> <img src="docs/menu.png" width="200" alt="Page menu"> <img src="docs/downloads.png" width="200" alt="Downloads"></p>
<p align="center"><img src="docs/player.png" width="616" alt="Video player"></p>

## What it does

- **Engine.** Mozilla GeckoView, the engine of Firefox for Android.
- **Ad blocking.** uBlock Origin, bundled and active before the first page loads.
- **Spaces.** Each has its own color, favorites and tabs, and can keep separate sign-ins.
- **One dock.** Tap to type, drag sideways to change tabs, drag up to see everything.
- **Closing tabs.** Swipe a tab up on the home screen or sideways in the tab list, with undo. Tidy up closes duplicates and tabs you have finished with.
- **Opening.** The pineapple opens into the home screen in one movement, in the color of your space.
- **Smooth page changes.** The page you leave stays on screen until the next one has something to show.
- **Private tabs.** Each one has its own cookies, so signing in on one tells the others nothing. They lock when you leave, stay out of screenshots, open secure pages only, and can burn by themselves after a time away. Burning also clears anything you copied from them. Any open page can be made private and taken out of your history.
- **Reading.** Translation on the phone, and a reader view that can read the page aloud.
- **Firefox add-ons.** Nine open source picks (Dark Reader, SponsorBlock, Bitwarden and more), anything on Mozilla's site, and signed `.xpi` files from GitHub. They stay out of private tabs.
- **Read later.** Saves a page's words for reading offline.
- **Site settings.** What each site may do, and a button to delete what it stored.
- **Updates.** Checks GitHub once a day for a new version. Engine security fixes arrive that way.
- **Everyday tools.** Pull down to reload, reopen closed tabs, text size, save as PDF, add to home screen, secure pages only.
- **Search bar.** Every key searches your whole history, imported pages included. The search is written in Rust.
- **HDR player.** The HDR or Play button plays a page's video in Pineapple's own player: YouTube's HDR tracks, or the HLS, DASH or plain file the page itself loads. Only real HDR is labeled HDR. Ordinary video plays as it was made, with an optional effect that brightens highlights.
- **Player controls.** Drag for brightness, volume and position, hold for 2x, pinch to fill, screen lock, floating window, speed, quality, captions, sleep timer, repeat, sponsor skipping, and one-tap downloads of the quality you are watching, without re-encoding.
- **Downloads.** Everything saved, with progress, in one list. Downloads keep going when the app is in the background.
- **HDR photos.** Pictures open in the display's HDR mode. Normal photos open as they are, with the same optional effect.
- **Moving in.** Imports Chrome history and bookmarks from a Google Takeout zip, a bookmarks page or a computer's `History` file.
- **Moving out.** One password-locked file (AES-256-GCM) holds tabs, history, settings and sign-ins, and restores them on another phone.

## Build

    export ANDROID_HOME=/path/to/sdk      # platform 37.2, NDK 29.0.14206865
    rustup target add aarch64-linux-android x86_64-linux-android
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

- Normal tabs do not show HDR; the player does. Copy-protected video (Netflix and similar) plays in its own page through the phone's Widevine, if the service allows the browser, and cannot open in the player. YouTube is asked for its streams signed out, in the way its headset app asks. That is outside YouTube's terms, private and age-restricted videos will not open, and it can stop working whenever YouTube changes.
- Android doesn't let a browser read another browser's data, so Chrome's history comes through a file. Its passwords and sign-ins can't be imported.
- Ads that a site stitches into the video stream itself play like the rest of the video.
- Live and copy-protected video can't be downloaded. Only save what you have the right to.
- No sync with Chrome or Firefox accounts.

## Privacy

Pineapple has no server, account or analytics of its own. Besides the sites you open, it contacts: your search engine (a connection is opened when the search bar opens), uBlock Origin's filter list hosts, YouTube when you open its video in the player, and [SponsorBlock](https://sponsor.ajay.app) for those videos, which gets four characters of a hash and not the video. Sponsor skipping can be turned off in the player.

Two more can be turned off in Settings: search suggestions, which send what you type to your search engine (never from a private tab), and a daily look at this project's GitHub releases for a newer version. If you add Firefox add-ons, they are downloaded from and updated through Mozilla.

## Third-party code

| Part | Licence |
| --- | --- |
| Mozilla GeckoView | MPL 2.0 |
| uBlock Origin | GPL 3.0 |
| AndroidX | Apache 2.0 |
| jni and memchr (Rust) | MIT or Apache 2.0 |

Because it bundles uBlock Origin, distribute Pineapple under GPL 3.0 terms with its source.
