package com.joeysretro.joey64.launcher.screens

import androidx.compose.runtime.DisposableEffect
import com.joeysretro.joey64.launcher.theme.ConsoleColour
import com.joeysretro.joey64.launcher.theme.LocalColourPreview
import com.joeysretro.joey64.launcher.theme.ShellSwatch
import com.joeysretro.joey64.launcher.components.PanelChoice
import com.joeysretro.joey64.launcher.components.PanelInfo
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
 * Settings › Appearance (plan, Phase 8; appearance.html, 2026-11-05). Left: Theme (Dark,
 * Light, Match system) for the launcher and the pause menu. Right, During play: Pop-ups (Match
 * theme, Dark, Light) for the achievement, leaderboard and cheat pop-ups over a game. Each opens a
 * small popup with the tick on the one in use; it applies at once. Language on top (langrow mockup
 * 2026-12-07): Match system, English and each translation in itself; a pick restarts the launcher in it (AppLanguage).
 */
@Composable
fun AppearanceTab(onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val s by store.settings.collectAsState(initial = LauncherSettings())
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf("lang") }
    var picker by remember { mutableStateOf<String?>(null) }
    // One list with the panel beside it (2026-11-11).
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val colourTitle = stringResource(R.string.appearance_row_colours)
    val colourText = stringResource(R.string.appearance_colours_text)
    val preview = LocalColourPreview.current
    val shells = ConsoleColour.entries
    var narrowPreview by remember { mutableStateOf<ConsoleColour?>(null) }
    val candidate = when {
        picker == "colour" -> narrowPreview
        focused == "colour" && panel.isInside -> shells.getOrNull(panel.focusedChoice)
        else -> null
    }
    DisposableEffect(preview, candidate) {
        preview?.value = candidate
        onDispose { preview?.value = null }
    }
    val themeTitle = stringResource(R.string.appearance_row_theme)
    val popupsTitle = stringResource(R.string.appearance_row_popups)
    val themeText = stringResource(R.string.appearance_theme_text)
    val popupsText = stringResource(R.string.appearance_popups_text)
    // Language (langrow mockup 2026-12-07): Match system, English, then each translation, each in itself.
    val langTitle = stringResource(R.string.appearance_row_language)
    val langText = stringResource(R.string.appearance_language_text)
    val langSystem = stringResource(R.string.appearance_choice_language_system)
    val language = remember { com.joeysretro.joey64.launcher.text.AppLanguage.chosen(context) }
    val langs = remember(language) {
        com.joeysretro.joey64.launcher.text.AppLanguage.choices().let { if (language in it) it else it + language }
    }
    fun langName(tag: String) = if (tag.isEmpty()) langSystem else com.joeysretro.joey64.launcher.text.AppLanguage.name(tag)
    // Keyboard (keyboard drawing 2026-12-26, screen 7): which one a text field opens.
    val keyTitle = stringResource(R.string.appearance_row_keyboard)
    val keyText = stringResource(R.string.appearance_keyboard_text)
    val keyChoices = com.joeysretro.joey64.launcher.components.KeyboardChoice.entries
    fun pickLanguage(tag: String) {
        if (tag == language) return
        var c: android.content.Context = context
        while (c !is android.app.Activity && c is android.content.ContextWrapper) c = c.baseContext
        (c as? android.app.Activity)?.let { com.joeysretro.joey64.launcher.text.AppLanguage.choose(it, tag) }
    }
    val info = if (focused == "lang") com.joeysretro.joey64.launcher.components.PanelInfo(langTitle, langText,
        langs.map { com.joeysretro.joey64.launcher.components.PanelChoice(langName(it), on = it == language) }) { i -> pickLanguage(langs[i]) }
    else if (focused == "keys") PanelInfo(keyTitle, keyText,
        keyChoices.map { PanelChoice(words.get(it.label), words.get(it.detail), on = it == s.keyboard) }) { i -> scope.launch { store.setKeyboard(keyChoices[i]) } }
    else if (focused == "theme") ThemeChoice.entries.let { all ->
        com.joeysretro.joey64.launcher.components.PanelInfo(themeTitle, themeText,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), on = it == s.theme) }) { i -> scope.launch { store.setTheme(all[i]) } }
    } else if (focused == "colour") PanelInfo(colourTitle, colourText,
        shells.map { PanelChoice(it.title, on = it == s.consoleColour, swatch = it) }) { i ->
        scope.launch { store.setConsoleColour(shells[i]) }
    } else PopupTheme.entries.let { all ->
        com.joeysretro.joey64.launcher.components.PanelInfo(popupsTitle, popupsText,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), on = it == s.popupTheme) }) { i -> scope.launch { store.setPopupTheme(all[i]) } }
    }
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_back))), onHints, modifier) {
        SectionLabel(stringResource(R.string.appearance_section_language))
        JoeyRow(langTitle, value = langName(language), sideways = true,
            modifier = Modifier.initialFocus(),
            onFocused = { if (it) focused = "lang" }) { if (!panel.enter()) picker = "lang" }
        JoeyRow(keyTitle, value = stringResource(s.keyboard.label), sideways = true,
            onFocused = { if (it) focused = "keys" }) { if (!panel.enter()) picker = "keys" }
        SectionLabel(stringResource(R.string.appearance_section_theme))
        JoeyRow(stringResource(R.string.appearance_row_theme), value = stringResource(s.theme.label), sideways = true,
            onFocused = { if (it) focused = "theme" }) { if (!panel.enter()) picker = "theme" }
        JoeyRow(colourTitle, value = s.consoleColour.title, sideways = true,
            leading = { ShellSwatch(s.consoleColour) },
            onFocused = { if (it) focused = "colour" }) {
            if (!panel.enter()) {
                narrowPreview = null
                picker = "colour"
            }
        }
        SectionLabel(stringResource(R.string.appearance_section_during_play))
        JoeyRow(stringResource(R.string.appearance_row_popups), value = stringResource(s.popupTheme.label), sideways = true,
            onFocused = { if (it) focused = "pop" }) { if (!panel.enter()) picker = "pop" }
    }

    when (picker) {
        "lang" -> ChoicePicker(langTitle, langs, language, { langName(it) }, sub = langText, onDismiss = { picker = null }) { t ->
            picker = null; pickLanguage(t)
        }
        "keys" -> ChoicePicker(keyTitle, keyChoices, s.keyboard, { words.get(it.label) }, sub = keyText, detail = { words.get(it.detail) }, onDismiss = { picker = null }) { t ->
            scope.launch { store.setKeyboard(t) }; picker = null
        }
        "theme" -> ChoicePicker(themeTitle, ThemeChoice.entries, s.theme, { words.get(it.label) }, sub = themeText, onDismiss = { picker = null }) { t ->
            scope.launch { store.setTheme(t) }; picker = null
        }
        "colour" -> JoeyDialog(onDismiss = { picker = null }, hints = listOf(
            Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
            Column {
                PopupTitle(colourTitle, colourText)
                for (shell in shells) {
                    val chosen = shell == s.consoleColour
                    JoeyRow(shell.title, if (chosen) Modifier.initialFocus() else Modifier,
                        leading = { ShellSwatch(shell) }, onFocused = { if (it) narrowPreview = shell },
                        trailing = { if (chosen) PickerTick() }) {
                        scope.launch { store.setConsoleColour(shell) }
                        picker = null
                    }
                }
            }
        }
        "pop" -> ChoicePicker(popupsTitle, PopupTheme.entries, s.popupTheme, { words.get(it.label) }, sub = popupsText, onDismiss = { picker = null }) { t ->
            scope.launch { store.setPopupTheme(t) }; picker = null
        }
    }
}

/** The small popup: a title and the choices, the tick on the one in use. */
@Composable
private fun <T> ChoicePicker(title: String, choices: List<T>, current: T, label: (T) -> String, sub: String? = null, detail: (T) -> String? = { null },
                             onDismiss: () -> Unit, onPick: (T) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(title, sub) // the row's description (review sheet L9)
            for (c in choices) TickOption(label(c), c == current, detail = detail(c), modifier = if (c == current) Modifier.initialFocus() else Modifier) { onPick(c) }
        }
    }
}
