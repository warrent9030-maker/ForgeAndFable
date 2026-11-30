package com.forgeandfable.domain.readaloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaSessionService
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackService
import com.forgeandfable.domain.player.BedtimeSleepTimer
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.domain.reader.BookSearch
import com.forgeandfable.domain.reader.ReaderNavigation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** What read-aloud needs from an open book. Chapter HTML is kept so reading can continue after the reader closes. */
data class ReadAloudBook(
    val itemId: Long,
    val title: String,
    val author: String?,
    val chapterHtml: List<String>,
    val chapterTitles: List<String>,
)

data class ReadAloudState(
    /** The book being read aloud; null when read-aloud is off. */
    val itemId: Long? = null,
    val isPlaying: Boolean = false,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val bookTitle: String = "",
    /** The sentence being spoken: offsets into the chapter text, plus its text. */
    val sentenceStart: Int = -1,
    val sentenceEnd: Int = -1,
    val sentenceText: String = "",
    val speechRate: Float = ReadAloudPreferences.DEFAULT_RATE,
    val sleepTimerEndsAtMs: Long? = null,
    val sleepTimerEndOfChapter: Boolean = false,
    /** The running timer was started by the bedtime window, not by hand. */
    val sleepTimerAutomatic: Boolean = false,
    val error: String? = null,
)

data class ReadAloudVoice(
    val name: String,
    val locale: Locale,
    /** False when the engine says this voice needs a network connection. */
    val offline: Boolean,
)

/**
 * Reads EPUB and MOBI text aloud with the device's TextToSpeech engine and
 * presents it to the system as a media player, so the notification, lock
 * screen, headset buttons and car controls work as they do for audiobooks.
 *
 * While read-aloud is on, [sessionPlayer] holds its player and
 * [PlaybackService] swaps it into the media session in place of the
 * audiobook's ExoPlayer; when it stops the session gets ExoPlayer back.
 * Starting read-aloud pauses an audiobook (its position is kept), and an
 * audiobook starting to play stops read-aloud.
 *
 * Progress is saved as an ebook position (chapter and fraction), never as
 * audiobook milliseconds.
 */
