package com.joeysretro.joey64.launcher.library

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.Semaphore

/**
 * 7z files read by 7-Zip's own C decoder (`sevenz_jni.c`, LZMA SDK 26.06, public domain; 2026-12-07): a few times
 * faster than Commons Compress's Java one, and its dictionary and the unpacked ROM stay out of the Java heap, so
 * the 192 MB launcher heap that six Java decodes ran out of (Retroid Pocket 2S, 1356 7z files, "4 hours or more")
 * no longer limits it. [read] says [Outcome.Unavailable] when it can't read a file (no library, encryption, an
 * unknown method, a solid block over 160 MB); the caller then reads it with the Java reader as before.
 */
object NativeSevenZ {
    private const val TAG = "Joey64Library"
    private const val MB = 1024L * 1024
    /** A decode's native memory at most: a 64 MB dictionary, a 64 MB ROM, and room. */
    private const val PER_DECODE = 256 * MB

    private val loaded: Boolean = try {
        System.loadLibrary("joey64sevenz"); true
    } catch (e: Throwable) {   // UnsatisfiedLinkError: a build without it
        JLog.w(TAG, "native 7z reader not there, 7z files go through Commons Compress: $e"); false
    }

    /** Decodes at once, from the memory free when the launcher started: 1 to 6. */
    val permits: Int = if (!loaded) 1 else permitsFor(memAvailable())
    private val gate = Semaphore(permits, true)

    fun permitsFor(available: Long): Int = (available / PER_DECODE).toInt().coerceIn(1, 6)

    private fun memAvailable(): Long = try {
        File("/proc/meminfo").useLines { lines ->
            lines.first { it.startsWith("MemAvailable:") }.split(Regex("\\s+"))[1].toLong() * 1024
        }
    } catch (e: Exception) { 0L }

    sealed class Outcome<out T> {
        data class Read<T>(val value: T?) : Outcome<T>()   // value null: no entry was taken
        data class Unavailable(val why: String) : Outcome<Nothing>()
    }

    /**
     * Offers each file in the 7z at [uri] to [take], as [ArchiveReader.firstIn7z] does, until it returns non-null.
     * Throws what opening the file throws (a grant gone, a card out), like the Java path.
     */
    fun <T : Any> read(resolver: ContentResolver, uri: Uri, /** Given what says how many bytes are read. */ reading: ((() -> Long) -> Unit)? = null, take: (String, InputStream) -> T?): Outcome<T> =
        decode({ resolver.openFileDescriptor(uri, "r") ?: throw java.io.IOException("no descriptor") }, take, reading)

    /** Launch already holds a bounded, seekable copy in the private game cache. */
    internal fun <T : Any> read(file: File, take: (String, InputStream) -> T?): Outcome<T> =
        decode({ ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }, take)

    private fun <T : Any> decode(descriptor: () -> ParcelFileDescriptor,
                                 take: (String, InputStream) -> T?, reading: ((() -> Long) -> Unit)? = null): Outcome<T> {
        if (!loaded) return Outcome.Unavailable("no library")
        gate.acquire()
        try {
            descriptor().use {
                val got = reading?.let { ByteBuffer.allocateDirect(8).order(java.nio.ByteOrder.nativeOrder()) }
                if (got != null) reading { got.getLong(0) }
                val h = open(it.fd, got)
                if (h == 0L) return Outcome.Unavailable("can't open it as a 7z")
                try {
                    val why = IntArray(1)
                    for (i in 0 until count(h)) {
                        val name = name(h, i) ?: continue
                        if (ArchiveReader.skip(name)) continue
                        val buf = extract(h, i, why) ?: return Outcome.Unavailable("entry $i: error ${why[0]}")
                        val taken = take(name, ByteBufferInput(buf))
                        if (taken != null) return Outcome.Read(taken)
                    }
                    return Outcome.Read(null)
                } finally {
                    close(h)
                }
            }
        } finally {
            gate.release()
        }
    }

    /** A direct buffer read as a stream; only good until the archive is closed. */
    private class ByteBufferInput(private val b: ByteBuffer) : InputStream() {
        override fun read(): Int = if (b.hasRemaining()) b.get().toInt() and 0xff else -1
        override fun read(dst: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!b.hasRemaining()) return -1
            val n = minOf(len, b.remaining())
            b.get(dst, off, n)
            return n
        }
        override fun skip(n: Long): Long {
            val k = minOf(n, b.remaining().toLong()).coerceAtLeast(0).toInt()
            b.position(b.position() + k)
            return k.toLong()
        }
        override fun available(): Int = b.remaining()
    }

    @JvmStatic private external fun open(fd: Int, got: ByteBuffer?): Long
    @JvmStatic private external fun count(h: Long): Int
    @JvmStatic private external fun name(h: Long, i: Int): String?
    @JvmStatic private external fun extract(h: Long, i: Int, why: IntArray): ByteBuffer?
    @JvmStatic private external fun close(h: Long)
}
