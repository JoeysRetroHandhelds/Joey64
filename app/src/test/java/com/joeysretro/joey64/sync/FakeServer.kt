package com.joeysretro.joey64.sync

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** A small server in memory that can go wrong at any request. */
internal abstract class FakeServer(protected val at: String = "127.0.0.1", tls: javax.net.ssl.SSLContext? = null) : Closeable {
    enum class Cut { Before, After, HalfBody, HalfAnswer }
    /** The request (from 0) at which the connection goes, and how; it stays gone after it until [back]. */
    @Volatile var cutAt = -1; @Volatile var cut = Cut.Before; @Volatile var count = 0; @Volatile var gone = false
    /** Takes requests and never answers. */
    @Volatile var hangs = false
    var before: (String, String) -> Unit = { _, _ -> }
    val log = ArrayList<String>()
    /** The sign-ins that came in, by how each request had one. */
    val signed = java.util.Collections.synchronizedList(ArrayList<Boolean>()); val hosts = java.util.Collections.synchronizedSet(HashSet<String>())
    /** A request's address, as the log has it. */
    protected open fun name(target: String) = target.substringBefore('?')
    /** The answer: its code, its body, and header lines. */
    protected abstract fun act(m: String, target: String, h: Map<String, String>, body: ByteArray): Triple<Int, ByteArray, String>
    private val server: ServerSocket = (tls?.serverSocketFactory ?: javax.net.ServerSocketFactory.getDefault()).createServerSocket(0, 50, InetAddress.getByName(at))
    protected val scheme = if (tls == null) "http" else "https"
    val port get() = server.localPort
    private val thread = Thread { while (!server.isClosed) try { val s = server.accept(); Thread { s.use { try { serve(it) } catch (_: Exception) { } } }.start() } catch (_: Exception) { } }.apply { isDaemon = true; start() }
    fun back() { gone = false; cutAt = -1; count = 0 }
    override fun close() { server.close() }

    private fun line(i: InputStream): String? { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0) return null; if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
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
            synchronized(this) { log += first[0] + " " + name(first[1]) }
            before(first[0], name(first[1]))
            while (hangs) Thread.sleep(20)
            val (code, answer, more) = synchronized(this) { act(first[0], first[1], h, body) }
            if (here && cut == Cut.After) return
            write(o, code, answer, more, half = here && cut == Cut.HalfAnswer)
            if (here) return
        }
    }
    private fun write(o: OutputStream, code: Int, body: ByteArray, more: String, half: Boolean) {
        o.write("HTTP/1.1 $code X\r\nContent-Length: ${body.size}\r\n$more\r\n".toByteArray())
        o.write(if (half) body.copyOf(body.size / 2) else body); o.flush()
    }
}
