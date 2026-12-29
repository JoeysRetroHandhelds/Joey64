package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StadiumMarkTest {
    @Test fun stripsCrossBanksWithoutErasingTheSilverLayer() {
        val raw=ByteArray(0x12600)
        val colors=IntArray(768) { if (it%16==0) 0 else -0x1000000 or it }
        raw[(0x600+16) xor 3]=0x12
        raw[(0xa600+8192+8*16) xor 3]=0x34
        raw[0x8600 xor 3]=0x56
        val out=StadiumMark.pixels(raw,colors)
        assertEquals(colors[1],out[64])
        assertEquals(colors[2],out[65])
        assertEquals(colors[22*16+3],out[128*448+32])
        assertEquals(colors[14*16+6],out[192*448+65])
    }

    @Test fun freezeHoldsTheFightAndTheMenuInvalidatesTheClock() {
        val file=listOf("debug","main").map { File("src/$it/assets/companion/NDCJ.json") }.single { it.exists() }
        val spec=JSONObject(file.readText())
        val plan=PagePlan.of(spec)
        assertEquals(448,plan.title?.width)
        val row=mutableMapOf("tens" to 54,"ones" to 52,"lifeA" to 67,"lifeB" to 110,"hud" to 204,"freeze" to 0,
            "fighterA" to 0,"fighterB" to 14,"nameA" to 179,"nameB" to 433,
            "sky" to 0x604b80,"light" to 0xfaaa6e00.toInt(),
            "win0" to 145,"win1" to 145,"win2" to 491,"win3" to 145)
        val art=setOf("name0/179","name14/433","stage6310784/${0xfaaa6e00.toInt()}",
            "name15/444","name10/196","stage6460864/${0x8c969600.toInt()}")
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),art)
        assertNotNull(read())
        row["win2"]=146
        assertNull(read())
        row["win2"]=145
        assertNotNull(read())
        for(key in listOf("hud","nameA","nameB","win3","ones")) {
            val at=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(0x20fcd0,plan.rows[at])
            assertEquals(1,plan.rows[at+8])
        }
        row["fighterA"]=15
        assertNull(read())
        row.putAll(mapOf("nameA" to 444,"fighterB" to 10,"nameB" to 196,"sky" to 0x6295c0))
        assertNull(read())
        row["light"]=0x8c969600.toInt()
        assertNotNull(read())
        row["freeze"]=8
        assertEquals(PageRules.HELD,read())
        // The native plan filters the menu sentinel before PageRules is called.
        for (digit in listOf("tens","ones")) {
            val offset=plan.names.indexOf(digit)*PagePlan.STRIDE
            val range=plan.rows[offset+2]..plan.rows[offset+3]
            assertEquals(52..61,range)
            assertFalse(65535 in range)
        }
    }
}
