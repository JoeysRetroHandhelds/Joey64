package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ResidentTitleTest {
    private fun layout() = JSONObject("""{
        "layout":"scroll","size":[218,160],"format":"RGBA16","flipEachY":true,
        "indicators":[[16,17],[20,23]],"tiles":[[32,1,2,0,0]],
        "artSha256":"0000000000000000000000000000000000000000000000000000000000000000"
    }""")

    @Test fun refusesBadSizeAddressAndDigest() {
        val bad = layout()
        val tile = bad.getJSONArray("tiles").getJSONArray(0)
        tile.put(1,Int.MAX_VALUE)
        assertTrue(runCatching { ResidentTitle(bad) }.isFailure)
        tile.put(1,1).put(0,0x800000)
        assertTrue(runCatching { ResidentTitle(bad) }.isFailure)
        tile.put(0,1)
        assertTrue(runCatching { ResidentTitle(bad) }.isFailure)
        val title = ResidentTitle(layout())
        assertTrue(runCatching { title.pixels(ByteArray(3)) }.isFailure)
        assertTrue(runCatching { title.pixels(ByteArray(4)) }.isFailure)
    }

    @Test fun readsOnlyVerifiedWordsAndFlipsEachTile() {
        val raw = byteArrayOf(1,-8,63,0)
        val sum = java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        val title = ResidentTitle(layout().put("artSha256",sum))
        val pixels = title.pixels(raw)
        assertEquals(0xfff80000.toInt(),pixels[0])
        assertEquals(0xff0000f8.toInt(),pixels[218])
        raw[1] = 0
        assertTrue(runCatching { title.pixels(raw) }.isFailure)
    }

    @Test fun cartridgePageTakesItsTitleFromMemory() {
        val spec = JSONObject("""{"fields":{"x":["100",4,0,10]}}""")
        assertEquals(PagePlan.STRIDE,PagePlan.of(spec).rows.size)
        spec.put("logo",JSONObject().put("resident",layout()))
        val plan = PagePlan.of(spec)
        assertEquals(listOf("x","@resident"),plan.names)
        assertEquals(3*PagePlan.STRIDE,plan.rows.size)
    }

    @Test fun invalidTitleLeavesGameplayIntact() {
        val spec = JSONObject("""{"fields":{"x":["100",4,0,10]},"chunks":[[512,8]]}""")
        val base = PagePlan.of(spec)
        val layout = layout()
        spec.put("logo",JSONObject().put("resident",layout))
        val extended = PagePlan.of(spec)
        assertEquals(base.names + "@resident",extended.names)
        assertEquals(4*PagePlan.STRIDE,extended.rows.size)
        layout.put("format","unknown")
        assertArrayEquals(base.rows,PagePlan.of(spec).rows)
    }
}
