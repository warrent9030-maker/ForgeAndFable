package com.forgeandfable.domain.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.session.MediaSessionService
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.PlaybackSpeedOverrideDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.data.metadata.AudioMetadataReader
import com.forgeandfable.data.repository.BookTimeline
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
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
    val playWhenReady: Boolean = false,
    val phase: PlaybackPhase = PlaybackPhase.IDLE,
    val playbackError: String? = null,
    val currentTitle: String = "",
    val currentAuthor: String = "",
    val currentChapter: String = "",
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressFraction: Float = 0f, // 0f \u2026 1f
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
    /** True while the volume fade-out (sleep timer shutdown) is in progress. */
    val sleepTimerIsFading: Boolean = false,
    /** The running timer was started by the bedtime window, not by hand. */
    val sleepTimerIsAutomatic: Boolean = false,
    val rewindSeconds: Int = PlaybackControlPolicy.DEFAULT_SECONDS,
    val forwardSeconds: Int = PlaybackControlPolicy.DEFAULT_SECONDS,
    /** Volume boost for the loaded book. */
    val volumeBoost: VolumeBoost = VolumeBoost.OFF,
    /** The spoken-word equalizer for the loaded book: every book's choice, or its own. */
    val equalizer: EqualizerSetting = EqualizerSetting(),
    /** False when this device has no Equalizer effect. */
    val equalizerAvailable: Boolean = true,
    /** Silence in the audio is skipped; a user setting, not per book. */
    val skipSilence: Boolean = false,
    /** The book about to start after this one ended; null when nothing is queued. */
    val upNext: UpNextCountdown? = null,
    /** Why the next book did not start, shown until something else is played. */
    val upNextError: String? = null,
) {
    /**
     * Skip-to-next/previous only go somewhere when there is more than one chapter. A
     * book presented as a single whole-book chapter keeps them disabled rather than
     * seeking back to where playback already is.
     */
    val canSkipChapter: Boolean get() = chapters.size > 1
}

data class PlayerChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
)

private data class PendingPlaybackLoad(
    val urls: List<String>,
    val title: String,
    val author: String,
    val chapter: String,
    val coverUrl: String?,
    val seekToMs: Long,
    val libraryItemId: Long?,
    val chapterTitles: List<PlayerChapter>,
    val partDurationsMs: List<Long>,
    val playWhenReady: Boolean,
    val refreshDescriptor: StreamRefreshDescriptor?,
    val generation: Long,
    val resolvedSpeed: Float,
)

