package com.joeysretro.joey64.controls

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window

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
        /** The one the launcher's window and every popup window share (a press in one window, its release in the next). */
        val ui = TriggerKeys()
    }

    /**
     * [inner] (a window's callback) with analog-only triggers as L2 / R2 key presses, so every screen that reads L2 / R2
     * keys works on a pad on Analog (2026-11-30, Duo: L2 / R2 didn't go through the tabs): the library,
     * Settings, every popup and the in-game pause menu. On Both, a key coming after its axis already gave the press is
     * dropped, so a press is never seen twice. In a game, MainActivity's own window does this for the hotkeys itself.
     */
    class Callback(private val inner: Window.Callback, private val t: TriggerKeys = ui) : Window.Callback by inner {
        private val STICK_AXES = intArrayOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) { TriggerDepth.ui.key(event.deviceId, event.keyCode); LastPad.note(event.deviceId) }
            if (t.key(event.deviceId, event.keyCode) && event.action == KeyEvent.ACTION_DOWN) return true
            return inner.dispatchKeyEvent(event)
        }

        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
                for (a in STICK_AXES) AxisRest.note(event.deviceId, a, event.getAxisValue(a)) // for a remap capture's start
                val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
                val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
                TriggerDepth.ui.axes(event)
                if (event.getAxisValue(MotionEvent.AXIS_HAT_X) != 0f || event.getAxisValue(MotionEvent.AXIS_HAT_Y) != 0f) LastPad.note(event.deviceId)
                for ((code, down) in t.axes(event.deviceId, lt, rt))
                    inner.dispatchKeyEvent(KeyEvent(event.eventTime, event.eventTime,
                        if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, 0, 0, event.deviceId, 0, 0, InputDevice.SOURCE_GAMEPAD))
            }
            return inner.dispatchGenericMotionEvent(event)
        }
    }
}
