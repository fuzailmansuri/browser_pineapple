# Features

What Pineapple does today, with its limits. Android 10 or later, arm64. What is tested and what is still to be built
is in [spec.md](spec.md).

## Every new feature must answer

1. Private tab: does it save, fetch or show anything about one?
2. Process killed halfway: what is lost?
3. No network, slow network, or a server that never answers?
4. Very long, empty, right-to-left or odd text?
5. Rotation, split screen, large text, screen reader?
6. A hostile page: can it trigger, spoof or read this?
7. What does it cost at start-up, per page and in memory?
8. How is it turned off, and what happens to its data then?

## Tabs and spaces

| Feature | What it does, and its limits |
| --- | --- |
| Tabs | Drag the bar sideways for the next one, up for all of them. Swipe one away to close it, with Undo |
| Tidying | Unpinned tabs unused for a day are removed when the app starts, without Undo. Tidy up closes copies and tabs idle for 3 hours |
| Reopen closed tab | Only tabs closed since the app started. Never private ones |
| Several tabs | Hold one to choose more, then close, pin or share. Private ones can only be closed |
| Spaces | Named, colored sets of tabs and favorites, optionally with their own sign-ins. A site can be told which one opens its links from other apps |
| Start page | Greeting, open tabs and favorites. Hold a favorite to rename, move or remove it |
| Sleeping tabs | 4 to 10 stay awake, by the phone's memory. A tab playing sound stays. Private tabs never sleep |
| Coming back | Tabs, history and scroll position survive the app being closed. A damaged tab file is set aside and the last good one used |

## Search and pages

| Feature | What it does, and its limits |
| --- | --- |
| Search bar | Open tabs, visited pages, pages that said the words, and the engine's suggestions (switch; never from private tabs) |
| Sums and conversions | Worked out on the phone; tap to copy. Dates and phone numbers are not sums |
| Shortcuts | `!w words` searches Wikipedia; add your own. Also Google, DuckDuckGo, Brave Search or Bing as the engine |
| Voice search | Not in private tabs |
| Links | Hold to preview, open in background or private, or copy without tracking codes. A preview is not in history until opened |
| Selected words | Search them in a new tab. Not for password fields |
| Find in page, desktop site, pull to reload | The usual |
| Text size, light or dark | Follows the phone, or your choice |
| Errors | Says what went wrong, with Try again. A bad certificate cannot be skipped |
| Links to other apps | Only after a direct tap, and it asks. Redirects to an app are dropped, and web links never open their app |
| From other apps | Web links, searches and shared text open here. Can be the default browser |

## Downloads and saving

| Feature | What it does, and its limits |
| --- | --- |
| Downloads | Saved to the phone's Downloads, three at a time. Pause, continue and retry where the site allows it, else Start over on your tap. The list survives the app being closed; nothing restarts by itself. A private tab's downloads leave the list when the private tabs close; finished files stay. A site that needs the sign-in of a private tab or of a space with its own sign-ins can't continue: download it again from the page. Open, share, delete, search |
| Page video | A button on the site's player (switch) or Download video in the menu. Files, HLS, DASH and YouTube. A plain file pauses and continues; a joined one can only be cancelled or retried, and is lost if the app is killed. Not live or copy-protected video, not through Tor |
| Save as PDF, save as picture | The whole page. A very long page may only work as PDF. There is no Print |
| Read later | Keeps the words for offline reading. Not from private tabs |
| Add to Home screen | If the launcher allows it |

## Privacy

| Feature | What it does, and its limits |
| --- | --- |
| Blocking | uBlock Origin built in, tracking protection, partitioned cookies. Cookie notice list is one tap |
| Private tabs | Each has its own cookies. Hidden from screenshots and recent apps, secure pages only. Files you download stay |
| Lock and burn | Locks when you leave (if the phone has a screen lock). Burn closes all and clears what you copied from them; can run by itself after time away |
| Tor in private tabs | A switch. Pages wait until Tor is ready. The player and downloads do not go through it |
| Make private, keep | Moves a page between private and normal; making private removes it from history |
| Per site | Permissions, JavaScript off, delete data, or forget it when its last tab closes |
| Settings | Secure pages only, private DNS, clear history, sign out everywhere, remember what pages say (switch) |

## Reading, video and photos

| Feature | What it does, and its limits |
| --- | --- |
| Reader | Just the words; can read them aloud if the phone has a voice |
| Translate | On the phone; a language is downloaded once |
| New on this page | Marks passages that changed since your last visit |
| Player | Its own screen for page and saved videos: quality, speed, captions (also from a file), sound tracks, louder, repeat a part, sleep timer, sponsor skipping, lock, floating window, play in background |
| HDR | Labeled only for real HDR on a screen that can show it. A picture's menu says "View full screen", or "View in HDR" once the file shows HDR data (not checked in private tabs). An optional brighter effect is never called HDR |
| Full screen | Wide videos turn sideways, even with auto-rotate off (switch); upright ones don't. The screen stays on only while playing |
| Background sound | A notification with play and pause. Private tabs show no title |

## Forms and sites

| Feature | What it does, and its limits |
| --- | --- |
| Permissions | Asks for location, camera, microphone and local devices. Notifications are refused |
| Uploads | Files from the phone's picker. No camera |
| Sign-in boxes, dialogs, pickers, pop-ups | Shown by the app; pop-ups ask every time. No client certificates |
| Passwords | Not saved by Pineapple. The phone's password app or an add-on can fill them |

## Add-ons, Pilot, moving

| Feature | What it does, and its limits |
| --- | --- |
| Add-ons | Firefox add-ons from Mozilla's site, and signed `.xpi` files from GitHub. Not in private tabs |
| Pilot | An assistant that works pages with your model or key. Asks before buying, sending, deleting or agreeing. Not in private tabs. A practice run needs no account |
| Voice | A speech service, or a 60 or 190 MB model on the phone, downloaded only if asked |
| Ask Coconut | Sends the page's words to the Coconut app, if installed |
| Import | Chrome history and bookmarks from a Takeout zip, bookmarks page or History file |
| Backup | One password-locked file with tabs, history, settings and sign-ins. A forgotten password cannot be recovered |
| Updates | Asks GitHub once a day (switch) |
| Looks | Material or Glass, a color for each space or the wallpaper's, touch light (switch), voice animation |
