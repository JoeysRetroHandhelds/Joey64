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
                // Made again it goes through, with the save in use in its place.
                val between = "${a.names("saves")} ${a.names("backups")} ${b.names("saves")} ${b.names("backups")}"
                val again = move(space(a), space(b, SaveFormat.RetroArch))
                assertTrue("cut after $steps, pending $pending, again: $again, before it $between, after ${a.names("saves")}", again.complete)
                assertArrayEquals("cut after $steps, pending $pending", two, File(b.root, "saves/$paper.srm").readBytes())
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

    @Test fun aFolderInUseThatDoesntOpenTheProbeIsStillSeen() {
        val a = dir()
        a.put("saves/G.srm", srm(3))
        // The old folder's id gives nothing for the probe's read, or leaves it out of the listing, or doesn't list.
        val noRead = object : FileSpace by a { override fun openRead(path: List<String>) = if (path.last().startsWith(".joey64-")) null else a.openRead(path) }
        val noRow = object : FileSpace by a { override fun knownAbsent(dir: List<String>, names: Collection<String>) = true }
        val noList = object : FileSpace by a { override fun knownAbsent(dir: List<String>, names: Collection<String>) = false }
        for (old in listOf(noRead, noRow, noList)) assertFalse(DataFolderMove.canWrite(DirSpace(a.root), notIn = old))
        assertFalse(DataFolderMove.canWrite(dir(), notIn = noList))
        assertEquals(listOf("saves"), a.root.list()!!.toList())
    }

    @Test fun aFolderInsideTheOneInUseIsNoTarget() {
        for (sub in listOf("states/chosen", "saves/x/chosen", "boxart", "textures/a")) {
            val a = dir()
            a.put("saves/G.srm", srm(3)); a.put("states/G.state", byteArrayOf(1)); a.put("$sub/x.txt", byteArrayOf(5))
            assertFalse(sub, DataFolderMove.canWrite(DirSpace(File(a.root, sub)), notIn = a))
        }
        // Without the probe the move itself stops at the folder it made, and nothing has left.
        val a = dir()
        a.put("states/G.state", byteArrayOf(1)); a.put("states/chosen/x.txt", byteArrayOf(5))
        File(a.root, "states/chosen").setLastModified(System.currentTimeMillis() + 60_000)
        val finish = ArrayList<String>()
        DataMover.prepare(a, DirSpace(File(a.root, "states/chosen")), DataFolders.KINDS, settle = true, stop = { finish += it })
        assertEquals(1, finish.size)
        assertEquals(listOf<Byte>(1), bytes(a, "states/G.state"))
        assertEquals(listOf<Byte>(5), bytes(a, "states/chosen/x.txt"))
        // Nor when the folders it copies to were there already.
        val b = dir()
        b.put("saves/G.srm", srm(3)); File(b.root, "states/chosen/saves").mkdirs()
        val stopped = ArrayList<String>()
        DataMover.prepare(b, DirSpace(File(b.root, "states/chosen")), DataFolders.KINDS, settle = true, stop = { stopped += it })
        assertEquals(listOf("states/chosen/saves/G.srm"), stopped)
        assertArrayEquals(srm(3), File(b.root, "saves/G.srm").readBytes())
    }

    // ---- a save half way in the new folder

    /** In the new folder: a save half converted (1), and a newer one beside it (4), as split files or as an .srm. */
    private fun pending(d: DirSpace, split: Boolean) {
        d.put("saves/$paper.srm${SaveFormatSpace.NEW}", srm(1), t0)
        if (split) d.put("saves/$fla", flash(srm(4)), t0 + 30_000) else d.put("saves/$paper.srm", srm(4), t0 + 30_000)
    }

    @Test fun aSaveHalfConvertedInTheNewFolderAndTheNewerOneBesideItAreKept() {
        for (format in SaveFormat.entries) for (split in listOf(true, false)) {
            var steps = 0
            while (true) {
                val a = dir(); val b = dir()
                a.put("saves/$paper.srm", srm(3), t0 + 90_000)
                pending(b, split)
                val left = intArrayOf(steps)
                fun all() = listOf(a, b).flatMap { d -> listOf("saves", "backups").flatMap { s -> d.names(s).map { File(d.root, "$s/$it").readBytes() } } }
                fun check(at: String) = all().let { l -> for (n in listOf(1, 3, 4)) assertTrue("$format $split cut after $steps, $at: $n is gone",
                    l.any { it.contentEquals(srm(n)) || it.contentEquals(flash(srm(n))) }) }
                try { move(Cut(a, left), space(Cut(b, left), format)) } catch (_: IOException) { }
                check("then")
                val whole = left[0] >= 0
                val between = "${a.names("saves")} ${b.names("saves")}"
                val r = move(a, space(b, format))
                check("moved again")
                assertTrue("$format $split cut after $steps: $r, before it $between", r.complete)
                assertArrayEquals(srm(3), space(b, format).openRead(path)!!.use { it.readBytes() })
                if (whole) break
                steps++
            }
            assertTrue("only $steps steps", steps > 8)
        }
    }

    @Test fun aSaveHalfConvertedInTheNewFolderThatCantBeKeptStopsTheMove() {
        for (split in listOf(true, false)) {
            val a = dir(); val b = dir()
            a.put("saves/$paper.srm", srm(3), t0 + 90_000)
            pending(b, split)
            val before = b.names("saves")
            assertEquals(listOf("saves/$paper.srm"), stops(a, space(noBackups(b))))
            assertEquals(before, b.names("saves"))
            assertArrayEquals(srm(3), File(a.root, "saves/$paper.srm").readBytes())
        }
    }

    @Test fun aSyncDoesntReplaceANewerSaveItHasntSeen() {
        for (format in SaveFormat.entries) for (split in listOf(true, false)) {
            val b = dir()
            pending(b, split)
            // What the sync compares with its own is the one half way in.
            assertArrayEquals(srm(1), space(b, format).openRead(path)!!.use { it.readBytes() })
            assertFalse("$format $split", FileCopy.writeChecked(srm(3).inputStream(), space(b, format), path, known = true))
            assertArrayEquals("$format $split", srm(4), space(b, format).openRead(path)!!.use { it.readBytes() })
            assertTrue(has(kept(b), srm(1)))
            // Seen now, it's the caller's to replace.
            assertTrue(FileCopy.writeChecked(srm(3).inputStream(), space(b, format), path, known = true))
            assertArrayEquals(srm(3), space(b, format).openRead(path)!!.use { it.readBytes() })
        }
    }

    @Test fun aSaveThatChangesAfterItsBackupIsNotReplaced() {
        for (format in listOf(null, SaveFormat.Rmg, SaveFormat.RetroArch)) {
            val a = dir(); val b = dir()
            a.put("saves/$paper.srm", srm(3), t0)
            if (format == SaveFormat.Rmg) b.put("saves/$fla", flash(srm(1)), t0) else b.put("saves/$paper.srm", srm(1), t0)
            // Another program writes to it as soon as its backup is in place.
            val busy = object : FileSpace by b {
                override fun rename(path: List<String>, newName: String) = b.rename(path, newName).also {
                    if (it && path[0] == "backups") { if (format == SaveFormat.Rmg) b.put("saves/$fla", flash(srm(5)), t0 + 60_000) else b.put("saves/$paper.srm", srm(5), t0 + 60_000) }
                }
            }
            val to = if (format == null) busy else space(busy, format)
            assertEquals("$format", listOf("saves/$paper.srm"), stops(a, to))
            assertArrayEquals("$format", srm(5), (if (format == null) b else space(b, format)).openRead(path)!!.use { it.readBytes() })
        }
    }

    @Test fun aNewFolderThatDoesntListStopsTheMove() {
        val a = dir(); val b = dir()
        a.put("saves/G.srm", srm(3))
        val mute = object : FileSpace by b { override fun unlisted(dir: List<String>) = dir == listOf("states") }
        assertEquals(listOf("states"), stops(a, mute))
        assertArrayEquals(srm(3), File(a.root, "saves/G.srm").readBytes())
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
        val waits = DataMover.pause
        DataMover.pause = { Thread.sleep(20) }
        try { assertTrue(move(a, b).complete) } finally { DataMover.pause = waits }
        assertTrue(File(d.root, "states/G.state").lastModified() > File(d.root, "states/G.state1").lastModified())
    }

    // ---- a save or state that can't be copied: the folder in use stays

    /** As [DataFolderMove]: the new folder is taken only when nothing stopped the move, and only then anything leaves the old one. */
    private fun taken(from: FileSpace, to: FileSpace): MoveResult? {
        val stops = ArrayList<String>()
        val finish = DataMover.prepare(from, to, DataFolders.KINDS, settle = true, stop = { stops += it })
        return if (stops.isEmpty()) finish() else null
    }

    /** [d] with [name] failing one way: its read, its temporary copy's write, the rename to it, or the read under its own name after that. */
    private class Fault(val d: DirSpace, val name: String, val how: String) : FileSpace by d {
        private fun its(path: List<String>, what: String) = how == what && path.last().removeSuffix(FileCopy.PART_SUFFIX) == name
        override fun openRead(path: List<String>) =
            if (its(path, "read") || how == "back" && path.last() == name && d.exists(path)) throw IOException("unreadable")
            else if (its(path, "gone")) null else d.openRead(path)
        override fun openWrite(path: List<String>) = if (its(path, "write")) throw IOException("full") else d.openWrite(path)
        override fun rename(path: List<String>, newName: String) = !(how == "rename" && newName == name) && d.rename(path, newName)
    }
    private val inSource = listOf("read", "gone")
    private val faults = inSource + listOf("write", "rename", "back")
    private fun DirSpace.all() = root.walk().filter { it.isFile && it.name != ".nomedia" }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes().toList() }

    @Test fun aSaveThatCantBeCopiedStopsTheSwitch() {
        val files = mapOf("$paper.srm" to srm(7), "Disk.ndd.disk_save" to ByteArray(4096) { 3 }, "Red.gb.sav" to ByteArray(32768) { 4 },
            "transferpak/Red.srm" to ByteArray(32768) { 5 }, "Other.eep" to ByteArray(512) { 6 })
        for ((bad, _) in files) for (how in faults) {
            val a = dir(); val b = dir()
            for ((name, bytes) in files) a.put("saves/$name", bytes, t0)
            a.put("screenshots/G-261101-090000.png", byteArrayOf(1), t0)
            val before = a.all()
            val name = bad.substringAfterLast('/')
            val source = if (how in inSource) Fault(a, name, how) else a
            assertEquals("$bad $how", null, taken(source, if (how in inSource) b else Fault(b, name, how)))
            assertEquals("$bad $how", before, a.all())
            // Once it can be, the same move goes through with all of it.
            assertTrue("$bad $how", taken(a, b)!!.complete)
            assertEquals("$bad $how", before, b.all())
        }
    }

    @Test fun aStateThatCantBeCopiedStopsTheSwitchAndContinueKeepsTheNewest() {
        for (bad in listOf("G.state", "G.state.png")) for (how in faults) {
            val a = dir(); val b = dir()
            a.put("states/G.state", byteArrayOf(3), t0 + 60_000)
            a.put("states/G.state.png", byteArrayOf(30), t0 + 60_000)
            a.put("states/G.state1", byteArrayOf(1), t0)
            val before = a.all()
            assertEquals("$bad $how", null, taken(if (how in inSource) Fault(a, bad, how) else a, if (how in inSource) b else Fault(b, bad, how)))
            assertEquals("$bad $how", before, a.all())
            assertEquals("$bad $how", "G.state", continues(a))
            assertTrue("$bad $how", taken(a, b)!!.complete)
            assertEquals("$bad $how", before, b.all())
            assertEquals("$bad $how", "G.state", continues(b))
        }
    }

    @Test fun aStateSavedOverAfterAStoppedMoveArrivesAsItIsNow() {
        for (how in listOf("write", "rename", "back")) {
            val a = dir(); val b = dir()
            a.put("states/G.state1", byteArrayOf(1), t0)
            a.put("states/G.state1.png", byteArrayOf(10), t0)
            a.put("states/G.state", byteArrayOf(3), t0 + 60_000)
            b.put("states/Other.state", byteArrayOf(9), t0)
            assertEquals(how, null, taken(a, Fault(b, "G.state", how)))
            // Nothing of this move's stays behind, and what was there does. One that can't be read back isn't touched.
            assertEquals(how, if (how == "back") listOf("G.state", "Other.state") else listOf("Other.state"), b.names("states"))
            a.put("states/G.state1", byteArrayOf(5), t0 + 120_000)
            a.put("states/G.state1.png", byteArrayOf(50), t0 + 120_000)
            assertTrue(how, taken(a, b)!!.complete)
            assertEquals(how, "G.state1", continues(b))
            assertEquals(how, listOf<Byte>(5), bytes(b, "states/G.state1"))
            assertEquals(how, listOf<Byte>(50), bytes(b, "states/G.state1.png"))
        }
    }

    @Test fun aScreenshotOrBackupThatCantBeCopiedDoesNotStopTheSwitch() {
        for ((sub, name) in listOf("screenshots" to "G-261101-090000.png", "backups" to "$paper 2026-11-01 0900.srm", "cheats" to "G.json"))
            for (how in faults) {
                val a = dir(); val b = dir()
                a.put("saves/$paper.srm", srm(7), t0)
                a.put("$sub/$name", srm(8), t0)
                val r = taken(if (how in inSource) Fault(a, name, how) else a, if (how in inSource) b else Fault(b, name, how))
                if (r == null) throw AssertionError("$sub $how stopped the move")
                assertTrue("$sub $how", File(b.root, "saves/$paper.srm").readBytes().contentEquals(srm(7)))
                assertTrue("$sub $how", File(b.root, "$sub/$name").isFile || r.failed == listOf("$sub/$name") && File(a.root, "$sub/$name").isFile)
            }
    }

    @Test fun aSaveSetAsideThatCantHaveItsNameBackStopsTheSwitch() {
        for (sub in listOf("saves/G.srm", "states/G.state")) {
            val a = dir(); val b = dir()
            a.put(sub + FileCopy.OLD_SUFFIX, srm(7), t0)
            val fixed = object : FileSpace by a {
                override fun rename(path: List<String>, newName: String) = !path.last().endsWith(FileCopy.OLD_SUFFIX) && a.rename(path, newName)
            }
            assertEquals(sub, null, taken(fixed, b))
            assertEquals(1, a.all().size)
            assertTrue(sub, taken(a, b)!!.complete)
            assertArrayEquals(sub, srm(7), File(b.root, sub).readBytes())
        }
    }

    @Test fun whereNoDateIsTakenANewestStateThatCantBeWrittenLastStopsTheSwitch() {
        val a = dir(); val d = dir()
        a.put("states/G.state1", byteArrayOf(1), t0 + 60_000)
        a.put("states/G.state", byteArrayOf(2), t0)
        var full = false
        // One date for all of them, and no room by the time the newest is written again.
        val b = object : FileSpace by d {
            override fun setModified(path: List<String>, time: Long) = false
            override fun openWrite(path: List<String>) = if (full) throw IOException("full") else d.openWrite(path)
            override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { File(d.root, "states/$newName").setLastModified(t0) }
        }
        val waits = DataMover.pause
        DataMover.pause = { full = true }
        try { assertEquals(null, taken(a, b)) } finally { DataMover.pause = waits }
        assertEquals("G.state1", continues(a))
        assertEquals(2, a.all().size)
    }

    /** [d] as a provider that gives no sizes. */
    private class NoSizes(val d: DirSpace) : FileSpace by d {
        override fun list(path: List<String>) = d.list(path).map { it.copy(size = 0) }
        override fun entry(path: List<String>) = d.entry(path)?.copy(size = 0)
        override fun openFd(path: List<String>, mode: String) = null
    }

    @Test fun aCopyThatArrivedButCantBeProvenGoesOnAndKeepsTheOriginal() {
        val a = dir(); val b = dir()
        a.put("saves/$paper.srm", srm(7), t0)
        a.put("saves/transferpak/Red.srm", ByteArray(32768) { 5 }, t0)
        a.put("states/G.state", byteArrayOf(1, 2, 3), t0)
        val before = a.all()
        val r = taken(NoSizes(a), b)!!
        assertEquals(listOf("saves/transferpak/Red.srm", "states/G.state"), r.failed.sorted())
        assertEquals(before, b.all())
        assertEquals(before - "saves/$paper.srm", a.all())
        // One that ends at once and says no size isn't known to be empty: it stops the move.
        val c = dir(); c.put("states/G.state", ByteArray(0), t0)
        assertEquals(null, taken(NoSizes(c), dir()))
    }

    /** What Continue on Play, Always · Manual takes. */
    private fun continues(d: DirSpace) = d.list(listOf("states")).filter { !it.name.endsWith(".png") }.sortedBy { it.name }.maxByOrNull { it.modified }!!.name

    @Test fun whereNoDateIsTakenAMoveMadeAgainStillContinuesFromTheNewest() {
        for (newest in listOf("G.state", "G.state1")) for (step in listOf(1L, 2_000L)) {
            val a = dir(); val d = dir()
            val older = if (newest == "G.state") "G.state1" else "G.state"
            a.put("states/$newest", byteArrayOf(1), t0 + 60_000)
            a.put("states/$older", byteArrayOf(2), t0)
            // A clock of its own that goes in steps, and stands still but for the wait asked for.
            var now = t0 + 600_000
            var bad: String? = older
            val b = object : FileSpace by d {
                override fun setModified(path: List<String>, time: Long) = false
                override fun rename(path: List<String>, newName: String) = newName != bad && d.rename(path, newName).also { File(d.root, "states/$newName").setLastModified(now / step * step) }
            }
            val was = DataMover.pause
            DataMover.pause = { now += it }
            try {
                // The older one can't be written the first time, and Joey64 is closed before the switch.
                DataMover.prepare(a, b, DataFolders.KINDS, settle = true)
                assertEquals(listOf(newest), d.names("states"))
                bad = null
                now += 10_000
                assertTrue(move(a, b).complete)
            } finally { DataMover.pause = was }
            assertEquals("$newest, steps of $step", newest, continues(d))
            assertEquals(listOf<Byte>(1), bytes(d, "states/$newest"))
            assertEquals(listOf<Byte>(2), bytes(d, "states/$older"))
        }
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
        val waits = DataMover.pause
        DataMover.pause = { Thread.sleep(20) }
        try { assertTrue(move(a, b).complete) } finally { DataMover.pause = waits }
        assertEquals(listOf("G.state1", "G.state2", "G.state"), order.filter { !it.endsWith(".joey64-old") }.distinct())
        assertEquals("G.state", continues(d))
    }

    /** [d] whose [name] reads back only as far as [ends], while its size stays as it is; null: no sizes either. */
    private class Short(val d: DirSpace, val name: String, var ends: Int = Int.MAX_VALUE, val sizes: Boolean = true) : FileSpace by d {
        override fun openRead(path: List<String>) = d.openRead(path)?.let { i -> if (path.last() == name && ends < Int.MAX_VALUE) i.use { it.readBytes() }.take(ends).toByteArray().inputStream() else i }
        override fun list(path: List<String>) = d.list(path).map { if (sizes) it else it.copy(size = 0) }
        override fun entry(path: List<String>) = d.entry(path)?.let { if (sizes) it else it.copy(size = 0) }
        override fun openFd(path: List<String>, mode: String) = if (sizes) d.openFd(path, mode) else null
    }

    @Test fun aStoppedMoveNeverTakesBackTheOnlyWholeCopy() {
        for (sizes in listOf(true, false)) for (cut in listOf(true, false)) {
            val a = dir(); val d = dir()
            a.put("states/G.state", byteArrayOf(1, 2, 3, 4), t0)
            a.put("states/G.state1", byteArrayOf(9), t0 + 60_000)
            // The first arrives; then it loses its end here, the copy there reads as far as that, and the second can't be written.
            val short = Short(d, "G.state", sizes = sizes)
            val b = object : FileSpace by short {
                override fun openWrite(path: List<String>) = if (path.last().startsWith("G.state1")) {
                    if (cut) a.put("states/G.state", byteArrayOf(1, 2), t0)
                    short.ends = 2
                    throw IOException("full")
                } else d.openWrite(path)
            }
            assertEquals(null, taken(a, b))
            assertEquals("$sizes $cut", listOf<Byte>(1, 2, 3, 4), bytes(d, "states/G.state"))
        }
    }

    @Test fun aStateWhoseReadsBothEndEarlyHasNotArrived() {
        val a = dir(); val d = dir()
        a.put("states/G.state", byteArrayOf(1, 2, 3, 4), t0)
        // Written whole, but both places read only its start from then on.
        val from = Short(a, "G.state")
        val to = Short(d, "G.state")
        val b = object : FileSpace by to {
            override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { from.ends = 2; to.ends = 2 }
        }
        assertEquals(null, taken(from, b))
        assertEquals(listOf<Byte>(1, 2, 3, 4), bytes(a, "states/G.state"))
    }

    @Test fun whenTheDatesCantTellTheNewestStateTheSwitchStops() {
        // The new folder says one date for every file, or none, whatever is written when.
        for (date in listOf(1_700_000_000_000L, 0L)) for (newest in listOf("G.state", "G.state1", "G.state10")) for (there in listOf(false, true)) {
            val a = dir(); val d = dir()
            val names = listOf("G.state", "G.state1", "G.state10")
            for (n in names) a.put("states/$n", n.toByteArray(), if (n == newest) t0 + 60_000 else t0)
            if (there) for (n in names) d.put("states/$n", n.toByteArray())
            val b = object : FileSpace by d {
                override fun setModified(path: List<String>, time: Long) = false
                override fun list(path: List<String>) = d.list(path).map { it.copy(modified = date) }
                override fun entry(path: List<String>) = d.entry(path)?.copy(modified = date)
            }
            val waits = DataMover.pause
            DataMover.pause = { }
            // Continue takes the first of those that are the same: only when that's the newest is nothing lost.
            try { assertEquals("$date $newest $there", newest == "G.state", taken(a, b) != null) } finally { DataMover.pause = waits }
            if (newest != "G.state") assertEquals(3, a.names("states").size)
        }
    }

    @Test fun ofStatesWithOneDateTheFirstSlotStaysTheOneTaken() {
        val a = dir(); val d = dir()
        for (n in listOf("G.state", "G.state1", "G.state2")) a.put("states/$n", n.toByteArray(), t0)
        var now = t0 + 600_000
        val b = object : FileSpace by d {
            override fun setModified(path: List<String>, time: Long) = false
            override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { now += 10; File(d.root, "states/$newName").setLastModified(now) }
        }
        val waits = DataMover.pause
        DataMover.pause = { now += it }
        try { assertTrue(taken(a, b)!!.complete) } finally { DataMover.pause = waits }
        assertEquals("G.state", continues(d))
    }

    @Test fun aPictureAloneInTheNewFolderStopsTheSwitch() {
        for (picture in listOf(null, 2)) {
            val a = dir(); val b = dir()
            a.put("states/G.state", byteArrayOf(1), t0)
            if (picture != null) a.put("states/G.state.png", byteArrayOf(picture.toByte()), t0)
            b.put("states/G.state.png", byteArrayOf(8))
            val before = a.all()
            assertEquals("$picture", null, taken(a, b))
            assertEquals(before, a.all())
            assertEquals(mapOf("states/G.state.png" to listOf<Byte>(8)), b.all())
            // Two different states of one name: the new folder has one to go on from, as before.
            b.put("states/G.state", byteArrayOf(9))
            assertTrue("$picture", "states/G.state" in taken(a, b)!!.conflicts)
        }
    }

    @Test fun theNewestStateCountsAlsoWhereItsPictureIsAnotherOne() {
        for (dates in listOf(true, false)) {
            val a = dir(); val d = dir()
            a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3), t0 + 60_000); a.put("states/G.state1.png", byteArrayOf(30), t0 + 60_000)
            // The same state is there from before, with an earlier date and another picture.
            d.put("states/G.state1", byteArrayOf(3), t0 - 60_000); d.put("states/G.state1.png", byteArrayOf(8), t0 - 60_000)
            val b = object : FileSpace by d { override fun setModified(path: List<String>, time: Long) = dates && d.setModified(path, time) }
            val waits = DataMover.pause
            DataMover.pause = { Thread.sleep(20) }
            val r = try { taken(a, b)!! } finally { DataMover.pause = waits }
            assertEquals(setOf("states/G.state1", "states/G.state1.png"), r.conflicts.toSet())
            assertEquals("dates $dates", "G.state1", continues(d))
            assertEquals(listOf<Byte>(3), bytes(d, "states/G.state1"))
            assertEquals(listOf<Byte>(8), bytes(d, "states/G.state1.png"))
            assertEquals(listOf<Byte>(3), bytes(a, "states/G.state1"))
        }
    }

    @Test fun aStateThatCantBeReadInTheNewFolderStopsTheSwitch() {
        for (bad in listOf("new", "old")) {
            val a = dir(); val b = dir()
            a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3), t0 + 60_000)
            b.put("states/G.state1", byteArrayOf(3), t0 - 60_000)
            assertEquals(bad, null, taken(if (bad == "old") Fault(a, "G.state1", "read") else a, if (bad == "new") Fault(b, "G.state1", "read") else b))
            assertEquals(2, a.all().size)
            assertTrue(taken(a, b)!!.complete)
            assertEquals("G.state1", continues(b))
        }
    }

    @Test fun aStateThereUnderANameOfOtherCaseStopsTheSwitch() {
        val a = dir(); val d = dir()
        a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3), t0 + 60_000)
        // The game asks for the exact name and wouldn't find it.
        val b = object : FileSpace by d { override fun list(path: List<String>) = d.list(path) + if (path == listOf("states")) listOf(SpaceEntry("g.state1", false, 1, t0)) else emptyList() }
        assertEquals(null, taken(a, b))
        assertEquals(2, a.all().size)
    }

    @Test fun onlyANewerStateOfTheNewFoldersOwnComesBeforeTheOneInUse() {
        for (dates in listOf(true, false)) for (own in listOf(-60_000L, 60_000L)) {
            val a = dir(); val d = dir()
            a.put("states/G.state1", byteArrayOf(1), t0)
            d.put("states/G.state", byteArrayOf(4), t0 + own)
            // Without dates of its own every file written there says one date, the old one's too.
            val b = object : FileSpace by d {
                override fun setModified(path: List<String>, time: Long) = dates && d.setModified(path, time)
                override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { if (!dates) File(d.root, "states/$newName").setLastModified(t0 + own) }
            }
            val waits = DataMover.pause
            DataMover.pause = { }
            val r = try { taken(a, b) } finally { DataMover.pause = waits }
            if (own < 0 && !dates) assertEquals(null, r)
            else { assertTrue(r!!.complete); assertEquals(if (own > 0) "G.state" else "G.state1", continues(d)) }
        }
    }

    @Test fun anotherStateOfTheSameNameIsNeverWrittenOverForItsDate() {
        val a = dir(); val b = dir()
        a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3), t0 + 60_000)
        b.put("states/G.state1", byteArrayOf(9), t0 - 60_000)
        assertEquals(listOf("states/G.state1"), taken(a, b)!!.conflicts)
        assertEquals(listOf<Byte>(9), bytes(b, "states/G.state1"))
        assertEquals(listOf<Byte>(3), bytes(a, "states/G.state1"))
    }

    @Test fun aStateThatCantBeReadForAMomentIsNoOtherState() {
        for (bad in listOf("new", "old")) for (times in 1..6) for (pic in listOf(false, true)) {
            val a = dir(); val d = dir()
            a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3), t0 + 60_000)
            d.put("states/G.state1", byteArrayOf(3), t0 - 60_000)
            if (pic) { a.put("states/G.state1.png", byteArrayOf(30), t0 + 60_000); d.put("states/G.state1.png", byteArrayOf(8), t0 - 60_000) }
            var left = times
            fun some(space: DirSpace) = object : FileSpace by space {
                override fun openRead(path: List<String>) = if (path.last() == "G.state1" && left-- > 0) throw IOException("not now") else space.openRead(path)
            }
            val r = taken(if (bad == "old") some(a) else a, if (bad == "new") some(d) else d)
            if (r != null) assertEquals("$bad $times $pic", "G.state1", continues(d))
            assertEquals(listOf<Byte>(3), bytes(d, "states/G.state1"))
        }
    }

    @Test fun onlyAKnownDifferenceIsAnotherState() {
        // No sizes from the new folder: one that ends early there reads as the start of the other.
        for ((there, other) in listOf(byteArrayOf(3, 4) to false, byteArrayOf(3, 9) to true, byteArrayOf(3, 4, 5, 9) to true)) {
            val a = dir(); val d = dir()
            a.put("states/G.state", byteArrayOf(1), t0); a.put("states/G.state1", byteArrayOf(3, 4, 5), t0 + 60_000)
            d.put("states/G.state1", there, t0 - 60_000)
            val b = object : FileSpace by d {
                override fun list(path: List<String>) = d.list(path).map { it.copy(size = 0) }
                override fun entry(path: List<String>) = d.entry(path)?.copy(size = 0)
                override fun openFd(path: List<String>, mode: String) = null
            }
            val r = taken(a, b)
            if (other) assertEquals(listOf("states/G.state1"), r!!.conflicts) else assertEquals(null, r)
            assertArrayEquals(there, File(d.root, "states/G.state1").readBytes())
        }
    }

    @Test fun aNewerStateThatCantBeReadDoesntComeBeforeTheOneInUse() {
        val a = dir(); val d = dir()
        a.put("states/G.state", byteArrayOf(1), t0)
        d.put("states/G.state1", byteArrayOf(4), t0 + 60_000)
        assertEquals("G.state", taken(a, Fault(d, "G.state1", "read"))?.let { continues(d) } ?: "G.state")
        assertEquals(listOf<Byte>(4), bytes(d, "states/G.state1"))
        // An empty one is no state either.
        val c = dir(); val e = dir()
        c.put("states/G.state", byteArrayOf(1), t0)
        e.put("states/G.state1", ByteArray(0), t0 + 60_000)
        assertEquals("G.state", taken(c, e)?.let { continues(e) } ?: "G.state")
        assertTrue(File(e.root, "states/G.state1").exists())
    }
}
