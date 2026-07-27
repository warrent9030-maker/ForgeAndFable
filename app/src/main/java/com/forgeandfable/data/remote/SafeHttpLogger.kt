package com.forgeandfable.data.remote

import okhttp3.logging.HttpLoggingInterceptor

/** Prevents credentials carried in provider query strings from reaching Logcat. */
class SafeHttpLogger(
    private val sink: (String) -> Unit,
) : HttpLoggingInterceptor.Logger {
    override fun log(message: String) = sink(redact(message))

    companion object {
        private val sensitiveQueryValue = Regex(
            pattern = "(?i)([?&](?:token|api_key|apikey|access_token)=)[^&\\s]+",
        )
        private val bearerValue = Regex("(?i)(Authorization:\\s*Bearer\\s+)[^\\s]+")

        fun redact(message: String): String = message
            .replace(sensitiveQueryValue, "$1<redacted>")
            .replace(bearerValue, "$1<redacted>")
    }
}
