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
        if (user.isBlank()) return
        val own = File(dir, key(user))
        receipts.keys.removeAll { File(it).parentFile == own }
        own.deleteRecursively()
    }

    /** When the account's whole answer for [gameId] was last kept (ms since 1970), or 0. */
    fun answeredAt(user: String, gameId: Int): Long = if (user.isBlank()) 0L else path(key(user), gameId).lastModified()

    /** Something says the kept answer is out of date: the next look at the game asks again. */
    fun askAgain(user: String, gameId: Int): Unit = synchronized(lock) {
        if (user.isNotBlank()) path(key(user), gameId).takeIf { it.isFile }?.setLastModified(1_000L)
    }

    /** Taken before a look-up's first request, for [replace]. */
    fun mark(): Long = synchronized(lock) { count }

    /** An unlock RetroAchievements confirmed here, kept or not: a look-up already under way may not have it. */
    fun note(user: String, gameId: Int, id: Int, hardcore: Boolean): Unit = synchronized(lock) {
        if (user.isBlank() || gameId <= 0 || id <= 0) return
        val rows = receipts.getOrPut(path(key(user), gameId).path) { HashMap() }
        rows[id] = Receipt(++count, hardcore || rows[id]?.hardcore == true)
    }

    /** The unlocks confirmed here since [began], and which of them are Hardcore. */
    fun since(user: String, gameId: Int, began: Long): Pair<Set<Int>, Set<Int>> = synchronized(lock) {
        val rows = receipts[path(key(user), gameId).path].orEmpty().filterValues { it.at > began }
        rows.keys.toSet() to rows.filterValues { it.hardcore }.keys.toSet()
    }

    /**
     * The account's whole answer takes the record's place, so an achievement reset on the website goes. What was
     * confirmed here since [began] ([mark]) stays: the answer can be older. Unlocks waiting in the queue aren't part of
     * the record (a session adds them itself), so one that's refused later leaves nothing behind. [current] is asked
     * under the lock a sign-out clears with. A damaged file blocks writes until recovery.
     */
    fun replace(user: String, gameId: Int, ids: Set<Int>, hardcore: Set<Int>, began: Long,
                current: () -> Boolean = { true }): Boolean = synchronized(lock) {
        if (user.isBlank() || gameId<=0 || ids.any { it<=0 } || !ids.containsAll(hardcore) || !current()) return false
        try {
            val profile = key(user)
            val previous = try { decode(user,profile,gameId) } catch (_: NoSuchFileException) { null }
            val (late, lateHard) = since(user, gameId, began)
            val earned = ids + late
            val hard = hardcore + lateHard
            if (previous != null && previous.earned == earned && previous.hardcore == hard)
                return path(profile, gameId).setLastModified(System.currentTimeMillis())
            write(profile, gameId, earned, hard, keepTime = false)
        } catch (_: Exception) { false }
    }

    /** Unlocks confirmed one at a time: they only add. A damaged file blocks writes until recovery. */
    fun merge(user: String, gameId: Int, ids: Set<Int>, hardcore: Set<Int> = emptySet()): Boolean = synchronized(lock) {
        if (user.isBlank() || gameId<=0 || ids.any { it<=0 } || !ids.containsAll(hardcore)) return false
        try {
            val profile = key(user)
            val previous = try { decode(user,profile,gameId) } catch (_: NoSuchFileException) { null }
            if (previous != null && previous.earned.containsAll(ids) && previous.hardcore.containsAll(hardcore)) return true
            // One award receipt says nothing about other unlocks on the account: the last full answer's time stays.
            write(profile, gameId, previous?.earned.orEmpty() + ids, previous?.hardcore.orEmpty() + hardcore, keepTime = previous != null)
        } catch (_: Exception) { false }
    }

    private fun write(profile: String, gameId: Int, earned: Set<Int>, hardcore: Set<Int>, keepTime: Boolean): Boolean {
        val target = path(profile,gameId)
        val parent = requireNotNull(target.parentFile)
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) return false
        val bytes = JSONObject().put("profile",profile).put("game",gameId)
            .put("earned",JSONArray(earned.sorted()))
            .put("hardcore",JSONArray(hardcore.sorted())).toString().toByteArray()
        val time = if (keepTime) Files.getLastModifiedTime(target.toPath()) else null
        val tmp = File.createTempFile("progress-", ".part",parent)
        try {
            tmp.outputStream().use { it.write(bytes); it.fd.sync() }
            if (time != null) Files.setLastModifiedTime(tmp.toPath(), time)
            Files.move(tmp.toPath(),target.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
            return true
        } finally { tmp.delete() }
    }

    private class Receipt(val at: Long, val hardcore: Boolean)

    private companion object {
        val lock = Any()
        // Every handle in the process shares these: a look-up and the sender each open their own.
        val receipts = HashMap<String, HashMap<Int, Receipt>>()
        var count = 0L
    }
}
