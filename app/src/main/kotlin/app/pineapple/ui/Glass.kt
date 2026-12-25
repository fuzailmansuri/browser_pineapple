package app.pineapple.ui

import android.content.Context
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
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

/** What is behind the glass: the live page, drawn once and seen again through every pane. */
class Backdrop(internal val layer: GraphicsLayer) { internal var at by mutableStateOf(Offset.Zero) }

class GlassStyle(val backdrop: Backdrop, val optics: Optics, val clear: Boolean, internal val light: Light)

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
    return remember(look, layer) { GlassStyle(Backdrop(layer), optics, look == Look.CLEAR, light) }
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
            lens != null && Build.VERSION.SDK_INT >= 33 -> lens.draw(this, pane, style, at, all, tint, dark, depth * density, p, touch?.at ?: Offset.Zero, melt(), thick)
            style.optics == Optics.BLUR && Build.VERSION.SDK_INT >= 31 -> frost(pane, style, at, all, tint)
            else -> all.forEach { drawPath(Path().apply { addRoundRect(it) }, tint.copy(alpha = 0.97f)) }
        }
        translate(pull.x * 0.5f, pull.y * 0.5f) { this@drawWithContent.drawContent() }
    }
}

/** One pane that fills its place. */
@Composable
fun Modifier.glass(style: GlassStyle, tint: Color, radius: Float, touch: Touch? = null, depth: Float = 14f, thick: Boolean = false) =
    glass(style, tint, touch, depth, thick) { s -> listOf(RoundRect(Rect(Offset.Zero, s), CornerRadius(minOf(radius * density, s.height / 2)))) }

private fun distance(r: RoundRect, p: Offset): Float = Offset(maxOf(r.left - p.x, 0f, p.x - r.right), maxOf(r.top - p.y, 0f, p.y - r.bottom)).getDistance()

/** Soft and wide, so a pane reads as floating even over an empty white page. */
private fun DrawScope.shadow(all: List<RoundRect>, dark: Boolean) = all.forEach { r ->
    for (i in 1..9) { val g = i * 1.6f * density; drawRoundRect(Color.Black.copy(alpha = (if (dark) 0.03f else 0.013f) * (1 - i / 11f)), Offset(r.left - g, r.top - g + 4 * density), Size(r.width + 2 * g, r.height + 2 * g), CornerRadius(r.topLeftCornerRadius.x + g)) }
}

@RequiresApi(31)
private fun DrawScope.frost(pane: GraphicsLayer, style: GlassStyle, at: Offset, all: List<RoundRect>, tint: Color) {
    pane.record(size = IntSize(size.width.toInt() + 1, size.height.toInt() + 1)) { translate(style.backdrop.at.x - at.x, style.backdrop.at.y - at.y) { drawLayer(style.backdrop.layer) } }
    pane.renderEffect = remembered(20 * density)
    pane.clip = true
    val path = Path().apply { all.forEach { addRoundRect(it) } }
    clipPath(path) { drawLayer(pane); drawRect(tint.copy(alpha = if (style.clear) 0.62f else 0.8f)) }
    all.forEach { drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(it.left, it.top), Size(it.width, it.height), it.topLeftCornerRadius, androidx.compose.ui.graphics.drawscope.Stroke(density)) }
}

@RequiresApi(31)
private fun remembered(radius: Float) = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()

