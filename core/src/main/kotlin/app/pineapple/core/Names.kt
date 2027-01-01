package app.pineapple.core

import java.net.URLDecoder
import java.nio.charset.Charset

/** What a downloaded file is called. Android's own helper turns a zip that is sent as "some bytes" into a .bin, so the name decides here, not the type. */
object Names {
    private val GENERIC = setOf("", "application/octet-stream", "binary/octet-stream", "application/force-download", "application/x-download", "application/download", "application/x-octet-stream", "application/unknown", "*/*")
    /** Endings of the page that hands a file out, not of the file. */
    private val PAGES = setOf("php", "asp", "aspx", "jsp", "cgi", "do", "ashx", "pl")
    private val ENDING = Regex("""\.([A-Za-z0-9]{1,10})$""")

    fun generic(type: String) = type.lowercase() in GENERIC

    /** The ending of [name] in small letters, or "". A number is a version, as in "tool-1.2", and no ending; "7z" and "mp3" are. */
    fun ending(name: String) = ENDING.find(name)?.groupValues?.get(1)?.lowercase()?.takeIf { e -> e.any(Char::isLetter) }.orEmpty()

    /** [endingFor] says which ending a type has, or null. May have no ending, if neither the server nor the address tells: then [look] can. */
    fun of(url: String, disposition: String?, type: String, endingFor: (String) -> String?): String {
        val said = said(disposition)
        if (said != null && ending(said).isNotEmpty()) return said
        val known = if (generic(type)) null else endingFor(type.lowercase())
        val name = said ?: last(url)?.let { n -> if (known != null && ending(n) in PAGES && !type.startsWith("text/html", true)) n.substringBeforeLast('.') else n } ?: "Download"
        return if (ending(name).isEmpty() && known != null) "$name.$known" else name
    }

    /** The name in a Content-Disposition header. The one that says its character set wins. */
    fun said(header: String?): String? {
        if (header == null) return null
        val wide = Regex("""filename\*\s*=\s*"?([^'";]*)'[^']*'([^";]+)""", RegexOption.IGNORE_CASE).find(header)?.let { m -> runCatching { decode(m.groupValues[2], Charset.forName(m.groupValues[1].trim().ifEmpty { "UTF-8" })) }.getOrNull() }
        val plain by lazy { Regex("""filename\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^;]+))""", RegexOption.IGNORE_CASE).find(header)?.let { m -> m.groupValues[1].replace(Regex("""\\(.)"""), "$1").ifEmpty { m.groupValues[2] } }?.let { if (Regex("%[0-9A-Fa-f]{2}").containsMatchIn(it)) decode(it) else it } }
        return (wide ?: plain)?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()?.trim('.')?.ifEmpty { null }
    }

    private fun last(url: String): String? {
        if (!url.startsWith("http", true)) return null
        val path = url.substringAfter("://").substringBefore('#').substringBefore('?')
        return path.substringAfter('/', "").trimEnd('/').substringAfterLast('/').let { decode(it) }.substringAfterLast('/').trim().trim('.').ifEmpty { null }
    }

    private fun decode(s: String, set: Charset = Charsets.UTF_8) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), set.name()) }.getOrDefault(s)

    /** The ending of a file by how it begins, or null. */
    fun look(head: ByteArray): String? {
        fun at(i: Int, s: String) = head.size >= i + s.length && s.indices.all { head[i + it] == s[it].code.toByte() }
        val text by lazy { String(head, Charsets.ISO_8859_1) }
        return when {
            at(0, "PK\u0003\u0004") -> when {
                "AndroidManifest.xml" in text || "META-INF/com/android" in text -> "apk"
                "mimetypeapplication/epub+zip" in text -> "epub"
                "[Content_Types].xml" in text -> if ("word/" in text) "docx" else if ("xl/" in text) "xlsx" else if ("ppt/" in text) "pptx" else "zip"
                else -> "zip"
            }
            at(0, "%PDF-") -> "pdf"
            at(0, "Rar!\u001a\u0007") -> "rar"
            at(0, "7z\u00bc\u00af\u0027\u001c") -> "7z"
            at(0, "\u001f\u008b") -> "gz"
            at(0, "\u00fd7zXZ") -> "xz"
            at(0, "\u0089PNG") -> "png"
            at(0, "\u00ff\u00d8\u00ff") -> "jpg"
            at(0, "GIF8") -> "gif"
            at(0, "RIFF") && at(8, "WEBP") -> "webp"
            at(4, "ftyp") -> if (at(8, "M4A")) "m4a" else "mp4"
            at(0, "ID3") -> "mp3"
            at(0, "\u001aE\u00df\u00a3") -> if ("webm" in text) "webm" else "mkv"
            else -> null
        }
    }
}
