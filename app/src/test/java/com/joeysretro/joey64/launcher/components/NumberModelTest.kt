package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Number rows: typing on the pad, holding Left / Right, and a finger on the bar. */
class NumberModelTest {
    private fun pad(range: IntRange, start: Int, decimals: Int = 0) = NumberPadModel(range, decimals, start)

    @Test fun theFirstDigitTakesTheOldNumbersPlace() {
        val p = pad(0..200, 120)
        assertEquals("120", p.text); assertEquals(120, p.number); assertTrue(p.fits)
        p.digit(8); assertEquals("8", p.text)
        p.digit(7); assertEquals(87, p.number)
        p.delete(); assertEquals("8", p.text)
        p.delete(); assertEquals("", p.text); assertNull(p.number); assertFalse(p.fits)
        p.delete(); assertEquals("", p.text)
    }

    @Test fun deleteFirstEmptiesTheField() {
        val p = pad(0..200, 120)
        p.delete(); assertEquals("", p.text)
    }

    @Test fun aNumberOutsideTheRangeIsTypedButDoesNotFit() {
        val p = pad(50..150, 100)
        p.digit(4); assertFalse(p.fits)
        p.digit(9); assertFalse(p.fits)
        p.delete(); p.delete(); p.digit(1); p.digit(5); p.digit(1); assertEquals(151, p.number); assertFalse(p.fits)
        p.delete(); p.digit(0); assertTrue(p.fits)
        repeat(20) { p.digit(9) }
        assertTrue("no overflow", p.number!! > 0); assertFalse(p.fits)
    }

    @Test fun leadingZeroesGo() {
        val p = pad(0..100, 50)
        p.digit(0); p.digit(0); assertEquals("0", p.text)
        p.digit(7); assertEquals("7", p.text)
    }

    @Test fun aNegativeNumber() {
        val p = pad(-50..50, 0)
        p.sign(); assertEquals("-", p.text); assertNull(p.number)
        p.digit(1); p.digit(2); assertEquals(-12, p.number); assertTrue(p.fits)
        p.sign(); assertEquals(12, p.number)
        val none = pad(0..50, 3)
        none.sign(); none.point(); assertEquals("3", none.text)
    }

    @Test fun placesAfterThePoint() {
        val p = pad(50..200, 115, 2)
        assertEquals("1.15", p.text); assertEquals(115, p.number)
        p.digit(1); assertEquals(100, p.number)
        p.point(); p.point(); assertEquals("1.", p.text); assertEquals(100, p.number)
        p.digit(0); p.digit(5); p.digit(9); assertEquals("1.05", p.text); assertEquals(105, p.number)
        val q = pad(50..200, 100, 2)
        q.point(); assertEquals("0.", q.text)
        q.digit(5); assertEquals(50, q.number); assertTrue(q.fits)
        assertEquals("-0.05", NumberPadModel.show(-5, 2))
    }

    @Test fun onePressIsOne() {
        val h = HeldNumber()
        assertEquals(121, h.press(1, false, 1_000, 120, 0..200)); h.release()
        assertEquals(120, h.press(-1, false, 1_100, 121, 0..200)); h.release()
        assertEquals("at the end", 200, h.press(1, false, 1_200, 200, 0..200))
    }

    @Test fun heldItSpeedsUpAndCrossesTheBarInThreeSeconds() {
        for (range in listOf(0..200, 50..150, 0..15, 0..999)) {
            val h = HeldNumber()
            var v = h.press(1, false, 0, range.first, range)
            assertEquals(range.first + 1, v)
            var last = 0
            var at = 0L
            while (v < range.last) {
                at += 50
                val next = h.press(1, true, at, v, range)
                assertTrue("never back", next >= v)
                if (next < range.last) last = maxOf(last, next - v)
                v = next
                assertTrue("$range by $at ms", at <= 3_000)
            }
            assertTrue("$range took $at ms", at in 2_500..3_000)
        }
    }

    @Test fun turningRoundStartsSlowlyAgain() {
        val h = HeldNumber()
        h.press(1, false, 0, 0, 0..200)
        val far = h.press(1, true, 2_000, 1, 0..200)
        assertEquals(far - 1, h.press(-1, true, 2_050, far, 0..200))
    }

    @Test fun aFingerReachesEveryNumber() {
        val seen = (0..2_000).map { numberAt(it.toFloat(), 2_000, 20f, 0..200) }
        assertEquals((0..200).toList(), seen.distinct())
        assertEquals(-50, numberAt(-30f, 400, 20f, -50..50)); assertEquals(50, numberAt(900f, 400, 20f, -50..50))
        assertEquals("no width yet", 0, numberAt(5f, 0, 20f, 0..100))
    }
}
