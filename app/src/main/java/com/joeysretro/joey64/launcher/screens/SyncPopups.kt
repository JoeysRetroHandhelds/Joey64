package com.joeysretro.joey64.launcher.screens

import android.content.Context
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.joeysretro.joey64.sync.DeviceSignIn
import com.joeysretro.joey64.sync.LinkSignIn
import com.joeysretro.joey64.sync.OnlineService
import com.joeysretro.joey64.sync.SaveVersion
import com.joeysretro.joey64.sync.ServerCert
import com.joeysretro.joey64.sync.SyncAsk
import com.joeysretro.joey64.sync.SyncCenter
import com.joeysretro.joey64.sync.WebDavPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    SyncCenter.spot(context)?.title(words) ?: words.get(R.string.common_off)

/** What kind of place it is, as the list of places has it. */
internal fun SyncCenter.Spot.title(words: Words) = kind?.title ?: words.get(R.string.sync_place_dav)

@Composable
private fun Problem(text: String, below: Boolean = false, fault: Boolean = true) = Text(text, style = JoeyTheme.type.note, color = if (fault) JoeyTheme.colors.error else JoeyTheme.colors.textSecondary,
    // Said by a screen reader when it comes up, wherever it is at.
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = if (below) 6.dp else 0.dp, bottom = if (below) 0.dp else 6.dp))

/** The certificate a question is about, as the server's own page can show it. */
@Composable
private fun CertLine(line: Int, cert: ServerCert) {
    val words = rememberWords()
    val until = remember(cert) { java.time.Instant.ofEpochMilli(cert.until).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "yMMM"))) }
    Text(words.get(line, cert.short, cert.name.ifEmpty { "–" }, until), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
}

