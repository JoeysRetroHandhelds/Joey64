package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONArray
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
                "half" to 0,"pause" to 0,"length" to 9,"board" to 1704394751,"uniform" to 53459)
            if (code=="NJ5J" || code=="NP4J") {
                row["home"]=6
                row["away"]=11
            }
            fun read()=PageRules.values(spec,plan.names,plan.names.map{row[it]?:0}.toIntArray(),emptySet())
            assertEquals(2,read()?.get("strikes"))
            row["pause"]=1
            assertEquals(PageRules.HELD,read())
            row["pause"]=0
            row["half"]=1
            for(key in listOf("strikes","balls","outs")) row[key]=0
            assertEquals(0,read()?.get("outs"))
            row["half"]=0
            row["balls"]=4
            assertNull(read())
        }
    }

    @Test fun everyTeamHasItsLetterAndBothUniforms() {
        for ((code,parts) in mapOf("NJ5J" to listOf("shoe","sole","body","cap","left","right"),
            "NP4J" to listOf("shoe","sole","body","helmet","brim","bat"))) {
            val base=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val bank=if (code=="NJ5J") base.getJSONArray("banks") else base.getJSONObject("cartridge").getJSONArray("banks")
            val images=bank.getJSONObject(0).getJSONArray("images")
            val names=(0 until images.length()).map { images.getJSONArray(it).getString(0) }.toSet()
            for (team in 0..11) {
                assertTrue("team$team" in names)
                for (part in parts) {
                    assertTrue("$part.$team" in names)
                    assertTrue("$part.${team+13}" in names)
                }
            }
            val first=base.getJSONObject("fields").getJSONArray("inning").getInt(2)
            for (inning in first..first+14) assertTrue("inning$inning" in names)
        }
    }

    @Test fun packedFilesAreJoinedInOrder() {
        val rom=ByteBuffer.wrap(byteArrayOf(0,0,0,7,0x82.toByte(),65,66,0,0,0,6,0x81.toByte(),67))
        fun joined(vararg files:List<Int>)=JSONObject().put("files",JSONArray(files.map { JSONArray(it) }))
        val out=InningLights.unpack(rom,joined(listOf(7,6,1),listOf(0,7,2)))
        assertEquals("CAB",String(ByteArray(out.remaining()) { out.get(it) }))
        assertThrows(IllegalArgumentException::class.java) { InningLights.unpack(rom,joined(listOf(7,6,2))) }
        assertThrows(IllegalArgumentException::class.java) { InningLights.unpack(rom,joined()) }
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
