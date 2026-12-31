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
import com.joeysretro.joey64.launcher.theme.ThemeChoice
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R

/**
 * Settings › General: how Joey64 looks (Language, Keyboard, Theme, Theme colour), the pages for what shows while you play,
 * and Check for updates with the About page. Each row opens a small popup with the one in use filled, or its choices in
 * the panel; a pick applies at once. A new Language restarts the launcher in it (AppLanguage).
 */
@Composable
fun GeneralTab(updates: com.joeysretro.joey64.launcher.update.UpdateModel, nav: PageNav, onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val s by store.settings.collectAsState(initial = LauncherSettings())
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(nav.start("lang")) }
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
    val themeText = stringResource(R.string.appearance_theme_text)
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
    // Big downloads (drawing 2026-12-27): updates and box art on a limited connection; Google Play does the updates in its own version.
    val bigTitle = stringResource(R.string.big_downloads_title)
    val bigText = stringResource(if (com.joeysretro.joey64.BuildConfig.PLAY) R.string.big_downloads_text_play else R.string.big_downloads_text)
    val bigChoices = com.joeysretro.joey64.launcher.BigDownloadsChoice.entries
    fun pickLanguage(tag: String) {
        if (tag == language) return
        var c: android.content.Context = context
        while (c !is android.app.Activity && c is android.content.ContextWrapper) c = c.baseContext
        (c as? android.app.Activity)?.let { com.joeysretro.joey64.launcher.text.AppLanguage.choose(it, tag) }
    }
    val check by updates.row.collectAsState()
    val testing by updates.testing.collectAsState()
    // "Checked 10 minutes ago" stays true as time passes.
    var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); now = System.currentTimeMillis() } }
    // The pages' rows with their values, for the panel of the row that opens each.
    val ra by com.joeysretro.joey64.achievements.RaSettings.options(context).collectAsState()
    val inside = remember(words, ra, s.popupTheme) {
        val o = com.joeysretro.joey64.onscreen.OnScreenStore(context).read()
        val r = ra ?: com.joeysretro.joey64.achievements.RaOptions()
        val about = AboutInfo.read(context)
        mapOf(SettingsPage.Overlay to overlayRows(words, o), SettingsPage.Notifications to notificationRows(words, o, r, s.popupTheme),
            SettingsPage.About to listOf(words.get(R.string.about_version) to "${updates.installed} (${updates.installedCode})", words.get(R.string.about_core) to about.core,
                words.get(R.string.about_renderer) to AboutInfo.renderer(context), words.get(R.string.about_device) to about.device,
                words.get(R.string.about_row_send_reports) to words.get(if (com.joeysretro.joey64.reports.ReportPrefs.on(context)) R.string.common_on else R.string.common_off)))
    }
    val back = Hint("B", words.get(R.string.hint_back))
    val hints = if (navRow(focused)) navHints(words, focused)!! else if (focused != "chk") listOf(Hint("A", words.get(R.string.hint_change)), back)
        else if (check == com.joeysretro.joey64.launcher.update.UpdateModel.RowState.Checking) listOf(back) else listOf(Hint("A", words.get(R.string.hint_check)), back)
    val info = if (focused == "lang") com.joeysretro.joey64.launcher.components.PanelInfo(langTitle, langText,
        langs.map { com.joeysretro.joey64.launcher.components.PanelChoice(langName(it), on = it == language) }) { i -> pickLanguage(langs[i]) }
    else if (focused == "keys") PanelInfo(keyTitle, keyText,
        keyChoices.map { PanelChoice(words.get(it.label), words.get(it.detail), on = it == s.keyboard) }) { i -> scope.launch { store.setKeyboard(keyChoices[i]) } }
    else if (focused == "big") PanelInfo(bigTitle, bigText,
        bigChoices.map { PanelChoice(words.get(it.label), on = it == s.bigDownloads) }) { i -> scope.launch { store.setBigDownloads(bigChoices[i]) } }
    else if (focused == "theme") ThemeChoice.entries.let { all ->
        com.joeysretro.joey64.launcher.components.PanelInfo(themeTitle, themeText,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), on = it == s.theme) }) { i -> scope.launch { store.setTheme(all[i]) } }
    } else if (focused == "colour") PanelInfo(colourTitle, colourText,
        shells.map { PanelChoice(it.title, on = it == s.consoleColour, swatch = it) }) { i ->
        scope.launch { store.setConsoleColour(shells[i]) }
    } else if (navRow(focused)) navPanel(words, nav, focused) { inside[it].orEmpty() }!! else PanelInfo(words.get(R.string.about_row_check), checkText(words, check, testing, updates.installed))
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        SectionLabel(stringResource(R.string.settings_section_look))
        JoeyRow(langTitle, value = langName(language), sideways = true,
            modifier = Modifier.initialFocus(focused == "lang"),
            choices = true, onFocused = { if (it) focused = "lang" }) { if (!panel.enter()) picker = "lang" }
        JoeyRow(keyTitle, value = stringResource(s.keyboard.label), sideways = true,
            choices = true, onFocused = { if (it) focused = "keys" }) { if (!panel.enter()) picker = "keys" }
        JoeyRow(stringResource(R.string.appearance_row_theme), value = stringResource(s.theme.label), sideways = true,
            choices = true, onFocused = { if (it) focused = "theme" }) { if (!panel.enter()) picker = "theme" }
        JoeyRow(colourTitle, value = s.consoleColour.title, sideways = true,
            leading = { ShellSwatch(s.consoleColour) },
            choices = true, onFocused = { if (it) focused = "colour" }) {
            if (!panel.enter()) {
                narrowPreview = null
                picker = "colour"
            }
        }
        SectionLabel(stringResource(R.string.settings_section_play))
        PageRow(SettingsPage.Overlay, nav, focused) { focused = it }
        PageRow(SettingsPage.Notifications, nav, focused) { focused = it }
        SectionLabel("Joey64")
        JoeyRow(bigTitle, value = stringResource(s.bigDownloads.label), sideways = true, modifier = Modifier.initialFocus(focused == "big"),
            choices = true, onFocused = { if (it) focused = "big" }) { if (!panel.enter()) picker = "big" }
        // The Google Play build has no Check for updates: Play updates it.
        if (!com.joeysretro.joey64.BuildConfig.PLAY) JoeyRow(stringResource(R.string.about_row_check), Modifier.initialFocus(focused == "chk"), sideways = true, onFocused = { if (it) focused = "chk" },
            trailing = { f -> CheckValue(check, updates.lastCheck, now, f) }) { updates.checkNow() }
        PageRow(SettingsPage.About, nav, focused) { focused = it }
    }

    when (picker) {
        "lang" -> ChoicePicker(langTitle, langs, language, { langName(it) }, sub = langText, onDismiss = { picker = null }) { t ->
            picker = null; pickLanguage(t)
        }
        "keys" -> ChoicePicker(keyTitle, keyChoices, s.keyboard, { words.get(it.label) }, sub = keyText, detail = { words.get(it.detail) }, onDismiss = { picker = null }) { t ->
            scope.launch { store.setKeyboard(t) }; picker = null
        }
        "big" -> ChoicePicker(bigTitle, bigChoices, s.bigDownloads, { words.get(it.label) }, sub = bigText, onDismiss = { picker = null }) { t ->
            scope.launch { store.setBigDownloads(t) }; picker = null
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
                        leading = { ShellSwatch(shell) }, onFocused = { if (it) narrowPreview = shell }, set = chosen) {
                        scope.launch { store.setConsoleColour(shell) }
                        picker = null
                    }
                }
            }
        }
    }
}

/** The small popup: a title and the choices, the one in use filled. */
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
