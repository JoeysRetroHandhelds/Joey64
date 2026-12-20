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

    @Test fun approvedFinishes() {
        assertEquals(0x981018, ConsoleColour.Watermelon.palette(true).page.toArgb() and 0xffffff)
        assertEquals(0xad181e, ConsoleColour.RedWhite.palette(true).page.toArgb() and 0xffffff)
        assertEquals(ConsoleColour.Clear.top, ConsoleColour.RedWhite.base)
        assertEquals(0x2b2b2b, ConsoleColour.Daiei.base)
        assertEquals(0xacafac, ConsoleColour.Jusco.base)
        assertEquals(0x3f3d7a, ConsoleColour.Grape.top)
        assertEquals(5, ConsoleColour.entries.count { it.glass })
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
}
