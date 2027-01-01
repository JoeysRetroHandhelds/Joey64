package com.joeysretro.joey64.launcher.screens

import androidx.lifecycle.repeatOnLifecycle
import com.joeysretro.joey64.launcher.components.TwoColumns
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PopupWarnNote
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataFolderMove
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataMover
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.storage.SaveFormat
import com.joeysretro.joey64.launcher.storage.SaveFormatWork
import com.joeysretro.joey64.launcher.storage.SaveFormats
import com.joeysretro.joey64.launcher.storage.SaveTransfer
import com.joeysretro.joey64.saves.AppBackup
import com.joeysretro.joey64.saves.ManualArchive
import com.joeysretro.joey64.saves.BackupChoice
import com.joeysretro.joey64.saves.BackupInfo
import com.joeysretro.joey64.saves.BackupPart
import com.joeysretro.joey64.saves.BackupWhen
import com.joeysretro.joey64.saves.ContinueFrom
import com.joeysretro.joey64.saves.ContinueOnPlay
import com.joeysretro.joey64.saves.SavesOptions
import com.joeysretro.joey64.saves.SavesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings › Saves (Saves mockup, 2026-11-07: scratchpad build_saves.py), the same for every
 * game. Left: Save on quit, Continue on Play, Quit saves to keep; Back up saves (save RAM copies in
 * `backups/`). Right: Back up Joey64 and Restore a backup (a .zip, [AppBackup]), Import from RetroArch
 * (the first-run pages again, [onImport]), Import from M64Plus FZ ([onFzImport], mockup 2026-11-13), Data folder ([DataFolders]); Advanced: Recovery state.
 * A row that's working shows how far it is as its value, then what came of it.
 */
