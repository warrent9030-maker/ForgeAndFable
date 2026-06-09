package com.forgeandfable.data.local

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import android.util.Pair
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDatabaseMigrationTest {

    @Test
    fun migration1To2RebuildsUserSettingsWithoutLegacyApiKey() {
        val db = RecordingDatabase()

        AppDatabase.MIGRATION_1_2.migrate(db)

        assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)
        assertEquals(
            listOf(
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
                "DROP TABLE user_settings",
                "ALTER TABLE user_settings_new RENAME TO user_settings",
            ),
            db.sql,
        )
        assertTrue(db.sql[1].contains("tor_box_enabled"))
        assertFalse(db.sql.joinToString("\n").contains("tor_box_api_key"))
    }

    @Test
    fun migration10To11AddsProgressChapterIndexOnly() {
        val db = RecordingDatabase()

        AppDatabase.MIGRATION_10_11.migrate(db)

        assertEquals(10, AppDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, AppDatabase.MIGRATION_10_11.endVersion)
        assertEquals(
            listOf("ALTER TABLE progress ADD COLUMN chapter_index INTEGER NOT NULL DEFAULT 0"),
            db.sql,
        )
    }

    private class RecordingDatabase : SupportSQLiteDatabase {
        val sql = mutableListOf<String>()

        override val attachedDbs: List<Pair<String, String>> = emptyList()
        override val isDatabaseIntegrityOk: Boolean = true
        override val isDbLockedByCurrentThread: Boolean = false
        override val isOpen: Boolean = true
        override val isReadOnly: Boolean = false
        override val isWriteAheadLoggingEnabled: Boolean = false
        override val path: String = ":memory:"

        override var maximumSize: Long
            get() = unsupported()
            set(@Suppress("UNUSED_PARAMETER") value) = unsupported()

        override var pageSize: Long
            get() = unsupported()
            set(@Suppress("UNUSED_PARAMETER") value) = unsupported()

        override var version: Int
            get() = unsupported()
            set(@Suppress("UNUSED_PARAMETER") value) = unsupported()

        override fun execSQL(sql: String) {
            this.sql += sql
        }

        override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
            this.sql += sql
        }

        override fun compileStatement(sql: String): SupportSQLiteStatement = unsupported()
        override fun beginTransaction() = unsupported()
        override fun beginTransactionNonExclusive() = unsupported()
        override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) =
            unsupported()

        override fun beginTransactionWithListenerNonExclusive(
            transactionListener: SQLiteTransactionListener,
        ) = unsupported()

        override fun endTransaction() = unsupported()
        override fun setTransactionSuccessful() = unsupported()
        override fun inTransaction(): Boolean = false
        override fun yieldIfContendedSafely(): Boolean = unsupported()
        override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long): Boolean = unsupported()
        override fun query(query: String): Cursor = unsupported()
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = unsupported()
        override fun query(query: SupportSQLiteQuery): Cursor = unsupported()
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor =
            unsupported()

        override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long =
            unsupported()

        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int =
            unsupported()

        override fun update(
            table: String,
            conflictAlgorithm: Int,
            values: ContentValues,
            whereClause: String?,
            whereArgs: Array<out Any?>?,
        ): Int = unsupported()

        override fun needUpgrade(newVersion: Int): Boolean = unsupported()
        override fun setMaximumSize(numBytes: Long): Long = unsupported()
        override fun setLocale(locale: Locale) = unsupported()
        override fun setMaxSqlCacheSize(cacheSize: Int) = unsupported()
        override fun setForeignKeyConstraintsEnabled(enabled: Boolean) = unsupported()
        override fun enableWriteAheadLogging(): Boolean = unsupported()
        override fun disableWriteAheadLogging() = unsupported()
        override fun close() = Unit

        private fun unsupported(): Nothing =
            throw UnsupportedOperationException("Not needed by migration test")
    }
}
