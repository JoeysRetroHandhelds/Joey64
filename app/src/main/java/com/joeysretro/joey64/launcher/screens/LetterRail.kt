package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.library.SortBy
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Library rail (approved liblett mockup 2026-12-06, then libletall 2026-12-06, joey64-notes docs/img/libletall.png).
 * Every library view longer than one screen gets a rail down the grid's right side, whatever the sort:
 * Name the letters # to Z; Recently played a clock for the played part, then # to Z for the never-played rest (Most played
 * the same with an hourglass); Recently added the months there are (older than a year by year), from the top; Favourites
 * first puts a star before all of it. The entry of the row in view is lit, entries with no games are dim and skipped. Right
 * from the last column lands on it; Up / Down move an entry with the big tile showing where A will jump; A jumps, ◀ goes
 * back to the games. A tap or a drag on it jumps too.
 */
object LibraryLetters {
    val LETTERS: List<Char> = listOf('#') + ('A'..'Z')

    /** A game's letter, from the name the library sorts by: A-Z (accents dropped), else '#'. */
    fun of(title: String): Char {
        val plain = com.joeysretro.joey64.launcher.library.LibraryArrange.sortName(title).firstOrNull()?.uppercaseChar() ?: return '#'
        return if (plain in 'A'..'Z') plain else '#'
    }

    /** The index of the first game with [letter] in [titles], or -1. */
    fun firstIndex(titles: List<String>, letter: Char): Int = titles.indexOfFirst { of(it) == letter }

    /**
     * The rail for [list] as the library shows it, sorted [by] (favourites first when [favouritesFirst]): its entries in
     * order, each with the index of its first game. Months and years are in [zone], counted back from [now].
     */
    fun plan(list: List<LibraryGame>, by: SortBy, favouritesFirst: Boolean,
             now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(),
             locale: Locale = Locale.getDefault()): RailPlan {
        val entries = ArrayList<RailEntry>()
        var from = 0
        if (favouritesFirst) {
            val n = list.indexOfFirst { !it.favourite }
            if (n > 0) { entries += RailEntry("", RailIcon.Star, start = 0, lineAfter = true, word = com.joeysretro.joey64.R.string.letters_favourites); from = n }
        }
        val rest = list.subList(from, list.size)
        fun letters(off: Int) {
            // Normalize each title once, even when most letters are absent.
            val starts = mutableMapOf<Char, Int>()
            for (i in off until list.size) starts.getOrPut(of(list[i].title)) { i }
            for (l in LETTERS) entries += RailEntry(l.toString(), start = starts[l] ?: -1)
        }
        fun played(icon: RailIcon, isPlayed: (LibraryGame) -> Boolean) {
            val n = rest.indexOfFirst { !isPlayed(it) }.let { if (it < 0) rest.size else it }
            if (n > 0) entries += RailEntry("", icon, start = from, lineAfter = true, word = com.joeysretro.joey64.R.string.letters_played)
            letters(from + n)
        }
        when (by) {
            SortBy.Name -> letters(from)
            SortBy.RecentlyPlayed -> played(RailIcon.Clock) { it.lastPlayedAt != null }
            SortBy.MostPlayed -> played(RailIcon.Hourglass) { it.playSeconds > 0 }
            SortBy.RecentlyAdded -> {
                val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().withDayOfMonth(1)
                val firstMonth = today.minusMonths(11)
                // A three-character caption can collide (French juin and juil.). Group by
                // calendar period, and use numbers for ambiguous captions on the narrow rail.
                val month = DateTimeFormatter.ofPattern("MMM", locale)
                val labels = (1..12).associateWith { today.withMonth(it).format(month).take(3) }
                val counts = labels.values.groupingBy { it }.eachCount()
                val seen = HashSet<Pair<Int, Int>>()
                rest.forEachIndexed { i, g ->
                    val d = if (g.addedAt > 0) Instant.ofEpochMilli(g.addedAt).atZone(zone).toLocalDate() else null
                    val m = if (d != null && !d.isBefore(firstMonth)) d.monthValue else 0
                    if (!seen.add((d?.year ?: 0) to m)) return@forEachIndexed
                    val entry = when {
                        d == null -> RailEntry("", word = com.joeysretro.joey64.R.string.letters_older)
                        m == 0 -> RailEntry(d.year.toString())
                        else -> {
                            val label = labels.getValue(m)
                            RailEntry(if (counts[label] == 1) label else m.toString(), sub = d.year.toString())
                        }
                    }
                    entries += entry.copy(start = from + i)
                }
            }
        }
        return RailPlan(entries, months = by == SortBy.RecentlyAdded)
    }
}

