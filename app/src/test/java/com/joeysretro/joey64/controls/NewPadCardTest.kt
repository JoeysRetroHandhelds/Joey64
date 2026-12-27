package com.joeysretro.joey64.controls

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The new controller card's rows and picks (newpad3 mockup 2026-11-17). */
class NewPadCardTest {
    private val pad = DeviceChoice.Pad("desc-8bitdo", "8BitDo 64 BT")
    private val xbox = DeviceChoice.Pad("desc-xbox", "Xbox Wireless Controller")
    private val defaults = ControlsSet.defaults() // Player 1 built in, 2-4 None
    private fun card(set: ControlsSet = defaults, seen: Boolean = false, s: ConnectSettings = ConnectSettings(), p: DeviceChoice.Pad = pad) =
        NewPadCard(set, p, seen, "8BitDo 64", s)
    private fun fresh(set: ControlsSet = defaults) = set.players[0].copy(device = DeviceChoice.None)

    @Test fun settingsReloadDoesNotPlugAnAbsentPlayerBackIn() {
        val set = card().pick(2, fresh())
        assertEquals(1, NewPads.reloadedPorts(set, setOf(2)))
        assertEquals(5, NewPads.reloadedPorts(set, emptySet()))
    }

    @Test fun unplugBeforeFirstPressHasBothOwnerAndNameEvenAfterAnotherCard() {
        val first = card().pick(0, fresh())
        val both = card(first, p = xbox).pick(2, fresh())
        val owners = mutableMapOf<Int, Int>()
        val names = mutableMapOf<Int, String>()
        NewPads.trackAssigned(both, 12, pad.descriptor, pad.name, owners, names)
        NewPads.trackAssigned(both, 19, xbox.descriptor, xbox.name, owners, names)
        NewPads.trackAssigned(both, 20, "unknown", "Other", owners, names)
        assertEquals(mapOf(12 to 0, 19 to 2), owners)
        assertEquals(mapOf(12 to pad.name, 19 to xbox.name), names)
        assertEquals(0, owners.remove(12))
        assertEquals(pad.name, names.remove(12))
    }

    @Test fun aNewControllerFocusesPlayer1AndTheBuiltInControlsMove() {
        val c = card()
        assertEquals("New controller", c.title(TestWords))
        assertEquals(0, c.focus)
        assertEquals(listOf(0, 1, 2, 3), c.rows(TestWords).map { it.player })
        assertEquals(listOf("8BitDo 64 BT", "Built-in controls", "Free", "Free"), c.rows(TestWords).map { it.who })
        // Another player set: the built-in controls stay with Player 1.
        assertEquals(listOf("Built-in controls", "Free", "8BitDo 64 BT", "Free"), c.rows(TestWords, 2).map { it.who })
        assertEquals(1, c.movesTo(0))
    }

    @Test fun aRowChangedBeforeDoneCountsForTheChosenPlayer() {
        // The card opened with Move; Turn off was chosen on it before Done: the rows and the pick follow.
        val before = card()
        val now = NewPadCard(before.set, before.pad, before.seen, before.layout, ConnectSettings(builtIn = BuiltInTaken.Off), before.own)
        assertEquals(listOf("8BitDo 64 BT", "Free", "Free", "Free"), now.rows(TestWords).map { it.who })
        assertTrue(now.pick(0, fresh()).players.none { it.device == DeviceChoice.BuiltIn })
        assertEquals(before.focus, now.focus)
    }

    @Test fun turnOffLeavesTheBuiltInControlsWithNoPlayer() {
        val c = card(s = ConnectSettings(builtIn = BuiltInTaken.Off))
        assertEquals(listOf("8BitDo 64 BT", "Free", "Free", "Free"), c.rows(TestWords).map { it.who })
        assertEquals(-1, c.movesTo(0))
        val out = c.pick(0, fresh())
        assertEquals(pad, out.players[0].device)
        assertTrue(out.players.none { it.device == DeviceChoice.BuiltIn })
    }

    @Test fun pickingPlayer1MovesTheBuiltInSetupToPlayer2() {
        val builtInSetup = defaults.players[0]
        val out = card().pick(0, fresh())
        assertEquals(pad, out.players[0].device)
        assertEquals(builtInSetup, out.players[1])
        assertEquals(DeviceChoice.None, out.players[2].device)
    }

    @Test fun aSecondControllerFocusesTheNextFreePlayer() {
        val set = card().pick(0, fresh()) // P1 8BitDo, P2 built in
        val c = card(set, p = xbox)
        assertEquals(2, c.focus)
        assertEquals(listOf("8BitDo 64 BT", "Built-in controls", "Xbox Wireless Controller", "Free"), c.rows(TestWords).map { it.who })
        assertEquals(listOf("Xbox Wireless Controller", "Built-in controls", "8BitDo 64 BT", "Free"), c.rows(TestWords, 0).map { it.who })
    }

    @Test fun aControllerSeenBeforeFocusesItsLastPlayer() {
        val set = defaults.with(2, defaults.players[2].copy(device = pad))
        val c = card(set, seen = true, s = ConnectSettings(ask = AskWhen.Every))
        assertEquals("8BitDo 64 BT connected", c.title(TestWords))
        assertEquals(2, c.current)
        assertEquals(2, c.focus)
        assertEquals("8BitDo 64 BT", c.rows(TestWords)[2].who)
        assertEquals("a swap", listOf("8BitDo 64 BT", "Free", "Built-in controls", "Free"), c.rows(TestWords, 0).map { it.who })
        assertEquals("Leave it unused until it connects again.", c.notNowDetail(TestWords))
        assertEquals("Keep it as it is · asks again when it next connects", c.notNowDetail(TestWords, inGame = false))
        assertEquals(set, c.pick(2, fresh()))
    }

