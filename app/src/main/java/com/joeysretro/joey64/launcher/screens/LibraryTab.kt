package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.settings.lastSettings
import com.joeysretro.joey64.launcher.components.TwoColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.boxart.OwnArt
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.layout.LocalScreenLayout
import com.joeysretro.joey64.launcher.library.BetaMode
import com.joeysretro.joey64.launcher.library.CoverSize
import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.library.LookFor
import com.joeysretro.joey64.launcher.library.NameStyle
import com.joeysretro.joey64.launcher.library.NamesMode
import com.joeysretro.joey64.launcher.library.RegionGroup
import com.joeysretro.joey64.launcher.library.SortBy
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.storage.BiosImport
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Library tab's popups (mockup 2026-11-08, screens 2-10). */
private enum class LibPopup { Sort, Regions, Betas, Hidden, Size, Names, Style, Folders, Look, Art, NoArt }

/**
 * Settings › Library (mockup 2026-11-08, scratchpad build_libtab.py / libtab_mock.png);
 * the same for every game, so no "for" chip. Left: Show (Sort by, Regions, Hidden games) and
 * Covers (Cover size, Names, Name style, greyed while Names is Off). Right: Games (ROM folders,
 * a popup with each folder and its games, A removes it after a question, and Add a folder; Look
 * for new games; Look now), BIOS and Downloads. Every row applies to the library at once.
 *
 * A removed folder's files leave the library; its games' play time, favourites, collections, saves and states
 * stay, and come back with the folder. The last folder can't be removed (the library would go back to first run).
 */
/**
 * The library's Sort by (Settings › Library's row, and the Library's Sort chip by the filter: as drawn
 * 2026-11-12, scratchpad build_sortchip.py / sortchip_mock.png, one setting in both places): the four sorts, the
 * one in use ticked (A picks it and closes), then Favourites first (A switches it).
 */
@Composable
fun LibrarySortPopup(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SettingsStore(context) }
    val s = store.settings.collectAsState(initial = lastSettings).value ?: return
    fun set(block: suspend SettingsStore.() -> Unit) { scope.launch { store.block() } }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.library_tab_row_sort))
            for (by in SortBy.entries) JoeyRow(stringResource(sortLabel(by)), Modifier.initialFocus(by == s.sortBy), detail = stringResource(by.detail),
                set = by == s.sortBy) { set { setSortBy(by) }; onDismiss() }
            PopupDivider()
            JoeyRow(stringResource(R.string.library_tab_favourites_first), detail = stringResource(R.string.library_tab_favourites_first_detail),
                value = if (s.favouritesFirst) stringResource(R.string.common_on) else stringResource(R.string.common_off),
                sideways = true) { set { setFavouritesFirst(!s.favouritesFirst) } }
        }
    }
}

