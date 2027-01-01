package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.Call
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A place that is a server: what a game's start and a pass need of it beside its files. */
internal interface ServerPlace : SyncPlace {
    /** The server didn't take the sign-in. */
    val denied: Boolean
    /** A question is up and the player takes their time: nothing is counted, and one lost answer doesn't end it. What they pick has [ServerCalls.PICKED_MS]. */
    fun <T> question(ask: () -> T): T
    /** Ends what is going on and everything after it, as a lost connection would. */
    fun stop()
    /** What an earlier run of this device left there halfway. */
    fun sweep()
}

/**
 * The requests of one place. [quick]: a game start waits, so a server that doesn't answer is given up on sooner, and one that
 * answers slowly once its requests took [limit] ms together. Messages name the request, never the server or the account.
 */
internal class ServerCalls(private val quick: Boolean = false, limit: Long = START_MS, make: (OkHttpClient, Dns) -> OkHttpClient = { c, names -> c.newBuilder().dns(names).build() }) {
    private val client by lazy { make(if (quick) QUICK else CLIENT, object : Dns { override fun lookup(hostname: String) = lookUp(hostname) }) }
    @Volatile var stopped = false; private set
    /** What a start has left for this server, in ms. */
    private var left = limit
    @Volatile private var atQuestion = false
    @Volatile private var call: Call? = null

    fun <T> question(ask: () -> T): T { atQuestion = true; return try { ask() } finally { atQuestion = false; left = PICKED_MS } }
    fun stop() { stopped = true; call?.cancel() }

    /** A look-up of the name can't be cut off, so it isn't waited for past [stop] or the time there is. */
    fun lookUp(name: String): List<java.net.InetAddress> {
        val look = java.util.concurrent.FutureTask { OLDER_FIRST.lookup(name) }
        Thread(look, "joey64-sync-name").apply { isDaemon = true }.start()
        val until = System.nanoTime() + (if (quick) ANSWER_MS else 10_000L) * 1_000_000
        while (!stopped && System.nanoTime() < until) try { return look.get(50, TimeUnit.MILLISECONDS) } catch (_: java.util.concurrent.TimeoutException) { }
            catch (e: java.util.concurrent.ExecutionException) { throw e.cause as? IOException ?: IOException(e.cause) }
        throw java.net.UnknownHostException()
    }

    /** What goes with a request: a short question and answer, a file coming down, or one going up. */
    enum class Size { Short, Down, Up }

    /** One request. No answer is no connection; [lost] can add to that. [whole]: a save that is coming in is the newer one, so it may finish. */
    fun <T> run(what: String, request: Request, size: Size = Size.Short, whole: Boolean = false, lost: (PlaceOffline) -> Unit = {}, use: (Response) -> T): T {
        if (stopped) throw PlaceOffline("$what: stopped")
        val c = client.newCall(request).also { call = it }
        // Each phase's own time-outs are the client's; a listing is short, so it has one for the whole.
        if (size == Size.Short) c.timeout().timeout(client.readTimeoutMillis + 2_000L, TimeUnit.MILLISECONDS)
        if (stopped) c.cancel()
        // A start waits for it: without the beginning of an answer by then there is none. A file on its way up has what is left of the start.
        val counted = quick && !atQuestion; val began = System.nanoTime()
        fun spent() = (System.nanoTime() - began) / 1_000_000
        fun cut(ms: Long) = CLOCK.schedule({ c.cancel() }, ms.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        if (counted && left <= 0) { stopped = true; throw PlaceOffline("$what: the start's time is up") }
        var late = if (!quick) null else cut(if (!counted) ANSWER_MS else if (size == Size.Up) left else minOf(ANSWER_MS, left))
        try {
            c.execute().use { r ->
                late?.cancel(false)
                late = if (counted && !whole) cut(left - spent()) else null
                return use(r)
            }
        } catch (e: PlaceOffline) { throw e } catch (e: PlaceBroken) { throw e } catch (e: NoRoom) { throw PlaceBroken("no space on this device") }
        // The kind alone: its message can name the server.
        catch (e: IOException) { if (counted) stopped = true /* A start waits once, not for each thing it would ask. */; throw PlaceOffline("$what: ${e.javaClass.simpleName}").also { it.untrusted = e is javax.net.ssl.SSLException; lost(it) } }
        finally { late?.cancel(false); if (counted) left -= spent() }
    }

    private class NoRoom : IOException()

    companion object {
        /** A server whose newer kind of address doesn't work costs a time-out each: the older kind first. */
        private val OLDER_FIRST = object : Dns { override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname).sortedBy { it !is Inet4Address } }
        /** How long a game's start waits for a server that says nothing. */
        private const val ANSWER_MS = 2_000L
        /** How long a game's start waits for its server in all, and for what was picked in a question. */
        const val START_MS = 3_000L
        const val PICKED_MS = 10_000L
        private const val LIST_MOST = 16 shl 20
        private val CLOCK by lazy { java.util.concurrent.Executors.newSingleThreadScheduledExecutor { Thread(it, "joey64-sync-clock").apply { isDaemon = true } } }
        private val CLIENT: OkHttpClient by lazy {
            // A sign-in goes to the address it is for and nowhere else.
            OkHttpClient.Builder().dns(OLDER_FIRST).followRedirects(false).followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()
        }
        private val QUICK: OkHttpClient by lazy { CLIENT.newBuilder().connectTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).readTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).writeTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).build() }

        /** [r]'s file whole into [to]; [name] for what is said of it. */
        fun keep(what: String, r: Response, name: String, to: File): Pair<String, SaveCheck.Sum> {
            val digest = MessageDigest.getInstance("SHA-256"); val crc = java.util.zip.CRC32(); var n = 0L
            val said = r.body!!.contentLength()
            r.body!!.byteStream().use { i ->
                val out = try { to.outputStream() } catch (e: IOException) { throw NoRoom() }
                out.use { o ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val k = i.read(buf)
                        if (k < 0) break
                        try { o.write(buf, 0, k) } catch (e: IOException) { throw NoRoom() }
                        digest.update(buf, 0, k); crc.update(buf, 0, k); n += k
                        if (n > FolderPlace.MOST) throw PlaceBroken("$name is longer than a save can be")
                    }
                }
            }
            if (said >= 0 && said != n) throw PlaceOffline("$what: $n of $said bytes")
            if (to.length() != n) throw NoRoom()
            return FolderPlace.hex(digest.digest()) to SaveCheck.Sum(n, crc.value)
        }

        /** [r]'s answer whole: a list or a few words. */
        fun text(r: Response): ByteArray = r.body!!.byteStream().use { i -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); if (o.size() > LIST_MOST) throw PlaceBroken("the list is too long") }; o.toByteArray() }
    }
}
