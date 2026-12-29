package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SilkCourtTest {
    @Test fun captionsFollowBothFighterSlotsAcrossMatchChanges() {
        val spec = JSONObject(File("src/main/assets/companion/NMKE.json").readText())
        val plan = PagePlan.of(spec)
        val chunks = spec.getJSONArray("chunks")
        val bytes = ByteArray((0 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) })
        val tables = spec.getJSONArray("captions")
        val entries = tables.getJSONObject(0).getJSONObject("entries")
        val ids = (0..27).map { it.toString() }.toSet()
        for (slot in 0..1) {
            val table = tables.getJSONObject(slot)
            val field = table.getString("field")
            assertEquals(if (slot==0) "leftID" else "rightID", field)
            assertTrue(field in plan.names)
            assertEquals(ids,table.getJSONObject("entries").keys().asSequence().toSet())
        }
        for (id in ids) {
            val entry = entries.getJSONArray(id)
            val start = entry.getInt(0)
            bytes.fill((65+id.toInt()%26).toByte(),start,start+entry.getInt(1))
        }
        PageCaptions.prepare(ByteBuffer.wrap(bytes),spec)
        for ((left,right) in listOf(23 to 18,23 to 20,18 to 16,23 to 18)) {
            val values = mapOf("leftID" to left, "rightID" to right)
            assertEquals(65+left,PageCaptions.value(spec,0,values)!!.first().code)
            assertEquals(65+right,PageCaptions.value(spec,1,values)!!.first().code)
        }
        assertNull(PageCaptions.value(spec,0,mapOf("leftID" to 28)))
    }
}
