package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Test

class StickReadingTest {
    @Test fun twoDecimals() {
        assertEquals("0.00", stickNumber(0f))
        assertEquals("0.87", stickNumber(.87f))
        assertEquals("-0.25", stickNumber(-.25f))
        assertEquals("1.00", stickNumber(1f))
        assertEquals("-1.00", stickNumber(-1f))
    }

    @Test fun neverMinusZero() {
        assertEquals("0.00", stickNumber(-0f))
        assertEquals("0.00", stickNumber(-.004f))
        assertEquals("-0.01", stickNumber(-.006f))
    }

    @Test fun staysInRange() {
        assertEquals("1.20", stickNumber(1.2f))
        assertEquals("1.50", stickNumber(1.5f))
        assertEquals("-1.50", stickNumber(-2f))
    }

    @Test fun sameInEveryLanguage() {
        val was = java.util.Locale.getDefault()
        try {
            for (tag in listOf("de", "ar-EG", "fa")) {
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag))
                assertEquals("-0.25", stickNumber(-.25f))
            }
        } finally { java.util.Locale.setDefault(was) }
    }
}
