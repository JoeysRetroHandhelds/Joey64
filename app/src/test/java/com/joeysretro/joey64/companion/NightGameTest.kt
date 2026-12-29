package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NightGameTest {
    @Test fun scoreboardRequiresBothClubBadgesInTheVerifiedOrder() {
        val spec = JSONObject(File("src/main/assets/companion/NBEE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val clubs = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
        val games = setOf(0x12a298 to 0x12a268, 0x12a280 to 0x12a298,
            0x12a228 to 0x12a22c, 0x12a22c to 0x12a22c, 0x12a230 to 0x12a22c,
            0x12a234 to 0x12a248, 0x12a26c to 0x12a250)
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for (away in games.map { it.first } + 0x12a229) {
            for (home in games.map { it.second } + 0x12a230) {
                values["awayTeam"] = away
                values["homeTeam"] = home
                if ((away to home) in games) {
                    assertTrue("club$away" in clubs && "club$home" in clubs)
                    assertNotNull(page())
                } else assertNull(page())
            }
        }
    }
}
