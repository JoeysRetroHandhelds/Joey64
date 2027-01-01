package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class JinseiGameTest {
    @Test fun namedSeatsShowTheirOwnChangesOnlyOnTheBoard() {
        val spec = JSONObject(File("src/main/assets/companion/NJGJ.json").readText())
        val plan = PagePlan.of(spec)
        val row = mutableMapOf("board" to 0)
        for (i in 0..3) {
            row["seat$i"] = i
            row["name$i"] = if (i < 2) 0x82 else 0
            row["cash$i"] = 1000
            row["intellect$i"] = listOf(8,9,8,8)[i]
            row["strength$i"] = if (i == 0) 7 else 8
            row["sense$i"] = if (i < 2) 7 else 8
            row["morals$i"] = if (i == 1) 6 else 8
        }
        fun read() = PageRules.values(spec,plan.names,plan.names.map(row::getValue).toIntArray(),emptySet())
        assertNull(read())
        row["board"] = 1
        row["cash0"] = -2500
        assertEquals(-2500,requireNotNull(read())["cash0"])
        row["cash0"] = 1000
        assertEquals(2,JinseiGame.players(requireNotNull(read())))
        row["intellect0"] = 7
        row["morals0"] = 9
        row["intellect1"] = 10
        row["morals1"] = 8
        val updated = requireNotNull(read())
        assertEquals(10,updated["intellect1"])
        assertEquals(9,updated["morals0"])
        assertEquals(1000,updated["cash1"])
        row["name3"] = 0x82
        assertNull(read())
        row["name2"] = 0x83
        assertEquals(4,JinseiGame.players(requireNotNull(read())))
    }
}
