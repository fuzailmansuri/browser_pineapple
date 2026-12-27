package app.pineapple.ui

import kotlinx.coroutines.flow.first
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** Which of the two looks the app wears. */
enum class Look(val label: String) { MATERIAL("Material"), CLEAR("Glass, clear"), TINTED("Glass, tinted") }

/** What the phone can draw. Bending light needs Android 13; blur needs 12; older phones get a plain, nearly solid pane. */
enum class Optics { LENS, BLUR, SOLID }

/** A small picture of part of the page, and where on the screen that part is. */
internal class Shot(val image: androidx.compose.ui.graphics.ImageBitmap, val area: Rect)

/**
 * What is behind the glass. Our own screens are drawn once and seen again through every pane.
 * A page is different: the engine draws it straight to the screen, so scrolling costs the app nothing, and the glass looks at small copies of it.
 */
class Backdrop(internal val layer: GraphicsLayer) {
    internal var at by mutableStateOf(Offset.Zero)
    /** A page is showing, not one of our own screens. */
    internal var paged by mutableStateOf(false)
    /** All of the page, for sheets. */
    internal var whole by mutableStateOf<Shot?>(null)
    /** What is behind the bar, finer and more often. */
    internal var strip by mutableStateOf<Shot?>(null)
}

/** Draws what is behind the glass where it is on the screen. */
private fun DrawScope.behind(b: Backdrop, bar: Boolean) {
    if (!b.paged) translate(b.at.x, b.at.y) { drawLayer(b.layer) }
    else for (s in arrayOf(b.whole, if (bar) b.strip else null)) if (s != null) drawImage(s.image, dstOffset = androidx.compose.ui.unit.IntOffset(s.area.left.toInt(), s.area.top.toInt()), dstSize = IntSize(s.area.width.toInt(), s.area.height.toInt()))
}

/** Keeps the copies of the page fresh: up to 30 times a second while it moves, else a little more than once a second in case it plays something. */
@Composable
fun Glimpse(style: GlassStyle, view: () -> android.view.View?, stirred: () -> Long, covered: Boolean, bar: Int) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(style, covered, bar, owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            val strips = arrayOfNulls<android.graphics.Bitmap>(2); val wholes = arrayOfNulls<android.graphics.Bitmap>(2)
            while (style.ease < 2) {
                val seen = stirred(); val moving = android.os.SystemClock.uptimeMillis() - seen < 250
                val s = view()?.let(::surface)
                if (s != null && s.width > 0 && s.height > 0) {
                    if (!covered) copy(s, android.graphics.Rect(0, maxOf(0, s.height - bar), s.width, s.height), 0.4f, strips, style.backdrop.strip)?.let { if (!it.same(style.backdrop.strip)) style.backdrop.strip = it }
                    if (!moving || covered) copy(s, android.graphics.Rect(0, 0, s.width, s.height), 0.2f, wholes, style.backdrop.whole)?.let { if (!it.same(style.backdrop.whole)) style.backdrop.whole = it }
                }
                // Under a sheet everything stands still, so one picture will do.
                if (covered && style.backdrop.whole != null) break
                if (moving) kotlinx.coroutines.delay(33) else kotlinx.coroutines.withTimeoutOrNull(800) { androidx.compose.runtime.snapshotFlow(stirred).first { it != seen } }
            }
        }
    }
}

/** A page that stands still must not make the app draw. */
private fun Shot.same(o: Shot?) = o != null && area == o.area && image.asAndroidBitmap().sameAs(o.image.asAndroidBitmap())

private fun surface(v: android.view.View): android.view.SurfaceView? = v as? android.view.SurfaceView ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { surface(g.getChildAt(it)) } }

