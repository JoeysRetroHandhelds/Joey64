package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * Library letters (approved liblett mockup 2026-12-06, joey64-notes docs/img/liblett.png, Joey: "Approve as drawn").
 * Sorted by Name, a letter rail runs down the grid's right side: the top row's letter is lit (where you are), letters with
 * no games are dim and skipped. Right from the last column lands on it; Up / Down move a letter with the big letter showing
 * where A will jump; A jumps, ◀ goes back to the games. A tap or a drag on it jumps too.
 */
object LibraryLetters {
    val LETTERS: List<Char> = listOf('#') + ('A'..'Z')

    /** A game's letter, from the name the library sorts by: A-Z (accents dropped), else '#'. */
    fun of(title: String): Char {
        val first = title.trimStart().firstOrNull() ?: return '#'
        val plain = java.text.Normalizer.normalize(first.toString(), java.text.Normalizer.Form.NFD).firstOrNull()?.uppercaseChar() ?: return '#'
        return if (plain in 'A'..'Z') plain else '#'
    }

    /** The index of the first game with [letter] in [titles], or -1. */
    fun firstIndex(titles: List<String>, letter: Char): Int = titles.indexOfFirst { of(it) == letter }

    /** The next letter with games from [from] in [dir] (±1), or [from] when there is none. */
    fun step(present: Set<Char>, from: Char, dir: Int): Char {
        var i = LETTERS.indexOf(from)
        while (true) {
            i += dir
            if (i !in LETTERS.indices) return from
            if (LETTERS[i] in present) return LETTERS[i]
        }
    }
}

/**
 * The rail itself, [current] lit (the top row's letter). [onJump] with fromKey true moves focus to the game too; a tap
 * or drag only scrolls. [onFocused] reports focus, for the hint row and the big letter ([onPicked]: the letter A will jump to).
 */
@Composable
internal fun LetterRail(present: Set<Char>, current: Char, modifier: Modifier = Modifier, onFocused: (Boolean) -> Unit,
                        onPicked: (Char?) -> Unit, onLeft: () -> Unit, onJump: (Char, Boolean) -> Unit) {
    val c = JoeyTheme.colors
    var focused by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(current) }
    var height by remember { mutableIntStateOf(1) }
    val letters = LibraryLetters.LETTERS
    fun at(y: Float): Char = letters[(y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)]
    var dragged by remember { mutableStateOf<Char?>(null) }
    Column(
        modifier
            .width(28.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .onSizeChanged { height = maxOf(1, it.height) }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) picked = if (current in present) current else LibraryLetters.step(present, current, 1)
                onFocused(it.isFocused)
                onPicked(if (it.isFocused) picked else null)
            }
            .onPreviewKeyEvent { e ->
                val n = e.nativeKeyEvent
                when (n.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (n.action == KeyEvent.ACTION_DOWN) {
                            picked = LibraryLetters.step(present, picked, if (n.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                            onPicked(picked)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                        if (n.action == KeyEvent.ACTION_UP) onJump(picked, true)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { if (n.action == KeyEvent.ACTION_DOWN) onLeft(); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> true
                    else -> false
                }
            }
            .focusable()
            .then(if (focused) Modifier.border(2.dp, c.accent, RoundedCornerShape(14.dp)) else Modifier)
            .pointerInput(present) { detectTapGestures { o -> at(o.y).takeIf { it in present }?.let { onJump(it, false) } } }
            .pointerInput(present) {
                detectVerticalDragGestures(onDragEnd = { dragged = null; onPicked(null) }, onDragCancel = { dragged = null; onPicked(null) }) { ch, _ ->
                    val l = at(ch.position.y)
                    if (l != dragged && l in present) { dragged = l; onPicked(l); onJump(l, false) }
                }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val lit = if (focused) picked else current
        for (l in letters) {
            val on = l == lit
            Box(Modifier.size(17.dp).then(if (on) Modifier.background(c.accent, RoundedCornerShape(5.dp)) else Modifier),
                contentAlignment = Alignment.Center) {
                Text(l.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    color = when { on -> c.navy; l in present -> c.textSecondary; else -> c.textFaint })
            }
        }
    }
}

/** The big letter (mockup screen 3): beside the rail at its letter's height. */
@Composable
internal fun BigLetter(letter: Char, railHeightPx: Int, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    val i = LibraryLetters.LETTERS.indexOf(letter).coerceAtLeast(0)
    val y = with(LocalDensity.current) { ((railHeightPx * (i + 0.5f) / LibraryLetters.LETTERS.size).toDp() - 36.dp).coerceAtLeast(0.dp) }
    Box(modifier.offset(y = y).size(72.dp).background(c.accent, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        Text(letter.toString(), style = JoeyTheme.type.popupTitle, fontSize = 40.sp, color = c.navy)
    }
}

/** Other sorts (mockup screen 4): a thin bar for where the top row is, and "Game 25 of 214" beside it while paging. */
@Composable
internal fun PositionBar(first: Int, shown: Int, total: Int, tag: String?, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    var h by remember { mutableIntStateOf(1) }
    val d = LocalDensity.current
    val frac = if (total <= 0) 0f else first.toFloat() / total
    val size = if (total <= 0) 1f else (shown.toFloat() / total).coerceIn(0.06f, 1f)
    Box(modifier.width(28.dp).fillMaxHeight().padding(vertical = 8.dp).onSizeChanged { h = maxOf(1, it.height) }) {
        Box(Modifier.align(Alignment.TopEnd).padding(end = 10.dp).width(3.dp).fillMaxHeight().background(c.chip, RoundedCornerShape(2.dp)))
        val top = with(d) { (h * frac.coerceIn(0f, 1f - size)).toDp() }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 10.dp).offset(y = top).width(3.dp).size(3.dp, with(d) { (h * size).toDp() })
            .background(c.accent, RoundedCornerShape(2.dp)))
        if (tag != null) Box(Modifier.align(Alignment.TopEnd).offset(x = (-20).dp, y = top)
            .background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(tag, style = JoeyTheme.type.small, color = c.text, maxLines = 1, softWrap = false)
        }
    }
}
