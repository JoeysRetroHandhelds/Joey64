package com.joeysretro.joey64.patch

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.Adler32
import java.util.zip.CRC32
import org.tukaani.xz.LZMA2InputStream

/** The patch can't be used: damaged, a kind this reader doesn't know, or not made for the ROM it was tried on. */
class PatchException(message: String, /** Made for another ROM (or another byte order of it): the next one may fit. */ val wrongBase: Boolean = false) : IOException(message)

/**
 * ROM patches, applied to a copy of the game they were made for: BPS, IPS and xdelta (VCDIFF, RFC 3284, with xdelta3's
 * checksums and its LZMA second compression; its DJW and FGK ones are refused). Files are mapped, so neither the ROM nor
 * the result sits on the heap. BPS and xdelta say whether the ROM is the right one; an IPS can't.
 */
object RomPatch {
    enum class Kind { BPS, IPS, XDELTA }

    fun kindOf(name: String): Kind? = if (name.startsWith(".")) null else when (name.substringAfterLast('.', "").lowercase()) {
        "bps" -> Kind.BPS
        "ips" -> Kind.IPS
        "xdelta" -> Kind.XDELTA
        else -> null
    }

    /** The biggest result written, as a game file handed over ([com.joeysretro.joey64.RomFiles.MAX_FILE]). */
    private const val MAX_OUT = com.joeysretro.joey64.RomFiles.MAX_FILE

    // Far past what the tools write, so a made-up patch can't take the memory or the time of a scan.
    /** xdelta3's smallest window is 16 KB: [MAX_OUT] in twice as many. */
    private const val MAX_WINDOWS = 16384
    /** The names in an xdelta's header. */
    private const val MAX_HEADER = 64 * 1024
    /** One packed section, unpacked on the heap (xdelta3's windows are 8 MB unless asked otherwise), and a packed section's dictionary. */
    private const val MAX_SECTION = 64 * 1024 * 1024
    private const val CHECK_EVERY = 0xfff

    /**
     * What a patch says of the ROM it is for. [crc32] and [size]: a BPS. [source]: the file name in an xdelta's header.
     * [checked]: the patch itself tells its own ROM from another (a BPS; an xdelta that keeps a checksum of every window
     * it takes from the ROM).
     */
    data class About(val kind: Kind, val crc32: Long? = null, val size: Long? = null, val source: String? = null, val checked: Boolean = kind == Kind.BPS)

    /** [patch] read for [About]; [PatchException] when it isn't one. */
    fun about(kind: Kind, patch: File): About = map(patch).let { p ->
        when (kind) {
            Kind.BPS -> bpsHead(p).let { About(kind, it.sourceCrc, it.sourceSize) }
            Kind.IPS -> { if (p.remaining() < 8 || ascii(p, 5) != "PATCH") bad("not an IPS"); About(kind) }
            Kind.XDELTA -> Vcdiff(p).let { About(kind, source = it.source, checked = it.checked()) }
        }
    }

    /**
     * Writes [base] with [patch] applied to [out]. [PatchException.wrongBase] when the patch's own check says it is for
     * another ROM. When this throws, [out] is deleted. [check] may throw to give up (a start the player left).
     */
    fun apply(kind: Kind, patch: File, base: File, out: File, check: () -> Unit = {}) {
        var done = false
        try {
            val p = map(patch); val b = map(base)
            RandomAccessFile(out, "rw").use { f ->
                f.setLength(0)
                when (kind) {
                    Kind.BPS -> bps(p, b, f, check)
                    Kind.IPS -> ips(p, b, f, check)
                    Kind.XDELTA -> Vcdiff(p).apply(b, f, check)
                }
            }
            done = true
        } catch (e: RuntimeException) {   // reads past an end: BufferUnderflow, IndexOutOfBounds, IllegalArgument
            throw PatchException("damaged: ${e.javaClass.simpleName}")
        } catch (e: OutOfMemoryError) {
            throw PatchException("too big to unpack")
        } finally { if (!done) out.delete() }
    }

    private fun bad(why: String): Nothing = throw PatchException(why)

