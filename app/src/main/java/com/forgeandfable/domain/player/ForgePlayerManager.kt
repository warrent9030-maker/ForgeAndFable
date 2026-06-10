package com.forgeandfable.domain.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.session.MediaSessionService
import com.forgeandfable.data.local.dao.PlaybackSpeedOverrideDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin wrapper around ExoPlayer with a reactive interface the
 * ViewModels and Composables can observe.
 */
data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTitle: String = "",
    val currentAuthor: String = "",
    val currentChapter: String = "",
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressFraction: Float = 0f, // 0f … 1f
    val libraryItemId: Long? = null,
    val chapters: List<PlayerChapter> = emptyList(),
    val currentChapterIndex: Int = -1,
    val hasChapters: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerEndsAtMs: Long? = null,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerDurationMinutes: Int? = null,
    val sleepTimerIsEndOfChapter: Boolean = false,
    val sleepTimerChapterTargetIndex: Int = -1,
)

data class PlayerChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
)

@OptIn(UnstableApi::class)
@Singleton
class ForgePlayerManager @Inject constructor(
    @ApplicationContext
    private val context: Context,
    private val userSettingsDao: UserSettingsDao,
    private val playbackSpeedOverrideDao: PlaybackSpeedOverrideDao,
) {

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progressTicker: Job? = null
    private var sleepTimerJob: Job? = null
    private var resumeJob: Job? = null
    private var shouldApplyResumeRewind = false
    private val chapters = mutableListOf<PlayerChapter>()
    private var playbackSpeed = 1.0f
    private var currentMediaUrl: String = ""
    private var currentMediaTitle: String = ""
    private var currentMediaAuthor: String = ""
    private var currentArtworkUri: Uri? = null
    private var lastPublishedChapterIndex: Int = -1

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH) // audiobooks
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                if (isPlaying) startProgressTicker() else {
                    updateProgressIfReady()
                    stopProgressTicker()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateProgressIfReady()
                if (playbackState == Player.STATE_ENDED && _playbackState.value.sleepTimerIsEndOfChapter) {
                    clearSleepTimer()
                }
            }

            override fun onMetadata(metadata: Metadata) {
                addChapters(metadata)
                updateProgressIfReady()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                updateProgressIfReady()
            }
        })
        setPlaybackSpeed(playbackSpeed)
    }

    /**
     * Load and start playing a remote or local audio file with metadata.
     */
    suspend fun loadAndPlay(
        url: String,
        title: String,
        author: String = "",
        chapter: String = "",
        coverUrl: String? = null,
        seekToMs: Long = 0L,
        libraryItemId: Long? = null,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) = loadAndPlay(
        urls = listOf(url),
        title = title,
        author = author,
        chapter = chapter,
        coverUrl = coverUrl,
        seekToMs = seekToMs,
        libraryItemId = libraryItemId,
        chapterTitles = chapterTitles,
    )

    /**
     * Load and start playing a remote or local audio playlist as one logical audiobook.
     */
    suspend fun loadAndPlay(
        urls: List<String>,
        title: String,
        author: String = "",
        chapter: String = "",
        coverUrl: String? = null,
        seekToMs: Long = 0L,
        libraryItemId: Long? = null,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) {
        val playableUrls = urls.filter { it.isNotBlank() }
        if (playableUrls.isEmpty()) return
        val resolvedSpeed = resolvePlaybackSpeed(libraryItemId)
        val firstUrl = playableUrls.first()
        currentMediaUrl = firstUrl
        currentMediaTitle = title
        currentMediaAuthor = author
        currentArtworkUri = coverUrl?.let { Uri.parse(it) }
        lastPublishedChapterIndex = -1
        shouldApplyResumeRewind = false
        exoPlayer.apply {
            chapters.clear()
            if (playableUrls.size == 1) {
                chapters.addAll(parseLocalChapters(firstUrl))
            }
            applyChapterTitles(chapterTitles)
            val initialChapterLabel = PlaybackUx.displayCurrentChapterLabel(
                currentChapter = chapters.sortedBy { it.startMs }.firstOrNull()?.title ?: chapter,
                chapters = chapters,
                currentChapterIndex = chapters.indexOfFirst {
                    it.startMs == chapters.minOfOrNull(PlayerChapter::startMs)
                },
            )
            val mediaItems = playableUrls.mapIndexed { index, playableUrl ->
                val mediaUri = if (playableUrl.startsWith("/")) {
                    Uri.fromFile(File(playableUrl))
                } else {
                    Uri.parse(playableUrl)
                }
                MediaItem.Builder()
                    .setUri(mediaUri)
                    .setMediaId(playableUrl)
                    .setMediaMetadata(
                        buildMediaMetadata(
                            title,
                            author,
                            if (playableUrls.size > 1) "Part ${index + 1}" else initialChapterLabel,
                            currentArtworkUri,
                        ),
                    )
                    .build()
            }
            setMediaItems(mediaItems)
            applyPlaybackSpeed(resolvedSpeed)
            prepare()
            play()
            if (seekToMs > 0L) seekTo(seekToMs)
        }
        ensurePlaybackService()

        _playbackState.value = PlaybackState(
            isPlaying = true,
            currentTitle = title,
            currentAuthor = author,
            currentChapter = chapters.firstOrNull()?.title ?: chapter,
            coverUrl = coverUrl,
            libraryItemId = libraryItemId,
            chapters = chapters.sortedBy { it.startMs },
            currentChapterIndex = chapters.indexOfFirst { it.startMs == chapters.minOfOrNull(PlayerChapter::startMs) },
            hasChapters = chapters.isNotEmpty(),
            playbackSpeed = playbackSpeed,
            sleepTimerEndsAtMs = _playbackState.value.sleepTimerEndsAtMs,
            sleepTimerRemainingMs = _playbackState.value.sleepTimerRemainingMs,
            sleepTimerDurationMinutes = _playbackState.value.sleepTimerDurationMinutes,
            sleepTimerIsEndOfChapter = _playbackState.value.sleepTimerIsEndOfChapter,
            sleepTimerChapterTargetIndex = _playbackState.value.sleepTimerChapterTargetIndex,
        )
        startProgressTicker()
    }

    fun play() {
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_ENDED
        ) {
            if (exoPlayer.isPlaying) return
            if (resumeJob?.isActive == true) return
            val applyResumeRewind = shouldApplyResumeRewind
            shouldApplyResumeRewind = false
            resumeJob = scope.launch {
                val rewindMs = if (applyResumeRewind) resolveResumeRewindMs() else 0L
                if (!exoPlayer.isPlaying && rewindMs > 0L) {
                    exoPlayer.seekTo((exoPlayer.currentPosition - rewindMs).coerceAtLeast(0L))
                }
                if (!exoPlayer.isPlaying) {
                    exoPlayer.play()
                    ensurePlaybackService()
                }
            }
        }
    }

    fun pause() {
        resumeJob?.cancel()
        if (exoPlayer.isPlaying) {
            shouldApplyResumeRewind = true
        }
        exoPlayer.pause()
    }

    fun stop() {
        resumeJob?.cancel()
        shouldApplyResumeRewind = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        stopProgressTicker()
        clearSleepTimer()
        _playbackState.value = PlaybackState(playbackSpeed = playbackSpeed)
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val duration = exoPlayer.duration
        val targetPosition = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        exoPlayer.seekTo(targetPosition)
        updateProgressIfReady()
    }

    fun seekBy(offsetMs: Long) {
        val currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
        val requestedPosition = currentPosition + offsetMs
        val duration = exoPlayer.duration
        val newPos = if (duration > 0L) {
            requestedPosition.coerceIn(0L, duration)
        } else {
            requestedPosition.coerceAtLeast(0L)
        }
        seekTo(newPos)
    }

    fun seekToPreviousChapter() {
        val state = _playbackState.value
        if (!state.hasChapters) return
        val currentIndex = state.currentChapterIndex.coerceAtLeast(0)
        val currentChapter = state.chapters.getOrNull(currentIndex)
        val targetIndex = if (currentChapter != null &&
            state.positionMs - currentChapter.startMs > CHAPTER_RESTART_THRESHOLD_MS
        ) {
            currentIndex
        } else {
            (currentIndex - 1).coerceAtLeast(0)
        }
        state.chapters.getOrNull(targetIndex)?.let { seekTo(it.startMs) }
    }

    fun seekToNextChapter() {
        val state = _playbackState.value
        if (!state.hasChapters) return
        val nextIndex = (state.currentChapterIndex + 1)
            .coerceAtLeast(0)
            .coerceAtMost(state.chapters.lastIndex)
        state.chapters.getOrNull(nextIndex)?.let { seekTo(it.startMs) }
    }

    fun seekToChapter(index: Int) {
        val state = _playbackState.value
        state.chapters.getOrNull(index)?.let { seekTo(it.startMs) }
    }

    fun cyclePlaybackSpeed() {
        setPlaybackSpeed(PlaybackUx.nextSpeed(playbackSpeed))
    }

    fun setPlaybackSpeed(speed: Float) {
        val resolvedSpeed = PlaybackUx.closestSpeed(speed)
        applyPlaybackSpeed(resolvedSpeed)
        val itemId = _playbackState.value.libraryItemId ?: return
        scope.launch(Dispatchers.IO) {
            playbackSpeedOverrideDao.upsert(
                libraryItemId = itemId,
                playbackSpeed = PlaybackSpeedResolver.settingsSpeed(resolvedSpeed),
            )
        }
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        when (preset) {
            SleepTimerPreset.Off -> {
                clearSleepTimer()
                return
            }
            SleepTimerPreset.EndOfChapter -> {
                val state = _playbackState.value
                if (!state.hasChapters || state.currentChapterIndex < 0) {
                    clearSleepTimer()
                    return
                }
                _playbackState.value = state.copy(
                    sleepTimerEndsAtMs = null,
                    sleepTimerRemainingMs = null,
                    sleepTimerDurationMinutes = null,
                    sleepTimerIsEndOfChapter = true,
                    sleepTimerChapterTargetIndex = state.currentChapterIndex,
                )
                return
            }
            is SleepTimerPreset.FixedDuration -> {
                val minutes = preset.minutes
                if (minutes <= 0) {
                    clearSleepTimer()
                    return
                }

                val durationMs = minutes * 60_000L
                val endsAtMs = System.currentTimeMillis() + durationMs
                _playbackState.value = _playbackState.value.copy(
                    sleepTimerEndsAtMs = endsAtMs,
                    sleepTimerRemainingMs = durationMs,
                    sleepTimerDurationMinutes = minutes,
                    sleepTimerIsEndOfChapter = false,
                    sleepTimerChapterTargetIndex = -1,
                )
                sleepTimerJob = scope.launch {
                    while (true) {
                        val remainingMs = PlaybackUx.remainingTimerMs(endsAtMs, System.currentTimeMillis()) ?: 0L
                        _playbackState.value = _playbackState.value.copy(sleepTimerRemainingMs = remainingMs)
                        if (remainingMs <= 0L) {
                            pause()
                            clearSleepTimer()
                            break
                        }
                        delay(1_000L)
                    }
                }
            }
        }
    }

    fun release() {
        resumeJob?.cancel()
        stopProgressTicker()
        sleepTimerJob?.cancel()
        exoPlayer.release()
    }

    fun updateChapterTitles(chapterTitles: List<PlayerChapter>) {
        if (chapterTitles.isEmpty()) return
        applyChapterTitles(chapterTitles)
        lastPublishedChapterIndex = -1
        updateProgressIfReady()
    }

    // ── Private ─────────────────────────────────────────────────

    private fun updateProgressIfReady() {
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_BUFFERING
        ) {
            val dur = exoPlayer.duration
            val currentPosition = exoPlayer.currentPosition
            val snapshot = chapters.sortedBy { it.startMs }
            val currentChapterIndex = snapshot.indexOfLast { it.startMs <= currentPosition }
                .takeIf { it >= 0 }
                ?: snapshot.indices.firstOrNull()
                ?: -1
            val currentChapter = snapshot.getOrNull(currentChapterIndex)
            updateMediaMetadataForChapter(currentChapterIndex, currentChapter)
            _playbackState.value = _playbackState.value.copy(
                positionMs = currentPosition,
                durationMs = dur,
                progressFraction = if (dur > 0L) currentPosition.toFloat() / dur else 0f,
                libraryItemId = _playbackState.value.libraryItemId,
                currentChapter = currentChapter?.title.orEmpty(),
                chapters = snapshot,
                currentChapterIndex = currentChapterIndex,
                hasChapters = snapshot.isNotEmpty(),
                playbackSpeed = playbackSpeed,
            )
            val updatedState = _playbackState.value
            if (
                updatedState.sleepTimerIsEndOfChapter &&
                currentChapterIndex > updatedState.sleepTimerChapterTargetIndex
            ) {
                pause()
                clearSleepTimer()
            }
        }
    }

    private suspend fun resolvePlaybackSpeed(libraryItemId: Long?): Float =
        withContext(Dispatchers.IO) {
            val settingsSpeed = userSettingsDao.get()?.playbackSpeed
                ?: UserSettingsEntity().playbackSpeed
            val overrideSpeed = libraryItemId
                ?.let { playbackSpeedOverrideDao.getByItemId(it)?.playbackSpeed }
            PlaybackSpeedResolver.activeItemSpeed(
                itemOverrideSpeed = overrideSpeed,
                globalDefaultSpeed = settingsSpeed,
            )
        }

    private suspend fun resolveResumeRewindMs(): Long =
        withContext(Dispatchers.IO) {
            val seconds = userSettingsDao.get()?.resumeRewindSeconds
                ?: UserSettingsEntity().resumeRewindSeconds
            ResumeRewindResolver.settingsSeconds(seconds) * 1_000L
        }

    private fun applyPlaybackSpeed(speed: Float) {
        playbackSpeed = PlaybackUx.closestSpeed(speed)
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        _playbackState.value = _playbackState.value.copy(playbackSpeed = playbackSpeed)
    }

    private fun addChapters(metadata: Metadata) {
        repeat(metadata.length()) { index ->
            when (val entry = metadata[index]) {
                is ChapterFrame -> addChapter(entry)
            }
        }
    }

    private fun parseLocalChapters(url: String): List<PlayerChapter> {
        if (!url.startsWith("/")) return emptyList()
        val file = File(url)
        return when (file.extension.lowercase()) {
            "m4b",
            "m4a",
            "mp4" -> Mp4ChapterParser.parse(file)
            else -> emptyList()
        }
    }

    private fun addChapter(frame: ChapterFrame) {
        if (frame.startTimeMs < 0) return
        val title = frame.title().ifBlank { frame.chapterId.ifBlank { "Chapter ${chapters.size + 1}" } }
        val chapter = PlayerChapter(
            title = title,
            startMs = frame.startTimeMs.toLong(),
            endMs = frame.endTimeMs.takeIf { it > 0 }?.toLong(),
        )
        if (chapters.none { it.startMs == chapter.startMs && it.title == chapter.title }) {
            chapters.add(chapter)
        }
    }

    private fun updateMediaMetadataForChapter(currentChapterIndex: Int, currentChapter: PlayerChapter?) {
        if (currentChapterIndex == lastPublishedChapterIndex) return
        lastPublishedChapterIndex = currentChapterIndex

        val currentItem = exoPlayer.currentMediaItem ?: return
        val metadata = buildMediaMetadata(
            title = currentMediaTitle,
            author = currentMediaAuthor,
            chapter = currentChapter
                ?.let { PlaybackUx.displayChapterTitle(it, currentChapterIndex) }
                .orEmpty(),
            artworkUri = currentArtworkUri,
        )
        exoPlayer.replaceMediaItem(
            exoPlayer.currentMediaItemIndex,
            currentItem.buildUpon()
                .setMediaId(currentMediaUrl.ifBlank { currentItem.mediaId })
                .setMediaMetadata(metadata)
                .build(),
        )
    }

    private fun buildMediaMetadata(
        title: String,
        author: String,
        chapter: String,
        artworkUri: Uri?,
    ): MediaMetadata {
        val visibleSubtitle = listOf(author, chapter)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        return MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(visibleSubtitle.ifBlank { author })
            .setSubtitle(visibleSubtitle)
            .setAlbumTitle(chapter)
            .setArtworkUri(artworkUri)
            .build()
    }

    private fun applyChapterTitles(titleChapters: List<PlayerChapter>) {
        if (chapters.isEmpty() || titleChapters.isEmpty()) return
        val localChapters = chapters.sortedBy { it.startMs }
        val audibleChapters = titleChapters
            .filter { it.title.isNotBlank() }
            .sortedBy { it.startMs }
        if (audibleChapters.isEmpty()) return

        val renamed = localChapters.mapIndexed { index, localChapter ->
            val audibleChapter = audibleChapters.findClosestChapter(localChapter.startMs)
                ?: audibleChapters.getOrNull(index)
            if (audibleChapter == null || !localChapter.shouldUseExternalTitle(audibleChapter.title)) {
                localChapter
            } else {
                localChapter.copy(title = audibleChapter.title)
            }
        }

        chapters.clear()
        chapters.addAll(renamed)
    }

    private fun List<PlayerChapter>.findClosestChapter(startMs: Long): PlayerChapter? =
        minByOrNull { kotlin.math.abs(it.startMs - startMs) }
            ?.takeIf { kotlin.math.abs(it.startMs - startMs) <= AUDIBLE_CHAPTER_MATCH_TOLERANCE_MS }

    private fun String.isGenericChapterName(): Boolean {
        val normalized = trim()
        return normalized.isBlank() ||
            GENERIC_CHAPTER_REGEX.matches(normalized) ||
            GENERIC_NUMBER_REGEX.matches(normalized) ||
            GENERIC_PART_REGEX.matches(normalized)
    }

    private fun PlayerChapter.shouldUseExternalTitle(externalTitle: String): Boolean {
        val localTitle = title.trim()
        val audibleTitle = externalTitle.trim()
        if (audibleTitle.isBlank()) return false
        if (audibleTitle.isGenericChapterName()) return false
        if (localTitle.isGenericChapterName()) return true
        return localTitle.equals(audibleTitle, ignoreCase = true)
    }

    private fun ChapterFrame.title(): String {
        repeat(subFrameCount) { index ->
            val frame = getSubFrame(index)
            if (frame is TextInformationFrame && frame.id == "TIT2") {
                return frame.values.firstOrNull().orEmpty()
            }
        }
        return ""
    }

    private fun startProgressTicker() {
        if (progressTicker?.isActive == true) return
        progressTicker = scope.launch {
            while (true) {
                updateProgressIfReady()
                delay(1000L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressTicker?.cancel()
        progressTicker = null
    }

    private fun clearSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _playbackState.value = _playbackState.value.copy(
            sleepTimerEndsAtMs = null,
            sleepTimerRemainingMs = null,
            sleepTimerDurationMinutes = null,
            sleepTimerIsEndOfChapter = false,
            sleepTimerChapterTargetIndex = -1,
        )
    }

    private fun ensurePlaybackService() {
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = MediaSessionService.SERVICE_INTERFACE
        }
        ContextCompat.startForegroundService(context, intent)
    }

    private companion object {
        const val CHAPTER_RESTART_THRESHOLD_MS = 5_000L
        const val AUDIBLE_CHAPTER_MATCH_TOLERANCE_MS = 120_000L
        val GENERIC_CHAPTER_REGEX = Regex("""(?i)chapter\s*\d+""")
        val GENERIC_NUMBER_REGEX = Regex("""#?\d+""")
        val GENERIC_PART_REGEX = Regex("""(?i)(part|track)\s*\d+""")
    }
}
