package com.forgeandfable.ui.screens.settings

import android.net.Uri
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.backup.BackupExportUseCase
import com.forgeandfable.data.backup.BackupImportSummary
import com.forgeandfable.data.backup.BackupImportUseCase
import com.forgeandfable.data.backup.LibrarySnapshotStore
import com.forgeandfable.data.backup.RestoreFromSnapshotUseCase
import com.forgeandfable.data.backup.RestoredDownloadQueue
import com.forgeandfable.data.backup.SnapshotSummary
import com.forgeandfable.data.localimport.LocalImportScheduler
import com.forgeandfable.data.localimport.LocalImportSummary
import com.forgeandfable.data.localimport.LocalImportWorker
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.download.DownloadRemovalPreferences
import com.forgeandfable.data.storage.ManagedStorageRoots
import com.forgeandfable.data.storage.StorageFormatting
import com.forgeandfable.data.storage.StorageManager
import com.forgeandfable.domain.player.UpNextPreferences
import com.forgeandfable.data.storage.DownloadRecordFileState
import com.forgeandfable.data.storage.classifyDownloadRecordFiles
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.BedtimeSleepTimer
import com.forgeandfable.domain.player.BedtimeTimerSettings
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackSpeedResolver
import com.forgeandfable.domain.player.ResumeRewindResolver
import com.forgeandfable.domain.export.KindleEmailValidator
import com.forgeandfable.domain.epub.ReaderFontFamily
import com.forgeandfable.domain.epub.ReaderFontSize
import com.forgeandfable.domain.epub.ReaderLineSpacing
import com.forgeandfable.domain.epub.ReaderMargin
import com.forgeandfable.domain.epub.ReaderTheme
import com.forgeandfable.domain.readaloud.ReadAloudController
import com.forgeandfable.domain.readaloud.ReadAloudPreferences
import com.forgeandfable.domain.readaloud.ReadAloudVoice
import com.forgeandfable.ui.screens.reader.ReaderThemePreferences
import com.forgeandfable.ui.screens.stats.StatsCalculator
import com.forgeandfable.ui.screens.stats.minutesRoundedUp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class SettingsUiState(
    val torBoxApiKey: String = "",
    val torBoxEnabled: Boolean = false,
    val realDebridApiKey: String = "",
    val realDebridEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val resumeRewindSeconds: Int = ResumeRewindResolver.DEFAULT_SECONDS,
    val rewindSeconds: Int = 10,
    val forwardSeconds: Int = 10,
    val fontSize: Int = ReaderFontSize.DEFAULT,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.INTER,
    val readerTheme: ReaderTheme = ReaderTheme.DARK,
    val readerMargin: ReaderMargin = ReaderMargin.NORMAL,
    val readerLineSpacing: ReaderLineSpacing = ReaderLineSpacing.NORMAL,
    val readAloudRate: Float = ReadAloudPreferences.DEFAULT_RATE,
    /** Null lets the app choose an offline voice. */
    val readAloudVoiceName: String? = null,
    /** Loaded when the voice picker opens; null until then. */
    val readAloudVoices: List<ReadAloudVoice>? = null,
    val dailyPageGoalText: String = "0",
    val dailyMinutesGoalText: String = "0",
    val weeklyPageGoalText: String = "0",
    val weeklyMinutesGoalText: String = "0",
    val allowMobileDataDownloads: Boolean = false,
    val removeDownloadsWhenFinished: Boolean = false,
    val continueToNextInSeries: Boolean = true,
    val audiobookDeliveryPreference: AudiobookDeliveryPreference = AudiobookDeliveryPreference.STREAM_FIRST,
    val loudnessNormalizationEnabled: Boolean = true,
    val shakeResetEnabled: Boolean = false,
    val shakeResetWindowStart: Int = 22,  // default 10pm
    val shakeResetWindowEnd: Int = 7,     // default 7am
    val fadeOutAtChapterEnd: Boolean = false,
    val bedtimeTimer: BedtimeTimerSettings = BedtimeTimerSettings(),
    val kindleEmail: String = "",
    val kindleEmailError: String? = null,
    val isSaving: Boolean = false,
    val isTestingTorBoxConnection: Boolean = false,
    val isTestingRealDebridConnection: Boolean = false,
    val torBoxConnectionMessage: String? = null,
    val torBoxConnectionError: Boolean = false,
    val realDebridConnectionMessage: String? = null,
    val realDebridConnectionError: Boolean = false,
    val isImporting: Boolean = false,
    val importProgress: Float = 0f,
    val importSummary: LocalImportSummary? = null,
    val storageState: StorageState = StorageState(),
    val backupState: BackupState = BackupState(),
    val saveSuccess: Boolean = false,
    val error: String? = null,
)

data class BackupState(
    val isExporting: Boolean = false,
    val isImporting: Boolean = false,
    /** The automatic copy on this device, when there is one to restore from Settings. */
    val snapshot: SnapshotSummary? = null,
    val isRestoringSnapshot: Boolean = false,
    val progress: Float = 0f,
    val lastBackupAt: Long? = null,
    val importSummary: BackupImportSummary? = null,
    val message: String? = null,
    val error: String? = null,
)

