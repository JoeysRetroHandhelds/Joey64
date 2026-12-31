package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.boxart.rememberCover
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.InfoRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.coverSelection
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.pressable
import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.data.ArtKind
import com.joeysretro.joey64.launcher.data.GameDetails
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.library.DetailsText
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** Which of a game's popups is up. */
enum class GamePopup { Options, Details, Collections, Versions }

/**
 * A game's popups over the library, in one window whose contents change (as the update popups:
 * closing one window to open the next let the undimmed library flash through).
 *  - **Options** (Start, or a long-press): the list (2026-11-04, details2.html) shows only
 *    what's built: Play, Details, Cheats (Phase 6, opens [CheatsScreen] in the library's place) and
 *    Add to collection (Phase 5). States, Game settings, Controls and Achievements come with their phases.
 *  - **Collections** (Add to collection, 2026-11-04, coll.html): see [AddToCollectionBody].
 *    B goes back to Options.
 * - **Versions** (Options › Version, mockup 3, 2026-11-11; scratchpad
 *    regional/build_versions.py): a tile that stands for several copies lists them; the ticked one is what the tile
 *    plays, A picks another ([LibraryModel.useVersion]) and Options goes on with that copy. B goes back to Options.
 *  - **Details** (2026-11-04, details2.html): the cover, then Last played, Play time,
 *    File, Revision, Region, Size and RA hash. The RetroAchievements row comes with Phase 7. The
 *    cover is the one thing to press: A opens Box art. B goes back to Options.
 */
