package com.joeysretro.joey64.achievements

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

internal data class RaComment(val user: String, val date: String, val body: String)
internal data class RaPage(val comments: List<RaComment>, val total: Int, val next: Int?)
internal data class RaCredit(val author: String, val created: String)

internal object RaComments {
    private const val SIZE = 10
    private const val MAX = 512 * 1024
    private val gate = Mutex()
    private var retryAt = 0L
    @Volatile private var current: Session? = null
    class Session(val owner: String, val key: String, val open: (URL) -> HttpsURLConnection) {
        // Accessed only inside gate. Dropped with the key on logout.
        val pages = linkedMapOf<String, Pair<Long, String>>()
    }

    fun session(user: String) = current?.takeIf { it.owner == user }
    fun clear() { current = null }
    fun connect(user: String, key: String, open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }): Session {
        require(user.isNotBlank() && valid(key))
        return Session(user, key, open).also { current = it }
    }
    fun valid(key: String) = key.length in 8..128 && key.all { it.code in 33..126 }

    fun parse(json: String, offset: Int): RaPage {
        val root = JSONObject(json)
        val rows = root.getJSONArray("Results")
        val total = root.getInt("Total")
        require(offset >= 0 && total >= 0 && rows.length() <= SIZE)
        val comments = List(rows.length()) { i ->
            val item = rows.getJSONObject(i)
            RaComment(item.getString("User"), item.optString("Submitted"), item.getString("CommentText"))
        }
        val end = Math.addExact(offset, rows.length())
        return RaPage(comments, total, end.takeIf { comments.isNotEmpty() && it < total })
    }

    fun credit(json: String, id: Int): RaCredit {
        val a = JSONObject(json).getJSONObject("Achievement")
        require(a.getInt("ID") == id)
        return RaCredit(a.optString("Author"), a.optString("DateCreated").take(10))
    }

    class Failure(val status: Int) : Exception()

    suspend fun page(session: Session, id: Int, offset: Int): RaPage {
        require(id > 0 && offset >= 0)
        return fetch(session, "GetComments.php?t=2&i=$id&c=$SIZE&o=$offset&sort=-submitted") { parse(it, offset) }
    }

    suspend fun details(session: Session, id: Int): RaCredit {
        require(id > 0)
        return fetch(session, "GetAchievementUnlocks.php?a=$id&c=1") { credit(it, id) }
    }

    private suspend fun <T> fetch(s: Session, path: String, decode: (String) -> T): T =
        withContext(Dispatchers.IO) {
            gate.withLock {
                check(current === s)
                val now = System.nanoTime()
                s.pages[path]?.let { if (now - it.first < 300_000_000_000L) return@withLock decode(it.second) }
                if (retryAt != 0L && retryAt - now > 0) throw Failure(429)
                // Never log the URL, server body or exception, or forward a credential on redirect.
                val key = URLEncoder.encode(s.key, "UTF-8")
                val connection = s.open(URL("https://retroachievements.org/API/API_$path&y=$key"))
                try {
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = 6000
                    connection.readTimeout = 8000
                    connection.setRequestProperty("User-Agent", "Joey64 Android")
                    val status = connection.responseCode
                    if (status == 429) {
                        val seconds = connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(60L, 86400L) ?: 60L
                        retryAt = System.nanoTime() + seconds * 1_000_000_000L
                    }
                    if (status != 200) throw Failure(status)
                    val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buffer = CharArray(4096)
                        buildString {
                            while (true) {
                                ensureActive()
                                val n = reader.read(buffer)
                                if (n < 0) break
                                require(length + n <= MAX)
                                append(buffer, 0, n)
                            }
                        }
                    }
                    val result = decode(json)
                    check(current === s)
                    if (s.pages.size >= 16) s.pages.remove(s.pages.keys.first())
                    s.pages[path] = System.nanoTime() to json
                    result
                } finally { connection.disconnect() }
            }
        }
}