data class StorageState(
    val totalSizeBytes: Long = 0L,
    /** What "Clear all downloads" deletes: the listed downloads plus [unlinkedSizeBytes]. */
    val clearableSizeBytes: Long = 0L,
    /** Files in the downloads folder that belong to no book, listed as a row of their own. */
    val unlinkedFiles: List<String> = emptyList(),
    val unlinkedSizeBytes: Long = 0L,
    val showRemoveUnlinkedConfirmation: Boolean = false,
    val downloadedItemCount: Int = 0,
    val activeDownloadCount: Int = 0,
    val downloadedItems: List<StorageItemState> = emptyList(),
    val missingDownloadItemCount: Int = 0,
    val isScanning: Boolean = false,
    val isClearing: Boolean = false,
    val clearingItemId: Long? = null,
    val isRepairing: Boolean = false,
    val repairingItemId: Long? = null,
    val showRepairAllConfirmation: Boolean = false,
    val showClearAllConfirmation: Boolean = false,
    /** The download row whose "Remove download?" confirmation is showing. */
    val pendingClearItemId: Long? = null,
    val error: String? = null,
) {
    /** Rows "Clear all downloads" acts on: everything except imports. */
    val clearableItemCount: Int get() = downloadedItems.count { !it.isImported }

    val clearableItemLabel: String
        get() = if (clearableItemCount == 1) "1 download" else "$clearableItemCount downloads"

    val unlinkedFileLabel: String
        get() = if (unlinkedFiles.size == 1) "1 file" else "${unlinkedFiles.size} files"

    val canClearAll: Boolean get() = clearableItemCount > 0 || unlinkedFiles.isNotEmpty()

    /**
     * The "Clear all downloads?" summary. Its sizes add up to the rows listed;
     * it used to give the whole folder's size next to the row count, so an
     * unlisted leftover file doubled the figure (lens ux-2026-10-30-4).
     */
    val clearAllSummary: String
        get() {
            val removed = when {
                unlinkedFiles.isEmpty() -> "$clearableItemLabel and ${StorageFormatting.formatFileSize(clearableSizeBytes)}"
                clearableItemCount == 0 -> "${StorageFormatting.formatFileSize(unlinkedSizeBytes)} of unlinked files"
                else -> "$clearableItemLabel (${StorageFormatting.formatFileSize(clearableSizeBytes - unlinkedSizeBytes)}) and " +
                    "${StorageFormatting.formatFileSize(unlinkedSizeBytes)} of unlinked files"
            }
            return "$removed will be removed from this device. Library entries stay in your library. Imported files are kept."
        }

    /** Header line; imports are counted apart so they don't read as downloads. */
    val countSummary: String
        get() {
            val imported = downloadedItems.size - clearableItemCount
            return listOfNotNull(
                "$clearableItemCount downloaded",
                "$imported imported".takeIf { imported > 0 },
                "$activeDownloadCount active",
            ).joinToString(" · ")
        }
}

data class StorageItemState(
    val id: Long,
    val title: String,
    val format: String,
    val sizeBytes: Long,
    val paths: List<String>,
    val fileState: DownloadRecordFileState = DownloadRecordFileState.COMPLETE,
    val missingFileCount: Int = 0,
    /** A copy of a file the user imported; it is listed but never offered for deletion. */
    val isImported: Boolean = false,
)

private fun StorageState.hasOperationInProgress(): Boolean =
    isScanning || isClearing || isRepairing || clearingItemId != null || repairingItemId != null

object AudiobookDeliverySettingsMapping {
    fun fromStorage(value: String?): AudiobookDeliveryPreference =
        AudiobookDeliveryPreference.fromStorage(value)

    fun toStorage(value: AudiobookDeliveryPreference): String = value.storageValue
}

object DebridDownloadProviderSelection {
    fun normalize(torBoxEnabled: Boolean, realDebridEnabled: Boolean): Pair<Boolean, Boolean> =
        if (torBoxEnabled && realDebridEnabled) {
            true to false
        } else {
            torBoxEnabled to realDebridEnabled
        }

    fun toggleTorBox(
        enabled: Boolean,
        currentRealDebridEnabled: Boolean,
    ): Pair<Boolean, Boolean> = enabled to if (enabled) false else currentRealDebridEnabled

