package com.joeysretro.joey64.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Test

class FileKindTest {
    private fun kind(vararg b: Int) = FileKind.of(ByteArray(8) { if (it < b.size) b[it].toByte() else 0 }, b.size)

    @Test fun archivesByMagic() {
        assertEquals("zip", kind(0x50, 0x4b, 0x03, 0x04, 0x14, 0x00))
        assertEquals("7z", kind(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c, 0x00, 0x04))
        assertEquals("rar", kind(0x52, 0x61, 0x72, 0x21, 0x1a, 0x07))
        assertEquals("gzip", kind(0x1f, 0x8b, 0x08))
        assertEquals("text/html", kind(0x3c, 0x21, 0x44, 0x4f))
    }

    @Test fun otherBytesInHex() {
        assertEquals("bytes 80 27 07 40", kind(0x80, 0x27, 0x07, 0x40, 0, 0, 0, 0))
        assertEquals("bytes 00 00", kind(0, 0))
        assertEquals("empty", FileKind.of(ByteArray(8), 0))
        assertEquals("bytes 50 4b", kind(0x50, 0x4b)) // too short to be a zip
    }

    @Test fun tagGoesFirst() {
        assertEquals("[zip, 25.1 MB] The Legend of Zelda - Ocarina of Time (USA).z64",
            FileKind.tagged("The Legend of Zelda - Ocarina of Time (USA).z64", "zip", (25.1 * 1048576).toLong()))
        assertEquals("[can't open, 3 KB] a.n64", FileKind.tagged("a.n64", null, 3000))
    }

    /** A 64DD IPL dump (2026-12-09): its own kind at 4 MiB, plain bytes at any other size. */
    @Test fun iplDumpIsABios() {
        val b = ByteArray(8).also { it[0] = 0x80.toByte(); it[1] = 0x27; it[2] = 0x07; it[3] = 0x40 }
        assertEquals("64DD BIOS", FileKind.of(b, 8, 4L * 1024 * 1024))
        assertEquals("bytes 80 27 07 40", FileKind.of(b, 8, 3L * 1024 * 1024))
        val v64 = ByteArray(8).also { it[0] = 0x27; it[1] = 0x80.toByte(); it[2] = 0x40; it[3] = 0x07 }
        assertEquals("64DD BIOS", FileKind.of(v64, 8, 4L * 1024 * 1024))
        val tagged = FileKind.tagged("N64DD IPL (J).n64", FileKind.BIOS, 4L * 1024 * 1024)
        assertEquals("[64DD BIOS, 4.0 MB] N64DD IPL (J).n64", tagged)
        assertEquals(true, FileKind.isBios(tagged))
        assertEquals(false, FileKind.isBios(FileKind.tagged("a.n64", "bytes 80 27 07 40", 3000)))
    }
}
