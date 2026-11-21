package com.forgeandfable.data.local

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import com.forgeandfable.data.local.dao.BookmarkDao
import com.forgeandfable.data.local.dao.BulkExportJobDao
import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.dao.CollectionDao
import androidx.sqlite.db.SupportSQLiteDatabase
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.ListeningPositionHistoryDao
import com.forgeandfable.data.local.dao.PlaybackSpeedOverrideDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.ListeningPositionHistoryEntity
import com.forgeandfable.data.local.entity.PlaybackSpeedOverrideEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.BulkExportJobEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity

@Database(
    entities = [
        LibraryItemEntity::class,
        ScraperConfigEntity::class,
        ProgressEntity::class,
        UserSettingsEntity::class,
        PlaybackSpeedOverrideEntity::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        BookmarkEntity::class,
        HighlightEntity::class,
        ChapterEntity::class,
        ListeningSessionEntity::class,
        ListeningPositionHistoryEntity::class,
        BulkExportJobEntity::class,
    ],
    version = 30,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun libraryItemDao(): LibraryItemDao
    abstract fun scraperConfigDao(): ScraperConfigDao
    abstract fun progressDao(): ProgressDao
    abstract fun userSettingsDao(): UserSettingsDao
    abstract fun playbackSpeedOverrideDao(): PlaybackSpeedOverrideDao
    abstract fun collectionDao(): CollectionDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun chapterDao(): ChapterDao
    abstract fun listeningSessionDao(): ListeningSessionDao
    abstract fun listeningPositionHistoryDao(): ListeningPositionHistoryDao
    abstract fun bulkExportJobDao(): BulkExportJobDao

    companion object {
        const val NAME = "forge_and_fable.db"

        /**
         * Must match the `version` on the @Database annotation above; it stamps
         * exported backups and gates imports. It had drifted to 24 while the
         * database was on 25, so backups were being labelled with a version
         * that was not theirs.
         */
        const val VERSION = 30

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_settings_new (
                        id INTEGER NOT NULL,
                        tor_box_enabled INTEGER NOT NULL,
                        playback_speed REAL NOT NULL,
                        font_size INTEGER NOT NULL,
                        font_family TEXT NOT NULL,
                        auto_download INTEGER NOT NULL,
                        download_quality TEXT NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO user_settings_new (
                        id,
                        tor_box_enabled,
                        playback_speed,
                        font_size,
                        font_family,
                        auto_download,
                        download_quality
                    )
                    SELECT
                        id,
                        tor_box_enabled,
                        playback_speed,
                        font_size,
                        font_family,
                        auto_download,
                        download_quality
                    FROM user_settings
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE user_settings")
                db.execSQL("ALTER TABLE user_settings_new RENAME TO user_settings")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN torbox_torrent_id INTEGER")
                db.execSQL("ALTER TABLE library_items ADD COLUMN torbox_file_id INTEGER")
                db.execSQL("ALTER TABLE library_items ADD COLUMN download_status TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE library_items ADD COLUMN download_error TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN series_name TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE library_items ADD COLUMN series_number REAL")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playback_speed_overrides (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        library_item_id INTEGER NOT NULL,
                        playback_speed REAL NOT NULL,
                        updated_at INTEGER NOT NULL,
                        FOREIGN KEY(library_item_id) REFERENCES library_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_playback_speed_overrides_library_item_id ON playback_speed_overrides(library_item_id)",
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE user_settings ADD COLUMN resume_rewind_seconds INTEGER NOT NULL DEFAULT 10",
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE user_settings ADD COLUMN real_debrid_enabled INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN real_debrid_torrent_id TEXT")
                db.execSQL("ALTER TABLE library_items ADD COLUMN real_debrid_file_id INTEGER")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE user_settings ADD COLUMN allow_mobile_data_downloads INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN local_part_paths TEXT")
                db.execSQL("ALTER TABLE library_items ADD COLUMN torbox_audio_parts TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE progress ADD COLUMN chapter_index INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN genres TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN daily_page_goal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN daily_minutes_goal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN weekly_page_goal INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN weekly_minutes_goal INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS collections (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        sort_order INTEGER NOT NULL DEFAULT 0,
                        is_default INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_collections_name ON collections(name)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS collection_items (
                        collection_id INTEGER NOT NULL,
                        library_item_id INTEGER NOT NULL,
                        added_at INTEGER NOT NULL,
                        PRIMARY KEY(collection_id, library_item_id),
                        FOREIGN KEY(collection_id) REFERENCES collections(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(library_item_id) REFERENCES library_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_items_collection_id ON collection_items(collection_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_collection_items_library_item_id ON collection_items(library_item_id)")
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO collections (name, description, sort_order, is_default, created_at)
                    VALUES ('Want to Read', '', 0, 1, strftime('%s','now') * 1000)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO collections (name, description, sort_order, is_default, created_at)
                    VALUES ('Currently Reading', '', 1, 1, strftime('%s','now') * 1000)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO collections (name, description, sort_order, is_default, created_at)
                    VALUES ('Finished', '', 2, 1, strftime('%s','now') * 1000)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO collections (name, description, sort_order, is_default, created_at)
                    VALUES ('Favorites', '', 3, 1, strftime('%s','now') * 1000)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bookmarks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        library_item_id INTEGER NOT NULL,
                        media_type TEXT NOT NULL,
                        position_ms INTEGER NOT NULL DEFAULT 0,
                        chapter_index INTEGER NOT NULL DEFAULT 0,
                        page_number INTEGER NOT NULL DEFAULT 0,
                        scroll_fraction REAL NOT NULL DEFAULT 0,
                        label TEXT NOT NULL DEFAULT '',
                        note TEXT NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        FOREIGN KEY(library_item_id) REFERENCES library_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_library_item_id ON bookmarks(library_item_id)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS highlights (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        library_item_id INTEGER NOT NULL,
                        chapter_index INTEGER NOT NULL DEFAULT 0,
                        page_number INTEGER NOT NULL DEFAULT 0,
                        selected_text TEXT NOT NULL,
                        locator TEXT NOT NULL DEFAULT '',
                        color TEXT NOT NULL DEFAULT 'yellow',
                        note TEXT NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        FOREIGN KEY(library_item_id) REFERENCES library_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_highlights_library_item_id ON highlights(library_item_id)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE library_items ADD COLUMN retry_count INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Per-part durations, parallel to local_part_paths (JSON List<Long>).
                // DEFAULT NULL is required to match the entity's @ColumnInfo defaultValue.
                db.execSQL("ALTER TABLE library_items ADD COLUMN local_part_durations_ms TEXT DEFAULT NULL")
                // Persisted chapter list on a book-wide timeline.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chapters (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        library_item_id INTEGER NOT NULL,
                        chapter_index INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        start_ms INTEGER NOT NULL,
                        end_ms INTEGER,
                        source_part_index INTEGER NOT NULL,
                        source_offset_ms INTEGER NOT NULL,
                        FOREIGN KEY(library_item_id) REFERENCES library_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chapters_library_item_id ON chapters(library_item_id)",
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN loudness_normalization_enabled INTEGER NOT NULL DEFAULT 1")
            }
        }

        /**
         * v15 -> v16: Added ListeningSession tracking for stats/analytics.
         */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `listening_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `library_item_id` INTEGER NOT NULL,
                        `started_at` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        FOREIGN KEY(`library_item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listening_sessions_library_item_id` ON `listening_sessions` (`library_item_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listening_sessions_started_at` ON `listening_sessions` (`started_at`)",
                )
            }
        }

        /**
         * v16 -> v17: Added configurable time window for shake-to-reset sleep timer.
         * Explicitly setting DEFAULT NULL to match UserSettingsEntity and Room's expected schema.
         */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN shake_reset_window_start INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE user_settings ADD COLUMN shake_reset_window_end INTEGER DEFAULT NULL")
            }
        }

        /**
         * v17 -> v18: Added configurable fade-out at end-of-chapter sleep timer.
         */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE user_settings ADD COLUMN fade_out_at_chapter_end INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * v18 -> v19: Added Kindle email address for Send-to-Kindle bulk export.
         */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN kindle_email TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v19 -> v20: Added bulk_export_jobs table for persisting bulk export metadata.
         */
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS bulk_export_jobs (
                        id TEXT NOT NULL PRIMARY KEY,
                        user_id TEXT NOT NULL DEFAULT 'local',
                        book_ids TEXT NOT NULL,
                        destination_email TEXT NOT NULL,
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL,
                        completed_at INTEGER,
                        failure_log TEXT
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bulk_export_jobs_created_at ON bulk_export_jobs(created_at)",
                )
            }
        }

        /** v21 -> v22: Bounded listening-position recovery checkpoints. */
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `listening_position_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `library_item_id` INTEGER NOT NULL,
                        `position_ms` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `recorded_at` INTEGER NOT NULL,
                        FOREIGN KEY(`library_item_id`) REFERENCES `library_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )""".trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_position_history_library_item_id` ON `listening_position_history` (`library_item_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_position_history_library_item_id_recorded_at` ON `listening_position_history` (`library_item_id`, `recorded_at`)")
            }
        }

        /** v22 -> v23: Durable cancellation marker for WorkManager-owned transfers. */
        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE library_items ADD COLUMN download_cancellation_requested INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_items ADD COLUMN narrator TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE library_items ADD COLUMN language TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE library_items ADD COLUMN abridged INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE library_items ADD COLUMN edition TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_settings ADD COLUMN audiobookDeliveryPreference TEXT NOT NULL DEFAULT 'STREAM_FIRST'")
                db.execSQL("ALTER TABLE library_items ADD COLUMN audiobookDeliveryOverride TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Durable transfer progress so any screen can render a real
                // percentage instead of a bare status label.
                db.execSQL("ALTER TABLE library_items ADD COLUMN download_progress REAL NOT NULL DEFAULT 0")
            }
        }

        /**
         * Rebuilds library_items so upgraded databases agree with the entity.
         *
         * `audiobookDeliveryOverride` was added by the v24 migration as
         * `ALTER TABLE … ADD COLUMN … TEXT DEFAULT NULL`. SQLite does not record
         * that default in `PRAGMA table_info`, so upgraded devices reported no
         * default while the entity's `defaultValue = "NULL"` said there should
         * be one, and Room aborted on every launch with "Migration didn't
         * properly handle: library_items".
         *
         * Devices that installed fresh got the column from CREATE TABLE, which
         * does record it — so the two populations disagreed and no single
         * expectation could satisfy both. Recreating the table converges them:
         * the definition below is the one Room generates from the entity.
         *
         * Dropping the entity's defaultValue instead would have fixed upgraded
         * devices by breaking every fresh install.
         */
        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `library_items_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `author` TEXT NOT NULL, `narrator` TEXT NOT NULL, " +
                        "`language` TEXT NOT NULL, `abridged` INTEGER, `edition` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, `genres` TEXT NOT NULL, `series_name` TEXT NOT NULL, " +
                        "`series_number` REAL, `cover_url` TEXT, `media_type` TEXT NOT NULL, " +
                        "`format` TEXT NOT NULL, `source` TEXT NOT NULL, `source_id` TEXT NOT NULL, " +
                        "`file_size` INTEGER NOT NULL, `duration_ms` INTEGER NOT NULL, " +
                        "`page_count` INTEGER NOT NULL, `added_at` INTEGER NOT NULL, " +
                        "`last_opened_at` INTEGER, `is_finished` INTEGER NOT NULL, `remote_url` TEXT, " +
                        "`local_file_path` TEXT, `local_part_paths` TEXT, " +
                        "`local_part_durations_ms` TEXT DEFAULT NULL, `torbox_audio_parts` TEXT, " +
                        "`torbox_torrent_id` INTEGER, `torbox_file_id` INTEGER, " +
                        "`real_debrid_torrent_id` TEXT, `real_debrid_file_id` INTEGER, " +
                        "`download_status` TEXT NOT NULL, `download_error` TEXT, " +
                        "`download_progress` REAL NOT NULL DEFAULT 0, " +
                        "`retry_count` INTEGER NOT NULL DEFAULT 0, " +
                        "`download_cancellation_requested` INTEGER NOT NULL DEFAULT 0, " +
                        "`audiobookDeliveryOverride` TEXT DEFAULT NULL)",
                )
                db.execSQL(
                    "INSERT INTO `library_items_new` (" +
                        "`id`, `title`, `author`, `narrator`, `language`, `abridged`, `edition`, " +
                        "`description`, `genres`, `series_name`, `series_number`, `cover_url`, " +
                        "`media_type`, `format`, `source`, `source_id`, `file_size`, `duration_ms`, " +
                        "`page_count`, `added_at`, `last_opened_at`, `is_finished`, `remote_url`, " +
                        "`local_file_path`, `local_part_paths`, `local_part_durations_ms`, " +
                        "`torbox_audio_parts`, `torbox_torrent_id`, `torbox_file_id`, " +
                        "`real_debrid_torrent_id`, `real_debrid_file_id`, `download_status`, " +
                        "`download_error`, `download_progress`, `retry_count`, " +
                        "`download_cancellation_requested`, `audiobookDeliveryOverride`) " +
                        "SELECT `id`, `title`, `author`, `narrator`, `language`, `abridged`, `edition`, " +
                        "`description`, `genres`, `series_name`, `series_number`, `cover_url`, " +
                        "`media_type`, `format`, `source`, `source_id`, `file_size`, `duration_ms`, " +
                        "`page_count`, `added_at`, `last_opened_at`, `is_finished`, `remote_url`, " +
                        "`local_file_path`, `local_part_paths`, `local_part_durations_ms`, " +
                        "`torbox_audio_parts`, `torbox_torrent_id`, `torbox_file_id`, " +
                        "`real_debrid_torrent_id`, `real_debrid_file_id`, `download_status`, " +
                        "`download_error`, `download_progress`, `retry_count`, " +
                        "`download_cancellation_requested`, `audiobookDeliveryOverride` " +
                        "FROM `library_items`",
                )
                db.execSQL("DROP TABLE `library_items`")
                db.execSQL("ALTER TABLE `library_items_new` RENAME TO `library_items`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_library_items_title_author` " +
                        "ON `library_items` (`title`, `author`)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_library_items_source_source_id` " +
                        "ON `library_items` (`source`, `source_id`)",
                )
            }
        }

        /**
         * Adds the user-editable publication date.
         *
         * The column is added bare, with no `DEFAULT` clause, because SQLite does
         * not record an added column's default in `PRAGMA table_info`; the
         * matching entity field therefore declares no `defaultValue` either. See
         * MIGRATION_25_26 for what happens when the two disagree.
         */
        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `library_items` ADD COLUMN `release_date` TEXT")
            }
        }

        /**
         * Links editions of the same work so position can be mirrored between them.
         *
         * Both columns are added bare, with no `DEFAULT` clause, because SQLite
         * does not record an added column's default in `PRAGMA table_info`; the
         * matching entity fields therefore declare no `defaultValue` either. See
         * MIGRATION_25_26 for what happens when the two disagree.
         */
        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `library_items` ADD COLUMN `edition_group_id` TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_library_items_edition_group_id` " +
                        "ON `library_items` (`edition_group_id`)",
                )
                db.execSQL("ALTER TABLE `progress` ADD COLUMN `mirrored_from_item_id` INTEGER")
            }
        }

        /**
         * Indexes for the library's order and filter keys.
         *
         * `library_items` only had title/author, source and edition indexes, so
         * `ORDER BY last_opened_at, added_at` (every library read) and the
         * download-queue filters both materialised and sorted the full table.
         * `added_at` is what search is bounded against, so its index is what lets
         * a `LIMIT`ed search stop after the requested rows instead of sorting
         * every match.
         */
        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createLibraryOrderIndexes(db)
            }
        }

        /**
         * Reconciles the two databases that both call themselves version 29.
         *
         * The versionCode 6 Play build (the `release/0.1.0-alpha-v7` lineage)
         * shipped a different 28→29: it added the three nullable
         * `stream_prepare_*` columns to `library_items` and none of the order
         * indexes. Main's 28→29 adds only the indexes. Room never re-runs a
         * migration for a database already on 29, so a v6 install opened by a
         * main build failed Room's identity check at launch.
         *
         * Version 30 is the union of both shapes, and this migration adds
         * whichever half is missing, so it is safe on either. The columns are
         * added bare, so their entity fields declare no `defaultValue`; see
         * MIGRATION_25_26.
         */
        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val existing = columnNames(db, "library_items")
                STREAM_PREPARE_COLUMNS.forEach { (name, type) ->
                    if (name !in existing) {
                        db.execSQL("ALTER TABLE `library_items` ADD COLUMN `$name` $type")
                    }
                }
                createLibraryOrderIndexes(db)
            }
        }

        private val STREAM_PREPARE_COLUMNS = listOf(
            "stream_prepare_torrent_id" to "TEXT",
            "stream_prepare_provider" to "TEXT",
            "stream_prepare_started_at" to "INTEGER",
        )

        private fun columnNames(db: SupportSQLiteDatabase, table: String): Set<String> =
            db.query("PRAGMA table_info(`$table`)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                buildSet { while (cursor.moveToNext()) add(cursor.getString(nameIndex)) }
            }

        private fun createLibraryOrderIndexes(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_items_added_at` " +
                    "ON `library_items` (`added_at`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_items_last_opened_at_added_at` " +
                    "ON `library_items` (`last_opened_at`, `added_at`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_library_items_download_status_added_at` " +
                    "ON `library_items` (`download_status`, `added_at`)",
            )
        }
    }
}
