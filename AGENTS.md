# Working on Pineapple

Android browser in Kotlin and Compose on GeckoView. Read this before changing code. [How it works](docs/how-it-works.md) explains the parts; [Using Pineapple](docs/using.md) lists the features.

## Commands

    ./gradlew :core:test :app:testDebugUnitTest     # run before every commit
    ./gradlew :app:assembleRelease                  # arm64 phones
    ./gradlew -Pabi=x86_64 :app:assembleDebug       # emulators
    docs/icon.py                                    # redraw the icon; steps inside

`ANDROID_HOME` must hold platform 37.2. Screens are rendered to `app/build/screens`: look at them after changing the interface.
`YT_FIXTURE=<file>` points two tests at a saved YouTube player answer; without it they are skipped.

## Layout

| Path | What is there |
| --- | --- |
| `core/` | Plain Kotlin with no Android: addresses, ranking, stream manifests, backup encryption. Put logic here when it can be tested without a phone. |
| `native/` | Rust: the history search behind the suggestions. `History.kt` is its Kotlin side. Must order results exactly as `Suggest.rank` does. |
| `app/.../browser/` | `Browser` (all state), `Engine` (GeckoView and extensions), `Store` (tabs file, history database), `ChromeData` (import) |
| `app/.../hdr/` | Player, its decoders, options, controls and gestures, downloads, YouTube client, the optional highlight effect |
| `app/.../ui/` | Browser screens. `Parts.kt` and `Expressive.kt` hold the shared pieces. |
| `app/.../Transfers.kt` | All downloads and the service that keeps them running. `DownloadsPage` shows them. |
| `app/.../Backup.kt`, `MoveActivity.kt` | Backup and restore |
| `app/src/main/assets/helper/` | Our own web extension: finds videos and reports page timing |

## Rules

- **Register a feature before building it** in `docs/features.md`, with its edge cases and how each was checked. Use the words in `GLOSSARY.md`. Decisions that are hard to undo go in `docs/adr/`. Each fact lives in one document; others link to it.
- **Private tabs leave nothing on disk.** Every new thing that is saved, fetched or shown in a list must check `info.private`. Fetches made for a private page use `cookies()`; its site and title appear only on its own page and the private start page.
- **Never show a blank page between two pages.** `Tab.hold` keeps the last frame until the engine reports content for the next page. Every hold must end by itself: at the page's end, after a time limit, or on a drag.
- **Never resize the page during an animation.** Every size change makes the engine lay the page out again. The search bar covers the page instead of pushing it.
- **One size for the engine's surface.** Its size must be final before the surface is made. Use the `IgnoringVisibility` insets around the page, change full screen, dock and keyboard room in a single step, and leave full screen before opening the player. A second resize within milliseconds of creation has hung the main thread. Never cover this with a delay.
- **Rest in the background.** After `onStop` every session is inactive, and media sessions, notifications, polling and the clipboard listener stop, unless something is really playing or downloading. Android ends apps that keep making system calls while cached.
- **Launch in one movement.** The opening screen stays until the engine has started, then fades into the saved picture of the last page. Never show an empty page or a loader first. `SPACE_HUES` has a copy in `res/values*/splash_colors.xml`.
- **Credit what you take.** Code, or a method learned from someone's code, gets a row in `CREDITS.md`, a line in `ui/Credits.kt`, and its licence text in `assets/licenses/`.
- **Say whose work it is in the commit too.** The author is the person who made the change. A commit that brings in or follows someone's work ends with a line for each: `Based-on: <project> by <who> (<licence>) <link>`. A contributor's own commits keep their name when merged. No coding tool is named as an author.
- **Every animation can be interrupted.** Start from where things are on screen, at the finger's speed. Move with `graphicsLayer` or `offset {}`, never by laying out again.
- **Only real HDR is called HDR.** Ordinary video and photos open unchanged. The highlight effect is off until chosen and never uses the word.
- **Raise the helper's version** in its `manifest.json` with every change to it. The engine keeps the installed copy otherwise.
- **Keep the main thread free.** Files, database and ranking go to a background dispatcher.
- **Cookies go only to the host they came from.** Always build headers with `Stream.headersFor(host)`.
- **Backups contain sign-ins.** Never write one unencrypted, and never touch the profile while the browser process runs. `MoveActivity` has its own process for that reason; `PineappleApp` must not start the browser in it.
- **Don't bypass copy protection**, and don't try to dodge a site's bot check. Say what happened and offer a retry.
- **Any new network contact** goes in `docs/privacy.md` and needs a switch if it isn't essential.
- Text is short, plain and in sentence case. Errors say what the user can do.
- Never commit keystores, passwords or `local.properties`.

## Releasing

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and the version in `ui/Panels.kt`.
2. Raise `gecko` there to the newest release. GitHub opens an issue the day there is one; it holds security fixes, so do it that day ([versions](https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-arm64-v8a/maven-metadata.xml)). uBlock Origin's version and checksum sit in the same file.
3. Run the tests, then build with `PINEAPPLE_KEYSTORE` and `PINEAPPLE_KEYSTORE_PASSWORD` set.
4. Try the release build on a real phone. HDR and brightness can't be judged on an emulator.
