package com.joeysretro.joey64.launcher.controls

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import com.joeysretro.joey64.controls.AxisPicker
import com.joeysretro.joey64.controls.PadInput

/**
 * The remap popup's "press a button" (mockup 5: any button counts, even B): while a capture
 * is on, the next button, D-pad direction, trigger or stick push is taken raw, before the launcher's
 * A / B / Start handling turns it into a press, Back or Options.
 *
 * [CaptureInput] hooks the popup's own window (keys go to the focused window first). The button's
 * release then reaches whichever window is in front once the popup has closed, so [swallowRelease]
 * keeps it from landing as a B (Back) or an A there: the launcher's [KeyNormaliser] and the game
 * screen ask it first.
 */
object PadCapture {
    /** By controller and button: two can hold the same one. */
    private val swallowed = HashSet<Pair<Int, Int>>()

    /** A button taken here and still held on that controller: its release (and repeats) go nowhere. */
    fun swallow(device: Int, code: Int) { swallowed += device to code }

    /** True when [e] is the release of a button a capture took; it's then consumed. */
    fun swallowRelease(e: KeyEvent): Boolean = swallowRelease(e.deviceId, e.keyCode, up = e.action == KeyEvent.ACTION_UP, repeat = e.repeatCount > 0)

    internal fun swallowRelease(device: Int, code: Int, up: Boolean, repeat: Boolean): Boolean {
        val key = device to code
        if (up) return swallowed.remove(key)
        // Its repeats while it's still held; a new press is the next window's.
        if (repeat) return key in swallowed
        swallowed -= key
        return false
    }

    /** A key a capture takes: any pad button, the D-pad, Back, or a keyboard key. Volume and power stay Android's. */
    internal fun takes(code: Int) = code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN &&
        code != KeyEvent.KEYCODE_POWER && code != KeyEvent.KEYCODE_HOME

    /** The input a key event names, or null (consumed either way while capturing). */
    fun keyInput(e: KeyEvent): PadInput? {
        if (!takes(e.keyCode)) return null
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount != 0) return null
        swallow(e.deviceId, e.keyCode)
        // A pad with an Xbox/Nintendo toggle is saved as its Nintendo position sends it (Controllers.faceKey).
        return PadInput.Key(com.joeysretro.joey64.Controllers.faceKey(e.device, e.keyCode))
    }

    /** A hat D-pad press, as the D-pad key it is (no rest or release wait: it's a button). */
    fun hatInput(e: MotionEvent): PadInput? {
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        return when {
            hy < -0.5f -> PadInput.Key(KeyEvent.KEYCODE_DPAD_UP)
            hy > 0.5f -> PadInput.Key(KeyEvent.KEYCODE_DPAD_DOWN)
            hx < -0.5f -> PadInput.Key(KeyEvent.KEYCODE_DPAD_LEFT)
            hx > 0.5f -> PadInput.Key(KeyEvent.KEYCODE_DPAD_RIGHT)
            else -> null
        }
    }

    /** A stick or trigger reading, for [AxisPicker] (its guards: seen at rest first, biggest move, given on release). */
    fun feed(picker: AxisPicker, e: MotionEvent): PadInput? = picker.feed(
        STICK_AXES.associateWith { e.getAxisValue(it) },
        maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)),
        maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)),
        android.os.SystemClock.uptimeMillis(),
    )

    /** Every stick reading in [e] goes on record for the next capture's start ([com.joeysretro.joey64.controls.AxisRest]). */
    fun note(e: MotionEvent) {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK)) return
        for (a in STICK_AXES) com.joeysretro.joey64.controls.AxisRest.note(e.deviceId, a, e.getAxisValue(a))
    }

    /** A picker for a capture opening now: stick directions on record as at rest count as seen at rest. */
    fun picker(keysOnly: Boolean) = AxisPicker(sticks = !keysOnly, restedAtStart = com.joeysretro.joey64.controls.AxisRest.atRest(STICK_AXES))

    val STICK_AXES = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
}

/** Android device numbers are local to this connection. A different pad can release an axis pick. */
data class CaptureSource(val kind: String, val deviceId: Int, val lastDeviceId: Int = deviceId)

