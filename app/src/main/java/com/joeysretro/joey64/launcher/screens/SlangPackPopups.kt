package com.joeysretro.joey64.launcher.screens

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.InfoRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.landFocus
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.PackState
import com.joeysretro.joey64.video.ShaderSetup
import com.joeysretro.joey64.video.Slang
import com.joeysretro.joey64.video.SlangPack
import com.joeysretro.joey64.video.SlangPackJob
import com.joeysretro.joey64.video.SlangPackStore
import com.joeysretro.joey64.video.SlangStore
import com.joeysretro.joey64.video.VideoKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * RetroArch's shader pack in the RetroArch presets popup (shader pack mockup 2026-12-25, joey64-notes
 * docs/img/shader-pack-1225.png): the question before the download, its row, the pack's folders, a folder's presets,
 * search, and the pack's own page. The pack and its download are video/SlangPack.kt and SlangPackJob.kt.
 */

/** Where the player is in the RetroArch presets, kept while a preset's settings are open. */
@Stable
internal class SlangAt {
    sealed class View {
        data object Folders : View()
        data class Folder(val name: String) : View()
        data class Search(val from: View, val fromRow: String?) : View()
    }
    enum class Card { Ask, Stop, Pack, Licences }

    var view by mutableStateOf<View>(View.Folders)
    /** The row to land on in [view]: [GET], [PACK], a folder's name after "f:", or a preset's value after "p:" (Recent: "r:"). */
    var row: String? = null
    var query by mutableStateOf("")
    var card by mutableStateOf<Card?>(null)
    /** What [Card.Ask] and [Card.Stop] go back to: the pack's page for an update. */
    var under: Card? = null
    /** The pack page's row to land on, back from a card over it. */
    var pageRow: String? = null
    /** Goes up when the lists' source changed here. */
    var changed by mutableIntStateOf(0)

    fun reset() { view = View.Folders; row = null; query = ""; card = null; under = null; pageRow = null }

    companion object {
        const val GET = "get"
        const val PACK = "pack"
    }
}

/** Shader › Your own: the pack's folders when the lists show it, else the picked folder's list. */
@Composable
internal fun SlangPopup(ctx: PictureCtx, at: SlangAt, onPage: (PicPage?) -> Unit) {
    val context = LocalContext.current
    val store = remember { SlangStore(context) }
    val changes by SlangPackJob.changes.collectAsStateWithLifecycle()
    val pack = remember(changes, at.changed) { store.shownPack() }
    val leave: (PicPage?) -> Unit = { p -> if (p !is PicPage.SlangAdjust) at.reset(); onPage(p) }
    when (at.card) {
        SlangAt.Card.Ask -> { PackAskPopup(at); return }
        SlangAt.Card.Stop -> { PackStopPopup(at); return }
        SlangAt.Card.Licences -> if (pack != null) { PackLicencesPopup(store, pack) { at.card = SlangAt.Card.Pack }; return }
        SlangAt.Card.Pack -> if (pack != null) { PackPagePopup(store, pack, at); return }
        null -> {}
    }
    if (pack != null) key(pack.folder) { SlangPackPopup(ctx, store, pack, at, leave) } else SlangFolderPopup(ctx, store, at, leave)
}

private fun number(n: Int): String = NumberFormat.getIntegerInstance().format(n)

@Composable
internal fun presetCount(n: Int): String = pluralStringResource(R.plurals.slangpack_presets, n, number(n))

/** Bytes as the question shows them: "55 MB", "11.2 GB". */
@Composable
private fun size(bytes: Long): String =
    if (bytes >= 1_000_000_000) stringResource(R.string.texpack_gb, "%.1f".format(bytes / 1e9)) else stringResource(R.string.texpack_mb, SlangPack.mb(bytes).toInt())

/** Asks before a download, or says on its row that there is no connection. */
private fun ask(context: Context, at: SlangAt, under: SlangAt.Card?, offline: (Boolean) -> Unit) {
    if (!SlangPackJob.online(context)) { offline(true); return }
    offline(false)
    at.under = under
    // Broke off or damaged: the question was answered, so A starts it again. On mobile data it's asked again.
    val why = (SlangPackJob.state.value as? PackState.Failed)?.why
    if ((why == PackState.Why.BrokeOff || why == PackState.Why.Damaged) && !SlangPackJob.mobile(context)
        && SlangPackJob.free(context) >= SlangPack.CURRENT.room) SlangPackJob.start(context)
    else at.card = SlangAt.Card.Ask
}

