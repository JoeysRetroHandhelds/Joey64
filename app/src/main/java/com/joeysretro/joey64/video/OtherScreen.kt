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
            .filter { it.displayId != own && it.isValid && it.state != Display.STATE_OFF && (seen(it) || anyDisplay(c)) }
            .sortedBy { if (builtIn(it)) 1 else 0 }.also { second = it.isNotEmpty() && builtIn(it.first()) }

    /**
     * The other screen is the device's own second one, as last looked ([others]): [OFF] is called Off then. Android repeats
     * the picture on a TV by itself, so there the same choice is Mirror this screen.
     */
    @Volatile var second = false
        private set

    /**
     * Whether somebody can look at a screen of this kind: a panel of the device, a TV on a cable or over Wi-Fi. Android also
     * lists virtual ones (a screen recording, another app's window, the developer options' simulated display): the game would
     * go where nobody sees it. [type]: [typeOf]; 0 (not known) counts only with [product], what a real screen says about itself.
     */
    fun seen(type: Int, private: Boolean, product: Boolean): Boolean = !private && when (type) {
        INTERNAL, CABLE, WIFI -> true
        0 -> product
        else -> false
    }
    private fun seen(d: Display) = seen(typeOf(d), d.flags and Display.FLAG_PRIVATE != 0, Build.VERSION.SDK_INT >= 31 && d.deviceProductInfo != null)

    const val INTERNAL = 1
    const val CABLE = 2
    const val WIFI = 3
    /** Android's own word for what a display is (Display.TYPE_*, not in the SDK), 0 when it can't be read. */
    fun typeOf(d: Display): Int = try { getType?.invoke(d) as? Int ?: 0 } catch (_: Exception) { 0 }
    private val getType by lazy { try { Display::class.java.getMethod("getType") } catch (_: Exception) { null } }

    /** Debug builds with `files/dev_any_display`: simulated displays count too, for checks without a TV. */
    private fun anyDisplay(c: Context) = com.joeysretro.joey64.BuildConfig.DEBUG && java.io.File(c.filesDir, "dev_any_display").exists()

    /** Part of the device, as far as Android says, or a small screen on its cable port: one clipped to the device, not a TV. */
    fun builtIn(d: Display): Boolean = typeOf(d) == INTERNAL || Build.VERSION.SDK_INT >= 31 &&
        d.deviceProductInfo?.connectionToSinkType == android.hardware.display.DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN || typeOf(d) == CABLE && clippedOn(d)

    private fun clippedOn(d: Display): Boolean {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") d.getRealMetrics(m) // xdpi and ydpi are the panel's as it is built, like its mode
        return clipOn(d.mode.physicalWidth, d.mode.physicalHeight, m.xdpi, m.ydpi)
    }

    /**
     * Whether a screen of [w] x [h] pixels with these dots per inch is 9 inches or less across. Not known counts as a TV: a screen
     * that doesn't say its size gets one of Android's round densities, and some TVs give their shape for it, 16 x 9 cm.
     */
    fun clipOn(w: Int, h: Int, xdpi: Float, ydpi: Float): Boolean {
        if (w <= 0 || h <= 0 || !(xdpi > 0f) || !(ydpi > 0f) || xdpi.isInfinite() || ydpi.isInfinite()) return false
        if (xdpi == ydpi && xdpi in ROUND_DPI) return false
        val wide = maxOf(w / xdpi, h / ydpi) * 25.4f
        val high = minOf(w / xdpi, h / ydpi) * 25.4f
        if (Math.round(wide) in 159..161 && (Math.round(high) in 89..91 || Math.round(high) in 99..101)) return false
        return Math.hypot(wide.toDouble(), high.toDouble()) <= SMALL_INCHES * 25.4
    }
    private const val SMALL_INCHES = 9.0
    private val ROUND_DPI = setOf(120f, 160f, 213f, 240f, 320f, 480f, 640f)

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

    /**
     * Where the stats are while the other screen has the game: there while a separate controller plays, else on the device.
     * With both in use the separate controller counts, so two players don't send them back and forth.
     */
    class StatsPlace {
        /** On the other screen, with the game. */
        var there = false
            private set
        private var farAt = 0L
        /** A press by a controller that isn't part of the device ([farPad]), or by the device's own controls or a finger. */
        fun press(farPad: Boolean, now: Long) {
            if (farPad) { farAt = now; there = true } else if (there && now - farAt >= FAR_QUIET_MS) there = false
        }
        /** The other screen came or went, or was picked: [far] when a separate controller plays, so the stats are there from the start. */
        fun reset(far: Boolean = false) { there = far; farAt = 0L }
    }
    /** How long a separate controller has been quiet before the device's own controls take the stats back. */
    const val FAR_QUIET_MS = 5_000L
}

/**
 * The pause owed once the game's other screen went. It is owed until the pause menu was there to see: a screen that comes
 * back while a save or load still runs behind the hidden menu doesn't take it away.
 */
internal class LostPause {
    var owed = false
        private set
    /** The screen went; with the menu up ([menuThere]) the menu came along, and that is the pause. */
    fun lost(menuThere: Boolean) { if (!menuThere) owed = true }
    fun shown() { owed = false }
    /** The menu closed; [seen]: it was on screen, not hidden behind a save or load. */
    fun closed(seen: Boolean) { if (seen) owed = false }
}
