package com.joeysretro.joey64.launcher.controls

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class RailOwnerTest {
    private var calls = 0
    private val owner: (Control) -> Boolean = { true }
    private var tick: (() -> Boolean)? = null

    @Before fun attach() {
        ControlBus.setHandler(owner)
        ControlBus.setRepeat(owner) { calls++ }
    }
    @After fun detach() {
        ControlBus.clearRepeat(owner)
        ControlBus.clearHandler(owner)
    }
    private fun press(control: Control = Control.PagePrev) {
        ControlBus.dispatch(control) { tick = it }
    }

    @Test fun pageAndPagerCannotStartALibraryRepeat() {
        val page: (Control) -> Boolean = { true }
        ControlBus.push(page)
        try { press() } finally { ControlBus.pop(page) }
        assertNull(tick)
        ControlBus.addPager(page)
        try { press(Control.PageNext) } finally { ControlBus.removePager(page) }
        assertNull(tick)
    }

    @Test fun onlyAnAcceptedTriggerRepeatsUntilOwnerChanges() {
        press(Control.Search)
        assertNull(tick)
        press()
        val first = checkNotNull(tick)
        assertTrue(first())
        assertEquals(1, calls)
        ControlBus.setRepeat(owner) { calls += 10 }
        assertFalse(first())
        assertEquals(1, calls)
        press(Control.PageNext)
        assertTrue(checkNotNull(tick)())
        assertEquals(11, calls)
    }

    @Test fun declinedPressCannotStartAHold() {
        val other: (Control) -> Boolean = { false }
        ControlBus.push(other)
        ControlBus.setRepeat(other) { calls++ }
        try {
            press()
            assertNull(tick)
        } finally {
            ControlBus.clearRepeat(other)
            ControlBus.pop(other)
        }
    }
}