/** The server in the home network has another certificate than the one that is trusted (home NAS 3). */
@Composable
private fun CertChanged(later: () -> Unit, trusted: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    val cert = remember { SyncCenter.changed(context) }
    if (cert == null) { LaunchedEffect(Unit) { later() }; return }
    JoeyDialog(onDismiss = later, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.sync_cert_changed), words.get(R.string.sync_cert_changed_text, remember { SyncCenter.dav(context)?.host.orEmpty() }))
            CertLine(R.string.sync_cert_now, cert)
            JoeyRow(words.get(R.string.sync_not_now), Modifier.initialFocus(), detail = words.get(R.string.sync_cert_stay)) { later() }
            JoeyRow(words.get(R.string.sync_cert_trust_new)) { SyncCenter.trust(context, cert); trusted() }
        }
    }
}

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
    /** What the server asks the player about first (home NAS 1 and 2), and what they agreed to, for this address only. */
    var ask by remember { mutableStateOf<WebDavPlace.Companion.Tried?>(null) }
    var plainAt by remember { mutableStateOf<String?>(null) }
    var certAt by remember { mutableStateOf(had?.let { h -> SyncCenter.trusted(context)?.let { h.address to it } }) }
    val scope = rememberCoroutineScope()
    val atPassword = remember { FocusRequester() }
    val atAddress = remember { FocusRequester() }
    val atUser = remember { FocusRequester() }
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboardUp = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    LaunchedEffect(problem) { if (problem == R.string.sync_dav_denied) runCatching { atPassword.requestFocus() } }
    fun connect() {
        if (busy) return
        val empty = if (address.removePrefix("https://").isBlank()) atAddress else if (user.isBlank()) atUser else if (password.isEmpty()) atPassword else null
        if (empty != null) { problem = R.string.sync_dav_empty; runCatching { empty.requestFocus() }; return }
        busy = true; problem = null
        // Leaving the popup ends this before anything is kept.
        scope.launch {
            val tried = withContext(Dispatchers.IO) { SyncCenter.tryDav(context, address, user, password, plainAt == address, certAt?.takeIf { it.first == address }?.second) }
            val answer = tried.answer; val at = tried.at
            if (answer == WebDavPlace.Answer.Fine && at != null) {
                withContext(Dispatchers.IO) { SyncCenter.useDav(context, at.toString(), user, password, tried.home) }
                done()
                return@launch
            }
            busy = false
            if (answer == WebDavPlace.Answer.AskPlain || answer == WebDavPlace.Answer.AskCert && tried.cert != null) { ask = tried; return@launch }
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
    ask?.let { q ->
        val host = q.at?.host.orEmpty(); val cert = q.cert
        fun go() { ask = null; if (cert != null) certAt = address to cert.sha else plainAt = address; connect() }
        JoeyDialog(onDismiss = { ask = null }, hints = listOf(Hint("A", w(R.string.hint_select)), b), width = 470.dp) {
            Column {
                if (cert != null) {
                    PopupTitle(w(R.string.sync_cert_own), w(R.string.sync_cert_own_text, host))
                    CertLine(R.string.sync_cert_line, cert)
                    JoeyRow(w(R.string.sync_go_back), Modifier.initialFocus()) { ask = null }
                    JoeyRow(w(R.string.sync_cert_trust)) { go() }
                } else {
                    PopupTitle(w(R.string.sync_plain), w(R.string.sync_plain_text, host))
                    JoeyRow(w(R.string.sync_go_back), Modifier.initialFocus(), detail = w(R.string.sync_plain_back)) { ask = null }
                    JoeyRow(w(R.string.sync_plain_go), detail = w(R.string.sync_plain_go_line)) { go() }
                }
            }
        }
        return
    }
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
                    modifier = Modifier.focusRequester(atAddress).then(if (had == null) Modifier.initialFocus() else Modifier).onFocusChanged { if (it.hasFocus) focus = "address" })
                FieldLabel(w(R.string.ra_username))
                if (busy) StaticField(user) else ControllerTextField(user, { user = it; problem = null }, placeholder = "", modifier = Modifier.focusRequester(atUser).onFocusChanged { if (it.hasFocus) focus = "user" })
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

/** Signing in on another device with a short code (places 3): the page and the code come from the service, the square opens the page. */
@Composable
private fun CodeSignIn(service: OnlineService, back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    var ask by remember { mutableStateOf<DeviceSignIn?>(null) }
    var lost by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) }
    // Most of the time goes by on the other device.
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(again) {
        lost = false
        while (true) {
            val a = withContext(Dispatchers.IO) { try { DeviceSignIn.start(service) } catch (_: java.io.IOException) { null } }
            if (a == null) { ask = null; lost = true; return@LaunchedEffect }
            ask = a
            var step = DeviceSignIn.Step.Waiting
            try { while (step == DeviceSignIn.Step.Waiting) { delay(a.wait); step = withContext(Dispatchers.IO) { a.look() } } } finally { a.stop() }
            when (step) {
                DeviceSignIn.Step.Signed -> { withContext(Dispatchers.IO) { SyncCenter.useOnline(context, service, a.signed!!) }; done(); return@LaunchedEffect }
                DeviceSignIn.Step.Refused -> { back(); return@LaunchedEffect }
                // The code's time is up: the next one takes its place.
                else -> { }
            }
        }
    }
    val narrow = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp < 400f
    JoeyDialog(onDismiss = back, hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_cancel))), width = 470.dp) {
        Column {
            PopupTitle(w(R.string.sync_code_title, service.kind.title), w(R.string.sync_code_text))
            val a = ask
            if (a == null) Problem(w(if (lost) R.string.sync_dav_lost else R.string.sync_dav_connecting), fault = false)
            else {
                val code = @Composable {
                    Column {
                        Text(w(R.string.sync_code_page), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
                        Text(a.page.removePrefix("https://").removePrefix("www.").trimEnd('/'), style = JoeyTheme.type.rowBold, color = JoeyTheme.colors.text)
                        Text(w(R.string.sync_code_code), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(top = 6.dp))
                        // Letter by letter for who has it read to them.
                        Text(a.code, style = JoeyTheme.type.roomCode, color = JoeyTheme.colors.value, modifier = Modifier.semantics { contentDescription = a.code.toList().joinToString(" ") })
                        Text(w(R.string.sync_code_waiting, a.lasts / 60), style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                val place = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp)
                if (narrow) Column(place, verticalArrangement = Arrangement.spacedBy(8.dp)) { Qr(a.page); code() }
                else Row(place, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Qr(a.page); code() }
            }
            JoeyRow(w(if (lost) R.string.sync_try_again else R.string.sync_browser), Modifier.initialFocus(), enabled = lost || a != null) {
                if (lost) again++ else a?.let { browse(context, it.page) }
            }
        }
    }
}

/** False when this device has no browser. */
private fun browse(context: Context, url: String): Boolean = try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addCategory(android.content.Intent.CATEGORY_BROWSABLE)); true }
    catch (e: android.content.ActivityNotFoundException) { com.joeysretro.joey64.JLog.i("Joey64Sync", "no browser here"); false }

/** The page as a square for a phone's camera: dark on white in every theme, or not every phone reads it. */
@Composable
private fun Qr(text: String) {
    val qr = remember(text) { com.joeysretro.joey64.launcher.components.QrCode.of(text) } ?: return
    androidx.compose.foundation.Canvas(Modifier.size(124.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(8.dp))) {
        // Whole pixels, so its lines stay sharp; four squares around it stay white.
        val one = kotlin.math.floor(size.minDimension / (qr.size + 8)); val from = kotlin.math.floor((size.minDimension - one * qr.size) / 2)
        for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr.at(x, y)) drawRect(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(from + x * one, from + y * one), androidx.compose.ui.geometry.Size(one, one))
    }
}

