package com.joeysretro.joey64.states

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The place of a game closed for another start: kept until that one shows a picture, then ended, and never a newer one's. */
class EndsAtPictureTest {
    @get:Rule val tmp = TemporaryFolder()
    private val later get() = System.currentTimeMillis() + 60_000

    private fun place(root: File, save: String) =
        GameStates.Recovery.write(GameStates.Recovery.dirIn(root, save), save, byteArrayOf(1), "background") { null }
    private fun find(root: File, save: String) = GameStates.Recovery.findIn(root, save)

    /** What the next process gets from its intent. */
    private fun EndsAtPicture.nextProcess() = EndsAtPicture().also { it.take(packed()) }

    @Test fun thePlaceStaysUntilThePictureAndEndsWithIt() {
        val root = tmp.newFolder(); place(root, "Mario")
        val here = EndsAtPicture().apply { add("Mario", RecoveryHold.End.CLEAR, later) }
        val next = here.nextProcess()
        assertTrue(next.any)
        assertNotNull(find(root, "Mario"))
        for (c in next.shown("Zelda")) assertTrue(EndsAtPicture.end(root, c))
        assertNull(find(root, "Mario"))
        assertFalse(next.any)
    }

    @Test fun aStartThatFailedKeepsIt() {
        val next = EndsAtPicture().apply { add("Mario", RecoveryHold.End.CLEAR, later) }.nextProcess()
        next.drop()
        assertEquals(emptyList<EndsAtPicture.Closed>(), next.shown("Another"))
    }

    @Test fun aStartThatTakesOverEndsBoth() {
        val second = EndsAtPicture().apply { add("Mario", RecoveryHold.End.CLEAR, 10) }.nextProcess()
        second.add("Zelda", RecoveryHold.End.ANSWERED, 20)
        assertEquals(listOf("Mario", "Zelda"), second.nextProcess().shown("Kart").map { it.save })
    }

    @Test fun theGameThatPlaysKeepsItsOwn() {
        val e = EndsAtPicture().apply { add("Mario", RecoveryHold.End.CLEAR, 10); add("Zelda", RecoveryHold.End.CLEAR, 20) }
        assertEquals(listOf("Zelda"), e.shown("Mario").map { it.save })
        assertFalse(e.any)
    }

    @Test fun aNewerPlaysPlaceIsNotEnded() {
        val root = tmp.newFolder(); place(root, "Mario")
        val at = find(root, "Mario")!!.savedAt
        assertFalse(EndsAtPicture.end(root, EndsAtPicture.Closed("Mario", RecoveryHold.End.CLEAR, at - 1)))
        assertNotNull(find(root, "Mario"))
        assertTrue(EndsAtPicture.end(root, EndsAtPicture.Closed("Mario", RecoveryHold.End.CLEAR, at)))
        assertFalse(EndsAtPicture.end(root, EndsAtPicture.Closed("Mario", RecoveryHold.End.CLEAR, at)))
    }

    @Test fun onePlayedFromIsOnlyNotAskedAboutAgain() {
        val root = tmp.newFolder(); place(root, "Mario")
        assertTrue(EndsAtPicture.end(root, EndsAtPicture.Closed("Mario", RecoveryHold.End.ANSWERED, later)))
        assertTrue(find(root, "Mario")!!.answered)
    }

    @Test fun onlyWhatClosingItWouldEndGoesAlong() {
        val e = EndsAtPicture().apply { add("Mario", RecoveryHold.End.KEEP, 10) }
        assertFalse(e.any)
    }

    @Test fun namesGoAlongWholeAndBadOnesAreLeftOut() {
        val name = "Mario | 64 (USA)"
        val e = EndsAtPicture().apply { add(name, RecoveryHold.End.CLEAR, 10) }
        assertEquals(EndsAtPicture.Closed(name, RecoveryHold.End.CLEAR, 10), e.nextProcess().shown(null).single())
        val bad = EndsAtPicture().apply { take(arrayOf("", "CLEAR|1", "CLEAR|x|Mario", "GONE|1|Mario", "CLEAR|1|../x", "CLEAR|1|..", "KEEP|1|Mario", "CLEAR|1|")); take(null) }
        assertFalse(bad.any)
    }
}
