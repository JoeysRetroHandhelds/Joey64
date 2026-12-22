package com.joeysretro.joey64.video

import com.joeysretro.joey64.cheats.Cheat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automatic widescreen's no-stacking guard (CX-1220-070): each start path decided as MainActivity.prepareGame does. */
class AutoWideTest {
    private val sm64 = "20b854b239203baf6c961b850a4a51a2"
    private val starRoad = "80e5019c9dd12648f909b3a5715ed580"
    private val other = "0123456789abcdef0123456789abcdef"
    private val wideCode = "8133B4D6 3FE3"
    private fun lists(withCode: Boolean) = mapOf("project64" to listOfNotNull(
        if (withCode) Cheat("16:9 Widescreen", listOf(wideCode), emptyList(), null, setOf("widescreen"), "project64") else null,
        Cheat("Infinite Lives", listOf("8033B21E 0064"), emptyList(), null, setOf("none"), "project64")))

    /** One start: the row, the game's lists, the user's cheats; as prepareGame (gameExtras, then AutoWide). */
    private fun start(md5: String?, row: String, withCode: Boolean, user: List<String> = emptyList(), enabled: Boolean = true,
                      room: Boolean = false, devEnv: Boolean = false, gameCode: String? = "NSME", fps: String = "off", hardcore: Boolean = false): ExtrasOn {
        val v = VideoSettings(mapOf(VideoKey.Widescreen to row, VideoKey.Fps to fps))
        val x = if (row == "off" && fps == "off") ExtrasOn.NONE
            else ExtrasOn.withOwnMode(ExtrasOn.of(GameExtras.from(lists(withCode), "635A2BFF-8B022326-45"), v, false), gameCode, v, false)
        val d = AutoWide.decide(enabled, md5, v[VideoKey.Widescreen], x, user, x.wideCodes, room, devEnv, hardcore)
        return ExtrasOn.withUserCode(AutoWide.shaped(x, d), user)
    }

    // Launch
    @Test fun launchWidensAQualifiedGameWithoutACode() {
        val e = start(starRoad, GameExtras.ALL, withCode = false)
        assertTrue(e.autoWide); assertEquals(16 to 9, e.shape); assertTrue(e.codeLines.isEmpty())
    }
    @Test fun widescreenRowNeverPicksACode() {
        // Since 2026-12-20 the row is automatic widescreen alone: the lists' code stays in Cheats for the user to turn on
        val e = start(sm64, GameExtras.ALL, withCode = true)
        assertTrue(e.autoWide); assertNull(e.widescreenName); assertNull(e.widescreenLine); assertTrue(e.codeLines.isEmpty())
        assertEquals(listOf(wideCode), e.wideCodes)
    }
    @Test fun unlistedGameGetsNothingFromTheRow() {
        val e = start(other, GameExtras.ALL, withCode = true)
        assertFalse(e.autoWide); assertNull(e.shape); assertTrue(e.codeLines.isEmpty())
    }
    @Test fun listedNeedsTheSwitchAndTheList() {
        assertTrue(AutoWide.listed(true, sm64.uppercase())); assertTrue(AutoWide.listed(true, starRoad))
        assertFalse(AutoWide.listed(false, sm64)); assertFalse(AutoWide.listed(true, other)); assertFalse(AutoWide.listed(true, null))
    }
    @Test fun launchNeverStacksOnACodeLeftOnInCheats() {
        // The row is Off for the code (so no picked code), but Widescreen auto with the code in Cheats: off
        val e = start(starRoad, GameExtras.ALL, withCode = true, user = listOf(wideCode.lowercase()))
        assertFalse(e.autoWide)
    }
    @Test fun aCodeOnInCheatsGivesThePictureItsShape() {
        for (md5 in listOf(sm64, other)) {
            val e = start(md5, GameExtras.ALL, withCode = true, user = listOf(wideCode))
            assertFalse(e.autoWide); assertEquals(16 to 9, e.shape); assertTrue(e.codeLines.isEmpty())
            assertNull(start(other, GameExtras.ALL, withCode = true, user = listOf("8033B21E 0064")).shape)
        }
        // On a game with its own 16:9 mode the code fills the picture: no need for the game's option
        val own = start(other, GameExtras.ALL, withCode = true, user = listOf(wideCode), gameCode = "NGEE")
        assertEquals(16 to 9, own.shape); assertFalse(own.ownMode)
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
        assertFalse(start(starRoad, GameExtras.ALL, withCode = false, gameCode = "NGEE").autoWide)
    }
    @Test fun netplayRoomAndDevEnvWin() {
        assertFalse(start(starRoad, GameExtras.ALL, withCode = false, room = true).autoWide)
        assertFalse(start(starRoad, GameExtras.ALL, withCode = false, devEnv = true).autoWide)
    }

