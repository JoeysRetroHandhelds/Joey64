package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PiecePreviewTest {
    @Test fun onlyTheSevenObservedShapeAndTilePairsPass() {
        val spec=JSONObject(File("src/debug/assets/companion/NT6J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("piecePreview",plan.title?.scene)
        val row=mutableMapOf("active" to 1,"kind" to 1,"score" to 40,"lines" to 1)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        listOf(6,0,2,5,4,1,3).forEachIndexed { shape,tile ->
            row["shape"]=shape
            for (color in 0..6) {
                row["color"]=color
                assertEquals(color==tile,read()!=null)
            }
        }
        row["paused"]=1
        assertEquals(PageRules.HELD,read())
        row["active"]=0
        assertNull(PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray()))
    }
}
