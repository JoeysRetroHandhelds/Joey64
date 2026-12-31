package com.joeysretro.joey64.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrawCodeTest {
    @Test fun readsTheOriginalCommands() {
        val code = DrawCode(false)
        assertEquals(16, code.slots)
        // Sixteen vertices from slot 0, then six from slot 3.
        assertEquals(0 to 16, code.first(0x04f00100) to code.count(0x04f00100))
        assertEquals(3 to 6, code.first(0x04530060) to code.count(0x04530060))
        assertArrayEquals(intArrayOf(1, 2, 15), code.faces(0xbf000000.toInt(), 0x000a1496))
        assertNull(code.faces(0xb1000204.toInt(), 0x00060800))
    }

    @Test fun readsTheNewerCommands() {
        val code = DrawCode(true)
        assertEquals(32, code.slots)
        // Thirty-two vertices from slot 0, then five from slot 27.
        assertEquals(0 to 32, code.first(0x040081ff) to code.count(0x040081ff))
        assertEquals(27 to 5, code.first(0x0436144f) to code.count(0x0436144f))
        assertArrayEquals(intArrayOf(0, 1, 31), code.faces(0xbf000000.toInt(), 0x0000023e))
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 31), code.faces(0xb1000204.toInt(), 0x0006083e))
        assertNull(code.faces(0xb8000000.toInt(), 0))
    }

    @Test fun readsTheSecondGeneration() {
        val code = DrawCode(2)
        fun cmd(a: Long, b: Int = 0) = (code.read(a.toInt(), b) ushr 32).toInt()
        // Four corners from slot 2 on.
        val load = cmd(0x0100400c, 0x07000100)
        assertEquals(4, load ushr 24)
        assertEquals(2, code.first(load))
        assertEquals(4, code.count(load))
        val one = code.read(0x05020406, 0)
        assertArrayEquals(intArrayOf(1, 2, 3), code.faces((one ushr 32).toInt(), one.toInt()))
        val two = code.read(0x06000204, 0x00040608)
        assertArrayEquals(intArrayOf(0, 1, 2, 2, 3, 4), code.faces((two ushr 32).toInt(), two.toInt()))
        assertEquals(0xb8, cmd(0xdf000000) ushr 24)
        // Lighting off, hiding the back on.
        val modes = code.read(0xd9fdffff.toInt(), 0x400)
        assertEquals(0x20000, (modes ushr 32).toInt() and 0xffffff)
        assertEquals(0x2000, modes.toInt())
        // An original command number means nothing here, and neither does a load past the last slot.
        assertEquals(0xe7, cmd(0x04300040) ushr 24)
        assertEquals(0xe7, cmd(0x010200ff) ushr 24)
    }
}
