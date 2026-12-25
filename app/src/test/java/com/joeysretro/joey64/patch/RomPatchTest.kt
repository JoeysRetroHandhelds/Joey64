package com.joeysretro.joey64.patch

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The .xdelta files in resources/patch were made by xdelta3 3.x from [base] and [hack] below, one per way of packing. */
class RomPatchTest {
    private val dir: File = java.nio.file.Files.createTempDirectory("patch").toFile().also { it.deleteOnExit() }
    private var made = 0
    /** Its own file each time: Windows keeps a file that was mapped. */
    private fun file(name: String, b: ByteArray) = File(dir, "${made++}-$name").also { it.writeBytes(b); it.deleteOnExit() }
    private fun sample(name: String) = file(name, javaClass.getResourceAsStream("/patch/$name")!!.readBytes())
    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    private fun noise(n: Int, seed: Int): ByteArray {
        var x = seed.toLong()
        return ByteArray(n) { x = (x * 1103515245 + 12345) and 0x7fffffff; (x shr 16).toByte() }
    }
    private val base = noise(200000, 1).also { byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(it) }
    private val hack: ByteArray = run {
        var t = base.copyOf(); noise(200, 2).copyInto(t, 1000)
        t = t.copyOfRange(0, 50000) + noise(3000, 3) + t.copyOfRange(50000, t.size)
        t.fill(0x5a, 90000, 95000)
        t += t.copyOfRange(1000, 9000)
        t += ByteArray(32000) { "romhack "[it % 8].code.toByte() }
        t + noise(30000, 4).also { b -> for (i in b.indices) b[i] = (b[i].toInt() and 15).toByte() }
    }

    private fun apply(kind: RomPatch.Kind, patch: File, on: ByteArray = base): ByteArray {
        val out = file("out.z64", ByteArray(0))
        RomPatch.apply(kind, patch, file("base", on), out)
        return out.readBytes()
    }
    private fun refused(kind: RomPatch.Kind, patch: File, on: ByteArray = base): PatchException {
        try { apply(kind, patch, on) } catch (e: PatchException) { return e }
        throw AssertionError("taken")
    }

    @Test fun kinds() {
        assertEquals(RomPatch.Kind.BPS, RomPatch.kindOf("Star Road.BPS"))
        assertEquals(RomPatch.Kind.IPS, RomPatch.kindOf("a.ips"))
        assertEquals(RomPatch.Kind.XDELTA, RomPatch.kindOf("[2025] Wave Race (Rev B).xdelta"))
        for (n in listOf("a.z64", "a.zip", "bps", "._a.bps", "a.ups")) assertNull(n, RomPatch.kindOf(n))
    }

    @Test fun xdelta() {
        assertEquals("the samples are of these two", "f6b82ae23db0df89de1801963e1045c0", md5(hack))
        for (n in listOf("plain", "lzma", "windows", "nocheck")) assertArrayEquals(n, hack, apply(RomPatch.Kind.XDELTA, sample("$n.xdelta")))
        assertEquals("base.z64", RomPatch.about(RomPatch.Kind.XDELTA, sample("lzma.xdelta")).source)
    }

    @Test fun xdeltaForAnotherRom() {
        val other = base.copyOf().also { it[150000]++ }
        for (n in listOf("plain", "lzma", "windows")) assertTrue(n, refused(RomPatch.Kind.XDELTA, sample("$n.xdelta"), other).wrongBase)
        assertTrue(refused(RomPatch.Kind.XDELTA, sample("plain.xdelta"), base.copyOf(1000)).wrongBase)
    }

    @Test fun xdeltaNotRead() {
        assertFalse(refused(RomPatch.Kind.XDELTA, sample("djw.xdelta")).wrongBase)
        assertFalse(refused(RomPatch.Kind.XDELTA, file("x.xdelta", "hello, not a patch".toByteArray())).wrongBase)
    }

    /** A patch cut off anywhere, or with a byte changed, is refused or gives the right ROM; nothing else gets out. */
    @Test fun damaged() {
        val r = java.util.Random(7)
        for ((kind, good) in listOf(RomPatch.Kind.XDELTA to sample("windows.xdelta").readBytes(), RomPatch.Kind.BPS to bps(base, hack))) repeat(150) { i ->
            val b = if (i % 2 == 0) good.copyOf(r.nextInt(good.size)) else good.copyOf().also { it[r.nextInt(it.size)] = r.nextInt().toByte() }
            val got = try { apply(kind, file("d", b)) } catch (e: java.io.IOException) { null }
            // An xdelta cut between two windows is a whole, shorter patch
            if (got != null && !(kind == RomPatch.Kind.XDELTA && i % 2 == 0)) assertArrayEquals("$kind $i", hack, got)
        }
    }

