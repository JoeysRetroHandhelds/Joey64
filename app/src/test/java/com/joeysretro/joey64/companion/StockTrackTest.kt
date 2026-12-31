package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StockTrackTest {
    @Test fun aCopyAndAPlainByteAreReadFromTheLowBit() {
        // Three plain bytes, a copy of two from two back, then a plain 65.
        val packed = ByteBuffer.wrap(byteArrayOf(0,0,0,6,0,1,0,1,1,2,3,0x17,0x04))
        val out = StockTrack.unpack(packed,0,13,6)
        assertArrayEquals(byteArrayOf(1,2,3,2,3,65),ByteArray(6) { out.get(it) })
    }

    @Test fun aStreamThatEndsEarlyIsRefused() {
        val packed = ByteBuffer.wrap(byteArrayOf(0,0,0,9,0,1,0,1,1,2,3,0))
        assertThrows(IllegalArgumentException::class.java) { StockTrack.unpack(packed,0,12,9) }
    }
}