@OptIn(UnstableApi::class)
@Singleton
class ForgePlayerManager @Inject constructor(
    @ApplicationContext
    private val context: Context,
    private val userSettingsDao: UserSettingsDao,
    private val playbackSpeedOverrideDao: PlaybackSpeedOverrideDao,
    private val listeningSessionDao: ListeningSessionDao,
    private val chapterRepository: ChapterRepository,
    private val playbackControlPreferences: PlaybackControlPreferences,
    private val libraryRepository: com.forgeandfable.data.repository.LibraryRepository,
    private val playbackDescriptorStore: PlaybackDescriptorStore,
    private val volumeBoostPreferences: VolumeBoostPreferences,
    private val bedtimeSleepTimer: BedtimeSleepTimer,
    private val equalizerPreferences: EqualizerPreferences,
) : PlaybackControl {

    /**
     * A blank state carrying the user's persisted control preferences. Every
     * site that rebuilds [PlaybackState] from scratch starts here, so a
     * preference-backed field can't be forgotten at one of them and report its
     * default while the player is set up otherwise.
     */
    private fun preferredBlankState(): PlaybackState = PlaybackState(
        rewindSeconds = playbackControlPreferences.rewindSeconds(),
        forwardSeconds = playbackControlPreferences.forwardSeconds(),
        skipSilence = playbackControlPreferences.skipSilence(),
        equalizerAvailable = equalizer != null,
    )

    private val _playbackState = MutableStateFlow(preferredBlankState())
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progressTicker: Job? = null
    private var sleepTimerJob: Job? = null
    private var fadeJob: Job? = null
    /**
     * Volume to return to once the running fade ends or is interrupted. Null
     * when no fade is in progress. A fade must never read the player's current
     * volume as its baseline: it may be mid-way through an earlier fade.
     */
    private var preFadeVolume: Float? = null
    private var resumeJob: Job? = null
    private var mirroredPositionJob: Job? = null
    /**
     * Set whenever playback is about to start or resume, and consumed the first
     * time the player is READY and playing. See [adoptMirroredPositionIfPending].
     */
    private var mirroredPositionCheckPending = false
    private var shouldApplyResumeRewind = false
    private val chapters = mutableListOf<PlayerChapter>()
    /**
     * Per-part durations (ms), parallel to the ExoPlayer playlist. Empty for
     * single-file playback \u2014 in that case book-wide positions equal in-file
     * positions and all the book-timeline helpers collapse to identity.
     */
    private var partDurationsMs: List<Long> = emptyList()
    private var playbackSpeed = 1.0f
    private var currentMediaUrl: String = ""
    private var currentMediaUrls: List<String> = emptyList()
    private var currentMediaTitle: String = ""
    private var currentMediaAuthor: String = ""
    private var currentArtworkUri: Uri? = null
    private var lastPublishedChapterIndex: Int = -1
    /** The loaded audio is a remote stream, so its chapters can only come from provider metadata. */
    private var remoteStreamLoad: Boolean = false
    /** Book-wide positions are meaningful: one file, or every part's duration known. */
    private var bookWideTimelineKnown: Boolean = true
    /** The single whole-book chapter is standing in for a book that had no chapter data. */
    private var wholeBookChapterApplied: Boolean = false
    private var streamRefreshHandler: (suspend (StreamRefreshDescriptor) -> AudiobookStreamResult)? = null
    private val streamRefreshJobs = StreamRefreshJobOwner()
    private var pendingRemoteRestore = false
    private var recoveryPlayWhenReady = false
    private val streamRefreshSession = StreamRefreshSessionController()
    private val playerErrorRecoveryPort = object : PlayerErrorRecoveryPort {
        override fun currentBookPositionMs(): Long = this@ForgePlayerManager.currentBookPositionMs()

        override suspend fun resolve(descriptor: StreamRefreshDescriptor): AudiobookStreamResult =
            streamRefreshHandler?.invoke(descriptor) ?: AudiobookStreamResult.NoPlayableAudio

        override suspend fun load(request: PlayerRecoveryLoadRequest) {
            val state = _playbackState.value
            loadAndPlayResolved(
                urls = request.playable.urls,
                title = state.currentTitle,
                author = state.currentAuthor,
                coverUrl = state.coverUrl,
                seekToMs = request.positionMs,
                libraryItemId = state.libraryItemId,
                chapterTitles = state.chapters,
                partDurationsMs = request.playable.partDurationsMs,
                playWhenReady = withContext(Dispatchers.Main.immediate) { recoveryPlayWhenReady },
                refreshDescriptor = request.playable.refreshDescriptor,
                expectedGeneration = request.generation,
                isRecoveryReload = true,
            )
        }
    }
    internal val playerErrorRecoveryController =
        ForgePlayerErrorRecoveryController(streamRefreshSession, playerErrorRecoveryPort)

    private val _shakeResetEvent = kotlinx.coroutines.flow.MutableSharedFlow<Unit>()
    val shakeResetEvent = _shakeResetEvent.asSharedFlow()

    private var sensorManager: android.hardware.SensorManager? = null
    private var accelerometerListener: android.hardware.SensorEventListener? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: android.media.audiofx.Equalizer? = null
    private var loudnessNormalizationEnabled = true
    private val sessionTracker = ListeningSessionTracker()
    private var shakeWindowStart: Int? = null  // cached from settings
    private var shakeWindowEnd: Int? = null    // cached from settings
    private var fadeOutAtChapterEnd: Boolean = false

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH) // audiobooks
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private fun registerShakeListener() {
        if (accelerometerListener != null) return
        val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        this.sensorManager = manager
        val accelerometer = manager.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
        
        var lastShakeTime = 0L

        accelerometerListener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(event: android.hardware.SensorEvent?) {
                if (event == null) return
                if (!isShakeWindowActive()) return
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val acceleration = Math.sqrt((x * x + y * y + z * z).toDouble()).toFloat()
                
                if (acceleration > 20f) { // ~2.5g (if standard gravity ~9.8)
                    val now = System.currentTimeMillis()
                    if (now - lastShakeTime > 2000L) {
                        lastShakeTime = now
                        handleShake()
                    }
                }
            }
            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
        }
        manager.registerListener(accelerometerListener, accelerometer, android.hardware.SensorManager.SENSOR_DELAY_UI)
    }

    private fun unregisterShakeListener() {
        sensorManager?.unregisterListener(accelerometerListener)
        accelerometerListener = null
        sensorManager = null
    }

    private fun handleShake() {
        val state = _playbackState.value
        val originalMinutes = state.sleepTimerDurationMinutes
        if (originalMinutes != null) {
            // A shake restarts the timer it found, automatic or not.
            startSleepTimer(SleepTimerPreset.FixedDuration(originalMinutes), automatic = state.sleepTimerIsAutomatic)
            scope.launch { _shakeResetEvent.emit(Unit) }
        }
    }

    private fun isShakeWindowActive(): Boolean =
        ShakeWindowPolicy.isActive(
            shakeWindowStart,
            shakeWindowEnd,
            java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
        )

    init {
        exoPlayer.skipSilenceEnabled = playbackControlPreferences.skipSilence()
        initLoudnessEnhancer()
        scope.launch {
            val savedValue = withContext(Dispatchers.IO) {
                userSettingsDao.get()?.loudnessNormalizationEnabled ?: true
            }
            setLoudnessNormalizationEnabled(savedValue)
        }
        // Each book keeps its own boost; re-read it whenever a different book loads.
        scope.launch {
            _playbackState.map { it.libraryItemId }.distinctUntilChanged().collect { itemId ->
                val boost = volumeBoostPreferences.boostFor(itemId)
                _playbackState.value = _playbackState.value.copy(
                    volumeBoost = boost,
                    equalizer = equalizerPreferences.settingFor(itemId),
                )
                applyLoudnessGain()
                applyEqualizer()
            }
        }
        scope.launch {
            val settings = withContext(Dispatchers.IO) { userSettingsDao.get() }
            shakeWindowStart = settings?.shakeResetWindowStart
            shakeWindowEnd = settings?.shakeResetWindowEnd
        }
        scope.launch {
            val settings = withContext(Dispatchers.IO) { userSettingsDao.get() }
            fadeOutAtChapterEnd = settings?.fadeOutAtChapterEnd ?: false
        }
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                if (isPlaying) {
                    _playbackState.value.libraryItemId?.let { itemId ->
                        persistSession(sessionTracker.onPlayStarted(itemId))
                    }
                    startProgressTicker()
                    startBedtimeTimerIfDue()
                    val state = _playbackState.value
                    if (state.sleepTimerRemainingMs != null || state.sleepTimerIsEndOfChapter) {
                        registerShakeListener()
                    }
                } else {
                    flushListeningSession()
                    updateProgressIfReady()
                    stopProgressTicker()
                    unregisterShakeListener()
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                publishPlaybackPhase()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Covers every way of resuming: the app, the notification, a
                // headset button, the car.
                if (playWhenReady) {
                    mirroredPositionCheckPending = true
                    adoptMirroredPositionIfPending()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateProgressIfReady()
                if (playbackState == Player.STATE_READY) adoptMirroredPositionIfPending()
                if (playbackState == Player.STATE_ENDED) {
                    publishFinishedPosition()
                    // Read before the timer is cleared: a timer that called
                    // time at the end of the book also stops "Up next".
                    _playbackState.value.libraryItemId?.let { itemId ->
                        bookEndedEvents.tryEmit(
                            BookEnded(itemId, suppressed = UpNextPolicy.suppressedBySleepTimer(_playbackState.value)),
                        )
                    }
                    if (_playbackState.value.sleepTimerIsEndOfChapter) clearSleepTimer()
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

            override fun onPlayerError(error: PlaybackException) {
                handleStreamPlaybackError(error)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initLoudnessEnhancer()
            }

            // Parts of a multi-file book share the session, so the effect stays;
            // re-applying is cheap and covers devices that reset effects per track.
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                applyLoudnessGain()
                applyEqualizer()
            }
        })
        applyPlaybackSpeed(playbackSpeed)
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
        partDurationsMs: List<Long> = emptyList(),
        playWhenReady: Boolean = true,
    ) = loadAndPlay(
        urls = listOf(url),
        title = title,
        author = author,
        chapter = chapter,
        coverUrl = coverUrl,
        seekToMs = seekToMs,
        libraryItemId = libraryItemId,
        chapterTitles = chapterTitles,
        partDurationsMs = partDurationsMs,
        playWhenReady = playWhenReady,
    )

    /**
     * Load and start playing a remote or local audio playlist as one logical audiobook.
     *
     * [partDurationsMs] is the per-part duration list (parallel to [urls]); it
     * lets us translate a book-wide [seekToMs] and chapter list into the
     * (mediaItemIndex, positionInItem) pair ExoPlayer needs. Pass an empty list
     * for single-file playback.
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
        partDurationsMs: List<Long> = emptyList(),
        playWhenReady: Boolean = true,
        refreshDescriptor: StreamRefreshDescriptor? = null,
    ) {
        val generation = withContext(Dispatchers.Main.immediate) {
            streamRefreshJobs.cancelForExplicitLoad()
            _playbackState.value = _playbackState.value.copy(phase = PlaybackPhase.BUFFERING, playbackError = null)
            streamRefreshSession.beginExplicitLoad(refreshDescriptor)
        }
        loadAndPlayResolved(
            urls, title, author, chapter, coverUrl, seekToMs, libraryItemId,
            chapterTitles, partDurationsMs, playWhenReady, refreshDescriptor, generation,
        )
    }

    private suspend fun loadAndPlayResolved(
        urls: List<String>,
        title: String = "",
        author: String = "",
        chapter: String = "",
        coverUrl: String? = null,
        seekToMs: Long = 0L,
        libraryItemId: Long? = null,
        chapterTitles: List<PlayerChapter> = emptyList(),
        partDurationsMs: List<Long> = emptyList(),
        playWhenReady: Boolean = true,
        refreshDescriptor: StreamRefreshDescriptor? = null,
        expectedGeneration: Long,
        isRecoveryReload: Boolean = false,
    ) {
        currentCoroutineContext().ensureActive()
        if (!streamRefreshSession.ownsGeneration(expectedGeneration)) return
        val playableUrls = urls.filter { it.isNotBlank() }
        if (playableUrls.isEmpty()) return
        val resolvedSpeed = resolvePlaybackSpeed(libraryItemId)
        currentCoroutineContext().ensureActive()
        val pending = PendingPlaybackLoad(
            urls = playableUrls,
            title = title,
            author = author,
            chapter = chapter,
            coverUrl = coverUrl,
            seekToMs = seekToMs,
            libraryItemId = libraryItemId,
            chapterTitles = chapterTitles.toList(),
            partDurationsMs = partDurationsMs.toList(),
            playWhenReady = playWhenReady,
            refreshDescriptor = refreshDescriptor,
            generation = expectedGeneration,
            resolvedSpeed = resolvedSpeed,
        )

        withContext(Dispatchers.Main.immediate) {
            currentCoroutineContext().ensureActive()
            if (!streamRefreshSession.ownsGeneration(pending.generation)) return@withContext
            // All manager shared playback fields are published only after ownership is validated.
            flushListeningSession()
            currentMediaUrl = pending.urls.first()
            currentMediaUrls = pending.urls
            currentMediaTitle = pending.title
            currentMediaAuthor = pending.author
            currentArtworkUri = pending.coverUrl?.toUri()
            streamRefreshSession.attachDescriptor(pending.generation, pending.refreshDescriptor)
            lastPublishedChapterIndex = -1
            shouldApplyResumeRewind = false
            this@ForgePlayerManager.partDurationsMs =
                if (pending.urls.size == 1) emptyList() else pending.partDurationsMs
            bookWideTimelineKnown = pending.urls.size == 1 ||
                this@ForgePlayerManager.partDurationsMs.let {
                    it.size == pending.urls.size && it.all { duration -> duration > 0L }
                }
            exoPlayer.apply {
                chapters.clear()
                remoteStreamLoad = pending.urls.none { it.startsWith("/") }
                wholeBookChapterApplied = false
                if (pending.libraryItemId != null) {
                    val persisted = chapterRepository.playerChapters(pending.libraryItemId)
                    if (persisted.isNotEmpty()) {
                        chapters.addAll(persisted)
                    } else if (pending.urls.any { it.startsWith("/") }) {
                        backfillChapters(pending.libraryItemId, pending.urls)
                    } else {
                        seedStreamedChapters(pending.libraryItemId, pending.chapterTitles)
                    }
                }
                applyChapterTitles(pending.chapterTitles)
                val initialChapterLabel = PlaybackUx.displayCurrentChapterLabel(
                    currentChapter = chapters.sortedBy { it.startMs }.firstOrNull()?.title ?: pending.chapter,
                    chapters = chapters,
                    currentChapterIndex = chapters.indexOfFirst { it.startMs == chapters.minOfOrNull(PlayerChapter::startMs) },
                )
                val mediaItems = pending.urls.mapIndexed { index, playableUrl ->
                    val mediaUri = if (playableUrl.startsWith("/")) Uri.fromFile(File(playableUrl)) else playableUrl.toUri()
                    MediaItem.Builder().setUri(mediaUri).setMediaId(playableUrl).setMediaMetadata(
                        buildMediaMetadata(pending.title, pending.author,
                            if (pending.urls.size > 1) "Part ${index + 1}" else initialChapterLabel,
                            currentArtworkUri),
                    ).build()
                }
                setMediaItems(mediaItems)
                applyPlaybackSpeed(pending.resolvedSpeed)
                prepare()
                this.playWhenReady = if (isRecoveryReload) recoveryPlayWhenReady else pending.playWhenReady
                if (this.playWhenReady) play()
                if (pending.seekToMs > 0L) seekToBookPosition(pending.seekToMs)
            }
            currentCoroutineContext().ensureActive()
            if (!streamRefreshSession.ownsGeneration(pending.generation)) return@withContext
            // Published before the service start below: the book on the player
            // is this one now, whatever the service does.
            _playbackState.value = preferredBlankState().copy(
                isPlaying = exoPlayer.isPlaying,
                playWhenReady = exoPlayer.playWhenReady,
                phase = PlaybackPhase.fromPlayer(exoPlayer.playbackState, exoPlayer.isPlaying, exoPlayer.playWhenReady, exoPlayer.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE),
                currentTitle = pending.title,
                currentAuthor = pending.author,
                currentChapter = chapters.firstOrNull()?.title ?: pending.chapter,
                coverUrl = pending.coverUrl,
                libraryItemId = pending.libraryItemId,
                chapters = chapters.sortedBy { it.startMs },
                currentChapterIndex = chapters.indexOfFirst { it.startMs == chapters.minOfOrNull(PlayerChapter::startMs) },
                hasChapters = chapters.isNotEmpty(),
                playbackSpeed = playbackSpeed,
                sleepTimerEndsAtMs = _playbackState.value.sleepTimerEndsAtMs,
                sleepTimerRemainingMs = _playbackState.value.sleepTimerRemainingMs,
                sleepTimerDurationMinutes = _playbackState.value.sleepTimerDurationMinutes,
                sleepTimerIsEndOfChapter = _playbackState.value.sleepTimerIsEndOfChapter,
                sleepTimerChapterTargetIndex = _playbackState.value.sleepTimerChapterTargetIndex,
                // Read here, not only on book change: reloading the same book
                // (stream to local copy) rebuilds this state from scratch.
                volumeBoost = volumeBoostPreferences.boostFor(pending.libraryItemId),
                equalizer = equalizerPreferences.settingFor(pending.libraryItemId),
            )
            pending.libraryItemId?.let { itemId ->
                playbackDescriptorStore.write(
                    PlaybackDescriptor(
                        libraryItemId = itemId,
                        urls = pending.urls.takeIf { values -> values.all { !it.startsWith("http://", ignoreCase = true) && !it.startsWith("https://", ignoreCase = true) } }.orEmpty(),
                        partDurationsMs = pending.partDurationsMs,
                        title = pending.title,
                        author = pending.author,
                        coverUrl = pending.coverUrl?.takeUnless { '?' in it || '#' in it },
                        positionMs = pending.seekToMs.coerceAtLeast(0L),
                        updatedAt = System.currentTimeMillis(),
                        refreshIdentity = pending.refreshDescriptor?.let(PlaybackRefreshIdentity::from),
                    ),
                )
            }
            mirroredPositionCheckPending = true
            adoptMirroredPositionIfPending()
            startProgressTicker()
            // Only when playback is actually starting. startForegroundService
            // obliges the service to call startForeground within seconds, and
            // MediaLibraryService only posts its notification once the player
            // is playing — so starting it for a restored-but-paused session
            // (see restorePersistedPlayback) had the system kill the process
            // with ForegroundServiceDidNotStartInTimeException about ten
            // seconds after every cold start. play() starts the service when
            // the user actually presses play.
            if (exoPlayer.playWhenReady) ensurePlaybackService()
        }
    }

    /**
     * Picks up a position that a linked edition wrote while this book sat
     * loaded in the player.
     *
     * The player keeps its own position in memory, so reading ahead in the
     * linked ebook and then pressing play would resume the audio from the old
     * spot — and the next progress save would mirror that old spot back over
     * what was just read. A row still marked as mirrored means the newest
     * position for this book came from the other edition, so move there first.
     *
     * Waits for READY because only then is the real duration known, and for
     * playback to be wanted so that a paused restore on cold start does not
     * count as opening the book.
     */
    private fun adoptMirroredPositionIfPending() {
        if (!mirroredPositionCheckPending) return
        if (exoPlayer.playbackState != Player.STATE_READY || !exoPlayer.playWhenReady) return
        val itemId = _playbackState.value.libraryItemId ?: return
        mirroredPositionCheckPending = false
        mirroredPositionJob?.cancel()
        mirroredPositionJob = scope.launch { adoptMirroredPosition(itemId) }
    }

    /**
     * Moves the loaded book to the position a linked edition mirrored onto it,
     * if there is one and the player is not already there. Returns true when
     * it sought.
     *
     * Only ever called at the moment playback starts or resumes. It must not
     * run during playback: someone reading along in the linked ebook would
     * have the audio dragged to the text position on every save.
     */
    private suspend fun adoptMirroredPosition(itemId: Long): Boolean {
        val progress = withContext(Dispatchers.IO) {
            runCatching { libraryRepository.getProgress(itemId) }.getOrNull()
        } ?: return false
        if (progress.mirroredFromItemId == null) return false
        return withContext(Dispatchers.Main.immediate) {
            if (_playbackState.value.libraryItemId != itemId) return@withContext false
            val totalMs = totalBookDurationMs()
            if (totalMs <= 0L) return@withContext false
            val targetMs = (progress.progress.coerceIn(0.0, 1.0) * totalMs).toLong().coerceIn(0L, totalMs)
            if (kotlin.math.abs(targetMs - currentBookPositionMs()) <= MIRRORED_POSITION_TOLERANCE_MS) {
                return@withContext false
            }
            seekTo(targetMs)
            true
        }
    }

    fun restorePersistedPlayback() {
        scope.launch(Dispatchers.IO) {
            val descriptor = playbackDescriptorStore.read() ?: return@launch
            val item = libraryRepository.getById(descriptor.libraryItemId)
            if (item == null || item.mediaType != com.forgeandfable.domain.model.MediaType.AUDIOBOOK) {
                playbackDescriptorStore.clear()
                return@launch
            }
            val progress = libraryRepository.getProgress(descriptor.libraryItemId)
            // Restored at its end, a finished book restarts from 0:00 on the next
            // system Play; leave it unloaded so playback resumption decides instead.
            // Accepted: an in-app replay killed before its first progress save (~10 s)
            // still reads as finished, so it is dropped (before, it came back at its end).
            if (progress?.isCompleted == true) {
                playbackDescriptorStore.clear()
                return@launch
            }
            val storedIdentity = descriptor.refreshIdentity
            val identity = storedIdentity?.toDescriptor()
            if (storedIdentity != null && identity == null) {
                playbackDescriptorStore.clear()
                pendingRemoteRestore = false
                return@launch
            }
            if (identity != null && streamRefreshHandler == null) {
                pendingRemoteRestore = true
                return@launch
            }
            pendingRemoteRestore = false
            val generation = withContext(Dispatchers.Main.immediate) {
                streamRefreshJobs.cancelForExplicitLoad()
                streamRefreshSession.beginExplicitLoad(identity)
            }
            val restored = identity?.let { durableIdentity ->
                streamRefreshHandler?.let { handler ->
                    RemotePlaybackRestoreResolver.resolve(durableIdentity, handler)
                }
            }
            currentCoroutineContext().ensureActive()
            if (!streamRefreshSession.ownsGeneration(generation)) return@launch
            if (identity != null && restored == null) {
                playbackDescriptorStore.clear()
                return@launch
            }
            val urls = restored?.urls ?: PlaybackDescriptorRestorePolicy.durableLocalUrls(descriptor.urls)
            if (urls == null) {
                playbackDescriptorStore.clear()
                return@launch
            }
            val recoveryPosition = libraryRepository.getListeningPositionHistory(descriptor.libraryItemId, 1)
                .firstOrNull()
                ?.positionMs
                ?.takeIf { it >= 0L }
            val currentProgress = progress?.positionMs
            val restorePosition = listOfNotNull(
                descriptor.positionMs,
                currentProgress,
                recoveryPosition,
            ).maxOrNull()?.coerceAtLeast(0L) ?: 0L
            loadAndPlayResolved(
                urls = urls,
                title = descriptor.title,
                author = descriptor.author,
                coverUrl = descriptor.coverUrl,
                seekToMs = restorePosition,
                libraryItemId = descriptor.libraryItemId,
                partDurationsMs = restored?.partDurationsMs ?: descriptor.partDurationsMs,
                playWhenReady = false,
                refreshDescriptor = restored?.refreshDescriptor ?: identity,
                expectedGeneration = generation,
            )
        }
    }

    fun setStreamRefreshHandler(handler: suspend (StreamRefreshDescriptor) -> AudiobookStreamResult) {
        streamRefreshHandler = handler
        if (pendingRemoteRestore) restorePersistedPlayback()
    }

    private fun publishPlaybackPhase() {
        val state = _playbackState.value
        if (state.phase == PlaybackPhase.RECONNECTING || state.phase == PlaybackPhase.FAILED) return
        _playbackState.value = state.copy(
            isPlaying = exoPlayer.isPlaying,
            playWhenReady = exoPlayer.playWhenReady,
            phase = PlaybackPhase.fromPlayer(exoPlayer.playbackState, exoPlayer.isPlaying, exoPlayer.playWhenReady, exoPlayer.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE),
        )
    }

    private fun handleStreamPlaybackError(error: PlaybackException) {
        val generation = streamRefreshSession.currentGeneration()
        recoveryPlayWhenReady = exoPlayer.playWhenReady
        _playbackState.value = _playbackState.value.copy(
            phase = PlaybackPhase.RECONNECTING, isPlaying = false,
            playWhenReady = recoveryPlayWhenReady, playbackError = null,
        )
        streamRefreshJobs.beginRefreshRegistration()
        val refreshJob = scope.launch {
            val outcome = try {
                playerErrorRecoveryController.recover(error, recoveryPlayWhenReady)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                PlaybackRecoveryOutcome.FAILED
            }
            if (streamRefreshSession.ownsGeneration(generation) &&
                outcome in setOf(PlaybackRecoveryOutcome.FAILED, PlaybackRecoveryOutcome.NOT_ELIGIBLE)) {
                _playbackState.value = _playbackState.value.copy(
                    phase = PlaybackPhase.FAILED, isPlaying = false, playWhenReady = false,
                    playbackError = PlaybackFailureMessages.message(error),
                )
            }
        }
        streamRefreshJobs.replace(refreshJob)
    }

    fun retryPlayback() {
        if (currentMediaUrls.isEmpty() || resumeJob?.isActive == true) return
        val state = _playbackState.value
        val descriptor = streamRefreshSession.currentDescriptor()
        resumeJob = scope.launch {
            loadAndPlay(
                urls = currentMediaUrls, title = state.currentTitle, author = state.currentAuthor,
                coverUrl = state.coverUrl, seekToMs = state.positionMs,
                libraryItemId = state.libraryItemId, chapterTitles = state.chapters,
                partDurationsMs = partDurationsMs, refreshDescriptor = descriptor,
            )
        }
    }

    fun updatePersistedPosition(itemId: Long, positionMs: Long, updatedAt: Long) {
        playbackDescriptorStore.updatePosition(itemId, positionMs, updatedAt)
    }

    fun play() {
        if (_playbackState.value.phase == PlaybackPhase.FAILED) {
            retryPlayback()
            return
        }
        if (_playbackState.value.phase == PlaybackPhase.RECONNECTING) {
            recoveryPlayWhenReady = true
            _playbackState.value = _playbackState.value.copy(playWhenReady = true)
            return
        }
        if (exoPlayer.playbackState == Player.STATE_BUFFERING) {
            exoPlayer.play()
            return
        }
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_ENDED
        ) {
            if (exoPlayer.isPlaying) return
            if (resumeJob?.isActive == true) return
            val applyResumeRewind = shouldApplyResumeRewind
            shouldApplyResumeRewind = false
            val restartFromStart = FinishedPlaybackRestartPolicy
                .shouldRestartFromStart(exoPlayer.playbackState)
            val loadedItemId = _playbackState.value.libraryItemId
            resumeJob = scope.launch {
                // Before the resume rewind: that seek publishes a position, and
                // a stale one must not be saved over a newer mirrored one.
                val adopted = !restartFromStart && loadedItemId != null && adoptMirroredPosition(loadedItemId)
                val rewindMs = if (applyResumeRewind && !adopted) resolveResumeRewindMs() else 0L
                withContext(Dispatchers.Main.immediate) {
                    // A player parked at the end ignores play() and stays
                    // ENDED, so it never becomes playing, the notification is
                    // never posted, and the foreground service started below
                    // takes the process down with it. Seeking back to the start
                    // is both the fix and what pressing play on a finished book
                    // should do.
                    if (restartFromStart) {
                        seekToBookPosition(0L)
                    } else if (!exoPlayer.isPlaying && rewindMs > 0L) {
                        val target = (currentBookPositionMs() - rewindMs).coerceAtLeast(0L)
                        seekToBookPosition(target)
                    }
                    if (!exoPlayer.isPlaying) {
                        exoPlayer.play()
                        ensurePlaybackService()
                    }
                }
            }
        }
    }

    fun pause() {
        recoveryPlayWhenReady = false
        if (_playbackState.value.phase == PlaybackPhase.RECONNECTING) {
            _playbackState.value = _playbackState.value.copy(playWhenReady = false)
        }
        resumeJob?.cancel()
        if (_playbackState.value.sleepTimerIsFading) {
            // Pausing by hand during the sleep fade ends that timer; otherwise
            // it would stay stuck showing a fade that is no longer running.
            clearSleepTimer()
        } else {
            cancelFade()
        }
        if (exoPlayer.isPlaying) {
            shouldApplyResumeRewind = true
            val initialVolume = beginFade()
            fadeJob = scope.launch {
                val steps = 5
                val interval = 10L
                for (i in 1..steps) {
                    delay(interval)
                    exoPlayer.volume = initialVolume * (1f - (i.toFloat() / steps))
                }
                exoPlayer.pause()
                restoreVolume()
            }
        } else {
            exoPlayer.pause()
        }
    }

    override fun stop() {
        flushListeningSession()
        streamRefreshJobs.cancelForExplicitLoad()
        streamRefreshSession.beginExplicitLoad(null)
        currentMediaUrls = emptyList()
        resumeJob?.cancel()
        mirroredPositionJob?.cancel()
        mirroredPositionCheckPending = false
        cancelFade()
        shouldApplyResumeRewind = false
        // Media3's stop() keeps playWhenReady true, and the next onEvents
        // copied it back over the reset state below: the closed player came
        // back as "Nothing playing" with Pause (WAR-54).
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        stopProgressTicker()
        clearSleepTimer()
        _playbackState.value = preferredBlankState().copy(playbackSpeed = playbackSpeed)
    }

    override fun togglePlayPause() {
        // Matches the icon: an ended book shows Play, and play() restarts it.
        if (_playbackState.value.showsPauseButton) pause() else play()
    }

    /**
     * Seek to a book-wide [positionMs]. For single-file playback this is an
     * identity seek within the one media item. For multi-file books it resolves
     * the (partIndex, offsetInPart) via the per-part duration list.
     */
    fun seekTo(positionMs: Long) {
        seekToBookPosition(positionMs)
        updateProgressIfReady()
    }

    override fun seekBy(offsetMs: Long) {
        val current = currentBookPositionMs()
        val total = totalBookDurationMs()
        val requested = current + offsetMs
        val newPos = if (total > 0L) {
            requested.coerceIn(0L, total)
        } else {
            requested.coerceAtLeast(0L)
        }
        seekTo(newPos)
    }

    fun rewindSeconds(): Int = playbackControlPreferences.rewindSeconds()

    fun forwardSeconds(): Int = playbackControlPreferences.forwardSeconds()

    fun setRewindSeconds(seconds: Int) {
        playbackControlPreferences.setRewindSeconds(seconds)
        _playbackState.value = _playbackState.value.copy(rewindSeconds = playbackControlPreferences.rewindSeconds())
    }

    fun setForwardSeconds(seconds: Int) {
        playbackControlPreferences.setForwardSeconds(seconds)
        _playbackState.value = _playbackState.value.copy(forwardSeconds = playbackControlPreferences.forwardSeconds())
    }

    /** Extends only an active fixed-duration timer; chapter and expired timers are unchanged. */
    fun extendSleepTimer(extensionMinutes: Int): Boolean {
        val state = _playbackState.value
        val extensionMs = extensionMinutes * 60_000L
        val newEnd = SleepTimerPolicy.extendedEndAt(state.sleepTimerEndsAtMs, System.currentTimeMillis(), extensionMs)
            ?: return false
        setSleepTimerUntil(newEnd, (state.sleepTimerDurationMinutes ?: 0) + extensionMinutes)
        return true
    }

    private fun setSleepTimerUntil(endsAtMs: Long, durationMinutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        cancelFade()
        _playbackState.value = _playbackState.value.copy(
            sleepTimerEndsAtMs = endsAtMs,
            sleepTimerRemainingMs = (endsAtMs - System.currentTimeMillis()).coerceAtLeast(0L),
            sleepTimerDurationMinutes = durationMinutes,
            sleepTimerIsEndOfChapter = false,
            sleepTimerChapterTargetIndex = -1,
            sleepTimerIsFading = false,
        )
        sleepTimerJob = scope.launch {
            var lastReportedRemainingMs = -1L
            while (true) {
                val remainingMs = PlaybackUx.remainingTimerMs(endsAtMs, System.currentTimeMillis()) ?: 0L
                if (remainingMs != lastReportedRemainingMs) {
                    lastReportedRemainingMs = remainingMs
                    _playbackState.value = _playbackState.value.copy(sleepTimerRemainingMs = remainingMs)
                }
                if (remainingMs <= 0L) { startVolumeFade(); break }
                delay(1_000L)
            }
        }
    }

    fun seekToPreviousChapter() {
        val state = _playbackState.value
        if (!state.hasChapters) return
        ChapterNavigation.previousStartMs(state.chapters, currentBookPositionMs())?.let { seekTo(it) }
    }

    fun seekToPreviousChapterStart() {
        val state = _playbackState.value
        if (!state.hasChapters) return
        ChapterNavigation.previousChapterStartMs(state.chapters, currentBookPositionMs())?.let { seekTo(it) }
    }

    fun seekToNextChapter() {
        val state = _playbackState.value
        // A book with one whole-book chapter has nowhere to go: staying put beats
        // restarting the chapter the listener is already in.
        if (state.chapters.size <= 1) return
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
                playbackSpeed = resolvedSpeed,
            )
        }
    }

    /**
     * The user picked a sleep timer. Turning off an automatic one keeps it off
     * for the rest of tonight's window; any timer picked by hand replaces it.
     */
    fun setSleepTimer(preset: SleepTimerPreset) {
        if (preset == SleepTimerPreset.Off && _playbackState.value.sleepTimerIsAutomatic) {
            bedtimeSleepTimer.turnOffForThisWindow()
        }
        startSleepTimer(preset, automatic = false)
    }

    /**
     * Playback just started or resumed: inside the bedtime window, with no
     * timer running and not turned off tonight, the automatic timer starts.
     * Nothing else changes, so there is no seek or rewind.
     */
    private fun startBedtimeTimerIfDue() {
        val state = _playbackState.value
        val running = state.sleepTimerRemainingMs != null || state.sleepTimerIsEndOfChapter || state.sleepTimerIsFading
        val preset = bedtimeSleepTimer.presetToStart(timerRunning = running) ?: return
        // A book without chapters has no chapter end to stop at.
        val usable = if (preset == SleepTimerPreset.EndOfChapter && (!state.hasChapters || state.currentChapterIndex < 0)) {
            SleepTimerPreset.FixedDuration(BEDTIME_FALLBACK_MINUTES)
        } else {
            preset
        }
        startSleepTimer(usable, automatic = true)
    }

    private fun startSleepTimer(preset: SleepTimerPreset, automatic: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        cancelFade()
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
                    sleepTimerIsFading = false,
                    sleepTimerIsAutomatic = automatic,
                )
                if (state.isPlaying) registerShakeListener()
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
                setSleepTimerUntil(endsAtMs, minutes)
                _playbackState.value = _playbackState.value.copy(sleepTimerIsAutomatic = automatic)
                if (_playbackState.value.isPlaying) registerShakeListener()
            }
        }
    }

    private fun startVolumeFade() {
        cancelFade()
        val initialVolume = beginFade()
        // Runs on the manager's main-thread scope: the player may only be
        // touched there, and whoever interrupts the fade restores the volume
        // through cancelFade(). A `finally` cannot do it, because a cancelled
        // coroutine is not allowed to switch context to reach the player.
        fadeJob = scope.launch {
            _playbackState.value = _playbackState.value.copy(sleepTimerIsFading = true)
            val steps = 30
            val interval = 1_000L
            for (i in 1..steps) {
                delay(interval)
                exoPlayer.volume = initialVolume * (1f - (i.toFloat() / steps))
            }
            exoPlayer.pause()
            restoreVolume()
            clearSleepTimer()
        }
    }

    /** Marks a fade as started and returns the volume it should fade from. */
    private fun beginFade(): Float =
        preFadeVolume ?: exoPlayer.volume.also { preFadeVolume = it }

    private fun restoreVolume() {
        preFadeVolume?.let { exoPlayer.volume = it }
        preFadeVolume = null
    }

    /** Stops any running fade and puts the volume back where it started. */
    private fun cancelFade() {
        fadeJob?.cancel()
        fadeJob = null
        restoreVolume()
    }

    fun release() {
        val pendingSession = sessionTracker.flush()
        resumeJob?.cancel()
        cancelFade()
        stopProgressTicker()
        sleepTimerJob?.cancel()
        unregisterShakeListener()
        loudnessEnhancer?.release()
        loudnessEnhancer = null
        equalizer?.release()
        equalizer = null
        scope.cancel()
        exoPlayer.release()
        if (pendingSession != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                insertListeningSession(pendingSession)
            }
        }
    }

    fun updateChapterTitles(chapterTitles: List<PlayerChapter>) {
        if (chapterTitles.isEmpty()) return
        applyChapterTitles(chapterTitles)
        lastPublishedChapterIndex = -1
        updateProgressIfReady()
    }

    // \u2500\u2500 Private \u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501

    private fun flushListeningSession() {
        persistSession(sessionTracker.flush())
    }

    private fun persistSession(session: ListeningSessionEntity?) {
        if (session == null) return
        scope.launch {
            withContext(Dispatchers.IO) {
                insertListeningSession(session)
            }
        }
    }

    private suspend fun insertListeningSession(session: ListeningSessionEntity) {
        // The book may have been removed while it was playing; the
        // session row would then fail its foreign key.
        runCatching {
            listeningSessionDao.insert(session)
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            android.util.Log.w(
                "ForgePlayerManager",
                "Skipped listening session for item ${session.libraryItemId}: ${SensitiveDataRedactor.describeError(error)}",
            )
        }
    }

    private fun updateProgressIfReady() {
        if (exoPlayer.playbackState == Player.STATE_READY) {
            applyWholeBookChapterIfEmpty()
        }
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_BUFFERING
        ) {
            val currentBookMs = currentBookPositionMs()
            val totalMs = totalBookDurationMs()
            val snapshot = chapters.sortedBy { it.startMs }
            val currentChapterIndex = snapshot.indexOfLast { it.startMs <= currentBookMs }
                .takeIf { it >= 0 }
                ?: snapshot.indices.firstOrNull()
                ?: -1
            val currentChapter = snapshot.getOrNull(currentChapterIndex)
            updateMediaMetadataForChapter(currentChapterIndex, currentChapter)
            _playbackState.value = _playbackState.value.copy(
                positionMs = currentBookMs,
                durationMs = totalMs,
                progressFraction = if (totalMs > 0L) currentBookMs.toFloat() / totalMs else 0f,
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
                clearSleepTimer()
                if (fadeOutAtChapterEnd) {
                    startVolumeFade()
                } else {
                    pause()
                }
            }
        }
    }

    /**
     * The progress ticker only runs while the player is READY or BUFFERING, so
     * the last position it publishes is up to a second short of the end.
     * Publish the true end once playback has finished; that is what lets the
     * saved progress reach 1.0 and the book be marked finished.
     */
    private fun publishFinishedPosition() {
        val state = _playbackState.value
        if (state.libraryItemId == null || exoPlayer.mediaItemCount == 0) return
        val totalMs = totalBookDurationMs()
        if (totalMs <= 0L) return
        _playbackState.value = state.copy(
            positionMs = totalMs,
            durationMs = totalMs,
            progressFraction = 1f,
        )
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
        exoPlayer.setPlaybackParameters(PlaybackParameters(playbackSpeed, 1.0f))
        _playbackState.value = _playbackState.value.copy(playbackSpeed = playbackSpeed)
    }

    /**
     * The effect belongs to an audio session, so it is rebuilt whenever ExoPlayer
     * gets a new one; the current normalization and boost are applied again then.
     */
    private fun initLoudnessEnhancer() {
        loudnessEnhancer?.release()
        loudnessEnhancer = try {
            LoudnessEnhancer(exoPlayer.audioSessionId)
        } catch (e: Exception) {
            // Audit fix B24: was silently swallowed with no log. LoudnessEnhancer
            // construction can fail on devices without an audio effect engine.
            android.util.Log.w("ForgePlayerManager", "LoudnessEnhancer unavailable: ${SensitiveDataRedactor.describeError(e)}")
            null
        }
        applyLoudnessGain()
        initEqualizer()
    }

    /** The equalizer belongs to the same audio session and is rebuilt with it. */
    private fun initEqualizer() {
        equalizer?.release()
        equalizer = try {
            android.media.audiofx.Equalizer(0, exoPlayer.audioSessionId)
        } catch (e: Exception) {
            // Not every device has the effect; the player says so instead of failing.
            android.util.Log.w("ForgePlayerManager", "Equalizer unavailable: ${SensitiveDataRedactor.describeError(e)}")
            null
        }
        _playbackState.value = _playbackState.value.copy(equalizerAvailable = equalizer != null)
        applyEqualizer()
    }

    /** Off disables the effect outright; any other preset sets every band and enables it. */
    private fun applyEqualizer() {
        val eq = equalizer ?: return
        val setting = _playbackState.value.equalizer
        runCatching {
            if (setting.preset == EqualizerPreset.OFF) {
                eq.enabled = false
                android.util.Log.i("ForgePlayerManager", "Equalizer off, session=${exoPlayer.audioSessionId}")
                return@runCatching
            }
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange.let { it[0].toInt()..it[1].toInt() }
            val centers = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1_000 }
            val levels = EqualizerCurves.bandLevelsMb(setting, centers, range)
            levels.forEachIndexed { band, level -> eq.setBandLevel(band.toShort(), level.toShort()) }
            eq.enabled = true
            android.util.Log.i("ForgePlayerManager", "Equalizer ${setting.preset.id}: $centers Hz -> $levels mB, session=${exoPlayer.audioSessionId}")
        }.onFailure { android.util.Log.w("ForgePlayerManager", "Could not apply equalizer: ${SensitiveDataRedactor.describeError(it)}") }
    }

    /** Sets the equalizer for every book, or for the loaded book only, and applies it at once. */
    fun setEqualizer(setting: EqualizerSetting) {
        val itemId = _playbackState.value.libraryItemId
        equalizerPreferences.save(itemId, setting)
        _playbackState.value = _playbackState.value.copy(equalizer = equalizerPreferences.settingFor(itemId))
        applyEqualizer()
    }

    /** One effect, one gain: normalization's lift plus the book's boost, capped. */
    private fun applyLoudnessGain() {
        val enhancer = loudnessEnhancer ?: return
        val gainMb = LoudnessGainPolicy.targetGainMb(loudnessNormalizationEnabled, _playbackState.value.volumeBoost)
        runCatching {
            enhancer.setTargetGain(gainMb)
            enhancer.enabled = LoudnessGainPolicy.enabled(gainMb)
        }.onFailure { android.util.Log.w("ForgePlayerManager", "Could not apply loudness gain: ${SensitiveDataRedactor.describeError(it)}") }
        android.util.Log.i(
            "ForgePlayerManager",
            "Loudness gain ${enhancer.targetGain.toInt()} mB, enabled=${enhancer.enabled}, session=${exoPlayer.audioSessionId}",
        )
    }

    fun setLoudnessNormalizationEnabled(enabled: Boolean) {
        loudnessNormalizationEnabled = enabled
        applyLoudnessGain()
    }

    /**
     * Skips silence in the audio (ExoPlayer's silence skipping). Positions stay
     * in media time, so chapters, the sleep timer and saved progress are
     * unaffected; the book simply takes less time to play.
     */
    fun setSkipSilence(enabled: Boolean) {
        playbackControlPreferences.setSkipSilence(enabled)
        exoPlayer.skipSilenceEnabled = enabled
        _playbackState.value = _playbackState.value.copy(skipSilence = enabled)
    }

    /** Sets the boost for the loaded book (or the default when none is loaded) and applies it at once. */
    fun setVolumeBoost(boost: VolumeBoost) {
        volumeBoostPreferences.setBoost(_playbackState.value.libraryItemId, boost)
        _playbackState.value = _playbackState.value.copy(volumeBoost = boost)
        applyLoudnessGain()
    }

    fun setShakeWindow(start: Int?, end: Int?) {
        shakeWindowStart = start
        shakeWindowEnd = end
    }

    fun setFadeOutAtChapterEnd(enabled: Boolean) {
        fadeOutAtChapterEnd = enabled
    }

    private fun addChapters(metadata: Metadata) {
        repeat(metadata.length()) { index ->
            when (val entry = metadata[index]) {
                is ChapterFrame -> addChapter(entry)
            }
        }
    }

    /**
     * Lazy one-time chapter extraction for items imported before chapter
     * persistence existed. Reads each local file's tags, builds a book-wide
     * chapter list, persists it, and populates the live [chapters] list + the
     * per-part durations needed for book-wide seeking.
     */
    private fun backfillChapters(libraryItemId: Long, urls: List<String>) {
        val localFiles = urls.filter { it.startsWith("/") }.map { File(it) }
        if (localFiles.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val perFile = localFiles.map { file ->
                runCatching {
                    AudioMetadataReader.read(file, formatForExtension(file.extension))
                }.getOrNull() ?: AudioFileMetadata(format = formatForExtension(file.extension))
            }
            val partTitles = localFiles.map { it.nameWithoutExtension }
            val bookChapters = chapterRepository.buildBookChapters(perFile, partTitles)
            if (bookChapters.isNotEmpty()) {
                chapterRepository.save(libraryItemId, bookChapters)
            }
            val durations = perFile.map { it.durationMs.coerceAtLeast(0L) }
            withContext(Dispatchers.Main.immediate) {
                if (partDurationsMs.isEmpty() && urls.size > 1) {
                    partDurationsMs = durations
                }
                if (chapters.isEmpty()) {
                    chapters.addAll(chapterRepository.playerChapters(libraryItemId))
                    updateProgressIfReady()
                }
            }
        }
    }

    /**
     * Chapters for a streamed book, taken from the provider metadata the detail and
     * library screens already fetch. A remote container cannot be read before it plays,
     * so this is the only source available up front.
     *
     * The resolved list is persisted: it survives process death and resuming from the
     * library, and — because a stored list is what [backfillChapters] leaves alone — it
     * keeps the same shape when a finished download takes over playback.
     */
    private fun seedStreamedChapters(libraryItemId: Long, providerChapters: List<PlayerChapter>) {
        val resolved = ChapterResolutionPolicy.resolve(
            persisted = emptyList(),
            provider = providerChapters,
            container = emptyList(),
            bookDurationMs = 0L,
            bookTimelineKnown = bookWideTimelineKnown,
        )
        if (resolved.origin != ChapterOrigin.PROVIDER) return
        chapters.addAll(resolved.chapters)
        persistChapterList(libraryItemId, resolved.chapters)
    }

    private fun persistChapterList(libraryItemId: Long, resolved: List<PlayerChapter>) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                chapterRepository.save(
                    libraryItemId,
                    resolved.map { chapter ->
                        ChapterEntity(
                            libraryItemId = libraryItemId,
                            chapterIndex = 0,
                            title = chapter.title,
                            startMs = chapter.startMs,
                            endMs = chapter.endMs,
                        )
                    },
                )
            }
        }
    }

    /**
     * A streamed book whose provider has no chapters and whose container reports none
     * while it plays is shown as one whole-book chapter, so the chapter line, the sleep
     * timer and the skip controls have something real to work from. Needs the duration,
     * which only arrives once the stream is ready.
     */
    private fun applyWholeBookChapterIfEmpty() {
        if (!remoteStreamLoad || !bookWideTimelineKnown || wholeBookChapterApplied || chapters.isNotEmpty()) return
        val totalMs = totalBookDurationMs()
        if (totalMs <= 0L) return
        val resolved = ChapterResolutionPolicy.resolve(
            persisted = emptyList(),
            provider = emptyList(),
            container = emptyList(),
            bookDurationMs = totalMs,
            bookTimelineKnown = bookWideTimelineKnown,
        )
        if (resolved.chapters.isEmpty()) return
        wholeBookChapterApplied = true
        chapters.addAll(resolved.chapters)
    }

    private fun formatForExtension(ext: String): com.forgeandfable.domain.model.MediaFormat =
        when (ext.lowercase()) {
            "mp3" -> com.forgeandfable.domain.model.MediaFormat.MP3
            "m4b" -> com.forgeandfable.domain.model.MediaFormat.M4B
            "m4a" -> com.forgeandfable.domain.model.MediaFormat.M4A
            "mp4" -> com.forgeandfable.domain.model.MediaFormat.M4A
            "aac" -> com.forgeandfable.domain.model.MediaFormat.AAC
            "ogg" -> com.forgeandfable.domain.model.MediaFormat.OGG
            "flac" -> com.forgeandfable.domain.model.MediaFormat.FLAC
            else -> com.forgeandfable.domain.model.MediaFormat.UNKNOWN
        }

    /**
     * Current position expressed as a book-wide ms. For single-file playback this
     * is just the in-file position; for multi-file it adds the cumulative offset
     * of all parts before the current media item.
     */
    private fun currentBookPositionMs(): Long {
        val windowIndex = exoPlayer.currentMediaItemIndex
        val positionInWindow = exoPlayer.currentPosition.coerceAtLeast(0L)
        return RefreshPlaybackTimeline.captureBookPosition(windowIndex, positionInWindow, partDurationsMs)
    }

    /**
     * Total book duration. Prefers the sum of per-part durations (known up
     * front); falls back to the current ExoPlayer duration (single-file or
     * legacy single-URL playback where partDurationsMs is empty).
     */
    private fun totalBookDurationMs(): Long {
        val summed = BookTimeline.totalDurationMs(partDurationsMs)
        if (summed > 0L) return summed
        return exoPlayer.duration.coerceAtLeast(0L)
    }

    /**
     * Seek to a book-wide [bookMs]. Resolves the (partIndex, offsetInPart) and
     * asks ExoPlayer to seek there. Identity for single-file playback.
     */
    private fun seekToBookPosition(bookMs: Long) {
        if (partDurationsMs.isEmpty()) {
            val duration = exoPlayer.duration
            val target = if (duration > 0L) bookMs.coerceIn(0L, duration) else bookMs.coerceAtLeast(0L)
            exoPlayer.seekTo(target)
            return
        }
        val total = BookTimeline.totalDurationMs(partDurationsMs)
        val clamped = if (total > 0L) bookMs.coerceIn(0L, total) else bookMs.coerceAtLeast(0L)
        val (partIndex, offsetInPart) = BookTimeline.resolvePosition(clamped, partDurationsMs)
        exoPlayer.seekTo(partIndex, offsetInPart)
    }

    private fun addChapter(frame: ChapterFrame) {
        if (frame.startTimeMs < 0) return
        if (wholeBookChapterApplied) {
            chapters.clear()
            wholeBookChapterApplied = false
        } else if (chapters.isNotEmpty()) {
            // Container frames are the fallback for a book with no chapter list, never an
            // addition to one. A streamed book already playing provider chapters must not
            // have near-duplicate boundary offsets appended to them as it plays.
            return
        }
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

    private val bookEndedEvents = MutableSharedFlow<BookEnded>(extraBufferCapacity = 4)

    /** Emits when a loaded book plays to its end. */
    val bookEnded: SharedFlow<BookEnded> = bookEndedEvents.asSharedFlow()

    /**
     * Shows or clears the "Up next" countdown, in the app and in the media
     * session, so the notification and lock screen show it too.
     */
    fun setUpNext(countdown: UpNextCountdown?) {
        _playbackState.value = _playbackState.value.copy(upNext = countdown, upNextError = null)
        val currentItem = exoPlayer.currentMediaItem ?: return
        val state = _playbackState.value
        val chapterLine = countdown?.let { "Up next: ${it.title} in ${it.secondsLeft}s" }
            ?: state.chapters.getOrNull(state.currentChapterIndex)
                ?.let { PlaybackUx.displayChapterTitle(it, state.currentChapterIndex) }
                .orEmpty()
        exoPlayer.replaceMediaItem(
            exoPlayer.currentMediaItemIndex,
            currentItem.buildUpon()
                .setMediaMetadata(
                    buildMediaMetadata(
                        title = currentMediaTitle,
                        author = currentMediaAuthor,
                        chapter = chapterLine,
                        artworkUri = currentArtworkUri,
                    ),
                )
                .build(),
        )
    }

    fun reportUpNextFailure(message: String) {
        setUpNext(null)
        _playbackState.value = _playbackState.value.copy(upNextError = message)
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
            .joinToString(" \u00b7 ")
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
        cancelFade()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        unregisterShakeListener()
        _playbackState.value = _playbackState.value.copy(
            sleepTimerEndsAtMs = null,
            sleepTimerRemainingMs = null,
            sleepTimerDurationMinutes = null,
            sleepTimerIsEndOfChapter = false,
            sleepTimerChapterTargetIndex = -1,
            sleepTimerIsFading = false,
            sleepTimerIsAutomatic = false,
        )
    }

    /**
     * Whether pressing play should restart the book rather than resume it.
     *
     * Split out from [play] so the end-of-book case is testable without an
     * ExoPlayer: it is the case that crashed the app, and it is easy to
     * reintroduce.
     */
    internal object FinishedPlaybackRestartPolicy {
        fun shouldRestartFromStart(playbackState: Int): Boolean =
            playbackState == Player.STATE_ENDED
    }

    /**
     * Android 12+ refuses to start a foreground service while the app is in
     * the background, as when Up next starts the next book with the screen
     * off. The refusal used to escape from loadAndPlayResolved after the new
     * book was already playing but before the state named it, so the previous
     * book's title stayed up and the new book's position was saved as the old
     * one's progress. Playback carries on regardless.
     */
    private fun ensurePlaybackService() {
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = MediaSessionService.SERVICE_INTERFACE
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (refused: IllegalStateException) {
            android.util.Log.w("ForgePlayerManager", "Playback service start refused in the background: ${SensitiveDataRedactor.describeError(refused)}")
        }
    }

    companion object {
        internal fun createPlayerErrorRecoveryControllerForTest(port: PlayerErrorRecoveryPort): ForgePlayerErrorRecoveryController =
            ForgePlayerErrorRecoveryController(StreamRefreshSessionController(), port)


        /** The automatic timer's length when it is set to end of chapter and the book has none. */
        const val BEDTIME_FALLBACK_MINUTES = 30

        /** Closer than this to the mirrored position is not worth an audible seek. */
        const val MIRRORED_POSITION_TOLERANCE_MS = 2_000L
        const val AUDIBLE_CHAPTER_MATCH_TOLERANCE_MS = 120_000L
        val GENERIC_CHAPTER_REGEX = Regex("""(?i)chapter\s*\d+""")
        val GENERIC_NUMBER_REGEX = Regex("""#?\d+""")
        val GENERIC_PART_REGEX = Regex("""(?i)(part|track)\s*\d+""")
    }
}
