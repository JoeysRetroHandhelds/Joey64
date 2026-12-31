package com.joeysretro.joey64.launcher.components

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.joeysretro.joey64.R

/** Settings › Appearance › Keyboard: what opens when a text field starts typing. */
enum class KeyboardChoice(@StringRes val label: Int, @StringRes val detail: Int) {
    Auto(R.string.keyboard_choice_auto, R.string.keyboard_choice_auto_detail),
    Joey64(R.string.keyboard_choice_joey64, R.string.keyboard_choice_joey64_detail),
    Android(R.string.keyboard_choice_android, R.string.keyboard_choice_android_detail);

    /** Auto: ours for a press, Android's for a tap, and Android's with Joey64 in Chinese (ours has no such characters). */
    fun ours(tapped: Boolean, chinese: Boolean) = when (this) { Auto -> !tapped && !chinese; Joey64 -> true; Android -> false }
}

/**
 * The keys of Joey64's own keyboard, which one is lit, and Shift and Symbols (keyboard drawing 2026-12-26). Every row is
 * [COLUMNS] wide, but for the last two when [packed]. Knows nothing of the field: a press comes back as the [Key] it was on, and what was typed as [char].
 */
class KeyboardModel(/** GameShark codes: capitals only, Done in Clear's place and New line in Done's. */ val code: Boolean = false,
                    /** A name: its first letter is a capital. */ private val capital: Boolean = false, empty: Boolean = true) {
    enum class Kind { Char, Delete, Done, NewLine, Left, Right, Android, Shift, Symbols, Space, Clear }
    enum class Shift { Off, Once, Locked }
    data class Key(val kind: Kind, val span: Int = 2, val char: Char = ' ')

    var symbols by mutableStateOf(false)
        private set
    var shift by mutableStateOf(if (capital && empty) Shift.Once else Shift.Off)
        private set
    var row by mutableIntStateOf(2)
        private set
    var col by mutableIntStateOf(4)
        private set
    private var shiftAt = Long.MIN_VALUE
    // The column the lit key was reached in, so Up from Space goes back to the letter Down came from.
    private var want = 9f

    val capitals get() = code || shift != Shift.Off

    /**
     * The widths of the last row's five keys when its words don't fit as drawn (a narrow screen, a large text size):
     * Android's keyboard moves down between Space and Clear, and the row above is letters only. Null: they fit.
     */
    var packed by mutableStateOf<List<Int>?>(null)
        private set

    fun pack(widths: List<Int>?) {
        if (widths == packed) return
        packed = widths
        col = col.coerceAtMost(rows[row].lastIndex)
        want = start(row, col) + span(row, col) / 2
    }

    val rows: List<List<Key>> get() = (if (symbols) symbolRows else letterRows).let { all ->
        val w = packed ?: return@let all
        val last = all[4]
        all.take(3) + listOf(all[3].dropLast(1), listOf(last[0], last[1], last[2], all[3].last(), last[3]).mapIndexed { i, k -> k.copy(span = w[i]) })
    }
    private val letterRows = build(LETTERS)
    private val symbolRows = build(SYMBOLS)
    val lit: Key get() = rows[row][col]

    private fun build(chars: List<String>): List<List<Key>> = chars.mapIndexed { i, r ->
        r.map { Key(Kind.Char, char = it) } + when (i) {
            0 -> listOf(Key(Kind.Delete, 4))
            1 -> listOf(Key(if (code) Kind.NewLine else Kind.Done, 4))
            2 -> listOf(Key(Kind.Left), Key(Kind.Right))
            else -> listOf(Key(Kind.Android, 4))
        }
    } + listOf(listOf(Key(Kind.Shift, 4), Key(Kind.Symbols, 4), Key(Kind.Space, 12), Key(if (code) Kind.Done else Kind.Clear, 4)))

    /** What [row]'s spans add up to: it is stretched over the keyboard's width. */
    fun units(row: List<Key>) = row.sumOf { it.span }

    private fun start(r: Int, c: Int) = rows[r].let { it.take(c).sumOf { k -> k.span } * COLUMNS / units(it).toFloat() }
    private fun span(r: Int, c: Int) = rows[r].let { it[c].span * COLUMNS / units(it).toFloat() }

    /** One step of the D-pad. A fresh press goes round at an edge; a held one ([held]) stops there. */
    fun move(dx: Int, dy: Int, held: Boolean) {
        if (dx != 0) {
            val n = rows[row].size
            val to = col + dx
            if (to !in 0 until n && held) return
            col = (to + n) % n
            want = start(row, col) + span(row, col) / 2
        }
        if (dy != 0) {
            val to = row + dy
            if (to !in rows.indices && held) return
            row = (to + rows.size) % rows.size
            col = rows[row].indices.firstOrNull { want < start(row, it) + span(row, it) } ?: rows[row].lastIndex
        }
    }

    /** A finger's key: lit too, so the D-pad goes on from there. */
    fun light(r: Int, c: Int) { row = r; col = c; want = start(r, c) + span(r, c) / 2 }

    fun toggleSymbols() { symbols = !symbols }

    /** Once: the next letter. Again within [TWICE_MS]: capitals stay on. Any later press turns it off. */
    fun pressShift(now: Long) {
        if (code) return
        shift = when (shift) {
            Shift.Off -> Shift.Once
            Shift.Once -> if (shiftAt != Long.MIN_VALUE && now - shiftAt <= TWICE_MS) Shift.Locked else Shift.Off
            Shift.Locked -> Shift.Off
        }
        shiftAt = now
    }

    /** [c] as it is typed now. */
    fun shown(c: Char) = if (capitals) c.uppercaseChar() else c

    /** [c] typed: gives it as it goes in, and a single Shift is used up. */
    fun type(c: Char): Char = shown(c).also { if (shift == Shift.Once && c.isLetter()) shift = Shift.Off }

    /** The field was emptied: a name starts with a capital again. */
    fun emptied() { if (capital && shift == Shift.Off) shift = Shift.Once }

    companion object {
        const val COLUMNS = 24
        const val TWICE_MS = 400L
        val LETTERS = listOf("1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,.-")
        val SYMBOLS = listOf("1234567890", "!?@#$%&*+=", "()[]{}<>/\\", "_:;\"~^|€£`")
    }
}
