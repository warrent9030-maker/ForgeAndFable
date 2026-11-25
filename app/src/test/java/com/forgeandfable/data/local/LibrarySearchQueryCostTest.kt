package com.forgeandfable.data.local

import com.forgeandfable.data.repository.LibraryRepository
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.sqlite.ProgressHandler

/**
 * Cost of the library's search query against a seeded library.
 *
 * Room needs an Android SQLite implementation, so this test drives a desktop
 * SQLite with the table and indexes from the exported v29 schema and runs the
 * SQL that `LibraryItemDao.searchWithProgress` carries. It is the evidence for
 * two claims that unit tests elsewhere cannot make: the bounded query returns a
 * fixed number of rows and its execution plan stops at the `LIMIT` instead of
 * sorting every match.
 */
class LibrarySearchQueryCostTest {

    private val databases = mutableListOf<File>()

    @After
    fun cleanUp() {
        databases.forEach { File(it.path).delete() }
    }

    @Test
    fun boundedSearchWithOrderIndexAvoidsSortingEveryMatch() {
        val libraryRows = 20_000
        val unbounded = seededDatabase(libraryRows, withOrderIndexes = false)
        val bounded = seededDatabase(libraryRows, withOrderIndexes = true)

        // The predicate is unchanged from the original query; only the ordering
        // tiebreaker and the LIMIT are new.
        val unboundedSql = """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC
        """.trimIndent()
        val boundedSql = """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC, id DESC
            LIMIT ?
        """.trimIndent()

        val beforePlan = plan(unbounded, unboundedSql, listOf("dragon", "dragon", "dragon"))
        val afterPlan = plan(bounded, boundedSql, listOf("dragon", "dragon", "dragon", LIMIT))
        val before = measureQuery(unbounded, unboundedSql, listOf("dragon", "dragon", "dragon"))
        val after = measureQuery(bounded, boundedSql, listOf("dragon", "dragon", "dragon", LIMIT))

        val table = """
            |
            |  library rows: $libraryRows, query "dragon"
            |  before  $before: $beforePlan
            |  after   $after: $afterPlan
            |
        """.trimMargin()
        println(table)

        assertTrue("before should sort every match: $beforePlan", beforePlan.contains("TEMP B-TREE"))
        assertTrue(
            "after should read in index order: $afterPlan",
            afterPlan.contains("USING INDEX index_library_items_added_at"),
        )
        assertFalse("after must not sort: $afterPlan", afterPlan.contains("TEMP B-TREE"))
        assertTrue("fixture should exceed the search limit", before.rows > LIMIT)
        assertEquals(LIMIT, after.rows)
        assertTrue("after should do less work: before=$before after=$after", after.steps < before.steps)
    }

    @Test
    fun boundedSearchCostDoesNotFollowLibrarySize() {
        // Deterministic inserts and descending added_at make the small fixture a prefix of the large one.
        // "silent" fills the page within that prefix in both fixtures.
        val term = "silent"
        val sql = """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC, id DESC
            LIMIT ?
        """.trimIndent()
        val params = listOf(term, term, term, LIMIT)

        val small = seededDatabase(1_000, withOrderIndexes = true)
        val large = seededDatabase(20_000, withOrderIndexes = true)
        val smallCost = measureQuery(small, sql, params)
        val largeCost = measureQuery(large, sql, params)

        assertEquals(LIMIT, smallCost.rows)
        assertTrue("query must execute enough instructions to measure", smallCost.steps > 0)
        assertEquals("bounded search should do the same work", smallCost, largeCost)
    }

    @Test
    fun boundedSearchReturnsTheSameRowsAsTheUnboundedQueryUpToTheLimit() {
        val connection = seededDatabase(1_000, withOrderIndexes = true)
        val term = "silent"

        val unboundedIds = ids(
            connection,
            """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC
            """.trimIndent(),
            listOf(term, term, term),
        )
        val boundedIds = ids(
            connection,
            """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC, id DESC
            LIMIT ?
            """.trimIndent(),
            listOf(term, term, term, LIMIT),
        )

        assertEquals("search should keep matching the same rows", unboundedIds.take(LIMIT), boundedIds)
        assertTrue("fixture should exceed one page of results", unboundedIds.size > LIMIT)
    }

