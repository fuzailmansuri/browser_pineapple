# Pineapple: what it is and what this release must do

Written 2027-01-01 from the code at `fc69adf` plus the uncommitted file-name fix.
[features.md](features.md) is the list of what users get.

## 1. What it is

An Android browser on Mozilla's engine, with uBlock Origin built in, for people who use their phone's browser all day.
Calm to look at, quick in the hand, free, no account, nothing sent to us.
It must never: lose a tab or a download without saying so, let a private tab write to the phone by itself, call ordinary
video HDR, show a control that does nothing, copy cookies off the phone unencrypted, or get past copy protection.

## 2. Features

States: Works (code read, and a test or engine check exists), Weak, Broken, Missing. Tests run on 2027-01-01: app 112
run, 0 failed, 2 skipped (they need a saved YouTube answer); core 42 passed **with `NamesTest.kt` left out, because it
does not compile** (it imports `org.junit.Assert`, core has only `kotlin("test")`). Robolectric tests draw screens and
check state; they do not run the engine. Nothing was run on a phone or emulator for this document.
"Engine" means an earlier emulator check recorded in the old register. Paths are under `app/src/main/kotlin/app/pineapple/`.

| Feature | State | Where | How we know it works |
|---|---|---|---|
| Tabs, spaces, swipe, undo, reopen | Works | `browser/Browser.kt`, `ui/Overview.kt` | `ScreensTest` swipeClosesAndUndoReturns, severalTabsAtOnce |
| Day-old unpinned tabs removed at start | Broken: no undo, no switch, not in Reopen | `Browser` init, `core/Spaces.kt` | overviewDropsDayOldTabs proves the removal |
| Restore after the app is killed | Works; Reopen list and downloads are lost | `browser/Store.kt` | damagedTabsComeBack, savedPageStateSurvivesATabThatIsNeverOpened |
| Web page process crashes | Weak: the "keeps crashing" notice's button reads Undo; a preview stays blank | `Browser.revive` | not checked |
| Search bar: history, suggestions, sums, shortcuts | Works | `ui/CommandBar.kt`, `native/` | commandBar, answersSums, sameOrderAsKotlin |
| Search bar opens with the keyboard in one movement | Works | `ui/CommandBar.kt` | not checked on a phone |
| Pull down to close search | Missing (tap outside or Back) | | |
| Swipe up on the bar for tabs | Weak: the tab list follows the finger, the page does not | `ui/BrowserScreen.kt` | not checked on a phone |
| Start page: greeting, tabs, favorites | Weak: cannot be customised | `BrowserScreen.Resting` | start, startWithTabs |
| Pull to reload, find in page, desktop site | Works | `ui/PageView.kt`, `FindBar` | engine; find in page not checked |
| Ad and tracker blocking, add-ons | Works | `browser/Engine.kt`, `Addons.kt` | addonsAndLater; engine |
| Download a file | Works in unit tests, not yet on a phone: saved queue (3 at once), pause, continue with `If-Range`, retry in the same row, stays after the app is killed, wake lock. No continuing for a private tab or a space with its own sign-ins when the site needs them | `Transfers.kt`, `core/Queue.kt`, `ui/DownloadsPage.kt` | `QueueTest`, `ResumeTest`, downloads (screen); cut network, killed app, 500 MB with the screen off: not checked |
| Download file names | Works | `core/Names.kt`, `core/VideoNames.kt` | `NamesTest`, `ScreenTest.savedVideoNames` |
| A new tab that only started a download closes | Missing | `Browser.onExternalResponse` | |
| Save page video (file, HLS, DASH, YouTube) | Works in tests: a plain file pauses and continues; a joined stream can only be cancelled or run again | `hdr/Downloads.kt` | pageVideoCanBeSaved; on a phone not checked |
| Private tabs: own cookies, lock, burn, secure only | Works | `browser/Private.kt` | privateTabsAreSeparate, privateLockHidesEverything; engine |
| Keyboard told not to learn in private | Weak: not when "Private tab" is ticked in the search bar of a normal tab | `ui/PrivatePages.Untaught` | not checked |
| Private leaves nothing on disk | Weak: uploaded files are copied to cache and stay a day or more | `MainActivity.deliver` | not checked |
| Tor in private tabs | Works on a test network | `browser/Tor.kt` | engine; public Tor not checked |
| Site permissions | Weak: if only one of camera or microphone is granted, both are given to the site | `Browser.Permissions`, `ui/SitePages.kt` | site (screen only) |
| File upload | Weak: no camera; `.pdf`-style filters show all files; a failed copy says nothing | `MainActivity.pickFiles` | not checked |
| HTTP sign-in, JS dialogs, date and choice pickers | Works; dialogs from a background tab do not name the site | `browser/Prompts.kt` | not checked |
| Pop-ups | Works: asks each time | `Prompts.onPopupPrompt` | not checked |
| Client certificates | Missing (`onRequestCertificate` not set) | | |
| `window.print()` and Print | Missing (no `PrintDelegate`: the call does nothing) | | |
| Save as PDF or picture | Works | `Browser.savePdf`, `savePicture` | engine |
| Open links in other apps | Broken for redirects (dropped without a word); web links to installed apps never offered | `Browser.openExternal` | not checked |
| Default browser, links and shares in | Weak: Back from such a page goes to our start page, not to the sender; no Custom Tabs; no HTML or PDF files | manifest, `MainActivity` | sitesHaveAHomeSpace, newPagesComeToTheFront |
| Autofill from the phone's password app | Weak: GeckoView offers it; untried | engine default | not checked |
| Saving passwords in the browser | Missing (use the phone's password app or an add-on) | | |
| Passkeys | Broken, by reading: the engine sets a web origin, Android needs `CREDENTIAL_MANAGER_SET_ORIGIN`, not declared | manifest | not checked |
| Full-screen web video | Turns sideways for wide video (switch), screen stays on while it plays | `Fullscreen.kt` | `ScreenTest.onlyWideVideosTurnTheScreen`; engine not checked |
| Background sound and media notification | Weak: title and play/pause only; page video in background untried | `PlaybackService.kt` | headset key: engine; rest not checked |
| Player: formats, captions, sound, speed, window | Works | `hdr/` | player* tests, labelsTellTheTruth; engine |
| HDR video and photos | Works: "View in HDR" only for a gain map, PQ or HLG on an HDR screen. Private tabs always say "View full screen" | `hdr/PhotoLine.kt`, `hdr/HdrActivity.kt` | `ScreenTest.hdrNeedsTheDataAndTheScreen`, tenBit; needs an HDR phone |
| Reader, read later, translate | Works; voice and translation untried | `ui/SitePages.kt` | reader, later |
| History, Chrome import, backup | Works | `Store.kt`, `Backup.kt` | chromeTakeoutImport, backupBringsEverythingBackAndRefusesBadFiles |
| Tabs asleep to save memory (4 to 10 awake) | Works; private tabs never sleep | `Browser.sleepExcess` | not measured |
| Pilot and voice | Works against a stand-in model; real services untried | `pilot/` | `PilotTest` (both) |
| Looks: Material, Glass, colors, light and dark | Works; speed unmeasured | `ui/Theme.kt`, `Glass.kt` | glass*, glow* |
| Update check | Works | `Browser.checkForUpdate` | answersFromTheWeb |

## 3. Against the best rivals

Looked up 2027-01-01. Search results and pages, not hands-on use. support.google.com could not be opened from here.

- Chrome: [pause and resume downloads](https://support.google.com/chrome/answer/2898334) (search summary), [pinned tabs](https://www.androidauthority.com/google-chrome-android-pinned-tabs-3640703/).
- Firefox: [open links in apps](https://support.mozilla.org/en-US/kb/set-firefox-android-open-links-native-apps), [rename and choose where downloads go](https://www.firefox.com/firefox/android/153.0/releasenotes/).
- Brave: [background play and picture-in-picture](https://brave.com/whats-new/android/).
- Vivaldi: [tab stacks, PDF viewing, media controls](https://vivaldi.com/blog/android/releases).
- Ardia (cloned, read): tapped redirects open apps (`1904beab`), Retry leaves no stray row (`DownloadRetries.kt`),
  pull to close search (`SearchPull.kt`), customisable start page (`StartCustomization.kt`), camera for uploads.
- Passkeys for browsers need the [password manager's approval](https://developer.android.com/identity/sign-in/privileged-apps).

We lack what they make ordinary: downloads that survive a bad connection, links that reach their apps, camera upload,
print, passkeys, sync between devices. We have what most do not: add-ons, uBlock built in, Tor tabs, a real player.

## 4. Must be in this release, worst harm first

1. Old tabs are never lost silently. A switch "Close tabs unused for a day"; removed tabs are in Reopen or History.
   Check: a two-day-old tab is gone only with the switch on, and Reopen brings it back, after a restart too.
2. Tapped sign-ins and app links arrive. Check: a tap whose redirect ends in `myapp://` asks to open the app; a tapped
   `https` link an installed app handles offers it; a page with no tap offers nothing. Switch "Open links in apps".
3. Downloads can fail without being lost. Check: cut the network mid-file: a Failed row with Retry stays, also after the
   app is killed; Retry gives one row and one file, continuing where the server allows it; 500 MB finishes with the
   screen off; starting one from the background does not crash.
4. File names. Check: `NamesTest` compiles and passes; a `.zip` sent as `application/octet-stream` is saved as `.zip`.
5. Private leaves nothing. Check: after Burn, `cache/uploads` holds no file picked in private; ticking "Private tab"
   sets the no-learning flag on the search field.
6. Upload from the camera. Check: `accept="image/*" capture` opens the camera; `accept=".pdf"` lists PDFs only.
7. A tab that only started a download closes itself. Check: tap a `target=_blank` file link: you are on the first page.
8. Camera and microphone are granted separately. Check: refuse microphone only: the site gets no microphone.
9. Back returns to the app that sent the link. Check: open a link from another app, press Back once: that app is there.
10. Full-screen video turns to landscape and keeps the screen on. Check with auto-rotate off and a 16:9 video.
11. No false HDR. Check: the menu on an ordinary JPEG says "View full screen", not HDR.
12. The crash notice says "Try again". Check: a test that crashes a tab twice within a minute.
13. Print. Check: the menu's Print and `window.print()` open Android's print dialog.
14. Passkeys: declare the permission, and say in the app when none can be used. Check on a phone with Android 14 and a
    password manager that lets you trust a browser: webauthn.io registers and signs in. Google's needs approval first.
15. The Ardia touches you like, each with a switch: pull down closes search; the page moves up with the finger on swipe
    up; start page parts (greeting, tabs, favorites) can be turned off. Check: each by hand and with its switch off.

## 5. Later, and not doing

Later: client certificates; open HTML and PDF files from other apps; Custom Tabs; per-site "always open pop-ups";
artwork and next/previous on the media notification; clear on exit; whole pages offline; floating window for page video;
reorder and folders for pinned tabs; app icon choice; do not reopen an old link when started from Recents;
dialogs that name their site and can be stopped; name the site in HTTP sign-in whatever the server says.

| Not doing | Why |
|---|---|
| Sync between devices, website notifications when closed | Needs a server |
| Android 8 and 9 | `minSdk` 29; Downloads uses storage Android 10 added. The engine runs from 8. See questions |
| Passkeys with Google Password Manager | Needs Google's approval of this app; only the owner can ask |
| Alerting HDR inside web pages | The engine cannot; the player does it |
| Getting past DRM or bot checks | Not allowed here |

## 6. Screens

`+` present, `-` missing, `?` not checked, blank: does not apply. Dark follows the theme everywhere. Large text is
not tested anywhere; landscape is tested only for the player.

| Screen | Main action | Empty | Loading | Error | Offline | Large text | Land | Dark |
|---|---|---|---|---|---|---|---|---|
| Start | Search | + | | | | ? | ? | + |
| Private start, lock | New private page, unlock | + | + (Tor) | + | | ? | ? | + |
| Page | Read | | + | + | + | + page text | ? | + |
| Search | Type and go | + | | | ? | ? | ? | + |
| Tabs | Pick a tab | + | | | | ? | ? | + |
| Menu, find, link menu, preview | Act on page | | | find: "None" | | ? | ? | + |
| Settings, site settings | Switch things | + | | | | ? | ? | + |
| History | Open a page | + | - | - | | ? | ? | + |
| Downloads | Open a file | + | + | - | - | ? | ? | + |
| Read later, reader | Read | + | | voice only | + | + | ? | + |
| Add-ons | Add one | | busy row | notice only | - | ? | ? | + |
| Pilot | Say a task | + | + | + | ? | ? | ? | + |
| Player, photo | Play, look | | + | + | ? | ? | + player | + |
| Download video sheet | Pick quality | | + | + | + | ? | ? | + |
| Back up, restore | Enter password | | + | + | | ? | ? | + |

## 7. Code

`browser/Browser.kt` is 1348 lines: state, settings, sessions, delegates, downloads, external links, error pages.
Split by moving, not rewriting, into `browser/Settings.kt` (saved choices), `Sessions.kt` (wake, sleep, `connect` and
its delegates, crash), `PageFiles.kt` (save, PDF, picture, page video), `Spaces.kt`, `ErrorPage.kt`. Aim: under 500.
Do the split before other changes there, or after; never mixed in one commit.

| Rewrite for this release | Why |
|---|---|
| `Transfers.kt` into a saved queue | In memory only; blocks must 3 |
| `openExternal` into a plain rule in `core/`, tested | Blocks must 2 |
| `MainActivity` file picking into its own file | Camera, filters, private clean-up: musts 5 and 6 |

Leave: `ui/Glass.kt` (554) and `pilot/Pilot.kt` (555) are large but block nothing; the speech files in `core/ly/` are
taken from Hex. Untested: everything that needs the engine (links, uploads, permissions, prompts, crash, media).
Speed on a phone is unmeasured.

## 8. Release readiness

| Permission | Why |
|---|---|
| Internet, network state | Browsing |
| Camera, microphone, audio settings, location | Only when a site asks, or voice search |
| Biometric | Unlock private tabs |
| Foreground service (media, data sync), wake lock, notifications | Playback and downloads |
| Request install packages | Opening a downloaded APK |

- Privacy: [privacy.md](privacy.md). System backup is off. No analytics or crash reporting. Backups are encrypted.
- Crash safety: tabs file has a spare copy. A crash of the app itself is not recorded anywhere.
- Android: 10 and later, target 16 (API 36). arm64 only for phones: 32-bit phones cannot install it.
- Accessibility: most buttons are labelled and 48dp. The pull-up handle is 14dp high, the Translate, Play and "new"
  chips about 32dp. TalkBack and contrast not checked. Compose and most effects honour "remove animations".
- Size: 120 MB release APK, mostly the engine. Speech models download only when asked.
- Licences: GPL 3.0, [CREDITS.md](../CREDITS.md), `ui/Credits.kt`. SponsorBlock data is non-commercial only.
- CI: tests and an unsigned release build on push; one-button signed release; daily engine-update check.
  **The core tests fail to compile now**, so CI would be red if committed as it is.