@Composable
fun LibraryTab(library: LibraryModel, onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier, nav: PageNav = PageNav.none) {
    val context = LocalContext.current
    val words = rememberWords()
    val landing = LocalFocusLanding.current
    val scope = rememberCoroutineScope()
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = lastSettings)
    val s = settings ?: return
    val folders = s.romFolders.sorted()
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val games by library.games.collectAsState()
    val hidden by library.hidden.collectAsState()
    // Counted again when a read ends: a folder added holds games already in the library, so the list may not change.
    val reading by library.reading.collectAsState()
    val looking by library.looking.collectAsState()
    val lookResult by library.lookResult.collectAsState()
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { library.clearLookResult() } }
    LaunchedEffect(folders, games, reading == null) { if (reading == null) counts = library.folderCounts() }
    var focused by remember(nav.page) { mutableStateOf(nav.start(if (nav.page == null) "folders" else "size")) }
    var popup by remember { mutableStateOf<LibPopup?>(null) }
    // Regions: the hint says Select on Betas and demos (a popup, not On / Off); back from its choices, focus lands on it.
    var onBetas by remember { mutableStateOf(false) }
    var fromNoArt by remember { mutableStateOf(false) }
    var backFromBetas by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    // Add a folder's outcome ("Added · 82 games"), or "Looking…" while it reads.
    var addStatus by remember { mutableStateOf<String?>(null) }
    // 64DD BIOS (2026-11-07): what bios/ holds, read again after a pick; the pick's outcome popup.
    var biosHave by remember { mutableStateOf<Map<String, BiosImport.Ipl?>?>(null) }
    var biosLooking by remember { mutableStateOf(false) }
    // The search's count (read, of) while it looks: a 5,353-file folder took 94 s with only Looking… on the row (2026-12-09).
    var biosProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var biosFound by remember { mutableStateOf<List<BiosImport.Ipl>?>(null) }
    LaunchedEffect(Unit) { biosHave = withContext(Dispatchers.IO) { BiosImport.installed(context) } }
    val biosPicker = rememberBiosPicker { uri ->
        landing?.arm()
        uri ?: return@rememberBiosPicker
        biosLooking = true
        biosProgress = null
        tabWork.launch {
            val found = withContext(Dispatchers.IO) {
                try { BiosImport.importFolder(context, uri) { done, of -> biosProgress = done to of } } catch (e: Exception) { JLog.e(TAG, "64DD BIOS: $e"); emptyList() }
            }
            biosHave = withContext(Dispatchers.IO) { BiosImport.installed(context) }
            biosLooking = false
            biosProgress = null
            biosFound = found
        }
    }

    val picker = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { uri ->
        landing?.arm()
        uri ?: return@rememberFilePicker
        if (uri.toString() in s.romFolders) {
            // A folder on the list whose permission Android dropped (an uninstall and restore, RG477M
            // 2026-12-01: it was refused): picking it again is how the player gives it back, so take the
            // grant and read the folders again; the lost-folder popup and greyed games clear once it reads.
            try { RomFolders.keep(context, uri, write = false) } catch (e: SecurityException) { JLog.w(TAG, "can't keep $uri: $e") }
            val all = folders.map { it.toUri() }
            library.checkFolders(all)
            library.refresh(all)
            addStatus = words.get(R.string.library_tab_add_already)
            return@rememberFilePicker
        }
        addStatus = words.get(R.string.library_tab_looking)
        tabWork.launch {
            val look = try { library.look(uri) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { JLog.e(TAG, "can't look in $uri: $e"); null }
            addStatus = when {
                look == null -> words.get(R.string.library_tab_add_unreadable)
                look.roms == 0 -> words.get(R.string.library_tab_add_no_games, look.folders.lastOrNull() ?: look.place)
                !RomFolders.tryKeep(context, uri) -> { library.folderWasRefused(); null }
                else -> {
                    store.addRomFolder(uri.toString())
                    JLog.i(TAG, "ROM folder added: ${look.roms} games")
                    words.plural(R.plurals.library_tab_added_games, look.roms, look.roms)
                }
            }
        }
    }
    val openPicker = rememberOpenAtRoms(picker)

    fun set(block: suspend SettingsStore.() -> Unit) { scope.launch { store.block() } }
    @Composable
    fun row(key: String, label: String, value: String?, enabled: Boolean = true, choices: Boolean = false, isNew: Boolean = false, onClick: () -> Unit) =
        JoeyRow(label, Modifier.initialFocus(focused == key), value = value, enabled = enabled, sideways = true, choices = choices, isNew = isNew,
            onFocused = { if (it) focused = key }, onClick = onClick)

    val gamesWord = { n: Int -> words.plural(R.plurals.library_tab_games, n, n) }
    val on = stringResource(R.string.common_on)
    val off = stringResource(R.string.common_off)
    fun more(v: String) = words.get(R.string.library_tab_value_more, v)
    // One list with the panel beside it (2026-11-11).
    val panel = remember(nav.page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    val base = LocalScreenLayout.current.boxArtColumns
    val (title, text) = describe(words, focused)
    fun <T> pick(all: List<T>, cur: T, label: (T) -> String, detail: (T) -> String?, on: (T) -> Unit) =
        com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(label(it), detail(it), it == cur) }) { i -> on(all[i]) }
    // The player's own box art folder: picking one shows what it has.
    val artFolderName = s.artFolder?.let { f -> remember(f, OwnArt.state) { OwnArt.state?.takeIf { it.tree == f }?.let { com.joeysretro.joey64.launcher.boxart.OwnArtRules.label(it.folders) ?: it.place } ?: folderName(context, words, f).first } } ?: stringResource(R.string.library_tab_none)
    val artPicker = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { uri ->
        landing?.arm()
        uri ?: return@rememberFilePicker
        popup = LibPopup.Art
        tabWork.launch { if (!library.useArtFolder(uri)) popup = null }
    }
    val openArt = rememberOpenAtArt(artPicker) { s.artFolder }
    /** Covers and names' rows with their values, for the panel of the row that opens it. */
    fun inside(page: SettingsPage): List<Pair<String, String>> = listOf(R.string.library_tab_row_cover_size to words.get(s.coverSize.label), R.string.library_tab_row_names to words.get(s.names.label),
        R.string.library_tab_row_name_style to words.get(s.nameStyle.label), R.string.library_tab_row_tidy to (if (s.tidyNames) on else off),
        R.string.library_tab_row_dl_box_art to (if (s.downloadBoxArt) on else off),
        R.string.library_tab_row_box_art_quality to words.get(if (s.boxArtLow) R.string.library_tab_quality_low else R.string.library_tab_quality_high),
        R.string.library_tab_row_art_folder to artFolderName).map { (l, v) -> words.get(l) to v }
    val info = if (navRow(focused)) navPanel(words, nav, focused, ::inside)!! else when (focused) {
        "size" -> pick(CoverSize.entries, s.coverSize, { words.get(it.label) }, { words.get(R.string.library_tab_across, LibraryArrange.columns(base, it)) }) { z -> set { setCoverSize(z) } }
        "names" -> pick(NamesMode.entries, s.names, { words.get(it.label) }, { words.get(it.detail) }) { n -> set { setNames(n) } }
        "style" -> if (s.names == NamesMode.Off) com.joeysretro.joey64.launcher.components.PanelInfo(title, text)
            else pick(NameStyle.entries, s.nameStyle, { words.get(it.label) }, { words.get(if (it == NameStyle.Short) R.string.library_tab_style_short_eg else R.string.library_tab_style_full_eg) }) { n -> set { setNameStyle(n) } }
        "look" -> pick(LookFor.entries, s.lookFor, { words.get(it.label) }, { words.get(it.detail) }) { l -> set { setLookFor(l) } }
        // Rows that open a popup of their own: what's set inside.
        "sort" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
            lines = listOf(words.get(R.string.library_tab_row_sort) to words.get(sortLabel(s.sortBy)),
                words.get(R.string.library_tab_favourites_first) to (if (s.favouritesFirst) on else off)))
        "regions" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
            lines = listOf(words.get(R.string.library_tab_row_regions) to LibraryArrange.regionsLabel(words, s.regions),
                words.get(R.string.library_tab_one_version) to (if (s.oneVersion) on else off),
                words.get(R.string.library_tab_betas) to words.get(s.betas.label)))
        "hidden" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text, lines = hidden.take(8).map { it.shown to words.get(R.string.library_tab_hidden_value) })
        else -> com.joeysretro.joey64.launcher.components.PanelInfo(title, text)
    }
    key(nav.page) {
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, if (navRow(focused)) navHints(words, focused)!! else listOf(Hint("A", words.get(if (focused == "now" || focused == "bios") R.string.hint_select else R.string.hint_change)), Hint("B", words.get(R.string.hint_back))), onHints, modifier) {
        run {
            when (nav.page) {
                null -> {
                    SectionLabel(stringResource(R.string.library_tab_section_games))
                    row("folders", stringResource(R.string.library_tab_row_rom_folders), more(pluralStringResource(R.plurals.library_tab_folders, folders.size, folders.size))) { popup = LibPopup.Folders }
                    val r = reading
                    row("now", stringResource(R.string.library_tab_row_look_now), when { r != null -> stringResource(R.string.library_tab_reading, r.done, r.total); looking -> stringResource(R.string.library_tab_looking); else -> lookResult }) {
                        library.lookNow(folders.map { it.toUri() })
                    }
                    row("look", stringResource(R.string.library_tab_row_look_for), more(words.get(s.lookFor.label)), choices = true) { if (!panel.enter()) popup = LibPopup.Look }
                    SectionLabel(stringResource(R.string.library_tab_section_show))
                    row("sort", stringResource(R.string.library_tab_row_sort), more(words.get(sortLabel(s.sortBy)))) { popup = LibPopup.Sort }
                    row("regions", stringResource(R.string.library_tab_row_regions), more(LibraryArrange.regionsLabel(words, s.regions))) { backFromBetas = false; popup = LibPopup.Regions }
                    row("hidden", stringResource(R.string.library_tab_row_hidden), more(if (hidden.isEmpty()) words.get(R.string.library_tab_none) else gamesWord(hidden.size))) { popup = LibPopup.Hidden }
                    SectionLabel(stringResource(R.string.settings_section_more))
                    PageRow(SettingsPage.Covers, nav, focused) { focused = it }
                    val biosLabel = biosHave?.let { BiosImport.label(words, it) }
                    row("bios", stringResource(R.string.library_tab_row_bios_64dd), when { biosLooking -> biosProgress?.takeIf { it.second > 0 }?.let { (done, of) -> stringResource(R.string.library_tab_reading, done, of) } ?: stringResource(R.string.library_tab_looking); biosLabel != null -> stringResource(R.string.library_tab_bios_have, biosLabel); biosHave == null -> null; else -> stringResource(R.string.library_tab_bios_not_set) }) {
                        if (!biosLooking) biosPicker()
                    }
                    row("cheats", stringResource(R.string.library_tab_row_dl_cheats), if (s.downloadCheats) on else off) { set { setDownloadCheats(!s.downloadCheats) } }
                }
                else -> {
                    row("size", stringResource(R.string.library_tab_row_cover_size), more(words.get(s.coverSize.label)), choices = true) { if (!panel.enter()) popup = LibPopup.Size }
                    row("names", stringResource(R.string.library_tab_row_names), more(words.get(s.names.label)), choices = true) { if (!panel.enter()) popup = LibPopup.Names }
                    row("style", stringResource(R.string.library_tab_row_name_style), more(words.get(s.nameStyle.label)), enabled = s.names != NamesMode.Off, choices = true) { if (!panel.enter()) popup = LibPopup.Style }
                    // Not greyed with Names Off (code audit 4, E1-M2): it also names games in popups, page headers and Search.
                    row("tidy", stringResource(R.string.library_tab_row_tidy), if (s.tidyNames) on else off) { set { setTidyNames(!s.tidyNames) } }
                    row("art", stringResource(R.string.library_tab_row_dl_box_art), if (s.downloadBoxArt) on else off) { set { setDownloadBoxArt(!s.downloadBoxArt) } }
                    row("artq", stringResource(R.string.library_tab_row_box_art_quality), if (s.boxArtLow) stringResource(R.string.library_tab_quality_low) else stringResource(R.string.library_tab_quality_high)) { set { setBoxArtLow(!s.boxArtLow) } }
                    row("artf", stringResource(R.string.library_tab_row_art_folder), if (OwnArt.looking) stringResource(R.string.library_tab_looking) else more(artFolderName), isNew = true) {
                        if (s.artFolder == null) openArt() else popup = LibPopup.Art
                    }
                }
            }
        }
    }
    }

    val close = { popup = null }
    when (popup) {
        LibPopup.Sort -> LibrarySortPopup(close)
        LibPopup.Regions -> JoeyDialog(onDismiss = close, hints = listOf(Hint("A", if (onBetas) stringResource(R.string.hint_select) else stringResource(R.string.hint_on_off)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.library_tab_row_regions), stringResource(R.string.library_tab_regions_popup_note))
                RegionGroup.entries.forEachIndexed { i, r ->
                    val has = r in s.regions
                    JoeyRow(stringResource(r.label), Modifier.initialFocus(i == 0 && !backFromBetas), detail = r.detail?.let { stringResource(it) }, value = if (has) on else off) {
                        // The last one stays on: an empty library would look like lost games.
                        if (!has) set { setRegions(s.regions + r) } else if (s.regions.size > 1) set { setRegions(s.regions - r) }
                    }
                }
                PopupDivider()
                JoeyRow(stringResource(R.string.library_tab_one_version), detail = stringResource(R.string.library_tab_one_version_detail), value = if (s.oneVersion) on else off,
                    sideways = true) { set { setOneVersion(!s.oneVersion) } }
                // Mockup 1A (2026-11-11): what One version per game does with betas and demos; with it Off,
                // every copy has its own tile, so the row is grey.
                JoeyRow(stringResource(R.string.library_tab_betas), Modifier.initialFocus(backFromBetas),
                    detail = if (s.oneVersion) stringResource(R.string.library_tab_betas_detail) else stringResource(R.string.library_tab_betas_needs_one),
                    value = more(words.get(s.betas.label)), enabled = s.oneVersion, sideways = true,
                    onFocused = { onBetas = it }) { popup = LibPopup.Betas }
            }
        }
        LibPopup.Betas -> ChoiceList(stringResource(R.string.library_tab_betas), BetaMode.entries.map { b -> Triple(words.get(b.label), words.get(b.detail), b == s.betas) },
            { backFromBetas = true; popup = LibPopup.Regions }) { i ->
            set { setBetas(BetaMode.entries[i]) }; backFromBetas = true; popup = LibPopup.Regions
        }
        LibPopup.Size -> ChoiceList(stringResource(R.string.library_tab_row_cover_size), CoverSize.entries.map { z ->
            Triple(words.get(z.label), words.get(R.string.library_tab_across, LibraryArrange.columns(base, z)), z == s.coverSize) }, close) { i ->
            set { setCoverSize(CoverSize.entries[i]) }; popup = null
        }
        LibPopup.Names -> ChoiceList(stringResource(R.string.library_tab_row_names), NamesMode.entries.map { n -> Triple(words.get(n.label), words.get(n.detail), n == s.names) }, close) { i ->
            set { setNames(NamesMode.entries[i]) }; popup = null
        }
        LibPopup.Style -> ChoiceList(stringResource(R.string.library_tab_row_name_style), listOf(
            Triple(stringResource(NameStyle.Short.label), stringResource(R.string.library_tab_style_short_eg), s.nameStyle == NameStyle.Short),
            Triple(stringResource(NameStyle.Full.label), stringResource(R.string.library_tab_style_full_eg), s.nameStyle == NameStyle.Full)), close) { i ->
            set { setNameStyle(NameStyle.entries[i]) }; popup = null
        }
        LibPopup.Look -> ChoiceList(stringResource(R.string.library_tab_row_look_for), LookFor.entries.map { l -> Triple(words.get(l.label), words.get(l.detail), l == s.lookFor) }, close) { i ->
            set { setLookFor(LookFor.entries[i]) }; popup = null
        }
        LibPopup.Hidden -> HiddenPopup(hidden, close) { library.setHidden(it, false) }
        LibPopup.Folders -> if (removing == null) JoeyDialog(onDismiss = close, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
            Column {
                PopupTitle(stringResource(R.string.library_tab_row_rom_folders), stringResource(R.string.library_tab_folders_popup_note))
                folders.forEachIndexed { i, tree ->
                    val name = remember(tree) { folderName(context, words, tree) }
                    JoeyRow(name.first, Modifier.initialFocus(i == 0), value = counts[tree]?.let(gamesWord), detail = name.second,
                        sideways = true) { removing = tree }
                }
                PopupDivider()
                JoeyRow(stringResource(R.string.library_tab_add_folder), detail = stringResource(R.string.library_tab_add_folder_detail), value = addStatus ?: stringResource(R.string.library_tab_value_opens), sideways = true) {
                    if (addStatus != words.get(R.string.library_tab_looking)) openPicker()
                }
            }
        }
        LibPopup.Art -> ArtFolderPopup(library, { close(); fromNoArt = false }, fromNoArt, onAnother = openArt) { popup = LibPopup.NoArt }
        LibPopup.NoArt -> WithoutArtPopup(library) { left -> fromNoArt = left; popup = LibPopup.Art }
        null -> {}
    }

    biosFound?.let { found ->
        JoeyDialog(onDismiss = { biosFound = null }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                if (found.isNotEmpty()) {
                    PopupTitle(foundBiosTitle(words, found))
                    JoeyRow(stringResource(R.string.common_ok), Modifier.initialFocus(true)) { biosFound = null }
                } else {
                    PopupTitle(stringResource(R.string.bios_none_in_folder))
                    JoeyRow(stringResource(R.string.bios_choose_again), Modifier.initialFocus(true)) { biosFound = null; biosPicker() }
                    JoeyRow(stringResource(R.string.bios_cancel)) { biosFound = null }
                }
            }
        }
    }

    removing?.let { tree ->
        val name = remember(tree) { folderName(context, words, tree) }
        val only = folders.size <= 1
        JoeyDialog(onDismiss = { removing = null }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                if (only) {
                    PopupTitle(name.first, stringResource(R.string.library_tab_remove_last_note))
                    JoeyRow(stringResource(R.string.common_ok), Modifier.initialFocus(true)) { removing = null }
                } else {
                    var leaving by remember(tree) { mutableStateOf<Int?>(null) }
                    LaunchedEffect(tree) { leaving = library.gamesOnlyIn(tree) }
                    val n = leaving ?: counts[tree] ?: 0
                    PopupTitle(stringResource(R.string.library_tab_remove_title, name.first), if (leaving == 0) stringResource(R.string.library_tab_remove_none_leave)
                        else pluralStringResource(R.plurals.library_tab_remove_leave, n, n))
                    JoeyRow(stringResource(R.string.library_tab_keep_it), Modifier.initialFocus(true)) { removing = null }
                    JoeyRow(stringResource(R.string.library_tab_remove_from_library)) {
                        removing = null
                        scope.launch {
                            store.removeRomFolder(tree)
                            addStatus = null
                            library.removeFolder(tree)
                            // The data folder or a Game Boy folder may be the same folder: its grant stays.
                            RomFolders.releaseIfUnused(context, tree)
                            JLog.i(TAG, "ROM folder removed")
                        }
                    }
                }
            }
        }
    }
}

