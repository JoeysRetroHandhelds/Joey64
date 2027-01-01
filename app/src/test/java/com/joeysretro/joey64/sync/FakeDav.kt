package com.joeysretro.joey64.sync

import java.net.URLDecoder
import java.util.Base64
import java.util.TreeMap

/** A small WebDAV server in memory that can go wrong at any request. Paths are decoded, without a slash at the end. */
internal class FakeDav(private val user: String = "sam", var password: String = "app pass", at: String = "127.0.0.1", tls: javax.net.ssl.SSLContext? = null) : FakeServer(at, tls) {
    val files = TreeMap<String, ByteArray>(); val folders = sortedSetOf("/dav")
    private val marks = HashMap<String, Int>(); private var mark = 0
    /** Answers every request of a kind with this. */
    val say = HashMap<String, Int>()
    /** A server that knows neither marks nor conditions. */
    var plain = false; var foreign = false
    /** Nextcloud 30: no file that ends in .part or .filepart, with this answer. */
    var noPart = 0
    /** Go's WebDAV (rclone): only locks are known in an If, so one with a mark is refused, also a right one. */
    var onlyLocks = false
    /** Answers a request for one file with this. */
    var sayAt: (String, String) -> Int? = { _, _ -> null }
    /** Where the request at hand moves its file to. */
    @Volatile var to = ""
    /** Its program and what it calls its sign-in, in every refusal. */
    @Volatile var realm = "nas"
    val url get() = "$scheme://$at:$port/dav/"
    override fun name(target: String) = path(target)
    private fun path(s: String) = URLDecoder.decode(s.substringAfter("://").let { if (s.contains("://")) "/" + it.substringAfter('/') else s }.replace("+", "%2B"), "UTF-8").trimEnd('/')

    private fun tag(p: String) = "\"${marks[p]}\""
    fun set(p: String, b: ByteArray) { files[p] = b; marks[p] = ++mark }

    override fun act(m: String, target: String, h: Map<String, String>, body: ByteArray): Triple<Int, ByteArray, String> {
        val p = path(target)
        fun r(c: Int) = Triple(c, ByteArray(0), "")
        if (h["authorization"] != "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())) return Triple(401, ByteArray(0), "WWW-Authenticate: Basic realm=\"$realm\"\r\nServer: dav/1.2\r\n")
        say[m]?.let { return r(it) }
        to = h["destination"]?.let { path(it) }.orEmpty()
        sayAt(m, p)?.let { return r(it) }
        if (noPart != 0 && (if (m == "MOVE") path(h["destination"]!!) else p).let { it.endsWith(".part") || it.endsWith(".filepart") } && m in setOf("PUT", "MOVE")) return r(noPart)
        if (onlyLocks && "if" in h) return r(412)
        val parent = p.substringBeforeLast('/')
        when (m) {
            "PROPFIND" -> {
                if (p !in files && p !in folders) return r(404)
                val all = listOf(p) + if (h["depth"] == "1") (files.keys + folders).filter { it.substringBeforeLast('/') == p } else emptyList()
                fun enc(x: String) = x.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                val x = all.joinToString("") { f -> "<D:response><D:href>${enc(f)}${if (f in folders) "/" else ""}</D:href><D:propstat><D:prop>" +
                    (if (f in folders) "<D:resourcetype><D:collection/></D:resourcetype>" else "<D:resourcetype/><D:getcontentlength>${files[f]!!.size}</D:getcontentlength>" + if (plain) "" else "<D:getetag>${tag(f)}</D:getetag>") +
                    "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat><D:propstat><D:prop><D:getetag/></D:prop><D:status>HTTP/1.1 404 Not Found</D:status></D:propstat></D:response>" }
                return Triple(207, "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\">$x</D:multistatus>".toByteArray(), "Content-Type: application/xml\r\n")
            }
            "GET" -> return files[p]?.let { Triple(200, it, if (plain) "" else "ETag: ${tag(p)}\r\n") } ?: r(404)
            "MKCOL" -> return if (p in folders) r(405) else if (parent !in folders) r(409) else { folders += p; r(201) }
            "PUT" -> return if (parent !in folders) r(409) else { set(p, body); r(201) }
            "DELETE" -> return if (p !in files) r(404) else if (!plain && h["if-match"]?.let { it != tag(p) } == true) r(412) else { files.remove(p); r(204) }
            "MOVE" -> {
                val whole = h["destination"]!!
                if (foreign && "://" in whole) return r(502)
                val to = path(whole)
                if (p !in files) return r(404)
                if (to.substringBeforeLast('/') !in folders) return r(409)
                if (to in files && h["overwrite"] == "F") return r(412)
                if (!plain && h["if"]?.let { "([${tag(to)}])" !in it } == true) return r(412)
                val had = to in files
                set(to, files.remove(p)!!); return r(if (had) 204 else 201)
            }
        }
        return r(405)
    }
}
