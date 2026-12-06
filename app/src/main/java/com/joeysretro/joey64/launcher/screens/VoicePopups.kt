package com.joeysretro.joey64.launcher.screens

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
 * Hey You, Pikachu!'s speech model (approved vrudl mockup 2026-12-01, Joey: "Approve as drawn"), over the library and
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
            Text("${m.name} speech model", style = JoeyTheme.type.note, color = JoeyTheme.colors.text,
                modifier = Modifier.weight(1f))
            Text("${done / 1_000_000} of ${m.mb} MB", style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary)
        }
        val f = if (m.bytes > 0) (done.toFloat() / m.bytes).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(4.dp).background(JoeyTheme.colors.chip, RoundedCornerShape(2.dp))) {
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
    val title = if (pikachu) "Talk to Pikachu" else "Talk to the game"
    val hints = if (ask.phase == Phase.Downloading) listOf(Hint("A", "Cancel"), Hint("B", "Cancel"))
        else listOf(Hint("A", "Select"), Hint("B", "Back"))
    JoeyDialog(onDismiss = { model.voiceCancelled() }, hints = hints, width = 460.dp) {
        // Built again when the card changes, so focus starts on its first option.
        key(ask.phase) { Column {
            LandAgain()
            when (ask.phase) {
                Phase.Ask -> {
                    PopupTitle(title,
                        "${if (pikachu) "Hey You, Pikachu!" else ask.game.title} listens to you through its microphone unit. To hear you, Joey64 needs ${if (m.name.first() in "AEIOU") "an" else "a"} " +
                            "${m.name} speech model: ${m.mb} MB, downloaded once. After that it works offline, and what you " +
                            "say never leaves this device.")
                    // Audit 0.2.12 app 4 (Joey 2026-12-01: "Drop the sentence"): no "remove it in the game's options ›
                    // Speech model" line (the row is built since 2026-12-06, spoff mockup; the card wasn't redrawn).
                    JoeyOption("Download and play · ${m.mb} MB", modifier = Modifier.initialFocus()) { model.voiceDownload(start) }
                    JoeyOption("Play without voice") { model.voiceSkipped(start) }
                }
                Phase.Downloading -> {
                    PopupTitle(title, "Downloading the ${m.name} speech model. The game starts when it's done.")
                    VoiceProgress(m, ask.done)
                    JoeyOption("Cancel", modifier = Modifier.initialFocus()) { model.voiceCancelled() }
                }
                Phase.Failed -> {
                    PopupTitle("Couldn't download the speech model", ask.why ?: com.joeysretro.joey64.voice.SpeechModels.NO_NET)
                    JoeyOption("Try again", modifier = Modifier.initialFocus()) { model.voiceDownload(start) }
                    JoeyOption("Play without voice") { model.voiceSkipped(start) }
                }
            }
        } }
    }
}
