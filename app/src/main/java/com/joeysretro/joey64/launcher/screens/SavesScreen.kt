package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.activity.compose.BackHandler
import com.joeysretro.joey64.JLog
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.InfoChip
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PageHeader
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.TwoColumns
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.ingame.SlotDates
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.saves.SaveManager
import com.joeysretro.joey64.states.ReplacedStates
import com.joeysretro.joey64.states.StateSlots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The game whose Saves or Screenshots page is open, with its save name (the files are named after it). */
data class SavesGame(val game: LibraryGame, val saveName: String)

/** What the Saves page shows, read off the main thread in one go. */
private class SavesData(
    val saves: List<SaveManager.GameSave>,
    val states: List<SaveManager.State>,
    val pictures: Map<Int, ImageBitmap>,
    /** The in-game save's, by the save file's name. */
    val savePictures: Map<String, ImageBitmap>,
    /** Save sync is on and there's a save: when it was last the same at the place (null: not sent yet). */
    val synced: Boolean, val sentAt: Long?,
    val backups: List<SaveManager.Backup>,
    val kept: List<com.joeysretro.joey64.saves.TransferBackups.Copy>,
    val replaced: List<ReplacedStates.Kept>,
    val paks: List<com.joeysretro.joey64.saves.PakFile.Pak>?,
)

private sealed interface SvPopup {
    data object Restore : SvPopup
    data object DeleteSave : SvPopup
    /** With the paks as they were: the page has none any more once the last note is deleted, and the popup says so first. */
    data class Paks(val paks: List<com.joeysretro.joey64.saves.PakFile.Pak>) : SvPopup
    /** Save a copy as (save format mockup 2026-12-25, B4). */
    data object Copy : SvPopup
    /** [fromDelete]: back from Delete's question (B or Keep it), focus on Delete (A8 2026-11-12). */
    data class StateOptions(val state: SaveManager.State, val fromDelete: Boolean = false, val on: String? = null) : SvPopup
    /** Its name (save-states mockup 2026-12-26). */
    data class NameState(val state: SaveManager.State) : SvPopup
    data class DeleteState(val state: SaveManager.State) : SvPopup
    /** A replaced save state's popup (replaced-states mockup A 2026-12-22, screen 2); [fromDelete] as above. */
    data class ReplacedOptions(val state: ReplacedStates.Kept, val fromDelete: Boolean = false) : SvPopup
    data class DeleteReplaced(val state: ReplacedStates.Kept) : SvPopup
    /** Play from here with Hardcore wanted: "Play from this state?" (part B mockup 2026-11-16, screen 5). */
    data class HardcoreState(val state: SaveManager.State) : SvPopup
}

/** The game screen's EXTRA_LOAD_STATE for a state on this page. */
private fun stateLoad(slot: Int) = when (slot) {
    SaveManager.RECOVERY -> com.joeysretro.joey64.MainActivity.STATE_RECOVERY
    else -> com.joeysretro.joey64.MainActivity.STATE_SLOT + slot
}

/** "Mario Tennis" for "Mario Tennis (USA)". */
private fun shortName(t: String) = com.joeysretro.joey64.launcher.library.LibraryArrange.untagged(t)

/**
 * Saves, one page per game, opened from the library (a game's options › Saves; not from the pause menu, 2026-11-08).
 * Mockups 2026-11-08: build_savemgr.py, then build_savemgr2.py, which folds the in-game save
 * into its actions, as it's one file. Left: In-game save (Back up now, Restore a backup with the count, Delete save; grey
 * when there's nothing to act on), then the states that are there (Auto and the older quit saves, Recovery when it's this
 * game's, the slots) with the empty slots in one line. Right: the save's size, date and last backup, or the focused state's
 * picture, size and date. A on a state: Play from here, Delete (asks). States have no Rename (the drawing has none).
 * Below the slots, only when there are any: Replaced save states (replaced-states mockup A, 2026-12-22), the ones an
 * import or another app put another in the place of; A puts one back (the two swap) or in the first empty slot, or deletes it.
 */
