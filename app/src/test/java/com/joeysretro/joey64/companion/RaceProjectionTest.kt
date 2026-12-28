package com.joeysretro.joey64.companion

import org.junit.Assert.assertEquals
import org.junit.Test

class RaceProjectionTest {
    // The native reader validates finite floats but sends their original Int bits.
    @Test fun offTrackAndTopBendUseRawCarCoordinates() {
        assertEquals(765.958f,CountryRun.carX(-999942623),.001f)
        assertEquals(350.998f,CountryRun.carY(-989147735),.001f)
        assertEquals(670.256f,CountryRun.carX(-1014894648),.001f)
        assertEquals(252.607f,CountryRun.carY(-986366431),.001f)
    }

    @Test fun motorcycleCoordinatesKeepSignAndFraction() {
        assertEquals(653.6f,CoastTrail.bikeX(256f.toRawBits()),.001f)
        assertEquals(193.488f,CoastTrail.bikeX(-972860491),.001f)
        assertEquals(827.172f,CoastTrail.bikeY(1167850452),.001f)
        assertEquals(562.754f,CoastTrail.bikeX(-994721373),.001f)
        assertEquals(214.903f,CoastTrail.bikeY(-976474938),.001f)
    }
}
