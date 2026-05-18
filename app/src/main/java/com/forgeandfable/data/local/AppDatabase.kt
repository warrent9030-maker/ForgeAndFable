package com.forgeandfable.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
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
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun libraryItemDao(): LibraryItemDao
    abstract fun scraperConfigDao(): ScraperConfigDao
    abstract fun progressDao(): ProgressDao
    abstract fun userSettingsDao(): UserSettingsDao

    companion object {
        const val NAME = "forge_and_fable.db"
    }
}
