package com.joeysretro.joey64.onscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How long the battery still lasts at this play's own use, or null while that can't be told: from the moments the
 * level goes down while the game runs, so a level that moves in big steps needs as many of them (and longer) as a fine one.
 * It starts over when the power is plugged in or out, when the level goes up, and after [GAP_MS] without a frame (a
 * pause, sleep, another app). Times are SystemClock.elapsedRealtime's, which counts sleep too.
 */
class BatteryLeft {
    private class Drop(val at: Long, val level: Int)

    private val drops = ArrayDeque<Drop>()
    private var level = -1
    private var plugged = false
    private var since = 0L
    private var played = NEVER

    private fun startOver(now: Long) { drops.clear(); since = now }

    /** The battery as Android just said: its level in percent, and whether the power is connected. */
    fun seen(level: Int, plugged: Boolean, now: Long) {
        val before = this.level
        val switched = plugged != this.plugged
        this.level = level; this.plugged = plugged
        if (before < 0 || switched || plugged || level > before) startOver(now)
        else if (level < before) drops.addLast(Drop(now, level))
        while (drops.size > KEEP) drops.removeFirst()
    }

    /** The game has run frames since the last call. */
    fun playing(now: Long) {
        if (played == NEVER || now - played > GAP_MS) startOver(now)
        played = now
    }

    /** Minutes left, to the nearest ten; null while there's no telling. */
    fun minutes(now: Long): Int? {
        if (plugged || played == NEVER || now - played > GAP_MS || now - since < MIN_MS || drops.size < 2) return null
        // The latest drops that tell enough, and all of the last [RECENT_MS]: a new resolution or brightness shows soon.
        val last = drops.last()
        for (i in drops.size - 2 downTo 0) {
            val first = drops[i]
            val used = first.level - last.level
            val step = (i + 1 until drops.size).maxOf { drops[it - 1].level - drops[it].level }
            val span = last.at - first.at
            if (used < STEPS * step || span < MIN_SPAN_MS) continue
            if (i > 0 && now - drops[i - 1].at <= RECENT_MS) continue
            // A next step that is overdue says it now goes slower than the drops do.
            val perPercent = max(span.toDouble() / used, (now - first.at).toDouble() / (used + step))
            val left = (level * perPercent - (now - last.at)) / 60_000
            if (left > MAX_MIN) return null
            return max(1, (left / 10).roundToInt()) * 10
        }
        return null
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE
        const val GAP_MS = 2 * 60_000L
        const val MIN_MS = 10 * 60_000L
        const val MIN_SPAN_MS = 6 * 60_000L
        const val RECENT_MS = 20 * 60_000L
        /** So many times the biggest step must have gone: 3% of a level that moves by one, 15% of one that moves by five. */
        const val STEPS = 3
        const val MAX_MIN = 24 * 60
        private const val KEEP = 100

        /** "3 h 10 min", "2 h", "50 min". */
        fun text(w: Words, minutes: Int): String = when {
            minutes < 60 -> w.get(R.string.game_details_minutes, minutes)
            minutes % 60 == 0 -> w.get(R.string.game_details_hours, minutes / 60)
            else -> w.get(R.string.game_details_hours_minutes, minutes / 60, minutes % 60)
        }

        /** "Battery 62% · 3 h 10 min left", "Battery 62% · charging", "Battery 62%"; null without a battery. */
        fun line(w: Words, b: BatteryNow): String? {
            val level = w.get(R.string.stats_battery, b.level ?: return null)
            val more = if (b.charging) w.get(R.string.stats_charging) else b.minutes?.let { w.get(R.string.stats_time_left, text(w, it)) }
            return if (more == null) level else level + w.get(R.string.common_separator) + more
        }
    }
}

/** The battery now: [level] in percent (null: the device has none), [charging], and the [minutes] left where known. */
data class BatteryNow(val level: Int? = null, val charging: Boolean = false, val minutes: Int? = null)

/** The time of day as the device's own clock is set: "9:12 PM" or "21:12". */
fun clockNow(context: Context): String = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date())

/** Follows the battery while the game screen is in front, for [BatteryLeft]. [frames]: how many frames the game has run. */
class BatteryWatch(private val context: Context, private val frames: () -> Long) {
    private val left = BatteryLeft()
    private val handler = Handler(Looper.getMainLooper())
    private var level: Int? = null
    private var charging = false
    private var ran = -1L
    private var on = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = read(i)
    }
    private val tick = object : Runnable {
        override fun run() {
            val n = frames()
            if (ran >= 0 && n != ran) left.playing(SystemClock.elapsedRealtime())
            ran = n
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun read(i: Intent) {
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (l < 0 || scale <= 0 || !i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) { level = null; return }
        val now = l * 100 / scale
        level = now
        charging = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        left.seen(now, i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, SystemClock.elapsedRealtime())
    }

    fun start() {
        if (on) return
        on = true
        // A sticky broadcast: the battery as it is now comes back at once.
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::read)
        handler.post(tick)
    }

    fun stop() {
        if (!on) return
        on = false
        handler.removeCallbacks(tick)
        context.unregisterReceiver(receiver)
    }

    fun now() = BatteryNow(level, charging, if (level == null) null else left.minutes(SystemClock.elapsedRealtime()))

    private companion object { const val TICK_MS = 5_000L }
}
