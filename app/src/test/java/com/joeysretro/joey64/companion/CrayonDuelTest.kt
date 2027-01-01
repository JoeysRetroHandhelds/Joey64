package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class CrayonDuelTest {
    private val fighters = listOf(0, 1, 2, 3, 5, 6, 7, 8, 9)

    @Test fun everyFighterMeetsEveryOther() {
        for (code in listOf("NKRJ", "NKRP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            assertEquals("crayonDuel", plan.title?.scene)
            assertEquals(196, plan.title?.height)
            assertFalse(spec.has("chunks"))
            val row = mutableMapOf("fight" to 2, "life0" to 0, "life1" to 320, "fighter0" to 0, "fighter1" to 0, "@resident" to 0)
            fun read() = PageRules.values(spec, plan.names, plan.names.map { row.getValue(it) }.toIntArray(), emptySet())
            for (left in fighters) for (right in fighters) {
                row["fighter0"] = left
                row["fighter1"] = right
                assertNotNull("$code $left $right", read())
            }
            // 4 is nobody.
            row["fighter1"] = 4
            assertNull(read())
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val names = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            for (id in fighters) assertTrue("face$id" in names && "name$id" in names)
        }
    }

    @Test fun aPackedPictureOpens() {
        // Two bytes as they are, a run of 3 sevens, 2 blanks, then 4 bytes from 5 back.
        val codes = listOf(129, 1, 2, 161, 7, 192, 0b0000_1000, 4)
        val file = (listOf(0, codes.size + 4, 0, 11, 160, 192, 224, 0) + codes).map { it.toByte() }.toByteArray()
        assertArrayEquals(byteArrayOf(1, 2, 7, 7, 7, 0, 0, 7, 7, 7, 0), CrayonBox.picture(file, 0, 11))
        assertThrows(IllegalArgumentException::class.java) { CrayonBox.picture(file.copyOf(file.size - 1), 0, 11) }
    }

    @Test fun aHuffmanFileOpens() {
        // A is the commonest and gets the one-bit code 1, B 00, a run 010 and the end 011.
        val table = listOf(0x48, 0x52, 0x31, 0, 0, 0, 0, 6, 1, 0x41, 0x42, 9, 2, 0)
        // A, B, a run of 3 + 1 A, the end.
        val bits = ("1" + "00" + "010" + "00" + "01" + "1" + "011").padEnd(16, '0')
        fun file(size: Int) = ByteBuffer.wrap((table + bits.chunked(8).map { it.toInt(2) }).map { it.toByte() }.toByteArray())
            .putInt(4, size)
        assertEquals("ABAAAA", String(CrayonBox.huff(file(6), 0, 16, 6)))
        assertThrows(IllegalArgumentException::class.java) { CrayonBox.huff(file(7), 0, 16, 7) }
    }
}
