package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The Transfer Pak's Game Boy save copy: its name, the move from the N64-named copy, kept copies, Stadium 1 and 2. */
class GameBoyCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val st1 = "Pokemon Stadium (USA)"
    private val st2 = "Pokemon Stadium 2 (USA)"
    private val picks = mutableMapOf("uri:red" to "RED-FILE", "uri:blue" to "BLUE-FILE", "uri:y" to "Y-FILE")

    private fun copy(dir: File, saves: File, saveName: String, game: String, save: String?, player: Int = 1, tagAs: Int = player, n64: Set<String> = emptySet()) =
        GameBoyFiles.saveCopyIn(dir, saves, saveName, game, save, player, tagAs, n64,
            open = { picks[it]?.byteInputStream() }, modifiedOf = { 0L })!!

    @Test fun aGameBoyNameThatIsAnN64NameKeepsTheOldName() {
        val n64 = setOf("perfect dark (usa)", "mario golf (usa)")
        assertEquals("Perfect Dark (Europe).gb.sav", GameBoyFiles.saveFileFor("Perfect Dark (USA).gbc", "Perfect Dark (Europe)", 1, 1, n64))
        assertEquals("Perfect Dark (Europe).p2.gb.sav", GameBoyFiles.saveFileFor("Perfect Dark (USA).zip", "Perfect Dark (Europe)", 1, 2, n64))
        assertEquals("Pokemon Red.srm", GameBoyFiles.saveFileFor("Pokemon Red.gb", st1, 1, 1, n64))
        val base = ControlsSet.defaults().players[0]
        val none = base.copy(pak = Pak.None)
        fun gb(n: String) = base.copy(pak = Pak.Transfer, gbGame = GameBoyFiles.Found("u-$n", n))
        assertEquals(listOf("Mario Golf 64 (Japan).gb.sav", "Pokemon Red.srm", null, null),
            GameBoyFiles.copyNames(listOf(gb("Mario Golf (USA).gbc"), gb("Pokemon Red.gb"), none, none), "Mario Golf 64 (Japan)", n64))
    }

    @Test fun theOldCopyMovesWhenItWasPlayedWithThisPick() {
        val dir = tmp.newFolder("tp"); val saves = tmp.newFolder("saves")
        File(saves, "$st1.gb.sav").writeText("RED-PLAYED")
        File(dir, "$st1.source").writeText("uri:red")
        val c = copy(dir, saves, st1, "Pokemon Red.gb", "uri:red")
        assertEquals("Pokemon Red.srm", c.name)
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
        assertEquals("Pokemon Blue.srm", blue.name)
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
        copy(dir, saves, "K", "Kgame.gb", "uri:blue"); File(saves, "Kgame.srm").writeText("BLUE-PLAYED-OLD")
        copy(dir, saves, "K", "Kgame.gb", "uri:red") // switching away keeps uri:blue's copy in k.kept
        val kept = File(dir, "Kgame.kept").listFiles()!!.single { it.readText() == "BLUE-PLAYED-OLD" }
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
}
