package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.library.FolderLook.Known
import com.joeysretro.joey64.launcher.library.FolderLook.Picked
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import com.joeysretro.joey64.reports.ImportRecords
import com.joeysretro.joey64.reports.ReportJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What an import's record says about the picked folder: known kinds, depths and counts, and never a name. */
class FolderLookTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Banjo-Kazooie (U) B29599651A13F681C9923D69354BF4A3"

    private fun file(path: String, size: Int = 8) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }
    private fun looked(cantUse: (SpaceEntry) -> Boolean, unreadable: String? = null) = DirSpace(tmp.root).let { d ->
        LookedAt(d, cantUse) { dir -> if (dir.joinToString("/") == unreadable) null else d.list(dir) }
    }
    private fun ra(unreadable: String? = null) = looked(FolderLook::retroArchCantUse, unreadable).also { RetroArchImport.find(it) }.look(Picked.Other)
    private fun fz(unreadable: String? = null) = looked(FolderLook::fzCantUse, unreadable).also { FzImport.find(it) }.look(Picked.Other)

    @Test fun thePickedFolderIsAKnownKindOrOther() {
        assertEquals(Picked.Storage, FolderLook.pickedKind(emptyList()))
        assertEquals(Picked.RetroArch, FolderLook.pickedKind(listOf("Emulation", "retroarch")))
        assertEquals(Picked.M64Plus, FolderLook.pickedKind(listOf("M64Plus")))
        assertEquals(Picked.GameData, FolderLook.pickedKind(listOf("M64Plus", "GameData")))
        assertEquals(Picked.Saves, FolderLook.pickedKind(listOf("RetroArch", "Saves")))
        assertEquals(Picked.States, FolderLook.pickedKind(listOf("RetroArch", "states")))
        assertEquals(Picked.Game, FolderLook.pickedKind(listOf("GameData", game)))
        // Only the picked folder itself counts, and a name that only starts like a known one is none.
        for (n in listOf("Player's things", "saves old", "RetroArch backup", "roms")) assertEquals(n, Picked.Other, FolderLook.pickedKind(listOf("RetroArch", n)))
    }

    @Test fun knownNamesAreSeenWithTheNearestDepth() {
        file("Emu/RetroArch/saves/Mupen64Plus-Next/notes.txt"); file("Backup/RetroArch/config/a.cfg"); file("Saves/readme.txt")
        val l = ra()
        assertEquals(mapOf(Known.Saves to 1, Known.RetroArch to 2), l.seen)
        assertFalse(l.readFailed)
    }

    @Test fun savesThatCantBeUsedAreCountedOnce() {
        file("saves/Snes.srm", 8192); file("saves/A.eep", 512); file("saves/A.srm", RetroArchImport.N64_SRM_SIZE.toInt()); file("saves/note.txt")
        file("saves/.B.srm"); file("saves/C.sync-conflict-20261201-1.srm")
        assertEquals(2, ra().unusable)
    }

    @Test fun m64PlusCountsRetroArchSavesAndWrongSizes() {
        file("GameData/$game/SramData/A.eep", 0x200); file("GameData/$game/SramData/A.sra", 0); file("GameData/$game/SramData/A.fla", 0x20001)
        file("GameData/A.srm", RetroArchImport.N64_SRM_SIZE.toInt())
        val l = fz()
        assertEquals(3, l.unusable)
        assertEquals(mapOf(Known.GameData to 1), l.seen)
    }

    @Test fun aFolderThatCantBeReadIsToldFromAnEmptyOne() {
        assertFalse(ra().readFailed)
        assertTrue(ra(unreadable = "").readFailed)
        file("saves/x.txt")
        assertTrue(ra(unreadable = "saves").readFailed)
        assertTrue(looked(FolderLook::fzCantUse).look(Picked.Other, failed = true).readFailed)
    }

    @Test fun theLookFindsAndListsWhatItDidWithout() {
        file("Emu/RetroArch/saves/n64/A.srm", RetroArchImport.N64_SRM_SIZE.toInt()); file("Emu/RetroArch/saves/n64/B.srm", 100)
        val plain = ArrayList<List<String>>(); val noted = ArrayList<List<String>>()
        val d = DirSpace(tmp.root)
        val a = RetroArchImport.find(LookedAt(d, { false }) { plain += it; d.list(it) })
        val b = RetroArchImport.find(LookedAt(d, FolderLook::retroArchCantUse) { noted += it; d.list(it) })
        assertEquals(RetroArchImport.find(d), a); assertEquals(a, b); assertEquals(plain, noted)
    }

    @Test fun theRecordHoldsNoNameOfTheFolders() {
        file("Secret stuff/RetroArch/saves/My private game.srm", 100); file("Secret stuff/My private game.eep")
        val r = ImportRecords.record("retroarch", null, ImportRecords.Counts(0, 0, 0, 0), ra())
        val sent = ReportJson.importEvent(JSONObject(r.toString()))!!
        assertEquals("other", sent.getString("picked")); assertEquals(2, sent.getInt("seenRetroArch")); assertEquals(3, sent.getInt("seenSaves"))
        assertFalse(sent.has("seenM64Plus")); assertEquals(false, sent.getBoolean("readFailed"))
        for (o in listOf(r, sent)) assertFalse(o.toString(), listOf("Secret", "private", "stuff").any { it in o.toString() })
        val allowed = setOf("type", "source", "layout", "picked", "unusable", "readFailed") + ReportJson.IMPORT_COUNTS + ReportJson.IMPORT_SEEN
        assertTrue(sent.keys().asSequence().all { it in allowed })
    }

    @Test fun onlyFixedValuesGo() {
        val ok = ImportRecords.record("fz", null, ImportRecords.Counts(0, 0, 0, 0), FolderLook(Picked.Storage, mapOf(Known.M64Plus to 1)))
        fun sent(vararg put: Pair<String, Any>) = ReportJson.importEvent(JSONObject(ok.toString()).apply { put.forEach { (k, v) -> put(k, v) } })!!
        assertFalse(sent("picked" to "My folder").has("picked"))
        assertFalse(sent("seenM64Plus" to 0).has("seenM64Plus")); assertFalse(sent("seenM64Plus" to 10).has("seenM64Plus"))
        assertFalse(sent("unusable" to -1).has("unusable")); assertFalse(sent("readFailed" to "My folder").has("readFailed"))
        // A record kept by an app before this has none of it, and still goes.
        val old = ReportJson.importEvent(JSONObject(ImportRecords.record("fz", "flat", ImportRecords.Counts(1, 1, 1, 0)).toString()))!!
        assertFalse((ReportJson.IMPORT_SEEN + listOf("picked", "unusable", "readFailed")).any { old.has(it) })
    }

    /** The words and numbers the server checks are the app's own lists. */
    @Test fun theServerTakesTheSameWords() {
        val js = listOf(File("../server/reports/src/validate.js"), File("server/reports/src/validate.js")).first { it.isFile }.readText()
        fun strings(name: String) = Regex("""const $name = \[(.*?)\];""", RegexOption.DOT_MATCHES_ALL).find(js)!!.groupValues[1]
        assertEquals(ReportJson.IMPORT_PICKED, Regex("\"(\\w+)\"").findAll(strings("PICKED")).map { it.groupValues[1] }.toList())
        assertEquals(ReportJson.IMPORT_SEEN, Regex("""\["(\w+)",""").findAll(strings("IMPORT_SEEN")).map { it.groupValues[1] }.toList())
    }
}
