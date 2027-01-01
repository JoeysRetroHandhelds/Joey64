package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class EmblemMarkTest {
    private val picture = ByteBuffer.allocate(0x8000 + 160 * 160 * 4)
    private val base = 0x8000
    private fun draw(mark: IntArray? = null, line: Int = -1) =
        TitlePixels.emblem(picture, base, 0, 0x4800, 0x4c00, 0x4e40, mark = mark, line = line,
            lineTint = intArrayOf(0xaaffff, 0x0064ff))

    @Test fun partsAreOnlyDrawnWhenTheCopyHasThem() {
        for (i in 0 until 40 * 40) picture.putInt(0x5200 + 4 * i, 0x102030ff)
        for (i in 0 until 128 * 16) picture.put(0x7000 + i, 255.toByte())
        val plain = draw()
        assertEquals(192, plain.width)
        assertEquals(0, plain.pixels[150 * 192 + 42] ushr 24)
        val both = draw(intArrayOf(0x5200, 40, 40, 159, 129), 0x7000)
        assertEquals(199, both.width)
        assertEquals(0xff102030.toInt(), both.pixels[129 * 199 + 198])
        // Full ink with no noise: half of each inner channel is taken off the full mix.
        fun part(inner: Int, outer: Int) = outer + (inner - outer) * (255 - inner / 2) / 255
        val lit = (255 shl 24) or (part(0xaa, 0) shl 16) or (part(255, 0x64) shl 8) or part(255, 255)
        assertEquals(lit, both.pixels[144 * 199 + 42])
        assertEquals(0, both.pixels[160 * 199 + 42] ushr 24)
        assertThrows(IllegalArgumentException::class.java) { draw(intArrayOf(0x5200, 40, 40, 159, 160)) }
    }

    @Test fun everyCopyNamesItsOwnTitleAndPlaces() {
        for ((code, sum) in listOf(
            "CZLE" to "2a8d9dff", "NZLP" to "ed392a89", "CZLJ" to "4ee15661",
            "CZLE" to "00712c49", "NZLP" to "f788793d", "CZLJ" to "c1b83e01", "CZLJ" to "da91bd0f")) {
            val spec = org.json.JSONObject(java.io.File("src/main/assets/companion/$code.json").readText())
            val whole = spec.getJSONObject("copies").keys().asSequence().single { it.startsWith(sum) }
            val copy = PageCopies.select(spec, whole)
            assertNotNull(copy)
            val title = copy!!.getJSONObject("logo").getJSONArray("banks").getJSONObject(0)
            assertEquals(0, title.getJSONArray("emblem").getInt(0))
            val quest = sum in setOf("2a8d9dff", "ed392a89", "4ee15661")
            assertEquals(quest, title.getJSONArray("emblemMark").getInt(0) > 0)
            assertEquals(quest, title.getJSONArray("emblemTint").getString(1) == "c8ff00")
            val fields = copy.getJSONObject("fields")
            fun at(name: String) = fields.getJSONArray(name).getString(0).toInt(16)
            // The save block, the scene and the player move by different amounts but keep their own shape.
            assertEquals(4, at("rupees") - at("hp"))
            assertEquals(0x24, at("x") - at("actor"))
            assertEquals(0x66c, at("scripted") - at("actor"))
            assertEquals(0x11d71, at("transition") - at("scene"))
        }
    }
}