/** The graphics chip makes the copy, already small, without holding up a frame. Null while there is nothing to copy, or if the page may not be copied. */
private suspend fun copy(s: android.view.SurfaceView, part: android.graphics.Rect, fine: Float, kept: Array<android.graphics.Bitmap?>, shown: Shot?): Shot? {
    val w = maxOf(1, (part.width() * fine).toInt()); val h = maxOf(1, (part.height() * fine).toInt())
    // There are two, so that the one on screen is never written to.
    val turn = if (kept[0] != null && shown?.image?.asAndroidBitmap() === kept[0]) 1 else 0
    val b = kept[turn]?.takeIf { it.width == w && it.height == h } ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { kept[turn] = it }
    val ok = kotlinx.coroutines.suspendCancellableCoroutine { c ->
        try { android.view.PixelCopy.request(s, part, b, { r -> if (c.isActive) c.resumeWith(Result.success(r == android.view.PixelCopy.SUCCESS)) }, android.os.Handler(android.os.Looper.getMainLooper())) }
        catch (e: IllegalArgumentException) { c.resumeWith(Result.success(false)) }
    }
    if (!ok) return null
    val at = IntArray(2).also(s::getLocationInWindow)
    return Shot(b.asImageBitmap(), Rect(Offset((at[0] + part.left).toFloat(), (at[1] + part.top).toFloat()), Size(part.width().toFloat(), part.height().toFloat())))
}

class GlassStyle(val backdrop: Backdrop, val optics: Optics, val clear: Boolean, internal val light: Light) {
    /** How much simpler the glass has made itself because this phone's graphics chip was late: 0 is all of it, 1 works on fewer dots, 2 no longer looks at the page. */
    var ease by mutableIntStateOf(eased); internal set
    companion object { internal var eased = 0 }
}

/** Glass has hardly any color of its own: the theme shows through it, but it isn't made of it. */
internal fun clearer(c: Color) = androidx.compose.ui.graphics.lerp(c, if (c.luminance() < 0.4f) Color(0xFF1A1B1E) else Color.White, 0.85f)

/** Null while the app wears Material. */
val LocalGlass = staticCompositionLocalOf<GlassStyle?> { null }

@Composable
fun rememberGlass(look: Look): GlassStyle? {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    if (look == Look.MATERIAL) return null
    val light = remember { Light() }
    val optics = remember { if (contrast(context)) Optics.SOLID else if (Build.VERSION.SDK_INT >= 33) Optics.LENS else if (Build.VERSION.SDK_INT >= 31) Optics.BLUR else Optics.SOLID }
    if (optics == Optics.LENS) Tilt(light)
    val style = remember(look, layer) { GlassStyle(Backdrop(layer), optics, look == Look.CLEAR, light) }
    if (optics != Optics.SOLID && Build.VERSION.SDK_INT >= 31) Pace(style)
    return style
}