/** Space between the rail's outline and its first and last cells. */
private val RAIL_INSET = 10.dp

/** What an icon entry stands for: the favourites, or the played part of Recently played / Most played. */
enum class RailIcon { Star, Clock, Hourglass }

/** One place on the rail: a letter, month or year ([sub]: the month's year), or an [icon]; [start] is -1 when it has no games. */
data class RailEntry(val label: String, val icon: RailIcon? = null, val sub: String? = null, val start: Int = -1, val lineAfter: Boolean = false,
                     /** A word entry (Favourites, Played, Older): its string, shown in place of [label]. */
                     @androidx.annotation.StringRes val word: Int? = null) {
    val present: Boolean get() = start >= 0
}

/** What [e] shows (and TalkBack says for an icon). */
@Composable
private fun railText(e: RailEntry): String = e.word?.let { stringResource(it) } ?: e.label

/** A rail's entries in list order; [months] rails list only the entries with games, from the top. */
data class RailPlan(val entries: List<RailEntry>, val months: Boolean) {
    /** The entry lit for the game at list index [i]: the last one with games that starts at or before it. */
    fun litAt(i: Int): Int {
        var lit = -1
        entries.forEachIndexed { k, e -> if (e.present && e.start <= i && (lit < 0 || e.start >= entries[lit].start)) lit = k }
        return if (lit >= 0) lit else entries.indexOfFirst { it.present }
    }

    /**
     * L2 / R2 in the library (2026-12-11, Joey: by letter, not by page): from the game at list index [i], the entry to
     * jump to in [dir] (±1): forward the next entry with games that starts after [i]; back the one that starts before
     * it (so from inside a letter, L2 goes to that letter's first game first). -1 when there is none.
     */
    fun jumpFrom(i: Int, dir: Int): Int {
        var best = -1
        entries.forEachIndexed { k, e ->
            if (!e.present) return@forEachIndexed
            val ok = if (dir > 0) e.start > i else e.start < i
            if (ok && (best < 0 || (if (dir > 0) e.start < entries[best].start else e.start > entries[best].start))) best = k
        }
        return best
    }

    /** The next entry with games from [from] in [dir] (±1), or [from] when there is none. */
    fun step(from: Int, dir: Int): Int {
        var i = from
        while (true) {
            i += dir
            if (i !in entries.indices) return from
            if (entries[i].present) return i
        }
    }

    /** "Month" on a months rail, "Letter" on the others: the hint row's ▲▼. */
    val hint: Int get() = if (months) com.joeysretro.joey64.R.string.hint_month else com.joeysretro.joey64.R.string.hint_letter
}

private fun RailIcon.drawable(): Int = when (this) {
    RailIcon.Star -> R.drawable.ic_star
    RailIcon.Clock -> R.drawable.ic_history
    RailIcon.Hourglass -> R.drawable.ic_hourglass
}

/**
 * The rail itself, entry [current] lit (the row in view). [onJump] with fromKey true moves focus to the game too; a tap or
 * drag only scrolls. [onFocused] reports focus, for the hint row and the big tile ([onPicked]: the entry A will jump to).
 * [centres] gets each entry's centre on the rail, for the big tile.
 */
