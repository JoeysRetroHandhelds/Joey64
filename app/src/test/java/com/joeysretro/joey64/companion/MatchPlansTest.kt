package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MatchPlansTest {
    @Test fun everyFighterCanMeetEveryOther() {
        for (code in listOf("NBFE","NBFP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            assertFalse(spec.has("chunks"))
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val letters = (0 until images.length()).map { images.getJSONArray(it).getString(0) }.toSet()
            val names = listOf("psyclown","ssapo","zipperhead","minatek","purge","delta","bullzeye","sabotage","zipperhead")
            val rom = java.nio.ByteBuffer.allocate(0xa0000)
            val entries = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("entries")
            // The unnamed rest of the table keeps one letter, so a shifted row can't pass.
            for (id in 0..13) entries.getJSONArray(id.toString()).let { at ->
                val name = names.getOrElse(id) { "a".repeat(at.getInt(1)) }
                assertEquals(name.length, at.getInt(1))
                for (k in name.indices) rom.put(at.getInt(0)+k, name[k].code.toByte())
            }
            PageCaptions.prepare(rom, spec)
            val fields = spec.getJSONObject("fields").keys().asSequence().toList()
            fun page(vararg set: Pair<String,Int>): Map<String,Int>? {
                val live = mapOf("inMatch" to 1,"clock" to 42,"fighter0HP" to 25600,"fighter0Shield" to 0,
                    "fighter1HP" to 0,"fighter1Shield" to 25600) + set
                return PageRules.values(spec, fields, fields.map { live.getValue(it) }.toIntArray(), emptySet())
            }
            for (left in names.indices) for (right in names.indices) {
                val values = requireNotNull(page("fighter0ID" to left,"fighter1ID" to right))
                for ((side,id) in listOf(left,right).withIndex()) {
                    val name = requireNotNull(PageCaptions.value(spec,side,values))
                    assertEquals(names[id].uppercase(), name)
                    assertTrue(name.all { it.toString() in letters })
                }
            }
            assertNotNull(page("fighter0ID" to 6,"fighter1ID" to 3,"clock" to 0))
            // The host drops a reading outside its field's range: an unknown fighter, or the menus,
            // which keep the last fight's clock and fighters.
            val ranges = spec.getJSONObject("fields")
            for (side in 0..1) assertEquals(13, ranges.getJSONArray("fighter${side}ID").getInt(3))
            assertEquals(1, ranges.getJSONArray("inMatch").getInt(2))
            assertEquals(1, ranges.getJSONArray("inMatch").getInt(3))
        }
    }

    @Test fun eachFightNeedsItsOwnBankAndAFreshReading() {
        val spec = JSONObject(File("src/test/resources/match-plans.json").readText())
        val first = PagePlan.of(spec)
        val matches = MatchPlans(spec, first)
        val input = IntArray(first.names.size)
        fun pair(a: Int, b: Int) {
            input[first.names.indexOf("fighter0ID")] = a
            input[first.names.indexOf("fighter1ID")] = b
        }
        fun unchanged() = matches.ready(input) { error("Unexpected plan change") }
        pair(6, 0)
        assertTrue(unchanged())
        pair(5, 4)
        assertFalse(unchanged())
        pair(6, 4)
        assertFalse(matches.ready(input) { false })
        val art = spec.getJSONObject("matchArt")
        for ((a, b, palette) in listOf(Triple(6,4,0x34b3d0), Triple(5,0,0x364f10),
            Triple(7,0,0x36d390), Triple(6,0,0x359cb0))) {
            pair(a, b)
            var installed = false
            assertFalse(matches.ready(input) { rows ->
                installed = true
                val base = first.names.size
                assertEquals(palette, rows[(base + 4) * PagePlan.STRIDE])
                assertEquals(palette + 568, rows[(base + 5) * PagePlan.STRIDE])
                assertTrue((0 until 6).sumOf { rows[(base + it) * PagePlan.STRIDE + 2] } <= 96 * 1024)
                true
            })
            assertTrue(installed)
            assertTrue(unchanged())
            val verified = art.keys().asSequence().map { art.getJSONArray(it) }
                .single { it.getInt(0) == a && it.getInt(1) == b }
            spec.put("decodedTeams", verified)
            input[first.names.indexOf("clock")] = 42
            assertEquals(42, PageRules.values(spec, first.names, input, emptySet())?.get("clock"))
            pair(a, b xor 4)
            assertNull(PageRules.values(spec, first.names, input, emptySet()))
        }
    }
}
