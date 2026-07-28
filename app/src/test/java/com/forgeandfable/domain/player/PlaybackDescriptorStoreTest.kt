package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDescriptorStoreTest {
    @Test fun `old descriptor without identity decodes safely`() {
        val decoded = PlaybackDescriptorCodec.decode("""{"libraryItemId":7,"urls":["/tmp/book.m4b"],"title":"Book","positionMs":12}""")
        assertNotNull(decoded)
        assertNull(decoded!!.refreshIdentity)
    }

    @Test fun `remote identity serialization contains no URL or token`() {
        val descriptor = PlaybackDescriptor(
            libraryItemId = 7,
            urls = listOf("https://cdn.test/book.m4b?token=secret&X-Amz-Signature=signed"),
            title = "Book",
            coverUrl = "https://cdn.test/cover.jpg?token=cover-secret",
            refreshIdentity = PlaybackRefreshIdentity("REAL_DEBRID", "torrent-7", listOf("12")),
        )
        val encoded = PlaybackDescriptorCodec.encode(descriptor)
        assertFalse(encoded.contains("token"))
        assertFalse(encoded.contains("X-Amz"))
        assertFalse(encoded.contains("https://"))
        assertTrue(encoded.contains("torrent-7"))
    }
}
