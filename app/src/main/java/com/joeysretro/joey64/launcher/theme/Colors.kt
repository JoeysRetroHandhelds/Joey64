package com.joeysretro.joey64.launcher.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The launcher's colours, taken from the mockups (dark) and the light mode
 * (scratchpad build_light.py, 2026-11-04). Every screen reads these through [JoeyTheme.colors];
 * nothing hardcodes a hex.
 */
@Immutable
data class JoeyColors(
    val isDark: Boolean,
    /** Page background. */
    val page: Color,
    /** Popups, and the rail and hint row where the shell has no [ownBars]. */
    val surface: Color,
    /** Chips, buttons, tabs, empty tiles, and a focused row's fill in dark mode. */
    val chip: Color,
    val separator: Color,
    val border: Color,
    /** Main, secondary, grey (4.5:1 or better) and deliberately dimmed text. */
    val text: Color,
    val textSecondary: Color,
    val textDim: Color,
    val textFaint: Color,
    /**
     * Values, ticks and progress bars. Yellow in dark mode; blue in light mode, because yellow
     * text can't be read on white.
     */
    val value: Color,
    /** The selection colour in both themes (an outline in dark, a fill in light). */
    val accent: Color,
    /** Text on a yellow fill, key badges, and the ring around a selected cover in light mode. */
    val navy: Color,
    /** "Supported" green and the "Mastered" gold. */
    val good: Color,
    val gold: Color,
    val error: Color,
    /** The dim over everything behind a popup (the hint row stays lit). */
    val scrim: Color,
    /** The small letter badges in the hint row. */
    val keyBadge: Color,
    val keyBadgeText: Color,
    /** The main button on a page ("Choose ROMs folder", "Use this folder"): blue, white text, in both themes. */
    val buttonPrimary: Color,
    val onButtonPrimary: Color,
    /** The small tags after an achievement's name (ach3.html): orange "Missable", blue "Challenge active". */
    val tagMissable: Color,
    val tagMissableBg: Color,
    val tagChallenge: Color,
    val tagChallengeBg: Color,
    /** A popup's warning box (hotkeys mockup 2026-11-07: "L2 is Z for Player 1 ..."). */
    val warn: Color,
    val warnBg: Color,
    val choicePanel: Color = surface,
    /** The empty part of a progress bar. */
    val track: Color = chip,
    /** Every background is black (Theme › OLED black), so shapes are told apart by a thin [border] outline: see joeyFill. */
    val oled: Boolean = false,
    /** The bars' own colours: only the shells with two colours have them ([ConsoleColour.twoColour]). */
    val ownBars: BarColors? = null,
    /** A console's colours: the fill of the choice that is set, deep enough for white text. Null on the plain themes. */
    val deepFill: Color? = null,
) {
    /** The top bar (the bottom one in portrait) and the hint row: [ownBars], else on [surface] as the popups are. */
    val bars: BarColors = ownBars ?: BarColors(
        top = surface, text = text, icon = textSecondary,
        selected = accent, selectedText = navy, selectedLabel = accent,
        focusFill = if (isDark) chip else accent, focusEdge = if (isDark) accent else navy,
        focusText = if (isDark) accent else navy, focusIcon = if (isDark) textSecondary else navy, pill = surface,
        hint = surface, hintText = textSecondary, hintEdge = separator, key = keyBadge, keyText = keyBadgeText)
    /** The highlight as a word on the page: a two-colour shell's light highlight is only a fill there. */
    val accentText: Color = if (ownBars != null && !isDark) value else accent
    /** The focused game's name, and a focused badge's outline. */
    val focusedName: Color = if (ownBars != null) accentText else gold
    /** Behind the choice that is set, a step up from [chip]; the frame around a row stays the focus. */
    val setFill: Color = when {
        deepFill != null -> deepFill
        oled -> Color(0xFF262626)
        isDark -> androidx.compose.ui.graphics.lerp(chip, buttonPrimary, .22f)
        else -> androidx.compose.ui.graphics.lerp(chip, value, .12f)
    }
    /** The name and value of that choice: white on a console's [deepFill], else the value's colour where it reads on [setFill]. */
    val setText: Color = if (deepFill != null) Color.White else readingOn(setFill, listOf(value, text, navy, onButtonPrimary, page, surface), navy)
    /** The grey line of that choice. */
    val setDetail: Color = listOf(textDim, textSecondary).firstOrNull { contrast(it, setFill) >= READS } ?: setText
    /** On the yellow of [gold]. */
    val onGold: Color = if (ownBars != null || !isDark) page else navy
    /** A greyed row's name while focused in light mode: it stands on the highlight. */
    val greyedFocused: Color = if (ownBars != null) navy.copy(alpha = .7f) else textFaint
}

/** Text reads from here up (WCAG AA). */
private const val READS = 4.5f

/** The first of [inks] that reads on [fill]; with none, [shade] darkened until it does. */
private fun readingOn(fill: Color, inks: List<Color>, shade: Color): Color {
    inks.firstOrNull { contrast(it, fill) >= READS }?.let { return it }
    var c = shade
    var steps = 0
    while (steps < 100 && contrast(c, fill) < READS) c = shade.mix(Color.Black, ++steps * .01f)
    return c
}