/** Hidden games (screen 8): each with when it was hidden; A shows it again. None: the popup says so. */
@Composable
private fun HiddenPopup(hidden: List<LibraryGame>, onDismiss: () -> Unit, onShow: (LibraryGame) -> Unit) {
    val day = remember { java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.UK) }
    val zone = remember { java.time.ZoneId.systemDefault() }
    val showAgain = stringResource(R.string.game_options_show_again)
    val hiddenOn = stringResource(R.string.library_tab_hidden_on)
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", if (hidden.isEmpty()) stringResource(R.string.hint_ok) else showAgain), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
        Column {
            if (hidden.isEmpty()) {
                PopupTitle(stringResource(R.string.library_tab_row_hidden), stringResource(R.string.library_tab_hidden_none_note))
                JoeyRow(stringResource(R.string.common_ok), Modifier.initialFocus(true), onClick = onDismiss)
            } else {
                PopupTitle(stringResource(R.string.library_tab_row_hidden), stringResource(R.string.library_tab_hidden_popup_note))
                hidden.forEachIndexed { i, g ->
                    val at = g.hiddenAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).format(day) }
                    JoeyRow(com.joeysretro.joey64.launcher.components.gameName(g.shown), Modifier.initialFocus(i == 0), detail = at?.let { String.format(hiddenOn, it) }, value = showAgain, sideways = true) { onShow(g) }
                }
            }
        }
    }
}

