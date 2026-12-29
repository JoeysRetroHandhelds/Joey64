package com.joeysretro.joey64.video

import com.joeysretro.joey64.cheats.Cheat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automatic widescreen's no-stacking guard (CX-1220-070): each start path decided as MainActivity.prepareGame does. */
class AutoWideTest {
    private val kart = "3a67d9986f54eb282924fca4cd5f6dff"
    private val paper = "a722f8161ff489943191330bf8416496"
    private val other = "0123456789abcdef0123456789abcdef"
    private val wideCode = "8133B4D6 3FE3"
    private fun lists(withCode: Boolean) = mapOf("project64" to listOfNotNull(
        if (withCode) Cheat("16:9 Widescreen", listOf(wideCode), emptyList(), null, setOf("widescreen"), "project64") else null,
        Cheat("Infinite Lives", listOf("8033B21E 0064"), emptyList(), null, setOf("none"), "project64")))

    /** One start: the row, the game's lists, the user's cheats; as prepareGame (gameExtras, then AutoWide). */
    private fun start(md5: String?, row: String, withCode: Boolean, user: List<String> = emptyList(),
                      room: Boolean = false, devEnv: Boolean = false, gameCode: String? = "NSME", fps: String = "off", hardcore: Boolean = false): ExtrasOn {
        val v = VideoSettings(mapOf(VideoKey.Widescreen to row, VideoKey.Fps to fps))
        val x = if (row == "off" && fps == "off") ExtrasOn.NONE
            else ExtrasOn.withOwnMode(ExtrasOn.of(GameExtras.from(lists(withCode), "635A2BFF-8B022326-45"), v, false), gameCode, v, false, md5)
        val d = AutoWide.decide(md5, v[VideoKey.Widescreen], x, user, x.wideCodes, room, devEnv, hardcore)
        return ExtrasOn.withUserCode(AutoWide.shaped(x, d), user)
    }

