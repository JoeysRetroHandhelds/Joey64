package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.random.Random

/** Save format: a game that left the library, a listing with a file missing, and a copy of a save that is behind. */
class SaveFormatKeepsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val md5 = "a722f8161ff489943191330bf8416496"
    private val names = RmgNames(sequenceOf("$md5\t65EEE53AED7D733C\tPaper Mario (U) [!]"))
    private val a = "Paper Mario (USA)"
    private val b = "Paper Mario (copy)"
    private fun game(name: String) = RmgIndex.Game(name, md5, "65EEE53AED7D733C", "PAPER MARIO")
    private val stem = "Paper Mario (U) [!]-A722F816"
    private val saves = listOf("saves")

    private var count = 0
    private fun dir() = DirSpace(tmp.newFolder("d${count++}"))
    private fun DirSpace.put(path: String, b: ByteArray, at: Long = 0) = File(root, path).apply { parentFile?.mkdirs(); writeBytes(b); if (at > 0) setLastModified(at) }
    private fun DirSpace.files() = root.walkTopDown().filter { it.isFile && it.name != ".nomedia" }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readBytes().toList() }
    private fun over(d: FileSpace, format: SaveFormat, games: List<RmgIndex.Game> = listOf(game(a)), owners: Map<String, String> = emptyMap()) =
        SaveFormatSpace(d, format, { RmgIndex(names, games, owners) })
    private fun FileSpace.save(name: String) = openRead(saves + "$name.srm")?.use { it.readBytes() }
    private fun srm(seed: Int, vararg parts: Part = arrayOf(Part.Eeprom, Part.Mempaks)): ByteArray = FzSaves.blankSrm().also { s ->
        for (p in parts) Random(seed * 10 + p.ordinal).nextBytes(p.max).copyInto(s, p.at)
    }

    /** [d] with the files ending in [ext] left out of its listing; [byName]: each is still found by its name. */
    private fun without(d: DirSpace, ext: String, byName: Boolean = false) = object : FileSpace by d {
        override fun list(dir: List<String>) = d.list(dir).filter { !it.name.endsWith(ext) }
        override fun entry(path: List<String>) = if (byName) d.entry(path) else list(path.dropLast(1)).firstOrNull { it.name == path.last() }
        override fun exists(path: List<String>) = entry(path) != null
        override fun rename(path: List<String>, newName: String) = !d.exists(path.dropLast(1) + newName) && d.rename(path, newName)
    }

    // ---- a game that isn't in the library

    @Test fun aGameThatLeftTheLibraryKeepsItsSave() {
        val d = dir()
        val known = RmgIndex.merged(emptyList(), listOf(game(a)))
        d.put("saves/$a.srm", srm(1))
        assertTrue(over(d, SaveFormat.Rmg, known).settle(a))
        // Its folder left the library; a frontend starts it.
        val after = RmgIndex.merged(known, emptyList())
        assertArrayEquals(srm(1), over(d, SaveFormat.Rmg, after, mapOf("-A722F816" to a)).save(a))
    }

    @Test fun aCopyOfTheRomNeverGetsTheOthersSave() {
        val d = dir()
        val both = RmgIndex.merged(emptyList(), listOf(game(a), game(b)))
        d.put("saves/$a.srm", srm(1)); d.put("saves/$b.srm", srm(2))
        val owners = mapOf("-A722F816" to a)
        for (n in listOf(a, b)) over(d, SaveFormat.Rmg, both, owners).settle(n)
        // Only the copy is in the library now, with and without a note of whose the files are.
        val now = RmgIndex.merged(both, listOf(game(b)))
        for (o in listOf(owners, emptyMap())) {
            val s = over(d, SaveFormat.Rmg, now, o)
            assertArrayEquals(srm(1), s.save(a))
            assertArrayEquals(srm(2), s.save(b))
        }
        // The copy's next save goes to its own file.
        assertTrue(FileCopy.writeChecked(srm(3).inputStream(), over(d, SaveFormat.Rmg, now, owners), saves + "$b.srm"))
        assertArrayEquals(srm(1), over(d, SaveFormat.Rmg, now, owners).save(a))
    }

    @Test fun theGamesSeenKeepTheirOrderAndTakeTheLibrarysNews() {
        val new = game(a).copy(md5 = "0123456789abcdef0123456789abcdef")
        assertEquals(listOf(game(b), new), RmgIndex.merged(listOf(game(b), game(a)), listOf(new)))
        assertEquals(listOf(game(a), game(b)), RmgIndex.merged(listOf(game(a)), listOf(game(b), game(a))))
    }

    // ---- a listing with a file missing

    private fun split(d: DirSpace, seed: Int) { for ((p, x) in SaveParts.split(srm(seed))) d.put("saves/$stem.${p.ext}", x) }

    @Test fun aSaveWithAPartTheListingLeftOutIsNeitherReadNorConverted() {
        for (byName in listOf(false, true)) for (ext in listOf(".eep", ".mpk")) {
            val d = dir()
            split(d, 1)
            val before = d.files()
            val bad = without(d, ext, byName)
            assertThrowsIO { over(bad, SaveFormat.Rmg).save(a) }
            assertFalse(over(bad, SaveFormat.RetroArch).settle(a))
            assertEquals(listOf(a), SaveFormatWork.change(over(bad, SaveFormat.RetroArch), listOf(a)).failed)
            assertFalse(over(bad, SaveFormat.Rmg).settleToMove())
            assertEquals(before, d.files())
            // Listed whole again: nothing is lost.
            assertTrue(over(d, SaveFormat.RetroArch).settle(a))
            assertArrayEquals(srm(1), over(d, SaveFormat.RetroArch).save(a))
        }
    }

    @Test fun aSaveIsNotWrittenOverFilesTheListingLeftOut() {
        for (ext in listOf(".eep", ".mpk", "")) {
            val d = dir()
            split(d, 1)
            val before = d.files()
            val s = over(without(d, ext), SaveFormat.Rmg)
            assertFalse(ext, FileCopy.writeChecked(srm(2).inputStream(), s, saves + "$a.srm"))
            assertEquals(ext, before, d.files())
            assertFalse(s.knownAbsent(saves + "$a.srm"))
        }
    }

    @Test fun aPartThatCantBeOpenedIsNotTakenForNeverSaved() {
        val d = dir()
        split(d, 1)
        // A provider that gives no sizes and doesn't open this one now.
        val bad = object : FileSpace by d {
            override fun list(dir: List<String>) = d.list(dir).map { it.copy(size = 0) }
            override fun entry(path: List<String>) = d.entry(path)?.copy(size = 0)
            override fun openRead(path: List<String>) = if (path.last().endsWith(".eep")) null else d.openRead(path)
        }
        assertThrowsIO { over(bad, SaveFormat.Rmg).save(a) }
        assertFalse(over(bad, SaveFormat.RetroArch).settle(a))
        assertEquals(setOf("saves/$stem.eep", "saves/$stem.mpk"), d.files().keys)
    }

    @Test fun aSaveOfOneKindStillWorks() {
        val d = dir()
        d.put("saves/$stem.fla", SaveParts.region(srm(1, Part.Flash), Part.Flash))
        assertArrayEquals(srm(1, Part.Flash), over(d, SaveFormat.Rmg).save(a))
        assertTrue(over(d, SaveFormat.RetroArch).settle(a))
        assertArrayEquals(srm(1, Part.Flash), over(d, SaveFormat.RetroArch).save(a))
    }

    @Test fun aGameThatCantBeReadIsCountedAsNotCopied() {
        val d = dir(); val to = dir()
        split(d, 1)
        to.put("$a.srm", srm(5))
        val from = over(without(d, ".eep"), SaveFormat.Rmg)
        val found = SaveFormatWork.saved(from)
        assertEquals(listOf(a), found)
        val plan = SaveFormatWork.copyPlan(from, found, SaveFormat.RetroArch, to, RmgIndex(names, listOf(game(a))))
        assertEquals(listOf(a), SaveFormatWork.copy(from, plan, replace = true).failed)
        assertArrayEquals(srm(5), File(to.root, "$a.srm").readBytes())
        val mute = object : FileSpace by d { override fun unlisted(dir: List<String>) = true }
        assertThrowsIO { SaveFormatWork.saved(mute) }
    }

    @Test fun aCopyIntoAFolderWithAPartLeftOutChangesNothing() {
        val d = dir(); val to = dir()
        d.put("saves/$a.srm", srm(1, Part.Mempaks))
        for ((p, x) in SaveParts.split(srm(5))) to.put("$stem.${p.ext}", x)
        val before = to.files()
        val index = RmgIndex(names, listOf(game(a)))
        val plan = SaveFormatWork.copyPlan(d, listOf(a), SaveFormat.Rmg, without(to, ".eep"), index)
        assertEquals(listOf(a), SaveFormatWork.copy(d, plan, replace = true).failed)
        assertEquals(before, to.files())
        // An empty folder, and one with nothing of this game, take it.
        for (other in listOf(false, true)) {
            val c = dir()
            if (other) c.put("notes.txt", byteArrayOf(1))
            val p = SaveFormatWork.copyPlan(d, listOf(a), SaveFormat.Rmg, c, index)
            assertEquals(listOf(a), SaveFormatWork.copy(d, p, replace = false).names)
        }
    }

    // ---- a copy after a save that didn't get to the folder

    @Test fun aSaveThatIsBehindIsNotCopiedOverANewerOne() {
        val d = dir(); val to = dir()
        d.put("saves/$a.srm", srm(1)); to.put("$a.srm", srm(2))
        val index = RmgIndex(names, listOf(game(a)))
        for (format in SaveFormat.entries) {
            val plan = SaveFormatWork.copyPlan(d, listOf(a), format, to, index)
            val done = SaveFormatWork.copy(d, plan, replace = true, stale = setOf(a))
            assertEquals(listOf(a), done.failed)
            assertEquals(setOf("$a.srm"), to.files().keys)
            assertArrayEquals(srm(2), File(to.root, "$a.srm").readBytes())
        }
    }

    private fun assertThrowsIO(job: () -> Unit) {
        try { job() } catch (_: IOException) { return }
        assertNull("no IOException", "")
    }
}