@Composable
fun SavesTab(onHints: (List<Hint>) -> Unit, onImport: () -> Unit, modifier: Modifier = Modifier, startRow: String? = null,
             /** A row is working (a backup, restore or move): Settings holds Start: Reset tab meanwhile. */
             onBusy: (Boolean) -> Unit = {}, onFzImport: () -> Unit = {}, onStorage: () -> Unit = {}, nav: PageNav = PageNav.none) {
    val context = LocalContext.current
    val words = rememberWords()
    val landing = LocalFocusLanding.current
    val scope = rememberCoroutineScope()
    val store = remember { SavesStore(context) }
    var o by remember { mutableStateOf(store.read()) }
    val opened = remember { nav.page }
    var focused by remember(nav.page) { mutableStateOf(
        if (startRow != null && nav.page == opened && nav.from == null) startRow else nav.start(when (nav.page) {
            null -> "quit"; SettingsPage.SaveStates -> "inc"; SettingsPage.Backup -> "bk"; else -> "import" })) }
    var popup by remember { mutableStateOf<String?>(null) }
    // A row's progress or outcome ("Saved · 120 files"), by row key.
    var status by remember { mutableStateOf<Pair<String, String>?>(null) }
    // The row in [status] is still working (a backup, restore or move), whatever its text says (it's translated).
    var working by remember { mutableStateOf(false) }
    var backupParts by remember { mutableStateOf(BackupChoice.Everything.parts) }
    var restoring by remember { mutableStateOf<Pair<Uri, BackupInfo>?>(null) }
    var folderTree by remember { mutableStateOf(DataFolders.treeUri(context)) }
    // Looked at again on every return to the page (a card put back, a folder renamed back).
    var folderLost by remember { mutableStateOf(false) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(folderTree, owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            folderLost = withContext(Dispatchers.IO) { com.joeysretro.joey64.launcher.storage.DataFolderLost.now(context, folderTree) != null }
        }
    }
    // What the last move did that the row's value can't say: the description line shows it while Data folder has focus, until the tab closes.
    var folderNote by remember { mutableStateOf<String?>(null) }
    // Save format (mockup 2026-12-25): the folder's, what a change to it would do, and what the last one did (until the tab closes).
    var format by remember { mutableStateOf(SaveFormats.current(context)) }
    var change by remember { mutableStateOf<Pair<SaveFormat, SaveFormatWork.Survey>?>(null) }
    var converted by remember { mutableStateOf<SaveFormats.State.Converted?>(null) }
    var copied by remember { mutableStateOf<SaveFormats.State.Copied?>(null) }
    val wide = !com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
    val busy = status != null && working

    fun set(next: SavesOptions) { store.save(next); o = next }
    fun show(row: String, text: String, busy: Boolean = false) { status = row to text; working = busy }

    // A move runs on its own (code audit 3, M5: leaving this tab mid-move cut it off half done), so coming back shows it.
    val move by DataFolderMove.state.collectAsState()
    LaunchedEffect(move) {
        when (move) {
            is DataFolderMove.State.Moving -> show("folder", words.get(R.string.saves_moving_busy), busy = true)
            is DataFolderMove.State.Done -> DataFolderMove.take()?.let { d ->
                folderTree = DataFolders.treeUri(context)
                format = SaveFormats.current(context)
                converted = null
                show("folder", moveText(words, d.outcome))
                folderNote = moveNote(words, d.outcome)
            }
            else -> {}
        }
    }

    val jobs by SaveFormats.state.collectAsState()
    val syncNow by com.joeysretro.joey64.sync.SyncCenter.now.collectAsState()
    LaunchedEffect(jobs) {
        when (jobs) {
            is SaveFormats.State.Converting -> show("format", words.get(R.string.save_format_converting), busy = true)
            is SaveFormats.State.Copying -> show("copy", words.get(R.string.save_copy_copying), busy = true)
            is SaveFormats.State.Idle -> {}
            else -> SaveFormats.take()?.let { done ->
                format = SaveFormats.current(context)
                when (done) {
                    is SaveFormats.State.Converted -> { status = null; working = false; converted = done }
                    is SaveFormats.State.Failed -> show(if (done.copying) "copy" else "format",
                        if (done.inPlay) words.get(R.string.saves_move_in_play) else if (done.copying) copiedText(words, done) else words.get(R.string.save_format_failed))
                    else -> { copied = done as? SaveFormats.State.Copied; show("copy", copiedText(words, done)) }
                }
            }
        }
    }

    val createZip = rememberFilePicker(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        landing?.arm()
        uri ?: return@rememberFilePicker
        show("backup", words.get(R.string.saves_backing_up_busy), busy = true)
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                try {
                    ManualArchive.prepare(backupParts) { SaveTransfer.prepare(context) }
                    ManualArchive.export(context.cacheDir, { context.contentResolver.openOutputStream(uri, "wt") }) { out ->
                        AppBackup.write(context, DataFolders.current(context).space, backupParts, out) { k -> if (k % 20 == 0) show("backup", words.get(R.string.saves_backing_up_files_busy, k), busy = true) }
                    }
                } catch (e: Exception) { JLog.e(TAG, "backup failed: $e"); null }
            }
            show("backup", if (n == null) words.get(R.string.saves_backup_failed) else words.plural(R.plurals.saves_backup_saved, n, n))
        }
    }
    val openZip = rememberFilePicker(ActivityResultContracts.OpenDocument()) { uri ->
        landing?.arm()
        uri ?: return@rememberFilePicker
        scope.launch {
            val info = withContext(Dispatchers.IO) { try { context.contentResolver.openInputStream(uri)?.use { AppBackup.info(it) } } catch (e: Exception) { null } }
            if (info == null) show("restore", words.get(R.string.saves_not_a_backup)) else { restoring = uri to info; popup = "restore" }
        }
    }
    val pickFolder = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { tree ->
        landing?.arm()
        tree ?: return@rememberFilePicker
        DataFolderMove.start(context, tree.toString())
    }

    // Game saves: Joey64 alone, or shared with RetroArch.
    val share by com.joeysretro.joey64.launcher.storage.RetroArchShare.state.collectAsState()
    val shared = remember(share) { com.joeysretro.joey64.launcher.storage.RetroArchSaves.where(context) }
    val pickRetroArch = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { tree ->
        landing?.arm()
        tree ?: return@rememberFilePicker
        com.joeysretro.joey64.launcher.storage.RetroArchShare.pick(context, tree.toString())
    }
    GameSavesAsk(share)

    LaunchedEffect(busy || share.busy) { onBusy(busy || share.busy) }
    // Storage (mockup 2026-12-26): counted once focus gets to its row, never for opening the tab.
    val use by com.joeysretro.joey64.saves.StorageUse.use.collectAsState()
    val useBefore = remember { com.joeysretro.joey64.saves.StorageUse.lastTotal(context) }
    LaunchedEffect(focused == "storage") { if (focused == "storage") com.joeysretro.joey64.saves.StorageUse.count(context) }
    val useTotal = (use?.takeIf { it.done }?.total ?: useBefore ?: use?.total)?.let { storageSize(it) }
    val hBack = stringResource(R.string.hint_back)
    val hints = if (navRow(focused)) navHints(words, focused)!! else if (busy && status?.first == focused) listOf(Hint("B", hBack))
        else listOf(Hint("A", words.get(if (focused in ACTIONS) R.string.hint_select else R.string.hint_change)), Hint("B", hBack))
    // One list with the panel beside it (2026-11-11).
    val panel = remember(nav.page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    val (title, text) = describe(words, focused, o).let { d -> folderNote?.takeIf { focused == "folder" }?.let { d.first to it } ?: d }
        .let { d -> shared?.takeIf { focused == "gamesaves" }?.let { d.first to words.get(R.string.game_saves_help_retroarch, it) } ?: d }
    fun <T> pick(all: List<T>, cur: T, label: (T) -> String, detail: (T) -> String?, set: (T) -> Unit) =
        com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(label(it), detail(it), it == cur) }) { i -> set(all[i]) }
    val formatValue = if (folderTree == null) words.get(SaveFormat.RetroArch.label) else status?.takeIf { it.first == "format" }?.second ?: words.get(format.label)
    /** A page's rows with their values, for the panel of the row that opens it. */
    fun inside(page: SettingsPage): List<Pair<String, String>> {
        fun w(id: Int) = words.get(id)
        fun said(key: String) = status?.takeIf { it.first == key }?.second.orEmpty()
        return when (page) {
            SettingsPage.SaveStates -> listOf(w(R.string.saves_row_increment) to w(if (o.increment) R.string.common_on else R.string.common_off),
                w(R.string.saves_row_increment_keep) to incKeepLabel(words, o.incrementKeep), w(R.string.saves_row_keep) to "${o.quitSaves}",
                w(R.string.saves_row_timed) to recoveryLabel(words, o.timedMinutes), w(R.string.saves_row_recovery) to recoveryLabel(words, o.recoveryMinutes))
            SettingsPage.Backup -> listOf(w(R.string.saves_row_back_up_saves) to w(o.backups.label), w(R.string.saves_row_back_up_joey64) to said("backup"), w(R.string.saves_row_restore) to said("restore"))
            else -> listOf(w(R.string.saves_row_import_ra) to "", w(R.string.saves_row_import_fz) to "", w(R.string.save_copy_row) to said("copy"), w(R.string.save_format_row) to formatValue)
        }
    }
    val info = if (navRow(focused)) navPanel(words, nav, focused, ::inside)!! else when (focused) {
        "cont" -> pick(ContinueOnPlay.entries, o.continueOnPlay, { words.get(it.label) }, { words.get(it.detail) }) { set(o.copy(continueOnPlay = it)) }
        "cfrom" -> pick(ContinueFrom.entries, o.continueFrom, { words.get(it.label) }, { words.get(it.detail) }) { set(o.copy(continueFrom = it)) }
        "keep" -> pick(SavesOptions.QUIT_SAVES, o.quitSaves, { "$it" }, { if (it == 1) words.get(R.string.saves_keep_one_detail) else null }) { set(o.copy(quitSaves = it)) }
        "rec" -> pick(SavesOptions.RECOVERY_MINUTES, o.recoveryMinutes, { recoveryLabel(words, it) }, { null }) { set(o.copy(recoveryMinutes = it)) }
        "timed" -> pick(SavesOptions.TIMED_MINUTES, o.timedMinutes, { recoveryLabel(words, it) }, { null }) { set(o.copy(timedMinutes = it)) }
        "bk" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
            lines = listOf(words.get(R.string.saves_line_when) to words.get(o.backups.label), words.get(R.string.saves_copies_to_keep) to "${o.backupsKeep}"))
        "fzimport" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text, lines = fzLastImport(context, words))
        "storage" -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.storage_title), words.get(R.string.storage_help),
            lines = listOfNotNull(useTotal?.let { words.get(R.string.storage_joey64) to it }, use?.let { words.get(R.string.storage_free) to storageSize(it.free) }))
        "format" -> formatPanel(context, words, title, text, format, folderTree == null, converted, wide)
        "copy" -> saidPanel(title, text, emptyList(), copied?.let { c -> c.done.failed.map { words.get(R.string.save_copy_failed_one, it) } + c.left.map { leftLine(words, it) } }
            ?.takeIf { it.isNotEmpty() }?.let { listOf(named(words, it)) }.orEmpty(), wide)
        else -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text)
    }

    key(nav.page) {
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        @Composable
        // Focus lands back on the row that was in use (after Android's file and folder pickers too).
        fun row(key: String, label: String, value: String, choices: Boolean = false, open: () -> Unit) =
            JoeyRow(label, Modifier.initialFocus(key == focused), value = status?.takeIf { it.first == key }?.second ?: value,
                sideways = true, choices = choices, onFocused = { if (it) focused = key }) { if (!busy) open() }
        run {
            val opens = stringResource(R.string.saves_value_opens)
            fun more(v: String) = words.get(R.string.saves_value_more, v)
            when (nav.page) {
                null -> {
                    SectionLabel(stringResource(R.string.saves_section_quit))
                    row("quit", stringResource(R.string.saves_row_auto_state), if (o.saveOnQuit) stringResource(R.string.common_on) else stringResource(R.string.common_off)) { set(o.copy(saveOnQuit = !o.saveOnQuit)) }
                    row("cont", stringResource(R.string.saves_row_continue), more(words.get(continueValue(o))), choices = true) { if (!panel.enter()) popup = "cont" }
                    // Only with Always (mockup mock_continuefrom_a.png).
                    if (o.continueOnPlay == ContinueOnPlay.Always)
                        row("cfrom", stringResource(R.string.saves_row_continue_from), more(words.get(o.continueFrom.label)), choices = true) { if (!panel.enter()) popup = "cfrom" }
                    SectionLabel(stringResource(R.string.settings_section_more))
                    PageRow(SettingsPage.SaveStates, nav, focused) { focused = it }
                    PageRow(SettingsPage.Backup, nav, focused) { focused = it }
                    PageRow(SettingsPage.ImportExport, nav, focused) { focused = it }
                    SectionLabel(stringResource(R.string.settings_section_kept))
                    JoeyRow(stringResource(R.string.sync_title), Modifier.initialFocus(focused == "sync"), value = more(remember(popup, syncNow) { syncValue(context, words) }),
                        sideways = true, experimental = true, isNew = true, onFocused = { if (it) focused = "sync" }) { if (!busy) popup = "sync" }
                    row("folder", stringResource(R.string.saves_row_data_folder), more(if (folderLost) stringResource(R.string.data_lost_value) else folderLabel(context, words, folderTree))) { popup = "folder" }
                    JoeyRow(stringResource(R.string.saves_row_game_saves), Modifier.initialFocus(focused == "gamesaves"), value = gameSavesValue(words, share, shared != null),
                        sideways = true, onFocused = { if (it) focused = "gamesaves" }) { if (!busy && !share.busy) popup = "gamesaves" }
                    JoeyRow(stringResource(R.string.storage_title), Modifier.initialFocus(focused == "storage"), value = useTotal?.let { more(it) } ?: opens,
                        sideways = true, isNew = true, onFocused = { if (it) focused = "storage" }) { if (!busy) onStorage() }
                }
                SettingsPage.SaveStates -> {
                    // Slotinc mockup 2026-12-14: A turns it on and off; Save states to keep greyed while it's off.
                    row("inc", stringResource(R.string.saves_row_increment), if (o.increment) stringResource(R.string.common_on) else stringResource(R.string.common_off)) { set(o.copy(increment = !o.increment)) }
                    JoeyRow(stringResource(R.string.saves_row_increment_keep), Modifier.initialFocus(focused == "inckeep").padding(start = 16.dp),
                        value = incKeepLabel(words, o.incrementKeep) + if (o.increment) "  ›" else "", enabled = o.increment, sideways = true,
                        onFocused = { if (it) focused = "inckeep" }) { if (!busy && o.increment) popup = "inckeep" }
                    row("keep", stringResource(R.string.saves_row_keep), more("${o.quitSaves}"), choices = true) { if (!panel.enter()) popup = "keep" }
                    row("timed", stringResource(R.string.saves_row_timed), more(recoveryLabel(words, o.timedMinutes)), choices = true) { if (!panel.enter()) popup = "timed" }
                    row("rec", stringResource(R.string.saves_row_recovery), more(recoveryLabel(words, o.recoveryMinutes)), choices = true) { if (!panel.enter()) popup = "rec" }
                }
                SettingsPage.Backup -> {
                    row("bk", stringResource(R.string.saves_row_back_up_saves), more(words.get(o.backups.label))) { popup = "bk" }
                    row("backup", stringResource(R.string.saves_row_back_up_joey64), opens) { popup = "backup" }
                    row("restore", stringResource(R.string.saves_row_restore), opens) { openZip.launch(arrayOf("application/zip", "application/octet-stream")) }
                }
                else -> {
                    row("import", stringResource(R.string.saves_row_import_ra), opens) { onImport() }
                    row("fzimport", stringResource(R.string.saves_row_import_fz), opens) { onFzImport() }
                    JoeyRow(stringResource(R.string.save_copy_row), Modifier.initialFocus(focused == "copy"), value = status?.takeIf { it.first == "copy" }?.second ?: opens,
                        sideways = true, isNew = true, onFocused = { if (it) focused = "copy" }) { if (!busy) popup = "copy" }
                    JoeyRow(stringResource(R.string.save_format_row), Modifier.initialFocus(focused == "format"),
                        value = if (folderTree == null) words.get(SaveFormat.RetroArch.label) else status?.takeIf { it.first == "format" }?.second ?: more(words.get(format.label)),
                        enabled = folderTree != null, sideways = true, isNew = true, onFocused = { if (it) focused = "format" }) { if (!busy && folderTree != null) popup = "format" }
                }
            }
        }
    }
    }

    val close = { popup = null }
    when (popup) {
        "cont" -> ChoiceList(stringResource(R.string.saves_row_continue), ContinueOnPlay.entries.map { Triple(words.get(it.label), words.get(it.detail), it == o.continueOnPlay) }, close,
            sub = stringResource(R.string.saves_continue_popup_note)) { set(o.copy(continueOnPlay = ContinueOnPlay.entries[it])); popup = null }
        "cfrom" -> ChoiceList(stringResource(R.string.saves_row_continue_from), ContinueFrom.entries.map { Triple(words.get(it.label), words.get(it.detail), it == o.continueFrom) }, close) {
            set(o.copy(continueFrom = ContinueFrom.entries[it])); popup = null }
        "inckeep" -> IncrementKeepPopup(o.incrementKeep, close) { set(o.copy(incrementKeep = it)) }
        "keep" -> ChoiceList(stringResource(R.string.saves_row_keep), SavesOptions.QUIT_SAVES.map { Triple("$it", if (it == 1) words.get(R.string.saves_keep_one_detail) else null, it == o.quitSaves) }, close,
            sub = stringResource(R.string.saves_keep_popup_note)) { set(o.copy(quitSaves = SavesOptions.QUIT_SAVES[it])); popup = null }
        // Copies to keep's B or pick comes back to its row ("bkback", A8 2026-11-12; it landed on On start).
        "bk", "bkback" -> BackupsPopup(o, popup == "bkback", close, { set(o.copy(backups = it)); popup = null }) { popup = "bkkeep" }
        "bkkeep" -> ChoiceList(stringResource(R.string.saves_copies_to_keep), SavesOptions.BACKUPS_KEEP.map { Triple("$it", null, it == o.backupsKeep) }, { popup = "bkback" },
            sub = stringResource(R.string.saves_copies_popup_note)) { set(o.copy(backupsKeep = SavesOptions.BACKUPS_KEEP[it])); popup = "bkback" }
        "timed" -> ChoiceList(stringResource(R.string.saves_row_timed), SavesOptions.TIMED_MINUTES.map { Triple(recoveryLabel(words, it), null, it == o.timedMinutes) }, close,
            sub = stringResource(R.string.saves_timed_help)) { set(o.copy(timedMinutes = SavesOptions.TIMED_MINUTES[it])); popup = null }
        "rec" -> ChoiceList(stringResource(R.string.saves_row_recovery), SavesOptions.RECOVERY_MINUTES.map { Triple(recoveryLabel(words, it), null, it == o.recoveryMinutes) }, close,
            sub = stringResource(R.string.saves_recovery_popup_note)) { set(o.copy(recoveryMinutes = SavesOptions.RECOVERY_MINUTES[it])); popup = null }
        "backup" -> ChoiceList(stringResource(R.string.saves_row_back_up_joey64), BackupChoice.entries.map { Triple(words.get(it.label), words.get(it.detail), false) }, close,
            sub = stringResource(R.string.saves_back_up_popup_note, AppBackup.fileName())) {
            backupParts = BackupChoice.entries[it].parts; popup = null
            createZip.launch(AppBackup.fileName())
        }
        "restore" -> restoring?.let { (uri, info) ->
            RestorePopup(info, { popup = null; restoring = null }) { parts ->
                popup = null; restoring = null
                show("restore", words.get(R.string.saves_restoring_busy), busy = true)
                scope.launch {
                    val n = withContext(Dispatchers.IO) {
                        try {
                            ManualArchive.prepare(parts) { SaveTransfer.prepare(context) }
                            ManualArchive.restore(context.cacheDir, info, { context.contentResolver.openInputStream(uri) }, parts) {
                                AppBackup.restore(context, DataFolders.current(context).space, parts, it)
                            }
                        }
                        catch (e: Exception) { JLog.e(TAG, "restore failed: $e"); null }
                    }
                    o = store.read()
                    // A restored Settings part brings the library lists in: the library reads them again (settings audit L2).
                    if (n != null && com.joeysretro.joey64.saves.BackupPart.Settings in parts) com.joeysretro.joey64.saves.SettingsMirror.broughtIn.value++
                    show("restore", if (n == null) words.get(R.string.saves_restore_failed) else words.plural(R.plurals.saves_restored, n, n))
                }
            }
        }
        "copy" -> SaveCopyFlow(null, { text, working_ -> if (text == null) { status = null; working = false } else show("copy", text, busy = working_) }, close)
        "format" -> SaveFormatPopup(format, close) { to ->
            popup = null
            if (to == format) return@SaveFormatPopup
            show("format", words.get(R.string.save_format_looking), busy = true)
            scope.launch {
                val plan = withContext(Dispatchers.IO) { try { SaveFormats.survey(context, to) } catch (e: Exception) { JLog.e(TAG, "can't look at the saves: $e"); null } }
                if (plan == null) { show("format", words.get(R.string.save_format_failed)); return@launch }
                status = null; working = false
                // Nothing there to convert or to leave out: nothing to ask.
                if (plan.names.isEmpty() && plan.left.isEmpty()) SaveFormats.change(context, to) else { change = to to plan; popup = "change" }
            }
        }
        "change" -> change?.let { (to, plan) -> ChangeFormatPopup(to, plan, close) { popup = null; SaveFormats.change(context, to) } }
        "gamesaves" -> GameSavesPopup(shared != null, close) { retroArch ->
            popup = null
            if (retroArch) pickRetroArch.launch(com.joeysretro.joey64.launcher.storage.RetroArchSaves.treeUri(context)?.let { pickerStart(it) } ?: android.provider.DocumentsContract.buildDocumentUri(com.joeysretro.joey64.launcher.storage.RomFolders.EXTERNAL_STORAGE, com.joeysretro.joey64.launcher.storage.RomFolderRules.PRIMARY + ":RetroArch"))
            else if (shared != null) com.joeysretro.joey64.launcher.storage.RetroArchShare.leave(context)
        }
        "sync" -> SyncFlow(close)
        "folder" -> FolderPopup(folderTree == null, close) { pick ->
            popup = null
            if (pick) pickFolder.launch(pickerStart(folderTree))
            else if (folderTree != null) DataFolderMove.start(context, null)
        }
    }
}