/** Signing in on the service's own page (places 2), which comes back to Joey64 or shows a code to paste. */
@Composable
private fun PageSignIn(service: OnlineService, back: () -> Unit, done: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    fun w(id: Int, vararg a: Any) = words.get(id, *a)
    val scope = rememberCoroutineScope()
    val link = remember { LinkSignIn(service) }
    var paste by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var lost by remember { mutableStateOf(false) }
    fun turnIn(c: String, comesBack: Boolean) {
        if (busy || c.isBlank()) return
        busy = true; lost = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { try { Result.success(link.turnIn(c, comesBack)?.also { SyncCenter.useOnline(context, service, it) }) } catch (e: java.io.IOException) { Result.failure(e) } }
            busy = false
            // One that isn't taken can't be used again.
            if (r.getOrNull() != null) done() else if (r.isSuccess) code = "" else lost = true
        }
    }
    LaunchedEffect(Unit) { LinkSignIn.came.value = null; LinkSignIn.came.collect { a -> if (a != null) { LinkSignIn.came.value = null; link.code(a)?.let { turnIn(it, comesBack = true) } } } }
    val select = Hint("A", w(R.string.hint_select))
    if (!paste) JoeyDialog(onDismiss = back, hints = listOf(select, Hint("B", w(R.string.hint_cancel))), width = 470.dp) {
        Column {
            PopupTitle(w(R.string.sync_code_title, service.kind.title), w(R.string.sync_page_text, service.kind.title))
            if (busy || lost) Problem(w(if (lost) R.string.sync_dav_lost else R.string.sync_dav_connecting), fault = false)
            JoeyRow(w(R.string.sync_browser), Modifier.initialFocus(), detail = w(R.string.sync_page_back), enabled = !busy) { lost = false; browse(context, link.page(comesBack = true).toString()) }
            JoeyRow(w(R.string.sync_page_paste), detail = w(R.string.sync_page_paste_line, PASTE_HOST), value = "›", enabled = !busy) { lost = false; paste = true }
        }
    } else {
        val page = remember { link.page(comesBack = false).toString() }
        val narrow = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp < 400f
        var typing by remember { mutableStateOf(true) }
        val field = @Composable { m: Modifier ->
            Column(m) {
                FieldLabel(w(R.string.sync_code_code))
                if (busy) StaticField(code) else ControllerTextField(code, { code = it; lost = false }, placeholder = "", modifier = Modifier.initialFocus().onFocusChanged { typing = it.hasFocus }, onSubmit = { turnIn(code, comesBack = false) }, doneWord = R.string.sync_dav_connect)
                if (busy || lost) Problem(w(if (lost) R.string.sync_dav_lost else R.string.sync_dav_connecting), fault = false)
            }
        }
        JoeyDialog(onDismiss = { paste = false }, hints = listOf(if (typing && !busy) Hint("A", w(R.string.hint_type)) else select, Hint("B", w(R.string.hint_back))), width = 470.dp, riseWithKeyboard = true) {
            Column {
                PopupTitle(w(R.string.sync_page_paste), w(R.string.sync_page_paste_line, PASTE_HOST))
                val place = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp)
                if (narrow) Column(place, verticalArrangement = Arrangement.spacedBy(8.dp)) { Qr(page); field(Modifier) }
                else Row(place, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Qr(page); field(Modifier.weight(1f)) }
                JoeyRow(w(R.string.sync_dav_connect), enabled = !busy) { turnIn(code, comesBack = false) }
                JoeyRow(w(R.string.sync_browser), enabled = !busy) { browse(context, page) }
            }
        }
    }
}
private const val PASTE_HOST = "dropbox.com"

/** An online service's own way of signing in. */
@Composable
private fun OnlineSignIn(service: OnlineService, back: () -> Unit, done: () -> Unit) = when (service.kind) {
    OnlineService.Kind.Dropbox -> PageSignIn(service, back, done)
    else -> CodeSignIn(service, back, done)
}

/** Once over the library, after the server stopped taking the sign-in (places 9). */
@Composable
fun SyncSignInPopup(close: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    var form by remember { mutableStateOf(false) }
    val host = remember { SyncCenter.spot(context)?.name.orEmpty() }
    val online = remember { SyncCenter.online(context)?.service }
    fun told() { SyncCenter.toldDenied(context); close() }
    if (form && online != null) OnlineSignIn(online, back = ::told, done = ::told)
    else if (form) DavForm(back = ::told, done = ::told)
    else JoeyDialog(onDismiss = ::told, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.sync_again_title, host), words.get(R.string.sync_again_text, host))
            JoeyRow(words.get(R.string.sync_sign_in), Modifier.initialFocus(), value = "›") { form = true }
            JoeyRow(words.get(R.string.sync_not_now)) { told() }
        }
    }
}

