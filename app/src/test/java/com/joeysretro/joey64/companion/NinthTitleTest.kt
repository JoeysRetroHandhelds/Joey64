package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class NinthTitleTest {
    @Test fun neutralChromaWithZeroLumaProducesBlack() {
        // Chroma starts at DC 256 (neutral), then all predictors stay constant.
        val y = "001010".repeat(4)
        val neutral = "111111110"+"100000000"+"00"
        val bits = y+neutral.repeat(2)+(y+"00000000").repeat(299)
        val src = ByteBuffer.allocate(6+bits.length/8).putInt(0x48554646).putShort(300)
        bits.chunked(8).forEach { src.put(it.toInt(2).toByte()) }
        src.rewind()
        val image = NinthTitle.decode(src)
        assertEquals(328*240,image.size)
        assertEquals(-0x1000000,image[239*328+319])
        assertEquals(0,image[320])
        assertFalse(src.hasRemaining())
    }

    @Test fun rejectsInvalidPicture() {
        assertTrue(runCatching { NinthTitle.decode(ByteBuffer.allocate(10)) }.isFailure)
        val src = ByteBuffer.allocate(10).putInt(0x48554646).putShort(300).putInt(-1)
        src.rewind()
        assertTrue(runCatching { NinthTitle.decode(src) }.isFailure)
        assertTrue(runCatching { NinthTitle.pixels(ByteBuffer.allocate(32)) }.isFailure)
    }
}
