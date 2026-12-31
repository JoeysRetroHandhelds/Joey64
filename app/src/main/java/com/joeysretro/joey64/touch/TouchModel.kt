package com.joeysretro.joey64.touch

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.controls.StickFeel
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Touch controls (mockup 2026-11-09, scratchpad build_touch3.py / touch3_mock.png;
 * the 2026-11-05 design redrawn): what is on the screen, where, and how it behaves. Player 1's.
 *
 * Places are in units: a 374th of the screen's height in landscape, of its width in portrait (the drawings
 * were 832x374 units for a phone). A control keeps its distance from the edge it's nearest, so
 * the same layout fits a 20:9 phone and a 16:9 handheld (on 16:9 the right side moves in, mockup screen 2),
 * and in portrait the controls keep their place above the bottom edge.
 */
enum class TouchKind(@StringRes val label: Int) {
    L(com.joeysretro.joey64.R.string.touch_kind_l), R(com.joeysretro.joey64.R.string.touch_kind_r), Z(com.joeysretro.joey64.R.string.touch_kind_z), Start(com.joeysretro.joey64.R.string.touch_kind_start), Menu(com.joeysretro.joey64.R.string.touch_kind_menu),
    Stick(com.joeysretro.joey64.R.string.touch_kind_stick), C(com.joeysretro.joey64.R.string.touch_kind_c), B(com.joeysretro.joey64.R.string.touch_kind_b), A(com.joeysretro.joey64.R.string.touch_kind_a),
    DPad(com.joeysretro.joey64.R.string.touch_kind_dpad), FastForward(com.joeysretro.joey64.R.string.touch_kind_fast_forward), SaveState(com.joeysretro.joey64.R.string.touch_kind_save_state),
    LoadState(com.joeysretro.joey64.R.string.touch_kind_load_state), Screenshot(com.joeysretro.joey64.R.string.touch_kind_screenshot), Macro(com.joeysretro.joey64.R.string.touch_kind_macro),
    /** What a hotkey does, on a button ([TouchControl.action] says which one; [TouchActions]). */
    Action(com.joeysretro.joey64.R.string.touch_kind_action);

    val added: Boolean get() = ordinal >= DPad.ordinal

    /** The N64 button it presses (the C buttons and D-pad press one of four by where the thumb is). */
    val button: N64Button? get() = when (this) {
        L -> N64Button.L; R -> N64Button.R; Z -> N64Button.Z; Start -> N64Button.Start; B -> N64Button.B; A -> N64Button.A
        else -> null
    }
}

enum class TouchShape { Pill, Circle, Stick, Diamond, Cross }

/** What a button of an action shows: the action's icon on a round button, or its name on a wide one. */
enum class TouchShows(@StringRes val label: Int) { Icon(R.string.touch_shows_icon), Name(R.string.touch_shows_name) }

/** The hotkeys a touch button can have, in the Hotkeys page's groups; the ones with a control of their own aren't here. */
object TouchActions {
    val groups: List<Pair<Int, List<HotkeyAction>>> = listOf(
        R.string.hotkeys_section_states to listOf(HotkeyAction.NextSlot, HotkeyAction.PrevSlot, HotkeyAction.UndoLoad, HotkeyAction.UndoSave),
        R.string.hotkeys_section_sound to listOf(HotkeyAction.VolumeUp, HotkeyAction.VolumeDown, HotkeyAction.Mute),
        R.string.hotkeys_section_picture to listOf(HotkeyAction.UpscaleUp, HotkeyAction.UpscaleDown, HotkeyAction.NextShader,
            HotkeyAction.ShaderToggle, HotkeyAction.HdrToggle, HotkeyAction.TexPackToggle, HotkeyAction.Stats),
        R.string.hotkeys_section_game to listOf(HotkeyAction.Pause, HotkeyAction.FrameAdvance, HotkeyAction.SlowMotion, HotkeyAction.Rewind,
            HotkeyAction.Turbo, HotkeyAction.DPadSwap, HotkeyAction.GameShark, HotkeyAction.Achievements, HotkeyAction.Reset, HotkeyAction.Quit),
    )
    val all: Set<HotkeyAction> = groups.flatMap { it.second }.toSet()

    /** These end the play: they go off after [HOLD_MS] of pressing, filling up meanwhile. */
    fun held(a: HotkeyAction?) = a == HotkeyAction.Reset || a == HotkeyAction.Quit
    const val HOLD_MS = 1000L

    /** Both edges count (going back, the cheat device's button, a volume that goes on while held); the rest act on the press. */
    fun edges(a: HotkeyAction?) = a == HotkeyAction.Rewind || a == HotkeyAction.GameShark || a == HotkeyAction.VolumeUp || a == HotkeyAction.VolumeDown
}

