package com.forgeandfable.domain.model

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-wide one-shot message bus for transient user feedback.
 *
 * ViewModels emit short confirmations ("Added to library", "Backup created")
 * via [show]; a single [SnackbarHost] hoisted in MainActivity collects them
 * and displays a snackbar, so feedback is consistent across every screen.
 */
@Singleton
class SnackbarController @Inject constructor() {
    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Non-suspending emit; safe to call from any coroutine or callback. */
    fun show(message: String) {
        if (message.isNotBlank()) {
            _messages.tryEmit(message)
        }
    }
}
