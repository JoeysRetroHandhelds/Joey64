package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class HallSurveyTest {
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
