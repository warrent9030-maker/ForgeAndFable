package com.forgeandfable.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudibleDescriptionPolicyTest {
    @Test
    fun `publisher synopsis is preferred over merchandising`() {
        assertEquals(
            "A young wizard discovers his destiny.",
            AudibleDescriptionPolicy.resolveCatalogDescription(
                publisherSummary = "A young wizard discovers his destiny.",
                merchandisingSummary = "Starring Frankie Treadaway as Harry Potter. Available in Dolby Atmos on Audible.",
            ),
        )
    }

    @Test
    fun `merchandising alone does not become synopsis`() {
        assertNull(
            AudibleDescriptionPolicy.resolveCatalogDescription(
                publisherSummary = null,
                merchandisingSummary = "Starring Frankie Treadaway as Harry Potter. Available in Dolby Atmos on Audible.",
            ),
        )
    }

    @Test
    fun `publisher field that is actually merchandising is rejected`() {
        assertNull(
            AudibleDescriptionPolicy.resolveCatalogDescription(
                publisherSummary = "Starring Hugh Laurie as Albus Dumbledore. Available in Dolby Atmos on Audible.",
                merchandisingSummary = null,
            ),
        )
    }

    @Test
    fun `displayable synopsis hides merchandising already stored on items`() {
        assertNull(
            AudibleDescriptionPolicy.displayableSynopsis(
                "Starring Frankie Treadaway as Harry Potter, Max Lester as Ron Weasley. Available in Dolby Atmos on Audible.",
            ),
        )
        assertEquals(
            "A young wizard discovers his destiny.",
            AudibleDescriptionPolicy.displayableSynopsis("A young wizard discovers his destiny."),
        )
        assertTrue(AudibleDescriptionPolicy.isMerchandisingCopy("Starring A as B and C as D"))
        assertFalse(AudibleDescriptionPolicy.isMerchandisingCopy("Harry returns for his second year."))
        assertNull(
            AudibleDescriptionPolicy.displayableSynopsis(
                "40 seeders • Posted 2026-06-25T00:00:00.000Z",
            ),
        )
    }
}
