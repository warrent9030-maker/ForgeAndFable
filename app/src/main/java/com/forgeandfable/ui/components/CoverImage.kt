package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.OnSurfaceVariant

/**
 * Universal cover image composable.
 *
 * - Loads from [url] via Coil with a shimmer placeholder.
 * - Falls back to a quiet archive mark on error.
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
                    shape = shape,
                )
            },
            success = { state ->
                    androidx.compose.foundation.Image(
                        painter = state.painter,
                        contentDescription = fallbackLabel.ifBlank { "Book cover" },
                        modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            },
        )
    } else {
        FallbackPlaceholder(
            shape = shape,
            modifier = modifier,
        )
    }
}

@Composable
private fun FallbackPlaceholder(
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(SurfaceContainerLow, shape)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoStories,
            contentDescription = null,
            tint = OnSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(28.dp),
        )
    }
}
