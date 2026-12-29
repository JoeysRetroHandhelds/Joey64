package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class BarrelTitleTest {
    @Test fun backdropRequiresCompleteBoundedRuns() {
        checkBackdrop('E', 0x2a4d50)
        checkBackdrop('P', 0x291cc0)
    }

    private fun checkBackdrop(region: Char, offset: Int) {
        val rom = ByteBuffer.allocate(0x2bf2d0)
        rom.put(0x3e, region.code.toByte())
        rom.position(offset)
        rom.putShort(440).putShort(299).putInt(0)
        assertTrue(runCatching { BarrelTitle.backdrop(rom) }.isFailure)
        var left = 440*299
        while (left>0) {
            val count = minOf(left,255)
            rom.put(count.toByte()).put(255.toByte())
            left -= count
        }
        val image = BarrelTitle.backdrop(rom)
        assertEquals(440*299,image.size)
        assertEquals(0xff000000.toInt(),image.first())
        assertEquals(255,image.last() and 255)
        rom.put(1)
        assertTrue(runCatching { BarrelTitle.backdrop(rom) }.isFailure)
        assertTrue(runCatching { BarrelTitle.emblem(rom) }.isFailure)
    }
}
