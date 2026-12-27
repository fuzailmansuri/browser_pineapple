package app.pineapple.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** What moves while someone speaks. The dots are Hex's. */
enum class Wave(val label: String) { DOTS("Dots"), CURVES("Wave"), BARS("Bars"), GLOW("Glow") }

/** How the app answers to a finger and to a voice. */
object Feel {
    private var prefs: SharedPreferences? = null
    var light by mutableStateOf(true); private set
    var wave by mutableStateOf(Wave.DOTS); private set
    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("feel", Context.MODE_PRIVATE); prefs = p
        light = p.getBoolean("light", true); wave = Wave.entries.find { it.name == p.getString("wave", null) } ?: Wave.DOTS
    }
    fun chooseLight(on: Boolean) { light = on; prefs?.edit()?.putBoolean("light", on)?.apply() }
    fun chooseWave(w: Wave) { wave = w; prefs?.edit()?.putString("wave", w.name)?.apply() }
}

/** The voice in the look that was chosen. */
@Composable
fun VoiceWave(level: () -> Float, beat: () -> Int, color: Color, modifier: Modifier = Modifier, wave: Wave = Feel.wave) {
    if (wave == Wave.DOTS) { DotWave(level, beat, color, modifier); return }
    val levels = remember { FloatArray(64) }; var tick by remember { mutableIntStateOf(0) }; val at = beat()
    LaunchedEffect(at) { levels.copyInto(levels, 0, 1, levels.size); levels[levels.lastIndex] = level().coerceIn(0f, 1f); tick++ }
    val held = remember { floatArrayOf(0f) }; val t = drift(level, held, wave != Wave.BARS, 0)
    val lights = LocalShine.current.lights
    Canvas(modifier) { tick; wave(lights, wave, levels, held[0], t()) }
}

/** [levels] are the latest ones, [loud] is how loud it is now, both 0 to 1. [t] is in seconds. */
private fun DrawScope.wave(lights: List<Color>, wave: Wave, levels: FloatArray, loud: Float, t: Float) {
    val w = size.width; val h = size.height; val mid = h / 2
    when (wave) {
        Wave.CURVES -> lights.forEachIndexed { i, color ->
            val path = Path(); val high = h * 0.44f * (0.12f + 0.88f * loud) * (1f - 0.17f * i); val turns = 1.6f + 0.45f * i; val pace = 3.2f + 0.7f * i
            for (n in 0..60) { val x = n / 60f; val y = mid + sin(x * turns * 2 * PI.toFloat() - t * pace + i * 1.3f) * high * sin(x * PI.toFloat()); if (n == 0) path.moveTo(0f, y) else path.lineTo(x * w, y) }
            drawPath(path, color, 0.9f, Stroke(2.2f.dp.toPx(), cap = StrokeCap.Round))
        }
        Wave.BARS -> {
            val step = 6.dp.toPx(); val thick = 3.dp.toPx(); val all = (w / step).toInt().coerceIn(1, levels.size); val left = (w - all * step + step - thick) / 2; val fill = Brush.horizontalGradient(lights, 0f, w)
            for (n in 0 until all) { val tall = maxOf(thick, h * 0.82f * levels[levels.size - all + n]); drawRoundRect(fill, Offset(left + n * step, mid - tall / 2), Size(thick, tall), CornerRadius(thick / 2)) }
        }
        else -> lights.forEachIndexed { i, color ->
            val c = Offset(w * (0.2f + 0.2f * i + 0.07f * sin(t * (0.9f + 0.2f * i) + i * 2f)), mid); val r = h * (0.42f + 0.5f * loud) * (1f + 0.1f * sin(t * 1.7f + i)); val a = 0.5f + 0.45f * loud
            scale(2.6f, 1f, c) { drawCircle(Brush.radialGradient(0f to color.copy(alpha = a), 0.4f to color.copy(alpha = a * 0.6f), 0.75f to color.copy(alpha = a * 0.15f), 1f to color.copy(alpha = 0f), center = c, radius = r), r, c) }
        }
    }
}

/** The settings for all of this. */
@Composable
fun FeelRows() = Group("Touch and voice") {
    Line("Light where I touch", "The glow comes to your finger", trailing = { Switch(Feel.light, Feel::chooseLight) })
    Segment {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Text("While I speak", style = MaterialTheme.typography.bodyLarge)
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { Wave.entries.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { Sample(it, Modifier.weight(1f)) } } } }
        }
    }
}

/** Each look, shown with a voice that isn't there. */
@Composable
private fun Sample(wave: Wave, modifier: Modifier) {
    val on = Feel.wave == wave; val shape = RoundedCornerShape(18.dp); val s = MaterialTheme.colorScheme
    val levels = remember { FloatArray(64) { voice(it * 0.31f) } }; val held = remember { floatArrayOf(0f) }; val t = drift({ 0f }, held, true, 34); val lights = LocalShine.current.lights
    Column(modifier.clip(shape).background(s.surfaceContainerHigh.copy(alpha = 0.6f)).border(if (on) 2.dp else 1.dp, if (on) s.primary else s.outlineVariant.copy(alpha = 0.6f), shape).selectable(on, role = Role.RadioButton) { Feel.chooseWave(wave) }.padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(34.dp)) { val now = t()
            if (wave == Wave.DOTS) dots(levels, 0, s.onSurface) else wave(lights, wave, FloatArray(64) { levels[(it + (now * 12).toInt()) % 64] }, 0.35f + 0.4f * voice(now), now) }
        Text(wave.label, style = MaterialTheme.typography.labelLarge, color = if (on) s.onSurface else s.onSurfaceVariant)
    }
}
private fun voice(t: Float) = (0.45f + 0.35f * sin(t * 2.1f) + 0.2f * sin(t * 5.3f + 1f)).coerceIn(0.05f, 1f)