/**
 * Inside a popup: the sticks' axes (X, Y, Z, RZ; by each controller's reach, as in a game) and L2 / R2's depths as they move,
 * for Stick feel's preview. Stick moves
 * stay in the popup (they no longer move focus); a hat D-pad still does.
 */
@Composable
fun StickWatch(onAxes: (FloatArray) -> Unit) {
    val view = LocalView.current
    val current = rememberUpdatedState(onAxes)
    val layers = com.joeysretro.joey64.launcher.components.LocalPopupLayers.current
    DisposableEffect(view) {
        val window = com.joeysretro.joey64.launcher.components.popupKeys(view, layers)
        val original = window?.callback
        val reach = view.context.getSharedPreferences("sticks", android.content.Context.MODE_PRIVATE)
        val cals = HashMap<Int, com.joeysretro.joey64.Controllers.StickCal>()
        if (window != null && original != null) {
            window.callback = object : Window.Callback by original {
                override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                    if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return original.dispatchGenericMotionEvent(event)
                    PadCapture.note(event)
                    val cal = cals.getOrPut(event.deviceId) { com.joeysretro.joey64.Controllers.stickCal(event.device, reach) }
                    val (lx, ly) = cal.apply(0, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
                    val (rx, ry) = cal.apply(1, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
                    current.value(floatArrayOf(lx, ly, rx, ry,
                        maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                        maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))))
                    val hat = event.getAxisValue(MotionEvent.AXIS_HAT_X) != 0f || event.getAxisValue(MotionEvent.AXIS_HAT_Y) != 0f
                    return if (hat || hatHeld) { hatHeld = hat; original.dispatchGenericMotionEvent(event) } else true
                }
                private var hatHeld = false
            }
        }
        onDispose { if (window != null && original != null) window.callback = original }
    }
}

/**
 * Inside a popup ([com.joeysretro.joey64.launcher.components.JoeyDialog]): while [active], the popup's
 * window hands every key and stick move to [onInput] before anything else sees it ([keysOnly]: stick
 * pushes are ignored, as for the hotkeys, which are buttons; a hat D-pad and triggers still count).
 * Sticks and triggers go through [AxisPicker], so the popup stays until the picked one is let go.
 */
@Composable
fun CaptureInput(active: Boolean, keysOnly: Boolean = false, onInput: (PadInput, CaptureSource) -> Unit) {
    val view = LocalView.current
    val current = rememberUpdatedState(onInput)
    val layers = com.joeysretro.joey64.launcher.components.LocalPopupLayers.current
    DisposableEffect(view, active, keysOnly) {
        val window = com.joeysretro.joey64.launcher.components.popupKeys(view, layers)
        val original = window?.callback
        val picker = PadCapture.picker(keysOnly)
        var firstDevice = -1
        var lastDevice = -1
        fun axis(input: PadInput) = current.value(input, CaptureSource("axis", firstDevice, lastDevice))
        // A stick held still sends no events: time moves the pick on (window, release wait).
        val ticker = object : Runnable {
            override fun run() {
                picker.tick(android.os.SystemClock.uptimeMillis())?.let { axis(it) }
                if (picker.waiting) view.postDelayed(this, 25)
            }
        }
        if (window != null && original != null && active) {
            window.callback = object : Window.Callback by original {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (PadCapture.swallowRelease(event)) return true
                    PadCapture.keyInput(event)?.let { current.value(it, CaptureSource("key", event.deviceId)); return true }
                    return if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
                        original.dispatchKeyEvent(event) else true
                }
                override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                    if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return true
                    PadCapture.hatInput(event)?.let { current.value(it, CaptureSource("hat", event.deviceId)); return true }
                    val wasWaiting = picker.waiting
                    PadCapture.note(event)
                    if (!wasWaiting) firstDevice = event.deviceId
                    lastDevice = event.deviceId
                    PadCapture.feed(picker, event)?.let { axis(it) }
                    if (picker.waiting && !wasWaiting) view.postDelayed(ticker, 25)
                    return true
                }
            }
        }
        onDispose {
            view.removeCallbacks(ticker)
            if (window != null && original != null && active) window.callback = original
        }
    }
}
