package app.pineapple.ui

import androidx.compose.runtime.Composable

/** Whose work is in here. The full list, with what was taken, is CREDITS.md; the licence texts are in assets/licenses. */
private val CREDITS = listOf(
    Triple("GeckoView", "Mozilla. MPL 2.0", "https://github.com/mozilla-firefox/firefox"),
    Triple("uBlock Origin", "Raymond Hill and contributors. GPL 3.0", "https://github.com/gorhill/uBlock"),
    Triple("Tor", "The Tor Project and Guardian Project. BSD", "https://github.com/guardianproject/tor-android"),
    Triple("Media3, Compose and Material", "Google and Android Open Source Project. Apache 2.0", "https://github.com/androidx/media"),
    Triple("nextlib", "Anil Kumar Beesetti. GPL 3.0", "https://github.com/anilbeesetti/nextlib"),
    Triple("FFmpeg", "The FFmpeg project. LGPL 2.1 or later", "https://ffmpeg.org"),
    Triple("dav1d", "VideoLAN. BSD", "https://code.videolan.org/videolan/dav1d"),
    Triple("Freedive", "Larry Wang. MIT. Pilot's ChatGPT sign-in follows it", "https://github.com/LarryWg/freedive"),
    Triple("yt-dlp", "Studied for the YouTube player. Unlicense", "https://github.com/yt-dlp/yt-dlp"),
    Triple("NewPipe Extractor", "Studied for the YouTube player. GPL 3.0", "https://github.com/TeamNewPipe/NewPipeExtractor"),
    Triple("SponsorBlock", "Ajay Ramachandran and community. Data under CC BY-NC-SA 4.0", "https://sponsor.ajay.app"),
    Triple("whisper.cpp", "Georgi Gerganov and contributors. MIT. Listens on the phone", "https://github.com/ggml-org/whisper.cpp"),
    Triple("Whisper", "OpenAI. MIT. The model it downloads", "https://github.com/openai/whisper"),
    Triple("Hex", "Christopher Langton. MIT. The listening strip and the rules that tidy speech", "https://github.com/anomalyco/hex"),
    Triple("Inter", "Rasmus Andersson. SIL Open Font License 1.1. The font", "https://github.com/rsms/inter"),
    Triple("Lucide", "ISC and MIT. The icons", "https://lucide.dev"),
    Triple("Simple Icons", "CC0. The marks of well-known sites, which belong to their owners", "https://simpleicons.org"),
    Triple("Gemini", "Google. The look follows its Android app, in our own drawing", "https://gemini.google.com"),
    Triple("memchr", "Andrew Gallant. MIT", "https://github.com/BurntSushi/memchr"),
    Triple("jni-rs", "Prevoty, Inc. and contributors. MIT", "https://github.com/jni-rs/jni-rs"),
)

@Composable
fun Credits(open: (String) -> Unit) = Group("Made with the work of") { CREDITS.forEach { (name, by, link) -> Line(name, by, { open(link) }) } }
