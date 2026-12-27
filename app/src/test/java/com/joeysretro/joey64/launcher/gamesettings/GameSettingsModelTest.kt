package com.joeysretro.joey64.launcher.gamesettings

import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.controls.ControlsEditor
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuStore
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

class GameSettingsModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private val banjo = "Banjo-Kazooie (USA)"
    private val tooie = "Banjo-Tooie (USA)"
    private fun video() = VideoStore(File(tmp.root, "video"))
    private fun audio() = AudioStore(File(tmp.root, "audio"))
    private fun controls() = ControlsStore(File(tmp.root, "controls"))
    private fun emu() = EmuStore(File(tmp.root, "emulation"), null)
    private fun model() = GameSettingsModel(tmp.root, com.joeysretro.joey64.TestWords)

    private fun mockupGame() {
        video().saveGame(banjo, mapOf(VideoKey.Resolution to "2") + VideoSettings.LOOKS.getValue("sharp"))
        audio().saveGame(banjo, mapOf(AudioKey.Volume to "60"))
    }

    @Test fun nothingOfItsOwn() {
        val s = model().summary(banjo)
        assertEquals(0, s.total)
        assertEquals("Global", s.label)
        assertTrue(model().parts(banjo).isEmpty())
    }

    @Test fun theMockupsThreeChanges() {
        mockupGame()
        val s = model().summary(banjo)
        assertEquals("3 changed", s.label)
        assertEquals(2, s.count(GamePart.Video)) // Look counts as one, though it sets five filter rows
        assertEquals(listOf(
            GameChange(GamePart.Video, "Internal resolution", "2x", "Native (1x)", "res"),
            GameChange(GamePart.Video, "Look", "Sharp", "Auto · Sharp", "filters:look"),
            GameChange(GamePart.Audio, "Volume", "60%", "100%", "Volume")), s.changes)
        assertEquals(setOf(GamePart.Video, GamePart.Audio), model().parts(banjo))
    }

    @Test fun controlsRowsArePerPlayer() {
        val ed = ControlsEditor(controls(), banjo) { it }
        ed.set(1, ed.shown.players[1].copy(deadZone = 20, feel = StickFeel(range = 120)))
        val c = model().summary(banjo).changes.filter { it.part == GamePart.Controls }
        assertEquals(listOf("Player 2 · Dead zone", "Player 2 · Stick feel · Range"), c.map { it.name })
        assertEquals(listOf("20%", "120%"), c.map { it.value })
        assertEquals(listOf("10%", "100%"), c.map { it.allGames })
        assertEquals("p1", c[0].row)
    }

    @Test fun resetKeepsAllGames() {
        mockupGame()
        video().saveAll(mapOf(VideoKey.Aspect to "16:9"))
        model().reset(banjo)
        assertNull(video().game(banjo)); assertNull(audio().game(banjo)); assertNull(controls().game(banjo))
        assertEquals("16:9", video().all()[VideoKey.Aspect])
    }

    @Test fun copyReplacesThePartsPicked() {
        mockupGame()
        video().saveGame(tooie, mapOf(VideoKey.Aspect to "16:9", VideoKey.Resolution to "4"))
        audio().saveGame(tooie, mapOf(AudioKey.Latency to "safe"))
        model().copy(banjo, tooie, setOf(GamePart.Video))
        assertEquals(video().game(banjo), video().game(tooie))      // replaced, not mixed: no 16:9 left
        assertEquals(mapOf(AudioKey.Latency to "safe"), audio().game(tooie)) // Audio not picked: untouched
        model().copy(banjo, tooie, setOf(GamePart.Audio))
        assertEquals(mapOf(AudioKey.Volume to "60"), audio().game(tooie))
    }

    @Test fun copyingAPartWithNothingClearsIt() {
        mockupGame()
        val ed = ControlsEditor(controls(), tooie) { it }
        ed.set(0, ed.shown.players[0].copy(deadZone = 25))
        model().copy(banjo, tooie, setOf(GamePart.Controls))
        assertNull(controls().game(tooie))
    }

    @Test fun emulationRowsAndCopy() {
        emu().saveAll(mapOf(EmuKey.Overclock to "2x"))
        emu().saveGame(banjo, mapOf(EmuKey.Overclock to "normal", EmuKey.ExpansionPak to "off"))
        val c = model().summary(banjo).changes
        assertEquals(listOf(
            GameChange(GamePart.Emulation, "CPU overclock", "Normal", "2x", "Overclock"),
            GameChange(GamePart.Emulation, "Expansion Pak", "Off", "On", "ExpansionPak")), c)
        assertEquals(setOf(GamePart.Emulation), model().parts(banjo))
        model().copy(banjo, tooie, setOf(GamePart.Emulation))
        assertEquals(emu().game(banjo), emu().game(tooie))
        model().reset(banjo)
        assertNull(emu().game(banjo))
    }

    // Settings audit 2026-12-10: every Video row a game can have its own of is counted, so the page, Reset and Copy see it
    // (a game's own shader, sides or overlay used to read "Global").
    @Test fun everyGameVideoKeyIsCounted() {
        val allOnly = VideoKey.ALL_GAMES
        for (k in VideoKey.entries.filter { it !in allOnly }) {
            video().removeGame(banjo)
            video().saveGame(banjo, mapOf(k to if (k.default == "x") "y" else "x"))
            assertEquals("$k", 1, model().summary(banjo).count(GamePart.Video))
        }
    }

    /** A game's own value stays listed where Global has the same one now: it is still the game's when Global changes. */
    @Test fun ownControlsStayListedOnceGlobalIsTheSame() {
        val ed = ControlsEditor(controls(), banjo) { it }
        ed.set(0, ed.shown.players[0].copy(deadZone = 20))
        val all = controls().all()
        controls().saveAll(all.with(0, all.players[0].copy(deadZone = 20)))
        val c = model().summary(banjo).changes.single()
        assertEquals("Player 1 · Dead zone", c.name); assertEquals(c.allGames, c.value)
        assertEquals(setOf(GamePart.Controls), model().parts(banjo))
        controls().saveAll(all.with(0, all.players[0].copy(deadZone = 5)))
        assertEquals(20, controls().forGame(banjo).players[0].deadZone)
        model().reset(banjo)
        assertEquals(0, model().summary(banjo).total)
        assertEquals(5, controls().forGame(banjo).players[0].deadZone)
    }

    @Test fun ownTouchControlsStayListedOnceGlobalIsTheSame() {
        val touch = com.joeysretro.joey64.touch.TouchStore(File(File(tmp.root, "controls"), "touch"))
        touch.saveGame(banjo, touch.all().copy(opacity = 33))
        touch.saveAll(touch.all().copy(opacity = 33))
        assertEquals(1, model().summary(banjo).total)
    }

    @Test fun everyControlsRowHasItsName() {
        val p = controls().all().players[0]
        val ed = ControlsEditor(controls(), banjo) { it }
        ed.set(0, p.copy(rumbleStrength = 40, latch = setOf(com.joeysretro.joey64.controls.N64Button.Z), turbo = setOf(com.joeysretro.joey64.controls.N64Button.A)))
        assertEquals(setOf("Player 1 · Rumble strength", "Player 1 · Tap to hold", "Player 1 · Turbo"), model().summary(banjo).changes.map { it.name }.toSet())
        assertTrue(model().summary(banjo).changes.all { it.value.isNotEmpty() })
    }

    private fun globalDeadZone(n: Int) = controls().run { saveAll(all().with(0, all().players[0].copy(deadZone = n))) }
    private fun ownDeadZoneSameAsGlobal() {
        ControlsEditor(controls(), banjo) { it }.let { it.set(0, it.shown.players[0].copy(deadZone = 20)) }
        globalDeadZone(20)
    }

    /** Another row edited, a value of the game's own that Global has too stays the game's. */
    @Test fun ownControlsSurviveAnEditOfAnotherRow() {
        ownDeadZoneSameAsGlobal()
        val ed = ControlsEditor(controls(), banjo) { it }
        assertEquals(setOf("DeadZone"), ed.changed(0)); assertEquals(false, ed.rowAtBase(0, "DeadZone"))
        ed.set(0, ed.shown.players[0].copy(rumbleStrength = 40))
        ed.set(1, ed.shown.players[1].copy(deadZone = 7))
        assertEquals(setOf("DeadZone", "RumbleStrength"), ed.changed(0))
        globalDeadZone(5)
        assertEquals(20, controls().forGame(banjo).players[0].deadZone)
        // A copy takes it along.
        globalDeadZone(20); model().copy(banjo, tooie, setOf(GamePart.Controls)); globalDeadZone(5)
        assertEquals(20, controls().forGame(tooie).players[0].deadZone)
    }

    /** Use Global on such a row takes it away, for one row and for the player. */
    @Test fun ownControlsSameAsGlobalCanBeReset() {
        ownDeadZoneSameAsGlobal()
        ControlsEditor(controls(), banjo) { it }.let { it.resetRow(0, "DeadZone"); assertTrue(it.changed(0).isEmpty()); assertTrue(it.rowAtBase(0, "DeadZone")) }
        assertTrue(controls().gamesWithOwn().isEmpty())
        globalDeadZone(5); ownDeadZoneSameAsGlobal()
        ControlsEditor(controls(), banjo) { it }.resetPlayer(0)
        assertTrue(controls().gamesWithOwn().isEmpty())
    }

    @Test fun ownTouchControlsSurviveAnEditOfAnotherRow() {
        val touch = com.joeysretro.joey64.touch.TouchStore(File(File(tmp.root, "controls"), "touch"))
        val opacity = com.joeysretro.joey64.touch.TouchSettings.ROW_OPACITY
        touch.saveGame(banjo, touch.all().copy(opacity = 33)); touch.saveAll(touch.all().copy(opacity = 33))
        touch.saveGame(banjo, touch.forGame(banjo).copy(haptics = !touch.all().haptics))
        assertEquals(2, touch.changeCount(banjo))
        model().copy(banjo, tooie, setOf(GamePart.Controls))
        touch.saveAll(touch.all().copy(opacity = 60))
        assertEquals(33, touch.forGame(banjo).opacity); assertEquals(33, touch.forGame(tooie).opacity)
        touch.saveAll(touch.all().copy(opacity = 33))
        touch.saveGame(banjo, touch.forGame(banjo).rowFrom(opacity, touch.all()), setOf(opacity))
        touch.saveAll(touch.all().copy(opacity = 60))
        assertEquals(60, touch.forGame(banjo).opacity)
    }
}
