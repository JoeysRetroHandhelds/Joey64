package com.joeysretro.joey64.achievements

import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** App-private Casual progress. An absent snapshot is distinct from a known empty set.
 * Only seed from an account-specific successful fetch. No credentials, profile names or requests in files. */
internal class OfflineProgressStore(private val dir: File) {
    private fun key(user: String): String = MessageDigest.getInstance("SHA-256")
        .digest(user.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }

    private fun path(profile: String, gameId: Int) = File(File(dir,profile),"$gameId.json")

    private fun decode(user: String, profile: String, gameId: Int): OfflineCasualSession.Progress {
        val text = Files.newBufferedReader(path(profile,gameId).toPath()).use { it.readText() }
        // A valid prefix can be an older snapshot. Never launch from it or overwrite
        // the remainder during a refresh. JSONTokener also uses NUL for end of input.
        require('\u0000' !in text)
        val parser = JSONTokener(text)
        val obj = parser.nextValue() as JSONObject
        require(parser.nextClean() == '\u0000')
        require(obj.get("profile") == profile && obj.get("game") == gameId)
        fun ids(rows: JSONArray) = buildSet {
            for (i in 0 until rows.length()) {
                val id = rows.get(i).toString().toInt()
                require(id>0)
                add(id)
            }
        }
        val earned = ids(obj.getJSONArray("earned"))
        val hard = if (obj.has("hardcore")) ids(obj.getJSONArray("hardcore")) else emptySet()
        require(earned.containsAll(hard))
        return OfflineCasualSession.Progress(user, gameId, earned, hard)
    }

    /** Scan scheduling only. A file's presence is never enough for play or a readiness badge. */
    fun savedGames(user: String, cutoff: Long = 0L): Set<Int> {
        if (user.isBlank()) return emptySet()
        return File(dir, key(user)).listFiles().orEmpty().mapNotNullTo(mutableSetOf()) {
            if (it.extension == "json" && it.lastModified() >= cutoff) it.nameWithoutExtension.toIntOrNull() else null
        }
    }

    fun read(user: String, gameId: Int): OfflineCasualSession.Progress? = synchronized(lock) {
        if (user.isBlank() || gameId<=0) return null
        try { decode(user,key(user),gameId) }
        catch (_: Exception) { null }
    }

    /** Signed out: the next account, or the same one again, starts from RetroAchievements' own answer. */
    fun clear(user: String): Unit = synchronized(lock) {
        if (user.isNotBlank()) File(dir, key(user)).deleteRecursively()
    }

    /** A stale refresh cannot erase local receipts. A damaged file blocks writes until recovery. */
    fun merge(user: String, gameId: Int, ids: Set<Int>, refreshed: Boolean = false,
              hardcore: Set<Int> = emptySet()): Boolean = synchronized(lock) {
        if (user.isBlank() || gameId<=0 || ids.any { it<=0 } || !ids.containsAll(hardcore)) return false
        try {
            val profile = key(user)
            val previous = try { decode(user,profile,gameId) } catch (_: NoSuchFileException) { null }
            if (previous != null && previous.earned.containsAll(ids) && previous.hardcore.containsAll(hardcore)) {
                // A confirmed unchanged response also starts a new refresh interval.
                return !refreshed || path(profile, gameId).setLastModified(System.currentTimeMillis())
            }
            val merged = previous?.earned.orEmpty() + ids
            val modes = previous?.hardcore.orEmpty() + hardcore
            val target = path(profile,gameId)
            val parent = requireNotNull(target.parentFile)
            if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) return false
            val bytes = JSONObject().put("profile",profile).put("game",gameId)
                .put("earned",JSONArray(merged.sorted()))
                .put("hardcore",JSONArray(modes.sorted())).toString().toByteArray()
            // One award receipt says nothing about other unlocks on the account.
            // Carry the last full scan time across the atomic replacement.
            val scanTime = if (!refreshed && previous != null) Files.getLastModifiedTime(target.toPath()) else null
            val tmp = File.createTempFile("progress-", ".part",parent)
            try {
                tmp.outputStream().use { it.write(bytes); it.fd.sync() }
                if (scanTime != null) Files.setLastModifiedTime(tmp.toPath(), scanTime)
                Files.move(tmp.toPath(),target.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
                true
            } finally { tmp.delete() }
        } catch (_: Exception) { false }
    }

    private companion object { val lock = Any() }
}