/** Box art folder (Settings › Library › Covers and names): what the folder has, look again, the games it has nothing for, another one, none. */
@Composable
private fun ArtFolderPopup(library: LibraryModel, onDismiss: () -> Unit, /** Back from its list of games. */ landWithout: Boolean, onAnother: () -> Unit, onWithout: () -> Unit) {
    val scope = rememberCoroutineScope()
    val at = OwnArt.state
    val looking = OwnArt.looking
    val visible by library.games.collectAsState()
    val total = visible?.size ?: 0
    val have = remember(at, visible) { at?.matched(visible.orEmpty()) ?: 0 }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.library_tab_row_art_folder), at?.let { it.folders.joinToString("/").ifEmpty { it.place } })
            androidx.compose.material3.Text(when {
                at == null || visible == null || looking && at.games == 0 -> stringResource(R.string.library_tab_looking)
                !at.open -> stringResource(R.string.art_folder_closed)
                else -> pluralStringResource(R.plurals.art_folder_have, total, have, total)
            }, style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.note, color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.text,
                modifier = Modifier.padding(horizontal = com.joeysretro.joey64.launcher.theme.JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
            val open = at?.open != false
            // Games with a picture chosen for them alone don't count. Before that is read: the folder's own number.
            val left by androidx.compose.runtime.produceState(total - have, at, visible) { value = library.withoutOwnArt().size }
            val without = open && at != null && left > 0
            JoeyRow(stringResource(R.string.art_folder_again), Modifier.initialFocus(!landWithout || !without), detail = if (open) stringResource(R.string.art_folder_again_detail) else null,
                value = if (looking) stringResource(R.string.library_tab_looking) else null) { if (!looking) tabWork.launch { library.lookAtOwnArt() } }
            if (without) JoeyRow(stringResource(R.string.art_folder_without), Modifier.initialFocus(landWithout), value = stringResource(R.string.library_tab_value_more, "$left"), sideways = true) { if (!looking) onWithout() }
            JoeyRow(stringResource(R.string.art_folder_another), value = "›", sideways = true) { if (!looking) onAnother() }
            JoeyRow(stringResource(R.string.art_folder_stop), detail = if (open) stringResource(R.string.art_folder_stop_detail) else null) {
                onDismiss(); tabWork.launch { library.stopArtFolder() }
            }
        }
    }
}

