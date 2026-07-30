package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceVariant

/**
 * Universal cover image composable.
 *
 * - Loads from [url] via Coil with a shimmer placeholder.
 * - Falls back to a titled archive plate (initials + truncated title) on error/missing art.
 * - Uses [shape] for clipping (defaults to 8.dp rounded).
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
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(url)
                .crossfade(300)
                .build(),
            contentDescription = fallbackLabel.ifBlank { "Book cover" },
            modifier = modifier.clip(shape),
            contentScale = ContentScale.Crop,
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
                    modifier = Modifier.fillMaxSize().then(modifier.clip(shape)),
                    contentScale = ContentScale.Crop,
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
        else -> cleaned.first { it.isLetterOrDigit() }.uppercaseChar().toString()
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

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(SurfaceVariant, SurfaceContainerLow),
                ),
            )
            .border(1.dp, Primary.copy(alpha = 0.22f), shape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = monogram,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = 1.sp,
                ),
                color = Primary,
                maxLines = 1,
            )
            if (displayTitle.isNotBlank()) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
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
