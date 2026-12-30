package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TowerClockTest {
    private val spec=JSONObject(File("src/main/assets/companion/NZSE.json").readText())
    private val names=PagePlan.of(spec).names
    private fun play(day:Int,vararg updates:Pair<String,Int>):Map<String,Int>? {
        val state=mapOf("day" to day,"hud" to 50,"form" to 4,"scene" to 101,"capacity" to 48,
            "health" to 48,"magic" to 48,"time" to 0x3fd2,"night" to 1)+updates
        val snapshot=names.map { state[it] ?: if (it.startsWith("slot") || it.startsWith("mask")) 255 else 0 }
        return PageRules.values(spec,names,snapshot.toIntArray(),emptySet())
    }

    @Test fun acceptsOpeningAndThreeDaysOnly() {
        for (day in 0..3) assertEquals(day,play(day)?.get("day"))
        assertNull(play(-1))
        assertNull(play(4))
        assertEquals(1,play(0,"mode" to 1)?.get(PageRows.TITLE))
        assertNull(play(0,"film" to 0xfffd))
        assertEquals(PageRules.HELD,play(0,"paused" to 6))
    }

    @Test fun japaneseOpeningUsesPlaceImagesWithoutCaptions() {
        val japanese=JSONObject(File("src/main/assets/companion/NZSJ.json").readText())
        assertNull(TowerClock.place(japanese,play(0)!!))
    }

    @Test fun openingChecksHeartsAndWallet() {
        assertNull(play(0,"health" to 49))
        assertNull(play(0,"capacity" to 51))
        assertNull(play(0,"rupees" to 1000))
        assertNotNull(play(0,"health" to 44,"rupees" to 9))
        assertNotNull(play(1,"capacity" to 0))
    }

    @Test fun magicDependsOnAcquisition() {
        assertEquals(0,TowerClock.magicLimit(play(0)!!))
        assertEquals(48,TowerClock.magicLimit(play(0,"hasMagic" to 1)!!))
        assertNull(play(0,"hasMagic" to 1,"magic" to 49))
        assertEquals(96,TowerClock.magicLimit(play(0,"hasMagic" to 1,"doubleMagic" to 1,"magic" to 96)!!))
    }
}
