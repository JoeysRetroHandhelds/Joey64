package com.joeysretro.joey64.sync

import com.joeysretro.joey64.saves.SavePictures
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.PartNotes
import com.joeysretro.joey64.launcher.storage.SaveCheck
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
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
import java.security.MessageDigest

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
internal class WebDavPlace(private val address: HttpUrl, private val auth: String, private val part: String, private val tmp: File, quick: Boolean = false, limit: Long = ServerCalls.START_MS,
                           internal val home: HomeServer = HomeServer()) : ServerPlace {
    private val calls = ServerCalls(quick, limit) { c, names -> home.client(c, address, names) }
    /** Nothing goes without https until the server was seen to be the one the player agreed to. */
    private var known = here(address) || address.isHttps
    private val root = if (segments(address).lastOrNull().equals(OWN, ignoreCase = true)) emptyList() else listOf(OWN)
    private val made = HashSet<List<String>>()
    private var seen = false
    @Volatile override var denied = false; private set
    override fun <T> question(ask: () -> T): T = calls.question(ask)
    override fun stop() = calls.stop()

    private class Entry(val name: String, val size: Long?, val tag: String?, val modified: String?, val folder: Boolean)

    private fun at(path: List<String>, folder: Boolean = false): HttpUrl = address.newBuilder().apply {
        if (address.pathSegments.last().isEmpty()) removePathSegment(address.pathSize - 1)
        (root + path).forEach { addPathSegment(it) }
        if (folder) addPathSegment("")
    }.build()

    /** One request. No answer, and anything that only says the server isn't well, is no connection; [use] sees the rest. */
    private fun <T> ask(what: String, url: HttpUrl, body: RequestBody? = null, headers: Map<String, String> = emptyMap(), whole: Boolean = false, open: Boolean = false, use: (Response) -> T): T {
        if (calls.stopped) throw PlaceOffline("$what: stopped")
        if (!known && !open) {
            if (home.plain == null || unsigned() != home.plain) throw PlaceOffline("$what: another server")
            known = true
        }
        val request = Request.Builder().url(url).method(what, body).apply { if (!open) header("Authorization", auth) }.header("User-Agent", "Joey64")
            // Packed on the way, a file's length and mark aren't its own.
            .header("Accept-Encoding", "identity").apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return calls.run(what, request, when (what) { "GET" -> ServerCalls.Size.Down; "PUT" -> ServerCalls.Size.Up; else -> ServerCalls.Size.Short }, whole, { it.cert = if (it.untrusted) home.shown else null }) { r ->
            if (!open) when (r.code) {
                401 -> { denied = true; throw PlaceDenied("$what: 401") }
                // Said about one file, the others are still to be had. Everything goes up under one name of this device's own, so
                // a PUT that is refused says it about all of them.
                403, 423, 500 -> if (what == "GET" || what == "MOVE" || what == "DELETE") throw PlaceBroken("$what: ${r.code}") else if (r.code != 423) throw PlaceOffline("$what: ${r.code}")
                407, 408, 429, in 501..506, in 508..599 -> if (!(what == "MOVE" && r.code == 502)) throw PlaceOffline("$what: ${r.code}")
            }
            use(r)
        }
    }

    /** What the server answers to someone without a sign-in. */
    private fun unsigned(): String = ask("PROPFIND", slash(address), FIND.toRequestBody("application/xml; charset=utf-8".toMediaType()), mapOf("Depth" to "0"), open = true) { HomeServer.mark(it.code, it.header("WWW-Authenticate"), it.header("Server")) }

    private fun find(url: HttpUrl, depth: Int): List<Entry>? = ask("PROPFIND", url, FIND.toRequestBody("application/xml; charset=utf-8".toMediaType()), mapOf("Depth" to "$depth")) { r ->
        when (r.code) {
            207 -> read(ServerCalls.text(r))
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
                val (sha, sum) = ServerCalls.keep("GET", r, path.last(), to)
                Got(sha, sum, r.headers.getDate("Last-Modified")?.time ?: 0L, r.header("ETag"))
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
        if (!move(own, path, now, over)) return false
        PartNotes.end(own)
        JLog.i(TAG, "WebDAV: ${path.last()} is there (${what.sum.length} bytes)")
        // Under its own name too. Another one there now came from another device since: the next look sees it.
        if (what.sum.length > SMALL) return entry(path)?.size.let { it == null || it == what.sum.length }
        return temp { f -> get(path, f) }?.sha == what.sha
    }

    override fun sweep() {
        // This device's: the one a save goes up under, the one a sign-in tries, and what it was called before.
        val id = part.substringBeforeLast('.')
        for (own in PartNotes.left().filter { it.size == 2 && it[0] == PARTS[0] && it[1].startsWith(id) })
            try { if (temp { f -> get(own, f) }?.let { remove(own, it) } != false) PartNotes.gone(own) } catch (e: PlaceBroken) { JLog.i(TAG, "WebDAV: $e") }
    }

    private fun move(from: List<String>, to: List<String>, over: Entry?, was: Got?): Boolean {
        val mark = over?.tag?.takeIf { it.startsWith("\"") }
        fun go(where: String, asks: Boolean) = ask("MOVE", at(from), headers = mapOf("Destination" to where, "Overwrite" to if (over == null) "F" else "T") +
            (if (asks && mark != null) mapOf("If" to "<${at(to)}> ([$mark])") else emptyMap())) { it.code }
        // A server behind another one can know itself by another address.
        fun go(asks: Boolean) = go(at(to).toString(), asks).let { if (it == 502) go(at(to).encodedPath, asks) else it }
        var code = go(asks = true)
        // Some servers only know locks there and refuse a mark that is right (rclone). One that changed stays as it is.
        if (code == 412 && mark != null && was != null && still(to, was) != null) code = go(asks = false)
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
            folder(PARTS)
            val to = PARTS + "$part.try"
            temp { f ->
                get(to, f)?.let { remove(to, it) }
                // Written twice: a save is mostly one that goes over another.
                fun write(b: ByteArray, over: Got?) = Got(FolderPlace.hex(MessageDigest.getInstance("SHA-256").digest(b)), SaveCheck.Sum.of(b), 0L).let { g -> f.writeBytes(b); g.takeIf { put(to, f, it, over) } }
                val first = write("Joey64".toByteArray(), null)
                if (first != null && write("Joey64 again".toByteArray(), first) != null && get(to, f)?.let { remove(to, it) } == true) Answer.Fine else Answer.CantWrite
            }
        } catch (e: PlaceDenied) { Answer.CantWrite } catch (e: PlaceBroken) { JLog.w(TAG, "WebDAV: $e"); Answer.CantWrite } catch (e: PlaceOffline) { JLog.w(TAG, "WebDAV: $e"); if (e.message?.endsWith(" 403") == true) Answer.CantWrite else Answer.Unreachable }
    }

    companion object {
        private const val TAG = "Joey64Sync"
        private const val OWN = "Joey64"
        private val PARTS = listOf("parts")
        private val BYTES = "application/octet-stream".toMediaType()
        private const val SMALL = 1L shl 20
        private const val FIND = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getetag/><d:getlastmodified/></d:prop></d:propfind>"""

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
                val there = try { HomeServer.number(u)?.let { listOf(it) } ?: place(u).calls.lookUp(u.host) } catch (e: IOException) { return Tried(Answer.Unreachable) }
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
        private fun read(bytes: ByteArray): List<Entry> {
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
