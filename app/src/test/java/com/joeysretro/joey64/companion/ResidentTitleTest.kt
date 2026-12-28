package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ResidentTitleTest {
    @Test fun translucentSlateLayersPreserveEarlierInk() {
        val raw=ByteArray(24)
        raw[3]=-1
        raw[0]=-1
        raw[5]=-1
        raw[4]=-128
        val tiles=org.json.JSONArray()
        repeat(6) { tiles.put(org.json.JSONArray(listOf(4*it,1,1,0,0))) }
        val sum=java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        val spec=layout().put("layout","claySlate").put("format","RGBA32").put("artSha256",sum)
            .put("size",org.json.JSONArray("[320,244]")).put("tiles",tiles)
        assertEquals(0xff7f0080.toInt(),ResidentTitle(spec).pixels(raw)[0])
    }

    @Test fun eachStripHasItsOwnPalette() {
        val raw=ByteArray(32+8*512)
        val tiles=org.json.JSONArray()
        val palettes=org.json.JSONArray()
        repeat(8) { i ->
            tiles.put(org.json.JSONArray(listOf(i*4,2,2,i*2,0)))
            palettes.put(32+i*512)
            raw[35+i*512]=(i*8).toByte()
            raw[34+i*512]=1
        }
        val sum=java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        val spec=layout().put("layout","orbitScore").put("format","CI8").put("artSha256",sum)
            .put("size",org.json.JSONArray("[640,384]")).put("tiles",tiles).put("palettes",palettes)
        val title=ResidentTitle(spec)
        val pixels=title.pixels(raw)
        repeat(8) { i -> assertEquals(-0x1000000 or (((i*8) or (i shr 2)) shl 16),pixels[i*2]) }
        raw[35]=8
        assertTrue(runCatching { title.pixels(raw) }.isFailure)
        palettes.remove(7)
        assertTrue(runCatching { ResidentTitle(spec) }.isFailure)
    }

    @Test fun intensityRetainsBothNibblesWithoutRequestingAPalette() {
        val raw = byteArrayOf(0,1,127,-31)
        val sum = java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        val spec = layout().put("layout","genePods").put("format","I8").put("artSha256",sum)
        spec.getJSONArray("size").put(0,272).put(1,160)
        spec.getJSONArray("tiles").getJSONArray(0).put(1,2)
        val title = ResidentTitle(spec)
        assertEquals(PagePlan.STRIDE,title.requests.size)
        assertEquals(0xffe1e1e1.toInt(),title.pixels(raw)[272])
        assertTrue(runCatching { ResidentTitle(spec.put("format","CI8")) }.isFailure)
    }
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

    @Test fun cartridgeGameplayCanRequestOnlyTheTitleFromMemory() {
        val spec = JSONObject("""{"fields":{"x":["100",4,0,10]}}""")
        spec.put("logo",JSONObject().put("resident",layout()))
        val plan = PagePlan.of(spec)
        assertEquals(3*PagePlan.STRIDE,plan.rows.size)
        assertEquals(5,plan.rows[2*PagePlan.STRIDE+4])
        assertNotNull(plan.title)
    }
}
