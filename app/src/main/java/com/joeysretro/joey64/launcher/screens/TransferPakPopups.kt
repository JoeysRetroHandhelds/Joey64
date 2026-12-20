package com.joeysretro.joey64.launcher.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.compose.foundation.layout.size
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Transfer Pak setup (approved paks mockup 2026-11-08, scratchpad build_paks2.py / paks2_mock.png, "Approve as drawn",
 * screen 4): the Game Boy game and its save for one game. B is Done.
 */
@Composable
internal fun TransferSetupPopup(gameTitle: String, setup: PlayerSetup, row: String, onDismiss: () -> Unit,
                                onGame: () -> Unit, onSave: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.paks_transfer), stringResource(R.string.tpak_setup_sub, gameTitle))
            JoeyRow(stringResource(R.string.tpak_row_game), Modifier.initialFocus(row == "game"),
                value = (setup.gbGame?.let { GameBoyFiles.title(it.name) } ?: stringResource(R.string.controls_none)) + "  â€º", onClick = onGame)
            JoeyRow(stringResource(R.string.tpak_row_save), Modifier.initialFocus(row == "save"),
                value = (setup.gbSave?.name ?: stringResource(R.string.tpak_new_save)) + "  â€º", onClick = onSave)
            PopupNote(stringResource(R.string.tpak_setup_note))
        }
    }
}

/**
 * Screen 5: the Game Boy games ([games]) or saves found ([GameBoyFiles.scan]: the ROM folders and the Game Boy folders),
 * None (New save for saves), Choose a file (Android's picker; only where the screen can open it, so not over a paused
 * game) and Game Boy folders ([onFolders]). [onPick] gets the pick and, for a game, the save that goes with it by default
 * (same name, .sav first); null is None.
 *
 * Approved Game Boy folder mockup 2026-11-08 (scratchpad build_gbfolder.py / gbfolder_mock.png, "Approve as drawn"):
 * with nothing found, the first row is Choose your Game Boy folder (the picker opens at the folder above the ROM folder)
 * or Choose your saves folder (it opens at RetroArch's saves folder); after a pick the lists fill and the folder row moves
 * to the end as Game Boy folders. A game's save list shows only the saves named like the game, with where each one is.
 */