private const val TAG = "Joey64SavesTab"

/** The Game saves row: which app's folder, or what the last pick came to. */
private fun gameSavesValue(words: Words, s: com.joeysretro.joey64.launcher.storage.RetroArchShare.State, shared: Boolean): String {
    if (s.busy) return words.get(R.string.save_copy_copying)
    if (s.failed > 0) return words.get(R.string.save_copy_failed)
    return when (s.said) {
        com.joeysretro.joey64.launcher.storage.RetroArchShare.Said.NotRetroArch -> words.get(R.string.game_saves_not_retroarch)
        com.joeysretro.joey64.launcher.storage.RetroArchShare.Said.InPlay -> words.get(R.string.saves_move_in_play)
        com.joeysretro.joey64.launcher.storage.RetroArchShare.Said.Failed -> words.get(R.string.save_copy_failed)
        com.joeysretro.joey64.launcher.storage.RetroArchShare.Said.Unreachable -> words.get(R.string.data_lost_value)
        null -> words.get(R.string.saves_value_more, words.get(if (shared) R.string.game_saves_retroarch else R.string.game_saves_joey64))
    }
}

/** A panel with [said] under its lines; with no panel (a narrow screen) it goes with the help. */
private fun saidPanel(title: String, help: String, lines: List<Pair<String, String>>, said: List<String>, wide: Boolean) =
    com.joeysretro.joey64.launcher.components.PanelInfo(title, if (wide) help else (listOf(help) + said).joinToString("\n"), lines = lines,
        bottom = if (!wide || said.isEmpty()) null else ({
            for (s in said) androidx.compose.material3.Text(s, Modifier.padding(horizontal = com.joeysretro.joey64.launcher.theme.JoeyTheme.spacing.rowPadH).padding(top = 8.dp),
                style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.note, color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.textDim)
        }))

