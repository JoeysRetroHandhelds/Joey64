package com.joeysretro.joey64.controls

import android.view.KeyEvent
import android.view.MotionEvent
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * What the Controls page shows for a button or stick direction (approved mockups: "A (bottom)",
 * "X (left)", "L2", "Right stick", "R stick ←"). The face buttons say where they sit when the
 * pad's face codes are known ([face] non-null); for N64-style pads the plain name is clearer.
 */
object InputNames {
    /** A cleared row. No dash glyph: UI strings have no em or en dashes (project rule). */
    val NOT_SET = R.string.controls_not_set

    fun notSet(words: Words) = words.get(NOT_SET)

    /** [c]: the pad's C buttons by input ([cNames]); those read "C ↑" rather than "R stick ↑". */
    fun of(words: Words, input: PadInput?, face: AutoMap.FaceCodes?, c: Map<PadInput, N64Button>? = null, xbox: Boolean = false): String = when (input) {
        null -> notSet(words)
        else -> c?.get(input)?.let { cName(it) } ?: when (input) {
            is PadInput.Key -> key(words, input.code, face, xbox)
            is PadInput.Axis -> axis(words, input)
        }
    }

    /**
     * N64-shaped pads Auto map knows whose C buttons are stick directions (8BitDo 64, 8BitDo N64 Mod Kit, the Hyperkin and
     * Mayflash N64 adapters): each of those directions by the C button printed on the pad, so the Controls page says "C ↑"
     * where other pads say "R stick ↑" (5g option A, 2026-11-28). Null for every other pad.
     */
    fun cNames(layout: AutoMap.Layout?): Map<PadInput, N64Button>? {
        val c = layout?.buttons?.filterKeys { it in N64Button.C } ?: return null
        if (c.size != 4 || c.values.any { it !is PadInput.Axis } || c.values.toSet().size != 4) return null
        return c.entries.associate { (b, x) -> x to b }
    }

    private fun cName(b: N64Button) = "C " + when (b) {
        N64Button.CUp -> "↑"; N64Button.CDown -> "↓"; N64Button.CLeft -> "←"; else -> "→"
    }