@Composable
fun GamePopups(game: LibraryGame, popup: GamePopup, model: LibraryModel, onPopup: (GamePopup?) -> Unit,
    /** Versions picked another copy: Options goes on with that one. */
    onGame: (Long) -> Unit = {},
    /** The row focus lands on instead of Play: the one whose page B just closed (A8; "settings", "cheats", ...). */
    backRow: String? = null, onPlay: () -> Unit) {
    // The grid's landing (the popup's own is provided inside JoeyDialog): Hide game sends focus back to the first game.
    val gridLanding = LocalFocusLanding.current
    var boxArt by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    // Rename (finished-rename mockup 2026-12-26): its card takes this one's place, B comes back to the row.
    var renaming by remember(game.id) { mutableStateOf(false) }
    var renameBack by remember(game.id) { mutableStateOf(false) }
    var backToNew by remember { mutableStateOf(false) }
    LaunchedEffect(popup) { if (popup != GamePopup.Collections) backToNew = false }
    // Back from Details or Add to collection, Options lands on that row, not on Play.
    var from by remember { mutableStateOf<GamePopup?>(null) }
    // Read again after a Box art choice, so the popup shows the new cover.
    var version by remember { mutableIntStateOf(0) }
    // Paks (paksmenu mockup 2026-11-17, screens 1 and 3): its card takes this one's place, B comes back to the row.
    val context = androidx.compose.ui.platform.LocalContext.current
    var paksOpen by remember(game.id) { mutableStateOf(false) }
    var paksBack by remember(game.id) { mutableStateOf(false) }
    val saveName by produceState<String?>(null, game.id) { value = model.saveNameOf(game) }
    val paksValue by produceState<String?>(null, game.id, saveName, paksOpen) {
        value = saveName?.let { n -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paksLabel(context, n) } }
    }
    // Speech model (spoff mockup 2026-12-06, shots 1-4): only in a game that listens, after Paks.
    val speech = remember(game.id) { com.joeysretro.joey64.voice.SpeechModels.forCode(game.headerId)?.takeIf { it.md5 != null } }
    var speechOpen by remember(game.id) { mutableStateOf(false) }
    var speechBack by remember(game.id) { mutableStateOf(false) }
    val speechReady by produceState<Boolean?>(null, game.id, speechOpen) {
        value = speech?.let { m -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.joeysretro.joey64.voice.SpeechModels.ready(context, m) } }
    }
    val details by produceState<GameDetails?>(null, game.id, version) { value = model.details(game) }
    val inDetails = popup == GamePopup.Details
    val activeProfile = com.joeysretro.joey64.achievements.RaBridge.account.collectAsState().value?.user
    val offline = com.joeysretro.joey64.achievements.OfflineGame.badge.collectAsState().value?.takeIf {
        it.libraryId == game.id && it.hash.equals(game.md5,true) &&
            it.user.equals(activeProfile,true)
    }
    // Achievements only while signed in to RetroAchievements (no signed-out state).
    val signedIn = activeProfile != null
    val localRevision = com.joeysretro.joey64.achievements.RaBridge.localRevision.collectAsState().value
    LaunchedEffect(activeProfile,game.id,localRevision) {
        if (signedIn) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.joeysretro.joey64.achievements.RaBridge.refreshReadiness(game.id)
        }
    }
    // Game settings' value (mockup 2026-11-07): "3 changed" or "Global".
    // Opened again after a page (A8), they start with the values they last had, so the row focus goes back to is there.
    val kept = model.optionsLabels?.takeIf { it.first == game.id }
    // Their rows are there from the first frame, values filled in once read (2026-11-13: the card opened, then
    // grew by three rows when these arrived, slowest with the data folder on an SD card).
    var settingsRead by remember(game.id) { mutableStateOf(kept != null) }
    var countsRead by remember(game.id) { mutableStateOf(kept != null) }
    val gameSettings by produceState(kept?.second, game.id) { value = model.gameSettingsLabel(game); settingsRead = true }
    // Saves' and Screenshots' values (mockup 2026-11-08, screen 1): "3 states", "8".
    val counts by produceState(kept?.third, game.id) { value = model.savesCounts(game); countsRead = true }
    LaunchedEffect(game.id, gameSettings, counts) { model.optionsLabels = Triple(game.id, gameSettings, counts) }
    // A row picked in this popup (Details, Version, Add to collection) wins over the row a page was opened from.
    val back = backRow.takeIf { from == null }
    fun at(row: String) = Modifier.initialFocus(back == row)
    // The copies its tile stands for, when more than one (mockup 3); null for a game on its own.
    val versions = model.arranged.collectAsState().value?.versions?.get(game.id)
    // New collection and Change box art take this card's place, and B comes back to it (F2 audit 4-5,
    // 2026-11-12): one card at a time. Back on Add to collection focus lands on New collection…; on Details, the cover.
    if (paksOpen) {
        val n = saveName
        if (n == null) paksOpen = false
        else { PaksPopup(n, com.joeysretro.joey64.launcher.components.gameName(game.shown)) { paksOpen = false; paksBack = true }; return }
    }
    if (speechOpen && speech != null) {
        SpeechModelPopup(game.headerId, speech, speechReady == true, model) { speechOpen = false; speechBack = true }
        return
    }
    if (naming) {
        NamePopup(stringResource(R.string.collection_new_title), "",
            stringResource(R.string.game_options_new_collection_note, com.joeysretro.joey64.launcher.components.gameName(game.shown)), null, model, onDismiss = { naming = false; backToNew = true }) { name ->
            model.newCollection(name, game)
        }
        return
    }
    if (renaming) {
        NameBoxPopup(stringResource(R.string.game_rename_title), game.title, stringResource(R.string.state_name), game.ownName ?: model.ownTitle(game),
            com.joeysretro.joey64.launcher.library.OwnNames.MAX, onDismiss = { renaming = false; renameBack = true }) { typed ->
            renaming = false; renameBack = true
            model.rename(game, typed)
        }
        return
    }
    if (boxArt) {
        BoxArtPopup(game, details, model) { changed -> boxArt = false; if (changed) version++ }
        return
    }
    JoeyDialog(
        onDismiss = { onPopup(null) },
        hints = when (popup) {
            GamePopup.Details -> listOf(Hint("A", stringResource(R.string.hint_change_box_art)), Hint("B", stringResource(R.string.hint_back)))
            GamePopup.Collections -> listOf(Hint("A", stringResource(R.string.hint_add_remove)), Hint("B", stringResource(R.string.hint_back)))
            GamePopup.Options -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))
            // One word per action (review sheet L5); the drawing said "Use this one". B steps back to Options.
            GamePopup.Versions -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back)))
        },
        interceptBack = { if (popup != GamePopup.Options) { onPopup(GamePopup.Options); true } else false },
        width = when (popup) { GamePopup.Details -> 640.dp; GamePopup.Collections -> 420.dp; GamePopup.Options -> if (offline != null) 460.dp else 300.dp; GamePopup.Versions -> 470.dp },
    ) {
        val landing = LocalFocusLanding.current
        LaunchedEffect(popup) { landing?.arm() }
        // The window has drawn: the launcher can let go of the page picture it held over the library (A8).
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            val drawn = android.view.ViewTreeObserver.OnDrawListener { view.post { model.optionsDrawn() } }
            view.viewTreeObserver.addOnDrawListener(drawn)
            onDispose { view.viewTreeObserver.removeOnDrawListener(drawn) }
        }
        if (popup == GamePopup.Collections) AddToCollectionBody(game, model, landOnNew = backToNew) { naming = true }
        // Scrolls: with Saves and Screenshots the list is taller than a 1080p handheld's popup room (Thor, 2026-11-08).
        else Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            if (popup == GamePopup.Versions) PopupTitle(stringResource(R.string.game_options_versions), stringResource(R.string.game_options_versions_note))
            else PopupTitle(com.joeysretro.joey64.launcher.components.gameName(game.shown))
            when (popup) {
                GamePopup.Options -> {
                    JoeyOption(stringResource(R.string.game_options_play), modifier = Modifier.initialFocus(from == null && back == null && !paksBack && !speechBack && !renameBack)) { onPopup(null); onPlay() }
                    // Mockup 3: which copy this is, and the game's other copies.
                    versions?.let { v ->
                        val label = model.versionLabels(v).getOrNull(v.copies.indexOfFirst { it.id == game.id })?.ifEmpty { null }
                        JoeyOption(stringResource(R.string.game_options_version), modifier = Modifier.initialFocus(from == GamePopup.Versions),
                            value = (label ?: pluralStringResource(R.plurals.game_options_copies, v.copies.size, v.copies.size)) + "  ›") {
                            from = GamePopup.Versions; onPopup(GamePopup.Versions)
                        }
                    }
                    // Netplay6 screen 8 (the v2 Play together, renamed Netplay).
                    // A 1-player game can't be hosted (2026-11-10): greyed "1 player only".
                    if (model.onePlayerOnly(game)) JoeyOption(stringResource(R.string.game_options_netplay), value = stringResource(R.string.game_options_one_player_only), enabled = false) {}
                    else JoeyOption(stringResource(R.string.game_options_netplay), modifier = at("netplay"), value = "›") { onPopup(null); model.openNetplay(game, fromOptions = true) }
                    JoeyOption(stringResource(R.string.game_options_details), modifier = Modifier.initialFocus(from == GamePopup.Details)) { from = GamePopup.Details; onPopup(GamePopup.Details) }
                    // Left out only once read as having no readable file.
                    if (gameSettings != null || !settingsRead) JoeyOption(stringResource(R.string.game_options_game_settings), modifier = at("settings"),
                        value = gameSettings?.let { "$it  ›" } ?: "›") {
                        model.openGameSettings(game) { onPopup(null) }; model.openedFromOptions(game.id, "settings") }
                    // Paksmenu mockup 2026-11-17, screen 1: under Game settings; only once the game's file is known.
                    if (saveName != null) JoeyOption(stringResource(R.string.game_options_paks), modifier = Modifier.initialFocus(paksBack && from == null),
                        value = (paksValue ?: "") + "  ›") { paksOpen = true; speechBack = false }
                    if (speech != null) JoeyOption(stringResource(R.string.game_options_speech_model), modifier = Modifier.initialFocus(speechBack && from == null),
                        value = when (speechReady) {
                            true -> stringResource(R.string.game_options_speech_model_value, stringResource(speech.label), speech.mb)
                            false -> stringResource(R.string.game_options_speech_not_downloaded)
                            null -> ""
                        } + "  ›") {
                        speechOpen = true; paksBack = false }
                    com.joeysretro.joey64.launcher.components.PopupDivider()
                    // As Game settings: no page without a readable file.
                    if (gameSettings != null || !settingsRead) JoeyOption(stringResource(R.string.game_options_cheats), modifier = at("cheats"), value = "›") { model.openCheats(game) { onPopup(null) }; model.openedFromOptions(game.id, "cheats") }
                    // no onPopup(null): see openCheats
                    if (signedIn) JoeyOption(stringResource(R.string.game_options_achievements), modifier = at("achievements"),
                        value = if (offline == null) "›" else stringResource(R.string.ra_ready_count,offline.earned,offline.total)) {
                        model.openAchievements(game); model.openedFromOptions(game.id, "achievements") }
                    // Saves always opens (on the empty save when there's none). Screenshots is its second tab (paksmenu
                    // mockup 2026-11-17, screens 1-2): the row says both counts.
                    if (counts != null || !countsRead) JoeyOption(stringResource(R.string.game_options_saves), modifier = at("saves").then(at("screenshots")),
                        value = (counts?.let { "${savesLabel(it)}  ›" } ?: "›")) {
                        model.openSaves(game) { onPopup(null) }; model.openedFromOptions(game.id, "saves") }
                    // One line, not two, when none of the rows above it is there.
                    if (gameSettings != null || !settingsRead || signedIn || counts != null || !countsRead) com.joeysretro.joey64.launcher.components.PopupDivider()
                    JoeyOption(stringResource(R.string.game_options_add_to_collection), modifier = Modifier.initialFocus(from == GamePopup.Collections), value = "›") {
                        from = GamePopup.Collections; onPopup(GamePopup.Collections)
                    }
                    // Finished and Rename (mockup 2026-12-26): for the game, so for each of its copies.
                    JoeyRow(stringResource(R.string.library_filter_finished), value = stringResource(if (game.finishedAt != null) R.string.common_on else R.string.common_off), isNew = true) {
                        model.setFinished(game, game.finishedAt == null) }
                    JoeyRow(stringResource(R.string.collection_rename), Modifier.initialFocus(renameBack && from == null), value = stringResource(R.string.saves_value_opens), isNew = true) {
                        renaming = true; paksBack = false; speechBack = false }
                    // Settings › Library (mockup 2026-11-08, screen 8): the game leaves the library,
                    // Search and the filters; Settings › Library › Hidden games shows it again. Its tile goes,
                    // so focus lands on the grid's first game rather than the rail.
                    // A hidden game (the Hidden view, D7 2026-11-11): Show again where Hide game is.
                    if (game.hiddenAt != null) JoeyOption(stringResource(R.string.game_options_show_again)) { onPopup(null); model.setHidden(game, false) { gridLanding?.arm() } }
                    else JoeyOption(stringResource(R.string.game_options_hide)) { onPopup(null); model.setHidden(game, true) { gridLanding?.arm() } }
                }
                GamePopup.Details -> details?.let { d -> DetailsBody(game, d, model) { boxArt = true } }
                GamePopup.Collections -> {}
                GamePopup.Versions -> versions?.let { v ->
                    VersionsBody(v, model) { copy ->
                        if (copy.id != v.plays.id) model.useVersion(copy) { onGame(copy.id) } else onGame(copy.id)
                    }
                }
            }
        }
    }
}

