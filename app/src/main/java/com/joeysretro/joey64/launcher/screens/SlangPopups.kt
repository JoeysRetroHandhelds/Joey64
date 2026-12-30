package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.landFocus
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import android.net.Uri
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.NumberPad
import com.joeysretro.joey64.launcher.components.NumberRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.ShaderSetup
import com.joeysretro.joey64.video.Slang
import com.joeysretro.joey64.video.SlangPack
import com.joeysretro.joey64.video.SlangPackJob
import com.joeysretro.joey64.video.SlangStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.video.VideoKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Your own RetroArch preset (mockup 2026-11-08, scratchpad build_libra_mock.py):
 * the RetroArch presets list (screens 1 and 5: the picked folder's .slangp presets by subfolder, Recent at the
 * top, Pick a folder at the end, a preview drawn by librashader, and why one didn't load) and its settings
 * (screen 3). The copy and the parsing are video/Slang.kt.
 */

private sealed class SlRow {
    data class Section(val title: String) : SlRow()
    data class Preset(val value: String, val folder: String, val recent: Boolean) : SlRow()
    data object Divider : SlRow()
    /** RetroArch's shader pack: get it, or back to it. */
    data object Get : SlRow()
    data object Pick : SlRow()
}

private fun rows(store: SlangStore, index: List<String>?, recent: List<String>, recentLabel: String): List<SlRow> = buildList {
    val f = store.folder()
    val files = index?.toSet()
    // With no folder too: a preset from a pack that was removed still works from Joey64's copy.
    val here = recent.filter { store.usable(it, files, emptySet(), null) }
    if (here.isNotEmpty()) {
        add(SlRow.Section(recentLabel))
        for (v in here) add(SlRow.Preset(v, Slang.folder(SlangPack.path(v)), true))
        add(SlRow.Divider)
    }
    if (f != null && index != null) {
        var last: String? = null
        for (rel in index) {
            val folder = Slang.folder(rel)
            if (folder != last) { add(SlRow.Section(folder.ifEmpty { f.name })); last = folder }
            add(SlRow.Preset(store.value(rel), folder, false))
        }
        if (index.isNotEmpty()) add(SlRow.Divider)
    }
    add(SlRow.Get)
    add(SlRow.Pick)
}

/** Android's folder picker for a folder of presets of the player's own; [onPicked] once it's the one in use. */
@Composable
internal fun rememberSlangFolderPicker(store: SlangStore, onPicked: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val old = store.folder()?.uri
                if (!store.setFolder(uri)) {
                    android.widget.Toast.makeText(context, R.string.datafolder_failed_title, android.widget.Toast.LENGTH_SHORT).show()
                    return@launch
                }
                onPicked()
                // The folder before gives its read grant back unless another setting still uses it (Android caps them).
                if (old != null && old != uri.toString()) scope.launch(Dispatchers.IO) {
                    com.joeysretro.joey64.launcher.storage.RomFolders.releaseIfUnused(context.applicationContext, old)
                }
            }
        }
    }
    return { picker.launch(pickerStart(store.folder()?.uri)) }
}

/** Uses [value] (copying it in first, off the main thread); null when done, else why not. */
internal suspend fun useSlang(store: SlangStore, ctx: PictureCtx, value: String): String? {
    val err = withContext(Dispatchers.IO) { store.import(value) }
    if (err != null) return err
    store.used(value)
    if (ctx.v[VideoKey.Shader] != value) ctx.set(mapOf(VideoKey.Shader to value, VideoKey.SlangParams to ""))
    return null
}

