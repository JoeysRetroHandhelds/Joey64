package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.video.VideoApply
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoStore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PacingDisplayTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun matchesLaunchWithGlobalAndPerGameOverrides() {
        val audio = AudioStore(tmp.newFolder())
        val video = VideoStore(tmp.newFolder())
        val before = VideoKey.highRefresh
        try {
            for (high in listOf(false, true)) for (low in listOf(false, true)) {
                VideoKey.highRefresh = high
                audio.saveAll(mapOf(AudioKey.Latency to if (low) "low" else "safe"))
                audio.saveGame("own", mapOf(AudioKey.Latency to if (low) "auto" else "low"))
                for (choice in listOf("auto", "timed", "steady", "lowest")) {
                    video.saveAll(mapOf(VideoKey.Pacing to choice))
                    val override = if (choice == "auto") "lowest" else "auto"
                    video.saveGame("own", mapOf(VideoKey.Pacing to override))
                    for (game in listOf(null, "inherit", "own")) {
                        val saved = if (game == "own") override else choice
                        val isLow = if (game == "own") !low else low
                        val v = video.forGame(game)
                        val display = PacingDisplay(v[VideoKey.Pacing], audio.forGame(game).latencyMode == 1)
                        assertEquals(high && isLow && saved in listOf("auto","timed"), display.explain)
                        assertEquals(if (!high) "lowest" else if (isLow) "steady" else "timed", display.auto)
                        val launch = VideoApply.of(v, true, isLow).env["N64_SWAP_INTERVAL"]
                        assertEquals(launch == "3" && saved != "steady", display.explain)
                        assertEquals(saved, video.forGame(game)[VideoKey.Pacing])
                    }
                }
            }
        } finally { VideoKey.highRefresh = before }
    }
}
