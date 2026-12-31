package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class OwnGroundTest {
    private val red = 0xffff0000.toInt()
    private val blue = 0xff0000ff.toInt()
    private val lists = JSONArray("[[0,1]]")

    /** A square at 512 from (0, 0) to (100, 100), 50 high, and one at 576 twice as wide and 100 lower. */
    private fun block(vararg words: Long): ByteBuffer {
        val data = ByteBuffer.allocate(2048)
        words.forEachIndexed { i, w -> data.putInt(i * 4, w.toInt()) }
        for ((n, square) in listOf(Triple(100, 50, 0xff0000ff), Triple(200, -50, 0x0000ffff)).withIndex())
            for ((i, p) in listOf(0 to 0, 0 to 1, 1 to 1, 1 to 0).withIndex()) {
                val at = 512 + 64 * n + 16 * i
                data.putShort(at, (p.first * square.first).toShort()).putShort(at + 2, square.second.toShort())
                data.putShort(at + 4, (p.second * square.first).toShort())
                data.putShort(at + 8, (p.first * 512).toShort()).putShort(at + 10, (p.second * 512).toShort())
                data.putInt(at + 12, square.third.toInt())
            }
        // Two texels to a row, grey: 0x40 and 0xc0.
        for (y in 0 until 16) for (x in 0 until 16) data.put(1024 + y * 16 + x, (if (x < 8) 0x40 else 0xc0).toByte())
        return data
    }

    private val unlit = longArrayOf(0xb6000000, 0x00020000)
    private val upper = longArrayOf(0x04300040, 0x0e000200, 0xbf000000, 0x00000a14, 0xbf000000, 0x0000141e)
    private val lower = longArrayOf(0x04300040, 0x0e000240, 0xbf000000, 0x00000a14, 0xbf000000, 0x0000141e)
    private val end = longArrayOf(0xb8000000, 0)

    private fun above(data: ByteBuffer, low: Float = -1e9f, leave: (Int) -> Boolean = { false }) =
        OwnGround(data, leave = leave).paintAbove(lists, JSONArray("[0,200,0,200]"), 20, 20, low)

    @Test fun theHigherFaceIsSeenFromAboveWhicheverComesFirst() {
        for (order in listOf(upper + lower, lower + upper)) {
            val image = above(block(*unlit, *order, *end))
            assertEquals(red, image[5 * 20 + 5])
            assertEquals(blue, image[5 * 20 + 15])
            assertEquals(blue, image[15 * 20 + 5])
        }
    }

    @Test fun facesUnderTheLowestHeightAreLeftOut() {
        val image = above(block(*unlit, *lower, *upper, *end), low = 0f)
        assertEquals(red, image[5 * 20 + 5])
        assertEquals(0, image[15 * 20 + 15])
    }

    @Test fun readsTheTextureAndCanLeaveItOut() {
        val textured = longArrayOf(0xfc127e24, 0xfffff9fc, 0xbb000001, 0xffffffff, 0xfd900000, 0x0e000400, 0xf5900000, 0x07000000,
            0xf3000000, 0x070ff000, 0xf5880400, 0, 0xf2000000, 0x0003c03c)
        val data = block(*unlit, *textured, *upper, *end)
        val image = above(data)
        assertEquals(0xff400000.toInt(), image[5 * 20 + 2])
        assertEquals(0xffc00000.toInt(), image[5 * 20 + 7])
        assertEquals(0, above(data) { it == 1024 }[5 * 20 + 2])
    }

    @Test fun theEyeSeesEastOnItsRightWhenItLooksNorth() {
        val eye = JSONArray("[0,400,50,180,-90,60]")
        val image = OwnGround(block(*unlit, *upper, *end)).paintSeen(lists, eye, 40, 40)
        assertEquals(red, image[20 * 40 + 23])
        assertEquals(0, image[20 * 40 + 16])
    }

    @Test(expected = IllegalArgumentException::class) fun aListThatNeverEndsIsRefused() {
        above(block(0x06010000, 0x0e000000))
    }
}
