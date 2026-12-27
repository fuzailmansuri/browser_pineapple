# Pineapple compared with Chrome, Brave and Firefox on Android

Checked on 27 December 2026. Browsers change every few weeks: if a line is out of date, open an issue and it gets fixed. "Not checked" means just that.

| | Pineapple | Chrome | Brave | Firefox |
| --- | --- | --- | --- | --- |
| Engine | Gecko, through GeckoView | Blink | Blink | Gecko |
| Full ad blocker | uBlock Origin, running before the first page | No | Built in (Shields) | uBlock Origin, once you add it |
| Add-ons | Firefox's, and signed ones from GitHub | [No](https://support.google.com/chrome/thread/469081090/extensions?hl=en) | [Behind a flag](https://piunikaweb.com/2026/12/22/brave-android-stable-extensions-support/), since December 2026 | Yes |
| Private tabs kept apart from each other | Yes, each has its own cookies | No, they share one session | Not checked | No, they share one session |
| Tor in private tabs | Yes | No | [On computers only](https://community.brave.app/t/add-private-window-with-tor-to-android/328750) | No |
| An assistant that works the page | Pilot, with the provider or the own model you choose | [Gemini auto browse](https://blog.google/products-and-platforms/products/chrome/gemini-in-chrome-android-auto-browse/), for paying subscribers in the US at its start in August 2026 | Not checked | Not checked |
| HDR video | In our own player, not inside the page | [Inside the page](https://groups.google.com/a/chromium.org/g/graphics-dev/c/maePevEIhAI) on some phones | Not checked | [Not yet](https://bugzilla.mozilla.org/show_bug.cgi?id=2025322): Windows only |
| Sync with a computer | **No** | Yes | Yes | Yes |
| Passkeys | **No** | Yes | Not checked | Not checked |
| On Google Play | **No** | Yes | Yes | Yes |
| Source | Open, GPL 3.0 | Closed, on open Chromium | Open, MPL 2.0 | Open, MPL 2.0 |

There is no speed or memory comparison here, because none was measured on a phone. See [Speed](speed.md).

## What each feature does, and what makes it different

| Feature | What is in it | What is different |
| --- | --- | --- |
| **Ad blocking** | The full uBlock Origin with its own lists and settings, and a shortcut to its cookie notice lists | Chrome has none, and in Firefox you add it yourself. Here it is running before the first page loads |
| **Private tabs** | Own cookies for each tab, a lock when you leave, no screenshots, Burn, Tor by one switch | Sign in to one site twice, side by side. In Chrome and Firefox all private tabs share the same sign-ins |
| **Video player** | Quality, speed, captions from a file, sound tracks, repeat a part, sleep timer, floating window, lock, download where the site's video can be saved | It is made for any site, not for one. It plays a site's HDR version when there is one, and never calls ordinary video HDR |
| **Pilot** | Say what you want; it reads the page and taps. ChatGPT, Claude, Gemini, any OpenAI-compatible provider, or a model on your own computer | You pick who thinks. The app, not the model, decides when to ask: before buying, sending, deleting or agreeing to anything |
| **Spaces** | Sets of tabs with their own color, favorites and, if you like, their own sign-ins | Work and home accounts of one site, open at the same time |
| **Search that remembers** | Finds a page by what it said, not only by its title. Sums and conversions while you type | It all happens on the phone |
| **One hand** | Drag the bar sideways for the next tab, up for all tabs. Results stack up from your thumb | Everything you touch often is at the bottom |
| **Looks** | A color for each space, light and dark, your wallpaper's colors, or glass that bends the live page | Glass makes itself simpler if the phone can't keep up |

[Using Pineapple](using.md) has all of it, and the [feature register](features.md) says how each thing was checked.

## Why Firefox's engine and not Chrome's

Android offers apps two ready engines. The one from Chrome, WebView, is smaller, because it is already on the phone, but it can't run uBlock Origin or add-ons and gives an app less say over separate sign-ins. GeckoView can do all three, and it does not depend on the WebView of your phone. The price is about 100 MB, and a new version from us for each engine security fix. More in [the decision](adr/0001-geckoview-not-webview.md).

## When to use something else

- **Chrome:** you live in Google's sync, passwords and passkeys.
- **Brave:** you want ad blocking and sync, on Chrome's engine, from a company with a team behind it.
- **Firefox:** you want add-ons and sync, and an engine updated by those who make it.
- **Tor Browser:** your safety depends on not being found. Pineapple's Tor hides your address, not everything else about you.
- **Pineapple:** you want ads gone at the first start, private tabs that don't know each other, one good player for the web, and an assistant that isn't tied to one company.
