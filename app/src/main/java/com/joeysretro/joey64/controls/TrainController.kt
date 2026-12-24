package com.joeysretro.joey64.controls

import android.view.KeyEvent
import kotlin.math.abs

/** Session only. The train is a standard pad on port 3 with two encoded levers. */
internal class TrainController {
    companion object {
        fun matches(md5: String?) = md5.equals("772fa166e5db51effc77fb8d832ac4d2", ignoreCase = true)
        fun available(set: ControlsSet) = set.players[0].device == DeviceChoice.BuiltIn &&
            !set.players[2].plugged && set.players[2].pak in listOf(Pak.None, Pak.Auto)

        private fun bit(button: N64Button) = 1 shl button.retroBit
        private val powerCodes = run {
            intArrayOf(bit(N64Button.Z) or bit(N64Button.DUp), bit(N64Button.Z) or bit(N64Button.DRight), bit(N64Button.Z),
                bit(N64Button.DUp) or bit(N64Button.DRight), bit(N64Button.DUp), bit(N64Button.DRight))
        }
        private val brakeCodes = intArrayOf(14, 13, 12, 11, 10, 9, 8, 7, 6, 0).map { code ->
            listOf(N64Button.CRight, N64Button.CLeft, N64Button.CDown, N64Button.CUp)
                .foldIndexed(0) { i, mask, button -> if (code and (1 shl i) != 0) mask or bit(button) else mask }
        }
        fun button(key: Int) = when (key) {
            KeyEvent.KEYCODE_BUTTON_A -> bit(N64Button.B)
            KeyEvent.KEYCODE_BUTTON_B -> bit(N64Button.A)
            KeyEvent.KEYCODE_BUTTON_X -> bit(N64Button.L)
            KeyEvent.KEYCODE_BUTTON_START -> bit(N64Button.Start)
            KeyEvent.KEYCODE_BUTTON_SELECT -> bit(N64Button.R)
            else -> 0
        }
    }

    private class Lever(val max: Int) {
        var position = 0
        var armed = true
        fun move(value: Float) {
            if (abs(value) <= .30f) armed = true
            if (armed && abs(value) >= .65f) {
                position = (position + if (value > 0) 1 else -1).coerceIn(0, max)
                armed = false
            }
        }
    }

    private val power = Lever(5)
    private val brake = Lever(9)
    private var held = 0
    private var prefix = 0
    var active = false
        private set
    val mask get() = if (active) powerCodes[power.position] or brakeCodes[brake.position] or held else 0

    fun configure(md5: String?, set: ControlsSet, room: Boolean) {
        val enabled = matches(md5) && !room && available(set)
        if (active == enabled) return
        active = enabled
        release()
        power.position = 0
        brake.position = 0
        power.armed = true
        brake.armed = true
    }

    fun axes(leftY: Float, rightX: Float) {
        if (!active) return
        power.move(-leftY)
        brake.move(rightX)
    }

    fun key(code: Int, down: Boolean) {
        if (active) held = if (down) held or button(code) else held and button(code).inv()
    }

    // Select is normally the hotkey modifier. Only a solo tap reaches the game.
    fun beginPrefix(code: Int) { prefix = if (active) button(code) else 0 }
    fun cancelPrefix() { prefix = 0 }
    fun finishPrefix(): Int = prefix.also { cancelPrefix() }
    fun release() {
        held = 0
        cancelPrefix()
    }
}
