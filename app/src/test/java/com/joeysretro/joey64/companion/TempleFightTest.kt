package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TempleFightTest {
    private fun pictures(code:String):Set<String> {
        val banks=JSONObject(File("src/main/assets/companion/$code.json").readText()).getJSONArray("banks")
        return (0 until banks.length()).flatMap { i ->
            val images=banks.getJSONObject(i).getJSONArray("images")
            (0 until images.length()).map { images.getJSONArray(it).getString(0) }
        }.toSet()
    }

    private fun row(tens:Int,ones:Int,smallA:Int,smallB:Int,wideA:Int,wideB:Int)=mapOf("tens" to tens,"ones" to ones,
        "smallA" to smallA,"smallB" to smallB,"wideA" to wideA,"wideB" to wideB)

    @Test fun bothWaysToFightHaveTheirPictures() {
        for(code in listOf("NFDE","NFDP","NHKJ")) {
            val art=pictures(code)
            for(n in (16..25)+(52..61)) assertTrue("$code digit$n","digit$n" in art)
            for(n in (0..19)-15) assertTrue("$code name$n","name$n" in art)
        }
    }

    @Test fun theClockAndBothNamesBelongTogether() {
        val art=pictures("NFDE")
        assertTrue(TempleFight.matches(row(21,25,193,249,155,153),art))
        assertTrue(TempleFight.matches(row(57,61,187,186,65535,65535),art))
        // A name of three pictures ends where the others do.
        assertTrue(TempleFight.matches(row(57,61,179,162,65535,65535),art))
        // The plan is loaded before its clock and names are.
        assertFalse(TempleFight.matches(row(0,0,97,114,0,0),art))
        assertFalse(TempleFight.matches(row(57,61,97,114,0,0),art))
        // One way's names with the other's clock.
        assertFalse(TempleFight.matches(row(21,25,187,186,65535,65535),art))
        assertFalse(TempleFight.matches(row(57,61,193,249,155,153),art))
        assertFalse(TempleFight.matches(row(21,57,187,186,155,153),art))
    }
}
