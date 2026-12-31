package com.joeysretro.joey64.controls

import android.view.KeyEvent
import android.view.MotionEvent
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import org.json.JSONArray
import org.json.JSONObject

/**
 * Phase 4 Controls (mockups, 2026-11-06): what each player plays with and which
 * button does what. Plain data, shared by the launcher's Controls page and the game screen.
 *
 * The core runs with its "independent C buttons" mapping (`mupen64plus-alt-map`), so every N64
 * button has its own RetroPad bit ([retroBit]) and a remap is only a different bit.
 */
enum class N64Button(val label: String, val retroBit: Int) {
    A("A", 0),           // RETRO_DEVICE_ID_JOYPAD_B
    B("B", 1),           // Y
    Z("Z", 12),          // L2
    Start("Start", 3),
    L("L", 2),           // SELECT
    R("R", 13),          // R2
    DUp("Up", 4), DDown("Down", 5), DLeft("Left", 6), DRight("Right", 7),
    CUp("Up", 9),        // X
    CDown("Down", 8),    // A
    CLeft("Left", 10),   // L
    CRight("Right", 11); // R

    companion object {
        val DPAD = listOf(DUp, DDown, DLeft, DRight)
        val C = listOf(CUp, CDown, CLeft, CRight)
        val BUTTONS = listOf(A, B, Z, Start, L, R)
    }
}

/**
 * One thing on a controller. D-pads that report a hat and triggers that report an axis arrive as
 * their key ([KeyEvent.KEYCODE_DPAD_UP], [KeyEvent.KEYCODE_BUTTON_L2]): the game screen turns them
 * into keys first, so a binding never depends on which way a pad reports them.
 */
sealed interface PadInput {
    data class Key(val code: Int) : PadInput
    /** A stick direction: [axis] is [MotionEvent.AXIS_X], `AXIS_Y`, `AXIS_Z` or `AXIS_RZ` (right stick). */
    data class Axis(val axis: Int, val positive: Boolean) : PadInput

    fun encode(): String = when (this) {
        is Key -> "k$code"
        is Axis -> "a$axis${if (positive) "+" else "-"}"
    }

    companion object {
        fun decode(s: String): PadInput? = when {
            s.startsWith("k") -> s.drop(1).toIntOrNull()?.let { Key(it) }
            s.startsWith("a") && s.length >= 3 -> s.substring(1, s.length - 1).toIntOrNull()?.let { Axis(it, s.last() == '+') }
            else -> null
        }

        val RIGHT_STICK = mapOf(
            N64Button.CUp to Axis(MotionEvent.AXIS_RZ, false), N64Button.CDown to Axis(MotionEvent.AXIS_RZ, true),
            N64Button.CLeft to Axis(MotionEvent.AXIS_Z, false), N64Button.CRight to Axis(MotionEvent.AXIS_Z, true),
        )
        /** The C buttons on the left stick (csticks mockup 2026-12-14), the N64 stick then on the right. */
        val LEFT_STICK = mapOf(
            N64Button.CUp to Axis(MotionEvent.AXIS_Y, false), N64Button.CDown to Axis(MotionEvent.AXIS_Y, true),
            N64Button.CLeft to Axis(MotionEvent.AXIS_X, false), N64Button.CRight to Axis(MotionEvent.AXIS_X, true),
        )
        val DPAD_KEYS = mapOf(
            N64Button.DUp to Key(KeyEvent.KEYCODE_DPAD_UP), N64Button.DDown to Key(KeyEvent.KEYCODE_DPAD_DOWN),
            N64Button.DLeft to Key(KeyEvent.KEYCODE_DPAD_LEFT), N64Button.DRight to Key(KeyEvent.KEYCODE_DPAD_RIGHT),
        )
        /** L2 and R2, which press nothing while they move the stick ([StickSource.usesTriggers]). */
        val TRIGGERS: Set<PadInput> = setOf(Key(KeyEvent.KEYCODE_BUTTON_L2), Key(KeyEvent.KEYCODE_BUTTON_R2))
    }
}

/** What moves the N64 stick. With the D-pad on the stick (either D-pad choice) the D-pad no longer presses the N64 D-pad. */
enum class StickSource(@StringRes val label: Int, @StringRes val detail: Int? = null, val usesDPad: Boolean = false,
                       /** L2 and R2 move the stick, so they press no N64 button. */ val usesTriggers: Boolean = false) {
    LeftStick(R.string.controls_stick_left), RightStick(R.string.controls_stick_right),
    /** Analog throttle and brake (triggers mockup 2026-12-22): R2 is stick up, L2 stick down, the left stick steers. */
    LeftStickTriggers(R.string.controls_stick_left_triggers, R.string.controls_stick_left_triggers_detail, usesTriggers = true),
    DPad(R.string.controls_stick_dpad, R.string.controls_stick_dpad_detail, usesDPad = true),
    /** Stick feel mockup screen 8 (2026-11-07): both move it, the D-pad at full tilt while held. */
    LeftStickDPad(R.string.controls_stick_left_dpad, R.string.controls_stick_left_dpad_detail, usesDPad = true),
    Split(R.string.controls_split),
}

