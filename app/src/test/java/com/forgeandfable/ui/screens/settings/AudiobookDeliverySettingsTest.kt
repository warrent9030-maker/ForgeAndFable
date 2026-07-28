package com.forgeandfable.ui.screens.settings

import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import org.junit.Assert.assertEquals
import org.junit.Test

class AudiobookDeliverySettingsTest {
    @Test
    fun unknownStorageValueDefaultsToStreamFirst() {
        assertEquals(
            AudiobookDeliveryPreference.STREAM_FIRST,
            AudiobookDeliverySettingsMapping.fromStorage("FUTURE_VALUE"),
        )
    }

    @Test
    fun downloadFirstUiValuePersistsStorageValue() {
        assertEquals(
            "DOWNLOAD_FIRST",
            AudiobookDeliverySettingsMapping.toStorage(AudiobookDeliveryPreference.DOWNLOAD_FIRST),
        )
    }
}