/** Watches how long the graphics chip takes over each frame. Glass that makes the browser stutter is not worth having, so it gives up detail first. */
@RequiresApi(31)
@Composable
private fun Pace(style: GlassStyle) {
    // An emulator has no graphics chip to judge.
    if (Build.HARDWARE == "ranchu") return
    val window = (LocalContext.current as? android.app.Activity)?.window ?: return
    DisposableEffect(window, style) {
        var seen = 0; var late = 0
        val watch = android.view.Window.OnFrameMetricsAvailableListener { _, m, _ ->
            val gpu = m.getMetric(android.view.FrameMetrics.GPU_DURATION); val due = m.getMetric(android.view.FrameMetrics.DEADLINE)
            // The first frames after a change build the shaders and say nothing about the rest.
            if (gpu <= 0 || due <= 0 || m.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            seen++; if (gpu > minOf(due, 16_600_000L) * 0.8f) late++
            if (seen == 90) { if (late > 30 && style.ease < 2) { style.ease++; GlassStyle.eased = style.ease }; seen = 0; late = 0 }
        }
        runCatching { window.addOnFrameMetricsAvailableListener(watch, android.os.Handler(android.os.Looper.getMainLooper())) }
        onDispose { runCatching { window.removeOnFrameMetricsAvailableListener(watch) } }
    }
}

/** Someone who asked the phone for high-contrast text gets panes that hide what is behind them. */
private fun contrast(context: Context) = runCatching { Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false)

/** Everything inside can be seen through glass drawn with the same [Backdrop]. */
fun Modifier.backdrop(style: GlassStyle?): Modifier = if (style == null || style.optics == Optics.SOLID) this else onGloballyPositioned { style.backdrop.at = it.positionInRoot() }.drawWithContent {
    style.backdrop.layer.record { this@drawWithContent.drawContent() }
    drawLayer(style.backdrop.layer)
}

/** Where the light falls from. It moves with the phone, as it would over a real pane. */
class Light internal constructor() { var x by mutableFloatStateOf(-0.6f); var y by mutableFloatStateOf(-0.8f) }

/** Listens only while glass is on screen, and passes on only turns big enough to see. */
@Composable
private fun Tilt(light: Light) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val still = remember { runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
    if (still) return
    DisposableEffect(owner) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var sx = 0f; var sy = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                sx += (e.values[0] / 9.81f - sx) * 0.2f; sy += (e.values[1] / 9.81f - sy) * 0.2f
                // Held upright the light comes from above and a little to the left.
                val x = -0.6f + sx * 0.9f; val y = -0.45f - abs(sy) * 0.6f
                val n = sqrt(x * x + y * y).coerceAtLeast(0.01f)
                if (abs(x / n - light.x) + abs(y / n - light.y) > 0.05f) { light.x = x / n; light.y = y / n }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && gravity != null) sensors.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) sensors?.unregisterListener(listener)
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); sensors?.unregisterListener(listener) }
    }
}

/** How a pane answers a finger: it swells, leans towards the touch, stretches along the pull and springs back at the speed it was let go. */
class Touch internal constructor() {
    internal val press = Animatable(0f)
    internal val pull = Animatable(Offset.Zero, Offset.VectorConverter)
    internal var at by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberTouch() = remember { Touch() }

/** Only watches, so buttons and swipes underneath work as they always did. */
@Composable
fun Modifier.follow(touch: Touch): Modifier {
    val scope = rememberCoroutineScope()
    return pointerInput(touch) {
        val speed = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touch.at = down.position; speed.resetTracking()
            scope.launch { touch.press.animateTo(1f, spring(1f, 900f)) }
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                speed.addPosition(c.uptimeMillis, c.position); touch.at = c.position
                scope.launch { touch.pull.snapTo(give(c.position - down.position, 14.dp.toPx())) }
            }
            val v = runCatching { speed.calculateVelocity() }.getOrNull()
            scope.launch { touch.press.animateTo(0f, spring(0.7f, 320f)) }
            scope.launch { touch.pull.animateTo(Offset.Zero, spring(0.6f, 260f), if (v == null) Offset.Zero else Offset(v.x, v.y) * 0.06f) }
        }
    }
}

/** The further it is pulled the less it gives, and never more than [most]. */
internal fun give(d: Offset, most: Float): Offset { val l = d.getDistance(); return if (l < 0.5f) Offset.Zero else d / l * (most * (1 - 1 / (l / (most * 6) + 1))) }

/**
 * A pane, or several that flow together where they meet. [shapes] is read while drawing, so moving them never lays anything out.
 * [melt] is how near, in dp, they have to come before they do. [depth] is how thick the edge is: bigger panes read as thicker glass, and [thick] ones, which carry text, hide more of what is behind.
 */
