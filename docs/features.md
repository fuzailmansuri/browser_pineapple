# Feature register

Every feature is registered here before it is built, after being questioned with the `grilling` method. A feature is done when each edge case has a test, a check on the engine, or an honest "not checked".

The emulator image ships with app drawing switched off (`debug.hwui.drawing_enabled`). Up to 0.9.1 `E` therefore covered only the engine and labels. Since 0.10.0 it is switched on, so `E` can also cover looks; how smooth something is still needs a phone.

**Checked by:** `T` unit or screen test (named), `E` seen on the real engine in an emulator, `P` needs a real phone, `-` not checked.

## Questions every feature must answer

1. Private Tab: does it save, fetch or show anything about one?
2. Process killed halfway: what is lost?
3. No network, slow network, or a server that never answers?
4. Very long, empty, right-to-left or odd text?
5. Rotation, split screen, large text, screen reader?
6. A hostile page: can it trigger, spoof or read this?
7. What does it cost at start-up, per page and in memory?
8. How is it turned off, and what happens to its data then?

## Built

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Private tabs | Cookies kept from other tabs; reload keeps its own | E |
| | Hidden from screenshots | E |
| | Locks when leaving; phone without a screen lock is not locked | T `privateLockHidesEverything`; second part - |
| | Burn after time away | T `privateTabsAreSeparate` for the timing rule; the burn itself - |
| | Clipboard wiped only if copied from a private tab | - |
| | Never reopened by "reopen closed tab" | T `closedTabsReopenButPrivateOnesNever` |
| | Never put to sleep, so many of them cost memory | - |
| Held page | Next page slow, cancelled load, blank first page | T `oldPageStaysUntilTheNextHasContent`; the look of it P |
| Pull to reload | Short page, long page, small pull ignored | E |
| Add-ons | GitHub link without `.xpi`, look-alike address, plain http refused | T `addonsAndLater`; install from GitHub E |
| | Install from Mozilla's site; unsigned file; add-on settings page | - |
| | Private tab: file is saved, not installed | - |
| Read later | Empty or private page not saved; same page saved once | T `addonsAndLater`, `later` |
| | Broken list file | T for a missing file only |
| Favorites | Rename, move to front, remove | T `favoriteEdits` |
| Reader | Long page; phone with no speech voice | T `reader`; voice - |
| Translation | Language not supported, download fails, page changes midway | - |
| Site settings | Delete one site's data | T `site` (screen only) |
| Search suggestions | Bad answer from the server; never from a private tab | T `answersFromTheWeb` |
| Closing tabs | Undo, second touch during a swipe, pinned tabs stay | T `swipeInTheTabListSurvivesAnotherTouch`, `clearAllKeepsPinnedAndGoesHome` |
| Backup | Wrong password, damaged or foreign file | T `backupBringsEverythingBackAndRefusesBadFiles`, `vaultRoundTripAndTampering` |
| Save as PDF | Short page | E |
| | Very long page, storage full | - |
| HDR player | Which formats count as HDR | T `manifestKeepsHdrOnly`, `tenBit`; brightness P |
| Every common video format | Phone's own decoder first; built-in software one when it has none or it fails; a stream only software can play is never labeled HDR, and never picked over one the phone can show in HDR; slow phone is told to lower the quality | T `labelsTellTheTruth`; MPEG-2, AV1, H.265 and 10-bit H.265 play, details name the real decoder E; Dolby Digital Plus sound, a failing phone decoder - |
| Sound tracks and louder sound | One track: nothing to choose; two with the same name; loudness ends with the video | - |
| Captions from a file | SRT, WebVTT, ASS; old encodings; file too big or not captions; earlier or later by half a second; picture captions inside a video | T `readsCaptionFiles`; picture captions - |
| Continue where you stopped | Private: never saved. Short videos and the last minute: not kept. Addresses are stored as a hash. Cleared with history | T `placesWorthKeeping`; the rest - |
| Repeat a part | End before start; seeking away returns to the part; a new part replaces the old | - |
| Listen with the screen off | Off at first; picture is not decoded meanwhile; private: no title outside the app; notification refused | - |
| Controls outside the player | Headset, lock screen and floating window can pause and seek | Play and pause by headset key E; the rest - |
| Save the picture on screen | HDR is saved in ordinary color, and says so; brightened effect on: not offered | - |
| Video details | Real decoder, color and format, not what the site claims | - |
| Softer HDR | Only for real HDR on Android 15 and later | P |
| Saved and unknown video files | Downloads open in the Player; a page linking to a format the engine can't show offers Play or Save; a real download button still downloads | T `videoFileNames`; the rest - |
| Updates | Version order; offline; no release published yet | T `answersFromTheWeb` for order; rest - |
| Switching to an awake tab | Last picture covers it until the engine draws; gives up after half a second; a drag lets go at once | Switch without loading again E; the look of it P |
| Sums and conversions | Dates, phone numbers, addresses and versions are not sums; division by zero; decimal commas, lakhs, other scripts' digits | T `answersSums`, `answersUnits`, `answersAndShortcutsWhileTyping` |
| Search shortcuts | One word only; same word added twice; bad address; not sent as a suggestion | T `searchShortcuts`, `shortcutsAreKeptAndReplaced`; last part - |
| Copy link without tracking | Other parts untouched; private tab's copy is cleared on burn | T `urls`; second part - |
| Link preview | Private page's identity shared; not in history until opened; memory freed on close | Tracking code removed, kept as a tab without loading again E; private and memory - |
| Search chosen words | Password fields have no button; long text cut at 300; private tab opens a private tab | Opens a search E; the rest - |
| Save as a picture | Page too long: says so and suggests PDF | A page of 8,512 pixels, whole E; too long - |
| Forget a site on close | Undo within 30 seconds; same site open elsewhere; app closed before the time is up | T `sitesToForgetAreRemembered` for the note; cookies gone after half a minute E |
| Visited links | Never from or for private tabs | T `olderHistoryKeepsWorking` for the lookup; color - |
| Page error | Try again returns to the address | - |
| Looking through spaces | Loads only the one you stop at | T `lookingThroughSpacesOpensNothing` |
| Pages opened from Settings or another app | Tab list or Settings open at that moment: both step aside | T `newPagesComeToTheFront` |
| Links from other apps open in a chosen space | The first address decides, not where a redirect ends; space deleted: the current one is used; says where it opened | T `sitesHaveAHomeSpace` |
| Select several tabs | Private tabs can only be closed; one undo brings all back; a tab that closes itself drops out; the cross never closes while choosing | T `severalTabsAtOnce`; private and sharing - |
| Hide cookie notices | Opens uBlock's own page for the list, so the official build stays as it is; no network leaves the list for later | Page and its button E; the list itself, once downloaded - |
| JavaScript off for one site | Redirects between sites, going back, another site in the same tab; not offered in a private tab, which would save it | T `scriptsAndDnsAreRemembered` for the choice; off for one site, on for another E; redirects between sites and going back - |
| Private DNS | Hotel sign-in pages and provider down: the phone's own look-up takes over | T `scriptsAndDnsAreRemembered` for the choice; look-ups - |
| Pilot | A page tells the model to do something: the app asks the user | T `anythingThatCountsIsAsked`, `addressesNobodyMentionedAreAsked`; a planted message fooled the test model and was stopped E |
| | Hidden text, password values | Neither reaches the model E |
| | The model answers with nonsense, a made-up control, or too many steps | T `whatIsGoneOrMadeUpIsRefused`, `pilotReadsReplies` |
| | Any OpenAI-compatible provider: typed address, no model list, a refused key, hundreds of models | T `anyProviderFits`; the real services are not tested |
| | A label changes between the user's yes and the tap | Refused; checked in a desktop browser |
| | Enter sends a form twice | Found on the engine and fixed E |
| | Key kept safe; never sent over an open connection | T `keysStayHome` for the second part |
| | ChatGPT sign-in, and each maker's real service | - (needs an account; only a stand-in model was used) |
| Glass look | Over photos, white and dark; bar gathers and returns; menu; last line of a page stays readable | E; layout T `glassPage`, `glassBarStepsAsideAndComesBack` |
| | Older phones, high-contrast text, reduced motion, a page's own bottom bar; how smooth it is | - |
| Tor in private tabs | Tor not ready: the page waits and nothing goes out | E, no request reached the server |
| | A private page goes through Tor, a normal one does not | E, on a private Tor network of five relays |
| | Tor cut off while in use | E, no request reached the server |
| | The public Tor network; name look-ups and calls around the proxy; a blocked network says so | - |

