package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DirtOrderTest {
    @Test fun everyRiderInTheListCanBeInAnyPlace() {
        for (code in listOf("NSXE","NSXP")) {
            val profile = JSONObject(File("src/main/assets/companion/$code.json").readText())
            assertFalse(profile.has("chunks"))
            val allowed = profile.getJSONObject("allowed")
            for (i in 1..9) {
                val ids = allowed.getJSONArray("id$i")
                assertEquals(profile.getJSONArray("riders").getInt(3),ids.length())
                assertEquals(allowed.getJSONArray("id1").toString(),ids.toString())
            }
        }
    }

    @Test fun aRiderThePlayerMadeKeepsTheTypedName() {
        fun name(text: String, id: Int): String {
            val bytes = text.toByteArray().copyOf(21)
            val values = mutableMapOf("id0" to id,"id1" to 3,"own" to bytes[0].toInt())
            for (i in 0..4) values["own$i"] = java.nio.ByteBuffer.wrap(bytes,1+4*i,4).int
            return DirtOrder.name(0,values,JSONObject("""{"19":"CRAIG","3":"LAROCCO"}"""))
        }
        assertEquals("CRAIG",name("Mike Craig{r188}#19",19))
        assertEquals("RIDER 1",name("Rider 1{r188}#19",19))
        assertEquals("RIDER 1",name("Rider 1{r188}#1",1))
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
