package app.pineapple.hdr

import androidx.compose.foundation.layout.fillMaxWidth
import app.pineapple.ui.Glyphs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import app.pineapple.ui.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.TrackSelectionOverride
import app.pineapple.core.CaptionLine
import app.pineapple.ui.Group
import app.pineapple.ui.IconButton
import app.pineapple.ui.Line

/** One selectable picture quality, sound track or caption language. */
internal class Track(val label: String, val override: TrackSelectionOverride?)

/** Everything the viewer can choose while watching. */
internal class Options {
    var qualities by mutableStateOf(emptyList<Track>())
    var quality by mutableStateOf<String?>(null)
    var sounds by mutableStateOf(emptyList<Track>())
    var sound by mutableStateOf<String?>(null)
    var louder by mutableIntStateOf(0)
    var listen by mutableStateOf(false)
    var captions by mutableStateOf(emptyList<Track>())
    var caption by mutableStateOf<String?>(null)
    var file by mutableStateOf<String?>(null)
    var lines by mutableStateOf(emptyList<CaptionLine>())
    var delay by mutableLongStateOf(0)
    var size by mutableIntStateOf(1)
    var speed by mutableFloatStateOf(1f)
    var repeat by mutableStateOf(false)
    var partFrom by mutableStateOf<Long?>(null)
    var part by mutableStateOf<LongRange?>(null)
    var fill by mutableStateOf(false)
    var boost by mutableStateOf(false)
    var softer by mutableIntStateOf(0)
    var sleep by mutableIntStateOf(0)
    var skipping by mutableStateOf(true)
    var details by mutableStateOf(emptyList<Pair<String, String>>())
}

/** What this video and phone allow. */
internal class Abilities(val brighten: Boolean = false, val softer: Boolean = false, val picture: Boolean = true, val save: Boolean = true, val skips: Boolean = false, val hdr: Boolean = false)

internal interface Actions {
    fun quality(t: Track?) {}
    fun sound(t: Track?) {}
    fun caption(t: Track?) {}
    fun openCaptions() {}
    fun part() {}
    fun turn() {}
    fun picture() {}
    fun save() {}
    fun sleep(minutes: Int) {}
    fun skipping(on: Boolean) {}
    fun size(n: Int) {}
    fun go(to: Panel) {}
}

