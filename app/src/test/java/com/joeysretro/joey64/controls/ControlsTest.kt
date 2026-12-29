package com.joeysretro.joey64.controls

import com.joeysretro.joey64.TestWords
import android.view.KeyEvent
import android.view.MotionEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ControlsTest {
    @Test fun hdrIsUnboundUntilAssigned() {
        val action = HotkeyAction.HdrToggle
        assertNull(Hotkeys().keys[action])
        val mapped = Hotkeys().withKey(action, android.view.KeyEvent.KEYCODE_BUTTON_Y)
        assertEquals(action, mapped.actionFor(android.view.KeyEvent.KEYCODE_BUTTON_Y, false))
        assertNull(mapped.actionFor(android.view.KeyEvent.KEYCODE_BUTTON_Y, true))
    }

    @get:Rule val tmp = TemporaryFolder()

    private val allKeys: (IntArray) -> BooleanArray = { BooleanArray(it.size) { true } }
    private fun only(vararg codes: Int): (IntArray) -> BooleanArray = { q -> BooleanArray(q.size) { q[it] in codes } }

    @Test fun defaultsArePlayerOneOnTheBuiltInControlsByPosition() {
        val d = ControlsSet.defaults()
        assertEquals(DeviceChoice.BuiltIn, d.players[0].device)
        for (i in 1..3) assertEquals(DeviceChoice.None, d.players[i].device)
        val p = d.players[0]
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), p.buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_X), p.buttons[N64Button.B])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2), p.buttons[N64Button.Z])
        assertEquals("Right stick", InputNames.group(TestWords, p, N64Button.C))
        assertEquals("D-pad", InputNames.group(TestWords, p, N64Button.DPAD))
        assertEquals(StickSource.LeftStick, p.stick)
        assertEquals(10, p.deadZone)
        assertEquals(Pak.Auto, p.pak)
    }

    @Test fun nintendoLabelPadsPutAOnTheBottomButton() {
        val p = AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.NINTENDO_LABELS)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), p.buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y), p.buttons[N64Button.B])
    }

    @Test fun aSetSurvivesJsonWithClearedRowsAndPadDevices() {
        val s = ControlsSet.defaults()
            .with(0, ControlsSet.defaults().players[0].with(N64Button.Z, null).copy(deadZone = 5, pak = Pak.Rumble, stick = StickSource.DPad))
            .with(1, ControlsSet.defaults().players[1].copy(device = DeviceChoice.Pad("abc", "8BitDo 64")))
        val back = ControlsSet.fromJson(JSONObject(s.toJson().toString()))
        assertEquals(s, back)
        assertNull(back.players[0].buttons[N64Button.Z])
    }

    @Test fun aDamagedOrPartialFileFallsBackPerField() {
        val o = JSONObject("""{"players":[{"deadZone":99,"stick":"nope","buttons":{"A":"k99"}}]}""")
        val s = ControlsSet.fromJson(o)
        assertEquals(50, s.players[0].deadZone)
        assertEquals(StickSource.LeftStick, s.players[0].stick)
        assertEquals(PadInput.Key(99), s.players[0].buttons[N64Button.A])
        assertEquals(ControlsSet.defaults().players[0].buttons[N64Button.B], s.players[0].buttons[N64Button.B])
        assertEquals(ControlsSet.defaults().players[1], s.players[1])
    }

    @Test fun padInputsEncodeBothWays() {
        for (i in listOf(PadInput.Key(96), PadInput.Axis(MotionEvent.AXIS_RZ, false), PadInput.Axis(MotionEvent.AXIS_Z, true)))
            assertEquals(i, PadInput.decode(i.encode()))
        assertNull(PadInput.decode(""))
        assertNull(PadInput.decode("q1"))
    }

    @Test fun theStoreKeepsAllGamesGamesAndHotkeys() {
        val store = ControlsStore(tmp.root)
        assertEquals(ControlsSet.defaults(), store.all())
        val pad = DeviceChoice.Pad("d1", "Pad")
        store.saveAll(ControlsSet.defaults().with(1, ControlsSet.defaults().players[1].copy(device = pad)))
        val game = ControlsSet.defaults().with(0, ControlsSet.defaults().players[0].copy(deadZone = 3, device = DeviceChoice.None))
        store.saveGame("Mario Kart 64 (USA)", game)
        assertEquals(listOf("Mario Kart 64 (USA)"), store.gamesWithOwn())
        val f = store.forGame("Mario Kart 64 (USA)")
        assertEquals(3, f.players[0].deadZone)
        // Which controller each player has is always All games'.
        assertEquals(DeviceChoice.BuiltIn, f.players[0].device)
        assertEquals(pad, f.players[1].device)
        assertEquals(store.all(), store.forGame("Another game"))
        store.removeGame("Mario Kart 64 (USA)")
        assertTrue(store.gamesWithOwn().isEmpty())

        val h = Hotkeys().withButton(KeyEvent.KEYCODE_BUTTON_THUMBL).withKey(HotkeyAction.Quit, null)
        store.saveHotkeys(h)
        assertEquals(h, store.hotkeys())
        assertNull(store.hotkeys().actionFor(KeyEvent.KEYCODE_BUTTON_B, alone = false))
        assertEquals(HotkeyAction.Save, store.hotkeys().actionFor(KeyEvent.KEYCODE_BUTTON_R1, alone = false))
        assertEquals(HotkeyAction.FastForward, store.hotkeys().actionFor(KeyEvent.KEYCODE_BUTTON_R2, alone = false))
        assertNull(store.hotkeys().actionFor(KeyEvent.KEYCODE_BUTTON_THUMBR, alone = true))
    }

    @Test fun oldFilesMoveToTheNewDefaultsButKeepPickedButtons() {

        // Before version 3 every default was saved: R3 alone fast-forward, Start reset, B quit.
        val old = Hotkeys.fromJson(JSONObject("""{"button":109,"keys":{"FastForward":${KeyEvent.KEYCODE_BUTTON_THUMBR},"Reset":${KeyEvent.KEYCODE_BUTTON_START},"Quit":${KeyEvent.KEYCODE_BUTTON_B},"Save":${KeyEvent.KEYCODE_BUTTON_L2}}}"""))
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, old.keys[HotkeyAction.FastForward])
        assertNull(old.keys[HotkeyAction.Reset])
        assertEquals(KeyEvent.KEYCODE_BUTTON_START, old.keys[HotkeyAction.Quit])
        assertEquals(KeyEvent.KEYCODE_BUTTON_L2, old.keys[HotkeyAction.Save]) // picked by the user: kept
        // A version 2 file (fast-forward cleared) gets R2 too.
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, Hotkeys.fromJson(JSONObject("""{"version":2,"button":109,"keys":{"FastForward":-1}}""")).keys[HotkeyAction.FastForward])
        // From version 3 on, what's saved is what the user chose, cleared ones included.
        val mine = Hotkeys().copy(keys = Hotkeys().keys + (HotkeyAction.FastForward to null) + (HotkeyAction.Reset to KeyEvent.KEYCODE_BUTTON_START))
        assertEquals(mine, Hotkeys.fromJson(mine.toJson()))
    }

    @Test fun theNewHotkeysHaveTheirDefaultsAndOnItsOwnIsSaved() {
        val d = Hotkeys()
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, d.keys[HotkeyAction.VolumeUp])
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, d.keys[HotkeyAction.VolumeDown])
        for (a in listOf(HotkeyAction.Mute, HotkeyAction.Pause, HotkeyAction.Achievements, HotkeyAction.UpscaleUp, HotkeyAction.UpscaleDown))
            assertNull(a.name, d.keys[a])
        assertEquals(setOf(HotkeyAction.PauseMenu, HotkeyAction.FastForwardHold), d.alone)
        // Mute on L2 on its own.
        val m = d.withKey(HotkeyAction.Mute, KeyEvent.KEYCODE_BUTTON_L2).withAlone(HotkeyAction.Mute, true)
        assertEquals(HotkeyAction.Mute, m.actionFor(KeyEvent.KEYCODE_BUTTON_L2, alone = true))
        assertNull(m.actionFor(KeyEvent.KEYCODE_BUTTON_L2, alone = false))
        assertEquals(m, Hotkeys.fromJson(m.toJson()))
        // The pause menu with the hotkey button: Select + Back.
        val pm = d.withAlone(HotkeyAction.PauseMenu, false)
        assertEquals(HotkeyAction.PauseMenu, pm.actionFor(KeyEvent.KEYCODE_BACK, alone = false))
        assertNull(pm.actionFor(KeyEvent.KEYCODE_BACK, alone = true))
        assertEquals(pm, Hotkeys.fromJson(pm.toJson()))
    }

    /** 2026-11-13: Screenshot and the GameShark button aren't mapped by default; older files lose those old defaults. */
    @Test fun screenshotAndGameSharkAreNotSetByDefault() {
        val y = KeyEvent.KEYCODE_BUTTON_Y
        val l3 = KeyEvent.KEYCODE_BUTTON_THUMBL
        assertNull(Hotkeys().keys[HotkeyAction.Screenshot])
        assertNull(Hotkeys().keys[HotkeyAction.GameShark])
        // A version 4 file saved every default: Y and L3 go.
        val v4 = Hotkeys.fromJson(JSONObject("""{"version":4,"button":109,"keys":{"Screenshot":$y,"GameShark":$l3,"Stats":${KeyEvent.KEYCODE_BUTTON_X}}}"""))
        assertNull(v4.keys[HotkeyAction.Screenshot])
        assertNull(v4.keys[HotkeyAction.GameShark])
        assertEquals(KeyEvent.KEYCODE_BUTTON_X, v4.keys[HotkeyAction.Stats])
        // Another button picked for them stays, and so does a pick on its own (no hotkey button).
        val picked = Hotkeys.fromJson(JSONObject("""{"version":4,"button":109,"keys":{"Screenshot":${KeyEvent.KEYCODE_BUTTON_R1},"GameShark":$l3},"alone":["PauseMenu","GameShark"]}"""))
        assertEquals(KeyEvent.KEYCODE_BUTTON_R1, picked.keys[HotkeyAction.Screenshot])
        assertEquals(l3, picked.keys[HotkeyAction.GameShark])
        // From version 5 on, Y or L3 saved for them is the user's own pick.
        val mine = Hotkeys().withKey(HotkeyAction.Screenshot, y).withKey(HotkeyAction.GameShark, l3)
        assertEquals(mine, Hotkeys.fromJson(mine.toJson()))
    }

    /** 2026-11-12: the newest pick wins; a hotkey never sits on the hotkey button's own key ("L3 + L3"). */
    @Test fun theHotkeyButtonAndAHotkeyNeverShareAKey() {
        val l3 = KeyEvent.KEYCODE_BUTTON_THUMBL
        val gs = Hotkeys().withKey(HotkeyAction.GameShark, l3)
        assertEquals(l3, gs.keys[HotkeyAction.GameShark])
        val b = gs.withButton(l3)
        assertEquals(l3, b.button)
        assertEquals(null, b.keys[HotkeyAction.GameShark])
        // The other way round: the button's key is refused for a hotkey.
        assertEquals(b, b.withKey(HotkeyAction.Save, l3))
        // A file saved with the clash loads with that hotkey Not set.
        val clash = Hotkeys.fromJson(gs.toJson().put("button", l3))
        assertEquals(null, clash.keys[HotkeyAction.GameShark])
    }

    @Test fun pickingATakenButtonTakesItFromTheOtherHotkey() {
        val h = Hotkeys().withKey(HotkeyAction.Pause, KeyEvent.KEYCODE_BUTTON_Y)
        assertEquals(KeyEvent.KEYCODE_BUTTON_Y, h.keys[HotkeyAction.Pause])
        assertNull(h.keys[HotkeyAction.Screenshot])
        assertEquals(HotkeyAction.Pause, h.actionFor(KeyEvent.KEYCODE_BUTTON_Y, alone = false))
        // Back on its own is the pause menu's; Select + Back is a different press, so both keep it.
        val b = Hotkeys().withKey(HotkeyAction.Mute, KeyEvent.KEYCODE_BACK)
        assertEquals(KeyEvent.KEYCODE_BACK, b.keys[HotkeyAction.PauseMenu])
        assertEquals(KeyEvent.KEYCODE_BACK, b.keys[HotkeyAction.Mute])
        // Turning Mute's "Needs the hotkey button" off makes it Back on its own: the pause menu loses Back.
        val c = b.withAlone(HotkeyAction.Mute, true)
        assertEquals(KeyEvent.KEYCODE_BACK, c.keys[HotkeyAction.Mute])
        assertNull(c.keys[HotkeyAction.PauseMenu])
        // Clearing takes nothing from anyone.
        assertEquals(Hotkeys().keys - HotkeyAction.Save, Hotkeys().withKey(HotkeyAction.Save, null).keys - HotkeyAction.Save)
    }

    @Test fun aVersion3FileGetsTheNewHotkeysWhereTheirButtonIsFree() {
        // The user had put Load state on Select + Up; Volume down's Down is free.
        val v3 = Hotkeys.fromJson(JSONObject("""{"version":3,"button":109,"keys":{"Load":${KeyEvent.KEYCODE_DPAD_UP},"Quit":${KeyEvent.KEYCODE_BUTTON_B}}}"""))
        assertNull(v3.keys[HotkeyAction.VolumeUp])
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, v3.keys[HotkeyAction.VolumeDown])
        assertEquals(KeyEvent.KEYCODE_BUTTON_B, v3.keys[HotkeyAction.Quit]) // picked in version 3: kept, not moved
        assertEquals(setOf(HotkeyAction.PauseMenu, HotkeyAction.FastForwardHold), v3.alone)
    }

    @Test fun slowMotionAndRewindDefaultsAndSettings() {
        // Mockup 2026-11-08: Slow motion not set, Rewind hotkey button + L2, recording Off, 1 min, every 2 frames.
        val d = Hotkeys()
        assertNull(d.keys[HotkeyAction.SlowMotion])
        assertEquals(KeyEvent.KEYCODE_BUTTON_L2, d.keys[HotkeyAction.Rewind])
        assertFalse(d.isAlone(HotkeyAction.Rewind))
        assertEquals(SlowMode.Toggle, d.slowMode)
        assertEquals(50, d.slowSpeed)
        assertFalse(d.rewindOn)
        assertEquals(60, d.rewindSeconds)
        assertEquals(2, d.rewindEvery)
        val h = d.copy(slowMode = SlowMode.Hold, slowSpeed = 30, rewindOn = true, rewindSeconds = 120, rewindEvery = 4)
        assertEquals(h, Hotkeys.fromJson(h.toJson()))
        // Odd values in the file fall back to the defaults.
        val odd = Hotkeys.fromJson(JSONObject("""{"version":4,"slowSpeed":95,"rewindSeconds":45,"rewindEvery":3}"""))
        assertEquals(50, odd.slowSpeed); assertEquals(60, odd.rewindSeconds); assertEquals(2, odd.rewindEvery)
        // A version 4 file gets Rewind on Select + L2, unless the user already gave L2 to a hotkey.
        assertEquals(KeyEvent.KEYCODE_BUTTON_L2, Hotkeys.fromJson(JSONObject("""{"version":4,"button":109,"keys":{"Save":103}}""")).keys[HotkeyAction.Rewind])
        assertNull(Hotkeys.fromJson(JSONObject("""{"version":4,"button":109,"keys":{"Mute":${KeyEvent.KEYCODE_BUTTON_L2}}}""")).keys[HotkeyAction.Rewind])
        // The popup's memory line: 1 min at every 2 frames is about 141 MB (80 KB a moment).
        assertEquals(141, Hotkeys.rewindMb(60, 2))
        assertEquals("1 min", Hotkeys.rewindSecondsLabel(TestWords, 60)); assertEquals("30 s", Hotkeys.rewindSecondsLabel(TestWords, 30))
        assertEquals("Every frame", Hotkeys.rewindEveryLabel(TestWords, 1)); assertEquals("Every 2 frames", Hotkeys.rewindEveryLabel(TestWords, 2))
    }

    @Test fun fastForwardAndQuitSettingsAreKept() {
        val h = Hotkeys().copy(ffMode = FastForwardMode.Adaptive, ffSpeed = 250, quitTo = QuitTo.Exit)
        assertEquals(h, Hotkeys.fromJson(h.toJson()))
        assertTrue(h.ffAdaptive) // Select + R2: a trigger
        assertFalse(h.copy(keys = h.keys + (HotkeyAction.FastForward to KeyEvent.KEYCODE_BUTTON_Y)).ffAdaptive)
        // An odd speed in the file falls back to the default.
        assertEquals(Hotkeys.FF_SPEED_DEFAULT, Hotkeys.fromJson(JSONObject("""{"version":3,"ffSpeed":433}""")).ffSpeed)
        // Typed speeds between the listed ones stay.
        for (n in Hotkeys.FF_RANGE) assertEquals(n, Hotkeys.fromJson(Hotkeys().copy(ffSpeed = n).toJson()).ffSpeed)
        for (n in Hotkeys.SLOW_RANGE) assertEquals(n, Hotkeys.fromJson(Hotkeys().copy(slowSpeed = n).toJson()).slowSpeed)
        assertEquals("210%", Hotkeys.ffSpeedLabel(TestWords, 210))
        assertEquals(100, Hotkeys.adaptiveSpeed(0.05f, 400))
        assertEquals(400, Hotkeys.adaptiveSpeed(1f, 400))
        assertEquals(175, Hotkeys.adaptiveSpeed(0.525f, 250))
    }

    @Test fun fastForwardNoLimit() {
        assertEquals(Hotkeys.FF_NO_LIMIT, Hotkeys.FF_SPEEDS.last()); assertEquals(400, Hotkeys.FF_SPEEDS[Hotkeys.FF_SPEEDS.size - 2])
        assertEquals(400, Hotkeys().ffSpeed)
        val h = Hotkeys().copy(ffSpeed = Hotkeys.FF_NO_LIMIT)
        assertEquals(h, Hotkeys.fromJson(h.toJson()))
        assertEquals("No limit", Hotkeys.ffSpeedLabel(TestWords, h.ffSpeed)); assertEquals("400%", Hotkeys.ffSpeedLabel(TestWords, 400))
        // Adaptive: a light press a little faster, a full one no limit.
        assertEquals(100, Hotkeys.adaptiveSpeed(0f, Hotkeys.FF_NO_LIMIT))
        assertEquals(280, Hotkeys.adaptiveSpeed(0.61f, Hotkeys.FF_NO_LIMIT))
        assertEquals(Hotkeys.FF_NO_LIMIT, Hotkeys.adaptiveSpeed(1f, Hotkeys.FF_NO_LIMIT))
    }

    @Test fun holdToFastForwardIsNotSetAndOnItsOwn() {
        val a = HotkeyAction.FastForwardHold
        assertNull(Hotkeys().keys[a]); assertTrue(Hotkeys().isAlone(a))
        // A file from before it: not set, on its own, everything else as it was.
        val old = Hotkeys.fromJson(JSONObject("""{"version":5,"button":109,"keys":{"FastForward":${KeyEvent.KEYCODE_BUTTON_R2}},"alone":["Save"]}"""))
        assertNull(old.keys[a]); assertTrue(old.isAlone(a)); assertTrue(old.isAlone(HotkeyAction.Save))
        assertEquals(HotkeyAction.FastForward, old.actionFor(KeyEvent.KEYCODE_BUTTON_R2, alone = false))
        // R2 on its own beside Select + R2: two different presses, both kept.
        val r2 = old.withKey(a, KeyEvent.KEYCODE_BUTTON_R2)
        assertEquals(KeyEvent.KEYCODE_BUTTON_R2, r2.keys[HotkeyAction.FastForward]); assertEquals(a, r2.actionFor(KeyEvent.KEYCODE_BUTTON_R2, alone = true))
        val withHotkey = r2.withAlone(a, false)
        assertFalse(Hotkeys.fromJson(withHotkey.toJson()).isAlone(a)) // the user's choice is kept
    }

    @Test fun unsafeSaveNamesBecomeFileNames() {
        assertEquals("a_b_c", ControlsStore.safe("a/b:c"))
    }

    @Test fun differencesMarkTheChangedRows() {
        val a = ControlsSet.defaults().players[0]
        val b = a.with(N64Button.A, PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1)).copy(deadZone = 5)
        assertEquals(setOf("A", "DeadZone"), b.differences(a))
    }

    // ---- Auto map ----

    @Test fun theSwitchOnlineN64HasTwoLayoutsPickedByAxisRx() {
        val generic = AutoMap.layoutsFor(0x057e, 0x2019, "N64 Controller", allKeys, hasRx = true)
        assertEquals(1, generic.size)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), generic[0].buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_C), generic[0].buttons[N64Button.CUp])
        val driver = AutoMap.layoutsFor(0x057e, 0x2019, "N64 Controller", allKeys, hasRx = false)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), driver[0].buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_SELECT), driver[0].buttons[N64Button.CUp])
    }

    @Test fun the8BitDo64HasItsCButtonsOnTheRightStick() {
        val l = AutoMap.layoutsFor(0x2dc8, 0x3019, "8BitDo 64", allKeys, hasRx = false).single()
        val s = AutoMap.fromLayout(DeviceChoice.Pad("x", "8BitDo 64"), l)
        assertEquals("Right stick", InputNames.group(TestWords, s, N64Button.C))
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2), s.buttons[N64Button.Z])
        // The D-pad isn't in the table: it keeps the position rule's.
        assertEquals("D-pad", InputNames.group(TestWords, s, N64Button.DPAD))
    }

    @Test fun aSwitchProAynPassesOnGoesByLetter() {
        // Thor 2026-12-10: printed A sends BUTTON_A, printed B BUTTON_B; A = N64 A, B = N64 B.
        val l = AutoMap.layoutsFor(0x2020, 0x0111, "Nintendo Switch Pro Controller", allKeys, hasRx = true).single()
        val s = AutoMap.fromLayout(DeviceChoice.Pad("x", "Nintendo Switch Pro Controller"), l)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), s.buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), s.buttons[N64Button.B])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2), s.buttons[N64Button.Z])
        assertEquals("Right stick", InputNames.group(TestWords, s, N64Button.C))
        // Only when passed on: the AYN pad itself, and the name under another ID, aren't this row.
        assertTrue(AutoMap.layoutsFor(0x2020, 0x0111, "Odin Controller", allKeys, hasRx = true).isEmpty())
        assertTrue(AutoMap.layoutsFor(0x1234, 0x5678, "Nintendo Switch Pro Controller", allKeys, hasRx = true).isEmpty())
    }

    @Test fun aPadRetroidPassesOnIsKnownByItsName() {
        // Duo 2026-11-17: the 8BitDo 64 over Bluetooth reaches apps as 2022:3001, the Retroid pad's own ID.
        val l = AutoMap.layoutsFor(0x2022, 0x3001, "8BitDo 64 BT", allKeys, hasRx = false).single()
        val s = AutoMap.fromLayout(DeviceChoice.Pad("x", "8BitDo 64 BT"), l)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), s.buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), s.buttons[N64Button.B])
        assertEquals("Right stick", InputNames.group(TestWords, s, N64Button.C))
        assertTrue(AutoMap.retroidPassThrough(0x2022, 0x3001, "8BitDo 64 BT"))
        // The handheld's own pad, in both toggle positions, and its mouse, stay the handheld's.
        assertFalse(AutoMap.retroidPassThrough(0x2022, 0x3001, "Retroid Pocket Controller"))
        assertFalse(AutoMap.retroidPassThrough(0x2022, 0x3001, "X-Box Controller"))
        assertTrue(AutoMap.layoutsFor(0x2022, 0x3001, "Retroid Pocket Controller", allKeys, hasRx = false).isEmpty())
    }

    @Test fun aPadAynPassesOnIsKnownByItsName() {
        // Odin 3 Portal 2026-11-26: the 8BitDo 64 over Bluetooth reaches apps as 2020:0111, the Odin pad's own ID.
        val l = AutoMap.layoutsFor(0x2020, 0x0111, "8BitDo 64 BT", allKeys, hasRx = false).single()
        assertEquals("8BitDo 64", l.name)
        assertTrue(AutoMap.aynPassThrough(0x2020, 0x0111, "8BitDo 64 BT"))
        assertTrue(AutoMap.passedOn(0x2020, 0x0111, "8BitDo 64 BT"))
        // The handheld's own pad in both toggle positions stays the handheld's.
        assertFalse(AutoMap.passedOn(0x2020, 0x0111, "Odin Controller"))
        assertFalse(AutoMap.passedOn(0x2020, 0x0112, "Xbox Wireless Controller"))
        // A paired Xbox pad passed on in the Odin position's ID is not the handheld's (audit 0.2.9).
        assertTrue(AutoMap.passedOn(0x2020, 0x0111, "Xbox Wireless Controller"))
        assertTrue(AutoMap.layoutsFor(0x2020, 0x0111, "Odin Controller", allKeys, hasRx = false).isEmpty())
    }

    @Test fun passedOnPadsAreKnownByTheNamesTheyReport() {
        fun rowOf(name: String, rx: Boolean = false) = AutoMap.layoutsFor(0x2022, 0x3001, name, allKeys, hasRx = rx).map { it.name }.distinct()
        // Names from RetroArch's Linux / SDL profiles; USB names come padded with spaces.
        assertEquals(listOf("Switch Online N64"), rowOf("N64 Controller", rx = true))
        assertEquals(listOf("Switch Online N64"), rowOf("Nintendo N64 Controller"))
        assertEquals(listOf("8BitDo 64"), rowOf("8BitDo 64 Bluetooth Controller"))
        assertEquals(listOf("8BitDo 64"), rowOf("8BitDo 8BitDo 64 Bluetooth Controller"))
        assertEquals(listOf("Retro-Bit x 8BitDo RB8-64"), rowOf("8Bitdo N64 GamePad"))
        assertEquals(listOf("Retro-Bit x 8BitDo RB8-64"), rowOf("8Bitdo N64         8Bitdo N64     "))
        assertEquals(listOf("8BitDo N64 Mod Kit"), rowOf("8BitDo N64 Modkit"))
        assertEquals(listOf("Hyperkin N64 adapter"), rowOf("Hyperkin Adapter"))
        assertEquals(listOf("Mayflash N64 adapter"), rowOf("MAYFLASH N64 USB Adapter MF103"))
        assertTrue(rowOf("Retrolink Nintento 64 Classic USB").contains("Retrolink N64 USB"))
        assertEquals(listOf("raphnet GC/N64 to USB"), rowOf("raphnet technologies Dual GC/N64 to USB v3.6"))
        assertEquals(listOf("Bliss-Box 4-Play"), rowOf("Bliss-Box 4-Play N64"))
        assertEquals(listOf("retroUSB N64 RetroPort"), rowOf("Brain Actuated Technologies N64 RetroPort"))
        // A name only starts a match at a word's end ("8BitDo 640" isn't the 8BitDo 64), and names other pads share
        // aren't matched (those adapters are known by ID only).
        assertTrue(rowOf("8BitDo 640").isEmpty())
        assertTrue(rowOf("HuiJia  USB GamePad").isEmpty())
        assertTrue(rowOf("PC Game Controller       ").isEmpty())
        assertTrue(rowOf("Generic   USB  Joystick  ").isEmpty())
        // Names count only for a passed-on pad: elsewhere the ID decides.
        assertTrue(AutoMap.layoutsFor(0x1234, 0x5678, "8BitDo 64 BT", allKeys, hasRx = false).isEmpty())
    }

    @Test fun linuxNumberedRowsResolveToTheNumberingThePadHas() {
        // A joystick-numbered pad (BUTTON_1..): Retrolink's A is Linux button 6, KEYCODE_BUTTON_7.
        val joy = AutoMap.layoutsFor(0x0079, 0x0006, "Generic   USB  Joystick", only(*(188..203).toList().toIntArray()), hasRx = false)
        assertEquals(2, joy.size)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_7), joy[0].buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_6), joy[1].buttons[N64Button.A])
        // retroUSB's RetroPort numbers like a gamepad: SDL's Android entry has its A on R1.
        val rp = AutoMap.layoutsFor(0x1234, 0x0004, "N64 RetroPort",
            only(96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 108, 109, 110, 106, 107), hasRx = false)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1), rp[0].buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_START), rp[0].buttons[N64Button.CUp])
    }

    @Test fun onePressPicksBetweenLayoutsSharingAnId() {
        val joy = AutoMap.layoutsFor(0x0079, 0x0006, "x", only(*(188..203).toList().toIntArray()), hasRx = false)
        assertEquals("Retrolink N64 USB", AutoMap.pickByPress(joy, KeyEvent.KEYCODE_BUTTON_7)?.name)
        assertEquals("N64-style USB pad", AutoMap.pickByPress(joy, KeyEvent.KEYCODE_BUTTON_6)?.name)
        assertNull(AutoMap.pickByPress(joy, KeyEvent.KEYCODE_BUTTON_1))
        val mf = AutoMap.layoutsFor(0x2f24, 0x00f5, "MAYFLASH N64 USB Adapter MF103", allKeys, hasRx = false)
        assertEquals(2, mf.size)
    }

    @Test fun unknownPadsGetNoLayoutAndBrawlerIsKnownByName() {
        assertTrue(AutoMap.layoutsFor(0x045e, 0x028e, "Xbox 360 Controller", allKeys, false).isEmpty())
        val b = AutoMap.layoutsFor(0x045e, 0x028e, "Retro Fighters Brawler64", allKeys, false).single()
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_THUMBR), b.buttons[N64Button.CUp])
    }

    // ---- In game ----

    @Test fun keysHatsAndTriggersPressTheirN64Buttons() {
        val p = PlayerInput(ControlsSet.defaults().players[0])
        p.key(KeyEvent.KEYCODE_BUTTON_A, true)
        assertEquals(1 shl N64Button.A.retroBit, p.buttons())
        p.key(KeyEvent.KEYCODE_BUTTON_A, false)
        p.setHat(0f, -1f)
        assertEquals(1 shl N64Button.DUp.retroBit, p.buttons())
        p.setHat(0f, 0f)
        p.setTriggers(1f, 0f)
        assertEquals(1 shl N64Button.Z.retroBit, p.buttons())
        p.setTriggers(0f, 0f)
        p.setAxes(0f, 0f, 0.9f, -0.9f)
        assertEquals((1 shl N64Button.CRight.retroBit) or (1 shl N64Button.CUp.retroBit), p.buttons())
        assertTrue(p.uses(KeyEvent.KEYCODE_BUTTON_A))
        assertFalse(p.uses(KeyEvent.KEYCODE_BUTTON_THUMBL))
        p.release()
        assertEquals(0, p.buttons())
    }

    @Test fun aClearedButtonPressesNothingAndARemapMovesIt() {
        val s = ControlsSet.defaults().players[0].with(N64Button.A, null).with(N64Button.Z, PadInput.Key(KeyEvent.KEYCODE_BUTTON_A))
        val p = PlayerInput(s)
        p.key(KeyEvent.KEYCODE_BUTTON_A, true)
        assertEquals(1 shl N64Button.Z.retroBit, p.buttons())
    }

    @Test fun theDeadZoneIsRoundAndKeepsFullReach() {
        assertEquals(0f to 0f, PlayerInput.deadZone(0.05f, 0.05f, 10))
        val (x, _) = PlayerInput.deadZone(1f, 0f, 10)
        assertEquals(1f, x, 1e-5f)
        val (h, _) = PlayerInput.deadZone(0.55f, 0f, 10)
        assertEquals(0.5f, h, 1e-5f)
    }

    @Test fun theStickOnTheDpadIsDigitalFullTilt() {
        val p = PlayerInput(ControlsSet.defaults().players[0].copy(stick = StickSource.DPad))
        assertTrue(p.uses(KeyEvent.KEYCODE_DPAD_LEFT))
        p.key(KeyEvent.KEYCODE_DPAD_LEFT, true)
        assertEquals(-1f to 0f, p.stick())
    }

    @Test fun remixNeedsBothHeaderFieldsAndRespectsManualPaks() {
        assertTrue(PakDb.remixHeader("NALE", "SMASH REMIX"))
        assertTrue(PakDb.remixHeader("NALP", "SMASH REMIX"))
        assertTrue(PakDb.remixHeader("NALE", "REMIX EXTRA"))
        assertFalse(PakDb.remixHeader("NALE", "SMASH BROTHERS"))
        assertFalse(PakDb.remixHeader("NALE", "SMASH REMIX MOD"))
        assertFalse(PakDb.remixHeader("NALP", "REMIX EXTRA"))
        assertFalse(PakDb.remixHeader("NSME", "SMASH REMIX"))
        assertFalse(PakDb.remixHeader(null, null))
        val md5 = "1234567890abcdef1234567890abcdef"
        fun pick(pak: Pak, transfer: Set<String> = emptySet(), controller: Set<String> = emptySet()) =
            PakDb.resolve(pak, emptySet(), transfer, controller, md5, remix = true)
        assertEquals(Pak.Rumble, pick(Pak.Auto))
        assertEquals(Pak.Transfer, pick(Pak.Auto, transfer = setOf(md5)))
        assertEquals(Pak.Controller, pick(Pak.Auto, controller = setOf(md5)))
        assertEquals(Pak.Controller, pick(Pak.Controller))
        assertEquals(Pak.None, pick(Pak.None))
    }

    @Test fun autoPakIsRumbleForTheListedGames() {
        val rumble = setOf("5bd1fe107bf8106b2ab6650abecd54d6")
        assertEquals(Pak.Rumble, PakDb.auto(rumble, emptySet(), "5BD1FE107BF8106B2AB6650ABECD54D6"))
        assertEquals(Pak.Controller, PakDb.auto(rumble, emptySet(), "3a67d9986f54eb282924fca4cd5f6dff"))
        assertEquals(Pak.Controller, PakDb.auto(rumble, emptySet(), null))
        // Pro Mahjong Kiwame 64, both revisions: the Controller Pak, its only save (the core's fix_words keeps its Pak menu going)
        assertEquals(Pak.Controller, PakDb.auto(rumble, emptySet(), "7995D76F4CE236B0F0289F47AE523D32"))
        assertEquals(Pak.Controller, PakDb.auto(rumble, emptySet(), "b42f62483f7ca2aac5af911175463db8"))
    }

    @Test fun autoPakIsTheTransferPakForTheTransferList() {
        val transfer = setOf("0e85a098d0f0e8a7eb572a69612a6873")
        assertEquals(Pak.Transfer, PakDb.auto(emptySet(), transfer, "0E85A098D0F0E8A7EB572A69612A6873"))
        assertEquals(Pak.Transfer, PakDb.resolve(Pak.Auto, emptySet(), transfer, emptySet(), "0e85a098d0f0e8a7eb572a69612a6873"))
        assertEquals(Pak.Controller, PakDb.resolve(Pak.Controller, emptySet(), transfer, emptySet(), "0e85a098d0f0e8a7eb572a69612a6873"))
    }

    // 2026-12-01: the Bio Sensor for player 1 on Auto in Tetris 64, the N64 Mouse for Paint Studio.
    @Test fun autoPlugsInTheBioSensorAndTheMouseByGame() {
        val tetris = "7C8EFCF4FBA28F9F5B5EA10A71283BF3"
        assertEquals(true, PakDb.bioSensor(0, Pak.Auto, tetris))
        assertEquals(true, PakDb.bioSensor(0, Pak.Auto, "9036bb44a51a62cb0a74c288ebb850c7"))
        assertEquals(false, PakDb.bioSensor(1, Pak.Auto, tetris)) // the sensor clips on controller 1
        assertEquals(false, PakDb.bioSensor(0, Pak.Rumble, tetris)) // a pak picked wins
        assertEquals(false, PakDb.bioSensor(0, Pak.None, tetris))
        assertEquals(false, PakDb.bioSensor(0, Pak.Auto, "8485643e5830cd67ed4c0a5fd49e2491"))
        assertEquals(false, PakDb.bioSensor(0, Pak.Auto, null))
        assertEquals(true, PakDb.mouse("8485643E5830CD67ED4C0A5FD49E2491"))
        assertEquals(false, PakDb.mouse("7f4ed2aaf94a2197b0ad63c6ece9dea9")) // Mario no Photopie: not a mouse game
        assertEquals(false, PakDb.mouse(tetris))
        assertEquals(false, PakDb.mouse(null))
        for (m in PakDb.BIO_SENSOR_GAMES + PakDb.MOUSE_GAMES) assertEquals(m, m.lowercase().takeIf { it.length == 32 })
    }

    @Test fun controllerPakOnlyGamesNeverGetTheRumblePak() {
        val f = listOf(java.io.File("src/main/assets/pakonly.tsv"), java.io.File("app/src/main/assets/pakonly.tsv")).first { it.exists() }
        val only = f.readLines().map { it.trim().lowercase() }.filter { it.length == 32 }.toSet()
        val cruisn = "00A3E885F8D899646228A21D946B2102" // Cruis'n USA (U) (V1.0): "ERROR ACCESSING PAK!" with a Rumble Pak
        val rayman = "03AA4D09FDE77EED9B95BE68E603D233" // Rayman 2 (U): rumble in Nintendo64EVER's list, missing from the ini
        assertEquals(Pak.Controller, PakDb.resolve(Pak.Rumble, emptySet(), emptySet(), only, cruisn))
        assertEquals(Pak.Controller, PakDb.resolve(Pak.Auto, emptySet(), emptySet(), only, cruisn))
        assertEquals(Pak.None, PakDb.resolve(Pak.None, emptySet(), emptySet(), only, cruisn))
        assertEquals(Pak.Rumble, PakDb.resolve(Pak.Rumble, emptySet(), emptySet(), only, rayman))
        assertEquals(Pak.Rumble, PakDb.resolve(Pak.Rumble, emptySet(), emptySet(), only, null))
    }

    /** A game in both lists would get the Rumble Pak from Auto and the Controller Pak when the Rumble Pak is picked. */
    @Test fun noGameIsInBothPakLists() {
        fun list(name: String) = listOf(java.io.File("src/main/assets/$name"), java.io.File("app/src/main/assets/$name")).first { it.exists() }
            .readLines().map { it.trim().take(32).lowercase() }.filter { it.length == 32 && !it.startsWith("#") }.toSet()
        val rumble = list("pakdb.tsv"); val only = list("pakonly.tsv")
        assertEquals(emptySet<String>(), rumble intersect only)
        assertEquals(true, "8287a908e36e79b2d3af0bd22c43ecd9" in rumble) // Choro Q 64 (J) [!]
        assertEquals(false, "a9c272687dabd59c5144774b53bcc35a" in rumble) // Pokemon Snap Station: no rumble
    }

    @Test fun inputNamesForThePage() {
        assertEquals("A (bottom)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_A, AutoMap.FaceCodes.POSITION))
        assertEquals("X (left)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_X, AutoMap.FaceCodes.POSITION))
        assertEquals("A (right)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_A, AutoMap.FaceCodes.NINTENDO_LABELS))
        assertEquals("Button 7", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_7, null))
        // issue #17: a built-in pad in its Xbox position (codes kept as the Nintendo position's) names its Xbox letters
        assertEquals("A (bottom)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_B, AutoMap.FaceCodes.NINTENDO_LABELS, xbox = true))
        assertEquals("B (right)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_A, AutoMap.FaceCodes.NINTENDO_LABELS, xbox = true))
        assertEquals("X (left)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_Y, AutoMap.FaceCodes.NINTENDO_LABELS, xbox = true))
        assertEquals("Y (top)", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_X, AutoMap.FaceCodes.NINTENDO_LABELS, xbox = true))
        assertEquals("L1", InputNames.key(TestWords, KeyEvent.KEYCODE_BUTTON_L1, AutoMap.FaceCodes.NINTENDO_LABELS, xbox = true))
        assertEquals("A or R2", InputNames.list(TestWords, listOf(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2)), null, xbox = true))
        assertEquals("R stick ←", InputNames.of(TestWords, PadInput.Axis(MotionEvent.AXIS_Z, false), null))
        assertEquals("Not set", InputNames.of(TestWords, null, null))
        assertNotNull(InputNames.group(TestWords, ControlsSet.defaults().players[0], N64Button.C))
        assertNull(InputNames.group(TestWords, ControlsSet.defaults().players[0].with(N64Button.CUp, PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y)), N64Button.C))
    }

    // Stickless mockup 2026-11-13 (KONKR Pocket Block).
    private fun bit(b: N64Button) = 1 shl b.retroBit

    @Test fun sticklessMapPutsTheStickOnTheDPadAndCOnR2PlusTheFaceButtons() {
        val p = AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION)
        assertEquals(StickSource.DPad, p.stick)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2), p.cHold)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y), p.buttons[N64Button.CUp])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), p.buttons[N64Button.CDown])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_X), p.buttons[N64Button.CLeft])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), p.buttons[N64Button.CRight])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), p.buttons[N64Button.A])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_X), p.buttons[N64Button.B])
        val n = AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.NINTENDO_LABELS)
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_X), n.buttons[N64Button.CUp])
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), n.buttons[N64Button.CDown])
    }

    @Test fun holdForCTurnsTheFaceButtonsIntoCAndOnlyThen() {
        val i = PlayerInput(AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION))
        i.key(KeyEvent.KEYCODE_BUTTON_A, true)
        assertEquals(bit(N64Button.A), i.buttons())
        i.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(bit(N64Button.CDown), i.buttons())
        i.key(KeyEvent.KEYCODE_BUTTON_Y, true)
        assertEquals(bit(N64Button.CDown) or bit(N64Button.CUp), i.buttons())
        i.key(KeyEvent.KEYCODE_BUTTON_R2, false)
        // A is A again; Y, on C-Up only, presses C-Up without the hold too (2026-12-01).
        assertEquals(bit(N64Button.A) or bit(N64Button.CUp), i.buttons())
        assertTrue(i.uses(KeyEvent.KEYCODE_BUTTON_R2))
        // The D-pad moves the stick while R2 is held.
        i.key(KeyEvent.KEYCODE_BUTTON_R2, true); i.key(KeyEvent.KEYCODE_DPAD_RIGHT, true)
        assertEquals(1f to 0f, i.stick())
        assertEquals(0, i.buttons() and bit(N64Button.DRight))
    }

    // Player via 2026-12-01: X and A on C-Up and C-Right without the hold, and the hold + Y/B/X/A for all four.
    @Test fun aKeyOnCButtonsOnlyPressesThemWithoutTheHoldToo() {
        val k = { c: Int -> PadInput.Key(c) }
        val p = AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION)
            .with(N64Button.A, k(KeyEvent.KEYCODE_BUTTON_B)).with(N64Button.B, k(KeyEvent.KEYCODE_BUTTON_Y))
            .with(N64Button.CLeft, k(KeyEvent.KEYCODE_BUTTON_Y)).with(N64Button.CDown, k(KeyEvent.KEYCODE_BUTTON_B))
            .with(N64Button.CUp, k(KeyEvent.KEYCODE_BUTTON_X)).with(N64Button.CRight, k(KeyEvent.KEYCODE_BUTTON_A))
            .copy(cHold = k(KeyEvent.KEYCODE_BUTTON_R2))
        assertEquals(setOf(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_A), p.cAloneKeys())
        val i = PlayerInput(p)
        fun press(vararg codes: Int): Int { for (c in codes) i.key(c, true); val b = i.buttons(); for (c in codes) i.key(c, false); return b }
        assertEquals(bit(N64Button.CUp), press(KeyEvent.KEYCODE_BUTTON_X))
        assertEquals(bit(N64Button.CRight), press(KeyEvent.KEYCODE_BUTTON_A))
        // Y and B are N64 B and A alone, C-Left and C-Down only with the hold.
        assertEquals(bit(N64Button.B), press(KeyEvent.KEYCODE_BUTTON_Y))
        assertEquals(bit(N64Button.A), press(KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(bit(N64Button.CLeft), press(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_Y))
        assertEquals(bit(N64Button.CDown), press(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(bit(N64Button.CUp), press(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_X))
        assertEquals(bit(N64Button.CRight), press(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_A))
        // No hold set: nothing changes.
        assertEquals(emptySet<Int>(), p.copy(cHold = null).cAloneKeys())
    }

    @Test fun anAxisOnACButtonStillNeedsTheHold() {
        val p = AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION)
            .with(N64Button.CUp, PadInput.Axis(MotionEvent.AXIS_RZ, false)).copy(cHold = PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2))
        val i = PlayerInput(p)
        i.setAxes(0f, 0f, 0f, -1f)
        assertEquals(0, i.buttons() and bit(N64Button.CUp))
        i.key(KeyEvent.KEYCODE_BUTTON_R2, true)
        assertEquals(bit(N64Button.CUp), i.buttons() and bit(N64Button.CUp))
    }

    @Test fun swapDPadMakesTheDPadTheN64DPadUntilSwappedBack() {
        val i = PlayerInput(AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION))
        i.key(KeyEvent.KEYCODE_DPAD_UP, true)
        assertTrue(i.stick().second != 0f)
        assertEquals(0, i.buttons() and bit(N64Button.DUp))
        i.dpadSwapped = true
        assertEquals(0f to 0f, i.stick())
        assertEquals(bit(N64Button.DUp), i.buttons())
        assertTrue(i.uses(KeyEvent.KEYCODE_DPAD_UP))
        i.dpadSwapped = false
        assertEquals(0, i.buttons() and bit(N64Button.DUp))
        // Left stick and D-pad: swapped, the D-pad no longer moves the stick.
        val both = PlayerInput(AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION).copy(stick = StickSource.LeftStickDPad))
        both.key(KeyEvent.KEYCODE_DPAD_RIGHT, true); both.dpadSwapped = true
        assertEquals(0f to 0f, both.stick())
        assertEquals(bit(N64Button.DRight), both.buttons())
    }

    @Test fun holdForCIsSavedAndRead() {
        val p = AutoMap.stickless(DeviceChoice.BuiltIn, AutoMap.FaceCodes.POSITION)
        val back = PlayerSetup.fromJson(JSONObject(p.toJson().toString()), ControlsSet.defaults().players[0])
        assertEquals(p, back)
        val none = PlayerSetup.fromJson(JSONObject(p.copy(cHold = null).toJson().toString()), p)
        assertNull(none.cHold)
        // A file from before has no cHold: the fallback's stays.
        val old = JSONObject(p.toJson().toString()).apply { remove("cHold") }
        assertEquals(p.cHold, PlayerSetup.fromJson(old, p).cHold)
        assertEquals(setOf("CHold"), p.differences(p.copy(cHold = null)))
    }
}
