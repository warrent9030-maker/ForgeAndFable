package com.forgeandfable.ui.screens.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    @Test
    fun hidesRawErrorsSeenInTheWildFromScreenshots() {
        // Bare HTTP status with no recognised sub-code (the screenshot "HTTP 400").
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary("HTTP 400"))
        assertNotEquals("HTTP 400", SourceErrorPresenter.safePrimaryMessage("HTTP 400"))

        // Kotlinx serialization parser dump (the screenshot JSON token error).
        val jsonDump = "Unexpected JSON token at offset 88: Expected start of the object " +
            "'{', but had '\"' instead at path: \$.data"
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary(jsonDump))
        assertNotEquals(jsonDump, SourceErrorPresenter.safePrimaryMessage(jsonDump))
    }

    @Test
    fun hidesStatusCodesPhrasedWithoutTheWordHttp() {
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary("status 503 from upstream"))
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary("error 404 not found"))
    }

    @Test
    fun fiveHundredIsAProviderOutageNotAnAuthFailure() {
        val presented = SourceErrorPresenter.present("HTTP 503 Service Unavailable")
        assertEquals(SourceErrorCategory.PROVIDER_UNAVAILABLE, presented.category)
        assertEquals(
            "Source provider is temporarily unavailable. Try again later.",
            presented.message,
        )
    }

    @Test
    fun unauthorizedIsCredentialsNotAnOutage() {
        val presented = SourceErrorPresenter.present("HTTP 401 Unauthorized")
        assertEquals(SourceErrorCategory.AUTHORIZATION, presented.category)
        assertEquals(
            "Source authorization failed. Check the provider settings.",
            presented.message,
        )
    }

    @Test
    fun missingCredentialIsNotAnEmptyResultSet() {
        // EncryptedScraperSecretStore throws this when the stored secret is blank.
        val presented = SourceErrorPresenter.present("Scraper credential is empty")
        assertEquals(SourceErrorCategory.AUTHORIZATION, presented.category)
        assertEquals(
            "Source credentials are missing or invalid. Re-enter them in the source settings.",
            presented.message,
        )
        // The raw text names the internal component, so it must never reach the user.
        assertTrue(SourceErrorPresenter.shouldHideRawPrimary("Scraper credential is empty"))
        assertEquals(
            "Source credentials are missing or invalid. Re-enter them in the source settings.",
            SourceErrorPresenter.safePrimaryMessage("Scraper credential is empty"),
        )
    }

    @Test
    fun emptyResponseBodyStaysAnEmptyResult() {
        // ScraperEngine throws this for a 200 with no body — a result problem, not a
        // credential problem, even though both messages contain "empty".
        val presented = SourceErrorPresenter.present("Empty response body")
        assertEquals(SourceErrorCategory.NO_RESULTS, presented.category)
        assertEquals("Source returned no matching results.", presented.message)
    }

    @Test
    fun credentialsRequiredPromptsForReentryRatherThanBlamingTheConnection() {
        val presented = SourceErrorPresenter.present(
            "Credentials are required for this source. Re-enter them to use the source.",
        )
        assertEquals(SourceErrorCategory.AUTHORIZATION, presented.category)
        assertEquals(
            "Source credentials are missing or invalid. Re-enter them in the source settings.",
            presented.message,
        )
    }

    @Test
    fun rateLimitAsksTheUserToWait() {
        val presented = SourceErrorPresenter.present("HTTP 429 retry-after: 30")
        assertEquals(SourceErrorCategory.RATE_LIMITED, presented.category)
        assertEquals("Source is rate-limited. Try again in 30 seconds.", presented.message)
    }

    @Test
    fun stillShowsPlainUserFacingMessages() {
        // A benign sentence that happens to contain a number must NOT be hidden.
        assertEquals(false, SourceErrorPresenter.shouldHideRawPrimary("Found 200 results"))
        assertEquals(
            "Found 200 results",
            SourceErrorPresenter.safePrimaryMessage("Found 200 results"),
        )
    }

    @Test
    fun mapsHtmlInsteadOfJsonToSpecificInvalidResponseMessage() {
        val raw = "Source returned an HTML web page instead of JSON. " +
            "Use a JSON API scraper config, not a website mirror URL."
        val presented = SourceErrorPresenter.present(raw)
        assertEquals(SourceErrorCategory.INVALID_RESPONSE, presented.category)
        assertEquals(
            "Source returned a web page instead of JSON. Use a JSON API provider.",
            presented.message,
        )
        assertEquals(
            "Source returned a web page instead of JSON. Use a JSON API provider.",
            SourceErrorPresenter.safePrimaryMessage(raw),
        )
    }
}