@Composable
fun SavesScreen(g: SavesGame, onHints: (List<Hint>) -> Unit, onPlay: (load: String?, casual: Boolean) -> Unit,
                /** The Saves | Screenshots tab row under the header (paksmenu mockup 2026-11-17, screen 2). */
                tabs: (@Composable () -> Unit)? = null,
                /** The library's games and the name each one's save goes by, for a Controller Pak note copied to another game. */
                games: () -> List<LibraryGame> = { emptyList() }, nameOf: suspend (LibraryGame) -> String? = { null }, onClose: () -> Unit) {
    val context = LocalContext.current
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val manager = remember(g.saveName) { SaveManager(context.applicationContext, g.saveName) }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var popup by remember { mutableStateOf<SvPopup?>(null) }
    var focused by remember { mutableStateOf("bu") }
    // Back up now's pop-up (mockup 2026-11-08, build_backupmsg.py): (made a new one, the time it names); 3 s like Profiles loaded.
    var restored by remember { mutableStateOf<Pair<String, Long>?>(null) }
    LaunchedEffect(restored) { if (restored != null) { kotlinx.coroutines.delay(3_000L); restored = null } }
    // Put back's pop-up: (the slot, whether the state that was there is in the list now, its title).
    var putBack by remember { mutableStateOf<Triple<Int, Boolean, Int>?>(null) }
    LaunchedEffect(putBack) { if (putBack != null) { kotlinx.coroutines.delay(3_000L); putBack = null } }
    var backedUp by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    LaunchedEffect(backedUp) { if (backedUp != null) { kotlinx.coroutines.delay(3_000L); backedUp = null } }
    // An action that didn't work (code audit 3, M6 and p2 L7): the same pop-up in the error colour, with what stayed as it was.
    var problem by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(problem) { if (problem != null) { kotlinx.coroutines.delay(3_000L); problem = null } }
    // One action at a time (p2 L6: a second A while a restore or delete ran started another on the same save).
    var working by remember { mutableStateOf(false) }
    // What came of Save a copy as: (it worked, the line).
    var copied by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    LaunchedEffect(copied) { if (copied != null) { kotlinx.coroutines.delay(3_000L); copied = null } }
    val jobs by com.joeysretro.joey64.launcher.storage.SaveFormats.state.collectAsState()
    LaunchedEffect(jobs) {
        when (val j = jobs) {
            is com.joeysretro.joey64.launcher.storage.SaveFormats.State.Copied, is com.joeysretro.joey64.launcher.storage.SaveFormats.State.Failed -> {
                com.joeysretro.joey64.launcher.storage.SaveFormats.take()
                val ok = j is com.joeysretro.joey64.launcher.storage.SaveFormats.State.Copied && j.done.failed.isEmpty() && j.left.isEmpty()
                copied = ok to if (j is com.joeysretro.joey64.launcher.storage.SaveFormats.State.Copied && j.left.isNotEmpty()) leftLine(words, j.left.first())
                    else if (ok) copiedText(words, j) else words.get(R.string.save_copy_failed)
            }
            else -> {}
        }
    }
    val landing = LocalFocusLanding.current
    // Back from a game played from here: its states and save changed.
    LifecycleResumeEffect(Unit) { version++; onPauseOrDispose { } }
    val data by produceState<SavesData?>(null, version) {
        value = withContext(Dispatchers.IO) {
            val states = manager.states()
            val saves = manager.gameSaves()
            SavesData(saves, states,
                states.mapNotNull { st -> st.picture?.let { p -> com.joeysretro.joey64.states.GameStates.decodePreview(p)?.asImageBitmap()?.let { st.slot to it } } }.toMap(),
                saves.mapNotNull { sv -> manager.savePicture(sv)?.let { p -> com.joeysretro.joey64.states.GameStates.decodePicture(p)?.asImageBitmap()?.let { sv.name to it } } }.toMap(),
                saves.isNotEmpty() && com.joeysretro.joey64.sync.SyncCenter.on(context), saves.firstOrNull()?.let { com.joeysretro.joey64.sync.SyncCenter.sentAt(context, it.name) },
                manager.backups(), manager.keptCopies(), manager.replaced(),
                // A running game could write to a pak at the same moment.
                if (com.joeysretro.joey64.MainActivity.gameRunning) null else manager.paks()?.takeIf(::paksUsed))
        }
    }
    // Save sync moved something, or tried to: its row and the save read again.
    val sync by com.joeysretro.joey64.sync.SyncCenter.now.collectAsState()
    LaunchedEffect(sync.turn) { if (sync.turn > 0) version++ }
    val dav = remember(sync.turn) { com.joeysretro.joey64.sync.SyncCenter.dav(context) }
    val syncRow = if (dav != null) words.get(R.string.sync_row, words.get(R.string.sync_place_dav)) else words.get(R.string.sync_row_folder)
    BackHandler { onClose() }
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    // Keyed on the words: the hints follow a language change.
    LaunchedEffect(words, focused) { onHints(listOf(Hint("A", w(if (focused == "sync") R.string.sync_send_now else R.string.hint_select)), Hint("B", w(R.string.hint_back)))) }
    // After each read (a delete or restore changes the rows): the focused row may be gone, so land on the page again, not the rail.
    LaunchedEffect(data) { if (data != null) landing?.arm() }
    fun changed() { popup = null; version++ }
    val name = shortName(com.joeysretro.joey64.launcher.components.gameName(g.game.shown))
    /**
     * [job] off the main thread; false or an exception (a picked folder's permission half gone) shows [failed] with [stays]
     * (string ids; [what] names it in the log).
     */
    fun work(what: String, failed: Int, stays: Int, restoredGame: String? = null, onDone: () -> Unit = {}, job: () -> Boolean) {
        if (working) return
        working = true
        popup = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) { try { job() } catch (e: Exception) { JLog.e("Joey64SavesPage", "$what: $e"); false } }
            working = false
            restored = null
            backedUp = null
            putBack = null
            problem = null
            if (!ok) problem = failed to stays else onDone()
            if (ok && restoredGame != null) restored = restoredGame to System.currentTimeMillis()
            changed()
        }
    }

    /** Names or pins [st]: shown at once in its card, which stays open on [row]; the page reads the states again after. */
    fun label(st: SaveManager.State, to: com.joeysretro.joey64.states.StateLabels.Label, row: String) {
        popup = SvPopup.StateOptions(st.copy(label = to), on = row)
        scope.launch {
            val ok = withContext(Dispatchers.IO) { try { manager.labelState(st.slot, to) } catch (e: Exception) { JLog.e("Joey64SavesPage", "label: $e"); false } }
            if (!ok) (popup as? SvPopup.StateOptions)?.let { if (it.state.slot == st.slot) popup = SvPopup.StateOptions(st, on = row) }
            version++
        }
    }

    val now = System.currentTimeMillis()
    val d = data
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = s.margin).padding(top = 14.dp, bottom = 8.dp)) {
        PageHeader(w(R.string.saves_page_title)) { InfoChip(com.joeysretro.joey64.launcher.components.gameName(g.game.shown)) }
        tabs?.invoke()
        Spacer(Modifier.height(12.dp))
        if (d == null) return@Column
        val hasSave = d.saves.isNotEmpty()
        val count = d.backups.size + d.kept.size
        val hasBackups = count > 0
        // A deleted state's row went: focus goes back to the first row.
        val keys = listOfNotNull("sync".takeIf { d.synced }, "bu", "copy", "pak".takeIf { d.paks != null }, "rs", "del") + d.states.map { "s:${it.slot}" } + d.replaced.map { "r:${it.file}" }
        val at = if (focused in keys) focused else keys.first()
        // The right panel's picture is no taller than leaves room for its lines (Odin 2 Portal 1920x1080: the
        // Last backup line was cut off at the bottom, and the panel has nothing to focus to scroll to it). What the
        // right column holds besides the picture is measured, so the picture takes all the height that's left (a fixed
        // guess left empty space, 2026-11-14).
        BoxWithConstraints(Modifier.weight(1f)) {
        val density = LocalDensity.current
        var rightH by remember { mutableIntStateOf(0) }
        var pictureH by remember { mutableIntStateOf(0) }
        var leftH by remember { mutableIntStateOf(0) }
        val besidePicture = if (rightH > 0) with(density) { (rightH - pictureH).toDp() } else 120.dp
        // One column (a narrow window: TwoColumns stacks them) puts the list above the picture: its height counts too, or
        // the picture took the whole height and its caption went under the help line (2026-12-07, a 475 x 751 dp sweep).
        val stacked = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
        val above = if (stacked) with(density) { leftH.toDp() } else 0.dp
        val pictureMaxW = ((maxHeight - above - besidePicture - 2.dp) * 4f / 3f).coerceAtLeast(80.dp)
        TwoColumns(Modifier.fillMaxSize(), left = { Column(Modifier.onSizeChanged { leftH = it.height }) {
            SectionLabel(w(R.string.saves_page_in_game_save))
            if (d.synced) JoeyRow(syncRow, Modifier.initialFocus(at == "sync"), isNew = true,
                value = if (sync.busy) w(R.string.sync_busy) else d.sentAt?.let { SlotDates.withTime(words, it, now) } ?: w(R.string.sync_not_sent),
                onFocused = { if (it) focused = "sync" }) { if (!sync.busy) com.joeysretro.joey64.sync.SyncCenter.sendAndGet(context) }
            JoeyRow(w(R.string.saves_page_back_up_now), Modifier.initialFocus(at == "bu"), enabled = hasSave,
                onFocused = { if (it) focused = "bu" }) {
                if (hasSave && !working) {
                    working = true
                    scope.launch {
                        val names = withContext(Dispatchers.IO) { try { manager.backUpNow() } catch (e: Exception) { JLog.e("Joey64SavesPage", "back up now: $e"); null } }
                        working = false
                        if (names == null) { problem = R.string.saves_page_cant_back_up to R.string.saves_page_save_as_it_was; changed(); return@launch }
                        val made = names.isNotEmpty()
                        // Nothing new: the save matches its newest backup, whose time the pop-up names.
                        val at = if (made) System.currentTimeMillis() else withContext(Dispatchers.IO) { try { manager.backups().firstOrNull()?.at } catch (e: Exception) { null } } ?: System.currentTimeMillis()
                        backedUp = made to at
                        changed()
                    }
                }
            }
            // The .srm alone: a disk save has no other format.
            val hasSrm = d.saves.any { !it.isDisk }
            JoeyRow(w(R.string.save_copy_row), Modifier.initialFocus(at == "copy"), value = w(R.string.saves_value_opens), enabled = hasSrm, isNew = true,
                onFocused = { if (it) focused = "copy" }) { if (hasSrm && !working) popup = SvPopup.Copy }
            if (d.paks != null) JoeyRow(w(R.string.pak_row), Modifier.initialFocus(at == "pak"), value = w(R.string.saves_value_opens), isNew = true,
                detail = paksLine(words, d.paks), onFocused = { if (it) focused = "pak" }) { if (!working) popup = SvPopup.Paks(d.paks) }
            JoeyRow(w(R.string.saves_page_restore), Modifier.initialFocus(at == "rs"), value = if (hasBackups) w(R.string.saves_page_restore_count, count) else null, enabled = hasBackups,
                onFocused = { if (it) focused = "rs" }) { if (hasBackups) popup = SvPopup.Restore }
            JoeyRow(w(R.string.saves_page_delete_save), Modifier.initialFocus(at == "del"), enabled = hasSave,
                onFocused = { if (it) focused = "del" }) { if (hasSave) popup = SvPopup.DeleteSave }
            SectionLabel(w(R.string.saves_page_states))
            for (st in d.states) {
                JoeyRow(st.row(words), Modifier.initialFocus(at == "s:${st.slot}"), value = SlotDates.withTime(words, st.savedAt, now), pin = st.label.pinned,
                    onFocused = { if (it) focused = "s:${st.slot}" }) { popup = SvPopup.StateOptions(st) }
            }
            SaveManager.emptySlots(words, d.states.map { it.slot }.toSet())?.let {
                Text(it, style = JoeyTheme.type.row, color = c.textFaint, modifier = Modifier.padding(horizontal = s.rowPadH, vertical = 10.dp))
            }
            if (d.replaced.isNotEmpty()) SectionLabel(w(R.string.saves_page_replaced))
            for (k in d.replaced) {
                JoeyRow(SaveManager.stateLabel(words, k.slot), Modifier.initialFocus(at == "r:${k.file}"), value = SlotDates.withTime(words, k.at, now),
                    onFocused = { if (it) focused = "r:${k.file}" }) { popup = SvPopup.ReplacedOptions(k) }
            }
        } }) {
            Column(Modifier.onSizeChanged { rightH = it.height }) {
            SectionLabel(" ")
            val state = d.states.firstOrNull { "s:${it.slot}" == at }
            val old = d.replaced.firstOrNull { "r:${it.file}" == at }
            // Read when focused: there can be many of them.
            val oldPicture by produceState<Pair<String, ImageBitmap?>?>(null, old) {
                if (old != null) value = old.file to withContext(Dispatchers.IO) {
                    try { manager.replacedPicture(old)?.let { com.joeysretro.joey64.states.GameStates.decodePreview(it)?.asImageBitmap() } }
                    catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.surface).border(1.dp, c.border, RoundedCornerShape(8.dp)).padding(10.dp)) {
                val picture = if (old != null) oldPicture?.takeIf { it.first == old.file }?.second else if (state != null) d.pictures[state.slot] else d.saves.firstNotNullOfOrNull { d.savePictures[it.name] }
                Box(Modifier.widthIn(max = pictureMaxW / 0.78f).fillMaxWidth(0.78f).aspectRatio(4f / 3f).onSizeChanged { pictureH = it.height }.clip(RoundedCornerShape(6.dp)).joeyFill(c.chip, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                    if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(painterResource(if (state != null || old != null) R.drawable.ic_camera else R.drawable.ic_device_floppy), contentDescription = null,
                        tint = c.textFaint, modifier = Modifier.size(54.dp))
                }
                Spacer(Modifier.height(8.dp))
                if (old != null) {
                    Text(w(R.string.saves_page_replaced_title, SaveManager.stateLabel(words, old.slot)), style = JoeyTheme.type.rowBold, color = c.text)
                    Text(w(R.string.saves_page_size_when, SaveManager.sizeLabel(words, old.size), w(R.string.saves_page_replaced_when, SlotDates.withTime(words, old.at, now))), style = JoeyTheme.type.note, color = c.textSecondary)
                } else if (state != null) {
                    Text(SaveManager.stateLabel(words, state.slot), style = JoeyTheme.type.rowBold, color = c.text)
                    val marks = listOfNotNull(state.label.name.ifEmpty { null }, w(R.string.state_pinned).takeIf { state.label.pinned })
                    if (marks.isNotEmpty()) Text(marks.joinToString(w(R.string.common_separator)), style = JoeyTheme.type.note, color = c.textSecondary)
                    Text(w(R.string.saves_page_size_when, SaveManager.sizeLabel(words, state.size), SlotDates.withTime(words, state.savedAt, now)), style = JoeyTheme.type.note, color = c.textSecondary)
                } else {
                    // The save the three rows act on (a 64DD disk game's disk save on a line of its own).
                    Text(w(R.string.saves_page_in_game_save), style = JoeyTheme.type.rowBold, color = c.text)
                    if (!hasSave) Text(w(R.string.saves_page_none_yet, name), style = JoeyTheme.type.note, color = c.textSecondary)
                    for (sv in d.saves) {
                        val size = SaveManager.sizeLabel(words, sv.size)
                        val whenAt = SlotDates.withTime(words, sv.modified, now)
                        Text(if (d.saves.size > 1) w(R.string.saves_page_labelled_size_when, sv.label(words), size, whenAt) else w(R.string.saves_page_size_when, size, whenAt),
                            style = JoeyTheme.type.note, color = c.textSecondary)
                    }
                    if (d.kept.isNotEmpty()) Text(w(R.string.saves_pak_count, d.kept.size),
                        style = JoeyTheme.type.note, color = c.textSecondary)
                    d.backups.firstOrNull()?.let {
                        Text(w(R.string.saves_page_last_backup, SlotDates.withTime(words, it.at, now)), style = JoeyTheme.type.note, color = c.textSecondary)
                    }
                    if (at == "sync" && d.sentAt == null && !sync.busy) {
                        Spacer(Modifier.height(6.dp))
                        Text(w(R.string.sync_not_sent), style = JoeyTheme.type.rowBold, color = c.text)
                        Text(w(if (dav != null) R.string.sync_not_sent_dav else R.string.sync_not_sent_line), style = JoeyTheme.type.note, color = c.textSecondary)
                    }
                }
            }
            }
        }
        }
        Spacer(Modifier.height(6.dp))
        val n = d.backups.size
        val (title, text) = when (at) {
            "sync" -> syncRow to if (dav != null) (if (d.sentAt != null) w(R.string.sync_sent_dav, dav.host) else w(R.string.sync_not_sent_dav)) else w(if (d.sentAt != null) R.string.sync_sent_line else R.string.sync_not_sent_line)
            "bu" -> w(R.string.saves_page_back_up_now) to w(if (hasSave) R.string.saves_page_back_up_help else R.string.saves_page_back_up_help_none, name)
            "copy" -> w(R.string.save_copy_row) to w(R.string.save_copy_help_game, name)
            "pak" -> w(R.string.pak_row) to w(R.string.pak_help)
            "rs" -> w(R.string.saves_page_restore) to when {
                d.kept.isNotEmpty() -> w(R.string.saves_pak_help, name, n, d.kept.size)
                !hasBackups -> w(R.string.saves_page_restore_help_none, name)
                !hasSave -> words.plural(R.plurals.saves_page_restore_help_no_save, n, name, n)
                else -> words.plural(R.plurals.saves_page_restore_help, n, n)
            }
            "del" -> w(R.string.saves_page_delete_save) to w(if (hasSave) R.string.saves_page_delete_help else R.string.saves_page_delete_help_none, name)
            in d.replaced.map { "r:${it.file}" } -> SaveManager.stateLabel(words, d.replaced.first { "r:${it.file}" == at }.slot) to w(R.string.saves_page_replaced_help)
            else -> {
                val slot = at.removePrefix("s:").toInt()
                SaveManager.stateLabel(words, slot) to when {
                    slot == SaveManager.RECOVERY -> w(R.string.saves_page_recovery_help)
                    StateSlots.isAuto(slot) -> w(R.string.saves_page_auto_help)
                    else -> w(R.string.saves_page_slot_help)
                }
            }
        }
        DescriptionLine(title, text)
    }
    backedUp?.let { (made, at) ->
        com.joeysretro.joey64.launcher.components.JoeyToast(w(R.string.saves_page_toast),
            w(if (made) R.string.saves_page_backed_up else R.string.saves_page_already_backed_up),
            if (made) w(R.string.saves_page_backed_up_line, name, SlotDates.withTime(words, at, now)) else w(R.string.saves_page_same_as_backup, SlotDates.withTime(words, at, now)),
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    copied?.let { (ok, line) ->
        com.joeysretro.joey64.launcher.components.JoeyToast(w(R.string.saves_page_toast),
            w(R.string.save_copy_row), line, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    restored?.let { (game, at) ->
        com.joeysretro.joey64.launcher.components.JoeyToast(w(R.string.saves_page_toast),
            w(R.string.saves_pak_restored), w(R.string.saves_pak_result, game, SlotDates.withTime(words, at, now)),
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    putBack?.let { (slot, swapped, title) ->
        val label = SaveManager.stateLabel(words, slot)
        com.joeysretro.joey64.launcher.components.JoeyToast(w(R.string.saves_page_toast),
            w(title, label), w(if (swapped) R.string.saves_page_put_done_swapped else R.string.saves_page_put_done_empty),
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    problem?.let { (what, line) ->
        com.joeysretro.joey64.launcher.components.JoeyToast(w(R.string.saves_page_toast), w(what), if (line == R.string.saves_pak_failed) w(line) else w(line, name),
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    }

    val hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_close)))
    when (val p = popup) {
        null -> {}
        SvPopup.Restore -> {
            val list = d?.backups.orEmpty()
            val kept = d?.kept.orEmpty()
            var focusedCopy by remember { mutableStateOf(kept.firstOrNull()?.takeIf { list.isEmpty() }) }
            val both = list.map { it.of }.distinct().size > 1
            JoeyDialog(onDismiss = { popup = null }, hints = listOf(Hint("A", w(R.string.hint_restore)), Hint("B", w(R.string.hint_close))), width = 470.dp) {
                Column {
                    PopupTitle(w(R.string.saves_page_restore), focusedCopy?.let { w(R.string.saves_pak_before, it.pick.tag) }
                        ?: w(R.string.saves_page_restore_sub))
                    list.forEachIndexed { i, b ->
                        JoeyRow(SlotDates.withTime(words, b.at, now), if (i == 0) Modifier.initialFocus() else Modifier, value = SaveManager.sizeLabel(words, b.size),
                            onFocused = { if (it) focusedCopy = null },
                            detail = if (both) SaveManager.GameSave(b.of, 0, 0).label(words) else null) {
                            work("Couldn't restore", R.string.saves_page_cant_restore, R.string.saves_page_save_as_it_was) { manager.restore(b) }
                        }
                    }
                    if (kept.isNotEmpty()) SectionLabel(w(R.string.saves_pak_group))
                    kept.forEachIndexed { i, copy ->
                        JoeyRow(copy.pick.tag, if (i == 0 && list.isEmpty()) Modifier.initialFocus() else Modifier,
                            value = SaveManager.sizeLabel(words, copy.size),
                            detail = w(R.string.saves_pak_detail, SlotDates.withTime(words, copy.at, now)),
                            onFocused = { if (it) focusedCopy = copy }) {
                            work("Could not restore Transfer Pak copy", R.string.saves_page_cant_restore,
                                R.string.saves_pak_failed, copy.pick.tag) { manager.restoreCopy(copy) }
                        }
                    }
                }
            }
        }
        SvPopup.Copy -> SaveCopyFlow(g.saveName, { text, busy -> if (text != null && !busy) copied = false to text }) { popup = null }
        is SvPopup.Paks -> d?.let {
            PakFlow(g, manager, p.paks, games, nameOf, onChanged = { version++ },
                onBackups = if (d.backups.isEmpty()) null else ({ popup = SvPopup.Restore })) { popup = null }
        }
        SvPopup.DeleteSave -> JoeyDialog(onDismiss = { popup = null }, hints = hints, width = 470.dp) {
            Column {
                PopupTitle(w(R.string.saves_page_delete_save_title, name), w(R.string.saves_page_delete_save_sub))
                JoeyOption(w(R.string.saves_page_keep_it), Modifier.initialFocus()) { popup = null }
                JoeyOption(w(R.string.saves_page_delete)) {
                    work("Couldn't delete the save", R.string.saves_page_cant_delete_save, R.string.saves_page_still_there) { d?.saves.orEmpty().map { com.joeysretro.joey64.sync.SyncCenter.deleted(context, it.name); manager.delete(it) }.all { it } }
                }
            }
        }
        is SvPopup.StateOptions -> JoeyDialog(onDismiss = { popup = null }, hints = hints, width = if (p.state.canLabel) 470.dp else 330.dp) {
            Column {
                val date = SlotDates.withTime(words, p.state.savedAt, now)
                PopupTitle(SaveManager.stateLabel(words, p.state.slot), if (!p.state.canLabel) null
                    else if (p.state.label.name.isEmpty()) date else p.state.label.name + w(R.string.common_separator) + date)
                JoeyRow(w(R.string.saves_page_play_from_here), Modifier.initialFocus(!p.fromDelete && p.on == null), detail = w(R.string.saves_page_play_from_here_detail)) {
                    if (com.joeysretro.joey64.achievements.RaHardcore.wanted(context)) { popup = SvPopup.HardcoreState(p.state); return@JoeyRow }
                    popup = null
                    onPlay(stateLoad(p.state.slot), false)
                }
                if (p.state.canLabel) StateLabelRows(p.state.label, p.on, isNew = true, onName = { popup = SvPopup.NameState(p.state) }) { pin ->
                    label(p.state, p.state.label.copy(pinned = pin), "pin")
                }
                PopupDivider()
                JoeyOption(w(R.string.saves_page_delete), Modifier.initialFocus(p.fromDelete)) { popup = SvPopup.DeleteState(p.state) }
            }
        }
        is SvPopup.NameState -> StateNamePopup(SaveManager.stateLabel(words, p.state.slot), p.state.label.name, onDismiss = { popup = SvPopup.StateOptions(p.state, on = "name") }) {
            label(p.state, p.state.label.copy(name = com.joeysretro.joey64.states.StateLabels.clean(it)), "name")
        }
        is SvPopup.ReplacedOptions -> JoeyDialog(onDismiss = { popup = null }, hints = hints, width = 470.dp) {
            Column {
                val label = SaveManager.stateLabel(words, p.state.slot)
                val there = d?.states.orEmpty().map { it.slot }
                val full = p.state.slot in there
                val empty = ReplacedStates.firstEmpty(there)
                PopupTitle(w(R.string.saves_page_replaced_title, label), w(R.string.saves_page_replaced_when, SlotDates.withTime(words, p.state.at, now)))
                fun put(into: Int, mayReplace: Boolean) = work("Couldn't put a replaced save state back", R.string.saves_page_cant_put, R.string.saves_page_nothing_changed,
                    onDone = { focused = "s:$into"; putBack = Triple(into, mayReplace, when {
                        into != p.state.slot -> R.string.saves_page_put_done_other
                        StateSlots.isAuto(into) -> R.string.saves_page_put_done_auto
                        else -> R.string.saves_page_put_done
                    }) }) { manager.putReplaced(p.state, into, mayReplace) }
                // A pinned state stays where it is.
                val held = d?.states.orEmpty().any { it.slot == p.state.slot && it.label.pinned }
                JoeyRow(w(if (StateSlots.isAuto(p.state.slot)) R.string.saves_page_put_back_auto else R.string.saves_page_put_back, label), Modifier.initialFocus(!p.fromDelete), enabled = !held, pin = held, detail = w(if (full) R.string.saves_page_put_back_swaps else R.string.saves_page_put_back_empty)) { put(p.state.slot, full) }
                if (empty != null && empty != p.state.slot) JoeyRow(w(R.string.saves_page_put_in, SaveManager.stateLabel(words, empty)),
                    detail = if (full) w(R.string.saves_page_put_in_detail, label) else w(R.string.saves_page_put_in_first)) { put(empty, false) }
                PopupDivider()
                JoeyOption(w(R.string.saves_page_delete), Modifier.initialFocus(p.fromDelete)) { popup = SvPopup.DeleteReplaced(p.state) }
            }
        }
        is SvPopup.DeleteReplaced -> JoeyDialog(onDismiss = { popup = SvPopup.ReplacedOptions(p.state, fromDelete = true) },
            hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_back))), width = 470.dp) {
            Column {
                PopupTitle(w(R.string.saves_page_delete_replaced_title, SaveManager.stateLabel(words, p.state.slot)), w(R.string.saves_page_delete_state_sub))
                JoeyOption(w(R.string.saves_page_keep_it), Modifier.initialFocus()) { popup = SvPopup.ReplacedOptions(p.state, fromDelete = true) }
                JoeyOption(w(R.string.saves_page_delete)) {
                    work("Couldn't delete a replaced save state", R.string.saves_page_cant_delete_state, R.string.saves_page_still_there) { manager.deleteReplaced(p.state) }
                }
            }
        }
        is SvPopup.HardcoreState -> PlayFromStateCard(w(R.string.saves_page_state_when, SaveManager.stateLabel(words, p.state.slot), SlotDates.withTime(words, p.state.savedAt, System.currentTimeMillis()))) { how ->
            popup = if (how == null) SvPopup.StateOptions(p.state) else null
            when (how) {
                HardcoreStart.Casual -> onPlay(stateLoad(p.state.slot), true)
                HardcoreStart.Fresh -> onPlay(null, false)
                null -> {}
            }
        }
        is SvPopup.DeleteState -> JoeyDialog(onDismiss = { popup = SvPopup.StateOptions(p.state, fromDelete = true) },
            hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_back))), width = 470.dp) {
            Column {
                PopupTitle(w(R.string.saves_page_delete_state_title, p.state.title(words)), w(R.string.saves_page_delete_state_sub))
                JoeyOption(w(R.string.saves_page_keep_it), Modifier.initialFocus()) { popup = SvPopup.StateOptions(p.state, fromDelete = true) }
                JoeyOption(w(R.string.saves_page_delete)) {
                    work("Couldn't delete the save state", R.string.saves_page_cant_delete_state, R.string.saves_page_still_there) { manager.deleteState(p.state.slot) }
                }
            }
        }
    }
}