/**
 * The pak in the back of the controller (paks mockup). [Auto] picks per game from the
 * core's game list (PakDb). [Transfer] is set for one game only and reads the Game Boy game picked for it
 * (PlayerSetup.gbGame; paks mockup 2026-11-08, scratchpad build_paks2.py).
 */
enum class Pak(@StringRes val label: Int, val core: String?) {
    Auto(R.string.paks_auto, null), Controller(R.string.paks_controller, "memory"), Rumble(R.string.paks_rumble, "rumble"),
    Transfer(R.string.paks_transfer, "transfer"), None(R.string.paks_none, "none")
}

/** Where a player's Rumble Pak shakes (paks mockup 2026-11-08, screen 3). */
enum class RumbleOn(@StringRes val label: Int, @StringRes val detail: Int) {
    Controller(R.string.controls_rumble_controller, R.string.controls_rumble_controller_detail),
    Device(R.string.controls_rumble_device, R.string.controls_rumble_device_detail),
    Off(R.string.common_off, R.string.controls_rumble_off_detail),
}

/** Which controller a player plays with. */
sealed interface DeviceChoice {
    /** This device's own buttons and sticks. */
    data object BuiltIn : DeviceChoice
    /** No controller in this port: the game sees it empty. */
    data object None : DeviceChoice
    /** Player 1's own controller as controller 2 ([SecondPad]); only while a game plays ([ControlsSet.playing]), never saved. */
    data object Second : DeviceChoice
    /** A controller by its [descriptor] (InputDevice.getDescriptor, kept across reconnects). */
    /** ([PadIds]: by its name when a handheld passed it on; with a number for the second of two identical ones); the [name] it's listed under doesn't tell two apart. */
    data class Pad(val descriptor: String, val name: String) : DeviceChoice {
        override fun equals(other: Any?) = other is Pad && other.descriptor == descriptor
        override fun hashCode() = descriptor.hashCode()
    }
}

