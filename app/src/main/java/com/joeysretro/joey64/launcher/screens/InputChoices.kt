package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import android.view.KeyEvent
import android.view.MotionEvent
import com.joeysretro.joey64.controls.*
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

/** Give physical positions only for recognized mappings. A pad's named C buttons take precedence. */
internal fun mappedInputChoice(words: Words, input: PadInput, face: AutoMap.FaceCodes?,
                               cn: Map<PadInput, N64Button>?, xbox: Boolean, section: String? = null): PanelChoice {
    val label = InputNames.of(words, input, null, cn, xbox)
    if (cn?.containsKey(input) == true) return PanelChoice(label, section = section)
    val detail = when (input) {
        is PadInput.Key -> when (input.code) {
            KeyEvent.KEYCODE_BUTTON_L2 -> R.string.map_left_trigger
            KeyEvent.KEYCODE_BUTTON_R2 -> R.string.map_right_trigger
            KeyEvent.KEYCODE_BUTTON_THUMBL -> R.string.map_left_click
            KeyEvent.KEYCODE_BUTTON_THUMBR -> R.string.map_right_click
            else -> when (InputNames.facePlace(input.code, face)) {
                R.string.controls_face_bottom -> R.string.map_bottom_face
                R.string.controls_face_right -> R.string.map_right_face
                R.string.controls_face_left -> R.string.map_left_face
                R.string.controls_face_top -> R.string.map_top_face
                else -> null
            }
        }
        is PadInput.Axis -> when {
            !input.positive -> null
            input.axis == MotionEvent.AXIS_LTRIGGER -> R.string.map_left_trigger
            input.axis == MotionEvent.AXIS_RTRIGGER -> R.string.map_right_trigger
            else -> null
        }
    }
    return PanelChoice(label, detail = detail?.let { words.get(it) }, section = section, detailMaxLines = Int.MAX_VALUE)
}
