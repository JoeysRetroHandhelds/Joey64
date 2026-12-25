package com.joeysretro.joey64.launcher.library

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/**
 * Known ROMs told from a small part of the file, for storage too slow to read every ROM whole (2026-12-24: 15 of 511
 * players' scans took 5 to 35 s a file, on cards that read 0.3 to 4 MB/s; a scan hashes every byte):
 *  - a plain file by its size and [BLOCKS] pieces of [BLOCK] bytes spread over it. A changed copy whose changes all lie
 *    between the pieces would pass for the original, so the scan reads such a file whole later ([LibraryScanner.checkQuick]);
 *  - a zip by the size and CRC-32 its directory gives for the ROM inside.
 * `assets/romprints.bin` (devtools/make-romprints.py) lists them: "JRP1", the count, then per ROM the first 8 bytes of
 * the pieces' MD5, the size, the CRC-32 (all big-endian) and the MD5, over the .z64-order bytes.
 */
class RomPrints private constructor(private val byPrint: Map<Long, Entry>, private val byCrc: Map<Long, Entry>) {
    private class Entry(val size: Long, val crc32: Long, val md5: String)

    val count get() = byCrc.size

    /** The ROM in [ch], or null when it isn't one of the known ones (it is then read whole). Doesn't close [ch]. */
    fun plain(ch: SeekableByteChannel): RomInfo? {
        val size = ch.size()
        if (!sampled(size)) return null
        val md5 = MessageDigest.getInstance("MD5")
        val buf = ByteBuffer.allocate(BLOCK)
        var order: RomByteOrder? = null
        var header: RomHeader? = null
        for (i in 0 until BLOCKS) {
            ch.position(offset(size, i))
            buf.clear()
            while (buf.hasRemaining()) if (ch.read(buf) < 0) return null
            val b = buf.array()
            val o = order ?: (RomByteOrder.of(b) ?: return null).also { order = it }
            o.toBigEndian(b, BLOCK)
            if (header == null) header = RomReader.parseHeader(b)
            md5.update(b)
        }
        val e = byPrint[ByteBuffer.wrap(md5.digest()).long]?.takeIf { it.size == size } ?: return null
        return info(e, header!!, order!!)
    }

    /** The one ROM in the zip [ch], or null: not a known one, more than one file in it, or a directory that can't be read. */
    fun zip(ch: SeekableByteChannel): RomInfo? = try {
        org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(ch).setIgnoreLocalFileHeader(true).get().use { zip ->
            val files = zip.entries.asSequence().filter { !it.isDirectory && !ArchiveReader.skip(it.name) }.toList()
            val z = files.singleOrNull()?.takeIf { zip.canReadEntryData(it) && !RomReader.isDiskName(it.name) }
            val e = z?.let { byCrc[crcKey(it.crc, it.size)] }
            val header = e?.let { zip.getInputStream(z).use(RomReader::readHeader) }
            // The CRC is of the entry as it is: only a .z64-order ROM can match
            if (header == null) null else info(e, header, RomByteOrder.BigEndian)
        }
    } catch (e: IOException) {
        null
    }

    private fun info(e: Entry, header: RomHeader, order: RomByteOrder) = RomInfo(header, order, e.size, e.md5, "%08X".format(e.crc32))

    companion object {
        const val BLOCKS = 16
        const val BLOCK = 32 * 1024
        private const val MAGIC = 0x4A525031   // "JRP1"

        fun sampled(size: Long) = size in (1L shl 20)..RomReader.MAX_HASHED && size % 4 == 0L

        /** Where piece [i] starts: the first at 0, the last at the end, the others on 4 KiB steps between. */
        fun offset(size: Long, i: Int): Long {
            val last = size - BLOCK
            return if (i == BLOCKS - 1) last else last * i / (BLOCKS - 1) and 4095L.inv()
        }

        private fun crcKey(crc: Long, size: Long) = (crc shl 32) or (size and 0xFFFFFFFFL)

        fun read(input: InputStream): RomPrints {
            val b = ByteBuffer.wrap(input.readBytes()).order(ByteOrder.BIG_ENDIAN)
            if (b.remaining() < 8 || b.int != MAGIC) throw IOException("not a romprints file")
            val n = b.int
            if (b.remaining() != n * 32) throw IOException("romprints: $n ROMs, ${b.remaining()} bytes")
            val byPrint = HashMap<Long, Entry>(n * 2)
            val byCrc = HashMap<Long, Entry>(n * 2)
            repeat(n) {
                val print = b.long
                val size = b.int.toLong() and 0xFFFFFFFFL
                val crc = b.int.toLong() and 0xFFFFFFFFL
                val md5 = ByteArray(16).also { m -> b.get(m) }.joinToString("") { "%02x".format(it) }
                val e = Entry(size, crc, md5)
                byPrint[print] = e
                byCrc[crcKey(crc, size)] = e
            }
            return RomPrints(byPrint, byCrc)
        }
    }
}

/**
 * How fast a scan's files come in, all of its reads together. [slow] once [AFTER_MS] of reading gave less than
 * [SLOW_BYTES_S] a second, and it stays so for the scan. [now]: milliseconds, not counting time the reads wait.
 * [limit]: bytes a second all reads together are held to, 0 = none (only debug builds set one).
 */
class ReadMeter(private val limit: Long = 0, private val now: () -> Long) {
    private val bytes = AtomicLong()
    private val start = AtomicLong(-1)
    @Volatile private var isSlow = false

    fun begin() { start.compareAndSet(-1, now()) }
    fun add(n: Long) {
        val b = bytes.addAndGet(n)
        if (limit > 0) (start.get() + b * 1000 / limit - now()).let { if (it > 0) Thread.sleep(it) }
    }

    val slow: Boolean get() {
        if (isSlow) return true
        val s = start.get()
        if (s < 0) return false
        val ms = now() - s
        if (ms >= AFTER_MS && bytes.get() * 1000 / ms < SLOW_BYTES_S) isSlow = true
        return isSlow
    }

    /** "12.3 MB in 4.1 s". */
    fun label(): String = "%.1f MB in %.1f s".format(java.util.Locale.ROOT, bytes.get() / 1048576.0, (now() - maxOf(0, start.get())) / 1000.0)

    /** [input] counted; with [giveUp], a read throws [SlowRead] once the storage is found slow, and with [stop] [Stopped] before it reads. */
    fun counted(input: InputStream, stop: (() -> Boolean)? = null, giveUp: () -> Boolean = { false }): InputStream = object : java.io.FilterInputStream(input) {
        override fun read(): Int { check(); return super.read().also { if (it >= 0) got(1) } }
        override fun read(b: ByteArray, off: Int, len: Int): Int { check(); return super.read(b, off, len).also { if (it > 0) got(it.toLong()) } }
        private fun check() { if (stop?.invoke() == true) throw Stopped() }
        private fun got(n: Long) { add(n); if (slow && giveUp()) throw SlowRead() }
    }

    /** A whole read given up: the storage is slow and the file may be known from its pieces ([RomPrints]). */
    class SlowRead : IOException("slow storage")

    /** A read stopped for something that needs the storage more. */
    class Stopped : IOException("stopped")

    companion object {
        const val AFTER_MS = 3_000L
        const val SLOW_BYTES_S = 10L * 1024 * 1024
    }
}
