package com.forgeandfable.ui.screens.detail

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The tint behind the book detail header, derived from the cover art.
 *
 * Deliberately an average rather than a vibrant-swatch extraction: the wash sits
 * at low alpha over a near-black background, where the failure mode is a garish
 * accent picked off one corner of a cover, not a tint that is too tame. An
 * average never does that, and it costs no extra dependency.
 *
 * The colour logic is pure so it can be tested without a device; only
 * [rememberCoverWashColor] touches Coil and the bitmap.
 */
internal object CoverWash {

    /**
     * Covers this close to greyscale carry no usable hue — the average of a
     * black-and-white photograph is a muddy brown that reads as a smudge rather
     * than as a deliberate tint. Those fall back to the gold wash.
     */
    private const val MIN_USABLE_SATURATION = 0.06f

    /**
     * Saturation and lightness are clamped into the palette's range so every
     * cover lands in the same tonal family. Without this, a saturated cover
     * produces a wash that fights the gold, and a pale one produces none at all.
     */
    private const val MIN_SATURATION = 0.22f
    private const val MAX_SATURATION = 0.55f
    private const val MIN_LIGHTNESS = 0.40f
    private const val MAX_LIGHTNESS = 0.62f

    /**
     * Mean colour of [pixels], ignoring transparent ones, or null if there are
     * none worth averaging.
     *
     * Done by hand rather than by scaling the bitmap to 1x1: a one-step
     * bilinear downscale samples only the texels nearest the centre, so a cover
     * with a pale middle and a dark border reports the middle as its average.
     * That is how a black-and-gold cover ended up washing the header teal.
     */
    fun averageArgb(pixels: IntArray): Int? {
        var r = 0L
        var g = 0L
        var b = 0L
        var counted = 0L
        for (pixel in pixels) {
            // Letterboxing and transparent margins are not part of the artwork.
            if (((pixel shr 24) and 0xFF) < 0x80) continue
            r += (pixel shr 16) and 0xFF
            g += (pixel shr 8) and 0xFF
            b += pixel and 0xFF
            counted++
        }
        if (counted == 0L) return null
        return (0xFF shl 24) or
            ((r / counted).toInt() shl 16) or
            ((g / counted).toInt() shl 8) or
            (b / counted).toInt()
    }

    /**
     * Maps an averaged cover pixel to the wash tint, or null when the cover has
     * no hue worth using and the caller should keep the gold fallback.
     *
     * [argb] and the result are both packed ARGB ints; the alpha of the input is
     * ignored and the result is fully opaque, since the wash applies its own.
     */
    fun washTint(argb: Int): Int? {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val hsl = rgbToHsl(r, g, b)
        if (hsl.saturation < MIN_USABLE_SATURATION) return null

        return hslToArgb(
            hue = hsl.hue,
            saturation = hsl.saturation.coerceIn(MIN_SATURATION, MAX_SATURATION),
            lightness = hsl.lightness.coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS),
        )
    }

    private data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

    private fun rgbToHsl(r: Float, g: Float, b: Float): Hsl {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val lightness = (maxC + minC) / 2f

        if (delta == 0f) return Hsl(hue = 0f, saturation = 0f, lightness = lightness)

        val saturation = delta / (1f - abs(2f * lightness - 1f))
        val hue = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return Hsl(
            hue = if (hue < 0f) hue + 360f else hue,
            saturation = saturation.coerceIn(0f, 1f),
            lightness = lightness,
        )
    }

    private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = lightness - c / 2f
        val (r, g, b) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return (0xFF shl 24) or
            (((r + m) * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            (((g + m) * 255f).roundToInt().coerceIn(0, 255) shl 8) or
            ((b + m) * 255f).roundToInt().coerceIn(0, 255)
    }
}

/**
 * Loads [coverUrl] at thumbnail size, averages it to a single pixel and returns
 * the clamped wash tint, or null while it loads and for covers with no usable
 * hue. Callers fall back to the gold wash on null.
 */
@Composable
internal fun rememberCoverWashColor(coverUrl: String?): State<Color?> {
    val context = LocalContext.current
    val tint = remember(coverUrl) { mutableStateOf<Color?>(null) }

    LaunchedEffect(coverUrl) {
        tint.value = coverUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { url -> withContext(Dispatchers.IO) { sampleCoverTint(context, url) } }
            ?.let(::Color)
    }

    return tint
}

/** Thumbnail edge requested from Coil before averaging; large enough to survive
 *  the decoder's rounding, small enough to cost nothing. */
private const val SAMPLE_SIZE_PX = 32

private suspend fun sampleCoverTint(context: Context, url: String): Int? {
    val request = ImageRequest.Builder(context)
        .data(url)
        // Hardware bitmaps have no readable pixels.
        .allowHardware(false)
        .size(SAMPLE_SIZE_PX)
        .build()

    // The app's own loader, so this goes through the same HTTPS filter and
    // cache as the cover the wash is drawn behind.
    val drawable = context.imageLoader.execute(request).drawable ?: return null
    val bitmap = runCatching { drawable.toBitmap() }.getOrNull() ?: return null
    if (bitmap.width <= 0 || bitmap.height <= 0) return null

    val pixels = IntArray(bitmap.width * bitmap.height)
    runCatching {
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }.getOrElse { return null }

    return CoverWash.averageArgb(pixels)?.let(CoverWash::washTint)
}
