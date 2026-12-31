package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * A page's button chip (Controls mockups: "All games ›", "Hotkeys", "Auto map", "View
 * controller"): a label on a chip, no icon. [on] is the blue one (a game's own controls chosen);
 * focused, it's blue with the yellow outline, as a button is.
 */
@Composable
fun PageChip(text: String, modifier: Modifier = Modifier, /** One of several, and whether it's the one in use; null: a button. */ on: Boolean? = null, onFocused: ((Boolean) -> Unit)? = null, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    if (onFocused != null) androidx.compose.runtime.LaunchedEffect(focused) { onFocused(focused) }
    val shape = RoundedCornerShape(7.dp)
    val blue = on == true || focused
    Row(
        modifier = modifier
            .coverSelection(focused, corner = 7.dp)
            .joeyFill(if (blue) c.buttonPrimary else c.chip, shape)
            .pressable(source, onClick = onClick)
            .semantics { if (on != null) { role = Role.RadioButton; selected = on } }
            .chipPadding().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Text(text, style = JoeyTheme.type.tab, color = if (blue) c.onButtonPrimary else c.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** A chip's 12 dp at each side of its words; given less width, that shrinks to [CHIP_LEAST] before the words are cut. */
private fun Modifier.chipPadding(): Modifier = layout { m, c ->
    val pad = 12.dp.roundToPx() * 2
    val least = CHIP_LEAST.roundToPx() * 2
    val p = m.measure(c.copy(minWidth = (c.minWidth - pad).coerceAtLeast(0), maxWidth = if (c.hasBoundedWidth) (c.maxWidth - least).coerceAtLeast(0) else c.maxWidth))
    val w = (p.width + pad).coerceIn(c.minWidth, maxOf(c.minWidth, c.maxWidth))
    layout(w, p.height) { p.place((w - p.width) / 2, 0) }
}

private val CHIP_LEAST = 6.dp

/**
 * A page's chips on one line. Without room for all of them, the longest goes on a line of its own under the rest, the
 * line's whole width, until the rest fit: no chip is cut short or scrolled away. [keep] is room kept free after the first
 * line: its chips get less padding for it, and never another line, so nothing under them moves. [onFirstEnd] gets where
 * the first line ends and how tall it is.
 */
@Composable
fun WrapChips(modifier: Modifier = Modifier, gap: androidx.compose.ui.unit.Dp = 8.dp, keep: androidx.compose.ui.unit.Dp = 0.dp,
             onFirstEnd: ((Int, Int) -> Unit)? = null, content: @Composable () -> Unit) =
    androidx.compose.ui.layout.Layout(content, modifier) { chips, c ->
        val g = gap.roundToPx()
        val widths = chips.map { it.maxIntrinsicWidth(androidx.compose.ui.unit.Constraints.Infinity) }
        val lines = chipLines(widths, c.maxWidth, g)
        val first = lines.first().map { widths[it] }
        val over = if (c.hasBoundedWidth && keep > 0.dp) first.sum() + g * (first.size - 1) + keep.roundToPx() - c.maxWidth else 0
        val trim = if (over > 0) com.joeysretro.joey64.launcher.library.trimmed(first, over, (12.dp - CHIP_LEAST).roundToPx() * 2) else null
        val placed = lines.mapIndexed { n, line -> line.mapIndexed { at, i ->
            if (n == 0 && trim != null) chips[i].measure(androidx.compose.ui.unit.Constraints(maxWidth = trim[at].coerceAtLeast(0))) else
            chips[i].measure(androidx.compose.ui.unit.Constraints(minWidth = if (lines.size > 1 && line.size == 1) c.maxWidth else 0, maxWidth = c.maxWidth))
        } }
        val heights = placed.map { l -> l.maxOfOrNull { it.height } ?: 0 }
        onFirstEnd?.invoke(placed.first().sumOf { it.width } + g * (placed.first().size - 1), heights.first())
        val width = placed.maxOfOrNull { l -> l.sumOf { it.width } + g * (l.size - 1) } ?: 0
        layout(width.coerceIn(c.minWidth, maxOf(c.minWidth, c.maxWidth)), heights.sum() + g * (lines.size - 1)) {
            var y = 0
            placed.forEachIndexed { n, line ->
                var x = 0
                for (p in line) { p.placeRelative(x, y + (heights[n] - p.height) / 2); x += p.width + g }
                y += heights[n] + g
            }
        }
    }

/** Which of the chips, [widths] wide, go on each line of [room]. */
internal fun chipLines(widths: List<Int>, room: Int, gap: Int): List<List<Int>> {
    val first = widths.indices.toMutableList()
    val under = mutableListOf<List<Int>>()
    while (first.size > 1 && first.sumOf { widths[it].toLong() } + gap * (first.size - 1) > room) {
        val longest = first.maxBy { widths[it] }
        first.remove(longest)
        under.add(0, listOf(longest))
    }
    return listOf(first.toList()) + under
}

/** Whether the tab [TabRow] is drawing has focus: a focused tab is blue, as a focused chip or button is. */
val LocalTabFocused = androidx.compose.runtime.compositionLocalOf { false }

/** A tab of Controls' Player 1-4 row ([TabRow] makes it a focus stop). */
@Composable
fun TabChip(text: String, on: Boolean, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    val focused = LocalTabFocused.current
    Text(text, style = JoeyTheme.type.tab, color = if (focused) c.onButtonPrimary else if (on) c.text else c.textDim, maxLines = 1, softWrap = false,
        modifier = modifier.then(if (focused) Modifier.background(c.buttonPrimary, RoundedCornerShape(7.dp))
            else if (on) Modifier.joeyFill(c.chip, RoundedCornerShape(7.dp)) else Modifier)
            .padding(horizontal = 13.dp, vertical = 6.dp))
}

/**
 * A row of tabs: Settings' tabs, Controls' players, Game settings' parts, a game's achievement sets. L1 / R1 move along
 * it, and the D-pad reaches it too (2026-11-09: tabs only L1 / R1 could change left a TV remote, and any D-pad
 * alone, unable to change them; "That needs to be fixed for all versions"). Up from the page lands on the tab in use,
 * ◀ ▶ move along the row, A opens the focused tab. [tab] draws tab i with the modifier it's given (focus, outline, press).
 * [onFocused] says whether a tab has focus, for the hint row. [entry] focuses the tab in use, for a chip above the row
 * whose Down would skip it (A8 2026-11-12: Down from Settings' All games chip went past the tabs to the first row).
 */
@Composable
fun TabRow(
    count: Int, on: Int, modifier: Modifier = Modifier, onFocused: ((Boolean) -> Unit)? = null,
    entry: androidx.compose.ui.focus.FocusRequester? = null, up: androidx.compose.ui.focus.FocusRequester? = null, onPick: (Int) -> Unit,
    down: androidx.compose.ui.focus.FocusRequester? = null,
    tab: @Composable (i: Int, m: Modifier) -> Unit,
) {
    val req = androidx.compose.runtime.remember(count) { List(count) { androidx.compose.ui.focus.FocusRequester() } }
    val current = androidx.compose.runtime.rememberUpdatedState(on)
    // L1 / R1 while a tab has focus: the outline follows to the tab in use (it stayed on the old one, 2026-11-10).
    val rowFocused = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(on) { if (rowFocused.value) req.getOrNull(on)?.requestFocus() }
    // A tab scrolled in keeps room for its outline (the row's scroll comes in [modifier]).
    OutlineRoom {
    Row(
        modifier = modifier
            .onFocusChanged { rowFocused.value = it.hasFocus; onFocused?.invoke(it.hasFocus) }
            .focusProperties { onEnter = { req.getOrNull(current.value)?.requestFocus() } }
            .focusGroup(),
        // C3 (2026-11-11, borders overlapped): a focused tab's outline reaches 5 dp past it (8 in light mode) and it
        // grows 3 %, so the tabs sit 12 dp apart; 6 put the outline over the next tab.
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until count) {
            val (source, focused) = rememberFocusState()
            // TalkBack (code audit 3, M33): a tab, and whether it's the one in use.
            // [down]: the row under the tabs, when Compose's own search goes past it (Controls' chips, 2026-12-14).
            androidx.compose.runtime.CompositionLocalProvider(LocalTabFocused provides focused) {
            tab(i, Modifier.focusRequester(req[i]).then(if (i == on && entry != null) Modifier.focusRequester(entry) else Modifier)
                .then(if (up != null || down != null) Modifier.focusProperties { if (up != null) this.up = up; if (down != null) this.down = down } else Modifier)
                .coverSelection(focused, corner = 7.dp).pressable(source) { onPick(i) }
                .semantics { role = Role.Tab; selected = i == on })
            }
        }
    }
    }
}

/**
 * A tab row's sideways scroll: the scroll area reaches 10 dp past each end, so a focused tab's outline isn't cut off
 * there, and the tabs stay where they were.
 */
fun Modifier.tabScroll(state: androidx.compose.foundation.ScrollState): Modifier = this
    .layout { m, c ->
        val extra = 20.dp.roundToPx()
        val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = if (c.hasBoundedWidth) c.maxWidth + extra else c.maxWidth))
        layout(p.width - extra, p.height) { p.place(-extra / 2, 0) }
    }
    .horizontalScroll(state)
    .padding(horizontal = 10.dp)

