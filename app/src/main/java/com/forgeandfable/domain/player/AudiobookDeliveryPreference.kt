package com.forgeandfable.domain.player

enum class AudiobookDeliveryPreference(val storageValue: String) {
    STREAM_FIRST("STREAM_FIRST"),
    DOWNLOAD_FIRST("DOWNLOAD_FIRST");

    companion object {
        fun fromStorage(value: String?): AudiobookDeliveryPreference =
            entries.firstOrNull { it.storageValue == value } ?: STREAM_FIRST
    }
}
