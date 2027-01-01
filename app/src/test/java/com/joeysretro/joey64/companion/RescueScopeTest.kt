package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RescueScopeTest {
    @Test fun aResidentMarkerIsInsufficientWhenTheGameHidesItsRadar() {
        for (code in listOf("NPUE","NPUP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val names=PagePlan.of(spec).names
            val fields=spec.getJSONObject("fields")
            val raw=IntArray(names.size) { fields.getJSONArray(names[it]).getInt(2) }
            for (mode in 0..12) {
                raw[names.indexOf("radarMode")]=mode
                val page=PageRules.values(spec,names,raw,setOf("space"))
                assertEquals("$code mode $mode",mode==5 || mode==10,page!=null)
            }
        }
    }
}
