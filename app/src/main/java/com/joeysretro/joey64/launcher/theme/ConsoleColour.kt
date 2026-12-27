package com.joeysretro.joey64.launcher.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Persist the identifier, never the order or the displayed name.
// [twoColour]: both halves are used (TwoColours.kt). Joey64 has a [base] for its swatch and isn't one of them.
enum class ConsoleColour(val title: String, val top: Int, val base: Int = top, val glass: Boolean = false, val twoColour: Boolean = false) {
    Joey64("Joey64", 0xf9d036, 0x101834),
    Charcoal("Charcoal", 0x81818d),
    Clear("Clear", 0xc5ccd1, glass = true),
    Jungle("Jungle Green", 0x448d4b),
    Fire("Fire Orange", 0xc86924),
    Grape("Grape Purple", 0x3f3d7a),
    Ice("Ice Blue", 0x056f96),
    Smoke("Smoke Black", 0x615460),
    Watermelon("Watermelon Red", 0xc81820),
    Gold("Gold", 0xcaa97e),
    BlueWhite("Clear Blue / White", 0x056f96, 0xc5ccd1, true, true),
    RedWhite("Clear Red / White", 0xc81820, 0xc5ccd1, true, true),
    Daiei("Daiei", 0xfe873a, 0x2b2b2b, true, true),
    Jusco("JUSCO", 0x5a6374, 0xacafac, true, true),
    PikachuDark("Pikachu · Dark blue", 0x2d4e75, 0xfad209, twoColour = true),
    PikachuLight("Pikachu · Light blue", 0x0178ca, 0xfad209, twoColour = true),
    PikachuOrange("Pikachu · Orange", 0xe36b46, 0xfad209, twoColour = true),
    Battle("Battle Set", 0x283e84, 0xfad209, twoColour = true);

    companion object {
        fun read(id: String?) = entries.firstOrNull { it.name == id } ?: Joey64
    }
}

internal val LocalColourPreview = staticCompositionLocalOf<MutableState<ConsoleColour?>?> { null }
internal fun rgb(n: Int) = Color(n or 0xff000000.toInt())

// Blend in display RGB, matching the picker preview.
internal fun Color.mix(to: Color, amount: Float) = Color(
    red + (to.red - red) * amount, green + (to.green - green) * amount, blue + (to.blue - blue) * amount
)

/** The shell's colour, darkened until white text reads on it. The two red ones take the red of their own rows. */
internal fun ConsoleColour.deepFill(): Color {
    if (this == ConsoleColour.Watermelon || this == ConsoleColour.RedWhite) return rgb(0xb9141b)
    val shell = rgb(top)
    var c = shell
    var steps = 0
    while (contrast(Color.White, c) < 4.6f) c = shell.mix(Color.Black, ++steps * .02f)
    return c
}

internal fun ConsoleColour.palette(dark: Boolean, oled: Boolean = false): JoeyColors {
    val colours = shellPalette(dark, oled)
    return if (this == ConsoleColour.Joey64) colours else colours.copy(deepFill = deepFill())
}

private fun ConsoleColour.shellPalette(dark: Boolean, oled: Boolean): JoeyColors {
    if (twoColour) return twoColourPalette(dark, oled)
    if (oled) return shellPalette(true, false).oledBlack()
    val original = if (dark) DarkColors else LightColors
    if (this == ConsoleColour.Joey64) return original
    val shell = rgb(top)
    val accent = shell.mix(Color.White, .56f)
    if (!dark) {
        val ink = accent.mix(rgb(0x081329), .70f)
        return original.copy(page = shell.mix(Color.White, .85f), accent = accent, value = ink,
            chip = accent.mix(Color.White, .68f), buttonPrimary = ink, keyBadge = ink,
            textDim = rgb(0x364360))
    }
    val red = this == ConsoleColour.Watermelon
    val page = if (red) rgb(0x981018) else shell.mix(rgb(0x080b14), if (this == ConsoleColour.Clear) .75f else .66f)
    val edge = if (red) Color.White else accent
    val chip = if (red) rgb(0xb9141b) else page.mix(edge, .10f)
    val muted = if (red) rgb(0xf5efeb) else rgb(0xcbd4e4)
    val line = if (red) rgb(0xda5953) else page.mix(edge, .35f)
    return original.copy(page = page, surface = if (red) rgb(0x710b11) else page.mix(Color.Black, .32f),
        choicePanel = (if (red) rgb(0x7d0c13) else page.mix(Color.White, .045f)).copy(alpha = if (glass) .92f else 1f),
        chip = chip, separator = line, border = line, accent = edge, value = edge,
        text = Color.White, textSecondary = muted, textDim = muted, textFaint = page.mix(muted, .75f),
        keyBadge = chip, keyBadgeText = Color.White, buttonPrimary = edge, onButtonPrimary = original.navy,
        good = if (red) rgb(0xd4ffd7) else original.good, error = if (red) Color.White else original.error)
}

@Composable
internal fun ShellSwatch(shell: ConsoleColour) {
    val shape = RoundedCornerShape(4.dp)
    Canvas(Modifier.padding(end = 8.dp).size(24.dp, 18.dp).clip(shape)
        .border(1.dp, JoeyTheme.colors.text.copy(alpha = .45f), shape)) {
        drawRect(rgb(shell.top))
        drawRect(rgb(shell.base), Offset(0f, size.height * .64f), Size(size.width, size.height * .36f))
    }
}

internal val LocalShell = staticCompositionLocalOf { ConsoleColour.Joey64 }

@Composable
internal fun Modifier.shellPage(): Modifier {
    val shell = LocalShell.current
    val colors = JoeyTheme.colors
    val page = background(colors.page)
    if (!shell.glass || colors.oled) return page
    return page.drawBehind {
        val trace = colors.text.copy(alpha = .075f)
        val step = 96.dp.toPx()
        var y = step / 2
        while (y < size.height) {
            for (lane in 0..2) {
                val start = Offset(0f, y + lane * 6.dp.toPx())
                val bend = Offset(size.width * .28f + lane * 6.dp.toPx(), start.y)
                val end = bend + Offset(step / 3, -step / 3)
                val pad = Offset(size.width * .84f - lane * 12.dp.toPx(), end.y)
                drawLine(trace, start, bend, 1.dp.toPx())
                drawLine(trace, bend, end, 1.dp.toPx())
                drawLine(trace, end, pad, 1.dp.toPx())
                drawCircle(trace, 3.dp.toPx(), pad)
            }
            y += step
        }
    }
}
