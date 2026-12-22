package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Saves by hand kept in Joey64's own storage first, then put in the data folder ([SlotSaves]). */
class SlotSavesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Game (USA)"
    private lateinit var data: File
    private lateinit var own: File
    private val dir get() = File(own, game)

    private class Killed : Error()

    /** A data folder that can be full, gone, or where the process ends at the nth change. */
    private class Folder(val real: DirSpace) : FileSpace by real {
        var full = false; var gone = false; var killAt = -1; var changes = 0
        var beforeWrite: (String) -> Unit = {}
        private fun step() { changes++; if (killAt in 1..changes) throw Killed() }
        override fun list(dir: List<String>) = if (gone) emptyList() else real.list(dir)
        override fun exists(path: List<String>) = !gone && real.exists(path)
        override fun entry(path: List<String>) = if (gone) null else real.entry(path)
        override fun openRead(path: List<String>) = if (gone) null else real.openRead(path)
        override fun rename(path: List<String>, newName: String): Boolean { step(); return !gone && real.rename(path, newName) }
        override fun delete(path: List<String>): Boolean { step(); return !gone && real.delete(path) }
        override fun setModified(path: List<String>, time: Long): Boolean { step(); return !gone && real.setModified(path, time) }
        override fun openWrite(path: List<String>): OutputStream {
            beforeWrite(path.last()); step()
            if (gone) throw IOException("no folder")
            val out = real.openWrite(path)
            if (!full) return out
            return object : OutputStream() {
                override fun write(b: Int) = throw IOException("ENOSPC")
                override fun write(b: ByteArray) { out.write(b, 0, b.size / 2); throw IOException("ENOSPC") }
                override fun close() = out.close()
            }
        }
    }

    private lateinit var folder: Folder
    private var shared = SlotSaves.Shared()
    private val view = Any()
    private lateinit var s: SlotSaves

    private fun open(): SlotSaves = SlotSaves(folder, game, dir, view, shared, { c, _ -> c })
    /** A new process: nothing in memory. */
    private fun restart() { shared = SlotSaves.Shared(); SlotSaves.sweep(own); folder.killAt = -1; folder.changes = 0; s = open() }

    @Before fun setUp() {
        data = tmp.newFolder("data"); own = tmp.newFolder("own")
        File(data, "states").mkdirs()
        folder = Folder(DirSpace(data)); s = open(); look()
    }

    private fun look() = s.lookAtAll(folder.list(listOf("states")).associateBy { it.name })
    private fun mem(v: Int) = ByteArray(5000) { (it * v).toByte() }
    private var clock = 1_700_000_000_000L
    private fun save(slot: Int, v: Int): Boolean { clock += 5000; return s.stage(slot, mem(v), byteArrayOf(v.toByte()), null, byteArrayOf(9, v.toByte()), clock) }
    private fun file(slot: Int) = File(data, "states/" + StateSlots.fileName(game, slot))
    private fun inFolder(slot: Int): Int? = file(slot).takeIf { it.exists() }?.let { f ->
        val p = StateFormat.read(f.readBytes())!!
        val v = p.achv!!.first().toInt()
        assertArrayEquals(mem(v), p.mem); assertArrayEquals(byteArrayOf(9, v.toByte()), File(f.path + ".png").readBytes())
        v
    }
    /** What a player finds in [slot]: the staged save, else the folder's, read as the app reads it. */
    private fun shown(slot: Int): Int? = s.staged(slot)?.let { st ->
        val p = st.parts(); val v = p.achv!!.first().toInt()
        assertArrayEquals(mem(v), p.mem); assertArrayEquals(byteArrayOf(9, v.toByte()), s.picture(st)); v
    } ?: run {
        GameStates.healCutWrites(folder.real, game, File(data, "states").list()!!.toList())
        file(slot).takeIf { it.exists() }?.let { StateFormat.read(it.readBytes())!!.achv!!.first().toInt() }
    }
    private fun leftovers() = File(data, "states").list()!!.filter { it.endsWith(".part") || it.endsWith(".old") || it.endsWith(".next") }

    @Test fun aSaveIsItsSlotBeforeAndAfterTheCommit() {
        assertTrue(save(3, 1))
        assertEquals(1, shown(3)); assertNull(inFolder(3))
        assertEquals(listOf(game), SlotSaves.waitingIn(own))
        assertTrue(s.commitAll())
        assertNull(s.staged(3)); assertEquals(1, inFolder(3))
        assertEquals(clock, file(3).lastModified())
        assertTrue(SlotSaves.waitingIn(own).isEmpty()); assertTrue(leftovers().isEmpty())
    }

    @Test fun quickSavesToOneSlotAndSeveralEndNewest() {
        for (v in 1..4) assertTrue(save(1, v))
        assertTrue(save(2, 5)); assertTrue(save(7, 6))
        assertEquals(4, shown(1)); assertEquals(5, shown(2)); assertEquals(6, shown(7))
        assertTrue(s.commitAll())
        assertEquals(4, inFolder(1)); assertEquals(5, inFolder(2)); assertEquals(6, inFolder(7))
    }

    @Test fun aSaveDuringACommitWinsWhereverItLands() {
        save(1, 1); s.commitAll()
        for (at in listOf(".part", ".next")) {
            save(1, 2)
            var once = true
            folder.beforeWrite = { if (once && it.endsWith(at)) { once = false; assertTrue(save(1, 3)) } }
            s.commitAll()
            folder.beforeWrite = {}
            assertEquals(3, shown(1))
            assertTrue(s.commitAll()); assertEquals(3, inFolder(1)); assertTrue(leftovers().isEmpty())
            assertEquals(2, s.undo()!!.let { s.commitAll(); inFolder(1) })
        }
    }

    @Test fun undoBeforeTheCommit() {
        save(1, 1); s.commitAll(); val at = file(1).lastModified()
        save(1, 2)
        assertEquals(1 to at, s.undoPending()); assertEquals(1 to at, s.undo())
        assertEquals(1, shown(1)); assertNull(s.undo()); assertNull(s.undoPending())
        // An empty slot goes back to empty.
        save(4, 3); assertEquals(4 to null, s.undo()); assertNull(shown(4))
        assertTrue(s.commitAll()); assertNull(inFolder(4)); assertEquals(1, inFolder(1))
    }

    @Test fun undoAfterTheCommit() {
        save(1, 1); s.commitAll(); val at = file(1).lastModified()
        save(1, 2); s.commitAll(); assertEquals(2, inFolder(1))
        assertEquals(1 to at, s.undoPending()); assertEquals(1 to at, s.undo())
        assertEquals(1, inFolder(1)); assertEquals(at, file(1).lastModified())
        save(4, 3); s.commitAll(); assertEquals(4 to null, s.undo()); assertNull(inFolder(4))
    }

    @Test fun undoOfAQuickSecondSaveGivesTheFirst() {
        save(1, 1); s.commitAll()
        for (committed in listOf(false, true)) {
            save(1, 2); val at = clock; save(1, 3)
            if (committed) { s.commitAll(); assertEquals(3, inFolder(1)) }
            assertEquals(1 to at, s.undo()); assertEquals(2, shown(1))
            s.commitAll(); assertEquals(2, inFolder(1))
        }
    }

    @Test fun undoDuringACommitIsNotUndoneByIt() {
        save(1, 1); s.commitAll(); save(1, 2)
        folder.beforeWrite = { if (it.endsWith(".next")) assertNotNull(s.undo()) }
        s.commitAll(); folder.beforeWrite = {}
        assertEquals(1, shown(1)); assertEquals(1, inFolder(1)); assertTrue(leftovers().isEmpty())
    }

    @Test fun aProcessKilledAtEveryPointKeepsTheNewSaveAndTheNextStartFinishes() {
        var n = 1
        while (true) {
            save(1, 1); s.commitAll(); save(1, 2)
            folder.changes = 0; folder.killAt = n
            val killed = try { s.commitAll(); false } catch (e: Killed) { true }
            restart()
            assertEquals("killed at change $n", 2, shown(1))
            assertTrue(s.commitAll()); assertEquals("killed at change $n", 2, inFolder(1))
            // Never kept aside as another device's: a cut-off write of our own isn't one.
            if (!killed) break
            n++
        }
        assertTrue("$n changes", n > 5)
    }

    @Test fun aHalfMadeSaveIsNotOneAndTheSlotStays() {
        save(1, 1); s.commitAll()
        File(dir, "next-99").mkdirs(); File(dir, "next-99/mem").writeBytes(mem(5))
        restart(); assertEquals(1, shown(1)); assertFalse(File(dir, "next-99").exists())
        // Bytes that never reached the storage (power lost): not a save.
        save(1, 2); File(s.staged(1)!!.dir, "mem").writeBytes(ByteArray(10))
        assertEquals(1, shown(1))
    }

    @Test fun ownStorageFullLeavesTheSlotAndSaysNo() {
        save(1, 1)
        File(own, "blocked").writeText("x")
        val broken = SlotSaves(folder, "blocked", File(own, "blocked"), view, SlotSaves.Shared(), { c, _ -> c })
        assertFalse(broken.stage(1, mem(2), null, null, null, clock))
        assertEquals(1, shown(1))
    }

    @Test fun aFullOrMissingFolderKeepsTheSaveTellsOnceAndGoesInLater() {
        save(1, 1); s.commitAll()
        for (gone in listOf(false, true)) {
            save(1, 2)
            val told = ArrayList<Pair<Int, Long>>()
            if (gone) folder.gone = true else folder.full = true
            repeat(3) { assertFalse(s.commitAll { slot, need -> told += slot to need }) }
            assertEquals(1, told.size); assertEquals(1, told[0].first); assertTrue(told[0].second > 0)
            assertEquals(2, shown(1))
            folder.gone = false; folder.full = false
            assertEquals(1, StateFormat.read(file(1).readBytes())!!.achv!!.first().toInt())
            assertTrue(s.commitAll()); assertEquals(2, inFolder(1)); assertTrue(leftovers().isEmpty())
            s.undo(); s.commitAll(); assertEquals(1, inFolder(1))
        }
    }

    @Test fun undoNeverTakesAnUnreadableOldSaveForAnEmptySlot() {
        save(1, 1); s.commitAll(); save(1, 2)
        folder.gone = true; s.commitAll(); folder.gone = false
        val back = s.undo()
        assertNotNull(back); assertEquals(1, shown(1)); s.commitAll(); assertEquals(1, inFolder(1))
    }

    @Test fun oneSlotThatCannotGoInDoesNotStopTheOthers() {
        save(1, 1); save(2, 2)
        var first = true
        folder.beforeWrite = { if (first && it.endsWith(".part")) { first = false; throw IOException("once") } }
        assertFalse(s.commitAll()); assertEquals(1, shown(1)); assertEquals(2, inFolder(2))
        assertTrue(s.commitAll()); assertEquals(1, inFolder(1))
    }

    private fun backups() = File(data, "backups").listFiles().orEmpty().filter { !it.name.startsWith(".") && !it.name.endsWith(".png") }

    @Test fun aFileAnotherDeviceChangedIsKeptBeforeItIsReplaced() {
        save(1, 1); s.commitAll(); save(1, 2)
        file(1).writeBytes(StateFormat.wrap(mem(7), byteArrayOf(7))); file(1).setLastModified(clock + 60_000)
        assertTrue(s.commitAll()); assertEquals(2, inFolder(1))
        assertEquals(1, backups().size)
        assertEquals(7, StateFormat.read(backups()[0].readBytes())!!.achv!!.first().toInt())
        // One that appears in a slot that was empty too, and after a restart.
        save(5, 3); file(5).writeBytes(StateFormat.wrap(mem(8), byteArrayOf(8)))
        restart(); assertTrue(s.commitAll()); assertEquals(3, inFolder(5)); assertEquals(2, backups().size)
    }

    @Test fun oneThatCannotBeKeptIsNotReplaced() {
        save(1, 1); s.commitAll()
        s = SlotSaves(folder, game, dir, view, shared, { c, _ -> c }, keepOld = { _, _ -> false })
        save(1, 2)
        file(1).writeBytes(StateFormat.wrap(mem(7), byteArrayOf(7))); file(1).setLastModified(clock + 60_000)
        assertFalse(s.commitAll())
        assertEquals(7, StateFormat.read(file(1).readBytes())!!.achv!!.first().toInt()); assertEquals(2, shown(1))
    }

    @Test fun ourOwnFilesAreNeverTakenForAnotherDevices() {
        for (v in 1..5) { save(1, v); if (v % 2 == 0) save(1, v + 10); s.commitAll(); if (v == 3) { s.undo(); s.commitAll() }; if (v == 4) look() }
        assertTrue(backups().isEmpty())
    }

    @Test fun deletedWhileOnItsWayStaysDeleted() {
        save(1, 1); s.commitAll(); save(1, 2)
        s.drop(1); file(1).delete(); File(file(1).path + ".png").delete()
        assertTrue(s.commitAll()); assertNull(shown(1))
    }

    @Test fun aProcessAboutToEndLeavesItForTheNext() {
        save(1, 1)
        val ending = SlotSaves(folder, game, dir, view, shared, { c, _ -> c }, stopping = { true })
        assertFalse(ending.commitAll()); assertNull(inFolder(1))
        restart(); assertTrue(s.commitAll()); assertEquals(1, inFolder(1)); assertTrue(leftovers().isEmpty())
    }

    @Test fun writtenStraightToTheFolderUndoesToo() {
        save(1, 1); s.commitAll(); val old = file(1).readBytes(); val pic = File(file(1).path + ".png").readBytes(); val at = file(1).lastModified()
        file(1).writeBytes(StateFormat.wrap(mem(2), byteArrayOf(2)))
        s.wroteDirect(1, old, pic, at, true)
        assertEquals(1 to at, s.undo()); assertEquals(1, inFolder(1))
        // Over one still on its way: that one doesn't come back on top, and Undo gives it.
        save(1, 3); file(1).writeBytes(StateFormat.wrap(mem(4), byteArrayOf(4)))
        s.wroteDirect(1, old, pic, at, true)
        assertEquals(4, shown(1)); assertNotNull(s.undo()); assertEquals(3, shown(1)); s.commitAll(); assertEquals(3, inFolder(1))
    }

    @Test fun incrementCountsSavesOnTheirWay() {
        assertEquals(4, IncrementTarget.fromNames(game, listOf("$game.state", "$game.state1"), listOf(3)))
        assertEquals(3, IncrementTarget.fromNames(game, listOf("$game.state", "$game.state1"), listOf(2)))
        assertEquals(2, IncrementTarget.fromNames(game, emptyList(), listOf(1)))
    }

    @Test fun thePicturesBorderIsTheOneAtTheSave() {
        val got = ArrayList<List<Int>?>()
        val other = SlotSaves(folder, game, dir, view, shared, { c, t -> got += t?.toList(); c })
        assertTrue(other.stage(1, mem(1), null, null, byteArrayOf(1), clock, intArrayOf(10, 0, 20, 5)))
        assertTrue(other.commitAll()); assertTrue(other.stage(1, mem(1), null, null, byteArrayOf(1), clock + 1, null)); assertTrue(other.commitAll())
        assertEquals(listOf(listOf(10, 0, 20, 5), null), got)
    }

    @Test fun manySavesWhileCommitsRunKeepTheLast() {
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val errors = java.util.Collections.synchronizedList(ArrayList<Throwable>())
        val t = Thread { try { while (!done.get()) s.commitAll() } catch (e: Throwable) { errors += e } }.apply { start() }
        for (v in 1..120) { assertTrue(save(1 + v % 3, v % 100)); assertEquals(v % 100, synchronized(view) { shown(1 + v % 3) }) }
        done.set(true); t.join()
        assertTrue("$errors", errors.isEmpty()); assertTrue(s.commitAll())
        assertEquals(18, inFolder(1 + 118 % 3)); assertEquals(19, inFolder(1 + 119 % 3)); assertEquals(20, inFolder(1 + 120 % 3))
        assertTrue(leftovers().isEmpty()); assertTrue(backups().isEmpty())
    }
}