/** Save format's panel (mockup A1, A4, A5): a save's name in the format, then what the last change did. */
private fun formatPanel(context: android.content.Context, words: Words, title: String, help: String, format: SaveFormat, own: Boolean,
                        done: SaveFormats.State.Converted?, wide: Boolean): com.joeysretro.joey64.launcher.components.PanelInfo {
    if (own) return com.joeysretro.joey64.launcher.components.PanelInfo(title, help + "\n\n" + words.get(R.string.save_format_needs_folder))
    val lines = ArrayList<Pair<String, String>>()
    val said = ArrayList<String>()
    if (done != null) {
        lines += words.get(R.string.save_format_line_converted) to words.plural(R.plurals.save_format_games, done.done.names.size, done.done.names.size)
        if (done.done.failed.isNotEmpty()) {
            lines += words.get(R.string.save_format_line_failed) to words.plural(R.plurals.save_format_games, done.done.failed.size, done.done.failed.size)
            said += named(words, done.done.failed.map { words.get(R.string.save_format_failed_one, it) })
        }
        if (done.left.isNotEmpty()) {
            lines += words.get(R.string.save_format_line_left) to words.plural(R.plurals.save_format_files, done.left.size, done.left.size)
            said += named(words, done.left.map { leftLine(words, it) })
        }
    }
    // A game that had a save in both: never settled without saying so.
    SaveFormats.kept(context).takeIf { it.isNotEmpty() }?.let { said += named(words, it.map { g -> words.get(R.string.save_format_kept_one, g) }) }
    lines += words.get(R.string.save_format_example) to format.example
    return saidPanel(title, help, lines, said, wide)
}

