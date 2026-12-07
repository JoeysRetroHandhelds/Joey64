package com.joeysretro.joey64.video

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTurnTest {
    private val land = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    private val port = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    private val free = ActivityInfo.SCREEN_ORIENTATION_FULL_USER

    @Test fun gamesOnlyIsTheOldWay() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ScreenTurn.library(emptyMap()))
        assertEquals(land, ScreenTurn.game(emptyMap(), null))
    }

    @Test fun bothHoldsTheLibraryAndGames() {
        val all = mapOf(VideoKey.Orientation to "portrait", VideoKey.OrientationUse to "both")
        assertEquals(port, ScreenTurn.library(all))
        assertEquals(port, ScreenTurn.game(all, null))
        // A game's own Which way wins for that game.
        assertEquals(land, ScreenTurn.game(all, mapOf(VideoKey.Orientation to "landscape")))
    }

    @Test fun libraryOnlyLetsGamesTurn() {
        val all = mapOf(VideoKey.Orientation to "landscape", VideoKey.OrientationUse to "library")
        assertEquals(land, ScreenTurn.library(all))
        assertEquals(free, ScreenTurn.game(all, null))
        assertEquals(port, ScreenTurn.game(all, mapOf(VideoKey.Orientation to "portrait")))
    }
}
