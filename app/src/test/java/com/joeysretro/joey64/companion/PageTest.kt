package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class PageTest {
    @Test fun fruitBookAcceptsTheOpeningCourseButNotItsIntroOrMismatchedFruit() {
        val spec = JSONObject(File("src/main/assets/companion/NYSE.json").readText())
        val plan = PagePlan.of(spec)
        fun book(mode: Int, table: Int, melons: Int = 0): Map<String,Int>? {
            val row = mapOf("mode" to mode, "table" to table, "anchor" to 35084,
                "fruit" to 1, "enemies" to 1, "coins" to 1, "eaten" to 1,
                "slot0" to 0, "melons" to melons)
            return PageRules.values(spec, plan.names, plan.names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        }
        assertNotNull(book(2, 14))
        assertEquals(1, book(3, 15)?.get("fruit"))
        assertNull(book(1, 14))
        assertNull(book(3, 14))
        assertNull(book(2, 15))
        assertNull(book(3, 15, melons = 1))
    }

    @Test fun offRoadCountdownNeedsRacePlayEvenWhenOtherScreensCountDown() {
        val spec = JSONObject(File("src/main/assets/companion/NOFE.json").readText())
        val names = PagePlan.of(spec).names
        fun page(time: Int, race: Int, phase: Int, pause: Int = 0, match: Int = 0): Map<String, Int>? {
            val row = mapOf("time" to time, "race" to race, "phase" to phase, "pause" to pause, "match" to match)
            return PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
        }
        assertEquals(42, page(42, 1, 2)?.get("time"))
        assertEquals(19, page(19, 1, 2)?.get("time"))
        assertEquals(1, page(20, 1, 2, pause = 1)?.get("@paused"))
        assertNull(page(15, 0, 1)) // course selection
        assertNull(page(20, 0, 1)) // continue timer
        assertNull(page(0, 0, 2)) // finish
        assertNull(page(30, 1, 1))
        assertEquals(35, page(35, 0, 0, match = 1)?.get("time"))
    }

    @Test fun opponentLabelsRequireKnownArtworkAtTheSameAddress() {
        for (code in listOf("NA2J", "NF9E")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val original = ByteArray(16)
            val alternate = original.copyOf().also { it[12] = 2 }
            fun hash(bank: ByteArray) = java.security.MessageDigest.getInstance("SHA-256")
                .digest(bank).joinToString("") { "%02x".format(it) }
            val variants = spec.getJSONObject("artVariants")
            assertEquals(1, variants.length())
            assertTrue(variants.keys().next() != spec.getString("artSha256"))
            assertEquals(0, variants.getInt(variants.keys().next()))
            spec.put("artSha256", hash(original))
            spec.put("artVariants", JSONObject().put(hash(alternate), 0))
            assertSame(original, PageArtwork.verifiedBank(spec, original))
            assertSame(alternate, PageArtwork.verifiedBank(spec, alternate))
            alternate[0] = 1
            assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, alternate) }
        }
    }

    @Test fun airportTankFollowsTheActivePlayerInsteadOfAnEnemyInThePreviousSlot() {
        val spec = JSONObject(File("src/main/assets/companion/NBQE.json").readText())
        val plan = PagePlan.of(spec)
        val offsets = mapOf("x" to 8, "z" to 12, "tank" to 0x1d0, "gun" to 0x1f4, "ammo" to 0x1f8)
        for ((field, offset) in offsets) {
            val i = plan.names.indexOf(field) * PagePlan.STRIDE
            assertEquals(0x2360b8, plan.rows[i])
            assertEquals(1, plan.rows[i+8])
            assertEquals(offset, plan.rows[i+9])
        }
        val owner = plan.names.indexOf("tank") * PagePlan.STRIDE
        assertEquals(0x80235f00.toInt(), plan.rows[owner+2])
        assertEquals(0x80235f00.toInt(), plan.rows[owner+3])
        fun accepts(actor: Int, gun: Int, owner: Int = 0x80235f00.toInt()): Boolean {
            val row = mapOf("actor" to actor, "gun" to gun, "tank" to owner,
                "ammo" to 100, "score" to 325, "defeated" to 5)
            val data = plan.names.map { row[it] ?: 0 }.toIntArray()
            val within = row.all { (key, value) -> // the limits the host checks as it reads
                val at = plan.names.indexOf(key) * PagePlan.STRIDE
                value in plan.rows[at+2]..plan.rows[at+3]
            }
            return within && PageRules.values(spec, plan.names, data, emptySet()) != null
        }
        assertTrue(accepts(0x801ad128.toInt(), 352))
        assertTrue(accepts(0x801b3118.toInt(), 379))
        assertTrue(accepts(0x801b35e4.toInt(), 381))
        assertTrue(accepts(0x801ae458.toInt(), 347))
        assertTrue(accepts(0x801afc54.toInt(), 358))
        // the actor points back to the first player's own record; another tank's points elsewhere
        assertTrue(!accepts(0x801b35e4.toInt(), 381, 0x80235d00.toInt()))
        assertTrue(!accepts(0x801b35e4.toInt(), 381, 0))
        assertTrue(!accepts(0, 381))
    }

    @Test fun gretzky98AcceptsThreeSkaterRostersWithTheSameClubChecks() {
        val spec = JSONObject(File("src/main/assets/companion/NW8E.json").readText())
        val plan = PagePlan.of(spec)
        fun range(key: String): IntRange {
            val i = plan.names.indexOf(key) * PagePlan.STRIDE
            return plan.rows[i+2]..plan.rows[i+3]
        }
        for (side in listOf("left", "right")) {
            assertEquals(3..5, range(side + "Count"))
            assertEquals(0..25, range(side))
            assertEquals(0x80200008.toInt()..0x8020080a.toInt(), range(side + "Roster"))
        }
        assertEquals(30..30, range("teams"))
        assertEquals(1..3, range("period"))
    }

    @Test fun alternateCopiesSelectTheirSeparateCaptionBanks() {
        fun captions(code: String, sum: String) = requireNotNull(PageCopies.select(
            JSONObject(File("src/main/assets/companion/$code.json").readText()), sum
        )).getJSONArray("captions")

        val worlds = captions("NBKE", "f9ad43f64c3a38b0ca4067e24f570dcb8f3f8fec077c5c342484bcbec7ff6d22")
            .getJSONObject(0).getJSONArray("deflate")
        assertEquals(0xf9faa4, worlds.getInt(0))
        assertEquals(29901, worlds.getInt(1))
        val stadium = captions("NPOE", "a2dc9d14bae5035bda8a7ca05b9c16e61bb5a19be5e707dd6f6e1fe98ceba4ea")
        assertEquals(0x796650, stadium.getJSONObject(0).getJSONArray("stringList").getInt(0))
        assertEquals(0x796dd8, stadium.getJSONObject(1).getJSONArray("stringList").getInt(0))
    }

    @Test fun ocarinaRevisionsMoveTheSaveAndTheCurrentSceneIndependently() {
        val catalog = JSONObject(File("src/main/assets/companion/CZLE.json").readText())
        for ((digest, hp, actor) in listOf(
            Triple("fb87a0dac188f9292c679da7ac6f772acebe6f68e27293cfc281fc8636008db0", "11a7c0", "1dabf0"),
            Triple("49acd3885f13b0730119b78fb970911cc8aba614fe383368015c21565983368d", "11acb0", "1db2f0")
        )) {
            val profile = requireNotNull(PageCopies.select(catalog, digest))
            val fields = profile.getJSONObject("fields")
            assertEquals(hp, fields.getJSONArray("hp").getString(0))
            assertEquals(actor, fields.getJSONArray("actor").getString(0))
            assertEquals(profile.getJSONArray("banks").getJSONObject(3).getString("offset"),
                profile.getJSONObject("instrumentOffsets").getString("icons"))
            val keys = PagePlan.of(profile).names
            val values = keys.associateWith { if (it.startsWith("slot")) 255 else 0 }.toMutableMap()
            values.putAll(mapOf("actor" to 767, "scene" to 52, "hp" to 48, "max" to 48, "rupees" to 17))
            fun page() = PageRules.values(profile, keys, keys.map { values.getValue(it) }.toIntArray(), emptySet())
            assertEquals(17, page()?.get("rupees"))
            values["paused"] = 6
            assertEquals(PageRules.HELD, page())
            values["paused"] = 0
            assertEquals(48, page()?.get("hp"))
        }
    }

    @Test fun dungeonUsesTheFirstOccupiedSlotEvenWithNoLootOrExperience() {
        val spec = JSONObject(File("src/main/assets/companion/NGXE.json").readText())
        val names = PagePlan.of(spec).names
        val values = names.associateWith { if (it.startsWith("health_")) -1 else 0 }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        assertNull(page())
        val stats = listOf(listOf(80,120,160,90), listOf(130,130,100,130),
            listOf(150,115,90,120), listOf(100,145,100,80))
        for (slot in 3 downTo 0) {
            values["health_$slot"] = 500
            for ((j,key) in listOf("strength","speed","magic","armour").withIndex())
                values["${key}_$slot"] = stats[slot][j]
            val result = requireNotNull(page())
            assertEquals(stats[slot][0], result["strength"])
            assertEquals(500, result["health"])
            assertEquals(0, result["keys"])
            assertEquals(0, result["exp"])
            assertNull(result["max"])
        }
        for ((i, pair) in listOf(13 to 680, 1 to 500, 9 to 0, 2 to 80, 3 to 120, 4 to 90, 5 to 160).withIndex()) {
            values["tag$i"] = pair.first shl 16
            values["value$i"] = pair.second
        }
        assertEquals(680, page()?.get("max"))
        values["value1"] = 499
        assertNull(page()?.get("max"))
        values["turbo_0"] = 101
        assertNull(page())
    }

    @Test fun harvestUsesTheGridWhenTerrainIsUnavailableOrOutOfBounds() {
        val spec = JSONObject(File("src/main/assets/companion/NBHE.json").readText())
        val names = PagePlan.of(spec).names
        val plan = PagePlan.of(spec)
        for ((axis, offset) in mapOf("px" to 76, "alt" to 80, "pz" to 84)) {
            val i = plan.names.indexOf(axis) * PagePlan.STRIDE
            assertEquals(0x52b20, plan.rows[i])
            assertEquals(1, plan.rows[i+8])
            assertEquals(offset, plan.rows[i+9])
        }
        fun page(level: Int, x: Float, z: Float, h: Float, world: Int = 1): Map<String, Int>? {
            val row = mapOf("world" to world, "level" to level, "px" to x.toBits(), "pz" to z.toBits(), "alt" to h.toBits())
            return PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
        }
        assertNull(page(0,0f,0f,0f))
        assertEquals(1, page(12017719,-4913f,-10660f,422f)?.get("@terrain"))
        assertNull(requireNotNull(page(12017719,8500f,0f,500f))["@terrain"])
        assertNull(requireNotNull(page(42,400f,-900f,0f))["@terrain"])
        assertNull(requireNotNull(page(12017719,400f,-900f,0f,2))["@terrain"])
        assertNull(requireNotNull(page(0x21a961ae,25180f,26201f,555f,5))["@terrain"])
    }

    @Test fun foundryScoreAndBestBelongToTheActiveSkater() {
        val spec = JSONObject(File("src/main/assets/companion/N3TE.json").readText())
        val fields = spec.getJSONObject("fields")
        val keys = fields.keys().asSequence().toList()
        val row = keys.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["ticks"] = 976
        row["score"] = 210
        row["best"] = 120
        for (base in listOf(2149398776, 2149393536, 2149392648)) {
            row["player"] = base.toInt()
            row["owner"] = base.toInt()
            assertEquals(120, page()?.get("best"))
            row["hold"] = 1
            assertEquals(PageRules.HELD, page())
            row["hold"] = 0
            assertEquals(2611, page()?.get("remaining"))
            row["owner"] = base.toInt() + 8
            assertNull(page())
        }
    }

    @Test fun strikeAmmoReturnsWhenTheMapClosesWithTheNewFlightStatus() {
        val spec = JSONObject(File("src/main/assets/companion/NCEE.json").readText())
        val fields = spec.getJSONObject("fields")
        val keys = fields.keys().asSequence().toList()
        val row = keys.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["guns"] = 1178
        row["rockets"] = 38
        row["briefing"] = 1
        assertEquals(PageRules.HELD, page())
        row["briefing"] = 0
        assertEquals(1178, page()?.get("guns"))
        row["flying"] = 327954
        for (ammo in listOf(1121, 1091)) {
            row["missionMap"] = 1
            assertEquals(PageRules.HELD, page())
            row["missionMap"] = 0
            row["guns"] = ammo
            row["rockets"] = 27
            assertEquals(ammo, page()?.get("guns"))
            assertEquals(27, page()?.get("rockets"))
        }
        row["flying"] = 262418
        assertNull(page())
    }

    @Test fun hangarScoreRequiresTheSelectedSkaterAsOwner() {
        val spec = JSONObject(File("src/main/assets/companion/NTQE.json").readText())
        val fields = spec.getJSONObject("fields")
        val keys = fields.keys().asSequence().toList()
        val row = keys.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["score"] = 500
        for (player in listOf(2149351648, 2149332656, 2149332376)) {
            row["player"] = player.toInt()
            row["owner"] = player.toInt()
            assertEquals(500, page()?.get("score"))
            row["ticks"] = 393
            row["hold"] = 1
            assertEquals(PageRules.HELD, page())
            row["hold"] = 0
            assertEquals(3194, page()?.get("remaining"))
            row["owner"] = player.toInt() + 8
            assertNull(page())
            row["player"] = player.toInt() + 8
            assertNull(page())
        }
    }

    @Test fun adventureMapsFollowTheLoadedGridAcrossRooms() {
        for (code in listOf("NBME", "NBMP", "NBMJ")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            val keys = plan.names
            val row = keys.associateWith { 0 }.toMutableMap()
            val packed = java.nio.ByteBuffer.allocate(5 + 3123 * 6)
            packed.put(5, 6).put(6, 4)
            row["roomHeader"] = 0x604
            row["play"] = 1
            row["timer"] = 538
            row["lives"] = 2
            for (world in 0..5) {
                row["world"] = world
                row["stage"] = world % 4
                row["roomId"] = world + 1
                row["mapSize"] = (world + 1) shl 24
                packed.put(0, (world + 1).toByte())
                val pictures = setOf(BombBase.cartridge(packed))
                fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), pictures)
                assertEquals(538, page()?.get("timer"))
                row["cell0"] = 1
                assertNull(page())
                row["cell0"] = 0
                row["layer$world"] = 2
                assertNull(page())
                row["layer$world"] = 0
                row["play"] = 0
                assertNull(page())
                row["play"] = 1
                row["pause"] = 1
                assertEquals(PageRules.HELD, page())
                row["pause"] = 0
            }
        }
    }

    @Test fun compactRoomChecksBothCoordinates() {
        val spec = JSONObject(File("src/main/assets/companion/NBME.json").readText())
        val keys = PagePlan.of(spec).names
        val row = keys.associateWith { 0 }.toMutableMap()
        row.putAll(mapOf("roomHeader" to 0x202, "mapSize" to 0x03100008, "play" to 1, "timer" to 100))
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), setOf("small/0/0"))
        row["pz"] = 750f.toBits()
        for ((axis, edge) in listOf("px" to 3150f, "pz" to 2350f)) {
            row[axis] = (edge + 1f).toBits()
            assertNull(page())
            row[axis] = edge.toBits()
            assertNotNull(page())
        }
    }

    @Test fun fieldRequiresAnActiveMemberAndOnlyChecksTheSelectedTeam() {
        val profile=JSONObject(File("src/main/assets/companion/NP3E.json").readText())
        val fields=profile.getJSONObject("fields")
        val keys=fields.keys().asSequence().toList()
        val values=keys.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        val slots=profile.getJSONObject("allowed").getJSONArray("active")
        fun page(pictures:Set<String>)=PageRules.values(profile,keys,keys.map { values.getValue(it) }.toIntArray(),pictures)
        values["battle"]=profile.getJSONObject("allowed").getJSONArray("battle").getInt(0)
        for (size in 1..6) {
            values["party"]=size
            val portraits=(0 until size).map { "face$it" }.toSet()
            for (i in 0 until size) {
                values["species$i"]=i+1
                values["level$i"]=10
                values["cap$i"]=10
                values["hp$i"]=0
                values["move${i}0"]=1
            }
            for (i in 0..5) {
                values["active"]=slots.getInt(i)
                if (i<size) assertEquals(size,page(portraits)?.get("party"))
                else assertNull(page(portraits))
            }
            values["active"]=slots.getInt(0)
            assertNull(page(portraits-"face0"))
            values["hp0"]=11
            assertNull(page(portraits))
        }
    }

    @Test fun onlyTheMatchingOverlayClearsAReusedWord() {
        val rules = spec(""","compute":{"word":["zeroWhen","hp","cap",5]},"allowed":{"word":[0,2]}""")
        assertEquals(0, values(rules, 3, 5)?.get("word"))
        assertEquals(2, values(rules, 2, 6)?.get("word"))
        assertNull(values(rules, 3, 6))
    }

    @Test fun capacityChangesAtUpgradeThreshold() {
        val rules = spec(""","compute":{"maximum":["threshold","hp",3,255,383]}""")
        assertEquals(255, values(rules, 2, 5)?.get("maximum"))
        assertEquals(383, values(rules, 3, 5)?.get("maximum"))
    }

    @Test fun aBagOpensTheNextSlotsOnlyWhileItIsHeld() {
        val rules = spec(""","compute":{"s0":["plus","hp",0],"s1":["plus","cap",0],"bag":["holds","s",2,5]}""")
        assertEquals(1, values(rules, 3, 5)?.get("bag"))
        assertEquals(0, values(rules, 3, 6)?.get("bag"))
        val row = (0..19).associate { "pack$it" to it + 1 }
        assertEquals((1..10).toList(), BattleBook.items(row))
        assertEquals((1..10).toList(), BattleBook.items(row + ("bag" to 0)))
        assertEquals((1..20).toList(), BattleBook.items(row + ("bag" to 1)))
    }

    private fun files(folder: String) = File("src/$folder/assets/companion").listFiles().orEmpty().toList()
    /** Every game's: those in the app, and those still being checked, which only a debug build has. */
    private val profiles = (files("main") + files("debug")).sortedBy { it.name }

    /** A page ships once it is checked at the start, middle and end of the game, in a menu and in a film: its file goes from src/debug to src/main, with a line in companion-whole.tsv. */
    @Test fun onlyListedGamesAreInTheApp() {
        val whole = File("src/test/resources/companion-whole.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }.associate { "${it[0]}.json" to it[1] }
        assertEquals("not on the list, or listed without its file, or another version",
            whole.toSortedMap(), files("main").associate { it.name to JSONObject(it.readText()).getString("sha256") }.toSortedMap())
        assertEquals("a game in both folders", emptySet<String>(), files("main").map { it.name }.toSet() intersect files("debug").map { it.name }.toSet())
        val elsewhere = File("src").listFiles()!!.map { it.name }.filter { it != "main" && it != "debug" && files(it).isNotEmpty() }
        assertEquals("pages in another build's assets", emptyList<String>(), elsewhere)
    }

    /** companion.h's check(): a plan it turns down means a game without a page, so none of ours may be. */
    private fun fault(p: IntArray): String? {
        val memory = 0x800000L
        if (p.isEmpty() || p.size % PagePlan.STRIDE != 0 || p.size > 320 * PagePlan.STRIDE) return "size ${p.size}"
        var art = 0; var ranges = 0; var planes = 0
        var title = false; var tiles = 0; var titleBytes = 0
        for (r in 0 until p.size / PagePlan.STRIDE) {
            val f = p.copyOfRange(r * PagePlan.STRIDE, (r + 1) * PagePlan.STRIDE)
            val at = f[0].toLong(); val width = f[1]
            if (width == 0) {
                val length = f[2]; val step = f[3]
                if (f[4] == 5) {
                    if (!title || step != 0 || length <= 0 || length % 4 != 0 || at < 0 || at % 4 != 0L ||
                        at > memory-length || ++tiles > 96 || length > 528*1024-titleBytes) return "tile $r"
                    titleBytes += length
                    continue
                }
                if (tiles > 0) return "scene after title"
                if (length <= 0 || length % 4 != 0 || at < 0 || at % 4 != 0L || at > memory - length || ++ranges > 48) return "range $r"
                if (step != 0 && (step !in 8..256 || step % 4 != 0 || length % 8 != 0 || at + (length / 8 - 1L) * step > memory - 8)) return "step $r"
                art += length
                if (art > 96 * 1024) return "pictures $art"
                continue
            }
            if (ranges > 0 || title) return "a value after a range or title indicator $r"
            if (f[4] == 5) {
                if (r == 0 || width != 4 || planes > 0 || f[0] == f[6] || f[10] !in 0..1) return "indicator $r"
                for (k in listOf(0,6,8).take(2+f[10]))
                    if (f[k] < 0 || f[k] > memory-4 || f[k]%4 != 0) return "indicator address $r"
                title = true
                continue
            }
            if (f[4] == 4) { if (++planes > 1 || width != 4 || f[5] != -1 || f[8] != 0) return "map $r"
                for (k in listOf(6, 7, 9)) if (f[k] < 0 || f[k] % 4 != 0 || f[k] > memory - (if (k == 9) 1024 else 4096)) return "map $r" }
            if (f[4] == 3 && (width != 2 || f[5] != -1 || f[8] != 0 || f[6] !in 1..30 || f[7] !in 2..256 || f[7] % 2 != 0 ||
                    at + (f[6] - 1L) * f[7] > memory - 2 || f[9] !in 1..65535 || f[10] and f[9].inv() != 0)) return "flags $r"
            if (width !in listOf(1, 2, 4) || at < 0 || at > memory - width || at % width != 0L || f[5] >= r || f[5] < -1 || f[8] !in 0..PagePlan.MAX_DEPTH) return "row $r"
        }
        return if (title && tiles == 0) "no title tiles" else null
    }

    @Test fun everyExtraCopyHasItsOwnExactPlan() {
        val known = mutableSetOf<String>()
        for (file in profiles) {
            val catalog = JSONObject(file.readText())
            val original = catalog.getString("sha256")
            assertTrue(known.add(original))
            assertSame(catalog, PageCopies.select(catalog, original))
            val extra = catalog.optJSONObject("copies") ?: continue
            for (sum in extra.keys()) {
                assertTrue(known.add(sum))
                val copy = requireNotNull(PageCopies.select(catalog, sum))
                assertEquals(sum, copy.getString("sha256"))
                assertEquals(original, catalog.getString("sha256"))
                assertNull(file.name, fault(PagePlan.of(copy).rows))
            }
        }
    }

    @Test fun diddyRevisionRequiresAllAddressesAndAnExactDigest() {
        val original = JSONObject(File("src/main/assets/companion/NDYE.json").readText())
        val sum = "7de1a8fb2a9558cfc3d9ad4497df698c1e89cf7095ac1531557df2af40ba8bcf"
        assertNull(PageCopies.select(original, sum.dropLast(1) + "0"))
        val copy = requireNotNull(PageCopies.select(original, sum))
        val fields = original.getJSONObject("fields")
        assertEquals("11aeec", fields.getJSONArray("fruit").getString(0))
        assertEquals("11b46c", copy.getJSONObject("fields").getJSONArray("fruit").getString(0))
        val names = "racers driver highlight fruit lap limit active loading pause countdown world kind ticks0 ticks1 ticks2 balloons course".split(" ")
        val race = intArrayOf(8,0,8,2,0,3,1,0,0,0,1,0,1585,0,0,0,5)
        val live = requireNotNull(PageRules.values(copy, names, race, emptySet()))
        assertEquals(8, live["highlight"])
        assertEquals(1, live["current"])
        assertEquals(2, live["fruit"])
        fields.getJSONArray("fruit").put(0, "bad")
        assertTrue(runCatching { PageCopies.select(original, sum) }.isFailure)
    }

    @Test fun everyGameFileHolds() {
        assertTrue(profiles.size > 100)
        val bad = profiles.mapNotNull { f ->
            try {
                val spec = JSONObject(f.readText())
                val plan = PagePlan.of(spec)
                when {
                    spec.optJSONObject("logo")?.has("resident") == true && plan.title == null -> "title missing"
                    !f.name.matches(Regex("[A-Z0-9]{4}\\.json")) -> "name"
                    !spec.getString("sha256").matches(Regex("[0-9a-f]{64}")) -> "sum"
                    spec.has("chunks") && !spec.getString("artSha256").matches(Regex("[0-9a-f]{64}")) -> "picture sum"
                    spec.getJSONArray("page").length() == 0 -> "empty"
                    else -> fault(plan.rows)
                }
            } catch (e: Exception) { "$e" }?.let { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), bad)
        assertEquals("each cartridge once", profiles.size, profiles.map { JSONObject(it.readText()).getString("sha256") }.toSet().size)
    }

    private fun rom(size: Int = 0x21000): ByteArray = ByteArray(size) { (it * 31 + it / 251).toByte() }.also {
        byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(it); "NTSE".toByteArray().copyInto(it, 0x3b) }
    private fun file(b: ByteArray) = File.createTempFile("page", ".rom").also { it.deleteOnExit(); it.writeBytes(b) }
    private fun sum(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test fun theCartridgeInAnyByteOrder() {
        val z = rom()
        val v = ByteArray(z.size) { z[it xor 1] }; val n = ByteArray(z.size) { z[it xor 3] }
        for (f in listOf(z, v, n).map(::file)) {
            assertEquals("NTSE", RomImage.code(f))
            val (all, bytes) = RomImage.read(f, 0, null) { false }!!
            assertEquals(sum(z), all); assertArrayEquals(z, bytes)
            // Only a part is kept, across two blocks, and the sum is still the whole's.
            val (again, part) = RomImage.read(f, 0xfff0, 0x40) { false }!!
            assertEquals(sum(z), again); assertArrayEquals(z.copyOfRange(0xfff0, 0x10030), part)
            assertEquals(0, RomImage.read(f, 0, 0) { false }!!.second.size)
        }
    }

    @Test fun aCartridgeIsReadOnlyWithMemoryToSpare() {
        val mb = 1024L * 1024
        assertTrue(RomImage.fits(64 * mb, 112 * mb))
        assertTrue(!RomImage.fits(64 * mb, 112 * mb - 1))
        assertTrue(!RomImage.fits(64 * mb, 20 * mb))
        assertTrue(RomImage.fits(0, RomImage.SPARE))
        assertTrue(!RomImage.fits(0, RomImage.SPARE - 1))
    }

    @Test fun whatIsNoCartridge() {
        assertNull(RomImage.code(file(ByteArray(0x2000))))
        assertNull(RomImage.code(file(rom().copyOf(0x80))))
        assertNull(RomImage.code(file(rom().also { it[0x3c] = '/'.code.toByte() }))) // never a path
        assertNull(RomImage.code(File("no such file")))
        assertNull("stopped", RomImage.read(file(rom()), 0, null) { true })
    }

    /** Another version of a game has the same code and other bytes: its sum isn't the profile's. */
    @Test fun anotherVersionHasAnotherSum() {
        val a = rom(); val b = rom().also { it[0x20000] = (it[0x20000] + 1).toByte() }
        assertEquals(RomImage.code(file(a)), RomImage.code(file(b)))
        assertTrue(RomImage.read(file(a), 0, 0) { false }!!.first != RomImage.read(file(b), 0, 0) { false }!!.first)
    }

    private fun spec(more: String) = JSONObject("""{"fields":{"hp":["100",4,0,99],"cap":["104",4,1,99]},"banks":[],"page":[["bar",0,0,10,"hp","cap"]]$more}""")
    private fun values(spec: JSONObject, vararg n: Int, pictures: Set<String> = emptySet()) = PageRules.values(spec, listOf("hp", "cap"), n, pictures)

    @Test fun valuesThatContradictShowNothing() {
        val s = spec("")
        assertEquals(mapOf("hp" to 5, "cap" to 10), values(s, 5, 10))
        assertNull(values(s, 11, 10))
        val allowed = spec(""","allowed":{"cap":[10,20]}""")
        assertNotNull(values(allowed, 5, 20)); assertNull(values(allowed, 5, 15))
        assertEquals(6, values(spec(""","compute":{"next":["plus","hp",1]}"""), 5, 10)!!["next"])
        // A rule that can't be worked out, for a moment or for good: nothing, and no crash.
        assertNull(values(spec(""","compute":{"next":["tickHundredths","hp",0]}"""), 5, 10))
        assertNull(values(spec(""","compute":{"next":["no such rule","hp"]}"""), 5, 10))
        assertNull(PageRules.values(s, listOf("hp", "cap"), intArrayOf(5), emptySet()))
    }

    @Test fun onlyAPlainCasualPlayHasOne() {
        fun may(wanted: Boolean = true, playing: Boolean = true, room: Boolean = false, hardcore: Boolean = false, disk: Boolean = false) =
            GamePage.may(wanted, playing, room, hardcore, disk)
        assertTrue(may())
        assertTrue(listOf(may(wanted = false), may(playing = false), may(room = true), may(hardcore = true), may(disk = true)).none { it })
    }

    @Test fun aDamagedFileIsNoPlan() {
        for (bad in listOf("""{"page":[]}""", """{"fields":{"hp":["100",4]},"page":[]}""", """{"fields":{"hp":["xyz",4,0,1]},"page":[]}""",
            """{"fields":{"a":["100",4,0,1,["b",0,4]],"b":["104",4,0,1,["a",0,4]]},"page":[]}"""))
            assertTrue(bad, runCatching { PagePlan.of(JSONObject(bad)) }.isFailure)
    }
}