private fun recoveryLabel(words: Words, min: Int) = if (min == 0) words.get(R.string.common_off) else words.get(R.string.saves_recovery_every, min)

private fun folderLabel(context: android.content.Context, words: Words, tree: String?): String =
    if (tree == null) words.get(R.string.saves_app_storage) else try { FolderNames.of(context, tree.toUri()).folders.lastOrNull() ?: FolderNames.of(context, tree.toUri()).place } catch (e: Exception) { words.get(R.string.saves_picked_folder) }

/** The Data folder row's value after a move. A file that couldn't be moved stays where it was, and the row says how many. */
private fun moveText(words: Words, o: DataFolderMove.Outcome): String = when (o) {
    is DataFolderMove.Outcome.InPlay -> words.get(R.string.saves_move_in_play)
    is DataFolderMove.Outcome.Unchanged -> words.get(R.string.saves_move_unchanged)
    is DataFolderMove.Outcome.Failed -> words.get(R.string.saves_move_failed)
    is DataFolderMove.Outcome.OldUnreadable -> words.get(R.string.saves_move_switched)
    is DataFolderMove.Outcome.Moved -> {
        val r = o.result
        val left = r.conflicts.size + r.failed.size
        when {
            left > 0 -> words.plural(R.plurals.saves_move_left_behind, left, left)
            r.toPick > 0 -> words.plural(R.plurals.saves_move_to_pick, r.toPick, r.toPick)
            r.keptAside > 0 -> words.plural(R.plurals.saves_move_kept_aside, r.keptAside, r.keptAside)
            else -> (r.moved + r.alreadyThere).let { words.plural(R.plurals.saves_move_moved, it, it) }
        }
    }
}

