package app.pineapple.core

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Inverse tone mapping: derives an HDR gain map from an SDR image.
 *
 * SDR content clips highlights, so gain is applied only above [knee]; midtones and skin keep the
 * brightness the author chose. The map is blurred so gain follows light sources, not edges.
 */
class HdrBoost(val peak: Float = 3f, private val knee: Float = 0.55f) {
    private val linear = FloatArray(256) {
        val c = it / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    /** Linear gain, 1..peak, for relative luminance [y] in 0..1. */
    fun gain(y: Float): Float {
        val t = ((y - knee) / (1f - knee)).coerceIn(0f, 1f)
        return peak.pow(t * t * (3 - 2 * t))
    }

    fun luminance(argb: Int): Float =
        0.2126f * linear[argb shr 16 and 255] + 0.7152f * linear[argb shr 8 and 255] + 0.0722f * linear[argb and 255]

    /** One byte per pixel: log-encoded gain where 0 is 1x and 255 is [peak], matching gamma-1 gain maps. */
    fun map(pixels: IntArray, width: Int, height: Int, radius: Int = 2): ByteArray {
        require(pixels.size == width * height)
        val logPeak = ln(peak)
        val gains = FloatArray(pixels.size) { ln(gain(luminance(pixels[it]))) / logPeak }
        val blurred = blur(blur(gains, width, height, radius, 1, width), height, width, radius, width, 1)
        return ByteArray(blurred.size) { (blurred[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() }
    }

    /** Box blur along one axis; [step] walks along a line of [len] samples, [stride] between lines. */
    private fun blur(src: FloatArray, len: Int, lines: Int, radius: Int, step: Int, stride: Int): FloatArray {
        val out = FloatArray(src.size)
        for (line in 0 until lines) {
            val base = line * stride
            for (i in 0 until len) {
                var sum = 0f
                for (k in -radius..radius) sum += src[base + (i + k).coerceIn(0, len - 1) * step]
                out[base + i * step] = sum / (2 * radius + 1)
            }
        }
        return out
    }
}
