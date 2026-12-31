package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.TwoColumns
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioSettings
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import androidx.compose.ui.res.stringResource

/**
 * Settings › Audio (mockup, 2026-11-07: scratchpad build_audio.py). Left, Sound: Volume
 * (Left / Right on the row), Mute, Mono, Play alongside other apps. Right, Fast-forward: Fast-forward
 * sound; Advanced: Latency. For one game ([target], the header chip) only Volume and Latency can
 * differ; the other rows are greyed, being the same for every game. Y puts the focused row back.
 */
@Composable
fun AudioTab(target: String?, onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit, modifier: Modifier = Modifier,
             /** Game settings' changed row to open at. */
             start: AudioKey? = null, nav: PageNav = PageNav.none) {
    val context = LocalContext.current
    val words = rememberWords()
    val store = remember { AudioStore(context) }
    var version by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version, target) { target?.let { store.game(it) } ?: emptyMap() }
    val a = AudioSettings.resolve(all, own)
    // Null: the Settings for row.
    var focusedKey by remember { mutableStateOf(start ?: AudioKey.Volume.takeIf { nav.forGame == null }) }
    val focused = focusedKey ?: AudioKey.Volume
    val onFor = focusedKey == null
    var volumeFocused by remember { mutableStateOf(false) } // the ◀ ▶ only while it really has focus
    var popup by remember { mutableStateOf<AudioKey?>(null) }
    val game = target != null

    // From the store, not this composition's maps: the Y handler and popups can hold an older composition's
    // functions, which wrote the tab as it was then and undid the changes since (code audit 3, M26).
    fun set(k: AudioKey, value: String) {
        if (target == null) store.saveAll(store.all() + (k to value)) else store.saveGame(target, (store.game(target) ?: emptyMap()) + (k to value))
        version++
    }
    fun reset(k: AudioKey) {
        if (target == null) store.saveAll(store.all() - k) else store.saveGame(target, (store.game(target) ?: emptyMap()) - k)
        version++
    }
    fun dot(k: AudioKey) = game && k in own
    // A game's greyed rows: the same for every game, so nothing to change or reset here.
    fun fixed(k: AudioKey) = game && k !in AudioKey.PER_GAME

    // The handler is set once per target; it calls this composition's Y through rememberUpdatedState.
    val onY by rememberUpdatedState { if (popup == null && !onFor && !fixed(focused)) { reset(focused); true } else false }
    LaunchedEffect(target) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    // Offered only when it would change something: the row isn't at its default, or the game has its own.
    val changed = if (game) focused in own else a[focused] != AudioSettings.DEFAULTS[focused]
    val y = if (!changed) null else Hint("Y", if (target == null) stringResource(R.string.hint_reset_to_default) else stringResource(R.string.hint_use_global))
    val hBack = stringResource(R.string.hint_back)
    val hChange = stringResource(R.string.hint_change)
    val hints = if (onFor) navHints(words, PageNav.FOR).orEmpty() else when {
        fixed(focused) -> listOf(Hint("B", hBack))
        focused == AudioKey.Volume -> listOfNotNull(Hint("◀▶", hChange), y, Hint("B", hBack))
        else -> listOfNotNull(Hint("A", hChange), y, Hint("B", hBack))
    }
    // One list with the panel beside it (2026-11-11): the focused row's help and choices.
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val (title, text) = describe(words, focused)
    val help = when {
        dot(focused) -> words.get(R.string.audio_changed_for_game, AudioChoices.label(words, focused, AudioSettings.resolve(all, null)[focused])) + "\n\n" + text
        fixed(focused) -> words.get(R.string.audio_same_for_every_game)
        else -> text
    }
    val fk = focused
    val info = if (onFor) navPanel(words, nav, PageNav.FOR) { emptyList() }!! else if (fk == AudioKey.Volume) com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
            lines = listOf(words.get(R.string.audio_volume_range) to words.get(R.string.audio_volume_steps)),
            bottom = if (a.volume <= 100) null else { {
                androidx.compose.material3.Text(stringResource(R.string.audio_volume_over), style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.note,
                    color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.textDim,
                    modifier = Modifier.padding(horizontal = com.joeysretro.joey64.launcher.theme.JoeyTheme.spacing.rowPadH).padding(top = 6.dp))
            } })
        else if (fixed(fk)) com.joeysretro.joey64.launcher.components.PanelInfo(title, help)
        else AudioChoices.of(fk).let { chs ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
                chs.map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), it.detail(words), it.value == a[fk], it.experimental) }) { i -> set(fk, chs[i].value) }
        }

    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier, own = com.joeysretro.joey64.launcher.gamesettings.rememberOwnLine(target == null, version, if (onFor) PageNav.FOR else focused.name) { audio() }) {
        @Composable
        fun row(k: AudioKey, label: String) =
            JoeyRow(label, Modifier.initialFocus(start == k), value = AudioChoices.label(words, k, a[k]), sideways = true, enabled = !fixed(k),
                dot = dot(k), experimental = AudioChoices.of(k).any { it.value == a[k] && it.experimental },
                choices = true, onFocused = { if (it) focusedKey = k }) { if (!panel.enter()) popup = k }
        run {
            ForGameRow(nav, if (start == null) PageNav.FOR else "") { focusedKey = null }
            StepRow(stringResource(R.string.audio_row_volume), stringResource(R.string.audio_percent, a.volume), AudioChoices.volumeRange, a.volume, volumeFocused, first = start == AudioKey.Volume || start == null && nav.forGame == null,
                dot = dot(AudioKey.Volume), onFocused = { volumeFocused = it; if (it) focusedKey = AudioKey.Volume }) { set(AudioKey.Volume, it.toString()) }
            // The same for every game: only on Global.
            if (target == null) {
                row(AudioKey.Mute, stringResource(R.string.audio_row_mute))
                row(AudioKey.Mono, stringResource(R.string.audio_row_mono))
                row(AudioKey.Apps, stringResource(R.string.audio_row_apps))
            }
            row(AudioKey.Latency, stringResource(R.string.audio_row_latency))
        }
    }

    popup?.let { k ->
        AudioChoicePopup(k, a[k], onDismiss = { popup = null }) { set(k, it); popup = null }
    }
}

