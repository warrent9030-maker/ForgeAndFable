package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Singleton row (id = 1).  Stores user preferences that survive
 * across sessions and offline restarts.
 */
@Entity(tableName = "user_settings")
data class UserSettingsEntity(
    @PrimaryKey
    val id: Long = 1L,

    @ColumnInfo(name = "tor_box_enabled")
    val torBoxEnabled: Boolean = false,

    @ColumnInfo(name = "real_debrid_enabled")
    val realDebridEnabled: Boolean = false,

    @ColumnInfo(name = "playback_speed")
    val playbackSpeed: Float = 1.0f,

    @ColumnInfo(name = "resume_rewind_seconds")
    val resumeRewindSeconds: Int = 10,

    @ColumnInfo(name = "font_size")
    val fontSize: Int = 16,

    @ColumnInfo(name = "font_family")
    val fontFamily: String = "Inter",

    @ColumnInfo(name = "auto_download")
    val autoDownload: Boolean = false,

    @ColumnInfo(name = "allow_mobile_data_downloads")
    val allowMobileDataDownloads: Boolean = false,

    @ColumnInfo(name = "download_quality")
    val downloadQuality: String = "medium",
)
