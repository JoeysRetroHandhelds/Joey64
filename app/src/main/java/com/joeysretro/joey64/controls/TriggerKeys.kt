package com.joeysretro.joey64.controls

import android.view.KeyEvent

/**
 * Analog triggers as L2 / R2 presses for the hotkeys, on pads that send a trigger only as an axis (2026-11-30: a tester's
 * Retroid Pocket Nova, pad 2022:3002 in Xbox layout, "fast forward (hold) doesn't work, whether it's with Select+R2 or
 * R2 by itself"; its log has the R2 axis and no R2 key). The hotkeys read key events only, so such a pad never pressed
 * hotkey button + R2. A trigger past [ON] is a press and back under [OFF] a release; a pad that has sent that trigger's
 * key is left to its key (the Thor, the Flip and most pads send both), so a press is never seen twice.
 */
class TriggerKeys {
    /** Per input device: bit 1 the L2 key has come, bit 2 the R2 key. */
    private val keySeen = HashMap<Int, Int>()
    /** Per input device: bit 1 L2 held by its axis, bit 2 R2. */
    private val held = HashMap<Int, Int>()

    /**
     * A key event from [device]: an L2 / R2 key means that trigger's presses come as keys. True when its axis had
     * already given the press (a pad on Both whose axis came first): the key takes over and its release comes as a key,
     * so the caller must not hand the hotkeys this press again (in Toggle mode it would switch straight back).
     */
    fun key(device: Int, code: Int): Boolean {
        val bit = bitOf(code) ?: return false
        keySeen[device] = (keySeen[device] ?: 0) or bit
        val had = (held[device] ?: 0) and bit != 0
        held[device] = (held[device] ?: 0) and bit.inv()
        return had
    }

    /**
     * The triggers' depths (0-1) from [device]: the presses and releases to hand the hotkeys, as (key code, down).
     */
    fun axes(device: Int, lt: Float, rt: Float): List<Pair<Int, Boolean>> {
        val seen = keySeen[device] ?: 0
        var h = held[device] ?: 0
        val out = ArrayList<Pair<Int, Boolean>>(2)
        for ((bit, depth, code) in listOf(Triple(1, lt, KeyEvent.KEYCODE_BUTTON_L2), Triple(2, rt, KeyEvent.KEYCODE_BUTTON_R2))) {
            if (seen and bit != 0) continue
            val was = h and bit != 0
            if (!was && depth >= ON) { h = h or bit; out += code to true }
            else if (was && depth <= OFF) { h = h and bit.inv(); out += code to false }
        }
        held[device] = h
        return out
    }

    /** Whether [code]'s trigger on [device] is held down by its axis now. */
    fun heldByAxis(device: Int, code: Int): Boolean = bitOf(code)?.let { (held[device] ?: 0) and it != 0 } == true

    private fun bitOf(code: Int) = when (code) { KeyEvent.KEYCODE_BUTTON_L2 -> 1; KeyEvent.KEYCODE_BUTTON_R2 -> 2; else -> null }

    companion object {
        const val ON = 0.5f
        const val OFF = 0.3f
    }
}