/** The games the box art folder has no picture for, each with the name its picture needs. A picks an image for that game. [onDismiss]: whether any are left. */
@Composable
private fun WithoutArtPopup(library: LibraryModel, onDismiss: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Pair<com.joeysretro.joey64.launcher.data.ShownFile, String>>?>(null) }
    var at by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { list = library.withoutOwnArt() }
    val pick = rememberFilePicker(ActivityResultContracts.OpenDocument()) { uri ->
        val game = list?.getOrNull(at)?.first
        if (uri != null && game != null) scope.launch {
            if (!library.chooseImage(game, uri)) return@launch
            val left = library.withoutOwnArt()
            if (left.isEmpty()) onDismiss(false) else { at = at.coerceAtMost(left.lastIndex); list = left }
        }
    }
    val all = list ?: return
    JoeyDialog(onDismiss = { onDismiss(true) }, hints = listOf(Hint("A", stringResource(R.string.hint_choose_image)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
        // A game that got its image leaves the list: the next one is focused.
        val landing = LocalFocusLanding.current
        androidx.compose.runtime.LaunchedEffect(all) { landing?.arm() }
        Column {
            PopupTitle(stringResource(R.string.art_folder_without), stringResource(R.string.art_folder_without_note))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                itemsIndexed(all, key = { _, g -> g.first.md5 }) { i, (g, name) ->
                    JoeyRow(LibraryArrange.shortTitle(com.joeysretro.joey64.launcher.components.gameName(g.title)), Modifier.initialFocus(i == at), detail = name, onFocused = { if (it) at = i }) { at = i; pick.launch(arrayOf("image/*")) }
                }
            }
        }
    }
}

