package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KiwameTableTest {
    @Test fun handAndDrawAcrossRevisions() {
        val base=JSONObject(File("src/main/assets/companion/NKMJ.json").readText())
        val revision=PageCopies.select(base,base.getJSONObject("copies").keys().next())!!
        for ((spec,address,hand) in listOf(
            Triple(base,"274620",listOf(6,7,7,22,25,36,38,38,39,41,50,53,53,21)),
            Triple(revision,"276ae0",listOf(1,3,5,5,8,18,21,22,33,34,35,40,52,51))
        )) {
            val plan=PagePlan.of(spec)
            assertEquals("kiwameTable",plan.title?.scene)
            assertEquals(address,spec.getJSONObject("fields").getJSONArray("tile0").getString(0))
            val values=mutableMapOf("cursor" to 13,"turn" to 14,"table" to 65535)
            hand.forEachIndexed { i,tile -> values["tile$i"]=tile }
            fun read()=PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),setOf("faces0","faces1","faces2"))
            assertEquals(hand.last(),read()!!["tile13"])
            values.putAll(mapOf("cursor" to 0,"turn" to 0,"tile13" to 0))
            assertEquals(0,read()!!["tile13"])
            values["tile0"]=16
            assertNull(read())
        }
    }

    @Test fun tileFacesMatchSuitBoundaries() {
        assertEquals(listOf(28,36,0,8,14,22,42,46,48,-1),
            listOf(1,9,17,25,33,41,49,53,55,0).map(KiwameTable::face))
    }

    @Test fun anyKnownOpponentsInAnySeat() {
        fun sum(b:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        val people=(1..3).map { n -> ByteArray(8) { (n*16+it).toByte() } }
        val head=byteArrayOf(1,2,3,4)
        val tail=byteArrayOf(5,6,7,8)
        val spec=JSONObject("""{"artParts":[[4,8],[16,8]]}""").put("artSha256",sum(head+tail+tail))
            .put("artKnown",org.json.JSONArray(people.take(2).map(::sum)))
        fun seated(a:ByteArray,b:ByteArray)=head+a+tail+b+tail
        for (a in people.take(2)) for (b in people.take(2)) {
            val snapshot=seated(a,b)
            assertSame(snapshot,PageArtwork.verifiedBank(spec,snapshot))
        }
        for (bad in listOf(seated(people[0],people[2]),seated(people[0],people[1]).also { it[12]=0 },
            seated(people[0],people[1]).also { it[24]=0 }))
            assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec,bad) }
    }

    @Test fun threeSeatsAreCheckedOnTheirOwn() {
        val spec=JSONObject(File("src/main/assets/companion/NKMJ.json").readText())
        assertEquals("[[56864,13312],[70176,13312],[83488,13312]]",spec.getJSONArray("artParts").toString())
        assertEquals(80,spec.getJSONArray("artKnown").length())
    }
}
