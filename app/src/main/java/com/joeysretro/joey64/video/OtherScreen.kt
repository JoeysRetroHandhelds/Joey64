package com.joeysretro.joey64.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display

/** A screen besides the device's own as the settings name it: its name, and "1080p, 60 Hz". */
data class OtherScreenInfo(val name: String?, val builtIn: Boolean, val picture: String)

/** What a window on another screen is for: the game, or a page from the game. */
enum class ScreenRole { Game, Page }

/** Settings › Video › Screens as a play uses it: [tv]: [OtherScreen.TV], [OtherScreen.INFO] or [OtherScreen.MIRROR]. */
data class ScreenWants(val tv: String = OtherScreen.TV, val companion: Boolean = false, val swap: Boolean = false) {
    companion object {
        fun of(v: VideoSettings) = ScreenWants(v[VideoKey.TvOutput], v.on(VideoKey.CompanionScreen), v.on(VideoKey.SwapScreens))
        /** Debug builds, `--es screen tv|info|mirror|companion|swap|swappage`. */
        fun dev(s: String) = when (s) {
            "companion" -> ScreenWants(OtherScreen.MIRROR, companion = true)
            "swap" -> ScreenWants(swap = true)
            "swappage" -> ScreenWants(companion = true, swap = true)
            else -> ScreenWants(s)
        }
    }
}

/**
 * Settings › Video › Screens' TV output, Companion screen and Swap screens (all games only): what a TV on the USB-C or HDMI
 * port and the second screen of a handheld with two show while a game plays. TV output's row is there once a TV was
 * connected ([noteTv]), the other two on a device with a second screen.
 */
object OtherScreen {
    const val TV = "tv"
    const val INFO = "info"
    const val MIRROR = "mirror"

    /** A build with a page from a game in it (companion/): only then Companion screen and TV + Game info are offered and asked for. */
    const val PAGES = com.joeysretro.joey64.BuildConfig.GAME_PAGES

    /**
     * What goes on which screen: [tv] and [second], display ids, null when there is none. A TV that takes the game decides
     * alone, and Swap screens rests while any TV is connected. [page]: the game that plays has a page; without one a screen
     * is as if the page weren't asked for.
     */
    fun plan(want: ScreenWants, tv: Int?, second: Int?, page: Boolean): Map<Int, ScreenRole> = when {
        tv != null && want.tv != MIRROR -> buildMap {
            put(tv, ScreenRole.Game)
            if (page && want.tv == INFO && second != null) put(second, ScreenRole.Page)
        }
        second == null -> emptyMap()
        tv == null && want.swap -> mapOf(second to ScreenRole.Game)
        page && want.companion -> mapOf(second to ScreenRole.Page)
        else -> emptyMap()
    }

    /** Whether the page is on the device's own screen, which the game left: a TV has it, or the second screen (Swap screens). */
    fun pageHere(want: ScreenWants, tv: Int?, second: Int?): Boolean =
        if (tv != null) want.tv == INFO && second == null else want.swap && want.companion && second != null

    /** Whether a screen would show a page if the game has one; [refused]: the screens that take no window. */
    fun pageWanted(want: ScreenWants, tv: Int?, second: Int?, refused: Set<Int> = emptySet(), pages: Boolean = PAGES): Boolean {
        if (!pages || !want.companion && want.tv != INFO) return false
        val plan = plan(want, tv, second, page = true).filterKeys { it !in refused }
        return ScreenRole.Page in plan.values || (ScreenRole.Game in plan.values && pageHere(want, tv, second))
    }

    private const val TV_SEEN = "tv_seen"
    private fun prefs(c: Context) = c.getSharedPreferences("device", Context.MODE_PRIVATE)

