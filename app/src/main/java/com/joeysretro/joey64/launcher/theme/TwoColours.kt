package com.joeysretro.joey64.launcher.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/*
 * The consoles with two colours (two-colour themes mockup B, 2026-12-24): the top bar is the shell's top half and the
 * hint row its bottom half, the page is made from one of them and the other is the highlight. Popups stay on a dark
 * (or white) panel, so they never take a bar's colour.
 */

private val Ink = rgb(0x0b1020)

internal fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + .05f
    val y = b.luminance() + .05f
    return maxOf(x, y) / minOf(x, y)
}

/** Ink or white, whichever reads better on [fill]. */
private fun on(fill: Color) = if (contrast(Ink, fill) > contrast(Color.White, fill)) Ink else Color.White

/** The text of a bar: white where it reads, else [on]. */
private fun barInk(bar: Color) = if (contrast(Color.White, bar) >= 4.5f) Color.White else on(bar)

/** This colour, moved towards [to] in small steps until it reads on every one of [grounds]. */
private fun Color.readableOn(grounds: List<Color>, to: Color, need: Float = 4.6f): Color {
    var c = this
    var steps = 0
    while (steps++ < 60 && grounds.any { contrast(c, it) < need }) c = c.mix(to, .05f)
    return c
}

internal fun ConsoleColour.twoColourPalette(dark: Boolean, oled: Boolean): JoeyColors {
    val top = rgb(top)
    val base = rgb(base)
    return if (oled) twoColourOled(top, base) else if (dark) twoColourDark(top, base) else twoColourLight(top, base)
}

private fun ConsoleColour.twoColourDark(top: Color, base: Color): JoeyColors {
    // The page is the darker half: Daiei's is its black one, with the orange as the highlight.
    val swap = base.luminance() < top.luminance()
    val ground = if (swap) base else top
    val light = if (swap) top else base
    val red = this == ConsoleColour.RedWhite
    var page = if (red) rgb(0xad181e) else ground.mix(rgb(0x080b14), if (ground.luminance() > .03f) .42f else .30f)
    if (!red) while (contrast(page, light) < 5.2f) page = page.mix(Color.Black, .06f)
    val chip = if (red) rgb(0xb9141b) else page.mix(light, .10f)
    val line = if (red) rgb(0xda5953) else page.mix(light, .32f)
    val panel = if (red) rgb(0x8c0f15) else page.mix(Color.White, .045f)
    val surface = if (red) rgb(0x710b11) else page.mix(Color.Black, .32f)
    val grounds = listOf(page, chip, panel, surface)
    fun Color.lit() = readableOn(grounds, Color.White)
    val accent = light.lit()
    val muted = rgb(if (red) 0xf5efeb else 0xcbd4e4).lit()
    return DarkColors.copy(page = page, surface = surface, chip = chip, choicePanel = panel.copy(alpha = if (glass) .92f else 1f),
        separator = line, border = line, track = line, text = Color.White, textSecondary = muted, textDim = muted,
        textFaint = page.mix(muted, .75f), accent = accent, value = accent, navy = on(accent),
        keyBadge = chip, keyBadgeText = Color.White, buttonPrimary = accent, onButtonPrimary = on(accent),
        good = DarkColors.good.lit(), gold = DarkColors.gold.lit(), error = DarkColors.error.lit(), warn = DarkColors.warn.lit(),
        tagMissable = DarkColors.tagMissable.lit(), tagChallenge = DarkColors.tagChallenge.lit(),
        ownBars = twoBars(top, base, accent, chip, accent, accent))
}

private fun ConsoleColour.twoColourLight(top: Color, base: Color): JoeyColors {
    val pale = this == ConsoleColour.BlueWhite || this == ConsoleColour.RedWhite || this == ConsoleColour.Jusco
    val page = top.mix(Color.White, .85f)
    val accent = if (pale) top.mix(Color.White, .56f) else if (this == ConsoleColour.Daiei) top else base
    val chip = page.mix(Color.Black, .06f)
    val line = page.mix(LightColors.text, .18f)
    val grounds = listOf(page, chip, Color.White)
    fun Color.inked() = readableOn(grounds, LightColors.text)
    val value = top.inked()
    val muted = rgb(0x364360)
    return LightColors.copy(page = page, surface = Color.White, chip = chip, choicePanel = Color.White,
        separator = line, border = line, track = line, textSecondary = muted, textDim = muted,
        textFaint = LightColors.textFaint.readableOn(listOf(page), LightColors.text, contrast(LightColors.textFaint, LightColors.page)),
        accent = accent, value = value, navy = on(accent), keyBadge = value, keyBadgeText = on(value),
        buttonPrimary = value, onButtonPrimary = on(value),
        good = LightColors.good.inked(), gold = LightColors.gold.inked(), error = LightColors.error.inked(), warn = LightColors.warn.inked(),
        tagMissable = LightColors.tagMissable.inked(), tagChallenge = LightColors.tagChallenge.inked(),
        ownBars = twoBars(top, base, base, accent, on(accent), on(accent)))
}

private fun ConsoleColour.twoColourOled(top: Color, base: Color): JoeyColors {
    val daiei = this == ConsoleColour.Daiei
    val accent = if (daiei) top else base
    val place = if (daiei) rgb(0x4a4a4a) else top
    val muted = rgb(0xcbd4e4)
    return DarkColors.copy(text = Color.White, textSecondary = muted, textDim = muted, accent = accent, value = accent, navy = on(accent),
        keyBadgeText = Color.White, buttonPrimary = accent, onButtonPrimary = on(accent)).oledBlack().let {
        it.copy(ownBars = twoBars(Color.Black, Color.Black, place, Color.Black, accent, accent)
            .copy(hintEdge = it.separator, key = it.keyBadge, keyText = it.keyBadgeText))
    }
}

/**
 * [place]: the fill of the place you're on. [focusFill], [focusEdge], [focusText]: another place while focused, as a
 * focused row is drawn; where that edge is the bar's own colour (Daiei) it's an outline in the bar's text colour.
 */
private fun twoBars(top: Color, hint: Color, place: Color, focusFill: Color, focusEdge: Color, focusText: Color): BarColors {
    val text = barInk(top)
    val hintText = barInk(hint)
    val selected = if (contrast(place, top) > 1.5f || top == Color.Black) place else text
    val sameAsBar = contrast(focusFill, top) < 1.1f || contrast(focusEdge, top) < 1.1f
    val outlined = sameAsBar && top != Color.Black
    return BarColors(top = top, text = text, icon = text,
        selected = selected, selectedText = on(selected),
        selectedRing = if (contrast(Color.White, selected) >= 3f) Color.White else Ink,
        selectedLabel = if (contrast(selected, top) >= 4.5f) selected else text,
        focusFill = if (outlined) top else focusFill, focusEdge = if (outlined) text else focusEdge,
        focusText = if (outlined) text else focusText, focusIcon = if (outlined) text else focusText, pill = Color.Transparent,
        hint = hint, hintText = hintText, hintEdge = hint, key = hintText, keyText = if (contrast(hint, hintText) >= 4.5f) hint else on(hintText))
}
