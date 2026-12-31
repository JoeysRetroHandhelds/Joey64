package com.joeysretro.joey64.companion

import java.io.File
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

    @Test fun everyWorldCupTeamHasItsFlagInEveryCopy() {
        for (code in listOf("NWSE", "NWSP", "NWSJ")) {
            val catalog = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val copies = catalog.optJSONObject("copies")?.keys()?.asSequence()?.toList().orEmpty()
            for (sum in copies + catalog.getString("sha256")) {
                val spec = requireNotNull(PageCopies.select(catalog, sum))
                val fields = spec.getJSONObject("fields")
                val names = fields.keys().asSequence().toList()
                val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
                fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
                val banks = spec.getJSONArray("banks")
                val art = (0 until banks.length()).flatMap { i ->
                    val images = banks.getJSONObject(i).getJSONArray("images")
                    (0 until images.length()).map { images.getJSONArray(it).getString(0) }
                }
                for (team in 0..57) assertEquals(1, art.count { it == "flag$team" })
                for (digit in 0..9) assertTrue("$digit" in art)
                values["blue"] = 6
                values["red"] = 22
                values["match"] = 65536
                values["play"] = 32794
                for (side in listOf(509, 65027)) for ((a, b) in listOf(0 to 40, 57 to 0, 28 to 45)) {
                    values["side"] = side
                    values["teamA"] = a
                    values["teamB"] = b
                    assertEquals(a, page()?.get("teamA"))
                    assertEquals(b, page()?.get("teamB"))
                }
                values["side"] = 0
                assertNull(page())
                values["side"] = 509
                values["blue"] = 0
                assertNull(page())
                // A pause and half time keep the page, only the menus bring the title back.
                values["match"] = 0
                assertEquals(PageRules.HELD, page())
                values["play"] = 0
                assertEquals(1, page()?.get(PageRows.TITLE))
            }
        }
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