/**
 * One control: [x], [y] its centre in units from the left (or, [fromRight], the right) edge and from the top
 * (or, [fromBottom], the bottom); [w], [h] its drawn size at 100% (a circle's are its diameter); [size]
 * scales it; [opacity] is its own (null: the page's Opacity); [macro] names Player 1's macro on a Macro button.
 * [action] is an Action button's hotkey; [shows]: its icon or its name (null: as the button has always been drawn).
 */
data class TouchControl(
    val kind: TouchKind,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val fromRight: Boolean = false,
    val fromBottom: Boolean = false,
    val size: Int = 100,
    val opacity: Int? = null,
    val hidden: Boolean = false,
    val macro: String? = null,
    val action: HotkeyAction? = null,
    val shows: TouchShows? = null,
    /** Its own colour; null: the page's set decides ([TouchColours]). */
    val colour: TouchColour? = null,
) {
    val shape: TouchShape get() = when (kind) {
        TouchKind.Stick -> TouchShape.Stick
        TouchKind.C -> TouchShape.Diamond
        TouchKind.DPad -> TouchShape.Cross
        TouchKind.L, TouchKind.R, TouchKind.Z, TouchKind.Start, TouchKind.Macro -> TouchShape.Pill
        TouchKind.SaveState, TouchKind.LoadState, TouchKind.Action -> if (face == TouchShows.Icon) TouchShape.Circle else TouchShape.Pill
        else -> TouchShape.Circle
    }

    /** The hotkey it stands for, when it has an icon to show: an Action button's, or Save state's and Load state's. */
    val hotkey: HotkeyAction? get() = when (kind) {
        TouchKind.Action -> action
        TouchKind.SaveState -> HotkeyAction.Save
        TouchKind.LoadState -> HotkeyAction.Load
        else -> null
    }

    /** Its face now: an Action button starts with its icon, Save state and Load state with their word; null: the kind has no choice. */
    val face: TouchShows? get() = when (kind) {
        TouchKind.Action -> shows ?: TouchShows.Icon
        TouchKind.SaveState, TouchKind.LoadState -> shows ?: TouchShows.Name
        else -> null
    }

    /** The same button with [s] on it: round for its icon, as wide as its [name] needs for the name; its place stays. */
    fun showing(s: TouchShows, name: String): TouchControl {
        val (w, h) = if (s == TouchShows.Icon) TouchLayouts.ICON_SIZE to TouchLayouts.ICON_SIZE else TouchLayouts.nameSize(kind, name)
        return copy(shows = s, w = w, h = h)
    }

    /** What the editor's sheet calls it ("Z button", the macro's name, or the action's). */
    fun title(words: Words): String = when {
        kind == TouchKind.Macro && macro != null -> macro
        kind == TouchKind.Action && action != null -> words.get(action.label)
        else -> words.get(kind.label)
    }

    /** Same control (the editor keeps its pick across edits): the kind, and the macro or the action for a button of one. */
    fun sameAs(o: TouchControl) = kind == o.kind && macro == o.macro && action == o.action

    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("x", x.toDouble()).put("y", y.toDouble())
        .put("w", w.toDouble()).put("h", h.toDouble()).put("right", fromRight).put("bottom", fromBottom).put("size", size)
        .also { o -> opacity?.let { o.put("opacity", it) }; if (hidden) o.put("hidden", true); macro?.let { o.put("macro", it) }
            action?.let { o.put("action", it.name) }; shows?.let { o.put("shows", it.name) }
            colour?.let { o.put("colour", it.name) } }

    companion object {
        fun fromJson(o: JSONObject): TouchControl? {
            val kind = TouchKind.entries.firstOrNull { it.name == o.optString("kind") } ?: return null
            val action = HotkeyAction.entries.firstOrNull { it.name == o.optString("action") && it in TouchActions.all }
            if (kind == TouchKind.Action && action == null) return null
            return TouchControl(kind, o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(),
                o.optDouble("w", 40.0).toFloat().coerceIn(8f, 400f), o.optDouble("h", 40.0).toFloat().coerceIn(8f, 400f),
                o.optBoolean("right"), o.optBoolean("bottom"), o.optInt("size", 100).coerceIn(TouchLayouts.SIZE_MIN, TouchLayouts.SIZE_MAX),
                if (o.has("opacity")) o.optInt("opacity").coerceIn(10, 100) else null, o.optBoolean("hidden"),
                o.optString("macro").takeIf { o.has("macro") }, action.takeIf { kind == TouchKind.Action },
                TouchShows.entries.firstOrNull { it.name == o.optString("shows") },
                TouchColour.entries.firstOrNull { it.name == o.optString("colour") })
        }
    }
}

/** A control's place on a screen, in pixels: its centre and drawn size. */
data class Placed(val c: TouchControl, val cx: Float, val cy: Float, val w: Float, val h: Float) {
    val r: Float get() = min(w, h) / 2
}

object TouchLayouts {
    const val UNITS = 374f
    const val SIZE_MIN = 50
    const val SIZE_MAX = 200
    /** The C buttons' and D-pad's arms: a C button's centre is this far (in its own diameters) from the middle. */
    const val C_SPREAD = 30f / 32f

