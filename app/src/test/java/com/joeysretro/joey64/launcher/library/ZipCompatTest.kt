package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.RomFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val a = ArchiveReader.readZipCompat(null) { ByteArrayInputStream(deflate64()) }!!
        assertEquals("Deflate64 Test (USA).z64", a.entry)
        assertEquals(md5, a.info.md5)
        assertEquals("NDFE", a.info.header.gameCode)
    }

    @Test fun headerThroughCommonsCompress() {
        assertEquals("NDFE", ArchiveReader.headerInZipCompat(null) { ByteArrayInputStream(deflate64()) }!!.header!!.gameCode)
    }

    @Test fun bothReadersAgreeOnAPlainZip() {
        val rom = deflate64().let { z -> RomFiles.run { tmp.newFile("x.z64").also { o -> extract({ ByteArrayInputStream(z) }, o) } }.readBytes() }
        val plain = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("g.z64")); z.write(rom); z.closeEntry() } }.toByteArray()
        assertEquals(ArchiveReader.readZip(ByteArrayInputStream(plain))!!.info.md5, ArchiveReader.readZipCompat(null) { ByteArrayInputStream(plain) }!!.info.md5)
    }

    @Test fun anEncryptedZipSaysSoWithoutItsNames() {
        val plain = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("Secret Name.z64")); z.write(ByteArray(4096) { it.toByte() }); z.closeEntry() } }.toByteArray()
        // set the encryption bit in the local header (offset 6) and the central directory's entry (offset 8)
        val enc = plain.copyOf()
        enc[6] = (enc[6].toInt() or 1).toByte()
        val cd = (0 until enc.size - 4).first { enc[it] == 0x50.toByte() && enc[it + 1] == 0x4b.toByte() && enc[it + 2] == 1.toByte() && enc[it + 3] == 2.toByte() }
        enc[cd + 8] = (enc[cd + 8].toInt() or 1).toByte()
        try {
            ArchiveReader.readZipCompat(null) { ByteArrayInputStream(enc) }
            fail("an encrypted entry read")
        } catch (e: ArchiveReader.ZipUnreadable) {
            assertEquals("encrypted", e.kind)
            assertFalse(e.kind.contains("Secret"))
        }
    }

    @Test fun aCutZipSaysCutOffOrDamaged() {
        val cut = deflate64().copyOf(2000)
        try {
            ArchiveReader.readZipCompat(null) { ByteArrayInputStream(cut) }
            fail("a cut-off zip read")
        } catch (e: ArchiveReader.ZipUnreadable) {
            assertTrue(e.kind, e.kind == "cut off" || e.kind == "damaged")
        }
    }

    @Test fun aDamagedZipIsUnreadableToBoth() {
        // A whole zip cut in the middle of its entry's data
        val cut = deflate64().copyOf(2000)
        for (read in listOf<(ByteArray) -> Any?>({ ArchiveReader.readZip(ByteArrayInputStream(it)) }, { ArchiveReader.readZipCompat(null) { ByteArrayInputStream(it) } })) {
            try { read(cut); fail("a cut-off zip read") } catch (e: java.io.IOException) { /* ZipUnreadable or EOF: the scan counts it as failed */ }
        }
    }

    @Test fun notAZipIsStillNothing() {
        assertNull(ArchiveReader.readZipCompat(null) { ByteArrayInputStream("not a zip".toByteArray()) })
        assertNull(ArchiveReader.readZipCompat(null) { ByteArrayInputStream(ByteArray(0)) })
    }

    @Test fun gameStartUnpacksDeflate64() {
        val out = tmp.root.resolve("rom")
        val z = deflate64()
        assertEquals("Deflate64 Test (USA).z64", RomFiles.extract({ ByteArrayInputStream(z) }, out))
        assertEquals(md5, md5Of(out.readBytes()))
        assertTrue(!tmp.root.resolve("rom.part").exists())
    }

    /** Android's ZipInputStream gives a stored entry with a data descriptor as one with no sizes (the JDK throws first). */
    @Test fun aStoredEntryWithNoSizesGoesToCommons() {
        val dd = ZipEntry("g.z64").apply { method = ZipEntry.STORED }
        try { ArchiveReader.checkStored(dd); fail("a stored entry with no sizes passed") } catch (e: java.util.zip.ZipException) { }
        ArchiveReader.checkStored(ZipEntry("g.z64").apply { method = ZipEntry.STORED; size = 4; compressedSize = 4; crc = 0 })
        ArchiveReader.checkStored(ZipEntry("g.z64").apply { method = ZipEntry.DEFLATED })
        ArchiveReader.checkStored(ZipEntry("dir/").apply { method = ZipEntry.STORED })
    }

    private fun rom() = deflate64().let { z -> RomFiles.run { tmp.newFile().also { o -> extract({ ByteArrayInputStream(z) }, o) } }.readBytes() }

    /** A zip of one stored entry [data] whose sizes are only in a data descriptor after it, as Python writes to a stream that can't seek. */
    private fun storedWithDescriptor(entry: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val crc = java.util.zip.CRC32().apply { update(data) }.value
        fun le(v: Long, n: Int) { for (i in 0 until n) out.write(((v shr (8 * i)) and 0xff).toInt()) }
        val name = entry.toByteArray()
        le(0x04034b50, 4); le(20, 2); le(8, 2); le(0, 2); le(0, 2); le(0, 2); le(0, 4); le(0, 4); le(0, 4); le(name.size.toLong(), 2); le(0, 2); out.write(name)
        out.write(data)
        le(0x08074b50, 4); le(crc, 4); le(data.size.toLong(), 4); le(data.size.toLong(), 4)
        val cd = out.size().toLong()
        le(0x02014b50, 4); le(20, 2); le(20, 2); le(8, 2); le(0, 2); le(0, 2); le(0, 2); le(crc, 4); le(data.size.toLong(), 4); le(data.size.toLong(), 4)
        le(name.size.toLong(), 2); le(0, 2); le(0, 2); le(0, 2); le(0, 2); le(0, 4); le(0, 4); out.write(name)
        val cdSize = out.size() - cd
        le(0x06054b50, 4); le(0, 2); le(0, 2); le(1, 2); le(1, 2); le(cdSize, 4); le(cd, 4); le(0, 2)
        return out.toByteArray()
    }

    private fun fileOf(bytes: ByteArray) = tmp.newFile().also { it.writeBytes(bytes) }
    private fun channelOf(f: java.io.File): () -> java.nio.channels.SeekableByteChannel? = { java.io.FileInputStream(f).channel }
    private val noStream: () -> java.io.InputStream? = { fail("read from the stream, not the channel"); null }

    /** Commons Compress reads the stored-with-descriptor zip Python writes to a stream that can't seek. */
    @Test fun commonsReadsStoredWithDescriptor() {
        val zip = storedWithDescriptor("g.z64", rom())
        assertEquals(md5, ArchiveReader.readZipCompat(null) { ByteArrayInputStream(zip) }!!.info.md5)
        val o = tmp.root.resolve("dd")
        assertEquals("g.z64", RomFiles.extract({ ByteArrayInputStream(zip) }, o))
        assertEquals(md5, md5Of(o.readBytes()))
    }

    /** 0.2.13 audit S1: through a seekable channel (Commons' ZipFile) such a zip is read without the stream reader. */
    @Test fun aChannelReadsStoredWithDescriptor() {
        val f = fileOf(storedWithDescriptor("Game (USA).z64", rom()))
        assertEquals(md5, ArchiveReader.readZipCompat(channelOf(f), noStream)!!.info.md5)
        assertEquals("NDFE", ArchiveReader.headerInZipCompat(channelOf(f), noStream)!!.header!!.gameCode)
        val o = tmp.root.resolve("ch")
        assertEquals("Game (USA).z64", RomFiles.extract({ f.inputStream() }, o, null, channelOf(f)))
        assertEquals(md5, md5Of(o.readBytes()))
        val o2 = tmp.root.resolve("file")
        assertEquals("Game (USA).z64", RomFiles.extract(f, o2))
        assertEquals(md5, md5Of(o2.readBytes()))
        // Deflate64 through the channel too
        assertEquals(md5, ArchiveReader.readZipCompat(channelOf(fileOf(deflate64())), noStream)!!.info.md5)
    }

    /** A zip whose directory a channel can't read (cut off here) goes to the stream reader, which says it's unreadable. */
    @Test fun aChannelThatCantReadTheDirectoryFallsBackToTheStream() {
        val cut = deflate64().copyOf(2000)
        var streamed = false
        try {
            ArchiveReader.readZipCompat(channelOf(fileOf(cut))) { streamed = true; ByteArrayInputStream(cut) }
            fail("a cut-off zip read")
        } catch (e: ArchiveReader.ZipUnreadable) { }
        assertTrue(streamed)
    }

    /** The stream reader's last resort: a stored entry with a data descriptor past the cap is unreadable, not held whole. */
    @Test fun theStreamReaderCapsAStoredEntryWithDescriptor() {
        val zip = storedWithDescriptor("g.z64", rom())
        try {
            ArchiveReader.firstInZipStream(ByteArrayInputStream(zip), { name, s -> RomReader.read(name, s) }, maxHeld = 64 * 1024)
            fail("a stored entry past the cap was read")
        } catch (e: ArchiveReader.ZipUnreadable) { }
        // Under the cap it reads as before
        assertEquals(md5, ArchiveReader.firstInZipStream(ByteArrayInputStream(zip), { name, s -> RomReader.read(name, s) })!!.md5)
    }

    /** 0.2.13 audit M7: the one-time look again reads only the directory; only zips java.util.zip may have misread go on. */
    @Test fun theDirectorySaysWhichZipsToReadAgain() {
        fun missed(b: ByteArray) = ArchiveReader.javaZipMayHaveMissed(java.io.FileInputStream(fileOf(b)).channel)
        assertTrue("Deflate64", missed(deflate64()))
        assertTrue("stored with a data descriptor", missed(storedWithDescriptor("g.z64", ByteArray(100))))
        assertTrue("directory unreadable", missed(deflate64().copyOf(2000)))
        val plain = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z ->
            z.putNextEntry(ZipEntry("readme.txt")); z.write("hello".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Pitfall.a26").apply { method = ZipEntry.STORED; size = 3; compressedSize = 3; crc = java.util.zip.CRC32().apply { update(byteArrayOf(1, 2, 3)) }.value })
            z.write(byteArrayOf(1, 2, 3)); z.closeEntry()
        } }.toByteArray()
        org.junit.Assert.assertFalse("java.util.zip read it all", missed(plain))
    }

    @Test fun folderCheckDoesntTurnDeflate64Away() {
        val f = fileOf(deflate64())
        assertTrue(RomCheck.isN64("Deflate64 Test (USA).zip", ByteArrayInputStream(deflate64()), channelOf(f), noStream))
        assertTrue(RomCheck.isN64("Deflate64 Test (USA).zip", ByteArrayInputStream(deflate64()), null) { f.inputStream() })
    }

    /** 0.2.13 audit M9: a zip java.util.zip can't read counts as an N64 game only when one is found in it. */
    @Test fun folderCheckLooksInsideAZipJavaCantRead() {
        val rom = fileOf(storedWithDescriptor("Game.bin", rom()))
        assertTrue(RomCheck.isN64("Game.zip", rom.inputStream(), channelOf(rom), noStream))
        val other = fileOf(storedWithDescriptor("Pitfall.a26", ByteArray(4096) { (it * 13).toByte() }))
        org.junit.Assert.assertFalse(RomCheck.isN64("Pitfall.zip", other.inputStream(), channelOf(other), noStream))
        val cut = fileOf(other.readBytes().copyOf(2000))   // damaged: neither reader finds a ROM
        org.junit.Assert.assertFalse(RomCheck.isN64("Cut.zip", cut.inputStream(), channelOf(cut)) { cut.inputStream() })
        org.junit.Assert.assertFalse("nothing to look again with", RomCheck.isN64("Pitfall.zip", other.inputStream()))
    }

    // Corrupt a flagged UTF-8 name in both headers without touching any entry data.
    private fun malformedName(data: ByteArray, beforeGame: Boolean = false): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry(if (beforeGame) "bad~.txt" else "bad~.z64"))
            zip.write(if (beforeGame) byteArrayOf(1, 2) else data)
            zip.closeEntry()
            if (beforeGame) {
                zip.putNextEntry(ZipEntry("folder/game.z64"))
                zip.write(data)
                zip.closeEntry()
            }
        }
        val result = bytes.toByteArray()
        val name = "bad~.".toByteArray()
        val matches = (0..result.size - name.size).filter { i -> name.indices.all { result[i + it] == name[it] } }
        assertEquals(2, matches.size)
        matches.forEach { result[it + 3] = 0xff.toByte() }
        return result
    }

    @Test fun prefixedZipReadsThroughScanHeaderCheckAndLaunch() {
        val game = rom()
        val bytes = ByteArrayOutputStream().also { dest ->
            // Count the prefix in the local header offset stored in the directory.
            java.util.zip.ZipOutputStream(dest).use { zip ->
                zip.putNextEntry(ZipEntry("folder/game.z64"))
                zip.write(game)
            }
        }.toByteArray()
        assertNull(ArchiveReader.readZip((ByteArray(4097) + bytes).inputStream()))
        for (offset in listOf(1, 128, 4096)) {
            val archive = ByteArray(offset) + bytes
            val fields = java.nio.ByteBuffer.wrap(archive).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val dirField = archive.size - 22 + 16
            val dir = fields.getInt(dirField) + offset
            fields.putInt(dirField, dir)
            fields.putInt(dir + 42, offset)
            assertTrue(ArchiveReader.javaZipMayHaveMissed(fileOf(archive).inputStream().channel))
            assertTrue(RomCheck.isN64("game.zip", archive.inputStream(), null) { archive.inputStream() })
            assertEquals(md5, ArchiveReader.readZip(archive.inputStream())!!.info.md5)
            assertTrue(ArchiveReader.headerInZip(archive.inputStream())?.header != null)
            val out = tmp.newFile()
            assertEquals("game.z64", RomFiles.extract({ archive.inputStream() }, out, "game.zip"))
            org.junit.Assert.assertArrayEquals(game, out.readBytes())
        }
    }

    @Test fun malformedUtf8NameRetriesScanAndLaunch() {
        val game = rom()
        for (first in listOf(false, true)) {
            val bytes = malformedName(game, first)
            val f = fileOf(bytes)
            assertTrue(ArchiveReader.javaZipMayHaveMissed(f.inputStream().channel))
            org.junit.Assert.assertThrows(ArchiveReader.ZipUnreadable::class.java) { ArchiveReader.readZip(bytes.inputStream()) }
            org.junit.Assert.assertThrows(ArchiveReader.ZipUnreadable::class.java) { ArchiveReader.headerInZip(bytes.inputStream()) }
            for (channel in listOf(channelOf(f), null)) {
                assertTrue(RomCheck.isN64("game.zip", bytes.inputStream(), channel) { bytes.inputStream() })
                assertEquals(md5, ArchiveReader.readZipCompat(channel) { bytes.inputStream() }!!.info.md5)
                assertTrue(ArchiveReader.headerInZipCompat(channel) { bytes.inputStream() }?.header != null)
                val out = tmp.newFile()
                assertTrue(RomFiles.extract({ bytes.inputStream() }, out, channel = channel)!!.endsWith(".z64"))
                org.junit.Assert.assertArrayEquals(game, out.readBytes())
            }
        }
    }

    @Test fun malformedNameDoesNotTurnUnrelatedDataIntoARom() {
        val bytes = malformedName(ByteArray(1024))
        assertNull(ArchiveReader.readZipCompat(null) { bytes.inputStream() })
        assertNull(RomFiles.extract({ bytes.inputStream() }, tmp.newFile()))
    }
}
