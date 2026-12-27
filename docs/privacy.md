# Privacy

Pineapple has no server, account or analytics of its own.

## What it contacts besides the sites you open

| Who | When | What they learn | Turn it off |
| --- | --- | --- | --- |
| Your search engine | You type, or search | What you typed, without cookies | Settings, Search suggestions |
| uBlock Origin's list hosts | Lists update | That someone updates lists | Settings, Filter lists and rules |
| Mozilla | Safe browsing lists, translation files, add-ons you install | Add-ons you have, when they update | Don't add add-ons |
| YouTube | You open its video in the player | Which video | Play it in the page |
| [SponsorBlock](https://sponsor.ajay.app) | The same | Four characters of a hash, not the video | Sponsor skipping, in the player |
| Cloudflare, Quad9 or Mullvad | Any site's address is looked up, private tabs too, if you chose one | Names of sites you open | Settings, Private DNS (off at first) |
| The model you chose for Pilot (the provider you connected, or your own) | Only while Pilot works on something you asked | Your request, and the address, text and controls of the pages it works on. Never passwords, card fields or private tabs. If you tap the microphone, in Pilot or in the search bar, and the provider can hear (Groq, OpenAI, Mistral, Gemini), also the recording of what you say. If it can't and you added a key only for voice, that provider gets the recording | Don't connect Pilot, or type instead |
| Hugging Face | Once, if you download the voice for this phone | That someone downloads it. After that recordings never leave the phone. The same goes if Mango, our keyboard, is installed with a voice | Don't download it |
| The Tor network | A private tab is open and Tor is on | Tor hides who asks from the site, and the site from your network | Private start page, Tor |
| GitHub | Once a day, for a new version | That someone looks | Settings |

Private tabs send no search suggestions. Sums and conversions never leave the phone. Pages can't connect ahead to other sites, because uBlock Origin turns that off.

## What it keeps on the phone

Tabs, history, favorites, saved pages, pictures of open tabs, and what sites store. *Remember what pages say* also keeps the words of pages, except private tabs and pages with password or card fields; it has a switch in Settings.

The player remembers where you stopped in up to 100 long videos, by a hash of the address. Clearing history clears these too.

Private tabs keep nothing on the phone. A file you save from one stays, because you asked for it.

Pilot's keys and sign-in are encrypted with a key held by the phone's secure hardware, and are not in backups. Its last six requests stay on the phone. Recordings are never saved. While hands-free is on, everything said near the phone is heard this way, which is why the screen glows until it is off. With neither, the phone's own speech recognizer listens, under its maker's rules.

A backup holds your sign-ins, so it is always locked with a password.
