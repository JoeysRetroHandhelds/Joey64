package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GoalNetTest {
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
}
