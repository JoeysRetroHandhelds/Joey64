package com.joeysretro.joey64.launcher.components

import com.joeysretro.joey64.achievements.UnlockSound
import com.joeysretro.joey64.controls.ControlsSet
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.touch.TouchSettings
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every number a bar can set comes back from its file as it was, those between the old steps too. */
class NumbersReadBackTest {
    @Test fun players() {
        val p = ControlsSet.defaults().players[0]
        for (n in PlayerSetup.DEAD_ZONE_RANGE) assertEquals(n, PlayerSetup.fromJson(p.copy(deadZone = n).toJson(), p).deadZone)
        for (n in PlayerSetup.RUMBLE_RANGE) assertEquals(n, PlayerSetup.fromJson(p.copy(rumbleStrength = n).toJson(), p).rumbleStrength)
    }

    @Test fun stickFeel() {
        val f = StickFeel()
        for (n in StickFeel.RANGE_LIMITS) assertEquals(n, StickFeel.fromJson(f.copy(range = n).toJson(), f).range)
        for (n in StickFeel.ANTI_LIMITS) assertEquals(n, StickFeel.fromJson(f.copy(antiDeadZone = n).toJson(), f).antiDeadZone)
        for (n in StickFeel.TRIGGER_LIMITS) assertEquals(n, StickFeel.fromJson(f.copy(triggerThreshold = n).toJson(), f).triggerThreshold)
    }

    @Test fun touch() {
        val t = TouchSettings()
        for (n in TouchSettings.OPACITY_RANGE) assertEquals(n, TouchSettings.fromJson(t.copy(opacity = n).toJson()).opacity)
        for (n in TouchSettings.SENS_RANGE) assertEquals(n, TouchSettings.fromJson(t.copy(sensitivity = n).toJson()).sensitivity)
        for (n in TouchSettings.DEAD_RANGE) assertEquals(n, TouchSettings.fromJson(t.copy(deadZone = n).toJson()).deadZone)
        for (n in TouchSettings.FULL_RANGE) assertEquals(n, TouchSettings.fromJson(t.copy(fullAt = n).toJson()).fullAt)
    }

    @Test fun unlockSound() = assertEquals(0..100, UnlockSound.VOLUME_RANGE)

    @Test fun picture() {
        for ((k, range) in VideoSettings.COLOUR_RANGE + mapOf(VideoKey.SharpenStrength to VideoSettings.STRENGTH_RANGE, VideoKey.OverlayOpacity to 0..100))
            for (n in range) assertEquals("$n", VideoSettings.fromJson(VideoSettings.toJson(mapOf(k to "$n")))[k])
    }
}
