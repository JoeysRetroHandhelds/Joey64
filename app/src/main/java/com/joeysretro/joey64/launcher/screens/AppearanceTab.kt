package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.settings.LauncherSettings
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.theme.PopupTheme
import com.joeysretro.joey64.launcher.theme.ThemeChoice
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R

/**
 * Settings › Appearance (plan, Phase 8; approved appearance.html, 2026-11-05). Left: Theme (Dark,
 * Light, Match system) for the launcher and the pause menu. Right, During play: Pop-ups (Match
 * theme, Dark, Light) for the achievement, leaderboard and cheat pop-ups over a game. Each opens a
 * small popup with the tick on the one in use; it applies at once.
 */
@Composable
fun AppearanceTab(onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val s by store.settings.collectAsState(initial = LauncherSettings())
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf("theme") }
    var picker by remember { mutableStateOf<String?>(null) }
    // One list with the panel beside it (approved 2026-11-11).
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val themeTitle = stringResource(R.string.appearance_row_theme)
    val popupsTitle = stringResource(R.string.appearance_row_popups)
    val themeText = stringResource(R.string.appearance_theme_text)
    val popupsText = stringResource(R.string.appearance_popups_text)
    val info = if (focused == "theme") ThemeChoice.entries.let { all ->
        com.joeysretro.joey64.launcher.components.PanelInfo(themeTitle, themeText,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), on = it == s.theme) }) { i -> scope.launch { store.setTheme(all[i]) } }
    } else PopupTheme.entries.let { all ->
        com.joeysretro.joey64.launcher.components.PanelInfo(popupsTitle, popupsText,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), on = it == s.popupTheme) }) { i -> scope.launch { store.setPopupTheme(all[i]) } }
    }
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_back))), onHints, modifier) {
        SectionLabel(stringResource(R.string.appearance_section_theme))
        JoeyRow(stringResource(R.string.appearance_row_theme), value = stringResource(s.theme.label), sideways = true,
            modifier = Modifier.initialFocus(),
            onFocused = { if (it) focused = "theme" }) { if (!panel.enter()) picker = "theme" }
        SectionLabel(stringResource(R.string.appearance_section_during_play))
        JoeyRow(stringResource(R.string.appearance_row_popups), value = stringResource(s.popupTheme.label), sideways = true,
            onFocused = { if (it) focused = "pop" }) { if (!panel.enter()) picker = "pop" }
    }

    when (picker) {
        "theme" -> ChoicePicker(themeTitle, ThemeChoice.entries, s.theme, { words.get(it.label) }, sub = themeText, onDismiss = { picker = null }) { t ->
            scope.launch { store.setTheme(t) }; picker = null
        }
        "pop" -> ChoicePicker(popupsTitle, PopupTheme.entries, s.popupTheme, { words.get(it.label) }, sub = popupsText, onDismiss = { picker = null }) { t ->
            scope.launch { store.setPopupTheme(t) }; picker = null
        }
    }
}

/** The approved small popup: a title and the choices, the tick on the one in use. */
@Composable
private fun <T> ChoicePicker(title: String, choices: List<T>, current: T, label: (T) -> String, sub: String? = null,
                             onDismiss: () -> Unit, onPick: (T) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(title, sub) // the row's description (review sheet L9)
            for (c in choices) TickOption(label(c), c == current, modifier = if (c == current) Modifier.initialFocus() else Modifier) { onPick(c) }
        }
    }
}
