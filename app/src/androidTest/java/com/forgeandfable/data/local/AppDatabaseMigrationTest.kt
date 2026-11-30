package com.forgeandfable.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.data.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "migration-v20-to-latest"
    private val v23DatabaseName = "migration-v23-to-v24"
    private val v24DatabaseName = "migration-v24-to-v25"
    private val v25DatabaseName = "migration-v25-to-v26"
    private val v26DatabaseName = "migration-v26-to-v27"
    private val v27DatabaseName = "migration-v27-to-v28"
    private val v28DatabaseName = "migration-v28-to-v29"
    private val v29IndexesDatabaseName = "migration-v29-indexes-to-v30"
    private val v29StreamPrepareDatabaseName = "migration-v29-stream-prepare-to-v30"
    private val v28ToLatestDatabaseName = "migration-v28-to-latest"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java.name,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Before
    fun cleanUpBeforeTest() {
        cleanUp()
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(databaseName)
        context.deleteDatabase(v23DatabaseName)
        context.deleteDatabase(v24DatabaseName)
        context.deleteDatabase(v25DatabaseName)
        context.deleteDatabase(v26DatabaseName)
        context.deleteDatabase(v27DatabaseName)
        context.deleteDatabase(v28DatabaseName)
        context.deleteDatabase(v29IndexesDatabaseName)
        context.deleteDatabase(v29StreamPrepareDatabaseName)
        context.deleteDatabase(v28ToLatestDatabaseName)
    }

    @Test
    fun migrateV20ToLatest_preservesCoreDataAndAddsAudiobookDefaultsAndHistory() {
        helper.createDatabase(databaseName, 20).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, description, genres, series_name, series_number,
                    cover_url, media_type, format, source, source_id, file_size, duration_ms,
                    page_count, added_at, last_opened_at, is_finished, remote_url,
                    local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id,
                    real_debrid_torrent_id, real_debrid_file_id, download_status,
                    download_error, retry_count
                ) VALUES (
                    41, 'Migration Book', 'Legacy Author', 'kept description', 'Fantasy',
                    'Legacy Series', 2.0, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL', 'legacy-41',
                    123456, 7200000, 0, 1700000000000, 1700000010000, 0, NULL,
                    '/books/migration.m4b', NULL, NULL, NULL, 321, 654, NULL, NULL,
                    'COMPLETED', NULL, 2
                )""".trimIndent(),
            )
            execSQL(
                """INSERT INTO progress (
                    id, library_item_id, progress, current_chapter, chapter_index,
                    current_page, position_ms, last_updated_at, is_completed
                ) VALUES (7, 41, 0.35, 'Chapter Four', 3, 0, 2520000, 1700000020000, 0)""".trimIndent(),
            )
            execSQL(
                """INSERT INTO user_settings (
                    id, tor_box_enabled, real_debrid_enabled, playback_speed,
                    resume_rewind_seconds, font_size, font_family, download_quality,
                    auto_download, allow_mobile_data_downloads,
                    loudness_normalization_enabled, shake_reset_window_start,
                    shake_reset_window_end, fade_out_at_chapter_end, daily_page_goal,
                    daily_minutes_goal, weekly_page_goal, weekly_minutes_goal, kindle_email
                ) VALUES (
                    1, 1, 0, 1.35, 12, 20, 'SERIF', 'HIGH', 1, 0, 1,
                    NULL, NULL, 1, 25, 45, 150, 240, 'reader@example.com'
                )""".trimIndent(),
            )
            close()
        }

        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29,
                AppDatabase.MIGRATION_29_30,
            )
            .build()

        // Opening Room performs its generated latest-schema validation, including tables,
        // columns, foreign keys and indices. A mismatch throws before these assertions run.
        val db = migrated.openHelper.writableDatabase

        db.query(
            "SELECT title, author, narrator, language, abridged, edition, retry_count, " +
                "download_cancellation_requested, torbox_torrent_id, torbox_file_id " +
                "FROM library_items WHERE id = 41",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Migration Book", cursor.getString(0))
            assertEquals("Legacy Author", cursor.getString(1))
            assertEquals("", cursor.getString(2))
            assertEquals("", cursor.getString(3))
            assertTrue(cursor.isNull(4))
            assertEquals("", cursor.getString(5))
            assertEquals(2, cursor.getInt(6))
            assertEquals(0, cursor.getInt(7))
            assertEquals(321, cursor.getInt(8))
            assertEquals(654, cursor.getInt(9))
        }

        db.query(
            "SELECT progress, chapter_index, position_ms FROM progress WHERE library_item_id = 41",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.35f, cursor.getFloat(0), 0.0001f)
            assertEquals(3, cursor.getInt(1))
            assertEquals(2520000L, cursor.getLong(2))
        }

        db.query(
            "SELECT playback_speed, resume_rewind_seconds, kindle_email " +
                ", audiobookDeliveryPreference FROM user_settings WHERE id = 1",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1.35f, cursor.getFloat(0), 0.0001f)
            assertEquals(12, cursor.getInt(1))
            assertEquals("reader@example.com", cursor.getString(2))
            assertEquals("STREAM_FIRST", cursor.getString(3))
        }

        db.query(
            "SELECT audiobookDeliveryOverride, download_progress FROM library_items WHERE id = 41",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertEquals(0f, cursor.getFloat(1), 0.0001f)
        }

        db.query("PRAGMA table_info(listening_position_history)").use { cursor ->
            val columns = mutableSetOf<String>()
            while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
            assertEquals(
                setOf("id", "library_item_id", "position_ms", "duration_ms", "recorded_at"),
                columns,
            )
        }
        db.query("SELECT COUNT(*) FROM listening_position_history").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        db.query("PRAGMA foreign_key_list(listening_position_history)").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("library_items", cursor.getString(cursor.getColumnIndexOrThrow("table")))
            assertEquals("CASCADE", cursor.getString(cursor.getColumnIndexOrThrow("on_delete")))
        }
        db.query("PRAGMA index_list(listening_position_history)").use { cursor ->
            val indices = mutableSetOf<String>()
            while (cursor.moveToNext()) indices += cursor.getString(cursor.getColumnIndexOrThrow("name"))
            assertTrue(indices.contains("index_listening_position_history_library_item_id"))
            assertTrue(indices.contains("index_listening_position_history_library_item_id_recorded_at"))
            assertFalse(indices.isEmpty())
        }

        migrated.close()
    }

    @Test
    fun migrateV23ToV24_preservesRowsAndAppliesDeliveryDefaults() {
        helper.createDatabase(v23DatabaseName, 23).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, narrator, language, abridged, edition, description, genres,
                    series_name, series_number, cover_url, media_type, format, source, source_id,
                    file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                    remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                    real_debrid_file_id, download_status, download_error, retry_count,
                    download_cancellation_requested
                ) VALUES (
                    51, 'v23 Book', 'v23 Author', 'v23 Narrator', 'en-GB', 0, 'First edition',
                    'description', 'Fantasy', 'Series', 1.0, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL',
                    'v23-51', 9876, 3600000, 0, 1700000000000, NULL, 0, NULL, NULL, NULL, NULL,
                    NULL, NULL, NULL, NULL, NULL, 'COMPLETED', NULL, 4, 0
                )""".trimIndent(),
            )
            execSQL(
                """INSERT INTO progress (
                    id, library_item_id, progress, current_chapter, chapter_index,
                    current_page, position_ms, last_updated_at, is_completed
                ) VALUES (8, 51, 0.6, 'Chapter Six', 5, 0, 2160000, 1700000030000, 0)""".trimIndent(),
            )
            execSQL(
                """INSERT INTO user_settings (
                    id, tor_box_enabled, real_debrid_enabled, playback_speed,
                    resume_rewind_seconds, font_size, font_family, download_quality,
                    auto_download, allow_mobile_data_downloads,
                    loudness_normalization_enabled, shake_reset_window_start,
                    shake_reset_window_end, fade_out_at_chapter_end, daily_page_goal,
                    daily_minutes_goal, weekly_page_goal, weekly_minutes_goal, kindle_email
                ) VALUES (
                    1, 0, 1, 1.1, 10, 18, 'INTER', 'MEDIUM', 0, 1, 1,
                    NULL, NULL, 0, 10, 20, 60, 120, 'v23@example.test'
                )""".trimIndent(),
            )
            close()
        }

        // runMigrationsAndValidate uses the real exported v24 schema, so a successful return
        // covers Room's generated latest-schema validation as well as migration execution.
        val migrated = helper.runMigrationsAndValidate(
            v23DatabaseName,
            24,
            true,
            AppDatabase.MIGRATION_23_24,
        )

        migrated.query(
            "SELECT title, author, download_status, retry_count, " +
                "audiobookDeliveryOverride FROM library_items WHERE id = 51",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v23 Book", cursor.getString(0))
            assertEquals("v23 Author", cursor.getString(1))
            assertEquals("COMPLETED", cursor.getString(2))
            assertEquals(4, cursor.getInt(3))
            assertTrue(cursor.isNull(4))
        }
        migrated.query(
            "SELECT progress, position_ms FROM progress WHERE library_item_id = 51",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.6f, cursor.getFloat(0), 0.0001f)
            assertEquals(2160000L, cursor.getLong(1))
        }
        migrated.query(
            "SELECT audiobookDeliveryPreference FROM user_settings WHERE id = 1",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("STREAM_FIRST", cursor.getString(0))
        }
        migrated.close()
    }

    @Test
    fun migrateV24ToV25_preservesRowsAndDefaultsDownloadProgressToZero() {
        helper.createDatabase(v24DatabaseName, 24).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, narrator, language, abridged, edition, description, genres,
                    series_name, series_number, cover_url, media_type, format, source, source_id,
                    file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                    remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                    real_debrid_file_id, download_status, download_error, retry_count,
                    download_cancellation_requested, audiobookDeliveryOverride
                ) VALUES (
                    61, 'v24 Book', 'v24 Author', 'v24 Narrator', 'en-US', 0, 'Second edition',
                    'description', 'History', 'Series', 2.0, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL',
                    'v24-61', 4242, 1800000, 0, 1700000000000, NULL, 0, NULL, NULL, NULL, NULL,
                    NULL, NULL, NULL, NULL, NULL, 'DOWNLOADING', NULL, 1, 0, NULL
                )""".trimIndent(),
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v24DatabaseName,
            25,
            true,
            AppDatabase.MIGRATION_24_25,
        )

        // An in-flight download predating the column starts at 0% rather than
        // inheriting a bogus value; the worker overwrites it on the next tick.
        migrated.query(
            "SELECT title, download_status, retry_count, download_progress " +
                "FROM library_items WHERE id = 61",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v24 Book", cursor.getString(0))
            assertEquals("DOWNLOADING", cursor.getString(1))
            assertEquals(1, cursor.getInt(2))
            assertEquals(0f, cursor.getFloat(3), 0.0001f)
        }
        migrated.close()
    }

    @Test
    fun migrateV25ToV26_rebuildsLibraryItemsAndPreservesRows() {
        helper.createDatabase(v25DatabaseName, 25).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, narrator, language, abridged, edition, description, genres,
                    series_name, series_number, cover_url, media_type, format, source, source_id,
                    file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                    remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                    real_debrid_file_id, download_status, download_error, download_progress,
                    retry_count, download_cancellation_requested, audiobookDeliveryOverride
                ) VALUES (
                    71, 'v25 Book', 'v25 Author', 'v25 Narrator', 'en-US', 0, 'Third edition',
                    'description', 'Sci-Fi', 'Series', 3.0, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL',
                    'v25-71', 8484, 3600000, 0, 1700000000000, NULL, 0, NULL, NULL, NULL, NULL,
                    NULL, 123, 456, NULL, NULL, 'COMPLETED', NULL, 1.0, 0, 0, 'FORCE_STREAM'
                )""".trimIndent(),
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v25DatabaseName,
            26,
            true,
            AppDatabase.MIGRATION_25_26,
        )

        migrated.query(
            "SELECT title, author, download_status, download_progress, audiobookDeliveryOverride " +
                "FROM library_items WHERE id = 71",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v25 Book", cursor.getString(0))
            assertEquals("v25 Author", cursor.getString(1))
            assertEquals("COMPLETED", cursor.getString(2))
            assertEquals(1.0f, cursor.getFloat(3), 0.0001f)
            assertEquals("FORCE_STREAM", cursor.getString(4))
        }
        migrated.close()
    }

    @Test
    fun migrateV26ToV27_addsReleaseDateWithoutDisturbingExistingRows() {
        helper.createDatabase(v26DatabaseName, 26).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, narrator, language, abridged, edition, description, genres,
                    series_name, series_number, cover_url, media_type, format, source, source_id,
                    file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                    remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                    real_debrid_file_id, download_status, download_error, download_progress,
                    retry_count, download_cancellation_requested, audiobookDeliveryOverride
                ) VALUES (
                    83, 'v26 Book', 'v26 Author', 'v26 Narrator', 'en-GB', 0, 'First edition',
                    'description', 'Fantasy', 'Series', 1.0, 'https://example.test/cover.jpg',
                    'EBOOK', 'EPUB', 'LOCAL', 'v26-83', 4242, 0, 310, 1700000000000, NULL, 0,
                    NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'COMPLETED', NULL,
                    1.0, 0, 0, NULL
                )""".trimIndent(),
            )
            close()
        }

        // runMigrationsAndValidate compares the migrated database against the
        // exported v27 schema, so a release_date declared with a defaultValue the
        // bare ALTER TABLE cannot produce would fail here rather than in the field.
        val migrated = helper.runMigrationsAndValidate(
            v26DatabaseName,
            27,
            true,
            AppDatabase.MIGRATION_26_27,
        )

        migrated.query(
            "SELECT title, cover_url, release_date FROM library_items WHERE id = 83",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v26 Book", cursor.getString(0))
            assertEquals("https://example.test/cover.jpg", cursor.getString(1))
            // Existing books have no known publication date until one is entered.
            assertTrue(cursor.isNull(2))
        }
        migrated.close()
    }

    @Test
    fun migrateV27ToV28_addsNullEditionLinkColumnsWithoutTouchingRows() {
        helper.createDatabase(v27DatabaseName, 27).apply {
            execSQL(
                """INSERT INTO library_items (
                    id, title, author, narrator, language, abridged, edition, description, genres,
                    series_name, series_number, cover_url, media_type, format, source, source_id,
                    file_size, duration_ms, page_count, added_at, last_opened_at, is_finished,
                    remote_url, local_file_path, local_part_paths, local_part_durations_ms,
                    torbox_audio_parts, torbox_torrent_id, torbox_file_id, real_debrid_torrent_id,
                    real_debrid_file_id, download_status, download_error, download_progress,
                    retry_count, download_cancellation_requested, audiobookDeliveryOverride
                ) VALUES (
                    81, 'v27 Book', 'v27 Author', '', 'en-US', 0, '', 'description', 'Fantasy',
                    '', NULL, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL', 'v27-81', 100, 3600000, 0,
                    1700000000000, NULL, 0, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
                    'NONE', NULL, 0, 0, 0, NULL
                )""".trimIndent(),
            )
            execSQL(
                """INSERT INTO progress (
                    id, library_item_id, progress, current_chapter, chapter_index,
                    current_page, position_ms, last_updated_at, is_completed
                ) VALUES (9, 81, 0.4, 'Chapter Two', 1, 0, 1440000, 1700000020000, 0)""".trimIndent(),
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v27DatabaseName,
            28,
            true,
            AppDatabase.MIGRATION_27_28,
        )

        // Existing books start unlinked, and an existing position is first-hand:
        // both new columns must come across NULL rather than fabricating a link.
        migrated.query(
            "SELECT title, edition_group_id FROM library_items WHERE id = 81",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v27 Book", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        migrated.query(
            "SELECT progress, position_ms, mirrored_from_item_id FROM progress WHERE library_item_id = 81",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.4f, cursor.getFloat(0), 0.0001f)
            assertEquals(1440000L, cursor.getLong(1))
            assertTrue(cursor.isNull(2))
        }
        migrated.close()
    }

    @Test
    fun migrateV28ToV29_indexesTheLibraryOrderKeysAndBoundsDaoSearch() {
        val seededRows = 260
        val ebookRows = 20
        helper.createDatabase(v28DatabaseName, 28).apply {
            for (index in 1..(seededRows + ebookRows)) {
                // The ebooks are the newest rows, so an unfiltered bound would
                // spend part of its 200 rows on them and a tab filter applied
                // after the bound would lose audiobooks to truncation.
                val mediaType = if (index > seededRows) "EBOOK" else "AUDIOBOOK"
                execSQL(
                    """INSERT INTO library_items (
                        id, title, author, narrator, language, abridged, edition, description,
                        genres, series_name, series_number, cover_url, media_type, format, source,
                        source_id, file_size, duration_ms, page_count, added_at, last_opened_at,
                        is_finished, remote_url, local_file_path, local_part_paths,
                        local_part_durations_ms, torbox_audio_parts, torbox_torrent_id,
                        torbox_file_id, real_debrid_torrent_id, real_debrid_file_id,
                        download_status, download_error, download_progress, retry_count,
                        download_cancellation_requested, audiobookDeliveryOverride, release_date,
                        edition_group_id
                    ) VALUES (
                        $index, 'Silent Library $index', 'Ada Quill', '', 'en-GB', 0, '',
                        'description', 'Fantasy', '', NULL, NULL, '$mediaType', 'M4B', 'LOCAL',
                        'v28-$index', 1024, 3600000, 0, ${1700000000000L + index}, NULL, 0,
                        NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'NONE', NULL, 0,
                        0, 0, NULL, NULL, NULL
                    )""".trimIndent(),
                )
            }
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v28DatabaseName,
            29,
            true,
            AppDatabase.MIGRATION_28_29,
        )

        val indexNames = mutableSetOf<String>()
        migrated.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'library_items'",
        ).use { cursor ->
            while (cursor.moveToNext()) indexNames += cursor.getString(0)
        }
        assertTrue(
            "missing library order indexes: $indexNames",
            indexNames.containsAll(
                listOf(
                    "index_library_items_added_at",
                    "index_library_items_last_opened_at_added_at",
                    "index_library_items_download_status_added_at",
                ),
            ),
        )

        assertEquals(seededRows + ebookRows, count(migrated, "SELECT COUNT(*) FROM library_items"))

        // The search is still a substring match, but the plan must read in
        // added_at order so the LIMIT stops the scan rather than sorting every
        // match in a temporary b-tree.
        val searchPlan = plan(
            migrated,
            "SELECT * FROM library_items " +
                "WHERE title LIKE '%silent%' OR author LIKE '%silent%' " +
                "OR local_file_path LIKE '%silent%' " +
                "ORDER BY added_at DESC, id DESC LIMIT 200",
        )
        assertTrue("search plan does not use the order index: $searchPlan", searchPlan.contains("index_library_items_added_at"))
        assertFalse("search plan still sorts: $searchPlan", searchPlan.contains("TEMP B-TREE"))

        val libraryPlan = plan(
            migrated,
            "SELECT * FROM library_items ORDER BY last_opened_at DESC, added_at DESC",
        )
        assertFalse("library ordering still sorts: $libraryPlan", libraryPlan.contains("TEMP B-TREE"))
        migrated.close()

        // Opening the migrated database with Room runs the DAO's own SQL, so this
        // is the shipped query, not a copy of it in the test.
        val database = Room.databaseBuilder(context, AppDatabase::class.java, v28DatabaseName)
            .addMigrations(AppDatabase.MIGRATION_28_29, AppDatabase.MIGRATION_29_30)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.libraryItemDao()
            val everything = runBlocking {
                dao.searchWithProgress(
                    query = "silent",
                    mediaType = null,
                    includeFinished = true,
                    includeUnfinished = true,
                    limit = LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT,
                ).first()
            }
            assertEquals(LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT, everything.size)
            assertEquals(
                "results are newest first",
                ((seededRows + ebookRows) downTo (ebookRows + 1))
                    .take(LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT)
                    .map { it.toLong() },
                everything.map { it.item.id },
            )

            // The media-type filter is applied before the bound: the audio tab
            // still returns a full page of audiobooks even though the newest 20
            // rows are ebooks.
            val audiobooks = runBlocking {
                dao.searchWithProgress(
                    query = "silent",
                    mediaType = "AUDIOBOOK",
                    includeFinished = true,
                    includeUnfinished = true,
                    limit = LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT,
                ).first()
            }
            assertEquals(LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT, audiobooks.size)
            assertEquals(
                "the audio tab excludes the newer ebooks",
                (seededRows downTo 1).take(LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT).map { it.toLong() },
                audiobooks.map { it.item.id },
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun migrateMainV29ToV30_addsNullStreamPrepareColumnsAndKeepsIndexes() {
        helper.createDatabase(v29IndexesDatabaseName, 29).apply {
            insertV28ShapedItem(this, id = 91, title = "main v29 Book")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v29IndexesDatabaseName,
            30,
            true,
            AppDatabase.MIGRATION_29_30,
        )

        migrated.query(
            "SELECT title, stream_prepare_torrent_id, stream_prepare_provider, " +
                "stream_prepare_started_at FROM library_items WHERE id = 91",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("main v29 Book", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
        }
        assertTrue(libraryIndexNames(migrated).containsAll(LIBRARY_ORDER_INDEXES))
        migrated.close()

        assertRoomOpens(v29IndexesDatabaseName, expectedTitle = "main v29 Book", id = 91)
    }

    @Test
    fun migratePlayV6V29ToV30_keepsStreamPrepareColumnsAndAddsIndexes() {
        createPlayV6Version29Database(v29StreamPrepareDatabaseName)

        val migrated = helper.runMigrationsAndValidate(
            v29StreamPrepareDatabaseName,
            30,
            true,
            AppDatabase.MIGRATION_29_30,
        )

        migrated.query(
            "SELECT title, stream_prepare_torrent_id, stream_prepare_provider, " +
                "stream_prepare_started_at FROM library_items WHERE id = 92",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("v6 Book", cursor.getString(0))
            assertEquals("torrent-77", cursor.getString(1))
            assertEquals("TORBOX", cursor.getString(2))
            assertEquals(1757000000000L, cursor.getLong(3))
        }
        assertTrue(libraryIndexNames(migrated).containsAll(LIBRARY_ORDER_INDEXES))
        migrated.close()

        assertRoomOpens(v29StreamPrepareDatabaseName, expectedTitle = "v6 Book", id = 92)
    }

    @Test
    fun playV6V29OpenedThroughTheAppMigrationChain_passesRoomIdentityCheck() {
        createPlayV6Version29Database(v29StreamPrepareDatabaseName)

        // The same chain AppModule registers, from the oldest migration this
        // test can reach. Before MIGRATION_29_30 this open threw "Room cannot
        // verify the data integrity" because v6's identity hash is not main's.
        assertRoomOpens(v29StreamPrepareDatabaseName, expectedTitle = "v6 Book", id = 92)
    }

    @Test
    fun migrateV28ToLatest_coversAVersionCode4Install() {
        helper.createDatabase(v28ToLatestDatabaseName, 28).apply {
            insertV28ShapedItem(this, id = 93, title = "v4 Book")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            v28ToLatestDatabaseName,
            30,
            true,
            AppDatabase.MIGRATION_28_29,
            AppDatabase.MIGRATION_29_30,
        )
        assertTrue(libraryIndexNames(migrated).containsAll(LIBRARY_ORDER_INDEXES))
        migrated.query(
            "SELECT stream_prepare_torrent_id FROM library_items WHERE id = 93",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
        }
        migrated.close()

        assertRoomOpens(v28ToLatestDatabaseName, expectedTitle = "v4 Book", id = 93)
    }

    /**
     * Builds the database the versionCode 6 Play build leaves on a device: its
     * MIGRATION_28_29 (from `c1ce0a8`) applied to a v28 database, stamped 29
     * with that build's identity hash and without main's v29 indexes.
     */
    private fun createPlayV6Version29Database(name: String) {
        helper.createDatabase(name, 28).apply {
            insertV28ShapedItem(this, id = 92, title = "v6 Book")
            execSQL("ALTER TABLE `library_items` ADD COLUMN `stream_prepare_torrent_id` TEXT")
            execSQL("ALTER TABLE `library_items` ADD COLUMN `stream_prepare_provider` TEXT")
            execSQL("ALTER TABLE `library_items` ADD COLUMN `stream_prepare_started_at` INTEGER")
            execSQL(
                "UPDATE library_items SET stream_prepare_torrent_id = 'torrent-77', " +
                    "stream_prepare_provider = 'TORBOX', stream_prepare_started_at = 1757000000000 " +
                    "WHERE id = 92",
            )
            execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                    "VALUES (42, '$PLAY_V6_V29_IDENTITY_HASH')",
            )
            version = 29
            close()
        }
    }

    private fun insertV28ShapedItem(database: SupportSQLiteDatabase, id: Int, title: String) {
        database.execSQL(
            """INSERT INTO library_items (
                id, title, author, narrator, language, abridged, edition, description,
                genres, series_name, series_number, cover_url, media_type, format, source,
                source_id, file_size, duration_ms, page_count, added_at, last_opened_at,
                is_finished, remote_url, local_file_path, local_part_paths,
                local_part_durations_ms, torbox_audio_parts, torbox_torrent_id,
                torbox_file_id, real_debrid_torrent_id, real_debrid_file_id,
                download_status, download_error, download_progress, retry_count,
                download_cancellation_requested, audiobookDeliveryOverride, release_date,
                edition_group_id
            ) VALUES (
                $id, '$title', 'Ada Quill', '', 'en-GB', 0, '', 'description', 'Fantasy',
                '', NULL, NULL, 'AUDIOBOOK', 'M4B', 'LOCAL', 'item-$id', 1024, 3600000, 0,
                1700000000000, NULL, 0, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
                NULL, 'NONE', NULL, 0, 0, 0, NULL, '2001', 'group-$id'
            )""".trimIndent(),
        )
        database.execSQL(
            """INSERT INTO progress (
                id, library_item_id, progress, current_chapter, chapter_index,
                current_page, position_ms, last_updated_at, is_completed
            ) VALUES ($id, $id, 0.25, 'Chapter One', 0, 0, 900000, 1700000020000, 0)""".trimIndent(),
        )
    }

    private fun assertRoomOpens(name: String, expectedTitle: String, id: Int) {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_20_21,
                AppDatabase.MIGRATION_21_22,
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29,
                AppDatabase.MIGRATION_29_30,
            )
            .allowMainThreadQueries()
            .build()
        try {
            // Opening runs Room's identity check and full schema validation.
            val db = database.openHelper.writableDatabase
            assertEquals(AppDatabase.VERSION, db.version)
            db.query(
                "SELECT l.title, l.release_date, l.edition_group_id, p.position_ms " +
                    "FROM library_items l JOIN progress p ON p.library_item_id = l.id " +
                    "WHERE l.id = $id",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(expectedTitle, cursor.getString(0))
                assertEquals("2001", cursor.getString(1))
                assertEquals("group-$id", cursor.getString(2))
                assertEquals(900000L, cursor.getLong(3))
            }
            val item = runBlocking { database.libraryItemDao().getById(id.toLong()) }
            assertEquals(expectedTitle, item?.title)
        } finally {
            database.close()
        }
    }

    private fun libraryIndexNames(database: SupportSQLiteDatabase): Set<String> {
        val names = mutableSetOf<String>()
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'library_items'",
        ).use { cursor ->
            while (cursor.moveToNext()) names += cursor.getString(0)
        }
        return names
    }

    private fun count(database: SupportSQLiteDatabase, sql: String): Int =
        database.query(sql).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun plan(database: SupportSQLiteDatabase, sql: String): String {
        val steps = mutableListOf<String>()
        database.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            while (cursor.moveToNext()) steps += cursor.getString(3)
        }
        return steps.joinToString(" / ")
    }

    private companion object {
        /** Identity hash of schema 29 as shipped in the versionCode 6 Play build (`c1ce0a8`). */
        const val PLAY_V6_V29_IDENTITY_HASH = "1cbbf2d8f579894b8d171834561a2d4f"

        val LIBRARY_ORDER_INDEXES = listOf(
            "index_library_items_added_at",
            "index_library_items_last_opened_at_added_at",
            "index_library_items_download_status_added_at",
        )
    }
}