@Composable
internal fun LetterRail(plan: RailPlan, current: Int, centres: SnapshotStateMap<Int, Float>, modifier: Modifier = Modifier,
                        onFocused: (Boolean) -> Unit, onPicked: (Int?) -> Unit, onLeft: () -> Unit, onJump: (Int, Boolean) -> Unit) {
    val c = JoeyTheme.colors
    val entries = plan.entries
    var focused by remember { mutableStateOf(false) }
    var picked by remember { mutableIntStateOf(current) }
    var height by remember { mutableIntStateOf(1) }
    // The present entry nearest to y, by where each was placed.
    fun at(y: Float): Int? = entries.indices.filter { entries[it].present && centres[it] != null }.minByOrNull { kotlin.math.abs(centres[it]!! - y) }
    var dragged by remember { mutableStateOf<Int?>(null) }
    fun firstPick(): Int = if (entries.getOrNull(current)?.present == true) current else plan.step(current, 1).let { if (entries.getOrNull(it)?.present == true) it else plan.step(-1, 1) }
    Column(
        modifier
            .width(28.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) picked = firstPick()
                onFocused(it.isFocused)
                onPicked(if (it.isFocused) picked else null)
            }
            .onPreviewKeyEvent { e ->
                val n = e.nativeKeyEvent
                when (n.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (n.action == KeyEvent.ACTION_DOWN) {
                            picked = plan.step(picked, if (n.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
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
            // Room inside the outline's rounded ends, so # (or the top icon) and Z aren't on it (2026-12-06, Thor).
            .padding(vertical = RAIL_INSET)
            .onSizeChanged { height = maxOf(1, it.height) }
            .pointerInput(plan) { detectTapGestures { o -> at(o.y)?.let { onJump(it, false) } } }
            .pointerInput(plan) {
                detectVerticalDragGestures(onDragEnd = { dragged = null; onPicked(null) }, onDragCancel = { dragged = null; onPicked(null) }) { ch, _ ->
                    val k = at(ch.position.y)
                    if (k != null && k != dragged) { dragged = k; onPicked(k); onJump(k, false) }
                }
            },
        verticalArrangement = if (plan.months) Arrangement.Top else Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val lit = if (focused) picked else current
        // Each cell takes its share of the rail, at most 17 dp, and its label is drawn smaller to match (the type style stays
        // the theme's): 27 cells of 17 dp need 459 dp, and a 1080-line screen at the Thor's density has about 310 dp of rail
        // (2026-12-06). A line after an icon entry takes 7 dp of it.
        val d = LocalDensity.current
        val lines = entries.count { it.lineAfter }
        // Whole pixels: a cell's size is rounded to pixels, so with 28 entries a fractional share overran the rail by a few
        // pixels and Z touched the focus outline (Odin 2 Portal, the clock rail).
        val cell = with(d) { minOf(17.dp.roundToPx(), ((height - 7.dp.roundToPx() * lines) / maxOf(1, entries.size)).coerceAtLeast(0)).toDp() }
        val scale = cell / 17.dp
        entries.forEachIndexed { k, e ->
            val on = k == lit
            val colour = when { on -> c.navy; e.present -> c.textSecondary; else -> c.textFaint }
            val text = railText(e)
            Box(Modifier.width(if (text.length > 1 && e.icon == null) cell * 24f / 17f else cell).height(cell)
                .onPlaced { p -> val y = p.positionInParent().y + p.size.height / 2f; if (centres[k] != y) centres[k] = y }
                .then(if (on) Modifier.background(c.accent, RoundedCornerShape(5.dp * scale)) else Modifier),
                contentAlignment = Alignment.Center) {
                if (e.icon != null) Icon(painterResource(e.icon.drawable()), contentDescription = text, tint = colour, modifier = Modifier.size(cell * 0.8f))
                else Text(text, style = JoeyTheme.type.railLetter, maxLines = 1, softWrap = false,
                    modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer { scaleX = scale; scaleY = scale }, color = colour)
            }
            if (e.lineAfter) Box(Modifier.height(7.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(12.dp).height(1.dp).background(c.border))
            }
        }
    }
}

/** The big tile (mockup screen 3): beside the rail at its entry's height; a letter, an icon, or a month over its year. */
@Composable
internal fun BigLetter(entry: RailEntry, centreY: Float, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    // Kept inside the grid at both ends, 16 dp in from its top and bottom edges (with the caller's 8 dp at the top): at Z it
    // ran past the bottom and was cut off, and flush with an edge it looked cut too (2026-12-06, Thor: "The popup Z",
    // "top and bottom popups should have a bit of padding").
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val y = with(LocalDensity.current) { (centreY.toDp() + RAIL_INSET - 36.dp).coerceIn(8.dp, (maxHeight - 72.dp - 16.dp).coerceAtLeast(8.dp)) }
    Box(Modifier.offset(y = y).size(72.dp).background(c.accent, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        val text = railText(entry)
        when {
            entry.icon != null -> Icon(painterResource(entry.icon.drawable()), contentDescription = text, tint = c.navy, modifier = Modifier.size(40.dp))
            entry.sub != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, style = JoeyTheme.type.bigMonth, color = c.navy, maxLines = 1)
                Text(entry.sub, style = JoeyTheme.type.bigYear, color = c.navy, maxLines = 1)
            }
            text.length > 1 -> Text(text, style = JoeyTheme.type.bigMonth, color = c.navy, maxLines = 1)
            else -> Text(text, style = JoeyTheme.type.bigLetter, color = c.navy)
        }
    }
    }
}
