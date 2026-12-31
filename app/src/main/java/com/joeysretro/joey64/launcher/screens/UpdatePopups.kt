package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.ProgressLine
import com.joeysretro.joey64.launcher.components.PromptHeader
import com.joeysretro.joey64.launcher.components.PromptNotes
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.update.Releases
import com.joeysretro.joey64.launcher.update.UpdateModel
import com.joeysretro.joey64.launcher.update.UpdateModel.Prompt

/**
 * The updater's popups over the library (2026-11-05, scratchpad build_update.py):
 *  - Update available (a testing build carries the "Testing build" tag): Update or Later
 *    (B is Later; a tap outside does nothing). On a limited connection: Wait for another connection (B too), Update now or Later.
 *  - Updating Joey64: the download with Cancel.
 *  - Let Joey64 install its updates: Install unknown apps is off. Open Android settings or Not now (B is Not now).
 *  - Couldn't download the update: Try again or Later (B is Later).
 */
@Composable
fun UpdatePopup(prompt: Prompt, model: UpdateModel) {
    val r = prompt.release
    val installed = model.installed
    // One popup window for every step, its contents changing: a JoeyDialog per step closed one
    // window and opened another, and the library showed through undimmed in between (saw it
    // flicker on Update; filmed on the Thor, 2026-11-06).
    val failed = prompt is Prompt.Failed
    val limited = model.limited.collectAsStateWithLifecycle().value && prompt is Prompt.Available
    val hints = when (prompt) {
        is Prompt.Downloading -> listOf(Hint("A", stringResource(R.string.hint_cancel)))
        is Prompt.Failed -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_later)))
        is Prompt.NeedPermission -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_not_now)))
        is Prompt.Available -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(if (limited) R.string.hint_wait else R.string.hint_later)))
    }
    JoeyDialog(
        onDismiss = { when (prompt) { is Prompt.Downloading -> Unit; is Prompt.NeedPermission -> model.notNow(); else -> model.closed() } },
        dismissible = prompt !is Prompt.Downloading, tapOutsideCloses = failed, hints = hints, width = 440.dp,
    ) {
        // The window stays, so focus has to land again on each new step's first option.
        val landing = LocalFocusLanding.current
        LaunchedEffect(prompt::class, limited) { landing?.arm() }
        Column {
            when (prompt) {
                is Prompt.Available -> {
                    if (r.testing) {
                        PromptHeader(stringResource(R.string.update_available), tag = stringResource(R.string.update_testing_tag))
                        PromptText(bold(stringResource(R.string.update_testing_text, r.version, installed)))
                    } else {
                        PromptHeader(stringResource(R.string.update_available))
                        PromptText(bold(if (r.bytes > 0) stringResource(R.string.update_ready_size, r.version, installed, Releases.megabytes(r.bytes))
                            else stringResource(R.string.update_ready, r.version, installed)))
                    }
                    if (r.notes.isNotBlank()) PromptNotes(stringResource(R.string.update_whats_new, r.version), r.notes)
                    if (limited) {
                        MobileDataLine(Releases.megabytes(r.bytes).toInt())
                        JoeyOption(stringResource(R.string.update_wait_wifi), modifier = Modifier.initialFocus()) { model.waitForWifi() }
                        JoeyOption(stringResource(R.string.update_update_now)) { model.update() }
                    } else JoeyOption(stringResource(R.string.update_update), modifier = Modifier.initialFocus()) { model.update() }
                    JoeyOption(stringResource(R.string.update_later)) { model.later() }
                }
                is Prompt.Downloading -> {
                    PromptHeader(stringResource(R.string.update_updating))
                    PromptText(bold(stringResource(R.string.update_downloading, r.version)))
                    val total = if (r.bytes > 0) r.bytes else prompt.bytes
                    ProgressLine(
                        Progress(done = Releases.megabytes(prompt.bytes).toInt(), total = Releases.megabytes(total).toInt(),
                            startedAt = prompt.startedAt, doneBytes = prompt.bytes, totalBytes = r.bytes, megabytes = true),
                        width = 400.dp, centred = false,
                        modifier = Modifier.padding(horizontal = 10.dp).padding(bottom = 10.dp),
                    )
                    JoeyOption(stringResource(R.string.update_cancel), modifier = Modifier.initialFocus()) { model.cancel() }
                }
                is Prompt.NeedPermission -> {
                    PromptHeader(stringResource(R.string.update_permission_title))
                    PromptText(bold(stringResource(R.string.update_permission_text)))
                    JoeyOption(stringResource(R.string.update_open_settings), modifier = Modifier.initialFocus()) { model.openPermission() }
                    JoeyOption(stringResource(R.string.update_not_now)) { model.notNow() }
                }
                is Prompt.Failed -> {
                    PromptHeader(stringResource(R.string.update_failed_title))
                    val where = if (prompt.bytes > 0 && r.bytes > 0)
                        stringResource(if (prompt.wentLimited) R.string.update_wifi_went else R.string.update_dropped, Releases.megabytes(prompt.bytes), Releases.megabytes(r.bytes))
                    else stringResource(R.string.update_not_started)
                    PromptText(AnnotatedString(stringResource(R.string.update_failed_text, where, installed)))
                    JoeyOption(stringResource(R.string.update_try_again), modifier = Modifier.initialFocus()) { model.update() }
                    JoeyOption(stringResource(R.string.update_later)) { model.later() }
                }
            }
        }
    }
}

/** [s] with its <b>…</b> parts in bold. */
private fun bold(s: String) = com.joeysretro.joey64.launcher.ingame.boldParts(s, SpanStyle(fontWeight = FontWeight.Bold))
