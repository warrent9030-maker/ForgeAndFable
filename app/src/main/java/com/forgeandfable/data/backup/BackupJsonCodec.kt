package com.forgeandfable.data.backup

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One JSON configuration for export, import, and serialized-payload regression tests. */
object BackupJsonCodec {
    val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encodePayload(payload: BackupPayloadDto): String = json.encodeToString(payload)

    fun encodeFile(file: ForgeBackupFileDto): String = json.encodeToString(file)

    fun decodeFile(raw: String): ForgeBackupFileDto = json.decodeFromString(raw)
}
