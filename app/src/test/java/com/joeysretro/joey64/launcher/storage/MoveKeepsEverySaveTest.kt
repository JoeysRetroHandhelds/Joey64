package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.random.Random

/** A data folder move removes nothing that isn't in the new place, in use or in the backups. */
class MoveKeepsEverySaveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val paper = "Paper Mario (USA)"
    private val paperMd5 = "a722f8161ff489943191330bf8416496"
    private val names = RmgNames(sequenceOf("# list", "$paperMd5\t65EEE53AED7D733C\tPaper Mario (U) [!]"))
    private val index = RmgIndex(names, listOf(RmgIndex.Game(paper, paperMd5, "65EEE53AED7D733C", "PAPER MARIO")), emptyMap())
    private val fla = "Paper Mario (U) [!]-A722F816.fla"
    private val flaShort = "Paper Mario (U) [!].fla"
    private val path = listOf("saves", "$paper.srm")
    private val t0 = 1_793_000_000_000L

    private var count = 0
    private fun dir() = DirSpace(tmp.newFolder("d${count++}"))
    private fun DirSpace.put(path: String, b: ByteArray, at: Long = 0) =
        File(root, path).apply { parentFile?.mkdirs(); writeBytes(b); if (at > 0) setLastModified(at) }
    private fun DirSpace.names(sub: String) = File(root, sub).list().orEmpty().filter { it != ".nomedia" }.sorted()
    private fun space(d: FileSpace, format: SaveFormat = SaveFormat.Rmg) = SaveFormatSpace(d, format, { index })
    private fun srm(seed: Int): ByteArray = FzSaves.blankSrm().also { Random(seed).nextBytes(Part.Flash.max).copyInto(it, Part.Flash.at) }
    private fun flash(srm: ByteArray) = SaveParts.region(srm, Part.Flash)
    private fun kept(d: DirSpace) = space(d).let { s -> s.list(listOf("backups")).filter { it.name.endsWith(".srm") }
        .map { s.openRead(listOf("backups", it.name))!!.use { i -> i.readBytes() } } }
    private fun has(all: List<ByteArray>, b: ByteArray) = all.any { it.contentEquals(b) }

    private fun move(from: FileSpace, to: FileSpace) = DataMover.prepare(from, to, DataFolders.KINDS, settle = true).invoke()

    @Test fun twoSavesOfOneGameBothArrive() {
        for (format in SaveFormat.entries) for (srmNewer in listOf(true, false)) {
            val a = dir(); val b = dir()
            val one = srm(1); val two = srm(2)
            a.put("saves/$paper.srm", one, t0 + if (srmNewer) 60_000 else 0)
            a.put("saves/$fla", flash(two), t0 + if (srmNewer) 0 else 60_000)
            val r = move(space(a, format), b)
            assertTrue("$format $srmNewer: $r", r.complete)
            assertArrayEquals(if (srmNewer) one else two, File(b.root, "saves/$paper.srm").readBytes())
            assertTrue("$format $srmNewer: the other save is gone", has(kept(b), if (srmNewer) two else one))
            assertEquals(emptyList<String>(), a.names("saves"))
        }
    }

    @Test fun aSaveHalfConvertedWithANewerOneBesideItBothArrive() {
        val a = dir(); val b = dir()
        val old = srm(1); val newer = srm(4)
        a.put("saves/$paper.srm${SaveFormatSpace.NEW}", old, t0)
        a.put("saves/$fla", flash(newer), t0 + 30_000)
        assertTrue(move(space(a), b).complete)
        assertArrayEquals(newer, File(b.root, "saves/$paper.srm").readBytes())
        assertTrue(has(kept(b), old))
    }

    @Test fun aSaveUnderTheGamesSecondNameArrivesToo() {
        val a = dir(); val b = dir()
        a.put("saves/$fla", flash(srm(1)), t0)
        a.put("saves/$flaShort", flash(srm(2)), t0 + 60_000)
        val used = space(a).openRead(path)!!.use { it.readBytes() }
        val other = if (used.contentEquals(srm(1))) srm(2) else srm(1)
        assertTrue(move(space(a), b).complete)
        assertArrayEquals(used, File(b.root, "saves/$paper.srm").readBytes())
        assertTrue(has(kept(b), other))
        assertEquals(emptyList<String>(), a.names("saves"))
    }

    @Test fun aSaveThatCantBeKeptStaysAndIsCounted() {
        val a = dir(); val b = dir()
        a.put("saves/$paper.srm", srm(1), t0)
        a.put("saves/$fla", flash(srm(2)), t0 + 60_000)
        val full = object : FileSpace by a {
            override fun openWrite(path: List<String>) = if (path[0] == "backups") throw IOException("full") else a.openWrite(path)
        }
        val r = move(space(full), b)
        assertEquals(listOf("saves/$paper.srm"), r.failed)
        assertEquals(listOf(fla, "$paper.srm"), a.names("saves"))
        // The one in use is in the new place as well, so the game goes on.
        assertArrayEquals(srm(2), File(b.root, "saves/$paper.srm").readBytes())
    }

    /** Everything after the [left]th change fails, as when Joey64 is closed or the card is pulled. */
    private class Cut(val d: DirSpace, val left: IntArray) : FileSpace by d {
        private fun go() = left[0]-- > 0
        override fun openWrite(path: List<String>) = if (go()) d.openWrite(path) else throw IOException("cut")
        override fun rename(path: List<String>, newName: String) = go() && d.rename(path, newName)
        override fun delete(path: List<String>) = go() && d.delete(path)
        override fun setModified(path: List<String>, time: Long) = go() && d.setModified(path, time)
    }

    @Test fun aMoveCutOffAnywhereHasEverySaveSomewhere() {
        val one = srm(1); val two = srm(2); val there = srm(3)
        for (pending in listOf(false, true)) {
            var steps = 0
            while (true) {
                val a = dir(); val b = dir()
                a.put("saves/$paper.srm" + if (pending) SaveFormatSpace.NEW else "", one, t0)
                a.put("saves/$fla", flash(two), t0 + 60_000)
                b.put("saves/$paper.srm", there, t0 + 90_000)
                val left = intArrayOf(steps)
                val r = try { move(space(Cut(a, left)), Cut(b, left)) } catch (_: IOException) { null }
                // Whatever program looks: by the files themselves, under any name a cut-off leaves.
                val all = listOf(a, b).flatMap { d -> listOf("saves", "backups").flatMap { s -> d.names(s).map { File(d.root, "$s/$it").readBytes() } } }
                fun found(x: ByteArray) = all.any { it.contentEquals(x) || it.contentEquals(flash(x)) }
                for ((name, x) in listOf("one" to one, "two" to two, "there" to there)) assertTrue("cut after $steps, pending $pending: $name is gone", found(x))
                if (left[0] >= 0) {
                    assertTrue("$r", r!!.complete)
                    assertEquals(2, b.names("backups").size)
                    break
                }
                steps++
            }
            assertTrue("only $steps steps", steps > 10)
        }
    }

    @Test fun aSecondSaveThatTurnsUpDuringTheMoveKeepsBoth() {
        val a = dir(); val b = dir()
        a.put("saves/$fla", flash(srm(2)), t0)
        val finish = DataMover.prepare(space(a), b, DataFolders.KINDS, settle = true)
        a.put("saves/$paper.srm", srm(1), t0 - 60_000)
        val r = finish()
        assertFalse(r.complete)
        assertEquals(listOf(fla, "$paper.srm"), a.names("saves"))
    }

    @Test fun twoBackupsOfOneMinuteInBothFormatsStay() {
        val a = dir(); val b = dir()
        a.put("backups/$paper 2026-11-01 0900.srm", srm(1), t0)
        a.put("backups/$paper 2026-11-01 0900.fla", flash(srm(2)), t0 + 60_000)
        assertFalse(move(space(a), b).complete)
        assertEquals(2, a.names("backups").size)
    }

    @Test fun deletingASaveKeepsTheOneItHid() {
        val a = dir()
        a.put("saves/$paper.srm", srm(1), t0)
        a.put("saves/$fla", flash(srm(2)), t0 + 60_000)
        assertTrue(space(a).delete(path))
        assertEquals(emptyList<String>(), a.names("saves"))
        assertTrue(has(kept(a), srm(1)))
    }

    // ---- when the new folder mustn't be selected

    /** What the move said the new place can't be selected for; empty when it can. */
    private fun stops(from: FileSpace, to: FileSpace): List<String> =
        ArrayList<String>().also { DataMover.prepare(from, to, DataFolders.KINDS, settle = true, stop = { s -> it += s }) }

    private fun noBackups(d: DirSpace) = object : FileSpace by d {
        override fun openWrite(path: List<String>) = if (path[0] == "backups") throw IOException("full") else d.openWrite(path)
    }

    @Test fun aSaveThatCantBeKeptStopsTheMoveBeforeAnythingIsCopied() {
        for (pending in listOf(false, true)) {
            val a = dir(); val b = dir()
            // Cut off half way with an older save, and a newer one in the split files since.
            a.put("saves/$paper.srm" + if (pending) SaveFormatSpace.NEW else "", srm(1), t0)
            a.put("saves/$fla", flash(srm(2)), t0 + 60_000)
            a.put("states/G.state", byteArrayOf(1))
            val before = a.names("saves")
            assertFalse(DataMover.settled(space(noBackups(a))))
            assertEquals(listOf("saves"), stops(space(noBackups(a)), b))
            assertEquals(before, a.names("saves"))
            assertArrayEquals(flash(srm(2)), File(a.root, "saves/$fla").readBytes())
            assertEquals("$pending: states went", emptyList<String>(), b.names("states"))
            // Room again: it all goes.
            assertTrue(DataMover.settled(space(a)))
            assertEquals(emptyList<String>(), stops(space(a), b))
            assertArrayEquals(srm(2), File(b.root, "saves/$paper.srm").readBytes())
            assertTrue(has(kept(b), srm(1)))
        }
    }

    @Test fun aSaveInTheNewFolderThatCantBeKeptStopsTheMove() {
        val a = dir(); val b = dir()
        a.put("saves/$paper.srm", srm(2), t0)
        b.put("saves/$paper.srm", srm(1), t0 + 60_000)
        assertEquals(listOf("saves/$paper.srm"), stops(a, noBackups(b)))
        assertArrayEquals(srm(1), File(b.root, "saves/$paper.srm").readBytes())
        assertArrayEquals(srm(2), File(a.root, "saves/$paper.srm").readBytes())
    }

    @Test fun aFolderFurtherDownThatDoesntListStopsTheMove() {
        val a = dir(); val b = dir()
        a.put("saves/transferpak/Blue.srm", ByteArray(8192) { 1 })
        val mute = object : FileSpace by a {
            override fun list(dir: List<String>) = if (dir.size == 2) emptyList() else a.list(dir)
            override fun unlisted(dir: List<String>) = dir.size == 2
        }
        assertFalse(DataMover.listed(mute, DataFolders.KINDS))
        assertEquals(listOf("saves/transferpak"), stops(mute, b))
        assertTrue(File(a.root, "saves/transferpak/Blue.srm").exists())
    }

    // ---- a state and its picture

    private fun bytes(d: DirSpace, path: String) = File(d.root, path).takeIf { it.exists() }?.readBytes()?.toList()

    @Test fun aStateAndItsPictureGoTogetherOrBothStay() {
        // The new folder has: another state; another with its picture; only another picture; the same state.
        for ((state, picture, goes) in listOf(Triple(9, null, false), Triple(9, 8, false), Triple(null, 8, false), Triple(1, null, true), Triple(1, 2, true), Triple(null, null, true))) {
            val a = dir(); val b = dir()
            a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state.png", byteArrayOf(2), t0)
            if (state != null) b.put("states/G.state", byteArrayOf(state.toByte()))
            if (picture != null) b.put("states/G.state.png", byteArrayOf(picture.toByte()))
            val r = move(a, b)
            val case = "$state $picture: $r"
            assertEquals(case, goes, r.complete)
            assertEquals(case, if (goes) emptyList() else listOf("G.state", "G.state.png"), a.names("states"))
            assertEquals(case, if (goes) listOf<Byte>(1) else state?.let { listOf(it.toByte()) }, bytes(b, "states/G.state"))
            assertEquals(case, if (goes) listOf<Byte>(2) else picture?.let { listOf(it.toByte()) }, bytes(b, "states/G.state.png"))
        }
    }

    @Test fun aStateWithoutAPictureGetsNoOthers() {
        val a = dir(); val b = dir()
        a.put("states/G.state", byteArrayOf(1)); b.put("states/G.state.png", byteArrayOf(8))
        assertEquals(listOf("states/G.state"), move(a, b).conflicts)
        assertEquals(null, bytes(b, "states/G.state"))
        // Nor does a picture without its state go beside another one.
        val c = dir(); val d = dir()
        c.put("states/G.state.png", byteArrayOf(2)); d.put("states/G.state", byteArrayOf(9))
        assertEquals(listOf("states/G.state.png"), move(c, d).conflicts)
        assertEquals(null, bytes(d, "states/G.state.png"))
    }

    @Test fun halfAStateNeverGoes() {
        for (bad in listOf("G.state", "G.state.png")) {
            val a = dir(); val d = dir()
            a.put("states/G.state", byteArrayOf(1)); a.put("states/G.state.png", byteArrayOf(2))
            val b = object : FileSpace by d { override fun rename(path: List<String>, newName: String) = newName != bad && d.rename(path, newName) }
            assertFalse(move(a, b).complete)
            assertEquals(bad, listOf("G.state", "G.state.png"), a.names("states"))
            assertEquals(bad, emptyList<String>(), d.names("states"))
            // One that stays in the old folder keeps its picture there.
            val e = dir()
            val held = object : FileSpace by a { override fun delete(path: List<String>) = path.last() != bad && a.delete(path) }
            assertFalse(move(held, e).complete)
            assertEquals(bad, if (bad == "G.state") listOf("G.state", "G.state.png") else listOf("G.state.png"), a.names("states"))
        }
    }

    // ---- names

    @Test fun aNameThatDiffersOnlyByCaseIsNotReplaced() {
        val a = dir(); val d = dir()
        a.put("saves/G.srm", srm(1)); a.put("states/G.state", byteArrayOf(1)); a.put("states/G.state.png", byteArrayOf(2))
        d.put("saves/g.srm", srm(3)); d.put("states/g.state", byteArrayOf(9))
        // Listed and looked up by the exact name, as shared storage does, while a rename takes the other one's place.
        val b = object : FileSpace by d {
            override fun exists(path: List<String>) = d.list(path.dropLast(1)).any { it.name == path.last() }
            override fun entry(path: List<String>) = d.list(path.dropLast(1)).firstOrNull { it.name == path.last() }
            override fun openRead(path: List<String>) = if (exists(path)) d.openRead(path) else null
            override fun rename(path: List<String>, newName: String) = File(d.root, path.joinToString("/")).let { f ->
                File(f.parentFile, newName).delete(); f.renameTo(File(f.parentFile, newName)) }
        }
        val r = move(a, b)
        assertEquals(setOf("saves/G.srm", "states/G.state", "states/G.state.png"), r.conflicts.toSet())
        assertArrayEquals(srm(3), File(d.root, "saves/g.srm").readBytes())
        assertEquals(listOf<Byte>(9), bytes(d, "states/g.state"))
        assertEquals(listOf("saves/G.srm"), stops(a, b))
    }

    // ---- one folder under two names

    @Test fun theSameFolderUnderAnotherIdIsNoTarget() {
        val a = dir()
        a.put("saves/G.srm", byteArrayOf(3))
        val again = DirSpace(a.root)
        assertFalse(DataFolderMove.canWrite(again, notIn = a))
        assertTrue(DataFolderMove.canWrite(again, notIn = dir()))
        assertEquals(listOf("saves"), a.root.list()!!.toList())
        // One that can't be asked isn't known to be another folder.
        val mute = object : FileSpace by a { override fun openRead(path: List<String>) = throw IOException("no answer") }
        assertFalse(DataFolderMove.canWrite(dir(), notIn = mute))
    }

    @Test fun idsThatNameOneFolderOverlap() {
        val ext = "com.android.externalstorage.documents"
        assertTrue(TreeRules.overlaps(ext, "primary:Games", ext, "primary:games"))
        assertTrue(TreeRules.overlaps(ext, "primary:games/Joey64", ext, "primary:Games"))
        assertTrue(TreeRules.overlaps(ext, "home:Joey64", ext, "primary:Documents/Joey64"))
        assertTrue(TreeRules.overlaps(ext, "home:", ext, "primary:Documents/Joey64"))
        assertFalse(TreeRules.overlaps(ext, "home:Joey64", ext, "primary:Joey64"))
        assertFalse(TreeRules.overlaps("com.other.provider", "x", "com.other.provider", "X"))
    }

    // ---- a cut-off, a folder that doesn't answer, dates

    @Test fun theSaveInUseIsInPlaceBeforeTheFolderIsSwitched() {
        val a = dir(); val b = dir()
        a.put("saves/G.srm", srm(3)); b.put("saves/G.srm", srm(1))
        // Prepared only, as when Joey64 is closed right after the switch.
        val finish = DataMover.prepare(a, b, DataFolders.KINDS, settle = true)
        assertArrayEquals(srm(3), File(b.root, "saves/G.srm").readBytes())
        assertArrayEquals(srm(3), File(a.root, "saves/G.srm").readBytes())
        assertTrue(has(kept(b), srm(1)))
        val r = DataMover.settleSaves(a, b, finish(), fromIsWorkingCopy = false)
        assertTrue(r.complete)
        assertEquals(1, r.keptAside)
        assertEquals(1, r.moved)
        assertEquals(emptyList<String>(), a.names("saves"))
    }

    @Test fun aFolderThatDoesntListIsNotTakenForEmpty() {
        val a = dir(); val b = dir()
        a.put("states/G.state", byteArrayOf(1))
        a.put("saves/transferpak/Blue.srm", ByteArray(8192) { 1 })
        fun mute(dir: List<String>) = object : FileSpace by a {
            override fun list(dir1: List<String>) = if (dir1 == dir) emptyList() else a.list(dir1)
            override fun unlisted(dir1: List<String>) = dir1 == dir
        }
        assertFalse(DataMover.listed(mute(listOf("states")), DataFolders.KINDS))
        assertTrue(DataMover.listed(a, DataFolders.KINDS))
        val r = move(mute(listOf("saves", "transferpak")), b)
        assertEquals(listOf("saves/transferpak"), r.failed)
        assertTrue(File(a.root, "saves/transferpak/Blue.srm").exists())
    }

    @Test fun theNewestStateStaysTheNewest() {
        val a = dir(); val b = dir()
        a.put("states/G.state", byteArrayOf(1), t0 + 60_000)
        a.put("states/G.state1", byteArrayOf(2), t0)
        // The same file is there already, with a later date.
        b.put("states/G.state1", byteArrayOf(2), t0 + 120_000)
        assertTrue(move(a, b).complete)
        assertEquals(t0 + 60_000, File(b.root, "states/G.state").lastModified())
        assertEquals(t0, File(b.root, "states/G.state1").lastModified())
    }

    @Test fun whereNoDateIsTakenAnOlderStateThatWasThereIsStillTheOlder() {
        val a = dir(); val d = dir()
        a.put("states/G.state", byteArrayOf(1), t0 + 60_000)
        a.put("states/G.state1", byteArrayOf(2), t0)
        // Both there from before, dated the other way round.
        d.put("states/G.state", byteArrayOf(1), t0 + 90_000)
        d.put("states/G.state1", byteArrayOf(2), t0 + 120_000)
        val b = object : FileSpace by d { override fun setModified(path: List<String>, time: Long) = false }
        assertTrue(move(a, b).complete)
        assertTrue(File(d.root, "states/G.state").lastModified() > File(d.root, "states/G.state1").lastModified())
    }

    @Test fun whereNoDateIsTakenTheNewestStateIsWrittenLast() {
        val a = dir(); val d = dir()
        a.put("states/G.state", byteArrayOf(1), t0 + 60_000)
        a.put("states/G.state1", byteArrayOf(2), t0)
        a.put("states/G.state2", byteArrayOf(3), t0 + 30_000)
        val order = ArrayList<String>()
        val b = object : FileSpace by d {
            override fun setModified(path: List<String>, time: Long) = false
            override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { if (it) order += newName }
        }
        assertTrue(move(a, b).complete)
        assertEquals(listOf("G.state1", "G.state2", "G.state"), order)
    }
}
