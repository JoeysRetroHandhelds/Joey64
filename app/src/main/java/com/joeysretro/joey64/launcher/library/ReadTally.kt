package com.joeysretro.joey64.launcher.library

import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * How many bytes of a scan's files are read, those being read now included, so one big file on a slow card moves the
 * bar too. [sizes]: each file's by its key. A file read a second time stands still until it gets past where it was.
 */
class ReadTally(private val sizes: Map<String, Long>) {
    /** 0 when a file's size isn't known: the files are counted then. */
    val total: Long = if (sizes.values.any { it <= 0 }) 0 else sizes.values.sum()
    private val kept = ConcurrentHashMap<String, Long>()
    private val live = ConcurrentHashMap<String, () -> Long>()

    /** [key] is being read; [soFar] says how many of its bytes are. */
    fun reading(key: String, soFar: () -> Long) {
        live.put(key, soFar)?.let { before -> keep(key, before()) }
    }

    fun counted(key: String, input: InputStream): InputStream {
        val n = AtomicLong()
        reading(key, n::get)
        return object : FilterInputStream(input) {
            override fun read(): Int = super.read().also { if (it >= 0) n.incrementAndGet() }
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) n.addAndGet(it.toLong()) }
            override fun skip(k: Long): Long = super.skip(k).also { n.addAndGet(it) }
        }
    }

    /** Done with [key], whether all of it was read or not. */
    fun finished(key: String) { keep(key, sizes[key] ?: 0); live.remove(key) }

    private fun keep(key: String, n: Long) { kept.merge(key, n, ::maxOf) }

    val done: Long get() = (live.keys + kept.keys).sumOf { k ->
        maxOf(kept[k] ?: 0, live[k]?.invoke() ?: 0).coerceAtMost(sizes[k] ?: 0)
    }
}