/** One player's controls. [buttons] holds every N64 button; null is cleared (X Clear). */
data class PlayerSetup(
    val device: DeviceChoice,
    val buttons: Map<N64Button, PadInput?>,
    val stick: StickSource = StickSource.LeftStick,
    /** Percent of the stick's reach that does nothing. */
    val deadZone: Int = DEFAULT_DEAD_ZONE,
    val pak: Pak = Pak.Auto,
    /** Controls › Stick feel (range, curve, gate, invert, swap, anti-dead zone, trigger threshold). */
    val feel: StickFeel = StickFeel(),
    /** Tap to hold (Controls extras): these stay held after one tap, until tapped again. */
    val latch: Set<N64Button> = emptySet(),
    /** Macros (Controls extras), up to [Macro.MAX]. */
    val macros: List<Macro> = emptyList(),
    /** Turbo (mockup 2026-11-08): these repeat while held, [turboSpeed] presses a second. */
    val turbo: Set<N64Button> = emptySet(),
    val turboSpeed: Int = DEFAULT_TURBO_SPEED,
    /** Rumble on and Rumble strength (paks mockup 2026-11-08): where it shakes, 10-100%. */
    val rumbleOn: RumbleOn = RumbleOn.Controller,
    val rumbleStrength: Int = 100,
    /**
     * Hold for C buttons (stickless mockup 2026-11-13): while this key is held the C buttons' keys press the C
     * buttons and not their own; when it isn't, the C buttons don't press. Null: each C button is its own input.
     */
    val cHold: PadInput.Key? = null,
    /** The Transfer Pak's Game Boy game and save (a game's own only); a null save starts a new one. */
    val gbGame: com.joeysretro.joey64.controls.GameBoyFiles.Found? = null,
    val gbSave: com.joeysretro.joey64.controls.GameBoyFiles.Found? = null,
    /**
     * More inputs that also press an N64 button, after [buttons]' own (several controls on one button, multimap
     * mockup A, 2026-11-17): up to [MAX_INPUTS] in all. Any of them presses it ("A or R2").
     */
    val extra: Map<N64Button, List<PadInput>> = emptyMap(),
    /** Second N64 controller (Controls extras); Player 1's is the one that counts. */
    val second: SecondPad = SecondPad(),
    val split: List<PadInput?> = leftDirections,
    val lastCustom: CustomStick? = null,
    val editingCustom: Boolean = false,
) {
    /** This setup for [p]'s player: the pak and its Game Boy game are the player's, everything else is the controller's. */
    fun withPlayersOwn(p: PlayerSetup) = copy(pak = p.pak, gbGame = p.gbGame, gbSave = p.gbSave)

    /**
     * The game sees this player's controller: they have one, or a Transfer Pak with a Game Boy game in it (no controller
     * needed: one person can plug two Transfer Paks in and trade between their own Game Boy games).
     */
    val plugged: Boolean get() = device != DeviceChoice.None || (pak == Pak.Transfer && gbGame != null)

    /** [b] pressed by [input] alone (Change: one button; null clears it). */
    fun with(b: N64Button, input: PadInput?) = copy(buttons = buttons + (b to input), extra = extra - b)

    /**
     * This setup as it plays: with the triggers on the stick ([StickSource.usesTriggers]) no N64 button has L2 or R2. They
     * stay saved in [buttons] and [extra], so another Stick choice, or X on the Stick row, gives them back.
     */
    fun played(): PlayerSetup {
        if (!stick.usesTriggers) return this
        var s = this
        for (b in N64Button.entries) if (inputs(b).any { it in PadInput.TRIGGERS }) s = s.withInputs(b, inputs(b) - PadInput.TRIGGERS)
        return s
    }

    /** What the triggers did before they moved the stick, as (N64 button or null for Hold for C buttons, trigger). */
    fun takenByStick(): List<Pair<N64Button?, PadInput.Key>> = if (!stick.usesTriggers) emptyList() else buildList {
        for (b in N64Button.entries) for (i in inputs(b)) if (i is PadInput.Key && i in PadInput.TRIGGERS) add(b to i)
        cHold?.takeIf { it in PadInput.TRIGGERS }?.let { add(null to it) }
    }

    /** Hold for C buttons' key, null while that key is a trigger that moves the stick. */
    fun cHoldPlayed(): PadInput.Key? = cHold?.takeUnless { stick.usesTriggers && it in PadInput.TRIGGERS }

    /** Everything that presses [b], its own input first. */
    fun inputs(b: N64Button): List<PadInput> = listOfNotNull(buttons[b]) + extra[b].orEmpty()

    /**
     * With [cHold] set: the keys that press C buttons and no other N64 button. They press their C buttons without the
     * hold too (player, 2026-12-01: X and A on C-Up and C-Right alone, and the hold + Y/B/X/A for all four, as
     * in Ocarina of Time); a key another N64 button also uses is a C button only while the hold is down.
     */
    fun cAloneKeys(): Set<Int> {
        val hold = cHold ?: return emptySet()
        fun keys(bs: Collection<N64Button>) = bs.flatMap { inputs(it) }.mapNotNull { (it as? PadInput.Key)?.code }.toSet()
        return keys(N64Button.C.toList()) - keys(N64Button.entries.filter { it !in N64Button.C }) - hold.code
    }

    /** [b] pressed by any of [list] (duplicates dropped, at most [MAX_INPUTS]); the first is its own input. */
    fun withInputs(b: N64Button, list: List<PadInput>): PlayerSetup {
        val l = list.distinct().take(MAX_INPUTS)
        return copy(buttons = buttons + (b to l.firstOrNull()), extra = if (l.size > 1) extra + (b to l.drop(1)) else extra - b)
    }
    fun withAdded(b: N64Button, input: PadInput) = withInputs(b, inputs(b) + input)
    fun withReplaced(b: N64Button, i: Int, input: PadInput) = withInputs(b, inputs(b).mapIndexed { j, x -> if (j == i) input else x })
    fun withRemoved(b: N64Button, i: Int) = withInputs(b, inputs(b).filterIndexed { j, _ -> j != i })

    /** Rows that differ from [other] (the per-game page's yellow dots), by row key. */
    fun differences(other: PlayerSetup): Set<String> = buildSet {
        for (b in N64Button.entries) if (inputs(b) != other.inputs(b)) add(b.name)
        if (stick != other.stick || split != other.split || lastCustom != other.lastCustom || editingCustom != other.editingCustom) add("Stick")
        if (deadZone != other.deadZone) add("DeadZone")
        if (pak != other.pak || gbGame != other.gbGame || gbSave != other.gbSave) add("Pak")
        if (rumbleOn != other.rumbleOn) add("RumbleOn")
        if (rumbleStrength != other.rumbleStrength) add("RumbleStrength")
        addAll(feel.differences(other.feel))
        if (latch != other.latch) add("Tap")
        if (macros != other.macros) add("Macros")
        if (turbo != other.turbo || turboSpeed != other.turboSpeed) add("Turbo")
        if (cHold != other.cHold) add("CHold")
        if (second != other.second) add("Second")
    }

    /** This setup with [rows] ([differences]' names) as [from] has them: a game's own rows over All games'. */
    fun withRowsFrom(from: PlayerSetup, rows: Collection<String>): PlayerSetup = rows.fold(this) { s, r ->
        when (r) {
            "Stick" -> s.copy(stick = from.stick, split = from.split, lastCustom = from.lastCustom, editingCustom = from.editingCustom)
            "DeadZone" -> s.copy(deadZone = from.deadZone)
            "Pak" -> s.copy(pak = from.pak, gbGame = from.gbGame, gbSave = from.gbSave)
            "RumbleOn" -> s.copy(rumbleOn = from.rumbleOn)
            "RumbleStrength" -> s.copy(rumbleStrength = from.rumbleStrength)
            "Tap" -> s.copy(latch = from.latch)
            "Macros" -> s.copy(macros = from.macros)
            "Turbo" -> s.copy(turbo = from.turbo, turboSpeed = from.turboSpeed)
            "CHold" -> s.copy(cHold = from.cHold)
            "Second" -> s.copy(second = from.second)
            in StickFeel.ROWS -> s.copy(feel = s.feel.withRow(r, from.feel))
            else -> N64Button.entries.firstOrNull { it.name == r }?.let { s.withInputs(it, from.inputs(it)) } ?: s
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("device", when (device) {
            DeviceChoice.BuiltIn -> JSONObject().put("kind", "builtin")
            DeviceChoice.None, DeviceChoice.Second -> JSONObject().put("kind", "none")
            is DeviceChoice.Pad -> JSONObject().put("kind", "pad").put("descriptor", device.descriptor).put("name", device.name)
        })
        put("buttons", JSONObject().apply { for (b in N64Button.entries) put(b.name, buttons[b]?.encode() ?: "") })
        put("stick", stick.name)
        put("split", encodeDirections(split))
        put("editingCustom", editingCustom)
        lastCustom?.let { put("lastCustom", it.toJson()) }
        put("deadZone", deadZone)
        put("pak", pak.name)
        put("feel", feel.toJson())
        put("latch", JSONArray().apply { N64Button.entries.filter { it in latch }.forEach { put(it.name) } })
        put("macros", JSONArray().apply { macros.forEach { put(it.toJson()) } })
        put("turbo", JSONArray().apply { N64Button.entries.filter { it in turbo }.forEach { put(it.name) } })
        put("turboSpeed", turboSpeed)
        put("rumbleOn", rumbleOn.name)
        put("rumbleStrength", rumbleStrength)
        put("cHold", cHold?.encode() ?: "")
        put("second", second.toJson())
        if (extra.isNotEmpty()) put("extra", JSONObject().apply {
            for (b in N64Button.entries) extra[b]?.takeIf { it.isNotEmpty() }?.let { l -> put(b.name, JSONArray().apply { l.forEach { put(it.encode()) } }) }
        })
        gbGame?.let { put("gbGame", JSONObject().put("uri", it.uri).put("name", it.name)) }
        gbSave?.let { put("gbSave", JSONObject().put("uri", it.uri).put("name", it.name)) }
    }

    companion object {
        const val DEFAULT_DEAD_ZONE = 10
        /** What can press one N64 button: its own input and up to three more (multimap mockup A4). */
        const val MAX_INPUTS = 4
        val DEAD_ZONE_RANGE = 0..30
        val RUMBLE_RANGE = 10..100

        private fun found(o: JSONObject?) = o?.optString("uri")?.takeIf { it.isNotEmpty() }?.let {
            com.joeysretro.joey64.controls.GameBoyFiles.Found(it, o.optString("name"))
        }

        fun fromJson(o: JSONObject, fallback: PlayerSetup, ids: PadIds.Moving = PadIds.Moving()): PlayerSetup {
            val d = o.optJSONObject("device")
            val device = when (d?.optString("kind")) {
                "builtin" -> DeviceChoice.BuiltIn
                "none" -> DeviceChoice.None
                "pad" -> d.optString("name").let { DeviceChoice.Pad(ids.current(d.optString("descriptor"), it), it) }
                else -> fallback.device
            }
            val bo = o.optJSONObject("buttons")
            val buttons = N64Button.entries.associateWith { b ->
                if (bo == null || !bo.has(b.name)) fallback.buttons[b] else PadInput.decode(bo.optString(b.name))
            }
            // A button the file names keeps only the extras the file has; one it doesn't name keeps the fallback's.
            val eo = o.optJSONObject("extra")
            val extra = N64Button.entries.mapNotNull { b ->
                val l = when {
                    eo != null && eo.has(b.name) -> eo.optJSONArray(b.name)?.let { a -> (0 until a.length()).mapNotNull { PadInput.decode(a.optString(it)) } }.orEmpty()
                    bo != null && bo.has(b.name) -> emptyList()
                    else -> fallback.extra[b].orEmpty()
                }.distinct().take(MAX_INPUTS - 1)
                if (l.isEmpty() || buttons[b] == null) null else b to l
            }.toMap()
            return PlayerSetup(
                device = device,
                buttons = buttons,
                extra = extra,
                stick = StickSource.entries.firstOrNull { it.name == o.optString("stick") } ?: fallback.stick,
                deadZone = o.optInt("deadZone", fallback.deadZone).coerceIn(0, 50),
                pak = Pak.entries.firstOrNull { it.name == o.optString("pak") } ?: fallback.pak,
                feel = o.optJSONObject("feel")?.let { StickFeel.fromJson(it, fallback.feel) } ?: fallback.feel,
                latch = o.optJSONArray("latch")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> LATCHABLE.firstOrNull { it.name == a.optString(i) } }.toSet()
                } ?: fallback.latch,
                macros = o.optJSONArray("macros")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Macro.fromJson(it) } }.take(Macro.MAX)
                } ?: fallback.macros,
                turbo = o.optJSONArray("turbo")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> TURBO_BUTTONS.firstOrNull { it.name == a.optString(i) } }.toSet()
                } ?: fallback.turbo,
                turboSpeed = o.optInt("turboSpeed", fallback.turboSpeed).takeIf { it in TURBO_SPEEDS } ?: fallback.turboSpeed,
                rumbleOn = RumbleOn.entries.firstOrNull { it.name == o.optString("rumbleOn") } ?: fallback.rumbleOn,
                rumbleStrength = o.optInt("rumbleStrength", fallback.rumbleStrength).takeIf { it in RUMBLE_RANGE } ?: fallback.rumbleStrength,
                cHold = if (o.has("cHold")) PadInput.decode(o.optString("cHold")) as? PadInput.Key else fallback.cHold,
                split = readDirections(o),
                editingCustom = o.optBoolean("editingCustom", false),
                lastCustom = o.optJSONObject("lastCustom")?.let { CustomStick.read(it) },
                second = o.optJSONObject("second")?.let { SecondPad.fromJson(it) } ?: fallback.second,
                gbGame = if (o.has("gbGame")) found(o.optJSONObject("gbGame")) else fallback.gbGame,
                gbSave = if (o.has("gbSave")) found(o.optJSONObject("gbSave")) else fallback.gbSave,
            )
        }
    }
}

