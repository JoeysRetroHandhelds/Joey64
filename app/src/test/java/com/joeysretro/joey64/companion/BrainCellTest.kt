package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BrainCellTest {
    @Test fun allScenesUseTheLoadedLanguageBankDuringPlayerControl() {
        for (code in listOf("NJME","NJMP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            fun field(name: String) = plan.names.indexOf(name)*PagePlan.STRIDE
            fun range(name: String, min: Int, max: Int) {
                assertEquals(min,plan.rows[field(name)+2])
                assertEquals(max,plan.rows[field(name)+3])
            }
            range("level",0,20)
            // Scene 10 also hosts the menu. Attract play uses mode 2.
            range("mode",1,1)
            range("active",1,1)
            range("languages",5,5)
            assertEquals(1,plan.rows[field("languages")+8])
            assertEquals(0,plan.rows[field("languages")+9])
            assertEquals(true,PageRows.paused(spec,mapOf("pause" to 1)))
        }
    }
}