## New in 0.11.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Light, dark or same as phone | Android 12 and later remember it per app, older phones only inside the app; sites follow; phone turns dark while the app is open | T `themeIsChosenInSettings` |
| Color chosen in Settings | Belongs to the space in use, and says so | T `themeIsChosenInSettings` |
| Practice flight | No account and no model. The shop is served by the app to itself, says that it is made up, and closes with the flight. The real rules decide what is asked first | T `practiceFollowsTheRealRules` |
| Waiting out a free plan's limit | Up to 70 seconds, three times, with the time shown. Longer limits are told to the user | T `aShortLimitIsWaitedOut`; a real provider - |
| Lighter glass | Steps down by itself when frames run late | Smoothness on a phone - |

## New in 0.11.1

| Change | Edge cases | Checked by |
| --- | --- | --- |
| The menu is built and drawn before it is asked for, in both looks | Not on phones Android calls low on memory. Hidden, it can't be touched or read aloud, and doesn't follow the page | E: settled, the worst frame of an opening went from about 1.1 s to 0.4 s on the software emulator, one old run against four new ones. Not measured on a phone; its cost in memory - |
| Sheets slide over one blurred picture | Pulled past their place; dark glass over a white page | E |
| Pilot doesn't wait 0.45 s once a new page is loading | A step that opens nothing still gets the wait | E: practice flight |

