package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoPanelTest {
    private val own = mapOf(VideoKey.Resolution to "4x")

    /** The game's own 4x, 2x by the hotkey, then Global set to 1x: the game goes on at 2x. */
    @Test fun aGlobalPickTheGameHidesLeavesTheRunningGame() {
        assertNull(playedPick(VideoKey.Resolution, allGames = true, own = own))
        // What the game is set to is the same before and after it.
        assertEquals("4x", VideoSettings.resolve(mapOf(VideoKey.Resolution to "2x"), own)[VideoKey.Resolution])
        assertEquals("4x", VideoSettings.resolve(mapOf(VideoKey.Resolution to "1x"), own)[VideoKey.Resolution])
    }

    @Test fun aGlobalPickTheGameUsesIsPlayed() {
        assertEquals(VideoKey.Resolution, playedPick(VideoKey.Resolution, allGames = true, own = emptyMap()))
        assertEquals(VideoKey.Resolution, playedPick(VideoKey.Resolution, allGames = true, own = mapOf(VideoKey.Aspect to "16:9")))
    }

    /** The game's own value picked again after the hotkey goes back to it. */
    @Test fun aPickForThisGameIsPlayed() {
        assertEquals(VideoKey.Resolution, playedPick(VideoKey.Resolution, allGames = false, own = own))
        assertNull(playedPick(null, allGames = false, own = own))
    }
}