    /** The screens Android lets an app show a window of its own on besides [own]. */
    fun others(c: Context, own: Int = Display.DEFAULT_DISPLAY): List<Display> =
        c.getSystemService(DisplayManager::class.java).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.displayId != own && it.isValid && it.state != Display.STATE_OFF && (seen(it) || anyDisplay(c)) }

    /** The TV there is, not the device's own second screen; [second]: that one, not a TV. */
    fun tv(c: Context): Display? = others(c).firstOrNull { !builtIn(it) }
    fun second(c: Context): Display? = others(c).firstOrNull { builtIn(it) }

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
     * Whether a screen of [w] x [h] pixels with these dots per inch is 3 to 9 inches across. Not known counts as a TV: a screen
     * that doesn't say its size gets one of Android's round densities, and some TVs give their shape for it, 16 x 9 cm or 4 x 3.
     */
    fun clipOn(w: Int, h: Int, xdpi: Float, ydpi: Float): Boolean {
        if (w <= 0 || h <= 0 || !(xdpi > 0f) || !(ydpi > 0f) || xdpi.isInfinite() || ydpi.isInfinite()) return false
        if (xdpi == ydpi && xdpi in ROUND_DPI) return false
        val wide = maxOf(w / xdpi, h / ydpi) * 25.4f
        val high = minOf(w / xdpi, h / ydpi) * 25.4f
        if (Math.round(wide) in 159..161 && (Math.round(high) in 89..91 || Math.round(high) in 99..101)) return false
        return Math.hypot(wide.toDouble(), high.toDouble()) / 25.4 in LEAST_INCHES..SMALL_INCHES
    }
    private const val LEAST_INCHES = 3.0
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

    /** Whether TV output's row is shown: a TV is there now, or was once. */
    fun tvRow(c: Context): Boolean = prefs(c).getBoolean(TV_SEEN, false) || (tv(c) != null).also { if (it) noteTv(c) }

    fun noteTv(c: Context) { if (!prefs(c).getBoolean(TV_SEEN, false)) prefs(c).edit().putBoolean(TV_SEEN, true).apply() }

    /**
     * Whether the pause menu opens on the screen the game went to ([away]) and not on the device. On a [tv]: always, a handheld
     * may turn its own screens off while one is connected; only a finger ([touch]: the last press was one) gets it on the
     * device, where it can be touched. On the device's second screen: only for a separate controller ([farPad]: the last press
     * came from one, [pad]) that one of the [players] has, or that the card is about.
     */
    fun menuThere(away: Boolean, tv: Boolean, touch: Boolean, farPad: Boolean, pad: Int, players: Collection<Int>, about: Int? = null): Boolean =
        away && if (tv) !touch else farPad && (pad in players || pad == about)

    /** Whether the stats are on the screen the game went to: always on a [tv], on the second screen while [StatsPlace.there]. */
    fun statsThere(tv: Boolean, place: StatsPlace): Boolean = tv || place.there

    /**
     * Where the stats are while the device's second screen has the game: there while a separate controller plays, else on the device.
     * With both in use the separate controller counts, so two players don't send them back and forth.
     */
    class StatsPlace {
        /** On the other screen, with the game. */
        var there = false
            private set
        private var farAt: Long? = null
        private fun farLately(now: Long) = farAt.let { it != null && now - it < FAR_QUIET_MS }
        /** A press by a controller that isn't part of the device ([farPad]), or by the device's own controls or a finger. */
        fun press(farPad: Boolean, now: Long) {
            if (farPad) { farAt = now; there = true } else if (there && !farLately(now)) there = false
        }
        /**
         * The other screen came or went, or was picked: [far] when a separate controller plays, so the stats are there from the
         * start. One used a moment ago still counts: a new window changes nothing about who plays. Not once no player has one ([any]).
         */
        fun reset(far: Boolean, any: Boolean, now: Long) { if (!any) farAt = null; there = far || farLately(now) }
        /** No player has a separate controller any more. */
        fun farGone() { there = false; farAt = null }
    }

    /** What played the game last, for [farPlays]: nothing yet, or the device's own controls or a finger; else a controller's id. */
    const val NOBODY = -2
    const val OWN = -1
    /**
     * Whether a separate controller plays: [last] is one of the players' ([players]: the connected ones that have a player), or
     * nothing was pressed yet, or by one that is gone, and a player has one.
     */
    fun farPlays(last: Int, players: Collection<Int>): Boolean = last != OWN && players.isNotEmpty()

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
