package app.pineapple.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** The lights of the app: one family, for the app's own color. Other colors make theirs in [shine]. */
internal val LIGHTS = listOf(Color(0xFFFFC21A), Color(0xFFFFA733), Color(0xFFFFDD55), Color(0xFFFFE58A))

/** A light of color spreads from the finger and fades when it lifts, in place of the grey ripple. */
data class Bloom(val colors: List<Color> = LIGHTS) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = BloomNode(interactionSource, colors)
}

private class Drop(val at: Offset, val color: Color) { val grow = Animatable(0f); val shine = Animatable(0f); val lifted = CompletableDeferred<Unit>() }

private class BloomNode(private val source: InteractionSource, private val colors: List<Color>) : Modifier.Node(), DrawModifierNode {
    private val drops = mutableStateListOf<Drop>(); private var focused by mutableStateOf(false)
    override fun onAttach() {
        val held = HashMap<PressInteraction.Press, Drop>()
        coroutineScope.launch { source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> { val d = Drop(i.pressPosition, colors[0]); held[i] = d; drops.add(d); live(d) }
                is PressInteraction.Release -> held.remove(i.press)?.lifted?.complete(Unit)
                is PressInteraction.Cancel -> held.remove(i.press)?.lifted?.complete(Unit)
                is FocusInteraction.Focus -> focused = true
                is FocusInteraction.Unfocus -> focused = false
            }
        } }
    }
    override fun onDetach() { drops.clear(); focused = false }
    // One after the other, so no light can stay behind. A quick tap is still seen: it lights up fully before it goes.
    private fun live(d: Drop) { coroutineScope.launch {
        val grow = launch { d.grow.animateTo(1f, tween(480, easing = LinearOutSlowInEasing)) }
        try { d.shine.animateTo(1f, tween(90)); d.lifted.await(); d.shine.animateTo(0f, tween(380)) } finally { grow.cancel(); drops.remove(d) }
    } }
    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) drawRect(colors[0], alpha = 0.14f)
        if (drops.isEmpty()) return
        val far = hypot(size.width, size.height)
        clipRect { for (d in drops) { val at = if (d.at.x.isFinite() && d.at.y.isFinite()) d.at else Offset(size.width / 2, size.height / 2); val r = far * (0.2f + 0.7f * d.grow.value); val a = 0.26f * d.shine.value
            drawCircle(Brush.radialGradient(0f to d.color.copy(alpha = a), 0.35f to d.color.copy(alpha = a * 0.7f), 0.7f to d.color.copy(alpha = a * 0.22f), 1f to d.color.copy(alpha = 0f), center = at, radius = r), r, at) } }
    }
}
