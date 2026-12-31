package com.joeysretro.joey64.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class TitleModelTest {
    private fun source(newer: Boolean, vararg words: Long): ByteBuffer {
        val data = ByteBuffer.allocate(1024)
        words.forEachIndexed { i, w -> data.putInt(i * 4, w.toInt()) }
        // A square's corners at 512, white, or facing the viewer when a lamp is on.
        for ((i, p) in listOf(0 to 0, 100 to 0, 100 to 50, 0 to 50).withIndex()) {
            val at = 512 + 16 * i
            data.putShort(at, p.first.toShort()).putShort(at + 2, p.second.toShort())
            data.putInt(at + 12, if (newer) 0x00007fff else 0xff8000ff.toInt())
        }
        // The lamp at 640 shines from the front; the shade is at 656.
        data.putInt(640, 0x80402000.toInt()).putInt(648, 0x00007f00)
        data.putInt(656, 0x10101000)
        return data
    }

    @Test fun drawsTheOriginalCommands() {
        val image = TitlePixels.model(source(false,
            0x04300040, 0x07000200, 0xbf000000, 0x00000a14, 0xbf000000, 0x0000141e, 0xb8000000, 0), 0)
        assertEquals(1880, image.width)
        assertEquals(0xffff8000.toInt(), image.pixels[image.width * (image.height / 2) + 940])
    }

    @Test fun drawsTheNewerCommandsUnderALamp() {
        val image = TitlePixels.model(source(true,
            0x03860010, 0x07000280, 0x03880010, 0x07000290, 0xb7000000, 0x00020000,
            0x0400103f, 0x07000200, 0xb1000204, 0x00000406, 0xb8000000, 0), 0, DrawCode(1))
        assertEquals(0xff905030.toInt(), image.pixels[image.width * (image.height / 2) + 940])
    }

    @Test fun refusesTheNewerCommandsInAnOriginalList() {
        assertTrue(runCatching { TitlePixels.model(source(true,
            0x0400103f, 0x07000200, 0xb1000204, 0x00000406, 0xb8000000, 0), 0) }.isFailure)
    }
}
