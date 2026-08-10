package com.forgeandfable.data.remote

import com.forgeandfable.security.SensitiveDataRedactor
import okhttp3.logging.HttpLoggingInterceptor

/** Prevents credentials carried in provider query strings from reaching Logcat. */
class SafeHttpLogger(
    private val sink: (String) -> Unit,
) : HttpLoggingInterceptor.Logger {
    override fun log(message: String) = sink(redact(message))

    companion object {
        fun redact(message: String): String =
            SensitiveDataRedactor.redactMessage(message)
                .orEmpty()
                .replace("[REDACTED]", "<redacted>")
    }
}
