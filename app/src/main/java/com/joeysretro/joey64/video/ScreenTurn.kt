package com.joeysretro.joey64.video

import android.content.pm.ActivityInfo

/**
 * Screen orientation's Which way and Use it for (approved orient mockup 2026-12-07, joey64-notes docs/img/orient.png; Joey on a
 * Fold 8: "there's no way to set the UI to landscape"). Which way is [VideoKey.Orientation] (a game may have its own), Use it
 * for is [VideoKey.OrientationUse], All games only: "games" (the default: the library turns with the device, as before),
 * "both", or "library" (the library is held, games turn with the device unless a game has its own Which way).
 */
object ScreenTurn {
    const val GAMES = "games"
    const val BOTH = "both"
    const val LIBRARY = "library"

    /** The activity orientation for a Which way value. */
    fun of(which: String): Int = when (which) {
        "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        "auto" -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun use(all: Map<VideoKey, String>) = all[VideoKey.OrientationUse] ?: VideoKey.OrientationUse.default

    /** The library's (LauncherActivity): All games' Which way when Use it for takes the library in, else as the device turns. */
    fun library(all: Map<VideoKey, String>): Int =
        if (use(all) == BOTH || use(all) == LIBRARY) of(all[VideoKey.Orientation] ?: VideoKey.Orientation.default)
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    /** A game's (MainActivity): its own Which way when it has one; else All games', unless Use it for is the library only. */
    fun game(all: Map<VideoKey, String>, own: Map<VideoKey, String>?): Int {
        own?.get(VideoKey.Orientation)?.let { return of(it) }
        return if (use(all) == LIBRARY) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else of(all[VideoKey.Orientation] ?: VideoKey.Orientation.default)
    }
}
