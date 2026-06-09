package com.forgeandfable.ui.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim

@Composable
fun OnboardingScreen(
    onImportFiles: () -> Unit,
    onAddDebridToken: () -> Unit,
    onBrowseDiscover: () -> Unit,
    onAddSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(18.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = Primary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Start your library",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Import local books, connect a debrid provider, browse Discover, or add a source.",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OnboardingAction(
            icon = Icons.Filled.FolderOpen,
            title = "Import Files",
            subtitle = "EPUB, PDF, M4B, MP3, M4A, AAC, OGG, and FLAC",
            emphasized = true,
            onClick = onImportFiles,
        )
        OnboardingAction(
            icon = Icons.Filled.CloudDownload,
            title = "Add Debrid Token",
            subtitle = "Use TorBox or Real-Debrid downloads",
            onClick = onAddDebridToken,
        )
        OnboardingAction(
            icon = Icons.Filled.Explore,
            title = "Browse Discover",
            subtitle = "Find books and audiobooks to add",
            onClick = onBrowseDiscover,
        )
        OnboardingAction(
            icon = Icons.Filled.Source,
            title = "Add Source",
            subtitle = "Configure scraper providers",
            onClick = onAddSource,
        )
    }
}

@Composable
private fun OnboardingAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = if (emphasized) PrimaryContainer else SurfaceContainerLow,
        contentColor = if (emphasized) SurfaceDim else OnSurface,
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (emphasized) SurfaceDim.copy(alpha = 0.78f) else OnSurfaceVariant,
                )
            }
        }
    }
}
