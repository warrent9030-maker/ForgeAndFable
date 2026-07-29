package com.forgeandfable.domain.player

object AudiobookDeliveryPreferenceResolver {
    fun resolve(
        global: AudiobookDeliveryPreference,
        override: AudiobookDeliveryPreference?,
    ): AudiobookDeliveryPreference = override ?: global
}
