package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RazorClockTest {
    @Test fun onlyObservedRiderAddressesShowTheCountdown() {
        val spec = JSONObject(File("src/main/assets/companion/NFQE.json").readText())
        val names = listOf("ticks","phase","park")
        fun read(ticks:Int, address:Long) =
            PageRules.values(spec,names,intArrayOf(ticks,0,address.toInt()),emptySet())
        val bounds = spec.getJSONObject("fields").getJSONArray("park")
        assertEquals(0x802e9968L,bounds.getLong(2))
        assertEquals(0x802ee248L,bounds.getLong(3))
        assertEquals(93,read(383820,0x802e9968L)!!.getValue("ticks") ushr 12)
        assertEquals(110,read(451064,0x802ee248L)!!.getValue("ticks") ushr 12)
        assertEquals(110,read(450989,0x802ee248L)!!.getValue("ticks") ushr 12)
        assertNull(read(451064,0x802e996cL))
    }
}
