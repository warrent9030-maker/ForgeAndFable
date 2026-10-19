package com.forgeandfable.ui.screens.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeContinueSectionTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ebookUsesReadActionAndAudiobookUsesPlayAction() {
        val ebook = item(1, MediaType.EBOOK, MediaFormat.EPUB)
        val audio = item(2, MediaType.AUDIOBOOK, MediaFormat.M4B)
        val actions = mutableListOf<Long>()
        composeRule.setContent {
            HomeContinueSection(
                items = listOf(LibraryWithProgress(ebook, null), LibraryWithProgress(audio, null)),
                onItemClick = {},
                onPlayClick = { actions += it.id },
            )
        }
        composeRule.onNodeWithContentDescription("Read Book 1").assertExists().performClick()
        composeRule.onNodeWithContentDescription("Play Book 2").assertExists().performClick()
        assertEquals(listOf(1L, 2L), actions)
    }

    @Test
    fun recentEbookAlsoUsesReadAction() {
        val audio = item(1, MediaType.AUDIOBOOK, MediaFormat.M4B)
        val ebook = item(2, MediaType.EBOOK, MediaFormat.EPUB)
        var selected: Long? = null
        composeRule.setContent {
            HomeContinueSection(
                items = listOf(LibraryWithProgress(audio, null), LibraryWithProgress(ebook, null)),
                onItemClick = {},
                onPlayClick = { selected = it.id },
            )
        }
        composeRule.onNodeWithContentDescription("Read Book 2").assertExists().performClick()
        assertEquals(2L, selected)
    }

    private fun item(id: Long, type: MediaType, format: MediaFormat) = LibraryItemEntity(
        id = id, title = "Book $id", author = "Author", mediaType = type, format = format,
        source = ContentSource.LOCAL, sourceId = "test-$id",
    )
}
