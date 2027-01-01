package com.joeysretro.joey64.launcher.screens

import android.content.Context
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.ControllerTextField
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
import com.joeysretro.joey64.sync.WebDavPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
internal fun syncValue(context: Context, words: Words): String =
    words.get(if (!SyncCenter.on(context)) R.string.common_off else if (SyncCenter.dav(context) != null) R.string.sync_place_dav else R.string.sync_place_folder)

/** Where the saves are, as the player knows it: "Internal storage › Sync › Joey64". */
private fun folderPath(context: Context, tree: String): String = try { FolderNames.of(context, android.net.Uri.parse(tree)).let { n -> (listOf(n.place) + n.folders).filter { it.isNotEmpty() } }
    .let { if (it.last().equals("Joey64", ignoreCase = true)) it else it + "Joey64" }.joinToString(" › ") } catch (e: Exception) { "Joey64" }

@Composable
private fun Problem(text: String, below: Boolean = false) = Text(text, style = JoeyTheme.type.note, color = JoeyTheme.colors.error,
    modifier = Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = if (below) 6.dp else 0.dp, bottom = if (below) 0.dp else 6.dp))

/** WebDAV's address and sign-in (places 5). The sign-in is tried with a file of Joey64's own before it is kept. */
@Composable
private fun DavForm(back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    val had = remember { SyncCenter.dav(context) }
    var address by remember { mutableStateOf(had?.address ?: "https://") }
    var user by remember { mutableStateOf(had?.user.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf("address") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val atPassword = remember { FocusRequester() }
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboardUp = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    LaunchedEffect(problem) { if (problem == R.string.sync_dav_denied) runCatching { atPassword.requestFocus() } }
    fun connect() {
        if (busy || address.removePrefix("https://").isBlank() || user.isBlank() || password.isEmpty()) return
        busy = true; problem = null
        // Leaving the popup ends this before anything is kept.
        scope.launch {
            val (answer, at) = withContext(Dispatchers.IO) { SyncCenter.tryDav(context, address, user, password) }
            if (answer == WebDavPlace.Answer.Fine && at != null) {
                withContext(Dispatchers.IO) { SyncCenter.useDav(context, at.toString(), user, password) }
                done()
                return@launch
            }
            busy = false
            if (answer == WebDavPlace.Answer.Denied) password = ""
            problem = when (answer) {
                WebDavPlace.Answer.NoAddress -> R.string.sync_dav_no_address
                WebDavPlace.Answer.NotSecure -> R.string.sync_dav_not_secure
                WebDavPlace.Answer.Untrusted -> R.string.sync_dav_untrusted
                WebDavPlace.Answer.NotThere -> R.string.sync_dav_not_there
                WebDavPlace.Answer.Denied -> R.string.sync_dav_denied
                WebDavPlace.Answer.CantWrite -> R.string.sync_dav_cant_write
                else -> R.string.sync_dav_unreachable
            }
        }
    }
    val b = Hint("B", w(R.string.hint_back))
    JoeyDialog(onDismiss = back, width = 470.dp, riseWithKeyboard = true, hints = when {
        busy -> listOf(b)
        keyboardUp -> listOf(Hint("⏎", w(if (focus == "password") R.string.sync_dav_connect else R.string.hint_next)), b)
        focus == "connect" -> listOf(Hint("A", w(R.string.hint_select)), b)
        focus == "password" -> listOf(Hint("A", w(R.string.hint_type)), Hint("Y", w(if (shown) R.string.hint_hide_password else R.string.hint_show_password)), b)
        else -> listOf(Hint("A", w(R.string.hint_type)), b)
    }, onPadButton = { k -> if (k == android.view.KeyEvent.KEYCODE_BUTTON_Y && focus == "password" && !busy && !keyboardUp) shown = !shown }) {
        Column {
            PopupTitle(w(R.string.sync_place_dav), w(R.string.sync_dav_text))
            Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
                FieldLabel(w(R.string.sync_dav_address))
                if (busy) StaticField(address) else ControllerTextField(address, { address = it; problem = null }, placeholder = "",
                    modifier = (if (had == null) Modifier.initialFocus() else Modifier).onFocusChanged { if (it.hasFocus) focus = "address" })
                FieldLabel(w(R.string.ra_username))
                if (busy) StaticField(user) else ControllerTextField(user, { user = it; problem = null }, placeholder = "", modifier = Modifier.onFocusChanged { if (it.hasFocus) focus = "user" })
                FieldLabel(w(R.string.sync_dav_password))
                if (busy) StaticField("•".repeat(password.length)) else ControllerTextField(password, { password = it; problem = null }, placeholder = "", isPassword = true,
                    showPassword = shown, onToggleShow = { shown = !shown }, onSubmit = ::connect, doneWord = R.string.sync_dav_connect,
                    modifier = Modifier.focusRequester(atPassword).then(if (had != null) Modifier.initialFocus() else Modifier).onFocusChanged { if (it.hasFocus) focus = "password" })
            }
            problem?.let { Problem(w(it), below = true) }
            JoeyRow(w(if (busy) R.string.sync_dav_connecting else R.string.sync_dav_connect), Modifier.padding(top = 8.dp), onFocused = { if (it) focus = "connect" }) { connect() }
        }
    }
}

/** Once over the library, after the server stopped taking the sign-in (places 9). */
@Composable
fun SyncSignInPopup(close: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    var form by remember { mutableStateOf(false) }
    val host = remember { SyncCenter.dav(context)?.host.orEmpty() }
    fun told() { SyncCenter.toldDenied(context); close() }
    if (form) DavForm(back = ::told, done = ::told)
    else JoeyDialog(onDismiss = ::told, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.sync_again_title, host), words.get(R.string.sync_again_text, host))
            JoeyRow(words.get(R.string.sync_sign_in), Modifier.initialFocus(), value = "›") { form = true }
            JoeyRow(words.get(R.string.sync_not_now)) { told() }
        }
    }
}

