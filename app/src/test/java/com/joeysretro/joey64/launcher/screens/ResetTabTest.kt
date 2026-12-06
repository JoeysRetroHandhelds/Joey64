package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.launcher.components.Hint
import org.junit.Assert.assertEquals
import org.junit.Test

/** Start: Reset tab's hint (approved mockup B, 2026-11-07): before L/R, else before the last hint. */
class ResetTabTest {
    private val start = Hint("Start", TestWords.get(R.string.hint_reset_tab))

    @Test fun goesBeforeTabs() {
        val h = listOf(Hint("A", "Change"), Hint("Y", "Reset to default"), Hint("L/R", "Tab"), Hint("B", "Back"))
        assertEquals(listOf(h[0], h[1], start, h[2], h[3]), withResetHint(TestWords, h))
    }

    @Test fun withoutTabsGoesBeforeBack() {
        val h = listOf(Hint("A", "Change"), Hint("B", "Back"))
        assertEquals(listOf(h[0], start, h[1]), withResetHint(TestWords, h))
    }

    @Test fun addedOnce() {
        val once = withResetHint(TestWords, listOf(Hint("L/R", "Tab"), Hint("B", "Back")))
        assertEquals(once, withResetHint(TestWords, once))
        assertEquals(emptyList<Hint>(), withResetHint(TestWords, emptyList()))
    }

    @Test fun changesGo() {
        val where = TestWords.get(R.string.settings_reset_where_on_this_tab)
        assertEquals("Its 1 change on this tab goes", changesGo(TestWords, 1, where))
        assertEquals("Its 3 changes on this tab go", changesGo(TestWords, 3, where))
    }
}
