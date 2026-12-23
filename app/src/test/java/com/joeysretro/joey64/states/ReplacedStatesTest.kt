package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.library.ImportStateBackup
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The Saves page's Replaced save states ([ReplacedStates]). */
class ReplacedStatesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Game (USA)"
    private val space get() = DirSpace(tmp.root)
    private fun file(p: String) = File(tmp.root, p)
    private fun write(p: String, text: String) = file(p).apply { parentFile!!.mkdirs() }.writeText(text)
    private fun list(s: FileSpace = space) = ReplacedStates.list(s.list(listOf("backups")), game)
    private fun entry(name: String, size: Long = 5) = SpaceEntry(name, false, size, 0)

    private class Killed : Error()

    /** The process ends at the nth change to the folder. */
    private class Cut(val real: DirSpace, val at: Int) : FileSpace by real {
        var n = 0
        private fun step() { if (++n == at) throw Killed() }
        override fun rename(path: List<String>, newName: String): Boolean { step(); return real.rename(path, newName) }
        override fun delete(path: List<String>): Boolean { step(); return real.delete(path) }
        override fun openWrite(path: List<String>): OutputStream { step(); return real.openWrite(path) }
    }

    /** Slot 1 "old" was replaced by "new", as an import does it. */
    private fun imported() {
        write("states/$game.state", "old"); write("states/$game.state.png", "old picture")
        assertTrue(ImportStateBackup.keep(space, "$game.state"))
        write("states/$game.state", "newer"); write("states/$game.state.png", "new picture")
    }

    @Test fun readsWhatAnImportKept() {
        imported()
        val k = list().single()
        assertEquals(1, k.slot); assertEquals(3L, k.size); assertTrue(k.hasPicture)
        assertTrue(Math.abs(System.currentTimeMillis() - k.at) < 60_000)
        assertEquals("old picture", String(ReplacedStates.picture(space, k)!!))
    }

    @Test fun onlyThisGamesNewestFirstThenBySlot() {
        val p = "Before import 2026-12-22 1946"
        val got = ReplacedStates.list(listOf(
            entry("${p}45 $game.state1"), entry("${p}45 $game.state"), entry("${p}45 $game.state.auto"), entry("${p}45 $game.state.auto2"),
            entry("${p}50 $game.state11"), entry("${p}45 (2) $game.state"),
            // Not kept states of this game: another's, a picture alone, an empty file, bad times, no slot, a save backup.
            entry("${p}45 Game (USA) (Rev 1).state"), entry("${p}45 $game.state2.png"), entry("${p}45 $game.state3", 0), entry("Before import 2026-13-22 194645 $game.state"),
            entry("Before import $game.state"), entry("${p}45 $game.state0"), entry("$game 2026-12-22 1946.srm"), entry("${p}45 $game.state4.joey64-part"),
            // Two files of one name.
            entry("${p}45 $game.state5"), entry("${p}45 $game.state5")), game)
        assertEquals(listOf(12, 0, StateSlots.auto(2), 1, 1, 2), got.map { it.slot })
    }

    @Test fun aGameWhoseNameStartsWithANumber() {
        val e = listOf(entry("Before import 2026-12-22 194645 (2) Game.state"))
        assertEquals(1, ReplacedStates.list(e, "(2) Game").single().slot)
        assertEquals(1, ReplacedStates.list(e, "Game").single().slot)
    }

    @Test fun puttingItBackSwapsTheTwoAndBackAgain() {
        imported()
        assertTrue(ReplacedStates.put(space, game, list().single(), 1, true))
        assertEquals("old", file("states/$game.state").readText()); assertEquals("old picture", file("states/$game.state.png").readText())
        val other = list().single()
        assertEquals("newer", file("backups/${other.file}").readText()); assertEquals("new picture", file("backups/${other.file}.png").readText())
        assertTrue(ReplacedStates.put(space, game, other, 1, true))
        assertEquals("newer", file("states/$game.state").readText())
        assertEquals(1, list().size)
        assertEquals(setOf("$game.state", "$game.state.png"), file("states").list()!!.toSet())
    }

    @Test fun intoAnEmptySlotLeavesTheOthers() {
        imported()
        assertEquals(2, ReplacedStates.firstEmpty(listOf(1, 3)))
        assertTrue(ReplacedStates.put(space, game, list().single(), 2, false))
        assertEquals("newer", file("states/$game.state").readText()); assertEquals("old", file("states/$game.state1").readText())
        assertEquals("old picture", file("states/$game.state1.png").readText())
        assertTrue(list().isEmpty()); assertNull(ReplacedStates.firstEmpty((1..12).toList()))
    }

    @Test fun aSlotThatFilledMeanwhileIsLeftAlone() {
        imported(); write("states/$game.state1", "someone else's")
        assertFalse(ReplacedStates.put(space, game, list().single(), 2, false))
        assertEquals("someone else's", file("states/$game.state1").readText()); assertEquals(1, list().size)
    }

    @Test fun withoutAPictureTheOldPictureGoes() {
        imported(); val k = list().single(); file("backups/${k.file}.png").delete()
        assertTrue(ReplacedStates.put(space, game, list().single(), 1, true))
        assertEquals("old", file("states/$game.state").readText()); assertFalse(file("states/$game.state.png").exists())
    }

    @Test fun theSlotStaysWhenItCantBeKept() {
        imported()
        assertFalse(ReplacedStates.put(space, game, list().single(), 1, true) { _, _ -> false })
        assertEquals("newer", file("states/$game.state").readText()); assertEquals(1, list().size)
    }

    @Test fun aStaleRowOrAShortReadDoesNothing() {
        imported(); val k = list().single()
        val short = object : FileSpace by space { override fun openRead(path: List<String>) = if (path.last() == k.file) "ol".byteInputStream() else space.openRead(path) }
        assertFalse(ReplacedStates.put(short, game, k, 1, true))
        file("backups/${k.file}").delete()
        assertFalse(ReplacedStates.put(space, game, k, 1, true))
        assertEquals("newer", file("states/$game.state").readText())
    }

    @Test fun aFullFolderLosesNothing() {
        for (which in listOf("backups", "states")) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }; imported()
            val full = object : FileSpace by space {
                override fun openWrite(path: List<String>): OutputStream =
                    if (path.first() == which) throw IOException("ENOSPC") else space.openWrite(path)
            }
            assertFalse(ReplacedStates.put(full, game, list().single(), 1, true))
            assertEquals("newer", file("states/$game.state").readText())
            assertTrue(list().any { file("backups/${it.file}").readText() == "old" })
        }
    }

    @Test fun cutOffAnywhereBothAreStillThere() {
        var at = 0; var finished = false
        while (!finished) {
            at++; tmp.root.listFiles()!!.forEach { it.deleteRecursively() }; imported()
            finished = try { ReplacedStates.put(Cut(space, at), game, list().single(), 1, true) } catch (e: Killed) { false }
            GameStates.healCutWrites(space, game, space.list(listOf("states")).map { it.name })
            val all = list().map { file("backups/${it.file}").readText() } + file("states/$game.state").takeIf { it.exists() }?.readText()
            assertTrue("cut at $at: $all", "old" in all && "newer" in all)
            assertTrue("cut at $at: the slot is there", file("states/$game.state").exists())
        }
        assertTrue("$at steps", at > 8)
    }

    @Test fun deleteTakesThePictureToo() {
        imported(); assertTrue(ReplacedStates.delete(space, list().single()))
        assertTrue(file("backups").list()!!.none { it.startsWith("Before import") }); assertEquals("newer", file("states/$game.state").readText())
    }
}