private fun describe(words: Words, k: AudioKey): Pair<String, String> = title(words, k) to words.get(when (k) {
    AudioKey.Volume -> R.string.audio_volume_help
    AudioKey.Mute -> R.string.audio_mute_help
    AudioKey.Mono -> R.string.audio_mono_help
    AudioKey.Apps -> R.string.audio_apps_help
    AudioKey.FfSound -> R.string.audio_ff_sound_help
    AudioKey.KeepPitch -> R.string.audio_keep_pitch_help
    AudioKey.Latency -> R.string.audio_latency_help
})

private fun title(words: Words, k: AudioKey) = words.get(when (k) {
    AudioKey.Volume -> R.string.audio_row_volume
    AudioKey.Mute -> R.string.audio_row_mute
    AudioKey.Mono -> R.string.audio_row_mono
    AudioKey.Apps -> R.string.audio_row_apps
    AudioKey.FfSound -> R.string.audio_row_ff_sound
    AudioKey.KeepPitch -> R.string.audio_row_keep_pitch
    AudioKey.Latency -> R.string.audio_row_latency
})

/** The small popup (as Video's): a title and the choices with their lines, the one in use filled. */
@Composable
private fun AudioChoicePopup(k: AudioKey, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(title(words, k), describe(words, k).second) // the row's description (review sheet L9)
            PopupRows { for (ch in AudioChoices.of(k)) {
                val on = ch.value == current
                JoeyRow(ch.label(words), Modifier.initialFocus(on), detail = ch.detail(words), experimental = ch.experimental,
                    set = on) { onPick(ch.value) }
            } }
        }
    }
}
