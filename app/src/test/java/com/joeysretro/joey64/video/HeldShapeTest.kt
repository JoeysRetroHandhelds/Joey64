package com.joeysretro.joey64.video

import com.joeysretro.joey64.cheats.Cheat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The held picture's shape, known before the game is ready: the same as prepareGame's for every start. */
class HeldShapeTest {
    private val listed = "a722f8161ff489943191330bf8416496" // Paper Mario
    private val camera = "b29599651a13f681c9923d69354bf4a3" // Banjo-Kazooie: off in Hardcore
    private val other = "0123456789abcdef0123456789abcdef"
    private val bond = "70c525880240c1e838b8b1be35666c3b"
    private val dark = "7f4171b0c8d17815be37913f535e4e93" // Perfect Dark: a 16:9 option of its own, off in Hardcore
    private val key = "635A2BFF-8B022326-45"
    private val code = "8133B4D6 3FE3"
    private val lives = "8033B21E 0064"
    private val lists = mapOf("project64" to listOf(Cheat("16:9 Widescreen", listOf(code), emptyList(), null, setOf("widescreen"), "project64")))
    private val wide = GameExtras.from(lists, key).wideShapes

    private fun video(row: String, aspect: String = "auto") = VideoSettings(mapOf(VideoKey.Widescreen to row, VideoKey.Aspect to aspect))
    private fun early(md5: String?, gameCode: String?, row: String = GameExtras.ALL, mark: Int? = null, cheats: List<String> = emptyList(),
                      room: Boolean = false, dev: Boolean = false, parallel: Boolean = true) =
        HeldShape.extras(video(row), HeldShape.Game(md5, gameCode, key), mark, cheats, if (cheats.isEmpty()) emptyMap() else wide, room, dev, parallel)

    /** As MainActivity.prepareGame (gameExtras, then AutoWide), in Casual: a start from a state is. */
    private fun prepared(md5: String?, gameCode: String?, row: String, cheats: List<String>, room: Boolean, dev: Boolean, parallel: Boolean): ExtrasOn {
        val v = video(row)
        val from = if (cheats.isEmpty() && row == "off") ExtrasOn.NONE else ExtrasOn.of(GameExtras.from(lists, key), v, false)
        val x = ExtrasOn.withOwnMode(from, gameCode, v, false, md5)
        return ExtrasOn.withUserCode(AutoWide.shaped(x, AutoWide.decide(md5, row, x, cheats, x.wideCodes, room, dev, false, parallel)), cheats)
    }

    @Test fun theSameShapeAsTheGameGets() {
        var n = 0
        for (md5 in listOf(listed, camera, bond, dark, other, null)) for (gameCode in listOf("NMQE", "NGEE", null)) for (row in listOf(GameExtras.ALL, "auto", "off"))
            for (cheats in listOf(emptyList(), listOf(lives), listOf(lives, code))) for (room in listOf(false, true)) for (dev in listOf(false, true)) for (parallel in listOf(false, true)) {
                val e = early(md5, gameCode, row, null, cheats, room, dev, parallel); val p = prepared(md5, gameCode, row, cheats, room, dev, parallel)
                val at = "$md5 $gameCode $row $cheats room $room dev $dev parallel $parallel"
                assertEquals(at, p.shape, e.shape); assertEquals(at, p.autoWide, e.autoWide); assertEquals(at, p.ownMode, e.ownMode)
                for (a in listOf("auto", "4:3", "16:9", "stretch")) assertEquals(at, VideoApply.aspect(video(row, a), p.shape), VideoApply.aspect(video(row, a), e.shape))
                n++
            }
        assertEquals(6 * 3 * 3 * 3 * 8, n)
    }

    private fun shown(e: ExtrasOn, mark: Int?) = if (HeldShape.flat(e, mark)) 4 to 3 else VideoApply.aspect(video(GameExtras.ALL), e.shape)

