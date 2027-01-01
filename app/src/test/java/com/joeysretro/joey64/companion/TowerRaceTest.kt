package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TowerRaceTest {
    private fun spec(code: String) = JSONObject(File("src/main/assets/companion/$code.json").readText())

    @Test fun everyRacerAndLapHasItsPicture() {
        for (code in listOf("NWBE", "NWBJ", "NWBP")) {
            val spec = spec(code)
            assertFalse(code, spec.has("chunks"))
            val banks = spec.getJSONArray("banks")
            val names = (0 until banks.length()).flatMap { i ->
                val images = banks.getJSONObject(i).getJSONArray("images")
                (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            }
            val fields = spec.getJSONObject("fields")
            for (i in 0..3) {
                assertTrue("frame$i" in names)
                val who = fields.getJSONArray("who$i")
                for (n in who.getInt(2)..who.getInt(3)) assertTrue("$code ball$n", "ball$n" in names)
            }
            assertTrue("L" in names)
            val laps = fields.getJSONArray("laps")
            for (n in laps.getInt(2)..laps.getInt(3)) assertTrue("$code n$n", "n$n" in names)
        }
    }

    @Test fun aFinishedRacerKeepsTheLastLap() {
        assertEquals(1, TowerRace.lap(1, 3))
        assertEquals(3, TowerRace.lap(3, 3))
        assertEquals(3, TowerRace.lap(0x10, 3))
        assertEquals(2, TowerRace.lap(0x14, 2))
    }

    // Each record carries its own seat, so memory reused after a race can't pass for four racers.
    @Test fun eachRecordMustNameItsSeat() {
        for (code in listOf("NWBE", "NWBJ", "NWBP")) {
            val fields = spec(code).getJSONObject("fields")
            for (i in 0..3) {
                val seat = fields.getJSONArray("seat$i")
                val lap = fields.getJSONArray("lap$i")
                assertEquals(i, seat.getInt(2))
                assertEquals(i, seat.getInt(3))
                assertEquals(seat.getString(0), lap.getString(0))
                assertEquals(seat.getString(0), fields.getJSONArray("who$i").getString(0))
            }
        }
    }
}
