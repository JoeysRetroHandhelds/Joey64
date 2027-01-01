package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InningLightsTest {
    @Test fun countAndBreakBetweenBatters() {
        for (code in listOf("NJ5J","NP6J","NPEJ","NPAJ","NP4J")) checkCount(code)
    }

    private fun checkCount(code:String) {
        val base=JSONObject(File("src/main/assets/companion/$code.json").readText())
        val sums=listOf(base.getString("sha256"))+base.getJSONObject("copies").keys().asSequence().toList()
        assertEquals(if (code=="NJ5J" || code=="NP6J") 3 else 2,sums.size)
        for(sum in sums) {
            val spec=requireNotNull(PageCopies.select(base,sum))
            val plan=PagePlan.of(spec)
            assertEquals(if (code=="NPEJ") "inningSky" else if (code=="NP4J") "inningDome" else "inningLights",plan.title?.scene)
            val row=mutableMapOf("strikes" to 2,"balls" to 1,"outs" to 2,"inning" to 1,
                "half" to 0,"pause" to 0,"board" to 1704394751,"uniform" to 53459)
            if (code=="NJ5J") {
                row["home"]=6
                row["away"]=11
            }
            if (code=="NP4J") {
                row["board"]=1154809855
                row["uniform"]=2307
            }
            fun read()=PageRules.values(spec,plan.names,plan.names.map{row[it]?:0}.toIntArray(),emptySet())
            assertEquals(2,read()?.get("strikes"))
            row["pause"]=1
            assertEquals(PageRules.HELD,read())
            row["pause"]=0
            row["half"]=1
            for(key in listOf("strikes","balls","outs")) row[key]=0
            if (code=="NP4J") assertNull(read()) else assertEquals(0,read()?.get("outs"))
            row["half"]=0
            row["balls"]=4
            assertNull(read())
        }
    }

    @Test fun everyTeamHasItsLetterAndBothUniforms() {
        val base=JSONObject(File("src/main/assets/companion/NJ5J.json").readText())
        val images=base.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val names=(0 until images.length()).map { images.getJSONArray(it).getString(0) }.toSet()
        for (team in 0..11) {
            assertTrue("team$team" in names)
            for (part in listOf("shoe","sole","body","cap","left","right")) {
                assertTrue("$part.$team" in names)
                assertTrue("$part.${team+13}" in names)
            }
        }
        for (inning in 1..15) assertTrue("inning$inning" in names)
    }

    @Test fun packedSkyIsReadWholeOrNotAtAll() {
        fun rom(vararg bytes:Int)=ByteBuffer.wrap(ByteArray(bytes.size) { bytes[it].toByte() })
        // Two letters, four copied from two back, three of a kind, two zeros and five more.
        val packed=rom(0,0,0,13,0x82,65,66,0x08,2,0xa1,67,0xe0,0xff,3)
        packed.putInt(0,14)
        val out=InningLights.unpack(packed,0,14,16)
        assertEquals("ABABABCCC",String(ByteArray(9) { out.get(it) }))
        for (i in 9 until 16) assertEquals(0,out.get(i).toInt())
        assertThrows(IllegalArgumentException::class.java) { InningLights.unpack(packed,0,14,15) }
        assertThrows(IllegalArgumentException::class.java) { InningLights.unpack(packed,0,14,17) }
        assertThrows(IllegalArgumentException::class.java) { InningLights.unpack(packed,0,13,16) }
    }
}