    // Toggle: Widescreen is read at start (AT_START): a change takes the next start's decision
    @Test fun toggleIsReadAtStart() {
        assertTrue(VideoKey.Widescreen in VideoKey.AT_START)
        assertTrue(start(starRoad, GameExtras.ALL, withCode = false).autoWide)
        assertFalse(start(starRoad, "off", withCode = false).autoWide)
        // A code's name stored before 2026-12-20 counts as on: automatic widescreen, no code
        val named = start(sm64, "16:9 Widescreen", withCode = true)
        assertTrue(named.autoWide); assertNull(named.widescreenName); assertTrue(named.codeLines.isEmpty())
    }
    @Test fun midGameCodeInCheatsIsKeptAndFlagged() {
        val e = start(starRoad, GameExtras.ALL, withCode = false)
        // Star Road's lists have no code; a code the lists know (SM64's) turned on while SM64 is widened
        val s = start(sm64, GameExtras.ALL, withCode = true)
        assertTrue(AutoWide.cheatsStackNow(s.autoWide, listOf(wideCode), s.wideCodes)) // widened, then the code turned on in Cheats
        assertFalse(AutoWide.cheatsStackNow(false, listOf(wideCode), s.wideCodes)) // not widened: nothing to do
        assertTrue(AutoWide.cheatsStackNow(true, listOf("8033B21E 0064", wideCode), listOf(wideCode)))
        assertFalse(AutoWide.cheatsStackNow(e.autoWide, listOf("8033B21E 0064"), listOf(wideCode)))
    }

    // Restart: the same inputs give the same decision (a restart is a fresh process, decided again)
    @Test fun restartDecidesTheSame() {
        repeat(3) { assertTrue(start(starRoad, GameExtras.ALL, withCode = false).autoWide) }
        repeat(3) { assertFalse(start(sm64, GameExtras.ALL, withCode = true, user = listOf(wideCode)).autoWide) }
    }

    // Disable / re-enable
    @Test fun disableThenEnable() {
        val seq = listOf(GameExtras.ALL, "off", GameExtras.ALL).map { start(starRoad, it, withCode = false).autoWide }
        assertEquals(listOf(true, false, true), seq)
        // The code in Cheats turned off again: automatic widescreen comes back at the next start
        val withCheat = listOf(listOf(wideCode), emptyList()).map { start(starRoad, GameExtras.ALL, withCode = true, user = it) }
        assertFalse(withCheat[0].autoWide)
        assertTrue(withCheat[1].autoWide) // the row never picks the lists' code, so automatic widescreen is back
    }

