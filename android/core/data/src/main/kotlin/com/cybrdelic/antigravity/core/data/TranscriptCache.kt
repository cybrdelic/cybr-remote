package com.cybrdelic.antigravity.core.data

import com.cybrdelic.antigravity.core.model.BridgeJson
import com.cybrdelic.antigravity.core.model.TranscriptPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Two-tier (RAM + atomic disk) transcript cache providing instant zero-spinner chat opening.
 */
class TranscriptCache(
    private val cacheDir: File?,
    private val maxMemoryEntries: Int = 24,
) {
    private val memory = ConcurrentHashMap<String, TranscriptPayload>()

    fun getMemory(convId: String): TranscriptPayload? = memory[convId]

    suspend fun getOrLoadDisk(convId: String): TranscriptPayload? {
        memory[convId]?.let { return it }
        val file = fileFor(convId) ?: return null
        return withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            runCatching {
                val decoded = BridgeJson.json.decodeFromString(TranscriptPayload.serializer(), file.readText())
                putMemory(convId, decoded)
                decoded
            }.getOrNull()
        }
    }

    suspend fun put(convId: String, payload: TranscriptPayload) {
        putMemory(convId, payload)
        val file = fileFor(convId) ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(BridgeJson.json.encodeToString(TranscriptPayload.serializer(), payload))
                tmp.renameTo(file)
            }
        }
    }

    fun invalidate(convId: String) {
        memory.remove(convId)
    }

    private fun putMemory(convId: String, payload: TranscriptPayload) {
        if (memory.size >= maxMemoryEntries && !memory.containsKey(convId)) {
            memory.keys.firstOrNull()?.let { memory.remove(it) }
        }
        memory[convId] = payload
    }

    private fun fileFor(convId: String): File? {
        val dir = cacheDir ?: return null
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(convId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(dir, "tr_$hash.json")
    }
}
