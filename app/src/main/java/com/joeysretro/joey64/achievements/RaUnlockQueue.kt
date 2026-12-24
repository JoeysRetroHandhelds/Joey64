package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.JLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.net.URLDecoder

/**
 * The offline queue that outlives a game (plan, Phase 7). rc_client retries an unlock it couldn't
 * send for as long as its game stays loaded, and forgets it when the game is left or the app
 * closes. So every unlock request that goes out is watched ([RaBridge.serverCall]): one that gets
 * no answer is written here, one that gets an answer is taken off. What's left once no game is
 * loaded is sent again ([RaBridge.sendUnsent]) with how long ago it was earned, which the server
 * takes as the unlock time. Kept per account, without the sign-in key (the request is rebuilt for
 * whoever is signed in, and only that account's unlocks go). Sign out asks first while any are here.
 */
class RaUnlockQueue(private val file: File, private val log: (String) -> Unit = { JLog.i(TAG, it) }) {
    /** [hardcore]: earned in a Hardcore play (sent as one; a Casual unlock never goes as Hardcore). */
    data class Unlock(val user: String, val id: Int, val hash: String, val atMs: Long, val hardcore: Boolean = false)

    /** An unlock request's fields, or null when [post] isn't one ("r=awardachievement&u=..&a=..&m=..&o=.."). */
    data class Award(val user: String, val id: Int, val hash: String, val secondsAgo: Long, val hardcore: Boolean = false)

    internal fun snapshot(): List<Unlock>? = synchronized(storage) { read() }
    fun all(): List<Unlock> = snapshot().orEmpty()

    // Sign-out must still warn for known pending awards if one store is unreadable.
    // Count only this account's distinct IDs. Never use a partial view for delivery.
    fun count(user: String): Int = synchronized(storage) {
        val known = read() ?: (readFrom(file).orEmpty() + staged().orEmpty())
        known.asSequence().filter { it.user.equals(user, ignoreCase = true) }
            .map { it.id }.distinct().count()
    }

    /** True only if this account's unlock is durable. Preserve the first time across retries. */
    fun add(a: Award, nowMs: Long): Boolean = synchronized(storage) {
        if (a.user.isBlank() || a.id <= 0) return false
        val list = read() ?: return false
        val had = list.firstOrNull { it.user.equals(a.user, ignoreCase = true) && it.id == a.id }
        if (had != null) {
            if (a.hardcore && !had.hardcore)
                return write(list.map { if (it === had) it.copy(hardcore = true) else it })
            return true
        }
        val kept = write(list + Unlock(a.user, a.id, a.hash, nowMs - a.secondsAgo * 1000, a.hardcore))
        if (kept) log("offline queue: achievement ${a.id} kept to send later (${list.size + 1} waiting)")
        kept
    }

    /** Capture the exact retry before waiting for an answer, never by looking it up afterwards. */
    internal fun pendingFor(award: Award): Unlock? = snapshot()?.firstOrNull {
        it.user.equals(award.user, true) && it.id == award.id && it.hardcore == award.hardcore &&
            it.hash.equals(award.hash, true)
    }

    internal fun acknowledgeCasual(expected: Unlock): Boolean =
        !expected.hardcore && acknowledge(expected)

    /** A late response cannot consume a replacement or a queued Casual-to-Hardcore upgrade. */
    internal fun acknowledge(expected: Unlock): Boolean = synchronized(storage) {
        val list = read() ?: return false
        if (expected !in list) return false
        write(list - expected)
    }

    /** A terminal answer removes only the matching account and achievement. */
    fun remove(user: String, id: Int) = synchronized(storage) {
        val list = read() ?: return
        val left = list.filterNot { it.user.equals(user, ignoreCase = true) && it.id == id }
        if (left.size != list.size && write(left)) log("offline queue: achievement $id sent (${left.size} waiting)")
    }

    fun clear(user: String) = synchronized(storage) {
        val list = read() ?: return
        val left = list.filterNot { it.user.equals(user, ignoreCase = true) }
        if (left.size != list.size) write(left)
    }

    // The native evaluator fires only once. Keep unconfirmed Casual triggers separately
    // after all normal writes fail. Never replace an unreadable primary or recovery file.
    private val recovery = File(file.path + ".casual")

    internal fun stageCasual(a: Award, atMs: Long): Boolean = synchronized(storage) {
        if (!recoveryHash.matches(a.hash) || a.hardcore || a.secondsAgo != 0L || a.user.isBlank() || a.id <= 0 || atMs <= 0) return false
        val waiting = staged() ?: return false
        if (waiting.any { it.user.equals(a.user, true) && it.id == a.id }) return true
        write(waiting + Unlock(a.user, a.id, a.hash, atMs), recovery)
    }

    private fun staged() = readFrom(recovery)?.takeIf { rows ->
        rows.all { !it.hardcore && it.atMs > 0 && recoveryHash.matches(it.hash) }
    }

