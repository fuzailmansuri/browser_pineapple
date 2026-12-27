package app.pineapple.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// What is on screen while the microphone is open. The wave, its colors, sizes and timing are Hex's (github.com/anomalyco/hex, MIT):
// DotScopeView, StripView and VoiceBarView, drawn here with Compose.

/** Hex's own colors: a calm gray whatever the theme. */
internal class HexInk(dark: Boolean) {
    val well = if (dark) Color(0xB3141B30) else Color(0xCCFFFFFF)
    val ink = if (dark) Color(0xFFF5F6F7) else Color(0xFF191C20)
    val quiet = if (dark) Color(0xFFAEB3BC) else Color(0xFF575E68)
    val key = if (dark) Color(0xE6F8F9FC) else Color(0xFF121317)
    val onKey = if (dark) Color(0xFF121317) else Color.White
    val modifier = if (dark) Color(0x40FFFFFF) else Color(0xB3FFFFFF)
}

@Composable
internal fun hexInk() = MaterialTheme.colorScheme.surface.luminance().let { l -> remember(l < 0.4f) { HexInk(l < 0.4f) } }

/** The latest levels as dots, scrolling from right to left. [beat] goes up with every new level. */
@Composable
fun DotWave(level: () -> Float, beat: () -> Int, color: Color, modifier: Modifier = Modifier) {
    val levels = remember { FloatArray(66) }
    var tick by remember { mutableIntStateOf(0) }
    val at = beat()
    LaunchedEffect(at) { levels.copyInto(levels, 0, 1, levels.size); levels[levels.lastIndex] = level().coerceIn(0f, 1f); tick++ }
    Canvas(modifier) { dots(levels, tick, color) }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.dots(levels: FloatArray, t: Int, color: Color) {
    val step = 5.dp.toPx(); val columns = (size.width / step).toInt().coerceAtLeast(1); val radius = 0.95f.dp.toPx()
    for (x in 0 until columns) {
        val l = levels[(x * levels.size / columns).coerceAtMost(levels.lastIndex)]
        val wave = l * kotlin.math.sin((x + t) * .55f) * 2.65f
        for (y in -3..3) drawCircle(color, radius, Offset((x + .5f) * size.width / columns, size.height / 2f + y * step * .72f), (26 + 220 * (1f - abs(y - wave)).coerceIn(0f, 1f)) / 255f)
    }
}

/** Android's DecelerateInterpolator. */
private val Slowing = Easing { 1 - (1 - it) * (1 - it) }

/** The well grows out of the key that was tapped. ✕ throws the words away, ✓ finishes, and turns while they are written down. */
@Composable
fun VoiceStrip(level: () -> Float, beat: () -> Int, writing: Boolean, onCancel: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val hex = hexInk()
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, tween(240, easing = Slowing)) }
    Row(modifier.height(52.dp).clip(CircleShape).blobs(level).padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(34.dp).drawWithContent { clipRect(left = size.width * (1 - grown.value)) { this@drawWithContent.drawContent() } }.clip(CircleShape).background(hex.well).semantics { contentDescription = if (writing) "Writing it down" else "Recording"; liveRegion = LiveRegionMode.Polite }) {
            VoiceWave(level, beat, hex.ink, Modifier.fillMaxSize().padding(horizontal = 10.dp))
        }
        Round(Glyphs.Close, "Throw it away", hex.modifier, hex.ink, Modifier.graphicsLayer { alpha = grown.value }, onCancel)
        if (writing) Box(Modifier.size(48.dp), Alignment.Center) { Box(Modifier.size(34.dp).clip(CircleShape).background(hex.key)); CircularProgressIndicator(Modifier.size(18.dp), hex.onKey, 2.dp, Color.Transparent) }
        else Round(Glyphs.Check, "Finish speaking", hex.key, hex.onKey, Modifier, onDone)
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, fill: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(fill))
        Icon(icon, label, Modifier.size(19.dp), ink)
    }

/** The same well with a word in front, for listening that goes on by itself. */
@Composable
fun VoiceWell(label: String, level: () -> Float, beat: () -> Int, waving: Boolean, modifier: Modifier = Modifier) {
    val hex = hexInk()
    Row(modifier.height(34.dp).clip(CircleShape).blobs(level).background(hex.well), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.padding(start = 12.dp, end = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = hex.quiet, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Box(Modifier.weight(1f).height(34.dp).padding(end = 8.dp)) { if (waving) VoiceWave(level, beat, hex.ink, Modifier.fillMaxSize()) }
    }
}
