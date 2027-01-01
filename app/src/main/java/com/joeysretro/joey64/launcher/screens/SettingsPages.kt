package com.joeysretro.joey64.launcher.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PanelInfo
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** A page inside a Settings tab: one level only, Back goes to the row it was opened from. */
enum class SettingsPage(val tab: SettingsTab, @StringRes val label: Int, @StringRes val help: Int) {
    Overlay(SettingsTab.General, R.string.settings_page_overlay, R.string.settings_page_overlay_help),
    Notifications(SettingsTab.General, R.string.settings_page_notifications, R.string.settings_page_notifications_help),
    About(SettingsTab.General, R.string.settings_page_about, R.string.settings_page_about_help),
    FrameRate(SettingsTab.Video, R.string.settings_page_frame_rate, R.string.settings_page_frame_rate_help),
    Size(SettingsTab.Video, R.string.settings_page_size, R.string.settings_page_size_help),
    Colour(SettingsTab.Video, R.string.settings_page_colour, R.string.settings_page_colour_help),
    Screens(SettingsTab.Video, R.string.settings_page_screens, R.string.settings_page_screens_help),
    VideoAdvanced(SettingsTab.Video, R.string.settings_page_advanced, R.string.settings_page_video_advanced_help),
    FastForward(SettingsTab.Emulation, R.string.settings_page_fast_forward, R.string.settings_page_fast_forward_help),
    EmulationAdvanced(SettingsTab.Emulation, R.string.settings_page_advanced, R.string.settings_page_emulation_advanced_help),
    SaveStates(SettingsTab.Saves, R.string.settings_page_save_states, R.string.settings_page_save_states_help),
    Backup(SettingsTab.Saves, R.string.settings_page_backup, R.string.settings_page_backup_help),
    ImportExport(SettingsTab.Saves, R.string.settings_page_import, R.string.settings_page_import_help),
    Covers(SettingsTab.Library, R.string.settings_page_covers, R.string.settings_page_covers_help),
    RaNotifications(SettingsTab.RetroAchievements, R.string.settings_page_ra_notifications, R.string.settings_page_ra_notifications_help),
    RaAccount(SettingsTab.RetroAchievements, R.string.settings_page_ra_account, R.string.settings_page_ra_account_help);

    /** The page's row on its tab, among the tab's own focus ids. */
    val key get() = "page:$name"

    companion object {
        /** The page whose row has [focused]'s focus id. */
        fun ofKey(focused: String) = entries.firstOrNull { it.key == focused }
    }
}

/**
 * Where a tab stands: the open [page] (null: the tab's own rows), and [from], the page just left, whose row takes the
 * focus. [forGame] is the Settings for row, null where the settings aren't kept per game or the game is fixed.
 */
class PageNav(val page: SettingsPage?, val from: SettingsPage?, val forGame: ForGame? = null, val close: () -> Unit = {}, val open: (SettingsPage) -> Unit) {
    /** The focus id a tab starts on: the row of the page just left, else [first]. */
    fun start(first: String): String = if (page == null) from?.key ?: if (forGame != null) FOR else first else first

    companion object {
        const val FOR = "for"
        /** A tab with no page open and none to open. */
        val none = PageNav(null, null) {}
    }
}

/** The Settings for row: whose settings these are ("Global" or the [game]'s name), and the popup that changes it. */
class ForGame(val value: String, val game: Boolean, /** Shown in the panel instead of the popup (Game settings: the game or Global). */ val panel: PanelInfo? = null,
              val open: () -> Unit)

/** The first row of a tab whose settings can be a game's own. [at]: the focus id focus belongs on. */
@Composable
fun ForGameRow(nav: PageNav, at: String, onFocused: (String) -> Unit) {
    val g = nav.forGame ?: return
    if (nav.page != null) return
    val panel = com.joeysretro.joey64.launcher.components.LocalListPanel.current
    JoeyRow(stringResource(R.string.settings_for), Modifier.initialFocus(at == PageNav.FOR), value = "${g.value}  ▾", sideways = true,
        choices = g.panel != null, onFocused = { if (it) onFocused(PageNav.FOR) }) { if (g.panel == null || panel?.enter() != true) g.open() }
}

