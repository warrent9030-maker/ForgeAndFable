package com.forgeandfable.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHistoryPolicyTest {
    @Test fun normalizesWhitespaceAndMeaningfulness() {
        assertEquals("the expanse", SearchHistoryPolicy.normalize("  the   expanse "))
        assertTrue(SearchHistoryPolicy.isMeaningful("ab"))
        assertTrue(!SearchHistoryPolicy.isMeaningful(" a "))
    }

    @Test fun addDeduplicatesCaseInsensitivelyAndMovesToFront() {
        assertEquals(listOf("DUNE", "other"), SearchHistoryPolicy.add(listOf("other", "Dune"), "  DUNE "))
    }

    @Test fun addBoundsMostRecentHistory() {
        val history = (1..12).map { "book $it" }
        assertEquals(10, SearchHistoryPolicy.add(history, "new").size)
        assertEquals("new", SearchHistoryPolicy.add(history, "new").first())
    }

    @Test fun removeAndClearPolicy() {
        assertEquals(listOf("one"), SearchHistoryPolicy.remove(listOf("one", "two"), " TWO "))
        assertEquals(emptyList<String>(), SearchHistoryPolicy.clear())
    }

    @Test fun invalidStorageRecoversToEmptyAndValidStorageIsSanitized() {
        assertEquals(emptyList<String>(), SearchHistoryPolicy.decode("not-json"))
        assertEquals(emptyList<String>(), SearchHistoryPolicy.decode("{}"))
        assertEquals(listOf("one", "two"), SearchHistoryPolicy.decode("[\" one \",\"two\",\"ONE\"]"))
    }
}
