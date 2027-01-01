package com.joeysretro.joey64.sync

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Base64
import java.util.TreeMap

/** A small WebDAV server in memory that can go wrong at any request. Paths are decoded, without a slash at the end. */
internal class FakeDav(private val user: String = "sam", var password: String = "app pass", private val at: String = "127.0.0.1", tls: javax.net.ssl.SSLContext? = null) : Closeable {
    enum class Cut { Before, After, HalfBody, HalfAnswer }
    val files = TreeMap<String, ByteArray>(); val folders = sortedSetOf("/dav")
    private val marks = HashMap<String, Int>(); private var mark = 0
    /** The request (from 0) at which the connection goes, and how; it stays gone after it until [back]. */
    @Volatile var cutAt = -1; @Volatile var cut = Cut.Before; @Volatile var count = 0; @Volatile var gone = false
    /** Answers every request of a kind with this. */
    val say = HashMap<String, Int>()
    /** A server that knows neither marks nor conditions. */
    var plain = false; var foreign = false
    /** Takes requests and never answers. */
    @Volatile var hangs = false
    var before: (String, String) -> Unit = { _, _ -> }
    val log = ArrayList<String>()
    /** Its program and what it calls its sign-in, in every refusal. */
    @Volatile var realm = "nas"
    /** The sign-ins that came in, by how each request had one. */
    val signed = java.util.Collections.synchronizedList(ArrayList<Boolean>()); val hosts = java.util.Collections.synchronizedSet(HashSet<String>())
    private val server: ServerSocket = (tls?.serverSocketFactory ?: javax.net.ServerSocketFactory.getDefault()).createServerSocket(0, 50, InetAddress.getByName(at))
    private val kind = if (tls == null) "http" else "https"
    val port get() = server.localPort
    val url get() = "$kind://$at:${server.localPort}/dav/"
    private val thread = Thread { while (!server.isClosed) try { val s = server.accept(); Thread { s.use { try { serve(it) } catch (_: Exception) { } } }.start() } catch (_: Exception) { } }.apply { isDaemon = true; start() }
    fun back() { gone = false; cutAt = -1; count = 0 }
    override fun close() { server.close() }

    private fun line(i: InputStream): String? { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0) return null; if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
    private fun path(s: String) = URLDecoder.decode(s.substringAfter("://").let { if (s.contains("://")) "/" + it.substringAfter('/') else s }.replace("+", "%2B"), "UTF-8").trimEnd('/')

    private fun serve(s: Socket) {
        val i = BufferedInputStream(s.getInputStream()); val o = s.getOutputStream()
        while (true) {
            val first = (line(i) ?: return).split(' '); val h = HashMap<String, String>()
            while (true) { val l = line(i) ?: return; if (l.isEmpty()) break; h[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim() }
            val n = synchronized(this) { if (gone) return; count++ }
            val here = n == cutAt
            if (here) { gone = true; if (cut == Cut.Before) return }
            signed += "authorization" in h; h["host"]?.let { hosts += it }
            val length = h["content-length"]?.toInt() ?: 0
            if (here && cut == Cut.HalfBody) { i.readNBytes(length / 2); return }
            val body = i.readNBytes(length)
            synchronized(this) { log += first[0] + " " + path(first[1]) }
            before(first[0], path(first[1]))
            while (hangs) Thread.sleep(20)
            val (code, answer, more) = synchronized(this) { act(first[0], path(first[1]), h, body) }
            if (here && cut == Cut.After) return
            write(o, code, answer, more, half = here && cut == Cut.HalfAnswer)
            if (here) return
        }
    }
    private fun write(o: OutputStream, code: Int, body: ByteArray, more: String, half: Boolean) {
        o.write("HTTP/1.1 $code X\r\nContent-Length: ${body.size}\r\n$more\r\n".toByteArray())
        o.write(if (half) body.copyOf(body.size / 2) else body); o.flush()
    }
    private fun tag(p: String) = "\"${marks[p]}\""
    fun set(p: String, b: ByteArray) { files[p] = b; marks[p] = ++mark }

    private fun act(m: String, p: String, h: Map<String, String>, body: ByteArray): Triple<Int, ByteArray, String> {
        fun r(c: Int) = Triple(c, ByteArray(0), "")
        if (h["authorization"] != "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())) return Triple(401, ByteArray(0), "WWW-Authenticate: Basic realm=\"$realm\"\r\nServer: dav/1.2\r\n")
        say[m]?.let { return r(it) }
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
