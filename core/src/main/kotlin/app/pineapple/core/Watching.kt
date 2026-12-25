package app.pineapple.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** A line of captions and when it is on screen, in milliseconds. */
class CaptionLine(val from: Long, val to: Long, val text: String)

/** What captions say at a moment. Speakers can overlap. */
fun List<CaptionLine>.at(ms: Long): String = filter { ms >= it.from && ms < it.to }.joinToString("\n") { it.text }

private val ARROW = Regex("""(?:(\d{1,3}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})\s*-->\s*(?:(\d{1,3}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")
private val MARKUP = Regex("""<[^<>]{0,200}>|\{[^{}]{0,400}\}""")

private fun ms(h: String, m: String, s: String, part: String) = ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + part.padEnd(3, '0').take(3).toLong()

private fun plain(s: String) = s.replace(MARKUP, "").replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
    .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").trim()

/** Reads SRT, WebVTT and the text of ASS files. Empty when it is none of them. */
fun parseCaptions(raw: String): List<CaptionLine> {
    val lines = raw.removePrefix("\uFEFF").lines()
    val out = ArrayList<CaptionLine>()
    if (lines.any { it.startsWith("Dialogue:") }) {
        // The file names its own columns; the text is always last and may hold commas.
        val events = lines.dropWhile { !it.trim().equals("[Events]", true) }.ifEmpty { lines }
        val columns = events.firstOrNull { it.startsWith("Format:") }?.substringAfter(':')?.split(',')?.map { it.trim().lowercase() } ?: listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        val start = columns.indexOf("start")
        val end = columns.indexOf("end")
        fun time(s: String?) = s?.trim()?.split(':', '.')?.takeIf { p -> p.size == 4 && p.all { it.isNotEmpty() && it.all { c -> c in '0'..'9' } && it.length < 5 } }?.let { ms(it[0], it[1], it[2], it[3]) }
        for (l in events) if (l.startsWith("Dialogue:")) {
            val f = l.substringAfter(':').split(',', limit = columns.size)
            val from = time(f.getOrNull(start)) ?: continue
            val to = time(f.getOrNull(end)) ?: continue
            plain(f.last()).takeIf { it.isNotEmpty() && f.size == columns.size && to > from }?.let { out.add(CaptionLine(from, to, it)) }
        }
    } else {
        var i = 0
        while (i < lines.size) {
            val t = ARROW.find(lines[i++])?.groupValues ?: continue
            val text = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank() && ARROW.find(lines[i]) == null) text.append(lines[i++]).append('\n')
            val from = ms(t[1], t[2], t[3], t[4])
            val to = ms(t[5], t[6], t[7], t[8])
            plain(text.toString()).takeIf { it.isNotEmpty() && to > from }?.let { out.add(CaptionLine(from, to, it)) }
        }
    }
    return out.sortedBy { it.from }
}

/** Caption files are often older than UTF-8. */
fun captionText(bytes: ByteArray): String = when {
    bytes.size > 1 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, Charsets.UTF_16LE)
    bytes.size > 1 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, Charsets.UTF_16BE)
    else -> try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() } catch (_: CharacterCodingException) { String(bytes, charset("windows-1252")) }
}

/** Only long videos, and only once past the start and before the credits. */
fun worthKeeping(at: Long, length: Long) = length >= 300_000 && at > 30_000 && at < length - 60_000

private val VIDEO = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "m2ts", "mts", "mpg", "mpeg", "vob", "flv", "3gp", "ogv")

/** Whether an address or file name ends like a video. */
fun isVideoName(name: String) = name.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase() in VIDEO

/** The name people know a format by. */
fun formatName(mime: String?): String = when (mime) {
    null -> "Unknown"
    "video/avc" -> "H.264"
    "video/hevc" -> "H.265"
    "video/av01" -> "AV1"
    "video/x-vnd.on2.vp9" -> "VP9"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/mpeg2" -> "MPEG-2"
    "video/mp4v-es" -> "MPEG-4"
    "video/dolby-vision" -> "Dolby Vision"
    "audio/mp4a-latm" -> "AAC"
    "audio/mpeg" -> "MP3"
    "audio/ac3" -> "Dolby Digital"
    "audio/eac3" -> "Dolby Digital Plus"
    "audio/eac3-joc" -> "Dolby Atmos"
    "audio/ac4" -> "Dolby AC-4"
    "audio/true-hd" -> "Dolby TrueHD"
    "audio/vnd.dts", "audio/vnd.dts.hd", "audio/vnd.dts.hd;profile=lbr", "audio/vnd.dts.uhd;profile=p2" -> "DTS"
    else -> mime.substringAfter('/').removePrefix("x-").removePrefix("vnd.").uppercase()
}

fun speakers(channels: Int) = when (channels) { 1 -> "mono"; 2 -> "stereo"; 6 -> "5.1"; 8 -> "7.1"; in 3..Int.MAX_VALUE -> "$channels channels"; else -> "" }

/**
 * What the player says about the picture. [kind] is the HDR format in the video itself, or null for ordinary video.
 * HDR is only claimed when the phone's decoder and screen both carry it.
 */
fun pictureLabel(kind: String?, software: Boolean, screenHdr: Boolean, brightened: Boolean) = when {
    kind == null -> if (brightened) "SDR, brightened" else "SDR"
    software -> "$kind video, shown without HDR"
    !screenHdr -> "$kind video, SDR screen"
    else -> kind
}
