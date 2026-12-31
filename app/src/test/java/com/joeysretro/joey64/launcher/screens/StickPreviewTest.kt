package com.joeysretro.joey64.launcher.screens

import android.content.SharedPreferences
import com.joeysretro.joey64.Controllers
import com.joeysretro.joey64.controls.ControlsSet
import com.joeysretro.joey64.controls.Hotkeys
import com.joeysretro.joey64.controls.PadTry
import com.joeysretro.joey64.controls.PlayerInput
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.controls.StickSource
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stick feel's preview, View controller and the game: the same stick gives the same number. */
class StickPreviewTest {
    private val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, _, a -> a?.getOrNull(1) } as SharedPreferences
    private val feels = listOf(StickFeel(), StickFeel(range = 150), StickFeel(gate = true), StickFeel(range = 120, gate = true, antiDeadZone = 20), StickFeel(swap = true))
    private val moves = listOf(floatArrayOf(.75f, .25f, 0f, 0f, 0f, 0f), floatArrayOf(-1f, -1f, 0f, 0f, 0f, 0f), floatArrayOf(.05f, 0f, 0f, 0f, 0f, 0f),
        floatArrayOf(0f, 0f, .5f, -.9f, 0f, 0f), floatArrayOf(.3f, 0f, 0f, 0f, .8f, .1f), FloatArray(6))

    @Test fun allThreeAgree() {
        for (source in StickSource.entries) for (feel in feels) for (raw in moves) {
            val set = ControlsSet.defaults().let { it.with(0, it.players[0].copy(stick = source, feel = feel)) }
            val setup = set.players[0]
            val cal = Controllers.StickCal("test", .85f, prefs)
            val (lx, ly) = cal.apply(0, raw[0], raw[1]); val (rx, ry) = cal.apply(1, raw[2], raw[3])
            val game = PlayerInput(setup).also { it.setAxes(lx, ly, rx, ry); it.setTriggers(raw[4], raw[5]) }.stick()
            val view = PadTry(0, set, Hotkeys()).axes(lx, ly, rx, ry, 0f, 0f, raw[4], raw[5])
            val popup = stickPreview(setup, floatArrayOf(lx, ly, rx, ry, raw[4], raw[5])).game
            val what = "$source $feel ${raw.toList()}"
            assertEquals(what, game, popup)
            assertEquals(what, game, view.x to view.y)
        }
    }

    @Test fun rangeGoesPastFullTilt() {
        val setup = ControlsSet.defaults().players[0].copy(stick = StickSource.LeftStick, feel = StickFeel(range = 150))
        assertTrue(stickPreview(setup, floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f)).game.first > 1.4f)
    }
}
