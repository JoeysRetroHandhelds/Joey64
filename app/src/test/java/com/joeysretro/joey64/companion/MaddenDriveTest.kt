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

    @Test fun everyTeamHasItsOwnPictures() {
        for ((code,teams) in listOf("NMDE" to 33,"NFLE" to 33,"N2ME" to 34,"N9ME" to 30,"N9MP" to 30)) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            assertFalse(code,spec.has("chunks"))
            val banks = spec.getJSONArray("banks")
            val pictures = (0 until banks.length()).map {
                banks.getJSONObject(it).getJSONArray("images").getJSONArray(0).getString(0)
            }.toSet()
            for (team in 0 until teams) {
                assertTrue("$code $team","name$team" in pictures)
                if (code=="NMDE" || code.startsWith("N9M")) assertTrue("$code $team","helmet$team" in pictures)
            }
            val names = listOf("teamA","teamB","quarter","seconds","down","yards","paused") +
                if (code=="N2ME") listOf("font") else emptyList()
            fun drive(home:Int, away:Int, quarter:Int) = PageRules.values(spec,names,
                intArrayOf(home,away,quarter,754,1,10,0,55807).copyOf(names.size),emptySet())
            for (quarter in 1..4) assertNotNull(code,drive(teams-1,0,quarter))
            // The host only takes values inside these limits.
            val fields = spec.getJSONObject("fields")
            for (team in listOf("teamA","teamB")) assertEquals(code,teams-1,fields.getJSONArray(team).getInt(3))
            assertEquals(code,4,fields.getJSONArray("quarter").getInt(3))
        }
    }

    @Test fun filesUnpackAcrossBlocks() {
        // Two literal runs, the second pushed into the next 256-byte block.
        val bits = StringBuilder()
        fun put(v:Int, n:Int) { for (i in n-1 downTo 0) bits.append((v shr i) and 1) }
        val first = ByteArray(127) { (it*7).toByte() }
        put(1,1); put(127,7); first.forEach { put(it.toInt() and 255,8) }
        put(1,1); put(100,7); repeat(100) { put(it,8) }
        put(1,1); put(0,7)
        while (bits.length < (256-5)*8) bits.append('0')
        put(1,1); put(3,7); put(9,8); put(8,8); put(7,8)
        val file = java.nio.ByteBuffer.allocate(400)
        file.put(3).putInt(256)
        val text = bits.toString()
        for (i in text.indices step 8) file.put(text.substring(i,minOf(i+8,text.length)).padEnd(8,'0').toInt(2).toByte())
        val out = MaddenBank.unpack(file,0,400,230)
        assertArrayEquals(first,out.copyOf(127))
        assertEquals(99,out[226].toInt())
        assertArrayEquals(byteArrayOf(9,8,7),out.copyOfRange(227,230))
    }
}
