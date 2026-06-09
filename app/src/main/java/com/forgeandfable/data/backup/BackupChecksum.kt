package com.forgeandfable.data.backup

import java.security.MessageDigest

object BackupChecksum {
    fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
