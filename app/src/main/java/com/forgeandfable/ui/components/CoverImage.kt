package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

/**
 * Scale used for cover artwork inside fixed frames (detail, grids, player).
 *
 * Fit (not Crop) so non-matching aspect ratios — common for Audible art —
 * keep title/author text near the edges fully visible, with letterboxing
 * against the parent background.
 */
val CoverContentScale: ContentScale = ContentScale.Fit

/**
 * Universal cover image composable.
 *
 * - Loads from [url] via Coil with a shimmer placeholder.
 * - Falls back to a size-adaptive archive plate (monogram, optional title) on error/missing art.
 * - Uses [shape] for clipping (defaults to 8.dp rounded).
 * - Scales with [CoverContentScale] so full cover art is visible.
 */
@Composable
fun ForgeCoverImage(
    url: String?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") fallbackEmoji: String = "",
    fallbackLabel: String = "",
    shape: RoundedCornerShape = RoundedCornerShape(8.dp),
) {
    if (!url.isNullOrBlank()) {
        val context = LocalContext.current
        val imageRequest = remember(context, url) {
            ImageRequest.Builder(context)
                .data(url)
                // Keep the transition short enough that covers feel immediate in
                // scrolling shelves while still avoiding a harsh pop-in.
                .crossfade(150)
                .build()
        }
        SubcomposeAsyncImage(
            model = imageRequest,
            contentDescription = fallbackLabel.ifBlank { "Book cover" },
            modifier = modifier
                .clip(shape)
                .background(SurfaceContainerHighest),
            contentScale = CoverContentScale,
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SurfaceContainerHighest),
                )
            },
            error = {
                FallbackPlaceholder(
                    label = fallbackLabel,
                    shape = shape,
                )
            },
            success = { state ->
                androidx.compose.foundation.Image(
                    painter = state.painter,
                    contentDescription = fallbackLabel.ifBlank { "Book cover" },
                    modifier = Modifier.fillMaxSize(),
                    contentScale = CoverContentScale,
                )
            },
        )
    } else {
        FallbackPlaceholder(
            label = fallbackLabel,
            shape = shape,
            modifier = modifier,
        )
    }
}

/** Derive 1–2 letter monogram from a title or author label. */
fun coverMonogram(label: String): String {
    val cleaned = label
        .removePrefix("Cover of ")
        .trim()
        .ifBlank { return "?" }
    val words = cleaned.split(Regex("\\s+")).filter { it.any(Char::isLetterOrDigit) }
    return when {
        words.size >= 2 -> {
            val a = words[0].first { it.isLetterOrDigit() }
            val b = words[1].first { it.isLetterOrDigit() }
            "$a$b".uppercase()
        }
        else -> cleaned.firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()
            ?.toString()
            ?: "?"
    }
}

@Composable
private fun FallbackPlaceholder(
    label: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    val displayTitle = label.removePrefix("Cover of ").trim()
    val monogram = coverMonogram(displayTitle)

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(SurfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        val availableHeight = maxHeight
        val compact = availableHeight < 72.dp
        val padding = if (compact) 4.dp else 8.dp
        val monogramSize = if (compact) 14.sp else 22.sp
        val monogramLetterSpacing = if (compact) 0.5.sp else 1.sp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(padding),
        ) {
            Text(
                text = monogram,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = monogramSize,
                    letterSpacing = monogramLetterSpacing,
                ),
                color = Primary,
                maxLines = 1,
            )
            when {
                compact -> {
                    // Dense rows: monogram only — no clipped title text.
                }
                displayTitle.isNotBlank() -> {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSurface.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = OnSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(22.dp),
                    )
                }
            }
        }
    }
}
