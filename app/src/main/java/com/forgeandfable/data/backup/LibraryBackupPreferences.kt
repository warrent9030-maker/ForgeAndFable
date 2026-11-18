package com.forgeandfable.data.backup

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers that the user said "not now" to the restore card.
 *
 * It writes into `forge_backup.xml`, which the backup rules exclude on purpose:
 * a dismissal is a decision about *this* device's shelf. Syncing it to the next
 * phone would hide the restore prompt in exactly the situation it exists for.
 */
@Singleton
class LibraryBackupPreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun isRestoreOfferDismissed(): Boolean =
        preferences.getBoolean(KEY_RESTORE_OFFER_DISMISSED, false)

    fun dismissRestoreOffer() {
        preferences.edit { putBoolean(KEY_RESTORE_OFFER_DISMISSED, true) }
    }

    fun isProtectionNoteDismissed(): Boolean =
        preferences.getBoolean(KEY_PROTECTION_NOTE_DISMISSED, false)

    fun dismissProtectionNote() {
        preferences.edit { putBoolean(KEY_PROTECTION_NOTE_DISMISSED, true) }
    }

    private companion object {
        const val FILE_NAME = "forge_backup"
        const val KEY_RESTORE_OFFER_DISMISSED = "restore_offer_dismissed"
        const val KEY_PROTECTION_NOTE_DISMISSED = "protection_note_dismissed"
    }
}
