package com.forgeandfable.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.forgeandfable.domain.player.AudiobookDeliveryPreference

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

    @ColumnInfo(name = "download_quality")
    val downloadQuality: String = "medium",

    @ColumnInfo(name = "auto_download")
    val autoDownload: Boolean = false,

    @ColumnInfo(name = "allow_mobile_data_downloads")
    val allowMobileDataDownloads: Boolean = false,

    @ColumnInfo(name = "loudness_normalization_enabled")
    val loudnessNormalizationEnabled: Boolean = true,

    /** Hour (0-23) when the shake-to-reset window begins. Null = always active. */
    @ColumnInfo(name = "shake_reset_window_start")
    val shakeResetWindowStart: Int? = null,

    /** Hour (0-23) when the shake-to-reset window ends. Null = always active. */
    @ColumnInfo(name = "shake_reset_window_end")
    val shakeResetWindowEnd: Int? = null,

    @ColumnInfo(name = "fade_out_at_chapter_end")
    val fadeOutAtChapterEnd: Boolean = false,

    @ColumnInfo(name = "daily_page_goal")
    val dailyPageGoal: Int = 0,

    @ColumnInfo(name = "daily_minutes_goal")
    val dailyMinutesGoal: Int = 0,

    @ColumnInfo(name = "weekly_page_goal")
    val weeklyPageGoal: Int = 0,

    @ColumnInfo(name = "weekly_minutes_goal")
    val weeklyMinutesGoal: Int = 0,

    @ColumnInfo(name = "kindle_email")
    val kindleEmail: String = "",

    @ColumnInfo(name = "audiobookDeliveryPreference", defaultValue = "'STREAM_FIRST'")
    val audiobookDeliveryPreference: String = AudiobookDeliveryPreference.STREAM_FIRST.storageValue,
)
