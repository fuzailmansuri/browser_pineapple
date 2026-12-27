package app.pineapple.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/** How far the opening has played, 0 to 1. Read it only while drawing. */
val LocalIntro = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }
const val INTRO_MS = 620
private val Out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Rises into place as part number [order] of the opening. Touch works throughout. */
@Composable
fun Modifier.enter(order: Int): Modifier {
    val intro = LocalIntro.current
    return graphicsLayer {
        val t = Out.transform(((intro.value - 0.12f - order * 0.07f) / 0.5f).coerceIn(0f, 1f))
        alpha = t
        translationY = (1 - t) * 56.dp.toPx()
    }
}

/** The home backdrop: the space's color, warmer at the top, with the logo's diamonds. While opening they spread out from the fruit. */
fun DrawScope.backdrop(frame: Color, glow: Color, intro: Float, sky: Boolean = false) {
    if (sky) { paintSky(frame.luminance() < 0.4f); if (intro >= 1f) return }
    else drawRect(Brush.verticalGradient(listOf(glow, frame), endY = size.height * 0.6f))
    val step = size.width / 5
    val side = step * 0.62f
    val rows = if (intro < 1f) (size.height / step * 2).toInt() + 1 else 7
    for (row in 0..rows) for (column in 0..5) {
        val center = Offset(column * step + if (row % 2 == 0) 0f else step / 2, row * step / 2)
        val far = hypot(center.x - size.width / 2, center.y - size.height / 2) / size.height
        val t = ((intro * 1.5f - far) / 0.6f).coerceIn(0f, 1f)
        val stays = (1f - row / 7.2f).coerceAtLeast(0f)
        val shown = (if (sky) 0f else 0.07f * stays * t) + 0.4f * 4 * t * (1 - t) * (1 - intro)
        if (shown < 0.004f) continue
        val s = side * (0.35f + 0.65f * Out.transform(t))
        rotate(45f, center) { drawRoundRect(Color.White.copy(alpha = shown.coerceAtMost(1f)), center - Offset(s / 2, s / 2), Size(s, s), CornerRadius(s * 0.22f)) }
    }
}

/** Follows the finger and closes when flung or dragged far enough. Once let go, nothing can cancel the close. */
fun Modifier.swipeAway(orientation: Orientation, onGone: () -> Unit): Modifier = composed {
    val at = remember { mutableFloatStateOf(0f) }
    val length = remember { mutableIntStateOf(1) }
    var closing by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val gone by rememberUpdatedState(onGone)
    val across = orientation == Orientation.Horizontal
    val fling = with(LocalDensity.current) { 350.dp.toPx() }
    onSizeChanged { length.intValue = maxOf(1, if (across) it.width else it.height) }
        .graphicsLayer {
            if (across) translationX = at.floatValue else translationY = at.floatValue
            alpha = 1f - (abs(at.floatValue) / length.intValue).coerceIn(0f, 1f)
        }
        .draggable(rememberDraggableState { d -> if (!closing) at.floatValue += d }, orientation, onDragStarted = { settling?.cancel() }, onDragStopped = { v ->
            if (!closing) {
                val from = at.floatValue
                val far = abs(from) > length.intValue * 0.3f && (abs(v) < fling || (v < 0) == (from < 0))
                val flung = abs(v) > fling && (v < 0) == (from < 0)
                if (far || flung) {
                    closing = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    // The tab closes even if this leaves the screen before the slide ends.
                    scope.launch { try { animate(from, if (from < 0) -length.intValue.toFloat() else length.intValue.toFloat(), animationSpec = tween(120)) { x, _ -> at.floatValue = x } } finally { gone() } }
                } else settling = scope.launch { animate(from, 0f, v, spring(0.8f, 700f)) { x, _ -> at.floatValue = x } }
            }
        })
        .semantics { customActions = listOf(CustomAccessibilityAction("Close tab") { gone(); true }) }
}
