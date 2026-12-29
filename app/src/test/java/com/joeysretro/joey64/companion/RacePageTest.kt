package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RacePageTest {
    private class Race(code:String) {
        val spec=JSONObject(listOf("main","debug").map { File("src/$it/assets/companion/$code.json") }
            .single { it.isFile }.readText())
        val fields=spec.getJSONObject("fields")
        val names=fields.keys().asSequence().toList()
        val data=names.associateWith { 0 }.toMutableMap()
        fun page()=PageRules.values(spec,names,names.map { data.getValue(it) }.toIntArray(),emptySet())
        fun rows()=PageRows.select(spec,requireNotNull(page())).let { a ->
            (0 until a.length()).map { a.getJSONArray(it) }
        }
    }

    @Test fun scarsClockRunsWithEitherObservedRaceFlag() = with(Race("NCSE")) {
        data.putAll(mapOf(
            "time" to 4324, "check0" to 1734829926,
            "check1" to 367001599, "check2" to 1108431509
        ))
        for (flag in listOf(0, 128)) {
            data["check3"] = flag
            data["paused"] = 0
            assertEquals(4324, page()?.get("time"))
            data["paused"] = 1
            assertEquals(PageRules.HELD, page())
        }
        data["paused"] = 0
        data["check3"] = 1
        assertNull(page())
        data["check3"] = 0
        data["time"] = 0
        assertNull(page())
        data["time"] = 4324
        data["check2"] = 0
        assertNull(page())
    }

    @Test fun snowboardRaceProgressContinuesWhileMenuBitIsSet() = with(Race("NTEA")) {
        // Both racers moved during this stretch immediately after resuming.
        data.putAll(mapOf(
            "racing" to 1, "active" to 1, "health" to 65, "menu" to 1,
            "p1" to 0x806d7f68.toInt(), "p2" to 0x806ba158.toInt(),
            "you" to 1090657477, "cpu" to 1097400627
        ))
        val resumed = requireNotNull(page())
        assertTrue(resumed.getValue("second") > resumed.getValue("first"))
        data["menu"] = 0
        assertEquals(resumed["first"], page()?.get("first"))
        data["menu"] = 1
        data["pause"] = 1
        assertEquals(PageRules.HELD, page())
        data["pause"] = 0
        data["active"] = 0
        assertNull(page())
        data["active"] = 1
        data["menu"] = 2
        assertNull(page())
        data["menu"] = 1
        data["p2"] = 0
        assertNull(page())
    }

    @Test fun kartMapsFollowCourseModeAndMirror() = with(Race("NKTE")) {
        data.putAll(mapOf("scene" to 4,"phase" to 3))
        repeat(8) { data["rank$it"]=7-it; data["id$it"]=it }
        for(course in 0..19) {
            data["course"]=course
            val battle=course in listOf(15,16,17,19)
            for(mode in (if(battle) 3..3 else 0..2)) {
                data["mode"]=mode
                for(players in listOf(1..2,1..1,2..4,2..4)[mode]) {
                    data["players"]=players
                    repeat(players) { data["rank$it"]=players-1-it }
                    if(mode==0) repeat(8) { data["rank$it"]=7-it }
                    for(mirror in 0..(if(mode==0 || mode==2) 1 else 0)) {
                        data["mirror"]=mirror
                        val rows=rows()
                        val icon=rows.single { it.getString(0)=="icon" && it.getString(4).startsWith("course") }
                        assertEquals("course$course"+if(mirror==1) "R" else "",icon.getString(4))
                        val markers=rows.single { it.getString(0)=="markers" }
                        assertEquals(if(mode==0) 8 else players,markers.getInt(4))
                    }
                }
            }
        }
    }

    @Test fun kartDropsUnlocatedMapButRejectsDuplicatePlaces() = with(Race("NKTE")) {
        data.putAll(mapOf("scene" to 4,"phase" to 3,"players" to 1))
        repeat(8) { data["rank$it"]=it; data["id$it"]=it }
        data["x0"]=12001f.toBits()
        val fallback=rows().map { it.getString(0) }
        assertTrue("standings" in fallback && "markers" !in fallback)
        data["rank1"]=0
        assertNull(page())
        data["paused"]=1
        assertEquals(mapOf(PageRows.PAUSED to 1),page())
        data["paused"]=0
        data["scene"]=0
        assertEquals(mapOf(PageRows.TITLE to 1),page())
    }

    @Test fun gridRequiresEveryPlaceEvenWhenPlayerHudLags() = with(Race("NFWE")) {
        for(name in names) data[name]=fields.getJSONArray(name).getInt(2)
        repeat(22) { data["rank$it"]=it+1 }
        assertEquals(23,rows().size)
        data["rank4"]=14
        assertNull(page())
        data["rank13"]=5
        assertEquals(14,page()?.get("rank4"))
        data["hold"]=1
        assertEquals(mapOf(PageRows.PAUSED to 1),page())
    }
}
