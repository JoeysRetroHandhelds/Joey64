package com.joeysretro.joey64.achievements

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Account-independent game definitions only. Never expire the last working copy offline.
 * The native parser checks what the client can actually read before a refresh replaces it.
 * This does not imply that an offline session or its user progress is ready. */
internal class OfflineSets(private val dir: File, private val valid: (ByteArray, Int) -> Boolean) {
    private fun path(md5: String): File? =
        if (HASH.matches(md5)) File(dir, md5.lowercase() + ".json") else null

    fun stale(hash: String, cutoff: Long): Boolean {
        val file = path(hash) ?: return false
        return file.length() !in 1L..LIMIT || file.lastModified() < cutoff
    }

    /** Only the scan scheduler uses age. Offline reads always try the file, even years later. */
    fun due(library: Iterable<String>, supported: Set<String>, alreadyFetched: Set<String>, cutoff: Long,
            needsProgress: (String) -> Boolean = { false }): List<String> =
        library.asSequence().map { it.lowercase() }.distinct()
            .filter { it in supported && it !in alreadyFetched }
            .filter { hash ->
                HASH.matches(hash) && (stale(hash, cutoff) || needsProgress(hash))
            }.toList()

    fun read(md5: String, gameId: Int): ByteArray? {
        val file = path(md5) ?: return null
        return try {
            if (gameId <= 0 || file.length() !in 1L..LIMIT) null
            else file.readBytes().takeIf { valid(it, gameId) }
        } catch (_: Exception) { null }
    }

    fun keep(md5: String, gameId: Int, sets: JSONObject): Boolean =
        prepare(md5, gameId, sets)?.invoke() == true

    /** Validate one response before requesting progress. Publish these exact bytes only after
     * the profile checks succeed. A rejected set is local to one hash, a write failure is not. */
    fun prepare(md5: String, gameId: Int, sets: JSONObject): (() -> Boolean)? {
        val target = path(md5) ?: return null
        if (gameId <= 0 || sets.opt("Success") != true || sets.optInt("GameId") != gameId) return null
        try {
            // No request parameters, login fields or user-specific unlocks on disk.
            val fields = JSONObject()
            for (key in FIELDS) if (sets.has(key)) fields.put(key, sets.get(key))
            val bytes = fields.toString().toByteArray()
            if (bytes.size.toLong() !in 1L..LIMIT || !valid(bytes, gameId)) return null
            return { publish(target, bytes) }
        } catch (_: Exception) { return null }
    }

    private fun publish(target: File, bytes: ByteArray): Boolean {
        return try {
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return false
            val tmp = File.createTempFile("set-", ".part", dir)
            try {
                tmp.outputStream().use { it.write(bytes); it.fd.sync() }
                Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                true
            } finally { tmp.delete() }
        } catch (_: Exception) { false }
    }

    private companion object {
        val HASH = Regex("[a-fA-F0-9]{32}")
        const val LIMIT = 16L * 1024 * 1024
        val FIELDS = listOf("Success", "GameId", "Title", "ConsoleId", "ImageIconUrl",
            "RichPresenceGameId", "RichPresencePatch", "Sets")
    }
}