/** All four players. Player 1 plays with this device's own controls by default; 2-4 have none. */
data class ControlsSet(val players: List<PlayerSetup>) {
    init { require(players.size == 4) }

    fun with(player: Int, setup: PlayerSetup) = ControlsSet(players.toMutableList().also { it[player] = setup })

    fun toJson(): JSONObject = JSONObject().put("version", 1).put("players", JSONArray().apply { players.forEach { put(it.toJson()) } })

    companion object {
        fun defaults(): ControlsSet = ControlsSet(List(4) { i ->
            AutoMap.byPosition(if (i == 0) DeviceChoice.BuiltIn else DeviceChoice.None, AutoMap.FaceCodes.POSITION)
        })

        fun fromJson(o: JSONObject): ControlsSet {
            val d = defaults()
            val a = o.optJSONArray("players") ?: return d
            val ids = PadIds.Moving()
            return ControlsSet(List(4) { i -> a.optJSONObject(i)?.let { PlayerSetup.fromJson(it, d.players[i], ids) } ?: d.players[i] })
        }
    }
}

/** What a hotkey does (Hotkeys page; seven more in the hotkeys mockup, 2026-11-07). */
enum class HotkeyAction(@StringRes val label: Int, /** null: not set until the user picks a button. */ val default: Int?, /** Pressed on its own by default, without the hotkey button ([Hotkeys.alone] has the user's choice). */ val aloneByDefault: Boolean = false) {
    Save(R.string.hotkeys_action_save, KeyEvent.KEYCODE_BUTTON_R1),
    Load(R.string.hotkeys_action_load, KeyEvent.KEYCODE_BUTTON_L1),
    NextSlot(R.string.hotkeys_action_next_slot, KeyEvent.KEYCODE_DPAD_RIGHT),
    PrevSlot(R.string.hotkeys_action_prev_slot, KeyEvent.KEYCODE_DPAD_LEFT),
    /** 5% steps, saved as Settings › Audio's Volume (the game's own if it has one). */
    VolumeUp(R.string.hotkeys_action_volume_up, KeyEvent.KEYCODE_DPAD_UP),
    VolumeDown(R.string.hotkeys_action_volume_down, KeyEvent.KEYCODE_DPAD_DOWN),
    /** Settings › Audio's All games Mute. */
    Mute(R.string.hotkeys_action_mute, null),
    /** Resolution one step up or down for this play only, parallel-RDP only. */
    UpscaleUp(R.string.hotkeys_action_upscale_up, null),
    UpscaleDown(R.string.hotkeys_action_upscale_down, null),
    /** Steps through the shaders and presets for this play (Picture mockup 2026-11-08). Not set by default. */
    NextShader(R.string.hotkeys_action_next_shader, null),
    /** The shader off for this play, and on again. Not set by default. */
    ShaderToggle(R.string.hotkeys_action_shader_toggle, null),
    HdrToggle(R.string.hotkeys_action_hdr_toggle, null),
    /** The game's own textures for this play, and its texture pack again. Not set by default. */
    TexPackToggle(R.string.hotkeys_action_texpack_toggle, null),
    PauseMenu(R.string.hotkeys_action_pause_menu, KeyEvent.KEYCODE_BACK, aloneByDefault = true),
    /** Stops the game with no menu until pressed again. */
    Pause(R.string.hotkeys_action_pause, null),
    /** Paused: one more frame, still paused. Running: pauses, as Pause does (2026-11-07, next to Pause). */
    FrameAdvance(R.string.hotkeys_action_frame_advance, null),
    /** Hotkey button + R2 (2026-11-07; was R3 on its own). */
    FastForward(R.string.hotkeys_action_fast_forward, KeyEvent.KEYCODE_BUTTON_R2),
    /** Fast while held, whatever [Hotkeys.ffMode] says, at the same speed; on its own once a button is picked. */
    FastForwardHold(R.string.hotkeys_action_fast_forward_hold, null, aloneByDefault = true),
    /** Slows the game to [Hotkeys.slowSpeed] (Slow motion and Rewind mockup, 2026-11-08). Not set by default. */
    SlowMotion(R.string.hotkeys_action_slow_motion, null),
    /** Held: the game goes back in time while [Hotkeys.rewindOn] records (same mockup). Hotkey button + L2, the mirror of Fast-forward. */
    Rewind(R.string.hotkeys_action_rewind, KeyEvent.KEYCODE_BUTTON_L2),
    /** Not set by default (2026-11-13; was hotkey button + Y). */
    Screenshot(R.string.hotkeys_action_screenshot, null),
    /** Steps Settings › On screen › Stats: Off, Simple, Full, Custom (Stats overlay mockup, 2026-11-07). */
    Stats(R.string.hotkeys_action_stats, KeyEvent.KEYCODE_BUTTON_X),
    /** Opens the pause menu's Achievements page; B goes back to the game. */
    Achievements(R.string.hotkeys_action_achievements, null),
    /** Turbo and undo mockups (2026-11-08): all Not set. */
    UndoLoad(R.string.hotkeys_action_undo_load, null),
    UndoSave(R.string.hotkeys_action_undo_save, null),
    Turbo(R.string.hotkeys_action_turbo, null),
    /**
     * 2026-11-13 (a hotkey option, no mockup): for players whose stick is on the D-pad, the D-pad
     * works as the N64 D-pad until pressed again, for this play only. Not set by default.
     */
    DPadSwap(R.string.hotkeys_action_d_pad_swap, null),
    /** Held for as long as the buttons are (2026-11-07). Not set by default (2026-11-13; was hotkey button + L3). */
    GameShark(R.string.hotkeys_action_game_shark, null),
    /** Not set by default (2026-11-07). */
    Reset(R.string.hotkeys_action_reset, null),
    /** Hotkey button + Start (2026-11-07; was + B, and Start was Reset). */
    Quit(R.string.hotkeys_action_quit, KeyEvent.KEYCODE_BUTTON_START),
}