    fun toggleRealDebrid(
        enabled: Boolean,
        currentTorBoxEnabled: Boolean,
    ): Pair<Boolean, Boolean> = (if (enabled) false else currentTorBoxEnabled) to enabled
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val localImportScheduler: LocalImportScheduler,
    private val libraryRepository: LibraryRepository,
    private val listeningSessionDao: ListeningSessionDao,
    private val storageManager: StorageManager,
    private val backupExportUseCase: BackupExportUseCase,
    private val backupImportUseCase: BackupImportUseCase,
    private val restoredDownloadQueue: RestoredDownloadQueue,
    private val restoreFromSnapshot: RestoreFromSnapshotUseCase,
    private val snapshotStore: LibrarySnapshotStore,
    private val playerManager: ForgePlayerManager,
    private val readAloudController: ReadAloudController,
    private val readAloudPreferences: ReadAloudPreferences,
    private val bedtimeSleepTimer: BedtimeSleepTimer,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val readerPagePreferences = ReaderThemePreferences.from(appContext)
    private val downloadRemovalPreferences = DownloadRemovalPreferences(appContext)
    private val upNextPreferences = UpNextPreferences(appContext)

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            readerTheme = readerPagePreferences.read(),
            removeDownloadsWhenFinished = downloadRemovalPreferences.removeWhenFinished,
            continueToNextInSeries = upNextPreferences.continueSeries,
            bedtimeTimer = bedtimeSleepTimer.settings(),
            readerMargin = readerPagePreferences.readMargin(),
            readerLineSpacing = readerPagePreferences.readLineSpacing(),
            readAloudRate = readAloudPreferences.speechRate(),
            readAloudVoiceName = readAloudPreferences.voiceName(),
        ),
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            val normalized = normalizeDownloadProvider(settings)
            if (normalized != settings) {
                userSettingsDao.upsert(normalized)
            }
            val current = _uiState.value
            _uiState.value = current.copy(
                torBoxApiKey = tokenProvider.getToken().orEmpty(),
                realDebridApiKey = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty(),
                torBoxEnabled = normalized.torBoxEnabled,
                realDebridEnabled = normalized.realDebridEnabled,
                playbackSpeed = PlaybackSpeedResolver.settingsSpeed(normalized.playbackSpeed),
                resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(normalized.resumeRewindSeconds),
                rewindSeconds = playerManager.rewindSeconds(),
                forwardSeconds = playerManager.forwardSeconds(),
                fontSize = ReaderFontSize.clamp(normalized.fontSize),
                fontFamily = ReaderFontFamily.fromStorageValue(normalized.fontFamily),
                dailyPageGoalText = normalized.dailyPageGoal.toString(),
                dailyMinutesGoalText = normalized.dailyMinutesGoal.toString(),
                weeklyPageGoalText = normalized.weeklyPageGoal.toString(),
                weeklyMinutesGoalText = normalized.weeklyMinutesGoal.toString(),
                allowMobileDataDownloads = normalized.allowMobileDataDownloads,
                audiobookDeliveryPreference = AudiobookDeliverySettingsMapping.fromStorage(
                    normalized.audiobookDeliveryPreference,
                ),
                loudnessNormalizationEnabled = normalized.loudnessNormalizationEnabled,
                shakeResetEnabled = normalized.shakeResetWindowStart != null,
                shakeResetWindowStart = normalized.shakeResetWindowStart ?: 22,
                shakeResetWindowEnd = normalized.shakeResetWindowEnd ?: 7,
                fadeOutAtChapterEnd = normalized.fadeOutAtChapterEnd,
                kindleEmail = normalized.kindleEmail,
                backupState = BackupState(
                    lastBackupAt = lastBackupTimestamp(),
                    snapshot = snapshotStore.latest(),
                ),
            )
        }

        viewModelScope.launch {
            libraryRepository.countActiveDownloads().collect { count ->
                _uiState.value = _uiState.value.copy(
                    storageState = _uiState.value.storageState.copy(activeDownloadCount = count),
                )
            }
        }

        localImportScheduler.lastWorkId()?.let(::observeLocalImportWork)
    }

    fun updateApiKey(key: String) {
        _uiState.value = _uiState.value.copy(
            torBoxApiKey = key,
            torBoxConnectionMessage = null,
            torBoxConnectionError = false,
        )
    }

    fun toggleTorBox(enabled: Boolean) {
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.toggleTorBox(
            enabled = enabled,
            currentRealDebridEnabled = _uiState.value.realDebridEnabled,
        )
        setProviderSelection(torBoxEnabled, realDebridEnabled)
    }

    fun updateRealDebridApiKey(key: String) {
        _uiState.value = _uiState.value.copy(
            realDebridApiKey = key,
            realDebridConnectionMessage = null,
            realDebridConnectionError = false,
        )
    }

    fun toggleRealDebrid(enabled: Boolean) {
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.toggleRealDebrid(
            enabled = enabled,
            currentTorBoxEnabled = _uiState.value.torBoxEnabled,
        )
        setProviderSelection(torBoxEnabled, realDebridEnabled)
    }

    /**
     * The provider switch takes effect at once, like any other switch, rather
     * than waiting for a save. [saveSettings] leaves these flags alone, so a
     * Settings screen opened earlier cannot write back a stale value.
     */
    private fun setProviderSelection(torBoxEnabled: Boolean, realDebridEnabled: Boolean) {
        _uiState.value = _uiState.value.copy(
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(
                existing.copy(torBoxEnabled = torBoxEnabled, realDebridEnabled = realDebridEnabled),
            )
        }
    }

    /** Stores the TorBox key as typed (blank clears it), then checks it. */
    fun saveAndTestTorBox() {
        val apiKey = _uiState.value.torBoxApiKey.trim()
        viewModelScope.launch {
            if (apiKey.isNotBlank()) tokenProvider.saveToken(apiKey) else tokenProvider.clearToken()
            testTorBoxConnection()
        }
    }

    /** Stores the Real-Debrid token as typed (blank clears it), then checks it. */
    fun saveAndTestRealDebrid() {
        val apiKey = _uiState.value.realDebridApiKey.trim()
        viewModelScope.launch {
            if (apiKey.isNotBlank()) {
                tokenProvider.saveToken(DebridProviderKey.REAL_DEBRID, apiKey)
            } else {
                tokenProvider.clearToken(DebridProviderKey.REAL_DEBRID)
            }
            testRealDebridConnection()
        }
    }

    fun updatePlaybackSpeed(speed: Float) {
        _uiState.value = _uiState.value.copy(playbackSpeed = PlaybackSpeedResolver.settingsSpeed(speed))
    }

    fun updateResumeRewindSeconds(seconds: Int) {
        _uiState.value = _uiState.value.copy(
            resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(seconds),
        )
    }

    fun updateRewindSeconds(seconds: Int) {
        playerManager.setRewindSeconds(seconds)
        _uiState.value = _uiState.value.copy(rewindSeconds = playerManager.rewindSeconds())
    }

    fun updateForwardSeconds(seconds: Int) {
        playerManager.setForwardSeconds(seconds)
        _uiState.value = _uiState.value.copy(forwardSeconds = playerManager.forwardSeconds())
    }

    fun updateFontSize(size: Int) {
        _uiState.value = _uiState.value.copy(fontSize = ReaderFontSize.clamp(size))
    }

    fun updateFontFamily(family: ReaderFontFamily) {
        _uiState.value = _uiState.value.copy(fontFamily = family)
    }

    fun updateReaderTheme(theme: ReaderTheme) {
        _uiState.value = _uiState.value.copy(readerTheme = theme)
    }

    fun updateReaderMargin(margin: ReaderMargin) {
        _uiState.value = _uiState.value.copy(readerMargin = margin)
    }

    fun updateReaderLineSpacing(lineSpacing: ReaderLineSpacing) {
        _uiState.value = _uiState.value.copy(readerLineSpacing = lineSpacing)
    }

    fun updateReadAloudRate(rate: Float) {
        _uiState.value = _uiState.value.copy(readAloudRate = ReadAloudPreferences.clampRate(rate))
    }

    fun updateReadAloudVoice(name: String?) {
        _uiState.value = _uiState.value.copy(readAloudVoiceName = name)
    }

    fun loadReadAloudVoices() {
        if (_uiState.value.readAloudVoices != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(readAloudVoices = readAloudController.voices())
        }
    }

    fun updateDailyPageGoal(value: String) {
        _uiState.value = _uiState.value.copy(dailyPageGoalText = value.filter(Char::isDigit).take(5))
    }

    fun updateDailyMinutesGoal(value: String) {
        _uiState.value = _uiState.value.copy(dailyMinutesGoalText = value.filter(Char::isDigit).take(5))
    }

    fun updateWeeklyPageGoal(value: String) {
        _uiState.value = _uiState.value.copy(weeklyPageGoalText = value.filter(Char::isDigit).take(6))
    }

    fun updateWeeklyMinutesGoal(value: String) {
        _uiState.value = _uiState.value.copy(weeklyMinutesGoalText = value.filter(Char::isDigit).take(6))
    }

    fun suggestGoalDefaults() {
        viewModelScope.launch {
            val currentZone = ZoneId.systemDefault()
            val summary = StatsCalculator.calculate(
                items = libraryRepository.observeAll().first(),
                sessions = listeningSessionDao.getAllSync(),
                today = LocalDate.now(currentZone),
                zoneId = currentZone,
            )
            val weeklyPages = summary.weeklyPagesRead.takeIf { it > 0 } ?: 140
            val weeklyMinutes = summary.weeklyListeningMs.minutesRoundedUp()
                .takeIf { it > 0 }
                ?: 210
            _uiState.value = _uiState.value.copy(
                dailyPageGoalText = (weeklyPages / 7).coerceAtLeast(20).toString(),
                dailyMinutesGoalText = (weeklyMinutes / 7).coerceAtLeast(30).toString(),
                weeklyPageGoalText = weeklyPages.coerceAtLeast(140).toString(),
                weeklyMinutesGoalText = weeklyMinutes.coerceAtLeast(210).toString(),
            )
        }
    }

    fun toggleAllowMobileDataDownloads(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(allowMobileDataDownloads = enabled)
    }

    /** Saved at once, like the provider switches; there is nothing to batch. */
    fun toggleRemoveDownloadsWhenFinished(enabled: Boolean) {
        downloadRemovalPreferences.removeWhenFinished = enabled
        _uiState.value = _uiState.value.copy(removeDownloadsWhenFinished = enabled)
    }

    fun updateAudiobookDeliveryPreference(preference: AudiobookDeliveryPreference) {
        _uiState.value = _uiState.value.copy(audiobookDeliveryPreference = preference)
    }

    fun toggleLoudnessNormalization(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(loudnessNormalizationEnabled = enabled)
    }

    /** Saved at once; it only changes what happens when a book ends. */
    /** The automatic sleep timer saves as it's changed, like Up next. */
    fun updateBedtimeTimer(change: (BedtimeTimerSettings) -> BedtimeTimerSettings) {
        val next = change(_uiState.value.bedtimeTimer)
        bedtimeSleepTimer.update(next)
        _uiState.value = _uiState.value.copy(bedtimeTimer = next)
    }

    fun toggleContinueToNextInSeries(enabled: Boolean) {
        upNextPreferences.continueSeries = enabled
        _uiState.value = _uiState.value.copy(continueToNextInSeries = enabled)
    }

    fun toggleFadeOutAtChapterEnd(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(fadeOutAtChapterEnd = enabled)
    }

    fun updateKindleEmail(email: String) {
        _uiState.value = _uiState.value.copy(
            kindleEmail = email,
            kindleEmailError = null,
        )
    }

    fun toggleShakeReset(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(shakeResetEnabled = enabled)
    }

    fun setShakeWindowStart(hour: Int) {
        _uiState.value = _uiState.value.copy(shakeResetWindowStart = hour.coerceIn(0, 23))
    }

    fun setShakeWindowEnd(hour: Int) {
        _uiState.value = _uiState.value.copy(shakeResetWindowEnd = hour.coerceIn(0, 23))
    }

    fun saveSettings() {
        val state = _uiState.value
        if (state.isTestingTorBoxConnection || state.isTestingRealDebridConnection) return

        // Validate Kindle email if non-empty
        val trimmedKindle = state.kindleEmail.trim()
        if (trimmedKindle.isNotBlank() && !isValidKindleEmail(trimmedKindle)) {
            _uiState.value = state.copy(
                kindleEmailError = "Enter a valid @kindle.com or @free.kindle.com address",
            )
            return
        }

        _uiState.value = state.copy(isSaving = true, error = null, kindleEmailError = null)
        viewModelScope.launch {
            try {
                val existing = userSettingsDao.get()
                // Provider switches and keys are saved where they are edited,
                // on Sources; writing this screen's copy back would undo them.
                val entity = normalizeDownloadProvider((existing ?: UserSettingsEntity()).copy(
                    playbackSpeed = PlaybackSpeedResolver.settingsSpeed(state.playbackSpeed),
                    resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(state.resumeRewindSeconds),
                    fontSize = ReaderFontSize.clamp(state.fontSize),
                    fontFamily = state.fontFamily.storageValue,
                    dailyPageGoal = state.dailyPageGoalText.toIntOrNull() ?: existing?.dailyPageGoal ?: 0,
                    dailyMinutesGoal = state.dailyMinutesGoalText.toIntOrNull() ?: existing?.dailyMinutesGoal ?: 0,
                    weeklyPageGoal = state.weeklyPageGoalText.toIntOrNull() ?: existing?.weeklyPageGoal ?: 0,
                    weeklyMinutesGoal = state.weeklyMinutesGoalText.toIntOrNull() ?: existing?.weeklyMinutesGoal ?: 0,
                    allowMobileDataDownloads = state.allowMobileDataDownloads,
                    audiobookDeliveryPreference = AudiobookDeliverySettingsMapping.toStorage(
                        state.audiobookDeliveryPreference,
                    ),
                    loudnessNormalizationEnabled = state.loudnessNormalizationEnabled,
                    shakeResetWindowStart = if (state.shakeResetEnabled) state.shakeResetWindowStart else null,
                    shakeResetWindowEnd = if (state.shakeResetEnabled) state.shakeResetWindowEnd else null,
                    fadeOutAtChapterEnd = state.fadeOutAtChapterEnd,
                    kindleEmail = trimmedKindle,
                ))
                userSettingsDao.upsert(entity)
                readerPagePreferences.write(state.readerTheme)
                readerPagePreferences.writeMargin(state.readerMargin)
                readerPagePreferences.writeLineSpacing(state.readerLineSpacing)
                readAloudPreferences.setVoiceName(state.readAloudVoiceName)
                readAloudController.reloadVoice()
                readAloudController.setSpeechRate(state.readAloudRate)
                playerManager.setShakeWindow(
                    start = if (state.shakeResetEnabled) state.shakeResetWindowStart else null,
                    end = if (state.shakeResetEnabled) state.shakeResetWindowEnd else null,
                )
                playerManager.setFadeOutAtChapterEnd(state.fadeOutAtChapterEnd)
                // Applied now, not only at the next start, as the other playback settings are.
                playerManager.setLoudnessNormalizationEnabled(state.loudnessNormalizationEnabled)
                _uiState.value = _uiState.value.copy(isSaving = false, saveSuccess = true)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = "Failed to save: ${e.message}",
                )
            }
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isImporting) return
        _uiState.value = _uiState.value.copy(
            isImporting = true,
            importProgress = 0f,
            importSummary = null,
            error = null,
        )
        viewModelScope.launch {
            localImportScheduler.schedule(uris).fold(
                onSuccess = ::observeLocalImportWork,
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isImporting = false,
                        importProgress = 1f,
                        importSummary = LocalImportSummary(0, 0, listOf(error.message ?: "Import failed")),
                    )
                },
            )
        }
    }

    private fun observeLocalImportWork(workId: java.util.UUID) {
        viewModelScope.launch {
            localImportScheduler.observe(workId)
                .onEach { info ->
                    if (info == null) return@onEach
                    _uiState.value = _uiState.value.copy(
                        isImporting = !info.state.isFinished,
                        importProgress = LocalImportWorker.progress(info),
                        importSummary = LocalImportWorker.summary(info),
                    )
                }
                .takeWhile { info -> info?.state?.isFinished != true }
                .collect { }
        }
    }

    fun clearImportSummary() {
        _uiState.value = _uiState.value.copy(importSummary = null)
    }

    fun scanStorage() {
        val storage = _uiState.value.storageState
        if (storage.hasOperationInProgress()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(isScanning = true, error = null),
            )
            runCatching {
                val downloadedItems = libraryRepository.getDownloadedItems()
                val linkedPaths = libraryRepository.getAllItems().flatMap { item ->
                    downloadPathsFor(item.localFilePath, item.localPartPaths, item.torBoxAudioParts)
                }
                val unlinked = storageManager.unlinkedDownloads(linkedPaths)
                val itemStates = downloadedItems.map { item ->
                    val paths = downloadPathsFor(item.localFilePath, item.localPartPaths, item.torBoxAudioParts)
                    val check = classifyDownloadRecordFiles(
                        localFilePath = null,
                        localPartPaths = paths,
                    ) { path -> storageManager.fileExists(path) }
                    StorageItemState(
                        id = item.id,
                        title = item.title,
                        format = item.format.name,
                        sizeBytes = paths.sumOf { path -> storageManager.fileSizeBytes(path) },
                        paths = paths,
                        fileState = check.state,
                        missingFileCount = check.missingFileCount,
                        isImported = ManagedStorageRoots.isImported(paths, appContext.filesDir),
                    )
                }
                _uiState.value.storageState.copy(
                    totalSizeBytes = storageManager.totalBookSizeBytes(),
                    clearableSizeBytes = itemStates.filterNot { it.isImported }.sumOf { it.sizeBytes } +
                        unlinked.sumOf { it.second },
                    unlinkedFiles = unlinked.map { it.first },
                    unlinkedSizeBytes = unlinked.sumOf { it.second },
                    downloadedItemCount = downloadedItems.size,
                    missingDownloadItemCount = itemStates.count { it.fileState != DownloadRecordFileState.COMPLETE },
                    downloadedItems = itemStates,
                    isScanning = false,
                    error = null,
                )
            }.fold(
                onSuccess = { next ->
                    _uiState.value = _uiState.value.copy(storageState = next)
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            isScanning = false,
                            error = error.message ?: "Storage scan failed",
                        ),
                    )
                },
            )
        }
    }

    fun requestRemoveUnlinkedFiles() {
        val storage = _uiState.value.storageState
        if (storage.unlinkedFiles.isEmpty()) return
        _uiState.value = _uiState.value.copy(storageState = storage.copy(showRemoveUnlinkedConfirmation = true))
    }

    fun dismissRemoveUnlinkedFiles() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(showRemoveUnlinkedConfirmation = false),
        )
    }

    /** Deletes only the files listed as unlinked; no library entry is touched. */
    fun removeUnlinkedFiles() {
        val storage = _uiState.value.storageState
        if (storage.unlinkedFiles.isEmpty() || storage.activeDownloadCount > 0 || storage.hasOperationInProgress()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(isClearing = true, showRemoveUnlinkedConfirmation = false, error = null),
            )
            runCatching {
                check(storageManager.deleteFiles(storage.unlinkedFiles)) { "Some files could not be removed" }
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(storageState = _uiState.value.storageState.copy(isClearing = false))
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            isClearing = false,
                            error = error.message ?: "Could not remove unlinked files",
                        ),
                    )
                },
            )
        }
    }

    fun showRepairAllConfirmation() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(showRepairAllConfirmation = true),
        )
    }

    fun dismissRepairAllConfirmation() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(showRepairAllConfirmation = false),
        )
    }

    fun repairMissingDownloadRecords() {
        val storage = _uiState.value.storageState
        if (storage.hasOperationInProgress()) return
        val ids = storage.downloadedItems.filter { it.fileState != DownloadRecordFileState.COMPLETE }.map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(isRepairing = true, showRepairAllConfirmation = false, error = null),
            )
            runCatching { ids.forEach { libraryRepository.repairMissingDownloadRecord(it) } }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(isRepairing = false),
                    )
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            isRepairing = false,
                            error = error.message ?: "Could not repair records",
                        ),
                    )
                },
            )
        }
    }

    fun repairMissingDownloadRecord(itemId: Long) {
        val storage = _uiState.value.storageState
        val item = storage.downloadedItems.firstOrNull { it.id == itemId } ?: return
        if (item.fileState == DownloadRecordFileState.COMPLETE || storage.hasOperationInProgress()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(repairingItemId = itemId, error = null),
            )
            runCatching { libraryRepository.repairMissingDownloadRecord(itemId) }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(repairingItemId = null),
                    )
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            repairingItemId = null,
                            error = error.message ?: "Could not repair ${item.title}",
                        ),
                    )
                },
            )
        }
    }

    fun showClearAllConfirmation() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(showClearAllConfirmation = true),
        )
    }

    fun dismissClearAllConfirmation() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(showClearAllConfirmation = false),
        )
    }

    fun clearAllDownloads() {
        val storage = _uiState.value.storageState
        if (storage.activeDownloadCount > 0 || storage.hasOperationInProgress()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(isClearing = true, showClearAllConfirmation = false, error = null),
            )
            runCatching {
                check(storageManager.deleteAllDownloads()) { "Some downloaded files could not be removed" }
                // Only rows whose files lived in the downloads folder. Clearing
                // every DOWNLOADED row also cut imported books off from their
                // files, which this action never deletes.
                libraryRepository.getDownloadedItems()
                    .filterNot { item ->
                        ManagedStorageRoots.isImported(
                            downloadPathsFor(item.localFilePath, item.localPartPaths, item.torBoxAudioParts),
                            appContext.filesDir,
                        )
                    }
                    .forEach { libraryRepository.clearDownloadStateForItem(it.id) }
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(isClearing = false),
                    )
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            isClearing = false,
                            error = error.message ?: "Could not clear downloads",
                        ),
                    )
                },
            )
        }
    }

    /** Asks before removing a download; imported books are never offered. */
    fun requestClearSingleDownload(itemId: Long) {
        val storage = _uiState.value.storageState
        val item = storage.downloadedItems.firstOrNull { it.id == itemId } ?: return
        if (item.isImported) return
        _uiState.value = _uiState.value.copy(storageState = storage.copy(pendingClearItemId = itemId))
    }

    fun dismissClearSingleDownload() {
        _uiState.value = _uiState.value.copy(
            storageState = _uiState.value.storageState.copy(pendingClearItemId = null),
        )
    }

    fun confirmClearSingleDownload() {
        val itemId = _uiState.value.storageState.pendingClearItemId ?: return
        dismissClearSingleDownload()
        clearSingleDownload(itemId)
    }

    private fun clearSingleDownload(itemId: Long) {
        val storage = _uiState.value.storageState
        val item = storage.downloadedItems.firstOrNull { it.id == itemId } ?: return
        if (item.isImported) return
        if (storage.activeDownloadCount > 0 || storage.hasOperationInProgress()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                storageState = storage.copy(clearingItemId = itemId, error = null),
            )
            runCatching {
                check(storageManager.deleteFiles(item.paths)) { "One or more files could not be removed" }
                libraryRepository.clearDownloadStateForItem(itemId)
            }.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(clearingItemId = null),
                    )
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        storageState = _uiState.value.storageState.copy(
                            clearingItemId = null,
                            error = error.message ?: "Could not clear ${item.title}",
                        ),
                    )
                },
            )
        }
    }

    fun defaultBackupFileName(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        return "ForgeAndFable_backup_$stamp.ffbackup"
    }

    fun createBackup(uri: Uri) {
        if (_uiState.value.backupState.isExporting || _uiState.value.backupState.isImporting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                backupState = _uiState.value.backupState.copy(
                    isExporting = true,
                    progress = 0f,
                    message = null,
                    error = null,
                    importSummary = null,
                ),
            )
            runCatching {
                backupExportUseCase(uri).collect { progress ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(progress = progress),
                    )
                }
            }.fold(
                onSuccess = {
                    val now = System.currentTimeMillis()
                    setLastBackupTimestamp(now)
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isExporting = false,
                            progress = 1f,
                            lastBackupAt = now,
                            snapshot = snapshotStore.latest(),
                            message = "Backup created",
                        ),
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isExporting = false,
                            error = error.message ?: "Backup failed",
                        ),
                    )
                },
            )
        }
    }

    fun restoreBackup(uri: Uri) {
        if (_uiState.value.backupState.isExporting || _uiState.value.backupState.isImporting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                backupState = _uiState.value.backupState.copy(
                    isImporting = true,
                    progress = 0.1f,
                    message = null,
                    error = null,
                    importSummary = null,
                ),
            )
            runCatching {
                var summary = BackupImportSummary()
                backupImportUseCase(uri).collect { importedSummary ->
                    summary = importedSummary
                }
                summary
            }.fold(
                onSuccess = { summary ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isImporting = false,
                            progress = 1f,
                            importSummary = summary,
                            snapshot = snapshotStore.latest(),
                            message = "Restore complete",
                        ),
                    )
                    scanStorage()
                    restoredDownloadQueue.enqueue(summary)
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isImporting = false,
                            error = error.message ?: "Restore failed",
                        ),
                    )
                },
            )
        }
    }

    /**
     * Restores the copy the app made for itself, without a file picker.
     *
     * The card on an empty shelf is the obvious route back, but a user who
     * dismissed it — or who imported a book first — needs one that is always
     * here, and the snapshot in private storage is invisible to the document
     * picker.
     */
    fun restoreFromAutomaticBackup() {
        val backup = _uiState.value.backupState
        if (backup.isExporting || backup.isImporting || backup.isRestoringSnapshot) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                backupState = backup.copy(
                    isRestoringSnapshot = true,
                    message = null,
                    error = null,
                    importSummary = null,
                ),
            )
            restoreFromSnapshot.restore().fold(
                onSuccess = { summary ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isRestoringSnapshot = false,
                            importSummary = summary,
                            snapshot = snapshotStore.latest(),
                            message = "Library restored from this device's automatic backup",
                        ),
                    )
                    scanStorage()
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        backupState = _uiState.value.backupState.copy(
                            isRestoringSnapshot = false,
                            error = error.message ?: "Restore failed",
                        ),
                    )
                },
            )
        }
    }

    fun clearBackupMessage() {
        _uiState.value = _uiState.value.copy(
            backupState = _uiState.value.backupState.copy(message = null, error = null, importSummary = null),
        )
    }

    fun testTorBoxConnection() {
        val apiKey = _uiState.value.torBoxApiKey.trim()
        if (apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                torBoxConnectionMessage = "Enter a TorBox API key first",
                torBoxConnectionError = true,
                isTestingTorBoxConnection = false,
                saveSuccess = false,
            )
            return
        }

        if (_uiState.value.isTestingTorBoxConnection) return

        _uiState.value = _uiState.value.copy(
            isTestingTorBoxConnection = true,
            torBoxConnectionMessage = null,
            torBoxConnectionError = false,
            saveSuccess = false,
            error = null,
        )
        viewModelScope.launch {
            val result = torBoxRepository.checkAuth(apiKey)
            _uiState.value = result.fold(
                onSuccess = { verified ->
                    if (verified) {
                        _uiState.value.copy(
                            isTestingTorBoxConnection = false,
                            torBoxConnectionMessage = "TorBox connection verified",
                            torBoxConnectionError = false,
                        )
                    } else {
                        _uiState.value.copy(
                            isTestingTorBoxConnection = false,
                            torBoxConnectionMessage = "TorBox API key is invalid or the connection failed",
                            torBoxConnectionError = true,
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.value.copy(
                        isTestingTorBoxConnection = false,
                        torBoxConnectionMessage = torBoxFailureMessage(throwable),
                        torBoxConnectionError = true,
                    )
                },
            )
        }
    }

    fun testRealDebridConnection() {
        val apiKey = _uiState.value.realDebridApiKey.trim()
        if (apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                realDebridConnectionMessage = "Enter a Real-Debrid API token first",
                realDebridConnectionError = true,
                isTestingRealDebridConnection = false,
                saveSuccess = false,
            )
            return
        }

        if (_uiState.value.isTestingRealDebridConnection) return

        _uiState.value = _uiState.value.copy(
            isTestingRealDebridConnection = true,
            realDebridConnectionMessage = null,
            realDebridConnectionError = false,
            saveSuccess = false,
            error = null,
        )
        viewModelScope.launch {
            val result = realDebridRepository.checkAuth(apiKey)
            _uiState.value = result.fold(
                onSuccess = { verified ->
                    if (verified) {
                        _uiState.value.copy(
                            isTestingRealDebridConnection = false,
                            realDebridConnectionMessage = "Real-Debrid connection verified",
                            realDebridConnectionError = false,
                        )
                    } else {
                        _uiState.value.copy(
                            isTestingRealDebridConnection = false,
                            realDebridConnectionMessage = "Real-Debrid API token is invalid",
                            realDebridConnectionError = true,
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.value.copy(
                        isTestingRealDebridConnection = false,
                        realDebridConnectionMessage = realDebridFailureMessage(throwable),
                        realDebridConnectionError = true,
                    )
                },
            )
        }
    }

    fun clearSaveConfirmation() {
        _uiState.value = _uiState.value.copy(saveSuccess = false)
    }

    private fun torBoxFailureMessage(throwable: Throwable): String {
        val message = throwable.message.orEmpty()
        return when {
            message.contains("invalid", ignoreCase = true) -> "TorBox API key is invalid"
            message.contains("401") || message.contains("403") -> "TorBox API key is invalid"
            message.isBlank() -> "TorBox connection failed"
            else -> "TorBox connection failed: $message"
        }
    }

    private fun realDebridFailureMessage(throwable: Throwable): String {
        val message = throwable.message.orEmpty()
        return when {
            message.contains("invalid", ignoreCase = true) -> "Real-Debrid API token is invalid"
            message.contains("401") || message.contains("403") -> "Real-Debrid API token is invalid"
            message.isBlank() -> "Real-Debrid connection failed"
            else -> "Real-Debrid connection failed: $message"
        }
    }

    private fun isValidKindleEmail(email: String): Boolean =
        KindleEmailValidator.isValid(email)

    private fun normalizeDownloadProvider(settings: UserSettingsEntity): UserSettingsEntity =
        DebridDownloadProviderSelection.normalize(
            torBoxEnabled = settings.torBoxEnabled,
            realDebridEnabled = settings.realDebridEnabled,
        ).let { (torBoxEnabled, realDebridEnabled) ->
            settings.copy(
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
            )
        }

    private fun downloadPathsFor(localFilePath: String?, localPartPaths: String?, torBoxAudioParts: String? = null): List<String> =
        (listOfNotNull(localFilePath) + DebridAudioParts.decodeLocalPaths(localPartPaths) +
            DebridAudioParts.decode(torBoxAudioParts).mapNotNull { it.localPath })
            .filter { it.isNotBlank() }
            .distinct()

    private fun lastBackupTimestamp(): Long? =
        appContext.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_BACKUP_AT, 0L)
            .takeIf { it > 0L }

    private fun setLastBackupTimestamp(timestamp: Long) {
        appContext.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
            .edit { putLong(KEY_LAST_BACKUP_AT, timestamp) }
    }

    companion object {
        private const val BACKUP_PREFS = "forge_backup"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
    }
}
