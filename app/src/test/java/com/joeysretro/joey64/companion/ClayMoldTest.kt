package com.joeysretro.joey64.companion

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClayMoldTest {
    @Test fun everyFighterCanMeetEveryOther() {
        for ((code,count) in listOf("NCFE" to 12,"NCFP" to 12,"NC2E" to 16)) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            assertFalse(code,spec.has("chunks"))
            val banks = spec.getJSONArray("banks")
            val pictures = (0 until banks.length()).flatMap { b ->
                val images = banks.getJSONObject(b).getJSONArray("images")
                (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            }.toSet()
            val fields = spec.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            val live = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }
            fun page(left: Int, right: Int) = PageRules.values(spec,names,
                names.map { (live+mapOf("sideAID" to left,"sideBID" to right)).getValue(it) }.toIntArray(),emptySet())
            val list = spec.getJSONObject("allowed").getJSONArray("sideAID")
            val ids = (0 until list.length()).map { list.getInt(it) }
            assertEquals(code,count,ids.size)
            for (left in ids) for (right in ids) {
                assertNotNull("$code $left $right",page(left,right))
                assertTrue("$code $left","face$left" in pictures)
            }
            for (id in (0..20)-ids.toSet()) {
                assertNull("$code $id",page(id,ids[0]))
                assertNull("$code $id",page(ids[0],id))
            }
        }
    }

    /** Codes written low bit first, each in the width it is given. */
    private fun packet(size: Int, vararg codes: Pair<Int,Int>): ByteBuffer {
        val out = ByteArrayOutputStream()
        var held = 0
        var have = 0
        for ((code,width) in codes) for (i in 0 until width) {
            held = held or ((code shr i and 1) shl have)
            if (++have==8) { out.write(held); held = 0; have = 0 }
        }
        if (have>0) out.write(held)
        val body = out.toByteArray()
        return ByteBuffer.allocate(12+body.size).putInt(0x6000000c).putInt(12+body.size).putInt(size).put(body)
    }

    private fun unpack(rom: ByteBuffer, size: Int) = ClayMold.lzw(rom,0,rom.limit(),size).array().decodeToString()

    @Test fun lzwRepeatsWidensAndStartsOver() {
        val a = 'a'.code
        val b = 'b'.code
        // 259 = "ab", 260 = "ba", then 261 is used before it is whole.
        assertEquals("ababaaa",unpack(packet(7,258 to 9,a to 9,b to 9,259 to 9,a to 9,262 to 9,256 to 9),7))
        assertEquals("abab",unpack(packet(4,258 to 9,a to 9,257 to 9,b to 10,259 to 10,256 to 10),4))
        assertEquals("abba",unpack(packet(4,258 to 9,a to 9,b to 9,258 to 9,b to 9,a to 9,256 to 9),4))
    }

    @Test fun lzwRefusesWhatDoesNotFit() {
        val a = 'a'.code
        for (rom in listOf(
            packet(2,258 to 9,a to 9,256 to 9),
            packet(1,258 to 9,a to 9,a to 9,256 to 9),
            packet(4,258 to 9,a to 9,300 to 9,256 to 9),
            packet(4,258 to 9,259 to 9,256 to 9),
            packet(1,258 to 9,a to 9),
        )) assertThrows(IllegalArgumentException::class.java) { ClayMold.lzw(rom,0,rom.limit(),rom.getInt(8)) }
    }
}
