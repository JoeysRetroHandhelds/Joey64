package com.joeysretro.joey64.controls

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import org.json.JSONObject

/**
 * Controls › Connecting (newpad3 mockup 2026-11-17, joey64-notes docs/img/newpad3.png): what
 * happens when a controller connects, the same for every game on this device, in `files/controls/connecting.json`. The
 * same two rows are at the foot of the new controller card ([NewPadCard]).
 */
enum class AskWhen(@StringRes val label: Int, @StringRes val detail: Int) {
    Once(R.string.connecting_ask_once, R.string.connecting_ask_once_detail),
    Every(R.string.connecting_ask_every, R.string.connecting_ask_every_detail),
    Never(R.string.connecting_ask_never, R.string.connecting_ask_never_detail),
}

/** Where the built-in controls go when a controller takes their player. */
enum class BuiltInTaken(@StringRes val label: Int, @StringRes val detail: Int) {
    Move(R.string.connecting_builtin_move, R.string.connecting_builtin_move_detail),
    Off(R.string.connecting_builtin_off, R.string.connecting_builtin_off_detail),
}

data class ConnectSettings(val ask: AskWhen = AskWhen.Every, val builtIn: BuiltInTaken = BuiltInTaken.Move) {
    fun toJson(): JSONObject = JSONObject().put("ask", ask.name).put("builtIn", builtIn.name)

    companion object {
        @StringRes val ASK_HELP = R.string.connecting_ask_help
        @StringRes val BUILT_IN_HELP = R.string.connecting_builtin_help
        @StringRes val TAB_HELP = R.string.connecting_tab_help

        fun fromJson(o: JSONObject) = ConnectSettings(
            AskWhen.entries.firstOrNull { it.name == o.optString("ask") } ?: AskWhen.Every,
            BuiltInTaken.entries.firstOrNull { it.name == o.optString("builtIn") } ?: BuiltInTaken.Move)
    }
}

/**
 * The new controller card's rows and what a pick does, for a controller ([pad]) that connected. [seen]: Joey64 has seen it
 * before (the card then says "<name> connected", Ask every time). [layout]: Auto map's name for it, or null (by position).
 * [own]: it had a player before, so its own buttons come with it (the card says so). [second]: Player 2 plays as player 1's second
 * controller, so nothing is given to them here; what's saved for them stays.
 */
