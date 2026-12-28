package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RosterWordsTest {
    private fun profile() = JSONObject("""{
        "fields":{"id0":["10",1,0,1],"rank0":["11",1,0,0]},
        "chunks":[[32,12]],"fixedRosterArt":true,"artSha256":"test",
        "residentWords":{"model0":"id0"},"rosterOffsets":[0,4],
        "page":[["word",0,0,10,"model0",2,["rank0",20,false]]]
    }""")

    @Test fun labelTracksCurrentIdAcrossRewind() {
        val spec = profile()
        PagePlan.of(spec)
        PageArtwork.words(spec,"residentWords","Red\u0000Blue-2\u0000".toByteArray())
        val row = spec.getJSONArray("page").getJSONArray(0)
        assertEquals("{model0}",row.getString(4))
        assertEquals("rank0",row.getJSONArray(6).getString(0))
        val label = spec.getJSONObject("compute").getJSONArray("model0")
        assertEquals("label",label.getString(0))
        assertEquals("id0",label.getString(1))
        val names = label.getJSONObject(2)
        assertEquals(listOf("RED","BLUE-2","RED"),listOf(0,1,0).map { names.getString(it.toString()) })
    }

    @Test fun rejectOutsideBankAndIdRange() {
        val spec = profile()
        assertThrows(IllegalArgumentException::class.java) {
            PageArtwork.words(spec,"residentWords","Red\u0000".toByteArray())
        }
        spec.getJSONObject("fields").getJSONArray("id0").put(3,2)
        assertThrows(IllegalArgumentException::class.java) { PagePlan.of(spec) }
    }

    @Test fun fixedIdsStillRequiredWithoutTable() {
        val spec = profile()
        spec.remove("rosterOffsets")
        spec.getJSONObject("residentWords").put("model0","0")
        assertThrows(IllegalArgumentException::class.java) { PagePlan.of(spec) }
        spec.getJSONObject("fields").getJSONArray("id0").put(3,0)
        PagePlan.of(spec)
        PageArtwork.words(spec,"residentWords","Red\u0000".toByteArray())
        assertEquals("RED",spec.getJSONArray("page").getJSONArray(0).getString(4))
    }
}
