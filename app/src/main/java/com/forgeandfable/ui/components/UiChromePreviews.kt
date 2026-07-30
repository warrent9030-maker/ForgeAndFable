package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.ForgeAndFableTheme

@Preview(name = "BottomNav — Home selected", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun BottomNavHomePreview() {
    ForgeAndFableTheme {
        ForgeBottomNavBar(
            selected = BottomNavDestination.HOME,
            onSelect = {},
            inboxBadgeCount = 0,
        )
    }
}

@Preview(name = "BottomNav — Library badge", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun BottomNavLibraryBadgePreview() {
    ForgeAndFableTheme {
        ForgeBottomNavBar(
            selected = BottomNavDestination.LIBRARY,
            onSelect = {},
            inboxBadgeCount = 3,
        )
    }
}

@Preview(name = "Cover — dense rows", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun CoverDensePreview() {
    ForgeAndFableTheme {
        Row(
            modifier = Modifier
                .background(Background)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ForgeCoverImage(url = null, fallbackLabel = "Project Hail Mary", modifier = Modifier.size(120.dp, 176.dp))
            ForgeCoverImage(url = null, fallbackLabel = "Harry Potter", modifier = Modifier.size(72.dp, 72.dp))
            ForgeCoverImage(url = null, fallbackLabel = "!!!", modifier = Modifier.size(56.dp, 56.dp))
            ForgeCoverImage(url = null, fallbackLabel = "", modifier = Modifier.size(44.dp, 44.dp))
        }
    }
}

@Preview(name = "Cover — dense large text", showBackground = true, backgroundColor = 0xFF0B0B0A, fontScale = 1.3f)
@Composable
private fun CoverDenseLargeTextPreview() {
    ForgeAndFableTheme {
        Row(
            modifier = Modifier
                .background(Background)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ForgeCoverImage(url = null, fallbackLabel = "Harry Potter", modifier = Modifier.size(56.dp, 56.dp))
            ForgeCoverImage(url = null, fallbackLabel = "", modifier = Modifier.size(44.dp, 44.dp))
        }
    }
}

@Preview(name = "MiniPlayer — playing", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun MiniPlayerPlayingPreview() {
    ForgeAndFableTheme {
        Column(
            modifier = Modifier
                .background(Background)
                .padding(12.dp),
        ) {
            MiniPlayer(
                title = "The Name of the Wind",
                subtitle = "Chapter 12",
                progressFraction = 0.42f,
                trailingSubtitle = "4h left",
                isPlaying = true,
                coverUrl = null,
                onPlayPauseClick = {},
                onReplay10Click = {},
                onForward10Click = {},
                onCloseClick = {},
            )
            Spacer(Modifier.height(12.dp))
            MiniPlayer(
                title = "Very Long Audiobook Title That Should Ellipsize Nicely In The Mini Player",
                subtitle = "Narrator Name",
                progressFraction = 0.08f,
                isPlaying = false,
                coverUrl = null,
                onPlayPauseClick = {},
                onReplay10Click = {},
                onForward10Click = {},
                onCloseClick = {},
            )
        }
    }
}

@Preview(name = "Font scale large", showBackground = true, backgroundColor = 0xFF0B0B0A, fontScale = 1.3f)
@Composable
private fun ChromeLargeTextPreview() {
    ForgeAndFableTheme {
        Column(modifier = Modifier.background(Background)) {
            ForgeTopAppBar(title = "Library", onSettingsClick = {}, onSearchClick = {})
            ForgeBottomNavBar(selected = BottomNavDestination.DISCOVER, onSelect = {})
        }
    }
}
