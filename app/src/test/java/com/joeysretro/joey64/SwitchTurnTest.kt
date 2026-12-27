package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwitchTurnTest {
    private val turn = SwitchTurn<String, String>()
    private val none = { _: String -> false }

    @Test fun aNewerStartEndsTheOlderAndHasItsClosedGame() {
        assertNull(turn.begin("B", over = none)); turn.closed = "A"
        assertEquals("B", turn.begin("C", over = none))
        assertEquals("A", turn.closed)
        turn.end("B") // its screen goes after the newer start came
        assertEquals("A", turn.closed)
        assertEquals("C", turn.begin("D", over = none))
        assertEquals("A", turn.closed)
    }

    /** Back on the older: the closed game's recovery state was kept for good, and isn't the next start's to remove. */
    @Test fun aStartGivenUpLeavesNothing() {
        turn.begin("B", over = none); turn.closed = "A"
        assertNull(turn.begin("C") { it == "B" })
        assertNull(turn.closed)
        assertEquals(false, turn.replaced("C"))
    }

    /** Settings' restart of A waits for its core; B comes from a frontend, reads its file and is given up: A's file is gone. */
    @Test fun aRestartWaitingForItsCoreGivesWayForGood() {
        var left = LateClose.CLOSING
        var core: (() -> Unit)? = null
        val late = LateClose(left = { left }, watch = { core = it }, io = { it() })
        val restarted = ArrayList<String>()
        fun restart(s: String) { late.claim(); turn.begin(s, waits = true, over = none); turn.closed = s
            late.begin(s, false, {}, {}, {}, {})
            late.whenClosed { if (turn.replaced(s)) late.release() else restarted += s } }
        restart("A")
        turn.end("A") // its screen can go first
        assertEquals("A", turn.begin("B") { it == "A" })
        assertEquals("A", turn.closed)
        turn.end("B")
        left = LateClose.CLOSED; core!!()
        assertEquals(emptyList<String>(), restarted)
        restart("C"); core!!()
        assertEquals(listOf("C"), restarted)
    }

    /** B came while A was still writing its state for the restart: A's restart waits until B closed it or was given up. */
    @Test fun aRestartDoesNotTakeTheTurnFromANewerStart() {
        assertEquals(true, turn.free(none))
        turn.begin("B", over = none)
        assertEquals(false, turn.free(none))
        assertEquals(true, turn.free { it == "B" })
        turn.end("B")
        assertEquals(true, turn.free(none))
    }

    @Test fun aStartThatWentLeavesNothing() {
        turn.begin("B", over = none); turn.closed = "A"; turn.end("B")
        assertNull(turn.begin("C", over = none))
        assertNull(turn.closed)
    }
}
