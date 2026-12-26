package app.pineapple.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** A floating surface in whichever look is worn. What sits on glass is never glass itself. */
@Composable
fun Pane(modifier: Modifier, radius: Float, color: Color = MaterialTheme.colorScheme.surface, lift: Dp = 0.dp, inner: Modifier = Modifier, touch: Touch? = null, content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(radius.dp)
    if (glass == null) Surface(modifier, shape, color, shadowElevation = lift) { Box(inner) { content() } }
    else Box(modifier.glass(glass, MaterialTheme.colorScheme.surface, radius, touch, if (lift > 0.dp) 20f else 14f, thick = true).clip(shape).then(inner)) { OnGlass(content) }
}

/** Fills that would hide the glass become thin veils over it. */
@Composable
fun OnGlass(content: @Composable () -> Unit) {
    val s = MaterialTheme.colorScheme
    val veil = s.surfaceContainerLow.copy(alpha = 0.42f)
    MaterialTheme(s.copy(surfaceContainerLow = veil, surfaceContainer = veil, surfaceContainerHigh = s.surfaceContainerHigh.copy(alpha = 0.6f), onSurfaceVariant = s.onSurface.copy(alpha = 0.78f))) {
        CompositionLocalProvider(LocalContentColor provides s.onSurface, content = content)
    }
}

@Composable
private fun Over(glass: GlassStyle?, content: @Composable () -> Unit) = if (glass == null) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content) else OnGlass(content)

/** A sheet from the bottom edge. One that is not [open] waits fully drawn far below the screen, where nothing can touch it or read it aloud, so opening it is only a slide. */
@Composable
fun Drawer(onClose: () -> Unit, open: Boolean = true, /** How much of the screen it may take. The rest scrolls. */ most: Float = 1f, content: @Composable ColumnScope.() -> Unit) {
    val glass = LocalGlass.current
    val scope = rememberCoroutineScope()
    val dp = LocalDensity.current.density
    var height by remember { mutableIntStateOf(0) }
    // 1 is out of sight. It follows the finger, and carries on at the finger's speed when let go.
    val away = remember { Animatable(1f) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(height > 0, open) { if (!open) { leaving = false; away.snapTo(1f) } else if (height > 0) away.animateTo(0f, spring(0.9f, 420f)) }
    fun drag(d: Float) { if (height > 0) scope.launch { away.snapTo((away.value + d / height).let { if (it < 0) it * 0.3f else it }) } }
    fun leave(speed: Float = 0f) { if (!leaving) { leaving = true; scope.launch { away.animateTo(1f, spring(1f, 900f, 0.01f), speed); onClose() } } }
    fun let(v: Float) { if (height > 0) { if (v > 900f || v > -300f && away.value > 0.35f) leave(v / height) else scope.launch { away.animateTo(0f, spring(0.85f, 420f), v / height) } } }
    val inner = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = if (away.value > 0f && available.y < 0 && source == NestedScrollSource.UserInput) { drag(available.y); Offset(0f, available.y) } else Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = if (available.y > 0 && source == NestedScrollSource.UserInput) { drag(available.y); Offset(0f, available.y) } else Offset.Zero
            override suspend fun onPreFling(available: Velocity): Velocity = if (away.value > 0f) { let(available.y); available } else Velocity.Zero
        }
    }
    BackHandler(open) { leave() }
    val scrim = MaterialTheme.colorScheme.scrim
    Box(Modifier.graphicsLayer { translationY = if (open) 0f else HIDDEN }.then(if (open) Modifier else Modifier.clearAndSetSemantics {}).fillMaxSize().drawBehind { drawRect(scrim.copy(alpha = (if (glass == null) 0.32f else 0.22f) * (1 - away.value).coerceIn(0f, 1f))) }.semantics { contentDescription = "Close sheet" }.clickable(null, null) { leave() }.statusBarsPadding().then(if (glass == null) Modifier.padding(top = 24.dp) else Modifier.navigationBarsPadding().imePadding().padding(8.dp)), Alignment.BottomCenter) {
        Box(Modifier.onSizeChanged { height = it.height }.then(if (most < 1f) Modifier.heightIn(max = with(LocalDensity.current) { (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height * most).toDp() }) else Modifier).widthIn(max = 640.dp).fillMaxWidth().sheet(glass, MaterialTheme.colorScheme.surface, 34f) { if (height == 0 || !open) HIDDEN else away.value * (height + 40 * dp) }.graphicsLayer { shape = if (glass == null) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(34.dp); clip = true }.clickable(null, null) {}
            .draggable(rememberDraggableState { drag(it) }, Orientation.Vertical, onDragStopped = { let(it) }).nestedScroll(inner)) {
            Over(glass) {
                Column(Modifier.fillMaxWidth().then(if (glass == null) Modifier.navigationBarsPadding().imePadding() else Modifier)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp).size(36.dp, 5.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape))
                    content()
                }
            }
        }
    }
}
