package com.joeysretro.joey64.launcher.screens

import android.content.Context
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.ingame.SlotDates
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.sync.SaveVersion
import com.joeysretro.joey64.sync.SyncAsk
import com.joeysretro.joey64.sync.SyncCenter

private fun decoded(b: ByteArray?): ImageBitmap? = b?.let { GameStates.decodePicture(it)?.asImageBitmap() }

/** One choice: the save's picture beside its words, or the words alone when it has none. */
@Composable
private fun SaveRow(label: String, detail: String?, picture: ImageBitmap?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // A third of the card on a narrow screen, so the words keep their room.
    val screen = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current
    JoeyRow(label, modifier, detail = detail, detailMaxLines = 5, wrapLabel = true, leading = if (picture == null) null else ({
        Image(picture, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(if (screen.widthDp < 400f) 76.dp else if (screen.singleColumnSettings) 100.dp else 140.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(5.dp)))
    }), onClick = onClick)
}

/** Save sync's questions before a game starts (shared-saves drawing, sheets 1, 2 and 4). B goes back to the library. */
@Composable
fun SyncQuestionPopup(game: String, ask: SyncAsk, answer: (SyncAsk.Answer) -> Unit) {
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    val name = com.joeysretro.joey64.launcher.library.LibraryArrange.untagged(com.joeysretro.joey64.launcher.components.gameName(game))
    val now = System.currentTimeMillis()
    val own = remember(ask) { decoded(ask.picture) }
    val a = w(if (ask is SyncAsk.Two) R.string.hint_play else R.string.hint_select)
    JoeyDialog(onDismiss = { answer(SyncAsk.Answer.Back) }, hints = listOf(Hint("A", a), Hint("B", w(R.string.sync_back_to_library))), tapOutsideCloses = false, width = 520.dp) {
        Column {
            fun at(v: SaveVersion?) = v?.let { SlotDates.withTime(words, it.at, now) }
            when (ask) {
                is SyncAsk.Two -> {
                    val other = remember(ask) { decoded(ask.otherPicture) }
                    PopupTitle(w(R.string.sync_two_title), w(R.string.sync_two_text, name))
                    SaveRow(w(R.string.sync_this_device), at(ask.own), own, Modifier.initialFocus()) { answer(SyncAsk.Answer.Own) }
                    SaveRow(ask.other.device?.ifEmpty { null } ?: w(R.string.sync_another_device), at(ask.other), other) { answer(SyncAsk.Answer.Other) }
                    Text(w(if (own != null || other != null) R.string.sync_two_note else R.string.sync_two_note_plain), style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 6.dp))
                }
                is SyncAsk.Coming -> {
                    var waiting by remember { mutableStateOf(false) }
                    PopupTitle(w(R.string.sync_coming_title), w(R.string.sync_coming_text, ask.other.device?.ifEmpty { null } ?: w(R.string.sync_another_device), name, SlotDates.inText(words, ask.other.at, now)))
                    JoeyRow(w(R.string.sync_wait), Modifier.initialFocus(), value = if (waiting) w(R.string.sync_waiting) else null, detail = w(R.string.sync_wait_line)) { waiting = true }
                    val later = w(R.string.sync_play_anyway_later)
                    SaveRow(w(R.string.sync_play_anyway), ask.own?.let { w(R.string.sync_play_anyway_line, SlotDates.inText(words, it.at, now)) + " " + later } ?: later, own) { answer(SyncAsk.Answer.Own) }
                }
                is SyncAsk.Unread -> {
                    PopupTitle(w(R.string.sync_unread_title), w(if (ask.own != null) R.string.sync_unread_text else R.string.sync_unread_text_none))
                    JoeyRow(w(R.string.sync_try_again), Modifier.initialFocus()) { answer(SyncAsk.Answer.Again) }
                    SaveRow(w(if (ask.own != null) R.string.sync_play_own else R.string.sync_play_anyway), at(ask.own), own) { answer(SyncAsk.Answer.Own) }
                }
            }
        }
    }
}

/** Settings › Saves › Save sync's value. */
internal fun syncValue(context: Context, words: Words): String = words.get(if (SyncCenter.on(context)) R.string.sync_place_folder else R.string.common_off)

