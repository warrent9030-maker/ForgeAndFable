package com.forgeandfable.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.Surface

/**
 * Wraps a composable (book card, series shelf, etc.) with selection visuals.
 *
 * @param isSelected Whether this item is currently selected.
 * @param isSelectionActive Whether the parent is in selection mode.
 * @param onToggleSelection Called when the user toggles selection (tap in selection mode, or long-press).
 * @param onLongPress Called when the user long-presses to enter selection mode.
 * @param content The actual item composable to render.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SelectableItemOverlay(
    isSelected: Boolean,
    isSelectionActive: Boolean,
    contentDescriptionLabel: String,
    onToggleSelection: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bgColor = when {
        isSelected -> PrimaryContainer.copy(alpha = 0.25f)
        isSelectionActive -> Color.Transparent
        else -> Color.Transparent
    }

    val contentAlpha = if (isSelectionActive && !isSelected) 0.85f else 1f

    Box(
        modifier = modifier
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (isSelectionActive) {
                        onToggleSelection()
                    }
                },
                onLongClick = {
                    onLongPress?.invoke()
                },
            )
            .background(bgColor)
            .semantics {
                contentDescription = if (isSelectionActive) {
                    if (isSelected) "Selected $contentDescriptionLabel" else "Unselected $contentDescriptionLabel"
                } else {
                    contentDescriptionLabel
                }
            },
    ) {
        Box(modifier = Modifier.alpha(contentAlpha)) {
            content()
        }

        if (isSelectionActive) {
            // Checkbox in top-end corner
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                SelectionCheckbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelection() },
                )
            }
        }
    }
}

@Composable
private fun SelectionCheckbox(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (checked) Primary else Surface.copy(alpha = 0.9f)
    val iconTint = if (checked) PrimaryContainer else Primary.copy(alpha = 0.6f)

    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable { onCheckedChange() },
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
