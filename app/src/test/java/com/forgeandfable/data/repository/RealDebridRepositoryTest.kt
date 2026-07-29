package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.remote.model.RealDebridTorrentFile
import com.forgeandfable.data.remote.model.RealDebridUnrestrictResponse
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun mapsMultiFileAudioTorrentToSingleGroupedAudiobook() {
        val repository = RealDebridRepository(FakeRealDebridApi())
        val items = repository.mapRemoteTorrentToItems(
            RealDebridTorrent(
                id = "rd-99",
                filename = "The Life We Bury by Allen Eskens",
                bytes = 100_000,
                links = listOf(
                    "https://real-debrid.example/part01",
                    "https://real-debrid.example/part02",
                    "https://real-debrid.example/part03",
                ),
                files = listOf(
                    RealDebridTorrentFile(id = 3, path = "/Book/The Life We Bury-Part03.mp3", bytes = 30_000),
                    RealDebridTorrentFile(id = 1, path = "/Book/The Life We Bury-Part01.mp3", bytes = 36_000),
                    RealDebridTorrentFile(id = 2, path = "/Book/The Life We Bury-Part02.mp3", bytes = 34_000),
                ),
            ),
        )

        assertEquals(1, items.size)
        val audiobook = items.single()
        assertEquals(ContentSource.REAL_DEBRID, audiobook.source)
        assertEquals("realdebrid:torrent:rd-99", audiobook.sourceId)
        assertEquals("The Life We Bury", audiobook.title)
        assertEquals("Allen Eskens", audiobook.author)
        assertEquals(MediaType.AUDIOBOOK, audiobook.mediaType)
        assertEquals(MediaFormat.MP3, audiobook.format)
        assertEquals(100_000, audiobook.fileSize)
        assertEquals("rd-99", audiobook.realDebridTorrentId)
        assertNull(audiobook.realDebridFileId)
        assertEquals(listOf(1, 2, 3), DebridAudioParts.decode(audiobook.torBoxAudioParts).map { it.id })
    }

    @Test
    fun resolvesGroupedAudioBySelectingAllFilesAndUnrestrictingEachLink() {
        val api = FakeRealDebridApi(
            torrent = RealDebridTorrent(
                id = "rd-100",
                filename = "Grouped",
                links = listOf(
                    "https://real-debrid.example/link01",
                    "https://real-debrid.example/link02",
                ),
                files = listOf(
                    RealDebridTorrentFile(id = 10, path = "/Grouped/Part01.mp3", bytes = 1_000),
                    RealDebridTorrentFile(id = 11, path = "/Grouped/Part02.mp3", bytes = 2_000),
                ),
            ),
        )
        val repository = RealDebridRepository(api)

        val result = runBlocking {
            repository.resolveGroupedAudioDownloadUrls(
                torrentId = "rd-100",
                files = listOf(
                    RealDebridDownloadableFile(
                        id = 10,
                        name = "Part01.mp3",
                        path = "/Grouped/Part01.mp3",
                        size = 1_000,
                        mediaType = MediaType.AUDIOBOOK,
                        format = MediaFormat.MP3,
                    ),
                    RealDebridDownloadableFile(
                        id = 11,
                        name = "Part02.mp3",
                        path = "/Grouped/Part02.mp3",
                        size = 2_000,
                        mediaType = MediaType.AUDIOBOOK,
                        format = MediaFormat.MP3,
                    ),
                ),
            ).getOrThrow()
        }

        assertEquals("10,11", api.selectedFiles)
        assertEquals(
            listOf("https://real-debrid.example/link01", "https://real-debrid.example/link02"),
            api.unrestrictedLinks,
        )
        assertEquals(
            listOf("https://real-debrid.example/download/link01", "https://real-debrid.example/download/link02"),
            result.map { it.downloadUrl },
        )
        assertEquals(listOf(10, 11), result.mapNotNull { it.file?.id })
    }

    @Test
    fun resolveGroupedAudioDownloadUrlsPreservesCallerFileIdOrderDespiteSyntheticNames() {
        val api = FakeRealDebridApi(
            torrent = RealDebridTorrent(
                id = "rd-order",
                filename = "Grouped",
                links = listOf(
                    "https://real-debrid.example/link10",
                    "https://real-debrid.example/link5",
                ),
                files = listOf(
                    RealDebridTorrentFile(id = 5, path = "/Grouped/Chapter10.mp3", bytes = 1_000),
                    RealDebridTorrentFile(id = 10, path = "/Grouped/Chapter02.mp3", bytes = 2_000),
                ),
            ),
        )
        val repository = RealDebridRepository(api)

        // Request order matches chapter filename order (10 then 5), not ID ascending.
        val result = runBlocking {
            repository.resolveGroupedAudioDownloadUrls(
                torrentId = "rd-order",
                files = listOf(
                    RealDebridDownloadableFile(
                        id = 10,
                        name = "part-10",
                        size = 2_000,
                        mediaType = MediaType.AUDIOBOOK,
                        format = MediaFormat.MP3,
                    ),
                    RealDebridDownloadableFile(
                        id = 5,
                        name = "part-5",
                        size = 1_000,
                        mediaType = MediaType.AUDIOBOOK,
                        format = MediaFormat.MP3,
                    ),
                ),
            ).getOrThrow()
        }

        assertEquals("10,5", api.selectedFiles)
        assertEquals(listOf(10, 5), result.mapNotNull { it.file?.id })
    }

    @Test
    fun mapsLinkIndexBySelectedFileOrderWhenUnselectedFilesAreInterleaved() {
        val repository = RealDebridRepository(FakeRealDebridApi())
        // Real-Debrid returns one link per selected file, in file order.
        // file id 5 -> links[0], file id 7 -> links[1]. The unselected epub (id 6)
        // sits between them and must NOT steal the second audio link.
        val files = repository.listDownloadableFiles(
            RealDebridTorrent(
                id = "rd-mixed",
                links = listOf(
                    "https://real-debrid.example/part01",
                    "https://real-debrid.example/part02",
                ),
                files = listOf(
                    RealDebridTorrentFile(id = 5, path = "/Book/Part01.mp3", bytes = 1_000, selected = 1),
                    RealDebridTorrentFile(id = 6, path = "/Book/readme.epub", bytes = 500, selected = 0),
                    RealDebridTorrentFile(id = 7, path = "/Book/Part02.mp3", bytes = 2_000, selected = 1),
                ),
            ),
        )

        val linkIndexById = files.associate { it.id to it.linkIndex }
        assertEquals(0, linkIndexById[5])
        // Unselected file has no corresponding link.
        assertNull(linkIndexById[6])
        assertEquals(1, linkIndexById[7])
    }

    private class FakeRealDebridApi(
        private val torrent: RealDebridTorrent? = null,
    ) : RealDebridApi {
        var selectedFiles: String? = null
        val unrestrictedLinks = mutableListOf<String>()

        override suspend fun getUser(): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun getUser(authorization: String): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun torrents(): Response<List<RealDebridTorrent>> = throw NotImplementedError()

        override suspend fun torrentInfo(id: String): Response<RealDebridTorrent> =
            torrent?.let { Response.success(it) } ?: throw NotImplementedError()

        override suspend fun instantAvailability(hash: String): Response<ResponseBody> = throw NotImplementedError()

        override suspend fun addMagnet(magnet: String) =
            throw NotImplementedError()

        override suspend fun selectFiles(id: String, files: String): Response<ResponseBody> {
            selectedFiles = files
            return Response.success("".toResponseBody(null))
        }

        override suspend fun unrestrictLink(link: String): Response<RealDebridUnrestrictResponse> {
            unrestrictedLinks += link
            return Response.success(
                RealDebridUnrestrictResponse(
                    filename = link.substringAfterLast("/"),
                    download = "https://real-debrid.example/download/${link.substringAfterLast("/")}",
                ),
            )
        }
    }
}