/** The list of a picked folder, or what to choose when there is neither a folder nor RetroArch's pack. */
@Composable
internal fun SlangFolderPopup(ctx: PictureCtx, store: SlangStore, at: SlangAt, onPage: (PicPage?) -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var folder by remember { mutableStateOf(store.folder()) }
    @Suppress("UNUSED_EXPRESSION") version
    val index by produceState(store.index(), folder, version) {
        // produceState keeps its value when the keys change: start from the store's index again, so a new folder
        // (setFolder dropped the index) is read instead of the old folder's list staying (code audit 3, M27).
        value = store.index()
        if (folder != null && value == null) value = withContext(Dispatchers.IO) { store.scan() }
    }
    val recent = remember(version) { store.recent() }
    val failures = remember(version) { store.failures() }
    val recentLabel = stringResource(R.string.picture_recent)
    val list = remember(index, recent, folder, recentLabel) { rows(store, index, recent, recentLabel) }
    val current = ctx.v[VideoKey.Shader]
    var focused by remember { mutableStateOf<SlRow?>(null) }
    var previewErr by remember { mutableStateOf<Pair<String, String>?>(null) }
    val scope = rememberCoroutineScope()
    val picker = rememberSlangFolderPicker(store) { folder = store.folder(); version++ }
    val packJob by SlangPackJob.state.collectAsStateWithLifecycle()
    val hasPack = remember { store.pack.installed() }
    val state = rememberLazyListState()
    // L1 / R1's jump: the row takes focus itself once the list has composed it (FocusLanding, no frame wait).
    val jumpLanding = remember { com.joeysretro.joey64.launcher.components.FocusLanding(armed = false) }
    var jumpTo by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    // Opens in the folder of the preset in use, else of the last one picked (2026-12-05, a player's "Remember
    // Last Used Shader Directory": "Always open"), on its row there rather than its Recent copy at the top, so the
    // other presets of that folder are a press away; Recent stays above.
    fun rowOf(v: String?, inRecent: Boolean) =
        if (v == null) -1 else list.indexOfFirst { it is SlRow.Preset && it.recent == inRecent && it.value == v }
    val start = list.indexOf(SlRow.Get).takeIf { at.row == SlangAt.GET } ?: rowOf(current, false).takeIf { it >= 0 } ?: rowOf(recent.firstOrNull(), false).takeIf { it >= 0 }
        ?: rowOf(current, true).takeIf { it >= 0 }
        ?: list.indexOfFirst { it is SlRow.Preset }.takeIf { it >= 0 } ?: list.indexOf(SlRow.Get)
    LaunchedEffect(index != null) { if (start > 2) state.scrollToItem(start - 2) }
    val sections = list.withIndex().filter { (i, r) -> r is SlRow.Section && list.getOrNull(i + 1) is SlRow.Preset }.map { it.index + 1 }
    fun jump(dir: Int) {
        val at = list.indexOf(focused).takeIf { it >= 0 } ?: start
        // A section's first preset; up goes to the one before the section [at] is in.
        val target = (if (dir > 0) sections.firstOrNull { it > at }
            else sections.lastOrNull { it < (sections.lastOrNull { s -> s <= at } ?: at) }) ?: return
        jumpTo = target
        jumpLanding.arm()
        scope.launch { state.scrollToItem((target - 1).coerceAtLeast(0)) }
    }
    val f = focused
    val fv = (f as? SlRow.Preset)?.value
    val err = fv?.let { v -> failures[v] ?: previewErr?.takeIf { it.first == v }?.second }
    val hPickFolder = stringResource(R.string.hint_pick_a_folder)
    val hSelect = stringResource(R.string.hint_select)
    val hStop = stringResource(R.string.slangpack_hint_stop)
    val hUse = stringResource(R.string.hint_use)
    val hAdjust = stringResource(R.string.hint_adjust)
    val hFolders = stringResource(R.string.hint_folder_up_down)
    val hClose = stringResource(R.string.hint_close)
    JoeyDialog(onDismiss = { onPage(PicPage.Shader) }, width = 760.dp,
        hints = buildList {
            add(Hint("A", when {
                f == SlRow.Get && packJob.running -> hStop
                f == SlRow.Get || (f == SlRow.Pick && folder == null) -> hSelect
                f == SlRow.Pick -> hPickFolder
                else -> hUse
            }))
            if (fv != null) add(Hint("X", hAdjust)) // as the shader list (review sheet L5; was "Settings")
            if (sections.size > 1) add(Hint("L1/R1", hFolders))
            add(Hint("B", hClose))
        },
        onPadButton = { code ->
            when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> if (fv != null) scope.launch {
                    val e = useSlang(store, ctx, fv)
                    version++
                    if (e == null) onPage(PicPage.SlangAdjust(fv)) else previewErr = fv to e
                }
                KeyEvent.KEYCODE_BUTTON_L1 -> jump(-1)
                KeyEvent.KEYCODE_BUTTON_R1 -> jump(1)
            }
        }) {
        Column {
            PopupTitle(stringResource(R.string.slang_title), ctx.whoName())
            folder?.let {
                Text(stringResource(R.string.picture_folder, it.name), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim,
                    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 4.dp))
            }
            // The list takes what's left of the card, so the error box and the description always show (Thor: 469 dp tall).
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (folder != null && index == null) PopupNote(stringResource(R.string.slang_looking, folder?.name.toString()))
                    else if (folder != null && index?.isEmpty() == true) PopupNote(stringResource(R.string.slang_none_in_folder))
                    LazyColumn(Modifier.heightIn(max = 360.dp), state = state) {
                        itemsIndexed(list) { i, r ->
                            val m = Modifier.landFocus(jumpLanding, enabled = i == jumpTo).then(if (i == start) Modifier.initialFocus() else Modifier)
                            when (r) {
                                is SlRow.Section -> SectionLabel(r.title)
                                SlRow.Divider -> PopupDivider()
                                SlRow.Get -> if (hasPack != null) JoeyRow(stringResource(R.string.slangpack_title), m, detail = presetCount(hasPack.let { store.pack.known(it)?.size ?: SlangPack.CURRENT.presets }),
                                    value = "›", sideways = true, onFocused = { if (it) focused = r }) { store.showPack(true); at.reset(); at.changed++ }
                                else PackGetRow(at, m) { if (it) focused = r }
                                SlRow.Pick -> JoeyRow(stringResource(R.string.picture_pick_a_folder), m, detail = stringResource(R.string.picture_folder_picker), value = "›", sideways = true,
                                    onFocused = { if (it) focused = r }) { picker() }
                                is SlRow.Preset -> {
                                    val failed = r.value in failures
                                    JoeyRow(Slang.name(r.value), m,
                                        detail = if (failed) stringResource(R.string.picture_didnt_load) else if (r.recent) r.folder.ifEmpty { null } else null, detailWarn = failed,
                                        set = r.value == current && !failed,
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
                val spec = if (fv != null && err == null) PreviewSpec(ShaderSetup(emptyList(), scale = ctx.v[VideoKey.ShaderScale], slang = fv,
                    slangParams = if (fv == current) Slang.paramsOf(ctx.v[VideoKey.SlangParams]) else emptyMap()), browsing = fv != current)
                    else PreviewSpec(ShaderSetup(emptyList()))
                PicturePreview(spec, ctx.store, if (fv == null || err != null) stringResource(R.string.slang_shown_with_none) else Slang.name(fv), 300.dp,
                    // Shader audit 2026-12-06 (7): the preview is librashader's GLES runtime, the game mostly its Vulkan one, so
                    // the preview's answer is shown here only: it no longer marks the preset "Didn't load" in failed.json, nor
                    // clears a mark the game wrote.
                    Modifier.padding(top = 4.dp), stock = "slang", onSlangError = { v, e -> previewErr = v to e })
            }
            if (err != null) {
                Text(err, style = JoeyTheme.type.small, color = JoeyTheme.colors.error, maxLines = 3,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp)
                        .background(JoeyTheme.colors.surface, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Spacer(Modifier.height(6.dp))
            when {
                f is SlRow.Preset && err != null -> DescriptionLine(Slang.name(f.value), Slang.plainError(com.joeysretro.joey64.launcher.text.rememberWords(), err))
                f == SlRow.Get && hasPack != null -> DescriptionLine(stringResource(R.string.slangpack_title), "")
                f == SlRow.Get -> if (packJob.running) DescriptionLine(stringResource(R.string.slangpack_getting), stringResource(R.string.slangpack_getting_text))
                    else DescriptionLine(stringResource(R.string.slangpack_get), stringResource(R.string.slangpack_get_text))
                f is SlRow.Preset -> DescriptionLine(Slang.name(f.value),
                    if (f.folder.isEmpty()) stringResource(R.string.slang_uses_it) else stringResource(R.string.slang_uses_it_from, f.folder))
                folder == null -> DescriptionLine(stringResource(R.string.picture_pick_a_folder), stringResource(R.string.slang_pick_text))
                else -> DescriptionLine(stringResource(R.string.picture_pick_a_folder), stringResource(R.string.slang_pick_another_text))
            }
        }
    }
}

/** A preset's settings (screen 3): its own list from librashader, Left / Right by its step, X resets all. */
@Composable
internal fun SlangAdjustPopup(ctx: PictureCtx, value: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SlangStore(context) }
    val loaded by produceState<Pair<List<Slang.Param>?, String?>?>(null, value) {
        this.value = withContext(Dispatchers.IO) {
            val e = store.ensure(value)
            if (e != null) null to e else Slang.parseParams(NativeBridge.slangParams(store.localFile(value).path))
        }
    }
    val changed = Slang.paramsOf(ctx.v[VideoKey.SlangParams])
    var row by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf<Slang.Param?>(null) }
    val params = loaded?.first
    // Y the focused setting, Start all of them (review sheet L5; X reset all).
    JoeyDialog(onDismiss = onDone, width = 760.dp,
        hints = listOf(Hint("◀▶", stringResource(R.string.hint_change)), Hint("Y", stringResource(R.string.hint_reset_to_default)),
            Hint("Start", stringResource(R.string.hint_reset_all)), Hint("B", stringResource(R.string.hint_close))),
        onOptions = { ctx.set(VideoKey.SlangParams, "") },
        onPadButton = { code ->
            if (code == KeyEvent.KEYCODE_BUTTON_Y) loaded?.first?.getOrNull(row)?.let { p ->
                ctx.set(VideoKey.SlangParams, Slang.paramsString(changed - p.name))
            }
        }) {
        Column {
            PopupTitle(Slang.name(value), params?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.slang_adjust_sub_count, it.size, ctx.whoName(), it.size) }
                ?: stringResource(R.string.picture_adjust_sub, ctx.whoName()))
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    when {
                        loaded == null -> PopupNote(stringResource(R.string.slang_reading))
                        params == null -> PopupNote(Slang.plainError(com.joeysretro.joey64.launcher.text.rememberWords(), loaded?.second ?: ""))
                        params.isEmpty() -> PopupNote(stringResource(R.string.slang_no_settings))
                        else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            itemsIndexed(params) { i, p ->
                                val v = changed[p.name] ?: p.value
                                val text = Slang.format(v, p.step)
                                fun keep(nv: Float) {
                                    val m = changed.toMutableMap()
                                    if (Math.abs(nv - p.value) < 1e-6f) m.remove(p.name) else m[p.name] = nv
                                    ctx.set(VideoKey.SlangParams, Slang.paramsString(m))
                                }
                                val first = if (i == 0) Modifier.initialFocus() else Modifier
                                if (p.steps == 0) JoeyRow(p.label, first, value = text, sideways = true, dot = p.name in changed, onFocused = { if (it) row = i })
                                else NumberRow(p.label, p.stepOf(v), 0..p.steps, text, first, dot = p.name in changed, onPress = { typing = p },
                                    onFocused = { if (it) row = i }) { keep(p.at(it)) }
                                if (typing == p) NumberPad(p.label, p.typedOf(v), p.typed, Slang.places(p.step), "", onDismiss = { typing = null }) { typing = null; keep(p.fromTyped(it)) }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                PicturePreview(PreviewSpec(ShaderSetup(emptyList(), scale = ctx.v[VideoKey.ShaderScale], slang = value, slangParams = changed)), ctx.store, Slang.name(value), 300.dp,
                    Modifier.padding(top = 4.dp), stock = "slangadjust")
            }
            Spacer(Modifier.height(6.dp))
            params?.getOrNull(row)?.let { p ->
                DescriptionLine(p.label, stringResource(R.string.slang_param_text, Slang.format(p.min, p.step), Slang.format(p.max, p.step),
                    Slang.format(p.step, p.step), Slang.format(p.value, p.step)))
            }
        }
    }
}
