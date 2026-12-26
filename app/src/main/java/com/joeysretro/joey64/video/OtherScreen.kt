package com.joeysretro.joey64.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display

/** A screen besides the device's own as the settings name it: its name, and "1080p, 60 Hz". */
data class OtherScreenInfo(val name: String?, val builtIn: Boolean, val picture: String)

/**
 * Settings › Video › Other screen ([VideoKey.OtherScreen], All games only): what a TV on the USB-C or HDMI port shows while
 * a game plays, or the second screen of a handheld with two. The row is there on a device with two screens, or once a TV
 * was connected ([noteSeen]).
 */
object OtherScreen {
    const val OFF = "off"
    const val GAME = "game"
    const val MENU = "menu"

    private const val SEEN = "other_screen_seen"
    private const val ASKED = "other_screen_asked"
    private fun prefs(c: Context) = c.getSharedPreferences("device", Context.MODE_PRIVATE)

    /** The screens Android lets an app show a window of its own on besides [own], those plugged in before a second one of the device's. */
    fun others(c: Context, own: Int = Display.DEFAULT_DISPLAY): List<Display> =
        c.getSystemService(DisplayManager::class.java).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.displayId != own && it.isValid && it.state != Display.STATE_OFF }
            .sortedBy { if (builtIn(it)) 1 else 0 }

    /** Part of the device, not plugged in, as far as Android says (12 and up). */
    fun builtIn(d: Display): Boolean = Build.VERSION.SDK_INT >= 31 &&
        d.deviceProductInfo?.connectionToSinkType == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN

    fun info(d: Display): OtherScreenInfo {
        val product = if (Build.VERSION.SDK_INT >= 31) d.deviceProductInfo?.name else null
        return OtherScreenInfo((product ?: d.name).trim().takeIf { it.isNotEmpty() }, builtIn(d),
            // A handheld's second panel can be built upright and used sideways.
            picture(maxOf(d.mode.physicalWidth, d.mode.physicalHeight), minOf(d.mode.physicalWidth, d.mode.physicalHeight), d.mode.refreshRate))
    }

    /** "1080p, 60 Hz"; a size that isn't a TV's as it is, "960 x 720, 60 Hz". */
    fun picture(w: Int, h: Int, hz: Float): String {
        val size = when (w to h) {
            3840 to 2160, 4096 to 2160 -> "4K"
            2560 to 1440 -> "1440p"
            1920 to 1080 -> "1080p"
            1280 to 720 -> "720p"
            else -> "$w x $h"
        }
        return "$size, ${Math.round(hz)} Hz"
    }

    /** Whether the row is shown: a screen is there now, or was once. */
    fun rowShown(c: Context): Boolean = prefs(c).getBoolean(SEEN, false) || others(c).isNotEmpty().also { if (it) noteSeen(c) }

    fun noteSeen(c: Context) { if (!prefs(c).getBoolean(SEEN, false)) prefs(c).edit().putBoolean(SEEN, true).apply() }

    /** Whether the card asks about a TV connected in play: once per install, and only while the row was left alone. */
    fun asks(c: Context, row: String): Boolean = row == OFF && !prefs(c).getBoolean(ASKED, false)
    fun asked(c: Context) = prefs(c).edit().putBoolean(ASKED, true).apply()

    /**
     * Where the pause menu opens. [choice]: the row's; [touchable]: the other screen is the device's own second one;
     * [farPad]: the last press came from a controller that isn't part of the device; [touched]: it was a finger.
     */
    fun menuThere(choice: String, touchable: Boolean, farPad: Boolean, touched: Boolean): Boolean = when (choice) {
        // The menu's place is the other screen; a TV can't be touched, so a finger on the device gets it on the device.
        MENU -> touchable || !touched
        // With the game on the other screen the menu is in the player's hands, unless the hands hold another controller.
        GAME -> farPad
        else -> false
    }
}