    private fun l(kind: TouchKind, x: Float, y: Float, w: Float, h: Float) = TouchControl(kind, x, y, w, h)
    /** Right side of the 832-unit drawing: kept from the right edge. */
    private fun r(kind: TouchKind, x: Float, y: Float, w: Float, h: Float) = TouchControl(kind, 832f - x, y, w, h, fromRight = true)

    /**
     * The landscape layout (mockup screen 1, in the 832x374 drawing's units; centres). The D-pad is in it since
     * 2026-11-30 (touch-dpad mockup, joey64-notes docs/img/touch-dpad.png): Pokemon
     * Stadium's menus take the D-pad only, and a player on touch controls couldn't move them (report 223). A layout never
     * edited is the default, so it gets the D-pad; a saved one keeps its own until Reset layouts.
     */
    val LANDSCAPE: List<TouchControl> = listOf(
        l(TouchKind.L, 12f + 58f, 12f + 17f, 116f, 34f),
        l(TouchKind.Start, 14f + 36f, 58f + 14f, 72f, 28f),
        l(TouchKind.Menu, 112f, 72f, 36f, 36f),
        l(TouchKind.DPad, 100f, 142f, 84f, 84f),
        l(TouchKind.Stick, 100f, 262f, 150f, 150f),
        r(TouchKind.R, 704f + 58f, 12f + 17f, 116f, 34f),
        r(TouchKind.C, 752f, 134f, 92f, 92f),
        r(TouchKind.B, 712f, 232f, 54f, 54f),
        r(TouchKind.A, 774f, 282f, 64f, 64f),
        r(TouchKind.Z, 668f + 29f, 288f + 20f, 58f, 40f),
    )

    /** Portrait (mockup screen 6, a 374 x 831 phone): kept above the bottom edge. */
    private const val PORTRAIT_H = 2400f / (1080f / UNITS)
    private fun p(kind: TouchKind, x: Float, y: Float, w: Float, h: Float) = TouchControl(kind, x, PORTRAIT_H - y, w, h, fromBottom = true)
    val PORTRAIT: List<TouchControl> = listOf(
        p(TouchKind.L, 14f + 55f, 336f + 17f, 110f, 34f),
        p(TouchKind.R, 250f + 55f, 336f + 17f, 110f, 34f),
        p(TouchKind.C, 300f, 438f, 92f, 92f),
        p(TouchKind.DPad, 80f, 438f, 84f, 84f),
        p(TouchKind.Stick, 100f, 560f, 150f, 150f),
        p(TouchKind.B, 262f, 540f, 56f, 56f),
        p(TouchKind.A, 322f, 590f, 66f, 66f),
        p(TouchKind.Z, 196f + 31f, 600f + 20f, 62f, 40f),
        p(TouchKind.Start, 120f + 36f, 760f + 14f, 72f, 28f),
        p(TouchKind.Menu, 222f, 774f, 36f, 36f),
    )