class NewPadCard(val set: ControlsSet, val pad: DeviceChoice.Pad, val seen: Boolean, val layout: String?, val settings: ConnectSettings, val own: Boolean = false,
                 val second: Boolean = false) {
    /** One player row: [player] 0-3, [who] has it now, [detail] what giving it this controller does. [open] false: it can't
     *  be given one now, [detail] says why. */
    data class Row(val player: Int, val label: String, val who: String, val detail: String?, val open: Boolean = true)

    private fun open(p: Int) = p != 1 || !second
    private fun free(but: Int = -1): Int = (0..3).firstOrNull { it != but && open(it) && set.players[it].device == DeviceChoice.None } ?: -1

    /** The card's title, in English for the log. */
    val logTitle = if (seen) "${pad.name} connected" else "New controller: ${pad.name}"
    fun title(words: Words) = if (seen) words.get(R.string.connecting_card_title_seen, pad.name) else words.get(R.string.connecting_card_title_new, pad.name)
    /** [inGame]: a seen controller's Not now leaves it unused for the play there; in the library it changes nothing (W1, 2026-12-14). */
    fun notNowDetail(words: Words, inGame: Boolean = true) = words.get(when {
        !seen -> R.string.connecting_card_not_now_new
        inGame -> R.string.connecting_card_not_now_seen
        else -> R.string.connecting_card_not_now_seen_library })

    /** The player that has this controller now, or -1. */
    val current = set.players.indexOfFirst { same(it.device, pad) }

    /**
     * The row ticked and focused first: a controller seen before, the player it has (its last); a new one, Player 1 unless a controller
     * someone picked has it, else the next free player (2026-11-17).
     */
    val focus: Int = when {
        seen && current >= 0 && open(current) -> current
        set.players[0].device !is DeviceChoice.Pad -> 0
        else -> free().coerceAtLeast(0)
    }

    /** The rows, the focused one first and the rest in order (the mockup's screen 6). */
    fun rows(words: Words): List<Row> = (listOf(focus) + (0..3).filter { it != focus }).map { row(words, it) }

    private fun who(words: Words, d: DeviceChoice) = when (d) {
        DeviceChoice.BuiltIn -> words.get(R.string.connecting_card_built_in)
        DeviceChoice.None, DeviceChoice.Second -> words.get(R.string.connecting_card_free)
        is DeviceChoice.Pad -> d.name
    }

    private fun row(words: Words, p: Int): Row {
        if (!open(p)) return Row(p, words.get(R.string.controls_player_n, p + 1), words.get(R.string.second_pad_player1s), words.get(R.string.second_pad_p2_help), open = false)
        val d = set.players[p].device
        val dest = movesTo(p)
        val detail = when {
            same(d, pad) -> R.string.connecting_card_last_time.takeIf { seen && p == focus }?.let { words.get(it) }
            d == DeviceChoice.BuiltIn -> words.get(if (dest >= 0) R.string.connecting_card_builtin_moves_alone else R.string.connecting_card_builtin_off_alone, dest + 1)
            d is DeviceChoice.Pad -> if (dest >= 0) words.get(R.string.connecting_card_takes_moves, d.name, dest + 1)
                else words.get(R.string.connecting_card_takes_no_player, d.name)
            p == focus -> words.get(R.string.connecting_card_next_free).takeIf { p != 0 || set.players.none { it.device == DeviceChoice.BuiltIn } }
            settings.builtIn == BuiltInTaken.Move && set.players.any { it.device == DeviceChoice.BuiltIn } &&
                p == free() -> words.get(R.string.connecting_card_alongside)
            else -> null
        }
        return Row(p, words.get(R.string.controls_player_n, p + 1), who(words, d), detail)
    }

    /** Where player [p]'s controller goes when this one takes [p]: a player, or -1 (it has none then). */
    fun movesTo(p: Int): Int {
        val d = set.players[p].device
        if (d == DeviceChoice.None || same(d, pad)) return -1
        if (d == DeviceChoice.BuiltIn && settings.builtIn == BuiltInTaken.Off) return -1
        if (current >= 0 && open(current)) return current // a swap: it takes this controller's old player
        return free(but = p)
    }

    /**
     * The set after this controller is given to [p] with [fresh] (its own setup, or Auto map's for a new one): what [p] had
     * moves as [movesTo] says, with its setup, as on the Controls page's Controller row. The paks stay the players'.
     */
    fun pick(p: Int, fresh: PlayerSetup): ControlsSet {
        // Kept its player: with Turn off, the built-in controls an earlier pick moved elsewhere go off now (2026-11-26:
        // Turn off chosen on the card for a controller already on Player 1 left them on Player 2).
        if (current == p) return if (settings.builtIn != BuiltInTaken.Off) set
            else ControlsSet(set.players.map { if (it.device == DeviceChoice.BuiltIn) it.copy(device = DeviceChoice.None) else it })
        val old = set.players[p]
        val dest = movesTo(p)
        var out = set
        if (current >= 0) {
            val had = set.players[current]
            out = out.with(p, had.withPlayersOwn(old)).with(current, old.withPlayersOwn(had).let { if (dest == current) it else it.copy(device = DeviceChoice.None) })
            if (dest >= 0 && dest != current) out = out.with(dest, old.withPlayersOwn(set.players[dest]))
            return out
        }
        out = out.with(p, fresh.withPlayersOwn(old).copy(device = pad))
        if (dest >= 0) out = out.with(dest, old.withPlayersOwn(set.players[dest]))
        return out
    }

    companion object {
        fun same(a: DeviceChoice, b: DeviceChoice.Pad) = a is DeviceChoice.Pad && a.descriptor == b.descriptor
    }
}
