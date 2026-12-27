#!/usr/bin/env python3
"""Writes ui/Glyphs.kt and ui/Brands.kt. Usage: glyphs.py <unpacked lucide-static> <unpacked simple-icons>"""
import json, re, sys
import xml.etree.ElementTree as X
from pathlib import Path

LUCIDE, SIMPLE = Path(sys.argv[1]), Path(sys.argv[2])
OUT = Path(__file__).resolve().parent.parent / "app/src/main/kotlin/app/pineapple/ui"
GLYPHS = """Rewind rotate-ccw|Ahead rotate-cw|Search search|Back chevron-left <|More ellipsis|Mic mic|Plus plus|Close x|Check check|Equals equal|Hidden hat-glasses|Fire flame|Page file-text|Language languages|Puzzle puzzle|Onion globe-lock|Pilot navigation|Pause pause|Download download|File file|Pin pin|Desktop monitor|Window picture-in-picture-2|Volume volume-2|Sun sun|Unlock lock-open|Trash trash-2|Down chevron-down|Up chevron-up|Lock lock|Play play|Share share-2|Warning triangle-alert|Settings settings|Sliders sliders-horizontal|Shield shield-check|Forward chevron-right <|Exit log-out <|Calendar history|Heart heart|Reload rotate-cw|Home house|Info info|Star star|Edit pencil|Next chevron-right <|Return arrow-left <|Playing play *|Paused pause *|Captions captions|Expand maximize|Shrink minimize|Turn smartphone|Tabs copy|Bookmark bookmark|Book book-open|Picture image|Terminal square-terminal|Import folder-input"""
BRANDS = """youtube.com youtube|youtu.be youtube|music.youtube.com youtubemusic|mail.google.com gmail|gmail.com gmail|maps.google.com googlemaps|drive.google.com googledrive|docs.google.com googledocs|calendar.google.com googlecalendar|photos.google.com googlephotos|translate.google.com googletranslate|meet.google.com googlemeet|gemini.google.com googlegemini|google.com google|github.com github|gitlab.com gitlab|wikipedia.org wikipedia|reddit.com reddit|x.com x|twitter.com x|instagram.com instagram|facebook.com facebook|whatsapp.com whatsapp|telegram.org telegram|discord.com discord|twitch.tv twitch|tiktok.com tiktok|pinterest.com pinterest|snapchat.com snapchat|threads.net threads|threads.com threads|bsky.app bluesky|mastodon.social mastodon|signal.org signal|netflix.com netflix|primevideo.com primevideo|spotify.com spotify|soundcloud.com soundcloud|vimeo.com vimeo|apple.com apple|icloud.com icloud|stackoverflow.com stackoverflow|news.ycombinator.com ycombinator|medium.com medium|substack.com substack|quora.com quora|notion.so notion|notion.com notion|figma.com figma|dropbox.com dropbox|trello.com trello|npmjs.com npm|huggingface.co huggingface|kaggle.com kaggle|claude.ai claude|anthropic.com anthropic|perplexity.ai perplexity|duckduckgo.com duckduckgo|brave.com brave|mozilla.org mozilla|ebay.com ebay|etsy.com etsy|aliexpress.com aliexpress|flipkart.com flipkart|swiggy.com swiggy|zomato.com zomato|airbnb.com airbnb|booking.com bookingdotcom|uber.com uber|paypal.com paypal|phonepe.com phonepe|paytm.com paytm|steampowered.com steam|epicgames.com epicgames|imdb.com imdb|imgur.com imgur|linkedin.com linkedin|amazon.com amazon|amazon.in amazon|proton.me proton|archive.org internetarchive|cloudflare.com cloudflare|theverge.com theverge|bbc.com bbc|nytimes.com newyorktimes|cricbuzz.com cricbuzz|hotstar.com hotstar""".split("|")