    private fun key(kind: TouchKind, x: Int, y: Int, w: Int, h: Int = w) =
        TouchControl(kind, x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), fromBottom = true)

    // Centre a tall phone's game above the button area when it has no page.
    fun gameTop(width: Float, height: Float): Int {
        if (width <= 0 || height <= 0 || fit(PORTRAIT, width, height) !== phone) return 48
        return ((height - width * (.75f + 357f / UNITS)) * 500 / height).toInt().coerceAtLeast(48)
    }

    private val phone = listOf(
        key(TouchKind.L, 61, 330, 94, 34), key(TouchKind.R, 313, 330, 94, 34),
        key(TouchKind.C, 301, 251, 95), key(TouchKind.DPad, 73, 251, 86),
        key(TouchKind.Stick, 79, 150, 112), key(TouchKind.B, 247, 172, 55),
        key(TouchKind.A, 316, 135, 68), key(TouchKind.Z, 187, 242, 74, 40),
        key(TouchKind.Start, 173, 114, 66, 30), key(TouchKind.Menu, 231, 114, 34),
    )
    private val upright = listOf(
        key(TouchKind.L, 51, 276, 78, 29), key(TouchKind.R, 323, 276, 78, 29),
        key(TouchKind.C, 310, 215, 76), key(TouchKind.DPad, 60, 226, 59),
        key(TouchKind.Stick, 73, 150, 78), key(TouchKind.B, 259, 154, 44),
        key(TouchKind.A, 322, 135, 50), key(TouchKind.Z, 187, 205, 63, 35),
        key(TouchKind.Start, 170, 131, 60, 26), key(TouchKind.Menu, 220, 131, 29),
    )
    private val compact = listOf(
        key(TouchKind.L, 50, 164, 78, 28), key(TouchKind.R, 324, 164, 78, 28),
        key(TouchKind.C, 310, 112, 65), key(TouchKind.DPad, 62, 117, 63),
        key(TouchKind.Stick, 74, 47, 75), key(TouchKind.B, 253, 60, 42),
        key(TouchKind.A, 315, 44, 48), key(TouchKind.Z, 187, 107, 64, 33),
        key(TouchKind.Start, 162, 30, 59, 25), key(TouchKind.Menu, 214, 30, 31),
    )

    /** Fit only Automatic below the default 4:3 picture. Leave saved coordinates alone. */
    fun fit(list: List<TouchControl>, width: Float, height: Float): List<TouchControl> {
        if (list !== PORTRAIT || width <= 0f || height < width) return list
        val room = (height * 0.952f / width - 0.75f) * UNITS
        return when {
            room >= 357 -> phone
            room >= 300 -> upright
            room >= 188 -> compact
            else -> strip(list, room)
        }
    }

    // Classic and the two named size presets retain their original dimensions.
    fun presetBase(vertical: Boolean, width: Float, height: Float): List<TouchControl> {
        if (!vertical) return LANDSCAPE
        val list = PORTRAIT
        if (width <= 0f || height < width) return list
        val room = (height * 0.952f / width - 0.75f) * UNITS
        val spread = PORTRAIT_H - 336f
        // A held shoulder glows six units past its face.
        val scale = ((room - 8f) / spread).coerceAtMost(1f)
        if (scale >= 1f) return list
        if (scale >= 0.5f) return list.map { it.copy(y = it.y * scale, w = it.w * scale, h = it.h * scale) }

        return strip(list, room)
    }

    private fun strip(list: List<TouchControl>, room: Float): List<TouchControl> {
        // Short inner displays have as little as 75 units. Keep the three directional
        // controls in their own columns and split the remaining buttons into two rows.
        val band = minOf(room, 114f)
        val pad = minOf(62f, band - 22f)
        val key = minOf(32f, (band - 26f) / 2)
        return list.map { c ->
            fun column(x: Float) = c.copy(x = x, y = band / 2, w = pad, h = pad)
            fun button(x: Float, upper: Boolean, w: Float = key) =
                c.copy(x = x, y = band / 2 + (if (upper) 1 else -1) * (key / 2 + 2), w = w, h = key)
            when (c.kind) {
                TouchKind.Stick -> column(42f)
                TouchKind.DPad -> column(109f)
                TouchKind.C -> column(261f)
                TouchKind.L -> button(162f, true, 38f)
                TouchKind.Z -> button(162f, false, 38f)
                TouchKind.R -> button(331f, true, 66f)
                TouchKind.B -> button(313f, false)
                TouchKind.A -> button(348f, false)
                TouchKind.Start -> button(205f, true, 38f)
                TouchKind.Menu -> button(205f, false)
                else -> c
            }
        }
    }

    // Match the knob, input reach, lettering and hit margins to smaller base dimensions.
    fun detailScale(c: TouchControl): Float {
        val reference = if (c.fromBottom) PORTRAIT.firstOrNull { it.kind == c.kind } else null
        val ratio = when {
            reference == null -> 1f
            // Compact L and R have different widths but the same one-letter label.
            c.kind == TouchKind.L || c.kind == TouchKind.R -> minOf(1f, c.h / reference.h)
            else -> minOf(1f, c.w / reference.w, c.h / reference.h)
        }
        return ratio * c.size / 100f
    }

    /** What Add puts in the middle: its drawn size. */
    fun newControl(kind: TouchKind, screenW: Float, screenH: Float, portrait: Boolean, macro: String? = null, action: HotkeyAction? = null): TouchControl {
        val (w, h) = when (kind) {
            TouchKind.DPad -> 110f to 110f
            TouchKind.SaveState, TouchKind.LoadState -> 72f to 28f
            TouchKind.Macro -> 96f to 30f
            else -> ICON_SIZE to ICON_SIZE
        }
        val u = unit(screenW, screenH, portrait)
        val cy = if (portrait) screenH * 0.62f / u else screenH / 2 / u
        return TouchControl(kind, screenW / 2 / u, if (portrait) screenH / u - cy else cy, w, h, fromBottom = portrait, macro = macro, action = action)
    }

    /** A round added button's size, and an icon's. */
    const val ICON_SIZE = 40f

    /** A name's button: Save state's and Load state's are the size they've always been, an action's is as wide as its name. */
    fun nameSize(kind: TouchKind, name: String): Pair<Float, Float> =
        if (kind != TouchKind.Action) 72f to 28f
        else (name.sumOf { if (it.code > 0x2E7F) 13.0 else 7.0 }.toFloat() + 26f).coerceIn(60f, 170f) to 30f

    /** Keep the same hit targets and anchors in the editor and during play. */
    fun sized(base: List<TouchControl>, vertical: Boolean, large: Boolean): List<TouchControl> {
        val short = vertical && base.first { it.kind == TouchKind.Stick }.w < 75f
        return base.map { c ->
            if (!large) {
                // Pull groups closer to their edges while retaining the central Start/Menu pair.
                val x = when {
                    short -> c.x
                    !vertical || c.x < 130f -> c.x * 0.86f
                    c.x > 240f -> UNITS - (UNITS - c.x) * 0.86f
                    else -> c.x
                }
                c.copy(size = 82, x = x, y = if (vertical && !short) c.y * 0.86f else c.y)
            } else if (short) {
                // On nearly square screens the two-row strip already uses most of the space.
                c.copy(size = if (c.kind in listOf(TouchKind.Stick, TouchKind.C, TouchKind.DPad)) 105 else 103)
            } else if (vertical) {
                val k = base.first { it.kind == TouchKind.Stick }.w / 150f
                when (c.kind) {
                    TouchKind.L, TouchKind.R -> c.copy(size = 115, y = c.y - 5f * k)
                    TouchKind.Stick -> c.copy(size = 110, y = c.y - 14f * k)
                    TouchKind.DPad -> c.copy(size = 112, y = c.y + 4f * k)
                    TouchKind.B -> c.copy(size = 115, x = 259f)
                    TouchKind.A -> c.copy(size = 115, x = 321f)
                    else -> c.copy(size = 115)
                }
            } else when (c.kind) {
                TouchKind.Stick -> c.copy(size = 112, y = 277f)
                TouchKind.DPad -> c.copy(size = 110, y = 144f)
                TouchKind.Start -> c.copy(size = 110, x = 52f)
                TouchKind.Menu -> c.copy(size = 110, x = 123f)
                TouchKind.B -> c.copy(size = 114, x = 124f, y = 227f)
                TouchKind.A -> c.copy(size = 114, x = 56f, y = 287f)
                TouchKind.Z -> c.copy(size = 114, x = 146f, y = 307f)
                else -> c.copy(size = 114)
            }
        }
    }

    fun unit(screenW: Float, screenH: Float, portrait: Boolean) = (if (portrait) screenW else screenH) / UNITS

    fun place(c: TouchControl, screenW: Float, screenH: Float, portrait: Boolean): Placed {
        val u = unit(screenW, screenH, portrait)
        val k = c.size / 100f
        val w = c.w * u * k; val h = c.h * u * k
        // The whole outline stays on screen, its 2-unit stroke too: a control grown by Size or saved near an edge drew
        // past it, so the centre moves in until it fits (one wider than the screen sits in the middle). The editor's
        // ring and corner handles (TouchDraw.drawMark) reach MARK units past the outline at any size, so that much is
        // kept too: the same spot in the editor and in play, with the marks whole around it.
        val m = maxOf(EDGE * k, MARK) * u
        fun keep(v: Float, half: Float, side: Float) =
            if (2 * (half + m) >= side) side / 2 else v.coerceIn(half + m, side - half - m)
        return Placed(c, keep(if (c.fromRight) screenW - c.x * u else c.x * u, w / 2, screenW),
            keep(if (c.fromBottom) screenH - c.y * u else c.y * u, h / 2, screenH), w, h)
    }

    /** Room kept between an outline and the screen's edge, in units: the drawn strokes are 2 units, centred on it. */
    private const val EDGE = 1.5f

    /** How far the editor's marks reach past a control's outline, in units: the ring 5 out, a corner handle 4.5 past it. */
    const val MARK = 9.5f
    const val GRID = 8f

    /** How far outside a button or the stick a touch still counts when nothing else is nearer, in units (about 4 mm on a phone). */
    const val REACH = 24f

    /** A touch on no button but this close to two presses both, in units: about the middle third of the gap between A and B. */
    const val BOTH = 14f

    /** A control this close to the screen's side is reached from there: Android's Back swipe is kept off all of it, in units. */
    private const val SIDE = 40f

    /**
     * Where Android's Back swipe is kept off ([left, top, right, bottom] in pixels): each control by a side of the
     * screen, out to that side; with Anywhere on the left half, the stick's whole half.
     */
    fun backSwipeRects(list: List<TouchControl>, screenW: Float, screenH: Float, portrait: Boolean, stick: TouchStick): List<FloatArray> {
        val u = unit(screenW, screenH, portrait)
        val shown = list.filter { !it.hidden }
        if (stick == TouchStick.LeftHalf && shown.any { it.kind == TouchKind.Stick })
            return listOf(floatArrayOf(0f, 0f, screenW / 2, screenH)) + sides(shown, screenW, screenH, portrait, u).filter { it[2] >= screenW }
        return sides(shown, screenW, screenH, portrait, u)
    }

    private fun sides(list: List<TouchControl>, screenW: Float, screenH: Float, portrait: Boolean, u: Float) = list.mapNotNull { c ->
        val p = place(c, screenW, screenH, portrait)
        val l = p.cx - p.w / 2; val r = p.cx + p.w / 2
        val m = 10 * u
        val top = max(0f, p.cy - p.h / 2 - m); val bottom = min(screenH, p.cy + p.h / 2 + m)
        when {
            l <= SIDE * u -> floatArrayOf(0f, top, r + m, bottom)
            r >= screenW - SIDE * u -> floatArrayOf(l - m, top, screenW, bottom)
            else -> null
        }
    }

    /**
     * [c] moved so its centre is at ([cx], [cy]) pixels: kept from the nearer side (and in portrait from the bottom),
     * [snap] units on the grid when the editor's Grid is on.
     */
    fun moveTo(c: TouchControl, cx: Float, cy: Float, screenW: Float, screenH: Float, portrait: Boolean, snap: Float = 0f): TouchControl {
        val u = unit(screenW, screenH, portrait)
        fun s(v: Float) = if (snap > 0f) Math.round(v / snap) * snap else v
        val x = cx.coerceIn(0f, screenW) / u
        val y = cy.coerceIn(0f, screenH) / u
        val right = cx > screenW / 2
        val wu = screenW / u; val hu = screenH / u
        // Snap from the same origin as drawGrid before converting to edge-relative storage.
        val sx = s(x).coerceIn(0f, wu)
        val sy = s(y).coerceIn(0f, hu)
        return if (portrait) c.copy(x = sx, y = hu - sy, fromRight = false, fromBottom = true)
        else c.copy(x = if (right) wu - sx else sx, y = sy, fromRight = right, fromBottom = false)
    }

    fun toJson(list: List<TouchControl>) = JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }
    fun fromJson(a: JSONArray?): List<TouchControl>? = a?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i)?.let(TouchControl::fromJson) } }

    /** The C buttons' four centres around a diamond at [p]: up, down, left, right. */
    fun cCentres(p: Placed): List<Pair<N64Button, Pair<Float, Float>>> {
        val d = p.w / 2 * (1f - 32f / 92f)
        return listOf(N64Button.CUp to (p.cx to p.cy - d), N64Button.CDown to (p.cx to p.cy + d),
            N64Button.CLeft to (p.cx - d to p.cy), N64Button.CRight to (p.cx + d to p.cy))
    }

    fun cRadius(p: Placed) = p.w * 16f / 92f
}