private fun mobileWord(m: SyncCenter.Mobile) = when (m) {
    SyncCenter.Mobile.All -> R.string.sync_mobile_all
    SyncCenter.Mobile.Saves -> R.string.sync_mobile_saves
    SyncCenter.Mobile.None -> R.string.sync_mobile_none
}

/** Settings › Saves › Save sync (shared-saves drawing, places 2, 5, 6, 7 and 8): the places, or the one that is set up. Only built ones are listed. */
@Composable
fun SyncFlow(close: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    var on by remember { mutableStateOf(SyncCenter.on(context)) }
    var step by remember { mutableStateOf(if (on) "on" else "places") }
    var row by remember { mutableStateOf("now") }
    var place by remember { mutableStateOf("dav") }
    var states by remember { mutableStateOf(SyncCenter.states(context)) }
    var mobile by remember { mutableStateOf(SyncCenter.mobile(context)) }
    var refused by remember { mutableStateOf(false) }
    val now by SyncCenter.now.collectAsState()
    val hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_back)))
    val dav = remember(step, now.turn) { SyncCenter.dav(context) }
    val denied = remember(step, now.turn) { SyncCenter.denied(context) }
    val pick = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree ?: return@rememberFilePicker
        if (SyncCenter.useFolder(context, tree.toString())) { on = true; refused = false; row = "now"; step = "on" } else refused = true
    }
    when (step) {
        "places" -> JoeyDialog(onDismiss = { if (on) { row = "other"; step = "on" } else close() }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.sync_title), w(R.string.sync_where))
                JoeyRow(w(R.string.sync_place_dav), Modifier.initialFocus(place == "dav"), value = "›", detail = w(R.string.sync_place_dav_line), detailMaxLines = 3) { place = "dav"; refused = false; step = "dav" }
                JoeyRow(w(R.string.sync_place_folder), Modifier.initialFocus(place == "folder"), value = "›", detail = w(R.string.sync_place_folder_line), detailMaxLines = 3) { place = "folder"; pick.launch(null) }
                if (refused) Problem(w(R.string.sync_is_data_folder), below = true)
            }
        }
        "dav" -> DavForm(back = { step = if (on && denied) "on" else "places" }, done = { on = true; row = "now"; step = "on" })
        "mobile" -> JoeyDialog(onDismiss = { row = "mobile"; step = "on" }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.sync_mobile), w(R.string.sync_mobile_text))
                for (m in SyncCenter.Mobile.entries) JoeyRow(w(mobileWord(m)), Modifier.initialFocus(m == mobile), value = if (m == mobile) "✓" else null) {
                    SyncCenter.setMobile(context, m); mobile = m; row = "mobile"; step = "on"
                }
            }
        }
        "stop" -> JoeyDialog(onDismiss = { row = "stop"; step = "on" }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(if (dav != null) w(R.string.sync_out_title, dav.host) else w(R.string.sync_stop_title), if (dav != null) w(R.string.sync_out_text, dav.host) else w(R.string.sync_stop_text))
                JoeyRow(w(if (dav != null) R.string.sync_stay else R.string.sync_keep_on), Modifier.initialFocus()) { row = "stop"; step = "on" }
                JoeyRow(w(if (dav != null) R.string.sync_out else R.string.sync_stop), detail = now.unsent?.takeIf { it > 0 }?.let { words.plural(R.plurals.sync_stop_unsent, it, it) }) { SyncCenter.stop(context); close() }
            }
        }
        else -> JoeyDialog(onDismiss = close, hints = hints, width = 470.dp) {
            Column {
                val last = now.lastAt.takeIf { it > 0 } ?: SyncCenter.lastAt(context)
                val lastLine = if (last > 0) w(R.string.sync_last_time, SlotDates.withTime(words, last, System.currentTimeMillis())) else null
                val left = now.unsent?.takeIf { it > 0 }
                PopupTitle(w(R.string.sync_title), if (dav != null) w(R.string.sync_place_dav) + " · ${dav.user}@${dav.host}\n" + w(R.string.sync_folder_line, dav.folders.joinToString(" › "))
                    else w(R.string.sync_place_folder) + "\n" + w(R.string.sync_folder_line, folderPath(context, SyncCenter.folder(context).orEmpty())))
                if (denied) Problem(w(R.string.sync_again_text, dav?.host.orEmpty()))
                else if (!now.reached && !now.busy) Problem(
                    if (dav != null) left?.let { words.plural(R.plurals.sync_dav_lost_unsent, it, it) } ?: w(R.string.sync_dav_lost)
                    else left?.let { words.plural(R.plurals.sync_folder_lost_unsent, it, it) } ?: w(R.string.sync_folder_lost))
                if (denied) JoeyRow(w(R.string.sync_sign_in), Modifier.initialFocus(row == "now"), value = "›", detail = lastLine) { step = "dav" }
                else JoeyRow(w(if (now.reached) R.string.sync_now else R.string.sync_try_again), Modifier.initialFocus(row == "now"),
                    detail = if (now.busy) w(R.string.sync_busy) else listOfNotNull(when { !now.reached -> null; now.unsent == 0 -> w(R.string.sync_all_sent); left != null -> words.plural(R.plurals.sync_unsent, left, left); else -> null }, lastLine)
                        .joinToString(" ").ifEmpty { null }) { if (!now.busy) SyncCenter.sendAndGet(context) }
                JoeyRow(w(R.string.saves_page_states), value = w(if (states) R.string.common_on else R.string.common_off)) { states = !states; SyncCenter.setStates(context, states) }
                if (dav != null) JoeyRow(w(R.string.sync_mobile), Modifier.initialFocus(row == "mobile"), value = w(mobileWord(mobile)) + " ›") { step = "mobile" }
                PopupDivider()
                JoeyRow(w(R.string.sync_another_place), Modifier.initialFocus(row == "other"), value = "›") { place = if (dav != null) "dav" else "folder"; step = "places" }
                JoeyRow(w(if (dav != null) R.string.sync_out else R.string.sync_stop), Modifier.initialFocus(row == "stop")) { step = "stop" }
            }
        }
    }
}
