# Using Pineapple

## Getting around

- **Type or search:** tap the address. Results stack up from your thumb.
- **Next or previous tab:** drag the dock sideways.
- **All tabs and spaces:** drag the dock up. Swipe a tab sideways to close it.
- **Reload:** pull the page down from its top.
- **Closed something by mistake:** tap Undo, or Reopen closed tab in the menu.
- **Tidy up**, on the start page, closes duplicates and tabs you have finished with. Tabs left alone for a day close by themselves unless pinned.

Hold a tab in the list to choose several, then close, pin or share them together.

## The search bar

| Type | You get |
| --- | --- |
| Any words | Open tabs, pages you visited, pages that said it, then searches |
| `20% of 500` or `(2+3)*4` | The answer, worked out on the phone. Tap to copy |
| `5 miles in km`, `100 f to c`, `2 crore in million` | The conversion, also on the phone |
| `10/2=` | A sum. Without the `=` it might be a date, so it is searched |
| `!w pineapple` | A search on Wikipedia. Also `!yt`, `!maps`, `!gh`, `!r` |

Add shortcuts for any site in Settings, Search shortcuts: put `%s` where the words go in its search address.

## Links and words

Hold a link to **preview** it in a sheet, open it in the background or a private tab, or copy it without its tracking code. A preview isn't in your history until you tap Open. Links you have visited show in the site's own visited color.

Select words on a page and tap **Search** to look them up in a new tab. Going back returns you to the page.

## Private tabs

Each has its own cookies, so signing in on one tells the others nothing. They lock when you leave, stay out of screenshots and the recent apps view, and open secure pages only. **Burn** closes them all and clears anything you copied from them; they can also burn by themselves after a time away. Any open page can be made private, which takes it out of your history.

**Tor** hides your address in private tabs by passing pages through three volunteers around the world. It is free and slower, and some sites refuse it. If your safety depends on it, use Tor Browser.

## Reading

- **Reader** shows just the words, and can read them aloud.
- **Translate** works on the phone; the page isn't sent anywhere.
- **Save for later** keeps a page's words for reading offline.
- **Save as a picture** or **as PDF** keeps the whole page in Downloads.

## Pilot

Open the menu, tap **Pilot**, and say what you want done: "find a quiet hotel in Goa under 4,000 and open it", "what is the catch here?". A pointer shows every tap, and Stop is always on screen.

You can also tap the microphone and speak. Groq, OpenAI, Mistral and Gemini hear you themselves. With any other provider your phone listens, with these choices under your provider's name, **Voice**: **Hear me on this phone** downloads a 60 MB model that works offline and is best for English; **Hear me with Groq** takes a free key only for voice and is better for other languages. If your phone listened, the model you chose then corrects misheard words. The text waits in the box until you tap Fly.

**Talk hands-free** keeps listening: say something, Pilot does it, answers aloud and listens again. The edges of the screen glow and a **Turn off** button stays in view the whole time. You can also say "stop listening". It turns off by itself in private tabs, in full screen, when you leave the app and after five quiet minutes. Buying, sending and deleting still wait for your tap.

It asks before it buys, sends, publishes, deletes, agrees to something, or opens a site you never mentioned. Passwords and cards stay yours to fill in. It reaches only this browser, and not private tabs. It can make mistakes.

Connect one of these first:

- **ChatGPT:** sign in and use the plan you have.
- **No account:** tap **Watch a practice flight**. Pilot shops in a made-up shop on your phone. Its steps are written beforehand, so no AI is used and nothing is sent.
- **Free, with a Google account:** tap **Gemini**, then **Get a free key**. Create a key, copy it, open Pilot again and tap **Paste**. The free plan allows a few steps a minute, so Pilot pauses at times, and Google may use what is sent on it to improve its products.
- **Claude, Gemini, OpenAI, OpenRouter, Grok, DeepSeek, Mistral, Groq:** paste an API key. Claude and Google plans can't be used in other apps; their makers don't allow it.
- **Another provider:** any service that is OpenAI-compatible. Enter the address its docs call the base URL, and your key. If it has no list of models, type the model's name.
- **Your own model:** the same place, with the address of Ollama, LM Studio or llama.cpp on the phone or your network. A key is only sent over an encrypted connection or to the phone itself.

## Glass

Settings, Theme picks light, dark or the same as your phone, and a color for the space you are in.

Settings, Look. **Clear** shows the most of the page, **tinted** is easier to read. The bar floats over the page and gathers into one drop while you read on. Glass uses a little more battery than Material, and makes itself simpler if the phone can't keep up.

## Video and photos

When a page has a video, the HDR or Play button opens it in the player. Links to video files the page can't show, and videos in Downloads, open there too.

| To | Do this |
| --- | --- |
| Change brightness, volume or position | Drag on the left, on the right, or sideways |
| Play faster for a moment | Hold |
| Fill the screen | Pinch |
| Repeat a song or a sentence | Settings, Start a part here, then End the part here |
| Use your own captions | Settings, Captions, Open a caption file |
| Choose the language you hear, or make it louder | Settings, Sound |
| Listen with the screen off | Settings, Sound, Play in background |
| See what is really playing | Settings, Video details |

Only video that is really HDR, played by the phone's own decoder on an HDR screen, is labeled HDR. **HDR highlights** softens it for a dark room on Android 15 and later. An optional effect brightens the highlights of ordinary video. Long videos go on from where you stopped, except in private tabs.

The player also has a screen lock, floating window, speed, quality, sleep timer, sponsor skipping, pictures from the video, and downloads.

To save a video without the player, tap the video and then the download button in its corner, or choose **Download video** in the page menu.

Hold a picture to open it in the display's HDR mode or save it.

## Sites

Site settings, in the menu, shows what the site may do, deletes what it stored, and can **forget the site** half a minute after you close its last tab. **JavaScript** can be turned off there for one site. If you have several spaces, you can also choose which one opens the site's links from other apps.

In Settings, **Hide cookie notices** opens uBlock's list for them: tap Subscribe once. **Private DNS** looks up site addresses through Cloudflare, Quad9 or Mullvad over an encrypted connection.

## Add-ons

Nine open source picks, anything on Mozilla's add-ons site, and signed `.xpi` files from GitHub. They stay out of private tabs.

## Moving in and out

- **From Chrome:** Settings imports history and bookmarks from a Google Takeout zip, a bookmarks page, or a computer's `History` file. Tap **Export from Google**, make the export, download the zip from Google's email, then tap **Open the zip here**. Android doesn't let one browser read another's data directly.
- **To another phone:** Settings makes one password-locked file (AES-256-GCM) with tabs, history, settings and sign-ins, and restores it.