@Composable
internal fun GameBoyListPopup(games: Boolean, setup: PlayerSetup,
                              /** The Game Boy games this N64 game takes ([com.joeysretro.joey64.controls.TransferPakDb]); null: any. */
                              group: String? = null, n64Title: String = "",
                              onDismiss: () -> Unit, onFolders: () -> Unit,
                              onDefaultSave: (GameBoyFiles.Found) -> Unit = {},
                              onPick: (GameBoyFiles.Found?, GameBoyFiles.Found?) -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    // Rows that change after a scan (the folder row, the pick) take focus again (the popup's landing).
    val landing = LocalFocusLanding.current
    var scanned by remember { mutableStateOf(0) }
    // The last scan shows at once, so the popup opens with its rows in and focus already on the ticked one
    // (2026-11-17: it opened on Lookingâ€¦, then scrolled to the highlighted row on screen); the new scan replaces it.
    var found by remember { mutableStateOf(lastGameBoyScan) }
    var gbFolders by remember { mutableStateOf<List<String>>(emptyList()) }
    var romFolders by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(scanned) {
        val s = SettingsStore(context).settings.first()
        gbFolders = s.gbFolders.sorted(); romFolders = s.romFolders.sorted()
        val f = scanGameBoy(context)
        lastGameBoyScan = f
        if (f != found) { found = f; landing?.arm() }
        // A saves folder just picked, the game on New save: its same-name save is picked, as picking the game does.
        val game = setup.gbGame
        if (scanned > 0 && !games && game != null && setup.gbSave == null) GameBoyFiles.saveFor(game, f.saves)?.let(onDefaultSave)
    }
    val canPick = LocalActivityResultRegistryOwner.current != null
    val picker = if (canPick) rememberGbFolderPicker { scanned++ } else null
    val current = if (games) setup.gbGame else setup.gbSave
    val game = setup.gbGame
    // Only the Game Boy games this game takes, and only their saves (2026-11-17).
    val fitting = found?.games?.filter { com.joeysretro.joey64.controls.TransferPakDb.fits(group, it.name) }
    val inFolders = found?.let { f ->
        if (games) fitting.orEmpty()
        else if (game != null) f.saves.filter { GameBoyFiles.namedLike(it.name, GameBoyFiles.title(game.name)) }
        else if (group != null) f.saves.filter { sv -> fitting.orEmpty().any { GameBoyFiles.namedLike(sv.name, GameBoyFiles.title(it.name)) } }
        else f.saves
    }
    // Games found, none of them this game's: say so, rather than "can't see your games".
    val noneFit = group != null && found?.let { if (games) it.games.isNotEmpty() else it.saves.isNotEmpty() } == true
    // A file picked elsewhere isn't in the folders: it still shows, ticked.
    val list = inFolders?.let { l -> if (current != null && l.none { it.uri == current.uri }) listOf(current) + l else l }
    // Nothing in the folders (a file picked elsewhere doesn't count): the folder row comes first.
    val none = inFolders?.isEmpty() == true
    fun pick(f: GameBoyFiles.Found?) {
        if (!games) { onPick(f, null); return }
        onPick(f, f?.let { GameBoyFiles.saveFor(it, found?.saves.orEmpty()) })
    }
    val subtitle = when {
        found == null -> null
        none && noneFit -> if (games) words.get(R.string.tpak_none_fit_games, n64Title) else words.get(R.string.tpak_none_fit_saves, n64Title)
        none -> if (games) words.get(R.string.tpak_none_games) else words.get(R.string.tpak_none_saves)
        !games && game != null -> words.get(R.string.tpak_for_game, GameBoyFiles.title(game.name))
        else -> words.get(R.string.tpak_from, fromLabel(context, words, found!!, list.orEmpty()))
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))), width = 470.dp) {
        val scroll = rememberScrollState()
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(scroll)) {
            PopupTitle(if (games) words.get(R.string.tpak_row_game) else words.get(R.string.tpak_row_save), subtitle)
            if (found == null) PopupNote(words.get(R.string.tpak_looking))
            else if (none && picker != null) JoeyRow(if (games) words.get(R.string.tpak_choose_gb_folder) else words.get(R.string.tpak_choose_saves_folder), Modifier.initialFocus(true),
                detail = if (games) words.get(R.string.tpak_choose_gb_folder_detail)
                    else words.get(R.string.tpak_choose_saves_folder_detail)) {
                picker.launch(if (games) gamesPickerStart(context, romFolders) else SAVES_START)
            }
            for (f in list.orEmpty()) {
                val on = f.uri == current?.uri
                JoeyRow(if (games) GameBoyFiles.title(f.name) else f.name, Modifier.initialFocus(on && !none),
                    detail = if (games) null else found?.from?.get(f.uri)?.let { pathLabel(context, words, it) },
                    trailing = if (on) { _ -> TickMark() } else null) { pick(f) }
            }
            if (!none) PopupDivider()
            JoeyRow(if (games) words.get(R.string.controls_none) else words.get(R.string.tpak_new_save), Modifier.initialFocus(current == null && !(none && picker != null)),
                detail = if (games) words.get(R.string.tpak_none_detail) else words.get(R.string.tpak_new_save_detail),
                trailing = if (current == null) { _ -> TickMark() } else null) { pick(null) }
            if (canPick) ChooseFileRow(games) { pick(it) }
            if (gbFolders.isNotEmpty()) JoeyRow(words.get(R.string.tpak_folders),
                value = (if (gbFolders.size == 1) placeLabel(context, words, gbFolders[0]) else words.plural(R.plurals.tpak_folders_n, gbFolders.size, gbFolders.size)) + "  â€º", onClick = onFolders)
        }
    }
}

/**
 * Game Boy folders (approved Game Boy folder mockup 2026-11-08, screen 5): the folders picked for Game Boy games and saves,
 * and Add a folder. A on one asks to remove it: only Joey64's permission goes, nothing in it is deleted.
 */
