package com.joeysretro.joey64.launcher.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.*
import org.junit.Test

/** The consoles with two colours: every text reads on what's under it, and no other console's colours moved. */
class TwoColoursTest {
    private val themes = listOf("dark" to { s: ConsoleColour -> s.palette(true) }, "light" to { s: ConsoleColour -> s.palette(false) },
        "oled" to { s: ConsoleColour -> s.palette(true, oled = true) })
    private val two = ConsoleColour.entries.filter { it.twoColour }

    /** Every colour of a palette by name, but the bars'. */
    private fun values(c: JoeyColors) = JoeyColors::class.java.declaredFields
        .filter { it.type == Long::class.javaPrimitiveType || it.type == Boolean::class.javaPrimitiveType }
        .associate { f ->
            f.isAccessible = true
            f.name to (f.get(c).let { if (it is Long) "%08x".format(Color(it.toULong()).toArgb()) else it.toString() })
        }

    @Test fun theEightConsolesWithTwoColours() {
        assertEquals(listOf("BlueWhite", "RedWhite", "Daiei", "Jusco", "PikachuDark", "PikachuLight", "PikachuOrange", "Battle"), two.map { it.name })
        assertTrue(two.all { it.base != it.top })
        for (s in two) for ((_, of) in themes) assertNotNull(of(s).ownBars)
    }

    @Test fun theOtherConsolesKeepTheirColours() {
        val kept = checkNotNull(javaClass.getResource("/theme-colours.tsv")).readText().lines().filter { it.isNotBlank() }
        assertEquals(10 * 3, kept.size)
        for (line in kept) {
            val (shell, theme, colours) = line.trim().split('\t')
            val c = themes.first { it.first == theme }.second(ConsoleColour.valueOf(shell))
            assertEquals("$shell $theme", colours, colours.split(' ').map { it.substringBefore('=') }.joinToString(" ") { "$it=${values(c)[it]}" })
            // The bars are drawn as they were before they had colours of their own.
            assertNull(c.ownBars)
            assertEquals(listOf(c.accent, if (c.isDark) c.navy else c.page, c.textFaint, c.gold), listOf(c.accentText, c.onGold, c.greyedFocused, c.focusedName))
            assertEquals("$shell $theme", BarColors(top = c.surface, text = c.text, icon = c.textSecondary, selected = c.accent,
                selectedText = c.navy, selectedLabel = c.accent,
                focusFill = if (c.isDark) c.chip else c.accent, focusEdge = if (c.isDark) c.accent else c.navy,
                focusText = rowTextColor(c, c.accent), focusIcon = rowTextColor(c, c.textSecondary), pill = c.surface,
                hint = c.surface, hintText = c.textSecondary, hintEdge = c.separator, key = c.keyBadge, keyText = c.keyBadgeText), c.bars)
        }
    }

    private fun rowTextColor(c: JoeyColors, normal: Color) = com.joeysretro.joey64.launcher.components.rowTextColor(c, true, normal)

    /** A player's number stands on the yellow: 4.4 or more on every console (Watermelon in light 4.49, the others over 4.5). */
    @Test fun aPlayersNumberReads() {
        for (s in ConsoleColour.entries) for ((theme, of) in themes) {
            val c = of(s)
            val r = contrast(c.onGold, c.gold)
            assertTrue("${s.name} $theme %.2f".format(r), r >= 4.4f)
        }
        val plain = ConsoleColour.entries.first { !it.twoColour }.palette(false)
        assertEquals(plain.page, plain.onGold)
    }

