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

    @Test fun aMovedSaveKeepsItsOldDateAndIsNeverTakenForADeletedOne() {
        val from = dir(); val to = dir()
        val old = 1_700_000_000_000L
        from.put("saves/$paper.srm", srm(1), old)
        // A delete cut off in the new place, long after the save was made.
        to.put("saves/$paper.srm.joey64-gone", byteArrayOf(1), old + 86_400_000L)
        for (space in listOf(rmg(to), ra(to))) {
            val r = DataMover.move(from, space, listOf(DataKind.Saves))
            assertEquals(1, r.moved)
            assertArrayEquals(srm(1), space.save(paper))
            assertEquals(old, space.entry(listOf("saves", "$paper.srm"))!!.modified)
            assertTrue(space.delete(listOf("saves", "$paper.srm")))
            from.put("saves/$paper.srm", srm(1), old)
            to.put("saves/$paper.srm.joey64-gone", byteArrayOf(1), old + 86_400_000L)
        }
    }

    @Test fun aSaveNotSettledYetKeepsItsOwnDate() {
        val d = dir()
        d.put("saves/$paper.srm", srm(1), 1_700_000_000_000L)
        d.put("saves/$paper.srm${SaveFormatSpace.NEW}", srm(2), 1_700_000_100_000L)
        assertFalse(rmg(d).setModified(listOf("saves", "$paper.srm"), 1_600_000_000_000L))
        assertTrue(rmg(d).settle(paper))
        assertArrayEquals(srm(2), rmg(d).save(paper))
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

    // ---- nothing that was there is lost

    private val paperEep = paperFla.replace(".fla", ".eep")
    private fun flash(seed: Int) = SaveParts.region(srm(seed), Part.Flash)
    private fun eep(b: ByteArray) = SaveParts.region(b, Part.Eeprom)
    private fun bytes(d: DirSpace, path: String) = File(d.root, path).takeIf { it.exists() }?.readBytes()
    private fun copyTo(out: FileSpace, save: ByteArray, replace: Boolean, between: () -> Unit = {}): SaveFormatWork.Copied {
        val from = dir()
        from.put("saves/$paper.srm", save)
        val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, out, index())
        between()
        return SaveFormatWork.copy(from, plan, replace)
    }

    @Test fun aSaveThatAppearsAfterTheQuestionStays() {
        for (replace in listOf(false, true)) {
            val out = dir()
            val r = copyTo(out, srm(4, Part.Eeprom, Part.Flash), replace) { out.put(paperFla, flash(2)) }
            assertEquals(listOf(paper), r.failed)
            assertArrayEquals(flash(2), bytes(out, paperFla))
            assertEquals(listOf(paperFla), out.names(""))
        }
        // The setting: a file that appears under a name about to be written.
        val d = dir()
        val a = srm(4, Part.Eeprom, Part.Flash)
        d.put("saves/$paper.srm", a)
        var once = true
        val card = object : FileSpace by d {
            override fun openWrite(path: List<String>): OutputStream {
                if (once && path.last().startsWith(paperFla)) { once = false; d.put("saves/$paperFla", flash(2)) }
                return d.openWrite(path)
            }
        }
        rmg(card).settle(paper)
        assertTrue(rmg(d).settle(paper))
        assertTrue((kept(d) + listOf(rmg(d).save(paper)!!)).let { all -> all.any { it.contentEquals(a) } && all.any { SaveParts.region(it, Part.Flash).contentEquals(flash(2)) } })
    }

    @Test fun aFileTooLargeForASaveIsAskedAboutAndNeverWrittenOver() {
        val odd = flash(2) + byteArrayOf(7)
        val out = dir(); val from = dir()
        out.put(paperFla, odd); from.put("saves/$paper.srm", srm(4))
        val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, out, index())
        assertEquals(setOf(paper), plan.there)
        assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = false).kept)
        assertArrayEquals(odd, bytes(out, paperFla))
        // The player said Replace, to this file.
        assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = true).names)
        assertArrayEquals(flash(4), bytes(out, paperFla))
        // The setting has no such question: the file stays, and so does the game's .srm.
        val d = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$paperFla", odd)
        val survey = SaveFormatWork.survey(d, SaveFormat.Rmg, index())
        assertEquals(emptyList<String>(), survey.names)
        assertEquals(listOf(SaveFormatWork.Left(paperFla, SaveFormatWork.Why.OtherSize)), survey.left)
        assertEquals(listOf(paper), SaveFormatWork.change(rmg(d), listOf(paper)).failed)
        assertTrue(rmg(d).write(paper, srm(3)))
        assertArrayEquals(odd, bytes(d, "saves/$paperFla"))
        assertArrayEquals(srm(3), bytes(d, "saves/$paper.srm"))
    }

    /** No room for the [part] file's new copy. */
    private fun full(d: DirSpace, part: String) = object : FileSpace by d {
        override fun openWrite(path: List<String>): OutputStream { if (path.last().startsWith(part)) throw IOException("no space left on device"); return d.openWrite(path) }
    }

    @Test fun aReplaceOnAFullCardLeavesEveryFileAsItWas() {
        val was = ByteArray(Part.Eeprom.max) { 1 }
        for (part in listOf(paperFla, paperEep)) {
            val out = dir()
            out.put(paperFla, flash(2)); out.put(paperEep, was)
            assertEquals(listOf(paper), copyTo(full(out, part), srm(4, Part.Eeprom, Part.Flash), replace = true).failed)
            assertArrayEquals(flash(2), bytes(out, paperFla)); assertArrayEquals(was, bytes(out, paperEep))
            assertEquals(listOf(paperEep, paperFla).sorted(), out.names(""))
            // The setting: a save over the two files.
            val d = dir()
            val a = srm(1, Part.Eeprom, Part.Flash); val b = srm(2, Part.Eeprom, Part.Flash)
            d.put("saves/$paperFla", SaveParts.region(a, Part.Flash)); d.put("saves/$paperEep", eep(a))
            assertTrue(rmg(full(d, part)).write(paper, b))
            assertArrayEquals("the old files stay whole", a, SaveParts.join(mapOf(Part.Flash to bytes(d, "saves/$paperFla")!!, Part.Eeprom to bytes(d, "saves/$paperEep")!!)))
            assertArrayEquals(b, rmg(d).save(paper))
            assertTrue(rmg(d).settle(paper))
            assertArrayEquals(b, rmg(d).save(paper))
        }
    }

    @Test fun aReplaceCutOffAtAnyStepGivesTheOldFilesOrTheNew() {
        val a = srm(1, Part.Eeprom, Part.Flash); val b = srm(2, Part.Eeprom, Part.Flash)
        fun files(d: DirSpace) = SaveParts.join(mapOf(Part.Flash to bytes(d, paperFla)!!, Part.Eeprom to bytes(d, paperEep)!!))
        for (fault in listOf(Fault.Full, Fault.Killed, Fault.KilledMidWrite)) for (at in 1..40) {
            val out = dir(); val from = dir()
            out.put(paperFla, SaveParts.region(a, Part.Flash)); out.put(paperEep, eep(a)); from.put("saves/$paper.srm", b)
            val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, Faulty(out, at, fault), index())
            val r = try { SaveFormatWork.copy(from, plan, replace = true) } catch (_: Killed) { null }
            // Looking at the folder again puts back what a cut-off had set aside.
            SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, out, index())
            val what = "$fault at $at: ${out.names("")}"
            for ((p, name) in mapOf(Part.Flash to paperFla, Part.Eeprom to paperEep)) {
                val now = bytes(out, name)
                assertNotNull(what, now)
                assertTrue(what, now.contentEquals(SaveParts.region(a, p)) || now.contentEquals(SaveParts.region(b, p)))
            }
            if (r?.names?.isNotEmpty() == true) assertArrayEquals(what, b, files(out))
            // Never one file of each save, and nothing set aside.
            assertTrue(what, files(out).let { it.contentEquals(a) || it.contentEquals(b) })
            assertTrue(what, out.names("").none { ".joey64-old" in it })
            if (fault == Fault.Killed) assertTrue(what, out.names("").none { ".joey64-group" in it })
        }
    }

    @Test fun aCutOffReplaceIsTakenBackAtAnyStepOfTakingItBack() {
        val a = srm(1, Part.Eeprom, Part.Flash); val b = srm(2, Part.Eeprom, Part.Flash)
        var mixed = 0
        // [had]: the files there before; the other one is new with the copy.
        for (had in listOf(listOf(Part.Flash, Part.Eeprom), listOf(Part.Flash), listOf(Part.Eeprom))) for (at in 1..20) for (again in 1..12) {
            val out = dir(); val from = dir()
            val names = mapOf(Part.Flash to paperFla, Part.Eeprom to paperEep)
            for (p in had) out.put(names[p]!!, SaveParts.region(a, p))
            from.put("saves/$paper.srm", b)
            fun plan(to: FileSpace) = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, to, index())
            val killed = try { SaveFormatWork.copy(from, plan(Faulty(out, at, Fault.Killed)), replace = true); false } catch (_: Killed) { true }
            if (!killed) break
            if (names.values.any { bytes(out, it) == null } || names.any { (p, n) -> bytes(out, n)!!.contentEquals(SaveParts.region(b, p)) }) mixed++
            try { plan(Faulty(out, again, Fault.Killed)) } catch (_: Killed) { }
            plan(out)
            val now = names.mapValues { bytes(out, it.value) }
            val what = "$had, killed at $at, then at $again: ${out.names("")}"
            val old = names.keys.all { p -> if (p in had) now[p].contentEquals(SaveParts.region(a, p)) else now[p] == null }
            val new = names.keys.all { p -> now[p].contentEquals(SaveParts.region(b, p)) }
            assertTrue(what, old || new)
            assertTrue(what, out.names("").none { ".joey64-old" in it || ".joey64-group" in it })
        }
        assertTrue(mixed > 0)
    }

    @Test fun aCutOffReplaceAnotherProgramWroteOverSinceIsLeftAlone() {
        val a = srm(1, Part.Eeprom, Part.Flash); val b = srm(2, Part.Eeprom, Part.Flash)
        val theirs = eep(srm(3, Part.Eeprom))
        var tried = 0
        for (at in 1..20) {
            val out = dir(); val from = dir()
            out.put(paperFla, SaveParts.region(a, Part.Flash)); out.put(paperEep, eep(a)); from.put("saves/$paper.srm", b)
            fun plan(to: FileSpace) = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, to, index())
            try { SaveFormatWork.copy(from, plan(Faulty(out, at, Fault.Killed)), replace = true); break } catch (_: Killed) { }
            if (out.names("").none { ".joey64-old" in it }) continue
            tried++
            out.put(paperEep, theirs)
            val before = out.names("").associateWith { bytes(out, it)!!.toList() }
            val p = plan(out)
            assertEquals("killed at $at", before, out.names("").associateWith { bytes(out, it)!!.toList() })
            assertEquals(setOf(paper), p.there)
            // The flash the player had is still somewhere, whole.
            assertTrue(before.values.any { it == SaveParts.region(a, Part.Flash).toList() || it == SaveParts.region(b, Part.Flash).toList() })
        }
        assertTrue(tried > 0)
    }

    @Test fun aSaveOfTheSameSizeAndTimeAsTheOneAskedAboutStays() {
        val at = 1_600_000_000_000
        val out = dir()
        out.put(paperFla, flash(2), at)
        assertEquals(listOf(paper), copyTo(out, srm(4), replace = true) { out.put(paperFla, flash(3), at) }.failed)
        assertArrayEquals(flash(3), bytes(out, paperFla))
        assertEquals(listOf(paperFla), out.names(""))
        // The same in RetroArch's format, and unchanged it is replaced.
        for (changed in listOf(true, false)) {
            val to = dir(); val from = dir()
            from.put("saves/$paper.srm", srm(4)); to.put("$paper.srm", srm(2), at)
            val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.RetroArch, to, index())
            if (changed) to.put("$paper.srm", srm(3), at)
            assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = true).let { if (changed) it.failed else it.names })
            assertArrayEquals(srm(if (changed) 3 else 4), bytes(to, "$paper.srm"))
        }
        // One that couldn't be read when the player was asked is never replaced.
        val shut = dir()
        shut.put(paperFla, flash(2))
        var open = false
        val card = object : FileSpace by shut { override fun openRead(path: List<String>) = if (open || path.last() != paperFla) shut.openRead(path) else null }
        assertEquals(listOf(paper), copyTo(card, srm(4), replace = true) { open = true }.failed)
        assertArrayEquals(flash(2), bytes(shut, paperFla))
    }

    @Test fun aFileOfUnknownSizeReadShortStaysAsItIs() {
        fun short(d: DirSpace) = object : FileSpace by d {
            override fun list(dir: List<String>) = d.list(dir).map { if (it.name == paperFla) it.copy(size = 0) else it }
            override fun entry(path: List<String>) = d.entry(path)?.let { if (it.name == paperFla) it.copy(size = 0) else it }
            override fun openRead(path: List<String>) = if (path.last() == paperFla) d.openRead(path)?.use { it.readBytes() }?.copyOf(32)?.inputStream() else d.openRead(path)
        }
        val d = dir()
        d.put("saves/$paperFla", flash(1))
        assertFalse(ra(short(d)).settle(paper))
        assertArrayEquals(flash(1), bytes(d, "saves/$paperFla"))
        assertEquals(listOf(paperFla), d.names("saves"))
        assertEquals(emptyList<String>(), d.names("backups"))
        val out = dir()
        out.put(paperFla, flash(1))
        assertEquals(listOf(paper), copyTo(short(out), srm(4), replace = true).failed)
        assertArrayEquals(flash(1), bytes(out, paperFla))
        // One that only doesn't say its size is read whole.
        val e = dir()
        e.put("saves/$paperFla", flash(1))
        val quiet = object : FileSpace by e {
            override fun list(dir: List<String>) = e.list(dir).map { it.copy(size = 0) }
            override fun entry(path: List<String>) = e.entry(path)?.copy(size = 0)
        }
        assertTrue(ra(quiet).settle(paper))
        assertArrayEquals(srm(1), bytes(e, "saves/$paper.srm"))
    }

    /** A card that damages the file renamed to [name]. */
    private fun damaging(d: DirSpace, name: String) = object : FileSpace by d {
        override fun rename(path: List<String>, newName: String): Boolean =
            d.rename(path, newName).also { if (it && newName == name && path.last() != name + FileCopy.OLD_SUFFIX) File(d.root, (path.dropLast(1) + newName).joinToString("/")).writeBytes(byteArrayOf(0)) }
    }

    @Test fun aFileDamagedByItsLastRenameIsntDone() {
        val d = dir()
        d.put("saves/$paperFla", flash(1))
        assertEquals(listOf(paper), SaveFormatWork.change(ra(damaging(d, "$paper.srm")), listOf(paper)).failed)
        assertArrayEquals(flash(1), bytes(d, "saves/$paperFla"))
        assertTrue(ra(d).settle(paper))
        assertArrayEquals(srm(1), ra(d).save(paper))
        val e = dir()
        e.put("saves/$paper.srm", srm(1))
        assertEquals(listOf(paper), SaveFormatWork.change(rmg(damaging(e, paperFla)), listOf(paper)).failed)
        assertArrayEquals(srm(1), bytes(e, "saves/$paper.srm"))
        val out = dir()
        out.put(paperFla, flash(2))
        assertEquals(listOf(paper), copyTo(damaging(out, paperFla), srm(4), replace = true).failed)
        assertArrayEquals(flash(2), bytes(out, paperFla))
        assertEquals(listOf(paperFla), out.names(""))
    }

    @Test fun aSaveWrittenByAnotherAppMeanwhileIsKept() {
        val old = 1_600_000_000_000
        // Just before the old file would go.
        for (at in 1..12) {
            val d = dir()
            d.put("saves/$paperFla", flash(1), old)
            var n = 0
            val busy = object : FileSpace by d {
                private fun step() { if (++n == at) d.put("saves/$paperFla", flash(3)) }
                override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { step() }
                override fun delete(path: List<String>): Boolean { if (d.exists(path)) step(); return d.delete(path) }
            }
            ra(busy).settle(paper)
            if (n < at) break
            // The write can also come after the file was rightly removed; it is a new save then.
            val s = ra(d)
            s.settle(paper)
            assertTrue("step $at: the newer save is gone", (kept(d) + listOf(s.save(paper)!!)).any { it.contentEquals(srm(3)) })
        }
        // Within a card's 2 seconds of a change that was cut off, on either side.
        for (after in listOf(-2_000L, 0L, 1_000L, 2_000L, 4_000L)) for (to in SaveFormat.entries) {
            val d = dir()
            d.put("saves/$paper.srm.joey64-new", srm(1), old)
            d.put("saves/$paperFla", flash(3), old + after)
            assertTrue(SaveFormatSpace(d, to, { index() }).settle(paper))
            val all = kept(d) + listOf(SaveFormatSpace(d, to, { index() }).save(paper)!!)
            assertTrue("$to, $after ms: the other app's save is gone", all.any { it.contentEquals(srm(3)) })
            assertTrue("$to, $after ms: ours is gone", all.any { it.contentEquals(srm(1)) })
        }
        // And after a delete that was cut off.
        for (to in SaveFormat.entries) {
            val d = dir()
            d.put("saves/$paper.srm.joey64-gone", byteArrayOf(1), old)
            d.put("saves/$paperFla", flash(3), old + 1_000)
            assertTrue(SaveFormatSpace(d, to, { index() }).settle(paper))
            assertTrue("$to: the save made after the delete is gone", kept(d).any { it.contentEquals(srm(3)) })
        }
        // The one-time copy: the file was written again after the question, or while it is replaced.
        val out = dir()
        out.put(paperFla, flash(2), old)
        assertEquals(listOf(paper), copyTo(out, srm(4), replace = true) { out.put(paperFla, flash(3)) }.failed)
        assertArrayEquals(flash(3), bytes(out, paperFla))
        val two = dir()
        two.put(paperFla, flash(2), old)
        var once = true
        val busy = object : FileSpace by two {
            override fun openWrite(path: List<String>): OutputStream { if (once) { once = false; two.put(paperFla, flash(3)) }; return two.openWrite(path) }
        }
        assertEquals(listOf(paper), copyTo(busy, srm(4), replace = true).failed)
        assertArrayEquals(flash(3), bytes(two, paperFla))
        assertEquals(listOf(paperFla), two.names(""))
    }

    @Test fun onlyTemporaryFilesOfThisRunAreRemoved() {
        val out = dir()
        val theirs = listOf("$paper.srm.joey64-new", paperFla + FileCopy.PART_SUFFIX)
        for (n in theirs) out.put(n, srm(2))
        // The save can't be opened, then it can.
        val from = dir()
        from.put("saves/$paper.srm", srm(4))
        val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, out, index())
        val shut = object : FileSpace by from { override fun openRead(path: List<String>) = null }
        assertEquals(listOf(paper), SaveFormatWork.copy(shut, plan, replace = true).failed)
        for (n in theirs) assertArrayEquals(srm(2), bytes(out, n))
        assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = true).failed)
        for (n in theirs) assertArrayEquals(srm(2), bytes(out, n))
        // The setting: a part file that was there before is written beside.
        val d = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$paperFla${FileCopy.PART_SUFFIX}", srm(2))
        assertTrue(rmg(d).settle(paper))
        assertArrayEquals(srm(2), bytes(d, "saves/$paperFla${FileCopy.PART_SUFFIX}"))
        assertArrayEquals(srm(1), rmg(d).save(paper))
    }

    // ---- a file that can't be told whole or damaged ([SaveCheck.Answer.Unknown])

    /** A folder where the files [which] names read short, or give nothing at [upTo] 0. */
    private fun short(d: DirSpace, upTo: Int = 40, which: (String) -> Boolean) = object : FileSpace by d {
        override fun openRead(path: List<String>) = d.openRead(path)?.let { i -> if (which(path.last())) i.use { it.readBytes() }.copyOf(upTo).inputStream() else i }
    }

    /** A folder where a file put under its last name [name] can't be read, while [on]. */
    private inner class Blind(val d: DirSpace, val name: String) : FileSpace by d {
        var on = true
        private var put = false
        override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { if (newName == name && FileCopy.PART_SUFFIX in path.last()) put = true }
        override fun openRead(path: List<String>) = if (on && put && path.last() == name) throw IOException("i/o error") else d.openRead(path)
    }

    @Test fun aSaveThatCantBeToldIsNeverReplaced() {
        for (upTo in listOf(0, 40)) for (format in SaveFormat.entries) for (file in listOf("$paper.srm" to srm(1), paperFla to flash(1))) {
            val d = dir()
            d.put("saves/${file.first}", file.second)
            val s = SaveFormatSpace(short(d, upTo) { it == file.first }, format, { index() })
            assertFalse(s.write(paper, srm(2)))
            assertFalse(FileCopy.writeChecked(srm(2).inputStream(), s, listOf("saves", "$paper.srm"), known = true))
            assertFalse(s.settle(paper) && s.settled(paper) && d.names("saves") != listOf(file.first))
            assertArrayEquals("$format ${file.first}", file.second, bytes(d, "saves/${file.first}"))
            assertEquals(listOf(file.first), d.names("saves"))
            assertEquals(emptyList<String>(), d.names("backups"))
        }
        for (format in SaveFormat.entries) {
            val name = if (format == SaveFormat.Rmg) paperFla else "$paper.srm"
            val was = if (format == SaveFormat.Rmg) flash(1) else srm(1)
            val from = dir(); val out = dir()
            from.put("saves/$paper.srm", srm(2)); out.put(name, was)
            val folder = short(out) { it == name }
            val plan = SaveFormatWork.copyPlan(from, listOf(paper), format, folder, index())
            assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = true).failed)
            assertArrayEquals(was, bytes(out, name))
            assertEquals(listOf(name), out.names(""))
        }
    }

    @Test fun aWholeSaveIsntReplacedByADamagedOneButADamagedOneIs() {
        for (format in SaveFormat.entries) for ((name, b) in listOf("$paper.srm" to srm(1), paperFla to flash(1))) {
            val d = dir()
            d.put("saves/$name", b)
            val s = SaveFormatSpace(d, format, { index() })
            assertFalse(s.write(paper, ByteArray(100) { 1 }))
            assertArrayEquals(srm(1), s.save(paper))
        }
        val d = dir()
        d.put("saves/$paper.srm", ByteArray(100) { 1 })
        assertTrue(ra(d).write(paper, srm(2)))
        assertArrayEquals(srm(2), ra(d).save(paper))
        assertEquals(listOf("$paper.srm"), d.names("saves"))
    }

    @Test fun aNewSaveThatCantBeReadBackStaysBesideTheOldOne() {
        val d = dir()
        d.put("saves/$paper.srm", srm(1))
        val card = Blind(d, "$paper.srm")
        assertFalse(ra(card).write(paper, srm(2)))
        fun both() {
            assertArrayEquals(srm(2), bytes(d, "saves/$paper.srm"))
            assertArrayEquals(srm(1), bytes(d, "saves/$paper.srm.joey64-old"))
            assertEquals(2, d.names("saves").size)
        }
        both()
        // Nothing goes over the two while it can't be told, however often it's tried.
        ra(card).settleAll()
        assertFalse(ra(card).write(paper, srm(3)))
        both()
        // Once it can, the new one is the save.
        card.on = false
        ra(card).settleAll()
        assertEquals(listOf("$paper.srm"), d.names("saves"))
        assertArrayEquals(srm(2), ra(d).save(paper))
        assertTrue(ra(card).write(paper, srm(3)))
        assertArrayEquals(srm(3), ra(d).save(paper))
    }

    @Test fun aNewFileInRmgsFormatThatCantBeReadBackLosesNothing() {
        val d = dir()
        d.put("saves/$paperFla", flash(1))
        val card = Blind(d, paperFla)
        assertTrue(rmg(card).write(paper, srm(2)))
        // The whole new save is there under its own name, the old file beside the one that can't be told.
        assertArrayEquals(srm(2), rmg(card).save(paper))
        assertArrayEquals(flash(1), bytes(d, "saves/$paperFla.joey64-old"))
        card.on = false
        rmg(card).settleAll()
        assertEquals(listOf(paperFla), d.names("saves"))
        assertArrayEquals(srm(2), rmg(d).save(paper))
        // When already the whole new one can't be told, the save in place is as it was; without one, the new one stays.
        val new = "$paper.srm.joey64-new"
        val e = dir()
        e.put("saves/$paperFla", flash(1))
        assertFalse(rmg(Blind(e, new)).write(paper, srm(2)))
        assertEquals(listOf(paperFla), e.names("saves"))
        assertArrayEquals(srm(1), rmg(e).save(paper))
        val f = dir()
        val blind = Blind(f, new)
        assertFalse(rmg(blind).write(paper, srm(2)))
        assertArrayEquals(srm(2), bytes(f, "saves/$new"))
        blind.on = false
        rmg(blind).settleAll()
        assertArrayEquals(srm(2), rmg(f).save(paper))
        assertEquals(listOf(paperFla), f.names("saves"))
        // A change of format: the same.
        val g = dir()
        g.put("saves/$paper.srm", srm(1))
        assertFalse(rmg(Blind(g, new)).settle(paper))
        assertEquals(listOf("$paper.srm"), g.names("saves"))
    }

    @Test fun aCopyThatCantBeReadBackIsNeverHalfOfEach() {
        val both = arrayOf(Part.Flash, Part.Eeprom)
        for (blind in listOf(paperFla, paperEep)) {
            val from = dir(); val out = dir()
            from.put("saves/$paper.srm", srm(4, *both))
            out.put(paperFla, SaveParts.region(srm(2, *both), Part.Flash)); out.put(paperEep, eep(srm(2, *both)))
            val card = Blind(out, blind)
            val plan = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, card, index())
            assertEquals(listOf(paper), SaveFormatWork.copy(from, plan, replace = true).failed)
            fun save(d: DirSpace) = SaveParts.join(mapOf(Part.Flash to bytes(d, paperFla)!!, Part.Eeprom to bytes(d, paperEep)!!))
            assertArrayEquals(blind, srm(4, *both), save(out))
            assertEquals("the old files stay beside the new ones", 2, out.names("").count { it.endsWith(FileCopy.OLD_SUFFIX) })
            assertTrue(out.names("").any { "joey64-group" in it })
            // Still not: nothing moves. Then it can be read, and the copy is finished.
            SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, card, index())
            assertEquals(5, out.names("").size)
            card.on = false
            SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, card, index())
            assertEquals(listOf(paperEep, paperFla).sorted(), out.names(""))
            assertArrayEquals(srm(4, *both), save(out))
        }
    }

    @Test fun anEmptyFileInAPickedFolderIsLeftAlone() {
        // A provider that says 0 may not know the size, and one that gives nothing may have failed.
        val d = dir()
        d.put("saves/$paper.srm", srm(1)); d.put("saves/$paperFla", ByteArray(0))
        val card = object : FileSpace by d {}
        val s = rmg(card)
        assertTrue(s.settle(paper))
        assertFalse(s.changed(paper))
        assertTrue(s.write(paper, srm(2)))
        assertArrayEquals(srm(2), bytes(d, "saves/$paper.srm"))
        assertEquals(0, bytes(d, "saves/$paperFla")!!.size)
        assertEquals(2, d.names("saves").size)
        // Joey64's own storage does know.
        assertTrue(rmg(d).settle(paper))
        assertEquals(listOf(paperFla), d.names("saves"))
        assertArrayEquals(srm(2), rmg(d).save(paper))
    }

    /** A `saves/` folder with a two-file replace cut off at write [at]; null once it isn't cut off any more. */
    private fun cutOffCopy(at: Int): DirSpace? {
        val both = arrayOf(Part.Flash, Part.Eeprom)
        val d = dir(); val from = dir()
        from.put("saves/$paper.srm", srm(4, *both))
        d.put("saves/$paperFla", SaveParts.region(srm(2, *both), Part.Flash)); d.put("saves/$paperEep", eep(srm(2, *both)))
        val saves = DirSpace(File(d.root, "saves"))
        fun plan(to: FileSpace) = SaveFormatWork.copyPlan(from, listOf(paper), SaveFormat.Rmg, to, index())
        val seen = plan(saves)
        val card = Faulty(saves, at, Fault.Killed)
        return try {
            SaveFormatWork.copy(from, SaveFormatWork.CopyPlan(seen.names, seen.seen, seen.left, plan(card).folder), replace = true); null
        } catch (_: Killed) { d }
    }

    @Test fun aMoveFinishesOrTakesBackACutOffCopyFirst() {
        val both = arrayOf(Part.Flash, Part.Eeprom)
        fun save(d: DirSpace) = SaveParts.join(mapOf(Part.Flash to bytes(d, "saves/$paperFla")!!, Part.Eeprom to bytes(d, "saves/$paperEep")!!))
        var open = 0
        for (at in 1..60) {
            val d = cutOffCopy(at) ?: break
            if (d.names("saves").any { it.endsWith(".joey64-group") }) open++
            val to = dir()
            val done = DataMover.move(d, to, listOf(DataKind.Saves))
            assertEquals("step $at", listOf(paperEep, paperFla).sorted(), to.names("saves").filter { FileCopy.PART_SUFFIX !in it })
            assertTrue("step $at: one new and one old file", save(to).let { it.contentEquals(srm(2, *both)) || it.contentEquals(srm(4, *both)) })
            assertTrue("step $at", done.failed.none { "joey64-group" in it } && done.conflicts.isEmpty())
            // The folder's own sweep at a start does the same.
            val e = cutOffCopy(at)!!
            rmg(e).settleAll()
            assertTrue("step $at: one new and one old file", save(e).let { it.contentEquals(srm(2, *both)) || it.contentEquals(srm(4, *both)) })
        }
        assertTrue("the list was there in $open runs", open >= 5)
    }

    @Test fun aCutOffCopyThatCantBeSettledStaysTogether() {
        var open = 0
        for (list in listOf(false, true)) for (at in 1..60) {
            val d = cutOffCopy(at) ?: break
            val before = d.names("saves").associateWith { bytes(d, "saves/$it")!!.toList() }
            if (before.keys.none { it.endsWith(".joey64-group") } || before.keys.none { it.endsWith(FileCopy.OLD_SUFFIX) }) continue
            open++
            // The list, or one of the old files, can't be read.
            val card = short(d, 0) { if (list) it.endsWith(".joey64-group") else it.endsWith(FileCopy.OLD_SUFFIX) }
            val blind = object : FileSpace by card { override fun openRead(path: List<String>) = card.openRead(path)?.let { if (it.available() == 0) throw IOException("i/o error") else it } }
            val settled = before.keys.containsAll(listOf(paperFla, paperEep)) && !list
            if (settled) continue
            val to = dir()
            val done = DataMover.move(blind, to, listOf(DataKind.Saves))
            assertEquals("step $at", emptyList<String>(), to.names("saves"))
            assertEquals("step $at", before, d.names("saves").associateWith { bytes(d, "saves/$it")!!.toList() })
            assertTrue(done.failed.isNotEmpty() && done.failed.none { "joey64-group" in it })
            FileCopy.settleSwaps(blind, listOf("saves"))
            assertEquals("step $at", before, d.names("saves").associateWith { bytes(d, "saves/$it")!!.toList() })
        }
        assertTrue("$open", open >= 4)
    }

    @Test fun aListCutOffWhileItWasWrittenHoldsNothing() {
        val d = dir(); val to = dir()
        d.put("saves/$paper.srm.joey64-old", srm(1)); d.put("saves/$paperEep.joey64-group", "[{\"na".toByteArray())
        assertEquals(1, DataMover.move(d, to, listOf(DataKind.Saves)).moved)
        assertEquals(listOf("$paper.srm"), to.names("saves"))
        assertArrayEquals(srm(1), bytes(to, "saves/$paper.srm"))
    }

    private val bothParts = arrayOf(Part.Eeprom, Part.Flash)
    private fun part(name: String, seed: Int) = SaveParts.region(srm(seed, *bothParts), if (name == paperFla) Part.Flash else Part.Eeprom)
    private fun dump(d: DirSpace, sub: String = "saves") = d.names(sub).filter { File(d.root, "$sub/$it").isFile }.associateWith { bytes(d, "$sub/$it")!!.toList() }
    private fun restored(files: Map<String, List<Byte>>) = dir().also { d -> files.forEach { (n, b) -> d.put("saves/$n", b.toByteArray()) } }

    /** Every folder a two-file replace (seed 2 by seed 4) can be cut off in with its list there. */
    private fun openGroups(): List<Map<String, List<Byte>>> {
        val snaps = ArrayList<Map<String, List<Byte>>>()
        val d = dir()
        for (n in listOf(paperEep, paperFla)) d.put("saves/$n", part(n, 2))
        fun snap() { dump(d).let { m -> if (m.keys.any(WholeFiles::isGroup)) snaps += m } }
        val card = object : FileSpace by d {
            override fun rename(path: List<String>, newName: String) = d.rename(path, newName).also { snap() }
            override fun delete(path: List<String>) = d.delete(path).also { snap() }
            override fun openWrite(path: List<String>): OutputStream = object : java.io.FilterOutputStream(d.openWrite(path)) {
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                override fun close() { super.close(); snap() }
            }
        }
        assertTrue(WholeFiles.put(card, puts(d), together = true))
        assertEquals(7, snaps.size)
        return snaps
    }

    private fun puts(d: DirSpace) = listOf(paperEep, paperFla).map { n ->
        val at = listOf("saves", n)
        WholeFiles.Put(at, part(n, 4), WholeFiles.read(d, at, d.entry(at)!!))
    }

    /** A folder where another program writes [late] to [name], as long and as old as the file there, right before step [at]. */
    private inner class Meddled(val d: DirSpace, val at: Int, val name: String, val late: ByteArray, val counts: (String, List<String>) -> Boolean = { _, _ -> true }) : FileSpace by d {
        var n = 0
        var done = false
        private fun step(what: String, path: List<String>) {
            if (!counts(what, path) || ++n != at) return
            val f = File(d.root, "saves/$name")
            val time = f.lastModified()
            f.writeBytes(late)
            if (time > 0) f.setLastModified(time)
            done = true
        }
        override fun list(dir: List<String>) = step("list", dir).let { d.list(dir) }
        override fun entry(path: List<String>) = step("entry", path).let { d.entry(path) }
        override fun exists(path: List<String>) = step("exists", path).let { d.exists(path) }
        override fun openRead(path: List<String>) = step("read", path).let { d.openRead(path) }
        override fun rename(path: List<String>, newName: String) = step("rename", path).let { d.rename(path, newName) }
        override fun delete(path: List<String>) = step("delete", path).let { d.delete(path) }
    }

    @Test fun whatAnotherProgramWritesWhileACutOffCopyIsSettledStays() {
        var runs = 0
        for ((i, group) in openGroups().withIndex()) for (name in group.keys + listOf(paperEep, paperFla)) {
            if (WholeFiles.isGroup(name)) continue
            val real = name == paperEep || name == paperFla
            val late = part(if (name.startsWith(paperEep)) paperEep else paperFla, 7)
            for (at in 1..400) {
                val d = restored(group)
                // Between its last look and the delete itself nothing can be told: only temporary names are ever deleted.
                val card = Meddled(d, at, name, late) { what, path -> real || what != "delete" || path.last() != name }
                val held = WholeFiles.settleGroups(card, listOf("saves"))
                if (!card.done) break
                runs++
                val left = dump(d)
                assertTrue("$i $name $at: ${left.keys}", left.values.any { it == late.toList() } || !real && name !in left && held.isEmpty())
                if (real) assertTrue("$i $name $at", left[name] == late.toList() || left.values.count { it == late.toList() } == 1)
                assertEquals("$i $name $at", left.keys.any(WholeFiles::isGroup), held.isNotEmpty())
            }
        }
        assertTrue("$runs", runs > 500)
    }

    @Test fun whatAnotherProgramWritesDuringAReplaceStays() {
        for (fails in listOf(false, true)) for (name in listOf(paperEep, paperFla)) {
            val late = part(name, 7)
            var runs = 0
            for (at in 1..400) {
                val d = dir()
                for (n in listOf(paperEep, paperFla)) d.put("saves/$n", part(n, 2))
                val files = puts(d)
                val card = Meddled(d, at, name, late)
                val space = object : FileSpace by card {
                    override fun rename(path: List<String>, newName: String) =
                        if (fails && newName == paperFla && FileCopy.PART_SUFFIX in path.last()) false else card.rename(path, newName)
                }
                val ok = WholeFiles.put(space, files, together = true)
                if (!card.done) { assertEquals(!fails, ok); break }
                runs++
                assertTrue("$fails $name $at: ${d.names("saves")}", dump(d).values.any { it == late.toList() })
            }
            assertTrue(runs > 20)
        }
    }

    @Test fun aChangedOldFileBesideAWholeCopyStaysWithItsList() {
        // Both new files are in place, both old ones still aside; one of those was written since.
        val group = openGroups().single { m -> m.keys.count { it.endsWith(FileCopy.OLD_SUFFIX) } == 2 && m.keys.none { FileCopy.PART_SUFFIX in it } }
        val d = restored(group)
        d.put("saves/$paperEep.joey64-old", part(paperEep, 7))
        val before = dump(d)
        assertTrue(WholeFiles.settleGroups(d, listOf("saves")).isNotEmpty())
        FileCopy.settleSwaps(d, listOf("saves"))
        rmg(d).settleAll()
        assertEquals(before, dump(d))
    }

    @Test fun noSaveMovesWhileACutOffCopyCantBeSettled() {
        for ((i, group) in openGroups().withIndex()) for (atTarget in listOf(false, true)) for (view in listOf(false, true)) {
            val stuck = restored(group)
            val file = group.keys.first { !WholeFiles.isGroup(it) }
            stuck.put("saves/$file", part(paperEep, 7).copyOf(300))
            val other = dir()
            // The same game's save under the other name, and one that has nothing to do with it.
            other.put("saves/$paper.srm", srm(5)); other.put("saves/$hack.srm", srm(6)); other.put("saves/transferpak/x.srm", srm(7))
            other.put("states/$hack.state", byteArrayOf(1))
            val from = if (atTarget) other else stuck.also { it.put("saves/$hack.srm", srm(6)); it.put("states/$hack.state", byteArrayOf(1)) }
            val to = if (atTarget) stuck else dir()
            val a = dump(from); val b = dump(to)
            val res = DataMover.move(if (view) rmg(from) else from, if (view) rmg(to) else to, listOf(DataKind.Saves, DataKind.States))
            val what = "$i $atTarget $view"
            assertEquals(what, a, dump(from))
            assertEquals(what, b, dump(to))
            assertTrue(what, res.conflicts.isEmpty() && res.failed.isNotEmpty() && res.failed.all { it.startsWith("saves/") && !WholeFiles.isGroup(it) })
            if (atTarget) { assertTrue(what, "saves/transferpak/x.srm" in res.failed); assertNotNull(what, bytes(from, "saves/transferpak/x.srm")) }
            // Everything else goes.
            assertEquals(what, 1, res.moved)
            assertEquals(what, listOf("$hack.state"), to.names("states"))
        }
    }

    @Test fun aSaveWrittenWhileTheFolderMovesIsInOneOfTheTwo() {
        val group = openGroups()
        for (view in listOf(false, true)) for (atTarget in listOf(false, true)) for (mode in listOf("before", "read", "normal", "between", "old")) {
            val d = restored(if (mode == "old") group[4] else group[3])
            val other = dir()
            if (atTarget) other.put("saves/$paperFla", part(paperFla, 5))
            val late = part(paperEep, 7)
            val at = File(d.root, "saves/$paperEep" + if (mode == "old") FileCopy.OLD_SUFFIX else "")
            var changed = false
            fun alter() { val time = at.lastModified(); at.writeBytes(late); at.setLastModified(time); changed = true }
            if (mode == "before" || mode == "old") alter()
            val card = object : FileSpace by d {
                override fun openRead(path: List<String>) = d.openRead(path).also { if (!changed && mode == "read" && path.last() == paperFla + FileCopy.OLD_SUFFIX) alter() }
            }
            val here = if (view) rmg(card) else card
            val there = if (view) rmg(other) else other
            val done = DataMover.prepare(if (atTarget) there else here, if (atTarget) here else there, listOf(DataKind.Saves))
            if (mode == "between" && at.exists()) alter()
            val res = done()
            if (!changed) continue
            val left = dump(d).values + dump(other).values
            assertTrue("$view $atTarget $mode", left.any { it == late.toList() || it.size == FzSaves.SRM_SIZE && SaveParts.region(it.toByteArray(), Part.Eeprom).contentEquals(late) })
            assertTrue("$view $atTarget $mode", res.failed.isNotEmpty() || res.conflicts.isNotEmpty() || mode == "between")
        }
    }

    @Test fun aWholeNewSaveIsJudgedAsTheSaveItIs() {
        assertFalse(SaveCheck.possible(listOf("saves", "$paper.srm.joey64-new"), 100))
        assertTrue(SaveCheck.possible(listOf("saves", "$paper.srm.joey64-new"), FzSaves.SRM_SIZE.toLong()))
    }
}