enum class TouchPreset(@StringRes val label: Int, @StringRes val info: Int) {
    Automatic(R.string.touch_preset_auto, R.string.touch_preset_auto_info),
    Classic(R.string.touch_preset_classic, R.string.touch_preset_classic_info),
    Compact(R.string.touch_preset_compact, R.string.touch_preset_compact_info),
    Large(R.string.touch_preset_large, R.string.touch_preset_large_info),
    Custom(R.string.touch_preset_custom, R.string.touch_preset_custom_info),
}

enum class TouchShow(@StringRes val label: Int, @StringRes val detail: Int) {
    NoController(R.string.touch_show_no_controller, R.string.touch_show_no_controller_detail),
    Always(R.string.touch_show_always, R.string.touch_show_always_detail),
    Never(R.string.touch_show_never, R.string.touch_show_never_detail),
}

enum class PortraitSize(@StringRes val label: Int, @StringRes val detail: Int) {
    Automatic(R.string.touch_preset_auto, R.string.touch_page_auto_detail),
    Full(R.string.touch_page_full, R.string.touch_page_full_detail),
    Scaled(R.string.touch_page_scaled, R.string.touch_page_scaled_detail);

    companion object {
        fun available(context: android.content.Context, enabled: Boolean): Boolean {
            val screens = com.joeysretro.joey64.video.OtherScreen
            return enabled && screens.PAGES && screens.second(context) == null && screens.tv(context) == null
        }
    }

