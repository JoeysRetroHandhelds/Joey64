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
        var full = false; var gone = false; var noLabels = false; var noLabelFiles = false; var killAt = -1; var changes = 0
        var beforeWrite: (String) -> Unit = {}
        /** A rename to this name says it worked and leaves half the file. */
        var cuts: String? = null
        /** A rename to this name says it worked and changes one byte. */
        var changes1: String? = null
        private fun step() { changes++; if (killAt in 1..changes) throw Killed() }
        override fun list(dir: List<String>) = if (gone) emptyList() else real.list(dir)
        override fun listKnown(dir: List<String>) = if (gone || noLabels && dir == StateLabels.DIR) null else real.listKnown(dir)
        override fun exists(path: List<String>) = !gone && real.exists(path)
        override fun entry(path: List<String>) = if (gone) null else real.entry(path)
        override fun openRead(path: List<String>) = if (gone || noLabelFiles && "labels" in path) null else real.openRead(path)
        override fun rename(path: List<String>, newName: String): Boolean {
            step()
            return !gone && real.rename(path, newName).also {
                if (it && newName == cuts && path.last().endsWith(".part")) File(real.root, "states/$newName").let { f -> f.writeBytes(f.readBytes().copyOf(f.length().toInt() / 2)) }
                if (it && newName == changes1 && path.last().endsWith(".part")) File(real.root, "states/$newName").let { f ->
                    f.writeBytes(f.readBytes().also { b -> b[b.size / 2] = (b[b.size / 2] + 1).toByte() })
                }
            }
        }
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

    /** Undo back to an empty slot deletes a state that may have been sent: whoever has copies is told. */
    @Test fun undoIntoAnEmptySlotTellsWhatItDeletes() {
        val told = ArrayList<List<String>>()
        s = SlotSaves(folder, game, dir, view, shared, { c, _ -> c }, deleting = { p, delete -> told += p; delete() })
        save(4, 3); s.commitAll(); assertEquals(4 to null, s.undo()); assertNull(inFolder(4))
        assertEquals(listOf(listOf("states", StateSlots.fileName(game, 4))), told)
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

    @Test fun aStateCutByTheRenameIsNotInAndTheOldOneStays() {
        for (slot in 1..2) {
            if (slot == 1) { save(1, 1); assertTrue(s.commitAll()) }
            save(slot, 2); folder.cuts = file(slot).name
            val told = ArrayList<Int>()
            assertFalse(s.commitAll { n, _ -> told += n })
            assertEquals(listOf(slot), told)
            assertEquals(2, shown(slot)); assertTrue(leftovers().isEmpty())
            if (slot == 1) assertEquals(1, StateFormat.read(file(1).readBytes())!!.achv!!.first().toInt()) else assertFalse(file(2).exists())
            // Also for the next start; then the storage works again.
            restart(); assertEquals(2, shown(slot))
            folder.cuts = null
            assertTrue(s.commitAll()); assertEquals(2, inFolder(slot)); assertTrue(leftovers().isEmpty())
        }
    }

    @Test fun aStateChangedByTheRenameIsNotInAndTheOldOneStays() {
        save(1, 1); assertTrue(s.commitAll())
        for (slot in 1..2) {
            val before = file(slot).takeIf { it.exists() }?.readBytes()
            save(slot, 2); folder.changes1 = file(slot).name
            repeat(2) {
                assertFalse(s.commitAll()); assertEquals(2, shown(slot)); assertTrue(leftovers().isEmpty())
                if (before != null) assertArrayEquals(before, file(slot).readBytes()) else assertFalse(file(slot).exists())
                restart(); assertEquals(2, shown(slot))
            }
            folder.changes1 = null
            assertTrue(s.commitAll()); assertEquals(2, inFolder(slot)); assertTrue(leftovers().isEmpty())
            assertArrayEquals(mem(2), StateFormat.read(file(slot).readBytes())!!.mem)
        }
        // Undo writes the same way: changed on its way back, the newer save stays.
        save(1, 3); s.commitAll(); folder.changes1 = file(1).name
        assertNull(s.undo()); assertEquals(3, inFolder(1)); assertTrue(leftovers().isEmpty())
        folder.changes1 = null
        assertNotNull(s.undo()); assertEquals(2, inFolder(1))
    }

    @Test fun undoCutByTheRenameKeepsTheNewSave() {
        save(1, 1); s.commitAll(); save(1, 2); s.commitAll()
        folder.cuts = file(1).name
        assertNull(s.undo())
        assertEquals(2, StateFormat.read(file(1).readBytes())!!.achv!!.first().toInt())
        folder.cuts = null
        assertNotNull(s.undo()); assertEquals(1, inFolder(1))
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

    /** Another data folder picked as a save went in the old one: it isn't let go of until it's in the new one too. */
    @Test fun aSaveThatWentInTheFolderJustLeftGoesInTheNewOneToo() {
        save(1, 1)
        val left = SlotSaves(folder, game, dir, view, shared, { c, _ -> c }, letGo = { false })
        assertFalse(left.commitAll()); assertEquals(1, inFolder(1)); assertEquals(1, shown(1))
        file(1).delete(); restart()
        assertTrue(s.commitAll()); assertEquals(1, inFolder(1)); assertTrue(leftovers().isEmpty())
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

    // ---- Increment save state automatically ----
    private val moves = ArrayList<Triple<Int, Int, Boolean>>()
    private var unreadable = false
    private fun opened(): SlotSaves = SlotSaves(folder, game, dir, view, shared, { c, _ -> c },
        names = { if (unreadable) null else IncrementTarget.names(folder.real) }, moved = { f, t, l -> moves += Triple(f, t, l) }).also { s = it }
    private fun next(v: Int): Int? { clock += 5000; return s.stageNext(mem(v), byteArrayOf(v.toByte()), null, byteArrayOf(9, v.toByte()), clock) }
    /** Another app's save. */
    private fun foreign(slot: Int, v: Int, name: String = file(slot).name) = File(data, "states/$name").writeBytes(StateFormat.wrap(mem(v), byteArrayOf(v.toByte())))
    private fun foreignIn(slot: Int) = StateFormat.read(file(slot).readBytes())!!.achv!!.first().toInt()

    @Test fun incrementTakesItsNumberWithoutReadingTheFolder() {
        foreign(1, 1); foreign(2, 2); opened().lookAtNumbers()
        unreadable = true; folder.gone = true
        assertEquals(3, next(3)); assertEquals(4, next(4)); assertEquals(3, shown(3)); assertEquals(4, shown(4))
        assertFalse(s.commitAll())
        unreadable = false; folder.gone = false
        assertTrue(s.commitAll()); assertEquals(3, inFolder(3)); assertEquals(4, inFolder(4)); assertTrue(moves.isEmpty())
        assertEquals(5, next(5)); s.undo(); assertEquals(5, next(6))
        assertTrue(s.commitAll()); assertEquals(5 to null, s.undo()); assertNull(inFolder(5)); assertEquals(5, next(7))
    }

    @Test fun incrementNotKnownOrUsedUpKeepsNothing() {
        opened(); assertFalse(s.known()); assertNull(next(1)); assertTrue(SlotSaves.waitingIn(own).isEmpty()); assertEquals(0, dir.list()!!.size)
        foreign(StateSlots.SLOT_MAX, 1); s.lookAtNumbers(); assertNull(next(2)); assertEquals(1, foreignIn(StateSlots.SLOT_MAX))
    }

    @Test fun incrementNeverWritesOverAnotherSave() {
        for (other in listOf(".state", ".state.png", ".state.old")) {
            data.resolve("states").listFiles()!!.forEach { it.delete() }; moves.clear()
            opened().lookAtNumbers(); assertEquals(1, next(1)); assertEquals(2, next(2)); assertEquals(3, next(3))
            foreign(1, 77, game.uppercase() + other); val was = File(data, "states/" + game.uppercase() + other).readBytes()
            assertTrue(s.commitAll())
            // They keep their order, and what follows them is told once each, the highest first.
            assertEquals(listOf(Triple(3, 4, true), Triple(2, 3, false), Triple(1, 2, false)), moves)
            assertEquals(1, inFolder(2)); assertEquals(2, inFolder(3)); assertEquals(3, inFolder(4)); assertEquals(4, s.lastSlot())
            assertArrayEquals(was, File(data, "states/" + game.uppercase() + other).readBytes()); assertTrue(backups().isEmpty())
            assertEquals(4 to null, s.undo()); assertNull(inFolder(4)); assertEquals(4, next(4)); assertTrue(s.commitAll())
        }
    }

    @Test fun incrementTakenWhileItIsWritten() {
        opened().lookAtNumbers(); next(1)
        var once = true
        folder.beforeWrite = { if (once && it.endsWith(".part")) { once = false; foreign(1, 88) } }
        assertTrue(s.commitAll()); assertEquals(88, foreignIn(1)); assertEquals(1, inFolder(2)); assertEquals(listOf(Triple(1, 2, true)), moves)
        assertTrue(leftovers().isEmpty()); assertTrue(backups().isEmpty())
    }

    @Test fun incrementEndedAtAnyChange() {
        for (at in 1..12) for (taken in listOf(false, true)) {
            data.resolve("states").listFiles()!!.forEach { it.delete() }; own.deleteRecursively(); own.mkdirs(); shared = SlotSaves.Shared()
            opened().lookAtNumbers(); assertEquals(1, next(1)); assertEquals(2, next(2))
            if (taken) foreign(1, 99)
            folder.changes = 0; folder.killAt = at
            try { s.commitAll() } catch (e: Killed) { }
            restart(); opened(); assertTrue("at $at", s.commitAll())
            val first = if (taken) 2 else 1
            if (taken) assertEquals(99, foreignIn(1))
            assertEquals("at $at", 1, inFolder(first)); assertEquals("at $at", 2, inFolder(first + 1)); assertNull(inFolder(first + 2))
            assertTrue(backups().isEmpty()); assertTrue(leftovers().isEmpty())
        }
    }

    @Test fun manyIncrementsWhileOthersWriteLoseNothing() {
        opened().lookAtNumbers()
        val done = java.util.concurrent.atomic.AtomicBoolean(false); val errors = java.util.Collections.synchronizedList(ArrayList<Throwable>())
        val t = Thread { try { while (!done.get()) s.commitAll() } catch (e: Throwable) { errors += e } }.apply { start() }
        var others = 0
        for (v in 1..60) {
            assertNotNull(next(v))
            // Another app takes a number well ahead, whole at once.
            if (v % 10 == 0) { others++; val n = file(v + 40); File(data, "tmp").writeBytes(StateFormat.wrap(mem(100 + others), byteArrayOf((100 + others).toByte()))); assertTrue(File(data, "tmp").renameTo(n)) }
        }
        done.set(true); t.join(); assertTrue("$errors", errors.isEmpty()); assertTrue(s.commitAll())
        val all = File(data, "states").listFiles()!!.filter { StateSlots.slotOf(game, it.name) != null }.sortedBy { StateSlots.slotOf(game, it.name) }.map { StateFormat.read(it.readBytes())!!.achv!!.first().toInt() }
        assertEquals((1..60).toList(), all.filter { it <= 60 }); assertEquals((101..100 + others).toList(), all.filter { it > 100 }.sorted())
        assertTrue(backups().isEmpty())
    }

    @Test fun thePicturesBorderIsTheOneAtTheSave() {
        val got = ArrayList<List<Int>?>()
        val other = SlotSaves(folder, game, dir, view, shared, { c, t -> got += t?.toList(); c })
        assertTrue(other.stage(1, mem(1), null, null, byteArrayOf(1), clock, intArrayOf(10, 0, 20, 5)))
        assertTrue(other.commitAll()); assertTrue(other.stage(1, mem(1), null, null, byteArrayOf(1), clock + 1, null)); assertTrue(other.commitAll())
        assertEquals(listOf(listOf(10, 0, 20, 5), null), got)
    }

    @Test fun theWidePicturesShapeGoesIntoTheStateFile() {
        opened().lookAtNumbers()
        assertTrue(s.stage(1, mem(1), byteArrayOf(1), null, null, clock, null, byteArrayOf(2)))
        assertArrayEquals(byteArrayOf(2), s.staged(1)!!.parts().wide)
        val n = s.stageNext(mem(2), byteArrayOf(2), null, null, clock + 1, null, byteArrayOf(1))!!
        assertTrue(s.commitAll())
        assertArrayEquals(byteArrayOf(2), StateFormat.read(file(1).readBytes())!!.wide)
        assertArrayEquals(byteArrayOf(1), StateFormat.read(file(n).readBytes())!!.wide)
        assertTrue(s.stage(1, mem(3), byteArrayOf(3), null, null, clock + 2)); assertTrue(s.commitAll())
        assertNull(StateFormat.read(file(1).readBytes())!!.wide)
    }

    @Test fun whatTheGameHadWhereCheatsWroteGoesIntoTheStateFile() {
        opened().lookAtNumbers()
        assertTrue(s.stage(1, mem(1), byteArrayOf(1), null, null, clock, null, null, byteArrayOf(5, 6)))
        assertArrayEquals(byteArrayOf(5, 6), s.staged(1)!!.parts().cheats)
        val n = s.stageNext(mem(2), byteArrayOf(2), null, null, clock + 1, null, null, byteArrayOf(7))!!
        assertTrue(s.commitAll())
        assertArrayEquals(byteArrayOf(5, 6), StateFormat.read(file(1).readBytes())!!.cheats)
        assertArrayEquals(byteArrayOf(7), StateFormat.read(file(n).readBytes())!!.cheats)
        assertTrue(s.stage(1, mem(3), byteArrayOf(3), null, null, clock + 2)); assertTrue(s.commitAll())
        assertNull(StateFormat.read(file(1).readBytes())!!.cheats)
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

    /** A commit puts the PNG in place, then deletes the capture: a read that falls between the two still finds the picture. */
    @Test fun aPictureReadWhileACommitFilesItIsThere() {
        assertTrue(save(1, 7)); val st = s.staged(1)!!
        val png = File(st.dir, "picture.png"); val raw = File(st.dir, "capture"); val bytes = st.capture()!!
        val round = java.util.concurrent.CyclicBarrier(2); val rounds = 4000
        val t = Thread { repeat(rounds) { n -> round.await(); for (i in 0 until n % 400) Thread.onSpinWait(); File(st.dir, "p").renameTo(png); raw.delete(); round.await() } }.apply { start() }
        var missing = 0
        repeat(rounds) {
            png.delete(); if (!raw.exists()) raw.writeBytes(bytes); File(st.dir, "p").writeBytes(bytes)
            round.await(); if (s.picture(st) == null) missing++; round.await()
        }
        t.join(); assertEquals(0, missing)
    }

    // ---- names and pins ----

    private fun labelFile(slot: Int) = File(data, "states/labels/" + StateSlots.fileName(game, slot) + ".json")
    private fun name(slot: Int, name: String, pinned: Boolean = false) = s.label(slot, StateLabels.Label(name, pinned))
    private fun inFolderNow(slot: Int, v: Int) { assertTrue(save(slot, v)); assertTrue(s.commitAll()); s.forgetUndo() }

    @Test fun aNameIsKeptBesideTheStateWhichStaysAsItWas() {
        inFolderNow(3, 1)
        val before = file(3).readBytes()
        assertTrue(name(3, "Before Bowser", true))
        assertArrayEquals(before, file(3).readBytes())
        assertEquals(StateLabels.Label("Before Bowser", true), s.labels()[3])
        restart(); look()
        assertEquals(StateLabels.Label("Before Bowser", true), s.labels()[3])
        // Nothing in the states folder but the state, its picture and the labels' folder.
        assertEquals(setOf("labels", file(3).name, file(3).name + ".png"), File(data, "states").list()!!.toSet())
        assertTrue(name(3, "", false)); assertFalse(labelFile(3).exists()); assertTrue(s.labels().isEmpty())
    }

    @Test fun savingOverANameDropsItAndUndoBringsBothBack() {
        inFolderNow(2, 1); assertTrue(name(2, "Star 70"))
        assertTrue(save(2, 2))
        assertNull("the save on its way has no name", s.labels()[2])
        assertEquals(2 to file(2).lastModified(), s.undo())
        assertEquals("Star 70", s.labels()[2]?.name)
        assertTrue(save(2, 3)); assertTrue(s.commitAll())
        assertFalse(labelFile(2).exists()); assertNull(s.labels()[2])
        assertNotNull(s.undo()); assertEquals(1, inFolder(2)); assertEquals("Star 70", s.labels()[2]?.name)
        restart(); look(); assertEquals("Star 70", s.labels()[2]?.name)
    }

    @Test fun aSaveWrittenStraightToTheFolderDropsTheNameAndUndoBringsItBack() {
        inFolderNow(4, 1); assertTrue(name(4, "Shop"))
        val old = file(4).readBytes(); val at = file(4).lastModified()
        file(4).writeBytes(StateFormat.wrap(mem(8), byteArrayOf(8)))
        s.wroteDirect(4, old, null, at, true, StateLabels.Label("Shop"))
        assertNull(s.labels()[4]); assertFalse(labelFile(4).exists())
        assertNotNull(s.undo()); assertArrayEquals(old, file(4).readBytes()); assertEquals("Shop", s.labels()[4]?.name)
    }

    @Test fun pinningASaveEndsItsUndo() {
        inFolderNow(1, 1); assertTrue(save(1, 2)); assertTrue(s.commitAll())
        assertNotNull(s.undoPending()); assertTrue(name(1, "", true)); assertNull(s.undoPending()); assertNull(s.undo())
        assertEquals(2, inFolder(1))
    }

    @Test fun aSaveOnItsWayCantBeNamedYetAndADeletedOneHasNoName() {
        assertTrue(save(5, 1)); assertFalse(name(5, "Early"))
        assertTrue(s.commitAll()); assertTrue(name(5, "Early"))
        file(5).delete(); s.removed(5)
        assertFalse(labelFile(5).exists()); assertNull(s.undoPending()); assertFalse(name(6, "Nothing there"))
    }

    @Test fun aStateAnotherAppPutInTheSlotHasNoName() {
        inFolderNow(3, 1); assertTrue(name(3, "Mine", true))
        file(3).writeBytes(ByteArray(777) { 5 }); look()
        assertNull(s.labels(again = true)[3])
    }

    @Test fun aCutWhileSavingOverANameLeavesOneOfTheTwo() {
        for (at in 1..40) {
            File(data, "states").deleteRecursively(); File(data, "states").mkdirs(); own.deleteRecursively(); restart(); look()
            inFolderNow(2, 1); assertTrue(name(2, "Star 70"))
            assertTrue(save(2, 2)); folder.changes = 0; folder.killAt = at
            val cut = try { s.commitAll(); false } catch (_: Killed) { true }
            restart(); look()
            val v = shown(2); look()
            assertTrue("cut at $at", v == 1 || v == 2)
            // The old name never stands at the new state.
            if (v == 2) assertNull("cut at $at", s.labels(again = true)[2])
            if (!cut) return
        }
        fail("never ran to its end")
    }

    @Test fun nextEmptyGoesOnFromTheSlotAndRound() {
        assertEquals(5, StateLabels.nextEmpty(3, listOf(3, 4)))
        assertEquals(2, StateLabels.nextEmpty(9, listOf(1, 9, 10)))
        assertEquals(1, StateLabels.nextEmpty(24, listOf(24)))
        assertNull(StateLabels.nextEmpty(3, (1..10).toList()))
    }

    @Test fun namesAreOneLine() {
        assertEquals("Before Bowser 2", StateLabels.clean("  Before\nBowser   2 "))
        assertEquals(StateLabels.MAX_NAME, StateLabels.clean("x".repeat(200)).length)
        assertEquals("Game (USA)" to 4, StateLabels.slotIn("Game (USA).state3"))
        assertNull(StateLabels.slotIn("Game (USA).state.auto")); assertNull(StateLabels.slotIn("Game (USA).state3.png"))
    }

    @Test fun aPinThatCantBeReadHoldsTheState() {
        inFolderNow(1, 1); inFolderNow(2, 2); assertTrue(name(1, "Keep", true))
        restart(); look()
        folder.noLabels = true
        assertTrue(synchronized(view) { s.held(1) && s.held(2) })
        assertEquals(setOf(1, 2), s.labels().filterValues { it.held }.keys)
        folder.noLabels = false; folder.noLabelFiles = true
        assertTrue(synchronized(view) { s.held(1) }); assertFalse(synchronized(view) { s.held(2) })
        folder.noLabelFiles = false
        // Asked again, as it wasn't known.
        assertEquals(mapOf(1 to StateLabels.Label("Keep", true)), s.labels()); assertFalse(synchronized(view) { s.held(2) })
        // One that isn't a label holds it too.
        labelFile(2).writeText("{"); assertTrue(synchronized(view) { s.held(2) })
        // A state that was listed and isn't seen now can't be told; an empty slot holds nothing.
        folder.gone = true; assertTrue(synchronized(view) { s.held(2, known = true) }); assertFalse(synchronized(view) { s.held(3) })
    }

    @Test fun aSaveOverAStatePinnedMeanwhileGoesToAnotherSlot() {
        s = opened()
        inFolderNow(1, 1); assertTrue(save(1, 2))
        // The pin came from elsewhere while the save was on its way.
        assertTrue(StateLabels.write(folder, game, 1, file(1).length(), StateLabels.Label("Keep", true)))
        assertTrue(s.commitAll())
        assertEquals(1, inFolder(1)); assertEquals(2, inFolder(2)); assertEquals("Keep", s.labels(again = true)[1]?.name)
    }

    @Test fun aSaveWaitsWhileThePinCantBeTold() {
        s = opened()
        inFolderNow(1, 1); assertTrue(save(1, 2)); folder.noLabels = true
        assertFalse(s.commitAll()); assertEquals(1, inFolder(1)); assertNotNull(s.staged(1)); assertFalse(file(2).exists())
        folder.noLabels = false; assertTrue(s.commitAll()); assertEquals(2, inFolder(1))
    }

    @Test fun undoStaysWhenTheNameCantBePutBack() {
        inFolderNow(2, 1); assertTrue(name(2, "Star 70")); assertTrue(save(2, 3)); assertTrue(s.commitAll())
        folder.beforeWrite = { if (it.contains(".json")) throw IOException("no") }
        assertNull(s.undo()); assertNotNull(s.undoPending())
        folder.beforeWrite = {}
        assertNotNull(s.undo()); assertEquals(1, inFolder(2)); assertEquals("Star 70", s.labels()[2]?.name)
    }
}