    // Non-widescreen behaviour: the switch off changes nothing at all
    @Test fun switchOffChangesNothing() {
        for (md5 in listOf(sm64, starRoad, other)) for (row in listOf("off", GameExtras.ALL)) for (code in listOf(true, false)) for (fps in listOf("off", GameExtras.ALL)) {
            val v = VideoSettings(mapOf(VideoKey.Widescreen to row, VideoKey.Fps to fps))
            val x = if (row == "off" && fps == "off") ExtrasOn.NONE else ExtrasOn.of(GameExtras.from(lists(code), "635A2BFF-8B022326-45"), v, false)
            val d = AutoWide.decide(false, md5, row, x, emptyList(), x.wideCodes, false, false)
            assertEquals(x, AutoWide.shaped(x, d)); assertTrue(d.env.isEmpty())
        }
    }
    @Test fun envOnlyWhenOn() {
        assertEquals(mapOf("N64_WIDE" to "1"), AutoWide.decide(true, starRoad, GameExtras.ALL, ExtrasOn.NONE, emptyList(), emptyList(), false, false).env)
        assertTrue(AutoWide.decide(true, other, GameExtras.ALL, ExtrasOn.NONE, emptyList(), emptyList(), false, false).env.isEmpty())
    }
    @Test fun onlySnapMovesItsCounterToTheSide() {
        val snap = "fc3c9329b7cdd67cf7650abf63b9a580"
        assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_EDGE" to "1"), AutoWide.envFor(snap))
        assertEquals(AutoWide.envFor(snap), AutoWide.envFor(snap.uppercase()))
        for (md5 in AutoWide.QUALIFIED.keys - snap - AutoWide.CAMERA_GAMES.keys + listOf(other, null)) assertEquals(mapOf("N64_WIDE" to "1"), AutoWide.envFor(md5))
        assertEquals(setOf(snap), AutoWide.EDGE_GAMES.keys)
        assertTrue(AutoWide.ENVS.containsAll(AutoWide.envFor(snap).keys)) // all unset again at the next start
    }
    // Banjo-Kazooie: the game's own camera widened with the core's 2D correction
    private val banjo = "b29599651a13f681c9923d69354bf4a3"
    @Test fun banjoGetsBothPartsTogether() {
        assertEquals(3, AutoWide.CAMERA_GAMES.size)
        for (md5 in AutoWide.CAMERA_GAMES.keys) {
            assertTrue(md5 in AutoWide.QUALIFIED)
            val e = start(md5, GameExtras.ALL, withCode = false, gameCode = "NBKE")
            assertTrue(e.autoWide); assertEquals(16 to 9, e.shape); assertEquals(3, e.camera.size)
            assertEquals(1, AutoWide.cameraLines(e, emptyList()).size)
            assertEquals(mapOf("N64_WIDE" to "1", "N64_WIDE_CODE" to "1"), AutoWide.envFor(md5))
        }
        assertEquals("81277A0C 4334,81277A10 4334,81275D24 3FE6", AutoWide.cameraLine(AutoWide.cameraOf(banjo.uppercase())!!))
        assertTrue(start(sm64, GameExtras.ALL, withCode = false).camera.isEmpty())
        assertFalse("N64_WIDE_CODE" in AutoWide.envFor(sm64))
    }
    @Test fun banjoIsOffInHardcoreRoomsAndWithTheRowOff() {
        for (e in listOf(start(banjo, GameExtras.ALL, withCode = false, hardcore = true), start(banjo, GameExtras.ALL, withCode = false, room = true),
            start(banjo, "off", withCode = false), start(banjo, GameExtras.ALL, withCode = false, enabled = false))) {
            assertFalse(e.autoWide); assertNull(e.shape); assertTrue(e.camera.isEmpty()); assertTrue(AutoWide.cameraLines(e, emptyList()).isEmpty())
        }
        assertTrue(start(sm64, GameExtras.ALL, withCode = false, hardcore = true).autoWide) // nothing in the game's memory: stays
    }
    @Test fun banjoNeverStacksOnTheUsersCode() {
        // The same code, its 21:9 one, or a part of it, whether or not the lists know it: the user's stays alone
        for (user in listOf("81277A0C 4334,81277A10 4334,81275D24 3FE6", "81277a0c 4334;81277a10 4334;81275d24 4019", "81275D24 3FE6", "80275D25 00E6")) {
            val e = start(banjo, GameExtras.ALL, withCode = false, user = listOf(user))
            assertFalse(user, e.autoWide); assertTrue(e.camera.isEmpty())
            // Turned on mid-game: ours goes, and comes back when it's turned off again
            val on = start(banjo, GameExtras.ALL, withCode = false)
            assertTrue(AutoWide.cameraLines(on, listOf(user)).isEmpty())
            assertEquals(1, AutoWide.cameraLines(on, listOf("8037C3A0 0001")).size)
        }
        assertTrue(start(banjo, GameExtras.ALL, withCode = false, user = listOf("81275D26 0000", "D0275D24 0008", "80275D23 0001")).autoWide)
    }

    @Test fun theCounterSwitchNeverWidensAGameByItself() {
        // Only the release list widens; the switch goes with a widened start and nothing else
        for (md5 in AutoWide.EDGE_GAMES.keys) assertEquals(md5 in AutoWide.QUALIFIED, AutoWide.listed(true, md5))
    }
    @Test fun codeMatchIgnoresCaseSpacingAndSplits() {
        assertTrue(AutoWide.userHasWideCode(listOf("8133b4d6  3fe3,80000000 0000"), listOf("8133B4D6 3FE3")))
        assertFalse(AutoWide.userHasWideCode(listOf("8133B4D6 3FE4"), listOf("8133B4D6 3FE3")))
        assertFalse(AutoWide.userHasWideCode(listOf("8133B4D6 3FE3"), emptyList()))
    }
}
