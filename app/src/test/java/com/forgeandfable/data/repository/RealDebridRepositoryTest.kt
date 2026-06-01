package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.remote.model.RealDebridTorrentFile
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class RealDebridRepositoryTest {

    @Test
    fun mapsRemoteTorrentFilesToInboxLibraryItems() {
        val repository = RealDebridRepository(FakeRealDebridApi())
        val items = repository.mapRemoteTorrentToItems(
            RealDebridTorrent(
                id = "rd-42",
                filename = "Project Hail Mary",
                bytes = 123_456,
                links = listOf("https://real-debrid.example/download.m4b"),
                files = listOf(
                    RealDebridTorrentFile(
                        id = 7,
                        path = "/Project Hail Mary by Andy Weir.m4b",
                        bytes = 123_456,
                    ),
                ),
            ),
        )

        assertEquals(1, items.size)
        val item = items.first()
        assertEquals(ContentSource.REAL_DEBRID, item.source)
        assertEquals("realdebrid:torrent:rd-42:file:7", item.sourceId)
        assertEquals("Project Hail Mary", item.title)
        assertEquals("Andy Weir", item.author)
        assertEquals(MediaType.AUDIOBOOK, item.mediaType)
        assertEquals(MediaFormat.M4B, item.format)
        assertEquals("rd-42", item.realDebridTorrentId)
        assertEquals(7, item.realDebridFileId)
        assertEquals("https://real-debrid.example/download.m4b", item.remoteUrl)
    }

    private class FakeRealDebridApi : RealDebridApi {
        override suspend fun getUser(): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun getUser(authorization: String): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun torrents(): Response<List<RealDebridTorrent>> = throw NotImplementedError()

        override suspend fun torrentInfo(id: String): Response<RealDebridTorrent> = throw NotImplementedError()

        override suspend fun instantAvailability(hash: String): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun addMagnet(magnet: String) =
            throw NotImplementedError()

        override suspend fun selectFiles(id: String, files: String): Response<ResponseBody> =
            throw NotImplementedError()

        override suspend fun unrestrictLink(link: String) =
            throw NotImplementedError()
    }
}
