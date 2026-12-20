package com.joeysretro.joey64.controls

import com.joeysretro.joey64.TestWords
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ControlsEditorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val byPos: (PlayerSetup) -> PlayerSetup = { AutoMap.byPosition(it.device, AutoMap.FaceCodes.POSITION) }
    private val r1 = PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1)

    @Test fun firstVisitUsesSticklessMappingAndKeepsEditsOnReturn() {
        val store = ControlsStore(tmp.root)
        val pad = AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION)
        val first = ControlsSet.defaults().with(0, pad)
        store.prepareForEditing(first)
        val editor = ControlsEditor(store, null, byPos)
        assertEquals(pad.cHold, editor.shown.players[0].cHold)
        assertTrue(editor.shown.players[0].stick.usesDPad)
        editor.set(0, editor.shown.players[0].copy(cHold = r1))
        store.prepareForEditing(first)
        assertEquals(r1, ControlsEditor(store, "Game", byPos).shown.players[0].cHold)
    }

    @Test fun firstVisitFillsOnlyMissingButtonsBeforeReadingGameControls() {
        val store = ControlsStore(tmp.root)
        tmp.newFile("all.json").writeText("""{"players":[{"deadZone":25}]}""")
        val first = ControlsSet.defaults().with(0, ControlsSet.defaults().players[0].with(N64Button.A, r1))
        store.prepareForEditing(first)
        val player = ControlsEditor(store, "Game", byPos).shown.players[0]
        assertEquals(r1, player.buttons[N64Button.A])
        assertEquals(25, player.deadZone)
    }

    @Test fun allGamesEditsSaveAndResetToAutoMap() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, null, byPos)
        e.set(0, e.shown.players[0].with(N64Button.A, r1).copy(deadZone = 25))
        assertEquals(r1, store.all().players[0].buttons[N64Button.A])
        assertTrue(e.changed(0).isEmpty()) // no dots on All games
        e.resetRow(0, "A"); e.resetRow(0, "DeadZone")
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), store.all().players[0].buttons[N64Button.A])
        assertEquals(10, store.all().players[0].deadZone)
    }

    @Test fun aControllerGivenAPlayerIsSeenSoNoneStaysNone() {
        val store = ControlsStore(tmp.root)
        org.junit.Assert.assertFalse(store.padSeen("abc"))
        store.saveAll(ControlsSet.defaults().with(1, AutoMap.byPosition(DeviceChoice.Pad("abc", "8BitDo 64 BT"), AutoMap.FaceCodes.POSITION)))
        assertTrue(store.padSeen("abc"))
        // Set back to None: still seen, in a new store too (the game screen has its own).
        store.saveAll(ControlsSet.defaults())
        assertTrue(ControlsStore(tmp.root).padSeen("abc"))
        store.markPadSeen("def"); store.markPadSeen("def"); store.markPadSeen("")
        assertEquals(listOf("abc", "def"), java.io.File(tmp.root, "seen.txt").readLines())
    }

    private fun legacyController() {
        val set = ControlsSet.defaults()
        val old = set.with(1, set.players[1].copy(device = DeviceChoice.Pad("old", "Pad")))
        java.io.File(tmp.root, "all.json").writeText(old.toJson().toString())
    }

    @Test fun firstSaveAfterUpdateClearsPlayerBeforeAnyPadEvent() {
        legacyController()
        ControlsStore(tmp.root).saveAll(ControlsSet.defaults())
        val reopened = ControlsStore(tmp.root)
        assertEquals(DeviceChoice.None, reopened.all().players[1].device)
        assertTrue(reopened.padSeen("old"))
        org.junit.Assert.assertFalse(reopened.padSeen("new"))
    }

    @Test fun firstSaveAfterUpdateReplacesPadWithAnotherOfSameName() {
        legacyController()
        val set = ControlsSet.defaults()
        ControlsStore(tmp.root).saveAll(set.with(1, set.players[1].copy(device = DeviceChoice.Pad("new", "Pad"))))
        val reopened = ControlsStore(tmp.root)
        assertTrue(reopened.padSeen("old"))
        assertTrue(reopened.padSeen("new"))
        assertEquals(listOf("old", "new"), java.io.File(tmp.root, "seen.txt").readLines())
    }

    @Test fun anUpdateFromBeforeSeenTxtCountsGlobalsControllersAsSeen() {
        // 0.2.5 had no seen.txt: Global with an 8BitDo on Player 1, then the update (release audit 2026-11-22).
        ControlsStore(tmp.root).saveAll(ControlsSet.defaults().with(0, AutoMap.byPosition(DeviceChoice.Pad("pad1", "8BitDo"), AutoMap.FaceCodes.POSITION)))
        java.io.File(tmp.root, "seen.txt").delete()
        val store = ControlsStore(tmp.root)
        assertTrue(store.padSeen("pad1"))
        org.junit.Assert.assertFalse(store.padSeen("other"))
        assertEquals(listOf("pad1"), java.io.File(tmp.root, "seen.txt").readLines())
    }

    @Test fun aGamesFirstChangeCopiesAllGamesAndDotsTheRow() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, "Mario Kart 64 (USA)", byPos)
        assertNull(store.game("Mario Kart 64 (USA)"))
        assertEquals(store.all(), e.shown)
        e.set(0, e.shown.players[0].with(N64Button.Z, r1))
        assertEquals(setOf("Z"), e.changed(0))
        assertEquals(1, e.changeCount("Mario Kart 64 (USA)"))
        assertEquals(r1, store.forGame("Mario Kart 64 (USA)").players[0].buttons[N64Button.Z])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2), store.all().players[0].buttons[N64Button.Z])
        // Use All games
        e.resetRow(0, "Z")
        assertTrue(e.changed(0).isEmpty())
        e.removeGame("Mario Kart 64 (USA)")
        assertTrue(store.gamesWithOwn().isEmpty())
    }

    @Test fun resetPlayerPutsEveryRowBackAndKeepsTheController() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, null, byPos)
        val before = e.shown.players[0]
        e.set(0, before.with(N64Button.A, r1).copy(deadZone = 25, stick = StickSource.DPad))
        e.setHotkeys(e.hotkeys.copy(button = KeyEvent.KEYCODE_BUTTON_THUMBL))
        e.resetPlayer(0)
        val after = store.all().players[0]
        assertEquals(byPos(before).copy(device = before.device), after)
        assertEquals(before.device, after.device)
        assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, store.hotkeys().button) // hotkeys aren't a player's
    }

    @Test fun resetPlayerOnAGameUsesAllGamesAndDropsTheFileWhenNothingIsLeft() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, "g", byPos)
        e.set(0, e.shown.players[0].with(N64Button.Z, r1))
        e.set(1, e.shown.players[1].copy(deadZone = 25))
        e.resetPlayer(0)
        assertTrue(e.changed(0).isEmpty())
        assertEquals(setOf("DeadZone"), e.changed(1))
        assertEquals(listOf("g"), store.gamesWithOwn())
        e.resetPlayer(1)
        assertTrue(store.gamesWithOwn().isEmpty())
    }

    @Test fun pickingAnotherPlayersControllerSwapsTheTwo() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, null, byPos)
        val pad = DeviceChoice.Pad("d", "8BitDo 64")
        e.setDevice(1, pad, AutoMap.byPosition(pad, AutoMap.FaceCodes.POSITION).with(N64Button.A, r1))
        assertEquals(pad, e.shown.players[1].device)
        e.setDevice(0, pad)
        assertEquals(pad, e.shown.players[0].device)
        assertEquals(r1, e.shown.players[0].buttons[N64Button.A]) // its setup came with it
        assertEquals(DeviceChoice.BuiltIn, e.shown.players[1].device)
    }

    @Test fun aGamesControllerIsAlwaysAllGames() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, "g", byPos)
        e.set(0, e.shown.players[0].copy(deadZone = 0))
        e.setDevice(1, DeviceChoice.Pad("p", "Pad"))
        assertEquals(DeviceChoice.Pad("p", "Pad"), store.all().players[1].device)
        assertEquals(DeviceChoice.Pad("p", "Pad"), e.shown.players[1].device)
        assertEquals(0, store.forGame("g").players[0].deadZone)
    }

    @Test fun groupsClearAndResetTogether() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, null, byPos)
        e.set(0, N64Button.C.fold(e.shown.players[0]) { s, b -> s.with(b, null) })
        assertEquals(InputNames.notSet(TestWords), InputNames.group(TestWords, e.shown.players[0], N64Button.C))
        e.resetGroup(0, N64Button.C)
        assertEquals("Right stick", InputNames.group(TestWords, e.shown.players[0], N64Button.C))
    }

    @Test fun hotkeysAreKept() {
        val store = ControlsStore(tmp.root)
        val e = ControlsEditor(store, null, byPos)
        e.setHotkeys(e.hotkeys.copy(button = KeyEvent.KEYCODE_BUTTON_THUMBL))
        assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, ControlsEditor(store, "x", byPos).hotkeys.button)
    }
}
