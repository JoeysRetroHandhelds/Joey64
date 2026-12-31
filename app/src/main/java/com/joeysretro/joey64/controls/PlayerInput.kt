package com.joeysretro.joey64.controls

import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.sqrt

/**
 * One player's live input in game: the keys held and the stick axes, turned into the RetroPad bits
 * and analog values the host sends to that player's port. Pure, so it's tested on the JVM.
 *
 * D-pads that report a hat and triggers that report an axis come in as keys ([setHat], [setTriggers]),
 * so bindings only name keys and stick directions.
 */
class PlayerInput(setup: PlayerSetup) {
    /** The controls as they play ([PlayerSetup.played]): L2 and R2 press nothing while they move the stick. */
    var setup: PlayerSetup = setup.played()
        set(new) { val v = new.played(); field = v; keyBits = keyBitsFor(v); cKeys = cKeysFor(v); cAlone = v.cAloneKeys(); inputsOf = inputsFor(v); latchMask = maskOf(v.latch); latchedOn = latchedOn and latchMask }

    /**
     * The Swap D-pad hotkey (2026-11-13): while true, a D-pad that moves the stick ([StickSource.usesDPad]) is the
     * N64 D-pad again, and Left stick and D-pad is the left stick alone. For this play only; MainActivity sets it.
     */
    var dpadSwapped = false

    /** Whether the D-pad moves the stick now: the setup's choice, unless Swap D-pad has it on the N64 D-pad. */
    private val stickOnDPad get() = setup.stick.usesDPad && !dpadSwapped

    private val held = HashSet<Int>()
    private val axes = FloatArray(4) // X, Y, Z, RZ
    private var hatKeys = 0          // bits: up, down, left, right
    private var triggerKeys = 0      // bits: L2, R2
    private var stickL = 0f          // how far L2 and R2 are down, for the stick
    private var stickR = 0f
    /**
     * This pad's triggers come with a depth: their keys (most pads send both) are then no full tilt. A key pressed and
     * let go with no depth in between turns it off again (a handheld's trigger setting changed to Digital).
     */
    private var depthTriggers = false
    private var depthSinceKey = false
    private var keyBits = keyBitsFor(this.setup)
    // Hold for C buttons: the keys the C buttons use, which press nothing else while the hold key is down.
    private var cKeys = cKeysFor(this.setup)
    // ...and of those, the keys no other N64 button uses: they press their C buttons without the hold too.
    private var cAlone = this.setup.cAloneKeys()
    // Each N64 button's inputs (its own and its extras), by ordinal: made once per setup, since [PlayerSetup.inputs]
    // builds new lists and [rawButtons] runs at every input event (release audit 2026-11-22).
    private var inputsOf = inputsFor(this.setup)
    private fun inputsFor(s: PlayerSetup): Array<List<PadInput>> = Array(N64Button.entries.size) { s.inputs(N64Button.entries[it]) }
    // Tap to hold: a ticked button's press toggles it, so it stays held until the next press.
    private var latchMask = maskOf(setup.latch)
    private var latchedOn = 0
    private var lastRaw = 0

    /** Touch controls (Player 1's): the RetroPad bits held on screen, ORed into the buttons, so Tap to hold works on them too. */
    var touchBits = 0
    /** The on-screen stick while a finger is on it (1 = full tilt): it takes over the stick. */
    var touchStick: Pair<Float, Float>? = null

