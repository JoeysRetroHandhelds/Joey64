package com.joeysretro.joey64.launcher.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
enum class RailPlace(@DrawableRes val icon: Int, @StringRes val label: Int, /** The panel's help while its tab on the bar has focus (F5). */ @StringRes val help: Int) {
    Library(R.drawable.ic_rail_library, R.string.rail_library, R.string.rail_library_help),
    Search(R.drawable.ic_rail_search, R.string.rail_search, R.string.rail_search_help),
    /** Every open Netplay room (netplay6 mockup 2026-11-10). */
    Netplay(R.drawable.ic_rail_netplay, R.string.rail_netplay, R.string.rail_netplay_help),
    /** Only while signed in to RetroAchievements (no signed-out state). */
    Achievements(R.drawable.ic_trophy, R.string.rail_achievements, R.string.rail_achievements_help),
    Controls(R.drawable.ic_rail_controls, R.string.rail_controls, R.string.rail_controls_help),
    Settings(R.drawable.ic_rail_settings, R.string.rail_settings, R.string.rail_settings_help),
}

/**
 * The places along the top with the page under them (2026-11-11, topbar2_mock.png: Google TV's top navigation,
 * pill tabs with a name; docs/tv-guidelines-audit-2026-11-11.md), or the page with a bar along the bottom in portrait
 * (Material's navigation bar: an icon with its name under it, five places at most, so Search is left out there and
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
 * its icon and name; the place you're on is filled yellow. On a narrow screen the bar scrolls sideways to the focused
 * one (4:3, topbar2 screen 6). [bottom]: the portrait bar, icons with names under them, Search left out.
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
        val pad = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
        val names = places.map { measurer.measure(stringResource(it.label), JoeyTheme.type.note, maxLines = 1, softWrap = false).size.width + pad }
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth().height(64.dp).background(c.bars.top).padding(horizontal = 4.dp).then(group)) {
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

/** A pill on the top bar: icon and name; filled yellow when it's the place you're on. */
@Composable
private fun TopItem(place: RailPlace, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val b = JoeyTheme.colors.bars
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    val look = if (on) Modifier.background(b.selected, shape).then(if (focused) Modifier.border(2.dp, b.selectedRing, shape) else Modifier)
        else Modifier.barFocus(focused, shape)
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .height(TOP_ITEM_HEIGHT)
            .then(look)
            .focusProperties { canFocus = enabled }
            .pressable(source, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val color = if (on) b.selectedText else if (focused) b.focusText else b.icon
        Icon(painterResource(place.icon), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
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

/** A place on the portrait bar: the icon in a pill (yellow when it's the place you're on) with its name under it. */
@Composable
private fun BottomItem(place: RailPlace, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val b = JoeyTheme.colors.bars
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier.barFocus(focused, shape).focusProperties { canFocus = enabled }.pressable(source, onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.size(width = 46.dp, height = 28.dp).background(if (on) b.selected else b.pill, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(place.icon), contentDescription = null, modifier = Modifier.size(20.dp),
                tint = if (on) b.selectedText else if (focused) b.focusIcon else b.icon)
        }
        androidx.compose.material3.Text(stringResource(place.label), style = JoeyTheme.type.note, maxLines = 1, softWrap = false,
            color = if (on) (if (focused) b.focusText else b.selectedLabel) else if (focused) b.focusIcon else b.icon)
    }
}

/** The JOEY64 wordmark, in the theme's version (the shadow is navy in light mode). */
@Composable
fun Wordmark(modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp = 250.dp) {
    val res = if (JoeyTheme.colors.isDark) R.drawable.wordmark_dark else R.drawable.wordmark_light
    Image(painterResource(res), contentDescription = "Joey64", modifier = modifier.width(width))
}
