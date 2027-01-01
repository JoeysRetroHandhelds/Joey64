package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PageRowsTest {
    @Test fun groveRoomsUseBothWordsAndOnlyShowAvailableCounters() {
        val table = JSONObject("""{"first":0,"stages":[1,2,0]}""")
        val rom = ByteArray(192)
        "RoomA".toByteArray().copyInto(rom)
        "RoomB".toByteArray().copyInto(rom,64)
        LumGrove.prepare(table,rom)
        val row = mutableMapOf("zone" to 0x726f6f6d, "section" to 0x6200cccc,
            "lumMax" to 50, "remaining" to 23, "cageMax" to 0, "cages" to 0)
        LumGrove.select(table,row)
        assertEquals(2,row["stage"])
        assertEquals(1,row["counters"])
        row["lumMax"] = 0
        assertThrows(IllegalArgumentException::class.java) { LumGrove.select(table,row) }
        row["remaining"] = 0
        row["section"] = 0x41000000
        LumGrove.select(table,row)
        assertEquals(1,row["stage"])
        assertEquals(0,row["counters"])
        row["cageMax"] = 3
        LumGrove.select(table,row)
        assertEquals(2,row["counters"])
        row["cages"] = 4
        assertThrows(IllegalArgumentException::class.java) { LumGrove.select(table,row) }
    }

    @Test fun onlyInvisibleChangesOnFixedPagesMaySkipDrawing() {
        fun profile(code: String) = JSONObject(java.io.File("src/main/assets/companion/$code.json").readText())
        val mission = profile("N32E")
        val a = mapOf("active" to 5000, "status0" to 0, "first" to 123)
        val b = a + ("active" to 5010)
        assertTrue(PageRows.sameDisplay(mission,a,b))
        assertFalse(PageRows.sameDisplay(mission,a,b + ("status0" to 1)))
        assertFalse(PageRows.sameDisplay(mission,a,b + ("first" to 321)))
        assertFalse(PageRows.sameDisplay(mission,a,null))
        assertFalse(PageRows.sameDisplay(mission,null,b))
        val fight = profile("NTJE")
        fun clock(n: Float) = mapOf("clock" to n.toBits(), "left" to 0)
        assertTrue(PageRows.sameDisplay(fight,clock(110.9f),clock(110f)))
        assertFalse(PageRows.sameDisplay(fight,clock(110f),clock(109.99f)))
        assertFalse(PageRows.sameDisplay(fight,clock(110.9f),clock(110f)+("left" to 1)))
        assertFalse(PageRows.sameDisplay(mission,clock(110.9f),clock(110f)))
        assertFalse(PageRows.sameDisplay(fight,a,b))
        mission.getJSONArray("page").put(org.json.JSONArray("""["text",0,0,1,"{active}"]"""))
        assertFalse(PageRows.sameDisplay(mission,a,b))
    }
    @Test fun fullPalettePreservesAlphaAndUsesUnsignedIndices() {
        val data = java.nio.ByteBuffer.allocate(1026)
        data.putInt(0, 0x12345678).putInt(1020, 0x23456700)
        data.put(1025, (-1).toByte())
        assertArrayEquals(intArrayOf(0x78123456,0x00234567),PageBanks.indexed32(data,1024,2,0))
        assertTrue(runCatching { PageBanks.indexed32(data,1024,3,0) }.isFailure)
        assertTrue(runCatching { PageBanks.indexed32(data,1024,2,3) }.isFailure)
    }

    @Test fun maskedActionsAndBoundedCountdowns() {
        val spec = JSONObject("""{"pauseWhen":[["action",{"mask":448,"equals":256}],["intro",{"min":1,"max":600}]]}""")
        assertTrue(PageRows.paused(spec, mapOf("action" to 4865)))
        assertFalse(PageRows.paused(spec, mapOf("action" to 513)))
        assertTrue(PageRows.paused(spec, mapOf("intro" to 600)))
        assertFalse(PageRows.paused(spec, mapOf("intro" to 601)))
    }

    @Test fun titleListRejectsCyclesAndMissingVertices() {
        val list = java.nio.ByteBuffer.allocate(16)
        list.putInt(0,0x06000000).putInt(4,0x07000000)
        assertTrue(runCatching { TitlePixels.model(list,0) }.isFailure)
        list.putInt(0,0xbf000000.toInt()).putInt(4,0)
        assertTrue(runCatching { TitlePixels.model(list,0) }.isFailure)
    }

    @Test fun filmRequiresTheEntireGroup() {
        val p = JSONObject("""{"pauseWhen":[["pause",1],{"all":[["area",6],["room",2],["ability",0,36]]}]}""")
        val scene = mapOf("area" to 6, "room" to 2, "ability" to 36)
        assertTrue(PageRows.paused(p, scene))
        assertFalse(PageRows.paused(p, scene + ("area" to 5)))
        assertFalse(PageRows.paused(p, scene - "room"))
        assertTrue(PageRows.paused(p, mapOf("pause" to 1)))
    }

    private fun profile(code: String) =
        JSONObject(java.io.File("src/main/assets/companion/$code.json").readText())

    @Test fun longGapsNeverBecomeTitlesAndExplicitSignalsStillWin() {
        for (code in listOf("NBKE", "NSME", "NDOE", "NFXE", "NKIE")) {
            val game = profile(code)
            assertFalse(PageHold.retain(mapOf("counter" to 8)))
            repeat(4800) { // ten minutes at the real poll interval
                assertTrue(PageHold.retain(null))
                assertTrue(PageHold.retain(PageRules.HELD))
            }
            assertFalse(PageHold.retain(mapOf("counter" to 9)))
            if (game.has("titleWhen")) {
                val title = when (code) {
                    "NBKE" -> PageRules.signal(game, listOf("map", "mode"), intArrayOf(2, 7))
                    "NSME" -> PageRules.signal(game, listOf("level"), intArrayOf(1))
                    else -> PageRules.signal(game, listOf("mode"), intArrayOf(3))
                }
                assertEquals(mapOf(PageRows.TITLE to 1), title)
                assertFalse(PageHold.retain(title))
            }
        }
    }

    @Test fun farmCameraAndTelevisionStayBrightUntilPlayResumes() {
        val game = profile("NYWE")
        // Spring 3, 09:07. The TV changed only scene for 880 VI, including the forecast.
        val names = "scene file season weekday day hour minute stamina maximum gold".split(" ") +
            (0..8).map { "tool$it" }
        fun reading(scene: Int, file: Int = 161) = PageRules.values(game, names,
            intArrayOf(scene, file, 1, 3, 3, 9, 7, 100, 100, 300, 2, 1, 3, 4, 5, 0, 0, 0, 0), emptySet())
        assertEquals(300, reading(1)?.get("gold"))
        for (scene in listOf(8, 8, 6, 2, 4, 5, 18, 7, 20)) {
            val row = reading(scene)
            assertNull(row)
            repeat(4800) {
                assertTrue(PageHold.retain(row))
                assertFalse(PageHold.dim(row))
            }
        }
        assertEquals(100, reading(1)?.get("stamina"))
        assertTrue(PageHold.dim(reading(35)))
        assertFalse(PageHold.dim(reading(8)))
        assertTrue(PageHold.retain(PageRules.HELD))
        assertTrue(PageHold.dim(PageRules.HELD))
        assertEquals(mapOf(PageRows.TITLE to 1), reading(18, 0))
        assertFalse(PageHold.retain(reading(18, 0)))
    }

    @Test fun ringFollowsBothPortraitSelectorsOnEachRevision() {
        val base = profile("NW4E")
        val sums = base.getJSONObject("copies").keys().asSequence().toList() + base.getString("sha256")
        for (sum in sums) {
            val spec = requireNotNull(PageCopies.select(base, sum))
            val fields = spec.getJSONObject("fields")
            val offset = if (sum == base.getString("sha256")) 0 else 0x1530
            assertEquals(0x99622 - offset, fields.getJSONArray("home").getString(0).toInt(16))
            assertEquals(0x99736 - offset, fields.getJSONArray("away").getString(0).toInt(16))
            val banks = spec.getJSONArray("banks")
            val art = (0 until banks.length()).mapNotNull {
                banks.getJSONObject(it).getJSONArray("images").optJSONArray(0)?.getString(0)
            }.toSet()
            val names = "count live hold home away left right x1 x2 y1 y2 frames stamp sizeTag".split(" ")
            fun read(home: Int, away: Int, live: Int = 2, hold: Int = 0) = PageRules.values(spec, names,
                intArrayOf(2,live,hold,home,away,42,43,48,335,203,203,9828,0,0), art)
            // Austin/Kane, Kane/Mankind and the two Trish costumes.
            assertEquals(3, read(1,3)?.get("away"))
            assertEquals(4, read(3,4,5)?.get("away"))
            assertEquals(65, read(65,65,3)?.get("home"))
            assertEquals(PageRules.HELD, read(3,4,5,1))
            assertNull(read(1,84))
            assertNull(read(84,1))
            assertNull(read(0,0,0))
            val faces = spec.getJSONObject("allowed").getJSONArray("home")
            assertEquals(74, faces.length())
            for (i in 0 until faces.length()) {
                val index = faces.getInt(i)
                assertTrue("face$index" in art)
                assertNotNull(read(index,index))
            }
        }
    }

    @Test fun taloraanKeepsTheMissionFlagAcrossPauseAndResume() {
        val game = profile("NRSE")
        val keys = "overlay scene mission flags lives goals pause panel ammo capacity hidden".split(" ")
        fun read(mission: Int, pause: Int) = PageRules.values(game, keys,
            intArrayOf(0, 0, mission, 17, 3, 2, pause, 0, 6, 6, 0), emptySet())
        val flight = requireNotNull(read(10, 2))
        assertEquals(10, flight["mission"])
        assertTrue(PageRows.hasPlace(game, flight))
        assertEquals(PageRules.HELD, read(10, 3))
        assertEquals(flight, read(10, 2))
        assertNull(read(9, 2))
        assertNull(read(9, 3))
        assertNull(read(10, 116))
        assertEquals(9, read(9, 0)?.get("mission"))
        assertEquals(PageRules.HELD, read(9, 1))
    }

    @Test fun diddyHubAndRaceAfterBootOrAStateLoad() {
        val game = profile("NDYE")
        val names = "racers driver highlight fruit lap limit active loading pause countdown world kind ticks0 ticks1 ticks2 balloons course".split(" ")
        val hub = intArrayOf(1,0,1,0,0,3,1,0,0,0,0,5,190,0,0,0,0)
        val race = intArrayOf(8,0,5,0,0,3,1,0,0,0,1,0,26,0,0,0,5)
        // The adventure hub retains an unrelated lap byte after racing.
        val late = intArrayOf(1,0,1,0,15,3,1,0,0,0,0,5,1005,813,776,47,0)
        val intro = intArrayOf(1,0,1,0,0,3,1,0,0,0,255,5,2695,0,0,0,37)
        val sums = game.getJSONObject("copies").keys().asSequence().toList() + game.getString("sha256")
        for (sum in sums) {
            val copy = requireNotNull(PageCopies.select(game, sum))
            val plan = PagePlan.of(copy)
            fun read(raw: IntArray): Map<String, Int>? {
                if (names.indices.any { i ->
                    val k = plan.names.indexOf(names[i]) * PagePlan.STRIDE
                    raw[i] !in plan.rows[k+2]..plan.rows[k+3]
                }) return null
                return PageRules.values(copy, names, raw, emptySet())
            }
            assertEquals(47, read(late)?.get("balloons"))
            assertEquals(47, read(late.clone().apply { this[4] = 16 })?.get("balloons"))
            assertNull(read(intro))
            assertEquals(3, read(race.clone().apply { this[4] = 2 })?.get("current"))
            assertNull(read(race.clone().apply { this[4] = 3 }))
            assertNull(read(race.clone().apply { this[4] = 15 }))
        }
        for (raw in listOf(hub, late, race)) {
            val hold = PageHold()
            assertFalse(hold.jumped(0, false, 0))
            assertTrue(hold.jumped(0, true, 1))
            assertTrue(hold.waitForScene(null, false, true, 2))
            val row = PageRules.values(game, names, raw, emptySet())
            assertEquals(raw[11], row?.get("kind"))
            assertFalse(hold.waitForScene(row, PageRows.hasPlace(game, row!!), false, 3))
            assertFalse(hold.dark)
            assertEquals(PageRules.HELD, PageRules.signal(game, listOf("pause"), intArrayOf(1)))
        }
    }

    @Test fun tournamentSwingsKeepTheScorecardBright() {
        // Toad Highlands, two PC shots. Hits increment on power selection.
        val game = profile("NMFE")
        val row = mutableMapOf("mode" to 6, "event" to 5, "players" to 1, "course" to 0,
            "hole" to 0, "par" to 4, "golfer" to 1357706733, "activeCourse" to 0,
            "roundEvent" to 5, "shortCourse" to 0)
        listOf(4,3,4,5,4,3,4,5,4,4,4,5,3,4,4,5,3,4).forEachIndexed { i, par ->
            row["par$i"] = par
            row["score$i"] = 0
        }
        var hits = 0
        repeat(2) {
            for (phase in listOf(2,4,5,6,8,9,10,16,17,0,21,2)) {
                if (phase == 5) hits++
                row["phase"] = phase
                row["strokes"] = hits
                val reading = PageRules.values(game, row.keys.toList(), row.values.toIntArray(), emptySet())
                assertFalse(PageHold.dim(reading))
                // Phase 17 can also pair the completed hole with the next hole's par.
                if (phase == 17 || phase == 0) assertNull(reading)
                else {
                    assertEquals(hits, reading?.get("strokes"))
                    assertEquals(4, reading?.get("par"))
                    assertEquals(0, reading?.get("hole"))
                }
            }
        }
    }

    @Test fun interactionsKeepTheirBrightnessUnlessPaused() {
        fun check(code: String, paused: Boolean, vararg fields: Pair<String, Int>) {
            val game = profile(code)
            val raw = fields.toMap()
            val names = raw.keys.toList()
            val values = raw.values.toIntArray()
            val signal = PageRules.signal(game, names, values)
            if (paused) assertEquals(code, PageRules.HELD, signal)
            else {
                assertNull(code, signal)
                assertTrue(code, PageRows.held(game, raw))
                assertNull(code, PageRules.values(game, names, values, emptySet()))
            }
        }
        // PC traces of pauses, a watch, a replay and the camera, plus profile boundary cases.
        check("NSME", false, "level" to 16, "action" to 256)
        check("CZLE", false, "mode" to 0, "scripted" to 1)
        check("NKTE", false, "scene" to 4, "phase" to 2, "paused" to 0)
        check("NGEE", true, "camera" to 0, "watch" to 1, "screen" to 3)
        check("NGEE", false, "camera" to 1, "watch" to 0, "screen" to 0)
        check("NBKE", false, "mode" to 3, "map" to 30)
        check("NZSE", false, "mode" to 0, "film" to 65533)
        check("NALE", false, "phase" to 0)
        check("NMQE", false, "mode" to 4, "locked" to 1)
        check("NDOE", false, "mode" to 6, "pause" to 0, "cut" to 1)
        check("NDOE", true, "mode" to 6, "pause" to 2, "cut" to 1)
        check("NP3E", true, "prompt" to 4, "command" to 8)
        check("NFXE", false, "state" to 7)
        check("CFZE", false, "intro" to 1)
        check("NDYE", true, "pause" to 1)
        check("NM8E", false, "scene" to 2, "replay" to 1, "digits" to 81657857, "tile" to 303174162)
        check("NK4E", false, "world" to 6, "room" to 2, "ability" to 36)
        check("NFUE", false, "film" to 256)
        check("NCUE", true, "players" to 1, "ai" to 9, "pause" to 32785)
        check("NEPE", true, "pause" to 2, "object" to 1)
        check("NRSE", true, "pause" to 1)
        check("NRSE", false, "pause" to 0, "overlay" to 2)
        check("NSWE", false, "dialog" to 2)
        check("NETE", false, "talk" to 2, "talking" to 16)
    }

    @Test fun lairDoorAndPauseDoNotSignalATitle() {
        val game = profile("NBKE")
        fun signal(mode: Int, map: Int) = PageRules.signal(game, listOf("mode", "map"), intArrayOf(mode, map))
        // PC replay. Transition from 281 through 607 blocks play. No pause or title.
        for (vi in 281..607) {
            val mode = if (vi in 338..428) 2 else 3
            assertNull(signal(mode, if (vi < 357) 105 else 2))
        }
        for (map in listOf(105, 2)) {
            assertEquals(PageRules.HELD, signal(4, map))
            assertNull(signal(3, map))
        }
        assertEquals(mapOf(PageRows.TITLE to 1), signal(3, 145))
        assertEquals(PageRules.HELD, PageRules.signal(profile("NSME"), listOf("paused"), intArrayOf(2)))
    }

    @Test fun freshStartStateStartAndLaterJumps() {
        val play = mapOf("lives" to 3)
        val title = mapOf(PageRows.TITLE to 1)
        for (code in listOf("NSME", "NBKE")) {
            val spec = profile(code)
            val hold = PageHold()
            assertFalse(hold.jumped(0, false, 0))
            assertFalse(hold.dark)
            val start = PageHold()
            assertTrue(start.jumped(0, true, 0))
            assertTrue(start.waitForScene(title, false, true, 100))
            assertTrue(start.jumped(1, false, 200))
            assertTrue(start.waitForScene(null, false, false, 325))
            assertFalse(PageRows.hasPlace(spec, play))
            assertTrue(start.waitForScene(play, false, false, 450))
            assertFalse(start.waitForScene(play, true, false, 575))
            assertFalse(start.dark)
            assertFalse(start.jumped(1, false, 700))
            assertTrue(start.jumped(2, false, 800))
            assertTrue(start.waitForScene(PageRules.HELD, false, false, 3799))
            assertFalse(start.waitForScene(null, false, false, 3800))
            assertFalse(start.dark)
            assertTrue(start.jumped(3, false, 4000))
            assertFalse(start.waitForScene(title, false, false, 4001))
            assertTrue(start.jumped(4, false, 4500))
            assertFalse(start.waitForScene(play, true, false, 4500))
            assertTrue(PageHold().jumped(1, false, 200)) // first attach after load
        }
    }

    @Test fun loadingFromTheMenuBlanksBeforeTheNativeJump() {
        val hold = PageHold()
        assertFalse(hold.jumped(0, false, 0))
        assertTrue(hold.jumped(0, true, 20))
        assertTrue(hold.waitForScene(mapOf("level" to 6), true, true, 30))
        assertFalse(hold.jumped(0, true, 100))
        assertTrue(hold.jumped(1, false, 110))
        assertTrue(hold.waitForScene(null, false, false, 3000))
        assertFalse(hold.waitForScene(mapOf("level" to 16), true, false, 3010))
    }

    @Test fun paperMarioBattleReadsTheCurrentSnapshotEvenAfterLoading() {
        val spec = profile("NMQE")
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val icons = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val pictures = (0 until icons.length()).map { icons.getJSONArray(it).getString(0) }.toSet()
        val row = mutableMapOf("location" to 12, "area" to 12, "map" to 6, "hp" to 20, "max" to 20,
            "fp" to 20, "fmax" to 20, "coins" to 116, "points" to 43, "level" to 7, "partner" to 2,
            "spirits" to 2, "power" to 320, "pack2" to 139, "pack3" to 129, "pack4" to 171,
            "pack5" to 141, "pack6" to 164, "pack7" to 164, "pack8" to 143, "pack9" to 128)
        fun read(mode: Int): Map<String, Int>? {
            row["mode"] = mode
            return PageRules.values(spec, names, IntArray(names.size) { row[names[it]] ?: 0 }, pictures)
        }
        val start = requireNotNull(read(8))
        assertTrue(BattleBook.active(spec, start))
        assertEquals(listOf(139,129,171,141,164,164,143,128), BattleBook.items(start))
        assertEquals(listOf(1f,.25f), BattleBook.stars(2,320))
        assertEquals(listOf(.25f,0f), BattleBook.stars(2,64))
        assertTrue(BattleBook.stars(2,513).isEmpty())
        assertTrue(BattleBook.stars(0,0).isEmpty())
        row.putAll(mapOf("fp" to 18, "hp" to 14, "partner" to 3, "pack3" to 0))
        val later = requireNotNull(read(8))
        assertEquals(7, BattleBook.items(later).size)
        assertEquals(3, later["partner"])
        assertNull(read(9))
        assertFalse(BattleBook.active(spec, requireNotNull(read(4))))
        assertEquals(PageRules.HELD, read(10))
        row.putAll(start)
        assertEquals(start, read(8))
    }

    @Test fun paperMarioBattleCanSupplyTheFirstNormalPage() {
        val spec = profile("NMQE")
        fun signal(mode: Int) = PageRules.signal(spec, listOf("mode", "locked"), intArrayOf(mode, 1))
        assertNull(signal(4))
        assertEquals(PageRules.HELD, signal(10))
        assertNull(signal(5))
        assertNull(signal(8))
        assertEquals(mapOf(PageRows.TITLE to 1), signal(14))
    }

    @Test fun itemColumnsUseVisibleEdgesInBothLayouts() {
        for (code in listOf("NBKE","NBKJ","NBKP")) for (layout in listOf("page", "fallback")) {
            val rows = profile(code).getJSONArray(layout)
            val bottoms = listOf(15, 14, 15, 15, 14, 12)
            for (j in bottoms.indices) {
                val icon = rows.getJSONArray(4 + j * 2)
                val num = rows.getJSONArray(5 + j * 2)
                val scale = icon.getDouble(3) / 32
                // PageInk now accounts for each glyph's transparent margins.
                assertEquals(num.getDouble(1), icon.getDouble(1), 0.001)
                assertEquals(942.0, icon.getDouble(2) + bottoms[j] * scale, 0.001)
            }
        }
        val party = profile("NMVE").getJSONArray("page")
        for (i in 0 until party.length()) {
            val icon = party.getJSONArray(i)
            if (icon.getString(0) != "icon" || icon.getString(4) !in setOf("coin", "star")) continue
            val number = party.getJSONArray(i + 1)
            val right = if (icon.getString(4) == "star") 34.0 else 29.75
            assertEquals("left", number.getString(6))
            assertEquals(18.0, number.getDouble(1) - icon.getDouble(1) - right, 0.001)
        }
    }

    @Test fun storybookNumbersStartAfterTheVisibleIconAndShareABaseline() {
        val game = profile("NMQE")
        for (page in listOf("page", "fallback")) {
            val main = page == "page"
            val rows = game.getJSONArray(page)
            val centre = if (main) 213.0 else 230.0
            val baseline = centre + (if (main) 43 else 58) * 0.375
            for (i in 0..2) {
                val icon = rows.getJSONArray((if (main) 2 else 0) + 2 * i)
                val number = rows.getJSONArray((if (main) 3 else 1) + 2 * i)
                // Nontransparent pixels in the 24, 32 and 24 pixel source images.
                val scale = icon.getDouble(3) / listOf(24, 32, 24)[i]
                val right = icon.getDouble(1) + scale * listOf(9, 11, 8)[i]
                assertEquals(centre, icon.getDouble(2) + scale * listOf(4, 0, 4)[i], 0.001)
                assertEquals(if (main) 42.0 else 52.0, number.getDouble(1) - right, 0.001)
                assertEquals("left", number.getString(6))
                assertEquals(baseline, number.getDouble(2) + number.getDouble(3) * 0.375, 0.001)
            }
        }
    }

    @Test fun missingCourseKeepsOnlyLiveCountersAndPauseIgnoresChangingInputs() {
        val p=JSONObject("""{
          "fields":{"x":["0",4,-999,999,"float"]},
          "pauseWhen":[["mode",3,4],["paused",1]],
          "allowed":{"mode":[1]},
          "placeWhen":[["course",[2,5]],["x",-10,10]],
          "fallback":[["text",2,3,4,"{score}",0]],
          "page":[["icon",2,3,4,"map"]],
          "variants":{"field":"course","rows":{"5":[["icon",1,1,1,"pin"]]}}
        }""")
        fun row(mode:Int,course:Int,x:Float,paused:Int=0)=PageRules.values(p,
            listOf("mode","course","x","paused","score"),
            intArrayOf(mode,course,x.toBits(),paused,72),emptySet())
        assertEquals(2,PageRows.select(p,row(1,5,10f)!!).length())
        for (sample in listOf(row(1,4,1f),row(1,5,-12f))) {
            val layout=PageRows.select(p,sample!!)
            assertEquals(1,layout.length())
            assertEquals("text",layout.getJSONArray(0).getString(0))
            assertEquals(72,sample["score"])
        }
        assertNull(row(0,5,0f))
        assertEquals(mapOf(PageRows.PAUSED to 1),row(4,99,0f))
        assertEquals(mapOf(PageRows.PAUSED to 1),row(1,5,0f,1))
    }

    @Test fun formulasFollowInputsRegardlessOfKeyOrder() {
        fun values(formulas:String)=PageRules.values(
            JSONObject("""{"compute":{$formulas},"page":[]}"""),
            listOf("n","out","mask0"),intArrayOf(30,3,5),emptySet())
        val tail=""""left":["subtract","n","out"],"mask":["count","mask",1,255]"""
        val head=""""total":["add","others","mask"],"others":["plus","left",-1]"""
        for (formula in listOf("$head,$tail","$tail,$head")) {
            assertEquals(28,values(formula)!!["total"])
        }
        assertNull(values(""""a":["plus","b",1],"b":["plus","a",1]"""))
        assertNull(values(""""a":["plus","absent",1]"""))
    }

    @Test fun compareUnsignedWordsFromTheVerifiedCartridgeSlice() {
        val profile=JSONObject("""{"fields":{"a":["0",4,0,0],"b":["4",2,0,0]},
            "chunks":[],"cartridge":{"base":16},"cartridgeChecks":{"a":"11","b":"13"}}""")
        val bytes=byteArrayOf(0,-128,1,2,3)
        PageRules.cartridgeChecks(profile,bytes)
        val fields=profile.getJSONObject("fields")
        assertEquals(0x80010203L,fields.getJSONArray("a").getLong(2))
        assertEquals(0x80010203L,fields.getJSONArray("a").getLong(3))
        assertEquals(515,fields.getJSONArray("b").getInt(3))
        assertThrows(IllegalArgumentException::class.java) { PageRules.cartridgeChecks(profile,bytes.copyOf(4)) }
        profile.getJSONObject("cartridgeChecks").put("a","f")
        assertThrows(IllegalArgumentException::class.java) { PageRules.cartridgeChecks(profile,bytes) }
    }

    @Test fun malformedCountsAndWrappedRanksHideThePage() {
        fun read(page:String,check:String="[]")=PageRules.values(
            JSONObject("""{"page":$page,"permutations":$check}"""),
            listOf("id0","id1"),intArrayOf(Int.MAX_VALUE,Int.MIN_VALUE),emptySet())
        assertNull(read("[]","""[["id",2147483647]]"""))
        assertNull(read("[]","""[["id",2,2147483647]]"""))
        assertNull(read("[]","""[["missing",1]]"""))
        assertNull(read("""[["fill",0,0,1,[],"id0","id0"]]"""))
        assertNull(read("""[["bits",0,0,1,[],"id0",33]]"""))
        assertNotNull(read("[]","""[["id",1,2147483647]]"""))
    }

    private val spec = JSONObject("""
        {
          "allowed":{"course":[8,18,20]},
          "permutations":[["id",2,{"when":"mode","in":[0]}]],
          "page":[["clock",1,2,3,"time"],
                  ["standings",5,6,7,2,{"when":"mode","in":[0]}]],
          "variants":{"field":"course","rows":{
            "8":[["markers",100,200,50,2,"id","face","x","z",0.25,{"when":"mode","in":[0,1]}]],
            "18":[["markers",300,400,50,1,"id","face","x","z",0.5],
                  ["bar",1,2,3,"time",15,{"when":"mode","in":[1]}]]
          }}
        }
    """)

    private fun values(course:Int,mode:Int,id:Int,time:Int=10) = PageRules.values(
        spec,listOf("course","mode","id0","id1","time"),intArrayOf(course,mode,0,id,time),emptySet())

    @Test fun filtersBeforeCheckingTheSelectedRows() {
        assertNull(values(9,0,1))
        assertNull(values(8,0,0))
        assertNotNull(values(8,1,0))
        assertNotNull(values(8,1,0,16))
        assertNotNull(values(18,0,1,16))
        assertNull(values(18,1,0,16))
    }

    @Test fun sharedFieldsHaveInclusiveLimitsOnlyInTheirOwnPhase() {
        spec.put("ranges",org.json.JSONArray("""[
            ["time",0,15,{"when":"mode","in":[0,2]}],
            ["time",50,99,{"when":"mode","in":[1]}]
        ]"""))
        assertNotNull(values(8,0,1,0))
        assertNotNull(values(8,2,1,15))
        assertNull(values(8,0,1,16))
        assertNull(values(8,1,0,49))
        assertNotNull(values(8,1,0,50))
        assertNotNull(values(8,1,0,99))
        assertNull(values(8,1,0,100))
    }

    @Test fun rangesUseNumericValuesForFloatAndUnsignedFields() {
        val profile=JSONObject("""{"page":[],"fields":{"x":["0",4,-5,5,"float"],"points":["4",4,0,4294967295]},
            "ranges":[["x",-1.5,2],["points",2147483648,4294967295]]}""")
        fun read(x:Float,points:Int)=PageRules.values(profile,listOf("x","points"),intArrayOf(x.toRawBits(),points),emptySet())
        assertNotNull(read(-1.5f,Int.MIN_VALUE))
        assertNotNull(read(2f,-1))
        assertNull(read(Float.NaN,-1))
        assertNull(read(0f,Int.MAX_VALUE))
    }

    @Test fun switchesOriginScaleAndRosterWithoutModifyingRows() {
        val original=spec.toString()
        val race=PageRows.select(spec,values(8,0,1)!!)
        assertEquals(3,race.length())
        assertEquals(5,race.getJSONArray(1).length())
        val markers=race.getJSONArray(2)
        assertEquals(10,markers.length())
        assertEquals(100,markers.getInt(1))
        assertEquals(0.25,markers.getDouble(9),0.0)
        val trial=PageRows.select(spec,values(18,1,0)!!)
        assertEquals(400,trial.getJSONArray(1).getInt(2))
        assertEquals(0.5,trial.getJSONArray(1).getDouble(9),0.0)
        assertEquals(1,PageRows.select(spec,values(20,1,0)!!).length())
        assertEquals(1,PageRows.select(spec,values(8,2,0)!!).length())
        assertEquals(original,spec.toString())
    }

    /** A second drawing under a used name takes the rows of every page that had it (the race clock, 2026-12-27). */
    @Test fun everyRowNameHasOneDrawing() {
        val source=java.io.File("src/main/java/com/joeysretro/joey64/companion/PagePanel.kt").readText()
        val names=Regex("(?m)^ {16}((?:\"\\w+\"(?:, *)?)+) *->").findAll(source)
            .flatMap { Regex("\"(\\w+)\"").findAll(it.groupValues[1]).map { n -> n.groupValues[1] } }.toList()
        org.junit.Assert.assertTrue(names.size>50)
        assertEquals(emptySet<String>(),names.groupingBy { it }.eachCount().filterValues { it>1 }.keys)
    }
}