/** What the row's value leaves out, for the description line: saves kept aside (code audit 3, H1), an old folder that couldn't be read (M4). */
private fun moveNote(words: Words, o: DataFolderMove.Outcome): String? = when (o) {
    is DataFolderMove.Outcome.OldUnreadable -> words.get(R.string.saves_move_old_unreadable_note)
    is DataFolderMove.Outcome.Moved -> o.result.toPick.takeIf { it > 0 }?.let { n -> words.plural(R.plurals.saves_move_to_pick_note, n, n) } ?: o.result.keptAside.takeIf { it > 0 }?.let { n -> words.plural(R.plurals.saves_move_kept_aside_note, n, n) }
    else -> null
}

private fun describe(words: Words, row: String, o: SavesOptions): Pair<String, String> = when (row) {
    "quit" -> words.get(R.string.saves_row_auto_state) to words.get(if (o.saveOnQuit) R.string.saves_auto_state_on_help else R.string.saves_auto_state_off_help)
    "cont" -> words.get(R.string.saves_row_continue) to words.get(R.string.saves_continue_help)
    "cfrom" -> words.get(R.string.saves_row_continue_from) to words.get(R.string.saves_continue_from_help)
    "keep" -> words.get(R.string.saves_row_keep) to words.get(R.string.saves_keep_help)
    "inc" -> words.get(R.string.saves_row_increment) to words.get(if (o.increment) R.string.saves_increment_on_help else R.string.saves_increment_off_help)
    "inckeep" -> words.get(R.string.saves_row_increment_keep) to when {
        !o.increment -> words.get(R.string.saves_increment_keep_help) + "\n\n" + words.get(R.string.saves_increment_keep_off)
        o.incrementKeep == 0 -> words.get(R.string.saves_increment_keep_help)
        else -> words.get(R.string.saves_increment_keep_n_help, o.incrementKeep)
    }
    "bk" -> words.get(R.string.saves_row_back_up_saves) to words.get(R.string.saves_back_up_saves_help, o.backupsKeep)
    "backup" -> words.get(R.string.saves_row_back_up_joey64) to words.get(R.string.saves_back_up_joey64_help)
    "restore" -> words.get(R.string.saves_row_restore) to words.get(R.string.saves_restore_help)
    "import" -> words.get(R.string.saves_row_import_ra) to words.get(R.string.saves_import_ra_help)
    "fzimport" -> words.get(R.string.saves_row_import_fz) to words.get(R.string.saves_import_fz_help)
    "copy" -> words.get(R.string.save_copy_row) to words.get(R.string.save_copy_help)
    "format" -> words.get(R.string.save_format_row) to words.get(R.string.save_format_help)
    "sync" -> words.get(R.string.sync_title) to words.get(R.string.sync_help)
    "folder" -> words.get(R.string.saves_row_data_folder) to words.get(R.string.saves_data_folder_help)
    "gamesaves" -> words.get(R.string.saves_row_game_saves) to words.get(R.string.game_saves_help)
    "timed" -> words.get(R.string.saves_row_timed) to words.get(R.string.saves_timed_help)
    else -> words.get(R.string.saves_row_recovery) to words.get(R.string.saves_recovery_help)
}

