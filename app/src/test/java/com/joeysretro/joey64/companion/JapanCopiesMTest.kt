package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class JapanCopiesMTest {
    private fun profile(code: String) = JSONObject(File("src/main/assets/companion/$code.json").readText())

    @Test fun rebelBriefingNeedsTheLiveJapaneseMissionTable() {
        val spec = profile("NRSJ")
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("table" to 0x8022d910.toInt(), "lives" to 4, "ammo" to 6,
            "capacity" to 6, "flags" to 1, "goals" to 4, "hidden" to 12)
        fun page() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(4, page()?.get("lives"))
        row["table"] = 0x801891f0.toInt()
        assertNull(page())
    }

    @Test fun starTwinsSkipsTheIntroUntilTheActiveRoomMatches() {
        val spec = profile("NJFJ")
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("save" to 0x801e3580.toInt(), "actor" to 1, "players" to 1,
            "room" to 92, "location1" to 2944, "savedRoom" to 92, "ammo1" to 89, "max1" to 100)
        fun page() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(89, page()?.get("ammo1"))
        row["room"] = 93
        assertNull(page())
    }

    @Test fun fruitBookReturnsAfterSelectingAnotherColour() {
        val spec = profile("NYSJ")
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("anchor" to 0xcb1c, "table" to 29, "course" to 2, "fruit" to 8,
            "enemies" to 1, "eaten" to 1)
        fun page() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(8, page()?.get("fruit"))
        row["course"] = 0
        assertNull(page())
        row["table"] = 1
        assertEquals(1, page()?.get(PageRows.TITLE))
    }

    @Test fun tennisTitleNeedsTheDrawEvenWhenTheMenuRetainsThePicture() {
        val spec = profile("NM8J")
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("scene" to 0xffff0000.toInt(), "titleImage" to 0x802798f0.toInt(),
            "titleDraw" to 0x2798f0)
        fun page() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(1, page()?.get(PageRows.TITLE))
        row["titleDraw"] = 0x07000000
        assertNull(page())
    }

    @Test fun smashKeepsTheJapanesePracticeAndTrainingScenesSeparate() {
        val spec = profile("NALJ")
        val names = PagePlan.of(spec).names
        val row = mutableMapOf("sceneJ" to 52, "battle" to 2, "rule" to 5, "stage" to 23,
            "type0" to 0, "id0" to 6, "humans" to 1, "minutes" to 100, "ticks" to 360000,
            "phase" to 1, "targetCount" to 10, "targetTicks" to 439, "matchPtr" to 0x800a2ad8.toInt())
        for (i in 1..3) {
            row["type$i"] = 2
            row["id$i"] = 28
        }
        fun page() = PageRules.values(spec, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(53, page()?.get("scene"))
        row["stage"] = 35
        row["platformCount"] = 10
        assertEquals(10, page()?.get("platformCount"))
        row["sceneJ"] = 53
        assertNull(page())
    }

    @Test fun puzzleBoardRequiresSinglePlayerAndHoldsOnPause() {
        val d = profile("NPBJ")
        val names = PagePlan.of(d).names
        val row = mutableMapOf("mode" to 6, "scene" to 2, "active" to 136, "depth" to 14,
            "sand" to 59725, "loaded" to 1, "reserve" to 4, "points3" to 0x15, "p0" to 255)
        fun page() = PageRules.values(d, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(0x15, page()?.get("points3"))
        row["pause"] = 1
        assertEquals(PageRules.HELD, page())
        row["mode"] = 7
        row["depth"] = 28
        assertNull(page())
    }

    @Test fun stadiumUsesEachCartsPartyStrideAndFont() {
        for ((code, stride) in mapOf("CP2J" to 80, "NP3J" to 84)) {
            val d = profile(code)
            val fields = d.getJSONObject("fields")
            fun address(key: String) = fields.getJSONArray(key).getString(0).toInt(16)
            for (i in 1..5) {
                assertEquals(stride*i, address("species$i")-address("species0"))
                assertEquals(stride*i, address("move${i}3")-address("move03"))
            }
            val names = d.getJSONArray("captions")
            assertEquals(if (code=="CP2J") 151 else 251, names.getJSONObject(0).getJSONObject("entries").length())
            assertEquals(if (code=="CP2J") 165 else 251, names.getJSONObject(1).getJSONObject("entries").length())
        }
        val spec = JSONObject("""{"captions":[{"field":"slot","encoding":"eucKana","entries":{"1":[0,3]}}]}""")
        val data = java.nio.ByteBuffer.wrap(byteArrayOf(0xa3.toByte(), 0xb1.toByte(), 50))
        PageCaptions.prepare(data, spec)
        assertEquals("12", spec.getJSONArray("captions").getJSONObject(0).getJSONObject("decoded").getString("1"))
    }

    @Test fun snapUsesCartridgeKanaAndTheJapaneseCameraCallback() {
        val d = profile("NPFJ")
        val names = PagePlan.of(d).names
        fun sample(paused: Int, level: Int): Int? {
            val fields = mapOf("callback" to 0x802af3ec.toInt(), "introDone" to 1,
                "level" to level, "photos" to 13, "rail" to 0x800f4990.toInt(),
                "moveTime" to 0x3eff1473, "paused" to paused)
            return PageRules.values(d, names, names.map { fields[it] ?: 0 }.toIntArray(), emptySet())?.get("film")
        }
        assertEquals(47, sample(0, 0))
        assertNull(sample(1, 0))
        assertNull(sample(0, 1))
        val report = mapOf("callback" to 0xbe3f3a25.toInt(), "overlay" to 0x27bdfff8,
            "phase" to 2, "count" to 1, "kinds" to 1, "subject0" to 16, "score0" to 2920,
            "report" to 2920, "frame0" to 1, "pose0" to 800, "bonus0" to 240, "photos" to 60)
        fun score(row: Map<String, Int>) =
            PageRules.values(d, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(540, score(report)?.get("doubled0"))
        assertNull(score(report + ("phase" to 1)))
        assertNull(score(report + ("overlay" to 0)))
        val spec = JSONObject("""{"captions":[{"field":"id","encoding":"eucKana","entries":{"1":[0,12]}}]}""")
        val data = java.nio.ByteBuffer.allocate(12)
        for (code in listOf(0xa4a1, 0xa5f3, 0xa1bc, 0xa1dd, 0xa1e9, 0xa1ea)) data.putShort(code.toShort())
        PageCaptions.prepare(data, spec)
        assertEquals("ぁンー−♂♀", spec.getJSONArray("captions").getJSONObject(0).getJSONObject("decoded").getString("1"))
    }

    @Test fun rockmanKeepsTheApprovedIntroBehindTheJapaneseLogo() {
        val d = profile("NRHJ")
        assertNull(PageCopies.select(d, profile("NM6E").getString("sha256")))
        val logo = d.getJSONObject("logo")
        assertEquals("digScanner", logo.getString("scene"))
        val banks = logo.getJSONArray("banks")
        assertEquals("1adf8d4", banks.getJSONObject(0).getString("offset"))
        assertEquals("1b11cd4", banks.getJSONObject(1).getString("offset"))
        val layers = banks.getJSONObject(1).getJSONArray("images")
        assertEquals(listOf("sky", "ocean", "clouds"), (0 until layers.length()).map {
            layers.getJSONArray(it).getString(0)
        })
        assertEquals(8, d.getJSONArray("chunks").length())
        assertEquals("20cb32", d.getJSONObject("fields").getJSONArray("hp").getString(0))
    }

    @Test fun kartRevisionsMoveTheTimerAndGlyphsIndependently() {
        val catalog = profile("NKTJ")
        val first = requireNotNull(PageCopies.select(catalog,
            "9231d689bcf0986a78a9e7505bde3c04dd38083cc94efc66591a1208b0d50371"))
        val second = requireNotNull(PageCopies.select(catalog,
            "ffe65c81d29a901cc6831eabf9a49aef31acbe6e55ec5b56b73d9238a00dfd8d"))
        fun timer(page: JSONObject) = page.getJSONObject("fields").getJSONArray("time").getString(0)
        fun digits(page: JSONObject) = page.getJSONArray("banks").getJSONObject(0)
            .getJSONArray("images").getJSONArray(3).getString(1)
        assertEquals("18a618", timer(first))
        assertEquals("189238", timer(second))
        assertEquals("c528", digits(first))
        assertEquals("bb18", digits(second))
        assertNull(PageCopies.select(catalog, profile("NKTE").getString("sha256")))
    }

    @Test fun naganoKeepsRosterAndClockRelocationsSeparate() {
        val d = profile("NHNJ")
        val row = mapOf("left" to 0, "leftCount" to 5, "leftRosterPtr" to 0x802593d8.toInt(),
            "right" to 11, "rightCount" to 5, "rightRosterPtr" to 0x802597e2.toInt(), "teams" to 14,
            "digit0Ptr" to 0x80277fc0.toInt(), "digit1Ptr" to 0x80277f80.toInt(),
            "digit2Ptr" to 0x80277f20.toInt(), "digit3Ptr" to 0x80277f40.toInt(),
            "clockBits" to 1141245798, "rinkPeriodPtr" to 0x80277e20.toInt())
        val names = PagePlan.of(d).names
        val live = requireNotNull(PageRules.values(d, names, names.map(row::getValue).toIntArray(), emptySet()))
        assertEquals(0x802571c8.toInt(), live["leftRoster"])
        assertEquals(0x802571c8.toInt()+11*94, live["rightRoster"])
        assertEquals(0x802666b0.toInt(), live["rinkPeriod"])
        for ((i, digit) in listOf(10,8,5,6).withIndex())
            assertEquals(0x80266710.toInt()+32*digit, live["digit$i"])
    }
    @Test fun snowSpeederHoldsAtPauseAndExcludesTheEmptyClock() {
        val d = profile("NSNJ")
        val names = PagePlan.of(d).names
        fun sample(pause: Int, seconds: Int): Map<String, Int>? {
            val row = mapOf("pause" to pause, "seconds" to seconds, "speed" to 4,
                "rank" to 4, "elapsed" to 50094, "@resident" to 0)
            return PageRules.values(d, names, names.map(row::getValue).toIntArray(), emptySet())
        }
        assertEquals(4, sample(0, 10)?.get("rank"))
        assertEquals(PageRules.HELD, sample(1, 10))
        val clock = names.indexOf("seconds") * PagePlan.STRIDE
        val rows = PagePlan.of(d).rows
        assertEquals(0xa8550, rows[clock])
        assertEquals(1, rows[clock + 2])
        assertEquals(60, rows[clock + 3])
    }

    @Test fun bothSeasonsAndTheExtraEventUseTheCartridgeMaps() {
        assertEquals(listOf(0,1,2,3,4,0,1,2,3,4,5), (0..10).map(OverdriveTracker::route))
        for (code in listOf("NRCE","NRCJ","NRCP")) {
            val spec = profile(code)
            val fields = spec.getJSONObject("fields")
            assertEquals(10,fields.getJSONArray("course").getInt(3))
            for (i in 0..11) {
                val x = fields.getJSONArray("x$i")
                val z = fields.getJSONArray("z$i")
                assertEquals(x.getString(0),z.getString(0))
                assertEquals(0,x.getJSONArray(4).getInt(1))
                assertEquals(8,z.getJSONArray(4).getInt(1))
            }
            for (i in 0..5) {
                val parts = spec.getJSONObject("combine").getJSONArray("route$i")
                val cells = (0 until parts.length()-1).map {
                    val part = parts.getJSONArray(it)
                    part.getInt(1) to part.getInt(2)
                }
                val rows = if (i == 3) 4 else 2
                assertEquals(rows*2,cells.size)
                for (y in 0 until rows) for (x in 0..1) assertTrue((1+64*x to 1+32*y) in cells)
            }
        }
    }

    @Test fun overdriveRelocatesCarsAndTitleIndependentlyOfTheTrack() {
        val d = profile("NRCJ")
        val fields = d.getJSONObject("fields")
        assertEquals("382a30", fields.getJSONArray("mapScale").getString(0))
        assertEquals("f51cc", fields.getJSONArray("lap").getString(0))
        val bank = d.getJSONObject("logo").getJSONArray("banks").getJSONObject(0)
        assertEquals("b75b0", bank.getString("offset"))
        for (i in 0 until 16) {
            val image = bank.getJSONArray("images").getJSONArray(i)
            assertEquals(212168 + i * 1032, image.getString(1).toInt(16))
            assertEquals(image.getString(1).toInt(16), bank.getJSONArray("swizzle").getJSONArray(i).getInt(0))
        }
    }

    @Test fun waveRaceShindouUsesTheFourthRiderAndItsOwnNames() {
        val catalog = profile("NWRJ")
        val d = requireNotNull(PageCopies.select(catalog,
            "c53b79a5e6014b5e03b016fadbd5c493270162c17c9624530fc726ea5e3f7b81"))
        val fields = d.getJSONObject("fields")
        for (i in 0..3) {
            assertEquals(0x194148 + i * 0x16fc, fields.getJSONArray("id$i").getString(0).toInt(16))
            assertEquals(0x9bc02 + i * 14, d.getJSONObject("words").getString("rider$i").toInt(16))
        }
        assertEquals("4ac0", catalog.getJSONObject("logo").getJSONArray("banks").getJSONObject(0)
            .getJSONArray("images").getJSONArray(0).getString(1))
    }

    @Test fun ocarinaRevisionsKeepTheInstrumentAndTitleTogether() {
        val catalog = profile("CZLJ")
        fun check(sha: String, mode: String, data: String, title: String) {
            val d = requireNotNull(PageCopies.select(catalog, sha))
            assertEquals(mode, d.getJSONObject("fields").getJSONArray("mode").getString(0))
            assertEquals(data, d.getJSONObject("instrumentOffsets").getString("data"))
            assertEquals(title, d.getJSONObject("logo").getJSONArray("banks").getJSONObject(0).getString("offset"))
        }
        check("10833ee97cdfa1bb9b248839946992b86ec60342846682aeca06049adb5365e5", "11bfdc", "a62d40", "11cdb30")
        check("ade86e53ad21cd69d751e019547ddbf413cb78dbd34f07ade5f1dfbbd8904b5c", "11baec", "a62810", "11cd540")
        check("d38fd6ff19daf05320b3c23f9adc119b017408686e12aaf32f313a7582b020af", "11b92c", "a62840", "11cd140")
        assertNull(PageCopies.select(catalog, profile("CZLE").getString("sha256")))
    }

    @Test fun kanaPrefixesShareTheNextGlyphAndCannotConsumeTheTerminator() {
        fun line(vararg codes: Int) = CourseStars.kanaLine(
            java.nio.ByteBuffer.wrap(ByteArray(codes.size) { codes[it].toByte() }), 0)
        assertEquals(listOf(64, 256 + 89, 158, 512 + 85), line(64, 240, 89, 158, 241, 85, 255))
        assertThrows(IllegalArgumentException::class.java) { line(241, 255) }
        assertThrows(IllegalArgumentException::class.java) { line(240, 158, 255) }
        assertThrows(IllegalArgumentException::class.java) { line(240, 241, 85, 255) }
    }

    @Test fun formationOpensInCorneriaAndClosesAtTheTitle() {
        val d = profile("NFXJ")
        val names = PagePlan.of(d).names
        val row = mapOf("mode" to 7, "play" to 2, "state" to 3, "shield0" to 235,
            "hits" to 0, "lives" to 2, "bombs" to 3, "rings" to 0, "mission" to 0,
            "wing1Raw" to 255, "wing2Raw" to 255, "wing3Raw" to 255)
        val values = names.map(row::getValue).toIntArray()
        val active = requireNotNull(PageRules.values(d, names, values, emptySet()))
        assertEquals(235, active["shield0"])
        assertEquals(3, active["bombs"])
        values[names.indexOf("mode")] = 2
        values[names.indexOf("play")] = 0
        values[names.indexOf("state")] = -1
        values[names.indexOf("shield0")] = -1
        assertNull(PageRules.values(d, names, values, emptySet()))
    }

    @Test fun japaneseClockUsesLocalMaskSlotsAndPauseOffsets() {
        val catalog = profile("NZSJ")
        val second = "7f81367323b3face9dff8961abe1937df9f87a13c558ec038838c25490029bf3"
        val pictures = (0..101).map { "item$it" }.toSet()
        for ((digest, pointer) in listOf(catalog.getString("sha256") to "1eda10", second to "1edcc0")) {
            val d = requireNotNull(PageCopies.select(catalog, digest))
            val pause = d.getJSONObject("fields").getJSONArray("paused")
            assertEquals(pointer, pause.getString(0))
            assertEquals(0x16efc, pause.getJSONArray(4).getInt(1))
            val names = PagePlan.of(d).names
            val row = names.map {
                when (it) {
                    "scene" -> 101
                    "capacity", "health", "magic" -> 48
                    "form" -> 4
                    "hud" -> 50
                    "night" -> 1
                    "signature" -> 0x5a454c44
                    "time" -> 16338
                    else -> if (it.startsWith("slot") || it.startsWith("mask")) 255 else 0
                }
            }.toIntArray()
            fun read() = PageRules.values(d, names, row, pictures)
            assertEquals(48, read()?.get("health"))
            row[names.indexOf("paused")] = 6
            assertEquals(PageRules.HELD, read())
            row[names.indexOf("paused")] = 0
            row[names.indexOf("mask0")] = 90
            assertEquals(90, read()?.get("mask0"))
            row[names.indexOf("mask0")] = 62
            assertNull(read())
        }
    }

    @Test fun storyLabelsRespectBankSwitchesAndSliceBoundaries() {
        fun decode(vararg codes: Int): String {
            val data = java.nio.ByteBuffer.wrap(ByteArray(codes.size) { codes[it].toByte() })
            return PageCaptions.storyGlyphs(data, 0, codes.size)
        }
        assertEquals("\ue001\ue0f0\ue002", decode(1, 0xf5, 14, 0xf3, 2))
        assertEquals("\ue0d6\ue0d5\ue0dd", decode(0xf4, 15, 14, 22))
        assertThrows(IllegalArgumentException::class.java) { decode(1, 0xf5) }
        assertThrows(IllegalArgumentException::class.java) { decode(0xf4, 26) }
        assertThrows(IllegalArgumentException::class.java) { decode(0xf5, 96) }
        assertThrows(IllegalArgumentException::class.java) { decode(0xfd) }
    }

    @Test fun perfectDarkExcludesTrainingAndTheEntryFilm() {
        val d = profile("NPDJ")
        val names = PagePlan.of(d).names
        val row = names.map {
            when (it) {
                "stage", "selected" -> 48
                "tick", "ammoType" -> 1
                "frame" -> 528
                "player" -> 2149602032L.toInt()
                "objective" -> 2152663184L.toInt()
                "update", "clip", "capacity" -> 8
                "spare1" -> 72
                "weapon" -> 3
                "switch" -> 255
                else -> 0
            }
        }.toIntArray()
        fun read() = PageRules.values(d, names, row, emptySet())
        assertEquals(72, read()?.get("spare1"))
        row[names.indexOf("update")] = 0
        assertEquals(PageRules.HELD, read())
        row[names.indexOf("update")] = 8
        row[names.indexOf("tick")] = 6
        assertNull(read())
        row[names.indexOf("tick")] = 1
        row[names.indexOf("stage")] = 38
        assertNull(read())
    }

    @Test fun boardSceneTablesRequireMatchingBoardNumbers() {
        val tables = mapOf(
            "CLBJ" to (54..61).toList(),
            "NMWJ" to listOf(62, 65, 67, 69, 71, 73),
            "NMVJ" to (72..76).toList()
        )
        for ((code, scenes) in tables) {
            val d = profile(code)
            val names = PagePlan.of(d).names
            fun sample(board: Int, scene: Int): Map<String, Int>? {
                val row = names.map { key ->
                    when (key) {
                        "board" -> board
                        "scene" -> scene
                        "turn" -> 1
                        "total" -> 20
                        else -> when {
                            key.startsWith("face") -> key.last().digitToInt()
                            key.startsWith("coins") -> 10
                            key.startsWith("slot") -> 255
                            else -> 0
                        }
                    }
                }
                return PageRules.values(d, names, row.toIntArray(), emptySet())
            }
            for ((board, scene) in scenes.withIndex()) {
                assertEquals(code, board, sample(board, scene)?.get("board"))
                assertNull(code, sample(board, scenes[(board + 1) % scenes.size]))
            }
            assertNull(code, sample(0, 119))
        }
    }
}