/**
 * The Versions rows (mockup 3): each copy's line ("USA", "USA · Rev 2", "Japan"), under it the copy's own
 * name when it isn't the tile's ("Zelda no Densetsu - Toki no Ocarina"), its play time and states; the tick on the
 * copy the tile plays, where focus starts.
 */
@Composable
private fun VersionsBody(v: com.joeysretro.joey64.launcher.library.LibraryArrange.Versions, model: LibraryModel, onPick: (LibraryGame) -> Unit) {
    val labels = remember(v) { model.versionLabels(v) }
    val signedIn = com.joeysretro.joey64.achievements.RaBridge.account.collectAsState().value != null
    val withSets = model.facts.collectAsState().value?.withSets.orEmpty()
    val name = remember(v) { com.joeysretro.joey64.launcher.library.LibraryArrange.shortTitle(v.plays.title).lowercase() }
    val w = com.joeysretro.joey64.launcher.text.rememberWords()
    v.copies.forEachIndexed { i, copy ->
        val states by produceState<Int?>(null, copy.id) { value = model.savesCounts(copy)?.states }
        val own = com.joeysretro.joey64.launcher.library.LibraryArrange.shortTitle(copy.title)
        val detail = listOfNotNull(
            own.takeIf { it.lowercase() != name },
            copy.playSeconds.takeIf { it > 0 }?.let { w.get(R.string.game_options_played, DetailsText.playTime(it, w).replaceFirstChar { c -> c.lowercase() }) },
            states?.takeIf { it > 0 }?.let { w.plural(R.plurals.game_options_save_states, it, it) },
        ).joinToString(stringResource(R.string.common_separator)).ifEmpty { null }
        val plays = copy.id == v.plays.id
        // Signed in, a copy with achievements says so in gold (vertrophy mockup C, 2026-12-10); it's also
        // the one the tile plays first (LibraryArrange.order).
        val hasSet = signedIn && copy.md5.lowercase() in withSets
        JoeyRow(labels.getOrNull(i)?.ifEmpty { null } ?: copy.title, Modifier.initialFocus(plays), detail = detail,
            detailLead = if (hasSet) stringResource(R.string.game_versions_has_achievements) else null,
            set = plays) { onPick(copy) }
    }
}