    @Test
    fun everyLibrarySortUsesAnIndexFromTheExportedSchema() {
        val connection = seededDatabase(200, withOrderIndexes = true)
        val plans = mapOf(
            "library order" to "SELECT * FROM library_items ORDER BY last_opened_at DESC, added_at DESC",
            "search bound" to
                "SELECT * FROM library_items WHERE title LIKE '%x%' " +
                "ORDER BY added_at DESC, id DESC LIMIT 200",
            "download queue" to
                "SELECT * FROM library_items WHERE download_status = 'PAUSED' " +
                "AND download_cancellation_requested = 0 ORDER BY added_at ASC",
        )
        plans.forEach { (label, sql) ->
            val plan = plan(connection, sql, emptyList())
            println("  $label: $plan")
            assertFalse("$label still sorts in a temp b-tree: $plan", plan.contains("TEMP B-TREE"))
        }
    }

    @Test
    fun filteredSearchKeepsMatchesTheUnfilteredBoundWouldTruncate() {
        // One audiobook sits below more than a page of matching ebooks: bounding
        // before filtering would drop it, so the Audio tab would show nothing.
        val audiobookIndex = 690
        val connection = seededDatabase(
            rows = 700,
            withOrderIndexes = true,
            mediaTypeOf = { index -> if (index == audiobookIndex) "AUDIOBOOK" else "EBOOK" },
        )
        val audiobookId = (audiobookIndex + 1).toLong()

        val unfiltered = ids(
            connection,
            """
            SELECT * FROM library_items
            WHERE title LIKE '%' || ? || '%'
               OR author LIKE '%' || ? || '%'
               OR local_file_path LIKE '%' || ? || '%'
            ORDER BY added_at DESC, id DESC
            LIMIT ?
            """.trimIndent(),
            listOf("silent", "silent", "silent", LIMIT),
        )
        val audiobookTab = ids(
            connection,
            """
            SELECT * FROM library_items
            WHERE (title LIKE '%' || ? || '%'
                OR author LIKE '%' || ? || '%'
                OR local_file_path LIKE '%' || ? || '%')
              AND media_type = ?
            ORDER BY added_at DESC, id DESC
            LIMIT ?
            """.trimIndent(),
            listOf("silent", "silent", "silent", "AUDIOBOOK", LIMIT),
        )
        assertFalse("the audiobook should be outside the unfiltered bound", unfiltered.contains(audiobookId))
        assertEquals("the audio tab must keep its own match", listOf(audiobookId), audiobookTab)
    }

    @Test
    fun filteredSearchPlanStillReadsInOrderIndexOrder() {
        val connection = seededDatabase(200, withOrderIndexes = true)
        val plan = plan(
            connection,
            "SELECT * FROM library_items " +
                "WHERE (title LIKE '%x%' OR author LIKE '%x%' OR local_file_path LIKE '%x%') " +
                "AND (? IS NULL OR media_type = ?) " +
                "AND (? = 1 OR (is_finished = 0 AND NOT EXISTS (" +
                "SELECT 1 FROM progress WHERE progress.library_item_id = library_items.id " +
                "AND progress.is_completed = 1))) " +
                "AND (? = 1 OR (is_finished = 1 OR EXISTS (" +
                "SELECT 1 FROM progress WHERE progress.library_item_id = library_items.id " +
                "AND progress.is_completed = 1))) " +
                "ORDER BY added_at DESC, id DESC LIMIT 200",
            listOf<Any?>(null, null, 0, 1),
        )
        println("  filtered search: $plan")
        assertTrue("filtered search should keep the order index: $plan", plan.contains("USING INDEX index_library_items_added_at"))
        assertFalse("filtered search must not sort: $plan", plan.contains("TEMP B-TREE"))
    }

