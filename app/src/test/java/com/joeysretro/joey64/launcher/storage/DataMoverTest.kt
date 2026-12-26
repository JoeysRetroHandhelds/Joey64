package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.states.StateLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.OutputStream

/** The data move, on two plain folders (DirSpace), the same code path a picked folder takes. */
class DataMoverTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun space(name: String) = DirSpace(tmp.newFolder(name))
    private fun DirSpace.put(path: String, text: String) = File(root, path).apply { parentFile?.mkdirs(); writeText(text) }
    private fun DirSpace.read(path: String) = File(root, path).takeIf { it.exists() }?.readText()

    @Test fun failedSelectionRetainsBothTreesAndRetryRetiresOnlyVerifiedCopies() {
        val a = space("a")
        val b = space("b")
        a.put("saves/a.srm", "a")
        b.put("saves/b.srm", "b")
        a.put("saves/b.srm", "different")
        a.put("states/game", "state")
        a.put("boxart/test.png", "art")
        DataMover.prepare(a, b, DataKind.entries) // selection refused, discard cleanup
        assertEquals("a", a.read("saves/a.srm"))
        assertEquals("a", b.read("saves/a.srm"))
        assertEquals("b", b.read("saves/b.srm"))
        assertEquals("different", a.read("saves/b.srm"))
        assertEquals("state", a.read("states/game"))
        assertEquals("art", a.read("boxart/test.png"))
        val retry = DataMover.prepare(a, b, DataKind.entries).invoke()
        assertEquals(3, retry.alreadyThere)
        assertEquals(listOf("saves/b.srm"), retry.conflicts)
        assertEquals(null, a.read("saves/a.srm"))
        assertEquals("different", a.read("saves/b.srm"))
    }

    @Test fun changesDuringPreferenceWriteDoNotDeleteSource() {
        val a = space("a")
        val b = space("b")
        a.put("saves/a.srm", "old")
        a.put("saves/b.srm", "old")
        val finish = DataMover.prepare(a, b, DataKind.entries)
        a.put("saves/a.srm", "new")
        b.put("saves/b.srm", "bad")
        val result = finish()
        assertEquals(0, result.moved)
        assertEquals(setOf("saves/a.srm", "saves/b.srm"), result.failed.toSet())
        assertEquals("new", a.read("saves/a.srm"))
        assertEquals("old", a.read("saves/b.srm"))
    }

    @Test fun emptyFolderAndInternalMarkersAreNotUserTransfers() {
        val from = space("empty")
        val to = space("picked")
        var calls = 0
        DataMover.move(from, to) { calls++ }
        from.put("textures/.nomedia", "")
        from.put("states/ring/game", "scratch")
        DataMover.move(from, to) { calls++ }
        assertEquals(0, calls)
        from.put("screenshots/one.png", "first")
        from.put("screenshots/two.png", "second")
        DataMover.move(from, to) {
            assertEquals(null, to.read("screenshots/one.png"))
            assertEquals(null, to.read("screenshots/two.png"))
            calls++
        }
        assertEquals(1, calls)
        assertEquals("second", to.read("screenshots/two.png"))
    }

    @Test fun galleryMarkersAreNeverCountedWhateverTheyHold() {
        // Android's media scanner writes the folder's path into one, on either side; a provider lists an empty one without a size.
        for ((old, new) in listOf<Pair<String, String?>>("" to null, "/sdcard/x" to null, "" to "/sdcard/y", "/sdcard/x" to "/sdcard/y")) {
            val a = space("from-${old.length}-${new?.length}"); val b = space("to-${old.length}-${new?.length}")
            for (d in listOf("boxart", "textures/pack")) { a.put("$d/.nomedia", old); if (new != null) b.put("$d/.nomedia", new) }
            a.put("boxart/one.jpg", "one"); a.put("boxart/two.jpg", "mine"); b.put("boxart/two.jpg", "theirs")
            val sizeless = object : FileSpace by a {
                override fun entry(path: List<String>) = a.entry(path)?.let { if (it.name == ".nomedia") it.copy(size = 0) else it }
            }
            val r = DataMover.move(sizeless, b)
            assertEquals(listOf(1, 0), listOf(r.moved, r.alreadyThere))
            assertEquals(listOf("boxart/two.jpg"), r.conflicts); assertTrue(r.failed.isEmpty())
            // A picked folder keeps its markers.
            for (d in listOf("boxart", "textures/pack")) { assertEquals(new ?: "", b.read("$d/.nomedia")); assertEquals(old, a.read("$d/.nomedia")) }
            // In plain storage the cover that stays is still hidden, and an empty marker alone in its folder goes.
            val own = DataMover.move(a, b)
            assertEquals(0, own.moved); assertTrue(own.failed.isEmpty())
            assertEquals(old, a.read("boxart/.nomedia")); assertEquals(old.ifEmpty { null }, a.read("textures/pack/.nomedia"))
        }
    }

    @Test fun aMarkerRenamedToASaveDuringTheMoveIsNotDeleted() {
        val a = space("from"); val b = space("to")
        a.put("backups/.nomedia", ""); a.put("saves/a.srm", "aaaa")
        val marker = File(a.root, "backups/.nomedia"); val save = File(a.root, "backups/Game 2026-12-26 0100.srm")
        // As a picked folder: a path listed once stays the same document, whatever its name is by now.
        val listed = mutableMapOf<List<String>, List<SpaceEntry>>()
        val picked = object : FileSpace by a {
            override fun list(path: List<String>) = listed.getOrPut(path) { a.list(path) }
            override fun entry(path: List<String>) = list(path.dropLast(1)).find { it.name == path.last() }
            override fun delete(path: List<String>) = if (path.last() == ".nomedia" && save.exists()) save.delete() else a.delete(path)
        }
        for (from in listOf(picked, a)) {
            if (save.exists()) save.renameTo(marker); marker.writeText("")
            val finish = DataMover.prepare(from, b, DataKind.entries)
            assertTrue(marker.renameTo(save)); save.writeText("progress")
            val r = finish()
            assertEquals("progress", save.readText())
            assertTrue(r.complete)
        }
    }

    @Test fun setupOnlyShowsLoadingWhenThereIsNoTransfer() {
        val checking = DataFolderMove.State.Moving("folder")
        assertEquals(DataFolderMove.Phase.Preparing, checking.phase)
        val loading = checking.showing(DataFolderMove.Phase.Loading)
        assertEquals(DataFolderMove.Phase.Loading, loading.phase)
        val moving = checking.showing(DataFolderMove.Phase.Transferring)
        assertEquals(moving, moving.showing(DataFolderMove.Phase.Loading))
        assertEquals(moving, loading.showing(DataFolderMove.Phase.Transferring))
        assertEquals("folder", moving.tree)
    }

    @Test fun movesEveryKindAndEmptiesTheOldPlace() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Super Mario 64.srm", "save")
        from.put("states/Super Mario 64.state1", "state")
        from.put("screenshots/Super Mario 64/shot 1.png", "png")
        from.put("textures/SUPER MARIO 64_HIRESTEXTURES.hts", "hts")
        from.put("cheats/Super Mario 64 (USA).cht", "cht")
        from.put("boxart/Super Mario 64 (USA).png", "cover")

        val r = DataMover.move(from, to)

        assertEquals(6, r.moved)
        assertTrue(r.complete)
        assertEquals("save", to.read("saves/Super Mario 64.srm"))
        assertEquals("state", to.read("states/Super Mario 64.state1"))
        assertEquals("png", to.read("screenshots/Super Mario 64/shot 1.png"))
        assertEquals("hts", to.read("textures/SUPER MARIO 64_HIRESTEXTURES.hts"))
        assertEquals("cht", to.read("cheats/Super Mario 64 (USA).cht"))
        assertEquals("cover", to.read("boxart/Super Mario 64 (USA).png"))
        assertFalse(File(from.root, "saves").exists())
        assertFalse(File(from.root, "screenshots").exists())
    }

    @Test fun boxArtAloneMovesCoversAndCustomPictures() {
        // DataFolderMove's second pass between two picked folders (folderart-1208): only boxart/, custom/ with it.
        val from = space("old picked")
        val to = space("new picked")
        from.put("boxart/0123abcd.jpg", "cover")
        from.put("boxart/custom/0123abcd.png", "mine")
        from.put("saves/Zelda.srm", "save")
        to.put("boxart/4567ef01.jpg", "there already")

        val r = DataMover.move(from, to, listOf(DataKind.BoxArt))

        assertEquals(2, r.moved)
        assertTrue(r.complete)
        assertEquals("cover", to.read("boxart/0123abcd.jpg"))
        assertEquals("mine", to.read("boxart/custom/0123abcd.png"))
        assertEquals("there already", to.read("boxart/4567ef01.jpg"))
        assertFalse(File(from.root, "boxart").exists())
        assertEquals("save", from.read("saves/Zelda.srm"))
        assertEquals(null, to.read("saves/Zelda.srm"))
    }

    @Test fun putsBackAFileACutOffReplaceLeftAside() {
        // FileCopy.swapIn cut off between its renames: the old copy aside, none under the real name (code audit 3, p3 L3).
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm" + FileCopy.OLD_SUFFIX, "old")
        from.put("saves/Zelda.srm" + FileCopy.PART_SUFFIX, "new")
        // A whole swap whose old copy wasn't removed: junk.
        val mario = "mario".padEnd(296960)
        from.put("saves/Mario.srm", mario)
        from.put("saves/Mario.srm" + FileCopy.OLD_SUFFIX, "older".padEnd(296960))

        val r = DataMover.move(from, to)

        assertTrue(r.complete)
        assertEquals(2, r.moved)
        assertEquals("old", to.read("saves/Zelda.srm"))
        assertEquals(mario, to.read("saves/Mario.srm"))
        assertEquals(null, to.read("saves/Mario.srm" + FileCopy.OLD_SUFFIX))
        assertEquals(null, to.read("saves/Zelda.srm" + FileCopy.PART_SUFFIX))
        assertFalse(File(from.root, "saves").exists())
    }

    @Test fun leavesOtherAppFilesAlone() {
        // The app's files dir also holds the core's system folder and GPU drivers.
        val from = space("internal")
        from.put("system/mupen64plus.ini", "ini")
        from.put("gpu_driver/libvulkan.so", "so")
        from.put("saves/a.srm", "a")

        DataMover.move(from, space("picked"))

        assertEquals("ini", from.read("system/mupen64plus.ini"))
        assertEquals("so", from.read("gpu_driver/libvulkan.so"))
    }

    @Test fun neverOverwritesADifferentFile() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "new")
        to.put("saves/Zelda.srm", "older, from RetroArch")

        val r = DataMover.move(from, to)

        assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
        assertFalse(r.complete)
        assertEquals("older, from RetroArch", to.read("saves/Zelda.srm"))
        assertEquals("new", from.read("saves/Zelda.srm"))
    }

    @Test fun recognisesAFileAlreadyMoved() {
        // A move that copied the file but was cut off before removing the old one.
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "same")
        to.put("saves/Zelda.srm", "same")

        val r = DataMover.move(from, to)

        assertEquals(0, r.moved)
        assertEquals(1, r.alreadyThere)
        assertTrue(r.complete)
        assertEquals(null, from.read("saves/Zelda.srm"))
    }

    @Test fun replacesAHalfWrittenCopyFromAnEarlierMove() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "whole save")
        to.put("saves/Zelda.srm${DataMover.PART_SUFFIX}", "whol")

        val r = DataMover.move(from, to)

        assertEquals(1, r.moved)
        assertEquals("whole save", to.read("saves/Zelda.srm"))
        assertFalse(File(to.root, "saves/Zelda.srm${DataMover.PART_SUFFIX}").exists())
    }

    @Test fun aFailedCopyKeepsTheOriginal() {
        val from = space("internal")
        from.put("saves/a.srm", "aaaa")
        from.put("saves/b.srm", "bbbb")
        // A destination that runs out of space on b.srm.
        val to = FullOn("b.srm", DirSpace(tmp.newFolder("picked")))

        val r = DataMover.move(from, to)

        assertEquals(1, r.moved)
        assertEquals(listOf("saves/b.srm"), r.failed)
        assertEquals("bbbb", from.read("saves/b.srm"))
        assertEquals(null, from.read("saves/a.srm"))
        assertEquals("aaaa", File(tmp.root, "picked/saves/a.srm").readText())
        assertFalse(File(tmp.root, "picked/saves/b.srm").exists())
        assertFalse(File(tmp.root, "picked/saves/b.srm${DataMover.PART_SUFFIX}").exists())
    }

    @Test fun coversAndTexturesAreHiddenFromTheGalleryScreenshotsAreNot() {
        val space = space("picked")
        DataFolderRules.hideFromGallery(space)
        for (d in listOf("boxart", "textures", "cheats")) assertTrue(d, File(space.root, "$d/.nomedia").isFile)
        for (d in listOf("screenshots", "saves", "states")) assertFalse(d, File(space.root, "$d/.nomedia").exists())
    }

    @Test fun nothingToMoveIsComplete() {
        val r = DataMover.move(space("internal"), space("picked"))
        assertEquals(0, r.moved)
        assertTrue(r.complete)
    }

    /** Fails every write of a file whose name starts with [name], as a full card would. */
    private class FullOn(val name: String, val inner: FileSpace) : FileSpace by inner {
        override fun openWrite(path: List<String>): OutputStream {
            if (path.last().startsWith(name)) throw java.io.IOException("no space")
            return inner.openWrite(path)
        }
    }

    // Settings audit 2026-12-10, DF1: a provider whose listings come back empty (the Duo, 2026-12-08) must not get its
    // folders deleted: they looked empty, and the provider's delete takes a folder whole.
    @Test fun blindListingsDeleteNothing() {
        val real = space("blind")
        real.put("states/Zelda.state1", "state")
        val deleted = ArrayList<String>()
        val blind = object : FileSpace by real {
            override fun list(dir: List<String>): List<SpaceEntry> = emptyList()
            override fun delete(path: List<String>): Boolean { deleted += path.joinToString("/"); return real.delete(path) }
        }
        val r = DataMover.move(blind, space("new"))
        assertEquals(0, r.moved)
        assertEquals(emptyList<String>(), deleted)
        assertEquals("state", real.read("states/Zelda.state1"))
    }

    // A SAF provider can return a partial cursor and then consistently empty cursors,
    // even when queried again. Record dangerous recursive requests without performing one.
    private fun partial(source: DirSpace, attempted: MutableList<String>) = object : FileSpace by source {
        override fun list(dir: List<String>) = source.list(dir).filterNot { it.name == "hidden.srm" }
        override fun delete(path: List<String>): Boolean {
            if (File(source.root, path.joinToString("/")).isDirectory) {
                attempted += path.joinToString("/")
                return false
            }
            return source.delete(path)
        }
    }

    @Test fun partialListingNeverPrunesProviderRootOrNestedDirectory() {
        val source = space("source")
        val target = space("target")
        val attempted = mutableListOf<String>()
        source.put("saves/visible.srm", "save")
        source.put("saves/hidden.srm", "unlisted")
        source.put("states/Game/visible.state", "state")
        source.put("states/Game/hidden.srm", "unlisted")
        val result = DataMover.move(partial(source, attempted), target)
        assertEquals(2, result.moved)
        assertEquals("save", target.read("saves/visible.srm"))
        assertEquals("state", target.read("states/Game/visible.state"))
        assertEquals("unlisted", source.read("saves/hidden.srm"))
        assertEquals("unlisted", source.read("states/Game/hidden.srm"))
        assertEquals(emptyList<String>(), attempted)
    }

    @Test fun settlingAConflictNeverPrunesPartlyListedProviderDirectories() {
        for (folder in listOf("saves", "saves/transferpak")) {
            val source = space("source-" + folder.substringAfterLast('/'))
            val target = space("target-" + folder.substringAfterLast('/'))
            val attempted = mutableListOf<String>()
            source.put("$folder/visible.srm", "progress")
            target.put("$folder/visible.srm", "previous")
            source.put("$folder/hidden.srm", "unlisted")
            val provider = partial(source, attempted)
            val moved = DataMover.move(provider, target)
            assertEquals(listOf("$folder/visible.srm"), moved.conflicts)
            val result = DataMover.settleSaves(provider, target, moved, fromIsWorkingCopy = false)
            assertEquals(emptyList<String>(), result.conflicts)
            assertEquals("progress", target.read("$folder/visible.srm"))
            assertEquals("unlisted", source.read("$folder/hidden.srm"))
            assertEquals(emptyList<String>(), attempted)
        }
    }

    @Test fun saveStateNamesAndPinsGoAlong() {
        val a = space("a"); val b = space("b")
        a.put("states/A.state2", "a state")
        val label = com.joeysretro.joey64.states.StateLabels.Label("Before Bowser", true)
        assertTrue(com.joeysretro.joey64.states.StateLabels.write(a, "A", 3, 7, label))
        DataMover.move(a, b)
        assertEquals(mapOf(3 to label), com.joeysretro.joey64.states.StateLabels.all(b, "A", mapOf(3 to 7L)))
        assertFalse(File(a.root, "states/labels/A.state2.json").exists())
    }

    @Test fun aLabelStaysWithAStateThatStays() {
        val a = space("a"); val b = space("b")
        val mine = StateLabels.Label("Mine", true); val theirs = StateLabels.Label("Theirs")
        // Two different states of one size in the same slot; the same with a label on both sides.
        a.put("states/A.state2", "a state"); b.put("states/A.state2", "b state"); assertTrue(StateLabels.write(a, "A", 3, 7, mine))
        a.put("states/A.state4", "a state"); b.put("states/A.state4", "b state")
        assertTrue(StateLabels.write(a, "A", 5, 7, mine)); assertTrue(StateLabels.write(b, "A", 5, 7, theirs))
        // The same state with another label on each side.
        a.put("states/A.state5", "a state"); b.put("states/A.state5", "a state")
        assertTrue(StateLabels.write(a, "A", 6, 7, mine)); assertTrue(StateLabels.write(b, "A", 6, 7, theirs))
        // A label there of no state isn't the moved one's.
        a.put("states/A.state6", "a state"); assertTrue(StateLabels.write(b, "A", 7, 7, theirs)); assertTrue(StateLabels.write(a, "A", 7, 7, mine))
        DataMover.move(a, b)
        val sizes = mapOf(3 to 7L, 5 to 7L, 6 to 7L)
        assertEquals(sizes.mapValues { mine }, StateLabels.all(a, "A", sizes))
        for (n in listOf(2, 4, 5)) assertEquals("a state", a.read("states/A.state$n"))
        assertEquals(mapOf(5 to theirs, 6 to theirs), StateLabels.all(b, "A", sizes))
        assertEquals(mine, StateLabels.read(b, "A", 7, 7)); assertFalse(File(a.root, "states/A.state6").exists())
        assertFalse(File(a.root, "states/labels/A.state6.json").exists())
    }

    @Test fun aStateWithoutALabelTakesOverNone() {
        val a = space("a"); val b = space("b"); val of = StateLabels.Label("Of none", true)
        a.put("states/A.state2", "a state"); assertTrue(StateLabels.write(b, "A", 3, 7, of))
        // The same state is on both sides: its label there stays.
        a.put("states/A.state3", "a state"); b.put("states/A.state3", "a state"); assertTrue(StateLabels.write(b, "A", 4, 7, of))
        DataMover.move(a, b)
        assertEquals(mapOf(4 to of), StateLabels.all(b, "A", mapOf(3 to 7L, 4 to 7L))); assertEquals("a state", b.read("states/A.state2"))
    }

    @Test fun aLabelThatCantBeCopiedKeepsItsStateHere() {
        val a = space("a"); val b = space("b")
        a.put("states/A.state2", "a state"); assertTrue(StateLabels.write(a, "A", 3, 7, StateLabels.Label("Mine", true)))
        val full = object : FileSpace by b { override fun openWrite(path: List<String>) = if ("labels" in path) throw java.io.IOException("full") else b.openWrite(path) }
        val moved = DataMover.move(a, full)
        assertEquals("a state", a.read("states/A.state2")); assertEquals("Mine", StateLabels.read(a, "A", 3, 7)?.name)
        assertEquals(setOf("states/A.state2", "states/labels/A.state2.json"), moved.failed.toSet())
    }
}
