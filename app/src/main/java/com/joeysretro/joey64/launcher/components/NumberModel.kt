package com.joeysretro.joey64.launcher.components

import kotlin.math.abs

/**
 * What the number pad has typed. Numbers are whole; with [decimals] they count the last place, 115 for 1.15. The first
 * digit takes the old number's place, and a number outside [range] can be typed but not kept.
 */
class NumberPadModel(val range: IntRange, val decimals: Int = 0, start: Int) {
    var text = show(start, decimals)
        private set
    /** Nothing typed yet: the old number still stands there. */
    var fresh = true
        private set

    private val most = maxOf(abs(range.first), abs(range.last)).toString().length + 1

    fun digit(d: Int) {
        if (fresh) text = ""
        fresh = false
        val at = text.indexOf('.')
        if (at >= 0 && text.length - at > decimals || at < 0 && text.count { it.isDigit() } >= most) return
        text = if (text == "0") "$d" else if (text == "-0") "-$d" else text + d
    }
    fun point() {
        if (decimals == 0) return
        if (fresh) text = ""
        fresh = false
        if ('.' !in text) text += if (text.none { it.isDigit() }) "0." else "."
    }
    fun sign() {
        if (range.first >= 0) return
        text = if (fresh) "-" else if (text.startsWith("-")) text.drop(1) else "-$text"
        fresh = false
    }
    fun delete() {
        text = if (fresh) "" else text.dropLast(1)
        fresh = false
    }

    /** The number typed, null while there is none ("", "-"). */
    val number: Int? get() {
        val bare = text.removePrefix("-")
        val whole = bare.substringBefore('.').ifEmpty { return null }.toIntOrNull() ?: return null
        var n = whole
        repeat(decimals) { n *= 10 }
        if (decimals > 0) n += bare.substringAfter('.', "").padEnd(decimals, '0').toInt()
        return if (text.startsWith("-")) -n else n
    }
    val fits: Boolean get() = number.let { it != null && it in range }

    companion object {
        fun show(n: Int, decimals: Int): String {
            if (decimals == 0) return "$n"
            var unit = 1
            repeat(decimals) { unit *= 10 }
            return (if (n < 0) "-" else "") + abs(n) / unit + "." + (abs(n) % unit).toString().padStart(decimals, '0')
        }
    }
}

/**
 * Left / Right on a number: one press is one, held it starts slowly and speeds up, the whole bar in about three seconds.
 * By the time held, not by the key's repeats: those come at a different pace on every device.
 */
class HeldNumber {
    private var way = 0
    private var since = 0L
    private var from = 0

    /** The number after a press ([again]: held) of [dir] at [now]. */
    fun press(dir: Int, again: Boolean, now: Long, value: Int, range: IntRange): Int {
        if (!again || dir != way) { way = dir; since = now; from = value }
        return (from + dir * travel(now - since, range.last - range.first)).coerceIn(range)
    }
    fun release() { way = 0 }

    companion object {
        const val WAIT_MS = 400L
        const val WHOLE_MS = 3_000L
        fun travel(heldMs: Long, size: Int): Int {
            if (heldMs <= WAIT_MS) return 1
            val x = (heldMs - WAIT_MS).toDouble() / (WHOLE_MS - WAIT_MS)
            return (1 + (size * (0.25 * x + 0.75 * x * x)).toInt()).coerceAtMost(maxOf(size, 1))
        }
    }
}