@Composable
private fun why(w: PackState.Why): String = stringResource(when (w) {
    PackState.Why.Offline -> R.string.slangpack_offline
    PackState.Why.BrokeOff -> R.string.slangpack_broke_off
    PackState.Why.Damaged -> R.string.slangpack_damaged
    PackState.Why.Gone -> R.string.slangpack_gone
    PackState.Why.NoSpace -> R.string.slangpack_full
})

/** The download's row: what it gets, how far it is (A asks to stop it), or what went wrong. [update]: on the pack's page. */
@Composable
internal fun PackGetRow(at: SlangAt, modifier: Modifier, update: Boolean = false, onFocused: ((Boolean) -> Unit)? = null) {
    val context = LocalContext.current
    val state by SlangPackJob.state.collectAsStateWithLifecycle()
    var offline by remember { mutableStateOf(false) }
    val v = SlangPack.CURRENT
    val s = state
    val under = if (update) SlangAt.Card.Pack else null
    val got = (s as? PackState.Getting)?.bytes
    val failed = if (offline) PackState.Why.Offline else (s as? PackState.Failed)?.why
    val detail = when {
        got != null -> stringResource(R.string.progress_of_mb, SlangPack.mb(got).coerceAtMost(SlangPack.mb(v.zip)).toInt(), SlangPack.mb(v.zip).toInt())
        s.running -> stringResource(R.string.slangpack_checking)
        failed != null -> why(failed)
        update -> stringResource(R.string.slangpack_update_detail, dayOf(v), SlangPack.mb(v.zip).toInt())
        else -> stringResource(R.string.slangpack_get_detail, number(v.presets), SlangPack.mb(v.zip).toInt())
    }
    // One row for every state: another call for another state would be a new row, and focus would leave it.
    JoeyRow(stringResource(if (s.running) R.string.slangpack_getting else if (update) R.string.slangpack_update else R.string.slangpack_get), modifier,
        value = if (s.running) stringResource(R.string.slangpack_stop) else if (update) null else "›",
        progress = if (got != null) got.toFloat() / v.zip else (s as? PackState.Checking)?.let { it.files.toFloat() / v.files },
        detail = detail, detailWarn = !s.running && failed != null, isNew = !update && !s.running, sideways = !update, onFocused = onFocused) {
        at.row = SlangAt.GET
        if (s.running) { at.under = under; at.card = SlangAt.Card.Stop } else ask(context, at, under) { offline = it }
    }
}

/** "January 20", as the device's language writes it. */
private fun dayOf(v: SlangPack.Version): String =
    LocalDate.of(v.year, v.month, v.day).format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "MMMMd")))

/** The question before anything is downloaded (screen 2). */
@Composable
private fun PackAskPopup(at: SlangAt) {
    val context = LocalContext.current
    val v = SlangPack.CURRENT
    val free = remember { SlangPackJob.free(context) }
    val mobile = remember { SlangPackJob.mobile(context) }
    val short = v.room - free
    fun close() { at.card = at.under; at.under = null }
    JoeyDialog(onDismiss = { close() }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 460.dp) {
        Column(Modifier) {
            PopupTitle(stringResource(R.string.slangpack_ask_title), stringResource(R.string.slangpack_ask_text))
            InfoRow(stringResource(R.string.slangpack_download), size(v.zip))
            InfoRow(stringResource(R.string.slangpack_on_device), size(v.unpacked))
            InfoRow(stringResource(R.string.slangpack_room), size(v.room))
            InfoRow(stringResource(R.string.slangpack_free), size(free), valueColor = if (short > 0) JoeyTheme.colors.error else null)
            if (mobile) Text(buildAnnotatedString {
                withStyle(SpanStyle(color = JoeyTheme.colors.value, fontWeight = FontWeight.Bold)) { append(stringResource(R.string.slangpack_mobile)) }
                append(" " + stringResource(R.string.slangpack_mobile_text, SlangPack.mb(v.zip).toInt()))
            }, style = JoeyTheme.type.small, color = JoeyTheme.colors.text,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp).fillMaxWidth().background(JoeyTheme.colors.chip, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp))
            PopupNote(stringResource(R.string.slangpack_licence_line, v.noLicence, v.notCommercial))
            PopupDivider()
            JoeyRow(stringResource(R.string.slangpack_download), Modifier.initialFocus(short <= 0), enabled = short <= 0,
                detail = if (short > 0) stringResource(R.string.slangpack_no_space, SlangPack.mb(short).coerceAtLeast(1).toInt()) else null) {
                SlangPackJob.start(context); close()
            }
            JoeyRow(stringResource(R.string.slangpack_cancel), Modifier.initialFocus(short > 0)) { close() }
        }
    }
}

