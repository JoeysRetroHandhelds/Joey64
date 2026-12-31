package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CourseStarsTest {
    private val page = JSONObject(File("src/main/assets/companion/NSME.json").readText())
    private fun coins(count: Int): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        CourseStars.coins(JSONArray("""["redCoins",620,912,58,70,false]"""), mapOf("redCoins" to count)) { key, x, y, _ ->
            assertEquals("redCoin", key)
            out.add(x to y)
        }
        return out
    }

    @Test fun oneCoinForEachCollectedUpToEight() {
        assertTrue(coins(0).isEmpty())
        assertEquals(listOf(375f to 912f), coins(1))
        for (count in 1..8) assertEquals(coins(8).take(count),coins(count))
        assertEquals(8, coins(8).size)
        assertEquals(8, coins(200).size)
        assertEquals(1240f, coins(8).first().first + coins(8).last().first)
    }

    @Test fun noStarNameOutsideTheMainCourses() {
        val row = JSONArray("""["starName",620,127,78,1130]""")
        val names = JSONObject().put("starNames", JSONObject().put("longest", 200.0))
        CourseStars.name(row, names, mapOf("level" to 17, "star" to 1), emptyMap()) { _, _, _, _ -> error("drawn") }
        CourseStars.name(row, JSONObject(), mapOf("level" to 9, "star" to 1), emptyMap()) { _, _, _, _ -> error("drawn") }
    }

    /** Coins stay away wherever the game's own counter does: every counter has one place with them and one without. */
    @Test fun countersFollowTheGamesCoinCounter() {
        for (list in listOf("page", "fallback")) {
            val rows = page.getJSONArray(list)
            val seen = HashMap<Int, ArrayList<String>>()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONArray(i)
                if (row.getString(0) != "counter") continue
                val rule = row.getJSONObject(row.length() - 1)
                assertEquals("coinsShown", rule.getString("when"))
                seen.getOrPut(rule.getJSONArray("in").getInt(0)) { ArrayList() }.add(row.getString(5))
            }
            assertEquals(listOf("lives", "coins", "stars"), seen[1])
            assertEquals(listOf("lives", "stars"), seen[0])
        }
    }
}