    @Test fun aWidePictureGoesUpWideAndAMenuStays4by3() {
        assertEquals(16 to 9, shown(early(listed, "NMQE", mark = 2), 2))
        assertEquals(4 to 3, shown(early(listed, "NMQE", mark = 1), 1))
        assertEquals(16 to 9, shown(early(camera, "NBKE", mark = 2), 2))
    }
    @Test fun goldenEyesPicturesGoByTheirMarkAsAnyWidenedGames() {
        for (md5 in listOf(bond, null)) for ((mark, shape) in listOf(2 to (16 to 9), 1 to (4 to 3))) {
            val e = early(md5, "NGEE", mark = mark); assertTrue(e.autoWide); assertFalse(e.ownMode); assertEquals(shape, shown(e, mark))
        }
    }
    @Test fun aStateFromBeforeOrSavedWithWidescreenOffIsA4by3Picture() = assertEquals(4 to 3, shown(early(listed, "NMQE"), null))
    @Test fun widescreenTurnedOffSinceTheSave() {
        for (mark in listOf(1, 2, null)) assertEquals(4 to 3, shown(early(listed, "NMQE", row = "off", mark = mark), mark))
    }
    @Test fun theGamesOwn16by9ModeAndACodeInCheatsAreStretched() {
        // Their pictures have no mark and are squeezed, as the game's are
        assertEquals(16 to 9, shown(early(other, "NGEE"), null))
        assertEquals(16 to 9, shown(early(other, "NSME", cheats = listOf(code)), null))
        assertEquals(16 to 9, shown(early(listed, "NMQE", cheats = listOf(code)), null))
        assertEquals(4 to 3, shown(early(other, "NSME", cheats = listOf(lives)), null))
    }
    @Test fun aMarkedPictureSaysTheGameIsListed() {
        // A start from another app, before anything was kept of the game
        assertTrue(early(null, null, mark = 2).autoWide); assertTrue(early(null, null, mark = 1).autoWide)
        assertNull(early(null, null, row = "off", mark = 2).shape); assertNull(early(null, null).shape)
        assertNull(early(null, null, mark = 2, parallel = false).shape)
        assertFalse(early(other, "NSME", mark = 2).autoWide) // another ROM is known: the game's own answer
    }
    @Test fun firstPlacementUsesTheGameCropOnlyForTheMatchingSave() {
        val kept = HeldShape.Game(listed, "NALE")
        val crop = HeldShape.Game().or(kept).cropKey
        assertEquals(4, GameCrop.lines(crop, VideoSettings.DEFAULTS))
        assertNull(GameCrop.lines(crop, VideoSettings(mapOf(VideoKey.Crop to "0"))))
        assertNull(HeldShape.Game(other).or(kept).cropKey)
        assertEquals("CZLE", HeldShape.Game(gameCode = "CZLE").or(kept).cropKey)
        val beta = HeldShape.Game("b6fd2a048d1f4f324cebc97ba09872bb")
        assertEquals(8, GameCrop.lines(HeldShape.Game().or(beta).cropKey, VideoSettings.DEFAULTS))
    }

    @Test fun whatIsKeptOfAGameFillsWhatTheStartDoesNotSay() {
        val kept = HeldShape.Game(listed, "NMQE", key)
        assertEquals(kept, HeldShape.Game.of(kept.text())); assertEquals(HeldShape.Game(listed), HeldShape.Game.of(HeldShape.Game(listed).text()))
        assertNull(HeldShape.Game.of(null)); assertNull(HeldShape.Game.of("x"))
        assertEquals(kept, HeldShape.Game().or(kept)); assertEquals(kept, HeldShape.Game(listed.uppercase(), "NMQE").or(kept).copy(md5 = listed))
        assertEquals(HeldShape.Game(other, "NSME"), HeldShape.Game(other, "NSME").or(kept)) // another ROM under the same save name
        assertEquals(HeldShape.Game(other), HeldShape.Game(other).or(null))
    }
}
