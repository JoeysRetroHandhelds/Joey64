package com.joeysretro.joey64.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** Tombstone's reading of the protobuf fields it uses, on a hand-built one (and a real one when given). */
class TombstoneTest {
    private class Pb {
        val out = ByteArrayOutputStream()
        fun varint(v: Long) { var x = v; while (true) { val b = (x and 0x7f).toInt(); x = x ushr 7; if (x == 0L) { out.write(b); return }; out.write(b or 0x80) } }
        fun int(field: Int, v: Long) = apply { varint((field shl 3).toLong()); varint(v) }
        fun bytes(field: Int, b: ByteArray) = apply { varint((field shl 3 or 2).toLong()); varint(b.size.toLong()); out.write(b) }
        fun str(field: Int, s: String) = bytes(field, s.toByteArray())
        fun msg(field: Int, m: Pb) = bytes(field, m.out.toByteArray())
        fun fixed64(field: Int, v: Long) = apply { varint((field shl 3 or 1).toLong()); for (i in 0 until 8) out.write(((v ushr (8 * i)) and 0xff).toInt()) }
    }

    private fun frame(pc: Long, file: String, fn: String = "", off: Long = 0) =
        Pb().int(1, pc).int(2, pc + 0x7000000000).apply { if (fn.isNotEmpty()) str(4, fn).int(5, off) }.str(6, file).str(8, "abcdef")

    private fun thread(id: Long, name: String, vararg frames: Pb) = Pb().int(1, id).str(2, name).apply { frames.forEach { msg(4, it) } }

    private fun tombstone(): ByteArray {
        val other = thread(100, "main", frame(0x10, "/system/lib64/libc.so", "read", 4))
        val crashed = thread(4604, "emu", frame(0x1234, "/data/app/~~x==/com.joeysretro.joey64-y==/lib/arm64/libjoey64-core.so", "r4300_step", 16),
            frame(0x5678, "/data/app/~~x==/lib/arm64/libjoey64host.so"))
        return Pb().int(1, 1).str(2, "fingerprint").int(5, 4604).int(6, 4604)
            .msg(10, Pb().int(1, 11).str(2, "SIGSEGV").int(3, 1).str(4, "SEGV_MAPERR").int(8, 1).int(9, 0xdead))
            .str(14, "")
            .msg(16, Pb().int(1, 100).msg(2, other))
            .msg(16, Pb().int(1, 4604).msg(2, crashed))
            .fixed64(30, 42)   // a field it doesn't know: skipped
            .out.toByteArray()
    }

    @Test fun structuredFramesUseFullBuildIdAndOnlyTheCrashingThread() {
        val id = "abcdef12".repeat(5)
        val fr = frame(0xabc, "/data/private/libjoey64host.so").str(8, id)
        val ts = Pb().int(6, 7).msg(10, Pb().int(1, 11).str(2, "SIGSEGV"))
            .msg(16, Pb().int(1, 7).msg(2, thread(7, "emu", fr))).out.toByteArray()
        val rows = org.json.JSONArray()
        Tombstone.summary(ts, rows)
        val row = rows.getJSONObject(0)
        assertEquals(id, row.getString("buildId"))
        assertEquals("abc", row.getString("pc"))
        assertEquals("libjoey64host.so", row.getString("module"))
    }

    @Test fun readsSignalAndTheCrashedThreadsBacktrace() {
        val s = Tombstone.summary(tombstone())!!
        val lines = s.lines()
        assertEquals("signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0xdead", lines[0])
        // which build of each library (not Android's own), so a frame can be read against the right file
        assertEquals("build ids: libjoey64-core.so abcdef, libjoey64host.so abcdef", lines[1])
        assertEquals("thread emu", lines[2])
        assertEquals("#00 pc 00001234  libjoey64-core.so (r4300_step+16)", lines[3])
        assertEquals("#01 pc 00005678  libjoey64host.so", lines[4])
        assertTrue("no folders: $s", !s.contains("/data"))
    }

    private fun mapping(begin: Long, end: Long, r: Boolean, w: Boolean, name: String) =
        Pb().int(1, begin).int(2, end).int(4, if (r) 1 else 0).int(5, if (w) 1 else 0).str(7, name)

