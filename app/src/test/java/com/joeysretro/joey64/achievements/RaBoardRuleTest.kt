package com.joeysretro.joey64.achievements

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Top scores header's rule line keeps its English as whole sentences (languages batch 6 review). */
class RaBoardRuleTest {
    private fun board(lower: Boolean, format: Int) = RaBoard(1, "B", "", "", 0, lower, format, 0)

    @Test fun ruleLines() {
        assertEquals("Lowest time wins", board(true, RaBoard.FORMAT_TIME).rule(TestWords))
        assertEquals("Highest time wins", board(false, RaBoard.FORMAT_TIME).rule(TestWords))
        assertEquals("Lowest score wins", board(true, 1).rule(TestWords))
        assertEquals("Highest score wins", board(false, 1).rule(TestWords))
    }
}
