package com.joeysretro.joey64.launcher.components

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** A place the rail leads to. Only the ones that are built are shown. */
// Continue (the last game from its auto slot) was the first place until 2026-11-11: removed, it read as the way to the library and started Mario Kart 64 instead. The library's Continue on Play stays.
enum class RailPlace(@StringRes val label: Int, /** The panel's help while its tab on the bar has focus (F5). */ @StringRes val help: Int) {
    Library(R.string.rail_library, R.string.rail_library_help),
    Search(R.string.rail_search, R.string.rail_search_help),
    /** Every open Netplay room (netplay6 mockup 2026-11-10). */
    Netplay(R.string.rail_netplay, R.string.rail_netplay_help),
    /** Only while signed in to RetroAchievements (no signed-out state). */
    Achievements(R.string.rail_achievements, R.string.rail_achievements_help),
    Controls(R.string.rail_controls, R.string.rail_controls_help),
    Settings(R.string.rail_settings, R.string.rail_settings_help),
}

/**
 * The places along the top with the page under them (2026-11-11, topbar2_mock.png: Google TV's top navigation,
 * pill tabs with a name; docs/tv-guidelines-audit-2026-11-11.md), or the page with a bar along the bottom in portrait
 * (the names alone, five places at most, so Search is left out there and
 * opened from the library; portrait_mock.png option A).
 */
@Composable
fun RailLayout(modifier: Modifier = Modifier, rail: @Composable (bottom: Boolean) -> Unit,
               content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val bottom = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.bottomBar
    Column(modifier) {
        if (!bottom) rail(false)
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        if (bottom) rail(true)
    }
}

/** Each place's focus stop on the bar, so Back from a page can put focus on its tab ([LauncherRail]). */
class BarFocus {
    internal val requesters = RailPlace.entries.associateWith { FocusRequester() }
    /** Focus [place]'s tab on the bar; false when it isn't on the bar (Search in portrait). */
    fun focus(place: RailPlace): Boolean = runCatching { requesters.getValue(place).requestFocus() }.getOrDefault(false)
}

/**
 * The bar of places (top bar, 2026-11-11): J64 at the start (not a stop), then each place as a pill with
 * its name; the place you're on is filled yellow. On a narrow screen the bar scrolls sideways to the focused
 * one (4:3, topbar2 screen 6). [bottom]: the portrait bar, Search left out.
 * Every way into the bar lands on the place you're on (JoeyOS's dock rule).
 */
@Composable
fun LauncherRail(selected: RailPlace, focus: BarFocus, modifier: Modifier = Modifier, enabled: Boolean = true,
                 showAchievements: Boolean = false, bottom: Boolean = false,
                 onFocused: (Boolean) -> Unit = {}, onPlaceFocused: (RailPlace) -> Unit = {}, onSelect: (RailPlace) -> Unit = {}) {
    val c = JoeyTheme.colors
    val requesters = focus.requesters
    // Search isn't a place on the bar (2026-11-12): it's the Library's Search chip, and Y.
    val places = RailPlace.entries.filter { (it != RailPlace.Achievements || showAchievements) && it != RailPlace.Search }
    val group = Modifier
        .onFocusChanged { onFocused(it.hasFocus) }
        .focusProperties { onEnter = { requesters.getValue(if (selected in places) selected else places.first()).requestFocus() } }
        .focusGroup()
    if (bottom) {
        // Places as wide as each other, but one whose name needs more gets it ("Achievements" at 1080 wide lost its s).
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
        val names = places.map { measurer.measure(stringResource(it.label), JoeyTheme.type.note, maxLines = 1, softWrap = false).size.width + pad }
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth().height(52.dp).background(c.bars.top).padding(horizontal = 4.dp).then(group)) {
          val widths = barWidths(names, constraints.maxWidth.toFloat())
          androidx.compose.foundation.layout.Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for ((i, place) in places.withIndex()) BottomItem(place, place == selected, enabled,
                Modifier.weight(widths[i]).focusRequester(requesters.getValue(place)).onFocusChanged { if (it.isFocused) onPlaceFocused(place) }) { onSelect(place) }
          }
        }
        return
    }
    androidx.compose.foundation.layout.Row(
        modifier = modifier.fillMaxWidth().height(56.dp).background(c.bars.top)
            .horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 18.dp).then(group),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The tabs' height (2026-11-13; was 32 dp).
        val logo = Modifier.padding(end = 12.dp).size(TOP_ITEM_HEIGHT)
        // A shell with two colours draws it as the place you're on: its fill, the letters in one colour.
        if (c.ownBars == null) Image(painterResource(R.drawable.rail_logo), contentDescription = "Joey64", modifier = logo)
        else Icon(painterResource(R.drawable.rail_logo_letters), contentDescription = "Joey64", tint = c.bars.selectedText,
            modifier = logo.background(c.bars.selected, RoundedCornerShape(TOP_ITEM_HEIGHT * 14 / 60)))
        for (place in places) TopItem(place, place == selected, enabled,
            Modifier.focusRequester(requesters.getValue(place)).onFocusChanged { if (it.isFocused) onPlaceFocused(place) }) { onSelect(place) }
    }
}

