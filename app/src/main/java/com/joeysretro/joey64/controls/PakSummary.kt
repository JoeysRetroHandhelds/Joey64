package com.joeysretro.joey64.controls

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * The Paks row's value in a game's options and the pause menu (approved paksmenu mockup 2026-11-17, joey64-notes
 * docs/img/paksmenu.png, Joey: "Approve as drawn"): the pak player 1 gets ("Rumble Pak"), or each player's when the
 * players with a controller differ ("P1 Rumble · P2 Transfer").
 */
object PakSummary {
    /** [paks]: each player's pak as the game gets it (Auto resolved), null for a player with no controller. */
    fun label(words: Words, paks: List<Pak?>): String {
        val on = paks.withIndex().filter { it.value != null }
        if (on.isEmpty()) return words.get(Pak.None.label)
        if (on.all { it.value == on[0].value }) return words.get(on[0].value!!.label)
        return on.joinToString(words.get(R.string.paks_summary_separator)) { (i, p) -> words.get(R.string.paks_summary_player, i + 1, words.get(short(p!!))) }
    }

    private fun short(p: Pak) = when (p) {
        Pak.Auto -> R.string.paks_short_auto; Pak.Controller -> R.string.paks_short_controller; Pak.Rumble -> R.string.paks_short_rumble
        Pak.Transfer -> R.string.paks_short_transfer; Pak.None -> R.string.paks_short_none
    }

    /**
     * What a player's Transfer Pak loads at a game's start: its Game Boy game and save, "" when it has none. The game
     * screen keeps each player's at start; a change in game asks to restart (mockup screen 7), since the Game Boy game
     * loads only then.
     */
    fun transferKey(p: PlayerSetup): String {
        val game = p.gbGame
        if (p.device == DeviceChoice.None || p.pak != Pak.Transfer || game == null) return ""
        return game.uri + "|" + (p.gbSave?.uri ?: "")
    }
}
