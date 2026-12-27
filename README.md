<p align="center"><img src="docs/poster.png" width="900" alt="Pineapple, an open source Android browser with uBlock Origin built in: private tabs, tab list, start page and the Pilot assistant"></p>
<h1 align="center">Pineapple</h1>
<p align="center">A free, open source <b>Android browser with uBlock Origin built in</b>, private tabs that don't know each other, a video player for the whole web, and an AI assistant you choose.</p>
<p align="center"><a href="https://github.com/fuzailmansuri/browser_pineapple/releases"><b>Download</b></a> · <a href="docs/compare.md">Compared with Chrome, Brave and Firefox</a> · <a href="docs/using.md">Every feature</a> · <a href="docs/privacy.md">Privacy</a></p>
<p align="center"><img src="docs/film.gif" width="520" alt="Pineapple in motion"></p>

Pineapple runs on GeckoView, the engine of Firefox for Android, so it can carry the full uBlock Origin and Firefox add-ons. Everything you touch sits at the bottom of the screen: tap to type, drag sideways to change tabs, drag up to see them all.

## Why use it

- **Ads are gone from the first page.** uBlock Origin is built in and running before anything loads.
- **One player for the whole web.** Quality, captions, speed, repeat, floating window and downloads, on any site whose video it can read. It asks for the HDR version when the site has one, and never calls ordinary video HDR.
- **Private tabs are private from each other.** Each has its own cookies, locks when you leave, and can burn with everything it stored.
- **Spaces.** Sets of tabs with their own color, favorites and, if you like, their own sign-ins.
- **Search finds what you read.** Every key searches your whole history, and pages can be found by what they said, all on the phone.
- **Pilot does it for you.** Say what you want, and it works the pages in front of you with ChatGPT, Claude, Gemini, any OpenAI-compatible provider or your own model. It asks before anything that counts.
- **Glass, if you like it.** Real refraction of the live page, or calm Material. One switch.
- **Tor in private tabs**, built in and free.
- **We collect nothing about you.** No account, server or analytics of ours. Some features ask others, such as search suggestions and a daily check for updates, and can be turned off. [Privacy](docs/privacy.md) lists every address it contacts.

[Using Pineapple](docs/using.md) covers the rest: shortcuts, link previews, reader, translation, downloads, add-ons, moving in from Chrome.

## Why not Chrome, Brave or Firefox?

| | Pineapple | Chrome | Brave | Firefox |
| --- | --- | --- | --- | --- |
| Full ad blocker | uBlock Origin, from the first page | No | Built in | uBlock Origin, once you add it |
| Add-ons | Yes | No | Behind a flag | Yes |
| Private tabs kept apart from each other | Yes | No | Not checked | No |
| Tor in private tabs | Yes | No | Not on phones | No |
| Assistant that works the page | Any provider, or your own model | Gemini, on a paid plan | Not checked | Not checked |
| Sync and passkeys | **Not yet** | Yes | Sync | Sync |

They are good browsers, and there are reasons to stay with them. [The full comparison](docs/compare.md) has the sources, what each feature contains, and when to use something else.

<p align="center"><img src="docs/start-tabs.png" width="180" alt="Start page with open tabs"> <img src="docs/tabs.png" width="180" alt="Tab list with spaces"> <img src="docs/private.png" width="180" alt="Private tabs with Tor and Burn"> <img src="docs/downloads.png" width="180" alt="Downloads"></p>
<p align="center"><img src="docs/player.png" width="600" alt="Video player with quality, captions, speed and download"></p>

## Install

Download the newest APK from [Releases](https://github.com/fuzailmansuri/browser_pineapple/releases) and open it on a phone with Android 10 or later and a 64-bit ARM chip. Pineapple looks for new versions there once a day and tells you.

No release there yet? Build it as below.

## Build

You need the Android SDK (platform 37.2, NDK 29.0.14206865), a JDK and Rust.

    export ANDROID_HOME=/path/to/sdk
    rustup target add aarch64-linux-android x86_64-linux-android
    ./gradlew :app:assembleRelease                # phones
    ./gradlew -Pabi=x86_64 :app:assembleRelease   # emulators
    ./gradlew :core:test :app:testDebugUnitTest   # tests; screens land in app/build/screens

Releases are made on GitHub: [Releasing](docs/releasing.md). By hand, a release needs `PINEAPPLE_KEYSTORE` and `PINEAPPLE_KEYSTORE_PASSWORD`, and stops without them. `-Punsigned` builds one only to check that it builds.

## State of the project

Young, and made to be used every day. Tests run on a computer and an Android emulator; the [feature register](docs/features.md) says for every feature what was checked, how, and what was not.

It can't do these things:

- Show HDR inside a page. The engine has no HDR output on Android, so the player does it.
- Open copy-protected video (Netflix and similar) in the player. It plays in its own page if the service allows this browser.
- Download live or copy-protected video.
- Remove ads that a site stitches into the video itself.
- Read Chrome's passwords, use passkeys, or sync with Chrome or Firefox accounts.

YouTube video is fetched signed out, the way its headset app asks. That is outside YouTube's terms, private and age-restricted videos won't open, and it can stop working whenever YouTube changes. Only save what you have the right to.

## Questions

**Can I use uBlock Origin on Android?** Yes. In Pineapple it is built in and on. Chrome for Android has no add-ons.

**Is it a Chrome or a Firefox?** Neither. It is its own app on Mozilla's GeckoView engine, and is not made or endorsed by Mozilla.

**Do I need an AI account?** No. Pilot stays quiet until you connect a provider, and the browser is complete without it.

**Why is the app about 120 MB?** It carries its own engine, so it doesn't depend on the one on your phone.

**Why isn't it on Google Play?** It is new. Get it from Releases; it tells you when there is a newer one.

## Find your way around

| | |
| --- | --- |
| [Using Pineapple](docs/using.md) | Every feature, for people who use it |
| [Compared](docs/compare.md) | Chrome, Brave and Firefox next to it, with sources |
| [Privacy](docs/privacy.md) | What it contacts, what it keeps, how to turn each off |
| [How it works](docs/how-it-works.md) | The parts, and what happens when a page opens |
| [Speed](docs/speed.md) | What was measured, what was done, what is not known |
| [Feature register](docs/features.md) | Edge cases, and how each was checked |
| [Decisions](docs/adr) | Why the big choices were made |
| [Glossary](GLOSSARY.md) | The words the code and documents use |
| [AGENTS.md](AGENTS.md) | Rules for changing the code, for people and coding agents |

## Credits and licences

[CREDITS.md](CREDITS.md) names everyone whose code, work or ideas are in here. The main parts:

| Part | Licence |
| --- | --- |
| Mozilla GeckoView | MPL 2.0 |
| uBlock Origin | GPL 3.0 |
| AndroidX | Apache 2.0 |
| Tor, through tor-android | BSD 3-Clause |
| nextlib, with FFmpeg and dav1d | GPL 3.0, LGPL 2.1 or later, BSD |
| jni and memchr (Rust) | jni: MIT or Apache 2.0; memchr: MIT or Unlicense |

Pineapple itself is under the [GPL 3.0](LICENSE): share it, change it, and pass on the source. SponsorBlock's data is for non-commercial use only.
