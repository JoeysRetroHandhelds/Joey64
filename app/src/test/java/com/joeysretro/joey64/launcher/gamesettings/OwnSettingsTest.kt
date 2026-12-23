package com.joeysretro.joey64.launcher.gamesettings

import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.controls.ControlsEditor
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.touch.TouchStore
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OwnSettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val video get() = VideoStore(File(tmp.root, "video"))
    private val emu get() = EmuStore(File(tmp.root, "emulation"), null)
    private val audio get() = AudioStore(File(tmp.root, "audio"))
    private val controls get() = ControlsStore(File(tmp.root, "controls"))
    private val touch get() = TouchStore(File(tmp.root, "touch"))
    private var library = listOf<OwnFile>()
    private fun own() = OwnSettings(video, emu, audio, controls, touch, TestWords) { library }
    private fun lib(vararg names: String) { library = names.map { OwnFile("$it.z64", it, null, null) } }
    private fun line(own: List<OwnSetting>?) = OwnSettings.line(TestWords, own)?.text
    private fun aspect(vararg names: String) { for (n in names) video.saveGame(n, mapOf(VideoKey.Aspect to "16:9")) }

    @Test fun noneIsNoLine() {
        assertNull(line(own().video()["asp"]))
        aspect("Paper Mario (USA)")
        assertNull(line(own().video()["res"]))
    }

    @Test fun oneSaysItsValue() {
        lib("Paper Mario (USA)"); aspect("Paper Mario (USA)")
        assertEquals(OwnLine("Paper Mario has its own:", "16:9"), OwnSettings.line(TestWords, own().video()["asp"]))
    }

    @Test fun noSpaceAfterAFullWidthColon() {
        assertEquals("A 有自己的设置：2x", OwnLine("A 有自己的设置：", "2x").text)
        assertEquals("A has its own", OwnLine("A has its own", "").text)
    }

    @Test fun severalByName() {
        aspect("B (USA)", "A (USA)")
        assertEquals("2 games have their own: A, B", line(own().video()["asp"]))
        aspect("C (USA)")
        assertEquals("3 games have their own: A, B, C", line(own().video()["asp"]))
        aspect("D (USA)", "E (USA)")
        assertEquals("5 games have their own: A, B, C and 2 more", line(own().video()["asp"]))
    }

    @Test fun removedOrRenamedGameShowsItsSettingsFile() {
        lib("Something Else (USA)"); aspect("Legend of Zelda, The - Gone (USA)")
        assertEquals("The Legend of Zelda - Gone has its own: 16:9", line(own().video()["asp"]))
        video.removeGame("Legend of Zelda, The - Gone (USA)")
        assertNull(line(own().video()["asp"]))
    }

    @Test fun sharedNamesStayApart() {
        assertEquals(mapOf("a" to "Paper Mario (USA)", "b" to "Paper Mario (Europe)", "c" to "Yoshi's Story"),
            OwnSettings.names(listOf("a" to "Paper Mario (USA)", "b" to "Paper Mario (Europe)", "c" to "Yoshi's Story (USA)")))
        // Two hacks with one title: their files' names.
        assertEquals(mapOf("hack v1" to "hack v1", "hack v2" to "hack v2"), OwnSettings.names(listOf("hack v1" to "Hack", "hack v2" to "Hack")))
    }

    @Test fun reservedCharactersFindTheLibrarysGame() {
        library = listOf(OwnFile("Who? What (USA).z64", "Who? What (USA)", null, null)); aspect("Who? What (USA)")
        assertEquals("Who? What has its own: 16:9", line(own().video()["asp"]))
    }

    @Test fun longNamesAreCut() {
        val l = OwnSettings.line(TestWords, listOf(OwnSetting("x".repeat(150), "On")))!!
        assertEquals("x".repeat(39) + "… has its own:", l.lead)
    }

    @Test fun videoRowsAreTheTabsOwn() {
        video.saveGame("A", mapOf(VideoKey.Renderer to "parallel", VideoKey.Driver to "system", VideoKey.Pacing to "steady", VideoKey.Brightness to "120") + VideoSettings.LOOKS.getValue("sharp"))
        val v = own().video()
        assertEquals(setOf("rend", "drv", "pace", "col", "filt"), v.keys)
        assertEquals("A has its own: Sharp", line(v["filt"]))
        assertEquals("A has its own", line(v["col"])) // "Changed" says nothing more
        video.saveGame("A", mapOf(VideoKey.Crop to "8", VideoKey.Trim to "off"))
        assertEquals("A has its own", line(own().video()["crop"])) // two values under one row
    }

    /** Widescreen does nothing in a game without it: the game's own row says "None for this game". */
    @Test fun widescreenOnlyWhereItWorks() {
        for (n in listOf("Banjo-Tooie", "Other", "Gone")) video.saveGame(n, mapOf(VideoKey.Widescreen to "off"))
        library = listOf(OwnFile("Banjo-Tooie.z64", "Banjo-Tooie", "NB7E", null), OwnFile("Other.z64", "Other", "NXXE", null))
        assertEquals("Banjo-Tooie has its own: Off", line(own().video()["ws"]))
    }

    @Test fun emulationAndAudio() {
        emu.saveGame("DK", mapOf(EmuKey.ExpansionPak to "off", EmuKey.Overclock to "2x"))
        emu.saveGame("Other", mapOf(EmuKey.ExpansionPak to "off"))
        library = listOf(OwnFile("DK.z64", "DK", "NDOE", null))
        val e = own().emulation()
        assertEquals(listOf("Other"), e.getValue(EmuKey.ExpansionPak.name).map { it.game }) // DK64 keeps the pak
        assertEquals(1, e.getValue(EmuKey.Overclock.name).size)
        audio.saveGame("A", mapOf(AudioKey.Volume to "60"))
        assertEquals("A has its own: 60%", line(own().audio()[AudioKey.Volume.name]))
    }

    @Test fun controlsPerPlayerAndGroup() {
        val ed = ControlsEditor(controls, "A") { it }
        ed.set(1, ed.shown.players[1].let { it.copy(deadZone = 20, feel = StickFeel(range = 120), rumbleStrength = 50, buttons = it.buttons - N64Button.CUp) })
        assertTrue(own().controls(0).isEmpty())
        val p2 = own().controls(1)
        assertEquals(setOf("DeadZone", "StickFeel", "RumbleStrength", "CUp", "C"), p2.keys)
        assertEquals("A has its own: 20%", line(p2["DeadZone"]))
        assertEquals("A has its own: 50%", line(p2["RumbleStrength"]))
        assertEquals("A has its own", line(p2["StickFeel"]))
    }

    @Test fun touchRows() {
        touch.saveGame("A", touch.all().copy(opacity = 35))
        assertEquals("A has its own: 35%", line(own().touch()[com.joeysretro.joey64.touch.TouchSettings.ROW_OPACITY]))
    }

    /** Every setting row a panel asks about on a big library: one pass, well under a frame's worth per game. */
    @Test fun bigLibraryIsQuick() {
        library = List(3000) { OwnFile("Game $it (USA).z64", "Game $it (USA)", null, null) }
        repeat(200) { aspect("Game $it (USA)") }
        own().video() // warm
        val t = System.nanoTime(); val n = own().video().getValue("asp").size; val ms = (System.nanoTime() - t) / 1_000_000
        assertEquals(200, n); println("own settings: 200 of 3000 games in $ms ms"); assertTrue("$ms ms", ms < 2000)
    }
}