    // Publish before removing the fallback. A restart between those steps must not
    // duplicate an award or replace an existing Hardcore record. Block acknowledgements
    // until the fallback is gone so a later read cannot resurrect a settled award.
    private fun read(): List<Unlock>? {
        val saved = readFrom(file) ?: return null
        if (Files.notExists(recovery.toPath())) return saved
        val waiting = staged() ?: return null
        val merged = saved.toMutableList()
        for (u in waiting) {
            if (merged.none { it.id == u.id && it.user.equals(u.user, true) }) merged.add(u)
        }
        if (merged.size != saved.size && !write(merged)) return null
        return try {
            Files.deleteIfExists(recovery.toPath())
            merged
        } catch (e: Exception) {
            log("offline recovery still pending: ${e.javaClass.simpleName}")
            null
        }
    }

    /** A damaged or inaccessible file must never be treated as permission to replace its contents. */
    private fun readFrom(source: File): List<Unlock>? = try {
        val text = Files.newBufferedReader(source.toPath()).use { it.readText() }
        // nextClean also returns NUL at end of input. A literal NUL can hide later awards.
        require('\u0000' !in text)
        val parser = org.json.JSONTokener(text)
        val a = parser.nextValue() as JSONArray
        require(parser.nextClean() == 0.toChar())
        List(a.length()) { i ->
            val row = a.getJSONObject(i)
            val user = row.get("user") as String
            val id = row.get("id").toString().toInt()
            val hash = row.get("hash") as String
            val at = row.get("at").toString().toLong()
            val hc = if (row.has("hc")) row.get("hc") as Boolean else false
            require(user.isNotBlank() && id > 0)
            Unlock(user, id, hash, at, hc)
        }
    } catch (_: NoSuchFileException) {
        emptyList()
    } catch (e: Exception) {
        log("offline queue unreadable: ${e.javaClass.simpleName}")
        null
    }

    private fun write(list: List<Unlock>, target: File = file): Boolean = try {
        val parent = target.absoluteFile.parentFile
        parent?.mkdirs()
        val a = JSONArray()
        for (u in list) a.put(JSONObject().put("user", u.user).put("id", u.id).put("hash", u.hash).put("at", u.atMs).apply { if (u.hardcore) put("hc", true) })
        val tmp = File.createTempFile("unsent-", ".part", parent)
        try {
            tmp.outputStream().use { it.write(a.toString().toByteArray()); it.fd.sync() }
            Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            _changes.value++
            true
        } finally { tmp.delete() }
    } catch (e: Exception) {
        log("offline queue not written: ${e.javaClass.simpleName}")
        false
    }

    companion object {
        // Different handles in the app process share the same read-modify-write transaction.
        private val storage = Any()
        private val _changes = kotlinx.coroutines.flow.MutableStateFlow(0)
        /** Goes up each time an unlock is kept or leaves the queue: open pages read what's waiting again. */
        val changes: kotlinx.coroutines.flow.StateFlow<Int> = _changes
        private val recoveryHash = Regex("[A-Fa-f0-9]{32}")
        private const val TAG = "joey64ra"

        fun of(context: Context) = RaUnlockQueue(File(File(context.filesDir, "ra"), "unsent.json"))

        fun parseAward(post: String?): Award? {
            if (post == null) return null
            val f = post.split('&').associate { kv ->
                val k = kv.substringBefore('=')
                k to try { URLDecoder.decode(kv.substringAfter('=', ""), "UTF-8") } catch (e: Exception) { "" }
            }
            if (f["r"] != "awardachievement") return null
            val id = f["a"]?.toIntOrNull() ?: return null
            val user = f["u"]?.takeIf { it.isNotEmpty() } ?: return null
            return Award(user, id, f["m"] ?: "", f["o"]?.toLongOrNull() ?: 0L, f["h"] == "1")
        }

        /**
         * Whether the server gave an answer that settles the unlock (rcheevos' own line,
         * rc_client_should_retry): no answer, 408, 429 and 5xx are tried again; anything else isn't.
         */
        fun settled(status: Int, body: ByteArray?): Boolean {
            if (status !in 200..499 || status == 408 || status == 429) return false
            if (body == null || body.isEmpty()) return false
            val answer = try { JSONObject(String(body)) } catch (e: Exception) { return false }
            // The sign-in key was refused (the password changed on the website, or the key expired): the unlock itself
            // was never judged, so it waits for the next sign-in instead of being dropped (rcheevos gives up on it).
            return !authRefused(answer)
        }

        /** A settled answer that says the account has the unlock, by this request or an earlier one. */
        fun earned(body: ByteArray?): Boolean {
            val answer = try { JSONObject(String(body ?: return false)) } catch (e: Exception) { return false }
            return answer.optBoolean("Success", false) || answer.optString("Error").startsWith("User already has")
        }

        /** The server refused the request's sign-in key (rcheevos' "invalid_credentials" / "expired_token" codes). */
        fun authRefused(status: Int, body: ByteArray?): Boolean {
            if (body == null || body.isEmpty()) return false
            val answer = try { JSONObject(String(body)) } catch (e: Exception) { return false }
            return authRefused(answer)
        }

        private fun authRefused(answer: JSONObject): Boolean =
            !answer.optBoolean("Success", true) && answer.optString("Code") in AUTH_CODES

        private val AUTH_CODES = setOf("invalid_credentials", "expired_token")
    }
}