/** How the fast-forward hotkey works (fast-forward popup, 2026-11-07). */
enum class FastForwardMode(@StringRes val label: Int, @StringRes val detail: Int, val experimental: Boolean = false) {
    Toggle(R.string.hotkeys_mode_toggle, R.string.hotkeys_mode_toggle_detail),
    Hold(R.string.hotkeys_mode_hold, R.string.hotkeys_mode_hold_detail),
    Adaptive(R.string.hotkeys_mode_adaptive, R.string.hotkeys_mode_adaptive_detail, experimental = true),
}

/** How the slow motion hotkey works (Slow motion and Rewind mockup, 2026-11-08): no Adaptive. */
enum class SlowMode(@StringRes val label: Int, @StringRes val detail: Int) {
    Toggle(R.string.hotkeys_mode_toggle, R.string.hotkeys_mode_toggle_detail),
    Hold(R.string.hotkeys_mode_hold, R.string.hotkeys_mode_hold_detail),
}

/** Where Quit game goes after the auto slot is written (Quit game popup, 2026-11-07). */
enum class QuitTo(@StringRes val label: Int, @StringRes val detail: Int, @StringRes val menuRow: Int) {
    Library(R.string.hotkeys_quit_to_library, R.string.hotkeys_quit_to_library_detail, R.string.hotkeys_quit_to_library_row),
    Exit(R.string.hotkeys_quit_to_exit, R.string.hotkeys_quit_to_exit_detail, R.string.hotkeys_quit_to_exit_row),
}

