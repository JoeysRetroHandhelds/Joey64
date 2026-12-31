package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import android.view.KeyEvent
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PopupTitleTurn
import com.joeysretro.joey64.launcher.components.ThinBar
import com.joeysretro.joey64.launcher.components.gameName
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.saves.PakChange
import com.joeysretro.joey64.saves.PakFile
import com.joeysretro.joey64.saves.SaveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether a game has written to a pak: the Saves page's row is there. */
internal fun paksUsed(paks: List<PakFile.Pak>) = paks.any { it == PakFile.Damaged || it is PakFile.Good && it.used > 0 }

/** "Player 1: 2 notes, 56 of 123 pages", one for each pak with something on it. */
internal fun paksLine(words: Words, paks: List<PakFile.Pak>): String = paks.mapIndexedNotNull { i, p ->
    when {
        p == PakFile.Damaged -> words.get(R.string.pak_row_damaged, i + 1)
        p is PakFile.Good && p.used > 0 -> words.get(R.string.pak_row_player, i + 1, words.plural(R.plurals.pak_notes, p.notes.size, p.notes.size), p.used, PakFile.PAGES)
        else -> null
    }
}.joinToString(words.get(R.string.common_separator))

/** A pak's right side in Copy to, and whether the note can go there. */
internal fun pakPlace(words: Words, pak: PakFile.Pak, note: PakFile.Note): Pair<String, Boolean> = when (PakFile.refuses(pak, note)) {
    PakFile.No.Same -> words.get(R.string.pak_has_it) to false
    PakFile.No.Full -> words.get(R.string.pak_full) to false
    PakFile.No.Damaged -> words.get(R.string.pak_unreadable) to false
    PakFile.No.Room -> (note.pages - (pak as PakFile.Good).free).let { words.plural(R.plurals.pak_short, it, it) to false }
    null -> (if (pak is PakFile.Good) words.get(R.string.pak_free, pak.free) else words.get(R.string.pak_new)) to true
}

/**
 * The other games [note] can go to: first those that look for it (a game finds its notes by its own code, which also tells
 * the region), then the same game's other versions, then the rest by name.
 */
internal fun pakGames(games: List<LibraryGame>, mine: LibraryGame, note: PakFile.Note): List<LibraryGame> = games.filter { it.id != mine.id }
    .sortedWith(compareBy({ when { it.headerId == note.game -> 0; it.headerId?.take(3) == note.game.take(3) -> 1; else -> 2 } }, { it.shown.lowercase() }))

private sealed interface PakStep {
    data object Pak : PakStep
    data class Note(val note: PakFile.Note, val on: String = "copy") : PakStep
    data class CopyTo(val note: PakFile.Note, val fromGames: Boolean = false) : PakStep
    data class Games(val note: PakFile.Note) : PakStep
    data class Delete(val note: PakFile.Note) : PakStep
}

/**
 * A game's Controller Paks (drawing 2026-12-27): the four players' notes with the pages they take; a note is copied to
 * another player's pak or the same player's in another game, or deleted. The save as it is is kept as a backup before
 * every change, a pak that can't be read is only shown. [onBackups] opens Restore a backup, null when there are none.
 */
