package com.joeysretro.joey64.companion

import com.joeysretro.joey64.companion.FieldCase.Marker
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ObjectiveLabelTest {
    @Test fun ordersKeepTheirNumbersThroughTrainingCampaignAndSplitScreen() {
        val spec=JSONObject(File("src/main/assets/companion/N32E.json").readText())
        val plan=PagePlan.of(spec)
        val counts=spec.getJSONArray("orderCounts")
        assertEquals(26,counts.length())
        assertEquals(5,counts.getInt(0))
        assertEquals(43,(0 until counts.length()).sumOf { counts.getInt(it) })
        assertTrue("order4.7" in plan.names && "mx0" !in plan.names)
        assertEquals("@resident",plan.names.last())
        for (stage in 0 until counts.length()) {
            val n=counts.getInt(stage)
            assertEquals(stage>=18,n==0)
            val raw=mutableMapOf("stage" to stage,"objectives" to n,
                "player" to 0x80100000.toInt(),"actor" to 0x80100094.toInt())
            repeat(n) { raw["status$it"]=0 }
            repeat(n+1) { done ->
                val row=FieldOrders.select(spec,raw)
                assertEquals(minOf(2,n),row["shown"])
                if (done<n) {
                    assertEquals(done,row["slot0"])
                    raw["status$done"]=1
                }
            }
            assertTrue(runCatching { FieldOrders.select(spec,raw+("objectives" to n+1)) }.isFailure)
            assertTrue(runCatching { FieldOrders.select(spec,raw+("actor" to 0)) }.isFailure)
        }
    }

    @Test fun ordersFollowTheMissionAllocationAndSkipTranslations() {
        for (code in listOf("NAME","NAMP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val languages=spec.getInt("orderLanguages")
            val plan=PagePlan.of(spec)
            val maps=spec.getJSONArray("fieldMaps")
            assertEquals(24,maps.length())
            for (slot in 0..3) {
                val start=plan.names.indexOf("order$slot.0")*PagePlan.STRIDE
                assertEquals(plan.names.indexOf("objectives"),plan.rows[start+5])
                assertEquals((slot+1)*languages,plan.rows[start+6])
                assertEquals(52*slot*languages+4,plan.rows[start+9])
            }
            for (i in 0 until maps.length()) {
                val map=maps.getJSONArray(i)
                val count=map.getInt(2)
                val raw=mutableMapOf("stage" to i+1,"descriptor" to map.getLong(0).toInt(),
                    "player" to 0x80100000.toInt(),"actor" to 0x80100094.toInt(),
                    "objectives" to count*languages,"left" to 0,"top" to 71,
                    "originX" to 50f.toRawBits(),"originZ" to 100f.toRawBits(),
                    "scaleX" to .1f.toRawBits(),"scaleZ" to .1f.toRawBits(),
                    "x" to 410f.toRawBits(),"z" to (-450f).toRawBits())
                repeat(count) {
                    raw["status$it"]=if (it==0) 1 else 0
                    raw["mx$it"]=raw.getValue("x")
                    raw["mz$it"]=raw.getValue("z")
                }
                val row=FieldCase.project(spec,raw)
                assertEquals(620,row["playerX"])
                assertEquals(452,row["playerY"])
                assertEquals(minOf(2,count),row["shown"])
                if (count>1) assertEquals(1,row["slot0"])
                if (count>2) assertEquals(2,row["slot1"])
                assertTrue(runCatching { FieldCase.project(spec,raw+("descriptor" to 0)) }.isFailure)
                assertTrue(runCatching { FieldCase.project(spec,raw+("actor" to 0)) }.isFailure)
                assertTrue(runCatching { FieldCase.project(spec,raw+("objectives" to -1)) }.isFailure)
            }
        }
    }

    @Test fun tagsStayVisibleAtEdgesAndWhenObjectivesCoincide() {
        val locations = listOf(206f,278f,350f,620f,943f,1015f).flatMap { x ->
            listOf(39f,95f,103f,104f,450f,792f,793f,864f).map { Marker(x,it) }
        }
        fun distance(a: Marker,b: Marker) = hypot(a.x-b.x,a.y-b.y)
        for (a in locations) for (b in locations) for (p in locations) {
            val first = a.label(p,b)
            val second = b.label(p,a,first)
            assertTrue(distance(first,second) >= 88)
            for (tag in listOf(first,second)) {
                assertTrue(tag.x in 40f..1200f && tag.y in 40f..856f)
                assertTrue(distance(tag,p) >= 72)
                assertTrue(distance(tag,a) >= 60 && distance(tag,b) >= 60)
            }
        }
    }
}