@Composable
fun Modifier.glass(style: GlassStyle, tint: Color, touch: Touch? = null, depth: Float = 14f, thick: Boolean = false, melt: () -> Float = { 0f }, shapes: Density.(Size) -> List<RoundRect>): Modifier {
    @Suppress("NAME_SHADOWING") val tint = clearer(tint)
    val pane = rememberGraphicsLayer()
    val lens = remember { if (style.optics == Optics.LENS) Lens() else null }
    var at by remember { mutableStateOf(Offset.Zero) }
    val dark = tint.luminance() < 0.4f
    return onGloballyPositioned { at = it.positionInRoot() }.drawWithContent {
        val p = touch?.press?.value ?: 0f
        val pull = touch?.pull?.value ?: Offset.Zero
        // Swells by the same few pixels whatever its size, and keeps its area when stretched.
        val all = shapes(size).filter { it.width > 0.5f && it.height > 0.5f }.map { r ->
            val near = if (touch == null) 0f else (1 - (distance(r, touch.at) / 60.dp.toPx())).coerceIn(0f, 1f)
            val grow = p * near * 3.dp.toPx()
            val along = abs(pull.x) * 0.25f * near; val across = abs(pull.y) * 0.25f * near
            RoundRect(Rect(r.left - grow - along, r.top - grow - across, r.right + grow + along, r.bottom + grow + across).translate(pull * near), CornerRadius(minOf(r.topLeftCornerRadius.x + grow, (r.height / 2) + grow)))
        }.take(4)
        if (all.isEmpty()) { drawContent(); return@drawWithContent }
        shadow(all, dark)
        when {
            style.ease == 2 -> { drawPath(Path().apply { all.forEach { addRoundRect(it) } }, tint.copy(alpha = 1f)); all.forEach { drawRoundRect(Color.White.copy(alpha = if (dark) 0.14f else 0.5f), Offset(it.left, it.top), Size(it.width, it.height), it.topLeftCornerRadius, androidx.compose.ui.graphics.drawscope.Stroke(density)) } }
            lens != null && Build.VERSION.SDK_INT >= 33 -> lens.draw(this, pane, style, at, all, tint, dark, depth * density, p, touch?.at ?: Offset.Zero, melt(), thick)
            style.optics == Optics.BLUR && Build.VERSION.SDK_INT >= 31 -> frost(pane, style, at, all, tint)
            else -> all.forEach { drawPath(Path().apply { addRoundRect(it) }, tint.copy(alpha = 0.97f)) }
        }
        translate(pull.x * 0.5f, pull.y * 0.5f) { this@drawWithContent.drawContent() }
    }
}

/**
 * What a sheet is made of: a plain surface in Material, or glass. It is moved by [away] pixels on the drawing layer. The page behind is blurred once, in its place on the screen, and the sheet slides over that picture.
 * Bending it again on every frame for half the screen is what made sheets stutter, and under this much blur and tint the bend can't be seen.
 */
