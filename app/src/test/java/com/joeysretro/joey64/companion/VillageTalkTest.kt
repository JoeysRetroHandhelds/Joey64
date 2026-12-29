package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VillageTalkTest {
    private fun sample(vararg script:Int):MutableMap<String,Int> {
        val row=mutableMapOf("start" to 42,"end" to 42+script.size,"options" to 0)
        repeat(6) { row["speaker$it"]=if(it==0) 0 else 32 }
        script.forEachIndexed { i,b -> row["byte$i"]=b }
        return row
    }

    @Test fun windowFollowsStartAndStopsBeforeUnrevealedText() {
        val file=listOf("debug","main").map { File("src/$it/assets/companion/NAFJ.json") }.single { it.exists() }
        val plan=PagePlan.of(JSONObject(file.readText()))
        val row=plan.names.indexOf("byte95")*PagePlan.STRIDE
        assertEquals(0x14205f,plan.rows[row])
        assertEquals(plan.names.indexOf("start"),plan.rows[row+5])
        assertEquals(1,plan.rows[row+7])
        val script=sample(0x7f,9,0,0,40,0x7f,3,5,0,0xcd,7,8)
        script["end"]=53
        val msg=requireNotNull(VillageTalk.message(script))
        assertEquals(listOf(0),msg.speaker)
        assertEquals(listOf(listOf(0),listOf(7)),msg.lines)
        script["end"]=42
        assertNull(VillageTalk.message(script))
        assertNull(VillageTalk.message(sample(0x7f,0xfe,10)))
    }

    @Test fun choiceIdsStayHiddenAndTheReplyBufferRequiresAnOpenMenu() {
        val row=sample(3,0x7f,0x16,0,110,0,111,0x7f,4)
        assertEquals(emptyList<List<Int>>(),VillageTalk.message(row)?.replies)
        row["options"]=1f.toBits()
        row["count"]=2
        row["cursor"]=1
        repeat(20) { row["reply$it"]=if(it%10==0) it else 32 }
        assertEquals(listOf(listOf(0),listOf(10)),VillageTalk.message(row)?.replies)
        row["cursor"]=2
        assertNull(VillageTalk.message(row))
    }
}
