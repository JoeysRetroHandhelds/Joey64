package com.joeysretro.joey64.touch

import com.joeysretro.joey64.controls.N64Button
import kotlin.math.hypot

/**
 * The touch controls' fingers: which control each one holds, the N64 buttons and stick they give Player 1,
 * and the other controls' presses (menu, fast-forward, states, screenshot, macros). Any number of fingers at
 * once. Pure, so it's tested on the JVM; the game screen's layer feeds it MotionEvents' pointers.
 *
 * Slide between buttons On: a finger moved from one button onto another lets the first go and presses the
 * second (the N64 buttons, the C buttons and the D-pad; never onto the menu, states or the stick). Off: a
 * finger keeps the button it came down on.
 *
 * A touch beside the controls counts for the nearest one ([TouchLayouts.REACH]); one in the gap between two buttons
 * presses both ([TouchLayouts.BOTH]).
 */
class TouchInput(private val listener: Listener) {
    interface Listener {
        /** A control that isn't an N64 button ([TouchKind.Menu], [TouchKind.FastForward], ...) pressed or let go. */
        fun onAction(c: TouchControl, down: Boolean)
        /**
         * A control's press taken away, not let go (a closing lid, a system cancel, the layer hidden or turned; settings
         * audit 2026-12-10, T3): only what a hold started ends; nothing a release would do (the menu) happens.
         */
        fun onCancelled(c: TouchControl) = onAction(c, false)
        /** An action that follows the finger: told of its press and its release. The rest are told when a whole tap is over. */
        fun follows(a: com.joeysretro.joey64.controls.HotkeyAction?): Boolean = TouchActions.edges(a)
        /** Something new is held (haptics). */
        fun onPress()
    }

    private var list: List<TouchControl> = emptyList()
    private var placed: List<Placed> = emptyList()
    private var w = 0f
    private var h = 0f
    private var u = 1f
    var settings = TouchSettings()
        private set

    private sealed interface Hold { val index: Int }
    /** [other]: the second control under a thumb between two (-1: none, or both are C buttons of one control). */
    private data class Btn(override val index: Int, val buttons: Set<N64Button>, val other: Int = -1) : Hold
    private data class Action(override val index: Int) : Hold
    private data class Stick(override val index: Int, val ox: Float, val oy: Float, var x: Float, var y: Float, val moved: Boolean) : Hold
    /** A finger on nothing, kept for sliding onto a button. */
    private data class Nothing(override val index: Int = -1) : Hold

    private val holds = HashMap<Int, Hold>()

    fun setup(list: List<TouchControl>, w: Float, h: Float, portrait: Boolean, settings: TouchSettings) {
        if (list != this.list || w != this.w || h != this.h) cancel()
        this.list = list; this.w = w; this.h = h; this.settings = settings
        u = TouchLayouts.unit(w, h, portrait)
        placed = list.map { TouchLayouts.place(it, w, h, portrait) }
    }

    /** Lets every finger go (the pause menu, the layer hidden); actions held get their release. */
    fun cancel() {
        // Let go first, then tell the listener: a release can hide the layer or open the pause menu,
        // which comes back here (report 1678: ConcurrentModificationException in the loop).
        val actions = holds.values.filterIsInstance<Action>().distinct().map { list[it.index] }
        holds.clear()
        for (c in actions) if (!waitForRelease(c)) listener.onCancelled(c)
    }

    val holding: Boolean get() = holds.isNotEmpty()

    /** Finger [id] is on no control (a tap there may be for a pop-up under the controls). */
    fun holdsNothing(id: Int): Boolean = holds[id] is Nothing

    // LidTouch can retract the first finger of a closing lid. Save/load cannot be undone
    // by sending a cancellation after they have already fired.
    // An action's tap waits the same way; the ones that work while held, or after a second of it, start on the press.
    private fun waitForRelease(c: TouchControl) = c.kind == TouchKind.SaveState || c.kind == TouchKind.LoadState ||
        c.kind == TouchKind.Action && !listener.follows(c.action) && !TouchActions.held(c.action)

    fun down(id: Int, x: Float, y: Float) {
        val hd = pick(x, y, buttonsOnly = false)
        // One press from the first finger down on it to the last one up.
        val more = hd is Action && hd in holds.values
        holds[id] = hd
        when (hd) {
            is Action -> if (!more) {
                listener.onPress()
                val control = list[hd.index]
                if (!waitForRelease(control)) listener.onAction(control, true)
            }
            is Btn -> if (hd.buttons.isNotEmpty()) listener.onPress()
            is Stick -> listener.onPress()
            is Nothing -> {}
        }
    }