/** Where the saves are, as the player knows it: "Internal storage › Sync › Joey64". */
private fun folderPath(context: Context, tree: String): String = try { FolderNames.of(context, android.net.Uri.parse(tree)).let { n -> (listOf(n.place) + n.folders).filter { it.isNotEmpty() } }
    .let { if (it.last().equals("Joey64", ignoreCase = true)) it else it + "Joey64" }.joinToString(" › ") } catch (e: Exception) { "Joey64" }

/** Settings › Saves › Save sync (shared-saves drawing, places 2, 6, 7 and 8): the places, or the one that is set up. Only built ones are listed. */
@Composable
fun SyncFlow(close: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    var on by remember { mutableStateOf(SyncCenter.on(context)) }
    var step by remember { mutableStateOf(if (on) "on" else "places") }
    var row by remember { mutableStateOf("now") }
    var states by remember { mutableStateOf(SyncCenter.states(context)) }
    var refused by remember { mutableStateOf(false) }
    val now by SyncCenter.now.collectAsState()
    val hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_back)))
    val pick = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree ?: return@rememberFilePicker
        if (SyncCenter.useFolder(context, tree.toString())) { on = true; refused = false; row = "now"; step = "on" } else refused = true
    }
    when (step) {
        "places" -> JoeyDialog(onDismiss = { if (on) step = "on" else close() }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.sync_title), w(R.string.sync_where))
                JoeyRow(w(R.string.sync_place_folder), Modifier.initialFocus(), value = "›", detail = w(R.string.sync_place_folder_line), detailMaxLines = 3) { pick.launch(null) }
                if (refused) Text(w(R.string.sync_is_data_folder), style = JoeyTheme.type.note, color = JoeyTheme.colors.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 6.dp))
            }
        }
        "stop" -> JoeyDialog(onDismiss = { row = "stop"; step = "on" }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.sync_stop_title), w(R.string.sync_stop_text))
                JoeyRow(w(R.string.sync_keep_on), Modifier.initialFocus()) { row = "stop"; step = "on" }
                JoeyRow(w(R.string.sync_stop), detail = now.unsent?.takeIf { it > 0 }?.let { words.plural(R.plurals.sync_stop_unsent, it, it) }) { SyncCenter.stop(context); close() }
            }
        }
        else -> JoeyDialog(onDismiss = close, hints = hints, width = 470.dp) {
            Column {
                val last = now.lastAt.takeIf { it > 0 } ?: SyncCenter.lastAt(context)
                val lastLine = if (last > 0) w(R.string.sync_last_time, SlotDates.withTime(words, last, System.currentTimeMillis())) else null
                PopupTitle(w(R.string.sync_title), w(R.string.sync_place_folder) + "\n" + w(R.string.sync_folder_line, folderPath(context, SyncCenter.folder(context).orEmpty())))
                if (!now.reached && !now.busy) Text(now.unsent?.takeIf { it > 0 }?.let { words.plural(R.plurals.sync_folder_lost_unsent, it, it) } ?: w(R.string.sync_folder_lost),
                    style = JoeyTheme.type.note, color = JoeyTheme.colors.error, modifier = Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
                JoeyRow(w(if (now.reached) R.string.sync_now else R.string.sync_try_again), Modifier.initialFocus(row == "now"),
                    detail = if (now.busy) w(R.string.sync_busy) else listOfNotNull(when { !now.reached -> null; now.unsent == 0 -> w(R.string.sync_all_sent); now.unsent != null -> words.plural(R.plurals.sync_unsent, now.unsent!!, now.unsent!!); else -> null }, lastLine)
                        .joinToString(" ").ifEmpty { null }) { if (!now.busy) SyncCenter.sendAndGet(context) }
                JoeyRow(w(R.string.saves_page_states), value = w(if (states) R.string.common_on else R.string.common_off)) { states = !states; SyncCenter.setStates(context, states) }
                PopupDivider()
                JoeyRow(w(R.string.sync_another_place), value = "›") { row = "now"; step = "places" }
                JoeyRow(w(R.string.sync_stop), Modifier.initialFocus(row == "stop")) { step = "stop" }
            }
        }
    }
}