    fun scaled(width: Int, height: Int) = this == Scaled || (this == Automatic && height * 4L >= 7L * width)
}

enum class TouchStick(@StringRes val label: Int, @StringRes val detail: Int) {
    Fixed(R.string.touch_stick_fixed, R.string.touch_stick_fixed_detail),
    Recentre(R.string.touch_stick_recentre, R.string.touch_stick_recentre_detail),
    LeftHalf(R.string.touch_stick_left_half, R.string.touch_stick_left_half_detail),
}

/** Settings › Controls › Touch controls (mockup screen 8), All games or one game. Null layouts: the ones. */
data class TouchSettings(
    val show: TouchShow = TouchShow.NoController,
    val opacity: Int = 60,
    val haptics: Boolean = true,
    /** Seconds without a touch before they fade; 0 never. */
    val hideAfter: Int = 0,
    val stick: TouchStick = TouchStick.Recentre,
    val sensitivity: Int = 100,
    val deadZone: Int = 8,
    val fullAt: Int = 85,
    val slide: Boolean = true,
    val landscape: List<TouchControl>? = null,
    val portrait: List<TouchControl>? = null,
    // Keep the last edited controls even when a built-in layout is selected.
    // Missing selectors in old files imply Custom if that orientation has edits.
    val landscapePreset: TouchPreset? = null,
    val portraitPreset: TouchPreset? = null,
    val pageSize: PortraitSize = PortraitSize.Automatic,
    val colours: TouchColours = TouchColours.N64,
) {
    fun layout(portrait: Boolean): List<TouchControl> = (if (portrait) this.portrait else landscape)
        ?: if (portrait) TouchLayouts.PORTRAIT else TouchLayouts.LANDSCAPE

    fun hasCustom(vertical: Boolean) = (if (vertical) portrait else landscape) != null

    fun preset(vertical: Boolean): TouchPreset {
        val selected = if (vertical) portraitPreset else landscapePreset
        return selected?.takeUnless { it == TouchPreset.Custom && !hasCustom(vertical) }
            ?: if (hasCustom(vertical)) TouchPreset.Custom else TouchPreset.Automatic
    }

    fun withPreset(vertical: Boolean, value: TouchPreset): TouchSettings {
        if (value == TouchPreset.Custom && !hasCustom(vertical)) return this
        val key = value.takeUnless { it == TouchPreset.Custom || (it == TouchPreset.Automatic && !hasCustom(vertical)) }
        return if (vertical) copy(portraitPreset = key) else copy(landscapePreset = key)
    }

    fun resolved(vertical: Boolean, width: Float, height: Float): List<TouchControl> {
        val selected = preset(vertical)
        if (selected == TouchPreset.Custom) return layout(vertical)
        val base = if (vertical) TouchLayouts.PORTRAIT else TouchLayouts.LANDSCAPE
        if (selected == TouchPreset.Classic) return base
        if (selected == TouchPreset.Automatic) return TouchLayouts.fit(base, width, height)
        val fitted = TouchLayouts.presetBase(vertical, width, height)
        return TouchLayouts.sized(fitted, vertical, selected == TouchPreset.Large)
    }

    fun withLayout(portrait: Boolean, list: List<TouchControl>?) =
        if (portrait) copy(portrait = list, portraitPreset = null) else copy(landscape = list, landscapePreset = null)

    /**
     * Macro buttons whose macro isn't in [seen]: renamed by [renames] when the new name is there, dropped when their
     * macro is in [removed]; others stay as they are (TouchStore.macrosChanged).
     */
    fun withMacros(renames: Map<String, String>, removed: Set<String>, seen: Set<String>): TouchSettings {
        fun fix(list: List<TouchControl>?) = list?.mapNotNull { c ->
            val m = c.macro
            when {
                c.kind != TouchKind.Macro || m == null || m in seen -> c
                renames[m]?.let { it in seen } == true -> c.copy(macro = renames[m])
                m in removed -> null
                else -> c
            }
        }
        return copy(landscape = fix(landscape), portrait = fix(portrait))
    }

    fun toJson(): JSONObject = JSONObject().put("version", 1).put("show", show.name).put("opacity", opacity).put("haptics", haptics)
        .put("hideAfter", hideAfter).put("stick", stick.name).put("sensitivity", sensitivity).put("deadZone", deadZone)
        .put("fullAt", fullAt).put("slide", slide)
        .put("pageSize", pageSize.name).put("colours", colours.name)
        .put("landscapePreset", landscapePreset?.name).put("portraitPreset", portraitPreset?.name)
        .also { o -> landscape?.let { o.put("landscape", TouchLayouts.toJson(it)) }; portrait?.let { o.put("portrait", TouchLayouts.toJson(it)) } }

    /** The rows that differ from [o] (a game's dots against All games). */
    fun changedFrom(o: TouchSettings): Set<String> = buildSet {
        if (show != o.show) add(ROW_SHOW); if (opacity != o.opacity) add(ROW_OPACITY); if (haptics != o.haptics) add(ROW_HAPTICS)
        if (hideAfter != o.hideAfter) add(ROW_HIDE); if (stick != o.stick) add(ROW_STICK); if (sensitivity != o.sensitivity) add(ROW_SENS)
        if (deadZone != o.deadZone) add(ROW_DEAD); if (fullAt != o.fullAt) add(ROW_FULL); if (slide != o.slide) add(ROW_SLIDE)
        if (landscape != o.landscape || preset(false) != o.preset(false)) add(ROW_LANDSCAPE)
        if (pageSize != o.pageSize) add(ROW_PAGE)
        if (colours != o.colours) add(ROW_COLOURS)
        if (portrait != o.portrait || preset(true) != o.preset(true)) add(ROW_PORTRAIT)
    }

    /** [row] set as [from] has it (Y: a game's row back to All games', All games' to the default). */
    fun rowFrom(row: String, from: TouchSettings): TouchSettings = when (row) {
        ROW_SHOW -> copy(show = from.show); ROW_OPACITY -> copy(opacity = from.opacity); ROW_HAPTICS -> copy(haptics = from.haptics)
        ROW_HIDE -> copy(hideAfter = from.hideAfter); ROW_STICK -> copy(stick = from.stick); ROW_SENS -> copy(sensitivity = from.sensitivity)
        ROW_DEAD -> copy(deadZone = from.deadZone); ROW_FULL -> copy(fullAt = from.fullAt); ROW_SLIDE -> copy(slide = from.slide)
        ROW_LANDSCAPE -> copy(landscape = from.landscape, landscapePreset = from.landscapePreset)
        ROW_PAGE -> copy(pageSize = from.pageSize)
        ROW_COLOURS -> copy(colours = from.colours)
        ROW_PORTRAIT -> copy(portrait = from.portrait, portraitPreset = from.portraitPreset)
        else -> this
    }

    companion object {
        const val ROW_PAGE = "tPageSize"
        const val ROW_COLOURS = "tColours"
        const val ROW_SHOW = "tShow"; const val ROW_OPACITY = "tOpacity"; const val ROW_HAPTICS = "tHaptics"; const val ROW_HIDE = "tHide"
        const val ROW_STICK = "tStick"; const val ROW_SENS = "tSens"; const val ROW_DEAD = "tDead"; const val ROW_FULL = "tFull"
        const val ROW_SLIDE = "tSlide"; const val ROW_LANDSCAPE = "tLandscape"; const val ROW_PORTRAIT = "tPortrait"

        val OPACITY_RANGE = 10..100
        val SENS_RANGE = 50..200
        val DEAD_RANGE = 0..30
        val FULL_RANGE = 50..100
        val HIDE_STEPS = listOf(0, 5, 10, 30)
        fun hideLabel(words: Words, s: Int) = if (s == 0) words.get(R.string.touch_hide_never) else words.get(R.string.touch_hide_after, s)

        fun fromJson(o: JSONObject): TouchSettings {
            val d = TouchSettings()
            return TouchSettings(
                show = TouchShow.entries.firstOrNull { it.name == o.optString("show") } ?: d.show,
                opacity = o.optInt("opacity", d.opacity).coerceIn(10, 100),
                haptics = o.optBoolean("haptics", d.haptics),
                hideAfter = o.optInt("hideAfter", d.hideAfter).coerceIn(0, 600),
                stick = TouchStick.entries.firstOrNull { it.name == o.optString("stick") } ?: d.stick,
                sensitivity = o.optInt("sensitivity", d.sensitivity).coerceIn(50, 200),
                deadZone = o.optInt("deadZone", d.deadZone).coerceIn(0, 30),
                fullAt = o.optInt("fullAt", d.fullAt).coerceIn(50, 100),
                slide = o.optBoolean("slide", d.slide),
                landscape = TouchLayouts.fromJson(o.optJSONArray("landscape")),
                portrait = TouchLayouts.fromJson(o.optJSONArray("portrait")),
                landscapePreset = TouchPreset.entries.find { it.name == o.optString("landscapePreset") },
                pageSize = PortraitSize.entries.find { it.name == o.optString("pageSize") } ?: d.pageSize,
                colours = TouchColours.entries.find { it.name == o.optString("colours") } ?: d.colours,
                portraitPreset = TouchPreset.entries.find { it.name == o.optString("portraitPreset") },
            )
        }
    }
}