    fun move(id: Int, x: Float, y: Float) {
        val hd = holds[id] ?: return
        when (hd) {
            is Stick -> { hd.x = x; hd.y = y }
            is Btn -> {
                val p = placed[hd.index]
                // The D-pad follows the thumb round, slide or not; so does the C diamond with Slide on.
                if (p.c.kind == TouchKind.DPad && TouchMath.distance(p, x, y) <= reachOf(p, x)) {
                    val b = TouchMath.dpad(x - p.cx, y - p.cy, p.r)
                    if (b != hd.buttons) { holds[id] = Btn(hd.index, b); if ((b - hd.buttons).isNotEmpty()) listener.onPress() }
                    return
                }
                if (!settings.slide) return
                val next = pick(x, y, buttonsOnly = true, held = hd)
                if (next is Btn && next != hd) { holds[id] = next; if ((next.buttons - hd.buttons).isNotEmpty()) listener.onPress() }
                else if (next is Nothing && awayFrom(hd, x, y)) holds[id] = Nothing()
            }
            is Nothing -> if (settings.slide) {
                val next = pick(x, y, buttonsOnly = true)
                if (next is Btn) { holds[id] = next; if (next.buttons.isNotEmpty()) listener.onPress() }
            }
            // Slid off Reset or Quit before its second is up: not meant, and it takes a new press.
            is Action -> {
                val p = placed[hd.index]
                if (TouchActions.held(p.c.action) && TouchMath.distance(p, x, y) > margin(p) * 2) {
                    holds[id] = Nothing()
                    if (hd !in holds.values) listener.onCancelled(p.c)
                }
            }
        }
    }

    fun up(id: Int) {
        val hd = holds.remove(id) ?: return
        if (hd is Action && hd !in holds.values) listener.onAction(list[hd.index], false)
    }

    /** The RetroPad bits held. */
    fun buttonBits(): Int {
        var m = 0
        for (hd in holds.values) if (hd is Btn) for (b in hd.buttons) m = m or (1 shl b.retroBit)
        return m
    }

    /** The N64 stick (1 = full tilt each way), or null when no finger is on the stick. */
    fun stick(): Pair<Float, Float>? {
        val s = holds.values.firstOrNull { it is Stick } as Stick? ?: return null
        val p = placed[s.index]
        return TouchMath.stick(s.x - s.ox, s.y - s.oy, reach(p), settings)
    }

    fun drawState(): TouchDrawState {
        val pressed = HashSet<Int>(); val buttons = HashSet<N64Button>()
        val knobs = HashMap<Int, Pair<Float, Float>>(); val bases = HashMap<Int, Pair<Float, Float>>()
        for (hd in holds.values) when (hd) {
            is Btn -> {
                if (hd.buttons.isNotEmpty()) pressed += hd.index
                if (hd.other >= 0) pressed += hd.other
                buttons += hd.buttons
            }
            is Action -> pressed += hd.index
            is Stick -> {
                val p = placed[hd.index]
                var dx = hd.x - hd.ox; var dy = hd.y - hd.oy
                val d = hypot(dx, dy); val max = reach(p)
                if (d > max) { dx *= max / d; dy *= max / d }
                knobs[hd.index] = dx to dy
                if (hd.moved) bases[hd.index] = hd.ox to hd.oy
            }
            is Nothing -> {}
        }
        return TouchDrawState(pressed, buttons, knobs, bases)
    }

    /** How far the knob travels: to the base's rim, less the knob. */
    private fun reach(p: Placed) = (p.r - 30 * u * TouchLayouts.detailScale(p.c)).coerceAtLeast(p.r * 0.3f)

    /** How far outside a control a touch counted before the nearest one took the rest; still so for the menu, states and the like. */
    private fun margin(p: Placed) = 10 * u * TouchLayouts.detailScale(p.c)

    /** Where a touch on no control is the stick's (Anywhere on the left half), so the controls there take no more than their margin. */
    private fun stickTakes(x: Float) = settings.stick == TouchStick.LeftHalf && x < w / 2 &&
        placed.any { it.c.kind == TouchKind.Stick && !it.c.hidden }

