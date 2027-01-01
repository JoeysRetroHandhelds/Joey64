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

    private fun row(tens:Int,ones:Int,a:Int,b:Int)=mapOf("tens" to tens,"ones" to ones,"fighterA" to a,"fighterB" to b)

    @Test fun bothWaysToFightHaveTheirPictures() {
        for(code in listOf("NFDE","NFDP","NHKJ")) {
            val art=pictures(code)
            for(n in (16..25)+(52..61)) assertTrue("$code digit$n","digit$n" in art)
            for(n in (0..19)-15) assertTrue("$code name$n","name$n" in art)
        }
    }

    @Test fun theClockAndBothFightersBelongTogether() {
        val art=pictures("NFDE")
        assertTrue(TempleFight.matches(row(21,25,2,4),art))
        assertTrue(TempleFight.matches(row(57,61,11,12),art))
        // The plan is loaded before its clock is.
        assertFalse(TempleFight.matches(row(0,0,9,12),art))
        // Fighters of one way with the other's clock, or one of each.
        assertFalse(TempleFight.matches(row(21,25,9,12),art))
        assertFalse(TempleFight.matches(row(57,61,2,4),art))
        assertFalse(TempleFight.matches(row(57,61,9,4),art))
        // No name of its own.
        assertFalse(TempleFight.matches(row(57,61,9,15),art))
    }
}
