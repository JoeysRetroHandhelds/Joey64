package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StadiumPartyTest {
    @Test fun decodesPointersAndRejectsUnknownPairs() {
        val data = ByteBuffer.allocate(0xc20)
        data.put(0,1).putInt(4,Int.MIN_VALUE+16).putShort(0xc10,0xa5a2.toShort())
        val spec = JSONObject("""{"kana":{"a5a2":80},"captions":[{"partyNames":[4,12,1]}]}""")
        PageCaptions.prepare(data,spec)
        val table = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("decoded")
        assertEquals(80,table.getString("1").single().code)
        data.putShort(0xc10,0)
        assertTrue(runCatching { PageCaptions.prepare(data,spec) }.isFailure)
        data.putShort(0xc10,0x1234)
        assertTrue(runCatching { PageCaptions.prepare(data,spec) }.isFailure)
    }

    @Test fun followsTheActiveMemberAndChecksTheBench() {
        val file = listOf("debug","main").map { File("src/$it/assets/companion/CPSJ.json") }.single { it.exists() }
        val spec = JSONObject(file.readText())
        val plan = PagePlan.of(spec)
        val fields = spec.getJSONObject("fields")
        val row = plan.names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        val art = (0..5).map { "font$it" }.toSet() + "storm"
        fun read() = PageRules.values(spec,plan.names,plan.names.map(row::getValue).toIntArray(),art)
        assertNotNull(read())
        row["active"] = Int.MIN_VALUE+0xaeaa0
        row["species5"] = 15
        assertNull(read())
        row["current"] = 15
        assertNotNull(read())
        row["hp0"] = 2
        assertNull(read())
    }
}