    internal fun map(f: File): ByteBuffer = RandomAccessFile(f, "r").use { r ->
        if (r.length() > MAX_OUT) bad("too big") else r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())
    }

    /**
     * The result's file, mapped. Its [size] bytes are written first: a file only made longer has no room of its own yet,
     * and storage that fills up while a mapping is written ends the app instead of failing the write.
     */
    private fun target(f: RandomAccessFile, size: Long, check: () -> Unit): ByteBuffer {
        if (size <= 0 || size > MAX_OUT) bad("result of $size bytes")
        val zeros = ByteArray(256 * 1024)
        var left = size
        while (left > 0) { check(); val n = minOf(left, zeros.size.toLong()).toInt(); f.write(zeros, 0, n); left -= n }
        return f.channel.map(FileChannel.MapMode.READ_WRITE, 0, size)
    }

    private fun ascii(p: ByteBuffer, n: Int) = String(CharArray(n) { (p.get(it).toInt() and 0xff).toChar() })

    /** [n] bytes of [from] at [at] put to [to] where it stands. */
    private fun put(to: ByteBuffer, from: ByteBuffer, at: Long, n: Long) {
        if (at < 0 || n < 0 || at + n > from.capacity()) bad("a copy outside the file")
        val s = from.duplicate()
        s.limit((at + n).toInt()); s.position(at.toInt())
        to.put(s)
    }

    /** [n] bytes of [buf] from [at] again where it stands; the two may overlap, which repeats them. */
    private fun again(buf: ByteBuffer, at: Long, n: Long) {
        val pos = buf.position()
        if (at < 0 || at >= pos || n < 0) bad("a copy from what isn't written yet")
        val gap = pos - at.toInt()
        if (gap >= n) return put(buf, buf, at, n)
        var from = at.toInt()
        for (i in 0 until n) buf.put(buf.get(from++))
    }

    private fun crc(b: ByteBuffer, upTo: Int = b.capacity()): Long =
        CRC32().also { c -> c.update(b.duplicate().apply { position(0); limit(upTo) }) }.value

    // ---- BPS (byuu's format 1)

    private class BpsHead(val sourceSize: Long, val targetSize: Long, val sourceCrc: Long, val targetCrc: Long, val start: Int, val end: Int)

    private fun bpsNumber(p: ByteBuffer): Long {
        var data = 0L; var shift = 1L
        repeat(9) {
            val x = p.get().toLong() and 0xff
            data += (x and 0x7f) * shift
            if (x and 0x80 != 0L) return data
            shift = shift shl 7
            data += shift
        }
        bad("a number too long")
    }

    private fun bpsHead(file: ByteBuffer): BpsHead {
        val p = file.duplicate()
        if (p.capacity() < 19 || ascii(p, 4) != "BPS1") bad("not a BPS")
        p.position(4)
        val source = bpsNumber(p); val target = bpsNumber(p); val note = bpsNumber(p)
        val end = p.capacity() - 12
        if (note > end - p.position()) bad("cut off")
        val tail = file.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        fun u32(at: Int) = tail.getInt(at).toLong() and 0xffffffffL
        return BpsHead(source, target, u32(end), u32(end + 4), p.position() + note.toInt(), end).also {
            if (crc(file, end + 8) != u32(end + 8)) bad("damaged: its own checksum is wrong")
        }
    }

    private fun bps(patch: ByteBuffer, base: ByteBuffer, f: RandomAccessFile, check: () -> Unit) {
        val h = bpsHead(patch)
        if (h.sourceSize != base.capacity().toLong() || h.sourceCrc != crc(base)) throw PatchException("made for another ROM", wrongBase = true)
        val p = patch.duplicate().apply { position(h.start); limit(h.end) }
        val t = target(f, h.targetSize, check)
        var fromSource = 0L; var fromTarget = 0L; var n = 0
        fun signed(): Long = bpsNumber(p).let { if (it and 1 != 0L) -(it shr 1) else it shr 1 }
        while (p.hasRemaining()) {
            if (n++ and CHECK_EVERY == 0) check()
            val x = bpsNumber(p)
            val len = (x shr 2) + 1
            when ((x and 3).toInt()) {
                0 -> put(t, base, t.position().toLong(), len)
                1 -> { put(t, p, p.position().toLong(), len); p.position(p.position() + len.toInt()) }
                2 -> { fromSource += signed(); put(t, base, fromSource, len); fromSource += len }
                else -> { fromTarget += signed(); again(t, fromTarget, len); fromTarget += len }
            }
        }
        if (t.hasRemaining() || crc(t) != h.targetCrc) bad("the result's checksum is wrong")
    }

    // ---- IPS, with run-length records and the three-byte length some tools write after "EOF"

    private fun ips(patch: ByteBuffer, base: ByteBuffer, f: RandomAccessFile, check: () -> Unit) {
        if (patch.capacity() < 8 || ascii(patch, 5) != "PATCH") bad("not an IPS")
        fun u8(at: Int) = patch.get(at).toInt() and 0xff
        fun u16(at: Int) = (u8(at) shl 8) or u8(at + 1)
        fun u24(at: Int) = (u16(at) shl 8) or u8(at + 2)
        val end = patch.capacity()
        // Once for the size, once to write
        fun walk(each: (at: Int, len: Int, data: Int, run: Boolean) -> Unit): Int {
            var i = 5; var n = 0
            while (true) {
                if (n++ and CHECK_EVERY == 0) check()
                if (i + 3 > end) bad("cut off")
                val at = u24(i)
                // "EOF" is also an offset; it ends the file only as its last three bytes, or before a length
                if (at == 0x454f46 && (i + 3 == end || i + 6 == end)) return i + 3
                val len = u16(i + 3)
                if (len == 0) { each(at, u16(i + 5), i + 7, true); i += 8 }
                else { if (i + 5 + len > end) bad("cut off"); each(at, len, i + 5, false); i += 5 + len }
            }
        }
        var size = base.capacity()
        val tail = walk { at, len, _, _ -> size = maxOf(size, at + len) }
        if (tail + 3 == end) u24(tail).let { cut -> if (cut in 1 until size) size = cut }
        val t = target(f, size.toLong(), check)
        put(t, base, 0, minOf(size, base.capacity()).toLong())
        walk { at, len, data, run ->
            val n = minOf(len, size - at)   // the rest is past the length the patch cuts it to
            if (n > 0) {
                t.position(at)
                if (run) { val v = patch.get(data); repeat(n) { t.put(v) } } else put(t, patch, data.toLong(), n.toLong())
            }
        }
    }

    // ---- VCDIFF, as xdelta3 writes it

    private class Vcdiff(private val p: ByteBuffer) {
        /** The name of the file the patch was made from, when xdelta3 kept it. */
        val source: String?
        private val lzma: Boolean
        private val start: Int

        init {
            if (p.capacity() < 5 || u8(0) != 0xd6 || u8(1) != 0xc3 || u8(2) != 0xc4) bad("not an xdelta (VCDIFF) file")
            if (u8(3) != 0) bad("a VCDIFF of another version")
            val flags = u8(4)
            if (flags and 7 != flags) bad("a VCDIFF with unknown flags")
            val c = p.duplicate().apply { position(5) }
            val second = if (flags and 1 != 0) c.get().toInt() and 0xff else 0
            if (second != 0 && second != 2) bad("second compression $second (only LZMA is read)")
            if (flags and 2 != 0) bad("its own code table")
            lzma = second == 2
            // "output//source/": the names, and what each was compressed with
            source = if (flags and 4 == 0) null else {
                val n = number(c)
                if (n > c.remaining()) bad("cut off")
                if (n > MAX_HEADER) bad("a header of $n bytes")
                val b = ByteArray(n.toInt()).also { c.get(it) }
                String(b, Charsets.UTF_8).split("//").getOrNull(1)?.removeSuffix("/")?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }
            }
            start = c.position()
        }

        private fun u8(at: Int) = p.get(at).toInt() and 0xff

        private fun number(c: ByteBuffer): Long {
            var v = 0L
            repeat(9) {
                val x = c.get().toLong()
                v = (v shl 7) or (x and 0x7f)
                if (x and 0x80 == 0L) return v
            }
            bad("a number too long")
        }

        private class Window(val from: Int, val segment: Long, val segmentAt: Long, val size: Long, val adler: Long?, val sections: Array<Section>, val next: Int)
        /** One of a window's data, instructions and addresses: its bytes in the patch, or packed ([plain] bytes once unpacked). */
        private class Section(val at: Int, val len: Int, val packed: Boolean, val plain: Int)

        private fun window(at: Int): Window {
            val c = p.duplicate().apply { position(at) }
            val flags = c.get().toInt() and 0xff
            if (flags and 7 != flags || flags and 3 == 3) bad("a window with unknown flags")
            val copies = flags and 3 != 0
            val segment = if (copies) number(c) else 0
            val segmentAt = if (copies) number(c) else 0
            val length = number(c)
            val next = c.position() + length
            if (next > p.capacity()) bad("cut off")
            val size = number(c)
            if (size > MAX_OUT) bad("a window of $size bytes")
            val packed = c.get().toInt() and 0xff
            if (packed and 7 != packed || (packed != 0 && !lzma)) bad("packed sections without a way to unpack them")
            val lens = LongArray(3) { number(c) }
            val adler = if (flags and 4 != 0) c.getInt().toLong() and 0xffffffffL else null
            if (c.position() + lens.sum() != next) bad("sections that don't fill their window")
            var s = c.position()
            val sections = Array(3) { i ->
                val end = s + lens[i].toInt()
                val isPacked = packed and (1 shl i) != 0
                if (!isPacked) Section(s, lens[i].toInt(), false, lens[i].toInt()).also { s = end }
                else {
                    val d = p.duplicate().apply { position(s) }
                    val plain = number(d)
                    if (plain > MAX_SECTION || d.position() > end) bad("a section of $plain bytes")
                    Section(d.position(), end - d.position(), true, plain.toInt()).also { s = end }
                }
            }
            return Window(flags and 3, segment, segmentAt, size, adler, sections, next.toInt())
        }

        private fun windows(): List<Window> {
            val l = ArrayList<Window>()
            var at = start
            while (at < p.capacity()) { if (l.size == MAX_WINDOWS) bad("over $MAX_WINDOWS windows"); l += window(at).also { at = it.next } }
            return l
        }

        /** Every window that takes from the ROM has a checksum of what it makes. */
        fun checked(): Boolean = windows().filter { it.from == 1 }.let { l -> l.isNotEmpty() && l.all { it.adler != null } }

        fun apply(base: ByteBuffer, f: RandomAccessFile, check: () -> Unit) {
            val windows = windows()
            // A ROM this patch reads past the end of isn't its own
            if (windows.any { it.from == 1 && it.segmentAt + it.segment > base.capacity() }) throw PatchException("made for another ROM", wrongBase = true)
            val t = target(f, windows.sumOf { it.size }, check)
            // Each section kind is one LZMA stream through all windows. Its window needs no more memory than it unpacks.
            val unpackers = Array(3) { i -> windows.sumOf { w -> if (w.sections[i].packed) w.sections[i].plain.toLong() else 0L }.let { if (it > 2 * MAX_OUT) bad("sections of $it bytes"); if (it > 0) Unpacker(it) else null } }
            for (w in windows) {
                check()
                val s = Array(3) { i -> w.sections[i].let { x ->
                    if (x.packed) ByteBuffer.wrap(unpackers[i]!!.next(p, x.at, x.len, x.plain)) else (p.duplicate().apply { position(x.at); limit(x.at + x.len) }).slice() } }
                val begin = t.position()
                try { decode(w, base, t, s[0], s[1], s[2]) }
                catch (e: Exception) { if (w.adler != null && w.from == 1) throw PatchException("made for another ROM", wrongBase = true); throw e }
                val got = Adler32().also { a -> a.update(t.duplicate().apply { limit(t.position()); position(begin) }) }.value
                if (w.adler != null && got != w.adler) throw PatchException("made for another ROM", wrongBase = w.from == 1)
            }
        }

        private fun decode(w: Window, base: ByteBuffer, t: ByteBuffer, data: ByteBuffer, inst: ByteBuffer, addr: ByteBuffer) {
            val begin = t.position()
            val end = begin + w.size
            val near = LongArray(4); var slot = 0
            val same = LongArray(3 * 256)
            fun one(type: Int, size: Long, mode: Int) {
                if (t.position() + size > end) bad("a window too long")
                when (type) {
                    ADD -> { put(t, data, data.position().toLong(), size); data.position(data.position() + size.toInt()) }
                    RUN -> { val v = data.get(); for (i in 0 until size) t.put(v) }
                    COPY -> {
                        val here = w.segment + (t.position() - begin)
                        val a = when (mode) {
                            0 -> number(addr)
                            1 -> here - number(addr)
                            in 2..5 -> near[mode - 2] + number(addr)
                            else -> same[(mode - 6) * 256 + (addr.get().toInt() and 0xff)]
                        }
                        if (a < 0 || a >= here) bad("a copy from what isn't there yet")
                        near[slot] = a; slot = (slot + 1) and 3
                        same[(a % same.size).toInt()] = a
                        // From the segment, then on into what this window has written
                        val old = minOf(size, maxOf(0L, w.segment - a))
                        if (old > 0) put(t, if (w.from == 2) t else base, w.segmentAt + a, old)
                        if (size > old) again(t, begin + (a + old - w.segment), size - old)
                    }
                }
            }
            while (inst.hasRemaining()) {
                val code = inst.get().toInt() and 0xff
                val c = CODES[code]
                one(c.type1, if (c.size1 == 0) number(inst) else c.size1.toLong(), c.mode1)
                if (c.type2 != NONE) one(c.type2, c.size2.toLong(), c.mode2)
            }
            if (t.position().toLong() != end) bad("a window too short")
        }
    }

    private const val NONE = 0
    private const val ADD = 1
    private const val RUN = 2
    private const val COPY = 3
    private class Code(val type1: Int, val size1: Int, val mode1: Int, val type2: Int = NONE, val size2: Int = 0, val mode2: Int = 0)

    /** RFC 3284's default code table (section 5.6). */
    private val CODES: Array<Code> by lazy {
        val l = ArrayList<Code>(256)
        l += Code(RUN, 0, 0)
        for (s in 0..17) l += Code(ADD, s, 0)
        for (m in 0..8) { l += Code(COPY, 0, m); for (s in 4..18) l += Code(COPY, s, m) }
        for (m in 0..5) for (a in 1..4) for (c in 4..6) l += Code(ADD, a, 0, COPY, c, m)
        for (m in 6..8) for (a in 1..4) l += Code(ADD, a, 0, COPY, 4, m)
        for (m in 0..8) l += Code(COPY, 4, m, ADD, 1, 0)
        check(l.size == 256)
        l.toTypedArray()
    }

    /**
     * One .xz stream that xdelta3 flushes at the end of each window and carries on in the next. The LZMA2 inside is read
     * with a window of what the whole section unpacks to ([total]) when the stream asks for more.
     */
    private class Unpacker(private val total: Long) {
        private val feed = Feed()
        private var lzma: LZMA2InputStream? = null

        fun next(p: ByteBuffer, at: Int, len: Int, plain: Int): ByteArray {
            feed.add(p.duplicate().apply { position(at); limit(at + len) }.slice())
            val input = lzma ?: open().also { lzma = it }
            val out = ByteArray(plain)
            var n = 0
            while (n < plain) { val r = input.read(out, n, plain - n); if (r < 0) bad("a packed section too short"); n += r }
            return out
        }

        /** Past the .xz stream header (12 bytes) and the block's own, which has to name LZMA2 alone. */
        private fun open(): LZMA2InputStream {
            val head = ByteArray(12) { feed.need().toByte() }
            if (head[0] != 0xfd.toByte() || head[1] != '7'.code.toByte()) bad("a packed section that isn't .xz")
            val block = ByteArray((feed.need() + 1) * 4 - 1) { feed.need().toByte() }
            // Flags (one filter, no sizes), filter 0x21 (LZMA2), one property byte: the dictionary's size
            if (block.size < 4 || block[0].toInt() != 0 || block[1].toInt() != 0x21 || block[2].toInt() != 1) bad("a packed section with other filters")
            val bits = block[3].toInt() and 0x3f
            if (bits > 40) bad("a packed section's dictionary")
            val dict = if (bits == 40) 0xffffffffL else (2L or (bits and 1).toLong()) shl (bits / 2 + 11)
            val need = minOf(dict, maxOf(total, LZMA2InputStream.DICT_SIZE_MIN.toLong()))
            if (need > MAX_SECTION) bad("a dictionary of $need bytes")
            return LZMA2InputStream(feed, need.toInt())
        }
    }

    private class Feed : InputStream() {
        private val parts = ArrayDeque<ByteBuffer>()
        fun add(b: ByteBuffer) { if (b.hasRemaining()) parts += b }
        private fun first(): ByteBuffer? { while (parts.isNotEmpty() && !parts.first().hasRemaining()) parts.removeFirst(); return parts.firstOrNull() }
        fun need(): Int = read().also { if (it < 0) bad("a packed section cut off") }
        override fun read(): Int = first()?.let { it.get().toInt() and 0xff } ?: -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val s = first() ?: return -1
            return minOf(len, s.remaining()).also { s.get(b, off, it) }
        }
        override fun available() = first()?.remaining() ?: 0
    }
}
