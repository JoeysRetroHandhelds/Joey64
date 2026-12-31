package com.joeysretro.joey64

import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * A plain ROM played from the player's own file: read whole into memory once, its file closed again, no copy in the cache.
 * Closed, since Android ends an app that holds a file open on a card that is taken out. The memory goes a while after the game
 * is up ([drop]: the core has its own copy); what asks for the ROM later (the second screen's page, a restart) reads the file.
 * [path] stands for it wherever a ROM's path does ([open], [length]). HeldRomTest.
 */
internal class HeldRom(private val memory: Memory, private val source: () -> InputStream?) {
    /** Memory outside the Java heap, which on small devices has no room for a 64 MB game. */
    interface Memory {
        /** [size] bytes under [id], null when there's no room. */
        fun hold(id: Int, size: Int): ByteBuffer?
        fun drop(id: Int)
    }

    private val id = ids.incrementAndGet()
    private var bytes: ByteBuffer? = null
    private var readers = 0
    private var dropped = false
    @Volatile private var size = 0L
    val path = "$PREFIX$id"

    init { all[path] = this }

    /** Reads all of [input], which has [size] bytes. False: no room, or it isn't that long, and nothing is held. */
    fun fill(input: InputStream, size: Long): Boolean {
        if (size !in 1..RomFiles.MAX_FILE) return false
        val into = memory.hold(id, size.toInt()) ?: return false
        var whole = false
        try {
            val block = ByteArray(BLOCK)
            while (true) {
                val n = input.read(block)
                if (n < 0) break
                if (n > into.remaining()) return false
                into.put(block, 0, n)
            }
            whole = !into.hasRemaining()
        } finally { if (!whole) memory.drop(id) }
        if (whole) synchronized(this) { bytes = into; this.size = size }
        return whole
    }

    /** From the memory while it is there, else from the file itself. */
    fun open(): InputStream {
        val b = synchronized(this) { bytes?.also { readers++ } } ?: return source() ?: throw FileNotFoundException("the ROM's file can't be opened")
        return Reading(b.duplicate().apply { rewind() })
    }

    fun length() = size

    /** The memory stays while [block] runs (the core loads the game from it). */
    fun <T> kept(block: () -> T): T {
        synchronized(this) { readers++ }
        try { return block() } finally { let() }
    }

    /** The memory goes, once nobody reads it. */
    fun drop() { synchronized(this) { dropped = true; free() } }

    /** [drop], and [path] stands for nothing any more. */
    fun forget() { all.remove(path); drop() }

    private fun let() { synchronized(this) { readers--; free() } }
    private fun free() { if (dropped && readers == 0 && bytes != null) { bytes = null; memory.drop(id) } }

    private inner class Reading(private val b: ByteBuffer) : InputStream() {
        private var open = true
        override fun read(): Int = if (b.hasRemaining()) b.get().toInt() and 0xff else -1
        override fun read(to: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val n = minOf(len, b.remaining())
            if (n == 0) return -1
            b.get(to, off, n)
            return n
        }
        override fun available() = b.remaining()
        override fun close() { if (open) { open = false; let() } }
    }

    companion object {
        /** The host knows it too (libretro_host.cpp loadGame). No file's path starts so. */
        const val PREFIX = "held:"
        private const val BLOCK = 256 * 1024
        private val ids = AtomicInteger()
        private val all = ConcurrentHashMap<String, HeldRom>()

        fun of(rom: String): HeldRom? = all[rom]
        fun isHeld(rom: String) = rom.startsWith(PREFIX)

        /** The ROM [rom] stands for: one of these, else the file with that path. */
        fun open(rom: String): InputStream = if (!isHeld(rom)) File(rom).inputStream() else of(rom)?.open() ?: throw FileNotFoundException(rom)
        fun length(rom: String): Long = if (!isHeld(rom)) File(rom).length() else of(rom)?.length() ?: 0L

        /** The host's memory. */
        val HOST = object : Memory {
            override fun hold(id: Int, size: Int) = NativeBridge.romHold(id, size)
            override fun drop(id: Int) = NativeBridge.romDrop(id)
        }
    }
}
