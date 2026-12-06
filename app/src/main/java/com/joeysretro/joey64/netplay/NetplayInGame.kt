package com.joeysretro.joey64.netplay

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.launcher.text.Words

/**
 * What the game screen reads from the netplay room four times a second ([com.joeysretro.joey64.NativeBridge.netplayInfo]),
 * for the in-game netplay screens (approved mockup 2026-11-10, scratchpad build_netplay3.py / netplay3_mock.png,
 * "Approve as drawn"; room lost: OK only).
 */
data class NetInfo(
    val inRoom: Boolean,
    val hosting: Boolean,
    /** Players in the room, bit 0 = player 1 (the host only knows it). */
    val joined: Int,
    /** The games no longer match (the room's CP0 check). */
    val outOfStep: Boolean,
    /** Players who left, bit 0 = player 1. */
    val left: Int,
    /** The player (1-4) whose pause menu has the game stopped, 0 for none. */
    val pausedBy: Int,
    /** The player (1-4) the game is waiting for (their input is late), 0 for none. */
    val waitingFor: Int,
    /** This game's own player (1-4), 0 when the bridge doesn't say (an older one). */
    val me: Int = 0,
    /** The room's input delay in frames (the host's, or the one this joiner was given), 0 when not known. */
    val delay: Int = 0,
) {
    companion object {
        val OFF = NetInfo(false, false, 0, false, 0, 0, 0, 0)

        fun of(v: IntArray?): NetInfo {
            if (v == null || v.size < 4 || v[0] == 0) return OFF
            return NetInfo(true, v[1] != 0, v[2], v[3] and 1 != 0, (v[3] shr 1) and 0xF,
                v.getOrElse(4) { 0 }, v.getOrElse(5) { 0 }, v.getOrElse(6) { 0 }, v.getOrElse(7) { 0 })
        }
    }

    /** Players 1-4 in [mask] (bit 0 = player 1). */
    fun playersIn(mask: Int) = (1..4).filter { mask and (1 shl (it - 1)) != 0 }
}

object NetplayWords {
    /** "Player 2", "Players 1 and 3", "Players 1, 2 and 4". */
    fun players(words: Words, list: List<Int>): String = when (list.size) {
        0 -> ""
        1 -> words.get(R.string.netplay_player, list[0])
        else -> words.get(R.string.netplay_players, list.dropLast(1).joinToString(words.get(R.string.netplay_list_separator)) + words.get(R.string.controls_list_and) + list.last())
    }

    /** Screen 2: the line under the pauser's menu title. [others]: the other players, when known (the host knows them). */
    fun waitingForYou(words: Words, others: List<Int>): String = when (others.size) {
        0 -> words.get(R.string.netplay_waiting_for_you_all)
        1 -> words.get(R.string.netplay_waiting_for_you_one, others[0])
        else -> words.get(R.string.netplay_waiting_for_you_many, players(words, others))
    }

    /** Screen 1: "Player 2 paused the game". */
    fun pausedTitle(words: Words, player: Int) = words.get(R.string.netplay_paused_title, player)
    /** Screen 1's text after the player's name ("**Sam (Odin 3)** opened their menu. ..."); "They" before the room's list arrives. */
    fun pausedText(words: Words) = words.get(R.string.netplay_paused_text)

    /** Screen 3: "Waiting for Player 3" / "Player 3's connection is slow". */
    fun waitingTitle(words: Words, player: Int) = words.get(R.string.netplay_waiting_title, player)
    fun slowLine(words: Words, player: Int, name: String? = null) = words.get(R.string.netplay_slow_line, name ?: words.get(R.string.netplay_player, player))

    /** Screen 6: the pop-up and greyed rows. */
    fun blocked(words: Words) = words.get(R.string.netplay_blocked)

    /**
     * What a hotkey that does nothing in a room says (screen 6: "every player has to stay in step"), or null for one that
     * works in a room. Pause works: it pauses everyone, as the pause menu does.
     */
    @StringRes fun blockedLine(action: HotkeyAction): Int? = when (action) {
        HotkeyAction.Save, HotkeyAction.Load, HotkeyAction.UndoLoad, HotkeyAction.UndoSave -> R.string.netplay_blocked_states
        HotkeyAction.Reset -> R.string.netplay_blocked_reset
        HotkeyAction.FastForward -> R.string.netplay_blocked_ff
        HotkeyAction.SlowMotion -> R.string.netplay_blocked_slow
        HotkeyAction.Rewind -> R.string.netplay_blocked_rewind
        HotkeyAction.FrameAdvance -> R.string.netplay_blocked_frame_advance
        HotkeyAction.GameShark -> R.string.netplay_blocked_gameshark
        // A room renders at 1x (Joey 2026-11-10: "Keep netplay to 1x only, same way we turn off runahead").
        HotkeyAction.UpscaleUp, HotkeyAction.UpscaleDown -> R.string.netplay_blocked_upscale
        else -> null
    }

    /** Screen 5. */
    fun outOfStepTitle(words: Words) = words.get(R.string.netplay_out_of_step_title)
    fun outOfStepText(words: Words) = words.get(R.string.netplay_out_of_step_text)

    /** The pause menu's Quit row in a room. */
    fun leave(words: Words) = words.get(R.string.netplay_leave)
    /** The host's Out of step choice in place of Leave the room (the room closes with the host). */
    fun endForEveryone(words: Words) = words.get(R.string.netplay_end_for_everyone)

    /** Player-left popup (approved 2026-11-05, unchanged in v2) without its Wait row: rejoin isn't built (Joey 2026-11-10: after the first testing build). */
    fun leftTitle(words: Words, player: Int, name: String? = null) = words.get(R.string.netplay_left_title, name ?: words.get(R.string.netplay_player, player))
    fun leftText(words: Words, player: Int) = words.get(R.string.netplay_left_text, player)

    /**
     * This device's player in the room: 1 when it hosts (N64_NETPLAY_SERVE joins as player 1), else the third field of
     * N64_NETPLAY ("host:port:player"); 0 when it can't tell.
     */
    fun myPlayer(hosting: Boolean, joinEnv: String?, fromBridge: Int = 0): Int = if (fromBridge in 1..4) fromBridge else
        if (hosting) 1 else joinEnv?.split(':')?.getOrNull(2)?.trim()?.toIntOrNull()?.takeIf { it in 1..4 } ?: 0
}