@Composable
private fun PackStopPopup(at: SlangAt) {
    val state by SlangPackJob.state.collectAsStateWithLifecycle()
    fun close() { at.card = at.under; at.under = null }
    // Done or failed meanwhile: nothing left to ask.
    if (!state.running) { LaunchedEffect(Unit) { close() }; return }
    JoeyDialog(onDismiss = { close() }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 460.dp) {
        Column {
            PopupTitle(stringResource(R.string.slangpack_stop_title), stringResource(R.string.slangpack_stop_text))
            JoeyRow(stringResource(R.string.slangpack_stop_keep), Modifier.initialFocus()) { close() }
            JoeyRow(stringResource(R.string.slangpack_stop)) { SlangPackJob.stop(); close() }
        }
    }
}

/** The pack itself (screen 7). */
@Composable
private fun PackPagePopup(store: SlangStore, pack: SlangPackStore.Installed, at: SlangAt) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberSlangFolderPicker(store) { at.reset(); at.changed++ }
    val job by SlangPackJob.state.collectAsStateWithLifecycle()
    val newer = pack.commit != SlangPack.CURRENT.commit
    var focus by remember { mutableStateOf<String?>(null) }
    val landOn = remember { at.pageRow ?: if (newer) "update" else "licences" }
    val hSelect = stringResource(R.string.hint_select)
    val hStop = stringResource(R.string.slangpack_hint_stop)
    JoeyDialog(onDismiss = { at.pageRow = null; at.row = SlangAt.PACK; at.card = null },
        hints = listOf(Hint("A", if (focus == "update" && job.running) hStop else hSelect), Hint("B", stringResource(R.string.hint_back))), width = 460.dp) {
        Column {
            val from = remember(pack) { LocalDate.of(pack.year, pack.month, pack.day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }
            PopupTitle(stringResource(R.string.slangpack_title), stringResource(R.string.slangpack_page_sub, from, SlangPack.mb(pack.unpacked).toInt()))
            if (newer) PackGetRow(at, Modifier.initialFocus(landOn == "update"), update = true) { focus = if (it) "update" else null; if (it) at.pageRow = "update" }
            JoeyRow(stringResource(R.string.slangpack_licences), Modifier.initialFocus(landOn == "licences" || (landOn == "update" && !newer)), value = "›",
                detail = stringResource(R.string.slangpack_licences_detail)) { at.pageRow = "licences"; at.card = SlangAt.Card.Licences }
            JoeyRow(stringResource(R.string.slangpack_own_folder), value = "›", detail = stringResource(R.string.slangpack_own_folder_detail)) { picker() }
            PopupDivider()
            JoeyRow(stringResource(R.string.slangpack_remove), detail = stringResource(R.string.slangpack_remove_detail)) {
                scope.launch {
                    if (withContext(Dispatchers.IO) { SlangPackJob.remove(context) }) { at.reset(); at.changed++ }
                    else android.widget.Toast.makeText(context, R.string.slangpack_remove_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun licenceName(key: String): String = when (key) {
    "none" -> stringResource(R.string.slangpack_lic_none)
    "Creative Commons, not for commercial use" -> stringResource(R.string.slangpack_lic_nc)
    "BSD, ISC or Apache" -> stringResource(R.string.slangpack_lic_bsd)
    "Public domain" -> stringResource(R.string.slangpack_lic_public)
    "The licence file in its folder" -> stringResource(R.string.slangpack_lic_folder)
    "Only says all rights reserved" -> stringResource(R.string.slangpack_lic_reserved)
    else -> key
}

/** The pack's licences (devtools/make-slangpack-licences.py), A opens the files under one. */
@Composable
private fun PackLicencesPopup(store: SlangStore, pack: SlangPackStore.Installed, onDone: () -> Unit) {
    val all by produceState<Map<String, List<String>>?>(null, pack) { value = withContext(Dispatchers.IO) { store.pack.licences(pack) } }
    var reading by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf<String?>(null) }
    val list = all.orEmpty()
    reading?.let { k ->
        val files = list[k].orEmpty()
        TextBoxPopup(licenceName(k), pluralStringResource(R.plurals.slangpack_files, files.size, number(files.size)), remember(files) { files.joinToString("\n") }) { last = k; reading = null }
        return
    }
    JoeyDialog(onDismiss = onDone, hints = listOf(Hint("A", stringResource(R.string.hint_open)), Hint("B", stringResource(R.string.hint_back))), width = 520.dp) {
        Column {
            PopupTitle(stringResource(R.string.slangpack_licences), stringResource(R.string.slangpack_licences_sub))
            LazyColumn(Modifier.heightIn(max = 330.dp).weight(1f, fill = false)) {
                itemsIndexed(list.keys.toList()) { i, k ->
                    JoeyRow(licenceName(k), Modifier.initialFocus(if (last != null) k == last else i == 0),
                        value = pluralStringResource(R.plurals.slangpack_files, list[k]!!.size, number(list[k]!!.size))) { reading = k }
                }
            }
        }
    }
}

private sealed class PkRow(val key: String?) {
    data class Section(val title: String) : PkRow(null)
    data class Folder(val name: String, val count: Int) : PkRow("f:$name")
    data class Preset(val value: String, val folder: String, val passes: Int, val recent: Boolean) : PkRow((if (recent) "r:" else "p:") + value)
    data object Divider : PkRow(null)
    data object Pack : PkRow(SlangAt.PACK)
}

/** The pack's folders, a folder's presets, and search (screens 4 to 6). */
@Composable
private fun SlangPackPopup(ctx: PictureCtx, store: SlangStore, pack: SlangPackStore.Installed, at: SlangAt, onPage: (PicPage?) -> Unit) {
    val presets by produceState(store.pack.known(pack), pack) { if (value == null) value = withContext(Dispatchers.IO) { store.pack.presets(pack) } }
    var version by remember { mutableIntStateOf(0) }
    val recent = remember(version) { store.recent() }
    val failures = remember(version) { store.failures() }
    val current = ctx.v[VideoKey.Shader]
    val view = at.view
    val recentLabel = stringResource(R.string.picture_recent)
    var focused by remember(view) { mutableStateOf<PkRow?>(null) }
    var previewErr by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Y in search's results: a fresh field that starts typing again.
    var edit by remember(view) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val jumpLanding = remember { FocusLanding(armed = false) }
    var jumpTo by remember(view) { mutableIntStateOf(-1) }
    fun preset(p: SlangPack.Preset) = PkRow.Preset(pack.value(p.rel), Slang.folder(p.rel), p.passes, false)
    val list: List<PkRow> = remember(view, presets, recent, if (view is SlangAt.View.Search) at.query else "") {
        val all = presets ?: return@remember emptyList()
        when (view) {
            SlangAt.View.Folders -> buildList {
                val packed = all.mapTo(HashSet()) { it.rel }
                val here = recent.filter { store.usable(it, null, packed, pack) }
                if (here.isNotEmpty()) {
                    add(PkRow.Section(recentLabel))
                    for (v in here) add(PkRow.Preset(v, Slang.folder(SlangPack.path(v)), 0, true))
                    add(PkRow.Divider)
                }
                val byTop = all.groupBy { SlangPack.top(it.rel) }
                for ((name, inside) in byTop) if (name.isNotEmpty()) add(PkRow.Folder(name, inside.size))
                for (p in byTop[""].orEmpty()) add(preset(p))
                add(PkRow.Divider)
                add(PkRow.Pack)
            }
            is SlangAt.View.Folder -> buildList {
                var last = view.name
                for (p in all) if (SlangPack.top(p.rel) == view.name) {
                    val f = Slang.folder(p.rel)
                    if (f != last) { add(PkRow.Section(f.removePrefix(view.name + "/"))); last = f }
                    add(preset(p))
                }
            }
            is SlangAt.View.Search -> SlangPack.search(all, at.query).map { preset(it) }
        }
    }
    val rel = pack.relOf(current)
    // Opens on the row it was left from, else the folder or preset in use, else the last one used.
    val start = remember(view, list.isEmpty()) {
        fun find(k: String?) = if (k == null) -1 else list.indexOfFirst { it.key == k }
        val used = (listOfNotNull(rel) + recent.mapNotNull { pack.relOf(it) })
        sequence {
            yield(find(at.row))
            if (view == SlangAt.View.Folders) for (u in used) { yield(find("f:" + SlangPack.top(u))); yield(find("p:" + pack.value(u))) }
            else for (u in used) yield(find("p:" + pack.value(u)))
        }.firstOrNull { it >= 0 } ?: list.indexOfFirst { it.key != null }
    }
    val sections = remember(list) { list.indices.filter { i -> list[i] is PkRow.Preset && (i == 0 || list[i - 1] is PkRow.Section) } }
    val f = focused
    val fv = (f as? PkRow.Preset)?.value
    val err = fv?.let { v -> failures[v] ?: previewErr?.takeIf { it.first == v }?.second }
    fun back() {
        when (val v = at.view) {
            SlangAt.View.Folders -> onPage(PicPage.Shader)
            is SlangAt.View.Folder -> { at.row = "f:" + v.name; at.view = SlangAt.View.Folders }
            is SlangAt.View.Search -> { at.row = v.fromRow; at.query = ""; at.view = v.from }
        }
    }
    val searching = view is SlangAt.View.Search
    val hOpen = stringResource(R.string.hint_open)
    val hUse = stringResource(R.string.hint_use)
    val hAdjust = stringResource(R.string.hint_adjust)
    val hSearch = stringResource(R.string.hint_search)
    val hType = stringResource(R.string.hint_type)
    val hResults = stringResource(R.string.hint_results)
    val hFolders = stringResource(R.string.slangpack_hint_folders)
    val hUpDown = stringResource(R.string.hint_folder_up_down)
    val hClose = stringResource(R.string.hint_close)
    val hBack = stringResource(R.string.hint_back)
    val listState = key(view, list.isEmpty()) { rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0)) }
    fun jump(dir: Int) {
        val here = list.indexOf(focused).takeIf { it >= 0 } ?: start
        val target = (if (dir > 0) sections.firstOrNull { it > here }
            else sections.lastOrNull { it < (sections.lastOrNull { s -> s <= here } ?: here) }) ?: return
        jumpTo = target
        jumpLanding.arm()
        scope.launch { listState.scrollToItem((target - 1).coerceAtLeast(0)) }
    }
    JoeyDialog(onDismiss = { back() }, width = 760.dp, atTop = searching,
        hints = buildList {
            if (searching && fv == null) { add(Hint("A", hType)); if (list.isNotEmpty()) add(Hint("▼", hResults)) }
            else add(Hint("A", if (fv != null) hUse else hOpen))
            if (fv != null) add(Hint("X", hAdjust))
            if (!searching) add(Hint("Y", hSearch, search = true)) else if (fv != null) add(Hint("Y", hType, search = true))
            if (view is SlangAt.View.Folder && sections.size > 1) add(Hint("L1/R1", hUpDown))
            add(Hint("B", when (view) { SlangAt.View.Folders -> hClose; is SlangAt.View.Folder -> hFolders; else -> hBack }))
        },
        onPadButton = { code ->
            when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> if (fv != null) scope.launch {
                    val key = f.key
                    val e = useSlang(store, ctx, fv)
                    version++
                    if (e == null) { at.row = key; onPage(PicPage.SlangAdjust(fv)) } else previewErr = fv to e
                }
                KeyEvent.KEYCODE_BUTTON_Y -> if (searching) { if (fv != null) { at.row = null; focused = null; edit++ } }
                    else { val from = f?.key; at.row = null; at.query = ""; at.view = SlangAt.View.Search(view, from) }
                KeyEvent.KEYCODE_BUTTON_L1 -> if (view is SlangAt.View.Folder) jump(-1)
                KeyEvent.KEYCODE_BUTTON_R1 -> if (view is SlangAt.View.Folder) jump(1)
            }
        }) {
        key(view) { Column {
            // Another list in the same card: its own landing.
            val landing = LocalFocusLanding.current
            LaunchedEffect(Unit) { landing?.arm() }
            val field = remember { FocusRequester() }
            val firstResult = remember { FocusRequester() }
            PopupTitle(when (view) {
                SlangAt.View.Folders -> stringResource(R.string.slang_title)
                is SlangAt.View.Folder -> view.name
                is SlangAt.View.Search -> stringResource(R.string.slangpack_search)
            }, stringResource(R.string.slangpack_sub, ctx.whoName()))
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (searching) {
                        // Back from a preset's settings: its row, not the keyboard.
                        val typing = remember(edit) { at.row == null }
                        key(edit) {
                            ControllerTextField(at.query, { at.query = it; at.row = null }, stringResource(R.string.slangpack_search_field),
                                Modifier.focusRequester(field).onFocusChanged { if (it.hasFocus) focused = null }
                                    .focusProperties { if (list.isNotEmpty()) down = firstResult }
                                    .padding(horizontal = JoeyTheme.spacing.rowPadH),
                                startTyping = typing,
                                onDone = { list.isNotEmpty() && runCatching { firstResult.requestFocus() }.isSuccess })
                        }
                        if (at.query.isNotBlank()) Text(if (list.isEmpty()) stringResource(R.string.slangpack_search_none) else presetCount(list.size),
                            style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim,
                            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH + 4.dp).padding(top = 8.dp, bottom = 2.dp))
                        LaunchedEffect(at.query) { if (at.row == null) listState.scrollToItem(0) }
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp), state = listState) {
                        itemsIndexed(list) { i, r ->
                            val first = searching && i == 0
                            val m = Modifier.landFocus(jumpLanding, enabled = i == jumpTo)
                                .then(if (i == start && (!searching || at.row != null)) Modifier.initialFocus() else Modifier)
                                .then(if (first) Modifier.focusRequester(firstResult).focusProperties { up = field } else Modifier)
                            when (r) {
                                is PkRow.Section -> SectionLabel(r.title)
                                PkRow.Divider -> PopupDivider()
                                is PkRow.Folder -> JoeyRow(r.name, m, value = number(r.count), sideways = true, onFocused = { if (it) focused = r }) {
                                    at.row = null; at.view = SlangAt.View.Folder(r.name)
                                }
                                PkRow.Pack -> JoeyRow(stringResource(R.string.slangpack_title), m, value = "›", sideways = true, onFocused = { if (it) focused = r }) {
                                    at.pageRow = null; at.card = SlangAt.Card.Pack
                                }
                                is PkRow.Preset -> {
                                    val failed = r.value in failures
                                    val on = r.value == current && !failed
                                    JoeyRow(Slang.name(r.value), m,
                                        value = when { on || r.recent -> null; searching -> r.folder.ifEmpty { null }; r.passes > 0 -> passes(r.passes); else -> null },
                                        detail = if (failed) stringResource(R.string.picture_didnt_load) else if (r.recent) r.folder.ifEmpty { null } else null, detailWarn = failed,
                                        trailing = if (on) { _ -> PickerTick() } else null, sideways = true,
                                        onFocused = { if (it) focused = r }) {
                                        scope.launch {
                                            val e = useSlang(store, ctx, r.value)
                                            version++
                                            if (e != null) previewErr = r.value to e
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                // On a folder: the preset in use.
                val shown = if (fv != null) fv.takeIf { err == null } else current.takeIf { Slang.isSlang(it) && it !in failures }
                val spec = if (shown == null) PreviewSpec(ShaderSetup(emptyList())) else PreviewSpec(ShaderSetup(emptyList(), slang = shown,
                    slangParams = if (shown == current) Slang.paramsOf(ctx.v[VideoKey.SlangParams]) else emptyMap()), browsing = shown != current)
                PicturePreview(spec, ctx.store, shown?.let { Slang.name(it) } ?: stringResource(R.string.slang_shown_with_none), 300.dp,
                    Modifier.padding(top = 4.dp), stock = "slang", onSlangError = { v, e -> previewErr = v to e })
            }
            if (err != null) Text(err, style = JoeyTheme.type.small, color = JoeyTheme.colors.error, maxLines = 3,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp)
                    .background(JoeyTheme.colors.surface, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 5.dp))
            Spacer(Modifier.height(6.dp))
            when {
                f is PkRow.Preset && err != null -> DescriptionLine(Slang.name(f.value), Slang.plainError(rememberWords(), err))
                f is PkRow.Preset -> DescriptionLine(Slang.name(f.value), when {
                    (searching || f.recent) && f.folder.isNotEmpty() -> stringResource(R.string.slang_uses_it_from, f.folder)
                    f.passes > 0 -> stringResource(R.string.slangpack_uses_it, passes(f.passes))
                    else -> stringResource(R.string.slang_uses_it)
                })
                f is PkRow.Folder -> DescriptionLine(f.name, pluralStringResource(R.plurals.slangpack_folder_text, f.count, number(f.count)))
                f == PkRow.Pack -> DescriptionLine(stringResource(R.string.slangpack_title), stringResource(R.string.slangpack_page_text))
                searching -> DescriptionLine(stringResource(R.string.slangpack_search), stringResource(R.string.slangpack_search_text))
            }
        } }
    }
}

@Composable
private fun passes(n: Int): String = pluralStringResource(R.plurals.slangpack_passes, n, n)
