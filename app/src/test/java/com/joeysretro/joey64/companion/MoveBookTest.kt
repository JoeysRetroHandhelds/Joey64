package com.joeysretro.joey64.companion

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.Deflater
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoveBookTest {
    private val base = 0x80100000.toInt()
    private val text = ByteBuffer.allocate(0x1000)
    private var end = 0x400

    private fun put(vararg bytes: Int): Int {
        val at = end
        bytes.forEachIndexed { i, b -> text.put(at + i, b.toByte()) }
        end = (at + bytes.size + 4) / 4 * 4
        return base + at
    }

    private fun words(s: String) = s.map { it.code }.toIntArray()

    /** A made-up text bank: every fighter has one part with one move, [codes] and a name. */
    private fun rom(vararg codes: Int): Pair<ByteBuffer, JSONObject> {
        val motions = List(27) {
            put(9, *when (it) {
                1 -> intArrayOf(0x84, 0x83, 0x82)
                18 -> intArrayOf(0x86, 0x85)
                19 -> words("  Jump")
                else -> intArrayOf()
            }, 0)
        }
        val buttons = List(16) { put(*if (it == 12) words("  ") else words("+ B$it"), 3, 0) }
        val parts = List(5) { put(*words("Part $it"), 0) }
        val move = put(*codes, 255, *words("Swing"), 0)
        val lists = List(10) {
            val at = put(2, 1, 0, 0, 0, 0, 0, 0, 0)
            text.putInt(at - base + 4, move)
            at
        }
        listOf(0 to motions, 0x80 to buttons, 0xc0 to parts, 0xe0 to lists).forEach { (at, all) ->
            all.forEachIndexed { i, p -> text.putInt(at + 4 * i, p) }
        }
        val packed = ByteArray(0x1000)
        val deflater = Deflater(9, true).apply { setInput(text.array()); finish() }
        val length = deflater.deflate(packed)
        val out = ByteArrayOutputStream().apply { write(ByteArray(16)); write(packed, 0, length) }
        return ByteBuffer.wrap(out.toByteArray()) to JSONObject().put("moveBook", JSONObject()
            .put("offset", "10").put("length", length).put("size", 0x1000).put("base", "80100000")
            .put("motions", "0").put("buttons", "80").put("parts", "c0").put("lists", "e0"))
    }

    private fun keys(vararg codes: Int): String {
        end = 0x400
        val (rom, spec) = rom(*codes)
        MoveBook.prepare(rom, spec)
        assertEquals("Part 1", spec.getJSONArray("moveParts").getString(1))
        val part = spec.getJSONObject("moveLists").getJSONArray("10").getJSONArray(0)
        assertEquals(2, part.getInt(0))
        val move = part.getJSONArray(1).getJSONArray(0)
        assertEquals("Swing", move.getString(0))
        return move.getString(1)
    }

    @Test fun aStepIsAMotionAButtonOrBoth() {
        assertEquals("+ B3", keys(0x30))
        assertEquals("↓↘→  + B3", keys(0x31))
        assertEquals("←↙  + B3", keys(0xef, 0x32))
        // Two steps, the first without a button.
        assertEquals("Jump  ↓↘→  + B3", keys(0xef, 0xc3, 0x31))
    }

    @Test fun aBankThatEndsEarlyIsRefused() {
        val (rom, spec) = rom(0x31)
        spec.getJSONObject("moveBook").put("lists", "ffc")
        assertThrows(Exception::class.java) { MoveBook.prepare(rom, spec) }
    }

    @Test fun thePageComesUpForPeopleWithAListAndHintsOn() {
        for (code in listOf("NKIE", "NKIP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            fun shown(left: Int, leftCpu: Int, right: Int, rightCpu: Int, wide: Boolean = true, hints: Boolean = true): List<Int> {
                val row = mapOf("leftID" to left, "leftCpu" to leftCpu, "rightID" to right, "rightCpu" to rightCpu)
                return if (PageRows.moment(spec, row, hints) == 0) emptyList() else MoveBook.fighters(row, wide)
            }
            assertEquals(listOf(1), shown(1, 0, 8, 1))
            assertEquals(listOf(8), shown(1, 1, 8, 0))
            assertEquals(listOf(1, 8), shown(1, 0, 8, 0))
            assertEquals(listOf(1), shown(1, 0, 8, 0, wide = false))
            assertEquals(listOf(4), shown(4, 0, 4, 0))
            assertEquals(listOf(1), shown(1, 0, 11, 1))
            // Training while it shows a move.
            assertEquals(listOf(1), shown(1, 128, 1, 0))
            for (none in listOf(shown(1, 1, 8, 1), shown(11, 0, 8, 1), shown(1, 0, 11, 0), shown(1, 0, 8, 1, hints = false)))
                assertEquals(emptyList<Int>(), none)
        }
    }

    @Test fun everyCopyOfTheCartridgeHasItsOwnPlaces() {
        val spec = JSONObject(File("src/main/assets/companion/NKIE.json").readText())
        val seen = mutableSetOf(spec.getJSONObject("moveBook").getString("offset"))
        val copies = spec.getJSONObject("copies")
        for (sum in copies.keys()) {
            val copy = requireNotNull(PageCopies.select(spec, sum))
            assertEquals(true, seen.add(copy.getJSONObject("moveBook").getString("offset")))
            for (side in listOf("left", "right")) {
                fun at(name: String): Int = copy.getJSONObject("fields").getJSONArray(side + name).getString(0).toInt(16)
                assertEquals(at("ID") + 3, at("Cpu"))
            }
        }
        assertEquals(3, seen.size)
    }
}
