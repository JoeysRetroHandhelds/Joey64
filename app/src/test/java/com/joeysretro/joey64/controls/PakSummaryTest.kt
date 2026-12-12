package com.joeysretro.joey64.controls

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Paks row's value and the Transfer Pak's start key (approved paksmenu mockup 2026-11-17). */
class PakSummaryTest {
    @Test fun onePakForEveryoneIsItsName() {
        assertEquals("Rumble Pak", PakSummary.label(TestWords, listOf(Pak.Rumble, null, null, null)))
        assertEquals("Controller Pak", PakSummary.label(TestWords, listOf(Pak.Controller, Pak.Controller, null, null)))
    }

    @Test fun differentPaksArePerPlayer() {
        assertEquals("P1 Rumble · P2 Transfer", PakSummary.label(TestWords, listOf(Pak.Rumble, Pak.Transfer, null, null)))
        assertEquals("P1 Rumble · P3 None", PakSummary.label(TestWords, listOf(Pak.Rumble, null, Pak.None, null)))
    }

    @Test fun noControllersIsNone() {
        assertEquals("None", PakSummary.label(TestWords, listOf(null, null, null, null)))
    }

    @Test fun transferKeyOnlyForATransferPakWithAGame() {
        val gb = GameBoyFiles.Found("content://gb/blue", "Pokemon Blue.gb")
        val sav = GameBoyFiles.Found("content://gb/blue.sav", "Pokemon Blue.sav")
        val p = ControlsSet.defaults().players[0]
        assertEquals("", PakSummary.transferKey(p.copy(pak = Pak.Rumble, gbGame = gb)))
        assertEquals("", PakSummary.transferKey(p.copy(pak = Pak.Transfer)))
        // No controller: the Transfer Pak still plugs the port in (one person, two Transfer Paks).
        assertEquals("content://gb/blue|", PakSummary.transferKey(p.copy(pak = Pak.Transfer, gbGame = gb, device = DeviceChoice.None)))
        assertEquals("content://gb/blue|", PakSummary.transferKey(p.copy(pak = Pak.Transfer, gbGame = gb)))
        assertEquals("content://gb/blue|content://gb/blue.sav", PakSummary.transferKey(p.copy(pak = Pak.Transfer, gbGame = gb, gbSave = sav)))
    }

    @Test fun pluggedWithAControllerOrATransferPakGame() {
        val gb = GameBoyFiles.Found("content://gb/blue", "Pokemon Blue.gb")
        val p = ControlsSet.defaults().players[0]
        val none = p.copy(device = DeviceChoice.None)
        org.junit.Assert.assertTrue(p.plugged)
        org.junit.Assert.assertFalse(none.plugged)
        org.junit.Assert.assertFalse(none.copy(pak = Pak.Rumble, gbGame = gb).plugged)
        org.junit.Assert.assertFalse(none.copy(pak = Pak.Transfer).plugged)
        org.junit.Assert.assertTrue(none.copy(pak = Pak.Transfer, gbGame = gb).plugged)
    }
}