/** A top bar pill's height; the J64 logo before them is the same size. */
private val TOP_ITEM_HEIGHT = 38.dp

/** A focused place that isn't the one you're on, as [rowSelection] draws a row, in the bar's colours. */
@Composable
private fun Modifier.barFocus(focused: Boolean, shape: RoundedCornerShape): Modifier {
    if (!focused) return this
    val b = JoeyTheme.colors.bars
    return background(b.focusFill, shape).border(JoeyTheme.spacing.focusOutline, b.focusEdge, shape)
}

/** The ring of the place you're on while it has focus: inside its fill, in its text's colour, so it stands out on every theme. */
private fun Modifier.insideRing(color: Color): Modifier = drawBehind {
    val in3 = 3.dp.toPx() // the middle of a 2 dp line, 2 dp in from the fill's edge
    drawRoundRect(color, Offset(in3, in3), Size(size.width - 2 * in3, size.height - 2 * in3), CornerRadius(5.dp.toPx()), Stroke(2.dp.toPx()))
}

/** A pill on the top bar; filled yellow when it's the place you're on. */
@Composable
private fun TopItem(place: RailPlace, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val b = JoeyTheme.colors.bars
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    val look = if (on) Modifier.background(b.selected, shape).then(if (focused) Modifier.insideRing(b.selectedText) else Modifier)
        else Modifier.barFocus(focused, shape)
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .height(TOP_ITEM_HEIGHT)
            .then(look)
            .focusProperties { canFocus = enabled }
            .pressable(source, onClick = onClick)
            .semantics { role = Role.Tab; selected = on }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(stringResource(place.label), style = JoeyTheme.type.row, maxLines = 1, softWrap = false,
            color = if (on) b.selectedText else if (focused) b.focusText else b.text)
    }
}

/** The portrait bar's places in [total]: the same width each, more for one that [needs] it, by need when they don't all fit. */
internal fun barWidths(needs: List<Float>, total: Float): List<Float> {
    if (needs.sum() >= total) return needs
    var share = total / needs.size
    while (true) {
        val wide = needs.filter { it > share }
        val next = if (wide.size == needs.size) share else (total - wide.sum()) / (needs.size - wide.size)
        if (next >= share) return needs.map { maxOf(it, share) }
        share = next
    }
}

/** A place on the portrait bar: its name in a pill, yellow when it's the place you're on. The whole height is the tap area. */
@Composable
private fun BottomItem(place: RailPlace, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val b = JoeyTheme.colors.bars
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.fillMaxSize().focusProperties { canFocus = enabled }.pressable(source, onClick = onClick).semantics { role = Role.Tab; selected = on }, contentAlignment = Alignment.Center) {
        val look = if (on) Modifier.background(b.selected, shape).then(if (focused) Modifier.insideRing(b.selectedText) else Modifier)
            else Modifier.barFocus(focused, shape)
        androidx.compose.material3.Text(stringResource(place.label), style = JoeyTheme.type.note, maxLines = 1, softWrap = false,
            color = if (on) b.selectedText else if (focused) b.focusText else b.icon, modifier = look.padding(horizontal = 6.dp, vertical = 7.dp))
    }
}

/** The JOEY64 wordmark, in the theme's version (the shadow is navy in light mode). */
@Composable
fun Wordmark(modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp = 250.dp) {
    val res = if (JoeyTheme.colors.isDark) R.drawable.wordmark_dark else R.drawable.wordmark_light
    Image(painterResource(res), contentDescription = "Joey64", modifier = modifier.width(width))
}
