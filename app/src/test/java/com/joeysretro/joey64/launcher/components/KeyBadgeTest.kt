package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyBadgeTest {
    @Test fun arrowKeysAreDrawn() {
        assertEquals(listOf('▶'), badgeArrows("▶"))
        assertEquals(listOf('◀', '▶'), badgeArrows("◀▶"))
        assertEquals(listOf('◀', '▶'), badgeArrows("◀ ▶"))
        assertEquals(listOf('▲', '▼'), badgeArrows("▲▼"))
    }

    @Test fun otherKeysStayText() {
        assertNull(badgeArrows("A"))
        assertNull(badgeArrows("L/R"))
        assertNull(badgeArrows("⏎"))
        assertNull(badgeArrows("R2 ▶"))
        assertNull(badgeArrows(" "))
        assertNull(badgeArrows(""))
    }
}