@Composable
fun Modifier.sheet(style: GlassStyle?, tint: Color, radius: Float, away: () -> Float): Modifier {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    if (style == null) return graphicsLayer { translationY = away() }.drawBehind {
        val k = CornerRadius(28 * density); val shape = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height + 200 * density), k, k)) }
        if (scheme.sky) clipPath(shape) { drawRect(tint, size = Size(size.width, size.height + 200 * density)); paintSky(scheme.skyNight) } else drawPath(shape, tint)
    }
    @Suppress("NAME_SHADOWING") val tint = clearer(tint)
    val behind = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val made = remember { arrayOfNulls<Any>(1) }
    val dark = tint.luminance() < 0.4f
    return onGloballyPositioned { at = it.positionInRoot().let { p -> if (p.y > HIDDEN / 2) p.copy(y = p.y - HIDDEN) else p } }.graphicsLayer { translationY = away().coerceAtMost(HIDDEN / 4) }.drawBehind {
        // Out of sight it must not follow the page, or every scroll would blur it again for nobody.
        if (away() == HIDDEN) return@drawBehind
        val r = RoundRect(Rect(Offset.Zero, size), CornerRadius(minOf(radius * density, size.height / 2)))
        shadow(listOf(r), dark)
        val shape = Path().apply { addRoundRect(r) }
        // Enough color to say what is behind, not enough to muddy the words.
        val veil = if (dark) 0.92f else if (style.clear) 0.82f else 0.88f
        if (style.optics == Optics.SOLID || style.ease == 2 || Build.VERSION.SDK_INT < 31) drawPath(shape, tint.copy(alpha = if (style.ease == 2) 1f else 0.97f))
        else {
            // A little more than the sheet covers, for when it is pulled past its place or slides out below.
            val more = 72 * density; val fine = 0.2f
            val now = listOf(size, at, style.backdrop.at, style.backdrop.paged, style.backdrop.whole)
            if (made[0] != now) {
                made[0] = now
                behind.record(size = IntSize(ceil(size.width * fine).toInt(), ceil((size.height + more * 2) * fine).toInt())) { scale(fine, fine, Offset.Zero) { translate(-at.x, -at.y + more) { behind(style.backdrop, false) } } }
                behind.renderEffect = frosted(22 * density * fine)
                behind.compositingStrategy = CompositingStrategy.Offscreen
            }
            clipPath(shape) {
                drawRect(tint)
                translate(0f, -away() - more) { scale(1 / fine, 1 / fine, Offset.Zero) { drawLayer(behind) } }
                drawRect(tint.copy(alpha = veil))
            }
        }
        if (style.ease < 2 && style.optics == Optics.LENS && Build.VERSION.SDK_INT >= 33) Lens.rim(this, listOf(r), style, dark)
        else drawRoundRect(Color.White.copy(alpha = if (dark) 0.14f else 0.5f), Offset.Zero, size, r.topLeftCornerRadius, androidx.compose.ui.graphics.drawscope.Stroke(density))
    }
}

/** Blurred, with the color that blurring washes out put back. */
@RequiresApi(31)
private fun frosted(radius: Float) = RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.45f) }), RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)).asComposeRenderEffect()

/** How far below its place, in pixels, a sheet waits until it is wanted. */
internal const val HIDDEN = 100_000f

/** One pane that fills its place. */
@Composable
fun Modifier.glass(style: GlassStyle, tint: Color, radius: Float, touch: Touch? = null, depth: Float = 14f, thick: Boolean = false) =
    glass(style, tint, touch, depth, thick) { s -> listOf(RoundRect(Rect(Offset.Zero, s), CornerRadius(minOf(radius * density, s.height / 2)))) }

private fun distance(r: RoundRect, p: Offset): Float = Offset(maxOf(r.left - p.x, 0f, p.x - r.right), maxOf(r.top - p.y, 0f, p.y - r.bottom)).getDistance()

/** Close and soft, with a hairline, so a pane reads as floating even over an empty white page and never as a smudge. Only the ring around the pane is painted; what is under it is never seen. */
private fun DrawScope.shadow(all: List<RoundRect>, dark: Boolean) = drawIntoCanvas { c ->
    all.forEach { r ->
        val inner = RectF(r.left + 1, r.top + 1, r.right - 1, r.bottom - 1); val ir = maxOf(r.topLeftCornerRadius.x - 1, 0f)
        SHADE.color = Color.Black.copy(alpha = if (dark) 0.3f else 0.06f).toArgb()
        c.nativeCanvas.drawDoubleRoundRect(RectF(r.left - 0.6f * density, r.top - 0.6f * density, r.right + 0.6f * density, r.bottom + 0.6f * density), r.topLeftCornerRadius.x + 0.6f * density, r.topLeftCornerRadius.x + 0.6f * density, inner, ir, ir, SHADE)
        for (i in 1..9) {
            val g = i * 1.2f * density; val down = minOf(3 * density, g); val o = r.topLeftCornerRadius.x + g
            SHADE.color = Color.Black.copy(alpha = (if (dark) 0.03f else 0.012f) * (1 - i / 10f)).toArgb()
            c.nativeCanvas.drawDoubleRoundRect(RectF(r.left - g, r.top - g + down, r.right + g, r.bottom + g + down), o, o, inner, ir, ir, SHADE)
        }
    }
}
private val SHADE = Paint(Paint.ANTI_ALIAS_FLAG)

