package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.LibraryModel.NeedsVoice.Phase
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * Hey You, Pikachu!'s speech model (vrudl mockup 2026-12-01), over the library and
 * Search like the BIOS and cartridge cards: 1 "Talk to Pikachu" (Download and play · 40 MB, Play without voice; B back to
 * the library), 2 the download (a bar, "18 of 40 MB", Cancel or B; what came is kept), 5 "Couldn't download the speech
 * model" (Try again carries on, Play without voice). Card 3 is Android's own microphone question, card 4 the in-game
 * "Microphone off" pop-up (MainActivity).
 */
/** The download card's bar: "English speech model", "18 of 40 MB" (also Options › Speech model's, SpeechModelPopup). */
@Composable
internal fun VoiceProgress(m: com.joeysretro.joey64.voice.SpeechModels.Model, done: Long) {
    Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text(stringResource(R.string.speech_bar_name, stringResource(m.label)), style = JoeyTheme.type.note, color = JoeyTheme.colors.text,
                modifier = Modifier.weight(1f))
            Text(stringResource(R.string.speech_bar_of, done / 1_000_000, m.mb), style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary)
        }
        val f = if (m.bytes > 0) (done.toFloat() / m.bytes).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(4.dp).background(JoeyTheme.colors.track, RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(JoeyTheme.colors.value, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
internal fun NeedsVoicePopup(model: LibraryModel, start: (Intent) -> Unit) {
    val ask = model.needsVoice.collectAsStateWithLifecycle().value ?: return
    val m = ask.model
    // Densha de Go! 64 (issue #18) has the same cards, said for the game instead of Pikachu.
    val pikachu = com.joeysretro.joey64.voice.SpeechModels.isPikachu(ask.game.headerId)
    val context = androidx.compose.ui.platform.LocalContext.current
    val limited = androidx.compose.runtime.remember(ask.phase) { com.joeysretro.joey64.launcher.BigDownloads.limited(context) }
    val title = stringResource(if (pikachu) R.string.voice_talk_pikachu else R.string.voice_talk_game)
    val hints = if (ask.phase == Phase.Downloading) listOf(Hint("A", stringResource(R.string.hint_cancel)), Hint("B", stringResource(R.string.hint_cancel)))
        else listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back)))
    JoeyDialog(onDismiss = { model.voiceCancelled() }, hints = hints, width = 460.dp) {
        // Built again when the card changes, so focus starts on its first option.
        key(ask.phase) { Column {
            LandAgain()
            when (ask.phase) {
                Phase.Ask -> {
                    // The game's name: "Hey You, Pikachu!" (a title, as the box has it) or the library's.
                    PopupTitle(title, stringResource(R.string.voice_ask_text, if (pikachu) "Hey You, Pikachu!" else ask.game.shown, stringResource(m.withArticle), m.mb))
                    if (limited) MobileDataLine(m.mb.toInt())
                    // Audit 0.2.12 app 4 (2026-12-01): no "remove it in the game's options ›
                    // Speech model" line (the row is built since 2026-12-06, spoff mockup; the card wasn't redrawn).
                    JoeyOption(stringResource(R.string.voice_download_and_play, m.mb), modifier = Modifier.initialFocus()) { model.voiceDownload(start) }
                    JoeyOption(stringResource(R.string.voice_play_without)) { model.voiceSkipped(start) }
                }
                Phase.Downloading -> {
                    PopupTitle(title, stringResource(R.string.voice_downloading, stringResource(m.label)))
                    VoiceProgress(m, ask.done)
                    JoeyOption(stringResource(R.string.speech_cancel), modifier = Modifier.initialFocus()) { model.voiceCancelled() }
                }
                Phase.Failed -> {
                    PopupTitle(stringResource(R.string.speech_failed_title), ask.why ?: stringResource(R.string.speech_no_net))
                    JoeyOption(stringResource(R.string.speech_try_again), modifier = Modifier.initialFocus()) { model.voiceDownload(start) }
                    JoeyOption(stringResource(R.string.voice_play_without)) { model.voiceSkipped(start) }
                }
            }
        } }
    }
}
