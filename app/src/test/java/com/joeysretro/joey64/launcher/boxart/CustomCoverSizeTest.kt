package com.joeysretro.joey64.launcher.boxart

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class CustomCoverSizeTest {
    @Test fun typicalCoverAndLandscapePhotoKeepTheirWidth() {
        assertEquals(1, BoxArt.customSample(1024, 1500))
        assertEquals(2, BoxArt.customSample(4032, 3024))
        assertEquals(768, BoxArt.customHeight(2016, 1512))
    }

    @Test fun narrowImagesAreSampledByHeightToo() {
        assertEquals(8, BoxArt.customSample(640, 16000))
        assertEquals(2, BoxArt.customSample(1024, 2049))
        assertEquals(1 shl 20, BoxArt.customSample(1, Int.MAX_VALUE))
    }

    @Test fun thinStripAlwaysHasAtLeastOneRow() {
        assertEquals(1, BoxArt.customHeight(2047, 1))
        assertEquals(1024, BoxArt.customHeight(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test(expected = IOException::class)
    fun invalidHeightIsRejectedBeforeDecode() {
        BoxArt.customSample(320, 0)
    }
}
