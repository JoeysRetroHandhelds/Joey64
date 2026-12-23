package com.joeysretro.joey64.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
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

    // ---- the download (VRU leftovers 2026-12-06): a local server stands in for joey64-data ----

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    /** A server for [body] at /m.zip; [mode]: "range" honours Range, "whole" ignores it, "416" refuses any Range. */
    private class Server(val body: ByteArray, val mode: String) : AutoCloseable {
        val ranges = java.util.Collections.synchronizedList(mutableListOf<String?>())
        private val socket = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        private val thread = Thread {
            while (!socket.isClosed) {
                val c = try { socket.accept() } catch (e: java.io.IOException) { break }
                c.use { conn ->
                    val reader = conn.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    var range: String? = null
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
                    }
                    ranges += range
                    val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toIntOrNull()
                    val out = conn.getOutputStream()
                    fun send(code: String, from: Int) {
                        out.write("HTTP/1.1 $code\r\nContent-Length: ${body.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
                        try { out.write(body, from, body.size - from); out.flush() } catch (e: java.io.IOException) {}
                    }
                    when {
                        from != null && mode == "416" ->
                            out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        from != null && mode == "range" -> send("206 Partial Content", from)
                        else -> send("200 OK", 0)
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        val url get() = "http://127.0.0.1:${socket.localPort}/m.zip"
        override fun close() { socket.close(); thread.join(2000) }
    }

    private val modelZip = zip("top/" to null, "top/am/final.mdl" to kotlin.random.Random(1).let { r -> String(CharArray(200_000) { ('a' + r.nextInt(26)) }) }, "top/conf/model.conf" to "conf")
    private fun model(md5: String? = md5(modelZip)) = SpeechModels.Model("en", "Test", "m.zip", md5, modelZip.size.toLong())

    @Test
    fun downloadsChecksAndUnpacks() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            Server(modelZip, "range").use { s ->
                assertTrue(SpeechModels.fetch(root, s.url, model(), { _, _ -> }, { true }))
                assertEquals(listOf<String?>(null), s.ranges)
            }
            assertEquals("conf", File(root, "en/conf/model.conf").readText())
            assertTrue(File(root, "en/.ok").isFile)
            assertFalse(File(root, "en.zip.part").exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun resumesFromAKeptPart() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en.zip.part").writeBytes(modelZip.copyOf(1000))
            Server(modelZip, "range").use { s ->
                assertTrue(SpeechModels.fetch(root, s.url, model(), { _, _ -> }, { true }))
                assertEquals(listOf<String?>("bytes=1000-"), s.ranges)
            }
            assertTrue(File(root, "en/.ok").isFile)
        } finally { root.deleteRecursively() }
    }

    @Test
    fun aServerThatIgnoresRangeStartsAgain() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en.zip.part").writeBytes(modelZip.copyOf(1000))
            Server(modelZip, "whole").use { s -> assertTrue(SpeechModels.fetch(root, s.url, model(), { _, _ -> }, { true })) }
            assertEquals("conf", File(root, "en/conf/model.conf").readText())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun a416DropsThePart() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en.zip.part").writeBytes(modelZip.copyOf(1000))
            Server(modelZip, "416").use { s ->
                try { SpeechModels.fetch(root, s.url, model(), { _, _ -> }, { true }); fail("a 416 went on") }
                catch (e: SpeechModels.Failed) { assertTrue(e.message!!.contains("broke off")) }
            }
            assertFalse(File(root, "en.zip.part").exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun aWrongMd5IsThrownAway() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            Server(modelZip, "range").use { s ->
                try { SpeechModels.fetch(root, s.url, model("0".repeat(32)), { _, _ -> }, { true }); fail("a wrong md5 was unpacked") }
                catch (e: SpeechModels.Failed) { assertTrue(e.message!!.contains("came out wrong")) }
            }
            assertFalse(File(root, "en.zip.part").exists())
            assertFalse(File(root, "en/.ok").exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun aFreshCopyReplacesTheOldOne() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en/conf").mkdirs()
            File(root, "en/conf/model.conf").writeText("old")
            File(root, "en/stale.txt").writeText("old")
            File(root, "en/.ok").writeText("m.zip")
            Server(modelZip, "range").use { s -> assertTrue(SpeechModels.fetchFresh(root, s.url, model(), { _, _ -> }, { true })) }
            assertEquals("conf", File(root, "en/conf/model.conf").readText())
            assertFalse(File(root, "en/stale.txt").exists())
            assertTrue(File(root, "en/.ok").isFile)
            assertFalse(File(root, "fresh").exists())
            assertFalse(File(root, "en.old").exists())
        } finally { root.deleteRecursively() }
    }

    private fun failedSwap(oldPath: String, failMoves: Set<Int>, attempts: Int, staged: Boolean = true) {
        val root = Files.createTempDirectory("vru-swap").toFile()
        try {
            val previous = File(root, oldPath)
            previous.mkdirs()
            File(previous, ".ok").writeText("original")
            File(previous, "payload").writeText("usable")
            val fresh = File(root, "fresh/en")
            fresh.mkdirs()
            if (staged) File(fresh, ".ok").writeText("replacement")
            var step = 0
            try {
                SpeechModels.swapFresh(root, model()) { from, to ->
                    step++
                    step !in failMoves && from.renameTo(to)
                }
                fail("failed model replacement must not report success")
            } catch (_: SpeechModels.Failed) {}
            assertEquals(attempts, step)
            val saved = if (oldPath == "en.old" || 3 in failMoves) "en.old" else "en"
            assertEquals("original", File(root, "$saved/.ok").readText())
            assertEquals("usable", File(root, "$saved/payload").readText())
            SpeechModels.restoreOld(root, model())
            assertEquals("original", File(root, "en/.ok").readText())
            assertEquals("usable", File(root, "en/payload").readText())
            assertFalse(File(root, "en.old").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun backupFailurePreservesInstalledModel() = failedSwap("en", setOf(1), 1)
    @Test fun restoreFailureKeepsOnlyRecoverableCopy() = failedSwap("en.old", setOf(1), 1)
    @Test fun installationFailureRollsBack() = failedSwap("en", setOf(2), 3)
    @Test fun failedRollbackCanBeRecoveredOnNextRead() = failedSwap("en", setOf(2, 3), 3)
    @Test fun missingReadyMarkerLeavesLiveModelUntouched() = failedSwap("en", emptySet(), 0, false)

    /** 0.2.13 audit M8: a swap cut off between its two renames left only `en.old`; it goes back, ready, not deleted. */
    @Test
    fun aCutOffSwapPutsTheOldOneBack() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en.old/conf").mkdirs()
            File(root, "en.old/conf/model.conf").writeText("old")
            File(root, "en.old/.ok").writeText("m.zip")
            SpeechModels.restoreOld(root, model())
            assertEquals("old", File(root, "en/conf/model.conf").readText())
            assertTrue(File(root, "en/.ok").isFile)
            assertFalse(File(root, "en.old").exists())
            // With the model there, an en.old is left for the swap to clear, never put over it
            File(root, "en.old").mkdirs()
            SpeechModels.restoreOld(root, model())
            assertEquals("old", File(root, "en/conf/model.conf").readText())
            // A fresh copy after a cut-off swap still replaces it
            File(root, "en").renameTo(File(root, "en.gone")); File(root, "en.old").deleteRecursively(); File(root, "en.gone").renameTo(File(root, "en.old"))
            Server(modelZip, "range").use { s -> assertTrue(SpeechModels.fetchFresh(root, s.url, model(), { _, _ -> }, { true })) }
            assertEquals("conf", File(root, "en/conf/model.conf").readText())
            assertFalse(File(root, "en.old").exists())
        } finally { root.deleteRecursively() }
    }

    @Test
    fun aStoppedFreshCopyKeepsTheOldOne() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en/conf").mkdirs()
            File(root, "en/conf/model.conf").writeText("old")
            File(root, "en/.ok").writeText("m.zip")
            var reads = 0
            Server(modelZip, "range").use { s -> assertFalse(SpeechModels.fetchFresh(root, s.url, model(), { _, _ -> }, { reads++ < 1 })) }
            assertEquals("old", File(root, "en/conf/model.conf").readText())
            assertTrue(File(root, "en/.ok").isFile)
            assertTrue(File(root, "fresh/en.zip.part").length() > 0)
        } finally { root.deleteRecursively() }
    }

    @Test
    fun removeTakesTheModelAndItsParts() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            File(root, "en/conf").mkdirs()
            File(root, "en/conf/model.conf").writeText("old")
            File(root, "en/.ok").writeText("m.zip")
            File(root, "en.zip.part").writeText("p")
            File(root, "fresh").mkdirs(); File(root, "fresh/en.zip.part").writeText("p")
            File(root, "ja").mkdirs(); File(root, "ja/.ok").writeText("j.zip")
            SpeechModels.removeFrom(root, model())
            assertFalse(File(root, "en").exists())
            assertFalse(File(root, "en.zip.part").exists())
            assertFalse(File(root, "fresh/en.zip.part").exists())
            assertTrue(File(root, "ja/.ok").isFile)   // another language's model stays
        } finally { root.deleteRecursively() }
    }

    @Test
    fun stoppingKeepsThePart() {
        val root = Files.createTempDirectory("vrudl").toFile()
        try {
            var reads = 0
            Server(modelZip, "range").use { s -> assertFalse(SpeechModels.fetch(root, s.url, model(), { _, _ -> }, { reads++ < 1 })) }
            assertTrue(File(root, "en.zip.part").length() in 1 until modelZip.size)
            assertFalse(File(root, "en/.ok").exists())
        } finally { root.deleteRecursively() }
    }
}
