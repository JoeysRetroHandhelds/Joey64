package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SportsPageTest {
    private fun profile(code: String) =
        JSONObject(File("src/main/assets/companion/$code.json").readText())

    private fun read(spec: JSONObject, vararg changes: Pair<String,Int>, pictures: Set<String> = emptySet()): Map<String,Int>? {
        val fields = spec.getJSONObject("fields")
        val keys = fields.keys().asSequence().toList()
        val values = keys.associateWith { fields.getJSONArray(it).getInt(2) } + changes
        return PageRules.values(spec,keys,keys.map { values.getValue(it) }.toIntArray(),pictures)
    }

    @Test fun baseballKeepsTheLastLineScoreDuringPause() {
        val spec = profile("N3PE")
        val live = read(spec,"visitorRuns" to 5,"homeRuns" to 2,"inning" to 6,"outs" to 2)!!
        assertEquals(listOf(5,2,6,2),listOf("visitorRuns","homeRuns","inning","outs").map { live[it] })
        assertEquals(PageRules.HELD,read(spec,"paused" to 1))
    }

    @Test fun soccerAcceptsOnlyDigitsOrTheTerminatorInTheSecondPosition() {
        val spec = profile("N8WE")
        assertNull(read(spec,"homeFirst" to 49,"homeNext" to 0))
        fun soccer(vararg changes: Pair<String,Int>) = read(spec,
            "homeA" to 36403, "homeB" to 34952, "homeC" to 31675,
            "awayA" to 35140, "awayB" to 17476, "awayC" to 17476,
            *changes, pictures = setOf("flag36098470", "flag34328772"))
        for (side in listOf("home","away")) {
            for (byte in 0..57) {
                val row = soccer(side+"First" to 49,side+"Next" to byte)
                if (byte==0 || byte in 48..57) assertNotNull(row) else assertNull(row)
            }
        }
        assertEquals(PageRules.HELD,soccer("paused" to 1))
        assertEquals(2,soccer("half" to 2,"seconds" to 2707)?.get("half"))
    }

    @Test fun bothShieldsCheckTheirOwnHeaderAndPixelsRelativeToTheLoadedAddress() {
        val fields = profile("N8WE").getJSONObject("fields")
        for ((side,base) in listOf("home" to "104f8c","away" to "104fe8")) {
            for ((suffix,offset) in "0123ABC".toList().zip(listOf(0,2,4,6,16,1946,1040))) {
                val field = fields.getJSONArray(side+suffix)
                assertEquals(base,field.getString(0))
                assertEquals("ptr",field.getJSONArray(4).getString(0))
                assertEquals(offset,field.getJSONArray(4).getInt(1))
            }
        }
    }

    @Test fun courtPauseNeedsAnInitializedClock() {
        val spec = profile("NB2E")
        assertEquals(PageRules.HELD,read(spec,"paused" to 1,"gameLength" to 3600))
        assertEquals(0,read(spec,"paused" to 1,"gameLength" to 0)?.get("gameLength"))
    }

    @Test fun broadcastCarriesBothScoresAcrossTheQuarterBreak() {
        val spec = profile("NSOE")
        val ended = read(spec,"running" to 2,"phase" to 3,"rightPoints0" to 14)
        assertEquals(14,ended?.get("rightScore"))
        val live = read(spec,"running" to 2,"period" to 1,"rightPoints0" to 14,
            "rightPoints1" to 2,"leftPoints1" to 3)
        assertEquals(16,live?.get("rightScore"))
        assertEquals(3,live?.get("leftScore"))
        assertEquals(PageRules.HELD,read(spec,"running" to 0))
    }

    @Test fun breakawayAcceptsOvertimeAndHoldsOnPause() {
        for (code in listOf("NHLE","NH9E")) {
            val spec = profile(code)
            val live = read(spec,"period" to 4,"seconds" to 0,"awayScore" to 6,"homeScore" to 3)!!
            assertEquals(6,live["awayScore"])
            assertEquals(3,live["homeScore"])
            assertEquals(1,spec.getJSONObject("fields").getJSONArray("period").getInt(2))
            assertEquals(1200,spec.getJSONObject("fields").getJSONArray("seconds").getInt(3))
            assertEquals(PageRules.HELD,read(spec,"paused" to 1))
        }
    }

    @Test fun footballIncludesPreviousQuartersAndOvertime() {
        for (code in listOf("NQ8E","NQ9E","NQBE","NQCE")) {
            val spec = profile(code)
            val live = read(spec,"quarter" to 5,"awayPoints0" to 7,"homePoints1" to 3,
                "homePoints2" to 4,"homePoints4" to 3,"seconds" to 0,"down" to 4,"yards" to 0)!!
            assertEquals(7,live["awayScore"])
            assertEquals(10,live["homeScore"])
            assertEquals(PageRules.HELD,read(spec,"paused" to 1))
            assertNull(read(spec,"homePoints0" to 99,"homePoints1" to 99,"homePoints2" to 99))
            for (side in listOf("home","away")) {
                val fields = spec.getJSONObject("fields")
                val base = fields.getJSONArray(side+"Points0").getString(0)
                for (i in 0..4) {
                    val part = fields.getJSONArray(side+"Points"+i)
                    assertEquals(base,part.getString(0))
                    assertEquals("ptr",part.getJSONArray(4).getString(0))
                    assertEquals(i*2,part.getJSONArray(4).getInt(1))
                }
            }
        }
    }

    @Test fun footballFieldVariantsRequireAnObservedSignature() {
        val spec = profile("NQCE")
        assertNotNull(read(spec,"ground" to 0x0400ffff))
        assertNull(read(spec,"ground" to 0x0310ffff))
    }

    @Test fun hockeyPauseUsesItsOwnMatchSignal() {
        for (code in listOf("NHOE","N9HE")) {
            val spec = profile(code)
            assertEquals(PageRules.HELD,read(spec,"paused" to 1))
            val row = read(spec,"homeScore" to 3,"awayScore" to 6,"period" to 1)!!
            assertEquals(6,row["awayScore"])
            assertEquals(3,row["homeScore"])
        }
    }

    @Test fun classicCourtKeepsTheTeamsAndUsesTheDisplayedClock() {
        val spec = profile("NBAE")
        val pair = 16*256+17
        val row = read(spec,"home" to 16,"away" to 17,"pair" to pair,"copy1" to pair,
            "copy2" to pair,"minutes" to 2,"seconds" to 30,"homeScore" to 3,"awayScore" to 0)!!
        assertEquals(listOf(3,0,2,30),listOf("homeScore","awayScore","minutes","seconds").map { row[it] })
        assertEquals(0,read(spec,"minutes" to 0,"seconds" to 0)?.get("seconds"))
        assertEquals(PageRules.HELD,read(spec,"paused" to 1))
    }

    @Test fun sportsPlansIncludeEveryLiveField() {
        val games = "N3PE N8WE NBAE NB2E NSOE NHLE NH9E N9HE NHOE NQ8E NQ9E NQBE NQCE"
        for (code in games.split(' ')) {
            val spec = profile(code)
            val plan = PagePlan.of(spec)
            assertEquals(code,spec.getJSONObject("fields").length(),plan.names.size)
        }
    }
}
