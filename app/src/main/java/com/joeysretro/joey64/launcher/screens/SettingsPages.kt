package com.joeysretro.joey64.launcher.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PanelInfo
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
    JoeyRow(stringResource(R.string.settings_for), Modifier.initialFocus(at == PageNav.FOR), value = "${g.value}  ›", sideways = true,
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
    if (focused == PageNav.FOR) return nav.forGame?.panel ?: PanelInfo(words.get(R.string.settings_for), words.get(CHIP_HELP))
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
internal fun plainValue(value: String?) = value.orEmpty().removeSuffix("›").trim()

/**
 * Over an open page, in the tab row's place: the tab it is on and its name. The tab's name goes back by touch only; the
 * controller has B. [game]: the game whose settings these are.
 */
@Composable
fun PageCrumb(page: SettingsPage, game: String?, onBack: () -> Unit) = PageCrumb(stringResource(page.tab.label), stringResource(page.label), game, onBack = onBack)

@Composable
fun PageCrumb(tab: String, title: String, game: String?, /** After the game, never cut ("3 on"). */ note: String? = null, onBack: () -> Unit) {
    val c = JoeyTheme.colors
    val context = LocalContext.current
    val touch = remember { com.joeysretro.joey64.launcher.layout.Tv.hasTouch(context) }
    val backWord = stringResource(R.string.hint_back)
    Row(Modifier.padding(top = 6.dp, bottom = 8.dp).heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("‹  $tab", style = JoeyTheme.type.tab, color = c.value, maxLines = 1, softWrap = false,
            modifier = (if (!touch) Modifier else Modifier.focusProperties { canFocus = false }
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = backWord) { onBack() })
                .semantics { contentDescription = "$backWord, $tab" }
                .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp))
        Text(title, style = JoeyTheme.type.pageTitle, color = c.text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        if (game != null) Text(game, style = JoeyTheme.type.tab, color = c.textDim, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(start = 12.dp))
        if (note != null) Text(note, style = JoeyTheme.type.tab, color = c.textDim, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp))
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
