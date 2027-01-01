package com.joeysretro.joey64.sync

import com.joeysretro.joey64.saves.SavePictures
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.PartNotes
import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.Call
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * A folder on a WebDAV server (Nextcloud, many NAS boxes). [address] is the one the player gave; Joey64's files are in its
 * `Joey64` folder. A file goes up under a name of this device's own ([part]), is read back whole, and only then gets its
 * name, so what another device sees is never half a file. What has to be unchanged is asked for with the rename itself where
 * the server can tell. [quick]: a game start waits, so a server that doesn't answer is given up on sooner, and one that
 * answers slowly once its requests took [limit] ms together.
 *
 * [home]: what was agreed for a server in the home network. Without https, the first request has no sign-in and its answer
 * has to be the one that server gave before.
 *
 * Nothing logged here names the server or the account: log lines go along with reports.
 */
internal class WebDavPlace(private val address: HttpUrl, private val auth: String, private val part: String, private val tmp: File, private val quick: Boolean = false, limit: Long = START_MS,
                           internal val home: HomeServer = HomeServer()) : SyncPlace {
    private val client by lazy { home.client(if (quick) QUICK else CLIENT, address, object : Dns { override fun lookup(hostname: String) = lookUp(hostname) }) }
    /** Nothing goes without https until the server was seen to be the one the player agreed to. */
    private var known = here(address) || address.isHttps
    private val root = if (segments(address).lastOrNull().equals(OWN, ignoreCase = true)) emptyList() else listOf(OWN)
    private val made = HashSet<List<String>>()
    private var seen = false
    /** The server didn't take the sign-in. */
    @Volatile var denied = false; private set
    @Volatile private var stopped = false
    /** What a start has left for this server, in ms. */
    private var left = limit
    @Volatile private var atQuestion = false

    /** A question is up and the player takes their time: nothing is counted, and one lost answer doesn't end it. What they pick has [PICKED_MS]. */
    fun <T> question(ask: () -> T): T { atQuestion = true; return try { ask() } finally { atQuestion = false; left = PICKED_MS } }
    @Volatile private var call: Call? = null

    /** A look-up of the name can't be cut off, so it isn't waited for past [stop] or the time there is. */
    private fun lookUp(name: String): List<java.net.InetAddress> {
        val look = java.util.concurrent.FutureTask { OLDER_FIRST.lookup(name) }
        Thread(look, "joey64-sync-name").apply { isDaemon = true }.start()
        val until = System.nanoTime() + (if (quick) ANSWER_MS else 10_000L) * 1_000_000
        while (!stopped && System.nanoTime() < until) try { return look.get(50, TimeUnit.MILLISECONDS) } catch (_: java.util.concurrent.TimeoutException) { }
            catch (e: java.util.concurrent.ExecutionException) { throw e.cause as? IOException ?: IOException(e.cause) }
        throw java.net.UnknownHostException()
    }

    /** Ends what is going on and everything after it, as a lost connection would. */
    fun stop() { stopped = true; call?.cancel() }

    private class Entry(val name: String, val size: Long?, val tag: String?, val modified: String?, val folder: Boolean)

    private fun at(path: List<String>, folder: Boolean = false): HttpUrl = address.newBuilder().apply {
        if (address.pathSegments.last().isEmpty()) removePathSegment(address.pathSize - 1)
        (root + path).forEach { addPathSegment(it) }
        if (folder) addPathSegment("")
    }.build()

    /** One request. No answer, and anything that only says the server isn't well, is no connection; [use] sees the rest. */
    private fun <T> ask(what: String, url: HttpUrl, body: RequestBody? = null, headers: Map<String, String> = emptyMap(), whole: Boolean = false, open: Boolean = false, use: (Response) -> T): T {
        if (stopped) throw PlaceOffline("$what: stopped")
        if (!known && !open) {
            if (home.plain == null || unsigned() != home.plain) throw PlaceOffline("$what: another server")
            known = true
        }
        val request = Request.Builder().url(url).method(what, body).apply { if (!open) header("Authorization", auth) }.header("User-Agent", "Joey64")
            // Packed on the way, a file's length and mark aren't its own.
            .header("Accept-Encoding", "identity").apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        val c = client.newCall(request).also { call = it }
        // Each phase's own time-outs are the client's; a listing is short, so it has one for the whole.
        if (what != "GET" && what != "PUT") c.timeout().timeout(client.readTimeoutMillis + 2_000L, TimeUnit.MILLISECONDS)
        if (stopped) c.cancel()
        // A start waits for it: without the beginning of an answer by then there is none. A file on its way up has what is left of the start.
        val counted = quick && !atQuestion; val began = System.nanoTime()
        fun spent() = (System.nanoTime() - began) / 1_000_000
        fun cut(ms: Long) = CLOCK.schedule({ c.cancel() }, ms.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        if (counted && left <= 0) { stopped = true; throw PlaceOffline("$what: the start's time is up") }
        var late = if (!quick) null else cut(if (!counted) ANSWER_MS else if (what == "PUT") left else minOf(ANSWER_MS, left))
        try {
            c.execute().use { r ->
                late?.cancel(false)
                // [whole]: a save that is coming in is the newer one, it may finish. Anything else can come later.
                late = if (counted && !whole) cut(left - spent()) else null
                if (!open) when (r.code) {
                    401 -> { denied = true; throw PlaceDenied("$what: 401") }
                    403, 407, 408, 429, in 500..506, in 508..599 -> if (!(what == "MOVE" && r.code == 502)) throw PlaceOffline("$what: ${r.code}")
                }
                return use(r)
            }
        } catch (e: PlaceOffline) { throw e } catch (e: PlaceBroken) { throw e } catch (e: NoRoom) { throw PlaceBroken("no space on this device") }
        // The kind alone: its message can name the server.
        catch (e: IOException) { if (counted) stopped = true /* A start waits once, not for each thing it would ask. */; throw PlaceOffline("$what: ${e.javaClass.simpleName}").also { it.untrusted = e is javax.net.ssl.SSLException; it.cert = if (it.untrusted) home.shown else null } }
        finally { late?.cancel(false); if (counted) left -= spent() }
    }

    private class NoRoom : IOException()

    /** What the server answers to someone without a sign-in. */
    private fun unsigned(): String = ask("PROPFIND", slash(address), FIND.toRequestBody("application/xml; charset=utf-8".toMediaType()), mapOf("Depth" to "0"), open = true) { HomeServer.mark(it.code, it.header("WWW-Authenticate"), it.header("Server")) }

    private fun find(url: HttpUrl, depth: Int): List<Entry>? = ask("PROPFIND", url, FIND.toRequestBody("application/xml; charset=utf-8".toMediaType()), mapOf("Depth" to "$depth")) { r ->
        when (r.code) {
            207 -> read(r.body!!.byteStream())
            404, 410 -> null
            else -> throw PlaceOffline("PROPFIND: ${r.code}")
        }
    }

    /** The folder the player gave is there. Without it, a file that isn't found says nothing. */
    private fun alive() { if (!seen) { if (find(slash(address), 0) == null) throw PlaceOffline("the folder isn't there"); seen = true } }

    private fun list(dir: List<String>): List<Entry> {
        val all = find(at(dir, folder = true), 1)
        if (all == null) { alive(); return emptyList() }
        return all.filter { !it.folder }
    }
    private fun entry(path: List<String>): Entry? = list(path.dropLast(1)).filter { it.name == path.last() }.let {
        if (it.size > 1) throw PlaceBroken("two files are named ${path.last()}")
        it.firstOrNull()
    }

    override fun names(dir: List<String>): List<String> = list(dir).map { it.name }
    override fun marks(dir: List<String>): Map<String, String> = list(dir).mapNotNull { e -> (e.tag ?: e.modified?.let { "${e.size}:$it" })?.let { e.name to it } }.toMap()

    override fun fetch(path: List<String>, to: File): Got? {
        val got = get(path, to)
        if (got == null) { if (entry(path) != null) throw PlaceBroken("${path.last()} is listed but isn't there"); return null }
        if (got.sum.length == 0L || !SaveCheck.possible(path, got.sum.length)) throw PlaceBroken("${path.last()} isn't whole (${got.sum.length} bytes)")
        return got
    }

    private fun get(path: List<String>, to: File): Got? = ask("GET", at(path), whole = path.first() == SavePictures.DIR.first() && path.dropLast(1) != SavePictures.DIR) { r ->
        when (r.code) {
            404, 410 -> null
            200 -> {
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
                            if (n > FolderPlace.MOST) throw PlaceBroken("${path.last()} is longer than a save can be")
                        }
                    }
                }
                if (said >= 0 && said != n) throw PlaceOffline("GET: $n of $said bytes")
                if (to.length() != n) throw NoRoom()
                Got(FolderPlace.hex(digest.digest()), SaveCheck.Sum(n, crc.value), r.headers.getDate("Last-Modified")?.time ?: 0L, r.header("ETag"))
            }
            else -> throw PlaceOffline("GET: ${r.code}")
        }
    }

    private fun <T> temp(use: (File) -> T): T { val f = File.createTempFile("dav-", ".tmp", tmp.apply { mkdirs() }); return try { use(f) } finally { f.delete() } }

    private fun folder(dir: List<String>) {
        if (dir in made) return
        alive()
        for (n in (if (root.isEmpty()) 1 else 0)..dir.size) {
            val d = dir.take(n)
            if (d in made) continue
            // 405: it's there. Any other answer shows when the file goes.
            ask("MKCOL", at(d, folder = true)) { r -> if (r.code == 507) throw PlaceBroken("no space there") }
            made += d
        }
    }

    /** What [path] is now, when it still holds [was]; null when it doesn't. */
    private fun still(path: List<String>, was: Got): Entry? {
        val e = entry(path) ?: return null
        // A mark can be as coarse as a second, and a game's saves all have one length: only a long file is taken by its mark.
        if (was.sum.length > SMALL && was.tag != null && was.tag == e.tag) return e
        return e.takeIf { temp { f -> fetch(path, f) }?.sha == was.sha }
    }

    override fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean {
        folder(path.dropLast(1)); folder(PARTS)
        val own = PARTS + part
        PartNotes.begin(own)
        ask("PUT", at(own), from.asRequestBody(BYTES)) { r -> when (r.code) {
            200, 201, 204 -> { }
            413, 507 -> throw PlaceBroken("no space there (${r.code})")
            else -> throw PlaceBroken("PUT: ${r.code}")
        } }
        if (temp { f -> get(own, f) }?.sha != what.sha) throw PlaceBroken("${path.last()} didn't arrive whole")
        val now = if (over != null) still(path, over) ?: return false else { if (entry(path) != null) return false; null }
        if (!move(own, path, now)) return false
        PartNotes.end(own)
        JLog.i(TAG, "WebDAV: ${path.last()} is there (${what.sum.length} bytes)")
        // Under its own name too. Another one there now came from another device since: the next look sees it.
        if (what.sum.length > SMALL) return entry(path)?.size.let { it == null || it == what.sum.length }
        return temp { f -> get(path, f) }?.sha == what.sha
    }

    /** What an earlier run of this device left there halfway. */
    fun sweep() {
        val own = PARTS + part
        if (own !in PartNotes.left()) return
        try { if (temp { f -> get(own, f) }?.let { remove(own, it) } != false) PartNotes.gone(own) } catch (e: PlaceBroken) { JLog.i(TAG, "WebDAV: $e") }
    }

    private fun move(from: List<String>, to: List<String>, over: Entry?): Boolean {
        fun go(where: String) = ask("MOVE", at(from), headers = mapOf("Destination" to where, "Overwrite" to if (over == null) "F" else "T") +
            (over?.tag?.takeIf { it.startsWith("\"") }?.let { mapOf("If" to "<${at(to)}> ([$it])") } ?: emptyMap())) { it.code }
        var code = go(at(to).toString())
        // A server behind another one can know itself by another address.
        if (code == 502) code = go(at(to).encodedPath)
        return when (code) {
            200, 201, 204 -> true
            412 -> false
            else -> if (code == 502) throw PlaceOffline("MOVE: 502") else throw PlaceBroken("MOVE: $code")
        }
    }

    override fun remove(path: List<String>, was: Got): Boolean {
        val now = still(path, was) ?: return false
        return ask("DELETE", at(path), headers = now.tag?.takeIf { it.startsWith("\"") }?.let { mapOf("If-Match" to it) } ?: emptyMap()) { r ->
            when (r.code) { 200, 202, 204, 404 -> true; 412 -> false; else -> throw PlaceBroken("DELETE: ${r.code}") }
        }
    }

    enum class Answer { Fine, NoAddress, NotSecure, AskPlain, Untrusted, AskCert, Unreachable, NotThere, Denied, CantWrite }

    /** Everything a save needs, tried once with a file of this device's own. */
    private fun tried(): Answer {
        try {
            if (find(slash(address), 0) == null) return Answer.NotThere
            seen = true
        } catch (e: PlaceDenied) { return Answer.Denied } catch (e: PlaceOffline) {
            return if (e.untrusted) { if (e.cert != null) Answer.AskCert else Answer.Untrusted } else if (e.message?.startsWith("PROPFIND: ") == true && e.message!!.removePrefix("PROPFIND: ").toIntOrNull().let { it != null && it < 500 }) Answer.NotThere else Answer.Unreachable
        }
        return try {
            val bytes = "Joey64".toByteArray(); val sha = FolderPlace.hex(MessageDigest.getInstance("SHA-256").digest(bytes))
            folder(PARTS)
            val to = PARTS + part.replace(".part", ".try")
            temp { f ->
                f.writeBytes(bytes)
                get(to, f)?.let { remove(to, it) }
                f.writeBytes(bytes)
                if (put(to, f, Got(sha, SaveCheck.Sum.of(bytes), 0L), null) && get(to, f)?.let { remove(to, it) } == true) Answer.Fine else Answer.CantWrite
            }
        } catch (e: PlaceDenied) { Answer.CantWrite } catch (e: PlaceBroken) { JLog.w(TAG, "WebDAV: $e"); Answer.CantWrite } catch (e: PlaceOffline) { JLog.w(TAG, "WebDAV: $e"); if (e.message?.endsWith(" 403") == true) Answer.CantWrite else Answer.Unreachable }
    }

    companion object {
        private const val TAG = "Joey64Sync"
        private const val OWN = "Joey64"
        private val PARTS = listOf("parts")
        private val BYTES = "application/octet-stream".toMediaType()
        private const val SMALL = 1L shl 20
        private const val LIST_MOST = 16 shl 20
        private const val FIND = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getetag/><d:getlastmodified/></d:prop></d:propfind>"""

        /** A server whose newer kind of address doesn't work costs a time-out each: the older kind first. */
        private val OLDER_FIRST = object : Dns { override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname).sortedBy { it !is Inet4Address } }
        /** How long a game's start waits for a server that says nothing. */
        private const val ANSWER_MS = 2_000L
        /** How long a game's start waits for its server in all, and for what was picked in a question. */
        const val START_MS = 3_000L
        private const val PICKED_MS = 10_000L
        private val CLOCK by lazy { java.util.concurrent.Executors.newSingleThreadScheduledExecutor { Thread(it, "joey64-sync-clock").apply { isDaemon = true } } }
        private val CLIENT: OkHttpClient by lazy {
            // The sign-in goes to the address that was given and nowhere else.
            OkHttpClient.Builder().dns(OLDER_FIRST).followRedirects(false).followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()
        }
        private val QUICK: OkHttpClient by lazy { CLIENT.newBuilder().connectTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).readTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).writeTimeout(ANSWER_MS, TimeUnit.MILLISECONDS).build() }

        fun auth(user: String, password: String): String = okhttp3.Credentials.basic(user, password, Charsets.UTF_8)
        private fun segments(u: HttpUrl) = u.pathSegments.filter { it.isNotEmpty() }
        private fun slash(u: HttpUrl) = if (u.pathSegments.last().isEmpty()) u else u.newBuilder().addPathSegment("").build()

        /** What was typed as an address; null when it can't be one. Without "https://" it is meant. */
        fun address(typed: String): HttpUrl? = typed.trim().let { if ("://" in it) it else "https://$it" }.toHttpUrlOrNull()
            ?.newBuilder()?.username("")?.password("")?.query(null)?.fragment(null)?.build()

        /** This device itself: spoken to without encryption and without a question. */
        fun here(u: HttpUrl) = u.host == "127.0.0.1" || u.host == "localhost"

        /** How trying a sign-in went. [at]: the address that works. [home]: what to keep for it. [cert]: what [Answer.AskCert] asks about. */
        class Tried(val answer: Answer, val at: HttpUrl? = null, val home: HomeServer = HomeServer(), val cert: ServerCert? = null)

        /**
         * Tries what was typed. The address that works, which is Nextcloud's own when only its front page was given. [plain]: the
         * player agreed to go without https at this address. [cert]: the certificate of the server's own they trust.
         */
        fun tryOut(typed: String, user: String, password: String, part: String, tmp: File, plain: Boolean = false, cert: String? = null, inHome: (java.net.InetAddress) -> Boolean = HomeServer::inHome): Tried {
            val u = address(typed) ?: return Tried(Answer.NoAddress)
            var home = HomeServer(cert = cert, home = inHome)
            fun place(at: HttpUrl) = WebDavPlace(at, auth(user, password), part, tmp, home = home)
            if (!u.isHttps && !here(u)) {
                val there = try { HomeServer.number(u)?.let { listOf(it) } ?: place(u).lookUp(u.host) } catch (e: IOException) { return Tried(Answer.Unreachable) }
                if (there.none(inHome)) return Tried(Answer.NotSecure)
                if (!plain) return Tried(Answer.AskPlain, u)
                home = HomeServer(plain = try { place(u).unsigned() } catch (e: PlaceOffline) { return Tried(Answer.Unreachable) }, home = inHome)
            }
            fun tried(answer: Answer, at: HttpUrl) = Tried(answer, at, home, home.shown)
            val first = place(u).tried()
            if (first != Answer.NotThere || segments(u).isNotEmpty()) return tried(first, u)
            val own = u.newBuilder().addPathSegments("remote.php/dav/files").addPathSegment(user).build()
            if (home.plain != null) home = HomeServer(plain = try { place(own).unsigned() } catch (e: PlaceOffline) { return tried(first, u) }, home = inHome)
            val second = place(own).tried()
            return if (second == Answer.NotThere) tried(first, u) else tried(second, own)
        }

        /** The files of a listing. One that isn't whole or isn't one is no listing. */
        private fun read(input: InputStream): List<Entry> {
            val bytes = input.use { i -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); if (o.size() > LIST_MOST) throw PlaceBroken("the list is too long") }; o.toByteArray() }
            val all = ArrayList<Entry>()
            var rootSeen = false
            try {
                val f = javax.xml.parsers.SAXParserFactory.newInstance().apply { isNamespaceAware = true }
                f.newSAXParser().parse(ByteArrayInputStream(bytes), object : DefaultHandler() {
                    val text = StringBuilder()
                    var href: String? = null; var size: String? = null; var tag: String? = null; var date: String? = null; var folder = false
                    override fun startElement(uri: String?, localName: String, qName: String?, a: Attributes?) {
                        text.setLength(0)
                        if (uri != "DAV:") return
                        when (localName) {
                            "multistatus" -> rootSeen = true
                            "response" -> { href = null; size = null; tag = null; date = null; folder = false }
                            "collection" -> folder = true
                        }
                    }
                    override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }
                    override fun endElement(uri: String?, localName: String, qName: String?) {
                        if (uri != "DAV:") return
                        val t = text.toString().trim()
                        when (localName) {
                            "href" -> if (href == null) href = t
                            "getcontentlength" -> if (t.isNotEmpty()) size = t
                            "getetag" -> if (t.isNotEmpty()) tag = t
                            "getlastmodified" -> if (t.isNotEmpty()) date = t
                            "response" -> name(href ?: throw PlaceBroken("a file without a name"))?.let { all += Entry(it, size?.toLongOrNull(), tag, date, folder) }
                        }
                    }
                    // Nothing outside the answer is read.
                    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(java.io.StringReader(""))
                })
            } catch (e: IOException) { throw e } catch (e: Exception) { throw PlaceOffline("PROPFIND: not a list") }
            if (!rootSeen) throw PlaceOffline("PROPFIND: not a list")
            return all
        }

        /** The last part of a listing's address, which can be whole or only a path. */
        private fun name(href: String): String? = (if ("://" in href) href else "https://x/" + href.trimStart('/')).toHttpUrlOrNull()?.let { segments(it).lastOrNull() ?: "" }
    }
}
