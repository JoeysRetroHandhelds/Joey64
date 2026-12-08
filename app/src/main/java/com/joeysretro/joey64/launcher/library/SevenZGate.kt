package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.JLog
import java.io.IOException
import java.util.concurrent.Semaphore

/**
 * How many 7z files the scan unpacks at once. Each open 7z holds its LZMA dictionary (Commons Compress, in the Java heap:
 * 32 MB for 7-Zip's normal level, 64 MB for ultra), so six at a time on a 192 MB heap ran out of memory, and the
 * OutOfMemoryError stopped the whole scan, which began again at every resume and never ended (Retroid Pocket 2S, 1356
 * 7z files, "4 hours or more", Share logs 2026-12-07). One decode per [PER_DECODE] of heap past [HELD_BACK], 1 to 6.
 * A file that still runs out of memory is read again alone, holding every permit; if that fails too it counts as
 * failed (tried again by the next scan) and the scan goes on.
 */
object SevenZGate {
    private const val TAG = "Joey64Library"
    private const val MB = 1024L * 1024
    /** Kept for the rest of the launcher (covers, lists, Compose). */
    private const val HELD_BACK = 64 * MB
    /** A 64 MB dictionary plus Commons Compress's buffers and room for the heap to place it. */
    private const val PER_DECODE = 96 * MB

    val permits: Int = permitsFor(Runtime.getRuntime().maxMemory())
    private val gate = Semaphore(permits, true)

    fun permitsFor(maxHeap: Long): Int = ((maxHeap - HELD_BACK) / PER_DECODE).toInt().coerceIn(1, 6)

    /** [read] under the gate; out of memory, once more alone; out of memory again: an IOException for that file. */
    fun <T> run(name: String, read: () -> T): T {
        gate.acquire()
        try {
            return read()
        } catch (e: OutOfMemoryError) {
            JLog.w(TAG, "$name: out of memory unpacking it ($permits at a time), trying it alone")
        } finally {
            gate.release()
        }
        gate.acquire(permits)
        try {
            return read()
        } catch (e: OutOfMemoryError) {
            throw IOException("not enough memory to unpack it (heap ${Runtime.getRuntime().maxMemory() / MB} MB)")
        } finally {
            gate.release(permits)
        }
    }
}
