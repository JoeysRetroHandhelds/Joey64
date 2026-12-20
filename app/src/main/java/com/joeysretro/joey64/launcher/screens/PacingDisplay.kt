package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.video.VideoKey

/** Mirrors VideoApply for the next launch. The tick still belongs to the saved choice. */
internal class PacingDisplay(saved: String, lowAudio: Boolean) {
    private val fallback = lowAudio && VideoKey.highRefresh
    val auto = if (fallback) "steady" else VideoKey.pacingAuto
    val explain = fallback && VideoKey.pacing(saved) == "timed"
}