    @Test fun bps() {
        assertArrayEquals(hack, apply(RomPatch.Kind.BPS, file("a.bps", bps(base, hack))))
        val about = RomPatch.about(RomPatch.Kind.BPS, file("a.bps", bps(base, hack, note = "<xml/>")))
        assertEquals(crc(base), about.crc32); assertEquals(base.size.toLong(), about.size)
        assertArrayEquals(hack, apply(RomPatch.Kind.BPS, file("a.bps", bps(base, hack, note = "<xml/>"))))
        assertTrue(refused(RomPatch.Kind.BPS, file("a.bps", bps(base, hack)), base.copyOf().also { it[9]++ }).wrongBase)
    }

    @Test fun ips() {
        fun rec(at: Int, d: ByteArray) = byteArrayOf((at shr 16).toByte(), (at shr 8).toByte(), at.toByte(), (d.size shr 8).toByte(), d.size.toByte()) + d
        fun run(at: Int, n: Int, v: Int) = byteArrayOf((at shr 16).toByte(), (at shr 8).toByte(), at.toByte(), 0, 0, (n shr 8).toByte(), n.toByte(), v.toByte())
        val head = "PATCH".toByteArray(); val eof = "EOF".toByteArray()
        val want = base.copyOf(210300); noise(300, 5).copyInto(want, 70000); want.fill(7, 210000, 210300)
        val recs = rec(70000, noise(300, 5)) + run(210000, 300, 7)
        assertArrayEquals(want, apply(RomPatch.Kind.IPS, file("a.ips", head + recs + eof)))
        assertArrayEquals(want.copyOf(100000), apply(RomPatch.Kind.IPS, file("a.ips", head + recs + eof + byteArrayOf(1, 0x86.toByte(), 0xa0.toByte()))))
        for (n in 8 until recs.size) refused(RomPatch.Kind.IPS, file("a.ips", (head + recs).copyOf(5 + n)))
        refused(RomPatch.Kind.IPS, file("a.ips", "PATCHES!".toByteArray()))
    }

    private fun crc(b: ByteArray) = CRC32().also { it.update(b) }.value

    /** A plain BPS writer: same bytes read from the source, runs and repeats copied from the target, one far source copy, the rest as data. */
    private fun bps(from: ByteArray, to: ByteArray, note: String = ""): ByteArray {
        val o = ByteArrayOutputStream()
        fun num(v: Long) { var d = v; while (true) { val x = (d and 0x7f).toInt(); d = d shr 7; if (d == 0L) { o.write(0x80 or x); return }; o.write(x); d-- } }
        fun act(kind: Int, len: Int) = num(((len - 1).toLong() shl 2) or kind.toLong())
        o.write("BPS1".toByteArray()); num(from.size.toLong()); num(to.size.toLong()); num(note.length.toLong()); o.write(note.toByteArray())
        var i = 0; var src = 0L; var dst = 0L; val data = ByteArrayOutputStream()
        fun flush() { if (data.size() > 0) { act(1, data.size()); o.write(data.toByteArray()); data.reset() } }
        while (i < to.size) {
            fun same(b: ByteArray, at: Int): Int { var n = 0; while (i + n < to.size && at + n < b.size && at + n >= 0 && b[at + n] == to[i + n]) n++; return n }
            val here = same(from, i); val moved = same(from, i - 3000)
            val back = listOf(1, 8).maxByOrNull { if (i >= it) same(to, i - it) else 0 }!!
            val rep = if (i >= back) same(to, i - back) else 0
            val best = maxOf(here, moved, rep)
            if (best < 8) { data.write(to[i].toInt()); i++; continue }
            flush()
            when (best) {
                here -> act(0, best)
                moved -> { act(2, best); val d = (i - 3000) - src; num((Math.abs(d) shl 1) or (if (d < 0) 1 else 0)); src = i - 3000L + best }
                else -> { act(3, best); val d = (i - back) - dst; num((Math.abs(d) shl 1) or (if (d < 0) 1 else 0)); dst = i - back.toLong() + best }
            }
            i += best
        }
        flush()
        fun u32(v: Long) { for (k in 0..3) o.write((v shr (8 * k)).toInt() and 0xff) }
        u32(crc(from)); u32(crc(to)); u32(crc(o.toByteArray()))
        return o.toByteArray()
    }
}
