package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GoalNetTest {
    @Test fun driveTimeHasEveryTeamsPlate() {
        for (code in listOf("N8ME", "N8MP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val fields = spec.getJSONObject("fields")
            val banks = spec.getJSONArray("banks")
            val plates = (0 until banks.length()).map { banks.getJSONObject(it).getJSONArray("images").getJSONArray(0).getString(0) }
            for (team in listOf("teamA", "teamB")) {
                assertEquals(1, fields.getJSONArray(team).getInt(2))
                for (id in 1..fields.getJSONArray(team).getInt(3)) assertTrue("name${id - 1}" in plates)
            }
        }
    }

    @Test fun flagsMustBelongToBothActiveTeams() {
        val spec = JSONObject(File("src/main/assets/companion/NWSE.json").readText())
        val names = spec.getJSONObject("fields").keys().asSequence().toList()
        val values = names.associateWith { spec.getJSONObject("fields").getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        assertNull(page())
        val banks = spec.getJSONObject("matchArt")
        assertEquals(5, banks.length())
        val size = spec.getJSONArray("chunks").length() / spec.getInt("artCopies")
        assertEquals(6, size)
        for (key in banks.keys().asSequence().toList()) {
            val pair = banks.getJSONArray(key)
            values["teamA"] = pair.getInt(0)
            values["teamB"] = pair.getInt(1)
            spec.put("decodedTeams", pair)
            assertNotNull(page())
            values["teamB"] = 40 + (pair.getInt(1) - 39) % 3
            assertNull(page())
            values["teamB"] = pair.getInt(1)
            values["teamA"] = (pair.getInt(0) + 1) % 3
            assertNull(page())
        }
        val data = byteArrayOf(1, 2, 3, 4)
        val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        banks.put(digest, JSONArray("[2,40]"))
        assertArrayEquals(data, PageArtwork.verifiedBank(spec, ByteArray(20) + data))
        assertEquals("[2,40]", spec.getJSONArray("decodedTeams").toString())
    }

    @Test fun everyTeamHasItsFlagAndTheMenusShowTheTitle() {
        for (code in listOf("NISE", "NISX", "NISY")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val fields = spec.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
            fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
            values["blue"] = 4
            values["red"] = 10
            values["match"] = 16
            values["side"] = 65027
            val banks = spec.getJSONArray("banks")
            val art = (0 until banks.length()).flatMap { i ->
                val images = banks.getJSONObject(i).getJSONArray("images")
                (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            }
            for ((a, b) in listOf(61 to 64, 0 to 105, 14 to 0)) {
                values["teamA"] = a
                values["teamB"] = b
                assertEquals(a, page()?.get("teamA"))
                assertEquals(b, page()?.get("teamB"))
            }
            for (team in 0..105) assertEquals(1, art.count { it == "flag$team" })
            values["teamA"] = 106
            assertNull(page())
            values["teamA"] = 1
            values["side"] = 0
            assertNull(page())
            values["side"] = 509
            assertNotNull(page())
            values["paused"] = 1
            assertEquals(PageRules.HELD, page())
            values["paused"] = 0
            values["match"] = 0
            assertEquals(1, page()?.get(PageRows.TITLE))
            values["match"] = 104
            assertNull(page())
        }
    }
}
