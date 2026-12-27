package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwitchTurnTest {
    private val turn = SwitchTurn<String, String>()
    private val none = { _: String -> false }

    @Test fun aNewerStartEndsTheOlderAndHasItsClosedGame() {
        assertNull(turn.begin("B", none)); turn.closed = "A"
        assertEquals("B", turn.begin("C", none))
        assertEquals("A", turn.closed)
        turn.end("B") // its screen goes after the newer start came
        assertEquals("A", turn.closed)
        assertEquals("C", turn.begin("D", none))
        assertEquals("A", turn.closed)
    }

    /** Back on the older: the closed game's recovery state was kept for good, and isn't the next start's to remove. */
    @Test fun aStartGivenUpLeavesNothing() {
        turn.begin("B", none); turn.closed = "A"
        assertNull(turn.begin("C") { it == "B" })
        assertNull(turn.closed)
    }

    @Test fun aStartThatWentLeavesNothing() {
        turn.begin("B", none); turn.closed = "A"; turn.end("B")
        assertNull(turn.begin("C", none))
        assertNull(turn.closed)
    }
}