## New in 0.12.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Speaking to Pilot, heard by Whisper on the connected provider (Groq, OpenAI, Mistral), by Gemini itself, or through a key only for voice | Silence is never sent; stops by itself after a pause, at 60 seconds, or when the app is left; no microphone permission; provider down or out of quota. Not in private tabs. Nothing is saved | T `silenceIsNeverSent`, `aPauseEndsIt`, `recordingIsSentOnceAndRead`; a real microphone and a real provider - |
| What the phone's recognizer heard is corrected by the chosen model | The model answers instead of tidying, adds or drops too much, or fails: the words stay as heard | T `tidyingCantChangeTheRequest` |
| A speech model hears words it knows | It is given names common in the phone's country. Groq's second speech model takes over at the first one's limit | A name from nowhere near may still be misheard | T `aSpeechModelsWordsAreKept`; checked against Groq with synthetic English and Hindi speech, some with noise, and three recordings of Hindi speakers |
| Any other provider: the phone's recognizer gives five guesses and the chosen model decides | No recognizer on the phone: says how to add one | T `tidyingCantChangeTheRequest`, `voiceKeyLeavesTheThinkerAlone` |
| Hands-free: once on, Pilot listens, works, answers aloud and listens again | A glow and a Turn off button show for as long as it is on. Goes off by itself in private tabs, in full screen, when the app is left, after 5 minutes of silence, or when told to stop. Buying, sending and deleting still need a tap, so a voice from a video can't agree to them. Doesn't listen while it speaks or works | T `handsFreeRunsUntilToldToStop`, `handsFreeCantAgreeToAnything`, `tellingItToStop`; other people talking nearby can start something harmless - |
| Spoken words land in the box to be checked | Nothing starts until Fly is tapped | T `speakingNeverStartsAFlight` |

## New in 0.13.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Under Glass, pages draw straight to the screen, as in Material. The glass looks at small copies | Copies stop in the background, under a sheet, and when the glass has gone solid. A private page's copy is dropped on leaving private tabs. Protected video can't be copied | On the emulator: scrolling, menu, Settings, tabs and search. Smoothness on a phone: - |
| The ad blocker and other add-ons run in a process of their own | If it crashes, it starts again; after several crashes, 10 seconds later. It uses some more memory | On the emulator: blocking works, and the crash with a slow ad blocker is gone |
| The menu is a popup of at most four fifths of the screen, and the bar steps aside for it | Small screens: the rest scrolls | On the emulator |
| Hear me on this phone: a 60 MB model, downloaded only if asked for | Not in the APK or in backups. Damaged, cut or too large a download is thrown away; no space says so. Not offered on phones with little memory. Freed after two minutes. Leaving stops it. Chips without the fast instructions use a plain build | T `damagedVoiceIsThrownAway`; recordings through the app's own code; a later, larger measurement is in Mango's `docs/voice.md`: the 190 MB model does better in English, and neither is good at Hindi |
| The phone's own recognizer is told names it may hear, asked for punctuation, and may switch between the phone's languages | Android 13 and 14 or later; older ones ignore it | - (needs a phone with one) |