/** A tab's row that opens [page]. [dot]: something inside is the game's own. */
@Composable
fun PageRow(page: SettingsPage, nav: PageNav, at: String, dot: Boolean = false, onFocused: (String) -> Unit) {
    JoeyRow(stringResource(page.label), Modifier.initialFocus(at == page.key), value = "›", sideways = true, dot = dot,
        onFocused = { if (it) onFocused(page.key) }) { nav.open(page) }
}

/**
 * Whether [focused] is the Settings for row or a page's row. The tabs choose their hints and panel with if / else on it,
 * never with ?:, whose right side Compose gives no group of its own: a lambda remembered there moved every slot after it,
 * so the list was built anew and focus fell to the tabs.
 */
fun navRow(focused: String) = focused == PageNav.FOR || SettingsPage.ofKey(focused) != null

/** The panel of the Settings for row, and of a page's row: its help and the [rows] inside with their values. */
fun navPanel(words: Words, nav: PageNav, focused: String, rows: (SettingsPage) -> List<Pair<String, String>>): PanelInfo? {
    if (focused == PageNav.FOR) {
        val scope = nav.forGame
        return scope?.panel ?: PanelInfo(words.get(R.string.settings_for),
            if (scope?.game == true) words.get(R.string.game_settings_for_game_help, scope.value) else words.get(CHIP_HELP))
    }
    val page = SettingsPage.ofKey(focused) ?: return null
    return PanelInfo(words.get(page.label), words.get(page.help), lines = rows(page))
}

/** The hints of the Settings for row and of a page's row; null on any other. */
fun navHints(words: Words, focused: String): List<Hint>? = when {
    focused == PageNav.FOR -> listOf(Hint("A", words.get(R.string.hint_change)), Hint("B", words.get(R.string.hint_back)))
    SettingsPage.ofKey(focused) != null -> listOf(Hint("A", words.get(R.string.hint_open)), Hint("B", words.get(R.string.hint_back)))
    else -> null
}

/** A row's value as the panel lists it: without the arrow of a row that opens something. */
internal fun plainValue(value: String?) = value.orEmpty().removeSuffix("›").removeSuffix("▾").trim()

/**
 * A page's name over its rows, a small grey heading as the ones between rows. The tab row stays above it with the page's
 * tab lit; a page without tabs has only this line. At the right [game], the game it is for, and [note] ("3 on"), never cut.
 */
@Composable
fun PageHeading(title: String, game: String? = null, note: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionLabel(title, Modifier.weight(1f))
        val right = Modifier.padding(top = 8.dp, bottom = 3.dp)
        @Composable
        fun word(text: String, modifier: Modifier) = Text(text, style = JoeyTheme.type.label, color = JoeyTheme.colors.textDim, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = modifier)
        if (game != null) word(game, right.weight(2f).padding(start = 12.dp, end = if (note == null) JoeyTheme.spacing.rowPadH else 0.dp))
        if (note != null) word((if (game == null) "" else stringResource(R.string.common_separator)) + note, right.padding(end = JoeyTheme.spacing.rowPadH))
    }
}

/** Which page is open, for a screen that has tabs with pages. [byHand]: opened from its row, so Back closes it onto that row. */
@androidx.compose.runtime.Stable
class PageState(page: SettingsPage? = null, byHand: Boolean = false) {
    var page by mutableStateOf(page)
        private set
    var from by mutableStateOf<SettingsPage?>(null)
        private set
    var byHand = byHand
        private set

    fun open(p: SettingsPage) { from = null; byHand = true; page = p }
    fun close() { from = page; byHand = false; page = null }
    /** To a tab's own rows, or straight to a page (a search result, a changed row). */
    fun go(p: SettingsPage?, hand: Boolean = false) { from = null; byHand = hand && p != null; page = p }
}
