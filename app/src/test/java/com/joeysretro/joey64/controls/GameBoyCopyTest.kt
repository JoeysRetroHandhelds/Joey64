package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The Transfer Pak's Game Boy save copy: its name, the move from the N64-named copy, kept copies, Stadium 1 and 2. */
class GameBoyCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun filePickUsesItsTimestampWithoutQueryingADocumentProvider() {
        val save = tmp.newFile("Blue + Red #1.sav")
        val uri = save.toURI().toASCIIString()
        assertTrue(save.setLastModified(1_300_000_000_000L))
        assertEquals(save.lastModified(), GameBoyFiles.pickedModified(uri) { error("provider") })
        assertEquals(0L, GameBoyFiles.pickedModified(uri + ".missing") { 42L })
        assertEquals(0L, GameBoyFiles.pickedModified("file:///%") { 42L })
        assertEquals(42L, GameBoyFiles.pickedModified("content://test/save") { 42L })
        assertEquals(0L, GameBoyFiles.pickedModified("content://test/save") { throw SecurityException() })
    }

    private val st1 = "Pokemon Stadium (USA)"
    private val st2 = "Pokemon Stadium 2 (USA)"
    private val mods = mutableMapOf<String, Long>()
    /** What the storage says a pick's size is, when that isn't what a read of it gives. */
    private val sizes = mutableMapOf<String, Long>()
    private val picks = mutableMapOf("uri:red" to "RED-FILE", "uri:blue" to "BLUE-FILE", "uri:y" to "Y-FILE")

    private fun copy(dir: File, saves: File, saveName: String, game: String, save: String?, player: Int = 1, tagAs: Int = player) =
        GameBoyFiles.saveCopyIn(dir, saves, saveName, game, save, player, tagAs,
            open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L })!!

    @Test fun aGameBoyNameThatIsAnN64NameGoesInItsOwnFolder() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "Perfect Dark (USA).srm").writeText("N64-SAVE")
        picks["uri:pd"] = "PD-GBC"
        val c = copy(dir, saves, "Perfect Dark (Europe)", "Perfect Dark (USA).gbc", "uri:pd")
        assertEquals(File(saves, "transferpak/Perfect Dark (USA).srm"), c)
        assertEquals("PD-GBC", c.readText())
        assertEquals("N64-SAVE", File(saves, "Perfect Dark (USA).srm").readText())
    }

    @Test fun aMovedCopyWithNoPickNotedIsntSeededAgain() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").writeText("RED-PLAYED")
        val c = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        assertEquals("RED-PLAYED", c.readText())
        assertEquals("RED-PLAYED", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
    }

    @Test fun stadiumsOlderCopyIsKeptForItsOwnPick() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").apply { writeText("X-OLD"); setLastModified(1_000_000_000_000L) }
        File(dir, "$st1.source").writeText("uri:red")
        File(saves, "$st2.gb.sav").apply { writeText("Y-OLD"); setLastModified(1_100_000_000_000L) }
        File(dir, "$st2.source").writeText("uri:y")
        assertEquals("X-OLD", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        // Stadium 2's copy is newer: it plays on, Stadium 1's is kept under Stadium 1's pick.
        assertEquals("Y-OLD", copy(dir, saves, st2, "Pokemon Red.gb", "uri:y").readText())
        copy(dir, saves, st1, "Pokemon Red.gb", "uri:blue")
        assertEquals("X-OLD", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
    }

    @Test fun theOldCopyMovesWhenItWasPlayedWithThisPick() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").writeText("RED-PLAYED")
        File(dir, "$st1.source").writeText("uri:red")
        val c = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        assertEquals(File(saves, "transferpak/Pokemon Red.srm"), c)
        assertEquals("RED-PLAYED", c.readText())
        assertFalse(File(saves, "$st1.gb.sav").exists())
    }

    @Test fun anOldCopyOfAnotherPickIsKeptForThatPick() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        // Last played with Blue; Red is picked at the first start after the update.
        File(saves, "$st1.gb.sav").writeText("BLUE-PLAYED")
        File(dir, "$st1.source").writeText("uri:blue")
        val red = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        assertEquals("RED-FILE", red.readText())
        assertFalse(File(saves, "$st1.gb.sav").exists())
        // Blue picked again: its Joey64 progress comes back, not the picked file.
        val blue = copy(dir, saves, st1, "Pokemon Blue.gb", "uri:blue")
        assertEquals(File(saves, "transferpak/Pokemon Blue.srm"), blue)
        assertEquals("BLUE-PLAYED", blue.readText())
        assertEquals("RED-FILE", red.readText())
    }

    @Test fun oldKeptCopiesOfOtherGamesStayFindable() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        // Before: Red played, then Blue played (Red's progress kept by its pick), Red picked again last.
        File(saves, "$st1.gb.sav").writeText("RED-PLAYED")
        File(dir, "$st1.source").writeText("uri:red")
        File(dir, "$st1.kept").mkdirs()
        // A kept copy for Blue's pick, from the old scheme: found by the same file name saveCopy uses for the pick.
        copy(dir, saves, "K", "Kgame.gb", "uri:blue"); File(saves, "transferpak/Kgame.srm").writeText("BLUE-PLAYED-OLD")
        copy(dir, saves, "K", "Kgame.gb", "uri:red") // switching away keeps uri:blue's copy in k.kept
        val kept = File(dir, "gb/Kgame.kept").listFiles()!!.single { it.readText() == "BLUE-PLAYED-OLD" }
        kept.copyTo(File(dir, "$st1.kept/${kept.name}"))
        val red = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        assertEquals("RED-PLAYED", red.readText())
        val blue = copy(dir, saves, st1, "Pokemon Blue.gb", "uri:blue")
        assertEquals("BLUE-PLAYED-OLD", blue.readText())
        assertFalse(File(dir, "$st1.kept/${kept.name}").exists())
    }

    @Test fun stadiumOneAndTwoDontSwapTheSharedCopy() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        val a = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        a.writeText("RED-PLAYED-IN-1")
        // Stadium 2 on New save, first time: the cartridge's save plays on.
        assertEquals("RED-PLAYED-IN-1", copy(dir, saves, st2, "Pokemon Red.gb", null).readText())
        // Stadium 2's own pick changes to another file: seeded from it, the copy before kept.
        val b = copy(dir, saves, st2, "Pokemon Red.gb", "uri:y")
        assertEquals("Y-FILE", b.readText())
        b.writeText("Y-PLAYED-IN-2")
        // Stadium 1 again with its unchanged pick: the shared copy plays on (no swap back).
        assertEquals("Y-PLAYED-IN-2", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        assertEquals("Y-PLAYED-IN-2", copy(dir, saves, st2, "Pokemon Red.gb", "uri:y").readText())
        // Stadium 1's pick really changes back to the file: its kept copy comes back.
        copy(dir, saves, st1, "Pokemon Red.gb", "uri:blue")
        assertEquals("RED-PLAYED-IN-1", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
    }

    @Test fun backupsTakeTheTransferPakFolder() {
        val root = tmp.newFolder("data")
        File(root, "saves/transferpak").mkdirs()
        File(root, "saves/transferpak/Pokemon Blue.srm").writeText("B")
        File(root, "saves/transferpak/Pokemon Blue.srm.part").writeText("x")
        File(root, "saves/Pokemon Stadium (USA).srm").writeText("N64")
        val space = com.joeysretro.joey64.launcher.storage.DirSpace(root)
        assertEquals(listOf(listOf("saves", "transferpak", "Pokemon Blue.srm")), com.joeysretro.joey64.saves.AppBackup.gbCopies(space))
        assertTrue(com.joeysretro.joey64.saves.AppBackup.isGbCopy("data/saves/transferpak/Pokemon Blue.srm".split('/')))
        assertFalse(com.joeysretro.joey64.saves.AppBackup.isGbCopy("data/saves/other/Pokemon Blue.srm".split('/')))
        assertFalse(com.joeysretro.joey64.saves.AppBackup.isGbCopy("data/saves/Pokemon Blue.srm".split('/')))
    }

    @Test fun aPulledCopyWithNoNoteIsKept() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        // Another device's copy, pulled from the data folder: no notes here, the pick is New save.
        File(saves, "transferpak").mkdirs(); File(saves, "transferpak/Pokemon Red.srm").writeText("A-PROGRESS")
        assertEquals("A-PROGRESS", copy(dir, saves, st1, "Pokemon Red.gb", null).readText())
        File(saves, "transferpak/Pokemon Blue.srm").writeText("A-BLUE")
        assertEquals("A-BLUE", copy(dir, saves, st1, "Pokemon Blue.gb", "uri:blue").readText())
        assertEquals("A-BLUE", copy(dir, saves, st1, "Pokemon Blue.gb", "uri:blue").readText())
    }

    @Test fun aNewerPulledCopyPlaysOnOverThisDevicesOldOne() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").apply { writeText("B-OLD"); setLastModified(1_000_000_000_000L) }
        File(dir, "$st1.source").writeText("uri:red")
        File(saves, "transferpak").mkdirs()
        File(saves, "transferpak/Pokemon Red.srm").apply { writeText("A-NEWER"); setLastModified(1_100_000_000_000L) }
        assertEquals("A-NEWER", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        assertFalse(File(saves, "$st1.gb.sav").exists())
        assertEquals("A-NEWER", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
    }

    @Test fun anOldCopyTurningUpLaterJoinsOnlyTheCopyItMovedTo() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").writeText("BLUE-PLAYED")
        File(dir, "$st1.source").writeText("uri:blue")
        copy(dir, saves, st1, "Pokemon Blue.gb", "uri:blue")
        // Player 1 changes to Red; a device still on 0.2.15 pushes Blue's old-name copy again.
        val red = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        File(saves, "$st1.gb.sav").apply { writeText("BLUE-FROM-OLD-DEVICE"); setLastModified(System.currentTimeMillis() + 60_000) }
        assertEquals("RED-FILE", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        assertEquals("RED-FILE", red.readText())
        assertFalse(File(saves, "$st1.gb.sav").exists())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("$st1.replaced-") && it.readText() == "BLUE-FROM-OLD-DEVICE" })
    }

    @Test fun ownNewerPickedFileWinsOverACopyWithNoNote() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "transferpak").mkdirs()
        File(saves, "transferpak/Pokemon Red.srm").apply { writeText("FOLDER-COPY"); setLastModified(1_000_000_000_000L) }
        mods["uri:red"] = 1_100_000_000_000L
        assertEquals("RED-FILE", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        assertEquals("FOLDER-COPY", File(dir, "gb/Pokemon Red.prev.sav").readText())
        assertTrue(File(dir, "gb").listFiles()!!.any { it.name.startsWith("Pokemon Red.replaced-") && it.readText() == "FOLDER-COPY" })
    }

    @Test fun anOldCopyOfAnotherPickTurningUpLaterJoinsNothing() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        // Played Blue, switched to Red, then updated: Blue's old copy goes to its kept copy, not Red's.
        File(saves, "$st1.gb.sav").writeText("BLUE-PLAYED")
        File(dir, "$st1.source").writeText("uri:blue")
        copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        File(saves, "$st1.gb.sav").apply { writeText("BLUE-FROM-OLD-DEVICE"); setLastModified(System.currentTimeMillis() + 60_000) }
        assertEquals("RED-FILE", copy(dir, saves, st1, "Pokemon Red.gb", "uri:red").readText())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("$st1.replaced-") && it.readText() == "BLUE-FROM-OLD-DEVICE" })
    }

    private fun tried(dir: File, saves: File, save: String) = GameBoyFiles.saveCopyIn(dir, saves, st1, "Pokemon Red.gb", save, 1, 1,
        open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L })

    @Test fun aPickReadShortIsNotSeededAndTheNextStartReadsItAgain() {
        val whole = "R".repeat(32768)
        for (played in listOf(false, true)) {
            val dir = tmp.newFolder("tp$played"); val saves = tmp.newFolder("saves$played")
            // With another pick's copy played before, that one stays as it is.
            picks["uri:red"] = whole; sizes.clear()
            if (played) copy(dir, saves, st1, "Pokemon Red.gb", "uri:blue").writeText("BLUE-PLAYED")
            fun files() = (dir.walk() + saves.walk()).filter { it.isFile }.associate { it.relativeTo(tmp.root).path to it.readText() }
            val before = files()
            for ((bytes, size) in listOf<Pair<String?, Long>>(whole.take(123) to 32768, whole.take(8192) to 32768, "" to 32768, whole to 0, null to 32768)) {
                if (bytes == null) picks -= "uri:red" else picks["uri:red"] = bytes
                sizes["uri:red"] = size
                assertNull(tried(dir, saves, "uri:red")); assertEquals(before, files())
            }
            picks["uri:red"] = whole; sizes.clear()
            assertEquals(whole, tried(dir, saves, "uri:red")!!.readText())
            if (played) assertEquals("BLUE-PLAYED", copy(dir, saves, st1, "Pokemon Red.gb", "uri:blue").readText())
        }
    }

    @Test fun aPicksSizeComesFromTheListingElseTheOpenFile() {
        assertEquals(9L, GameBoyFiles.pickedSize("content://a", { 9L }, { error("not asked") }))
        assertEquals(8L, GameBoyFiles.pickedSize("content://a", { 0L }, { 8L }))
        assertEquals(8L, GameBoyFiles.pickedSize("content://a", { throw SecurityException() }, { 8L }))
        assertEquals(0L, GameBoyFiles.pickedSize("content://a", { 0L }, { -1L }))
        assertEquals(3L, GameBoyFiles.pickedSize(tmp.newFile("a b.sav").apply { writeText("abc") }.toURI().toASCIIString(), { 9L }, { 9L }))
    }

    @Test fun aSetAsideCopyGoesToTheSaveBackupsWhenItCan() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        val kept = mutableListOf<Pair<String, String>>()
        val aside: (File, String) -> Boolean = { f, n -> kept += n to f.readText(); true }
        // A copy with no note older than the user's picked file.
        File(saves, "transferpak").mkdirs()
        File(saves, "transferpak/Pokemon Red.srm").apply { writeText("FOLDER-COPY"); setLastModified(1_000_000_000_000L) }
        mods["uri:red"] = 1_100_000_000_000L
        GameBoyFiles.saveCopyIn(dir, saves, st1, "Pokemon Red.gb", "uri:red", 1, 1, open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L }, aside = aside)
        // An old-name copy coming back after it moved to Blue's copy.
        val dir2 = tmp.newFolder("tp2"); val saves2 = tmp.newFolder("saves2")
        File(saves2, "$st1.gb.sav").writeText("BLUE-PLAYED"); File(dir2, "$st1.source").writeText("uri:blue")
        GameBoyFiles.saveCopyIn(dir2, saves2, st1, "Pokemon Blue.gb", "uri:blue", 1, 1, open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L }, aside = aside)
        GameBoyFiles.saveCopyIn(dir2, saves2, st1, "Pokemon Red.gb", "uri:red", 1, 1, open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L }, aside = aside)
        File(saves2, "$st1.gb.sav").apply { writeText("BLUE-FROM-OLD-DEVICE"); setLastModified(System.currentTimeMillis() + 60_000) }
        GameBoyFiles.saveCopyIn(dir2, saves2, st1, "Pokemon Red.gb", "uri:red", 1, 1, open = { picks[it]?.byteInputStream() }, modifiedOf = { mods[it] ?: 0L }, sizeOf = { sizes[it] ?: picks[it]?.length?.toLong() ?: 0L }, aside = aside)
        assertEquals(listOf("transferpak/Pokemon Red.srm" to "FOLDER-COPY", "transferpak/Pokemon Blue.srm" to "BLUE-FROM-OLD-DEVICE"), kept)
        assertFalse(File(dir, "gb").listFiles()!!.any { it.name.contains(".replaced-") })
        assertFalse(dir2.walkTopDown().any { it.name.contains(".replaced-") })
        assertFalse(File(saves2, "$st1.gb.sav").exists())
    }
}