/** The FZ import panel's lines (mockup 2026-11-13 screen 7): when the last one was and what it copied; none before one. */
private fun fzLastImport(context: android.content.Context, words: Words): List<Pair<String, String>> {
    val last = com.joeysretro.joey64.launcher.FzImportModel.lastImport(context) ?: return emptyList()
    val when_ = com.joeysretro.joey64.launcher.library.ImportText.date(words, last.at, System.currentTimeMillis(), java.time.ZoneId.systemDefault(),
        android.text.format.DateFormat.is24HourFormat(context), false)
    return listOf(words.get(R.string.saves_line_last_import) to when_,
        words.get(R.string.saves_line_copied) to com.joeysretro.joey64.launcher.library.ImportText.counts(words, last.saves, last.states).ifEmpty { words.get(R.string.saves_nothing) })
}

/** Back up saves (mockup screen 6): On start, Daily, Off, then Copies to keep. */
@Composable
private fun BackupsPopup(o: SavesOptions, fromKeep: Boolean, onDismiss: () -> Unit, onPick: (BackupWhen) -> Unit, onKeep: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.saves_row_back_up_saves), stringResource(R.string.saves_backups_popup_note))
            for (w in BackupWhen.entries) JoeyRow(stringResource(w.label), Modifier.initialFocus(!fromKeep && w == o.backups), detail = stringResource(w.detail).ifEmpty { null },
                set = w == o.backups) { onPick(w) }
            PopupDivider()
            JoeyRow(stringResource(R.string.saves_copies_to_keep), Modifier.initialFocus(fromKeep), value = stringResource(R.string.saves_value_more, "${o.backupsKeep}"),
                detail = stringResource(R.string.saves_copies_detail), onClick = onKeep)
        }
    }
}