@Composable
private fun DetailsBody(game: LibraryGame, d: GameDetails, model: LibraryModel, onCover: () -> Unit) {
    val c = JoeyTheme.colors
    // Box art beside the rows; on a narrow screen (portrait) above them, so the rows keep the whole width (portrait
    // check 2026-12-05 on the PC emulator: beside the art every value was cut, "Last pl... Tod...").
    BoxWithConstraints(Modifier.padding(horizontal = 10.dp).padding(top = 4.dp, bottom = 8.dp)) {
    // Only on a portrait screen: on a short landscape one (4:3 at a high density) the art above pushed Size and RA
    // hash out of the popup, which doesn't scroll; beside it they all show, a long value cut at worst.
    val win = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current
    val stacked = win.heightDp > win.widthDp && maxWidth < 190.dp + 18.dp + 280.dp
    val art: @Composable () -> Unit = {
        val (source, focused) = rememberFocusState()
        val shape = RoundedCornerShape(5.dp)
        val file = model.cover(game.copy(art = d.art))
        val picture by rememberCover(file)
        Box(
            Modifier.padding(top = 4.dp).size(190.dp, 131.dp).initialFocus().coverSelection(focused, 5.dp)
                .joeyFill(c.chip, shape).pressable(source, onClick = onCover),
            contentAlignment = Alignment.Center,
        ) {
            val p = picture
            if (p != null) Image(p, contentDescription = stringResource(R.string.game_details_box_art), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(shape))
            else if (file == null) Text(com.joeysretro.joey64.launcher.components.gameName(game.shown), style = JoeyTheme.type.tile, color = c.textSecondary, textAlign = TextAlign.Center,
                maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
        }
    }
    // Year and developer, the genre in grey under them, in the space under the box art; nothing for a game
    // ScreenScraper doesn't know.
    val cover: @Composable () -> Unit = {
        Column(Modifier.width(190.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            art()
            d.info?.let { i ->
                val made = listOfNotNull(i.year, i.developer).joinToString(stringResource(R.string.common_separator))
                if (made.isNotEmpty()) Text(made, style = JoeyTheme.type.rowBold, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp))
                i.genre?.let { Text(it, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
    val info: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            val now = System.currentTimeMillis()
            val w = com.joeysretro.joey64.launcher.text.rememberWords()
            val rows = listOf(
                stringResource(R.string.game_details_last_played) to DetailsText.lastPlayed(d.lastPlayedAt, now, java.time.ZoneId.systemDefault(), w),
                stringResource(R.string.game_details_play_time) to DetailsText.playTime(d.playSeconds, w),
                stringResource(R.string.game_details_file) to (d.file ?: ""),
                stringResource(R.string.game_details_revision) to DetailsText.revision(d.revision, w),
                stringResource(R.string.game_details_region) to DetailsText.region(d.regionCode, w),
                stringResource(R.string.game_details_size) to DetailsText.size(d.romSize, w),
            )
            for ((label, value) in rows) DetailRow(label, value)
            DetailRow(stringResource(R.string.game_details_ra_hash), d.md5, code = true)
        }
    }
    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { cover(); info(Modifier.fillMaxWidth()) }
    else Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { cover(); info(Modifier.weight(1f)) }
    }
}

/** The options' Saves row: "No save states", "1 save state · 2 screenshots" (paksmenu mockup 2026-11-17, screen 1). */
@Composable
private fun savesLabel(c: LibraryModel.SavesCounts): String {
    val states = if (c.states == 0) stringResource(R.string.game_options_no_save_states)
        else pluralStringResource(R.plurals.game_options_save_states, c.states, c.states)
    return if (c.screenshots == 0) states
        else states + stringResource(R.string.common_separator) + pluralStringResource(R.plurals.game_options_screenshots, c.screenshots, c.screenshots)
}

@Composable
private fun DetailRow(label: String, value: String, code: Boolean = false) {
    val c = JoeyTheme.colors
    InfoRow(label, value, labelColor = c.textDim, valueColor = c.text,
        valueStyle = if (code) JoeyTheme.type.code else JoeyTheme.type.row, modifier = Modifier.padding(horizontal = 0.dp))
}

/**
 * Change box art (2026-11-04, details2.html): Choose image... (Android's picker),
 * Downloaded art (only when one was downloaded), No box art. A tick marks the one in use.
 * [onDone] true when the cover changed.
 */
@Composable
private fun BoxArtPopup(game: LibraryGame, d: GameDetails?, model: LibraryModel, onDone: (Boolean) -> Unit) {
    val c = JoeyTheme.colors
    val scope = rememberCoroutineScope()
    val pick = rememberFilePicker(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { onDone(model.chooseImage(game, uri)) }
    }
    val inUse = d?.art
    val downloads = com.joeysretro.joey64.launcher.settings.lastSettings?.downloadBoxArt != false
    JoeyDialog(onDismiss = { onDone(false) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 300.dp) {
        Column {
            PopupTitle(stringResource(R.string.game_box_art_title), com.joeysretro.joey64.launcher.components.gameName(game.shown))
            val fromFolder = com.joeysretro.joey64.launcher.boxart.OwnArt.picture(game.md5) != null
            @Composable
            fun Choice(label: String, on: Boolean, land: Boolean, detail: String? = null, onClick: () -> Unit) =
                JoeyRow(label, modifier = Modifier.initialFocus(land), set = on, detail = detail, isNew = detail != null,
                    value = if (on && fromFolder) stringResource(R.string.game_box_art_in_use) else null, onClick = onClick)
            // Focus lands on the one in use, as in every choice popup (A8 2026-11-12: it was always Choose image…).
            // Deleted from the data folder: A on it downloads it again.
            val mine = com.joeysretro.joey64.launcher.boxart.OwnArt.picture(game.md5)
            val onMine = mine != null && com.joeysretro.joey64.launcher.boxart.OwnArt.covers(game.md5) && inUse != ArtKind.Custom && inUse != ArtKind.Hidden
            // With a picture in the folder a download is only offered where it can come.
            val downloaded = model.hasDownloaded(game) || inUse == ArtKind.Downloaded || mine != null && downloads
            val none = !onMine && (inUse == ArtKind.Hidden || inUse == ArtKind.None)
            val onDownloaded = !onMine && downloaded && inUse == ArtKind.Downloaded
            if (mine != null) Choice(stringResource(R.string.game_box_art_own), onMine, land = onMine, detail = mine.name) { scope.launch { model.chooseOwnArt(game); onDone(true) } }
            val choose: @Composable () -> Unit = { Choice(stringResource(R.string.game_box_art_choose), inUse == ArtKind.Custom, land = !none && !onDownloaded && !onMine) { pick.launch(arrayOf("image/*")) } }
            if (mine == null) choose()
            if (downloaded) Choice(stringResource(R.string.game_box_art_downloaded), onDownloaded, land = onDownloaded) { scope.launch { model.chooseArt(game, ArtKind.Downloaded); onDone(true) } }
            if (mine != null) choose()
            Choice(stringResource(R.string.game_box_art_none), none, land = none) { scope.launch { model.chooseArt(game, ArtKind.Hidden); onDone(true) } }
        }
    }
}
