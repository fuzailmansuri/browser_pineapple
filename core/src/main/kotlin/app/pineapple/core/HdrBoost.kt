package app.pineapple.core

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
    fun gain(y: Float): Float = peak.pow(rise(y))

    /** How much of the gain applies: 0 up to [knee], easing to 1 at full white. */
    private fun rise(y: Float): Float {
        val t = ((y - knee) / (1f - knee)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    fun luminance(argb: Int): Float =
        0.2126f * linear[argb shr 16 and 255] + 0.7152f * linear[argb shr 8 and 255] + 0.0722f * linear[argb and 255]

    /** One byte per pixel: log-encoded gain where 0 is 1x and 255 is [peak], matching gamma-1 gain maps. */
    fun map(pixels: IntArray, width: Int, height: Int, radius: Int = 2): ByteArray {
        require(pixels.size == width * height)
        // The logarithm of the gain, as a share of the peak's, is the rise itself.
        val gains = FloatArray(pixels.size) { rise(luminance(pixels[it])) }
        val blurred = down(across(gains, width, height, radius), width, height, radius)
        return ByteArray(blurred.size) { (blurred[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() }
    }

    /** Box blur along each row. */
    private fun across(src: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) sum += src[y * width + (x + k).coerceIn(0, width - 1)]
            out[y * width + x] = sum / (2 * radius + 1)
        }
        return out
    }

    /** Box blur along each column, a whole row at a time because that is how the picture lies in memory. */
    private fun down(src: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until height) {
            for (k in -radius..radius) { val from = (y + k).coerceIn(0, height - 1) * width; for (x in 0 until width) out[y * width + x] += src[from + x] }
            for (x in 0 until width) out[y * width + x] /= 2 * radius + 1
        }
        return out
    }
}
