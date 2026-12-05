package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.RomFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Zips java.util.zip can't read (2026-12-05: a Nova player's library found 260 of 303 zips, an RP5's scan kept 30 zips
 * of 10-13 MB as "not a ROM"). src/test/resources/deflate64.zip: 7-Zip `a -tzip -mm=Deflate64` of a made-up 200,004-byte
 * ROM "Deflate64 Test (USA).z64" (header DEFLATE64 TEST, NDFE), MD5 8808f02a7a6685bbc4de34eb19c36491.
 */
class ZipCompatTest {
    @get:Rule val tmp = TemporaryFolder()

    private val md5 = "8808f02a7a6685bbc4de34eb19c36491"
    private fun deflate64() = javaClass.classLoader!!.getResourceAsStream("deflate64.zip")!!.use { it.readBytes() }
    private fun md5Of(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    @Test fun javaZipCantReadDeflate64AndSaysSo() {
        try {
            ArchiveReader.readZip(ByteArrayInputStream(deflate64()))
            fail("java.util.zip read a Deflate64 entry")
        } catch (e: ArchiveReader.ZipUnreadable) {
            assertTrue(e.reason, e.reason.isNotEmpty())
        }
    }

    @Test fun commonsCompressReadsDeflate64() {
        val a = ArchiveReader.readZipCompat(ByteArrayInputStream(deflate64()))!!
        assertEquals("Deflate64 Test (USA).z64", a.entry)
        assertEquals(md5, a.info.md5)
        assertEquals("NDFE", a.info.header.gameCode)
    }

    @Test fun headerThroughCommonsCompress() {
        assertEquals("NDFE", ArchiveReader.headerInZipCompat(ByteArrayInputStream(deflate64()))!!.header!!.gameCode)
    }

    @Test fun bothReadersAgreeOnAPlainZip() {
        val rom = deflate64().let { z -> RomFiles.run { tmp.newFile("x.z64").also { o -> extract({ ByteArrayInputStream(z) }, o) } }.readBytes() }
        val plain = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("g.z64")); z.write(rom); z.closeEntry() } }.toByteArray()
        assertEquals(ArchiveReader.readZip(ByteArrayInputStream(plain))!!.info.md5, ArchiveReader.readZipCompat(ByteArrayInputStream(plain))!!.info.md5)
    }

    @Test fun aDamagedZipIsUnreadableToBoth() {
        // A whole zip cut in the middle of its entry's data
        val cut = deflate64().copyOf(2000)
        for (read in listOf<(ByteArray) -> Any?>({ ArchiveReader.readZip(ByteArrayInputStream(it)) }, { ArchiveReader.readZipCompat(ByteArrayInputStream(it)) })) {
            try { read(cut); fail("a cut-off zip read") } catch (e: java.io.IOException) { /* ZipUnreadable or EOF: the scan counts it as failed */ }
        }
    }

    @Test fun notAZipIsStillNothing() {
        assertNull(ArchiveReader.readZipCompat(ByteArrayInputStream("not a zip".toByteArray())))
        assertNull(ArchiveReader.readZipCompat(ByteArrayInputStream(ByteArray(0))))
    }

    @Test fun gameStartUnpacksDeflate64() {
        val out = tmp.root.resolve("rom")
        val z = deflate64()
        assertEquals("Deflate64 Test (USA).z64", RomFiles.extract({ ByteArrayInputStream(z) }, out))
        assertEquals(md5, md5Of(out.readBytes()))
        assertTrue(!tmp.root.resolve("rom.part").exists())
    }

    @Test fun folderCheckDoesntTurnDeflate64Away() {
        assertTrue(RomCheck.isN64("Deflate64 Test (USA).zip", ByteArrayInputStream(deflate64())))
    }
}
