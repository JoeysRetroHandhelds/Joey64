package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.PanelChoice
import org.junit.Assert.*
import org.junit.Test

class InputChoicesTest {
    @Test fun bothLayoutsExplainTheLimitWithoutOfferingAdd() {
        val limit = PlayerSetup.MAX_INPUTS
        val row = addInputChoice(TestWords, "Z", limit)
        assertFalse(row.enabled)
        assertEquals("Up to $limit on one button", row.detail)
        assertEquals(Int.MAX_VALUE, row.detailMaxLines)
        assertEquals(2, PanelChoice("Other").detailMaxLines)
        for ((i, key) in listOf(-1 to "B", limit to "Left"))
            assertEquals(listOf(Hint(key, "Back")), inputHints(TestWords, limit, i, key))
    }

    @Test fun addAvailableUntilFull() {
        for (n in 0 until PlayerSetup.MAX_INPUTS) {
            val row = addInputChoice(TestWords, "Z", n)
            assertTrue(row.enabled)
            assertEquals(n == 0, row.section != null)
            assertEquals("Another button that presses Z too", row.detail)
            assertEquals(Int.MAX_VALUE, row.detailMaxLines)
            for (i in listOf(-1, n))
                assertEquals(Hint("A", "Add"), inputHints(TestWords, n, i, "B").first())
        }
    }

    @Test fun actualInputsStillOfferChangeAndOnlyExtrasAllowRemoval() {
        for (n in 1..PlayerSetup.MAX_INPUTS) for (i in 0 until n) {
            val hints = inputHints(TestWords, n, i, "B")
            assertEquals(Hint("A", "Change"), hints.first())
            assertEquals(n > 1, Hint("X", "Remove") in hints)
        }
    }
}