    private fun seededDatabase(
        rows: Int,
        withOrderIndexes: Boolean,
        mediaTypeOf: (Int) -> String = { "AUDIOBOOK" },
    ): Connection {
        val file = File.createTempFile("library-search", ".db").also { databases += it }
        val connection = DriverManager.getConnection("jdbc:sqlite:${file.path}")
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA journal_mode=OFF")
            statement.execute("PRAGMA synchronous=OFF")
            schemaStatements(withOrderIndexes).forEach(statement::execute)
            (0 until rows).chunked(500).forEach { chunk ->
                statement.execute(batchInsert(chunk, mediaTypeOf))
            }
        }
        return connection
    }

    private fun ids(connection: Connection, sql: String, params: List<Any?>): List<Long> {
        connection.prepareStatement(sql).use { statement ->
            params.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeQuery().use { result ->
                val out = mutableListOf<Long>()
                while (result.next()) out += result.getLong("id")
                return out
            }
        }
    }

    private fun plan(connection: Connection, sql: String, params: List<Any?>): String =
        connection.prepareStatement("EXPLAIN QUERY PLAN $sql").use { statement ->
            params.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeQuery().use { result ->
                val steps = mutableListOf<String>()
                while (result.next()) steps += result.getString("detail")
                steps.joinToString(" / ")
            }
        }

    private data class QueryCost(val rows: Int, val steps: Int)

    private fun measureQuery(connection: Connection, sql: String, params: List<Any?>): QueryCost {
        // SQLite reports progress every 100 VM instructions, independent of runner load.
        var steps = 0
        ProgressHandler.setHandler(connection, 100, object : ProgressHandler() {
            override fun progress(): Int {
                steps += 100
                return 0
            }
        })
        return try {
            QueryCost(ids(connection, sql, params).size, steps)
        } finally {
            ProgressHandler.clearHandler(connection)
        }
    }

    /**
     * CREATE TABLE and index statements exactly as exported for schema v29.
     *
     * Read as text rather than through `org.json`, which is a stub in JVM unit
     * tests. Only the `createSql` values matter here, and the expected counts are
     * asserted so a change in the export format fails instead of measuring nothing.
     */
    private fun schemaStatements(withOrderIndexes: Boolean): List<String> {
        val createSqls = Regex("\"createSql\":\\s*\"([^\"]+)\"")
            .findAll(schemaFile("29.json").readText())
            .map { match -> match.groupValues[1] }
            .toList()
        val table = createSqls.single { it.startsWith("CREATE TABLE") && it.contains("edition_group_id") }
        // progress is needed by the finished filter's EXISTS subquery.
        val progressTable = createSqls.single {
            it.startsWith("CREATE TABLE") && it.contains("`mirrored_from_item_id`")
        }
        val indices = createSqls.filter { it.startsWith("CREATE") && it.contains("INDEX") && it.contains("`index_library_items_") }
        val progressIndices = createSqls.filter {
            it.startsWith("CREATE") && it.contains("INDEX") && it.contains("`index_progress_")
        }
        assertEquals("unexpected index count in the exported schema", 6, indices.size)
        val libraryStatements = listOf(table) + indices.filterNot { created ->
            !withOrderIndexes && created.contains("`added_at`")
        }
        return libraryStatements.map { it.replace("\${TABLE_NAME}", "library_items") } +
            (listOf(progressTable) + progressIndices).map { it.replace("\${TABLE_NAME}", "progress") }
    }

    private fun schemaFile(name: String): File =
        listOf(File("schemas/com.forgeandfable.data.local.AppDatabase/$name"), File("app/schemas/com.forgeandfable.data.local.AppDatabase/$name"))
            .firstOrNull(File::exists)
            ?: error("exported schema $name not found from ${File(".").absolutePath}")

    private fun batchInsert(indices: List<Int>, mediaTypeOf: (Int) -> String): String {
        val words = (
            "the dragon night river glass whisper iron empire garden winter broken lantern silent " +
                "road memory hollow crown ember salt pale sons daughters map atlas deep meadow storm ash"
            ).split(' ')
        val authors = listOf("Ada Quill", "Bram Tolliver", "Cora Quent", "Dane Marsh", "Elin Forsyth")
        val random = Random(7)
        val values = indices.joinToString(",") { index ->
            // Every third title carries a known term, so the truncation test does
            // not depend on how often the random words happen to collide.
            val title = (0 until 3).joinToString(" ") { words[random.nextInt(words.size)] }
                .replaceFirstChar { it.uppercase() } + if (index % 3 == 0) " Silent" else ""
            val description = (0 until 70).joinToString(" ") { words[random.nextInt(words.size)] }
            val addedAt = 1_700_000_000_000L - index * 60_000L
            val path = if (index % 2 == 0) "'/storage/emulated/0/Books/$title.m4b'" else "NULL"
            "(${index + 1}, '${title.replace("'", "''")}', '${authors[index % authors.size]}', 'Narrator', " +
                "'en-GB', 0, '', '$description', 'Fantasy', '', NULL, NULL, " +
                "'${mediaTypeOf(index)}', 'M4B', " +
                "'LOCAL', 'seed-$index', 1024, 3600000, 0, $addedAt, " +
                "${if (index % 3 == 0) "NULL" else addedAt}, 0, NULL, $path, NULL, NULL, NULL, NULL, " +
                "NULL, NULL, NULL, 'NONE', NULL, 0, 0, 0, NULL, NULL, NULL)"
        }
        return """
            INSERT INTO library_items (
                id, title, author, narrator, language, abridged, edition, description, genres,
                series_name, series_number, cover_url, media_type, format, source, source_id,
                file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                real_debrid_file_id, download_status, download_error, download_progress,
                retry_count, download_cancellation_requested, audiobookDeliveryOverride,
                release_date, edition_group_id
            ) VALUES $values
        """.trimIndent()
    }

    private companion object {
        /** Mirrors [LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT]. */
        val LIMIT = LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT
    }
}