/** Real refraction: light goes straight down into a domed edge, bends by Snell's law, and shows whatever lies where it lands. */
private class Lens {
    private val shader: Any? = if (Build.VERSION.SDK_INT >= 33) RuntimeShader(CODE) else null
    private var key: List<Any>? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    @RequiresApi(33)
    fun draw(scope: DrawScope, pane: GraphicsLayer, style: GlassStyle, at: Offset, all: List<RoundRect>, tint: Color, dark: Boolean, depth: Float, press: Float, touch: Offset, melt: Float, thick: Boolean) = with(scope) {
        // Only the panes' own part of the screen is ever drawn again.
        val blur = (if (thick) 22f else if (style.clear) 3.5f else 9f) * density
        val room = depth * 1.2f + blur * 2
        val left = all.minOf { it.left } - room; val top = all.minOf { it.top } - room
        val w = all.maxOf { it.right } + room - left; val h = all.maxOf { it.bottom } + room - top
        pane.record(size = IntSize(ceil(w).toInt(), ceil(h).toInt())) { translate(style.backdrop.at.x - at.x - left, style.backdrop.at.y - at.y - top) { drawLayer(style.backdrop.layer) } }
        val now = listOf(all, left, top, tint, press, touch, style.light.x, style.light.y, blur, melt)
        if (now != key) {
            key = now
            val s = shader as RuntimeShader
            val boxes = FloatArray(16); val radii = FloatArray(4)
            all.forEachIndexed { i, r -> boxes[i * 4] = r.left + r.width / 2 - left; boxes[i * 4 + 1] = r.top + r.height / 2 - top; boxes[i * 4 + 2] = r.width / 2; boxes[i * 4 + 3] = r.height / 2; radii[i] = r.topLeftCornerRadius.x }
            s.setFloatUniform("box", boxes); s.setFloatUniform("rad", radii); s.setIntUniform("count", all.size)
            s.setFloatUniform("melt", maxOf(melt, 0.5f) * density); s.setFloatUniform("depth", minOf(depth, all.minOf { it.height } / 2)); s.setFloatUniform("px", density)
            s.setFloatUniform("tint", tint.red, tint.green, tint.blue, (if (style.clear) (if (dark) 0.58f else 0.5f) else (if (dark) 0.78f else 0.72f)).let { if (thick) maxOf(it, 0.7f) else it })
            s.setFloatUniform("light", style.light.x, style.light.y); s.setFloatUniform("dark", if (dark) 1f else 0f)
            s.setFloatUniform("press", press); s.setFloatUniform("touch", touch.x - left, touch.y - top)
            // A changed uniform reaches the screen only through a new effect.
            effect = RenderEffect.createRuntimeShaderEffect(s, "behind").let { l -> RenderEffect.createChainEffect(l, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)) }.asComposeRenderEffect()
        }
        pane.renderEffect = effect
        pane.compositingStrategy = CompositingStrategy.Offscreen
        translate(left, top) { drawLayer(pane) }
    }

    companion object {
        const val CODE = """
uniform shader behind;
uniform float4 box[4];
uniform float rad[4];
uniform int count;
uniform float melt, depth, px, dark, press;
uniform float4 tint;
uniform float2 light, touch;

float one(float2 p, float4 b, float r) {
    float2 q = abs(p - b.xy) - b.zw + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}
// Distance to the nearest edge. Panes closer than `melt` pull into one drop.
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
half4 main(float2 p) {
    float d = field(p);
    if (d > 1.0) return half4(0.0);
    float2 e = float2(1.0, 0.0);
    float2 n = float2(field(p + e.xy) - field(p - e.xy), field(p + e.yx) - field(p - e.yx));
    float len = length(n);
    n = len > 0.001 ? n / len : float2(0.0);
    // The edge is a quarter circle: steep at the rim, flat inside.
    float t = clamp(-d / depth, 0.0, 1.0);
    float u = 1.0 - t;
    float rise = sqrt(max(1.0 - u * u, 0.0));
    float slope = min(u / max(rise, 0.08), 6.0);
    float3 normal = normalize(float3(n * slope, 1.0));
    float2 away = p - touch;
    float glow = press * exp(-dot(away, away) / (2.0 * 44.0 * 44.0 * px * px));
    // Under the finger the glass bulges, so what is there looks bigger.
    float2 swell = -away * 0.12 * glow;
    float3 c;
    // Red, green and blue bend by slightly different amounts, which is where the thin rainbow at the rim comes from.
    float thick = depth * (0.35 + 0.9 * rise);
    if (u > 0.02) {
        float3 a = refract(float3(0.0, 0.0, -1.0), normal, 1.0 / 1.47);
        float3 b = refract(float3(0.0, 0.0, -1.0), normal, 1.0 / 1.52);
        float3 g = refract(float3(0.0, 0.0, -1.0), normal, 1.0 / 1.57);
        c.r = behind.eval(p + swell + a.xy / -a.z * thick * 1.6).r;
        c.g = behind.eval(p + swell + b.xy / -b.z * thick * 1.6).g;
        c.b = behind.eval(p + swell + g.xy / -g.z * thick * 1.6).b;
    } else {
        c = behind.eval(p + swell).rgb;
    }
    float grey = dot(c, float3(0.2126, 0.7152, 0.0722));
    c = clamp(mix(float3(grey), c, 1.45), 0.0, 1.0);
    c = mix(c, tint.rgb, tint.a);
    // Light catches the rim facing it, and leaves through the opposite one.
    float facing = dot(n, light);
    float rim = smoothstep(2.2 * px, 0.4 * px, -d) * smoothstep(-0.5, 0.6 * px, -d);
    float shine = pow(max(facing, 0.0), 2.0) * 0.9 + pow(max(-facing, 0.0), 3.0) * 0.55 + 0.12;
    c += rim * shine * mix(0.75, 0.5, dark);
    c += pow(u, 3.0) * max(facing, 0.0) * 0.12;
    c -= pow(u, 4.0) * max(-facing, 0.0) * 0.06;
    c += glow * mix(0.16, 0.12, dark);
    float a = clamp(0.5 - d, 0.0, 1.0);
    return half4(clamp(c, 0.0, 1.0) * a, a);
}
"""
    }
}
