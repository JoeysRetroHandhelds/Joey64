package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Test

class BarWidthsTest {
    @Test fun allFit() = assertEquals(List(5) { 212f }, barWidths(listOf(125f, 137f, 200f, 150f, 150f), 1060f))

    @Test fun oneWider() {
        // An upright 1080 screen: "Achievements" needs more than a fifth, the others share what's left.
        val w = barWidths(listOf(125f, 137f, 248f, 150f, 150f), 1060f)
        assertEquals(248f, w[2], 0f)
        listOf(0, 1, 3, 4).forEach { assertEquals(203f, w[it], 0.01f) }
    }

    @Test fun twoWider() {
        val w = barWidths(listOf(300f, 205f, 100f, 100f), 800f)
        assertEquals(listOf(300f, 205f, 147.5f, 147.5f), w)
    }

    @Test fun tooNarrow() = assertEquals(listOf(300f, 200f, 100f), barWidths(listOf(300f, 200f, 100f), 500f))

    @Test fun exactFit() = assertEquals(listOf(300f, 200f, 100f), barWidths(listOf(300f, 200f, 100f), 600f))
}
