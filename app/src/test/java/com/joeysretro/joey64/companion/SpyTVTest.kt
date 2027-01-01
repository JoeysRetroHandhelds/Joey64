package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpyTVTest {
    @Test fun eachChannelUsesItsOwnBonusAndTarget() {
        for (code in listOf("NX3E","NX3P","NX3X")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            assertEquals(27,spec.getJSONArray("channelOffsets").length())
            for (scene in 0..26) {
                val limit = when (scene) {
                    in 0..10, in 16..19 -> 3
                    23 -> 1
                    else -> 0
                }
                val raw = mapOf("scene" to scene, "previous" to 29, "demo" to 0,
                    "remoteLimit" to limit, "remote0" to (1 shl limit)-1,
                    "special" to (1 shl scene), "paw0" to 1023, "coin0" to 7)
                val full = SpyTV.collection(raw)
                assertEquals(limit+1,full["remotes"])
                assertEquals(limit+1,full["remoteMax"])
                assertEquals(10,full["paws"])
                assertEquals(3,full["coins"])
                assertEquals(limit,SpyTV.collection(raw+("special" to (1 shl ((scene+1)%27))))["remotes"])
                for (bad in listOf("previous" to 27,"demo" to 1,"remote0" to 255)) {
                    val values = plan.names.map { (raw+bad).getValue(it) }.toIntArray()
                    assertNull(PageRules.values(spec,plan.names,values,emptySet()))
                    assertNull(PageRules.signal(spec,plan.names,values))
                }
            }
        }
    }
}