/** The description line under the tab for the focused row. */
private fun describe(words: Words, key: String): Pair<String, String> = when (key) {
    "sort" -> R.string.library_tab_row_sort to R.string.library_tab_sort_help
    "regions" -> R.string.library_tab_row_regions to R.string.library_tab_regions_help
    "hidden" -> R.string.library_tab_row_hidden to R.string.library_tab_hidden_help
    "size" -> R.string.library_tab_row_cover_size to R.string.library_tab_cover_size_help
    "names" -> R.string.library_tab_row_names to R.string.library_tab_names_help
    "style" -> R.string.library_tab_row_name_style to R.string.library_tab_name_style_help
    "tidy" -> R.string.library_tab_row_tidy to R.string.library_tab_tidy_help
    "folders" -> R.string.library_tab_row_rom_folders to R.string.library_tab_rom_folders_help
    "look" -> R.string.library_tab_row_look_for to R.string.library_tab_look_for_help
    "now" -> R.string.library_tab_row_look_now to R.string.library_tab_look_now_help
    "art" -> R.string.library_tab_row_dl_box_art to R.string.library_tab_dl_box_art_help
    "artq" -> R.string.library_tab_row_box_art_quality to R.string.library_tab_box_art_quality_help
    "artf" -> R.string.library_tab_row_art_folder to R.string.library_tab_art_folder_help
    "bios" -> R.string.library_tab_row_bios_64dd to R.string.library_tab_bios_help
    else -> R.string.library_tab_row_dl_cheats to R.string.library_tab_dl_cheats_help
}.let { (t, h) -> words.get(t) to words.get(h) }

private const val TAG = "Joey64LibraryTab"

/**
 * Add a folder's read and the 64DD BIOS import run here, not in the tab's scope (code audit 4, E1-M1: leaving the tab
 * while "Looking…" cancelled the read, and the catch-all took the cancellation for a failure, so nothing was added and
 * nothing said). The tab shows the outcome when it's still open.
 */
private val tabWork = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

/** The folder's own name, and where it is ("SD Card › ROMs"). */
private fun folderName(context: android.content.Context, words: Words, tree: String): Pair<String, String?> = try {
    val n = FolderNames.of(context, tree.toUri())
    val last = n.folders.lastOrNull()
    if (last == null) n.place to null else last to (listOf(n.place) + n.folders.dropLast(1)).joinToString(" › ")
} catch (e: Exception) { words.get(R.string.library_tab_rom_folder) to null }
