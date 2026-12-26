package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part
import com.joeysretro.joey64.saves.BackupWhen
import com.joeysretro.joey64.saves.SaveBackups
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipInputStream
import kotlin.random.Random

/** Save format: one save under both programs' names, and never a moment without it. */
class SaveFormatSpaceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val paper = "Paper Mario (USA)"
    private val hack = "Some Hack"
    private val paperMd5 = "a722f8161ff489943191330bf8416496"
    private val names = RmgNames(sequenceOf("# list", "$paperMd5\t65EEE53AED7D733C\tPaper Mario (U) [!]"))
    private fun index(owners: Map<String, String> = emptyMap(), vararg more: RmgIndex.Game) = RmgIndex(names, listOf(
        RmgIndex.Game(paper, paperMd5, "65EEE53AED7D733C", "PAPER MARIO"),
        RmgIndex.Game(hack, "0123456789abcdef0123456789abcdef", "1111111122222222", "SUPER MARIO 64")) + more, owners)
    private val paperFla = "Paper Mario (U) [!]-A722F816.fla"

    private var count = 0
    private fun dir() = DirSpace(tmp.newFolder("d${count++}"))
    private fun DirSpace.put(path: String, b: ByteArray, at: Long = 0) = File(root, path).apply { parentFile?.mkdirs(); writeBytes(b); if (at > 0) setLastModified(at) }
    private fun DirSpace.names(sub: String) = File(root, sub).list().orEmpty().filter { it != ".nomedia" }.sorted()
    private fun rmg(d: FileSpace, onKept: (String) -> Unit = {}) = SaveFormatSpace(d, SaveFormat.Rmg, { index() }, onKept)
    private fun ra(d: FileSpace, onKept: (String) -> Unit = {}) = SaveFormatSpace(d, SaveFormat.RetroArch, { index() }, onKept)
    private fun FileSpace.save(name: String) = openRead(listOf("saves", "$name.srm"))?.use { it.readBytes() }
    private fun FileSpace.write(name: String, b: ByteArray) = FileCopy.writeChecked(b.inputStream(), this, listOf("saves", "$name.srm"))
    /** Every save the backups hold, as whole .srm bytes. */
    private fun kept(d: DirSpace) = rmg(d).let { s -> s.list(listOf("backups")).filter { it.name.endsWith(".srm") }
        .map { s.openRead(listOf("backups", it.name))!!.use { i -> i.readBytes() } } }

    private fun srm(seed: Int, vararg parts: Part = arrayOf(Part.Flash)): ByteArray = FzSaves.blankSrm().also { b ->
        for (p in parts) Random(seed * 10 + p.ordinal).nextBytes(p.max).copyInto(b, p.at)
    }

    // ---- names

    @Test fun namesAreTheCoresOwn() {
        assertEquals(RmgNames.Name("Paper Mario (U) [!]-A722F816", "Paper Mario (U) [!]", "-A722F816"), names.of(paperMd5, "", "PAPER MARIO"))
        // By the header's CRC pair when the MD5 isn't listed, and its own header name when nothing is.
        assertEquals("Paper Mario (U) [!]-01234567", names.of("0123456789abcdef0123456789abcdef", "65EEE53AED7D733C", "X")!!.base)
        assertEquals("X_ A_B-01234567", names.of("0123456789abcdef0123456789abcdef", "", "X: A/B")!!.base)
        assertEquals("unknown-01234567", names.of("0123456789abcdef0123456789abcdef", "", "")!!.base)
        assertNull(names.of("0123456789abcdef0123456789abcdef", "", "ﾄﾞﾗｴﾓﾝ"))
        val twice = RmgNames(sequenceOf("aa\t1111111122222222\tOne", "bb\t1111111122222222\tTwo"))
        assertEquals("H-01234567", twice.of("0123456789abcdef0123456789abcdef", "1111111122222222", "H")!!.base)
        val long = RmgNames(sequenceOf("$paperMd5\t\tLegend of Zelda, The - Majora's Mask (U) [!]"))
        assertEquals("Legend of Zelda, The - Majora's -A722F816", long.of(paperMd5, "", "")!!.base)
    }

    @Test fun theShippedListReads() {
        val list = RmgNames(File("src/main/assets/rmgnames.tsv").bufferedReader().readLines().asSequence())
        assertEquals("Paper Mario (U) [!]-A722F816", list.of(paperMd5, "", "PAPER MARIO")!!.base)
    }

    // ---- files RMG's and simple64's own code wrote

    private val written: Map<String, ByteArray> by lazy {
        val out = HashMap<String, ByteArray>()
        ZipInputStream(javaClass.getResourceAsStream("/rmg-saves.zip")!!).use { z -> while (true) { val e = z.nextEntry ?: break; out[e.name] = z.readBytes() } }
        out
    }

    @Test fun everyKindOfTheirFilesRoundTrips() {
        for (who in listOf("rmg", "simple")) for ((file, part) in listOf("long.eep" to Part.Eeprom, "save.sra" to Part.Sram, "save.fla" to Part.Flash, "p4.mpk" to Part.Mempaks)) {
            val theirs = written.getValue("$who/$file")
            val d = dir()
            val name = "Paper Mario (U) [!]-A722F816.${part.ext}"
            d.put("saves/$name", theirs)
            // To RetroArch's format: the bytes stand in their place in the .srm, untouched.
            assertTrue(ra(d).settle(paper))
            assertEquals(listOf("$paper.srm"), d.names("saves"))
            val srm = File(d.root, "saves/$paper.srm").readBytes()
            assertArrayEquals(theirs, SaveParts.region(srm, part))
            // And back: the same file under the same name.
            assertTrue(rmg(d).settle(paper))
            assertEquals(listOf(name), d.names("saves"))
            assertArrayEquals("$who $file", theirs, File(d.root, "saves/$name").readBytes())
        }
    }

    @Test fun aShortEepromReadsAndGrowsToTheCoresSize() {
        val theirs = written.getValue("rmg/short.eep")
        val d = dir()
        d.put("saves/Paper Mario (U) [!].eep", theirs)
        val srm = rmg(d).save(paper)!!
        assertArrayEquals(theirs, srm.copyOf(512))
        assertTrue((512 until 2048).all { srm[it] == 0xFF.toByte() })
        assertTrue(rmg(d).write(paper, srm.copyOf().also { it[0] = 9 }))
        // The whole-name file is the one the core reads, so that is the one written.
        assertEquals(listOf("Paper Mario (U) [!].eep"), d.names("saves"))
        assertEquals(2048L, File(d.root, "saves/Paper Mario (U) [!].eep").length())
    }

    // ---- reading and writing

    @Test fun aSaveIsWrittenAndReadInTheChosenFormat() {
        val d = dir()
        val s = rmg(d)
        val a = srm(1, Part.Eeprom, Part.Flash, Part.Sram, Part.Mempaks)
        assertTrue(s.write(paper, a))
        assertEquals(listOf("eep", "fla", "mpk", "sra"), d.names("saves").map { it.substringAfterLast('.') })
        assertArrayEquals(a, s.save(paper))
        assertEquals(listOf("$paper.srm"), s.list(listOf("saves")).map { it.name })
        assertEquals(FzSaves.SRM_SIZE.toLong(), s.entry(listOf("saves", "$paper.srm"))!!.size)
        val b = srm(2)
        assertTrue(s.write(paper, b))
        assertArrayEquals(b, s.save(paper))
        assertTrue(s.delete(listOf("saves", "$paper.srm")))
        assertEquals(emptyList<String>(), d.names("saves"))
        assertNull(s.save(paper))
    }

    @Test fun aGameWithNoKnownNameKeepsItsSrm() {
        val d = dir()
        assertTrue(rmg(d).write("Not in the library", srm(1)))
        assertEquals(listOf("Not in the library.srm"), d.names("saves"))
    }

    @Test fun otherFilesPassThrough() {
        val d = dir()
        d.put("saves/transferpak/Pokemon Blue.srm", byteArrayOf(1))
        d.put("saves/SimCity 64.ndd.disk_save", byteArrayOf(2))
        d.put("saves/Stranger-FFFFFFFF.eep", ByteArray(512))
        val s = rmg(d)
        assertEquals(listOf("SimCity 64.ndd.disk_save", "Stranger-FFFFFFFF.eep", "transferpak"), s.list(listOf("saves")).map { it.name }.sorted())
        assertEquals(1, s.openRead(listOf("saves", "transferpak", "Pokemon Blue.srm"))!!.use { it.read() })
        assertTrue(FileCopy.writeChecked(byteArrayOf(5).inputStream(), s, listOf("saves", "transferpak", "Pokemon Blue.srm")))
        assertEquals(5, File(d.root, "saves/transferpak/Pokemon Blue.srm").readBytes()[0].toInt())
    }

    @Test fun backupsAreInTheFormatAndBothKindsRestore() {
        val d = dir()
        val old = srm(1); val new = srm(2)
        d.put("backups/$paper 2026-11-01 0900.srm", old)
        val s = rmg(d)
        s.write(paper, new)
        assertEquals(1, SaveBackups.backUp(s, paper, BackupWhen.OnStart, 20).made.size)
        assertEquals(1, d.names("backups").count { it.endsWith(".fla") })
        assertEquals(2, s.list(listOf("backups")).count { it.name.startsWith(paper) && it.name.endsWith(".srm") })
        assertTrue(kept(d).any { it.contentEquals(old) } && kept(d).any { it.contentEquals(new) })
        // The same save again makes no second backup.
        assertEquals(0, SaveBackups.backUp(s, paper, BackupWhen.OnStart, 20).made.size)
    }

    // ---- both formats at once

    @Test fun theNewerOfTwoSavesWinsAndTheOtherIsKept() {
        for (flaNewer in listOf(true, false)) for (format in SaveFormat.entries) {
            val d = dir()
            val a = srm(1); val b = srm(2)
            d.put("saves/$paper.srm", a, if (flaNewer) 1_000_000_000_000 else 1_000_000_100_000)
            d.put("saves/$paperFla", SaveParts.region(b, Part.Flash), if (flaNewer) 1_000_000_100_000 else 1_000_000_000_000)
            val told = ArrayList<String>()
            val s = SaveFormatSpace(d, format, { index() }) { told += it }
            val win = if (flaNewer) b else a
            assertArrayEquals(win, s.save(paper))
            assertTrue(s.settle(paper))
            assertArrayEquals(win, s.save(paper))
            assertTrue(s.settled(paper))
            assertEquals(1, s.files(paper).size)
            assertTrue(kept(d).any { it.contentEquals(if (flaNewer) a else b) })
            assertEquals(listOf(paper), told)
        }
    }

    @Test fun aBlankSaveNeverWinsByItsDate() {
        val d = dir()
        val real = srm(1)
        d.put("saves/$paper.srm", real, 1_000_000_000_000)
        // As RMG makes one at a game's first start: a formatted pak with a serial of its own.
        val pak = ByteArray(Part.Mempaks.max).also { for (i in 0 until 4) FzSaves.formatMempak(it, i * FzSaves.MEMPAK_SIZE, IntArray(6) { 77 + it }) }
        d.put("saves/Paper Mario (U) [!]-A722F816.mpk", pak, 1_000_000_900_000)
        val s = rmg(d)
        assertArrayEquals(real, s.save(paper))
        assertTrue(s.settle(paper))
        assertArrayEquals(real, s.save(paper))
    }

    @Test fun nothingIsReplacedWhileTheLoserCantBeKept() {
        val d = dir()
        val a = srm(1); val b = srm(2)
        d.put("saves/$paper.srm", a, 1_000_000_000_000)
        d.put("saves/$paperFla", SaveParts.region(b, Part.Flash), 1_000_000_100_000)
        val noBackups = object : FileSpace by d {
            override fun openWrite(path: List<String>): OutputStream = if (path[0] == "backups") throw IOException("no space") else d.openWrite(path)
        }
        val s = rmg(noBackups)
        assertFalse(s.settle(paper))
        assertFalse(s.write(paper, srm(3)))
        assertArrayEquals(a, File(d.root, "saves/$paper.srm").readBytes())
        assertArrayEquals(SaveParts.region(b, Part.Flash), File(d.root, "saves/$paperFla").readBytes())
    }

    @Test fun anotherProgramsNewerFileBeatsACutOffWrite() {
        val d = dir()
        val ours = srm(1); val theirs = srm(2)
        d.put("saves/$paper.srm.joey64-new", ours, 1_000_000_000_000)
        d.put("saves/$paperFla", SaveParts.region(theirs, Part.Flash), 1_000_000_100_000)
        val s = rmg(d)
        assertTrue(s.settle(paper))
        assertArrayEquals(theirs, s.save(paper))
        assertTrue(kept(d).any { it.contentEquals(ours) })
    }

    // ---- cut off, full, pulled

    private class Killed : Error()
    private enum class Fault { Killed, KilledMidWrite, Full, Pulled }

    /** [at]: the step it happens at; every later one fails too, until the folder is looked at anew. */
    private class Faulty(val d: DirSpace, val at: Int, val fault: Fault) : FileSpace by d {
        var n = 0
        val pulled get() = fault == Fault.Pulled && n >= at
        private fun step(): Boolean {
            if (++n < at) return true
            if (fault == Fault.Killed) throw Killed()
            return fault == Fault.Full
        }
        override fun list(dir: List<String>) = if (pulled) emptyList() else d.list(dir)
        override fun exists(path: List<String>) = !pulled && d.exists(path)
        override fun entry(path: List<String>) = if (pulled) null else d.entry(path)
        override fun openRead(path: List<String>) = if (pulled) null else d.openRead(path)
        override fun rename(path: List<String>, newName: String) = step() && d.rename(path, newName)
        override fun delete(path: List<String>): Boolean = if (!d.exists(path) && !pulled) true else step() && d.delete(path)
        override fun openWrite(path: List<String>): OutputStream {
            val ok = step()
            if (n < at) return d.openWrite(path)
            if (!ok && fault != Fault.KilledMidWrite) throw IOException("gone")
            val out = d.openWrite(path)
            return object : OutputStream() {
                var left = 100
                override fun write(b: Int) { if (left-- <= 0) { if (fault == Fault.KilledMidWrite) { out.close(); throw Killed() }; throw IOException("no space left on device") }; out.write(b) }
                override fun close() = out.close()
            }
        }
    }

    /** Runs [act] with [fault] at each step in turn; [after] looks at the folder then, before and after it is settled. */
    private fun atEveryStep(set: (DirSpace) -> Unit, act: (FileSpace) -> Unit, after: (DirSpace, String) -> Unit) {
        for (fault in Fault.entries) {
            var at = 1
            while (true) {
                val d = dir()
                set(d)
                val f = Faulty(d, at, fault)
                try { act(f) } catch (_: Killed) { } catch (_: IOException) { }
                if (f.n < at) break
                after(d, "$fault at step $at")
                at++
                assertTrue("never ends", at < 200)
            }
            assertTrue("$fault did nothing", at > 3)
        }
    }

    @Test fun aConversionCutOffAnywhereLosesNothing() {
        val a = srm(1, Part.Eeprom, Part.Flash, Part.Mempaks)
        for (to in SaveFormat.entries) atEveryStep(
            set = { d -> if (to == SaveFormat.Rmg) d.put("saves/$paper.srm", a) else for ((p, b) in SaveParts.split(a)) d.put("saves/Paper Mario (U) [!]-A722F816.${p.ext}", b) },
            act = { SaveFormatSpace(it, to, { index() }).settle(paper) },
        ) { d, what ->
            val s = SaveFormatSpace(d, to, { index() })
            assertArrayEquals("$to $what: before", a, s.save(paper))
            s.settleAll()
            assertArrayEquals("$to $what: swaps settled", a, s.save(paper))
            assertTrue("$to $what", s.settle(paper))
            assertArrayEquals("$to $what: after", a, s.save(paper))
            assertTrue("$to $what", s.settled(paper))
            assertTrue("$to $what: ${d.names("saves")}", d.names("saves").none { "joey64-new" in it || "joey64-old" in it })
            // The old files are in the backups.
            assertTrue("$to $what", kept(d).any { it.contentEquals(a) })
        }
    }

    @Test fun aSaveCutOffAnywhereIsTheOldOneOrTheNew() {
        val a = srm(1, Part.Eeprom, Part.Flash); val b = srm(2, Part.Eeprom, Part.Flash, Part.Sram)
        atEveryStep(
            set = { d -> rmg(d).write(paper, a) },
            act = { rmg(it).write(paper, b) },
        ) { d, what ->
            val s = rmg(d)
            s.settleAll()
            assertTrue(what, s.settle(paper))
            val now = s.save(paper)
            assertTrue("$what: neither save", now.contentEquals(a) || now.contentEquals(b))
            // And the game can go on saving.
            assertTrue(what, s.write(paper, srm(3)))
            assertArrayEquals(what, srm(3), s.save(paper))
        }
    }

    @Test fun aSaveThatSaysItWasWrittenIsThere() {
        val a = srm(1); val b = srm(2, Part.Eeprom, Part.Flash)
        for (fault in listOf(Fault.Full, Fault.Pulled)) for (at in 1..60) {
            val d = dir()
            rmg(d).write(paper, a)
            val f = Faulty(d, at, fault)
            val said = try { rmg(f).write(paper, b) } catch (_: IOException) { false }
            val s = rmg(d)
            s.settleAll()
            if (said) assertArrayEquals("$fault at $at", b, s.save(paper))
            else assertTrue("$fault at $at", s.save(paper).let { it.contentEquals(a) || it.contentEquals(b) })
        }
    }

    @Test fun twoSavesSettledCutOffAnywhereKeepBoth() {
        val a = srm(1); val b = srm(2, Part.Eeprom, Part.Flash)
        for (to in SaveFormat.entries) atEveryStep(
            set = { d ->
                d.put("saves/$paper.srm", a, 1_000_000_000_000)
                for ((p, x) in SaveParts.split(b)) d.put("saves/Paper Mario (U) [!]-A722F816.${p.ext}", x, 1_000_000_100_000)
            },
            act = { SaveFormatSpace(it, to, { index() }).settle(paper) },
        ) { d, what ->
            val s = SaveFormatSpace(d, to, { index() })
            s.settleAll()
            assertTrue("$to $what", s.settle(paper))
            assertArrayEquals("$to $what", b, s.save(paper))
            assertTrue("$to $what: the older one is gone", kept(d).any { it.contentEquals(a) })
        }
    }

    @Test fun aDeleteCutOffNeverLeavesHalfASave() {
        val a = srm(1, Part.Eeprom, Part.Flash, Part.Mempaks)
        atEveryStep(set = { rmg(it).write(paper, a) }, act = { rmg(it).delete(listOf("saves", "$paper.srm")) }) { d, what ->
            val s = rmg(d)
            val now = s.save(paper)
            assertTrue("$what: half a save", now == null || now.contentEquals(a))
            assertTrue(what, s.write(paper, srm(2)))
            assertArrayEquals(what, srm(2), s.save(paper))
        }
    }

    @Test fun aCopyThatDoesntReadBackLeavesTheOldSave() {
        val a = srm(1)
        val d = dir()
        d.put("saves/$paper.srm", a)
        // The card takes the write and gives back something else.
        val bad = object : FileSpace by d {
            override fun openRead(path: List<String>) = d.openRead(path)?.let { i ->
                if (path[0] == "saves" && ".fla" in path[1]) i.use { it.readBytes() }.also { b -> b[5] = (b[5] + 1).toByte() }.inputStream() else i }
        }
        rmg(bad).settle(paper)
        assertArrayEquals(a, File(d.root, "saves/$paper.srm").readBytes())
        assertArrayEquals(a, rmg(d).save(paper))
    }

    // ---- changing the format, copying, moving

    @Test fun aChangeOfFormatSaysWhatStays() {
        val d = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$hack.srm", srm(2)); d.put("saves/Old Hack.srm", srm(3)); d.put("saves/Odd (USA).srm", ByteArray(10))
        val plan = SaveFormatWork.survey(d, SaveFormat.Rmg, index())
        assertEquals(setOf(paper, hack), plan.names.toSet())
        assertEquals(setOf(SaveFormatWork.Left("Old Hack.srm", SaveFormatWork.Why.NotInLibrary), SaveFormatWork.Left("Odd (USA).srm", SaveFormatWork.Why.OtherSize)), plan.left.toSet())
        val done = SaveFormatWork.change(rmg(d), plan.names)
        assertEquals(emptyList<String>(), done.failed)
        assertEquals(listOf("Odd (USA).srm", "Old Hack.srm", paperFla, "SUPER MARIO 64-01234567.fla"), d.names("saves"))
        // And back.
        val back = SaveFormatWork.survey(d, SaveFormat.RetroArch, index())
        assertEquals(setOf(paper, hack), back.names.toSet())
        assertEquals(emptyList<String>(), SaveFormatWork.change(ra(d), back.names).failed)
        assertArrayEquals(srm(1), File(d.root, "saves/$paper.srm").readBytes())
    }

    @Test fun aChangeStopsForAGameAndTheRestGoesOnLater() {
        val d = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$hack.srm", srm(2))
        d.put("saves/$hack.srm.joey64-new.joey64-part", ByteArray(10))
        val plan = SaveFormatWork.survey(d, SaveFormat.Rmg, index())
        var asked = 0
        val first = SaveFormatWork.change(rmg(d), plan.names) { asked++ == 0 }
        assertEquals(plan.names.take(1), first.names); assertEquals(emptyList<String>(), first.failed)
        assertArrayEquals(srm(1), rmg(d).save(paper)); assertArrayEquals(srm(2), rmg(d).save(hack))
        rmg(d).settleAll()
        val rest = SaveFormatWork.survey(d, SaveFormat.Rmg, index())
        assertEquals(plan.names.toSet(), SaveFormatWork.change(rmg(d), rest.names).names.toSet())
        assertEquals(listOf(paperFla, "SUPER MARIO 64-01234567.fla"), d.names("saves"))
        assertArrayEquals(srm(1), rmg(d).save(paper)); assertArrayEquals(srm(2), rmg(d).save(hack))
    }

    @Test fun oneRomUnderTwoNamesGivesTheNewestSave() {
        val d = dir()
        d.put("saves/$paper.srm", srm(1), 1_000_000_000_000); d.put("saves/PM copy.srm", srm(2), 1_000_000_100_000)
        val games = index(emptyMap(), RmgIndex.Game("PM copy", paperMd5, "", "PAPER MARIO"))
        val plan = SaveFormatWork.survey(d, SaveFormat.Rmg, games)
        assertEquals(listOf("PM copy"), plan.names)
        assertEquals(listOf(SaveFormatWork.Left("$paper.srm", SaveFormatWork.Why.SameRom)), plan.left)
        val s = SaveFormatSpace(d, SaveFormat.Rmg, { games.with(plan.owners) })
        SaveFormatWork.change(s, plan.names)
        assertArrayEquals(srm(2), s.save("PM copy")); assertArrayEquals(srm(1), s.save(paper))
    }

    @Test fun aCopyKeepsOrReplacesAndTouchesNothingElse() {
        val d = dir(); val out = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$hack.srm", srm(2)); d.put("saves/Blank.srm", FzSaves.blankSrm())
        val theirs = SaveParts.region(srm(9), Part.Flash)
        out.put(paperFla, theirs); out.put("notes.txt", byteArrayOf(1)); out.put("$paper.srm", byteArrayOf(3))
        val names = SaveFormatWork.saved(d)
        assertEquals(setOf(paper, hack), names.toSet())
        var plan = SaveFormatWork.copyPlan(d, names, SaveFormat.Rmg, out, index())
        assertEquals(setOf(paper), plan.there)
        assertEquals(listOf(paper), SaveFormatWork.copy(d, plan, replace = false).kept)
        assertArrayEquals(theirs, File(out.root, paperFla).readBytes())
        plan = SaveFormatWork.copyPlan(d, names, SaveFormat.Rmg, out, index())
        assertEquals(2, SaveFormatWork.copy(d, plan, replace = true).names.size)
        assertArrayEquals(SaveParts.region(srm(1), Part.Flash), File(out.root, paperFla).readBytes())
        assertEquals(listOf(paperFla, "$paper.srm", "SUPER MARIO 64-01234567.fla", "notes.txt").sorted(), out.names(""))
        assertArrayEquals(srm(1), File(d.root, "saves/$paper.srm").readBytes())
        val ra = SaveFormatWork.copyPlan(d, names, SaveFormat.RetroArch, dir(), index())
        assertEquals(2, SaveFormatWork.copy(d, ra, replace = false).names.size)
        assertArrayEquals(srm(1), ra.folder.save(paper))
    }

    @Test fun aCopyToAFullCardLeavesNoPieces() {
        val d = dir(); val out = dir()
        d.put("saves/$paper.srm", srm(1, Part.Eeprom, Part.Flash))
        for (at in 1..8) {
            val f = Faulty(out, at, Fault.Full)
            val r = SaveFormatWork.copy(d, SaveFormatWork.copyPlan(d, listOf(paper), SaveFormat.Rmg, f, index()), replace = false)
            if (f.n < at) break
            if (r.failed.isNotEmpty()) assertEquals("at $at", emptyList<String>(), out.names(""))
            out.names("").forEach { File(out.root, it).delete() }
        }
    }

    @Test fun aMovedFolderBringsTheSavesInItsFormat() {
        val from = dir(); val to = dir()
        rmg(from).write(paper, srm(1, Part.Eeprom, Part.Flash))
        from.put("backups/$paper 2026-11-01 0900.srm", srm(4))
        val moved = DataMover.move(rmg(from), rmg(to))
        assertEquals(emptyList<String>(), moved.conflicts)
        assertArrayEquals(srm(1, Part.Eeprom, Part.Flash), rmg(to).save(paper))
        assertEquals(2, to.names("saves").size)
        assertEquals(emptyList<String>(), from.names("saves"))
        assertTrue(kept(to).any { it.contentEquals(srm(4)) })
        assertNotNull(rmg(to).entry(listOf("saves", "$paper.srm")))
    }

    /** A save deleted outside Joey64 goes back at the next start, under the format's own name; one only in the other format isn't gone. */
    @Test fun aSaveDeletedFromTheFolderGoesBackInEitherFormat() {
        for (format in SaveFormat.entries) for (left in listOf("nothing", "the other format's")) {
            val case = "$format $left"
            val d = dir(); val space = SaveFormatSpace(d, format, { index() }, {})
            val work = tmp.newFolder("work ${count++}"); val stamps = HashMap<String, Long>(); val texts = HashMap<String, String?>()
            val st = object : SrmSync.Stamps {
                override fun get(key: String) = stamps[key] ?: -1L
                override fun put(key: String, at: Long) { stamps[key] = at }
                override fun text(key: String): String? = texts[key]
                override fun putText(key: String, value: String?) { texts[key] = value }
            }
            val mine = srm(1); val other = srm(2)
            File(work, "$paper.srm").writeBytes(mine)
            d.put("saves/Other.srm", srm(3))
            assertTrue(case, SrmSync.pushFile(space, work, "$paper.srm", st))
            for (n in d.names("saves")) if (n != "Other.srm") assertTrue(case, File(d.root, "saves/$n").delete())
            if (left != "nothing") assertTrue(case, SaveFormatSpace(d, SaveFormat.entries.first { it != format }, { index() }, {}).write(paper, other))
            SrmSync.pullFile(space, work, "$paper.srm", st)
            assertArrayEquals(case, if (left == "nothing") mine else other, space.save(paper))
        }
    }
}
