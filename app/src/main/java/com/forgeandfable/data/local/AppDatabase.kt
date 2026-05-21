package com.forgeandfable.data.local

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.forgeandfable.data.local.dao.LibraryItemDao
import com.forgeandfable.data.local.dao.ProgressDao
import com.forgeandfable.data.local.dao.ScraperConfigDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity

@Database(
    entities = [
        LibraryItemEntity::class,
        ScraperConfigEntity::class,
        ProgressEntity::class,
        UserSettingsEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun libraryItemDao(): LibraryItemDao
    abstract fun scraperConfigDao(): ScraperConfigDao
    abstract fun progressDao(): ProgressDao
    abstract fun userSettingsDao(): UserSettingsDao

    companion object {
        const val NAME = "forge_and_fable.db"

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
    }
}
