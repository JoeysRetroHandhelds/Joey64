package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.rememberWords

/**
 * Search settings (setsearch mockup 2026-12-06, screens 2-4): Y on a Settings tab opens it typing at once.
 * Results as you type, each with its tab and section and its value now, the matched words lit; a match in a choice's
 * name shows that choice. Down (or the keyboard's Done) moves into the results, Up from the first is the field again;
 * on a result A goes there ([onPick]), Y is back to typing, B closes.
 *
 * [gameSave]: a game's Settings: only rows a game can have its own of, and its own values. [otherTabs]: Settings with a
 * game on its chip, where the tabs with no chip (Appearance, Saves...) are still searched.
 */
@Composable
fun SettingsSearchPopup(onDismiss: () -> Unit, gameSave: String? = null, otherTabs: Boolean = false, /** Only the rows a game can have its own of. */ gameOnly: Boolean = gameSave != null, onPick: (SearchRow) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    // Y on a result: a fresh field that starts typing again (as the Library's Search does).
    var edit by remember { mutableIntStateOf(0) }
    var onResult by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    // The values as they are now, read once as it opens.
    val values = remember {
        val video = com.joeysretro.joey64.video.VideoStore(context).let { s ->
            com.joeysretro.joey64.video.VideoSettings.resolve(s.all(), gameSave?.let { s.game(it) }) }
        val emu = com.joeysretro.joey64.emulation.EmuStore(context).let { s ->
            com.joeysretro.joey64.emulation.EmuSettings.resolve(s.all(), gameSave?.let { s.game(it) }) }
        val audio = com.joeysretro.joey64.audio.AudioStore(context).let { s ->
            com.joeysretro.joey64.audio.AudioSettings.resolve(s.all(), gameSave?.let { s.game(it) }) }
        Triple(video, emu, audio)
    }
    val words = rememberWords()
    val hdr = com.joeysretro.joey64.video.Hdr.active != null
    val rows = remember(words, hdr, gameSave, androidx.compose.ui.platform.LocalConfiguration.current) {
        val dm = context.resources.displayMetrics
        val sizes = com.joeysretro.joey64.video.PortraitLayout.sizes(
            com.joeysretro.joey64.touch.TouchStore(context).forGame(gameSave), dm.widthPixels, dm.heightPixels)
        SettingsSearch.here(SettingsSearch.rows(words, sizes), hdr,
        values.first.on(com.joeysretro.joey64.video.VideoKey.Hdr), com.joeysretro.joey64.video.OtherScreen.tvRow(context),
        com.joeysretro.joey64.video.OtherScreen.second(context) != null, com.joeysretro.joey64.video.OtherScreen.PAGES,
        pageSize = com.joeysretro.joey64.touch.PortraitSize.available(context, values.first.on(com.joeysretro.joey64.video.VideoKey.PortraitPage)),
        tv = com.joeysretro.joey64.launcher.layout.Tv.isTv(context), touch = com.joeysretro.joey64.launcher.layout.Tv.hasTouch(context), play = com.joeysretro.joey64.BuildConfig.PLAY) }
    val hints = if (onResult) listOf(Hint("A", stringResource(R.string.hint_go_there)), Hint("Y", stringResource(R.string.hint_edit_search), search = true), Hint("B", stringResource(R.string.hint_close)))
        else listOf(Hint("A", stringResource(R.string.hint_type)), Hint("▼", stringResource(R.string.hint_results)), Hint("B", stringResource(R.string.hint_close)))
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = hints, width = 560.dp, atTop = true,
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_Y && onResult) { onResult = false; edit++ } }) {
        // The results are worked out here, inside the popup's own window, from the same query the field shows. Worked
        // out outside, they reached this window a frame after the field's text did, so each letter showed the last
        // letter's results first, the lit part jumping, and a first letter "No settings match" for a frame
        // (2026-12-06; RG477M recording).
        val hits = remember(query, rows) { SettingsSearch.search(query, rows, gameOnly = gameOnly, otherTabs = otherTabs) }
        if (hits.isEmpty() && onResult) androidx.compose.runtime.SideEffect { onResult = false }
        Column {
            PopupTitle(stringResource(R.string.settings_search_title))
            key(edit) {
                ControllerTextField(query, { query = it }, stringResource(R.string.settings_search_field),
                    Modifier.focusRequester(field).onFocusChanged { if (it.hasFocus) onResult = false }
                        .focusProperties { if (hits.isNotEmpty()) down = firstResult }
                        .padding(horizontal = JoeyTheme.spacing.rowPadH),
                    startTyping = true,
                    onDone = { hits.isNotEmpty() && runCatching { firstResult.requestFocus() }.getOrDefault(false) })
            }
            if (query.isNotBlank()) {
                Text(if (hits.isEmpty()) stringResource(R.string.settings_search_no_match) else pluralStringResource(R.plurals.settings_search_count, hits.size, hits.size),
                    style = JoeyTheme.type.small, color = c.textDim,
                    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH + 4.dp).padding(top = 8.dp, bottom = 2.dp))
            }
            if (hits.isNotEmpty()) PopupRows {
                hits.forEachIndexed { i, h ->
                    val place = SettingsSearch.place(words, h.row)
                    // A match in one of the row's other names ([SearchRow.also]) shows that name, without "choice".
                    val detail = when {
                        h.choice == null || h.choice == h.row.where -> place // found by the name of where it is
                        h.choice in h.row.also || h.choice in h.row.was -> words.get(R.string.settings_search_also_detail, place, h.choice)
                        else -> words.get(R.string.settings_search_choice_detail, place, h.choice)
                    }
                    val detailMatch = h.choiceMatch?.let { r -> val at = detail.lastIndexOf(h.choice!!); (r.first + at)..(r.last + at) }
                    JoeyRow(h.row.label,
                        (if (i == 0) Modifier.focusRequester(firstResult).focusProperties { up = field } else Modifier),
                        value = SettingsSearch.value(h.row, values.first, values.second, values.third),
                        detail = detail, labelMatch = h.labelMatch, detailMatch = detailMatch, experimental = h.row.experimental,
                        onFocused = { if (it) onResult = true }) { onPick(h.row) }
                }
            }
        }
    }
}
