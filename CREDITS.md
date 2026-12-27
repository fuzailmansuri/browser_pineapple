# Credits

Pineapple stands on other people's work. This page says whose, and what was taken. The licence texts also ship inside the app, in `assets/licenses/`.

Pineapple's own code is under the [GPL 3.0](LICENSE).

## Inside the app

| Work | By | Used for | Licence |
| --- | --- | --- | --- |
| [GeckoView](https://github.com/mozilla-firefox/firefox) | Mozilla | The engine that shows pages | MPL 2.0 |
| [uBlock Origin](https://github.com/gorhill/uBlock) | Raymond Hill and contributors | Blocking ads and trackers | GPL 3.0 |
| [uAssets](https://github.com/uBlockOrigin/uAssets) and the lists it carries | The uBlock Origin team, EasyList and other list authors | What to block | GPL 3.0; each list names its own |
| [Tor](https://www.torproject.org), through [tor-android](https://github.com/guardianproject/tor-android) | The Tor Project, Guardian Project | Private tabs over Tor | BSD 3-Clause, and those of the parts it includes |
| [Media3](https://github.com/androidx/media), Jetpack Compose, Material 3 and the Material icons | Google and the Android Open Source Project | The player, screens and icons | Apache 2.0 |
| [nextlib](https://github.com/anilbeesetti/nextlib) | Anil Kumar Beesetti | Software video and sound decoders | GPL 3.0 |
| [FFmpeg](https://ffmpeg.org) and [dav1d](https://code.videolan.org/videolan/dav1d), inside nextlib | The FFmpeg and VideoLAN projects | The decoding itself | LGPL 2.1 or later, BSD 2-Clause |
| [jni-rs](https://github.com/jni-rs/jni-rs) | Prevoty, Inc. and contributors | Joining Rust to Android | MIT or Apache 2.0 |
| [whisper.cpp](https://github.com/ggml-org/whisper.cpp) | Georgi Gerganov and the ggml authors | Turning speech into text on the phone | MIT |
| [Whisper](https://github.com/openai/whisper) base, made smaller by the whisper.cpp project | OpenAI | The model for it. Not in the app: downloaded only by those who ask | MIT |
| [memchr](https://github.com/BurntSushi/memchr) | Andrew Gallant | Fast text search in history | MIT or Unlicense |

## Written after someone else's work

| Work | By | What was taken | Licence |
| --- | --- | --- | --- |
| [Freedive](https://github.com/LarryWg/freedive) | Larry Wang | The ChatGPT sign-in in Pilot (`pilot/ChatGpt.kt`) follows its flow | MIT |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) | Their contributors | Studied to learn how YouTube's apps ask for video (`hdr/YouTubeClient.kt`) | Unlicense; GPL 3.0 |

| [Hex](https://github.com/anomalyco/hex), at `0e62371` | Christopher Langton and contributors | MIT | The strip and dot wave shown while listening (`ui/Voice.kt`), the rules that tidy speech (`core/.../ly/anoma/hex`), and the idea of running Whisper on the phone |

## Services

Sponsor skipping uses SponsorBlock data licensed under CC BY-NC-SA 4.0 from <https://sponsor.ajay.app/>, by Ajay Ramachandran and its community. That licence is for non-commercial use.

## Ideas

- [Skydive](https://openai.com/index/meet-skydive/) by OpenAI, and its Android port [Joyride](https://github.com/fundotinc/joyride), are what Pilot answers to. No code was taken.
- Arc, by The Browser Company: spaces, and a browser that stays out of the way.
- The Gemini app for Android, by Google: a plain page with one glow at its foot. The colors are our own. Drawn by our own code; no picture, logo or code was taken.
- [Inter](https://github.com/rsms/inter) by Rasmus Andersson, SIL Open Font License 1.1: the font, cut down to Latin, Greek and Cyrillic letters and the weights used here.
- The product films in `docs/video` are drawn by our own Rust program with [png](https://crates.io/crates/png), [fontdue](https://crates.io/crates/fontdue), [rustybuzz](https://crates.io/crates/rustybuzz), [rayon](https://crates.io/crates/rayon) and [resvg](https://crates.io/crates/resvg), MIT or Apache 2.0, and encoded by FFmpeg. None of it is inside the app.
- [Lucide](https://lucide.dev), ISC License, partly from Feather by Cole Bemis, MIT License: the icons.
- [Simple Icons](https://simpleicons.org), CC0 1.0: the marks of well-known sites. The marks belong to their owners; showing one does not mean they had a part in this app.
- Liquid Glass, by Apple: the Glass look. The lens is our own code.

## Design guidance

The interface was worked on with these guides: [Emil Kowalski's skills](https://github.com/emilkowalski/skills) (MIT), [Impeccable](https://github.com/pbakaus/impeccable) by Paul Bakaus (Apache 2.0), [Taste](https://github.com/Leonxlnx/taste-skill) by Leonxlnx (MIT) and [Skill Issue](https://github.com/SahilBachu/skill-issue) by Sahil Bachu (Apache 2.0). The docs and feature register follow [Matt Pocock's skills](https://github.com/mattpocock/skills) (MIT).

Something missing or wrong? Open an issue and it will be put right.
