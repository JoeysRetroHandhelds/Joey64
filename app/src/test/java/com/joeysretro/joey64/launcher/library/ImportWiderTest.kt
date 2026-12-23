package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * Which folders the two imports find saves in: the picked one as RetroArch or M64Plus FZ keeps it, and, only when that has
 * nothing, names in any case and folders up to two below. In memory, so "Saves" and "saves" are two names on every PC.
 */
class ImportWiderTest {
    private class Mem(files: Map<String, Pair<ByteArray, Long>>) : FileSpace {
        val files = files.mapKeys { it.key.split("/") }
        val listed = ArrayList<String>()
        override fun list(dir: List<String>): List<SpaceEntry> {
            listed += dir.joinToString("/")
            return files.entries.filter { it.key.size > dir.size && it.key.subList(0, dir.size) == dir }
                .groupBy { it.key[dir.size] }.map { (name, l) ->
                    val f = l.firstOrNull { it.key.size == dir.size + 1 }
                    SpaceEntry(name, f == null, f?.value?.first?.size?.toLong() ?: 0, f?.value?.second ?: 0)
                }.filter { it.name != EMPTY }
        }
        override fun exists(path: List<String>) = path in files
        override fun openRead(path: List<String>) = files[path]?.let { ByteArrayInputStream(it.first) }
        override fun openWrite(path: List<String>) = throw AssertionError("wrote $path")
        override fun rename(path: List<String>, newName: String) = throw AssertionError("renamed $path")
        override fun delete(path: List<String>) = throw AssertionError("deleted $path")
        override fun openFd(path: List<String>, mode: String) = null
    }

    private val srm = ByteArray(RetroArchImport.N64_SRM_SIZE.toInt())
    private val state = "M64+SAVE".toByteArray() + ByteArray(100)
    private val eep = ByteArray(0x200) { 1 }
    private val bk = "Banjo-Kazooie (U) B29599651A13F681C9923D69354BF4A3"
    private val dkr = "Diddy Kong Racing (U) 4F0E07F0EEAC7E5D7CE3A75461888D03"

    private fun mem(vararg paths: String) = Mem(paths.withIndex().associate { (i, p) ->
        p to ((when { p.endsWith(".srm") -> srm; p.endsWith(".eep") -> eep; else -> state }) to 1000L + i)
    })
    private fun ra(m: Mem) = RetroArchImport.find(m).let { f -> (f.saves + f.states).map { it.path.joinToString("/") } }
    private fun fz(m: Mem) = FzImport.find(m).games.flatMap { g -> g.parts.map { it.path.joinToString("/") } }

    // RetroArch, as before

    @Test fun retroArchsOwnFolderEveryWayItSorts() {
        for (p in listOf("saves/A.srm", "saves/Mupen64Plus-Next/A.srm", "saves/Mupen64Plus-Next/n64/A.srm")) assertEquals(listOf(p), ra(mem(p)))
    }

    @Test fun theFolderAboveWithLooseSavesIsFoundAsBefore() {
        // Two of them too: the picked folder's own walk has always reached these, the newest of a name first.
        assertEquals(listOf("RetroArch/saves/A.srm"), ra(mem("RetroArch/saves/A.srm")))
        assertEquals(listOf("RetroArch/saves/A.srm"), ra(mem("Backup/saves/A.srm", "RetroArch/saves/A.srm")))
    }

    @Test fun aFolderThatWorksGivesOnlyItsOwn() {
        val m = mem("saves/A.srm", "Saves/B.srm", "RetroArch/saves/C.srm", "Old/RetroArch/saves/D.srm", "states/$EMPTY")
        assertEquals(listOf("saves/A.srm"), ra(m))
        assertTrue(m.listed.toString(), m.listed.none { it.startsWith("RetroArch") || it.startsWith("Old") || it.startsWith("Saves") })
    }

    // RetroArch, found since

    @Test fun oneAboveRetroArchWithSavesByCore() =
        assertEquals(listOf("RetroArch/saves/Mupen64Plus-Next/A.srm", "RetroArch/states/Mupen64Plus-Next/A.state"),
            ra(mem("RetroArch/saves/Mupen64Plus-Next/A.srm", "RetroArch/states/Mupen64Plus-Next/A.state")))

    @Test fun twoAboveRetroArch() {
        assertEquals(listOf("Emulation/RetroArch/saves/A.srm"), ra(mem("Emulation/RetroArch/saves/A.srm")))
        assertEquals(listOf("Emulation/retroarch/Saves/n64/A.srm"), ra(mem("Emulation/retroarch/Saves/n64/A.srm")))
    }