@Composable
internal fun PakFlow(g: SavesGame, manager: SaveManager, start: List<PakFile.Pak>, games: () -> List<LibraryGame>, nameOf: suspend (LibraryGame) -> String?,
                     onChanged: () -> Unit, onBackups: (() -> Unit)?, onClose: () -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val scope = rememberCoroutineScope()
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    var paks by remember { mutableStateOf<List<PakFile.Pak>?>(start) }
    var player by remember { mutableIntStateOf(start.indexOfFirst { it is PakFile.Good && it.used > 0 || it == PakFile.Damaged }.coerceAtLeast(0)) }
    var step by remember { mutableStateOf<PakStep>(PakStep.Pak) }
    var landOn by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val gameTitle = gameName(g.game.shown)
    val back = Hint("B", w(R.string.hint_back))
    val select = Hint("A", w(R.string.hint_select))
    fun pages(n: Int) = words.plural(R.plurals.pak_pages, n, n)

    fun run(note: PakFile.Note, ok: String, job: () -> PakChange.Done) {
        if (working) return
        working = true
        scope.launch {
            val done = withContext(Dispatchers.IO) { job() }
            // A failed read keeps the last list: nothing on it can be changed unless the pak still has it.
            withContext(Dispatchers.IO) { manager.paks() }?.let { paks = it }
            said = when (done) {
                PakChange.Done.Ok -> ok
                PakChange.Done.InPlay -> w(R.string.pak_in_play)
                PakChange.Done.Same -> w(R.string.pak_said_has_it, note.name)
                PakChange.Done.Full -> w(R.string.pak_said_full)
                PakChange.Done.Room, PakChange.Done.Damaged, PakChange.Done.Failed -> w(R.string.pak_failed)
            }
            landOn = note.index
            step = PakStep.Pak
            working = false
            onChanged()
        }
    }

    when (val st = step) {
        PakStep.Pak -> {
            val pak = paks?.getOrNull(player) ?: PakFile.Unused
            val notes = (pak as? PakFile.Good)?.notes.orEmpty()
            fun turn(by: Int) { if (!working) { player = (player + by).mod(4); said = null; landOn = 0 } }
            JoeyDialog(onDismiss = onClose, width = 470.dp,
                hints = listOfNotNull(Hint("A", w(if (pak == PakFile.Damaged) R.string.hint_select else R.string.pak_hint_note)).takeIf { notes.isNotEmpty() || pak == PakFile.Damaged && onBackups != null },
                    Hint("L/R", w(R.string.pak_hint_player)), back),
                onPadButton = { when (it) { KeyEvent.KEYCODE_BUTTON_L1 -> turn(-1); KeyEvent.KEYCODE_BUTTON_R1 -> turn(1) } },
                onHintTap = { if (it == "L/R") turn(1) }) {
                Column(Modifier.onPreviewKeyEvent { e ->
                    // A remote has no L and R.
                    val k = e.nativeKeyEvent
                    val by = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> return@onPreviewKeyEvent false }
                    if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) turn(by)
                    true
                }) {
                    PopupTitleTurn(w(R.string.pak_title, player + 1), gameTitle, w(R.string.pak_player_before), w(R.string.pak_player_after)) { turn(it) }
                    // A landing of its own for each pak: the popup's is used once, and the next pak then had nothing lit.
                    key(player, notes.size, pak == PakFile.Damaged) { CompositionLocalProvider(LocalFocusLanding provides remember { FocusLanding() }) {
                        if (pak == PakFile.Damaged) {
                            Text(buildAnnotatedString {
                                withStyle(SpanStyle(color = c.value, fontWeight = FontWeight.Bold)) { append(w(R.string.pak_damaged)) }
                                append(" " + w(R.string.pak_damaged_text))
                                if (onBackups != null) append(" " + w(R.string.pak_damaged_older))
                            }, style = JoeyTheme.type.small, color = c.text, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp).fillMaxWidth()
                                .background(c.chip, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
                            JoeyRow(w(R.string.pak_backups), Modifier.initialFocus(), value = w(R.string.saves_value_opens), enabled = onBackups != null) { onBackups?.invoke() }
                        } else {
                            val used = (pak as? PakFile.Good)?.used ?: 0
                            ThinBar(used / PakFile.PAGES.toFloat(), Modifier.padding(horizontal = s.rowPadH, vertical = 4.dp).fillMaxWidth(), height = 6.dp)
                            Text(w(R.string.pak_used, used, PakFile.PAGES, PakFile.PAGES - used), style = JoeyTheme.type.note, color = c.textSecondary,
                                modifier = Modifier.padding(horizontal = s.rowPadH).padding(bottom = 6.dp))
                            val at = notes.indexOfFirst { it.index >= landOn }.takeIf { it >= 0 } ?: notes.lastIndex
                            notes.forEachIndexed { i, n ->
                                JoeyRow(n.name, Modifier.initialFocus(i == at), value = pages(n.pages)) { said = null; step = PakStep.Note(n) }
                            }
                            if (notes.isEmpty()) {
                                // Nothing to select: the note holds the focus, so L, R and B keep reaching the popup.
                                val here = remember { FocusRequester() }
                                LaunchedEffect(Unit) { try { here.requestFocus() } catch (_: IllegalStateException) {} }
                                Text(w(if (used > 0) R.string.pak_empty_used else R.string.pak_empty), style = JoeyTheme.type.note, color = c.textDim,
                                    modifier = Modifier.focusRequester(here).focusable().padding(horizontal = s.rowPadH, vertical = 6.dp))
                            }
                        }
                    } }
                    said?.let { PopupNote(it) }
                }
            }
        }
        is PakStep.Note -> JoeyDialog(onDismiss = { landOn = st.note.index; step = PakStep.Pak }, hints = listOf(select, back), width = 470.dp) {
            Column {
                PopupTitle(st.note.name, pages(st.note.pages) + w(R.string.common_separator) + w(R.string.controls_player_n, player + 1))
                JoeyRow(w(R.string.pak_copy_to), Modifier.initialFocus(st.on == "copy"), value = w(R.string.saves_value_opens)) { step = PakStep.CopyTo(st.note) }
                JoeyOption(w(R.string.saves_page_delete), Modifier.initialFocus(st.on == "del")) { step = PakStep.Delete(st.note) }
            }
        }
        is PakStep.CopyTo -> {
            val others = (0 until 4).filter { it != player }
            val places = others.map { it to pakPlace(words, paks?.getOrNull(it) ?: PakFile.Unused, st.note) }
            JoeyDialog(onDismiss = { if (!working) step = PakStep.Note(st.note) }, hints = listOf(select, back), width = 470.dp) {
                Column {
                    PopupTitle(w(R.string.pak_copy_title, st.note.name), pages(st.note.pages))
                    val first = if (st.fromGames) -1 else places.indexOfFirst { it.second.second }
                    places.forEachIndexed { i, (p, place) ->
                        JoeyRow(w(R.string.controls_player_n, p + 1), Modifier.initialFocus(i == first), value = place.first, enabled = place.second) {
                            if (place.second) run(st.note, w(R.string.pak_copied, st.note.name, w(R.string.controls_player_n, p + 1))) { manager.copyNote(player, st.note, g.saveName, p) }
                        }
                    }
                    JoeyRow(w(R.string.pak_other_game), Modifier.initialFocus(first < 0), value = w(R.string.saves_value_opens), detail = w(R.string.pak_other_game_detail)) {
                        if (!working) step = PakStep.Games(st.note)
                    }
                }
            }
        }
        is PakStep.Games -> {
            val list by produceState<List<LibraryGame>?>(null) { value = withContext(Dispatchers.IO) { pakGames(games(), g.game, st.note) } }
            val saved by produceState<Set<String>?>(null) { value = withContext(Dispatchers.IO) { manager.savedFiles() } }
            // The name each game's save goes by and the pak there, read as its row comes into view; null: its ROM can't be opened.
            val found = remember { mutableStateMapOf<Long, Pair<String, PakFile.Pak>?>() }
            JoeyDialog(onDismiss = { if (!working) step = PakStep.CopyTo(st.note, fromGames = true) }, hints = listOf(select, back), width = 470.dp) {
                Column {
                    PopupTitle(w(R.string.pak_copy_title, st.note.name), pages(st.note.pages) + w(R.string.common_separator) + w(R.string.controls_player_n, player + 1))
                    val all = list
                    when {
                        all == null -> PopupNote(w(R.string.games_for_reading))
                        all.isEmpty() -> PopupNote(w(R.string.games_for_no_games))
                        else -> LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(all, key = { it.id }) { game ->
                                val files = saved
                                LaunchedEffect(game.id, files) {
                                    if (files == null || game.id in found) return@LaunchedEffect
                                    found[game.id] = withContext(Dispatchers.IO) {
                                        nameOf(game)?.let { it to if ("$it.srm" in files) manager.pakIn(it, player) else PakFile.Unused }
                                    }
                                }
                                val place = found[game.id]?.let { pakPlace(words, it.second, st.note) } ?: (w(R.string.pak_unreadable) to false).takeIf { game.id in found }
                                val title = gameName(game.shown)
                                JoeyRow(title, if (game == all.first()) Modifier.initialFocus() else Modifier, value = place?.first, enabled = place?.second != false) {
                                    val to = found[game.id]?.first
                                    if (to != null && place?.second == true) run(st.note, w(R.string.pak_copied, st.note.name, title)) { manager.copyNote(player, st.note, to, player) }
                                }
                            }
                        }
                    }
                }
            }
        }
        is PakStep.Delete -> JoeyDialog(onDismiss = { if (!working) step = PakStep.Note(st.note, on = "del") }, hints = listOf(select, back), width = 470.dp) {
            Column {
                PopupTitle(w(R.string.pak_delete_title, st.note.name), words.plural(R.plurals.pak_delete_sub, st.note.pages, st.note.pages))
                JoeyOption(w(R.string.hint_cancel), Modifier.initialFocus()) { if (!working) step = PakStep.Note(st.note, on = "del") }
                JoeyOption(w(R.string.saves_page_delete)) { run(st.note, w(R.string.pak_deleted, st.note.name)) { manager.deleteNote(player, st.note) } }
            }
        }
    }
}
