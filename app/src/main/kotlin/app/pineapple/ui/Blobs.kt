package app.pineapple.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.sin

/** One soft light: its color, where it rests, how far and how fast it drifts. */
private class Blob(val color: Color, val x: Float, val reach: Float, val pace: Float, val turn: Float, val size: Float)
private val BLOBS = listOf(
    Blob(LIGHTS[1], 0.5f, 0.2f, 0.7f, 2.1f, 1.05f), Blob(LIGHTS[0], 0.16f, 0.16f, 0.9f, 0f, 1.1f),
    Blob(LIGHTS[2], 0.84f, 0.15f, 1.1f, 4f, 1.05f), Blob(LIGHTS[3], 0.64f, 0.24f, 0.55f, 5.2f, 0.66f), Blob(Color(0xFFFFB07A), 0.34f, 0.18f, 0.45f, 3.3f, 0.4f),
)
/** Falls off like real light, so no ring shows where a color ends. */
private fun light(c: Color, a: Float): Array<Pair<Float, Color>> { val core = androidx.compose.ui.graphics.lerp(c, Color.White, 0.22f)
    return arrayOf(0f to core.copy(alpha = a), 0.2f to c.copy(alpha = a * 0.86f), 0.4f to c.copy(alpha = a * 0.55f), 0.6f to c.copy(alpha = a * 0.26f), 0.8f to c.copy(alpha = a * 0.08f), 1f to c.copy(alpha = 0f)) }

/** The lights along the bottom edge. [t] is in seconds; [loud], 0 to 1, makes them swell. */
fun DrawScope.blobs(t: Float, loud: Float, strength: Float) {
    if (size.width <= 0f || size.height <= 0f) return
    for (b in BLOBS) {
        val x = size.width * (b.x + b.reach * sin(t * b.pace + b.turn)); val r = size.width * 0.34f * b.size * (1f + 0.35f * loud)
        val tall = minOf(size.height, 190.dp.toPx()) * (0.72f + 0.1f * sin(t * b.pace * 0.8f + b.turn * 2) + 0.3f * loud) / r
        val c = Offset(x, size.height * 1.02f); val a = strength * (0.62f + 0.38f * loud)
        scale(1f, tall, c) { drawCircle(Brush.radialGradient(*light(b.color, a), center = c, radius = r), r, c) }
    }
}

/** Colors that drift behind while something listens or works, and swell with the voice. They stand still if the phone's animations are off. */
@Composable
fun Modifier.blobs(level: () -> Float = { 0f }, strength: Float = 1f): Modifier { val held = remember { floatArrayOf(0f) }; val t = drift(level, held, true, 0); val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, tween(420)) }
    return drawBehind { blobs(t(), held[0], strength * come.value) }
}

/** Time for the lights, in seconds. [rest] is how many milliseconds to wait between two steps, for what is on screen all the time. */
@Composable
private fun drift(level: () -> Float, held: FloatArray, moving: Boolean, rest: Long): () -> Float {
    val loud by rememberUpdatedState(level); val t = remember { mutableFloatStateOf(1.5f) }
    LaunchedEffect(moving) {
        if (!moving || !android.animation.ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        var before = withInfiniteAnimationFrameNanos { it }
        while (true) {
            // Comes round after a long time without a jump: every pace makes whole turns in it.
            withInfiniteAnimationFrameNanos { now -> held[0] += (loud().coerceIn(0f, 1f) - held[0]) * 0.14f; t.floatValue = (t.floatValue + minOf(now - before, 100_000_000L) / 1e9f) % (200 * PI.toFloat()); before = now }
            if (rest > 0) delay(rest)
        }
    }
    return { t.floatValue }
}

private val RIM = (LIGHTS + LIGHTS[0]).map { it.copy(alpha = 0.78f) }

/** For a search bar, over its own fill: the same colors, always there and slowly passing, with a rim of them. About 20 steps a second in a layer of their own, so that it costs the phone little. */
@Composable
fun Modifier.tide(moving: Boolean = true, round: Float = 100f, strength: Float = 0.34f): Modifier {
    val held = remember { floatArrayOf(0f) }; val t = drift({ 0f }, held, moving, 34)
    return graphicsLayer().drawBehind {
        blobs(t(), 0f, strength)
        val w = 1.4f.dp.toPx(); val at = size.width * 2 * (t() / 14f % 1f)
        drawRoundRect(Brush.linearGradient(RIM, Offset(at, 0f), Offset(at + size.width * 2, 0f), TileMode.Repeated), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(minOf(round.dp.toPx(), size.height / 2)), style = Stroke(w))
    }
}

