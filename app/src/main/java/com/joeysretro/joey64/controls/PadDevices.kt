package com.joeysretro.joey64.controls

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.joeysretro.joey64.Controllers

/**
 * The Android side of Controls: which input devices are controllers, which one is this device's own,
 * and the setup a controller gets when it's first seen (Auto map, else by position).
 *
 * "Built in" can't be read from [InputDevice.isExternal]: the AYN Thor's own pad ("Odin Controller",
 * 2020:0111) sits on USB and reports external (dumpsys input, 2026-11-06). So a pad is built in when it
 * isn't external or its ID is a known handheld's.
 */
object PadDevices {
    /** Handhelds' own pads that report external. AYN: Odin 2/3, Thor, Portal ("Odin Controller"). */
    private val BUILT_IN_IDS = setOf(0x2020 shl 16 or 0x0111,
        // The same AYN pad in its Xbox/Odin toggle's Xbox position ("Xbox Wireless Controller", 2026-11-16).
        0x2020 shl 16 or 0x0112,
        // Retroid Pocket: both toggle positions report external and change descriptor (Flip, 2026-11-16).
        0x2022 shl 16 or 0x3001,
        // The RP5 / G2 / Nova pad in its Xbox position ("Xbox Wireless Controller", 2022:3002, 2026-12-01): taken for
        // an outside pad, it became player 1 on its own, and the switch back to Retro paused the game as disconnected.
        0x2022 shl 16 or 0x3002,
        // Anbernic's retrogame_joypad (RG477M, RG DDS): the RG477M's system says internal, the RG DDS's says external
        // with the same id and bus, so it was taken for an outside pad there (no new controller card while a player is on
        // the built-in controls; settings audit 2026-12-10). Both send by printed label (RG DDS bottom, labelled B: BTN_EAST),
        // so Controllers' RG477M profile and its one-time face move fit the RG DDS too.
        0x484b shl 16 or 0x1101)

    /** Pads whose maker's system may call them external though they're the handheld's own ([isBuiltIn]). */
    internal fun builtInId(vendorId: Int, productId: Int): Boolean = (vendorId shl 16 or productId) in BUILT_IN_IDS

    fun isPad(d: InputDevice): Boolean = !d.isVirtual &&
        (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)

    fun pads(): List<InputDevice> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter { isPad(it) }

    fun isBuiltIn(d: InputDevice): Boolean = !d.isExternal ||
        builtInId(d.vendorId, d.productId) && !AutoMap.passedOn(d.vendorId, d.productId, d.name ?: "")

    fun builtIn(): InputDevice? = pads().firstOrNull { isBuiltIn(it) }

    /**
     * A built-in pad with no stick buttons (no L3 / R3) has no sticks (stickless mockup 2026-11-13). The axes it
     * reports can't tell: the KONKR Pocket Block's "AYANEO Controller" reports two sticks that never move.
     */
    fun noSticks(d: InputDevice?): Boolean = d != null && isBuiltIn(d) &&
        d.hasKeys(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR).none { it }

    /**
     * Whether [choice] has two sticks to play two N64 controllers with ([SecondPad]). A controller that isn't connected is
     * taken to have them; this device's own controls need both stick buttons, as [noSticks] says why.
     */
    fun twoSticks(choice: DeviceChoice): Boolean {
        val d = deviceFor(choice) ?: return choice is DeviceChoice.Pad
        if (isBuiltIn(d) && d.hasKeys(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR).any { !it }) return false
        return d.getMotionRange(android.view.MotionEvent.AXIS_X) != null && d.getMotionRange(android.view.MotionEvent.AXIS_Z) != null
    }

    /**
     * [set] with each player on this device's own pad moved to the stickless setup when that pad has no sticks and the
     * player still has the stick-pad defaults (left stick, C on the right stick, no Hold for C), or null when none is.
     * For sets made before stickless pads were known (2026-11-13).
     */
    fun fixStickless(set: ControlsSet): ControlsSet? {
        val d = builtIn() ?: return null
        if (!noSticks(d)) return null
        val s = AutoMap.stickless(DeviceChoice.BuiltIn, face(d))
        var out = set
        for (i in 0..3) {
            val p = set.players[i]
            if (p.device != DeviceChoice.BuiltIn || p.editingCustom || p.lastCustom != null || p.cHold != null || p.stick != StickSource.LeftStick) continue
            if (!N64Button.C.all { p.buttons[it] == PadInput.RIGHT_STICK[it] }) continue
            out = out.with(i, p.copy(stick = s.stick, cHold = s.cHold, buttons = p.buttons + N64Button.C.associateWith { s.buttons[it] }))
        }
        return out.takeIf { it != set }
    }