    /** Key code to the RetroPad bits it presses (one key may press more than one N64 button). */
    private fun keyBitsFor(s: PlayerSetup): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        for (b in N64Button.entries) for (input in s.inputs(b)) if (input is PadInput.Key) m[input.code] = (m[input.code] ?: 0) or (1 shl b.retroBit)
        return m
    }

    private fun cKeysFor(s: PlayerSetup): Set<Int> =
        if (s.cHold == null) emptySet() else N64Button.C.flatMap { s.inputs(it) }.mapNotNull { (it as? PadInput.Key)?.code }.toSet()

    /** Whether this player uses [keyCode] for an N64 button (or, with the stick on the D-pad, for the stick; or to hold for the C buttons). */
    fun uses(keyCode: Int): Boolean = keyCode in keyBits ||
        (setup.stick == StickSource.Split && setup.split.any { it is PadInput.Key && it.code == keyCode }) ||
        (stickOnDPad && keyCode in DPAD_CODES) || (setup.stick.usesTriggers && keyCode in TRIGGER_CODES) || keyCode == setup.cHold?.code

    fun key(keyCode: Int, down: Boolean) {
        if (keyCode in TRIGGER_CODES) {
            if (down) { if (keyCode !in held) depthSinceKey = stickL > TRIGGER_REST || stickR > TRIGGER_REST } else if (keyCode in held && !depthSinceKey) depthTriggers = false
        }
        if (down) held.add(keyCode) else held.remove(keyCode)
    }

    fun setAxes(x: Float, y: Float, z: Float, rz: Float) { axes[0] = x; axes[1] = y; axes[2] = z; axes[3] = rz }

    fun setHat(hx: Float, hy: Float) {
        hatKeys = (if (hy < -0.5f) 1 else 0) or (if (hy > 0.5f) 2 else 0) or (if (hx < -0.5f) 4 else 0) or (if (hx > 0.5f) 8 else 0)
    }

    /**
     * Analog L2 / R2 (0..1): pressed past Stick feel's trigger threshold (halfway by default). [forStickL], [forStickR]:
     * what the stick sees of them, 0 for one that's a hotkey now.
     */
    fun setTriggers(l: Float, r: Float, forStickL: Float = l, forStickR: Float = r) {
        stickL = forStickL; stickR = forStickR
        if (l > TRIGGER_REST || r > TRIGGER_REST) { depthTriggers = true; depthSinceKey = true }
        val t = setup.feel.triggerThreshold / 100f
        triggerKeys = (if (l > t) 1 else 0) or (if (r > t) 2 else 0)
    }

    /** Lets go of everything (the pause menu opened, focus lost), buttons held by a tap too. */
    fun release() { held.clear(); hatKeys = 0; triggerKeys = 0; stickL = 0f; stickR = 0f; axes.fill(0f); latchedOn = 0; lastRaw = 0; touchBits = 0; touchStick = null }

    /** Lets go of what a controller holds (its release may go elsewhere); Tap to hold's buttons and the touch controls stay. */
    fun releasePad() { held.clear(); hatKeys = 0; triggerKeys = 0; stickL = 0f; stickR = 0f; axes.fill(0f) }

    /** Lets go of the buttons Tap to hold keeps held (a save state, quitting); buttons pressed now stay pressed. */
    fun releaseLatches() { latchedOn = 0 }

    /** The buttons Tap to hold keeps held now. */
    fun latched(): Set<N64Button> = if (latchedOn == 0) emptySet()
        else LATCHABLE.filter { latchedOn and (1 shl it.retroBit) != 0 }.toSet()

    private fun isHeld(code: Int): Boolean = code in held || when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> hatKeys and 1 != 0
        KeyEvent.KEYCODE_DPAD_DOWN -> hatKeys and 2 != 0
        KeyEvent.KEYCODE_DPAD_LEFT -> hatKeys and 4 != 0
        KeyEvent.KEYCODE_DPAD_RIGHT -> hatKeys and 8 != 0
        KeyEvent.KEYCODE_BUTTON_L2 -> triggerKeys and 1 != 0
        KeyEvent.KEYCODE_BUTTON_R2 -> triggerKeys and 2 != 0
        else -> false
    }

    private fun axisValue(axis: Int): Float = when (axis) {
        MotionEvent.AXIS_X -> axes[0]; MotionEvent.AXIS_Y -> axes[1]
        MotionEvent.AXIS_Z -> axes[2]; MotionEvent.AXIS_RZ -> axes[3]
        else -> 0f
    }

    /**
     * The RetroPad bits for the port: every N64 button whose input is held, and those Tap to hold keeps
     * held (each press of one toggles it). Call once per input change: a press is seen as it comes.
     */
    fun buttons(): Int {
        val raw = rawButtons()
        latchedOn = latchedOn xor (raw and lastRaw.inv() and latchMask)
        lastRaw = raw
        return (raw and latchMask.inv()) or latchedOn
    }

    private fun rawButtons(): Int {
        var mask = touchBits
        val dpadOnStick = stickOnDPad
        // Hold for C buttons (stickless mockup 2026-11-13): the C buttons press only while it's held, and their
        // keys press nothing else then; a key on C buttons only presses them without the hold too ([PlayerSetup.cAloneKeys]).
        val hold = setup.cHold
        // On a trigger that moves the stick there's no hold button, so C buttons that share a key don't press.
        val holding = setup.cHoldPlayed()?.let { isHeld(it.code) } == true
        // Each N64 button's own input and its extras (several controls on one button): any of them presses it.
        for (b in N64Button.entries) {
            val cWithoutHold = hold != null && b in N64Button.C && !holding
            if (cWithoutHold && cAlone.isEmpty()) continue
            val on = inputsOf[b.ordinal].any { input ->
                if (cWithoutHold && !(input is PadInput.Key && input.code in cAlone)) return@any false
                when (input) {
                    is PadInput.Key -> isHeld(input.code) && !(dpadOnStick && input.code in DPAD_CODES) &&
                        !(holding && b !in N64Button.C && input.code in cKeys)
                    is PadInput.Axis -> axisValue(input.axis).let { if (input.positive) it > 0.5f else it < -0.5f }
                }
            }
            if (on) mask = mask or (1 shl b.retroBit)
        }
        return mask
    }

    /**
     * The N64 stick, 1 = a real N64 stick's full tilt (80) each way, up to [StickFeel.MAX], after the dead
     * zone and Stick feel (calibration is applied to the axes before). The D-pad gives full tilt.
     */
    fun stick(): Pair<Float, Float> = touchStick ?: when (setup.stick) {
        StickSource.Split -> setup.feel.apply(splitX, splitY, setup.deadZone)
        StickSource.LeftStick -> setup.feel.apply(axes[0], axes[1], setup.deadZone)
        StickSource.RightStick -> setup.feel.apply(axes[2], axes[3], setup.deadZone)
        // A pad whose triggers only click sends only their keys: full tilt while held.
        StickSource.LeftStickTriggers -> setup.feel.applyTriggers(axes[0], axes[1],
            if (!depthTriggers && KeyEvent.KEYCODE_BUTTON_L2 in held) 1f else stickL, if (!depthTriggers && KeyEvent.KEYCODE_BUTTON_R2 in held) 1f else stickR, setup.deadZone)
        StickSource.DPad -> if (dpadSwapped) 0f to 0f else dpad()
        StickSource.LeftStickDPad -> dpad().takeIf { !dpadSwapped && (it.first != 0f || it.second != 0f) } ?: setup.feel.apply(axes[0], axes[1], setup.deadZone)
    }

    /** The preview uses the same signed halves, before applying Stick feel. */
    internal val splitX get() = tilt(3) - tilt(2)
    internal val splitY get() = tilt(1) - tilt(0)

    private fun tilt(i: Int): Float = when (val input = setup.split[i]) {
        null -> 0f
        is PadInput.Key -> if (isHeld(input.code)) 1f else 0f
        is PadInput.Axis -> axisValue(input.axis).let { (if (input.positive) it else -it).coerceAtLeast(0f) }
    }

    private fun dpad(): Pair<Float, Float> {
        val x = (if (isHeld(KeyEvent.KEYCODE_DPAD_RIGHT)) 1f else 0f) - (if (isHeld(KeyEvent.KEYCODE_DPAD_LEFT)) 1f else 0f)
        val y = (if (isHeld(KeyEvent.KEYCODE_DPAD_DOWN)) 1f else 0f) - (if (isHeld(KeyEvent.KEYCODE_DPAD_UP)) 1f else 0f)
        return x to y
    }

    companion object {
        private fun maskOf(bs: Set<N64Button>) = bs.fold(0) { m, b -> m or (1 shl b.retroBit) }
        private val DPAD_CODES = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

        /** A trigger axis under this is at rest. */
        private const val TRIGGER_REST = 0.02f
        private val TRIGGER_CODES = setOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)

        /** A round dead zone: inside [percent] of the reach is still, outside is scaled so full reach stays full. */
        fun deadZone(x: Float, y: Float, percent: Int): Pair<Float, Float> {
            val r = sqrt(x * x + y * y)
            val dz = percent / 100f
            if (r <= dz || r == 0f) return 0f to 0f
            val scale = ((r - dz) / (1f - dz)).coerceAtMost(1f) / r
            return x * scale to y * scale
        }

        /** The value the host sends for -1..1. */
        fun toRetro(v: Float): Int = (v.coerceIn(-1f, 1f) * 32767).toInt()

        /**
         * The value the host sends for [stick]'s N64 stick: the core runs at 150% sensitivity
         * (`mupen64plus-astick-sensitivity`, so 32767 is 120), and 1 (80) is sent as 32767 / 1.5.
         */
        fun toRetroStick(v: Float): Int = toRetro(v / StickFeel.MAX)

    }
}
