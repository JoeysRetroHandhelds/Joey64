package com.joeysretro.joey64.saves

import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.screens.pakPlace
import com.joeysretro.joey64.launcher.screens.paksLine
import com.joeysretro.joey64.launcher.screens.paksUsed
import com.joeysretro.joey64.launcher.storage.DirSpace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PakTest {
    @get:Rule val tmp = TemporaryFolder()
    private val letters = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    private fun blank() = PakChange.pakOf(FzSaves.blankSrm(), 0)
    private fun note(name: String, pages: Int, ext: String = "", code: String = "NPDE"): PakFile.Note {
        val e = ByteArray(32)
        code.toByteArray().copyInto(e, 0); "4Y".toByteArray().copyInto(e, 4)
        e[8] = 2
        ext.forEachIndexed { i, c -> e[12 + i] = (15 + letters.indexOf(c)).toByte() }
        name.forEachIndexed { i, c -> e[16 + i] = (15 + letters.indexOf(c)).toByte() }
        return PakFile.Note(0, e, List(pages) { 5 + it })
    }
    private fun bytes(n: PakFile.Note, seed: Int) = java.util.Random(seed.toLong()).let { r -> ByteArray(n.pages * 256).also(r::nextBytes) }
    private fun with(vararg notes: PakFile.Note): ByteArray = notes.foldIndexed(blank()) { i, p, n -> PakFile.add(p, n, bytes(n, i)) }
    private fun good(p: ByteArray) = PakFile.read(p) as PakFile.Good

    @Test fun blankPakIsEmpty() {
        assertEquals(123, good(blank()).free)
        assertTrue(good(blank()).notes.isEmpty())
        assertEquals(PakFile.Unused, PakFile.read(ByteArray(PakFile.SIZE)))
        assertEquals(PakFile.Unused, PakFile.read(ByteArray(PakFile.SIZE) { -1 }))
        assertEquals(PakFile.Damaged, PakFile.read(ByteArray(100)))
    }

    @Test fun addedNotesReadBack() {
        val p = with(note("PERFECT DARK", 28), note("PERFECT DARK", 28, "2"))
        val g = good(p)
        assertEquals(listOf("PERFECT DARK", "PERFECT DARK.2"), g.notes.map { it.name })
        assertEquals(67, g.free)
        g.notes.forEachIndexed { i, n -> assertArrayEquals(bytes(n, i), PakFile.data(p, n)) }
        assertArrayEquals(p.copyOfRange(256, 512), p.copyOfRange(512, 768))
    }

    @Test fun deleteGivesBackTheBlankTable() {
        val p = with(note("A", 3))
        val out = PakFile.delete(p, good(p).notes[0])
        assertArrayEquals(blank().copyOfRange(0, 0x500), out.copyOfRange(0, 0x500))
    }

    @Test fun aNoteInPiecesStaysWhole() {
        var p = with(note("A", 10), note("B", 10), note("C", 10))
        p = PakFile.delete(p, good(p).notes[1])
        val d = note("D", 60)
        val data = bytes(d, 9)
        p = PakFile.add(p, d, data)
        val g = good(p)
        assertEquals(listOf("A", "D", "C"), g.notes.map { it.name })
        assertArrayEquals(data, PakFile.data(p, g.notes[1]))
        assertArrayEquals(bytes(g.notes[2], 2), PakFile.data(p, g.notes[2]))
    }

    @Test fun refusals() {
        val p = PakFile.read(with(note("A", 100)))
        assertEquals(PakFile.No.Same, PakFile.refuses(p, note("A", 1)))
        assertEquals(null, PakFile.refuses(p, note("A", 1, "B")))
        assertEquals(PakFile.No.Room, PakFile.refuses(p, note("B", 28)))
        val full = PakFile.read((0 until 16).fold(blank()) { q, i -> PakFile.add(q, note("N$i", 1), ByteArray(256)) })
        assertEquals(PakFile.No.Full, PakFile.refuses(full, note("B", 1)))
        assertEquals("5 pages short" to false, pakPlace(TestWords, p, note("B", 28)))
        assertEquals("No pak yet · a new one is made" to true, pakPlace(TestWords, PakFile.Unused, note("B", 28)))
        assertEquals("23 free" to true, pakPlace(TestWords, p, note("B", 3)))
    }

    @Test fun everyBrokenPartIsDamage() {
        val p = with(note("A", 3), note("B", 3))
        fun broken(at: Int, v: Int, seal: Boolean = false): ByteArray = p.copyOf().also {
            it[at] = v.toByte()
            if (seal) it[257] = (266 until 512).sumOf { i -> it[i].toInt() and 0xFF }.toByte()
        }
        assertEquals(PakFile.Damaged, PakFile.read(broken(40, 7)))                    // the ID
        assertEquals(PakFile.Damaged, PakFile.read(broken(256 + 2 * 5 + 1, 9)))       // the table's sum
        assertEquals(PakFile.Damaged, PakFile.read(broken(256 + 2 * 6 + 1, 5, true))) // a loop
        assertEquals(PakFile.Damaged, PakFile.read(broken(256 + 2 * 7 + 1, 8, true))) // two notes on one page
        assertEquals(PakFile.Damaged, PakFile.read(broken(0x300 + 7, 200)))           // a start off the pak
    }

    private fun game(name: String, vararg paks: Pair<Int, ByteArray>): File {
        val srm = FzSaves.blankSrm().also { b -> for (i in 0 until 2048) b[i] = i.toByte() }
        for ((i, p) in paks) p.copyInto(srm, FzSaves.MEMPAK_AT + i * FzSaves.MEMPAK_SIZE)
        return File(tmp.root, "saves/$name.srm").apply { parentFile!!.mkdirs(); writeBytes(srm) }
    }

    @Test fun copyAndDeleteThroughTheSave() {
        val f = game("G", 0 to with(note("A", 5), note("B", 2)))
        val space = DirSpace(tmp.root)
        val before = f.readBytes()
        val keep = SaveChange(space, null, "G.srm")::keepForPak
        val b = (PakChange.paks(space, "G")[0] as PakFile.Good).notes[1]
        assertEquals(PakChange.Done.Ok, PakChange.copy(space, "G", 0, b, "G", 2, keep))
        assertEquals(PakChange.Done.Same, PakChange.copy(space, "G", 0, b, "G", 2, keep))
        val copied = f.readBytes()
        // Only that pak changed.
        val at = FzSaves.MEMPAK_AT + 2 * FzSaves.MEMPAK_SIZE
        assertArrayEquals(before.copyOfRange(0, at), copied.copyOfRange(0, at))
        assertArrayEquals(before.copyOfRange(at + PakFile.SIZE, before.size), copied.copyOfRange(at + PakFile.SIZE, before.size))
        val p2 = PakChange.pakOf(copied, 2)
        assertArrayEquals(bytes(b, 1), PakFile.data(p2, good(p2).notes[0]))
        assertEquals(PakChange.Done.Ok, PakChange.delete(space, "G", 0, b, keep))
        // Both older saves are kept, newest last.
        val kept = File(tmp.root, "backups").listFiles()!!.filter { it.name.endsWith(".srm") }.sortedBy { it.name }
        assertEquals(2, kept.size)
        assertTrue(kept.any { it.readBytes().contentEquals(before) } && kept.any { it.readBytes().contentEquals(copied) })
        // The page's old list no longer fits the pak: nothing happens.
        assertEquals(PakChange.Done.Failed, PakChange.delete(space, "G", 0, b, keep))
    }

    @Test fun missingFolderSaveStillNeedsTheWorkingCopyBackedUp() {
        game("G", 1 to with(note("A", 5)))
        val working = game("Local", 0 to with(note("B", 2)))
        val progress = working.readBytes()
        val space = DirSpace(tmp.root)
        val a = (PakChange.paks(space, "G")[1] as PakFile.Good).notes[0]
        val change = SaveChange(space, working, "H.srm")
        assertEquals(PakChange.Done.Failed, PakChange.copy(space, "G", 1, a, "H", 1) { false })
        assertEquals(PakChange.Done.Ok, PakChange.copy(space, "G", 1, a, "H", 1, change::keepForPak))
        val kept = File(tmp.root, "backups").listFiles()!!.single { it.name.endsWith(".srm") }
        assertArrayEquals(progress, kept.readBytes())
    }

    @Test fun anotherGameWithoutASaveGetsOne() {
        game("G", 1 to with(note("A", 5)))
        val space = DirSpace(tmp.root)
        val a = (PakChange.paks(space, "G")[1] as PakFile.Good).notes[0]
        assertEquals(PakChange.Done.Ok, PakChange.copy(space, "G", 1, a, "H", 1, SaveChange(space, null, "H.srm")::keepForPak))
        assertEquals(FzSaves.SRM_SIZE.toLong(), File(tmp.root, "saves/H.srm").length())
        assertEquals("Player 2: 1 note, 5 of 123 pages", paksLine(TestWords, PakChange.paks(space, "H")))
    }

    @Test fun nothingIsWrittenWithoutABackupOrOnADamagedPak() {
        val bad = with(note("A", 5)).also { it[40] = 7 }
        val f = game("G", 0 to with(note("A", 5)), 1 to bad)
        val space = DirSpace(tmp.root)
        val before = f.readBytes()
        val a = (PakChange.paks(space, "G")[0] as PakFile.Good).notes[0]
        assertEquals(PakChange.Done.Failed, PakChange.delete(space, "G", 0, a) { false })
        assertEquals(PakChange.Done.Damaged, PakChange.copy(space, "G", 0, a, "G", 1) { true })
        assertEquals(PakChange.Done.Damaged, PakChange.delete(space, "G", 1, a) { true })
        assertArrayEquals(before, f.readBytes())
        assertEquals("Player 1: 1 note, 5 of 123 pages · Player 2: can't be read", paksLine(TestWords, PakChange.paks(space, "G")))
    }

    @Test fun theRowNeedsAWrittenPak() {
        assertFalse(paksUsed(listOf(PakFile.Unused, PakFile.read(blank()))))
        assertTrue(paksUsed(listOf(PakFile.Unused, PakFile.read(with(note("A", 1))))))
        assertTrue(paksUsed(listOf(PakFile.Damaged)))
    }

    @Test fun theGameThatReadsTheNoteComesFirst() {
        fun g(id: Long, title: String, code: String?) = com.joeysretro.joey64.launcher.data.LibraryGame(id, title, "$id".padStart(32, '0'), headerId = code)
        val mine = g(1, "Hexen", "NHXE")
        val games = listOf(mine, g(2, "Aero", "NAEE"), g(3, "Dark (Europe)", "NPDP"), g(4, "Dark (USA)", "NPDE"), g(5, "Homebrew", null))
        assertEquals(listOf(4L, 3L, 2L, 5L), com.joeysretro.joey64.launcher.screens.pakGames(games, mine, note("PERFECT DARK", 28)).map { it.id })
    }

    @Test fun japaneseLetters() {
        val e = note("", 1).entry
        intArrayOf(133, 148, 66, 69, 123).forEachIndexed { i, v -> e[16 + i] = v.toByte() }
        assertEquals("ゾポ。ァワ", PakFile.Note(0, e, listOf(5)).name)
    }
}
