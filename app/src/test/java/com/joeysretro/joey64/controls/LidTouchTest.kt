package com.joeysretro.joey64.controls

import com.joeysretro.joey64.controls.LidTouch.Kind
import com.joeysretro.joey64.controls.LidTouch.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

/** The closing lid's touch (Thor, Share logs 2026-11-30) is dropped; hands' touches pass. */
class LidTouchTest {
    @Test fun theThorLidBurstIsCancelledAndSwallowed() {
        val l = LidTouch()
        // 16:00:14.341: down plus four pointer downs at 926,358 within 13 ms, moved, all up 19 ms later at 1330,351
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 1000, 926f, 358f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 1003, 926f, 358f))
        assertEquals(Verdict.CANCEL, l.verdict(Kind.POINTER_DOWN, 1006, 926f, 358f))
        assertEquals(Verdict.DROP, l.verdict(Kind.POINTER_DOWN, 1009, 926f, 358f))
        assertEquals(Verdict.DROP, l.verdict(Kind.POINTER_DOWN, 1013, 926f, 358f))
        assertEquals(Verdict.DROP, l.verdict(Kind.MOVE, 1025, 1100f, 355f))
        assertEquals(Verdict.DROP, l.verdict(Kind.POINTER_UP, 1032, 1330f, 351f))
        assertEquals(Verdict.DROP, l.verdict(Kind.UP, 1032, 1330f, 351f))
        // the next touch is a hand's again
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 5000, 200f, 200f))
        assertEquals(Verdict.PASS, l.verdict(Kind.UP, 5080, 200f, 200f))
    }

    @Test fun ordinaryTapsAndTwoFingersPass() {
        val l = LidTouch()
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 0, 100f, 100f))
        assertEquals(Verdict.PASS, l.verdict(Kind.UP, 90, 100f, 100f))
        // a pinch: two fingers, apart
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 200, 300f, 300f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 205, 600f, 320f))
        assertEquals(Verdict.PASS, l.verdict(Kind.MOVE, 250, 280f, 300f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_UP, 400, 620f, 320f))
        assertEquals(Verdict.PASS, l.verdict(Kind.UP, 410, 280f, 300f))
    }

    @Test fun touchControlsThumbsPass() {
        // stick, A and C buttons held at once, each on its own spot
        val l = LidTouch()
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 0, 200f, 800f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 4, 1700f, 800f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 8, 1800f, 600f))
        assertEquals(Verdict.PASS, l.verdict(Kind.UP, 500, 200f, 800f))
    }

    @Test fun samePlaceButSlowFingersPass() {
        // two more fingers on the first one's spot, but later than the lid's 20 ms
        val l = LidTouch()
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 0, 500f, 500f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 40, 502f, 500f))
        assertEquals(Verdict.PASS, l.verdict(Kind.POINTER_DOWN, 80, 500f, 503f))
    }

    @Test fun cancelEndsTheDrop() {
        val l = LidTouch()
        l.verdict(Kind.DOWN, 0, 10f, 10f)
        l.verdict(Kind.POINTER_DOWN, 1, 10f, 10f)
        assertEquals(Verdict.CANCEL, l.verdict(Kind.POINTER_DOWN, 2, 12f, 9f))
        assertEquals(Verdict.DROP, l.verdict(Kind.CANCEL, 3))
        assertEquals(Verdict.PASS, l.verdict(Kind.DOWN, 100, 10f, 10f))
    }
}
