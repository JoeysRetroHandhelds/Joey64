package com.joeysretro.joey64.launcher.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.joeysretro.joey64.launcher.settings.LauncherSettings
import org.junit.Assert.*
import org.junit.Test

class ConsoleColourTest {
    @Test fun existingInstallsKeepTheirTheme() {
        assertEquals(ConsoleColour.Joey64, LauncherSettings().consoleColour)
        assertSame(DarkColors, ConsoleColour.read(null).palette(true))
        assertSame(LightColors, ConsoleColour.read("unknown").palette(false))
        assertEquals(18, ConsoleColour.entries.map { it.title }.distinct().size)
        ConsoleColour.entries.forEach { assertSame(it, ConsoleColour.read(it.name)) }
    }

    @Test fun finishesAsDrawn() {
        assertEquals(0x981018, ConsoleColour.Watermelon.palette(true).page.toArgb() and 0xffffff)
        assertEquals(0xad181e, ConsoleColour.RedWhite.palette(true).page.toArgb() and 0xffffff)
        assertEquals(ConsoleColour.Clear.top, ConsoleColour.RedWhite.base)
        assertEquals(0x2b2b2b, ConsoleColour.Daiei.base)
        assertEquals(0xacafac, ConsoleColour.Jusco.base)
        assertEquals(0x3f3d7a, ConsoleColour.Grape.top)
        assertEquals(5, ConsoleColour.entries.count { it.glass })
    }

    @Test fun selectedMenuRowsAreReadableInEveryPalette() {
        for (shell in ConsoleColour.entries) for ((dark, oled) in listOf(true to false, false to false, true to true)) {
            val c = shell.palette(dark, oled)
            val fill = if (dark) c.chip else c.accent
            val label = com.joeysretro.joey64.launcher.components.rowTextColor(c, true, c.text)
            val value = com.joeysretro.joey64.launcher.components.rowValueColor(c, true)
            val ratio = minOf(contrast(label, fill), contrast(value, fill))
            assertTrue("$shell dark=$dark oled=$oled contrast=$ratio", ratio >= 4.5f)
        }
    }

    @Test fun readableTextAndControls() {
        for (shell in ConsoleColour.entries.drop(1)) for (dark in listOf(true, false)) {
            val c = shell.palette(dark)
            fun checkPair(a: Color, b: Color) {
                val x = a.luminance() + .05f
                val y = b.luminance() + .05f
                val ratio = maxOf(x,y) / minOf(x,y)
                assertTrue("$shell dark=$dark $a / $b = $ratio", ratio >= 4.5f)
            }
            for (bg in listOf(c.page, c.surface, c.chip, c.choicePanel)) {
                for (fg in listOf(c.text, c.textSecondary, c.textDim, c.value)) checkPair(fg, bg)
            }
            checkPair(c.navy, c.accent)
            checkPair(c.keyBadgeText, c.keyBadge)
            checkPair(c.onButtonPrimary, c.buttonPrimary)
        }
    }

    @Test fun oledIsBlackWhateverTheShell() {
        fun ratio(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)
        for (shell in ConsoleColour.entries) {
            val c = shell.palette(true, oled = true)
            val dark = shell.palette(true)
            for (bg in listOf(c.page, c.surface, c.chip, c.choicePanel, c.keyBadge, c.warnBg, c.tagMissableBg, c.tagChallengeBg))
                assertEquals("$shell", Color.Black, bg)
            assertEquals(0f, c.scrim.luminance(), 0f)
            for (line in listOf(c.border, c.separator, c.track)) assertEquals(0x3A3A3A, line.toArgb() and 0xffffff)
            // The accent, the values and the text are the shell's own.
            // (A shell with two colours has its second colour as it is on black: TwoColoursTest.)
            if (!shell.twoColour) assertEquals(listOf(dark.accent, dark.value, dark.text, dark.buttonPrimary), listOf(c.accent, c.value, c.text, c.buttonPrimary))
            for (fg in listOf(c.text, c.textSecondary, c.textDim, c.value, c.good, c.error, c.warn, c.tagMissable, c.tagChallenge))
                assertTrue("$shell $fg", ratio(fg, Color.Black) >= 4.5f)
            assertTrue("$shell faint", ratio(c.textFaint, Color.Black) >= ratio(dark.textFaint, dark.page).coerceAtMost(3f))
            assertTrue("$shell button", ratio(c.onButtonPrimary, c.buttonPrimary) >= 4.5f)
        }
    }

    @Test fun oledPopupsAreBlack() {
        assertEquals(ThemeChoice.Oled, PopupTheme.MatchTheme.resolve(ThemeChoice.Oled))
        assertEquals(ThemeChoice.Oled, PopupTheme.Dark.resolve(ThemeChoice.Oled))
        assertEquals(ThemeChoice.Light, PopupTheme.Light.resolve(ThemeChoice.Oled))
        assertEquals(ThemeChoice.Dark, PopupTheme.Dark.resolve(ThemeChoice.Light))
        assertEquals(ThemeChoice.Dark, LauncherSettings().theme)
        assertFalse(DarkColors.oled || LightColors.oled)
    }
}