    /** Report 135: the cause, the crashed thread's sp and the mappings around the fault, before the backtrace. */
    @Test fun faultMapCauseAndSp() {
        val regs = Pb().str(1, "sp").int(2, 0x6d00001000)
        val crashed = Pb().int(1, 7).str(2, "emu").msg(3, Pb().str(1, "x0").int(2, 5)).msg(3, regs)
            .msg(4, frame(0x4e15c, "/apex/com.android.runtime/lib64/bionic/libc.so", "__memcpy", 300))
        fun ts(fault: Long) = Pb().int(6, 7)
            .msg(10, Pb().int(1, 11).str(2, "SIGSEGV").int(3, 2).str(4, "SEGV_ACCERR").int(8, 1).int(9, fault))
            .msg(15, Pb().str(1, "null pointer dereference"))
            .msg(15, Pb().str(1, "second cause"))
            .msg(16, Pb().int(1, 7).msg(2, crashed))
            .msg(17, mapping(0x6d87e00000, 0x6d88000000, true, true, "[anon:scudo:secondary]"))
            .msg(17, mapping(0x6d86000000, 0x6d87de0000, true, true, "[anon:scudo:secondary]"))
            .msg(17, mapping(0x6d87de0000, 0x6d87e00000, false, false, "[anon:scudo:secondary]"))
            .msg(17, mapping(0x7000000000, 0x7000100000, true, false, "/data/app/~~x==/com.joeysretro.joey64-y==/lib/arm64/libjoey64host.so"))
            .out.toByteArray()
        val s = Tombstone.summary(ts(0x6d87ded000))!!.lines()
        assertEquals("cause: null pointer dereference", s[1])
        assertEquals("sp 0x6d00001000", s[2])
        assertEquals("fault in map:", s[3])
        assertEquals("  6d86000000-6d87de0000 rw- [anon:scudo:secondary]", s[4])
        assertEquals("> 6d87de0000-6d87e00000 --- [anon:scudo:secondary]", s[5])
        assertEquals("  6d87e00000-6d88000000 rw- [anon:scudo:secondary]", s[6])
        assertEquals("thread emu", s[7])
        val gap = Tombstone.summary(ts(0x6f00000000))!!.lines()
        assertEquals("fault in no map; maps around it:", gap[3])
        assertEquals("  6d87e00000-6d88000000 rw- [anon:scudo:secondary]", gap[4])
        assertEquals("  7000000000-7000100000 r-- libjoey64host.so", gap[5])
        assertEquals("thread emu", gap[6])
    }

    @Test fun junkIsNotATombstone() {
        assertNull(Tombstone.summary(byteArrayOf(0x0a, 0x7f, 1)))
        assertNull(Tombstone.summary(ByteArray(0)))
    }

    @Test fun longBacktracesAreCut() {
        val frames = (0 until 40).map { frame(it.toLong(), "/x/lib.so") }.toTypedArray()
        val b = Pb().int(6, 1).msg(10, Pb().int(1, 6)).msg(16, Pb().int(1, 1).msg(2, thread(1, "t", *frames))).out.toByteArray()
        val s = Tombstone.summary(b)!!
        assertTrue(s.endsWith("... 16 more"))
        assertEquals(1 + 1 + 1 + Tombstone.MAX_FRAMES + 1, s.lines().size) // signal, build ids, thread, frames, "more"
    }

    @Test fun missingFaultThreadDoesNotBlameAnotherThread() {
        val b = Pb().int(6, 8).msg(10, Pb().int(1, 6))
            .msg(16, Pb().int(1, 1).msg(2, thread(1, "other", frame(4, "/x/libother.so")))).out.toByteArray()
        val frames = org.json.JSONArray()
        assertTrue(!Tombstone.summary(b, frames)!!.contains("other"))
        assertEquals(0, frames.length())
    }

    /** JOEY64_TOMBSTONE=<a .tombstone.pb from files/logs>: prints what a report would carry. */
    @Test fun realTombstone() {
        val path = System.getenv("JOEY64_TOMBSTONE")
        assumeTrue(path != null && File(path).exists())
        val s = Tombstone.summary(File(path!!).readBytes())
        println("TOMBSTONE SUMMARY:\n$s")
        assertTrue(s != null && s.startsWith("signal "))
    }
}
