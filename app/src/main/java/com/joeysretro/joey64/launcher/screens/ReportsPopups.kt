package com.joeysretro.joey64.launcher.screens

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.initialFocus

/*
 * Reports (approved reports mockup, version A, Joey 2026-11-08): Settings › About › Send reports
 * (screens 1, 2 and 4) and the question asked once over the library (screen 5).
 */

/** Screen 4: every field a report holds, and what never goes (server/reports/README.md). */
const val WHATS_SENT = """This device
  • Maker, model, chip, GPU and its driver, Android version
  • Screen size and density
  • Joey64 and core version

Each game you play
  • The game's ID (its ROM's MD5) and header code
  • Renderer, resolution and the settings you changed
  • Minutes played and average speed
  • How it ended: you quit, it crashed or stopped responding, or Android closed it
  • Whether it started, and how long its first picture took
  • Stutter (slow frames), audio crackles, and input delay
  • How hot the device got, and its performance, fan and battery saver modes
  • CPU core and graphics timing used, screen refresh rate, how many cheats were on, and whether it started from a save state

Netplay games
  • Whether you hosted or joined, how many players, input delay, ping, how often and how long the game waited, whether the games went out of step, players who left, and how the room ended. No names, room codes or addresses

Problems
  • For a game that crashed, froze, was closed by Android or stuttered, and for netplay games: Joey64's whole log for that play (up to about 4 MB), with folders, names and outside addresses taken out

Imports
  • Each copy from M64Plus FZ or RetroArch: which app, how its folder is laid out, how many games, saves and save states it found, and how many were copied, kept or failed. No file or folder names

Library
  • Each time Joey64 looks through your ROM folders: how many folders, files and games it found, and what kind of file each one it left out is (a .rar, a zip named like a ROM). No file or folder names

Box art
  • Games with no cover, or whose cover you changed: the game's ID and file name

Crashes
  • Where it happened and the first lines of the error, or for a crash in the emulator, the code it was running (library names only)

Never sent: your name, accounts or RetroAchievements sign-in, folders, ROMs, saves, location. The server sees your IP address to stop floods. It keeps only a scrambled part of it, for one day."""

@Composable
fun WhatsSentPopup(onDismiss: () -> Unit) = TextBoxPopup("What's sent", null, whatsSent(com.joeysretro.joey64.BuildConfig.VERSION_NAME), onDismiss)

/** [WHATS_SENT], and in a testing build (ReportSender sends every session's log there) the line that says so. */
internal fun whatsSent(version: String): String =
    if (!com.joeysretro.joey64.launcher.update.Releases.isTesting(version)) WHATS_SENT
    else WHATS_SENT.replace("outside addresses taken out\n", "outside addresses taken out\n  • This test build sends that log for every game\n")