## New in 0.17.1

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| A download button on a site's own player | In any frame, on any site whose video can be saved: a file, HLS, DASH or YouTube. Comes with the start of the video and with a touch on it, goes after 3.5 seconds. Not on copy-protected video, silent decoration or anything small. The page can't press it itself. Full screen: it goes with the player, but not onto a bare video. Settings, Video and photos turns it off. Not through Tor | `docs/save-button.cjs`, T `pageVideoCanBeSaved` |
| Download video, in the page menu | One quality starts at once, several are offered. Live and copy-protected video say why not. Going back while it looks stops it | T `pageVideoCanBeSaved` |
| The player's settings in sections | Every section has its title and card on the same lines, chips too | T player tests, looked at |
| The player wears your color | The space's, private violet, or the wallpaper's. The fruit's yellow is never used there: it takes the wallpaper's, or white below Android 12. Panels stay neutral dark, and the picture is never tinted | T `playerColors`, looked at |
| The player's controls | Title and download above; play in the middle, squarer while it plays and round while it rests, with an arrow around 10 seconds on each side; plain icons, so the picture stays free; speed, quality, captions, sound, fill, turn, window and lock in one row under the thumb, each one tap away. Narrow: the row scrolls. The played part is a wave that lies flat when paused, while dragging, or when the phone has animations off | T `playerUpright`, looked at |
| Player panels | Beside the video when it lies, from below when it stands. Back closes; from Video details it returns to the settings | T player tests |
| Wallpaper colors keep our surfaces | The phone's accents, on the same cards as every other color, whatever style the phone uses. What is chosen takes the color made for its ground | T `wallpaperKeepsSurfaces`, looked at |

## New in 0.16.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| New tab is the one large button, in the middle of the tab list | Settings on its left, private on its right. Burn joins private only while private tabs are open | T `plusStandsInTheMiddle`, looked at by day and by night |
| Spaces stand at the top, by name, in the tab list and on the start page | Tap one to go there; tap the one you are in, in the tab list, to edit it. Many: the row scrolls and brings the current one into view. On the start page, a single space shows no row | T `spacesStandAtTheTop`, `overviewDropsDayOldTabs` |
| The tab list holds tabs only | Favorites are on the start page and above the search field. Pinned tabs carry a pin in place of the cross: swipe, or hold and choose, to close one; screen readers get a Close action | T `overviewDropsDayOldTabs` |
| The search panel stays small | Untouched it offers favorites, never history. Results take at most four rows; more by scrolling. Opened from the tab list it lies over it, and going back returns there. Copy, Share and Reload go once you type | T `newTabPanelStaysSmall`, `suggestionsStaySmall` |
| Fine lines in place of filled cards | White or near-black surfaces with a hairline, tighter corners. The glow and every color stay. "Pineapple, tinted" keeps its own ground | Looked at by day and by night |
| Tabs are pictures of their page, the name under them | No picture yet: the site's mark on a plain ground. Private: never a picture. The cross has its own dark ground, so it shows on any page | T `ScreensTest`, looked at |
| Sites show their mark | 73 well-known marks come with the app; nothing is fetched for them. Only whole parts of an address count. Others: the icon the site sent, else a letter in a color that stays with the site. Black marks turn white by night | T `marksBelongToTheirSites`, looked at |
| Lucide icons | Arrows turn around in languages written from right to left. `docs/glyphs.py` writes them | Looked at |
| "Jump back in" is gone from the start page | The same pages come up as you type, and in History | - |

