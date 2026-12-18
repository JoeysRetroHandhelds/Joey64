package com.joeysretro.joey64.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanPlanTest {
    @Test fun partialOpaqueTreeReadsAccessibleGamesAndDefersOnlyItsRemovals() {
        val games = listOf(known("doc1"), known("doc2"), known("gone", usb))
        val listing = listOf(found("doc1", modified = 2), found("doc3"))
        val scanned = mutableSetOf(usb)
        val skips = com.joeysretro.joey64.launcher.storage.RomFolders.Skips()
        skips.incompleteTree = true
        skips.includeCompleteTree(scanned, sd)
        val partial = ScanPlanner.plan(listing, games, scanned)
        assertEquals(listing, partial.toRead)
        assertEquals(listOf("$usb/gone"), partial.gone)
        com.joeysretro.joey64.launcher.storage.RomFolders.Skips().includeCompleteTree(scanned, sd)
        val complete = ScanPlanner.plan(listing, games, scanned)
        assertEquals(listOf("$sd/doc2", "$usb/gone"), complete.gone)
    }

    private val sd = "content://tree/sd"
    private val usb = "content://tree/usb"

    private fun found(name: String, tree: String = sd, size: Long = 100, modified: Long = 1) =
        FoundRom("$tree/$name", tree, name, size, modified)

    private fun known(name: String, tree: String = sd, size: Long = 100, modified: Long = 1, gameId: Long? = 1) =
        KnownFile("$tree/$name", tree, size, modified, gameId)

    @Test fun aMarkedUnchangedFileHasOnlyItsHeaderRead() {
        val p = ScanPlanner.plan(
            listOf(found("a.z64"), found("b.zip"), found("c.zip", size = 200), found("notes.zip")),
            listOf(KnownFile("$sd/a.z64", sd, 100, 1, 7, headerOnly = true), known("b.zip"),
                KnownFile("$sd/c.zip", sd, 100, 1, 8, headerOnly = true), KnownFile("$sd/notes.zip", sd, 100, 1, null, headerOnly = true)),
            setOf(sd),
        )
        assertEquals(listOf("a.z64"), p.headers.map { it.name })   // c changed: read whole; notes isn't a ROM
        assertEquals(mapOf("$sd/a.z64" to 7L), p.gameIds)
        assertEquals(listOf("c.zip"), p.toRead.map { it.name })
        assertEquals(listOf("a.z64", "b.zip", "notes.zip"), p.unchanged.map { it.name })
    }

    @Test fun zipsKeptAsNotRomsAreReadAgainOnceAsked() {
        val f = listOf(found("Banjo-Tooie (USA).zip"), found("readme.txt"), found("SM64.zip"), found("art.7z"))
        val k = listOf(known("Banjo-Tooie (USA).zip", gameId = null), known("readme.txt", gameId = null), known("SM64.zip"), known("art.7z", gameId = null))
        assertEquals(emptyList<String>(), ScanPlanner.plan(f, k, setOf(sd)).toRead.map { it.name })
        // Only zips without a game: a game's zip and other non-ROM files stay as they are
        val p = ScanPlanner.plan(f, k, setOf(sd), rereadNotRomZips = true)
        // Looked at again (its directory first, 0.2.13 audit M7), not read whole by the plan
        assertEquals(listOf("Banjo-Tooie (USA).zip"), p.recheck.map { it.name })
        assertEquals(emptyList<String>(), p.toRead.map { it.name })
        assertEquals(f.map { it.name }, p.unchanged.map { it.name })
        // A changed one is read as any changed file, not looked at twice
        val changed = ScanPlanner.plan(listOf(found("Banjo-Tooie (USA).zip", size = 5)), k, setOf(sd), rereadNotRomZips = true)
        assertEquals(listOf("Banjo-Tooie (USA).zip"), changed.toRead.map { it.name })
        assertEquals(emptyList<String>(), changed.recheck.map { it.name })
    }

    @Test fun aFirstScanReadsEverything() {
        val p = ScanPlanner.plan(listOf(found("a.z64"), found("b.zip")), emptyList(), setOf(sd))
        assertEquals(listOf("a.z64", "b.zip"), p.toRead.map { it.name })
        assertEquals(emptyList<FoundRom>(), p.unchanged)
        assertEquals(emptyList<String>(), p.gone)
    }

    @Test fun sameSizeAndDateIsNotReadAgain() {
        val p = ScanPlanner.plan(listOf(found("a.z64"), found("b.zip")), listOf(known("a.z64"), known("b.zip")), setOf(sd))
        assertEquals(emptyList<FoundRom>(), p.toRead)
        assertEquals(listOf("a.z64", "b.zip"), p.unchanged.map { it.name })
    }

    @Test fun aChangedSizeOrDateIsReadAgain() {
        val p = ScanPlanner.plan(
            listOf(found("a.z64", size = 200), found("b.zip", modified = 2), found("c.v64")),
            listOf(known("a.z64"), known("b.zip"), known("c.v64")),
            setOf(sd),
        )
        assertEquals(listOf("a.z64", "b.zip"), p.toRead.map { it.name })
        assertEquals(listOf("c.v64"), p.unchanged.map { it.name })
    }

    @Test fun aFileThatWasntARomStaysUnreadUntilItChanges() {
        val p = ScanPlanner.plan(listOf(found("notes.zip")), listOf(known("notes.zip", gameId = null)), setOf(sd))
        assertEquals(listOf("notes.zip"), p.unchanged.map { it.name })
    }

    @Test fun filesThatLeftAScannedFolderAreGone() {
        val p = ScanPlanner.plan(listOf(found("a.z64")), listOf(known("a.z64"), known("deleted.z64")), setOf(sd))
        assertEquals(listOf("$sd/deleted.z64"), p.gone)
    }

    @Test fun aFolderThatCouldntBeScannedLosesNothing() {
        // The USB stick is out: its files aren't found, but its folder wasn't scanned either.
        val p = ScanPlanner.plan(
            listOf(found("a.z64")),
            listOf(known("a.z64"), known("b.z64", tree = usb), known("c.z64", tree = usb)),
            setOf(sd),
        )
        assertEquals(emptyList<String>(), p.gone)
    }

    @Test fun theSameNameInTwoFoldersIsTwoFiles() {
        val p = ScanPlanner.plan(listOf(found("a.z64"), found("a.z64", tree = usb)), listOf(known("a.z64")), setOf(sd, usb))
        assertEquals(listOf("$usb/a.z64"), p.toRead.map { it.uri })
        assertEquals(listOf("$sd/a.z64"), p.unchanged.map { it.uri })
    }

    @Test fun titles() {
        assertEquals("Super Mario 64 (USA)", ScanPlanner.titleOf("Super Mario 64 (USA).zip"))
        assertEquals("F-Zero X (USA) (Rev 1)", ScanPlanner.titleOf("F-Zero X (USA) (Rev 1).z64"))
        assertEquals("no extension", ScanPlanner.titleOf("no extension"))
        assertEquals(".z64", ScanPlanner.titleOf(".z64"))
    }
}
