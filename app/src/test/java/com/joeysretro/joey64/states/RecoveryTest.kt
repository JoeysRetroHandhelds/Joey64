package com.joeysretro.joey64.states

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Each game's own recovery state (2026-11-12, F3), and the move of the old single one into its game's folder. */
class RecoveryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun newStateIsUsableBeforePictureAndNeverShowsAnOlderFrame() {
        val root = tmp.newFolder("recovery")
        val dir = GameStates.Recovery.dirIn(root, "DKR")
        val picture = File(dir, "picture.png")
        GameStates.Recovery.write(dir, "DKR", byteArrayOf(1)) { byteArrayOf(42) }
        assertArrayEquals(byteArrayOf(42), picture.readBytes())
        GameStates.Recovery.write(dir, "DKR", byteArrayOf(2, 3)) {
            assertEquals(2L, GameStates.Recovery.findIn(root, "DKR")!!.size)
            assertFalse(picture.exists())
            null
        }
        assertFalse(picture.exists())
    }

    @Test fun failedPreviewDoesNotFailTheRecoverySave() {
        val dir = tmp.newFolder("game")
        for (error in listOf(java.io.IOException(), IllegalArgumentException(), OutOfMemoryError())) {
            GameStates.Recovery.write(dir, "DKR", byteArrayOf(7)) { throw error }
            assertArrayEquals(byteArrayOf(7), File(dir, "state").readBytes())
            assertFalse(File(dir, "picture.png").exists())
        }
    }

    @Test fun failedStateWriteKeepsPriorSaveAndPropagatesTheFailure() {
        val dir = tmp.newFolder("game")
        GameStates.Recovery.write(dir, "DKR", byteArrayOf(1)) { byteArrayOf(42) }
        assertTrue(File(dir, "state.part").mkdir())
        try {
            GameStates.Recovery.write(dir, "DKR", byteArrayOf(2)) { error("unexpected capture") }
            org.junit.Assert.fail("A failed state write must reach the caller")
        } catch (_: java.io.IOException) {
            assertArrayEquals(byteArrayOf(1), File(dir, "state").readBytes())
            assertArrayEquals(byteArrayOf(42), File(dir, "picture.png").readBytes())
        }
    }

    @Test fun aStateWithoutItsDetailsIsShownByWhatTheFileSays() {
        val root = tmp.newFolder("recovery")
        val dir = GameStates.Recovery.dirIn(root, "DKR")
        for (first in listOf(true, false)) {
            if (!first) {
                assertTrue(File(dir, "info.properties.part").delete())
                GameStates.Recovery.write(dir, "DKR", byteArrayOf(1), "background") { null }
                assertEquals("background", GameStates.Recovery.findIn(root, "DKR")!!.trigger)
            } else dir.mkdirs()
            assertTrue(File(dir, "info.properties.part").mkdir())
            GameStates.Recovery.write(dir, "DKR", byteArrayOf(1, 2, 3), "timer") { null }
            val r = GameStates.Recovery.findIn(root, "DKR")!!
            assertEquals(3L, r.size); assertNull(r.trigger); assertFalse(r.answered)
            assertEquals(File(dir, "state").lastModified(), r.savedAt)
            assertEquals(1, GameStates.Recovery.allIn(root).size)
        }
        // Details left from an earlier state: the app was killed before it wrote this one's.
        assertTrue(File(dir, "info.properties.part").delete())
        File(dir, "info.properties").writeText("save_name=DKR\nsaved_at=100\ntrigger=background\n")
        assertTrue(File(dir, "info.properties").setLastModified(File(dir, "state").lastModified() - 60_000))
        assertNull(GameStates.Recovery.findIn(root, "DKR")!!.trigger)
    }

    @Test fun anAnswerNeverStandsBesideANewerState() {
        val root = tmp.newFolder("recovery")
        val dir = GameStates.Recovery.dirIn(root, "DKR")
        val state = File(dir, "state"); val info = File(dir, "info.properties")
        GameStates.Recovery.write(dir, "DKR", byteArrayOf(1), "timer") { null }
        GameStates.Recovery.answered(dir)
        assertTrue(GameStates.Recovery.findIn(root, "DKR")!!.answered)
        // The next one is in place and the app ends before its details are: the old ones are gone by then, whatever the dates
        // say, those the version before wrote too.
        val lines = info.readText()
        for (old in listOf(lines, "save_name=DKR\nsaved_at=7\nanswered=true\n")) for (later in listOf(0L, 1L, 1500L, -60_000L)) {
            state.writeBytes(byteArrayOf(1)); info.writeText(old)
            assertTrue(GameStates.Recovery.findIn(root, "DKR")!!.answered)
            // Stopped at the new state's last step, here by something in its place.
            val at = info.lastModified()
            state.delete(); File(state, "x").mkdirs()
            assertThrows(java.io.IOException::class.java) { GameStates.Recovery.write(dir, "DKR", byteArrayOf(2), "timer") { null } }
            state.deleteRecursively()
            state.writeBytes(byteArrayOf(2)); assertTrue(state.setLastModified(at + later))
            val r = GameStates.Recovery.findIn(root, "DKR")!!
            assertFalse("$later ms later", r.answered); assertNull(r.trigger)
            assertEquals(state.lastModified(), r.savedAt)
            assertTrue(GameStates.Recovery.toOffer(GameStates.Recovery.allIn(root)) { it } != null)
        }
        // Not now for that one holds, and what a play notes on it too.
        GameStates.Recovery.answered(dir)
        assertTrue(GameStates.Recovery.findIn(root, "DKR")!!.answered)
        GameStates.Recovery.playStarts(dir, fromIt = true, now = 5L)
        assertEquals(5L, GameStates.Recovery.findIn(root, "DKR")!!.backAt)
    }

    @Test fun detailsFromTheVersionBeforeStillCount() {
        val root = tmp.newFolder("recovery")
        val dir = GameStates.Recovery.dirIn(root, "DKR")
        write(dir, "DKR", 7L, byteArrayOf(1))
        File(dir, "info.properties").appendText("trigger=timer\nanswered=true\n")
        val r = GameStates.Recovery.findIn(root, "DKR")!!
        assertTrue(r.answered); assertEquals("timer", r.trigger); assertEquals(7L, r.savedAt)
    }

    private fun write(dir: File, name: String, at: Long, bytes: ByteArray) {
        dir.mkdirs()
        File(dir, "state").writeBytes(bytes)
        File(dir, "info.properties").writeText("save_name=$name\nsaved_at=$at\n")
    }

    @Test fun oldSingleStateMovesUnchangedIntoItsGamesFolder() {
        val root = tmp.newFolder("recovery")
        val bytes = ByteArray(5000) { (it * 7).toByte() }
        write(root, "Legend of Zelda, The - Ocarina of Time (USA)", 100L, bytes)
        val found = GameStates.Recovery.allIn(root)
        assertEquals(1, found.size)
        assertEquals("Legend of Zelda, The - Ocarina of Time (USA)", found[0].saveName)
        assertEquals(100L, found[0].savedAt)
        assertEquals(5000L, found[0].size)
        assertFalse(File(root, "state").exists())
        assertFalse(File(root, "info.properties").exists())
        val moved = File(GameStates.Recovery.dirIn(root, found[0].saveName), "state")
        assertArrayEquals(bytes, moved.readBytes())
    }

    @Test fun clearingOneGameKeepsTheOthers() {
        val root = tmp.newFolder("recovery")
        write(GameStates.Recovery.dirIn(root, "OoT"), "OoT", 100L, byteArrayOf(1))
        write(GameStates.Recovery.dirIn(root, "MK64"), "MK64", 200L, byteArrayOf(2))
        assertEquals(listOf("MK64", "OoT"), GameStates.Recovery.allIn(root).map { it.saveName })
        GameStates.Recovery.clear(GameStates.Recovery.dirIn(root, "MK64"))
        assertNull(GameStates.Recovery.findIn(root, "MK64"))
        assertTrue(GameStates.Recovery.findIn(root, "OoT") != null)
        assertEquals(listOf("OoT"), GameStates.Recovery.allIn(root).map { it.saveName })
    }

    @Test fun oldStateOlderThanTheGamesOwnIsDropped() {
        val root = tmp.newFolder("recovery")
        write(GameStates.Recovery.dirIn(root, "OoT"), "OoT", 300L, byteArrayOf(9))
        write(root, "OoT", 100L, byteArrayOf(1))
        val r = GameStates.Recovery.findIn(root, "OoT")!!
        assertEquals(300L, r.savedAt)
        assertFalse(File(root, "state").exists())
    }

    private val r get() = GameStates.Recovery
    private fun left(root: File, name: String = "DKR", trigger: String? = "background"): File =
        r.dirIn(root, name).also { r.write(it, name, byteArrayOf(1), trigger) { null } }

    @Test fun onlyAGameLeftAndNeverBackClosedInTheBackground() {
        val root = tmp.newFolder("recovery")
        val dir = left(root)
        val at = r.findIn(root, "DKR")!!
        assertTrue(at.closedInBackground); assertEquals(at.savedAt, at.playedFrom)
        // In front again, then a crash before the next state: closed while playing, counted from the return
        r.cameBack(dir, at.savedAt + 3_600_000L)
        val back = r.findIn(root, "DKR")!!
        assertFalse(back.closedInBackground); assertEquals(at.savedAt, back.savedAt); assertEquals(at.savedAt + 3_600_000L, back.playedFrom)
        r.cameBack(dir, at.savedAt + 9_000_000L)   // paused and on again: still counted from the first return
        assertEquals(back, r.findIn(root, "DKR"))
        // Left again
        left(root); assertTrue(r.findIn(root, "DKR")!!.closedInBackground)
        for (t in listOf("periodic", "restart", null)) {
            left(root, trigger = t); r.cameBack(dir, Long.MAX_VALUE)
            r.findIn(root, "DKR")!!.let { assertFalse("$t", it.closedInBackground); assertEquals(t, it.trigger); assertEquals(it.savedAt, it.playedFrom) }
        }
    }

    @Test fun aNewPlaysCrashIsNotTheOldPlaysBackgroundClose() {
        val root = tmp.newFolder("recovery")
        for (t in listOf("background", "periodic")) {
            val dir = left(root, trigger = t); val at = r.findIn(root, "DKR")!!.savedAt
            r.playStarts(dir, true, at + 60_000L)      // Continue: what's lost counts from this start
            r.findIn(root, "DKR")!!.let { assertFalse(it.closedInBackground); assertEquals(at + 60_000L, it.playedFrom) }
            left(root, trigger = t); r.playStarts(dir, false, Long.MAX_VALUE)   // Play from the in-game save: the state is an older play's
            r.findIn(root, "DKR")!!.let { assertFalse(it.closedInBackground); assertEquals(it.savedAt, it.playedFrom) }
        }
        r.playStarts(r.dirIn(root, "none"), true, 5L); assertFalse(r.dirIn(root, "none").exists())
    }

    @Test fun aStateWithoutATriggerKeepsTheOldText() {
        val root = tmp.newFolder("recovery")
        write(r.dirIn(root, "OoT"), "OoT", 100L, byteArrayOf(1))
        r.findIn(root, "OoT")!!.let { assertFalse(it.closedInBackground); assertEquals(100L, it.playedFrom) }
    }

    @Test fun notNowHoldsForThatStateOnly() {
        val root = tmp.newFolder("recovery")
        fun offer() = r.toOffer(r.allIn(root)) { it }?.first?.saveName
        val oot = left(root, "OoT"); val mk = r.dirIn(root, "MK64"); write(mk, "MK64", 100L, byteArrayOf(2))
        val at = r.findIn(root, "OoT")!!.savedAt
        assertEquals("OoT", offer())
        r.answered(oot, at - 1); assertEquals("OoT", offer())        // the question was about an older one
        r.answered(oot, at); assertEquals("MK64", offer())
        r.answered(mk, 100L); assertNull(offer())
        // Kept as it was, on the Saves page and through the next plays
        for (fromIt in listOf(false, true)) {
            r.playStarts(oot, fromIt, at + 5L); r.cameBack(oot, at + 9L)
            r.findIn(root, "OoT")!!.let { assertTrue(it.answered); assertEquals(at, it.savedAt); assertEquals(1L, it.size) }
            assertNull(offer())
        }
        left(root, "OoT"); assertEquals("OoT", offer())              // a newer one is a new question
    }

    @Test fun aGameNotInTheLibraryWaitsAndDoesntHideAnother() {
        val outside = GameStates.Recovery("From a frontend", 300L); val b = GameStates.Recovery("MK64", 100L)
        val library = mapOf("MK64" to 7)
        assertEquals(b to 7, r.toOffer(listOf(outside, b), library::get))
        assertNull(r.toOffer(listOf(outside), library::get))
    }
}
