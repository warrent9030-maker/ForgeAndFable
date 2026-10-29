package com.forgeandfable.ui.components

import androidx.compose.runtime.rememberUpdatedState
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton

@Composable
fun PdfPageView(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    /**
     * A single tap, with where it landed across the page: 0 at the left edge,
     * 1 at the right. The double-tap zoom below consumes taps, so a tap
     * detector outside this view never saw one.
     */
    onTap: (xFraction: Double) -> Unit = {},
) {
    val currentOnTap by rememberUpdatedState(onTap)
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewportWidth = with(density) { maxWidth.toPx() }
        val viewportHeight = with(density) { maxHeight.toPx() }
        val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
            val nextScale = (scale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
            scale = nextScale
            offset = if (nextScale <= FIT_ZOOM_THRESHOLD) {
                Offset.Zero
            } else {
                clampOffset(
                    offset + panChange,
                    nextScale,
                    viewportWidth,
                    viewportHeight,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    detectTapGestures(
                        onTap = { position -> currentOnTap(position.x.toDouble() / size.width.coerceAtLeast(1)) },
                        onDoubleTap = {
                            if (scale > FIT_ZOOM_THRESHOLD) {
                                scale = MIN_ZOOM
                                offset = Offset.Zero
                            } else {
                                scale = DOUBLE_TAP_ZOOM
                            }
                        },
                    )
                }
                .transformable(transformableState),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "PDF page",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            if (scale > FIT_ZOOM_THRESHOLD) {
                TextButton(
                    onClick = {
                        scale = MIN_ZOOM
                        offset = Offset.Zero
                    },
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text("Fit page")
                }
            }
        }
    }
}

private fun clampOffset(
    offset: Offset,
    scale: Float,
    viewportWidth: Float,
    viewportHeight: Float,
): Offset {
    val maxX = (viewportWidth * (scale - 1f) / 2f).coerceAtLeast(0f)
    val maxY = (viewportHeight * (scale - 1f) / 2f).coerceAtLeast(0f)
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private const val FIT_ZOOM_THRESHOLD = 1.01f
private const val DOUBLE_TAP_ZOOM = 2f