/** What the bar of places and the hint row are drawn in. */
@Immutable
data class BarColors(
    val top: Color,
    /** A place's name on the top bar, and its icon (in portrait the icon and the name under it). */
    val text: Color,
    val icon: Color,
    /** The place you're on: its fill, what's on it (and its ring while focused), and its name under the icon in portrait. */
    val selected: Color,
    val selectedText: Color,
    val selectedLabel: Color,
    /** Another place while focused; [focusIcon]: its icon and name in portrait. */
    val focusFill: Color,
    val focusEdge: Color,
    val focusText: Color,
    val focusIcon: Color,
    /** Behind a portrait icon that isn't the place you're on. */
    val pill: Color,
    val hint: Color,
    val hintText: Color,
    /** The hint row's top edge in light mode. */
    val hintEdge: Color,
    val key: Color,
    val keyText: Color,
)

private val Yellow = Color(0xFFF9D036)
private val Navy = Color(0xFF14204A)

val DarkColors = JoeyColors(
    isDark = true,
    page = Color(0xFF101834),
    surface = Color(0xFF0B1128),
    chip = Color(0xFF1A2448),
    separator = Color(0xFF24305A),
    border = Color(0xFF2A3666),
    text = Color(0xFFE6E9F4),
    textSecondary = Color(0xFFC9CFE4),
    textDim = Color(0xFF8C96B8),
    textFaint = Color(0xFF55607F),
    value = Yellow,
    accent = Yellow,
    navy = Navy,
    good = Color(0xFF5FC27E),
    gold = Yellow,
    error = Color(0xFFFF6B66),
    scrim = Color(0xA6050814),       // rgba(5,8,20,.65)
    keyBadge = Color(0xFF1A2448),
    keyBadgeText = Color(0xFFE6E9F4),
    buttonPrimary = Color(0xFF3A6FE0),
    onButtonPrimary = Color(0xFFFFFFFF),
    tagMissable = Color(0xFFF0A050),
    tagMissableBg = Color(0xFF2E2A3E),
    tagChallenge = Color(0xFF7FA8FF),
    tagChallengeBg = Color(0xFF1E2A55),
    warn = Color(0xFFF2D27A),
    warnBg = Color(0xFF2A2412),
)

private val OledLine = Color(0xFF3A3A3A)

/** Theme › OLED black: these colours with every background pure black and grey lines; text, accent and values are kept. */
fun JoeyColors.oledBlack(): JoeyColors = copy(
    page = Color.Black, surface = Color.Black, chip = Color.Black, choicePanel = Color.Black, keyBadge = Color.Black,
    tagMissableBg = Color.Black, tagChallengeBg = Color.Black, warnBg = Color.Black,
    separator = OledLine, border = OledLine, track = OledLine,
    // The shells' faint, good and error colours are picked for their own page colour; on black the plain dark theme's read.
    textFaint = DarkColors.textFaint, good = DarkColors.good, error = DarkColors.error,
    scrim = Color(0xA6000000), oled = true,
)

val LightColors = JoeyColors(
    isDark = false,
    page = Color(0xFFF3F5FA),
    surface = Color(0xFFFFFFFF),
    chip = Color(0xFFE3E7F2),
    separator = Color(0xFFD5DAE8),
    border = Color(0xFFC9D0E2),
    text = Color(0xFF141B33),
    textSecondary = Color(0xFF3A4363),
    textDim = Color(0xFF5B6483),
    textFaint = Color(0xFFA5ACC2),
    value = Color(0xFF2451B8),
    accent = Yellow,
    navy = Navy,
    good = Color(0xFF17703A),        // was #1E8A47 (review sheet L4, 2026-11-11: 4.5:1 on white)
    gold = Color(0xFF845F00),        // was #9A6F00 (review sheet L4)
    error = Color(0xFFB3261E),
    scrim = Color(0x9E141B33),       // rgba(20,27,51,.62)
    keyBadge = Navy,
    keyBadgeText = Color(0xFFFFFFFF),
    buttonPrimary = Color(0xFF3A6FE0),
    onButtonPrimary = Color(0xFFFFFFFF),
    // The dark theme's tag colours, darkened for a light page (light-mode check, 2026-11-07).
    tagMissable = Color(0xFFA3530F),
    tagMissableBg = Color(0xFFFBE9D7),
    tagChallenge = Color(0xFF2747B8),
    tagChallengeBg = Color(0xFFE1E8FB),
    warn = Color(0xFF7A5600),
    warnBg = Color(0xFFFFF3D1),
)

val LocalJoeyColors = staticCompositionLocalOf { DarkColors }

/**
 * Colours that draw a picture rather than the UI, the same in dark and light: the RetroAchievements
 * account's stand-in picture, and the Pop-up place preview's game and badges (mockups).
 */
object PictureColors {
    val avatarFrom = Color(0xFF3A6FE0)
    val avatarTo = Color(0xFF5A2A82)
    val screen = Color(0xFF000000)
    val gameSky = Color(0xFF2E5A8C)
    val gameGround = Color(0xFF3F7A3A)
    val badgeBlue = Color(0xFF3A6FE0)
    val badgeGreen = Color(0xFF3BAA5C)
}

/** The HDR calibration steps draw over the black sun screen or the game, dark in either theme. */
val HdrStepDim = Color(0xFFB4BCD4)
val HdrStepBar = Color(0xE60B1128)