@Composable
internal fun GameBoyFoldersPopup(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    val scope = rememberCoroutineScope()
    val store = remember { SettingsStore(context) }
    var scanned by remember { mutableStateOf(0) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var places by remember { mutableStateOf<Map<String, GameBoyFiles.Place>>(emptyMap()) }
    var removing by remember { mutableStateOf<String?>(null) }
    var reconnect by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var romFolders by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(scanned) {
        val s = store.settings.first()
        folders = s.gbFolders.sorted(); romFolders = s.romFolders.sorted()
        places = scanGameBoy(context).places
    }
    val canPick = LocalActivityResultRegistryOwner.current != null
    val picker = if (canPick) rememberGbFolderPicker(reconnect) { reconnect = null; scanned++ } else null
    removing?.let { tree ->
        val name = placeLabel(context, words, tree)
        JoeyDialog(onDismiss = { removing = null }, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))), width = 470.dp) {
            Column {
                val lost = picker != null && places[tree]?.readable == false
                if (lost) PopupTitle(name, words.get(R.string.tpak_cant_read))
                else PopupTitle(words.get(R.string.tpak_remove_title, name), words.get(R.string.tpak_remove_sub))
                if (lost && picker != null) {
                    JoeyRow(words.get(R.string.problem_lost_choose_again)) {
                        reconnect = tree
                        removing = null
                        picker.launch(gamesPickerStart(context, romFolders))
                    }
                }
                JoeyRow(words.get(R.string.tpak_keep_it), Modifier.initialFocus(true)) { removing = null }
                JoeyRow(words.get(R.string.tpak_remove)) {
                    removing = null
                    scope.launch {
                        store.removeGbFolder(tree)
                        lastGameBoyScan = null
                        // A ROM folder or the data folder may be the same folder: its grant stays.
                        RomFolders.releaseIfUnused(context, tree)
                        JLog.i("Joey64GameBoy", "Game Boy folder removed")
                        scanned++
                    }
                }
            }
        }
        return
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.tpak_folders), words.get(R.string.tpak_folders_sub))
            folders?.forEachIndexed { i, tree ->
                JoeyRow(placeLabel(context, words, tree), Modifier.initialFocus(i == 0), detail = placeDetail(words, places[tree])) { removing = tree }
            }
            if (picker != null) JoeyRow(words.get(R.string.tpak_add_folder), Modifier.initialFocus(folders?.isEmpty() == true)) { reconnect = null; picker.launch(gamesPickerStart(context, romFolders)) }
        }
    }
}

/** RetroArch's saves folder on internal storage, where it keeps them by default: where Choose your saves folder opens. */
private val SAVES_START: Uri = DocumentsContract.buildDocumentUri(RomFolders.EXTERNAL_STORAGE, "primary:RetroArch/saves")

/** Where Choose your Game Boy folder opens: the folder above the first ROM folder (ROMs, beside n64), else the ROM picker's start. */
private fun gamesPickerStart(context: Context, romFolders: List<String>): Uri {
    val docId = romFolders.firstOrNull()?.let { try { DocumentsContract.getTreeDocumentId(it.toUri()) } catch (e: Exception) { null } }
    if (docId != null && docId.contains('/')) return DocumentsContract.buildDocumentUri(RomFolders.EXTERNAL_STORAGE, docId.substringBeforeLast('/'))
    return RomFolders.initialPickerUri(context)
}

/** Android's folder picker for a Game Boy folder: read only, the grant kept, the folder added to the list. */
@Composable
private fun rememberGbFolderPicker(previous: String? = null, onAdded: () -> Unit): androidx.activity.compose.ManagedActivityResultLauncher<Uri?, Uri?> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val landing = LocalFocusLanding.current
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        landing?.arm()
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val hadGrant = try {
                context.contentResolver.persistedUriPermissions.any { it.uri == uri }
            } catch (_: SecurityException) { true }
            val readable = withContext(Dispatchers.IO) {
                try {
                    RomFolders.keep(context, uri, write = false)
                    RomFolders.readableNow(context, uri)
                } catch (_: Exception) { false }
            }
            SettingsStore(context).addGbFolder(uri.toString(), previous, readable)
            if (!readable) {
                if (!hadGrant) RomFolders.releaseIfUnused(context, uri.toString())
                android.widget.Toast.makeText(context, R.string.tpak_cant_read, android.widget.Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (previous != null && previous != uri.toString()) RomFolders.releaseIfUnused(context, previous)
            lastGameBoyScan = null
            JLog.i("Joey64GameBoy", "Game Boy folder added")
            onAdded()
        }
    }
}

/** The last Game Boy scan in this process: the lists open with it while a new one runs. */
@Volatile private var lastGameBoyScan: GameBoyFiles.Scan? = null

