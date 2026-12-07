package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.LibraryModel.NeedsVoice.Phase
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.voice.SpeechModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Dec 1", with the year when it isn't this one. */
private fun shortDate(ms: Long): String {
    val then = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val sameYear = then.get(java.util.Calendar.YEAR) == java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    return java.text.SimpleDateFormat(if (sameYear) "MMM d" else "MMM d, yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms))
}

/**
 * Options › Speech model (approved spoff mockup 2026-12-06, shots 2-4), in the options' place like Paks; B comes back to
 * the row. Downloaded: "English · 41 MB · downloaded Dec 1", Download again (a fresh copy replaces it once whole) and
 * Remove, which asks first with Keep it focused. Not downloaded: one row, Download, which shows today's download card
 * (the bar, Cancel; a failed one says why, Try again). Done or removed, the card goes back to the options, whose row
 * then says so. Densha de Go! 64 (issue #18) says "the game" where Hey You, Pikachu! says Pikachu.
 */
@Composable
internal fun SpeechModelPopup(code: String?, m: SpeechModels.Model, ready: Boolean, model: LibraryModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pikachu = SpeechModels.isPikachu(code)
    var removing by remember { mutableStateOf(false) }
    // Back from the Remove ask: focus lands on Remove again, the row that opened it (RP5 check 2026-12-06).
    var backFromRemove by remember { mutableStateOf(false) }
    // When it came and what it takes here (Remove frees the unpacked folder, more than the download).
    val onDevice by produceState<Pair<Long, Long>?>(null, m, ready) {
        value = if (!ready) null else withContext(Dispatchers.IO) { SpeechModels.downloadedAt(context, m) to SpeechModels.sizeOnDevice(context, m) }
    }
    val dl = model.speechDownload.collectAsStateWithLifecycle().value?.takeIf { it.model == m }

    if (dl != null) {
        val hints = if (dl.phase == Phase.Downloading) listOf(Hint("A", stringResource(R.string.hint_cancel)), Hint("B", stringResource(R.string.hint_cancel)))
            else listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back)))
        JoeyDialog(onDismiss = { model.speechModelCancelled() }, hints = hints, width = 460.dp) {
            key(dl.phase) { Column {
                LandAgain()
                if (dl.phase == Phase.Failed) {
                    PopupTitle(stringResource(R.string.speech_failed_title), dl.why ?: stringResource(R.string.speech_no_net))
                    JoeyRow(stringResource(R.string.speech_try_again), Modifier.initialFocus(true)) { model.speechModelDownload(m, dl.fresh, onDismiss) }
                    JoeyRow(stringResource(R.string.speech_back)) { model.speechModelCancelled() }
                } else {
                    PopupTitle(stringResource(R.string.speech_model_title), if (dl.fresh) stringResource(R.string.speech_downloading_fresh, stringResource(m.label))
                        else stringResource(R.string.speech_downloading, stringResource(m.label)))
                    VoiceProgress(m, dl.done)
                    JoeyRow(stringResource(R.string.speech_cancel), Modifier.initialFocus(true)) { model.speechModelCancelled() }
                }
            } }
        }
        return
    }

    if (removing) {
        JoeyDialog(onDismiss = { removing = false; backFromRemove = true }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.speech_keep_it))), width = 460.dp) {
            Column {
                PopupTitle(stringResource(R.string.speech_remove_title),
                    stringResource(if (pikachu) R.string.speech_remove_text_pikachu else R.string.speech_remove_text_game, m.mb))
                JoeyRow(stringResource(R.string.speech_keep_it), Modifier.initialFocus(true)) { removing = false; backFromRemove = true }
                JoeyRow(stringResource(R.string.speech_remove)) { model.speechModelRemove(m, onDismiss) }
            }
        }
        return
    }

    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 460.dp) {
        key(ready) { Column {
            val lang = stringResource(m.label)
            if (ready) {
                val freesMb = onDevice?.second?.takeIf { it > 0 }?.let { (it + 500_000) / 1_000_000 } ?: m.mb
                val at = onDevice?.first?.takeIf { it > 0 }
                val what = if (at != null) stringResource(R.string.speech_have_dated, lang, m.mb, shortDate(at)) else stringResource(R.string.speech_have, lang, m.mb)
                PopupTitle(stringResource(R.string.speech_model_title),
                    stringResource(if (pikachu) R.string.speech_ready_pikachu else R.string.speech_ready_game, what))
                JoeyRow(stringResource(R.string.speech_download_again), Modifier.initialFocus(!backFromRemove), detail = stringResource(R.string.speech_download_again_detail, m.mb)) {
                    model.speechModelDownload(m, fresh = true, onDismiss)
                }
                JoeyRow(stringResource(R.string.speech_remove), Modifier.initialFocus(backFromRemove), detail = stringResource(R.string.speech_remove_detail, freesMb)) { removing = true }
            } else {
                PopupTitle(stringResource(R.string.speech_model_title),
                    stringResource(if (pikachu) R.string.speech_not_downloaded_pikachu else R.string.speech_not_downloaded_game, lang, m.mb))
                JoeyRow(stringResource(R.string.speech_download), Modifier.initialFocus(true)) { model.speechModelDownload(m, fresh = false, onDismiss) }
            }
        } }
    }
}