n = lambda v: f"{float(v):.4f}".rstrip("0").rstrip(".") or "0"
def oval(cx, cy, rx, ry): return f"M{n(cx-rx)} {n(cy)}a{n(rx)} {n(ry)} 0 1 0 {n(2*rx)} 0a{n(rx)} {n(ry)} 0 1 0 {n(-2*rx)} 0Z"
def path(e):
    t = e.tag.split("}")[-1]; g = lambda k, d=0: float(e.get(k, d))
    if t == "path": return e.get("d")
    if t == "circle": return oval(g("cx"), g("cy"), g("r"), g("r"))
    if t == "ellipse": return oval(g("cx"), g("cy"), g("rx"), g("ry"))
    if t == "line": return f"M{n(g('x1'))} {n(g('y1'))}L{n(g('x2'))} {n(g('y2'))}"
    if t in ("polyline", "polygon"):
        p = re.findall(r"-?[\d.]+", e.get("points")); return "M" + "L".join(f"{a} {b}" for a, b in zip(p[::2], p[1::2])) + ("Z" if t == "polygon" else "")
    if t == "rect":
        x, y, w, h = g("x"), g("y"), g("width"), g("height"); r = g("rx", e.get("ry", 0)); a = lambda dx, dy: f"a{n(r)} {n(r)} 0 0 1 {n(dx)} {n(dy)}" if r else ""
        return f"M{n(x+r)} {n(y)}h{n(w-2*r)}{a(r,r)}v{n(h-2*r)}{a(-r,r)}h{n(2*r-w)}{a(-r,-r)}v{n(2*r-h)}{a(r,-r)}Z"
    raise SystemExit(f"{t}?")

def absolute(d):
    """The first point of a path stands on its own, as another path may come before it. What follows it without a letter stays relative."""
    m = re.match(r"m\s*(-?\d*\.?\d+)[\s,]*(-?\d*\.?\d+)\s*(.*)", d, re.S)
    return d if not m else f"M{m[1]} {m[2]}" + ("l" if re.match(r"[-.\d]", m[3]) else "") + m[3]

rows = []
for g in GLYPHS.split("|"):
    name, icon, *flip = g.split(); d = "".join(absolute(path(e)) for e in X.parse(LUCIDE / f"icons/{icon}.svg").getroot())
    rows.append(f'    val {name} by glyph("{d}"{", true" if "<" in flip else ", solid = true" if "*" in flip else ""})')
(OUT / "Glyphs.kt").write_text('''package app.pineapple.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Lucide (ISC License), one line of one width. Written by docs/glyphs.py. [mirror]: points the other way in languages written from right to left. */
object Glyphs {
    private fun glyph(path: String, mirror: Boolean = false, solid: Boolean = false) = lazy { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirror)
        .addPath(addPathNodes(path), fill = if (solid) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }
''' + "\n".join(rows) + "\n}\n")

data = json.loads((SIMPLE / "data/simple-icons.json").read_text()); data = data if isinstance(data, list) else data["icons"]
slug = lambda i: i.get("slug") or re.sub(r"[^a-z0-9]", "", i["title"].lower().replace("+", "plus").replace(".", "dot").replace("&", "and"))
colors = {slug(i): i["hex"] for i in data}; used, sites, gone = {}, [], []
for b in BRANDS:
    host, s = b.split(); f = SIMPLE / f"icons/{s}.svg"
    if not f.exists() or s not in colors: gone.append(s); continue
    used[s] = re.search(r' d="([^"]+)"', f.read_text())[1]; sites.append(f'"{host}" to "{s}"')
(OUT / "Brands.kt").write_text('''package app.pineapple.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The marks of well-known sites, from Simple Icons (CC0). They come with the app, so nothing is fetched to show one. Written by docs/glyphs.py. */
class Brand(val color: Color, path: String) {
    val mark by lazy { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build() }

    companion object {
        /** The longest name wins: mail.google.com before google.com. Only whole parts count, so notgoogle.com gets nothing. */
        fun of(host: String): Brand? { var h = host.lowercase(); while ('.' in h) { SITES[h]?.let { return ALL[it] }; h = h.substringAfter('.') }; return null }

        private val SITES = mapOf(''' + ", ".join(sites) + ''')
        private val ALL = mapOf(
''' + "\n".join(f'            "{s}" to Brand(Color(0xFF{colors[s]}), "{d}"),' for s, d in used.items()) + "\n        )\n    }\n}\n")
print(len(rows), "glyphs,", len(used), "brands; not in the set:", " ".join(gone))
