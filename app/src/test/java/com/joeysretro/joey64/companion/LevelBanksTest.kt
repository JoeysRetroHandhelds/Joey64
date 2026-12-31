package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A cartridge that keeps the skies and rooms elsewhere names every one of them. */
class LevelBanksTest {
    private val keepers = File("src/main/assets/companion-editions").walk()
        .filter { it.extension == "json" }.map { JSONObject(it.readText()) }
        .filter { it.has("levelBanks") }.toList()
    private val editions = keepers.filter { it.optString("levelBackdrop") != "arena" }

    private fun JSONArray.at(i: Int) = getString(i).toInt(16)

    @Test fun everySkyAndRoomIsAWholeBank() {
        assertTrue(editions.isNotEmpty())
        for (edition in editions) {
            val banks = edition.getJSONObject("levelBanks")
            val skies = banks.getJSONObject("skies")
            assertEquals((listOf(4, 5) + (8..13) + 15 + 17 + 19 + (21..24) + 30 + 33 + 34 + 36).toSet(),
                skies.keys().asSequence().map { it.toInt() }.toSet())
            for (id in skies.keys()) skies.getJSONArray(id).let {
                assertTrue(id, it.at(0) in 1 until it.at(1) && it.at(1) - it.at(0) < 1 shl 20)
                // The visible strip is 140 of the picture's 248 rows.
                assertTrue(id, it.getInt(2) in 0..108)
            }
            val rooms = banks.getJSONObject("rooms")
            assertEquals(setOf("6", "7", "14"), rooms.keys().asSequence().toSet())
            for (id in rooms.keys()) rooms.getJSONArray(id).let {
                assertEquals(id, 6, it.length())
                assertTrue(id, it.at(0) < it.at(1) && it.at(1) < it.at(2) && it.at(3) < it.at(4))
                assertEquals(id, 5, it.getJSONArray(5).length())
            }
        }
    }

    @Test fun everyArenaIsAWholeBank() {
        val arenas = keepers.filter { it.optString("levelBackdrop") == "arena" }
        assertTrue(arenas.isNotEmpty())
        for (edition in arenas) {
            val banks = edition.getJSONObject("levelBanks")
            // The eight stages of the first game are always there.
            assertTrue(banks.keys().asSequence().toSet().containsAll((0..8).map { it.toString() }))
            for (id in banks.keys()) banks.getJSONArray(id).let {
                assertEquals(id, 2, it.length())
                assertTrue(id, it.at(0) > 0 && it.getInt(1) in 10..SmashStage.STAGE_BYTES)
            }
        }
    }
}
