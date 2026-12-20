package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.PanelChoice
import com.joeysretro.joey64.launcher.text.Words

internal fun addInputChoice(words: Words, name: String, count: Int): PanelChoice {
    val full = count >= PlayerSetup.MAX_INPUTS
    return PanelChoice(words.get(R.string.controls_add_button),
        if (full) words.get(R.string.controls_add_full, PlayerSetup.MAX_INPUTS) else words.get(R.string.controls_add_detail, name),
        enabled = !full, section = if (count == 0) words.get(R.string.controls_presses_head, name) else null,
        // Both lists scroll. Let the explanation wrap even at larger font scales.
        detailMaxLines = Int.MAX_VALUE)
}

// The card uses -1 for Add and the panel uses the position after the last input.
// Disabled rows can still receive focus so the player can read the limit.
internal fun inputHints(words: Words, count: Int, index: Int, back: String): List<Hint> = buildList {
    if (index in 0 until count) {
        add(Hint("A", words.get(R.string.hint_change)))
        if (count > 1) add(Hint("X", words.get(R.string.hint_remove)))
    } else if (count < PlayerSetup.MAX_INPUTS && (index == -1 || index == count)) {
        add(Hint("A", words.get(R.string.controls_hint_add)))
    }
    add(Hint(back, words.get(R.string.hint_back)))
}
