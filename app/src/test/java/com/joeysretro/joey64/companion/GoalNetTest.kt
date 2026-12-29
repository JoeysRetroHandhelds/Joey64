package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GoalNetTest {
    @Test fun driveTimeRequiresTheVerifiedAwayAndHomeNamesInOrder() {
        val spec = JSONObject(File("src/main/assets/companion/N8ME.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun visible() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet()) != null
        val banks = spec.getJSONObject("matchArt")
        assertEquals("[11,12]", banks.getJSONArray(spec.getString("artSha256")).toString())
        assertEquals(7, banks.length())
        values.putAll(mapOf("seconds" to 288, "down" to -1, "yards" to -958))
        assertFalse(visible())
        for (hash in banks.keys()) {
            val pair = banks.getJSONArray(hash)
            spec.put("decodedTeams", pair)
            for (away in 9..13) for (home in 11..12) {
                values["teamA"] = away
                values["teamB"] = home
                assertEquals(away == pair.getInt(0) && home == pair.getInt(1), visible())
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

    @Test fun preseasonUsesTheSameKitAndFreezesAtPause() {
        val spec = JSONObject(File("src/main/assets/companion/NISE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for ((blue, red) in listOf(20 to 10, 3 to 11, 5 to 11, 9 to 12)) {
            values["blue"] = blue
            values["red"] = red
            assertEquals(blue, page()?.get("blue"))
            assertEquals(red, page()?.get("red"))
        }
        values["paused"] = 1
        assertEquals(PageRules.HELD, page())
        values["paused"] = 0
        values["format"] = 135
        assertNotNull(page())
        values["format"] = 1
        assertNull(page())
        values["format"] = 0
        values["kit"] = 0
        assertNull(page())
    }
}
