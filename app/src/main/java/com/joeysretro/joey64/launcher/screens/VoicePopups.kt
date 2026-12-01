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
@Composable
internal fun NeedsVoicePopup(model: LibraryModel, start: (Intent) -> Unit) {
    val ask = model.needsVoice.collectAsStateWithLifecycle().value ?: return
    val m = ask.model
    val hints = if (ask.phase == Phase.Downloading) listOf(Hint("A", "Cancel"), Hint("B", "Cancel"))
        else listOf(Hint("A", "Select"), Hint("B", "Back"))
    JoeyDialog(onDismiss = { model.voiceCancelled() }, hints = hints, width = 460.dp) {
        // Built again when the card changes, so focus starts on its first option.
        key(ask.phase) { Column {
            LandAgain()
            when (ask.phase) {
                Phase.Ask -> {
                    PopupTitle("Talk to Pikachu",
                        "Hey You, Pikachu! listens to you through its microphone unit. To hear you, Joey64 needs an " +
                            "${m.name} speech model: ${m.mb} MB, downloaded once. After that it works offline, and what you " +
                            "say never leaves this device.")
                    Text("You can remove it any time in the game's options › Speech model.", style = JoeyTheme.type.small,
                        color = JoeyTheme.colors.textDim,
                        modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp))
                    JoeyOption("Download and play · ${m.mb} MB", modifier = Modifier.initialFocus()) { model.voiceDownload(start) }
                    JoeyOption("Play without voice") { model.voiceSkipped(start) }
                }
                Phase.Downloading -> {
                    PopupTitle("Talk to Pikachu", "Downloading the ${m.name} speech model. The game starts when it's done.")
                    Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                            Text("${m.name} speech model", style = JoeyTheme.type.note, color = JoeyTheme.colors.text,
                                modifier = Modifier.weight(1f))
                            Text("${ask.done / 1_000_000} of ${m.mb} MB", style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary)
                        }
                        val f = if (m.bytes > 0) (ask.done.toFloat() / m.bytes).coerceIn(0f, 1f) else 0f
                        Box(Modifier.fillMaxWidth().height(4.dp).background(JoeyTheme.colors.chip, RoundedCornerShape(2.dp))) {
                            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(JoeyTheme.colors.value, RoundedCornerShape(2.dp)))
                        }
                    }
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
