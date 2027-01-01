package app.pineapple.hdr

import app.pineapple.Transfer
import app.pineapple.Transfers
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.RangedUri
import androidx.media3.exoplayer.dash.manifest.Representation
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import app.pineapple.core.Resume
import app.pineapple.core.Stream
import app.pineapple.core.mediaType
import app.pineapple.core.videoName
import app.pineapple.core.YtFormat
import app.pineapple.core.isTenBit
import org.mozilla.geckoview.GeckoSession
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A stretch of a track: a whole file, or [length] bytes from [offset], possibly encrypted with a key the site hands out openly. */
class Piece(val url: String, val offset: Long = 0, val length: Long = -1, val key: String? = null, val iv: String? = null)

/** One way to save a video. [tracks] looks up the pieces of the picture and, when it is separate, the sound. */
class Choice(val label: String, val height: Int, val hdr: Boolean, val type: String, val headers: (String?) -> Map<String, String>, val tracks: () -> List<List<Piece>>)

@OptIn(UnstableApi::class)
object Saving {
    private const val CHUNK = 8L shl 20

    /** What can be saved. Blocking; throws [IOException] with a message fit to show. */
    fun choices(p: Playable): List<Choice> {
        if (p.formats.isNotEmpty()) return youTube(p)
        val s = p.stream ?: throw IOException("There is nothing to download")
        val uri = Uri.parse(s.url)
        return when (s.kind) {
            Stream.Kind.FILE -> listOf(Choice("Original file", 0, false, "", s::headersFor) { listOf(listOf(Piece(s.url))) })
            Stream.Kind.HLS -> when (val list = hls(s, uri)) {
                is HlsMultivariantPlaylist -> list.variants.sortedByDescending { it.format.height * 10_000_000L + it.format.bitrate }.distinctBy { it.format.height to isTenBit(it.format.codecs) }.map { v ->
                    val sound = list.audios.filter { it.groupId == v.audioGroupId && it.url != null }.let { a -> a.firstOrNull { it.format.selectionFlags and 1 != 0 } ?: a.firstOrNull() }
                    Choice(name(v.format.height, v.format.bitrate, isTenBit(v.format.codecs)), v.format.height, isTenBit(v.format.codecs), "video/mp4", s::headersFor) { listOfNotNull(v.url, sound?.url).map { pieces(hls(s, it) as HlsMediaPlaylist) } }
                }
                is HlsMediaPlaylist -> { pieces(list); listOf(Choice("This video", 0, false, "video/mp4", s::headersFor) { listOf(pieces(list)) }) }
                else -> throw IOException("This stream can't be downloaded")
            }
            Stream.Kind.DASH -> {
                val m = open(s.url, s::headersFor).use { DashManifestParser().parse(uri, it) }
                if (m.dynamic) throw IOException("Live video can't be downloaded")
                if (m.periodCount != 1) throw IOException("This video is split into parts that can't be downloaded")
                val sets = m.getPeriod(0).adaptationSets
                val length = m.getPeriodDurationUs(0)
                val sound = sets.filter { it.type == 1 }.flatMap { it.representations }.maxByOrNull { it.format.bitrate }
                sets.filter { it.type == 2 }.flatMap { it.representations }.sortedByDescending { it.format.height * 10_000_000L + it.format.bitrate }.distinctBy { it.format.height }.map { v ->
                    Choice(name(v.format.height, v.format.bitrate, isTenBit(v.format.codecs)), v.format.height, isTenBit(v.format.codecs), if (v.format.containerMimeType == "video/webm") "video/webm" else "video/mp4", s::headersFor) { listOfNotNull(v, sound).map { pieces(it, length) } }
                }
            }
        }
    }

    private fun name(height: Int, bitrate: Int, tenBit: Boolean) = (if (height > 0) "${height}p" else "${bitrate / 1000} kbps") + if (tenBit) " HDR or 10-bit" else ""

    /** Pairs each picture with the sound its file type can hold. */
    private fun youTube(p: Playable): List<Choice> {
        val headers = { _: String? -> mapOf("User-Agent" to YouTubeClient.AGENT) }
        fun piece(f: YtFormat) = listOf(Piece(f.url, 0, f.size))
        val sound = p.formats.filter { !it.video }
        val opus = sound.filter { it.mime == "audio/webm" }.maxByOrNull { it.bitrate }
        val aac = sound.filter { it.mime == "audio/mp4" }.maxByOrNull { it.bitrate }
        val pictures = p.formats.filter { it.video && (if (it.mime == "video/webm") opus else aac.takeIf { _ -> it.codecs.startsWith("avc1") }) != null }
        return pictures.sortedWith(compareByDescending<YtFormat> { it.height }.thenByDescending { it.hdr }.thenByDescending { it.mime == "video/mp4" }).distinctBy { it.height to it.hdr }.map { f ->
            val webm = f.mime == "video/webm"
            val a = if (webm) opus!! else aac!!
            Choice("${minOf(f.width, f.height)}p${if (f.fps > 31) f.fps else ""}${if (f.hdr) " HDR" else ""}, ${(f.size + a.size) shr 20} MB", minOf(f.width, f.height), f.hdr, f.mime, headers) { listOf(piece(f), piece(a)) }
        } + listOfNotNull(aac?.let { Choice("Sound only, ${it.size shr 20} MB", -1, false, "audio/mp4", headers) { listOf(piece(it)) } })
    }