@RequiresApi(31)
private fun DrawScope.frost(pane: GraphicsLayer, style: GlassStyle, at: Offset, all: List<RoundRect>, tint: Color) {
    pane.record(size = IntSize(size.width.toInt() + 1, size.height.toInt() + 1)) { drawRect(tint); translate(-at.x, -at.y) { behind(style.backdrop, true) } }
    pane.renderEffect = remembered(20 * density)
    pane.clip = true
    val path = Path().apply { all.forEach { addRoundRect(it) } }
    clipPath(path) { drawLayer(pane); drawRect(tint.copy(alpha = if (style.clear) 0.62f else 0.8f)) }
    all.forEach { drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(it.left, it.top), Size(it.width, it.height), it.topLeftCornerRadius, androidx.compose.ui.graphics.drawscope.Stroke(density)) }
}

@RequiresApi(31)
private fun remembered(radius: Float) = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()

/**
 * Real refraction: light goes straight down into a domed edge, bends by Snell's law, and shows whatever lies where it lands.
 *
 * The bent picture is blurred anyway, so it is worked out on a small copy, a quarter to a ninth of the dots. Only what the eye can check, the outline and the bright rim, is drawn at full size.
 */
private class Lens {
    private var key: List<Any>? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    @RequiresApi(33)
    fun draw(scope: DrawScope, pane: GraphicsLayer, style: GlassStyle, at: Offset, all: List<RoundRect>, tint: Color, dark: Boolean, depth: Float, press: Float, touch: Offset, melt: Float, thick: Boolean) = with(scope) {
        val flowing = melt > 0.5f && all.size > 1
        val blur = (if (thick) 22f else if (style.clear) 8f else 14f) * density
        // Drops running into each other are in motion, where a slightly soft outline can't be seen.
        val fine = (if (thick) 0.34f else if (style.clear || flowing) 0.5f else 0.4f) * if (style.ease > 0) 0.6f else 1f
        // Only the panes' own part of the screen is ever drawn again.
        val room = if (flowing) 4 * density else 2 * density
        val left = all.minOf { it.left } - room; val top = all.minOf { it.top } - room
        val w = all.maxOf { it.right } + room - left; val h = all.maxOf { it.bottom } + room - top
        pane.record(size = IntSize(ceil(w * fine).toInt(), ceil(h * fine).toInt())) { drawRect(tint); scale(fine, fine, Offset.Zero) { translate(-at.x - left, -at.y - top) { behind(style.backdrop, true) } } }
        val now = listOf(all, left, top, tint, press, if (press > 0f) touch else Offset.Zero, if (flowing) melt else 0f, fine)
        if (now != key) {
            key = now
            val s = if (flowing) MELTED else STILL
            val boxes = FloatArray(16); val radii = FloatArray(4)
            all.forEachIndexed { i, r -> boxes[i * 4] = (r.left + r.width / 2 - left) * fine; boxes[i * 4 + 1] = (r.top + r.height / 2 - top) * fine; boxes[i * 4 + 2] = r.width / 2 * fine; boxes[i * 4 + 3] = r.height / 2 * fine; radii[i] = r.topLeftCornerRadius.x * fine }
            s.setFloatUniform("box", boxes); s.setFloatUniform("rad", radii); s.setIntUniform("count", all.size)
            s.setFloatUniform("depth", minOf(depth, all.minOf { it.height } / 2) * fine); s.setFloatUniform("px", density * fine)
            s.setFloatUniform("tint", tint.red, tint.green, tint.blue, (if (style.clear) (if (dark) 0.66f else 0.6f) else (if (dark) 0.84f else 0.82f)).let { if (thick) maxOf(it, if (dark) 0.9f else 0.84f) else it })
            s.setFloatUniform("press", press); s.setFloatUniform("touch", (touch.x - left) * fine, (touch.y - top) * fine); s.setFloatUniform("dark", if (dark) 1f else 0f)
            if (flowing) { s.setFloatUniform("melt", melt * density * fine); s.setFloatUniform("light", style.light.x, style.light.y) }
            // A changed uniform reaches the screen only through a new effect.
            effect = RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "behind"), RenderEffect.createBlurEffect(blur * fine, blur * fine, Shader.TileMode.CLAMP)).asComposeRenderEffect()
        }
        pane.renderEffect = effect
        pane.compositingStrategy = CompositingStrategy.Offscreen
        fun picture() = translate(left, top) { scale(1 / fine, 1 / fine, Offset.Zero) { drawLayer(pane) } }
        if (flowing) { picture(); return@with }
        clipPath(Path().apply { all.forEach { addRoundRect(it) } }) { picture() }
        rim(this, all, style, dark)
    }

    @RequiresApi(33)
    companion object {
        /** The bright outline, at full size. */
        fun rim(scope: DrawScope, all: List<RoundRect>, style: GlassStyle, dark: Boolean) = with(scope) { drawIntoCanvas { c ->
            val edge = 2.4f * density
            RIM.setFloatUniform("px", density); RIM.setFloatUniform("dark", if (dark) 1f else 0f); RIM.setFloatUniform("light", style.light.x, style.light.y)
            all.forEach { r ->
                val k = r.topLeftCornerRadius.x
                RIM.setFloatUniform("box", r.left + r.width / 2, r.top + r.height / 2, r.width / 2, r.height / 2); RIM.setFloatUniform("rad", k)
                LINE.shader = RIM
                if (r.width > edge * 2.2f && r.height > edge * 2.2f) c.nativeCanvas.drawDoubleRoundRect(RectF(r.left, r.top, r.right, r.bottom), k, k, RectF(r.left + edge, r.top + edge, r.right - edge, r.bottom - edge), maxOf(k - edge, 0f), maxOf(k - edge, 0f), LINE)
            }
        } }
        private val LINE = Paint(Paint.ANTI_ALIAS_FLAG)

        // Built once for the whole app; every pane shares them.
        private val STILL by lazy { RuntimeShader(HEAD + NEAR + BODY.replace("RIM", "")) }
        private val MELTED by lazy { RuntimeShader(HEAD + "uniform float melt; uniform float2 light;\n" + FIELD + BODY.replace("RIM", GLINT)) }
        private val RIM by lazy { RuntimeShader(EDGE) }

        private const val HEAD = """
uniform shader behind;
uniform float4 box[4];
uniform float rad[4];
uniform int count;
uniform float depth, px, press, dark;
uniform float4 tint;
uniform float2 touch;
float one(float2 p, float4 b, float r) {
    float2 q = abs(p - b.xy) - b.zw + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}
"""
        /** Distance to the nearest edge and the way out of it, worked out in one go. */
        private const val NEAR = """
float3 near(float2 p) {
    float d = 1e6; float2 n = float2(0.0);
    for (int i = 0; i < 4; i++) {
        if (i < count) {
            float2 v = p - box[i].xy; float2 q = abs(v) - box[i].zw + rad[i];
            float e = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad[i];
            if (e < d) { d = e; n = (min(q.x, q.y) > 0.0 ? normalize(q) : q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)) * float2(v.x < 0.0 ? -1.0 : 1.0, v.y < 0.0 ? -1.0 : 1.0); }
        }
    }
    return float3(d, n);
}
"""
        /** The same for panes in motion: those closer than `melt` pull into one drop. */
        private const val FIELD = """
float field(float2 p) {
    float d = one(p, box[0], rad[0]);
    for (int i = 1; i < 4; i++) {
        if (i < count) {
            float e = one(p, box[i], rad[i]);
            float h = max(melt - abs(d - e), 0.0) / melt;
            d = min(d, e) - h * h * melt * 0.25;
        }
    }
    return d;
}
float3 near(float2 p) {
    float d = field(p);
    float2 n = float2(field(p + float2(1.0, 0.0)) - d, field(p + float2(0.0, 1.0)) - d);
    float len = length(n);
    return float3(d, len > 0.001 ? n / len : float2(0.0));
}
"""
        private const val BODY = """
half4 main(float2 p) {
    float3 at = near(p);
    float d = at.x; float2 n = at.yz;
    if (d > 3.0) return half4(0.0);
    // The edge is a quarter circle: steep at the rim, flat inside.
    float u = 1.0 - clamp(-d / depth, 0.0, 1.0);
    float glow = 0.0; float2 swell = float2(0.0);
    if (press > 0.0) {
        float2 away = p - touch;
        glow = press * exp(-dot(away, away) / (3872.0 * px * px));
        // Under the finger the glass bulges, so what is there looks bigger.
        swell = -away * 0.12 * glow;
    }
    float3 c;
    if (u > 0.02) {
        // Red, green and blue bend by slightly different amounts, which is where the thin rainbow at the rim comes from.
        float rise = sqrt(max(1.0 - u * u, 0.0));
        float3 normal = normalize(float3(n * min(u / max(rise, 0.08), 6.0), 1.0));
        float far = depth * (0.35 + 0.9 * rise) * 1.6;
        float3 down = float3(0.0, 0.0, -1.0);
        float3 a = refract(down, normal, 1.0 / 1.47); float3 b = refract(down, normal, 1.0 / 1.52); float3 g = refract(down, normal, 1.0 / 1.57);
        c = float3(behind.eval(p + swell + a.xy / -a.z * far).r, behind.eval(p + swell + b.xy / -b.z * far).g, behind.eval(p + swell + g.xy / -g.z * far).b);
    } else c = behind.eval(p + swell).rgb;
    c = clamp(mix(float3(dot(c, float3(0.2126, 0.7152, 0.0722))), c, 1.45), 0.0, 1.0);
    c = mix(c, tint.rgb, tint.a);
    float lit = dot(n, float2(-0.6, -0.8));
    c += pow(u, 3.0) * max(lit, 0.0) * 0.12 - pow(u, 4.0) * max(-lit, 0.0) * 0.06 + glow * mix(0.16, 0.12, dark);
    float a = 1.0;
    RIM
    return half4(clamp(c, 0.0, 1.0) * a, a);
}
"""
        private const val GLINT = """
    float f = dot(n, light);
    c += smoothstep(2.2 * px, 0.4 * px, -d) * (pow(max(f, 0.0), 2.0) * 0.9 + pow(max(-f, 0.0), 3.0) * 0.55 + 0.12) * mix(0.75, 0.5, dark);
    a = clamp(0.5 - d, 0.0, 1.0);
"""
        /** Light catches the rim facing it, and leaves through the opposite one. */
        private const val EDGE = """
uniform float4 box;
uniform float rad, px, dark;
uniform float2 light;
half4 main(float2 p) {
    float2 v = p - box.xy; float2 q = abs(v) - box.zw + rad;
    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad;
    float2 n = (min(q.x, q.y) > 0.0 ? normalize(q) : q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)) * float2(v.x < 0.0 ? -1.0 : 1.0, v.y < 0.0 ? -1.0 : 1.0);
    float f = dot(n, light);
    float k = smoothstep(2.2 * px, 0.4 * px, -d) * (pow(max(f, 0.0), 2.0) * 0.9 + pow(max(-f, 0.0), 3.0) * 0.55 + 0.12) * mix(1.1, 0.62, dark);
    return half4(half(clamp(k, 0.0, 1.0)));
}
"""
    }
}