    /**
     * [set] with each player on this device's own pad moved off the setup Auto map gave before the pad's Xbox/Nintendo
     * toggle was known (by position, as an Xbox pad: right in the toggle's Xbox position only), or null when none is.
     * Only a player whose face buttons are still exactly that setup's moves: their A/B/X/Y codes are swapped, so each
     * N64 button stays on the button it was on in the Xbox position. For the RG477M and AYN sets from before 2026-11-16.
     */
    fun fixToggleFace(set: ControlsSet): ControlsSet? {
        val d = builtIn() ?: return null
        // Pads saved in their Nintendo position's codes: the RG477M, and the AYN pads (a set made while one was in its
        // Xbox position, an unknown external pad then, was by position).
        if (Controllers.profile(d).faceCodes != Controllers.FaceCodes.NINTENDO_LABELS) return null
        val old = autoSetup(d, DeviceChoice.BuiltIn, face = AutoMap.FaceCodes.POSITION)
        val faceKeys = setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y)
        fun faceOf(s: PlayerSetup) = s.buttons.filterValues { it is PadInput.Key && it.code in faceKeys }
        val swap = mapOf(KeyEvent.KEYCODE_BUTTON_A to KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_B to KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_X to KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_Y to KeyEvent.KEYCODE_BUTTON_X)
        var out = set
        for (i in 0..3) {
            val p = set.players[i]
            if (p.device != DeviceChoice.BuiltIn || faceOf(p) != faceOf(old) || faceOf(p).isEmpty()) continue
            val moved = p.buttons.mapValues { (_, v) -> if (v is PadInput.Key && v.code in swap) PadInput.Key(swap.getValue(v.code)) else v }
            out = out.with(i, p.copy(buttons = moved))
        }
        return out.takeIf { it != set }
    }

    /**
     * [fixToggleFace] on All games and on every game's own controls, once per install (release audit 2026-11-17: only All
     * games was moved, so a game's own controls kept A/B and X/Y swapped; and run at every start, it flipped back a set
     * made to match the old layout on purpose). Waits, without marking, until All games exists and this device's own pad
     * is there to read. A game's file is checked with All games' controllers, which are the ones it plays with.
     */
    fun fixToggleFaceOnce(store: ControlsStore, log: (String) -> Unit) {
        if (store.toggleFaceDone() || !store.hasAll()) return
        builtIn() ?: return
        val all = store.all()
        fixToggleFace(all)?.let { store.saveAll(it); log("controls: this pad's layout toggle is read now, All games' old Auto map moved") }
        for (name in store.gamesWithOwn()) {
            val own = store.game(name) ?: continue
            val withPads = ControlsSet(List(4) { i -> own.players[i].copy(device = all.players[i].device) })
            val fixed = fixToggleFace(withPads) ?: continue
            store.saveGame(name, ControlsSet(List(4) { i -> fixed.players[i].copy(device = own.players[i].device) }))
            log("controls: $name's own controls moved for this pad's layout toggle")
        }
        store.markToggleFaceDone()
    }

    fun face(d: InputDevice?): AutoMap.FaceCodes =
        if (Controllers.profile(d).faceCodes == Controllers.FaceCodes.NINTENDO_LABELS) AutoMap.FaceCodes.NINTENDO_LABELS
        else AutoMap.FaceCodes.POSITION

    /** [names]: the controllers Joey64 knows ([ControlsStore.padNames]). */
    fun choiceFor(d: InputDevice, names: Map<String, String>): DeviceChoice = if (isBuiltIn(d)) DeviceChoice.BuiltIn else pad(d, names)

    private fun outside() = pads().filter { !isBuiltIn(it) }

    /** Each connected controller has what it was saved with under its other id ([ControlsStore.samePad]); true when one took it over now. */
    fun samePads(store: ControlsStore): Boolean {
        val pads = outside().map { Triple(it, PadIds.of(it), it.name ?: "") }
        val here = pads.map { it.second to it.third }
        return pads.count { (d, id, name) -> store.samePad(id, name, here) { s -> AutoMap.withKeysOf(s, { d.hasKeys(*it) }) { autoSetup(d, s.device) } } } > 0
    }

    /** The connected controllers that are [playing] are not one and the same ([ControlsStore.keepApart]). */
    fun keepApart(store: ControlsStore, playing: (InputDevice) -> Boolean = { true }) = store.keepApart(outside().filter(playing).map { PadIds.of(it) to (it.name ?: "") })

    fun pad(d: InputDevice, names: Map<String, String>): DeviceChoice.Pad {
        val id = PadIds.of(d)
        return DeviceChoice.Pad(id, PadIds.name(id, d.name ?: "Controller", names))
    }

    /** Each of [devs] with what it's listed as: two new ones of one name get a number each. */
    fun choices(devs: List<InputDevice>, names: Map<String, String>): List<Pair<InputDevice, DeviceChoice>> {
        val known = HashMap(names)
        return devs.map { d -> d to choiceFor(d, known).also { if (it is DeviceChoice.Pad) known[it.descriptor] = it.name } }
    }

    /** Whose hotkeys [d] uses: its own, or the built-in controls' for anything that isn't an outside controller. */
    fun hotkeysId(d: InputDevice?): String = if (d == null || !isPad(d) || isBuiltIn(d)) ControlsStore.BUILT_IN else PadIds.of(d)

    fun matches(choice: DeviceChoice, d: InputDevice): Boolean = when (choice) {
        DeviceChoice.BuiltIn -> isBuiltIn(d)
        DeviceChoice.None, DeviceChoice.Second -> false
        is DeviceChoice.Pad -> !isBuiltIn(d) && choice.descriptor == PadIds.of(d)
    }

    /** The device [choice] stands for, if it's connected now. */
    fun deviceFor(choice: DeviceChoice): InputDevice? = pads().firstOrNull { matches(choice, it) }

    /** Auto map's layouts for [d] (the table in `docs/n64-controllers.md`); more than one needs a press of A to pick. */
    fun layouts(d: InputDevice): List<AutoMap.Layout> =
        AutoMap.layoutsFor(d.vendorId, d.productId, d.name ?: "", { d.hasKeys(*it) }, d.getMotionRange(MotionEvent.AXIS_RX) != null)

    /**
     * The setup [d] gets as [choice]: its Auto map layout when the table knows it (the first one when
     * the ID has several; the Controls page asks for the press), else by position. Stick, dead zone and
     * pak stay [keep]'s.
     */
    fun autoSetup(d: InputDevice?, choice: DeviceChoice, keep: PlayerSetup? = null, face: AutoMap.FaceCodes = face(d)): PlayerSetup {
        if (noSticks(d)) {
            // No sticks: the D-pad is the stick whatever [keep] had.
            val s = AutoMap.stickless(choice, face)
            return if (keep == null) s else s.copy(deadZone = keep.deadZone, pak = keep.pak, feel = keep.feel)
        }
        val s = d?.let { layouts(it).firstOrNull() }?.let { AutoMap.fromLayout(choice, it, face) } ?: AutoMap.byPosition(choice, face)
        return if (keep == null) s else s.copy(stick = keep.stick, split = keep.split, lastCustom = keep.lastCustom, editingCustom = keep.editingCustom, deadZone = keep.deadZone, pak = keep.pak, feel = keep.feel)
    }

    /**
     * The first-run set: player 1 on this device's own pad, mapped for its face buttons (the Odin 3 has Nintendo labels).
     * A TV has none, so player 1 starts with None and the first controller that connects is theirs (Android TV mockup
     * 2026-11-09, screen 7).
     */
    fun firstSet(tv: Boolean = false): ControlsSet {
        val d = ControlsSet.defaults()
        if (tv && builtIn() == null) return d.with(0, AutoMap.byPosition(DeviceChoice.None, AutoMap.FaceCodes.POSITION))
        return d.with(0, autoSetup(builtIn(), DeviceChoice.BuiltIn))
    }
}