@Singleton
class ReadAloudController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val playerManager: ForgePlayerManager,
    private val preferences: ReadAloudPreferences,
    private val bedtimeSleepTimer: BedtimeSleepTimer,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ReadAloudState(speechRate = preferences.speechRate()))
    val state: StateFlow<ReadAloudState> = _state.asStateFlow()

    private val _sessionPlayer = MutableStateFlow<Player?>(null)
    /** The player the media session should use instead of ExoPlayer, or null for ExoPlayer. */
    val sessionPlayer: StateFlow<Player?> = _sessionPlayer.asStateFlow()

    private val player by lazy { ReadAloudPlayer(context.mainLooper, this) }
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ForgeAndFable:ReadAloud")
        .apply { setReferenceCounted(false) }

    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private var book: ReadAloudBook? = null
    private var chapterText: String = ""
    private var chunks: List<SpeechChunk> = emptyList()
    private val queue = ReadAloudQueue()
    /** Bumped whenever queued speech is abandoned, so late engine callbacks are ignored. */
    private var generation = 0L
    private var sleepTimerJob: Job? = null
    private var lastProgressSaveMs = 0L
    private var resumeOnFocusGain = false
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    init {
        // An audiobook starting to play takes the session back.
        playerManager.exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && _state.value.itemId != null) stop()
            }
        })
    }

    /**
     * Starts reading [book] at [chapterIndex] from the sentence containing
     * [textOffset], an offset into that chapter's text.
     */
    fun start(book: ReadAloudBook, chapterIndex: Int, textOffset: Int) {
        scope.launch {
            if (!ensureEngine()) {
                _state.value = _state.value.copy(
                    error = "Text-to-speech isn't available. Install or enable a speech engine in Android settings.",
                )
                return@launch
            }
            if (playerManager.exoPlayer.isPlaying) playerManager.pause()
            this@ReadAloudController.book = book
            _state.value = ReadAloudState(
                itemId = book.itemId,
                bookTitle = book.title,
                speechRate = preferences.speechRate(),
            )
            if (!loadChapter(chapterIndex, textOffset)) {
                val message = "Read aloud found no text to speak in this book."
                this@ReadAloudController.book = null
                chunks = emptyList()
                _state.value = ReadAloudState(speechRate = preferences.speechRate(), error = message)
                return@launch
            }
            _sessionPlayer.value = player
            ensurePlaybackService()
            resume()
        }
    }

    fun resume() {
        if (_state.value.itemId == null || chunks.isEmpty()) return
        if (!requestFocus()) return
        acquireWakeLock()
        registerNoisyReceiver()
        _state.value = _state.value.copy(isPlaying = true, error = null)
        startBedtimeTimerIfDue()
        player.refresh()
        speakFrom(queue.index)
    }

    /** Reading aloud gets the same automatic bedtime timer as audiobooks. */
    private fun startBedtimeTimerIfDue() {
        val state = _state.value
        val running = state.sleepTimerEndsAtMs != null || state.sleepTimerEndOfChapter
        val preset = bedtimeSleepTimer.presetToStart(timerRunning = running) ?: return
        startSleepTimer(preset, automatic = true)
    }

    fun pause() {
        if (_state.value.itemId == null) return
        resumeOnFocusGain = false
        haltSpeech()
        _state.value = _state.value.copy(isPlaying = false)
        player.refresh()
        saveProgress(force = true)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else resume()
    }

    /** Ends read-aloud, saving the position and handing the media session back to the audiobook player. */
    fun stop() {
        if (_state.value.itemId == null) return
        haltSpeech()
        saveProgress(force = true)
        sleepTimerJob?.cancel()
        book = null
        chunks = emptyList()
        _state.value = ReadAloudState(speechRate = preferences.speechRate())
        _sessionPlayer.value = null
        player.refresh()
    }

    fun nextSentence() = jumpTo(queue.index + 1)

    fun previousSentence() = jumpTo(queue.index - 1)

    fun setSpeechRate(rate: Float) {
        val clamped = ReadAloudPreferences.clampRate(rate)
        preferences.setSpeechRate(clamped)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
        player.refresh()
        // Queued sentences were synthesised at the old rate; restart the current one.
        if (_state.value.isPlaying) speakFrom(queue.index)
    }

    /** Applies a newly picked voice to the next sentence. */
    fun reloadVoice() {
        tts?.let(::applyVoice)
        if (_state.value.isPlaying) speakFrom(queue.index)
    }

    /** The user picked a timer; turning off an automatic one keeps it off for tonight's window. */
    fun setSleepTimer(preset: SleepTimerPreset) {
        if (preset == SleepTimerPreset.Off && _state.value.sleepTimerAutomatic) bedtimeSleepTimer.turnOffForThisWindow()
        startSleepTimer(preset, automatic = false)
    }

    private fun startSleepTimer(preset: SleepTimerPreset, automatic: Boolean) {
        sleepTimerJob?.cancel()
        when (preset) {
            SleepTimerPreset.Off ->
                _state.value = _state.value.copy(sleepTimerEndsAtMs = null, sleepTimerEndOfChapter = false, sleepTimerAutomatic = false)
            SleepTimerPreset.EndOfChapter ->
                _state.value = _state.value.copy(sleepTimerEndsAtMs = null, sleepTimerEndOfChapter = true, sleepTimerAutomatic = automatic)
            is SleepTimerPreset.FixedDuration -> {
                val endsAt = System.currentTimeMillis() + preset.minutes * 60_000L
                _state.value = _state.value.copy(sleepTimerEndsAtMs = endsAt, sleepTimerEndOfChapter = false, sleepTimerAutomatic = automatic)
                sleepTimerJob = scope.launch {
                    delay((endsAt - System.currentTimeMillis()).coerceAtLeast(0L))
                    _state.value = _state.value.copy(sleepTimerEndsAtMs = null, sleepTimerAutomatic = false)
                    pause()
                }
            }
        }
    }

    /** The engine's voices, offline ones first. Empty when no engine is available. */
    suspend fun voices(): List<ReadAloudVoice> {
        if (!ensureEngine()) return emptyList()
        val engine = tts ?: return emptyList()
        return runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
            .filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
            .map { ReadAloudVoice(it.name, it.locale, offline = !it.isNetworkConnectionRequired) }
            .sortedWith(compareBy<ReadAloudVoice> { !it.offline }.thenBy { it.locale.displayName }.thenBy { it.name })
    }

    // ── Speech ──────────────────────────────────────────────────

    private suspend fun ensureEngine(): Boolean {
        ttsReady?.let { return it.await() }
        val ready = CompletableDeferred<Boolean>().also { ttsReady = it }
        tts = TextToSpeech(context) { status -> ready.complete(status == TextToSpeech.SUCCESS) }.apply {
            setOnUtteranceProgressListener(utteranceListener)
        }
        val ok = withTimeoutOrNull(ENGINE_INIT_TIMEOUT_MS) { ready.await() } == true
        if (!ok) {
            tts?.shutdown()
            tts = null
            ttsReady = null
            return false
        }
        tts?.let(::applyVoice)
        tts?.setSpeechRate(preferences.speechRate())
        return true
    }

    /** The chosen voice, else the default if it works offline, else an offline voice in the default's language. */
    private fun applyVoice(engine: TextToSpeech) {
        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
            .filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
        val chosen = preferences.voiceName()?.let { name -> voices.firstOrNull { it.name == name } }
        val default = runCatching { engine.defaultVoice }.getOrNull()
        val voice: Voice? = chosen
            ?: default?.takeIf { !it.isNetworkConnectionRequired }
            ?: voices.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == (default?.locale ?: Locale.getDefault()).language }
            ?: default
        voice?.let { runCatching { engine.voice = it } }
    }

    // The engine synthesises each sentence to a private cache file and this
    // process plays it. Audio from our own process is what makes the system
    // route media buttons (headset, Bluetooth, lock screen) to our session;
    // with speak() the engine's process would own the audio instead.
    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) = Unit

        override fun onDone(utteranceId: String) {
            scope.launch { onSynthesized(utteranceId, ok = true) }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) {
            scope.launch { onSynthesized(utteranceId, ok = false) }
        }

        override fun onError(utteranceId: String, errorCode: Int) {
            scope.launch { onSynthesized(utteranceId, ok = false) }
        }
    }

    private var requestedUpTo = -1
    private var mediaPlayer: MediaPlayer? = null
    private val audioDir by lazy { File(context.cacheDir, "read-aloud") }

    private fun speakFrom(index: Int) {
        if (chunks.isEmpty()) return
        haltPlayback()
        queue.startAt(index)
        publishSentence()
        requestAhead()
    }

    /** Keeps the current sentence and the next few synthesising. */
    private fun requestAhead() {
        val engine = tts ?: return
        audioDir.mkdirs()
        val last = (queue.index + QUEUE_AHEAD - 1).coerceAtMost(chunks.lastIndex)
        while (requestedUpTo < last) {
            requestedUpTo = maxOf(requestedUpTo + 1, queue.index)
            val index = requestedUpTo
            val chunk = chunks[index]
            val result = engine.synthesizeToFile(
                chapterText.substring(chunk.start, chunk.end),
                Bundle(),
                audioFile(generation, index),
                "$generation:$index",
            )
            if (result != TextToSpeech.SUCCESS) onSynthesized("$generation:$index", ok = false)
        }
    }

    private fun audioFile(generation: Long, index: Int) = File(audioDir, "$generation-$index.wav")

    private fun onSynthesized(utteranceId: String, ok: Boolean) {
        val index = currentGenerationIndex(utteranceId)
        if (index == null) {
            // A sentence from abandoned speech finished late; drop its file.
            File(audioDir, utteranceId.replace(':', '-') + ".wav").delete()
            return
        }
        queue.synthesized(index, audioFile(generation, index).takeIf { ok && it.length() > 0 })
        if (index == queue.index && mediaPlayer == null && _state.value.isPlaying) playCurrent()
    }

    private fun playCurrent() {
        when (val step = queue.step()) {
            SpeechStep.Wait -> Unit // still synthesising; onSynthesized calls back
            SpeechStep.Failed -> onSpeechFailed()
            is SpeechStep.Play -> startPlayback(step.file)
            SpeechStep.ChapterEnd -> Unit // step() only reports it from completed()
        }
    }

    private fun startPlayback(file: File) {
        val player = MediaPlayer()
        val started = runCatching {
            player.setAudioAttributes(SPEECH_ATTRIBUTES)
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            player.setDataSource(file.path)
            player.setOnCompletionListener { scope.launch { onSentenceFinished(it, file) } }
            player.setOnErrorListener { failed, _, _ ->
                scope.launch { onSentencePlaybackFailed(failed, file) }
                true
            }
            player.prepare()
            player.start()
        }.isSuccess
        if (!started) {
            player.release()
            file.delete()
            return onSpeechFailed()
        }
        mediaPlayer = player
        acquireWakeLock()
        saveProgress(force = false)
    }

    private fun onSentenceFinished(player: MediaPlayer, file: File) {
        file.delete()
        if (mediaPlayer !== player) return
        player.release()
        mediaPlayer = null
        when (val step = queue.completed()) {
            // The next sentence has not been synthesised yet: move the highlight
            // and keep the engine busy, and onSynthesized starts it when it lands.
            SpeechStep.Wait -> {
                publishSentence()
                requestAhead()
            }
            SpeechStep.Failed -> onSpeechFailed()
            SpeechStep.ChapterEnd -> onChapterFinished()
            is SpeechStep.Play -> {
                publishSentence()
                requestAhead()
                startPlayback(step.file)
            }
        }
    }

    /** Synthesis produced a file that would not play: the same dead end as a failed synthesis. */
    private fun onSentencePlaybackFailed(player: MediaPlayer, file: File) {
        file.delete()
        if (mediaPlayer !== player) return
        player.release()
        mediaPlayer = null
        onSpeechFailed()
    }

    /**
     * The engine could not speak the sentence the reader is on. The run stops
     * with a visible error and the reader's place is kept: carrying on would
     * walk the rest of the book and mark it finished without a word heard.
     */
    private fun onSpeechFailed() {
        val language = (tts?.voice?.locale ?: Locale.getDefault()).displayLanguage
        haltSpeech()
        saveProgress(force = true)
        _state.value = _state.value.copy(
            isPlaying = false,
            error = "Read aloud stopped: the speech engine could not speak this book. " +
                "Pick a voice for $language in Android's text-to-speech settings, " +
                "or install that language's speech data.",
        )
        player.refresh()
    }

    /** Abandons queued and playing speech; late engine callbacks are recognised as stale and dropped. */
    private fun haltPlayback() {
        generation += 1
        tts?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
        queue.abandon()
        requestedUpTo = -1
        audioDir.listFiles()?.forEach { it.delete() }
    }

    private fun currentGenerationIndex(utteranceId: String): Int? {
        val (gen, index) = utteranceId.split(':').takeIf { it.size == 2 } ?: return null
        if (gen.toLongOrNull() != generation) return null
        return index.toIntOrNull()?.takeIf { it in chunks.indices }
    }

    private fun onChapterFinished() {
        val current = _state.value.chapterIndex
        if (_state.value.sleepTimerEndOfChapter) {
            _state.value = _state.value.copy(sleepTimerEndOfChapter = false, sleepTimerAutomatic = false)
            // Park at the start of the next chapter so resuming carries on from there.
            if (loadChapter(current + 1, 0)) pause() else finishBook()
            return
        }
        if (loadChapter(current + 1, 0)) speakFrom(queue.index) else finishBook()
    }

    /** Loads the first chapter from [index] onward that has text to read; false when there is none. */
    private fun loadChapter(index: Int, textOffset: Int): Boolean {
        val current = book ?: return false
        var target = index
        while (target in current.chapterHtml.indices) {
            val chapter = BookSearch.chapterTextWithBreaks(current.chapterHtml[target])
            val sentences = SpeechChunker.chunk(
                text = chapter.text,
                locale = tts?.voice?.locale ?: Locale.getDefault(),
                maxChars = MAX_UTTERANCE_CHARS,
                blockBreaks = chapter.blockBreaks,
            )
            if (sentences.isNotEmpty()) {
                chapterText = chapter.text
                chunks = sentences
                queue.reset(sentences.size)
                queue.startAt(SpeechChunker.chunkIndexAt(sentences, if (target == index) textOffset else 0))
                _state.value = _state.value.copy(
                    chapterIndex = target,
                    chapterTitle = current.chapterTitles.getOrNull(target).orEmpty(),
                )
                publishSentence()
                player.refresh()
                return true
            }
            target += 1
        }
        return false
    }

    /**
     * Marks the book finished. Only [onChapterFinished] calls this, and only
     * speech that played to its end reaches that, so a failed run cannot record
     * a finished book.
     */
    private fun finishBook() {
        val current = book
        if (current != null) {
            scope.launch {
                libraryRepository.saveProgress(
                    itemId = current.itemId,
                    progress = 1.0,
                    chapterIndex = current.chapterHtml.lastIndex,
                    currentChapter = current.chapterTitles.lastOrNull(),
                )
            }
        }
        haltSpeech()
        sleepTimerJob?.cancel()
        book = null
        chunks = emptyList()
        _state.value = ReadAloudState(speechRate = preferences.speechRate())
        _sessionPlayer.value = null
        player.refresh()
    }

    private fun jumpTo(index: Int) {
        if (chunks.isEmpty()) return
        val target = index.coerceIn(0, chunks.lastIndex)
        if (_state.value.isPlaying) {
            speakFrom(target)
        } else {
            queue.startAt(target)
            publishSentence()
        }
    }

    private fun publishSentence() {
        val chunk = chunks.getOrNull(queue.index) ?: return
        _state.value = _state.value.copy(
            sentenceStart = chunk.start,
            sentenceEnd = chunk.end,
            sentenceText = chapterText.substring(chunk.start, chunk.end),
        )
    }

    /** Stops the engine and lets go of focus, the noisy receiver and the wake lock. */
    private fun haltSpeech() {
        haltPlayback()
        abandonFocus()
        unregisterNoisyReceiver()
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun saveProgress(force: Boolean) {
        val current = book ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastProgressSaveMs < PROGRESS_SAVE_INTERVAL_MS) return
        lastProgressSaveMs = now
        val chapter = _state.value.chapterIndex
        val fraction = SpeechChunker.chapterFraction(chunks.getOrNull(queue.index), chapterText.length)
        val progress = ReaderNavigation.progressForChapter(chapter, current.chapterHtml.size, fraction)
        val title = current.chapterTitles.getOrNull(chapter)
        scope.launch {
            libraryRepository.saveProgress(
                itemId = current.itemId,
                progress = progress,
                chapterIndex = chapter,
                currentChapter = title,
            )
        }
    }

    // ── Platform plumbing ───────────────────────────────────────

    private fun requestFocus(): Boolean {
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(SPEECH_ATTRIBUTES)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { change -> scope.launch { onFocusChange(change) } }
            .build()
            .also { focusRequest = it }
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val wasPlaying = _state.value.isPlaying
                pause()
                resumeOnFocusGain = wasPlaying
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocusGain) {
                resumeOnFocusGain = false
                resume()
            }
        }
    }

    private fun abandonFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { context.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    /** Keeps the CPU awake between sentences while the screen is off; renewed per sentence. */
    private fun acquireWakeLock() {
        if (_state.value.isPlaying) wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
    }

    private fun ensurePlaybackService() {
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = MediaSessionService.SERVICE_INTERFACE
        }
        ContextCompat.startForegroundService(context, intent)
    }

    private companion object {
        const val QUEUE_AHEAD = 3
        val SPEECH_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        const val MAX_UTTERANCE_CHARS = 1_000
        const val ENGINE_INIT_TIMEOUT_MS = 10_000L
        const val PROGRESS_SAVE_INTERVAL_MS = 10_000L
        const val WAKE_LOCK_TIMEOUT_MS = 10 * 60_000L
    }
}
