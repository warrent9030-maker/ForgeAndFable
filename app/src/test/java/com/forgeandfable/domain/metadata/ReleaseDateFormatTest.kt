package com.forgeandfable.domain.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseDateFormatTest {

    @Test
    fun `parses the three canonical precisions unchanged`() {
        assertEquals("2019", ReleaseDateFormat.parse("2019"))
        assertEquals("2019-03", ReleaseDateFormat.parse("2019-03"))
        assertEquals("2019-03-14", ReleaseDateFormat.parse("2019-03-14"))
    }

    @Test
    fun `pads single digit ISO month and day`() {
        assertEquals("2019-03-04", ReleaseDateFormat.parse("2019-3-4"))
        assertEquals("2019-03", ReleaseDateFormat.parse("2019-3"))
    }

    @Test
    fun `parses a provider timestamp by ignoring the time`() {
        assertEquals("2019-03-14", ReleaseDateFormat.parse("2019-03-14T00:00:00Z"))
    }

    @Test
    fun `parses spelled out and abbreviated months`() {
        assertEquals("2019-03-14", ReleaseDateFormat.parse("14 March 2019"))
        assertEquals("2019-03-14", ReleaseDateFormat.parse("Mar 14, 2019"))
        assertEquals("2019-03", ReleaseDateFormat.parse("March 2019"))
        assertEquals("2019-09", ReleaseDateFormat.parse("Sept 2019"))
        assertEquals("2019-09", ReleaseDateFormat.parse("Sep 2019"))
    }

    @Test
    fun `reads a slashed date day first, falling back to month first`() {
        assertEquals("2019-03-14", ReleaseDateFormat.parse("14/03/2019"))
        // 14 cannot be a month, so this can only be month-first.
        assertEquals("2019-03-14", ReleaseDateFormat.parse("03/14/2019"))
        assertEquals("2019-03", ReleaseDateFormat.parse("03/2019"))
    }

    @Test
    fun `recovers a bare year from prose`() {
        assertEquals("1979", ReleaseDateFormat.parse("First published 1979"))
    }

    @Test
    fun `drops an impossible day but keeps the year and month`() {
        assertEquals("2019-02", ReleaseDateFormat.parse("2019-02-30"))
        assertEquals("2019", ReleaseDateFormat.parse("2019-13-05"))
    }

    @Test
    fun `accepts a real leap day and rejects a false one`() {
        assertEquals("2020-02-29", ReleaseDateFormat.parse("2020-02-29"))
        assertEquals("2019-02", ReleaseDateFormat.parse("2019-02-29"))
    }

    @Test
    fun `returns null for input carrying no date`() {
        assertNull(ReleaseDateFormat.parse(null))
        assertNull(ReleaseDateFormat.parse(""))
        assertNull(ReleaseDateFormat.parse("   "))
        assertNull(ReleaseDateFormat.parse("unknown"))
        assertNull(ReleaseDateFormat.parse("Marching Powder"))
    }

    @Test
    fun `rejects an implausible year`() {
        assertNull(ReleaseDateFormat.parse("0042"))
        assertNull(ReleaseDateFormat.parse("12"))
    }

    @Test
    fun `normalize accepts only canonical shapes`() {
        assertEquals("2019", ReleaseDateFormat.normalize("2019"))
        assertEquals("2019-03", ReleaseDateFormat.normalize("2019-03"))
        assertEquals("2019-03-14", ReleaseDateFormat.normalize("2019-03-14"))
        assertNull(ReleaseDateFormat.normalize("2019-3-14"))
        assertNull(ReleaseDateFormat.normalize("14 March 2019"))
        assertNull(ReleaseDateFormat.normalize(null))
    }

    @Test
    fun `normalize rejects a canonical shape that is not a real date`() {
        // Strict, unlike parse: a stored value is meant to be canonical already,
        // so silently coarsening it would hide corruption rather than surface it.
        assertNull(ReleaseDateFormat.normalize("2019-13"))
        assertNull(ReleaseDateFormat.normalize("2019-02-31"))
        assertNull(ReleaseDateFormat.normalize("2019-00"))
    }

    @Test
    fun `display degrades with the stored precision`() {
        assertEquals("14 March 2019", ReleaseDateFormat.display("2019-03-14"))
        assertEquals("March 2019", ReleaseDateFormat.display("2019-03"))
        assertEquals("2019", ReleaseDateFormat.display("2019"))
        assertNull(ReleaseDateFormat.display(null))
        assertNull(ReleaseDateFormat.display(""))
    }

    @Test
    fun `year extracts the sortable year`() {
        assertEquals(2019, ReleaseDateFormat.year("2019-03-14"))
        assertEquals(2019, ReleaseDateFormat.year("2019"))
        assertNull(ReleaseDateFormat.year("nonsense"))
    }
}
