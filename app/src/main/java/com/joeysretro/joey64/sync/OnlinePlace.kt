package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.saves.SavePictures
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.io.File

/**
 * What the online services have in common. Each keeps whole files and has a mark of its own for every version of one, so what
 * is there is told by that, and half a file is never seen by another device: one that is on its way up isn't there yet.
 *
 * Nothing logged here names the account: log lines go along with reports.
 */
internal abstract class OnlinePlace(protected val service: OnlineService, private val account: OnlineAccount, protected val calls: ServerCalls, private val tmp: File) : ServerPlace {
    @Volatile override var denied = false; protected set
    override fun <T> question(ask: () -> T): T = calls.question(ask)
    override fun stop() = calls.stop()
    override fun sweep() { }

    /** A file there. [mark]: of its contents. [version]: what a write can be tied to. [sha]: of its contents, where the service says it. */
    protected class Entry(val name: String, val id: String, val size: Long, val mark: String, val version: String, val at: Long, val sha: String? = null)

    private class Old : Exception()

    /**
     * One request with the sign-in, unless not [signed]. No answer, and anything that only says the service isn't well, is no
     * connection; [use] sees the rest.
     */
    protected fun <T> ask(what: String, method: String, url: HttpUrl, body: RequestBody? = null, headers: Map<String, String> = emptyMap(), size: ServerCalls.Size = ServerCalls.Size.Short, whole: Boolean = false, signed: Boolean = true, use: (Response) -> T): T {
        fun once(key: String?): T {
            val request = Request.Builder().url(url).method(method, body).header("User-Agent", "Joey64").apply {
                if (key != null) header("Authorization", "Bearer $key")
                // A list may come packed; a file's own length has to be the one that is said.
                if (size == ServerCalls.Size.Down) header("Accept-Encoding", "identity")
                headers.forEach { (k, v) -> header(k, v) }
            }.build()
            return calls.run(what, request, size, whole) { r ->
                when (r.code) {
                    401 -> if (key != null) throw Old() else throw PlaceOffline("$what: 401")
                    407, 408, 429, in 500..506, in 508..599 -> throw PlaceOffline("$what: ${r.code}")
                    403 -> throw refused(what, r)
                }
                use(r)
            }
        }
        if (!signed) return once(null)
        fun key() = try { account.key(calls) } catch (e: PlaceDenied) { denied = true; throw e }
        val key = key()
        try { return once(key) } catch (e: Old) { account.drop(key) }
        // One that was taken back before its time: with a new one it goes, or the sign-in is over.
        return try { once(key()) } catch (e: Old) { denied = true; throw PlaceDenied("$what: 401") }
    }

    /** What a 403 means here. */
    protected open fun refused(what: String, r: Response): java.io.IOException = PlaceOffline("$what: 403")

    /** The files in [dir]; empty when it is known not to be there. */
    protected abstract fun list(dir: List<String>): List<Entry>
    /** [path]'s file, or null when it is known not to be there. */
    protected abstract fun entry(path: List<String>): Entry?
    /** [e]'s contents into [to], or null when it went away meanwhile. */
    protected abstract fun load(path: List<String>, e: Entry, to: File): Pair<String, SaveCheck.Sum>?

    override fun names(dir: List<String>): List<String> = list(dir).map { it.name }
    override fun marks(dir: List<String>): Map<String, String> = list(dir).associate { it.name to it.mark }

    override fun fetch(path: List<String>, to: File): Got? {
        // The mark is from before the contents: when they changed in between, a write tied to it is refused.
        val e = entry(path) ?: return null
        val (sha, sum) = load(path, e, to) ?: throw PlaceBroken("${path.last()} is listed but isn't there")
        if (sum.length == 0L || !SaveCheck.possible(path, sum.length)) throw PlaceBroken("${path.last()} isn't whole (${sum.length} bytes)")
        return Got(sha, sum, e.at, e.mark)
    }

    /** A save that is coming in may take longer than a start has. */
    protected fun isSave(path: List<String>) = path.first() == SavePictures.DIR.first() && path.dropLast(1) != SavePictures.DIR
    protected fun <T> temp(use: (File) -> T): T { val f = File.createTempFile("online-", ".tmp", tmp.apply { mkdirs() }); return try { use(f) } finally { f.delete() } }

    /** What [path] is now, when it still holds [was]; null when it doesn't. */
    protected fun still(path: List<String>, was: Got): Entry? {
        val e = entry(path) ?: return null
        return e.takeIf { was.tag == e.mark || holds(path, e, was) }
    }
    protected fun holds(path: List<String>, e: Entry, what: Got) = e.size == what.sum.length && temp { f -> load(path, e, f) }?.first == what.sha

    /** Whether [e], which was just written at [path], is [what]: read back, or a longer one by what the service says of it. [sum]: its sum as the service makes it. */
    protected fun arrived(path: List<String>, e: Entry?, what: Got, sum: String = what.sha) = e != null && (if (what.sum.length <= SMALL) holds(path, e, what) else e.size == what.sum.length && (e.sha == null || e.sha.equals(sum, ignoreCase = true)))

    companion object {
        const val TAG = "Joey64Sync"
        private const val SMALL = 1L shl 20
    }
}