object TouchMath {
    /**
     * The N64 stick for a thumb ([dx], [dy]) pixels from the stick's centre, [radius] the knob's reach:
     * Sensitivity shortens the reach, inside Dead zone is still, Full speed at is full tilt, and the
     * N64's eight-sided gate shapes it (a diagonal reaches 70, 70 of 80). 1 = full tilt each way.
     */
    fun stick(dx: Float, dy: Float, radius: Float, s: TouchSettings): Pair<Float, Float> {
        val reach = radius * 100f / s.sensitivity
        val d = hypot(dx, dy)
        if (d == 0f || reach <= 0f) return 0f to 0f
        val m = d / reach
        val dz = s.deadZone / 100f
        val full = max(dz + 0.05f, s.fullAt / 100f)
        if (m <= dz) return 0f to 0f
        val t = ((m - dz) / (full - dz)).coerceIn(0f, 1f) * StickFeel.octagon(dx, dy)
        return dx / d * t to dy / d * t
    }

    /** The D-pad's buttons for a thumb at ([dx], [dy]) from its middle: 8 ways, still near the middle. */
    fun dpad(dx: Float, dy: Float, r: Float): Set<N64Button> {
        if (hypot(dx, dy) < r * 0.2f) return emptySet()
        val a = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) // 0 right, 90 down
        val out = HashSet<N64Button>()
        if (a > -67.5 && a < 67.5) out += N64Button.DRight
        if (a > 112.5 || a < -112.5) out += N64Button.DLeft
        if (a > 22.5 && a < 157.5) out += N64Button.DDown
        if (a < -22.5 && a > -157.5) out += N64Button.DUp
        return out
    }

    /** How far ([x], [y]) is outside [p], in pixels (0 inside; what touches pick the nearest by). */
    fun distance(p: Placed, x: Float, y: Float): Float = when (p.c.shape) {
        TouchShape.Pill -> {
            val ox = max(0f, abs(x - p.cx) - p.w / 2); val oy = max(0f, abs(y - p.cy) - p.h / 2)
            hypot(ox, oy)
        }
        else -> max(0f, hypot(x - p.cx, y - p.cy) - p.r)
    }
}
