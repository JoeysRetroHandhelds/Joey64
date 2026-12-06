package com.joeysretro.joey64.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The speech model card's game codes and the model zip's unpacking (approved vrudl mockup 2026-12-01). */
class SpeechModelsTest {
    @Test
    fun modelByGameCode() {
        assertEquals("en", SpeechModels.forCode("NPGE")?.lang)
        assertEquals("en", SpeechModels.forCode("NPGP")?.lang)
        assertEquals("ja", SpeechModels.forCode("NPGJ")?.lang)
        assertEquals("ja", SpeechModels.forCode("ND6J")?.lang) // Densha de Go! 64 (issue #18, 2026-12-06)
        assertNull(SpeechModels.forCode("NSME"))
        assertNull(SpeechModels.forCode(null))
        assertNull(SpeechModels.forCode("PG"))
        assertEquals(41L, SpeechModels.ENGLISH.mb) // the card's "40 MB" is the mockup's rounding; 41.2 MB exactly
        assertEquals("0e3163dd62dfb0d823353718ac3cbf79", SpeechModels.JAPANESE.md5) // published on joey64-data 2026-12-06
    }

    private fun zip(vararg entries: Pair<String, String?>): ByteArray {
        val b = ByteArrayOutputStream()
        ZipOutputStream(b).use { z ->
            for ((name, text) in entries) {
                z.putNextEntry(ZipEntry(name))
                text?.let { z.write(it.toByteArray()) }
                z.closeEntry()
            }
        }
        return b.toByteArray()
    }

    @Test
    fun unpackDropsTheTopFolder() {
        val dir = Files.createTempDirectory("vru").toFile()
        try {
            SpeechModels.unpackTo(zip("vosk-model-small-en-us-0.15/" to null, "vosk-model-small-en-us-0.15/am/" to null,
                "vosk-model-small-en-us-0.15/am/final.mdl" to "mdl", "vosk-model-small-en-us-0.15/conf/model.conf" to "conf").inputStream(), dir)
            assertEquals("mdl", File(dir, "am/final.mdl").readText())
            assertEquals("conf", File(dir, "conf/model.conf").readText())
            assertFalse(File(dir, "vosk-model-small-en-us-0.15").exists())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun unpackRefusesEntriesOutsideTheFolder() {
        val dir = Files.createTempDirectory("vru").toFile()
        try {
            SpeechModels.unpackTo(zip("top/../../evil.txt" to "x").inputStream(), dir)
            fail("an entry outside the folder was unpacked")
        } catch (e: SpeechModels.Failed) {
            assertTrue(e.message!!.contains("zip"))
        } finally { dir.parentFile?.let { File(it, "evil.txt").delete() }; dir.deleteRecursively() }
    }
}
