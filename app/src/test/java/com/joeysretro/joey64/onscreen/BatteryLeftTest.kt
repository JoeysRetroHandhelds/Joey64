package com.joeysretro.joey64.onscreen

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLeftTest {
    private val min = 60_000L

    /** Plays from [from] to [to] minutes, the level [step] down every [every] minutes from [level] on; the level at the end. */
    private fun BatteryLeft.play(from: Int, to: Int, level: Int, every: Int, step: Int = 1): Int {
        var l = level
        for (m in from..to) {
            playing(m * min)
            if (m > from && (m - from) % every == 0) { l -= step; seen(l, false, m * min) }
        }
        return l
    }

    @Test fun tellsAfterEnoughDrops() {
        val b = BatteryLeft()
        b.playing(0); b.seen(80, false, 0)
        var l = b.play(0, 9, 80, 3)
        assertNull(b.minutes(9 * min)) // three drops, two steps between them
        l = b.play(9, 12, l, 3)
        assertEquals(76, l)
        assertEquals(230, b.minutes(12 * min)) // 76% at 3 minutes each: 228
    }

    @Test fun bigStepsNeedAsManyOfThem() {
        val b = BatteryLeft()
        b.playing(0); b.seen(100, false, 0)
        val l = b.play(0, 45, 100, 15, 5)
        assertNull(b.minutes(45 * min)) // 10% gone since the first drop, in steps of 5
        b.play(45, 60, l, 15, 5)
        assertEquals(240, b.minutes(60 * min)) // 80% at 3 minutes each
        // One jump of 4 among steps of 1 doesn't pass for a fast drain.
        val j = BatteryLeft()
        j.playing(0); j.seen(80, false, 0)
        val k = j.play(0, 12, 80, 4)
        j.seen(k - 4, false, 13 * min); j.playing(13 * min)
        assertNull(j.minutes(13 * min))
    }

    @Test fun startsOver() {
        fun known() = BatteryLeft().also { it.playing(0); it.seen(80, false, 0); it.play(0, 20, 80, 3); assertTrue(it.minutes(20 * min) != null) }
        known().let { it.seen(74, true, 20 * min); assertNull(it.minutes(20 * min))
            it.seen(74, false, 21 * min); assertNull(it.minutes(21 * min)); it.play(21, 27, 74, 3); assertNull(it.minutes(27 * min)) }
        known().let { it.seen(75, false, 20 * min); assertNull(it.minutes(20 * min)) }
        // The menu for a moment keeps it, longer without a frame doesn't.
        known().let { assertTrue(it.minutes(21 * min) != null); assertNull(it.minutes(23 * min))
            it.playing(30 * min); assertNull(it.minutes(30 * min)) }
    }

    @Test fun followsAChangeAndASlowdown() {
        val b = BatteryLeft()
        b.playing(0); b.seen(90, false, 0)
        val l = b.play(0, 30, 90, 6)
        val slow = b.minutes(30 * min)!!
        b.play(30, 54, l, 2)
        assertTrue(b.minutes(54 * min)!! < slow / 2)
        // No drop for long: it goes slower than the drops did.
        val before = b.minutes(54 * min)!!
        for (m in 54..74) b.playing(m * min)
        assertTrue(b.minutes(74 * min)!! > before)
    }

    @Test fun words() {
        assertEquals("Battery 62% · 3 h 10 min left", BatteryLeft.line(TestWords, BatteryNow(62, false, 190)))
        assertEquals("Battery 62% · 2 h left", BatteryLeft.line(TestWords, BatteryNow(62, false, 120)))
        assertEquals("Battery 5% · 10 min left", BatteryLeft.line(TestWords, BatteryNow(5, false, 10)))
        assertEquals("Battery 62% · charging", BatteryLeft.line(TestWords, BatteryNow(62, true, null)))
        assertEquals("Battery 62%", BatteryLeft.line(TestWords, BatteryNow(62)))
        assertNull(BatteryLeft.line(TestWords, BatteryNow()))
    }
}
