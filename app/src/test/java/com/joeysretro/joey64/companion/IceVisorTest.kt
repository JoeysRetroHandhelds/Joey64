package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IceVisorTest {
    @Test fun roomChangesKeepTheMissionAndTheOriginalObjectiveLetters() {
        for (code in listOf("NARE","NARP","NARD")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val missions=spec.getJSONObject("visorMissions")
            val names=PagePlan.of(spec).names
            assertEquals(20,missions.length())
            assertEquals(45,names.count { it.startsWith("flag") })
            for (area in missions.keys()) {
                val entry=missions.getJSONArray(area)
                val n=entry.length()-1
                val stage=entry.getInt(0)
                for (mask in 0 until (1 shl n)) {
                    val row=mutableMapOf("area" to area.toInt()*100+99,"stage" to stage)
                    repeat(n) { row["flag"+entry.getInt(it+1)]=if ((mask shr it) and 1==1) 2 else 0 }
                    IceVisor.select(missions,row)
                    assertEquals(minOf(n,2),row["shown"])
                    val pending=(0 until n).filter { (mask shr it) and 1==0 }.take(2)
                    val slots=(0 until row.getValue("shown")).map { row.getValue("slot$it") }
                    assertTrue(slots.containsAll(pending))
                    slots.forEachIndexed { j,k ->
                        assertEquals(entry.getInt(k+1),row["goal$j"])
                    }
                    row["stage"]=stage%20+1
                    assertTrue(runCatching { IceVisor.select(missions,row) }.isFailure)
                }
            }
        }
    }
}
