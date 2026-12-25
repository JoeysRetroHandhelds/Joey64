package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.library.RetroArchImport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StateFormatTest {
    @Test fun incrementNeverClobbersLastSlotOrUsesAnAutoSlot() {
        val max = StateSlots.SLOT_MAX
        assertEquals(1, StateSlots.nextNumbered(emptyList()))
        assertEquals(11, StateSlots.nextNumbered(listOf(10, 1, 4)))
        assertEquals(max, StateSlots.nextNumbered(listOf(max - 1)))
        val slots = listOf("demo.state999998", "demo.state.auto", "demo.state.auto2", "demo.state")
            .mapNotNull { StateSlots.slotOf("demo", it) }
        assertEquals(listOf(max, 1), slots)
        assertNull(StateSlots.nextNumbered(slots))
    }

    /** Something shaped like the core's data: its magic, then a mix of repeats and noise, an odd length. */
    private fun coreData(size: Int): ByteArray {
        val r = Random(7)
        val b = ByteArray(size) { if (it % 3 == 0) r.nextInt().toByte() else (it / 64).toByte() }
        "M64+SAVE".toByteArray().copyInto(b)
        return b
    }

    @Test fun compressedRoundTrip() {
        // Several RZIP chunks (128 KB each) and a last part-chunk; a size not a multiple of 8.
        val data = coreData(3 * 131072 + 4321)
        val file = StateFormat.wrap(data)
        assertEquals("#RZIPv\u0001#", String(file, 0, 8, Charsets.ISO_8859_1))
        assertArrayEquals(data, StateFormat.unwrap(file))
    }

    @Test fun wrapFileWritesWhatWrapDoes() {
        // Streamed a chunk at a time (state requests' Yes, 2026-12-08): the same bytes as wrap, at sizes that end
        // inside a chunk, on a chunk's edge (the MEM head and END spill over) and not a multiple of 8.
        for (size in listOf(9, 4321, 131072 - 24, 131072 - 16, 131072, 3 * 131072 + 4321, 16_793_456 / 8)) {
            val data = coreData(size)
            val src = java.io.File.createTempFile("state", ".raw").apply { writeBytes(data) }
            val dst = java.io.File.createTempFile("state", ".wrapped")
            try {
                StateFormat.wrapFile(src, dst)
                assertArrayEquals("size $size", StateFormat.wrap(data), dst.readBytes())
            } finally { src.delete(); dst.delete() }
        }
    }

    @Test fun achievementProgressGoesInAnAchvBlock() {
        val data = coreData(4321)
        val achv = ByteArray(37) { (it * 5).toByte() }
        for (compress in listOf(true, false)) {
            val file = StateFormat.wrap(data, achv, compress)
            val parts = StateFormat.read(file)!!
            assertArrayEquals(data, parts.mem)
            assertArrayEquals(achv, parts.achv)
            assertArrayEquals(data, StateFormat.unwrap(file))
        }
        // MEM, then ACHV at the next 8-byte boundary (RetroArch's order), then END.
        val plain = StateFormat.wrap(data, achv, compress = false)
        val achvAt = 16 + ((data.size + 7) and 7.inv())
        assertEquals("ACHV", String(plain, achvAt, 4, Charsets.ISO_8859_1))
        assertEquals("END ", String(plain, achvAt + 8 + 40, 4, Charsets.ISO_8859_1))
        // Without progress: no ACHV block, and nothing to give back.
        assertNull(StateFormat.read(StateFormat.wrap(data, ByteArray(0)))!!.achv)
        assertNull(StateFormat.read(StateFormat.wrap(data))!!.achv)
    }

    @Test fun vruWordsGoInTheirOwnBlockAfterAchv() {
        val data = coreData(1234)
        val achv = ByteArray(11) { it.toByte() }
        val vru = "VRU1\n3\npikachu\n\nhello\n".toByteArray()
        for (compress in listOf(true, false)) {
            val parts = StateFormat.read(StateFormat.wrap(data, achv, compress, vru))!!
            assertArrayEquals(data, parts.mem)
            assertArrayEquals(achv, parts.achv)
            assertArrayEquals(vru, parts.vru)
        }
        val plain = StateFormat.wrap(data, achv, compress = false, vru = vru)
        val achvAt = 16 + ((data.size + 7) and 7.inv())
        val vruAt = achvAt + 8 + 16
        assertEquals("VRU ", String(plain, vruAt, 4, Charsets.ISO_8859_1))
        assertEquals("END ", String(plain, vruAt + 8 + ((vru.size + 7) and 7.inv()), 4, Charsets.ISO_8859_1))
        // Other games: no block, as before.
        assertNull(StateFormat.read(StateFormat.wrap(data, achv))!!.vru)
        assertArrayEquals(StateFormat.wrap(data, achv, compress = false), StateFormat.wrap(data, achv, compress = false, vru = ByteArray(0)))
    }

    @Test fun whatTheGameHadWhereCheatsWroteGoesInItsOwnBlock() {
        val data = coreData(1234)
        val cheats = ByteArray(52) { (it * 5).toByte() }
        for (compress in listOf(true, false)) {
            val parts = StateFormat.read(StateFormat.wrap(data, null, compress, null, byteArrayOf(2), cheats))!!
            assertArrayEquals(data, parts.mem)
            assertArrayEquals(byteArrayOf(2), parts.wide)
            assertArrayEquals(cheats, parts.cheats)
        }
        // After every block older versions know, so they find theirs where they were and skip this one.
        val with = StateFormat.wrap(data, ByteArray(11), false, null, byteArrayOf(2), cheats)
        val without = StateFormat.wrap(data, ByteArray(11), false, null, byteArrayOf(2))
        assertArrayEquals(without.copyOf(without.size - 8), with.copyOf(without.size - 8))
        assertEquals("CHTO", String(with, without.size - 8, 4, Charsets.ISO_8859_1))
        // No cheat changed anything: the file is what it was.
        assertArrayEquals(without, StateFormat.wrap(data, ByteArray(11), false, null, byteArrayOf(2), ByteArray(0)))
        assertNull(StateFormat.read(without)!!.cheats)
        // A block that says it is longer than the file isn't read; the state still is.
        val cut = with.copyOf(); cut[without.size - 8 + 5] = 0x7f
        assertNull(StateFormat.read(cut)!!.cheats); assertArrayEquals(data, StateFormat.read(cut)!!.mem)
    }

    @Test fun thePicturesShapeGoesLastInItsOwnBlock() {
        val data = coreData(1234)
        val vru = "VRU1\n1\nhi\n".toByteArray()
        for (compress in listOf(true, false)) {
            val parts = StateFormat.read(StateFormat.wrap(data, null, compress, vru, byteArrayOf(2)))!!
            assertArrayEquals(data, parts.mem)
            assertArrayEquals(vru, parts.vru)
            assertArrayEquals(byteArrayOf(2), parts.wide)
        }
        // Automatic widescreen off: the file is what it was.
        assertArrayEquals(StateFormat.wrap(data, compress = false), StateFormat.wrap(data, compress = false, wide = null))
        assertNull(StateFormat.read(StateFormat.wrap(data))!!.wide)
    }

    @Test fun plainLayoutIsRetroArchs() {
        val data = coreData(13)
        val file = StateFormat.wrap(data, compress = false)
        // "RASTATE" 1, "MEM " + exact size, data padded to 16, "END " 0.
        assertEquals(8 + 8 + 16 + 8, file.size)
        assertEquals("RASTATE", String(file, 0, 7, Charsets.ISO_8859_1))
        assertEquals(1, file[7].toInt())
        assertEquals("MEM ", String(file, 8, 4, Charsets.ISO_8859_1))
        assertEquals(13, file[12].toInt())
        assertEquals("END ", String(file, 32, 4, Charsets.ISO_8859_1))
        assertArrayEquals(data, StateFormat.unwrap(file))
    }

    @Test fun skipsOtherBlocksAndReadsBareData() {
        val data = coreData(40)
        // An "ACHV" block of 5 bytes (padded to 8) before MEM, as RetroArch writes with achievements on.
        val withAchievements = "RASTATE".toByteArray() + byteArrayOf(1) +
            "ACHV".toByteArray() + byteArrayOf(5, 0, 0, 0) + ByteArray(8) +
            "MEM ".toByteArray() + byteArrayOf(40, 0, 0, 0) + data +
            "END ".toByteArray() + ByteArray(4)
        assertArrayEquals(data, StateFormat.unwrap(withAchievements))
        // Older RetroArch: the core's data alone.
        assertArrayEquals(data, StateFormat.unwrap(data))
    }

    @Test fun damagedFilesGiveNull() {
        val file = StateFormat.wrap(coreData(200_000))
        assertNull(StateFormat.unwrap(file.copyOf(file.size / 2)))
        val plain = StateFormat.wrap(coreData(64), compress = false)
        assertNull(StateFormat.unwrap(plain.copyOf(30)))
        assertNull(StateFormat.unwrap(ByteArray(0)))
    }

    @Test fun aHeaderAskingForGigabytesIsRefused() {
        // RZIP header saying 1.5 GB: refused before anything that big is made (it would crash the app).
        val file = StateFormat.wrap(coreData(1000))
        for (i in 0 until 8) file[12 + i] = ((1_500_000_000L ushr (8 * i)) and 0xFF).toByte()
        assertNull(StateFormat.unwrap(file))
    }

    @Test fun aChunkLengthNearTwoGigabytesGivesNull() {
        // The first chunk's length at 0x7FFFFFF0: at + n wrapped below the file's size and the reader threw (code audit 3, p1 L1).
        val file = StateFormat.wrap(coreData(1000))
        for (i in 0 until 4) file[20 + i] = ((0x7FFFFFF0L ushr (8 * i)) and 0xFF).toByte()
        assertNull(StateFormat.unwrap(file))
    }

    @Test fun ourStatesAreFoundByTheImport() {
        // The import's reader (RetroArch's files) takes what we write as an N64 state.
        assertTrue(RetroArchImport.isN64State(StateFormat.wrap(coreData(300_000)).inputStream()))
        assertTrue(RetroArchImport.isN64State(StateFormat.wrap(coreData(100), compress = false).inputStream()))
    }

    @Test fun slotNamesFollowRetroArch() {
        assertEquals("Banjo.state.auto", StateSlots.fileName("Banjo", StateSlots.AUTO))
        assertEquals("Banjo.state", StateSlots.fileName("Banjo", 1))
        assertEquals("Banjo.state1", StateSlots.fileName("Banjo", 2))
        assertEquals("Banjo.state9", StateSlots.fileName("Banjo", 10))
        assertEquals("Banjo.state9.png", StateSlots.thumbnailName("Banjo", 10))
    }
}
