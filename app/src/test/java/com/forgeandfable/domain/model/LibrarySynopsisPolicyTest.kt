package com.forgeandfable.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySynopsisPolicyTest {
    @Test
    fun `playing a source does not overwrite a real synopsis with seeder metadata`() {
        assertEquals(
            "keep this synopsis",
            LibrarySynopsisPolicy.preferForLibrary(
                existing = "keep this synopsis",
                incoming = "40 seeders • Posted 2026-06-25T00:00:00.000Z",
            ),
        )
    }

    @Test
    fun `source metadata is not treated as a library synopsis`() {
        assertTrue(
            LibrarySynopsisPolicy.isSourceMetadata("40 seeders • Posted 2026-06-25T00:00:00.000Z"),
        )
        assertFalse(LibrarySynopsisPolicy.isSourceMetadata("A fallen prince returns to reclaim his throne."))
        assertTrue(
            LibrarySynopsisPolicy.needsEnrichment("40 seeders • Posted 2026-06-25T00:00:00.000Z"),
        )
        assertFalse(LibrarySynopsisPolicy.needsEnrichment("A fallen prince returns to reclaim his throne."))
    }

    @Test
    fun `blank existing keeps a real incoming synopsis and rejects source metadata`() {
        assertEquals(
            "A fallen prince returns to reclaim his throne.",
            LibrarySynopsisPolicy.preferForLibrary(
                existing = "",
                incoming = "A fallen prince returns to reclaim his throne.",
            ),
        )
        assertEquals(
            "",
            LibrarySynopsisPolicy.preferForLibrary(
                existing = "",
                incoming = "40 seeders • Posted 2026-06-25T00:00:00.000Z",
            ),
        )
    }
}
