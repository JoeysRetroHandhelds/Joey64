package com.joeysretro.joey64.controls

import com.joeysretro.joey64.R
import android.view.KeyEvent
import org.json.JSONObject

/**
 * Player 1's second N64 controller (two controllers drawing 2026-12-26): games in which one player holds two, one stick to
 * move and one to look. Player 1's own controller then plays ports 1 and 2. Off until it's turned on, for all games or one.
 *
 * [first] and [second] turn Player 1's setup into the two that play ([ControlsSet.playing]); what is saved stays as it was, so
 * Off gives back the buttons as they were.
 */
data class SecondPad(
    val on: Boolean = false,
    /** Which stick is controller 1's; the other is controller 2's. */
    val firstOnRight: Boolean = true,
    val z1: PadInput.Key? = PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2),
    val z2: PadInput.Key? = PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2),
    /** Controller 2's other buttons, none at first: Z is what these games read there. */
    val more: Map<N64Button, PadInput.Key> = emptyMap(),
    val c: CButtons = CButtons.DPad,
) {
    /** Controller 1's C buttons while both sticks are taken. */
    enum class CButtons {
        DPad,
        /** The keys Controls has for them; what they had on a stick goes. */
        Own,
        None,
    }

    val stick1 get() = if (firstOnRight) StickSource.RightStick else StickSource.LeftStick
    val stick2 get() = if (firstOnRight) StickSource.LeftStick else StickSource.RightStick

    /** The keys that are this row's alone: no other N64 button of either controller has them. */
    private val taken: Set<PadInput> get() = setOfNotNull<PadInput>(z1, z2) + more.values

    /** Controller 1 of [s]: its buttons less what the sticks, the two Z and controller 2 use. */
    fun first(s: PlayerSetup): PlayerSetup {
        val gone = taken
        val hold = if (c == CButtons.Own) s.cHold?.takeIf { it !in gone } else null
        var r = s.copy(stick = stick1, cHold = hold)
        for (b in N64Button.entries) {
            var l = s.inputs(b).filter { it is PadInput.Key && it !in gone }
            if (b in N64Button.C) l = when (c) {
                CButtons.DPad -> listOfNotNull(DPAD_C[b]?.takeIf { it !in gone })
                // A key other buttons share is a C button only with the hold, which may have gone to one of the two Z.
                CButtons.Own -> if (s.cHold != null && hold == null) emptyList() else l
                CButtons.None -> emptyList()
            } else if (c == CButtons.DPad) l = l.filter { it !in DPAD_C.values }
            if (b == N64Button.Z) l = listOfNotNull(z1)
            r = r.withInputs(b, l)
        }
        return r
    }

    /** Controller 2 of [s]'s player: its stick and buttons, with [port2]'s pak. Shaken as Player 1's own. */
    fun second(s: PlayerSetup, port2: PlayerSetup): PlayerSetup = PlayerSetup(
        device = DeviceChoice.Second,
        buttons = N64Button.entries.associateWith { if (it == N64Button.Z) z2 else more[it] },
        stick = stick2, deadZone = s.deadZone,
        // Inverted is for looking: the stick that moves stays as it is.
        feel = if (firstOnRight) s.feel.copy(invert = StickInvert.Off) else s.feel,
        pak = port2.pak, gbGame = port2.gbGame, gbSave = port2.gbSave,
        rumbleOn = s.rumbleOn, rumbleStrength = s.rumbleStrength,
    )

    fun withZ1(k: PadInput.Key?) = without(k).copy(z1 = k)
    fun withZ2(k: PadInput.Key?) = without(k).copy(z2 = k)
    /** Controller 2's [b] on [k]; Z is [withZ2]'s. */
    fun withMore(b: N64Button, k: PadInput.Key?): SecondPad = without(k).let { it.copy(more = if (k == null) it.more - b else it.more + (b to k)) }

    /** One key presses one thing here: picking it takes it from what had it. */
    private fun without(k: PadInput.Key?) = if (k == null) this
        else copy(z1 = z1.takeIf { it != k }, z2 = z2.takeIf { it != k }, more = more.filterValues { it != k })

    fun toJson(): JSONObject = JSONObject().put("on", on).put("firstOnRight", firstOnRight).put("z1", z1?.encode() ?: "").put("z2", z2?.encode() ?: "")
        .put("more", JSONObject().apply { more.forEach { (b, k) -> put(b.name, k.encode()) } }).put("c", c.name)

    companion object {
        /** The buttons "More buttons for controller 2" offers: all but Z. */
        val MORE: List<N64Button> = N64Button.entries.filter { it != N64Button.Z }

        private val DPAD_C: Map<N64Button, PadInput> = mapOf(
            N64Button.CUp to PadInput.Key(KeyEvent.KEYCODE_DPAD_UP), N64Button.CDown to PadInput.Key(KeyEvent.KEYCODE_DPAD_DOWN),
            N64Button.CLeft to PadInput.Key(KeyEvent.KEYCODE_DPAD_LEFT), N64Button.CRight to PadInput.Key(KeyEvent.KEYCODE_DPAD_RIGHT))

        fun fromJson(o: JSONObject): SecondPad {
            val d = SecondPad()
            fun key(name: String, or: PadInput.Key?) = if (o.has(name)) PadInput.decode(o.optString(name)) as? PadInput.Key else or
            val m = o.optJSONObject("more")
            return SecondPad(o.optBoolean("on", false), o.optBoolean("firstOnRight", true), key("z1", d.z1), key("z2", d.z2),
                if (m == null) emptyMap() else MORE.mapNotNull { b -> (PadInput.decode(m.optString(b.name)) as? PadInput.Key)?.let { b to it } }.toMap(),
                CButtons.entries.firstOrNull { it.name == o.optString("c") } ?: d.c)
        }
    }
}

/**
 * The players as they play: with Player 1's second controller on, port 1 and port 2 are both theirs, and whoever Controls has
 * as Player 2 sits this out. [alone] false (a netplay room, where port 2 is someone else's): as saved.
 */
fun ControlsSet.playing(alone: Boolean = true): ControlsSet {
    val s = players[0]
    if (!alone || players[1].plugged || !s.second.on || s.device == DeviceChoice.None) return this
    return with(0, s.second.first(s)).with(1, s.second.second(s, players[1]))
}

/** As the pages list the players: Player 2's row says the second controller is Player 1's ([playing]), their pak and buttons as saved. */
fun ControlsSet.listed(twoSticks: Boolean): ControlsSet =
    if (playing(twoSticks) === this) this else with(1, players[1].copy(device = DeviceChoice.Second))

/** What to pick in the game's own menu, for the games checked with a second controller (USA versions, 2026-12-26), by game code. */
enum class SecondPadTip(val code: String, @androidx.annotation.StringRes val title: Int, @androidx.annotation.StringRes val text: Int) {
    GoldenEye("NGE", R.string.second_pad_ge, R.string.second_pad_ge_tip),
    PerfectDark("NPD", R.string.second_pad_pd, R.string.second_pad_pd_tip),
    Robotron("NRX", R.string.second_pad_robotron, R.string.second_pad_robotron_tip);

    companion object {
        /** USA and Europe: the same game in the same words. Star Wars Episode I: Racer isn't here: its two controllers are in ports 1 and 3. */
        fun of(gameCode: String?): SecondPadTip? = gameCode?.takeIf { it.length == 4 && it[3] in "EP" }?.let { g -> entries.firstOrNull { g.startsWith(it.code) } }
    }
}