## New in 0.15.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| One light | Pages are plain white or black. A glow stands at the foot of the page, behind the bar: gold by day, dark amber with fine dots by night. It rises once when the app opens, comes to the finger and goes home when it lifts. Every other color has the same in its own hue, the wallpaper's and private tabs too | Touches are only watched, never taken. Nothing is drawn while it rests, or while a finger holds still. Still if animations or "Light where I touch" are off. Only in the app's own color | T `ScreensTest`, looked at by day and by night; motion on a phone - |
| Touch leaves a light | A light in the fruit's color spreads from the finger and fades. Touch and voice, Light where I touch turns it off, and then it is the grey ripple | A quick tap is still seen | T `ScreensTest`, looked at by day and by night; motion on a phone - |
| Font and icons | Inter comes with the app (257 KB), semi-bold for titles | Scripts the font does not have, such as Hindi, are written in the phone's own | T `ScreensTest`, looked at by day and by night; motion on a phone - |
| Looks for the voice | Dots, Wave, Bars or Glow, under Touch and voice | The choice is shown moving, with a voice that isn't there. Still if animations are off | T `ScreensTest`, looked at by day and by night; motion on a phone - |
| The bar is plain | Colors pass inside it only while a page loads. Not in private tabs | T `ScreensTest`, looked at by day and by night; motion on a phone - |

## New in 0.14.0

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Listening ends when the speaker does, and not before | It compares with the quietest tenth of the last two seconds, so fans, streets and music don't keep it open. A breath of 0.7 s only hands over a piece; 1.6 s of quiet ends it. ✓ ends it at once, ✕ throws it away. A muted microphone is said so | T `HearingTest`, and recorded speech under five kinds of noise. A real microphone: - |
| Words appear while speaking | Pieces are written down as they come and joined without repeats. The phone's recognizer is started again when it stops early | T `HearingTest`, `ScreensTest`; a real recognizer - |
| Hex's strip and wave while listening | Stands still if animations are off | R `voice` |
| Speaking in the search bar | Not in private tabs. Uses the voice chosen for Pilot, without needing a model that thinks | R; a real microphone - |
| Heard by Mango, our keyboard, if it is installed and has a voice | It has no model or no microphone: the next way is used, without a word | - |
| Whisper Small for this phone, 190 MB, next to the 60 MB one | Offered first only where there is memory for it | T `PilotTest` |
| One bar for pages and home, with a handle to pull up for tabs | Tapping the handle does the same | T `ScreensTest` |
| Settings in whole cards, choices as pills, symbols each with a color | In other themes the symbols keep the theme's color |

## Next, already questioned

| Feature | Decided |
| --- | --- |
| Clear when closing | Off at first. Runs at the next start, because Android can stop the app without a word. Leaves pinned tabs, favorites and downloads alone, and says so. |
| Whole pages offline | A PDF, only when asked, never by itself, never from a private tab. Clear history deletes them. A page that fails to load offers the copy with its date. |
| Floating window for any page video | Closes when private tabs lock. Copy-protected video is left alone. The engine marks this as experimental, so it gets a switch. |

## Fixed in 0.9.1

| Problem | Fix | Checked by |
| --- | --- | --- |
| The app froze when the player closed | The page has one size however the system bars move; full screen ends before the player opens | T `pageKeepsItsSizeWhileSystemBarsComeAndGo`, which fails on the old layout. The freeze itself was never reproduced here |
| Android ended the app for too many system calls while cached | Every session rests, and the player's session, the paused playback service and the clipboard listener stop | E: no calls sent or received in 30 seconds after leaving; not compared with 0.9.0 |
| "Can't play" after skipping | The bar seeks once, when let go. A failed stream is tried three times from the same place, and YouTube's addresses are renewed once | E: two refusals after a skip, then it played on. Renewing YouTube's addresses - |
| Add to Home screen was hard to find | Near the top of the menu | - |

## Being questioned

| Feature | Open question |
| --- | --- |
| Custom Tabs, for sign-ins in other apps | Which space's sign-ins does another app's page use? The one last used, or always the first? |
| Bar that hides while scrolling | Needs a phone: every size change makes the engine lay the page out again. |
| Website notifications | Alerts for closed tabs need a delivery service of our own. Is that worth a server? |
| Passkeys | Google and 1Password accept only listed browsers. Apply first. |

## Asked for, not started

In suggested order. Each still has to be questioned before it is built.

| Feature | Open question |
| --- | --- |
| App icon choice | The 3D pineapple on green is in. Clay and glass versions can be drawn by `docs/icon_scene.py`; a choice in Settings? |
| Skins, as free as Arc's | Any color, gradient and grain for each space, corner size and text size. Material stays the default skin. |
| Better pinning | Folders, reordering by dragging, and a pin that returns to its first address? |
| Plugins anyone can add | Firefox add-ons already install. What should a plugin change that an add-on can't: skins, start page, menu entries? |
