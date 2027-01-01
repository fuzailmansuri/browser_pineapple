package app.pineapple.core

private val MEDIA = mapOf("mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime", "avi" to "video/x-msvideo", "ts" to "video/mp2t", "flv" to "video/x-flv", "3gp" to "video/3gpp", "m4a" to "audio/mp4", "mp3" to "audio/mpeg")

/**
 * The name of a saved video. [type] is set when we made the file ourselves; a ready-made one keeps the ending its
 * address or its first bytes [head] say. May come back without an ending when neither tells.
 */
fun videoName(title: String, url: String, type: String, head: ByteArray? = null): String {
    val path = url.substringBefore('?').substringBefore('#')
    val fromUrl = Names.ending(path.substringAfter("://").substringAfter('/', "")).takeIf { it in MEDIA }
    val ending = when (type) {
        "" -> fromUrl ?: head?.let(Names::look)?.takeIf { it in MEDIA }
        "video/webm" -> "webm"
        "audio/mp4" -> "m4a"
        else -> "mp4"
    }
    var base = title.trim()
    // A title that is a file name already must not get a second ending.
    if (Names.ending(base) in MEDIA) base = base.substringBeforeLast('.')
    if (base.isEmpty()) base = path.trimEnd('/').substringAfterLast('/').substringBeforeLast('.').ifEmpty { "Video" }
    base = base.take(90).trim()
    return if (ending == null) base else "$base.$ending"
}

fun mediaType(name: String): String? = MEDIA[Names.ending(name)]

/** A name the phone's storage accepts: no path characters, and short enough in bytes, keeping the ending. */
fun fileName(name: String, most: Int = 180): String {
    val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trim('.').trim().ifEmpty { "Download" }
    if (clean.toByteArray().size <= most) return clean
    val end = Names.ending(clean).let { if (it.isEmpty()) "" else clean.substring(clean.length - it.length - 1) }
    var base = clean.removeSuffix(end)
    while (base.isNotEmpty() && (base + end).toByteArray().size > most) base = base.dropLast(if (base.length > 1 && base.last().isLowSurrogate()) 2 else 1)
    return base.trim().ifEmpty { "Download" } + end
}