    @Test fun goldenEyeGetsOursInsteadOfTheWatchsOption() {
        assertEquals(5, AutoWide.PART_GAMES.size); assertEquals(24, AutoWide.OVER_OWN.size); assertFalse(AutoWide.overOwn(null)); assertFalse(AutoWide.overOwn(other))
        for ((n, id) in AutoWide.PART_GAMES.keys.withIndex()) {
            assertTrue(AutoWide.overOwn(id)); assertTrue(AutoWide.QUALIFIED.getValue(id).startsWith("GoldenEye 007")); val code = "NGE" + "JEPJE"[n]
            for (hardcore in listOf(false, true)) {
                val e = start(id.uppercase(), GameExtras.ALL, withCode = true, gameCode = code, hardcore = hardcore)
                assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape); assertTrue(AutoWide.cameraWords(e).isEmpty())
                assertFalse(OwnWideNote.due(e, VideoSettings(mapOf(VideoKey.Widescreen to GameExtras.ALL)), emptyList(), room = false, hidden = false))
            }
            // Off, in a room or with GLideN64: 4:3, as any game on the list; a code left on in Cheats is the code's alone
            for (e in listOf(start(id, "off", withCode = false, gameCode = code), start(id, GameExtras.ALL, withCode = false, room = true, gameCode = code))) {
                assertFalse(e.autoWide); assertFalse(e.ownMode); assertNull(e.shape)
            }
            val user = start(id, GameExtras.ALL, withCode = true, user = listOf(wideCode), gameCode = code)
            assertFalse(user.autoWide); assertFalse(user.ownMode); assertEquals(16 to 9, user.shape)
        }
        // A hack of it isn't on the list: the watch's option, as before. So are the other games with one of their own.
        assertTrue(start(other, GameExtras.ALL, withCode = false, gameCode = "NGEE").ownMode)
        for ((id, name) in AutoWide.QUALIFIED) if (!AutoWide.overOwn(id)) assertTrue(name, start(id, GameExtras.ALL, withCode = false, gameCode = "NB7E").ownMode)
    }

    private val rare = mapOf("772cc6eab2620d2d3cdc17bbc26c4f68" to "NJFE", "0bf64427cf68e49c70e9ec2c9d815209" to "NMLE", "7818696426c0a429fbfccc4efe8d5570" to "NRCE",
        "00e2920665f2329b95797a7eaabc2390" to "NFUE", "05194d49c14e52055df72a54d40791e1" to "NFUP", "40e98faa24ac3ebe1d25cb5e5ddf49e4" to "NB7E")
    private val southPark = "1730119b0455ef89c4e495dec8e950a5"
    @Test fun gamesWithAnOptionOfTheirOwnGetOursInstead() {
        for ((id, code) in rare) for (hardcore in listOf(false, true)) {
            val e = start(id, GameExtras.ALL, withCode = false, gameCode = code, hardcore = hardcore)
            assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape); assertEquals(0, AutoWide.cameraWords(e).size)
            val off = start(id, "off", withCode = false, gameCode = code, hardcore = hardcore)
            assertFalse(off.autoWide); assertNull(off.shape)
        }
    }

    @Test fun turokDrawsItsSkyToTheWideSidesAndIs43InHardcore() {
        val ids = AutoWide.QUALIFIED.filterValues { it.startsWith("Turok - Dinosaur Hunter") }.keys; assertEquals(4, ids.size)
        for (id in ids) {
            val e = start(id, GameExtras.ALL, withCode = false, gameCode = "NTUE"); assertTrue(e.autoWide); assertEquals(16 to 9, e.shape)
            val w = AutoWide.cameraWords(e).toList().chunked(3); assertEquals(2, w.size); assertEquals(0x30, w[1][0] - w[0][0])
            for ((_, own, wide) in w) {
                val half = Double.fromBits(own.toLong() and 0xFFFF shl 48); val ours = Double.fromBits(wide.toLong() and 0xFFFF shl 48); assertEquals(0.5, half, 0.0)
                // 47.5 degrees from top to bottom: past the wide picture's side, and less than a fifth past it
                val side = Math.tan(Math.toRadians(47.5 / 2)) * 16 / 9; val cone = Math.tan(Math.toRadians(47.5 * 4 / 3 * ours)); assertTrue(cone > side && cone < side * 1.2)
            }
            val h = start(id, GameExtras.ALL, withCode = false, gameCode = "NTUE", hardcore = true); assertTrue(AutoWide.offInHardcore(id)); assertFalse(h.autoWide); assertNull(h.shape)
        }
    }

    // (the note about an option of its own named one Turok 2 doesn't have)
    private val turok2 = mapOf("fad4da8e17ce12f68cdf29180cdd4a90" to "NT2E", "166221365db70d446c4206083d422dd1" to "NT2E", "c3005d76af42e929e5c67421a19f8235" to "NT2J")
    @Test fun turok2KeepsItsRoomsAtTheSidesAndIs43InHardcore() {
        for ((id, code) in turok2) {
            val e = start(id, GameExtras.ALL, withCode = false, gameCode = code)
            assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape)
            val w = AutoWide.cameraWords(e); assertEquals(3, w.size)
            assertEquals(Math.toRadians(0.5).toFloat(), Float.fromBits(w[1]), 1e-8f); assertEquals(Math.toRadians(0.5).toFloat() * 4 / 3, Float.fromBits(w[2]), 1e-8f)
            val h = start(id, GameExtras.ALL, withCode = false, gameCode = code, hardcore = true)
            assertTrue(AutoWide.offInHardcore(id)); assertFalse(h.autoWide); assertFalse(h.ownMode); assertNull(h.shape)
        }
    }

    private val kong = mapOf("9ec41abf2519fc386cadd0731f6e868c" to "NDOE", "118e9ce360b97a6f8dab2c9f30660bf5" to "NDOP", "5b677f4bf93d6578252fcad2c8ceb637" to "NDOJ")
    @Test fun donkeyKong64LooksForRoomsAsFarAsTheWidePictureGoes() {
        for ((id, code) in kong) {
            val e = start(id, GameExtras.ALL, withCode = false, gameCode = code)
            assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape)
            val all = AutoWide.cameraWords(e).toList().chunked(3); assertEquals(17, all.size); val w = all.take(9)
            assertEquals(17, all.map { it[0] }.toSet().size)
            // the view a third wider, the light made by the same code as it was, and the game's own Widescreen without effect
            val view = all[9][0]
            assertEquals(listOf(0, 4, 8, 12, 20, 52), all.subList(9, 15).map { it[0] - view })
            assertEquals(listOf(0x3C013F00, 0x44813000, 0x3C013FAB, 0x44814000, 0x46066002, 0x46087382), all.subList(9, 15).map { it[2] })
            assertEquals(1f, Float.fromBits(0x3FAB0000) * Float.fromBits(all[15][2] shl 16), 0.003f); assertEquals(0x3C013F80, all[15][1])
            assertEquals(listOf(view - 0x8C, 0x11000007, 0x10000007), all[16])
            for ((at, own, wide) in w) {                        // lh rt,0x270 / 0x274(camera) to addiu rt,zero,-40 / 360: the same register, the same side
                assertEquals(0, at and 3); assertEquals(0x21, own ushr 26); assertEquals(0x09, wide ushr 26); assertEquals(0, wide ushr 21 and 31)
                assertEquals(own ushr 16 and 31, wide ushr 16 and 31)
                assertEquals(if (own and 0xFFFF == 0x270) -40 else 360, wide.toShort().toInt()); assertTrue(own and 0xFFFF in listOf(0x270, 0x274))
            }
            val h = start(id, GameExtras.ALL, withCode = false, gameCode = code, hardcore = true)
            assertTrue(AutoWide.offInHardcore(id)); assertFalse(h.autoWide); assertFalse(h.ownMode); assertNull(h.shape)
        }
    }

    @Test fun southParkDrawsItsCloudsAndSceneryToTheWideSides() {
        val e = start(southPark, GameExtras.ALL, withCode = false, gameCode = "NDTE")
        assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape)
        val w = AutoWide.cameraWords(e).toList().chunked(3); assertEquals(4, w.size)
        assertTrue(w.take(3).all { it[1] == 0 }) // idle instructions, which empty memory looks like too: the fourth word shows the code is there
        assertEquals(0x4616C542, w[3][1]); assertEquals(w[3][1], w[3][2]); assertEquals(0x05C114, w[3][0])
        // the loaded register is the one the shape is multiplied by, from the address the first two make
        assertEquals(0x0A94EC, ((w[0][2] shl 16) + w[1][2].toShort()) and 0x7FFFFF); assertEquals(w[1][2] ushr 16 and 31, w[2][2] ushr 16 and 31)
        val h = start(southPark, GameExtras.ALL, withCode = false, gameCode = "NDTE", hardcore = true)
        assertTrue(AutoWide.offInHardcore(southPark)); assertFalse(h.autoWide); assertFalse(h.ownMode); assertNull(h.shape)
    }

    private val bond = listOf("9d58996a8aa91263b5cd45c385f45fe4", "34ab1dea3111a233a8b5c5679de22e83")
    @Test fun theWorldIsNotEnoughGetsOursInsteadOfItsOptionButNotInHardcore() {
        for ((id, at) in bond.zip(listOf(0x0381C0, 0x0385A0))) {
            val e = start(id, GameExtras.ALL, withCode = false, gameCode = "NO7E")
            assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(16 to 9, e.shape)
            assertEquals(listOf(at, 0x8E420050.toInt(), 0x3C02C356, at + 4, 0x8E430054.toInt(), 0x3C034356), AutoWide.cameraWords(e).toList())
            // Hardcore changes nothing in the game's memory: 4:3, as the rooms past the sides would be missing
            val h = start(id, GameExtras.ALL, withCode = false, gameCode = "NO7E", hardcore = true)
            assertFalse(h.autoWide); assertNull(h.shape); assertEquals(0, AutoWide.cameraWords(h).size)
        }
    }

    @Test fun perfectDarkGetsOursInsteadOfItsOptionButNotInHardcore() {
        val pd = AutoWide.OVER_OWN - AutoWide.PART_GAMES.keys - rare.keys - turok2.keys - kong.keys - bond.toSet() - southPark; val v = VideoSettings(mapOf(VideoKey.Widescreen to GameExtras.ALL))
        assertEquals(AutoWide.QUALIFIED.filterValues { it.startsWith("Perfect Dark") }.keys, pd); assertEquals(4, pd.size)
        for (id in pd) for (code in listOf("NPDE", "NPDP", "NPDJ")) {
            val e = start(id, GameExtras.ALL, withCode = true, gameCode = code)
            assertTrue(e.autoWide); assertFalse(e.ownMode); assertTrue(e.casualOnly); assertEquals(16 to 9, e.shape); assertEquals(43 * 3, AutoWide.cameraWords(e).size)
            // Hardcore (its lamps and rooms are changed in the game's memory), Off, a room: 4:3, and no pop-up about the game's own option
            for (x in listOf(e, start(id, GameExtras.ALL, withCode = false, gameCode = code, hardcore = true), start(id, "off", withCode = false, gameCode = code),
                             start(id, GameExtras.ALL, withCode = false, gameCode = code, room = true))) {
                assertFalse(OwnWideNote.due(x, v, emptyList(), room = false, hidden = false)); assertFalse(x.ownMode)
                if (x !== e) { assertFalse(x.autoWide); assertNull(x.shape) }
            }
        }
        assertTrue(start(other, GameExtras.ALL, withCode = false, gameCode = "NPDE").ownMode) // a hack of it: the game's option, as before
    }

    // Launch
    @Test fun launchWidensAQualifiedGameWithoutACode() {
        val e = start(paper, GameExtras.ALL, withCode = false)
        assertTrue(e.autoWide); assertEquals(16 to 9, e.shape); assertTrue(e.codeLines.isEmpty())
    }
    @Test fun widescreenRowNeverPicksACode() {
        // Since 2026-12-20 the row is automatic widescreen alone: the lists' code stays in Cheats for the user to turn on
        val e = start(kart, GameExtras.ALL, withCode = true)
        assertTrue(e.autoWide); assertNull(e.widescreenName); assertNull(e.widescreenLine); assertTrue(e.codeLines.isEmpty())
        assertEquals(listOf(wideCode), e.wideCodes)
    }
    @Test fun unlistedGameGetsNothingFromTheRow() {
        val e = start(other, GameExtras.ALL, withCode = true)
        assertFalse(e.autoWide); assertNull(e.shape); assertTrue(e.codeLines.isEmpty())
    }
    @Test fun listedNeedsTheList() {
        assertTrue(AutoWide.listed(kart.uppercase())); assertTrue(AutoWide.listed(paper))
        assertFalse(AutoWide.listed(other)); assertFalse(AutoWide.listed(null))
    }
    @Test fun launchNeverStacksOnACodeLeftOnInCheats() {
        // The row is Off for the code (so no picked code), but Widescreen auto with the code in Cheats: off
        val e = start(paper, GameExtras.ALL, withCode = true, user = listOf(wideCode.lowercase()))
        assertFalse(e.autoWide)
    }
    @Test fun aCodeOnInCheatsGivesThePictureItsShape() {
        for (md5 in listOf(kart, other)) {
            val e = start(md5, GameExtras.ALL, withCode = true, user = listOf(wideCode))
            assertFalse(e.autoWide); assertEquals(16 to 9, e.shape); assertTrue(e.codeLines.isEmpty())
            assertNull(start(other, GameExtras.ALL, withCode = true, user = listOf("8033B21E 0064")).shape)
        }
        // On a game with its own 16:9 mode the code fills the picture: no need for the game's option
        val own = start(other, GameExtras.ALL, withCode = true, user = listOf(wideCode), gameCode = "NGEE")
        assertEquals(16 to 9, own.shape); assertFalse(own.ownMode)
    }
    @Test fun aCodeTurnedOffMidGameGivesTheShapeBack() {
        val off = listOf("8033B21E 0064")
        for (md5 in listOf(kart, other)) for (code in listOf(null, "NGEE")) for (row in listOf(GameExtras.ALL, "off")) {
            val at = "$md5 $code $row"
            val plain = start(md5, row, withCode = true, user = off, gameCode = code, fps = "none")
            // Turned on and off again in a game started without it: as it started
            var e = ExtrasOn.withCheats(plain, off + wideCode)
            assertEquals(at, 16 to 9, e.shape); assertFalse(at, e.ownMode)
            repeat(3) {
                assertEquals(at, 16 to 9, ExtrasOn.withCheats(e, listOf(wideCode)).shape)   // another cheat off meanwhile
                e = ExtrasOn.withCheats(e, off); assertEquals(at, plain, e)
                e = ExtrasOn.withCheats(e, emptyList()); assertEquals(at, plain, e)
                e = ExtrasOn.withCheats(e, listOf(wideCode))
            }
            // Started with it on: automatic widescreen stays off for this play, so without the code a 4:3 picture, or the game's own 16:9 mode's
            val on = start(md5, row, withCode = true, user = listOf(wideCode), gameCode = code, fps = "none")
            assertEquals(at, 16 to 9, on.shape)
            val then = ExtrasOn.withCheats(on, emptyList())
            assertEquals(at, if (code != null && row != "off") 16 to 9 else null, then.shape)
            assertEquals(at, code != null && row != "off", then.ownMode); assertFalse(at, then.autoWide)
        }
    }
    @Test fun everyListsWidescreenCodesAreKnownWithTheirShapes() {
        fun c(n: String, code: String, src: String) = Cheat(n, listOf(code), emptyList(), null, setOf("widescreen"), src)
        val x = GameExtras.from(mapOf("project64" to listOf(c("16:9 Widescreen", "81000000 0001", "project64"), c("21:9 Widescreen", "81000000 0002", "project64")),
            "libretro" to listOf(c("Widescreen", "81000000 0009", "libretro"))), null)
        assertEquals(mapOf("81000000 0001" to (16 to 9), "81000000 0002" to (21 to 9), "81000000 0009" to (16 to 9)), x.wideShapes)
        val on = ExtrasOn.of(x, VideoSettings(emptyMap()), false)
        assertEquals(21 to 9, ExtrasOn.withUserCode(on, listOf("81000000 0002")).shape)
        assertEquals(16 to 9, ExtrasOn.withUserCode(on, listOf("81000000 0009")).shape)
        assertEquals(on, ExtrasOn.withUserCode(on, emptyList()))
    }
    @Test fun launchLeavesUnqualifiedGamesAlone() {
        assertFalse(start(other, GameExtras.ALL, withCode = false).autoWide)
        assertFalse(start(null, GameExtras.ALL, withCode = false).autoWide)
    }
    @Test fun launchLeavesAGamesOwn16by9ModeAlone() {
        assertFalse(start(paper, GameExtras.ALL, withCode = false, gameCode = "NGEE").autoWide)
    }
    @Test fun netplayRoomAndDevEnvWin() {
        assertFalse(start(paper, GameExtras.ALL, withCode = false, room = true).autoWide)
        assertFalse(start(paper, GameExtras.ALL, withCode = false, devEnv = true).autoWide)
    }

    // Toggle: Widescreen is read at start (AT_START): a change takes the next start's decision
    @Test fun toggleIsReadAtStart() {
        assertTrue(VideoKey.Widescreen in VideoKey.AT_START)
        assertTrue(start(paper, GameExtras.ALL, withCode = false).autoWide)
        assertFalse(start(paper, "off", withCode = false).autoWide)
        // A code's name stored before 2026-12-20 counts as on: automatic widescreen, no code
        val named = start(kart, "16:9 Widescreen", withCode = true)
        assertTrue(named.autoWide); assertNull(named.widescreenName); assertTrue(named.codeLines.isEmpty())
    }
    @Test fun midGameCodeInCheatsIsKeptAndFlagged() {
        val e = start(paper, GameExtras.ALL, withCode = false)
        // Star Road's lists have no code; a code the lists know (SM64's) turned on while SM64 is widened
        val s = start(kart, GameExtras.ALL, withCode = true)
        assertTrue(AutoWide.cheatsStackNow(s.autoWide, listOf(wideCode), s.wideCodes)) // widened, then the code turned on in Cheats
        assertFalse(AutoWide.cheatsStackNow(false, listOf(wideCode), s.wideCodes)) // not widened: nothing to do
        assertTrue(AutoWide.cheatsStackNow(true, listOf("8033B21E 0064", wideCode), listOf(wideCode)))
        assertFalse(AutoWide.cheatsStackNow(e.autoWide, listOf("8033B21E 0064"), listOf(wideCode)))
    }

    // Restart: the same inputs give the same decision (a restart is a fresh process, decided again)
    @Test fun restartDecidesTheSame() {
        repeat(3) { assertTrue(start(paper, GameExtras.ALL, withCode = false).autoWide) }
        repeat(3) { assertFalse(start(kart, GameExtras.ALL, withCode = true, user = listOf(wideCode)).autoWide) }
    }

    // Disable / re-enable
    @Test fun disableThenEnable() {
        val seq = listOf(GameExtras.ALL, "off", GameExtras.ALL).map { start(paper, it, withCode = false).autoWide }
        assertEquals(listOf(true, false, true), seq)
        // The code in Cheats turned off again: automatic widescreen comes back at the next start
        val withCheat = listOf(listOf(wideCode), emptyList()).map { start(paper, GameExtras.ALL, withCode = true, user = it) }
        assertFalse(withCheat[0].autoWide)
        assertTrue(withCheat[1].autoWide) // the row never picks the lists' code, so automatic widescreen is back
    }

    // Non-widescreen behaviour: the row off (the default) changes nothing but the log line
    @Test fun rowOffChangesNothing() {
        assertEquals("off", VideoKey.Widescreen.default)
        for (md5 in listOf(kart, paper, other)) for (row in listOf("off", "")) for (code in listOf(true, false)) for (fps in listOf("off", GameExtras.ALL)) {
            val v = VideoSettings(mapOf(VideoKey.Widescreen to row, VideoKey.Fps to fps))
            val x = if (fps == "off") ExtrasOn.NONE else ExtrasOn.of(GameExtras.from(lists(code), "635A2BFF-8B022326-45"), v, false)
            val d = AutoWide.decide(md5, row, x, emptyList(), x.wideCodes, false, false)
            assertEquals(x, AutoWide.shaped(x, d).copy(log = x.log)); assertTrue(d.env.isEmpty())
        }
    }
    @Test fun envOnlyWhenOn() {
        assertEquals(mapOf("N64_WIDE" to "1"), AutoWide.decide(kart, GameExtras.ALL, ExtrasOn.NONE, emptyList(), emptyList(), false, false).env)
        assertTrue(AutoWide.decide(other, GameExtras.ALL, ExtrasOn.NONE, emptyList(), emptyList(), false, false).env.isEmpty())
    }
    @Test fun onlySnapMovesItsCounterToTheSide() {
        val snap = "fc3c9329b7cdd67cf7650abf63b9a580"
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_EDGE" to "1"), AutoWide.envFor(snap))
        assertEquals(AutoWide.envFor(snap), AutoWide.envFor(snap.uppercase()))
        for (md5 in listOf(kart, other, null)) assertEquals(mapOf("N64_WIDE" to "1"), AutoWide.envFor(md5))
        assertEquals(setOf(snap, "f2a8106403d2bf9350bfeab08689d54a", "e9028f9ccc307806695dd81742d05d5d", "a45d7115be5a06fd1567f9f913c3bdf8"), AutoWide.EDGE_GAMES.keys)
        assertTrue(AutoWide.ENVS.containsAll(AutoWide.envFor(snap).keys)) // all unset again at the next start
    }
    // Banjo-Kazooie: the core widens the picture as in every game, and the game's own test for what is in view is widened to match
    private val banjo = "b29599651a13f681c9923d69354bf4a3"
    @Test fun banjoDrawsTheSceneryAtTheSides() {
        val all = AutoWide.CAMERA_GAMES.filterKeys { AutoWide.QUALIFIED[it].orEmpty().startsWith("Banjo") }
        org.junit.Assume.assumeTrue(banjo in AutoWide.QUALIFIED)
        assertEquals(5, all.size) // (four of the game, The Gruntch)
        for (md5 in all.keys) {
            assertTrue(md5 in AutoWide.QUALIFIED)
            val e = start(md5, GameExtras.ALL, withCode = false, gameCode = "NBKE")
            assertTrue(e.autoWide); assertEquals(16 to 9, e.shape)
            assertTrue(e.codeLines.isEmpty()) // not a cheat, and not counted as one
            val w = AutoWide.cameraWords(e).toList().chunked(3)
            assertEquals(2, w.size); assertEquals(w[0][0] + 4, w[1][0])
            for ((_, own, wide) in w) { assertEquals(45.1685f, Float.fromBits(own), 1e-4f); assertEquals(60.2247f, Float.fromBits(wide), 1e-4f) }
        }
        assertEquals(0x277A0C, AutoWide.cameraWords(start(banjo.uppercase(), GameExtras.ALL, withCode = false))[0])
        assertEquals(0, AutoWide.cameraWords(start(kart, GameExtras.ALL, withCode = false)).size)
    }
    @Test fun aWideValueFollowsThePicture() {
        val p = AutoWide.Poke(0, 1.5f.toRawBits())
        assertEquals(1.5f, Float.fromBits(p.wide(4 to 3)), 1e-6f)
        assertEquals(2f, Float.fromBits(p.wide(16 to 9)), 1e-6f)
        assertEquals(2.625f, Float.fromBits(p.wide(21 to 9)), 1e-6f)
    }
    @Test fun aWordThatIsNoFloatIsFor16By9Only() {
        val p = AutoWide.Poke(0, 0x3FF26666, 0x3FF88888)
        assertEquals(0x3FF88888, p.wide(16 to 9)); assertEquals(0x3FF26666, p.wide(4 to 3)); assertEquals(0x3FF26666, p.wide(21 to 9))
    }
    @Test fun everyGamesWordsAreSound() {
        for ((md5, words) in AutoWide.CAMERA_GAMES) {
            assertTrue(Regex("[0-9a-f]{32}").matches(md5))
            assertEquals(words.size, words.map { it.address }.toSet().size)
            for (w in words) { assertEquals(0, w.address and 3); assertTrue(w.address in 0 until 0x800000); assertTrue(w.wide(16 to 9) != w.own || w.own != 0 || words.any { it.address == w.address - 4 && it.own != 0 }) } // (a 0 only as a double's second half)
            assertTrue(words.any { it.wide(16 to 9) != it.own }); assertTrue(words.any { it.own != 0 }) // (empty memory never matches)
        }
        val us = AutoWide.CAMERA_GAMES.getValue("b8085c2edb1c6d23e52ed8c06d92b4f8").associate { it.address to it.wide(16 to 9) }
        assertEquals(0xC4461E14.toInt(), us[0x00707C]); assertEquals(0x08002828, us[0x00A0C4]); assertEquals(0x08002833, us[0x00A0AC])
        val eu = AutoWide.CAMERA_GAMES.getValue("53e2872612760133ab7b2cc2e22b847c").associate { it.address to it.wide(16 to 9) }
        assertEquals(0xC4466844.toInt(), eu[0x00734C]); assertEquals(0x080028DC, eu[0x00A394]); assertEquals(0x080028E7, eu[0x00A37C])
        assertEquals(listOf(0x44800000, 0x3C013F40, 0x4602003C, 0x44810000, 0x46001082), AutoWide.CAMERA_GAMES.getValue("759358fad1ed5ae31dcb2001a07f2fe5").map { it.wide(16 to 9) })
        assertEquals(17, AutoWide.CAMERA_GAMES.getValue("7fd6bffb80f920e01ef869829d485ea3").size)
        val doom = AutoWide.CAMERA_GAMES.getValue("b67748b64a2cc7efd2f3ad4504561e0e")
        assertTrue("Doom 64: no jump or branch added or moved", doom.none { p -> listOf(p.own, p.wide(16 to 9)).any { it ushr 26 in 1..7 } })
        assertEquals(listOf(0x3C014238, 0x3C014214), AutoWide.CAMERA_GAMES.getValue("c7f1a43764a26da2e43f2a36a5f76e4c").map { it.wide(16 to 9) })
        assertEquals(listOf(0x59D48, 0x59D98), AutoWide.CAMERA_GAMES.getValue("e2e79c7167bdb26e176d220904739c91").map { it.address }) // France
        assertEquals(0x3F888889, AutoWide.CAMERA_GAMES.getValue("29bc5c1a24d3979d376ad421000ac9cb").single().wide(16 to 9))
    }
    @Test fun theListIsSound() {
        for ((md5, name) in AutoWide.QUALIFIED) { assertTrue(Regex("[0-9a-f]{32}").matches(md5)); assertTrue(name.isNotBlank()) }
        assertEquals(AutoWide.QUALIFIED.size, AutoWide.QUALIFIED.values.toSet().size)
    }
    /** Mario Party: the painted boards drawn on, some mini-games at 4:3, and nothing of it in Hardcore (the boards' tiles go in the game's memory). */
    @Test fun marioPartyIsWideButForItsPartsAt43() {
        assertEquals(13, AutoWideGames.PARTS_43.size)
        val menus = setOf("e8b666a429fedb2a1a1228cd450cd4fc", "5b127e6b090a0b3f68a114d4d89323d4", "f015fc28e1d62a36b4ebf4c79ca8f285", "81b1122ee15f7b50a341ae62e9c5716b") // (Stunt Racer 64 and San Francisco Rush: menus at 4:3)
        val duke = "c7f1a43764a26da2e43f2a36a5f76e4c" // (its views stay at 4:3 with three or four players)
        assertEquals("802aabf4/3-4", AutoWide.envFor(duke)[AutoWide.KEEP_ENV]); val dukes = mapOf("8657cba95c409b74c1f5632cbc36643f" to "802aac24/3-4", "e2e79c7167bdb26e176d220904739c91" to "802ab174/3-4")
        for ((id, keep) in dukes) assertEquals(keep, AutoWide.envFor(id)[AutoWide.KEEP_ENV])
        val fileSelects = mapOf(paper to "800a08f0/917504", "3b5c99f5e7dba06bf8237e58f6d4196b" to "8009f050/917504", "df54f17fb84fb5b5bcf6aa9af65b0942" to "8009e700/917504", "15a3b3f671c2161ee8c9ab18adf37eb0" to "800a08f0/917504", "8310f2c30486d07c0cd5c40eadcae428" to "800a08f0/917504") // (Paper Mario: screen 14 in the word's first half)
        assertEquals(14 shl 16, 917504); for ((id, keep) in fileSelects) assertEquals(keep, AutoWide.envFor(id)[AutoWide.KEEP_ENV])
        val pages = mapOf("aec1fdb0f1caad86c9f457989a4ce482" to "800a6818/1-2/29", "dd0a82fcc10397afb37f12bb7f94e67a" to "8000b6b4/0/6-7", "7818696426c0a429fbfccc4efe8d5570" to "800ffd94/0-1")
        for ((id, keep) in pages) assertEquals(keep, AutoWide.envFor(id)[AutoWide.KEEP_ENV])
        assertEquals(AutoWideGames.PARTS_43.keys, AutoWide.KEEP_GAMES.keys - duke - dukes.keys - menus - fileSelects.keys - pages.keys); val hotel = "5f157c80a9a6941a8986ac9e292b01cb" // (Mario Party 3's LodgeNet copy: not seen running, so not on the list)
        assertEquals(AutoWideGames.PARTS_43.keys, AutoWide.BOARD_GAMES.keys - hotel); assertFalse(AutoWide.listed(hotel))
        fun parts(id: String) = AutoWide.KEEP_GAMES.getValue(id).split("/").drop(1).flatMap { r -> r.split("-").map { it.toInt() }.let { it.first()..it.last() } }
        for ((id, name) in AutoWideGames.PARTS_43) {
            val e = start(id, GameExtras.ALL, withCode = false)
            assertTrue(name, e.autoWide); assertTrue(name, e.casualOnly); assertEquals(16 to 9, e.shape)
            assertEquals(AutoWide.KEEP_GAMES[id], AutoWide.envFor(id)[AutoWide.KEEP_ENV])
            assertTrue(name, Regex("80[0-9a-f]{6}(/\\d+(-\\d+)?)+").matches(AutoWide.KEEP_GAMES.getValue(id)))
            assertTrue(name, AutoWide.KEEP_GAMES.getValue(id).count { it == '/' } <= 32) // the core's limit
            val p = parts(id); assertEquals(name, p.sorted().distinct(), p)
            val hard = start(id, GameExtras.ALL, withCode = false, hardcore = true)
            assertFalse(name, hard.autoWide); assertFalse(name, hard.casualOnly); assertNull(hard.shape)
        }
        // the parts with the boards are never among them; the results page of Mario Party 3 is one further on in the European copy
        for ((id, name) in AutoWideGames.PARTS_43) for (board in if ("3" in name.take(13)) listOf(71, 72) else if ("2" in name.take(13)) listOf(61, 65, 76) else listOf(53, 54)) assertFalse(name, board in parts(id))
        assertEquals(114, parts("8e62ec6fbe3cc9ff6284191c9c88e68f").last()); assertEquals(113, parts("76a8bbc81bc2060ec99c9645867237cc").last())
        // the scene where the players roll for the order; Mario Party 2's opening puppet show, elsewhere in each region's copy
        for ((id, name) in AutoWideGames.PARTS_43) assertTrue(name, (if ("3" in name.take(13)) 83 else if ("2" in name.take(13)) 77 else 98) in parts(id))
        assertEquals(listOf(98, 99, 97), listOf("04840612a35ece222afdb2dfbf926409", "f70112b652b0ee4856af83f4e8005c31", "f23e4cd437465f3e725262253cf3ea59").map { parts(it).last() })
        assertTrue(AutoWide.ENVS.contains(AutoWide.KEEP_ENV))
    }
    @Test fun onlyGamesWhoseMemoryIsWrittenAreOffInHardcore() {
        assertFalse(AutoWide.offInHardcore(kart)); assertFalse(AutoWide.offInHardcore(null))
        assertFalse(start(kart, GameExtras.ALL, withCode = false).casualOnly)
        for (id in AutoWide.CAMERA_GAMES.keys + AutoWide.BOARD_GAMES.keys - AutoWide.PLAIN_IN_HARDCORE) assertTrue(AutoWide.offInHardcore(id.uppercase()))
    }
    private val rings = mapOf("c1384f3637d7a381b29341fed3ef3ceb" to 0x3B0A8, "d9030ca30e4d1af805acce1bfed988cc" to 0x4A808, "04c492be7f89fc6f425238bd67629544" to 0x558C8,
        "66b8ec24557a50514a814f15429bd559" to 0x55828, "400a14f132d993f5544f8b008ec136fa" to 0x55728)
    @Test fun theWrestlingRingsPostsAreDrawnToTheWideSides() {
        for ((id, at) in rings) {
            val e = start(id, GameExtras.ALL, withCode = false); assertTrue(e.autoWide); assertFalse(e.casualOnly)
            val w = AutoWide.cameraWords(e).toList(); assertEquals(listOf(at, 0x3FF80000, 0x40000000, at + 4, 0, 0), w)
            assertEquals(1.5, Double.fromBits(w[1].toLong() shl 32 or w[4].toLong()), 0.0); assertEquals(2.0, Double.fromBits(w[2].toLong() shl 32 or w[5].toLong()), 0.0)
            val hard = start(id, GameExtras.ALL, withCode = false, hardcore = true)
            assertTrue(hard.autoWide); assertEquals(16 to 9, hard.shape); assertEquals(0, AutoWide.cameraWords(hard).size)
        }
    }
    @Test fun superMario64StaysWideInHardcoreWithItsMemoryLeftAlone() {
        val spider = "7f1991b8861e7e532ec21ecf2af82191"
        assertEquals(13, AutoWide.PLAIN_IN_HARDCORE.size); assertTrue(AutoWide.CAMERA_GAMES.keys.containsAll(AutoWide.PLAIN_IN_HARDCORE))
        assertFalse(AutoWide.offInHardcore(spider)); assertEquals(0, AutoWide.cameraWords(start(spider, GameExtras.ALL, withCode = false, hardcore = true)).size)
        assertEquals(11 * 3, AutoWide.cameraWords(start(spider, GameExtras.ALL, withCode = false)).size)
        for (id in AutoWide.PLAIN_IN_HARDCORE - spider - rings.keys) {
            assertFalse(AutoWide.offInHardcore(id)); assertEquals(listOf(0x3C0142E0), AutoWide.CAMERA_GAMES.getValue(id).map { it.wide(16 to 9) })
        }
        val sm64 = "20b854b239203baf6c961b850a4a51a2"
        val casual = start(sm64, GameExtras.ALL, withCode = false)
        assertTrue(casual.autoWide); assertFalse(casual.casualOnly)
        assertEquals(listOf(0x27D564, 0x3C014334, 0x3C0142E0), AutoWide.cameraWords(casual).toList())
        val hard = start(sm64, GameExtras.ALL, withCode = false, hardcore = true)
        assertTrue(hard.autoWide); assertEquals(16 to 9, hard.shape); assertEquals(0, AutoWide.cameraWords(hard).size)
        assertEquals(0, AutoWide.cameraWords(start(sm64, "off", withCode = false)).size); assertFalse(start(sm64, GameExtras.ALL, withCode = false, room = true).autoWide)
    }
    /** Right in a demo or title, wrong in real play (menus or HUD). */
    @Test fun gamesWrongInPlayStayOffTheList() {
        for (id in listOf(
            "87bf3784709cd09693cd7bcc08460c63", // WCW Mayhem (USA)
            "eb98f1b8c6898af7417f6882946da9b3", // Hexen (USA)
            "3cb88b934572e7520f35e5458798775b", "0bd1f7bb9f4b02520e4e9285c809f099", // Star Wars Episode I - Battle for Naboo (USA, Europe): the game leaves out ground at the sides
            "dc5f1a814c8423b4b43f71c229d65a84", // NASCAR 99 (USA)
            "9b2ffe72080b03a5f92eb87ea849cac4", // Turok - Rage Wars (USA) (Rev 1)
            "91d74621ddef6d37fb845b3bc7059a38", // Power Rangers - Lightspeed Rescue (USA)
            "25bafc84ba4d87854dc44df3ef8764ea", // Premier Manager 64 (Europe)
            "4ff9589a3224aaa46e9877d6b25e68e3", // Monaco Grand Prix (USA)
            "aa57d69867f53456f351a289eba08c3d", // Racing Simulation 2 (Germany)
            "935dd85ad198bbde92161cdce47cbfb3", // Eikou no Saint Andrews (Japan)
            "5e8539e037eea88c5a2746f60e431c8d", // Heiwa Pachinko World 64 (Japan)
            "50c10082d0c077fdb5658ef5a6e3f54f", // Nushi Zuri 64 (Japan)
            "c93a17d130b96fba27a0e959cab2a450", // Monaco Grand Prix - Racing Simulation 2 (Europe) (En,Fr,Es,It)
            "7f9cdbbb1aaaaf0983c64988ef9c58be", // Space Dynamites (Japan)
            "514d61d3b3d5e6326869783eb2e84a00", // Monster Truck Madness 64 (USA)
            "a2a4a0318dab366a595336b6f80ff3ab", // Deadly Arts (USA)
            "9c99c6d9ea98a960056c531cb78eb35b", // Olympic Hockey 98 (USA)
        )) assertFalse(id, AutoWide.listed(id))
    }
    @Test fun undecidedGamesStayOff() {
        assertEquals(4, AutoWide.UNDECIDED.size); assertEquals(413, AutoWide.QUALIFIED.size)
        for ((id, name) in AutoWide.UNDECIDED) assertFalse(name, AutoWide.listed(id))
    }
    @Test fun remixWidescreenRequiresAnExactCheckedBuild() {
        val prefix = "b49d89a585d9fb46d88828805fcc13f2"
        val full = "823dfa3414285939a44fd715413421f6"
        assertTrue(AutoWide.readsRom(prefix, "auto"))
        assertFalse(AutoWide.readsRom(prefix, "off"))
        assertEquals(full, AutoWide.checkedId(prefix) { full })
        assertEquals(null, AutoWide.checkedId(prefix) { null })
        assertEquals(null, AutoWide.checkedId(prefix) { full.dropLast(1) + "7" })
        assertEquals(kart, AutoWide.checkedId(kart) { error("unnecessary read") })
        assertTrue(AutoWide.listed("d8ab932afd1ced97acd33fa984b309ed"))
        assertTrue(AutoWide.listed("2b2d6b295106c54216b7fc7a2f14346e"))
        assertTrue(AutoWide.listed("823dfa3414285939a44fd715413421f6"))
        assertFalse(AutoWide.listed("823dfa3414285939a44fd715413421f7"))
    }
    @Test fun offWithGLideN64() {
        fun with(parallel: Boolean) = AutoWide.decide(kart, GameExtras.ALL, ExtrasOn.NONE, emptyList(), emptyList(), false, false, parallel = parallel)
        assertTrue(with(true).on)
        assertFalse(with(false).on); assertTrue(with(false).env.isEmpty()); assertNull(AutoWide.shaped(ExtrasOn.NONE, with(false)).shape)
    }
    @Test fun aTableEntryAloneWidensNothing() {
        for (id in AutoWide.CAMERA_GAMES.keys + AutoWide.BAR_GAMES.keys + AutoWide.WALL_GAMES.keys + AutoWide.PANEL_GAMES.keys + AutoWide.BOARD_GAMES.keys) if (id !in AutoWide.QUALIFIED) {
            assertFalse(AutoWide.listed(id)); assertEquals(0, AutoWide.cameraWords(start(id, GameExtras.ALL, withCode = false)).size)
        }
    }
    @Test fun nativeLabelSpacingKeepsTheGamesOtherWidescreenRules() {
        assertEquals("4", AutoWide.envFor("04dd2a319f4f5c22569b612cfdf9f00c")[AutoWide.INK_ENV])
        assertEquals("4", AutoWide.envFor("c2907eb2f9a350793317ece878a3b8e3")[AutoWide.INK_ENV])
        assertEquals("5", AutoWide.envFor("5cdee5503a57d14533c66b35a5848899")[AutoWide.INK_ENV])
        val rush = AutoWide.envFor("6A925AB624EE3B343231D799733BA898")
        assertEquals("5", rush[AutoWide.INK_ENV])
        assertEquals("1", rush[AutoWide.BAR_ENV])
        assertEquals("1", AutoWide.envFor("427c5457d4a29a222811f0caa9cca7b9")[AutoWide.INK_ENV])
        for ((id, title) in AutoWide.SPACED_GAMES) assertEquals(title, AutoWide.QUALIFIED[id])
    }

    @Test fun aGamesSwitchesGoWithItAndAreUnsetAfterwards() {
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_BAR" to "1"), AutoWide.envFor("29BC5C1A24D3979D376AD421000AC9CB"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_WALL" to "1", "N64_WIDE_INK" to "1"), AutoWide.envFor("722c3a74a90305d6079a37994cebf5b2"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_EDGE" to "2"), AutoWide.envFor("9d4891bf26881c4541171b0235015fd4"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_BAR" to "2"), AutoWide.envFor("7200d1c1cf489fafff767729f215e6e6"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_PART" to "1"), AutoWide.envFor("70c525880240c1e838b8b1be35666c3b"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_LOAD" to "1", "N64_WIDE_OWN" to "1.533"), AutoWide.envFor("9cb963e8b71f18568f78ec1af120362e"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_INK" to "3"), AutoWide.envFor("965ad2fa317f0644e49a89a3219719cb"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_KEEP" to "800bd268/7/18"), AutoWide.envFor("e8b666a429fedb2a1a1228cd450cd4fc"))
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_PARK" to "1"), AutoWide.envFor("3b8585ed03e8ddb89d7de456317545e7"))
        assertTrue(AutoWide.LOAD_GAMES.keys.all { it in AutoWide.OWN_GAMES })
        for (own in listOf(AutoWide.STRIP_GAMES, AutoWide.PART_GAMES, AutoWide.LOAD_GAMES, AutoWide.DIGIT_GAMES, AutoWide.PARK_GAMES)) for ((id, name) in own) {
            assertEquals(name, AutoWide.QUALIFIED[id]); assertTrue(AutoWide.ENVS.containsAll(AutoWide.envFor(id).keys))
        }
        for ((id, own) in AutoWide.OWN_GAMES) assertEquals(own, AutoWide.envFor(id)[AutoWide.OWN_ENV])
        assertTrue(AutoWide.ENVS.contains(AutoWide.OWN_ENV))
        for ((id, board) in AutoWide.BOARD_GAMES) {
            assertEquals(board, AutoWide.envFor(id)[AutoWide.BOARD_ENV])
            assertTrue(board, Regex("80[0-9a-f]{6}/80[0-9a-f]{6}/80[0-9a-f]{6}/(28|32)(/80[0-9a-f]{6}/80[0-9a-f]{6}/24)?").matches(board))
        }
        assertTrue(AutoWide.ENVS.contains(AutoWide.BOARD_ENV))
        for (id in AutoWide.BAR_GAMES.keys + AutoWide.WALL_GAMES.keys + AutoWide.PANEL_GAMES.keys) assertTrue(AutoWide.ENVS.containsAll(AutoWide.envFor(id).keys))
    }
    @Test fun banjoIsOffInHardcoreRoomsAndWithTheRowOff() {
        org.junit.Assume.assumeTrue(banjo in AutoWide.QUALIFIED)
        for (e in listOf(start(banjo, GameExtras.ALL, withCode = false, hardcore = true), start(banjo, GameExtras.ALL, withCode = false, room = true),
            start(banjo, "off", withCode = false))) {
            assertFalse(e.autoWide); assertNull(e.shape); assertTrue(e.camera.isEmpty()); assertEquals(0, AutoWide.cameraWords(e).size)
        }
        assertTrue(start(kart, GameExtras.ALL, withCode = false, hardcore = true).autoWide) // nothing in the game's memory: stays
    }
    @Test fun banjoNeverStacksOnTheUsersCode() {
        org.junit.Assume.assumeTrue(banjo in AutoWide.QUALIFIED)
        val e = start(banjo, GameExtras.ALL, withCode = true, user = listOf(wideCode))
        assertFalse(e.autoWide); assertTrue(e.camera.isEmpty()); assertEquals(0, AutoWide.cameraWords(e).size)
    }

    @Test fun theCounterSwitchNeverWidensAGameByItself() {
        // Only the release list widens; the switch goes with a widened start and nothing else
        for (md5 in AutoWide.EDGE_GAMES.keys) assertEquals(md5 in AutoWide.QUALIFIED, AutoWide.listed(md5))
    }
    @Test fun aStartReadsTheRomOfAGameItWouldWiden() {
        assertTrue(AutoWide.readsRom(kart, GameExtras.ALL))
        assertTrue(AutoWide.readsRom(kart.uppercase(), GameExtras.ALL))
        assertFalse(AutoWide.readsRom(kart, "off"))
        assertFalse(AutoWide.readsRom(other, GameExtras.ALL))
        assertFalse(AutoWide.readsRom(null, GameExtras.ALL)) // hashed anyway
        for (md5 in AutoWide.QUALIFIED.keys) assertTrue(AutoWide.readsRom(md5, GameExtras.ALL))
    }
    @Test fun codeMatchIgnoresCaseSpacingAndSplits() {
        assertTrue(AutoWide.userHasWideCode(listOf("8133b4d6  3fe3,80000000 0000"), listOf("8133B4D6 3FE3")))
        assertFalse(AutoWide.userHasWideCode(listOf("8133B4D6 3FE4"), listOf("8133B4D6 3FE3")))
        assertFalse(AutoWide.userHasWideCode(listOf("8133B4D6 3FE3"), emptyList()))
    }
}