    /** The choice closest to what is on screen, so one tap saves what is being watched. */
    fun best(all: List<Choice>, height: Int, hdr: Boolean): Choice =
        all.filter { it.height >= 0 }.ifEmpty { all }.minBy { kotlin.math.abs(it.height - height) * 2 + if (it.hdr != hdr) 1 else 0 }

    private fun hls(s: Stream, uri: Uri) = open(uri.toString(), s::headersFor).use { HlsPlaylistParser().parse(uri, it) }

    private fun pieces(list: HlsMediaPlaylist): List<Piece> {
        if (!list.hasEndTag) throw IOException("Live video can't be downloaded")
        if (list.protectionSchemes != null || list.segments.any { it.drmInitData != null }) throw IOException("This video is copy-protected")
        fun piece(s: HlsMediaPlaylist.SegmentBase) = Piece(UriUtil.resolve(list.baseUri, s.url), s.byteRangeOffset, s.byteRangeLength, s.fullSegmentEncryptionKeyUri?.let { UriUtil.resolve(list.baseUri, it) }, s.encryptionIV)
        var start: Any? = null
        return list.segments.filter { !it.hasGapTag }.flatMap { s -> (if (s.initializationSegment != null && s.initializationSegment !== start) listOf(piece(s.initializationSegment!!)) else emptyList<Piece>()).also { start = s.initializationSegment } + piece(s) }
    }

    private fun pieces(r: Representation, periodUs: Long): List<Piece> {
        val base = r.baseUrls[0].url
        fun piece(u: RangedUri) = Piece(u.resolveUriString(base), u.start, u.length)
        // One indexed file is simply fetched whole.
        val index = r.index?.takeIf { r.indexUri == null && it.getSegmentUrl(it.firstSegmentNum).resolveUriString(base) != r.initializationUri?.resolveUriString(base) } ?: return listOf(Piece(base))
        return listOfNotNull(r.initializationUri).map(::piece) + (index.firstSegmentNum until index.firstSegmentNum + index.getSegmentCount(periodUs)).map { piece(index.getSegmentUrl(it)) }
    }

    fun open(url: String, headers: (String?) -> Map<String, String>, from: Long = 0, length: Long = -1): InputStream {
        val u = URL(url)
        val c = u.openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        val h = headers(u.host)
        if (h.keys.none { it.equals("User-Agent", true) }) c.setRequestProperty("User-Agent", GeckoSession.getDefaultUserAgent())
        h.forEach(c::setRequestProperty)
        val ranged = from > 0 || length > 0
        if (ranged) c.setRequestProperty("Range", "bytes=$from-" + if (length > 0) "${from + length - 1}" else "")
        if (c.responseCode !in 200..299) {
            val code = c.responseCode; c.disconnect()
            throw IOException(Resume.words(Resume.judge(0, code, null, null, null, -1, null, ""), code))
        }
        if (ranged && c.responseCode != 206) { c.disconnect(); throw IOException("The site doesn't allow downloading parts of a file") }
        total.set(c.contentLengthLong)
        return c.inputStream
    }

    private val total = ThreadLocal<Long>()

