package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus

@Entity(tableName = "scraper_configs")
data class ScraperConfigEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    val name: String,
    val description: String = "",
    val version: String = "1.0.0",

    @ColumnInfo(name = "config_json")
    val configJson: String,

    @ColumnInfo(name = "source_type")
    val sourceType: ScraperSourceType,

    @ColumnInfo(name = "source_url")
    val sourceUrl: String? = null,

    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,

    val status: ScraperStatus = ScraperStatus.ACTIVE,

    @ColumnInfo(name = "last_sync_at")
    val lastSyncAt: Long? = null,

    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,
)