    @Test fun everyTextReads() {
        val low = mutableListOf<String>()
        for (s in two) for ((theme, of) in themes) {
            val c = of(s)
            val b = c.bars
            fun pair(what: String, fg: Color, bg: Color, need: Float = 4.5f) {
                val r = contrast(fg, bg.compositeOver(c.page))
                if (r < need) low += "$s $theme $what %.2f".format(r)
            }
            for ((where, bg) in listOf("page" to c.page, "popup" to c.surface, "chip" to c.chip, "panel" to c.choicePanel))
                for ((what, fg) in listOf("text" to c.text, "second" to c.textSecondary, "dim" to c.textDim, "value" to c.value,
                    "good" to c.good, "gold" to c.gold, "error" to c.error, "warn" to c.warn, "missable" to c.tagMissable, "challenge" to c.tagChallenge))
                    pair("$what on $where", fg, bg)
            pair("on the highlight", c.navy, c.accent)
            pair("player's number", c.onGold, c.gold)
            for (bg in listOf(c.page, c.surface, c.chip)) pair("highlighted word", c.accentText, bg)
            if (!c.isDark) pair("greyed and focused", c.greyedFocused.compositeOver(c.accent), c.accent, 3f)
            pair("button", c.onButtonPrimary, c.buttonPrimary)
            pair("warning box", c.warn, c.warnBg)
            pair("missable tag", c.tagMissable, c.tagMissableBg)
            pair("challenge tag", c.tagChallenge, c.tagChallengeBg)
            pair("place", b.text, b.top)
            pair("place's icon", b.icon, b.top)
            pair("place you're on", b.selectedText, b.selected)
            pair("its name in portrait", b.selectedLabel, b.top)
            pair("focused place", b.focusText, b.focusFill)
            pair("focused place in portrait", b.focusIcon, b.focusFill)
            pair("hint", b.hintText, b.hint)
            pair("key badge", b.keyText, b.key)
            // A focused place shows on the bar.
            pair("focus on the bar", b.focusEdge, if (contrast(b.focusFill, b.top) < 1.1f) b.top else b.focusFill, 3f)
            pair("place you're on against the bar", b.selected, b.top, 1.5f)
            if (theme == "dark") pair("outline of a focused row", c.accent, c.chip)
            // A greyed row's name is faint by design: no fainter than on the plain theme.
            val plain = if (theme == "light") LightColors else if (theme == "oled") DarkColors.oledBlack() else DarkColors
            pair("greyed", c.textFaint, c.page, contrast(plain.textFaint, plain.page) - .2f)
        }
        assertEquals("", low.joinToString("\n"))
    }

    /** On all 54 pairs of a console and a theme: a focused tab, the choice that is set, and the ring of the place you're on. */
    @Test fun focusAndTheSetChoiceReadOnEveryConsole() {
        val low = mutableListOf<String>()
        var pairs = 0
        for (s in ConsoleColour.entries) for ((theme, of) in themes) {
            pairs++
            val c = of(s)
            fun pair(what: String, fg: Color, bg: Color, need: Float = 4.5f) {
                val r = contrast(fg, bg)
                if (r < need) low += "$s $theme $what %.2f".format(r)
            }
            pair("focused tab", c.onButtonPrimary, c.buttonPrimary)
            pair("set choice", c.setText, c.setFill)
            pair("its grey line", c.setDetail, c.setFill)
            pair("ring in the place you're on", c.bars.selectedText, c.bars.selected, 3f)
            if (s == ConsoleColour.Joey64) assertEquals("$s $theme", c.value, c.setText)
            else {
                assertEquals("$s $theme", Color.White, c.setText)
                // The fill shows on the panel and on a popup.
                pair("set choice on the panel", c.setFill, c.choicePanel.compositeOver(c.page), 1.2f)
                pair("set choice on a popup", c.setFill, c.surface, 1.2f)
            }
        }
        assertEquals(54, pairs)
        assertEquals("", low.joinToString("\n"))
    }

    @Test fun theBarsAreTheConsolesOwnHalves() {
        for (s in two) for ((theme, of) in themes) {
            val c = of(s)
            val oled = theme == "oled"
            assertEquals(if (oled) Color.Black else rgb(s.top), c.bars.top)
            assertEquals(if (oled) Color.Black else rgb(s.base), c.bars.hint)
            // A popup never takes a bar's colour.
            assertEquals(oled, c.surface == c.bars.top)
            assertEquals(oled, c.surface == c.bars.hint)
        }
        val yellow = rgb(0xfad209)
        assertEquals(yellow, ConsoleColour.PikachuLight.palette(true).accent)
        assertEquals(rgb(0xfe873a), ConsoleColour.Daiei.palette(true).accent)
        assertEquals(yellow, ConsoleColour.Battle.palette(true, oled = true).accent)
        assertEquals(rgb(0x283e84), ConsoleColour.Battle.palette(true, oled = true).bars.selected)
        assertEquals(rgb(0x4a4a4a), ConsoleColour.Daiei.palette(true, oled = true).bars.selected)
    }

    @Test fun watermelonsSetChoiceIsTheDeepRed() {
        for ((theme, of) in themes) assertEquals(theme, rgb(0xb9141b), of(ConsoleColour.Watermelon).setFill)
    }
}