    @Test fun savesWithACapitalByCoreAndContent() =
        assertEquals(listOf("Saves/Mupen64Plus-Next/n64/A.srm"), ra(mem("Saves/Mupen64Plus-Next/n64/A.srm")))

    @Test fun savesWithACapitalBesideAnEmptyLowerCaseStates() =
        assertEquals(listOf("Saves/A.srm"), ra(mem("Saves/A.srm", "states/$EMPTY")))

    @Test fun threeAboveIsTooFar() = assertEquals(emptyList<String>(), ra(mem("a/b/RetroArch/saves/A.srm")))

    @Test fun twoRetroArchFoldersWithSavesGiveNothing() {
        assertEquals(emptyList<String>(), ra(mem("RetroArch/saves/n64/A.srm", "Backup/RetroArch/saves/n64/A.srm")))
        assertEquals(emptyList<String>(), ra(mem("Phone/RetroArch/saves/A.srm", "SD/RetroArch/saves/B.srm")))
        // An empty one, or one with other systems' saves only, is no second answer.
        assertEquals(listOf("SD/RetroArch/saves/B.srm"), ra(mem("RetroArch/saves/$EMPTY", "SD/RetroArch/saves/B.srm")))
        // Named otherwise it isn't RetroArch's folder.
        assertEquals(listOf("RetroArch/saves/n64/A.srm"), ra(mem("RetroArch/saves/n64/A.srm", "RetroArch backup/saves/n64/A.srm")))
    }

    @Test fun theSameNameTwiceInTheOneFoundGivesTheNewest() {
        val f = RetroArchImport.find(mem("RetroArch/saves/n64/A.srm", "RetroArch/saves/Mupen64Plus-Next/A.srm"))
        assertEquals(listOf("RetroArch/saves/Mupen64Plus-Next/A.srm"), f.saves.map { it.path.joinToString("/") })
        assertEquals(1, f.olderCopies.size)
    }

    // M64Plus FZ

    @Test fun fzsOwnFoldersAsBefore() {
        val picked = listOf("GameData/$bk/SramData/x.eep", "$bk/SramData/x.eep", "gamedata/$bk/SramData/x.eep")
        for (p in picked) {
            val m = mem(p, "M64Plus/GameData/$dkr/SramData/x.eep")
            assertEquals(listOf(p), fz(m))
            assertTrue(m.listed.toString(), m.listed.none { it.startsWith("M64Plus") })
        }
    }

    @Test fun aboveM64PlusOrGameData() {
        for (p in listOf("M64Plus/GameData/$bk/SramData/x.eep", "m64plus/$bk/SramData/x.eep", "Emulation/M64Plus/GameData/$bk/SramData/x.eep",
                "n64/GameData/$bk/SramData/x.eep")) {
            assertEquals(listOf(p), fz(mem(p)))
            assertEquals(p.substringBefore("/$bk"), FzImport.find(mem(p)).root.joinToString("/"))
        }
        assertEquals(emptyList<String>(), fz(mem("a/b/M64Plus/GameData/$bk/SramData/x.eep")))
    }

    @Test fun twoGameDataFoldersWithGamesGiveNothing() {
        assertEquals(emptyList<String>(), fz(mem("M64Plus/GameData/$bk/SramData/x.eep", "Backup/M64Plus/GameData/$bk/SramData/x.eep")))
        // Another app's GameData has no games in it.
        assertEquals(listOf("M64Plus/GameData/$bk/SramData/x.eep"), fz(mem("M64Plus/GameData/$bk/SramData/x.eep", "SomeGame/GameData/level1.dat")))
    }

    // How far it looks

    @Test fun aBigFolderIsAShortLook() {
        val many = (1..5000).map { "game$it/disc/track.bin" } + "Android/data/RetroArch/x" + ".hidden/RetroArch/x"
        val m = mem(*many.toTypedArray())
        assertEquals(emptyList<List<String>>(), NamedFolders.below(m, setOf("RetroArch")))
        assertEquals(1 + NamedFolders.MAX_LISTED, m.listed.size)
        assertTrue(m.listed.none { "/" in it || it == "Android" || it == ".hidden" })
    }

    @Test fun theNearestNamedFolderIsFoundInABigFolderToo() {
        val m = mem(*((1..5000).map { "game$it/disc/track.bin" } + "zz/a/b" + "RetroArch/saves/n64/A.srm").toTypedArray())
        assertEquals(listOf("RetroArch"), NamedFolders.below(m, setOf("RetroArch")).first())
    }

    private companion object { const val EMPTY = ".empty" }
}