/** The hotkey button (held) and each hotkey's second button; null is cleared. */
data class Hotkeys(
    val button: Int = KeyEvent.KEYCODE_BUTTON_SELECT,
    val keys: Map<HotkeyAction, Int?> = HotkeyAction.entries.associateWith { it.default },
    val ffMode: FastForwardMode = FastForwardMode.Toggle,
    /** Fast-forward's top speed in percent, one of [FF_SPEEDS] or typed ([FF_RANGE]); [FF_NO_LIMIT]: as fast as the device can. */
    val ffSpeed: Int = FF_SPEED_DEFAULT,
    val quitTo: QuitTo = QuitTo.Library,
    val slowMode: SlowMode = SlowMode.Toggle,
    /** Slow motion's speed in percent, in [SLOW_RANGE]. */
    val slowSpeed: Int = SLOW_SPEED_DEFAULT,
    /** Rewind records while playing (Off by default: it takes memory and a little work every frame). */
    val rewindOn: Boolean = false,
    /** How far back rewind can go, one of [REWIND_SECONDS]. */
    val rewindSeconds: Int = REWIND_SECONDS_DEFAULT,
    /** Frames between the moments rewind keeps, one of [REWIND_STEPS]. */
    val rewindEvery: Int = REWIND_EVERY_DEFAULT,
    /** The hotkeys pressed on their own, without [button] ("Needs the hotkey button" Off). */
    val alone: Set<HotkeyAction> = ALONE_DEFAULT,
) {
    fun isAlone(a: HotkeyAction) = a in alone

    /** [pad]'s buttons (each controller has its own) with these speeds, modes and Quit game's choice (one for them all). */
    fun withButtonsOf(pad: Hotkeys) = copy(button = pad.button, keys = pad.keys, alone = pad.alone)

    /** Settings › Emulation's Speed rows back to their defaults, the keys kept (Reset Emulation; code audit 4, E1-M3). */
    fun withSpeedDefaults(): Hotkeys = Hotkeys().let { d ->
        copy(ffSpeed = d.ffSpeed, ffMode = d.ffMode, slowSpeed = d.slowSpeed, slowMode = d.slowMode, rewindOn = d.rewindOn, rewindSeconds = d.rewindSeconds)
    }

    /** Adaptive needs a button with pressure (an analog trigger); on any other it works like Hold. */
    val ffAdaptive: Boolean get() = ffMode == FastForwardMode.Adaptive && hasPressure(keys[HotkeyAction.FastForward])

    fun actionFor(keyCode: Int, alone: Boolean): HotkeyAction? =
        HotkeyAction.entries.firstOrNull { isAlone(it) == alone && keys[it] == keyCode }

    /**
     * [a] gets [code]; a hotkey that had the same press (same button, same need for the hotkey button) goes to Not set.
     * The hotkey button's own key is refused (it read "L3 + L3", which can't be pressed; 2026-11-12).
     */
    fun withKey(a: HotkeyAction, code: Int?): Hotkeys =
        if (code != null && code == button) this else copy(keys = keys.mapValues { (b, v) -> if (b == a) code else if (code != null && v == code && isAlone(b) == isAlone(a)) null else v })

    /**
     * [code] becomes the hotkey button; a hotkey on that key goes to Not set (2026-11-12: GameShark is on
     * L3 and L3 is picked as the hotkey button, so GameShark unsets and the hotkey button becomes L3).
     */
    fun withButton(code: Int): Hotkeys = copy(button = code, keys = keys.mapValues { (_, v) -> if (v == code) null else v })

    /** [a] pressed on its own, or with the hotkey button; a hotkey that then has the same press goes to Not set. */
    fun withAlone(a: HotkeyAction, on: Boolean): Hotkeys {
        val h = copy(alone = if (on) alone + a else alone - a)
        return h.withKey(a, keys[a])
    }

    fun toJson(): JSONObject = JSONObject().put("version", VERSION).put("button", button)
        .put("ffMode", ffMode.name).put("ffSpeed", ffSpeed).put("quitTo", quitTo.name)
        .put("slowMode", slowMode.name).put("slowSpeed", slowSpeed)
        .put("rewindOn", rewindOn).put("rewindSeconds", rewindSeconds).put("rewindEvery", rewindEvery)
        .put("keys", JSONObject().apply { for (a in HotkeyAction.entries) put(a.name, keys[a] ?: -1) })
        .put("alone", org.json.JSONArray().apply { for (a in HotkeyAction.entries) if (a in alone) put(a.name) })

    companion object {
        /**
         * 3 (2026-11-07): fast-forward hotkey button + R2 (was R3 on its own; version 2 had none),
         * Quit + Start (was + B), Reset not set (was + Start). Files before it saved every default, so
         * those old defaults are moved; anything else the user picked stays.
         * 5 (2026-11-13): Screenshot and the GameShark button Not set (were hotkey button + Y and + L3); a file before
         * it that still has those old defaults gets them cleared.
         */
        const val VERSION = 5
        val ALONE_DEFAULT: Set<HotkeyAction> = HotkeyAction.entries.filter { it.aloneByDefault }.toSet()
        /** Fast-forward's No limit, the choice after 400%. A version without it reads it as the default. */
        const val FF_NO_LIMIT = 0
        val FF_SPEEDS = (125..400 step 25).toList() + FF_NO_LIMIT
        val FF_RANGE = 125..400
        const val FF_SPEED_DEFAULT = 400
        val SLOW_RANGE = 20..90
        const val SLOW_SPEED_DEFAULT = 50
        val REWIND_SECONDS = listOf(10, 30, 60, 120, 300)
        const val REWIND_SECONDS_DEFAULT = 60
        val REWIND_STEPS = listOf(1, 2, 4)
        const val REWIND_EVERY_DEFAULT = 2
        /** About what one kept moment takes, packed (Thor 2026-11-08: 15-82 KB; Conker 80, GoldenEye 62, SM64 16). */
        const val REWIND_KB_PER_MOMENT = 80

        /** "400%", or "No limit". */
        fun ffSpeedLabel(words: Words, percent: Int) =
            if (percent == FF_NO_LIMIT) words.get(R.string.hotkeys_ff_no_limit) else words.get(R.string.emulation_percent, percent)

        /** "10 s", "1 min", "2 min". */
        fun rewindSecondsLabel(words: Words, s: Int) =
            if (s < 60) words.get(R.string.hotkeys_rewind_seconds, s) else words.get(R.string.hotkeys_rewind_minutes, s / 60)

        /** "Every frame", "Every 2 frames". */
        fun rewindEveryLabel(words: Words, n: Int) = words.plural(R.plurals.hotkeys_rewind_every, n, n)

        /** About how much memory rewind takes for [seconds] at one moment every [every] frames (60 a second), in MB. */
        fun rewindMb(seconds: Int, every: Int): Int = (seconds * 60 / every * REWIND_KB_PER_MOMENT + 512) / 1024

        /** L2 and R2: the buttons that are analog triggers on a pad with them (BRAKE/LTRIGGER, GAS/RTRIGGER). */
        fun hasPressure(code: Int?) = code == KeyEvent.KEYCODE_BUTTON_L2 || code == KeyEvent.KEYCODE_BUTTON_R2

        /**
         * Adaptive's speed in percent for a trigger pressed [depth] (0 to 1): normal speed up to [top] at a full press.
         * With No limit it goes up to 400%, and a full press has none.
         */
        fun adaptiveSpeed(depth: Float, top: Int): Int {
            val d = ((depth - 0.1f) / 0.85f).coerceIn(0f, 1f)
            if (top == FF_NO_LIMIT) return if (d >= 1f) FF_NO_LIMIT else (100 + (FF_SPEED_DEFAULT - 100) * d).toInt()
            return (100 + (top - 100) * d).toInt()
        }

        private fun migrated(a: HotkeyAction, v: Int?): Int? = when (a) {
            HotkeyAction.FastForward -> a.default  // it was a button on its own; now it's a hotkey
            HotkeyAction.Reset -> v.takeIf { it != KeyEvent.KEYCODE_BUTTON_START }
            HotkeyAction.Quit -> if (v == KeyEvent.KEYCODE_BUTTON_B) a.default else v
            else -> v
        }

        /** Version 5's move: the old defaults of the two actions that are Not set now (with the hotkey button, as they were). */
        private fun unmapped5(a: HotkeyAction, v: Int?, alone: Boolean): Int? = when {
            alone -> v
            a == HotkeyAction.Screenshot && v == KeyEvent.KEYCODE_BUTTON_Y -> null
            a == HotkeyAction.GameShark && v == KeyEvent.KEYCODE_BUTTON_THUMBL -> null
            else -> v
        }

        fun fromJson(o: JSONObject): Hotkeys {
            val d = Hotkeys()
            val k = o.optJSONObject("keys")
            // Version 4 only added actions and "alone"; the moves are for files before 3.
            val old = o.optInt("version", 1) < 3
            val aloneArr = o.optJSONArray("alone")
            val alone = if (aloneArr == null) ALONE_DEFAULT
                else (0 until aloneArr.length()).mapNotNull { i -> HotkeyAction.entries.firstOrNull { it.name == aloneArr.optString(i) } }.toSet() +
                    ALONE_DEFAULT.filter { k != null && !k.has(it.name) } // an action the file is older than
            val keys = HotkeyAction.entries.associateWith { a ->
                if (k == null || !k.has(a.name)) a.default else k.optInt(a.name, -1).takeIf { it >= 0 }
            }
            var picked = if (!old || k == null) keys else keys.mapValues { (a, v) -> if (k.has(a.name)) migrated(a, v) else v }
            if (k != null && o.optInt("version", 1) < 5) picked = picked.mapValues { (a, v) -> unmapped5(a, v, a in alone) }
            // A file from before an action existed gets its default, unless the user already gave that button to another.
            if (k != null) for (a in HotkeyAction.entries) if (!k.has(a.name) && a.default != null &&
                picked.any { (b, v) -> b != a && (b in alone) == (a in alone) && v == a.default }) picked = picked + (a to null)
            val button = o.optInt("button", d.button)
            // Saved before the hotkey button cleared its own key: that action couldn't be pressed ("L3 + L3"), so it's
            // Not set, as picking the button now leaves it (2026-11-12).
            picked = picked.mapValues { (_, v) -> if (v == button) null else v }
            return Hotkeys(
                button = button,
                keys = picked,
                ffMode = FastForwardMode.entries.firstOrNull { it.name == o.optString("ffMode") } ?: d.ffMode,
                ffSpeed = o.optInt("ffSpeed", d.ffSpeed).takeIf { it in FF_RANGE || it == FF_NO_LIMIT } ?: d.ffSpeed,
                quitTo = QuitTo.entries.firstOrNull { it.name == o.optString("quitTo") } ?: d.quitTo,
                slowMode = SlowMode.entries.firstOrNull { it.name == o.optString("slowMode") } ?: d.slowMode,
                slowSpeed = o.optInt("slowSpeed", d.slowSpeed).takeIf { it in SLOW_RANGE } ?: d.slowSpeed,
                rewindOn = o.optBoolean("rewindOn", d.rewindOn),
                rewindSeconds = o.optInt("rewindSeconds", d.rewindSeconds).takeIf { it in REWIND_SECONDS } ?: d.rewindSeconds,
                rewindEvery = o.optInt("rewindEvery", d.rewindEvery).takeIf { it in REWIND_STEPS } ?: d.rewindEvery,
                alone = alone,
            )
        }
    }
}
