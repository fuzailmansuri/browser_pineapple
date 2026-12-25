package app.pineapple.hdr

import android.content.Context
import android.net.Uri
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.pineapple.core.Stream
import app.pineapple.core.formatName
import app.pineapple.core.isTenBit
import app.pineapple.core.speakers
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import org.mozilla.geckoview.GeckoSession
import java.util.Locale

/**
 * The phone's own decoders come first: they save battery and are the only ones that carry HDR to the screen.
 * The built-in software ones fill in for formats the phone lacks, or go first when [software] is set because the phone's failed.
 */
@OptIn(UnstableApi::class)
internal fun player(context: Context, p: Playable, software: Boolean): ExoPlayer {
    val stream = p.stream
    val http = DefaultHttpDataSource.Factory().setUserAgent(if (p.manifest != null) YouTubeClient.AGENT else GeckoSession.getDefaultUserAgent())
    val source = DefaultDataSource.Factory(context, if (stream == null) http else ResolvingDataSource.Factory(http) { it.withAdditionalHeaders(stream.headersFor(it.uri.host)) })
    val decoders = NextRenderersFactory(context).setEnableDecoderFallback(true)
        .setExtensionRendererMode(if (software) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
    return ExoPlayer.Builder(context, decoders).setMediaSourceFactory(DefaultMediaSourceFactory(source)).setHandleAudioBecomingNoisy(true)
        .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build().apply {
            if (p.manifest != null) setMediaSource(DashMediaSource.Factory(source).createMediaSource(DashManifestParser().parse(Uri.EMPTY, p.manifest.byteInputStream())))
            else setMediaItem(MediaItem.Builder().setUri(stream!!.url).setMimeType(when (stream.kind) { Stream.Kind.HLS -> MimeTypes.APPLICATION_M3U8; Stream.Kind.DASH -> MimeTypes.APPLICATION_MPD; else -> null }).build())
        }
}

/** Whether one of the phone's own decoders can play this. */
@OptIn(UnstableApi::class)
internal fun Format.onPhone(context: Context) = runCatching {
    MediaCodecUtil.getDecoderInfosSoftMatch(MediaCodecSelector.DEFAULT, this, false, false).any { it.isFormatSupported(context, this) }
}.getOrDefault(false)

/** The software decoders come from FFmpeg and name themselves so. */
internal fun isSoftware(decoder: String?) = decoder?.contains("ffmpeg", true) == true

@OptIn(UnstableApi::class)
internal fun isDolbyVision(decoder: String?) = decoder != null && runCatching { MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_DOLBY_VISION, false, false).any { it.name == decoder } }.getOrDefault(false)

@OptIn(UnstableApi::class)
private fun Format.transferHdr() = colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }

/** A site saying it has HDR counts only for versions that could be: ten bits a color, with nothing in the video saying otherwise. */
@OptIn(UnstableApi::class)
internal fun Format.isHdr(claimed: Boolean = false) = transferHdr() || claimed && colorInfo?.colorTransfer.let { it == null || it == Format.NO_VALUE } && isTenBit(codecs)

/** The HDR format in the video itself, or null when it is ordinary. */
@OptIn(UnstableApi::class)
internal fun Format.hdrKind(claimed: Boolean, dolbyVision: Boolean) = when {
    !isHdr(claimed) -> null
    dolbyVision && sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
    colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
    colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG HDR"
    else -> "HDR"
}

internal fun label(f: Format, hdr: Boolean) = when {
    f.height <= 0 -> "${maxOf(1, f.bitrate / 1000)} kbps"
    else -> "${minOf(f.height, f.width.takeIf { it > 0 } ?: f.height)}p" + (if (f.frameRate > 31) "${f.frameRate.toInt()}" else "") + if (f.isHdr(hdr)) " HDR" else if (isTenBit(f.codecs)) " 10-bit" else ""
}

/** "Hindi, Dolby Digital 5.1", from whatever the video says about a sound track. */
@OptIn(UnstableApi::class)
internal fun soundLabel(f: Format): String {
    val language = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).displayName }.orEmpty()
    val name = (f.label ?: f.labels.firstOrNull()?.value).orEmpty()
    val kind = listOf(if (f.sampleMimeType == null) "" else formatName(f.sampleMimeType), speakers(f.channelCount)).filter { it.isNotEmpty() }.joinToString(" ")
    return listOf(language, name.takeIf { !it.equals(language, true) }.orEmpty(), kind).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Sound" }
}

/** What is really being decoded and shown, for the details panel. */
@OptIn(UnstableApi::class)
internal fun details(p: ExoPlayer, picture: String?, sound: String?, kind: String?, screen: String): List<Pair<String, String>> = buildList {
    fun from(decoder: String?) = if (isSoftware(decoder)) "Built-in software decoder" else decoder ?: "Not started"
    p.videoFormat?.let { f ->
        add("Picture" to "${f.width} × ${f.height}" + if (f.frameRate > 0) ", ${Math.round(f.frameRate)} frames a second" else "")
        add("Format" to formatName(f.sampleMimeType) + if (isTenBit(f.codecs) || kind != null) ", 10-bit" else "")
        add("Color" to (kind ?: "Ordinary (SDR)"))
        add("Picture decoder" to from(picture))
        if (f.bitrate > 0) add("Data" to "%.1f Mbps".format(f.bitrate / 1e6))
    }
    p.audioFormat?.let { f ->
        add("Sound" to listOf(formatName(f.sampleMimeType), speakers(f.channelCount), "${f.sampleRate / 1000.0} kHz".replace(".0 ", " ")).filter { it.isNotEmpty() }.joinToString(", "))
        add("Sound decoder" to from(sound))
    }
    p.videoDecoderCounters?.let { it.ensureUpdated(); add("Skipped frames" to "${it.droppedBufferCount} of ${it.droppedBufferCount + it.renderedOutputBufferCount}") }
    add("Loaded ahead" to "${(p.totalBufferedDuration / 1000)} seconds")
    add("This screen" to screen)
}

@Suppress("DEPRECATION")
internal fun screenHdr(display: Display): String = display.hdrCapabilities?.supportedHdrTypes.orEmpty().mapNotNull {
    when (it) { Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"; Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"; Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"; Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"; else -> null }
}.joinToString(", ").ifEmpty { "No HDR" }

private fun IntArray?.orEmpty() = this?.toList() ?: emptyList()
