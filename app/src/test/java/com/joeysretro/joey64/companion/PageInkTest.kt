package com.joeysretro.joey64.companion

import org.junit.Assert.*
import org.junit.Test

class PageInkTest {
    @Test fun judgmentLettersIncludeNeitherTransparentGutter() {
        for (width in listOf(128, 96, 80, 80)) {
            val edges = PageInk.measure(width, 26) { x,y ->
                if (x in 1 until width-15 && y == 25) -1 else 0x00ffffff
            }!!
            val run = PageInk()
            run.add(0f, width*4.5f, edges)
            val left = run.shift(620f)
            val visibleLeft = left + 4.5f
            val visibleRight = left + (width-15)*4.5f
            assertEquals(620f, (visibleLeft+visibleRight)/2, .01f)
        }
    }

    @Test fun glyphAdvanceAndBlankCellsDoNotSetTheCenter() {
        val digit = PageInk.measure(10, 4) { x,_ -> if (x in 1..6) -1 else 0 }!!
        for (length in listOf(1, 10)) {
            val bounds = PageInk()
            repeat(length) { bounds.add(50f + it*120f, 100f, digit) }
            val shift = bounds.shift(620f)
            assertEquals(620f, shift + (60f + 120f + (length-1)*120f)/2, .01f)
        }
        assertNull(PageInk.measure(8,8) { _,_ -> 0 })
        assertEquals(0f, PageInk().shift(620f), 0f)
    }
}
