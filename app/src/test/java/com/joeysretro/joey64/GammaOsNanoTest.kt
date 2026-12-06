package com.joeysretro.joey64

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GammaOsNanoTest {
    @Test fun onlyBothPropsMeanNanoHoldsTheScreens() {
        assertTrue(GammaOsNano.holds("1", "1"))
        assertTrue(GammaOsNano.holds("1\n", " 1"))
        assertFalse("handed over", GammaOsNano.holds("1", "0"))
        assertFalse("full boot", GammaOsNano.holds("0", "1"))
        assertFalse("not GammaOS", GammaOsNano.holds(null, null))
        assertFalse(GammaOsNano.holds("1", null))
    }
}