/** Restore a backup (mockup screen 8): what's in it, then Everything in it / Saves only / Settings only (the parts it has). */
@Composable
private fun RestorePopup(info: BackupInfo, onDismiss: () -> Unit, onPick: (Set<BackupPart>) -> Unit) {
    val made = java.text.SimpleDateFormat("yyyy-MM-dd HHmm", java.util.Locale.US).format(java.util.Date(info.madeAt))
    val words = rememberWords()
    val has = buildList {
        if (BackupPart.Saves in info.parts) {
            add(words.plural(R.plurals.saves_restore_saves, info.saves, info.saves))
            add(words.plural(R.plurals.saves_restore_states, info.states, info.states))
        }
        if (BackupPart.Screenshots in info.parts) add(words.plural(R.plurals.saves_restore_screenshots, info.screenshots, info.screenshots))
        if (BackupPart.Settings in info.parts) add(words.get(R.string.saves_restore_settings))
    }.joinToString(words.get(R.string.saves_list_separator))
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.saves_row_restore), stringResource(R.string.saves_restore_popup_note, made, has))
            JoeyRow(stringResource(R.string.saves_restore_everything), Modifier.initialFocus()) { onPick(info.parts) }
            // A backup of one part has only "Everything in it".
            val mixed = BackupPart.Settings in info.parts && BackupPart.Saves in info.parts
            // Saves only: in-game saves and states (mockup screen 7), not screenshots.
            if (mixed) JoeyRow(stringResource(R.string.saves_restore_saves_only)) { onPick(setOf(BackupPart.Saves)) }
            if (mixed) JoeyRow(stringResource(R.string.saves_restore_settings_only)) { onPick(setOf(BackupPart.Settings)) }
            PopupWarnNote(stringResource(R.string.saves_restore_warn))
        }
    }
}

/** Data folder (mockup screen 10): Joey64's own, or Pick a folder (Android's folder picker). [onPick] true = Pick a folder. */
@Composable
private fun FolderPopup(own: Boolean, onDismiss: () -> Unit, onPick: (Boolean) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.saves_row_data_folder), stringResource(R.string.saves_folder_popup_note))
            JoeyRow(stringResource(R.string.saves_app_storage), Modifier.initialFocus(own), detail = stringResource(R.string.saves_app_storage_detail),
                set = own) { onPick(false) }
            JoeyRow(stringResource(R.string.saves_pick_a_folder), Modifier.initialFocus(!own), value = stringResource(R.string.saves_value_opens), detail = stringResource(R.string.saves_pick_a_folder_detail),
                set = !own) { onPick(true) }
        }
    }
}

private fun incKeepLabel(words: Words, n: Int) = if (n == 0) words.get(R.string.saves_increment_unlimited) else "$n"

/**
 * Save states to keep's picker (slotinc mockup 2026-12-14, screen 3): 0-999, ◀ ▶ by 1, L1 / R1 by 10 (held keeps
 * going: key repeats), A types it. Each step is saved as it changes.
 */
@Composable
private fun IncrementKeepPopup(start: Int, onDone: () -> Unit, onSet: (Int) -> Unit) {
    val words = rememberWords()
    var n by remember { mutableStateOf(start) }
    fun set(to: Int) { n = to.coerceIn(0, SavesOptions.INCREMENT_KEEP_MAX); onSet(n) }
    JoeyDialog(onDismiss = onDone, hints = listOf(Hint("◀▶", stringResource(R.string.hint_change)), Hint("L1 R1", stringResource(R.string.hint_by_ten)),
        Hint("B", stringResource(R.string.hint_back))), width = 470.dp, rowHandlesShoulders = true) {
        Column {
            PopupTitle(stringResource(R.string.saves_row_increment_keep), stringResource(R.string.saves_increment_keep_sub))
            com.joeysretro.joey64.launcher.components.NumberRow(stringResource(R.string.saves_row_increment_keep), n, 0..SavesOptions.INCREMENT_KEEP_MAX, incKeepLabel(words, n),
                Modifier.initialFocus().onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    val by = when (k.keyCode) { android.view.KeyEvent.KEYCODE_BUTTON_L1 -> -10; android.view.KeyEvent.KEYCODE_BUTTON_R1 -> 10; else -> 0 }
                    if (by == 0) return@onPreviewKeyEvent false
                    if (k.action == android.view.KeyEvent.ACTION_DOWN) set(n + by)
                    true
                }, unit = "") { set(it) }
            androidx.compose.material3.Text(if (n == 0) words.get(R.string.saves_increment_keep_note_all) else words.get(R.string.saves_increment_keep_note_n, n),
                Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.label, color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.textDim)
        }
    }
}

/** Rows that do something instead of changing a setting: A is Select there. */
private val ACTIONS = setOf("backup", "restore", "import", "fzimport", "copy")

/** Continue on Play's value: Always names the state it goes on from. */
internal fun continueValue(o: com.joeysretro.joey64.saves.SavesOptions) = when {
    o.continueOnPlay != ContinueOnPlay.Always -> o.continueOnPlay.label
    o.continueFrom == ContinueFrom.Manual -> R.string.saves_value_always_manual
    else -> R.string.saves_value_always_auto
}
