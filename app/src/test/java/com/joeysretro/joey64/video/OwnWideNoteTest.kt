package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The popup at game start for a game with a 16:9 mode of its own that Widescreen stretches. */
class OwnWideNoteTest {
    private val code = "8133B4D6 3FE3"
    private fun due(gameCode: String?, wide: String = GameExtras.ALL, aspect: String = "auto", cheats: List<String> = emptyList(),
                    room: Boolean = false, hidden: Boolean = false): Boolean {
        val v = VideoSettings(mapOf(VideoKey.Widescreen to wide, VideoKey.Aspect to aspect))
        val on = ExtrasOn.withOwnMode(ExtrasOn.NONE.copy(wideCodes = listOf(code)), gameCode, v, false)
        return OwnWideNote.due(on, v, cheats, room, hidden)
    }

    @Test fun showsForAGameWithItsOwnOptionWhileStretched() { assertTrue(due("NGEE")); assertTrue(due("NPDE")); assertTrue(due("NGEE", aspect = "16:9")) }
    @Test fun notWithWidescreenOff() { assertFalse(due("NGEE", wide = "off")); assertFalse(due("NGEE", wide = "off", aspect = "16:9")) }
    @Test fun notForAGameWithoutOne() { assertFalse(due("NSME")); assertFalse(due(null)) }
    @Test fun notWhenAspectKeepsThePicture4by3() = assertFalse(due("NGEE", aspect = "4:3"))
    @Test fun notWithAWidescreenCodeOnInCheats() { assertFalse(due("NGEE", cheats = listOf(code))); assertTrue(due("NGEE", cheats = listOf("8033B21E 0064"))) }
    @Test fun notInARoomOrOnceTurnedOff() { assertFalse(due("NGEE", room = true)); assertFalse(due("NGEE", hidden = true)) }
    @Test fun automaticWidescreenIsNotAnOwnMode() {
        val v = VideoSettings(mapOf(VideoKey.Widescreen to GameExtras.ALL))
        assertFalse(OwnWideNote.due(AutoWide.shaped(ExtrasOn.NONE, AutoWide.Decision(true, "on")), v, emptyList(), false, false))
    }
    @Test fun aGameIsKnownByItsMd5ElseItsSaveName() {
        assertEquals("abc", OwnWideNote.key("ABC", "GoldenEye")); assertEquals("GoldenEye", OwnWideNote.key(null, "GoldenEye")); assertNull(OwnWideNote.key("", ""))
    }
}
