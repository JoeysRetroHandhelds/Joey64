package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BlastBoardTest {
    @Test fun boardTracksTheActiveGridAndOnlyAnIgnitedFuse() {
        for (code in listOf("NCBE","NCBP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            val index = plan.names.indexOf("board")*PagePlan.STRIDE
            assertEquals(6,plan.rows[index+4])
            assertEquals(plan.names.indexOf("cells")+1,plan.rows[index+6])
            assertEquals(504,plan.rows[index+7])
            val offset = if (code=="NCBP") -32 else 0
            val raw = IntArray(plan.names.size+1282)
            fun set(key: String, n: Int) { raw[plan.names.indexOf(key)] = n }
            fun page() = PageRules.values(spec,plan.names,raw,emptySet())
            set("level",60)
            set("cells",2)
            set("columns",12)
            set("rows",10)
            set("ticks",90)
            val start = plan.names.size+1
            raw[start]=0x03090000
            raw[start+1]=4 shl 16
            raw[start+6]=0x08020000
            raw[start+7]=39 shl 16
            assertEquals(0,page()?.get("fuse"))
            assertEquals(9,page()?.get("top"))
            assertEquals(8,page()?.get("right"))
            set("tail",0x80018ee4.toInt()+offset)
            assertEquals(90,page()?.get("fuse"))
            set("multi",1)
            assertNull(page())
            for (level in 80..124) {
                set("level",level)
                assertNotNull(page())
            }
            raw[start]=0x030a0000
            assertNull(page())
        }
    }
}
