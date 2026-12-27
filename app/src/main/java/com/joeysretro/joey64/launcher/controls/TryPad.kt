package com.joeysretro.joey64.launcher.controls

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.joeysretro.joey64.Controllers
import com.joeysretro.joey64.controls.ControlsSet
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.DeviceChoice
import com.joeysretro.joey64.controls.LastPad
import com.joeysretro.joey64.controls.PadDevices
import com.joeysretro.joey64.controls.PadIds
import com.joeysretro.joey64.controls.PadTry
import com.joeysretro.joey64.controls.TriggerKeys

/** B held this long closes View controller; a press of it only lights up. */
private const val CLOSE_MS = 1000L

/**
 * Inside a popup: every controller's keys and sticks go to a [PadTry] for [player], and nowhere else, until it closes:
 * B held a second ([onClose]), or Back, which stays the popup's own. What's still held then is let go unseen
 * ([PadCapture.swallow]), so nothing of it reaches the window under this one.
 */
@Composable
fun rememberPadTry(player: Int, set: ControlsSet, store: ControlsStore, onClose: () -> Unit): PadTry.State {
    val view = LocalView.current
    val close by rememberUpdatedState(onClose)
    var shown by remember(player, set) { mutableStateOf(PadTry.State()) }
    DisposableEffect(view, player, set) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val original = window?.callback
        val handler = Handler(Looper.getMainLooper())
        val pads = TryPads(view.context, player, set, store) { shown = it }
        val held = HashSet<Pair<Int, Int>>() // by controller and button
        var bFrom = -1
        val closing = Runnable { held.forEach { (id, code) -> PadCapture.swallow(id, code) }; close() }
        fun letGo() { handler.removeCallbacks(closing); bFrom = -1; held.clear(); pads.release() }
        if (window != null && original != null) window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (PadCapture.swallowRelease(event)) return true
                val code = event.keyCode
                if (!PadCapture.takes(code) || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_VOLUME_MUTE)
                    return original.dispatchKeyEvent(event)
                if (event.repeatCount > 0) return true
                val down = event.action == KeyEvent.ACTION_DOWN
                if (down) { held += event.deviceId to code; LastPad.note(event.deviceId) } else held -= event.deviceId to code
                if (code == KeyEvent.KEYCODE_BUTTON_B) {
                    if (down && bFrom < 0) { bFrom = event.deviceId; handler.postDelayed(closing, CLOSE_MS) }
                    else if (!down && bFrom == event.deviceId) { bFrom = -1; handler.removeCallbacks(closing) }
                }
                TriggerKeys.ui.key(event.deviceId, code)
                pads.key(event, down)
                return true
            }
            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return original.dispatchGenericMotionEvent(event)
                if (event.action == MotionEvent.ACTION_MOVE) { PadCapture.note(event); pads.axes(event) }
                return true
            }
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                if (!hasFocus) letGo()
                original.onWindowFocusChanged(hasFocus)
            }
        }
        val im = view.context.getSystemService(Context.INPUT_SERVICE) as InputManager
        val gone = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) {}
            override fun onInputDeviceChanged(id: Int) {}
            override fun onInputDeviceRemoved(id: Int) { if (bFrom == id) { bFrom = -1; handler.removeCallbacks(closing) }; held.removeAll { it.first == id }; pads.gone(id) }
        }
        im.registerInputDeviceListener(gone, handler)
        onDispose {
            handler.removeCallbacks(closing)
            im.unregisterInputDeviceListener(gone)
            if (window != null && original != null) window.callback = original
        }
    }
    return shown
}

/** The controllers pressed while View controller is open, each with its own hotkeys and stick reach. */
private class TryPads(private val context: Context, private val player: Int, private val set: ControlsSet, private val store: ControlsStore,
                      private val onState: (PadTry.State) -> Unit) {
    private class Pad(val mine: Boolean, val player: Int?, val name: String, val cal: Controllers.StickCal, val tries: PadTry) {
        /** Another player's: a stick pushed or a trigger pressed is said once, till it's let go. */
        var pushed = false
    }
    private val pads = HashMap<Int, Pad>()
    private val reach by lazy { context.getSharedPreferences("sticks", Context.MODE_PRIVATE) }

    private fun pad(dev: InputDevice?, id: Int): Pad = pads.getOrPut(id) {
        // Keyboards and remotes play as Player 1, as in a game.
        val whose = if (dev == null || !PadDevices.isPad(dev)) 0
            else PadTry.playerOf(set, PadDevices.isBuiltIn(dev)) { PadDevices.matches(it, dev) }
        val name = if (dev == null) "" else if (!PadDevices.isPad(dev)) dev.name ?: "" else
            when (val d = PadDevices.choiceFor(dev, store.padNames())) { is DeviceChoice.Pad -> d.name; else -> "" }
        Pad(whose == player, whose, name, Controllers.StickCal(dev?.let { PadIds.of(it) } ?: "unknown", Controllers.profile(dev).stickReach, reach),
            PadTry(player, set, store.hotkeysFor(PadDevices.hotkeysId(dev))))
    }

    fun key(e: KeyEvent, down: Boolean) {
        val p = pad(e.device, e.deviceId)
        if (p.mine) onState(p.tries.key(Controllers.faceKey(e.device, e.keyCode), down))
        else if (down) onState(p.tries.other(p.name, p.player))
    }

    fun axes(e: MotionEvent) {
        val p = pad(e.device, e.deviceId)
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        // Kept in step, so a trigger held as this closes isn't a new press to the page under it.
        TriggerKeys.ui.axes(e.deviceId, lt, rt)
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (!p.mine) {
            val now = PadCapture.STICK_AXES.any { kotlin.math.abs(e.getAxisValue(it)) > 0.5f } || hx != 0f || hy != 0f || lt > 0.5f || rt > 0.5f
            if (now && !p.pushed) onState(p.tries.other(p.name, p.player))
            p.pushed = now
            return
        }
        val (lx, ly) = p.cal.apply(0, e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y))
        val (rx, ry) = p.cal.apply(1, e.getAxisValue(MotionEvent.AXIS_Z), e.getAxisValue(MotionEvent.AXIS_RZ))
        onState(p.tries.axes(lx, ly, rx, ry, hx, hy, lt, rt))
    }

    fun gone(id: Int) { pads.remove(id)?.let { if (it.mine) onState(it.tries.release()) } }

    fun release() { pads.values.filter { it.mine }.forEach { onState(it.tries.release()) } }
}