@Composable
private fun Next() = Icon(Glyphs.Next, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** [onBack] only where there is a panel to go back to. */
@Composable
internal fun Titled(title: String, onBack: (() -> Unit)? = null) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (onBack != null) IconButton(onBack) { Icon(Glyphs.Return, "Back to player settings") }
    Text(title, Modifier.padding(start = if (onBack == null) 16.dp else 4.dp, top = if (onBack == null) 8.dp else 0.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun SpeedOptions(o: Options) { Titled("Speed"); ChipGroup("Now ${speedName(o.speed)}", SPEEDS, o.speed, ::speedName) { o.speed = it } }
internal fun speedName(s: Float) = "${s}x".replace(".0x", "x")
private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

@Composable
internal fun ColumnScope.QualityOptions(o: Options, act: Actions) {
    Titled("Quality")
    val now = o.qualities.find { it.label == o.quality }
    Group(footer = "Automatic follows your connection.") { (listOf<Track?>(null) + o.qualities).forEach { q -> Line(q?.label ?: "Automatic", onClick = { act.quality(q) }, on = q == now) { if (q == now) Icon(Glyphs.Check, "Selected") } } }
}

@Composable
internal fun MainOptions(o: Options, can: Abilities, act: Actions) {
    Titled("Player settings")
    Group("Repeat") {
        Line("Whole video", trailing = { Switch(o.repeat, { o.repeat = it }) })
        val part = o.part
        val from = o.partFrom
        Line(
            when { part != null -> "Stop repeating the part"; from != null -> "End the part here"; else -> "Start a part here" },
            when { part != null -> "${clock(part.first)} to ${clock(part.last)}"; from != null -> "Starts at ${clock(from)}"; else -> "For a song, a move or a sentence" }, act::part,
        )
    }
    if (can.brighten || can.picture) Group("Picture") {
        if (can.brighten) Line("Brighten highlights", "An effect for ordinary video, not real HDR", trailing = { Switch(o.boost, { o.boost = it }) })
        if (can.picture) Line("Save this picture", if (can.hdr) "In ordinary color, without HDR" else null, act::picture)
    }
    if (can.softer) ChipGroup("HDR highlights", listOf(0, 1, 2), o.softer, { listOf("Full", "Softer", "Softest")[it] }) { o.softer = it }
    ChipGroup("Sleep timer", listOf(0, 15, 30, 60), o.sleep, { if (it == 0) "Off" else "$it min" }, act::sleep)
    Group("This video") {
        if (can.save) Line("Download in another quality", "Or only the sound", act::save)
        if (can.skips) Line("Skip sponsors", "Uses SponsorBlock's community marks. It gets a short code shared by many videos, not the video itself.", trailing = { Switch(o.skipping, act::skipping) })
        Line("Video details", "Format, decoder and skipped frames", { act.go(Panel.Details) }) { Next() }
    }
}

@Composable
internal fun ColumnScope.CaptionOptions(o: Options, act: Actions) {
    Titled("Captions")
    if (o.captions.isNotEmpty()) ChipGroup("In this video", listOf<Track?>(null) + o.captions, o.captions.find { it.label == o.caption }, { it?.label ?: "Off" }, act::caption)
    Group(footer = "SRT, WebVTT and ASS files work.") {
        Line(if (o.file == null) "Open a caption file" else "Open another file", o.file, act::openCaptions)
        if (o.file != null) Line("Remove the file", onClick = { o.file = null; o.lines = emptyList(); o.delay = 0 })
    }
    if (o.file != null) Group("Timing") {
        Line("Show earlier", "By half a second", { o.delay -= 500 })
        Line("Show later", "By half a second", { o.delay += 500 })
        if (o.delay != 0L) Line("Back to the file's timing", "Now ${kotlin.math.abs(o.delay) / 1000.0} seconds ${if (o.delay < 0) "earlier" else "later"}", { o.delay = 0 })
    }
    ChipGroup("Text size", listOf(0, 1, 2), o.size, { listOf("Small", "Medium", "Large")[it] }, act::size)
}

@Composable
internal fun ColumnScope.SoundOptions(o: Options, act: Actions) {
    Titled("Sound")
    if (o.sounds.size > 1) ChipGroup("Track", listOf<Track?>(null) + o.sounds, o.sounds.find { it.label == o.sound }, { it?.label ?: "Original" }, act::sound)
    ChipGroup("Loudness", listOf(0, 1, 2), o.louder, { listOf("Normal", "Louder", "Loudest")[it] }) { o.louder = it }
    Group { Line("Play in background", "Only the sound, with the screen off or in another app", trailing = { Switch(o.listen, { o.listen = it }) }) }
}

@Composable
internal fun ColumnScope.Details(o: Options, act: Actions) {
    Titled("Video details") { act.go(Panel.More) }
    Group { o.details.forEach { (name, value) -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp)) {
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    } } }
}

/** A made-up video's choices, for the screenshot tests. */
internal fun sampleOptions() = Options().apply {
    qualities = listOf("2160p60 HDR", "1440p60 HDR", "1080p60 HDR").map { Track(it, null) }
    sounds = listOf("English, Dolby Digital Plus 5.1", "Hindi, AAC stereo").map { Track(it, null) }
    captions = listOf("English", "Hindi").map { Track(it, null) }
    file = "Costa Rica.srt"; delay = -500; partFrom = 83_000
    details = listOf("Picture" to "3840 × 2160, 60 frames a second", "Format" to "AV1, 10-bit", "Color" to "HDR10", "Picture decoder" to "c2.qti.av1.decoder", "Sound" to "Dolby Digital Plus, 5.1, 48 kHz", "Sound decoder" to "Built-in software decoder", "Skipped frames" to "2 of 4980", "This screen" to "HDR10, HLG, HDR10+")
}
