package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MaddenDriveTest {
    @Test fun everyCandidateIncludesTheSameVerifiedLettering() {
        val bank = ByteArray(12) { it.toByte() }
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bank)
            .joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artCopies",3).put("artSharedTail",4).put("artSha256",hash)
        for (i in 0..2) {
            val snapshot = ByteArray(28)
            bank.copyInto(snapshot,i*8,0,8)
            bank.copyInto(snapshot,24,8)
            assertArrayEquals(bank,PageArtwork.verifiedBank(spec,snapshot))
            snapshot[27] = 0
            assertTrue(runCatching { PageArtwork.verifiedBank(spec,snapshot) }.isFailure)
        }
    }

    @Test fun helmetsMustMatchBothLiveTeams() {
        val spec = JSONObject(File("src/main/assets/companion/NMDE.json").readText())
        val matches = spec.getJSONObject("matchArt")
        assertEquals(23,spec.getJSONArray("chunks").length())
        assertEquals(3,spec.getInt("artCopies"))
        assertEquals("[3,13]",matches.getJSONArray(spec.getString("artSha256")).toString())
        val names = listOf("teamA","teamB","quarter","seconds","down","yards","paused")
        fun drive(home:Int, away:Int) =
            PageRules.values(spec,names,intArrayOf(home,away,1,291,1,10,0),emptySet())
        assertNull(drive(3,13))
        val pairs = matches.keys().asSequence().map { matches.getJSONArray(it) }.toList()
        assertEquals(setOf("[3,12]","[3,13]","[3,14]","[2,13]","[4,13]"),pairs.map { it.toString() }.toSet())
        for (pair in pairs) {
            spec.put("decodedTeams",pair)
            for (home in 2..4) for (away in 12..14)
                assertEquals(home==pair.getInt(0) && away==pair.getInt(1),drive(home,away)!=null)
        }
    }

    @Test fun scoreboardLogosFollowTheThreeVerifiedVisitors() {
        val spec = JSONObject(File("src/main/assets/companion/NFLE.json").readText())
        val matches = spec.getJSONObject("matchArt")
        val names = listOf("teamA","teamB","quarter","seconds","down","yards","paused")
        assertEquals(3,matches.length())
        assertEquals("[23,29]",matches.getJSONArray(spec.getString("artSha256")).toString())
        val seen = mutableSetOf<Int>()
        for (hash in matches.keys()) {
            val teams = matches.getJSONArray(hash)
            spec.put("decodedTeams",teams)
            seen.add(teams.getInt(1))
            for (visitor in 28..30) {
                val snapshot = intArrayOf(23,visitor,1,295,1,10,0)
                val live = PageRules.values(spec,names,snapshot,emptySet())
                assertEquals(visitor==teams.getInt(1),live!=null)
            }
        }
        assertEquals(setOf(28,29,30),seen)
    }
}