    /** Joins a track's pieces into [out]. [step] gets the finished share and throws to cancel. */
    fun fetch(track: List<Piece>, headers: (String?) -> Map<String, String>, out: OutputStream, step: (Float) -> Unit) {
        val keys = HashMap<String, ByteArray>()
        track.forEachIndexed { i, p ->
            fun share(f: Float) = step((i + f) / track.size)
            if (p.key != null) {
                val key = keys.getOrPut(p.key) { retry { open(p.key, headers).use { it.readBytes() } } }
                val iv = BigInteger(p.iv!!.removePrefix("0x").removePrefix("0X"), 16).toByteArray().takeLast(16).toByteArray()
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(16 - iv.size) + iv)) }
                out.write(cipher.doFinal(retry { open(p.url, headers, p.offset, p.length).use { it.readBytes() } }))
                share(1f)
            } else if (p.length > CHUNK) {
                // Sites slow down one long request; short ones also resume after a dropped connection.
                var at = 0L
                while (at < p.length) {
                    val n = minOf(CHUNK, p.length - at)
                    out.write(retry { open(p.url, headers, p.offset + at, n).use { it.readBytes() } }.also { if (it.size.toLong() != n) throw IOException("The site sent an incomplete file") })
                    at += n; share(at.toFloat() / p.length)
                }
            } else if (track.size > 1) { out.write(retry { open(p.url, headers, p.offset, p.length).use { it.readBytes() } }); share(1f) }
            else open(p.url, headers, p.offset, p.length).use { input ->
                val size = total.get() ?: -1
                val buffer = ByteArray(1 shl 16)
                var done = 0L
                while (true) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n); done += n; share(if (size > 0) (done.toFloat() / size).coerceAtMost(1f) else 0f) }
                if (size > 0 && done != size) throw IOException("The connection dropped before the end")
            }
        }
    }

    private fun <T> retry(work: () -> T): T {
        for (n in 1..3) try { return work() } catch (e: IOException) { if (n == 3) throw e; Thread.sleep(700L * n) }
        error("unreachable")
    }

    /** Copies picture and sound, unchanged, into one file. Nothing is re-encoded, so HDR and quality stay as they were. */
    fun join(inputs: List<File>, out: java.io.FileDescriptor, webm: Boolean) {
        class In(val x: MediaExtractor, val track: Int)
        val open = ArrayList<MediaExtractor>()
        val muxer = MediaMuxer(out, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            var size = 1 shl 20
            val sources = inputs.flatMapIndexed { n, file ->
                val count = MediaExtractor().run { setDataSource(file.path); trackCount.also { release() } }
                (0 until count).mapNotNull { t ->
                    val x = MediaExtractor().also { open.add(it); it.setDataSource(file.path) }
                    val f = x.getTrackFormat(t)
                    val kind = f.getString(MediaFormat.KEY_MIME).orEmpty().substringBefore('/')
                    if (kind != "video" && kind != "audio" || inputs.size > 1 && kind != (if (n == 0) "video" else "audio")) return@mapNotNull null
                    if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) size = maxOf(size, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)) else if (kind == "video") size = maxOf(size, 8 shl 20)
                    x.selectTrack(t)
                    In(x, muxer.addTrack(f))
                }
            }
            if (sources.isEmpty()) throw IOException("Nothing playable was downloaded")
            muxer.start()
            val buffer = ByteBuffer.allocateDirect(size)
            val info = MediaCodec.BufferInfo()
            val first = sources.minOf { it.x.sampleTime.coerceAtLeast(0) }
            while (true) {
                val s = sources.filter { it.x.sampleTime >= 0 }.minByOrNull { it.x.sampleTime } ?: break
                val n = s.x.readSampleData(buffer, 0)
                if (n < 0) break
                info.set(0, n, s.x.sampleTime - first, if (s.x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(s.track, buffer, info)
                s.x.advance()
            }
            muxer.stop()
        } finally { open.forEach { it.release() }; muxer.release() }
    }
}

/** Saves a video in the background. Picture and sound are fetched, then joined unchanged. */
fun saveVideo(context: Context, title: String, choice: Choice, private: Boolean = Transfers.inPrivate(context)) {
    val app = context.applicationContext
    // A ready-made file is fetched as it is, so it can pause and continue like any download.
    val own = if (choice.type.isEmpty()) runCatching { choice.tracks()[0][0].url }.getOrNull() else null
    if (own != null && own.startsWith("http", true)) return Transfers.fetch(app, videoName(title, own, ""), own, choice.headers, private)
    Transfers.start(app, Transfer(title) { t ->
        val temp = File(app.externalCacheDir ?: app.cacheDir, "saving-" + System.nanoTime()).apply { mkdirs() }
        try {
            val tracks = choice.tracks()
            // Sound is a small part of the whole, so weigh tracks by their real sizes when known.
            val weights = tracks.map { p -> p.sumOf { maxOf(it.length, 0) }.toFloat() }.let { w -> if (w.all { it > 0 }) w.map { it / w.sum() } else tracks.map { 1f / tracks.size } }
            val files = tracks.mapIndexed { i, track ->
                val before = weights.take(i).sum()
                File(temp, "$i").also { f -> f.outputStream().buffered(1 shl 18).use { o -> Saving.fetch(track, choice.headers, o) { t.step((before + it * weights[i]).coerceAtMost(0.99f)) } } }
            }
            val whole = choice.type.isEmpty() || choice.type.startsWith("audio")
            val name = videoName(title, tracks[0][0].url, choice.type, if (choice.type.isEmpty()) head(files[0]) else null)
            val type = choice.type.ifEmpty { mediaType(name) ?: "video/mp4" }
            Transfers.save(app, name, type, private) { uri ->
                if (whole) app.contentResolver.openOutputStream(uri)!!.use { o -> files[0].inputStream().use { it.copyTo(o, 1 shl 18) } }
                else app.contentResolver.openFileDescriptor(uri, "rw")!!.use { Saving.join(files, it.fileDescriptor, type == "video/webm") }
            }
        } finally { temp.deleteRecursively() }
    }.also { it.again = true; it.private = private })
}

private fun head(f: File) = ByteArray(4096).let { b -> f.inputStream().use { b.copyOf(it.read(b).coerceAtLeast(0)) } }
