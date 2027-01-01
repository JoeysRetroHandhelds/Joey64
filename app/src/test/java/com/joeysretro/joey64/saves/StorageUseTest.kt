package com.joeysretro.joey64.saves

import com.joeysretro.joey64.saves.StorageUse.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What counts as what on the Storage page, and what Clear may delete. */
class StorageUseTest {
    private fun p(path: String) = path.split('/')

    @Test fun interruptedCountsKeepOnlyKnownSizes() {
        val tally = StorageUse.Tally()
        val empty = tally.interrupted(emptyMap(), 0)
        assertTrue(empty.incomplete)
        assertTrue(empty.sizes.isEmpty())
        tally.add(p("files/states/A.state"), 5)
        val partial = tally.interrupted(mapOf("A" to "Example"), 100)
        assertFalse(partial.done)
        assertTrue(partial.incomplete)
        assertEquals(5L, partial.total)
        assertNull(partial.sizes[Kind.Shaders])
        assertEquals(listOf("Example" to 5L), partial.parts[Kind.States])
    }

    @Test fun everyFileIsOneKind() {
        for ((path, kind) in listOf(
            "files/states/A.state" to Kind.States, "files/states/labels/A.state.json" to Kind.States, "files/slotsave/A/3/state" to Kind.States,
            "files/quitsave/A/state" to Kind.States, "files/recovery/games/A/state" to Kind.States, "files/states/ring/0a/1.raw" to Kind.Other,
            "files/video/texpacks/conv/x-A/A_HIRESTEXTURES.hts" to Kind.TexturePacks, "files/textures/A.hts" to Kind.TexturePacks, "files/video/all.json" to Kind.Other,
            "files/screenshots/A-261226-120000.png" to Kind.Screenshots, "files/boxart/x.jpg" to Kind.BoxArt, "files/ra/badges/1.png" to Kind.Badges,
            "files/ra/n64-sets.json" to Kind.Other, "files/backups/A 2026-12-26 1200.srm" to Kind.Backups, "files/saves/A.srm" to Kind.Saves,
            "databases/library.db" to Kind.Other, "cache/share/x.zip" to Kind.Other,
        )) assertEquals(path, kind, StorageUse.kindOf(p(path)))
    }

    @Test fun onlyWhatJoey64MakesAgainIsPreparedShaders() {
        assertTrue(StorageUse.isShaders(p("files/system/Mupen64plus/parallel-rdp-pipeline-cache-0123abcd.bin")))
        assertTrue(StorageUse.isShaders(p("cache/librashader/a/b.bin")))
        for (keep in listOf("files/system/Mupen64plus/parallel-rdp-pipeline-cache-notes.txt", "files/system/Mupen64plus/parallel-rdp-pipeline-cache-0123.bin.srm", "files/system/Mupen64plus/IPL_JPN.n64", "files/system/Mupen64plus/mupen64plus.ini", "files/system/Mupen64plus/deep/parallel-rdp-pipeline-cache-1.bin",
            "files/video/slang/x/a.slang", "files/warm/done.txt", "cache/dd/x.ndd", "cache/librashader", "files/states/parallel-rdp-pipeline-cache-1.state"))
            assertFalse(keep, StorageUse.isShaders(p(keep)))
    }

    @Test fun aGamesFilesAreAddedUpUnderItsNameTheBiggestFirst() {
        val t = StorageUse.Tally()
        t.add(p("files/states/Mario (USA).state"), 5); t.add(p("files/states/Mario (USA).state.png"), 1); t.add(p("files/states/Mario (USA).state.auto2"), 4)
        t.add(p("files/states/labels/Mario (USA).state.json"), 1); t.add(p("files/slotsave/Mario (USA)/3/state"), 2)
        t.addPicked(p("states/Zelda, The (USA).state11"), 40); t.addPicked(p("states/notes.txt"), 3)
        t.add(p("files/screenshots/Mario (USA)-261226-120000-2.png"), 7)
        val parts = t.parts(mapOf("Mario (USA)" to "My Mario"))
        assertEquals(listOf("The Zelda" to 40L, "My Mario" to 13L), parts[Kind.States])
        assertEquals(listOf("My Mario" to 7L), parts[Kind.Screenshots])
        assertEquals(56L, t.sizes()[Kind.States]); assertEquals(8, t.files)
        assertNull(StorageUse.gameOf(p("saves/Mario (USA).srm")))
    }
}
