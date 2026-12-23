package com.joeysretro.joey64.launcher.components

import androidx.compose.ui.focus.FocusRequester
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tapped row of a settings list opens its own choices, not those of the row that had focus. */
class RowPressTest {
    private val row = FocusRequester()

    /** A page as the tabs build it: the panel gets the current row's choices when the page is redrawn. */
    private class Page {
        val panel = ListPanelState().apply { wide = true }
        var current = "resolution"
        var picked = ""
        fun redraw() { panel.info = current.let { r -> PanelInfo(r, "", listOf(PanelChoice("on"))) { picked = r } } }
        init { redraw() }
    }

    @Test fun `a tapped row enters the panel with its own choices`() {
        val page = Page(); val press = RowPress()
        val run = { page.panel.enter(); Unit }
        press.press(page.panel, focused = false, row, { if (it) page.current = "aspect" }, run = run)
        assertFalse("before the redraw the panel still has the other row's choices", page.panel.isInside)
        assertTrue(page.panel.rowLanding.pending)
        page.redraw()
        press.redrawn(run)
        assertTrue(page.panel.isInside)
        assertFalse("inside, the choice takes focus", page.panel.rowLanding.pending)
        page.panel.info!!.onPick!!(0)
        assertEquals("aspect", page.picked)
        assertSame("Back goes to the tapped row", row, page.panel.lastRow)
    }

    @Test fun `the page's own landing gives way to the tapped row`() {
        val landing = FocusLanding()
        assertTrue(landing.pending)
        RowPress().press(ListPanelState(), true, row, {}, landing) {}
        assertTrue("a press with the D-pad leaves it alone", landing.pending)
        RowPress().press(ListPanelState(), false, row, {}, landing) {}
        assertFalse(landing.pending)
        landing.arm()
        assertTrue(landing.pending)
    }

    @Test fun `it runs once`() {
        val press = RowPress(); var runs = 0
        press.press(ListPanelState(), false, row, {}) { runs++ }
        press.press(ListPanelState(), false, row, {}) { runs++ }
        press.redrawn { runs++ }
        press.redrawn { runs++ }
        assertEquals(1, runs)
    }

    @Test fun `a focused row, a popup's row and one with nothing to tell run at once`() {
        var runs = 0; var told = 0
        val panel = ListPanelState()
        RowPress().press(panel, true, row, { told++ }) { runs++ }
        RowPress().press(null, false, row, { told++ }) { runs++ }
        RowPress().press(panel, false, row, null) { runs++ }
        assertEquals(3, runs)
        assertEquals(0, told)
    }
}