    @Test fun pickingAnotherPlayerSwapsTheTwoSetups() {
        val set = defaults.with(2, defaults.players[2].copy(device = pad, deadZone = 30))
        val c = card(set, seen = true)
        assertEquals(2, c.movesTo(0))
        val out = c.pick(0, fresh())
        assertEquals(pad, out.players[0].device)
        assertEquals(30, out.players[0].deadZone)
        assertEquals(DeviceChoice.BuiltIn, out.players[2].device)
    }

    @Test fun aSwapOntoTheBuiltInPlayerWithTurnOffLeavesItsOldPlayerFree() {
        val set = defaults.with(2, defaults.players[2].copy(device = pad))
        val out = card(set, seen = true, s = ConnectSettings(builtIn = BuiltInTaken.Off)).pick(0, fresh())
        assertEquals(pad, out.players[0].device)
        assertEquals(DeviceChoice.None, out.players[2].device)
    }

    @Test fun keepingItsPlayerWithTurnOffTurnsOffTheBuiltInControlsMovedEarlier() {
        val set = card().pick(0, fresh()) // Move: P1 8BitDo, P2 built in
        val out = card(set, seen = true, s = ConnectSettings(ask = AskWhen.Every, builtIn = BuiltInTaken.Off)).pick(0, fresh())
        assertEquals(set.players[0], out.players[0])
        assertTrue(out.players.none { it.device == DeviceChoice.BuiltIn })
        assertEquals(set, card(set, seen = true, s = ConnectSettings(ask = AskWhen.Every)).pick(0, fresh()))
    }

    @Test fun settingsRoundTrip() {
        val s = ConnectSettings(AskWhen.Never, BuiltInTaken.Off)
        assertEquals(s, ConnectSettings.fromJson(s.toJson()))
        assertEquals(ConnectSettings(), ConnectSettings.fromJson(org.json.JSONObject()))
        // 2026-11-26 (queue 5p): Ask every time is the default, and what a file without the row reads as.
        assertEquals(AskWhen.Every, ConnectSettings().ask)
        assertEquals(AskWhen.Every, ConnectSettings.fromJson(org.json.JSONObject()).ask)
    }

    // Player 1 plays with two N64 controllers: Player 2 can't be given one.
    private fun second(set: ControlsSet, seen: Boolean = false, s: ConnectSettings = ConnectSettings(), p: DeviceChoice.Pad = pad) =
        NewPadCard(set, p, seen, "8BitDo 64", s, second = true)

    @Test fun player2IsClosedWhilePlayer1HasTheSecondController() {
        val set = card(p = xbox).pick(0, fresh()).with(1, defaults.players[1].copy(device = DeviceChoice.None))
        val c = second(set)
        assertEquals("the next free one after it", 2, c.focus)
        val two = c.rows(TestWords).first { it.player == 1 }
        assertEquals(false, two.open)
        assertEquals("Player 1's second", two.who)
        assertEquals("Player 1 plays with both. Turn it off in Player 1 › Extras to give Player 2 a controller.", two.detail)
        assertTrue(c.rows(TestWords).filter { it.player != 1 }.all { it.open })
    }

    @Test fun whoMakesRoomSkipsPlayer2() {
        val c = second(defaults)
        assertEquals("the built-in controls", 2, c.movesTo(0))
        val out = c.pick(0, fresh())
        assertEquals(listOf(pad, DeviceChoice.None, DeviceChoice.BuiltIn, DeviceChoice.None), out.players.map { it.device })
    }

    @Test fun aControllerSavedAsPlayer2GetsAnotherAndNobodyIsPutThere() {
        val set = card(p = xbox).pick(0, fresh()).with(1, fresh().copy(device = pad))
        val c = second(set, seen = true)
        assertEquals(2, c.focus)
        val out = c.pick(0, fresh())
        assertEquals(listOf(pad, DeviceChoice.None, xbox, DeviceChoice.None), out.players.map { it.device })
        assertEquals(listOf(xbox, DeviceChoice.None, pad, DeviceChoice.None), c.pick(2, fresh()).players.map { it.device })
    }

    @Test fun whatIsSavedForPlayer2Stays() {
        val kept = fresh().copy(device = xbox)
        val out = second(defaults.with(1, kept)).pick(0, fresh())
        assertEquals(kept, out.players[1])
        assertEquals(DeviceChoice.BuiltIn, out.players[2].device)
    }

    @Test fun someoneLeftOutPlaysAgainOnTheBuiltInControls() {
        for (p in 1..3) {
            val set = defaults.with(0, fresh().copy(device = xbox)).with(p, fresh().copy(device = DeviceChoice.BuiltIn))
            assertEquals(setOf(p), NewPads.backIn(set, setOf(p), listOf(0), builtIn = true))
            assertEquals("someone else has them for now", emptySet<Int>(), NewPads.backIn(set, setOf(p), listOf(0), builtIn = false))
        }
        val gone = defaults.with(2, fresh().copy(device = pad))
        assertEquals("their controller is still away", emptySet<Int>(), NewPads.backIn(gone, setOf(2), listOf(0), builtIn = true))
        assertEquals(setOf(2), NewPads.backIn(gone, setOf(2), listOf(0, 2), builtIn = true))
    }
}
