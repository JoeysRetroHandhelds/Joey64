package com.joeysretro.joey64

import java.io.File
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LaunchSevenZTest {
    @get:Rule val tmp = TemporaryFolder()
    private val rom = byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40) + ByteArray(65536) { it.toByte() }

    private fun archive(method: SevenZMethod, vararg files: Pair<String, ByteArray>): ByteArray {
        val file = tmp.newFile()
        SevenZOutputFile(file).use { z ->
            z.setContentCompression(method)
            for ((name, data) in files) {
                z.putArchiveEntry(z.createArchiveEntry(file, name))
                z.write(data)
                z.closeArchiveEntry()
            }
        }
        return file.readBytes()
    }

    private fun verify(input: ByteArray, expected: String?, content: ByteArray) {
        val out = tmp.newFile()
        out.writeText("original")
        assertEquals(expected, RomFiles.extract(input.inputStream(), out))
        assertArrayEquals(content, out.readBytes())
        for (end in listOf(".7z", ".7z.part", ".part")) assertFalse(File(out.path + end).exists())
    }

    @Test fun metadataAndReadmeSkippedBeforeFirstCartridge() {
        verify(archive(SevenZMethod.LZMA2, "__MACOSX/system" to rom, "a/._hidden" to rom,
            "readme" to byteArrayOf(0), "nested/first.z64" to rom, "second.z64" to rom),
            "first.z64", rom)
    }

    @Test fun unsupportedNativeMethodStillLoadsAndPreservesAllBytes() {
        verify(archive(SevenZMethod.BZIP2, "other/name.bin" to rom), "name.bin", rom)
    }

    @Test fun skipEmptyDiskThenTakeDiskByLeafName() {
        val disk = byteArrayOf(1, 2, 3, 4, 5)
        verify(archive(SevenZMethod.COPY, "empty.ndd" to byteArrayOf(), "sub/disk.d64" to disk),
            "disk.d64", disk)
    }

    @Test fun noGameAndDamagedInputKeepPreviousOutput() {
        val data = archive(SevenZMethod.COPY, "not-a-game.z64" to byteArrayOf(4, 3, 2, 1))
        verify(data, null, "original".toByteArray())
        verify(data.copyOf(15), null, "original".toByteArray())
    }
}