/** Screen 2: Off or On, What's sent, Report ID (Reset makes a new random one). */
@Composable
fun SendReportsPopup(on: Boolean, onDismiss: () -> Unit, onSet: (Boolean) -> Unit, onResetId: () -> Unit) {
    var whatsSent by remember { mutableStateOf(false) }
    // B on What's sent comes back to its row (A8 2026-11-12; it landed on On).
    var fromSent by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    if (whatsSent) { WhatsSentPopup { whatsSent = false; fromSent = true }; return }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 470.dp) {
        Column {
            PopupTitle("Send reports", "Helps find the best driver and settings for each device, the games that need box art, and crashes to fix.")
            JoeyRow("Off", Modifier.initialFocus(!fromSent && !on), detail = "Joey64 sends nothing.",
                trailing = if (!on) { _ -> PickerTick() } else null) { onSet(false) }
            JoeyRow("On", Modifier.initialFocus(!fromSent && on), detail = "At most once a day, when the library opens",
                trailing = if (on) { _ -> PickerTick() } else null) { onSet(true) }
            // Send now (approved feedback1 screen 7): what's waiting goes at once, even if a report already went today.
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var result by remember { mutableStateOf<String?>(null) }
            var sentAt by remember { mutableStateOf(com.joeysretro.joey64.reports.ReportPrefs.lastSentAt(ctx)) }
            val sentDay = remember(sentAt) { com.joeysretro.joey64.reports.ReportPrefs.sentDayLabel(com.joeysretro.joey64.reports.ReportPrefs.lastSentDay(ctx)) }
            // The day limit's second half goes on the grey line: the value is one line of 220 dp at most (the Duo cut
            // "Sent enough for today · the rest go tomorrow" at "the rest g…").
            var resultLine by remember { mutableStateOf<String?>(null) }
            androidx.compose.runtime.LaunchedEffect(result) { if (result != null && result != "Sending…") { kotlinx.coroutines.delay(4_000L); result = null; resultLine = null } }
            JoeyRow("Send now", enabled = on, value = result,
                detail = if (!on) "Turn reports on first." else resultLine ?: if (sentAt == 0L) sentDay?.let { "Last sent $it" } ?: "Nothing sent yet"
                    else "Last sent " + com.joeysretro.joey64.launcher.ingame.SlotDates.withTime(sentAt, System.currentTimeMillis())
                        .replaceFirstChar { it.lowercase() }) {
                if (on && result != "Sending…") {
                    result = "Sending…"
                    scope.launch {
                        val out = com.joeysretro.joey64.reports.ReportSender.maybeSend(ctx, force = true)
                        sentAt = com.joeysretro.joey64.reports.ReportPrefs.lastSentAt(ctx)
                        resultLine = when (out) {
                            com.joeysretro.joey64.reports.ReportSender.Outcome.DayLimit -> "The rest go tomorrow."
                            com.joeysretro.joey64.reports.ReportSender.Outcome.SlowDown -> "Try again in a minute."
                            else -> null
                        }
                        result = when (out) {
                            com.joeysretro.joey64.reports.ReportSender.Outcome.Sent -> "Sent"
                            com.joeysretro.joey64.reports.ReportSender.Outcome.NothingToSend -> "Nothing to send"
                            com.joeysretro.joey64.reports.ReportSender.Outcome.Failed -> "Couldn't send, no internet"
                            // Joey 2026-11-17: "Yes, that wording"
                            com.joeysretro.joey64.reports.ReportSender.Outcome.DayLimit -> "Sent enough for today"
                            // The per-minute 429 (Joey 2026-11-17: "Yes, word it").
                            com.joeysretro.joey64.reports.ReportSender.Outcome.SlowDown -> "Sending too often"
                            null -> "Already sending"
                        }
                    }
                }
            }
            PopupDivider()
            JoeyOption("What's sent", Modifier.initialFocus(fromSent), value = "›") { whatsSent = true }
            JoeyRow("Report ID", value = if (reset) "New ID made" else "Reset  ›", detail = "A random number, not tied to you or this device") {
                onResetId(); reset = true
            }
        }
    }
}

/** Screen 5: asked once, when the library first shows (Joey 2026-11-11); focus on No thanks, B is No thanks. */
@Composable
fun AskReportsPopup(onAnswer: (Boolean) -> Unit) {
    var whatsSent by remember { mutableStateOf(false) }
    var fromSent by remember { mutableStateOf(false) }
    if (whatsSent) { WhatsSentPopup { whatsSent = false; fromSent = true }; return }
    JoeyDialog(onDismiss = { onAnswer(false) }, hints = listOf(Hint("A", "Select"), Hint("B", "No thanks")), width = 470.dp) {
        Column {
            PopupTitle("Help make Joey64 better?")
            PromptText(AnnotatedString("Send reports on how games run on this device, games without box art, and crashes? " +
                "Nothing about you, and you can turn it off any time in Settings › About."))
            JoeyOption("Send reports") { onAnswer(true) }
            JoeyOption("No thanks", modifier = Modifier.initialFocus(!fromSent)) { onAnswer(false) }
            PopupDivider()
            JoeyOption("What's sent", Modifier.initialFocus(fromSent), value = "›") { whatsSent = true }
        }
    }
}
