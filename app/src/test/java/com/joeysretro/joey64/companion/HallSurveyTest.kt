package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HallSurveyTest {
    @Test fun theBriefingFallbackUsesTheSameTitleBoundsAndTransparentInk() {
        val scene = HallMap.picture({ x,y -> x+y*328 }, { x,y ->
            require(x in 0..143 && y in 0..51)
            if (x==1) 255 else 7
        }, { -it })
        assertEquals(-7,scene[6*320+88])
        assertEquals(6*328+89,scene[6*320+89])
        assertEquals(-7,scene[57*320+231])
        assertEquals(57*328+232,scene[57*320+232])
        assertEquals(239*328+319,scene.last())
    }

    @Test fun theTwoAlphabetsUseOppositeBitOrders() {
        val letter = byteArrayOf(65)
        val original = ByteBuffer.wrap(byteArrayOf(0xe6.toByte(),0x80.toByte()))
        val map = ByteBuffer.wrap(byteArrayOf(0x45,1))
        assertArrayEquals(letter,Lzhuf.decode(original,0,1).array())
        assertArrayEquals(letter,Lzhuf.decode(map,0,1,mapStream=true).array())
    }

    @Test fun longMapMatchUsesTheInitialSpaceDictionary() {
        val input = ByteBuffer.wrap(byteArrayOf(0x81.toByte(),0,0))
        assertArrayEquals(ByteArray(128) { 32 },Lzhuf.decode(input,0,128,mapStream=true).array())
    }
}
