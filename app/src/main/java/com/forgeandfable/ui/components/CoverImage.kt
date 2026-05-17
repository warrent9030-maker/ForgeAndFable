package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

/**
 * Universal cover image composable.
 *
 * - Loads from [url] via Coil with a shimmer placeholder.
 * - Falls back to [fallbackEmoji] + [fallbackLabel] on error.
 * - Uses [shape] for clipping (defaults to 8.dp rounded).
 */
@Composable
fun ForgeCoverImage(
    url: String?,
    fallbackEmoji: String = "📖",
    fallbackLabel: String = "",
    modifier: Modifier = Modifier,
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
                    emoji = fallbackEmoji,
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
            emoji = fallbackEmoji,
            label = fallbackLabel,
            shape = shape,
            modifier = modifier,
        )
    }
}

@Composable
private fun FallbackPlaceholder(
    emoji: String,
    label: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(SurfaceContainerLow, shape)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = 24.sp)
    }
}
