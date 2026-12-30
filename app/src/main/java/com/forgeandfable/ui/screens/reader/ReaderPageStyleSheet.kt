package com.forgeandfable.ui.screens.reader

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.epub.ReaderFontFamily
import com.forgeandfable.domain.epub.ReaderLineSpacing
import com.forgeandfable.domain.epub.ReaderMargin
import com.forgeandfable.domain.epub.ReaderTheme
import com.forgeandfable.ui.theme.ArchiveSans
import com.forgeandfable.ui.theme.Literata
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceDim

/** The reader's theme, margin and line-spacing pickers, opened from the control pill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderPageStyleSheet(
    theme: ReaderTheme,
    margin: ReaderMargin,
    lineSpacing: ReaderLineSpacing,
    fontFamily: ReaderFontFamily,
    onTheme: (ReaderTheme) -> Unit,
    onMargin: (ReaderMargin) -> Unit,
    onLineSpacing: (ReaderLineSpacing) -> Unit,
    onFontFamily: (ReaderFontFamily) -> Unit,
    showFontFamily: Boolean = true,
    tapToTurn: Boolean,
    volumeKeysTurn: Boolean,
    onTapToTurn: (Boolean) -> Unit,
    onVolumeKeysTurn: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = SurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text(
                "Page style",
                style = MaterialTheme.typography.titleLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            ReaderPageStyleOptions(
                theme = theme,
                margin = margin,
                lineSpacing = lineSpacing,
                fontFamily = fontFamily,
                onTheme = onTheme,
                onMargin = onMargin,
                onLineSpacing = onLineSpacing,
                onFontFamily = onFontFamily,
                showFontFamily = showFontFamily,
                unselectedColor = SurfaceContainerHigh,
            )
            Spacer(Modifier.height(16.dp))
            PageTurnSwitch("Tap edges to turn pages", "Left and right quarter of the page", tapToTurn, onTapToTurn)
            PageTurnSwitch(
                "Volume keys turn pages",
                "Not while read-aloud or an audiobook plays",
                volumeKeysTurn,
                onVolumeKeysTurn,
            )
        }
    }
}

@Composable
private fun PageTurnSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = OnSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Shared by the reader sheet and Settings → Reading so both offer the same presets. */
@Composable
internal fun ReaderPageStyleOptions(
    theme: ReaderTheme,
    margin: ReaderMargin,
    lineSpacing: ReaderLineSpacing,
    fontFamily: ReaderFontFamily,
    onTheme: (ReaderTheme) -> Unit,
    onMargin: (ReaderMargin) -> Unit,
    onLineSpacing: (ReaderLineSpacing) -> Unit,
    onFontFamily: (ReaderFontFamily) -> Unit,
    showFontFamily: Boolean = true,
    unselectedColor: Color = SurfaceContainer,
) {
    if (showFontFamily) {
        PresetRow(
            "Font family",
            ReaderFontFamily.entries,
            fontFamily,
            ReaderFontFamily::label,
            onFontFamily,
            unselectedColor,
            optionFontFamily = { fontFamilyPreview(it) },
        )
        Spacer(Modifier.height(12.dp))
    }
    PresetRow("Theme", ReaderTheme.entries, theme, ReaderTheme::label, onTheme, unselectedColor)
    Spacer(Modifier.height(12.dp))
    PresetRow("Margins", ReaderMargin.entries, margin, ReaderMargin::label, onMargin, unselectedColor)
    Spacer(Modifier.height(12.dp))
    PresetRow(
        "Line spacing",
        ReaderLineSpacing.entries,
        lineSpacing,
        ReaderLineSpacing::label,
        onLineSpacing,
        unselectedColor,
    )
}

private fun fontFamilyPreview(family: ReaderFontFamily): FontFamily = when (family) {
    ReaderFontFamily.INTER -> ArchiveSans
    ReaderFontFamily.LITERATA -> Literata
    ReaderFontFamily.SYSTEM -> FontFamily.Default
}

@Composable
private fun <T> PresetRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    unselectedColor: Color,
    optionFontFamily: (T) -> FontFamily? = { null },
) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) PrimaryContainer else unselectedColor)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = optionFontFamily(option)?.let { preview ->
                        MaterialTheme.typography.labelMedium.copy(fontFamily = preview)
                    } ?: MaterialTheme.typography.labelMedium,
                    color = if (isSelected) SurfaceDim else OnSurface,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
