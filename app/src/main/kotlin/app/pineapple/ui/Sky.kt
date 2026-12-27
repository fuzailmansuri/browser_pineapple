package app.pineapple.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

// The look of Antigravity (antigravity.google) in our own drawing: the page is the sky, cards are frosted and let it through, and what can be pressed is black by day and white by night.

private val DAY = longArrayOf(
    0xD3EFFF, 0xA3DAFE, 0xB4DAFE, 0xF0F8FF,
    0xE2F6FF, 0xACDFFE, 0x86C5FD, 0xB6D7FE,
    0xEAF9FF, 0xB9E4FE, 0x74B9FC, 0x68AEFC,
    0xD2F0FF, 0x9BD6FE, 0x66B4FC, 0x5AA5FB,
    0xB2E0FF, 0x90D0FE, 0x79BFFD, 0x6DB3FC,
)
private val NIGHT = longArrayOf(
    0x040A20, 0x050C26, 0x050C28, 0x040A22,
    0x060E2C, 0x07112F, 0x091638, 0x0A1840,
    0x081844, 0x0C2358, 0x143270, 0x183A80,
    0x0F3A72, 0x1A4C96, 0x2459AC, 0x2A60B4,
    0x17688E, 0x235FB0, 0x2D66BE, 0x3570C4,
)

/** Smooth in both directions: the colors pull on it but it touches none of them exactly, so there are no seams. */
private fun blend(grid: LongArray, across: Int, w: Int, h: Int): IntArray {
    val down = grid.size / across
    fun weights(t: Float) = floatArrayOf((1 - t) * (1 - t) * (1 - t) / 6, (3 * t * t * t - 6 * t * t + 4) / 6, (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6, t * t * t / 6)
    return IntArray(w * h) { i ->
        val x = (i % w) / (w - 1f) * (across - 1); val y = (i / w) / (h - 1f) * (down - 1)
        val a = weights(x - x.toInt()); val b = weights(y - y.toInt()); var red = 0f; var green = 0f; var blue = 0f
        for (r in 0..3) for (c in 0..3) {
            val p = grid[(y.toInt() + r - 1).coerceIn(0, down - 1) * across + (x.toInt() + c - 1).coerceIn(0, across - 1)]; val k = a[c] * b[r]
            red += k * (p shr 16 and 255); green += k * (p shr 8 and 255); blue += k * (p and 255)
        }
        (255 shl 24) or ((red + 0.5f).toInt() shl 16) or ((green + 0.5f).toInt() shl 8) or (blue + 0.5f).toInt()
    }
}
private fun picture(grid: LongArray): ImageBitmap = android.graphics.Bitmap.createBitmap(blend(grid, 4, 72, 128), 72, 128, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
private val day by lazy { picture(DAY) }
private val night by lazy { picture(NIGHT) }

/** One small picture stretched over the page: worked out once, and as cheap to show as any photo. */
fun DrawScope.paintSky(dark: Boolean) = drawImage(if (dark) night else day, dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1), filterQuality = FilterQuality.High)

/** Whether this is the sky by day or by night, and not one of the plain colors. */
val ColorScheme.skyDay get() = background == SkyDay.background
val ColorScheme.skyNight get() = background == SkyNight.background
val ColorScheme.sky get() = skyDay || skyNight

/** What a whole page is painted with. */
@Composable
fun Modifier.page(): Modifier { val s = MaterialTheme.colorScheme; val frame = LocalFrame.current; return drawBehind { if (s.sky) paintSky(s.skyNight) else drawRect(frame.value) } }

/** What a card is made of. */
@Composable
fun Modifier.card(shape: Shape, on: Boolean = false): Modifier {
    val s = MaterialTheme.colorScheme
    if (on || !s.sky) return background(if (on) s.tertiaryContainer else s.surfaceContainerLow, shape)
    val top = if (s.skyDay) 0.88f else 0.13f; val foot = if (s.skyDay) 0.58f else 0.07f; val edge = if (s.skyDay) 0.9f else 0.16f
    return background(Brush.verticalGradient(listOf(Color.White.copy(alpha = top), Color.White.copy(alpha = foot))), shape).border(0.75.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = edge), Color.White.copy(alpha = edge * 0.35f))), shape)
}
