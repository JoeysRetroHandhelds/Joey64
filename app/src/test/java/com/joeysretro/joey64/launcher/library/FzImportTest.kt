package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.states.StateFormat
import com.joeysretro.joey64.states.StateSlots
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class FzImportTest {
    @get:Rule val tmp = TemporaryFolder()

    private val bk = "B29599651A13F681C9923D69354BF4A3"
    private val dkr = "4F0E07F0EEAC7E5D7CE3A75461888D03"
    private val other = "3B8585ED03E8DDB89D7DE456317545E7"

    private fun gz(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    private fun state(md5: String, fill: Byte): ByteArray {
        val v = 0x00010800
        val b = ByteArray(FzSaves.stateSizeNeeded(v)) { fill }
        "M64+SAVE".toByteArray(Charsets.ISO_8859_1).copyInto(b)
        b[8] = 0; b[9] = 1; b[10] = 8; b[11] = 0
        md5.lowercase().toByteArray(Charsets.ISO_8859_1).copyInto(b, 12)
        return b
    }

    private fun put(root: File, path: String, bytes: ByteArray, modified: Long = 1_700_000_000_000L) =
        File(root, path).apply { parentFile!!.mkdirs(); writeBytes(bytes); setLastModified(modified) }

    /** FZ's external game data on a test device: `<picked>/GameData/<game> <MD5>/...`. */
    private fun fzFolder(): File {
        val fz = tmp.newFolder("M64Plus")
        val g = "GameData/Banjo-Kazooie (U) $bk"
        put(fz, "$g/SramData/Banjo-Kazooie (U) (V1.0) [!].eep", ByteArray(0x200) { 7 })
        put(fz, "$g/SramData/Banjo-Kazooie (U) (V1.0) [!].mpk", ByteArray(0x20000) { 0 }.also { it[5] = 9 })
        put(fz, "$g/SlotSaves/Banjo-Kazooie (U) (V1.0) [!].st0", gz(state(bk, 1)))
        put(fz, "$g/SlotSaves/Banjo-Kazooie (U) (V1.0) [!].st3", gz(state(bk, 2)))
        put(fz, "$g/AutoSaves/2026-06-25-13-40-04.v2.sav", gz(state(bk, 3)))
        put(fz, "$g/AutoSaves/2026-06-25-13-40-04.v2.sav.complete", ByteArray(0))
        // Newer, but never finished (no .complete): not taken.
        put(fz, "$g/AutoSaves/2026-08-03-12-27-51.v2.sav", gz(state(bk, 4)))
        put(fz, "$g/CoreConfig/mupen64plus.cfg", "x".toByteArray())
        put(fz, "GameData/Diddy Kong Racing (U) $dkr/SramData/Diddy Kong Racing (U) (M2) (V1.0) [!].eep", ByteArray(0x800) { 5 })
        put(fz, "GameData/BODY HARVEST (U) $other/SramData/Body Harvest (U) [!].eep", ByteArray(0x200) { 1 })
        put(fz, "GameData/Not a game/SramData/x.eep", ByteArray(0x200))
        return fz
    }

    private val names = mapOf(bk to "Banjo-Kazooie (USA) (Rev 1)", dkr to "Diddy Kong Racing (USA) (En,Fr)")

    @Test fun findsGamesInGameDataOrInThePickedFolderItself() {
        val fz = fzFolder()
        for (picked in listOf(fz, File(fz, "GameData"))) {
            val found = FzImport.find(DirSpace(picked))
            assertEquals(listOf(other, bk, dkr).sorted(), found.games.map { it.md5 }.sorted())
            val b = found.games.first { it.md5 == bk }
            assertEquals(listOf(FzSaves.Part.Eeprom, FzSaves.Part.Mempaks), b.parts.map { it.part })
            // .st0 is Slot 1, .st3 Slot 4; the finished auto save is the Auto save state.
            assertEquals(listOf(StateSlots.AUTO, 1, 4), b.states.map { it.slot })
            assertTrue(b.states.first { it.slot == StateSlots.AUTO }.path.last().startsWith("2026-06-25"))
            assertEquals(0, found.loose)
            assertEquals("pergame", com.joeysretro.joey64.reports.ImportRecords.fzLayout(found.loose, found.inFolders))
        }
    }

    /**
     * FZ's flat layout (Settings › Data › Use flat game data folder structure): saves and slot states loose in GameData, only
     * AutoSaves in the game's folder (2026-11-30, a Retroid Duo player's import found only the auto save states).
     */
    @Test fun flatLayoutsLooseSavesAndSlotStatesAreFound() {
        val tml = "B87B4FF48D645782FF1E6F568C7D3B61"
        val twin = "0123456789ABCDEF0123456789ABCDEF"
        val fz = tmp.newFolder("M64Plus")
        val g = "GameData/Banjo-Kazooie (U) $bk"
        put(fz, "$g/AutoSaves/2026-06-25-13-40-04.v2.sav", gz(state(bk, 3)))
        put(fz, "$g/AutoSaves/2026-06-25-13-40-04.v2.sav.complete", ByteArray(0))
        put(fz, "$g/SramData/Banjo-Kazooie (U) (V1.0) [!].eep", ByteArray(0x200) { 1 }, modified = 1_600_000_000_000L) // from before flat: older
        put(fz, "GameData/Banjo-Kazooie (U) (V1.0) [!].eep", ByteArray(0x200) { 7 })
        put(fz, "GameData/Banjo-Kazooie (U) (V1.0) [!].st0", gz(state(bk, 1)))
        put(fz, "GameData/Banjo-Kazooie (U) (V1.0) [!].png", ByteArray(10))              // a screenshot: not a save
        // Not in the list: the core names it "<header name> (unknown rom)".
        put(fz, "GameData/THE MISSING LINK (U) $tml/CoreConfig/mupen64plus.cfg", "x".toByteArray())
        put(fz, "GameData/THE MISSING LINK (unknown rom).sra", ByteArray(0x8000) { 4 })
        // No folder at all: by the list's name only.
        put(fz, "GameData/Diddy Kong Racing (U) (M2) (V1.0) [!].eep", ByteArray(0x800) { 5 })
        // A name two of the list's games have: the one with a folder.
        put(fz, "GameData/BODY HARVEST (U) $other/CoreConfig/mupen64plus.cfg", "x".toByteArray())
        put(fz, "GameData/Same Name (U).eep", ByteArray(0x200) { 2 })
        put(fz, "GameData/Mystery (U) [!].eep", ByteArray(0x200))
        put(fz, "GameData/Broken (U).st1", "not gzip".toByteArray())
        val good = mapOf(bk to listOf("Banjo-Kazooie (U) (V1.0) [!]"), dkr to listOf("Diddy Kong Racing (U) (M2) (V1.0) [!]"),
            other to listOf("Same Name (U)"), twin to listOf("Same Name (U)"))
        for (picked in listOf(fz, File(fz, "GameData"))) {
            val found = FzImport.find(DirSpace(picked), good)
            assertEquals(listOf(other, bk, dkr, tml).sorted(), found.games.map { it.md5 }.sorted())
            val b = found.games.first { it.md5 == bk }
            assertEquals(listOf(FzSaves.Part.Eeprom), b.parts.map { it.part })
            assertEquals("Banjo-Kazooie (U) (V1.0) [!].eep", b.parts.single().path.last())     // the loose one, newer
            assertEquals(listOf(StateSlots.AUTO, 1), b.states.map { it.slot })
            assertEquals(FzSaves.Part.Sram, found.games.first { it.md5 == tml }.parts.single().part)
            val d = found.games.first { it.md5 == dkr }
            assertEquals("Diddy Kong Racing (U) (M2) (V1.0) [!]", d.folder)
            assertEquals("Same Name (U).eep", found.games.first { it.md5 == other }.parts.single().path.last())
            assertEquals(setOf("Mystery (U) [!].eep", "Broken (U).st1"), found.unmatched.toSet())
            // For the import record: 5 matched loose files, Banjo-Kazooie's old .eep in its folder (AutoSaves doesn't count).
            assertEquals(5 to 1, found.loose to found.inFolders)
            assertEquals("mixed", com.joeysretro.joey64.reports.ImportRecords.fzLayout(found.loose, found.inFolders))
        }
        val fzSpace = DirSpace(fz)
        val joey = DirSpace(tmp.newFolder("joey"))
        val plan = FzImport.plan(fzSpace, FzImport.find(fzSpace, good), names, joey)
        assertEquals(setOf("Banjo-Kazooie (USA) (Rev 1).srm", "Banjo-Kazooie (USA) (Rev 1).state", "Banjo-Kazooie (USA) (Rev 1).state.auto",
            "Diddy Kong Racing (USA) (En,Fr).srm"), plan.toCopy.map { it.name }.toSet())
        for (item in plan.toCopy) assertTrue(item.name, FzImport.write(fzSpace, joey, item, replace = false))
        val srm = joey.openRead(listOf("saves", "Banjo-Kazooie (USA) (Rev 1).srm"))!!.use { it.readBytes() }
        assertEquals(7.toByte(), srm[0])
        val slot1 = StateFormat.unwrap(joey.openRead(listOf("states", "Banjo-Kazooie (USA) (Rev 1).state"))!!.use { it.readBytes() })!!
        assertArrayEquals(state(bk, 1), slot1)
    }

    /** The shipped list names every file in a real FZ GameData folder (2026-11-30, X:/Games/M64Plus). */
    @Test fun fznamesHasFzsNames() {
        val good = File("src/main/assets/fznames.tsv").bufferedReader().useLines { FzImport.goodNames(it) }
        assertTrue(good.size > 3000)
        for ((md5, name) in listOf(bk to "Banjo-Kazooie (U) (V1.0) [!]", "05194D49C14E52055DF72A54D40791E1" to "Conker's Bad Fur Day (E) [!]",
                dkr to "Diddy Kong Racing (U) (M2) (V1.0) [!]", "D33E4254336383A17FF4728360562ADA" to "Kirby 64 - The Crystal Shards (U) [!]",
                "586A092E22604840973B82DFACEAC77A" to "Yoshi's Story (U) (M2) [!]", "40E98FAA24AC3EBE1D25CB5E5DDF49E4" to "Banjo-Tooie (U) [!]",
                "70C525880240C1E838B8B1BE35666C3B" to "GoldenEye 007 (U) [!]"))
            assertTrue("$md5 $name", name in good.getValue(md5))
        assertEquals("THE MISSING LINK", FzImport.headerName("THE MISSING LINK (U) B87B4FF48D645782FF1E6F568C7D3B61", "B87B4FF48D645782FF1E6F568C7D3B61"))
    }

    @Test fun planMatchesByMd5AndLeavesOtherGamesOut() {
        val fz = DirSpace(fzFolder())
        val plan = FzImport.plan(fz, FzImport.find(fz), names, DirSpace(tmp.newFolder("joey")))
        assertEquals(listOf(other), plan.notInLibrary.map { it.md5 })
        assertEquals(2, plan.saves)
        assertEquals(3, plan.states)
        assertTrue(plan.clashes.isEmpty() && plan.alreadyThere.isEmpty())
        assertEquals(setOf("Banjo-Kazooie (USA) (Rev 1).srm", "Banjo-Kazooie (USA) (Rev 1).state", "Banjo-Kazooie (USA) (Rev 1).state3",
            "Banjo-Kazooie (USA) (Rev 1).state.auto", "Diddy Kong Racing (USA) (En,Fr).srm"), plan.toCopy.map { it.name }.toSet())
    }

    @Test fun writesTheSaveConvertedAndTheStatesForOurCore() {
        val fzDir = fzFolder()
        val fz = DirSpace(fzDir)
        val joeyDir = tmp.newFolder("joey")
        val joey = DirSpace(joeyDir)
        val plan = FzImport.plan(fz, FzImport.find(fz), names, joey)
        for (item in plan.toCopy) assertTrue(item.name, FzImport.write(fz, joey, item, replace = false))
        val srm = File(joeyDir, "saves/Banjo-Kazooie (USA) (Rev 1).srm").readBytes()
        assertEquals(FzSaves.SRM_SIZE, srm.size)
        assertArrayEquals(ByteArray(0x200) { 7 }, srm.copyOfRange(0, 0x200))
        assertEquals(9.toByte(), srm[FzSaves.MEMPAK_AT + 5])
        val st = File(joeyDir, "states/Banjo-Kazooie (USA) (Rev 1).state3").readBytes()
        assertArrayEquals(state(bk, 2), StateFormat.unwrap(st))
        assertArrayEquals(state(bk, 3), StateFormat.unwrap(File(joeyDir, "states/Banjo-Kazooie (USA) (Rev 1).state.auto").readBytes()))
        // FZ's folder is only read.
        assertTrue(File(fzDir, "GameData/Banjo-Kazooie (U) $bk/SlotSaves/Banjo-Kazooie (U) (V1.0) [!].st3").exists())
        // Again: everything is already there.
        val again = FzImport.plan(fz, FzImport.find(fz), names, joey)
        assertEquals(5, again.alreadyThere.size)
        assertTrue(again.toCopy.isEmpty() && again.clashes.isEmpty())
    }

    @Test fun lateSaveIsPreserved() = lateArrival(".srm", false)

    @Test fun lateAutoKeepsItsPictureEvenInReplaceBatch() = lateArrival(".state.auto", true)

    @Test fun lateManualStateKeepsItsPicture() = lateArrival(".state", false)

    private fun lateArrival(suffix: String, replace: Boolean) {
        val fz = DirSpace(fzFolder())
        val dir = DirSpace(tmp.newFolder("joey"))
        val item = FzImport.plan(fz, FzImport.find(fz), names, dir).toCopy.first { it.name.endsWith(suffix) }
        val fresh = ByteArray(FzSaves.SRM_SIZE) { 39 }
        val image = byteArrayOf(3, 7, 9)
        val dest = item.target.joinToString("/")
        val hasImage = suffix != ".srm"
        val concurrent = object : com.joeysretro.joey64.launcher.storage.FileSpace by dir {
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (path.last() == item.name + com.joeysretro.joey64.launcher.storage.FileCopy.PART_SUFFIX) {
                    put(dir.root, dest, fresh)
                    if (hasImage) put(dir.root, "$dest.png", image)
                }
                return dir.openRead(path)
            }
        }
        assertFalse(FzImport.write(fz, concurrent, item, replace))
        val file = File(dir.root, dest)
        assertArrayEquals(fresh, file.readBytes())
        if (hasImage) assertArrayEquals(image, File(dir.root, "$dest.png").readBytes())
        assertEquals(if (hasImage) 2 else 1, file.parentFile!!.listFiles()!!.size)
    }

    @Test fun replacingAutoKeepsEachPriorStateEvenOnRepeatedImports() {
        val fz = DirSpace(fzFolder())
        val joey = DirSpace(tmp.newFolder("joey"))
        val auto = FzImport.plan(fz, FzImport.find(fz), names, joey).toCopy.single { it.name.endsWith(".state.auto") }
        for (i in 1..2) {
            put(joey.root, "states/" + auto.name, byteArrayOf(i.toByte()))
            assertTrue(FzImport.write(fz, joey, auto, replace = true))
        }
        val kept = File(joey.root, "backups").listFiles { it.name.endsWith(auto.name) }!!
        assertEquals(listOf(1, 2), kept.map { it.readBytes().single().toInt() }.sorted())
    }

    @Test fun damagedPublishedAutoIsNotCountedAndOriginalPairSurvives() = badPublication(false)

    @Test fun shortFinalReadDoesNotTriggerAnotherWrite() = badPublication(true)

    private fun badPublication(shortRead: Boolean) {
        val fz = DirSpace(fzFolder())
        val dir = DirSpace(tmp.newFolder("joey"))
        val auto = FzImport.plan(fz, FzImport.find(fz), names, dir).toCopy.single { it.name.endsWith(".state.auto") }
        val original = byteArrayOf(1, 2, 3)
        val picture = byteArrayOf(4, 5)
        put(dir.root, "states/" + auto.name, original)
        put(dir.root, "states/" + auto.name + ".png", picture)
        var publications = 0
        val damaged = object : com.joeysretro.joey64.launcher.storage.FileSpace by dir {
            override fun openRead(path: List<String>): java.io.InputStream? =
                if (shortRead && publications > 0 && path == auto.target) byteArrayOf(1).inputStream()
                else dir.openRead(path)

            override fun rename(path: List<String>, newName: String): Boolean {
                if (!dir.rename(path, newName)) return false
                if (newName == auto.name && path.last().endsWith(".joey64-part")) {
                    publications++
                    if (shortRead) return true
                    val file = File(dir.root, "states/$newName")
                    val bytes = file.readBytes()
                    bytes[0] = bytes[0].inc()
                    file.writeBytes(bytes)
                }
                return true
            }
        }
        val result = FzImport.write(fz, damaged, auto, replace = true)
        assertEquals(1, publications)
        val kept = File(dir.root, "backups").listFiles()!!.single { it.name.endsWith(auto.name) }
        assertArrayEquals(original, kept.readBytes())
        assertArrayEquals(picture, File(kept.path + ".png").readBytes())
        assertFalse(result)
    }

    @Test fun aDifferentFileIsAClashAndOnlyReplacedWhenAsked() {
        val fz = DirSpace(fzFolder())
        val joeyDir = tmp.newFolder("joey")
        val ours = ByteArray(FzSaves.SRM_SIZE) { 3 }
        put(joeyDir, "saves/Diddy Kong Racing (USA) (En,Fr).srm", ours)
        val joey = DirSpace(joeyDir)
        val plan = FzImport.plan(fz, FzImport.find(fz), names, joey)
        val clash = plan.clashes.single()
        assertEquals("Diddy Kong Racing (USA) (En,Fr).srm", clash.item.name)
        assertFalse(FzImport.write(fz, joey, clash.item, replace = false))
        assertArrayEquals(ours, File(joeyDir, "saves/Diddy Kong Racing (USA) (En,Fr).srm").readBytes())
        assertTrue(FzImport.write(fz, joey, clash.item, replace = true))
        val now = File(joeyDir, "saves/Diddy Kong Racing (USA) (En,Fr).srm").readBytes()
        // FZ's EEPROM in, our other parts kept.
        assertArrayEquals(ByteArray(0x800) { 5 }, now.copyOfRange(0, 0x800))
        assertTrue((FzSaves.MEMPAK_AT until FzSaves.SRM_SIZE).all { now[it] == 3.toByte() })
        // Settings audit 2026-12-10 (import I1): Joey64's save as it was is kept in backups/ first.
        val kept = File(joeyDir, "backups").listFiles().orEmpty().single { it.name.startsWith("Diddy Kong Racing (USA) (En,Fr)") }
        assertArrayEquals(ours, kept.readBytes())
    }

    /** Approved fzclash mockup 2026-11-30: a test play's newer file doesn't win the popup's focus. */
    @Test fun aClashStartsOnFzsFileAfterALittlePlayHere() {
        val fz = DirSpace(fzFolder())
        val joeyDir = tmp.newFolder("joey")
        put(joeyDir, "saves/Diddy Kong Racing (USA) (En,Fr).srm", ByteArray(FzSaves.SRM_SIZE) { 3 }, modified = 1_800_000_000_000L)
        val joey = DirSpace(joeyDir)
        val md5 = FzImport.plan(fz, FzImport.find(fz), names, joey).clashes.single().item.game.md5
        fun clash(played: Long?) = FzImport.plan(fz, FzImport.find(fz), names, joey,
            if (played == null) emptyMap() else mapOf(md5 to played)).clashes.single()
        assertTrue(clash(120).fzFirst)                                  // 2 min played: FZ's
        assertTrue(clash(FzImport.LITTLE_PLAY_S - 1).fzFirst)
        assertFalse(clash(FzImport.LITTLE_PLAY_S).fzFirst)              // 10 min: the newer file, Joey64's
        assertFalse(clash(12_000).fzFirst)
        assertFalse(clash(null).fzFirst)                                // never played here (an imported file): the newer one
        assertEquals(120L, clash(120).playedSeconds)
        // FZ's newer: FZ's whatever the play time.
        File(joeyDir, "saves/Diddy Kong Racing (USA) (En,Fr).srm").setLastModified(1_600_000_000_000L)
        assertTrue(clash(12_000).fzFirst)
    }

    @Test fun aStateOurCoreCantReadIsNotWritten() {
        val fzDir = tmp.newFolder("fz")
        put(fzDir, "Banjo-Kazooie (U) $bk/SlotSaves/b.st0", "not gzip".toByteArray())
        val fz = DirSpace(fzDir)
        val joey = DirSpace(tmp.newFolder("joey"))
        val item = FzImport.plan(fz, FzImport.find(fz), names, joey).toCopy.single()
        assertEquals(DataKind.States, item.kind)
        assertFalse(FzImport.write(fz, joey, item, replace = false))
    }
}