    /**
     * [xbox]: the pad is a built-in one in its Xbox position (Controllers.xboxLetters). Its presses are kept as the
     * Nintendo position's codes (Controllers.faceKey), so B is the bottom button; named by the letters its Xbox
     * position uses there instead (bottom A, right B, left X, top Y), as the device's own mode names them (Joey64
     * issue #17, Odin 2 Portal: the page said B for the bottom button with the device set to Xbox).
     */
    fun key(words: Words, code: Int, face: AutoMap.FaceCodes?, xbox: Boolean = false): String {
        val name = when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> if (xbox) "B" else "A"; KeyEvent.KEYCODE_BUTTON_B -> if (xbox) "A" else "B"
            KeyEvent.KEYCODE_BUTTON_X -> if (xbox) "Y" else "X"; KeyEvent.KEYCODE_BUTTON_Y -> if (xbox) "X" else "Y"
            KeyEvent.KEYCODE_BUTTON_C -> "C"; KeyEvent.KEYCODE_BUTTON_Z -> "Z"
            KeyEvent.KEYCODE_BUTTON_L1 -> "L1"; KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
            KeyEvent.KEYCODE_BUTTON_L2 -> "L2"; KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
            KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
            KeyEvent.KEYCODE_BUTTON_START -> "Start"; KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"
            KeyEvent.KEYCODE_BUTTON_MODE -> "Home"; KeyEvent.KEYCODE_BACK -> "Back"
            KeyEvent.KEYCODE_DPAD_UP -> words.get(R.string.controls_key_dpad_up); KeyEvent.KEYCODE_DPAD_DOWN -> words.get(R.string.controls_key_dpad_down)
            KeyEvent.KEYCODE_DPAD_LEFT -> words.get(R.string.controls_key_dpad_left); KeyEvent.KEYCODE_DPAD_RIGHT -> words.get(R.string.controls_key_dpad_right)
            KeyEvent.KEYCODE_DPAD_CENTER -> words.get(R.string.controls_key_dpad_centre)
            in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 -> words.get(R.string.controls_key_button_n, code - KeyEvent.KEYCODE_BUTTON_1 + 1)
            // Android's own name for the key.
            else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").lowercase().replaceFirstChar { it.uppercase() }.replace('_', ' ')
        }
        return facePlace(code, face)?.let { words.get(R.string.controls_face_with_place, name, words.get(it)) } ?: name
    }

    internal fun facePlace(code: Int, face: AutoMap.FaceCodes?): Int? {
        val bottom = R.string.controls_face_bottom; val right = R.string.controls_face_right
        val left = R.string.controls_face_left; val top = R.string.controls_face_top
        val where = when (face) {
            AutoMap.FaceCodes.POSITION -> mapOf(KeyEvent.KEYCODE_BUTTON_A to bottom, KeyEvent.KEYCODE_BUTTON_B to right,
                KeyEvent.KEYCODE_BUTTON_X to left, KeyEvent.KEYCODE_BUTTON_Y to top)
            AutoMap.FaceCodes.NINTENDO_LABELS -> mapOf(KeyEvent.KEYCODE_BUTTON_A to right, KeyEvent.KEYCODE_BUTTON_B to bottom,
                KeyEvent.KEYCODE_BUTTON_X to top, KeyEvent.KEYCODE_BUTTON_Y to left)
            null -> emptyMap()
        }
        return where[code]
    }

    fun axis(words: Words, a: PadInput.Axis): String = when (a.axis) {
        MotionEvent.AXIS_Z -> words.get(if (a.positive) R.string.controls_axis_r_right else R.string.controls_axis_r_left)
        MotionEvent.AXIS_RZ -> words.get(if (a.positive) R.string.controls_axis_r_down else R.string.controls_axis_r_up)
        MotionEvent.AXIS_X -> words.get(if (a.positive) R.string.controls_axis_l_right else R.string.controls_axis_l_left)
        MotionEvent.AXIS_Y -> words.get(if (a.positive) R.string.controls_axis_l_down else R.string.controls_axis_l_up)
        else -> words.get(R.string.controls_axis_n, a.axis, if (a.positive) "+" else "-")
    }

    /**
     * Everything that presses one N64 button, as its row says it: "A", "A or R2", "A, R2 or Y", "A or 3 more" (approved
     * multimap mockup; "or", 2026-11-17 is a hotkey's or Hold for C buttons' press-together).
     */
    fun list(words: Words, inputs: List<PadInput>, face: AutoMap.FaceCodes?, c: Map<PadInput, N64Button>? = null, xbox: Boolean = false): String {
        val n = inputs.map { of(words, it, face, c, xbox) }
        return when (n.size) {
            0 -> notSet(words)
            1 -> n[0]
            2 -> words.get(R.string.controls_list_two, n[0], n[1])
            3 -> words.get(R.string.controls_list_three, n[0], n[1], n[2])
            else -> words.get(R.string.controls_list_more, n[0], n.size - 1)
        }
    }

    /**
     * A group's value when its four directions are one thing ("D-pad", "Right stick", or "C ↑↓←→" when each C button is the
     * pad's own, [c]), or null (then "Split").
     */
    fun group(words: Words, setup: PlayerSetup, dirs: List<N64Button>, c: Map<PadInput, N64Button>? = null): String? {
        if (dirs.any { setup.extra[it].orEmpty().isNotEmpty() }) return null
        val v = dirs.map { setup.buttons[it] }
        if (dirs == N64Button.C && c != null && dirs.indices.all { i -> v[i]?.let { c[it] } == dirs[i] }) return "C ↑↓←→"
        if (dirs == N64Button.C && v == N64Button.C.map { PadInput.RIGHT_STICK[it] }) return words.get(R.string.controls_stick_right)
        if (dirs == N64Button.C && v == N64Button.C.map { PadInput.LEFT_STICK[it] }) return words.get(R.string.controls_stick_left)
        if (dirs == N64Button.DPAD && v == N64Button.DPAD.map { PadInput.DPAD_KEYS[it] }) return words.get(R.string.controls_group_dpad)
        if (dirs == N64Button.C && v == N64Button.C.map { PadInput.DPAD_KEYS[N64Button.DPAD[N64Button.C.indexOf(it)]] }) return words.get(R.string.controls_group_dpad)
        if (v.all { it == null }) return notSet(words)
        return null
    }
}
