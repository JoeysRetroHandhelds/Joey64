package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The warm-up's cross-process metadata (CX-1220-018): gpu-family.txt and rule-games.txt, written whole by one process
 * and read by another. Interrupted writes and damaged files read as nothing, and the next write recovers.
 */
class PipelineWarmupMetaTest {
    @get:Rule val tmp = TemporaryFolder()
    private val snap = "fc3c9329b7cdd67cf7650abf63b9a580"
    private val snapJ = "15d1a2217cad61c39cfecbffa0703e25"

    private fun dir() = tmp.newFolder()

    @Test fun familyWrittenAndRead() {
        val f = File(dir(), "gpu-family.txt")
        PipelineWarmup.noteFamilyIn(f, "mali615")
        assertEquals("mali615", PipelineWarmup.readFamily(f))
        assertFalse(File(f.path + ".tmp").exists())
    }

    // A write cut off before its rename: the temp file is left, the reader still sees the old file (or none)
    @Test fun tempLeftByADeadWriterIsIgnoredThenReplaced() {
        val d = dir(); val f = File(d, "gpu-family.txt")
        File(f.path + ".tmp").writeText("mal")
        assertNull(PipelineWarmup.readFamily(f))
        PipelineWarmup.noteFamilyIn(f, "mali615")
        assertEquals("mali615", PipelineWarmup.readFamily(f))
        assertFalse(File(f.path + ".tmp").exists())
    }

    @Test fun tempLeftBesideAGoodFileKeepsTheGoodFile() {
        val d = dir(); val f = File(d, "gpu-family.txt")
        PipelineWarmup.noteFamilyIn(f, "adreno740")
        File(f.path + ".tmp").writeText("garbage")
        assertEquals("adreno740", PipelineWarmup.readFamily(f))
    }

    // After a power loss without fsync the renamed file can be empty or cut short: nothing, and the next run rewrites it
    @Test fun damagedFamilyReadsAsNothingAndIsRewritten() {
        val f = File(dir(), "gpu-family.txt")
        for (bad in listOf("", "\n", "mali6\u0000\u0000", "Mali-G615", "615")) {
            f.writeText(bad)
            assertNull(bad, PipelineWarmup.readFamily(f))
            PipelineWarmup.noteFamilyIn(f, "mali615")
            assertEquals("mali615", PipelineWarmup.readFamily(f))
        }
    }

    @Test fun ruleGamesWrittenAndRead() {
        val f = File(dir(), "rule-games.txt")
        PipelineWarmup.noteRuleGamesIn(f, listOf(snapJ, snap).sorted())
        assertEquals(listOf(snapJ, snap).sorted(), PipelineWarmup.readRuleGames(f))
    }

    // A cut-short list keeps only whole MD5s; the next kick sees it differ and rewrites the whole list
    @Test fun truncatedRuleGamesRecoverAtTheNextKick() {
        val f = File(dir(), "rule-games.txt")
        val games = listOf(snapJ, snap).sorted()
        f.writeText(games[0] + "\n" + games[1].take(20))
        assertEquals(listOf(games[0]), PipelineWarmup.readRuleGames(f))
        PipelineWarmup.noteRuleGamesIn(f, games)
        assertEquals(games, PipelineWarmup.readRuleGames(f))
    }

    @Test fun emptyOrGarbledRuleGamesReadAsNone() {
        val f = File(dir(), "rule-games.txt")
        f.writeText(""); assertTrue(PipelineWarmup.readRuleGames(f).isEmpty())
        f.writeText("\u0000\u0000\u0000"); assertTrue(PipelineWarmup.readRuleGames(f).isEmpty())
        assertTrue(PipelineWarmup.readRuleGames(File(f.path + ".missing")).isEmpty())
    }

    @Test fun noRuleGamesRemovesTheFile() {
        val f = File(dir(), "rule-games.txt")
        PipelineWarmup.noteRuleGamesIn(f, listOf(snap))
        PipelineWarmup.noteRuleGamesIn(f, emptyList())
        assertFalse(f.exists())
    }

    // An unchanged list isn't rewritten (each kick would otherwise touch the file the second warm-up reads)
    @Test fun unchangedListIsNotRewritten() {
        val f = File(dir(), "rule-games.txt")
        PipelineWarmup.noteRuleGamesIn(f, listOf(snap))
        f.setLastModified(1_000_000L)
        PipelineWarmup.noteRuleGamesIn(f, listOf(snap))
        assertEquals(1_000_000L, f.lastModified())
    }

    // Writers racing in one process (two kicks from the IO pool) end with one whole file, never a mix
    @Test fun concurrentWritersLeaveAWholeFile() {
        val f = File(dir(), "rule-games.txt")
        val a = listOf(snap); val b = listOf(snapJ, snap).sorted()
        val threads = (0 until 8).map { i -> Thread { repeat(200) { PipelineWarmup.writeWhole(f, (if (i % 2 == 0) a else b).joinToString("\n", postfix = "\n")) } } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        val got = PipelineWarmup.readRuleGames(f)
        assertTrue(got.toString(), got == a || got == b)
        assertEquals(f.readText(), got.joinToString("\n", postfix = "\n"))
    }

    // A reader during writes always sees an old or a new whole file
    @Test fun readerNeverSeesAPartialFile() {
        val f = File(dir(), "gpu-family.txt")
        PipelineWarmup.writeWhole(f, "mali615\n")
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val w = Thread { var n = 0; while (!stop.get()) PipelineWarmup.writeWhole(f, if (n++ % 2 == 0) "adreno740\n" else "mali615\n") }
        w.start()
        // Windows takes the old name away for a moment while it replaces a file (Android's rename(2) never does), so there an
        // open that finds no file is tried again; what a read does return must still be whole.
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")
        fun read(): String {
            while (true) try { return f.readText() } catch (e: java.io.FileNotFoundException) { if (!windows) throw e }
        }
        try {
            repeat(5000) { val v = read(); assertTrue("read $v", v == "mali615\n" || v == "adreno740\n") }
        } finally { stop.set(true); w.join() }
    }
}
