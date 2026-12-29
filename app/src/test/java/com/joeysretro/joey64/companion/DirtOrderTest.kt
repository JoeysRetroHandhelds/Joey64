package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DirtOrderTest {
    @Test fun raceReadsThreeFontLocationsWithTheSameNames() {
        val profile = JSONObject(File("src/main/assets/companion/NSXE.json").readText())
        val chunks = profile.getJSONArray("chunks")
        val copies = profile.getInt("artCopies")
        assertEquals(3,copies)
        assertEquals(33,chunks.length())
        val plan = PagePlan.of(profile)
        assertEquals(chunks.length(),plan.rows.size/PagePlan.STRIDE-plan.names.size)
        val starts = listOf(0x3741c0,0x379b00,0x381800)
        for (i in starts.indices) {
            val at = i*11
            assertEquals(starts[i],chunks.getJSONArray(at).getInt(0))
            for (n in 1..10) assertEquals(chunks.getJSONArray(n).toString(),chunks.getJSONArray(at+n).toString())
        }
    }

    @Test fun onlyAnEntireMatchingBankCanBeSelected() {
        val test = ByteArray(16) { (it+1).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(test).joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artCopies",3).put("artSha256",hash)
        for (i in 0..2) {
            val snapshot = ByteArray(test.size*3)
            test.copyInto(snapshot,i*test.size)
            assertArrayEquals(test,PageArtwork.verifiedBank(spec,snapshot))
            snapshot[(i+1)*test.size-1] = 0
            assertTrue(runCatching { PageArtwork.verifiedBank(spec,snapshot) }.isFailure)
        }
    }
}
