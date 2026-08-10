package com.forgeandfable.data.backup

import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.scraper.ScraperConfigSecurity
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.security.SensitiveDataRedactor

/**
 * Defensive backup boundary. It is applied by the exporter and again before import so a future
 * caller cannot accidentally turn a sensitive Room value into a portable backup payload.
 */
object BackupSanitizer {
    fun sanitizePayload(payload: BackupPayloadDto): BackupPayloadDto = payload.copy(
        libraryItems = payload.libraryItems.map(::sanitizeLibraryItem),
        scraperConfigs = payload.scraperConfigs.map(::sanitizeScraperConfig),
    )

    private fun sanitizeLibraryItem(item: LibraryItemBackupDto): LibraryItemBackupDto {
        val providerManaged = item.source.equals("TORBOX", ignoreCase = true) ||
            item.source.equals("REAL_DEBRID", ignoreCase = true) ||
            item.torBoxTorrentId != null ||
            item.torBoxFileId != null ||
            item.realDebridTorrentId != null ||
            item.realDebridFileId != null ||
            TorBoxSourceIdentity.hasTorBoxSourceId(item.sourceId) ||
            TorBoxSourceIdentity.isTorBoxDirectUrl(item.remoteUrl) ||
            RealDebridSourceIdentity.isRealDebridSourceId(item.sourceId)
        val safeParts = item.torBoxAudioParts
            ?.let(DebridAudioParts::decode)
            ?.takeIf { it.isNotEmpty() }
            ?.map { part -> part.copy(downloadUrl = null, localPath = null) }
            ?.let(DebridAudioParts::encode)

        return item.copy(
            remoteUrl = if (providerManaged) null else SensitiveDataRedactor.retainBackupSafeUrl(item.remoteUrl),
            torBoxAudioParts = safeParts,
        )
    }

    private fun sanitizeScraperConfig(config: ScraperConfigBackupDto): ScraperConfigBackupDto =
        config.copy(
            configJson = ScraperConfigSecurity.sanitizeForBackupJson(config.configJson),
            sourceUrl = SensitiveDataRedactor.retainBackupSafeUrl(config.sourceUrl),
            errorMessage = SensitiveDataRedactor.redactMessage(config.errorMessage),
        )
}