/**
 * A chip that's read, not pressed, never a focus stop: Game settings' game name (mockup
 * 2026-11-07), plain on its own page, blue ([on]) over the Video and Audio tabs set to that game.
 */
@Composable
fun InfoChip(text: String, on: Boolean = false) {
    val c = JoeyTheme.colors
    Row(
        modifier = Modifier.joeyFill(if (on) c.buttonPrimary else c.chip, RoundedCornerShape(7.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = JoeyTheme.type.tab, color = if (on) c.onButtonPrimary else c.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/**
 * A page's title with its chips (Game settings, Cheats, Saves): the title on one line, the chips at the right of it;
 * on the narrowest screens (under 520 dp) the chips go on their own line under it. Chips beside the title get the room
 * the title leaves, a long game name ending in "...".
 * [title] null: a page that is a place on the top bar (Settings, Controls), which has no title (the bar says where you
 * are, top bar 2026-11-11); its chips are the first thing under the bar, at the start of the page
 * never alone in the top-right corner (TV guidance: a clear path to each stop).
 */
@Composable
fun PageHeader(title: String?, sub: String? = null, chips: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    val c = JoeyTheme.colors
    if (title == null) {
        Row(verticalAlignment = Alignment.CenterVertically, content = chips)
        return
    }
    val below = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp < 520f
    Row(verticalAlignment = Alignment.CenterVertically) {
        // In a full-screen popup: ‹ back before the title (review sheet L2); nothing on a page with the rail.
        if (LocalPopupBack.current != null) PopupBackButton(Modifier.padding(end = 10.dp))
        Text(title, style = JoeyTheme.type.pageTitle, color = c.text, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(end = if (sub == null) 12.dp else 8.dp)
                .semantics { heading() })
        // A page inside a page: "Controls › Touch controls" (touch controls mockup 2026-11-09, screen 8).
        if (sub != null) Text(sub, style = JoeyTheme.type.heading, color = c.textDim, maxLines = 1, softWrap = false,
            modifier = Modifier.padding(end = 12.dp))
        if (!below) androidx.compose.foundation.layout.Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(verticalAlignment = Alignment.CenterVertically, content = chips)
        }
    }
    if (below) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, content = chips)
}
