package com.forgeandfable.domain.readaloud

import java.io.File

/** What read-aloud should do next for the sentence it is on. */
internal sealed interface SpeechStep {
    /** Still synthesising; the engine's callback decides. */
    data object Wait : SpeechStep

    data class Play(val index: Int, val file: File) : SpeechStep

    /**
     * The engine could not produce this sentence, so the run stops here. Skipping
     * it walked the whole book and then reported the book as finished.
     */
    data object Failed : SpeechStep

    /** The last sentence of the chapter played. The run continues in the next chapter, or finishes. */
    data object ChapterEnd : SpeechStep
}

/**
 * Which sentence read-aloud speaks next, out of the audio the engine has
 * already synthesised for the chapter.
 *
 * A sentence only advances the queue once it has actually played: a failed
 * synthesis is a [SpeechStep.Failed], never a skip, so [SpeechStep.ChapterEnd]
 * can only be reached by speech that was heard.
 */
internal class ReadAloudQueue {
    // Null marks a sentence the engine could not synthesise.
    private val ready = mutableMapOf<Int, File?>()
    private var chunkCount = 0

    var index = 0
        private set

    /** Points at a chapter with [chunkCount] sentences, at its first one. */
    fun reset(chunkCount: Int) {
        ready.clear()
        this.chunkCount = chunkCount
        index = 0
    }

    /** Drops queued audio, keeping the sentence the reader is on. */
    fun abandon() {
        ready.clear()
    }

    fun startAt(index: Int) {
        this.index = if (chunkCount <= 0) 0 else index.coerceIn(0, chunkCount - 1)
    }

    fun synthesized(index: Int, file: File?) {
        ready[index] = file
    }

    /** The next step for the sentence at [index]. */
    fun step(): SpeechStep {
        if (!ready.containsKey(index)) return SpeechStep.Wait
        val file = ready.remove(index) ?: return SpeechStep.Failed
        return SpeechStep.Play(index, file)
    }

    /** The sentence at [index] played to its end; move on. */
    fun completed(): SpeechStep {
        if (index >= chunkCount - 1) return SpeechStep.ChapterEnd
        index += 1
        return step()
    }
}