/** Scans the ROM folders and the Game Boy folders, off the main thread. */
private suspend fun scanGameBoy(context: Context): GameBoyFiles.Scan {
    val s = SettingsStore(context).settings.first()
    return withContext(Dispatchers.IO) {
        GameBoyFiles.scan(context, s.romFolders.sorted().map { it.toUri() }, s.gbFolders.sorted().map { it.toUri() })
    }
}

/** "SD card â€º ROMs": a picked folder, with its storage. */
private fun placeLabel(context: Context, words: Words, tree: String): String = try {
    FolderNames.of(context, tree.toUri()).let { (listOf(it.place) + it.folders).joinToString(" â€º ") }
} catch (e: Exception) { words.get(R.string.tpak_picked_folder) }

/** "RetroArch â€º saves â€º Gambatte": where a found file is, without its storage. */
private fun pathLabel(context: Context, words: Words, from: GameBoyFiles.From): String = try {
    val f = FolderNames.of(context, from.tree.toUri())
    (f.folders + listOfNotNull(from.sub.ifEmpty { null })).ifEmpty { listOf(f.place) }.joinToString(" â€º ")
} catch (e: Exception) { words.get(R.string.tpak_picked_folder) }

/** "SD card â€º ROMs â€º gb and gbc": the folders [shown] came from. */
private fun fromLabel(context: Context, words: Words, scan: GameBoyFiles.Scan, shown: List<GameBoyFiles.Found>): String =
    shown.mapNotNull { scan.from[it.uri] }.groupBy { it.tree }.entries.joinToString("; ") { (tree, froms) ->
        val subs = froms.map { it.sub }.filter { it.isNotEmpty() }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        placeLabel(context, words, tree) + if (subs.isEmpty()) "" else " â€º " + andList(words, subs)
    }.ifEmpty { words.get(R.string.tpak_your_folders) }

/** "Games: 94, in its gb and gbc folders" / "Saves: in its Gambatte and mGBA folders". */
private fun placeDetail(words: Words, p: GameBoyFiles.Place?): String = when {
    p == null -> words.get(R.string.tpak_looking)
    !p.readable -> words.get(R.string.tpak_cant_read)
    p.games > 0 -> if (p.gameFolders.isEmpty()) words.get(R.string.tpak_games_n, p.games) else words.get(R.string.tpak_games_in, p.games, andList(words, p.gameFolders))
    p.saves > 0 -> if (p.saveFolders.isEmpty()) words.get(R.string.tpak_saves_n, p.saves) else words.get(R.string.tpak_saves_in, andList(words, p.saveFolders))
    else -> words.get(R.string.tpak_nothing_found)
}

/** "a", "a and b", "a, b and c". */
private fun andList(words: Words, items: List<String>): String =
    if (items.size <= 1) items.joinToString() else items.dropLast(1).joinToString(", ") + words.get(R.string.controls_list_and) + items.last()

@Composable
private fun TickMark() {
    Icon(painterResource(R.drawable.ic_tick), contentDescription = stringResource(R.string.controls_chosen), tint = JoeyTheme.colors.gold, modifier = Modifier.size(18.dp))
}

/**
 * Choose a file: Android's picker; a file that isn't a Game Boy game (or save) is left out, and the row says so under
 * it (code audit 3, p2 L11: the popup looked as if nothing happened).
 */
@Composable
private fun ChooseFileRow(games: Boolean, onPicked: (GameBoyFiles.Found) -> Unit) {
    val context = LocalContext.current
    var wrong by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = GameBoyFiles.nameOf(context, uri) ?: return@rememberLauncherForActivityResult
        if (if (games) !GameBoyFiles.isGame(name) else !GameBoyFiles.isSave(name)) {
            JLog.w("Joey64GameBoy", "picked $name: not a Game Boy ${if (games) "game" else "save"}")
            wrong = name
            return@rememberLauncherForActivityResult
        }
        wrong = null
        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        catch (e: Exception) { JLog.w("Joey64GameBoy", "no lasting permission for $name: $e") }
        onPicked(GameBoyFiles.Found(uri.toString(), name))
    }
    JoeyRow(stringResource(R.string.tpak_choose_file), detail = wrong?.let { stringResource(if (games) R.string.tpak_not_gb_game else R.string.tpak_not_gb_save, it) }, detailWarn = true) { picker.launch(arrayOf("*/*")) }
}
