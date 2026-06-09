package com.forgeandfable.ui.screens.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceErrorPresenterTest {
    @Test
    fun mapsRawProviderErrorsToFriendlyCategories() {
        assertEquals(SourceErrorCategory.AUTHORIZATION, SourceErrorPresenter.present("HTTP 401 Unauthorized").category)
        assertEquals(SourceErrorCategory.INVALID_RESPONSE, SourceErrorPresenter.present("JSON parse error at offset 42").category)
        assertEquals(SourceErrorCategory.TIMEOUT, SourceErrorPresenter.present("request timeout").category)
        assertTrue(SourceErrorPresenter.present("HTTP 400 raw body").message.contains("Source"))
    }

    @Test
    fun keepsSafeMessagesButHidesRawTechnicalPrimaryText() {
        assertEquals(
            "Source could not be reached. Check your connection and try again.",
            SourceErrorPresenter.safePrimaryMessage("HTTP 400 raw body"),
        )
        assertEquals(
            "Custom source needs a URL",
            SourceErrorPresenter.safePrimaryMessage("Custom source needs a URL"),
        )
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary("JSON parse error at offset 42"))
    }
}