/** Once over the library, after the server in the home network came up with another certificate. */
@Composable
fun SyncCertPopup(close: () -> Unit) {
    val context = LocalContext.current
    CertChanged(later = { SyncCenter.toldChanged(context); close() }, trusted = close)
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
    var states by remember { mutableStateOf(SyncCenter.states(context)) }
    var mobile by remember { mutableStateOf(SyncCenter.mobile(context)) }
    val now by SyncCenter.now.collectAsState()
    val hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_back)))
    val spot = remember(step, now.turn) { SyncCenter.spot(context) }
    val services = remember { SyncCenter.services(context) }
    val denied = remember(step, now.turn) { SyncCenter.denied(context) }
    val changed = remember(step, now.turn) { !denied && SyncCenter.changed(context) != null }
    when (step) {
        "places" -> JoeyDialog(onDismiss = { if (on) { row = "other"; step = "on" } else close() }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.sync_title), w(R.string.sync_where), experimental = true)
                JoeyRow(w(R.string.sync_place_dav), Modifier.initialFocus(), value = "›", detail = w(R.string.sync_place_dav_line), detailMaxLines = 3) { step = "dav" }
                for (s in services) JoeyRow(s.kind.title, value = "›") { step = s.kind.key }
            }
        }
        "dav" -> DavForm(back = { step = if (on && denied) "on" else "places" }, done = { on = true; row = "now"; step = "on" })
        "cert" -> CertChanged(later = { SyncCenter.toldChanged(context); row = "now"; step = "on" }, trusted = { row = "now"; step = "on" })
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
                PopupTitle(w(R.string.sync_out_title, spot?.name.orEmpty()), w(if (spot?.kind != null) R.string.sync_out_text_in else R.string.sync_out_text, spot?.name.orEmpty()))
                JoeyRow(w(R.string.sync_stay), Modifier.initialFocus()) { row = "stop"; step = "on" }
                JoeyRow(w(R.string.sync_out), detail = now.unsent?.takeIf { it > 0 }?.let { words.plural(R.plurals.sync_stop_unsent, it, it) }) { SyncCenter.stop(context); close() }
            }
        }
        in services.map { it.kind.key } -> OnlineSignIn(services.first { it.kind.key == step }, back = { step = if (on && denied) "on" else "places" }, done = { on = true; row = "now"; step = "on" })
        else -> JoeyDialog(onDismiss = close, hints = hints, width = 470.dp) {
            Column {
                val last = now.lastAt.takeIf { it > 0 } ?: SyncCenter.lastAt(context)
                val lastLine = if (last > 0) w(R.string.sync_last_time, SlotDates.withTime(words, last, System.currentTimeMillis())) else null
                val left = now.unsent?.takeIf { it > 0 }
                PopupTitle(w(R.string.sync_title), listOfNotNull(spot?.title(words), spot?.account?.ifEmpty { null }).joinToString(" · ") + "\n" + w(R.string.sync_folder_line, spot?.folders.orEmpty().joinToString(" › ")), experimental = true)
                if (denied) Problem(w(R.string.sync_again_text, spot?.name.orEmpty()))
                else if (changed) Problem(w(R.string.sync_cert_changed_text, spot?.name.orEmpty()))
                else if (!now.reached && !now.busy) Problem(left?.let { words.plural(R.plurals.sync_dav_lost_unsent, it, it) } ?: w(R.string.sync_dav_lost), fault = false)
                // One row for all three, so focus stays on it when a sign-in ends under it.
                JoeyRow(w(if (denied) R.string.sync_sign_in else if (changed) R.string.sync_cert_trust_new else if (now.reached) R.string.sync_now else R.string.sync_try_again), Modifier.initialFocus(row == "now"), value = if (denied || changed) "›" else null,
                    detail = if (denied || changed) lastLine else if (now.busy) w(R.string.sync_busy) else listOfNotNull(when { !now.reached -> null; now.unsent == 0 -> w(R.string.sync_all_sent); left != null -> words.plural(R.plurals.sync_unsent, left, left); else -> null }, lastLine)
                        .joinToString(" ").ifEmpty { null }) { if (denied) step = spot?.kind?.key ?: "dav" else if (changed) step = "cert" else if (!now.busy) SyncCenter.sendAndGet(context) }
                JoeyRow(w(R.string.saves_page_states), value = w(if (states) R.string.common_on else R.string.common_off)) { states = !states; SyncCenter.setStates(context, states) }
                JoeyRow(w(R.string.sync_mobile), Modifier.initialFocus(row == "mobile"), value = w(mobileWord(mobile)) + " ›") { step = "mobile" }
                PopupDivider()
                JoeyRow(w(R.string.sync_another_place), Modifier.initialFocus(row == "other"), value = "›") { step = "places" }
                JoeyRow(w(R.string.sync_out), Modifier.initialFocus(row == "stop")) { step = "stop" }
            }
        }
    }
}
