package com.joeysretro.joey64.launcher.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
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
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.components.rowTextColor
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
 *  - **Options** (Start, or a long-press): the approved list (2026-11-04, details2.html) shows only
 *    what's built: Play, Details, Cheats (Phase 6, opens [CheatsScreen] in the library's place) and
 *    Add to collection (Phase 5). States, Game settings, Controls and Achievements come with their phases.
 *  - **Collections** (Add to collection, approved 2026-11-04, coll.html): see [AddToCollectionBody].
 *    B goes back to Options.
 *  - **Versions** (Options › Version, approved mockup 3, Joey 2026-11-11: "1A + 2A + 3"; scratchpad
 *    regional/build_versions.py): a tile that stands for several copies lists them; the ticked one is what the tile
 *    plays, A picks another ([LibraryModel.useVersion]) and Options goes on with that copy. B goes back to Options.
 *  - **Details** (approved 2026-11-04, details2.html): the cover, then Last played, Play time,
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
    var backToNew by remember { mutableStateOf(false) }
    LaunchedEffect(popup) { if (popup != GamePopup.Collections) backToNew = false }
    // Back from Details or Add to collection, Options lands on that row, not on Play.
    var from by remember { mutableStateOf<GamePopup?>(null) }
    // Read again after a Box art choice, so the popup shows the new cover.
    var version by remember { mutableIntStateOf(0) }
    // Paks (approved paksmenu mockup 2026-11-17, screens 1 and 3): its card takes this one's place, B comes back to the row.
    val context = androidx.compose.ui.platform.LocalContext.current
    var paksOpen by remember(game.id) { mutableStateOf(false) }
    var paksBack by remember(game.id) { mutableStateOf(false) }
    val saveName by produceState<String?>(null, game.id) { value = model.saveNameOf(game) }
    val paksValue by produceState<String?>(null, game.id, saveName, paksOpen) {
        value = saveName?.let { n -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { paksLabel(context, n) } }
    }
    // Speech model (approved spoff mockup 2026-12-06, shots 1-4): only in a game that listens, after Paks.
    val speech = remember(game.id) { com.joeysretro.joey64.voice.SpeechModels.forCode(game.headerId)?.takeIf { it.md5 != null } }
    var speechOpen by remember(game.id) { mutableStateOf(false) }
    var speechBack by remember(game.id) { mutableStateOf(false) }
    val speechReady by produceState<Boolean?>(null, game.id, speechOpen) {
        value = speech?.let { m -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.joeysretro.joey64.voice.SpeechModels.ready(context, m) } }
    }
    val details by produceState<GameDetails?>(null, game.id, version) { value = model.details(game) }
    val inDetails = popup == GamePopup.Details
    // Achievements only while signed in to RetroAchievements (approved: no signed-out state).
    val signedIn = com.joeysretro.joey64.achievements.RaBridge.account.collectAsState().value != null
    // Game settings' value (approved mockup 2026-11-07): "3 changed" or "Global".
    // Opened again after a page (A8), they start with the values they last had, so the row focus goes back to is there.
    val kept = model.optionsLabels?.takeIf { it.first == game.id }
    // Their rows are there from the first frame, values filled in once read (Joey 2026-11-13: the card opened, then
    // grew by three rows when these arrived, slowest with the data folder on an SD card).
    var settingsRead by remember(game.id) { mutableStateOf(kept != null) }
    var countsRead by remember(game.id) { mutableStateOf(kept != null) }
    val gameSettings by produceState(kept?.second, game.id) { value = model.gameSettingsLabel(game); settingsRead = true }
    // Saves' and Screenshots' values (approved mockup 2026-11-08, screen 1): "3 states", "8".
    val counts by produceState(kept?.third, game.id) { value = model.savesCounts(game); countsRead = true }
    LaunchedEffect(game.id, gameSettings, counts) { model.optionsLabels = Triple(game.id, gameSettings, counts) }
    // A row picked in this popup (Details, Version, Add to collection) wins over the row a page was opened from.
    val back = backRow.takeIf { from == null }
    fun at(row: String) = Modifier.initialFocus(back == row)
    // The copies its tile stands for, when more than one (approved mockup 3); null for a game on its own.
    val versions = model.arranged.collectAsState().value?.versions?.get(game.id)
    // New collection and Change box art take this card's place, and B comes back to it (F2 audit 4-5, Joey
    // 2026-11-12): one card at a time. Back on Add to collection focus lands on New collection…; on Details, the cover.
    if (paksOpen) {
        val n = saveName
        if (n == null) paksOpen = false
        else { PaksPopup(n, com.joeysretro.joey64.launcher.components.gameName(game.title)) { paksOpen = false; paksBack = true }; return }
    }
    if (speechOpen && speech != null) {
        SpeechModelPopup(game.headerId, speech, speechReady == true, model) { speechOpen = false; speechBack = true }
        return
    }
    if (naming) {
        NamePopup("New collection", "", "${com.joeysretro.joey64.launcher.components.gameName(game.title)} goes in it.", null, model, onDismiss = { naming = false; backToNew = true }) { name ->
            model.newCollection(name, game)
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
            GamePopup.Details -> listOf(Hint("A", "Change box art"), Hint("B", "Back"))
            GamePopup.Collections -> listOf(Hint("A", "Add / Remove"), Hint("B", "Back"))
            GamePopup.Options -> listOf(Hint("A", "Select"), Hint("B", "Close"))
            // One word per action (review sheet L5); the drawing said "Use this one". B steps back to Options.
            GamePopup.Versions -> listOf(Hint("A", "Select"), Hint("B", "Back"))
        },
        interceptBack = { if (popup != GamePopup.Options) { onPopup(GamePopup.Options); true } else false },
        width = when (popup) { GamePopup.Details -> 640.dp; GamePopup.Collections -> 420.dp; GamePopup.Options -> 300.dp; GamePopup.Versions -> 470.dp },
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
            if (popup == GamePopup.Versions) PopupTitle("Versions", "The tile plays the ticked one. Each keeps its own saves.")
            else PopupTitle(com.joeysretro.joey64.launcher.components.gameName(game.title))
            when (popup) {
                GamePopup.Options -> {
                    JoeyOption("Play", modifier = Modifier.initialFocus(from == null && back == null && !paksBack && !speechBack)) { onPopup(null); onPlay() }
                    // Approved mockup 3: which copy this is, and the game's other copies.
                    versions?.let { v ->
                        val label = model.versionLabels(v).getOrNull(v.copies.indexOfFirst { it.id == game.id })?.ifEmpty { null }
                        JoeyOption("Version", modifier = Modifier.initialFocus(from == GamePopup.Versions), value = (label ?: "${v.copies.size} copies") + "  ›") {
                            from = GamePopup.Versions; onPopup(GamePopup.Versions)
                        }
                    }
                    // Approved netplay6 screen 8 (the v2 Play together, renamed Netplay).
                    // A 1-player game can't be hosted (Joey 2026-11-10): greyed "1 player only".
                    if (model.onePlayerOnly(game)) JoeyOption("Netplay", value = "1 player only", enabled = false) {}
                    else JoeyOption("Netplay", modifier = at("netplay"), value = "›") { onPopup(null); model.openNetplay(game, fromOptions = true) }
                    JoeyOption("Details", modifier = Modifier.initialFocus(from == GamePopup.Details)) { from = GamePopup.Details; onPopup(GamePopup.Details) }
                    // Left out only once read as having no readable file.
                    if (gameSettings != null || !settingsRead) JoeyOption("Game settings", modifier = at("settings"),
                        value = gameSettings?.let { "$it  ›" } ?: "›") {
                        model.openGameSettings(game) { onPopup(null) }; model.openedFromOptions(game.id, "settings") }
                    // Approved paksmenu mockup 2026-11-17, screen 1: under Game settings; only once the game's file is known.
                    if (saveName != null) JoeyOption("Paks", modifier = Modifier.initialFocus(paksBack && from == null),
                        value = (paksValue ?: "") + "  ›") { paksOpen = true; speechBack = false }
                    if (speech != null) JoeyOption("Speech model", modifier = Modifier.initialFocus(speechBack && from == null),
                        value = when (speechReady) { true -> "${speech.name} · ${speech.mb} MB"; false -> "Not downloaded"; null -> "" } + "  ›") {
                        speechOpen = true; paksBack = false }
                    com.joeysretro.joey64.launcher.components.PopupDivider()
                    JoeyOption("Cheats", modifier = at("cheats"), value = "›") { model.openCheats(game) { onPopup(null) }; model.openedFromOptions(game.id, "cheats") }
                    // no onPopup(null): see openCheats
                    if (signedIn) JoeyOption("Achievements", modifier = at("achievements"), value = "›") {
                        model.openAchievements(game); model.openedFromOptions(game.id, "achievements") }
                    // Saves always opens (on the empty save when there's none). Screenshots is its second tab (approved
                    // paksmenu mockup 2026-11-17, screens 1-2): the row says both counts.
                    if (counts != null || !countsRead) JoeyOption("Saves", modifier = at("saves").then(at("screenshots")),
                        value = (counts?.optionsLabel?.let { "$it  ›" } ?: "›")) {
                        model.openSaves(game) { onPopup(null) }; model.openedFromOptions(game.id, "saves") }
                    com.joeysretro.joey64.launcher.components.PopupDivider()
                    JoeyOption("Add to collection", modifier = Modifier.initialFocus(from == GamePopup.Collections), value = "›") {
                        from = GamePopup.Collections; onPopup(GamePopup.Collections)
                    }
                    // Settings › Library (approved mockup 2026-11-08, screen 8): the game leaves the library,
                    // Search and the filters; Settings › Library › Hidden games shows it again. Its tile goes,
                    // so focus lands on the grid's first game rather than the rail.
                    // A hidden game (the Hidden view, approved D7 2026-11-11): Show again where Hide game is.
                    if (game.hiddenAt != null) JoeyOption("Show again") { onPopup(null); model.setHidden(game, false) { gridLanding?.arm() } }
                    else JoeyOption("Hide game") { onPopup(null); model.setHidden(game, true) { gridLanding?.arm() } }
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
 * The Versions rows (approved mockup 3): each copy's line ("USA", "USA · Rev 2", "Japan"), under it the copy's own
 * name when it isn't the tile's ("Zelda no Densetsu - Toki no Ocarina"), its play time and states; the tick on the
 * copy the tile plays, where focus starts.
 */
@Composable
private fun VersionsBody(v: com.joeysretro.joey64.launcher.library.LibraryArrange.Versions, model: LibraryModel, onPick: (LibraryGame) -> Unit) {
    val labels = remember(v) { model.versionLabels(v) }
    val name = remember(v) { com.joeysretro.joey64.launcher.library.LibraryArrange.shortTitle(v.plays.title).lowercase() }
    v.copies.forEachIndexed { i, copy ->
        val states by produceState<Int?>(null, copy.id) { value = model.savesCounts(copy)?.states }
        val own = com.joeysretro.joey64.launcher.library.LibraryArrange.shortTitle(copy.title)
        val detail = listOfNotNull(
            own.takeIf { it.lowercase() != name },
            copy.playSeconds.takeIf { it > 0 }?.let { "Played " + DetailsText.playTime(it).replaceFirstChar { c -> c.lowercase() } },
            states?.takeIf { it > 0 }?.let { if (it == 1) "1 save state" else "$it save states" },
        ).joinToString(com.joeysretro.joey64.launcher.library.CopyLabels.SEPARATOR).ifEmpty { null }
        val plays = copy.id == v.plays.id
        JoeyRow(labels.getOrNull(i)?.ifEmpty { null } ?: copy.title, Modifier.initialFocus(plays), detail = detail,
            trailing = if (plays) { _ -> PickerTick() } else null) { onPick(copy) }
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
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    val stacked = conf.screenHeightDp > conf.screenWidthDp && maxWidth < 190.dp + 18.dp + 280.dp
    val art: @Composable () -> Unit = {
        val (source, focused) = rememberFocusState()
        val shape = RoundedCornerShape(5.dp)
        val file = model.cover(game.copy(art = d.art))
        val picture by rememberCover(file)
        Box(
            Modifier.padding(top = 4.dp).size(190.dp, 131.dp).initialFocus().coverSelection(focused, 5.dp)
                .background(c.chip, shape).pressable(source, onClick = onCover),
            contentAlignment = Alignment.Center,
        ) {
            val p = picture
            if (p != null) Image(p, contentDescription = "Box art", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(shape))
            else if (file == null) Text(com.joeysretro.joey64.launcher.components.gameName(game.title), style = JoeyTheme.type.tile, color = c.textSecondary, textAlign = TextAlign.Center,
                maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
        }
    }
    val info: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            val now = System.currentTimeMillis()
            val rows = listOf(
                "Last played" to DetailsText.lastPlayed(d.lastPlayedAt, now, java.time.ZoneId.systemDefault()),
                "Play time" to DetailsText.playTime(d.playSeconds),
                "File" to (d.file ?: ""),
                "Revision" to DetailsText.revision(d.revision),
                "Region" to DetailsText.region(d.regionCode),
                "Size" to DetailsText.size(d.romSize),
            )
            for ((label, value) in rows) DetailRow(label, value)
            DetailRow("RA hash", d.md5, code = true)
        }
    }
    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { art(); info(Modifier.fillMaxWidth()) }
    else Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { art(); info(Modifier.weight(1f)) }
    }
}

@Composable
private fun DetailRow(label: String, value: String, code: Boolean = false) {
    val c = JoeyTheme.colors
    InfoRow(label, value, labelColor = c.textDim, valueColor = c.text,
        valueStyle = if (code) JoeyTheme.type.code else JoeyTheme.type.row, modifier = Modifier.padding(horizontal = 0.dp))
}

/**
 * Change box art (approved 2026-11-04, details2.html): Choose image... (Android's picker),
 * Downloaded art (only when one was downloaded), No box art. A tick marks the one in use.
 * [onDone] true when the cover changed.
 */
@Composable
private fun BoxArtPopup(game: LibraryGame, d: GameDetails?, model: LibraryModel, onDone: (Boolean) -> Unit) {
    val c = JoeyTheme.colors
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { onDone(model.chooseImage(game, uri)) }
    }
    val inUse = d?.art
    JoeyDialog(onDismiss = { onDone(false) }, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 300.dp) {
        Column {
            PopupTitle("Box art")
            @Composable
            fun Choice(label: String, on: Boolean, land: Boolean, onClick: () -> Unit) =
                JoeyRow(label, modifier = Modifier.initialFocus(land), trailing = { focused ->
                    if (on) Icon(painterResource(R.drawable.ic_tick), contentDescription = "In use",
                        tint = rowTextColor(c, focused, c.value), modifier = Modifier.size(18.dp))
                }, onClick = onClick)
            // Focus lands on the one in use, as in every choice popup (A8 2026-11-12: it was always Choose image…).
            val downloaded = model.hasDownloaded(game)
            val none = inUse == ArtKind.Hidden || inUse == ArtKind.None
            val onDownloaded = downloaded && inUse == ArtKind.Downloaded
            Choice("Choose image…", inUse == ArtKind.Custom, land = !none && !onDownloaded) { pick.launch(arrayOf("image/*")) }
            if (downloaded) Choice("Downloaded art", inUse == ArtKind.Downloaded, land = onDownloaded) { scope.launch { model.chooseArt(game, ArtKind.Downloaded); onDone(true) } }
            Choice("No box art", none, land = none) { scope.launch { model.chooseArt(game, ArtKind.Hidden); onDone(true) } }
        }
    }
}
