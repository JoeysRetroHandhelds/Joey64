package com.joeysretro.joey64.touch

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import kotlin.math.pow

/** The colours one button can be given in the layout editor. The first six are those the sets are made of. */
enum class TouchColour(@StringRes val label: Int, val rgb: Int) {
    Blue(R.string.touch_colour_blue, 0x4678F0), Green(R.string.touch_colour_green, 0x2EAA5A), Yellow(R.string.touch_colour_yellow, 0xF9D036),
    Red(R.string.touch_colour_red, 0xE24840), Grey(R.string.touch_colour_grey, 0x8B95B5), White(R.string.touch_colour_white, 0xF0F3FA),
    Orange(R.string.touch_colour_orange, 0xE77F2D), Purple(R.string.touch_colour_purple, 0x9A5BD6), Pink(R.string.touch_colour_pink, 0xE46AA8),
    Teal(R.string.touch_colour_teal, 0x35B7C6), Black(R.string.touch_colour_black, 0x11162E);

    val argb: Int get() = rgb or (0xFF shl 24)
}

/** Colours for all the buttons at once. A button's own colour ([TouchControl.colour]) goes over the set's. */
enum class TouchColours(@StringRes val label: Int, @StringRes val detail: Int?) {
    N64(R.string.touch_colours_n64, R.string.touch_colours_n64_detail), Grey(R.string.touch_colours_grey, R.string.touch_colours_grey_detail),
    SuperFamicom(R.string.touch_colours_sfc, null), HighContrast(R.string.touch_colours_contrast, R.string.touch_colours_contrast_detail);

    /** What a button of [kind] has in this set: the editor marks it while the button has no colour of its own. */
    fun of(kind: TouchKind): TouchColour = when (this) {
        N64 -> when (kind) { TouchKind.A, TouchKind.Macro -> TouchColour.Blue; TouchKind.B -> TouchColour.Green; TouchKind.C -> TouchColour.Yellow
            TouchKind.Start -> TouchColour.Red; else -> TouchColour.White }
        Grey -> TouchColour.Grey
        SuperFamicom -> when (kind) { TouchKind.A -> TouchColour.Red; TouchKind.B -> TouchColour.Yellow; TouchKind.C -> TouchColour.Teal
            TouchKind.Start -> TouchColour.Grey; TouchKind.Macro -> TouchColour.Blue; else -> TouchColour.White }
        HighContrast -> TouchColour.White
    }
}

/**
 * How a button is drawn at the page's default Opacity: its colour, how solid its rim and inside are, and what's on it.
 * [solid]: nothing shows through and the letters are dark or light, whichever reads best.
 */
internal data class TouchLook(val rgb: Int, val strokeA: Float, val fillA: Float, val textRgb: Int, val font: Float, val spacing: Float = 0f,
                              val solid: Boolean = false) {
    companion object {
        const val WHITE = 0xF2F4FA
        const val NAVY = 0x0B1128
        private const val PLAIN = 0xF0F3FA

        /** The Nintendo 64 set. */
        private fun base(k: TouchKind): TouchLook = when (k) {
            TouchKind.A -> TouchLook(0x4678F0, .95f, .28f, WHITE, 22f)
            TouchKind.B -> TouchLook(0x2EAA5A, .95f, .28f, WHITE, 19f)
            TouchKind.C -> TouchLook(0xF9D036, .95f, .20f, 0xF9D036, 12f)
            TouchKind.Start -> TouchLook(0xE24840, .9f, .22f, WHITE, 11f, 1f)
            TouchKind.Macro -> TouchLook(0x9FC4FF, .9f, .18f, 0xCFE0FF, 11f, .5f)
            TouchKind.SaveState, TouchKind.LoadState -> TouchLook(PLAIN, .42f, .10f, WHITE, 11f, 1f)
            TouchKind.Action -> TouchLook(PLAIN, .42f, .10f, WHITE, 12f, .2f)
            else -> TouchLook(PLAIN, .42f, .10f, WHITE, 14f, .5f)
        }

        fun of(kind: TouchKind, colours: TouchColours, own: TouchColour?): TouchLook {
            val b = base(kind)
            val set = colours.of(kind)
            if (colours == TouchColours.HighContrast) (own ?: set).rgb.let { return b.copy(rgb = it, strokeA = 1f, fillA = 1f, textRgb = textOn(it), solid = true) }
            val c = own ?: set.takeIf { it != TouchColours.N64.of(kind) } ?: return b
            // A dark colour needs more of itself to show over a game.
            return b.copy(rgb = c.rgb, strokeA = .95f, fillA = if (c == TouchColour.Black) .6f else .28f, textRgb = WHITE)
        }

        /** Dark or light letters on [rgb], whichever stands out more. */
        fun textOn(rgb: Int): Int = if (contrast(rgb, NAVY) >= contrast(rgb, WHITE)) NAVY else WHITE

        fun contrast(a: Int, b: Int): Double {
            val (x, y) = light(a) to light(b)
            return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
        }

        private fun light(rgb: Int): Double {
            fun ch(shift: Int): Double { val v = (rgb shr shift and 0xFF) / 255.0; return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4) }
            return .2126 * ch(16) + .7152 * ch(8) + .0722 * ch(0)
        }
    }
}