    /** How far outside [p] a touch at [x] still counts, when nothing else is nearer. */
    private fun reachOf(p: Placed, x: Float): Float {
        val inPlay = p.c.kind == TouchKind.Stick || pressable(p.c.kind)
        return when {
            inPlay && !stickTakes(x) -> TouchLayouts.REACH * u * TouchLayouts.detailScale(p.c)
            p.c.kind == TouchKind.Stick -> p.r * 0.15f
            else -> margin(p)
        }
    }

    private fun pressable(k: TouchKind) = k.button != null || k == TouchKind.C || k == TouchKind.DPad

    /** The finger slid off every button [hd] holds, far enough not to flicker at the edge. */
    private fun awayFrom(hd: Btn, x: Float, y: Float) = listOf(hd.index, hd.other).filter { it >= 0 }
        .all { val p = placed[it]; TouchMath.distance(p, x, y) > maxOf(reachOf(p, x) * 1.25f, margin(p) * 2) }

    private fun stickFree() = holds.values.none { it is Stick }

    /** One thing a finger can be on: a control, or one of the C buttons. [away] is to its outline, [off] to its middle in its own sizes. */
    private class Spot(val index: Int, val button: N64Button?, val away: Float, val off: Float)

    private fun spots(x: Float, y: Float, buttonsOnly: Boolean): List<Spot> = buildList {
        placed.forEachIndexed { i, p ->
            if (p.c.hidden || (buttonsOnly && !pressable(p.c.kind)) || (p.c.kind == TouchKind.Stick && !stickFree())) return@forEachIndexed
            if (p.c.kind == TouchKind.C) {
                val r = TouchLayouts.cRadius(p)
                for ((b, c) in TouchLayouts.cCentres(p)) {
                    val d = hypot(c.first - x, c.second - y)
                    add(Spot(i, b, maxOf(0f, d - r), d / r))
                }
            } else add(Spot(i, p.c.kind.button, TouchMath.distance(p, x, y), hypot((p.cx - x) / p.w, (p.cy - y) / p.h) * 2))
        }
    }

    /** What a finger at ([x], [y]) is on; [held] is what it holds now, so a thumb on two buttons keeps both a little longer. */
    private fun pick(x: Float, y: Float, buttonsOnly: Boolean, held: Btn? = null): Hold {
        val near = spots(x, y, buttonsOnly).sortedWith(compareBy({ it.away }, { it.off }))
        val first = near.firstOrNull()
        val p = first?.let { placed[it.index] }
        val counts = p != null && (if (p.c.kind == TouchKind.C && stickTakes(x)) TouchMath.distance(p, x, y) else first.away) <= reachOf(p, x)
        if (first == null || p == null || !counts) {
            // Anywhere on the left half: the stick comes to the thumb.
            val stick = placed.indexOfFirst { it.c.kind == TouchKind.Stick && !it.c.hidden }
            if (!buttonsOnly && stick >= 0 && stickTakes(x) && stickFree()) return Stick(stick, x, y, x, y, moved = true)
            return Nothing()
        }
        val i = first.index
        return when (p.c.kind) {
            TouchKind.Stick -> if (settings.stick == TouchStick.Fixed) Stick(i, p.cx, p.cy, x, y, false) else Stick(i, x, y, x, y, false)
            TouchKind.DPad -> Btn(i, TouchMath.dpad(x - p.cx, y - p.cy, p.r))
            else -> {
                val b = first.button ?: return Action(i)
                val second = near.getOrNull(1)?.takeIf { between(first, it, x, y, held) } ?: return Btn(i, setOf(b))
                // The lower one first, so the same two buttons are the same hold whichever is nearer.
                Btn(minOf(i, second.index), setOf(b, second.button!!), if (second.index == i) -1 else maxOf(i, second.index))
            }
        }
    }

    /** The finger is in the gap between [a], the nearest, and [b]: on neither, and close to both. */
    private fun between(a: Spot, b: Spot, x: Float, y: Float, held: Btn?): Boolean {
        val one = a.button ?: return false
        val two = b.button ?: return false
        // Start pauses most games: never pressed by the way.
        if (a.away <= 0f || one == N64Button.Start || two == N64Button.Start) return false
        val p = placed[b.index]
        if (stickTakes(x)) return false
        val keeps = held != null && one in held.buttons && two in held.buttons
        if (b.away > TouchLayouts.BOTH * u * TouchLayouts.detailScale(p.c) * (if (keeps) 1.25f else 1f)) return false
        // In the middle of the C buttons no two are meant more than the others.
        return a.index != b.index || hypot(x - p.cx, y - p.cy) > TouchLayouts.cRadius(p)
    }
}
