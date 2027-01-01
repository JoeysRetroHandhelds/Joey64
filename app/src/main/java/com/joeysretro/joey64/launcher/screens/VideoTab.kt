package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.TwoColumns
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.DeviceNote
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.RowTag
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.ExtraKind
import com.joeysretro.joey64.video.GameExtras
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.pow

/**
 * Settings › Video (mockup, 2026-11-07: scratchpad build_video.py). Left, Picture:
 * Resolution, Aspect ratio, Crop edges (mockup 2026-11-09, CropPopups.kt), Widescreen, 60 fps (version A, 2026-11-08: build_enh.py), Integer scaling,
 * Screen orientation, Fill the camera cutout. Right,
 * Look: Colour (popup with a preview), Sharpening, Shader, Sides of the picture, Overlay (Picture mockup
 * 2026-11-08, PicturePopups.kt), Black frame insertion; Advanced: Renderer, GPU driver, Frame pacing (on the tab since
 * 2026-11-13, a popup before) and N64 video filters (its popup; Thermal fallback moved to Emulation 2026-11-08). For All games or one game
 * ([target], the chip in Settings' header): a game keeps only the rows changed for it, each with
 * the yellow dot, and Y puts the focused row back to All games.
 */
@Composable
fun VideoTab(target: String?, onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit, modifier: Modifier = Modifier,
             /** Game settings' changed row to open at: a row id ("res", "col"), "adv:<row>" or "filters:<row>". */
             start: String? = null,
             /** In game: Shader, Sides and Overlay open the Picture panel over the game ("sh", "sd", "ov"), Crop edges its own ("crop"), instead of their popups. */
             onPicturePanel: ((String) -> Unit)? = null,
             /** In game: the rows whose choices open over the game ([VideoPanel]) through [onVideoPanel]. */
             panelRows: Set<String> = emptySet(), onVideoPanel: (String) -> Unit = {}, nav: PageNav = PageNav.none,
             /** In game: Resolution, this game's or Global's, changes the running play, so its steps go by the driver that play has. */
             resLive: Boolean = false) {
    val context = LocalContext.current
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val store = remember { VideoStore(context) }
    var version by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version, target) { target?.let { store.game(it) } ?: emptyMap() }
    val v = VideoSettings.resolve(all, own)
    val lowAudio = remember(context, target) {
        com.joeysretro.joey64.audio.AudioStore(context).forGame(target).latencyMode == 1
    }
    val pacing = PacingDisplay(v[VideoKey.Pacing], lowAudio)
    val paceNote = if (pacing.explain) stringResource(R.string.video_pacing_low_audio) else null
    val autoPace = VideoChoices.label(words, VideoKey.Pacing, pacing.auto)
    val paceDetail = words.get(R.string.video_choice_pacing_auto_detail, autoPace, VideoKey.refreshHz)
    val startRow = when {
        start == null -> "res"
        // The Advanced rows are on the tab since 2026-11-13.
        start == "adv:renderer" -> "rend"
        start == "adv:driver" -> "drv"
        start == "adv:pacing" -> "pace"
        start.startsWith(AT) -> start.removePrefix(AT)
        start.startsWith("adv:") || start.startsWith("filters:") -> "filt"
        // A game's own HDR on a screen that has no HDR row: the page's first row.
        start in listOf("hdr", "hdrcal", "hdrpeak", "hdrwhite") && com.joeysretro.joey64.video.Hdr.active == null -> "col"
        else -> start
    }
    // Where focus lands as the tab or a page opens: the row asked for on the page it opened at, else the first one or the page just left.
    val opened = remember { nav.page }
    val onTv = remember { com.joeysretro.joey64.launcher.layout.Tv.isTv(context) }
    val landId = remember(nav.page, nav.from) {
        if (start != null && nav.page == opened && nav.from == null) startRow else nav.start(when (nav.page) {
            null -> "res"
            SettingsPage.Screens -> if (com.joeysretro.joey64.video.OtherScreen.tvRow(context)) "tvo" else if (com.joeysretro.joey64.video.OtherScreen.second(context) == null)
                (if (com.joeysretro.joey64.video.OtherScreen.PAGES) "portrait" else "ori")
                else if (com.joeysretro.joey64.video.OtherScreen.PAGES) "cmp" else "swp"
            else -> videoRowIds(nav.page).first()
        }).let { if (onTv && it == SettingsPage.Screens.key) (if (nav.forGame != null) PageNav.FOR else "res") else it } // a TV has no row for that page
    }
    @Composable fun land(id: String) = Modifier.initialFocus(id == landId)
    var focused by remember(nav.page) { mutableStateOf(landId) }
    var popup by remember { mutableStateOf<VPopup?>(when {
        startRow in panelRows -> null
        start == "col" -> VPopup.Colour
        start == "shp" -> VPopup.Sharpen
        start?.startsWith("filters:") == true -> VPopup.Filters(start.substringAfter(':'))
        else -> null
    }) }

    // Opened at a changed row that has a page of its own: in game that is its panel.
    if (startRow in panelRows && (start == "col" || start == "shp" || start?.startsWith("filters:") == true)) LaunchedEffect(Unit) {
        onVideoPanel(if (start.startsWith("filters:")) "filt:" + start.removePrefix("filters:") else startRow)
    }

    // From the store, not this composition's maps: the Y handler and popups can hold an older composition's
    // functions, which wrote the tab as it was then and undid the changes since (code audit 3, M26).
    fun set(changes: Map<VideoKey, String>) {
        // Set on a game's page or not, these are every game's.
        val every = if (target == null) changes else changes.filterKeys { it in VideoKey.ALL_GAMES }
        if (every.isNotEmpty()) store.saveAll(store.all() + every)
        if (target != null && every.size < changes.size) store.saveGame(target, (store.game(target) ?: emptyMap()) + (changes - every.keys))
        version++
        // All games' Screen orientation turns the library at once (orient mockup 2026-12-07); in game it waits for the library.
        if (target == null && (VideoKey.Orientation in changes || VideoKey.OrientationUse in changes)) turnLibrary(context)
        if (VideoKey.Hdr in changes) com.joeysretro.joey64.video.HdrGame.now?.saved()
        if (VideoKey.TexPack in changes) com.joeysretro.joey64.video.LivePack.of(target)?.picked()
    }
    fun set(k: VideoKey, value: String) = set(mapOf(k to value))
    // HDR (hdr-calibrate mockup 2026-12-25): its rows are there only on a screen that takes HDR10; the numbers are the screen's.
    val hdrScreen = com.joeysretro.joey64.video.Hdr.active
    val route = com.joeysretro.joey64.video.Hdr.tv
    val editingHdr = popup is VPopup.HdrNumber || (popup as? VPopup.Choice)?.key == VideoKey.Hdr
    if (editingHdr) {
        val openedOn = remember { route }
        if (openedOn !== route || hdrScreen == null) LaunchedEffect(Unit) { popup = null }
    }
    val hdrStore = remember { com.joeysretro.joey64.video.HdrStore(context) }
    val hdrPick = remember(version, hdrScreen) { hdrScreen?.let { hdrStore.of(it) } ?: com.joeysretro.joey64.video.HdrPick() }
    val hdrNote = when { !hdrPick.done -> words.get(R.string.video_hdr_first); hdrPick.failed && v.on(VideoKey.Hdr) -> words.get(R.string.video_hdr_failed); else -> null }
    fun setHdr(change: (com.joeysretro.joey64.video.HdrPick) -> com.joeysretro.joey64.video.HdrPick) {
        val s = hdrScreen ?: return
        if (route !== com.joeysretro.joey64.video.Hdr.tv) return
        hdrStore.save(s, change(hdrStore.of(s)))
        version++
        com.joeysretro.joey64.video.HdrGame.now?.saved()
    }
    /** Peak brightness's or Normal white's list, with the number in use in it, and that number. */
    fun hdrNumbers(peak: Boolean): Pair<List<Int>, Int> {
        val s = hdrScreen ?: return emptyList<Int>() to 0
        val top = com.joeysretro.joey64.video.Hdr.peak(s, hdrPick)
        val cur = if (peak) top else com.joeysretro.joey64.video.Hdr.white(s, hdrPick, com.joeysretro.joey64.video.Hdr.gameSetting(context))
        return ((if (peak) com.joeysretro.joey64.video.Hdr.PEAKS else com.joeysretro.joey64.video.Hdr.whites(top)) + cur).distinct().sorted() to cur
    }
    fun setHdrNumber(peak: Boolean, n: Int) = setHdr { p -> if (peak) p.copy(peak = n) else com.joeysretro.joey64.video.Hdr.withWhite(hdrScreen!!, p, com.joeysretro.joey64.video.Hdr.gameSetting(context), n) }
    fun calibrate(row: String) { if (onPicturePanel != null) onPicturePanel(row) else popup = VPopup.HdrSteps }
    /** Y: the focused row back to All games (a game) or to its default (All games). */
    fun reset(keys: Collection<VideoKey>) {
        val back = if (target == null) keys.toSet() else VideoKey.resetOnGame(keys)
        if (target == null || back.any { it in VideoKey.ALL_GAMES }) store.saveAll(store.all() - back) else store.saveGame(target, (store.game(target) ?: emptyMap()) - back)
        version++
        if (target == null && (VideoKey.Orientation in keys || VideoKey.OrientationUse in keys)) turnLibrary(context)
        if (VideoKey.Hdr in keys) com.joeysretro.joey64.video.HdrGame.now?.saved()
    }
    fun dot(vararg keys: VideoKey) = target != null && keys.any { it in own }

    // Picture rows: presets and what Auto gives on this screen at this resolution.
    val pictures = remember { com.joeysretro.joey64.video.PictureStore(context) }
    var presetsVersion by remember { mutableIntStateOf(0) }
    val presets = remember(presetsVersion) { pictures.presets() }
    val autoSharp = com.joeysretro.joey64.video.Picture.autoSharp(v.step)
    val widescreenOn = target != null && v[VideoKey.Widescreen] != "off"
    val picCtx = PictureCtx(v, target, autoSharp, widescreenOn, pictures, presets, set = { set(it) }, presetsChanged = { presetsVersion++; version++ })

    // Widescreen and 60 fps: a game's versions from its cheat lists (downloaded now if they aren't kept); All games
    // shows how many games have them. Null while loading.
    val extras by androidx.compose.runtime.produceState<GameExtras?>(null, target) {
        value = if (target == null) GameExtras.NONE else withContext(Dispatchers.IO) {
            // A library error leaves the game without versions, as Emulation's look-up does (code audit 3, p2 L3).
            try {
                val game = com.joeysretro.joey64.launcher.data.LibraryDb.get(context).gameWithFile(target, com.joeysretro.joey64.states.GameStates::saveNameOf)
                val keys = com.joeysretro.joey64.cheats.CheatLogic.keys(game?.headerKey)
                // Downloaded only with Library › Download cheats on (settings audit 2026-12-10, D1), as Cheats and the scan do.
                val download = com.joeysretro.joey64.launcher.settings.SettingsStore(context).settings.first().downloadCheats
                val lists = com.joeysretro.joey64.cheats.CheatLists(context).sourcesForGame(keys, download = download)
                if (lists == null) GameExtras.NONE else GameExtras.from(lists, keys.firstOrNull())
            } catch (e: Exception) { com.joeysretro.joey64.JLog.e("Joey64Video", "can't look up $target's versions: $e"); GameExtras.NONE }
        }
    }
    // Widescreen is automatic widescreen alone (2026-12-20): the row turns it on for games on AutoWide's list, and shows a
    // game with a 16:9 mode of its own at 16:9 (OwnWidescreen), so those two kinds have Off and On; any other has none.
    var wideOwn by remember(target) { androidx.compose.runtime.mutableStateOf(false) }
    // A game widescreen changes the memory of (AutoWide.offInHardcore): Hardcore plays go without, this one or the next.
    var wideCamera by remember(target) { androidx.compose.runtime.mutableStateOf(false) }
    val hardcoreNext = remember { com.joeysretro.joey64.achievements.RaHardcore.on() || com.joeysretro.joey64.achievements.RaHardcore.wanted(context) }
    val wideListed by androidx.compose.runtime.produceState<Boolean?>(null, target) {
        value = if (target == null) true else withContext(Dispatchers.IO) {
            try {
                val game = com.joeysretro.joey64.launcher.data.LibraryDb.get(context).gameWithFile(target, com.joeysretro.joey64.states.GameStates::saveNameOf)
                wideOwn = com.joeysretro.joey64.video.OwnWidescreen.where(game?.headerId) != null && !com.joeysretro.joey64.video.AutoWide.overOwn(game?.md5)
                wideCamera = com.joeysretro.joey64.video.AutoWide.offInHardcore(game?.md5)
                wideOwn || com.joeysretro.joey64.video.AutoWide.listed(game?.md5)
            } catch (e: Exception) { false }
        }
    }
    /** Widescreen's choices for one game: Off and On when it's on the list, none otherwise. */
    fun wideOptions(): List<ExtraOption> = if (wideListed == true)
        listOf(ExtraOption("off", words.get(R.string.common_off), null, false), ExtraOption(GameExtras.ALL, words.get(R.string.common_on), null, false))
        else emptyList()
    fun wideCurrent(): String = if (com.joeysretro.joey64.video.AutoWide.rowOff(v[VideoKey.Widescreen])) "off" else GameExtras.ALL
    // The game's header code: Crop edges shows a game's own default (GameCrop: Ocarina of Time).
    val gameCode by androidx.compose.runtime.produceState<String?>(null, target) {
        value = target?.let { t -> withContext(Dispatchers.IO) { com.joeysretro.joey64.video.GameCrop.codeFor(context, t) } }
    }
    // The cheat index (91 KB) is read off the main thread: only the popup shows it (code audit 3, p2 L8).
    val counts by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, target) {
        value = if (target == null) withContext(Dispatchers.IO) { com.joeysretro.joey64.cheats.CheatLists(context).extrasCounts() } else null
    }
    val hardcore = com.joeysretro.joey64.achievements.RaHardcore.on()
    val fpsTitle = stringResource(if (extras?.pal == true) R.string.video_row_50fps else R.string.video_row_60fps)
    /** The row's value, and whether it can be changed (greyed: Hardcore, or no code for this game). */
    fun extraValue(k: ExtraKind): Pair<String, Boolean> {
        val key = if (k == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
        val x = extras
        return when {
            hardcore && k == ExtraKind.Fps -> words.get(R.string.video_off_in_hardcore) to false // widescreen stays in Hardcore (2026-11-16)
            target == null -> VideoChoices.label(words, key, v[key]) to true
            k == ExtraKind.Widescreen -> when (wideListed) {
                null -> "" to false
                false -> words.get(R.string.video_none_for_game) to false
                true -> if (wideCamera && hardcoreNext) words.get(R.string.video_off_in_hardcore) to false else words.get(if (wideCurrent() == "off") R.string.common_off else R.string.common_on) to true
            }
            x == null -> "" to false
            x.of(k).isEmpty() -> words.get(R.string.video_none_for_game) to false
            else -> (x.pick(k, v[key])?.label(words) ?: words.get(R.string.common_off)) to true
        }
    }

    // Texture packs (mockup 2026-11-15; TexPackScreens.kt): folders and packs read off the main thread, again after a folder changes.
    // The last scan shows at once; the folders are then looked through again, so packs put in a folder later are found.
    var texVersion by remember { mutableIntStateOf(0) }
    // A conversion that ends while shown: its pack is read again (no rescan), so its line says Converted (Duo 2026-11-16:
    // it said Converting until the tab was opened again).
    var texConvEnded by remember { mutableIntStateOf(0) }
    val texScanned = remember { intArrayOf(0) }
    val tex by androidx.compose.runtime.produceState(TexState.EMPTY, target, texVersion, texConvEnded) {
        val rescan = texVersion > texScanned[0]
        texScanned[0] = texVersion
        val first = withContext(Dispatchers.IO) { readTexState(context, target, rescan = rescan) }
        value = first
    }
    // Card 3 (A on a pack) and card 2 / 4 (after a pick, or an older folder's packs), queue 5ad.
    var texPackOpen by remember { mutableStateOf<com.joeysretro.joey64.video.TexPack?>(null) }
    var texLook by remember { mutableStateOf<com.joeysretro.joey64.video.TexPackStore.Look?>(null) }
    val texScope = androidx.compose.runtime.rememberCoroutineScope()
    val texLookAt = { uri: android.net.Uri, file: Boolean ->
        texScope.launch { texLook = withContext(Dispatchers.IO) { com.joeysretro.joey64.video.TexPackStore(context).look(uri, file) } }
        Unit
    }
    // Older folders asked about in this look (Not now leaves their packs read in place until the next one).
    val texOldAsked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var texPopup by remember { mutableStateOf(false) }
    // Global's Texture packs popup (texpopup mockup 2026-11-29): open while a card or picker over it runs, so it comes back.
    var texAll by remember { mutableStateOf(false) }
    // The panel choice a card was opened from: closing the popup lands back on it (queue 5ac;
    // a pick leaves the panel, so B went to the list's Texture packs row). Cleared once focus leaves the panel again.
    var texBack by remember { mutableStateOf<Int?>(null) }
    // GPU driver › Add a driver… (queue 5k, mockup drivers5k): the zip is checked and copied in, then the new
    // driver is focused in the panel; A on an added one opens its card, a zip that isn't a driver gets the card that says why.
    var drvVersion by remember { mutableIntStateOf(0) }
    val userDrivers = remember(drvVersion) { com.joeysretro.joey64.video.UserDrivers.load(context) }
    val drvAdreno = remember { com.joeysretro.joey64.video.UserDrivers.adreno(context) }
    var drvCard by remember { mutableStateOf<com.joeysretro.joey64.video.UserDriver?>(null) }
    // A driver other than Auto, or GLideN64, waiting on its confirm popup (drvconfirm mockup 2026-12-06): the
    // key, the value and what follows the pick (the choices popup closing).
    var confirmPick by remember { mutableStateOf<Triple<VideoKey, String, () -> Unit>?>(null) }
    /** A pick from a list: a driver other than Auto, or GLideN64, asks first (DriverConfirm); [after] runs once it's set. */
    fun pick(k: VideoKey, value: String, after: () -> Unit = {}) {
        // HDR's first On on a screen: the two steps, and it goes on at their end.
        if (k == VideoKey.Hdr && value == "on" && !hdrPick.done) { after(); calibrate("hdr"); return }
        if (DriverConfirm.asks(k, value, v[k])) confirmPick = Triple(k, value, after) else { set(k, value); after() }
    }
    var drvBad by remember { mutableStateOf<String?>(null) }
    var drvAlready by remember { mutableStateOf<String?>(null) }
    var drvLand by remember { mutableStateOf<String?>(null) }
    val drvPicker = rememberFilePicker(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        // Cancelled: back on Add a driver…, where the user came from (TV audit 2026-11-29).
        if (uri == null) drvLand = DRV_ADD_ROW
        if (uri != null) texScope.launch {
            when (val r = withContext(Dispatchers.IO) { com.joeysretro.joey64.video.UserDrivers.add(context, uri) }) {
                is com.joeysretro.joey64.video.UserDrivers.Result.Added -> { drvAlready = null; drvLand = r.d.value; drvVersion++ }
                is com.joeysretro.joey64.video.UserDrivers.Result.Already -> { drvAlready = r.d.value; drvLand = r.d.value; drvVersion++ }
                is com.joeysretro.joey64.video.UserDrivers.Result.Bad -> drvBad = r.why
            }
        }
    }
    fun pickDriver() = drvPicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
    // Add packs from a folder / Add a pack file (queue 5ad): the pick is looked through, then card 2 asks before anything is copied.
    val texPicker = rememberFilePicker(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { rememberPicked(context, PickedFolder.TexturePacks, uri); texLookAt(uri, false) }
    }
    // Add a pack file (queue 5t): a .zip, .7z, .hts or .htc; the picker shows archives and plain binary files (it can't
    // filter by extension, and .rar's own types are left out), and anything else picked isn't added. Android's type for
    // .htc is text/x-component (the old HTML Component), so without it a .htc was greyed in the picker (RG477M 2026-11-29).
    val texFilePicker = rememberFilePicker(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) texLookAt(uri, true)
    }
    // PNG packs converting in the background (mockup texpacks4): their bars move while shown, and the first time
    // one starts, notifications are asked for once (screen 1).
    val texConverting = tex.index.filter { tex.converting(it) }
    TexConvPoll(texConverting.isNotEmpty())
    val texJob = com.joeysretro.joey64.video.TexConvert.status.value?.cur?.id
    val texLastJob = remember { arrayOfNulls<String>(1) }
    androidx.compose.runtime.LaunchedEffect(texJob) {
        if (texLastJob[0] != null && texJob != texLastJob[0]) texConvEnded++
        texLastJob[0] = texJob
    }
    var texAsk by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(texConverting.isNotEmpty()) {
        if (texConverting.isNotEmpty() && withContext(Dispatchers.IO) { com.joeysretro.joey64.video.TexConvert.shouldAsk(context) }) texAsk = true
    }
    val notifyAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    val texInfo = if (target == null) texAllPanel(words, tex, v[VideoKey.TexPack], { set(VideoKey.TexPack, it) }, { p, i -> texBack = i; texPackOpen = p }, { i -> texBack = i; texPicker.launch(pickerStart(context, PickedFolder.TexturePacks)) },
            { i -> texBack = i; texFilePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/x-7z-compressed", "application/octet-stream", "text/x-component")) }, texBack)
        else texGamePanel(words, context, tex, v[VideoKey.TexPack], target) { set(VideoKey.TexPack, it) }

    // The handler is set once per target; it calls this composition's Y through rememberUpdatedState.
    val onY by rememberUpdatedState { if (popup == null) {
        when (focused) {
            "hdrpeak" -> setHdr { it.copy(peak = 0) }
            "hdrwhite" -> setHdr { it.copy(white = 1f) }
            else -> VIDEO_ROW_KEYS[focused]?.let { reset(it) }
        }
        true
    } else false }
    LaunchedEffect(target) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    // A greyed row (a focus stop where A does nothing) has no "A Change": BFI with no 120 Hz mode, Sharpening under a RetroArch preset.
    val greyed = (focused == "bfi" && !VideoKey.bfiScreen) || (focused == "shp" && com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader]))
    // Interpolation, Interpolate to and Lossless Scaling file (InterpolationPanel): one state for the three rows.
    val lossless = remember { com.joeysretro.joey64.video.LosslessFile(context) }
    var lsVersion by remember { mutableIntStateOf(0) }
    var lsBad by remember { mutableStateOf(false) }
    var lsPicked by remember { mutableIntStateOf(0) }
    val lsAddedAt = remember(lsVersion) { if (lossless.added) lossless.addedAt else 0L }
    val lsPicker = rememberFilePicker(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) texScope.launch {
            lsBad = !withContext(Dispatchers.IO) { com.joeysretro.joey64.video.LosslessFile.pick(context, uri) }
            lsVersion++; lsPicked++
        }
    }
    val interpNotHere by androidx.compose.runtime.produceState(emptySet<String>(), target) {
        value = if (target == null) emptySet() else withContext(Dispatchers.IO) {
            try {
                com.joeysretro.joey64.video.InterpList.of(context, com.joeysretro.joey64.launcher.data.LibraryDb.get(context)
                    .gameWithFile(target, com.joeysretro.joey64.states.GameStates::saveNameOf)?.md5)
            } catch (e: Exception) { emptySet() }
        }
    }
    val runAheadRuns by androidx.compose.runtime.produceState(true, target, version) {
        value = target == null || withContext(Dispatchers.IO) {
            try {
                val g = com.joeysretro.joey64.launcher.data.LibraryDb.get(context).gameWithFile(target, com.joeysretro.joey64.states.GameStates::saveNameOf)
                runAheadAvailable(context, target, g)
            } catch (e: Exception) { true }
        }
    }
    val emu = remember(target, version) { com.joeysretro.joey64.emulation.EmuStore(context).forGame(target) }
    val interp = InterpolationPanel(words, v, com.joeysretro.joey64.video.Interpolation.of(v,
        parallel = when (v[VideoKey.Renderer]) { "parallel" -> true; "gliden64" -> false; else -> lastPick(context, "auto_renderer") != "gliden64" },
        room = com.joeysretro.joey64.MainActivity.playingInRoom,
        runAhead = runAheadRuns && emu[com.joeysretro.joey64.emulation.EmuKey.RunAhead] != "off", frameSkip = emu[com.joeysretro.joey64.emulation.EmuKey.FrameSkip] != "off",
        fps = target != null && !hardcore && extras?.pick(ExtraKind.Fps, v[VideoKey.Fps]) != null,
        pal = gameCode?.getOrNull(3)?.let { com.joeysretro.joey64.launcher.library.RomRegion.of(it).pal } == true,
        lsRuns = remember(v[VideoKey.Driver]) { com.joeysretro.joey64.video.InterpGpu.lsRuns(context, v[VideoKey.Driver]) },
        lsFile = lsAddedAt != 0L, notHere = interpNotHere), fpsTitle, lsAddedAt, lsBad)
    val onInterp = focused in InterpolationPanel.ROWS
    LaunchedEffect(focused) { if (focused != "lsfile") lsBad = false }

    // Offered only when it would change something: the row isn't at its default, or the game has its own.
    val resettable = when (focused) {
        "hdrpeak" -> hdrPick.peak != 0
        "hdrwhite" -> hdrPick.white != 1f
        else -> VIDEO_ROW_KEYS[focused].orEmpty().let { keys ->
            if (target == null) differs(v, keys)
            else VideoKey.resetOnGame(keys).let { back -> if (back.any { it in VideoKey.ALL_GAMES }) differs(v, back) else back.any { it in own } }
        }
    }
    val hints = if (navRow(focused)) navHints(words, focused)!! else listOfNotNull((if (onInterp) interp.hint(focused) else R.string.hint_change.takeIf { !greyed })?.let { Hint("A", words.get(it)) },
        if (!resettable) null else Hint("Y", words.get(if (target == null || focused in EVERY_GAME_ROWS || focused == "hdrpeak" || focused == "hdrwhite") R.string.hint_reset_to_default else R.string.hint_use_global)), Hint("B", words.get(R.string.hint_back)))

    // One list with the panel beside it (2026-11-11, setlist_mock.png): Picture, then Look, then Advanced.
    val panel = remember(nav.page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    // A narrow screen has no panel to say what became of the picked file: its popup comes back up.
    LaunchedEffect(lsPicked) { if (lsPicked > 0 && !panel.isWide) popup = VPopup.Interp("lsfile") }
    val texCard = texPackOpen != null || texLook != null
    // A driver just added (or one already there): the panel opens on it.
    androidx.compose.runtime.LaunchedEffect(drvVersion, drvLand) {
        if (drvLand != null) panel.enter()
    }
    androidx.compose.runtime.LaunchedEffect(texCard, texBack) { if (target != null && !texCard && texBack != null && !panel.isInside) panel.enter() }
    androidx.compose.runtime.LaunchedEffect(panel.isInside) {
        if (!panel.isInside && !texCard) texBack = null
        // A driver landing is used once (TV audit 2026-11-29: it stayed and every later ▶ landed on the added driver).
        if (!panel.isInside && drvCard == null && drvBad == null) drvLand = null
    }
    // Folders picked before queue 5ad: the first time Texture packs is opened (each look), card 2 asks once for each.
    val texLooking = target == null && focused == "tex" && (panel.isInside || texPopup || texAll)
    androidx.compose.runtime.LaunchedEffect(texLooking, tex.old, texCard) {
        if (texLooking && !texCard) tex.old.firstOrNull { it.uri !in texOldAsked }?.let { texLook = it }
    }
    androidx.compose.runtime.LaunchedEffect(texLooking) { if (!texLooking && !texCard) texOldAsked.clear() }
    val failedDrivers = remember { failedDrivers(context) }
    val resNoteOwn = remember { com.joeysretro.joey64.video.ResNote.of(context) }
    // A RetroArch preset that takes the source size plays the game at Native (2026-12-06): the Resolution row says so.
    // Only on parallel-RDP (the rule is the start's, for parallel-RDP alone), and a Your preset that holds one counts.
    val slangName = remember(v[VideoKey.Shader], presets) { com.joeysretro.joey64.video.Slang.of(v[VideoKey.Shader], pictures::preset) }
    val playsParallel = when (v[VideoKey.Renderer]) { "parallel" -> true; "gliden64" -> false; else -> lastPick(context, "auto_renderer") != "gliden64" }
    val slangWantsNative = remember(slangName, v[VideoKey.ShaderResolution]) {
        com.joeysretro.joey64.video.SlangStore(context).wantsNative(slangName, v[VideoKey.ShaderResolution])
    }
    val slangNative = playsParallel && slangWantsNative
    // The steps this GPU can't draw are greyed, and a saved one says what it plays at (above-4x mockup A, 2026-12-27).
    val resTop = remember(v, version) { com.joeysretro.joey64.video.ResTop.here(context, v, live = resLive) }
    val resNote = com.joeysretro.joey64.video.ResTop.box(words, resTop, v[VideoKey.Resolution], !slangNative, resNoteOwn)
    val speedTried = remember { speedTried(context) }
    val changed = target != null && VIDEO_ROW_KEYS[focused].orEmpty().any { it in own }
    val (title, text) = when (focused) {
        "ws" -> words.get(R.string.video_row_widescreen) to if (wideCamera && hardcoreNext && wideListed == true) words.get(R.string.video_widescreen_hardcore) else if (wideOwn) words.get(R.string.video_help_widescreen_own) else extraText(words, ExtraKind.Widescreen, hardcore, target != null && wideListed == false)
        "fps" -> fpsTitle to extraText(words, ExtraKind.Fps, hardcore, target != null && extras?.fps?.isEmpty() == true)
        "interp" -> words.get(R.string.video_row_interp) to interp.help(focused)
        "interpto" -> words.get(R.string.video_row_interp_to) to interp.help(focused)
        "lsfile" -> words.get(R.string.video_row_ls_file) to interp.help(focused)
        // In game its choices show at once.
        "res".takeIf { it in panelRows } -> R.string.video_row_resolution.let { words.get(it) } to words.get(R.string.video_help_resolution_live)
        else -> describe(words, focused, v)
    }
    // A changed row keeps its own help under Global's value ("Applies when the game next starts.").
    val help = text
        .let { h -> if (focused != "drv") h else driverFailNote(words, v[VideoKey.Driver], failedDrivers)?.let { "$h $it" } ?: h }
        .let { h -> if (focused != "drv" || v[VideoKey.Driver] != "auto") h else speedLine(words, speedTried)?.let { "$h $it" } ?: h }
        .let { h -> if (focused == "res" && slangNative) words.get(R.string.video_res_slang_native, h, com.joeysretro.joey64.video.Slang.name(slangName ?: "")) else h }
        .let { h -> if (target != null && focused in EVERY_GAME_ROWS) words.get(R.string.settings_help_and_tab_row, h, words.get(R.string.video_same_for_every_game)) else h }
        .let { h -> if (changed) words.get(R.string.video_changed_for_game, allGamesNote(words, focused, VideoSettings.resolve(all, null), gameCode)) + "\n\n" + h else h }
    // The rows for a TV, now or once, and for a second screen; the TV that is connected, as it comes and goes.
    val tvRow = remember { com.joeysretro.joey64.video.OtherScreen.tvRow(context) }
    val twoScreens = remember { com.joeysretro.joey64.video.OtherScreen.second(context) != null }
    val screenRows = listOfNotNull(Triple("tvo", R.string.video_row_tv, VideoKey.TvOutput).takeIf { tvRow },
        Triple("cmp", R.string.video_row_companion, VideoKey.CompanionScreen).takeIf { twoScreens && com.joeysretro.joey64.video.OtherScreen.PAGES },
        Triple("portrait", R.string.video_row_portrait_page, VideoKey.PortraitPage).takeIf { !twoScreens && com.joeysretro.joey64.video.OtherScreen.PAGES },
        Triple("hints", R.string.video_row_hints, VideoKey.Hints).takeIf { com.joeysretro.joey64.video.OtherScreen.PAGES },
        Triple("swp", R.string.video_row_swap, VideoKey.SwapScreens).takeIf { twoScreens })
    val otherNow by androidx.compose.runtime.produceState<com.joeysretro.joey64.video.OtherScreenInfo?>(null) {
        fun read() = com.joeysretro.joey64.video.OtherScreen.tv(context)?.let { com.joeysretro.joey64.video.OtherScreen.info(it) }
        value = read()
        val manager = context.getSystemService(android.hardware.display.DisplayManager::class.java)
        val watch = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) { value = read() }
            override fun onDisplayRemoved(id: Int) { value = read() }
            override fun onDisplayChanged(id: Int) { value = read() }
        }
        manager.registerDisplayListener(watch, android.os.Handler(android.os.Looper.getMainLooper()))
        awaitDispose { manager.unregisterDisplayListener(watch) }
    }
    val otherLines = otherNow?.let { listOf(words.get(R.string.video_other_connected) to (it.name ?: words.get(R.string.video_other_tv)),
        words.get(R.string.video_other_picture) to it.picture) }.orEmpty()
    val choiceKey = mapOf("res" to VideoKey.Resolution, "asp" to VideoKey.Aspect, "hud" to VideoKey.HudPosition, "int" to VideoKey.Integer, "ori" to VideoKey.Orientation,
        "tvo" to VideoKey.TvOutput, "cmp" to VideoKey.CompanionScreen, "portrait" to VideoKey.PortraitPage, "hints" to VideoKey.Hints, "swp" to VideoKey.SwapScreens, "cut" to VideoKey.Cutout, "bfi" to VideoKey.Bfi, "hdr" to VideoKey.Hdr, "rend" to VideoKey.Renderer, "drv" to VideoKey.Driver, "pace" to VideoKey.Pacing)[focused]
        ?.takeIf { it != VideoKey.Bfi || VideoKey.bfiScreen } // greyed on a 60 Hz screen: its help only, no choices
    fun interpInfo(row: String, title: String, help: String) = interp.panel(row, title, help, onSet = { k, value -> set(k, value) },
        onChoose = { lsBad = false; lsPicker.launch(arrayOf("*/*")) },
        onRemove = { lsBad = false; com.joeysretro.joey64.video.LosslessFile.remove(context); lsVersion++; version++ })
    val slangOn = com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader])
    fun auto(k: VideoKey, pick: String?) = if (v[k] == "auto" && pick != null) words.get(R.string.video_auto_pick, pick) else VideoChoices.label(words, k, v[k])
    val renderer = when (lastPick(context, "auto_renderer")) { "parallel" -> "parallel-RDP"; "gliden64" -> "GLideN64"; else -> null }
    val driver = when (val d = lastPick(context, "driver")) { "system" -> stringResource(R.string.video_driver_system); "custom" -> stringResource(R.string.video_driver_your_own)
        else -> com.joeysretro.joey64.GpuRules.autoRan(d)?.shown }
    fun advanced(k: VideoKey) = auto(k, when (k) { VideoKey.Renderer -> renderer; VideoKey.Driver -> driver; else -> autoPace })
    val colourValue = words.get(if (COLOUR_ROW_KEYS.all { v[it] == it.default }) R.string.video_colour_default else R.string.video_colour_changed)
    val bfiValue = if (VideoKey.bfiScreen) VideoChoices.label(words, VideoKey.Bfi, v[VideoKey.Bfi]) else stringResource(BFI_NEEDS)
    val sharpValue = if (slangOn) stringResource(R.string.video_off_with_preset) else sharpenValue(words, v)
    /** A page's rows with their values, for the panel of the row that opens it. */
    fun inside(page: SettingsPage): List<Pair<String, String>> {
        fun w(id: Int) = words.get(id)
        fun k(k: VideoKey) = VideoChoices.label(words, k, v[k])
        return when (page) {
            SettingsPage.FrameRate -> listOf(fpsTitle to extraValue(ExtraKind.Fps).first, w(R.string.video_row_interp) to interp.value("interp"),
                w(R.string.video_row_interp_to) to interp.value("interpto"), w(R.string.video_row_ls_file) to interp.value("lsfile"), w(R.string.video_row_bfi) to bfiValue)
            SettingsPage.Size -> listOf(w(R.string.video_row_crop) to com.joeysretro.joey64.video.GameCrop.label(words, gameCode, v), w(R.string.video_row_integer) to k(VideoKey.Integer),
                w(R.string.video_row_sides) to com.joeysretro.joey64.video.Picture.sidesLabel(words, v, widescreenOn), w(R.string.video_row_overlay) to com.joeysretro.joey64.video.Picture.overlayLabel(words, v))
            SettingsPage.Colour -> listOfNotNull(w(R.string.video_row_colour) to colourValue, w(R.string.video_row_sharpening) to sharpValue,
                w(R.string.video_row_filters) to v.lookLabel(words), if (hdrScreen != null) w(R.string.video_row_hdr) to k(VideoKey.Hdr) else null)
            SettingsPage.Screens -> screenRows.map { (_, label, key) -> w(label) to k(key) } + listOf(w(R.string.video_row_orientation) to orientValue(words, v, target == null), w(R.string.video_row_cutout) to k(VideoKey.Cutout))
            else -> listOf(w(R.string.video_row_renderer) to advanced(VideoKey.Renderer), w(R.string.video_row_driver) to advanced(VideoKey.Driver), w(R.string.video_row_pacing) to advanced(VideoKey.Pacing))
        }.map { (l, value) -> l to plainValue(value) }
    }

    val info = if (navRow(focused)) navPanel(words, nav, focused, ::inside)!! else when {
        onInterp -> interpInfo(focused, title, help)
        choiceKey == VideoKey.Driver -> {
            @Suppress("UNUSED_EXPRESSION") userDrivers
            val chs = VideoChoices.of(VideoKey.Driver)
            val firstUser = chs.indexOfFirst { it.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) }
            val rows = chs.mapIndexed { i, it ->
                val bad = com.joeysretro.joey64.GpuRules.failedText(words, failedDrivers[it.value])
                val fastest = if (it.value == "auto") speedDetail(words, speedTried) else null
                val user = i >= firstUser && firstUser >= 0
                val already = if (user && it.value == drvAlready) words.get(R.string.video_already_added) else null
                com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), bad ?: already ?: fastest ?: it.detail(words), it.value == v[VideoKey.Driver],
                    it.experimental, detailWarn = bad != null, section = if (i == firstUser) words.get(R.string.video_added_by_you) else null,
                    value = if (user) words.get(R.string.video_added) else null)
            } + (if (!com.joeysretro.joey64.video.UserDrivers.allowed) emptyList() else listOf(com.joeysretro.joey64.launcher.components.PanelChoice(words.get(ADD_DRIVER),
                if (drvAdreno.first) words.get(ADD_DRIVER_LINE) else addDriverOff(words, drvAdreno.second), enabled = drvAdreno.first, lock = !drvAdreno.first)))
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help, choices = rows,
                landAt = drvLand?.let { l -> if (l == DRV_ADD_ROW) chs.size else chs.indexOfFirst { it.value == l }.takeIf { it >= 0 } }) { i ->
                drvLand = null
                when {
                    i == chs.size -> if (drvAdreno.first) pickDriver()
                    chs[i].value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) -> drvCard = userDrivers.firstOrNull { it.value == chs[i].value }
                    else -> pick(VideoKey.Driver, chs[i].value)
                }
            }
        }
        choiceKey == VideoKey.Orientation -> {
            val which = VideoChoices.orientation
            val uses = if (target == null) VideoChoices.orientationUse else emptyList()
            val rows = which.mapIndexed { i, it ->
                com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), it.detail(words), it.value == v[VideoKey.Orientation],
                    section = if (i == 0) words.get(if (target == null) R.string.video_orient_which else R.string.video_orient_which_game) else null)
            } + uses.mapIndexed { i, it ->
                com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), it.detail(words), it.value == v[VideoKey.OrientationUse],
                    section = if (i == 0) words.get(R.string.video_orient_use) else null)
            }
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help, note = if (target != null) orientGameNote(words, VideoSettings.resolve(all, null)) else null, choices = rows) { i ->
                if (i < which.size) pick(VideoKey.Orientation, which[i].value) else pick(VideoKey.OrientationUse, uses[i - which.size].value)
            }
        }
        choiceKey != null -> VideoChoices.of(choiceKey).let { chs ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help, note = when (choiceKey) { VideoKey.Resolution -> resNote; VideoKey.Pacing -> paceNote; VideoKey.Hdr -> hdrNote; else -> null },
                lines = if (choiceKey == VideoKey.TvOutput) otherLines else emptyList(), choices =
                chs.map { val bad = if (choiceKey == VideoKey.Driver) com.joeysretro.joey64.GpuRules.failedText(words, failedDrivers[it.value]) else null
                    val fastest = if (choiceKey == VideoKey.Driver && it.value == "auto") speedDetail(words, speedTried) else null
                    com.joeysretro.joey64.launcher.components.PanelChoice(it.label(words), bad ?: fastest ?: if (choiceKey == VideoKey.Pacing && it.value == "auto") paceDetail
                        else (if (choiceKey == VideoKey.Resolution) com.joeysretro.joey64.video.ResTop.detail(words, resTop, it.value, v[choiceKey], !slangNative) else null) ?: it.detail(words),
                        it.value == v[choiceKey], it.experimental, enabled = choiceKey != VideoKey.Resolution || com.joeysretro.joey64.video.ResTop.open(resTop, it.value, v[choiceKey]), detailWarn = bad != null) }) { i -> pick(choiceKey, chs[i].value) }
        }
        focused == "hdrcal" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, note = words.get(R.string.video_hdr_screen))
        focused == "hdrpeak" || focused == "hdrwhite" -> hdrNumbers(focused == "hdrpeak").let { (all, cur) ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help, note = words.get(R.string.video_hdr_screen), choices = all.map {
                com.joeysretro.joey64.launcher.components.PanelChoice(words.get(R.string.video_hdr_nits, it), null, it == cur) }) { i -> setHdrNumber(focused == "hdrpeak", all[i]) }
        }
        focused == "ws" || focused == "fps" -> {
            val kind = if (focused == "ws") ExtraKind.Widescreen else ExtraKind.Fps
            val key = if (kind == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
            val x = extras
            val opts = when {
                !extraValue(kind).second -> emptyList()
                target == null -> VideoChoices.extrasAll.map { ch -> ExtraOption(ch.value, ch.label(words), if (ch.value == GameExtras.ALL) countsLine(words, kind, counts) else ch.detail(words), false) }
                kind == ExtraKind.Widescreen -> wideOptions()
                x != null -> listOf(ExtraOption("off", words.get(R.string.common_off), null, false)) + x.of(kind).map { ExtraOption(it.name, it.label(words), it.detail(words), it.wip) }
                else -> emptyList()
            }
            val cur = if (target == null) v[key] else if (kind == ExtraKind.Widescreen) wideCurrent() else x?.pick(kind, v[key])?.name ?: "off"
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
                opts.map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label, it.detail, it.value == cur, it.wip) }) { i -> set(key, opts[i].value) }
        }
        // Rows that open a page of their own: the panel shows what's set inside (mockup screen 5), A opens it.
        focused == "col" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = COLOUR_KEYS.map { k ->
            title2(words, k) to VideoSettings.colourLabel(k, v.int(k)) })
        focused == "shp" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf(words.get(R.string.video_row_sharpening) to sharpenValue(words, v)))
        focused == "filt" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf(words.get(R.string.video_look) to v.lookLabel(words)))
        focused == "tex" -> if (target == null) com.joeysretro.joey64.launcher.components.PanelInfo(texInfo.title, texInfo.help) else texInfo
        focused == "crop" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf(words.get(R.string.crop_trim) to VideoChoices.label(words, VideoKey.Trim, v[VideoKey.Trim]),
            words.get(R.string.video_row_crop) to com.joeysretro.joey64.video.GameCrop.label(words, gameCode, v)))
        else -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help)
    }

    key(nav.page) {
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier, own = com.joeysretro.joey64.launcher.gamesettings.rememberOwnLine(target == null, version, focused) { video() }) {
        run {
            @Composable
            fun row(id: String, label: String, k: VideoKey, experimental: Boolean = false) =
                JoeyRow(label, land(id), value = VideoChoices.label(words, k, v[k]).let { if (k == VideoKey.Resolution && !slangNative) com.joeysretro.joey64.video.ResTop.value(words, resTop, v[k], it) else it } + if (id in panelRows) "  ▾" else "", sideways = true, choices = id !in panelRows,
                    dot = dot(k), experimental = experimental, onFocused = { if (it) focused = id }) { if (id in panelRows) onVideoPanel(id) else if (!panel.enter()) popup = VPopup.Choice(k, row = id) }
            @Composable
            fun extra(id: String, k: ExtraKind) {
                val key = if (k == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
                val (value, enabled) = extraValue(k)
                JoeyRow(if (k == ExtraKind.Widescreen) stringResource(R.string.video_row_widescreen) else fpsTitle, land(id), value = value,
                    enabled = enabled, sideways = true, dot = dot(key), experimental = true, choices = true, onFocused = { if (it) focused = id }) { if (!panel.enter()) popup = VPopup.Extra(k) }
            }
            when (nav.page) {
                null -> {
                    ForGameRow(nav, landId) { focused = it }
                    SectionLabel(stringResource(R.string.video_section_picture))
                    row("res", stringResource(R.string.video_row_resolution), VideoKey.Resolution)
                    row("asp", stringResource(R.string.video_row_aspect), VideoKey.Aspect)
                    extra("ws", ExtraKind.Widescreen)
                    row("hud", stringResource(R.string.video_row_hud_position), VideoKey.HudPosition)
                    val slangFailed = remember(v) { if (slangOn) com.joeysretro.joey64.video.SlangStore(context).failures().keys else emptySet() }
                    JoeyRow(stringResource(R.string.video_row_shader), land("sh"), value = com.joeysretro.joey64.video.Picture.rowLabel(words, v, slangFailed) + "  ▾", sideways = true,
                        dot = dot(*SHADER_KEYS.toTypedArray()), onFocused = { if (it) focused = "sh" }) {
                        if (onPicturePanel != null) onPicturePanel("sh") else popup = VPopup.Picture(PicPage.Shader)
                    }
                    JoeyRow(stringResource(if (target == null) R.string.video_row_texture_packs else R.string.texpack_title_one), land("tex"),
                        value = texRowValue(words, tex, v[VideoKey.TexPack], target != null) + "  ▾", sideways = true, dot = dot(VideoKey.TexPack),
                        experimental = true, choices = onPicturePanel == null && target != null, onFocused = { if (it) focused = "tex" }) {
                        if (onPicturePanel != null) onPicturePanel("tex") else if (target == null) texAll = true else if (!panel.enter()) texPopup = true
                    }
                    SectionLabel(stringResource(R.string.settings_section_more))
                    for (p in SettingsPage.entries) if (p.tab == SettingsTab.Video && !(onTv && p == SettingsPage.Screens))
                        PageRow(p, nav, landId, videoRowIds(p).any { id -> dot(*VIDEO_ROW_KEYS[id].orEmpty().toTypedArray()) }) { focused = it }
                }
                SettingsPage.FrameRate -> {
                    extra("fps", ExtraKind.Fps)
                    for ((id, label) in listOf("interp" to stringResource(R.string.video_row_interp), "interpto" to stringResource(R.string.video_row_interp_to),
                            "lsfile" to stringResource(R.string.video_row_ls_file))) {
                        val on = interp.enabled(id)
                        JoeyRow(label, land(id), value = interp.value(id), enabled = on, sideways = true,
                            dot = dot(*VIDEO_ROW_KEYS[id].orEmpty().toTypedArray()), experimental = id == "interp",
                            choices = true, onFocused = { if (it) focused = id }) { if (on && !panel.enter()) popup = VPopup.Interp(id) }
                    }
                    JoeyRow(stringResource(R.string.video_row_bfi), land("bfi"),
                        value = bfiValue, enabled = VideoKey.bfiScreen,
                        sideways = true, dot = dot(VideoKey.Bfi), experimental = true,
                        choices = true, onFocused = { if (it) focused = "bfi" }) { if (!panel.enter()) popup = VPopup.Choice(VideoKey.Bfi, row = "bfi") }
                }
                SettingsPage.Size -> {
                    JoeyRow(stringResource(R.string.video_row_crop), land("crop"), value = com.joeysretro.joey64.video.GameCrop.label(words, gameCode, v) + "  ▾", sideways = true,
                        dot = dot(VideoKey.Crop, VideoKey.Trim, VideoKey.CropHow, VideoKey.Zoom), onFocused = { if (it) focused = "crop" }) {
                        if (onPicturePanel != null) onPicturePanel("crop") else popup = VPopup.Crop
                    }
                    row("int", stringResource(R.string.video_row_integer), VideoKey.Integer)
                    JoeyRow(stringResource(R.string.video_row_sides), land("sd"), value = com.joeysretro.joey64.video.Picture.sidesLabel(words, v, widescreenOn) + "  ▾",
                        sideways = true, dot = dot(*SIDES_KEYS.toTypedArray()), onFocused = { if (it) focused = "sd" }) {
                        if (onPicturePanel != null) onPicturePanel("sd") else popup = VPopup.Picture(PicPage.Sides)
                    }
                    JoeyRow(stringResource(R.string.video_row_overlay), land("ov"), value = com.joeysretro.joey64.video.Picture.overlayLabel(words, v) + "  ▾", sideways = true,
                        dot = dot(*OVERLAY_KEYS.toTypedArray()), onFocused = { if (it) focused = "ov" }) {
                        if (onPicturePanel != null) onPicturePanel("ov") else popup = VPopup.Picture(PicPage.Overlay)
                    }
                }
                SettingsPage.Colour -> {
                    JoeyRow(stringResource(R.string.video_row_colour), land("col"), value = "$colourValue  ▾", sideways = true, dot = dot(*COLOUR_ROW_KEYS.toTypedArray()),
                        onFocused = { if (it) focused = "col" }) { if ("col" in panelRows) onVideoPanel("col") else popup = VPopup.Colour }
                    // RetroArch preset mockup, screen 4: Sharpening is off while a RetroArch preset is used.
                    JoeyRow(stringResource(R.string.video_row_sharpening), land("shp"), value = if (slangOn) sharpValue else "$sharpValue  ▾",
                        enabled = !slangOn, sideways = true, dot = dot(VideoKey.Sharpen, VideoKey.SharpenStrength),
                        onFocused = { if (it) focused = "shp" }) { if ("shp" in panelRows) onVideoPanel("shp") else popup = VPopup.Sharpen }
                    JoeyRow(stringResource(R.string.video_row_filters), land("filt"), value = "${v.lookLabel(words)}  ▾", sideways = true,
                        dot = dot(*FILTER_KEYS.toTypedArray()), onFocused = { if (it) focused = "filt" }) { if ("filt" in panelRows) onVideoPanel("filt") else popup = VPopup.Filters("look") }
                    if (hdrScreen != null) {
                        val hdrOn = v.on(VideoKey.Hdr)
                        JoeyRow(stringResource(R.string.video_row_hdr), land("hdr"), value = VideoChoices.label(words, VideoKey.Hdr, v[VideoKey.Hdr]) + if ("hdr" in panelRows) "  ▾" else "",
                            sideways = true, choices = "hdr" !in panelRows, dot = dot(VideoKey.Hdr), experimental = true, isNew = true,
                            detail = if (hdrOn && hdrPick.failed) stringResource(R.string.video_hdr_failed) else null,
                            onFocused = { if (it) focused = "hdr" }) { if ("hdr" in panelRows) onVideoPanel("hdr") else if (!panel.enter()) popup = VPopup.Choice(VideoKey.Hdr, row = "hdr") }
                        if (hdrOn) {
                            val under = Modifier.padding(start = 16.dp)
                            JoeyRow(stringResource(R.string.video_row_hdr_calibrate), under.then(land("hdrcal")), value = "›", sideways = true,
                                onFocused = { if (it) focused = "hdrcal" }) { calibrate("hdrcal") }
                            JoeyRow(stringResource(R.string.video_row_hdr_peak), under, value = stringResource(R.string.video_hdr_nits, hdrNumbers(true).second), sideways = true,
                                choices = true, onFocused = { if (it) focused = "hdrpeak" }) { if (!panel.enter()) popup = VPopup.HdrNumber(true) }
                            JoeyRow(stringResource(R.string.video_row_hdr_white), under, value = stringResource(R.string.video_hdr_nits, hdrNumbers(false).second), sideways = true,
                                choices = true, onFocused = { if (it) focused = "hdrwhite" }) { if (!panel.enter()) popup = VPopup.HdrNumber(false) }
                        }
                    }
                }
                // A TV is always landscape and has no camera hole (Android TV mockup 2026-11-09, screen 7).
                // There only the rows a game has its own of (set on another device): opened from Changed, to look at or reset.
                SettingsPage.Screens -> {
                    val here = remember(target) { videoRowIds(SettingsPage.Screens).filterTo(HashSet()) { id -> !onTv || dot(*VIDEO_ROW_KEYS[id].orEmpty().toTypedArray()) } }
                    for ((id, label, key) in screenRows) if (id in here) row(id, stringResource(label), key,
                        experimental = key == VideoKey.CompanionScreen || key == VideoKey.PortraitPage || VideoChoices.of(key).any { it.value == v[key] && it.experimental })
                    if ("ori" in here) JoeyRow(stringResource(R.string.video_row_orientation), land("ori"),
                        value = orientValue(words, v, target == null), sideways = true, dot = dot(VideoKey.Orientation),
                        choices = true, onFocused = { if (it) focused = "ori" }) { if (!panel.enter()) popup = VPopup.Choice(VideoKey.Orientation, row = "ori") }
                    if ("cut" in here) row("cut", stringResource(R.string.video_row_cutout), VideoKey.Cutout)
                }
                else -> {
                    for ((id, k, label) in listOf(Triple("rend", VideoKey.Renderer, stringResource(R.string.video_row_renderer)), Triple("drv", VideoKey.Driver, stringResource(R.string.video_row_driver)),
                            Triple("pace", VideoKey.Pacing, stringResource(R.string.video_row_pacing)))) {
                        JoeyRow(label, land(id), value = advanced(k),
                            sideways = true, dot = dot(k), experimental = VideoChoices.of(k).any { it.value == v[k] && it.experimental },
                            choices = true, onFocused = { if (it) focused = id }) { if (!panel.enter()) popup = VPopup.Choice(k, row = id) }
                    }
                }
            }
        }
    }
    }

    if (texAsk && texConverting.isNotEmpty()) {
        TexNotifyAsk(texConverting.first(), onShow = {
            com.joeysretro.joey64.video.TexConvert.asked(context); texAsk = false
            notifyAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }) { com.joeysretro.joey64.video.TexConvert.asked(context); texAsk = false }
        return
    }
    // The list and panel aren't drawn under a card, so focus is put back on the panel row it was opened from (or the
    // panel's ticked one) when it closes; adding or removing redraws the panel's rows, so again after that.
    val texBackIn = { if (target != null) panel.enter(); Unit }
    texLook?.let { l ->
        TexAddPopup(tex, l, onAdd = { list ->
            if (l.old) texOldAsked.add(l.uri)
            texLook = null
            texBackIn()
            texScope.launch {
                withContext(Dispatchers.IO) { com.joeysretro.joey64.video.TexPackStore(context).add(l, list); com.joeysretro.joey64.video.TexConvert.kick(context) }
                texVersion++
            }
        }) { if (l.old) texOldAsked.add(l.uri); texLook = null; texBackIn() }
        return
    }
    texPackOpen?.let { p ->
        TexPackPopup(tex, p, onDismiss = { texPackOpen = null; texBackIn() }) {
            texPackOpen = null
            removeTexPack(context, p) { texVersion++ }
        }
        return
    }
    if (texPopup) { TexInfoPopup(texInfo) { texPopup = false }; return }
    if (texAll) { TexPacksPopup(texInfo) { texAll = false; texBack = null }; return }
    confirmPick?.let { (k, value, after) ->
        DriverConfirmPopup(k, forGame = target != null, onKeep = { confirmPick = null },
            onChange = { confirmPick = null; set(k, value); after() })
        return
    }
    drvCard?.let { d ->
        UserDriverCard(d, onUse = { drvCard = null; pick(VideoKey.Driver, d.value); panel.enter() },
            onRemove = { drvCard = null; com.joeysretro.joey64.video.UserDrivers.remove(context, d); drvVersion++; version++; panel.enter() },
            onDismiss = { drvCard = null; drvLand = d.value; panel.enter() })
        return
    }
    drvBad?.let { why ->
        NotADriverCard(why, onAgain = { drvBad = null; pickDriver() }, onDismiss = { drvBad = null; drvLand = DRV_ADD_ROW; panel.enter() })
        return
    }
    when (val p = popup) {
        null -> {}
        // Keyed by the driver landing: back from the picker or a card, the popup opens again on the added or picked driver.
        is VPopup.Choice -> androidx.compose.runtime.key(if (p.key == VideoKey.Driver) "$drvLand|$drvVersion" else "") { ChoicePopup(p.key, v[p.key], sub = p.row?.let { describe(words, it, v).second },
            land = if (p.key == VideoKey.Driver) drvLand else null, already = if (p.key == VideoKey.Driver) drvAlready else null,
            // The choices stay open under the picker and the driver card (narrow screens; TV audit 2026-11-29: they closed and
            // B from the card landed on the list row), as Texture packs' popup does.
            onAddDriver = if (drvAdreno.first) { { pickDriver() } } else null, addDriverOff = drvAdreno.second,
            onUserDriver = { value -> drvCard = userDrivers.firstOrNull { it.value == value } },
            resTop = resTop.takeIf { p.key == VideoKey.Resolution }, resNote = resNote.takeIf { p.key == VideoKey.Resolution }, resPlays = !slangNative,
            use = if (p.key == VideoKey.Orientation && target == null) v[VideoKey.OrientationUse] else null,
            onUse = if (p.key == VideoKey.Orientation && target == null) { { u -> set(VideoKey.OrientationUse, u); popup = p.back } } else null,
            autoDetail = paceDetail.takeIf { p.key == VideoKey.Pacing },
            note = if (p.key == VideoKey.Orientation && target != null) orientGameNote(words, VideoSettings.resolve(all, null)) else paceNote.takeIf { p.key == VideoKey.Pacing },
            onDismiss = { popup = p.back; drvLand = null }) { pick(p.key, it) { popup = p.back; drvLand = null } } }
        VPopup.Crop -> CropPopup(com.joeysretro.joey64.video.GameCrop.value(gameCode, v), com.joeysretro.joey64.video.GameCrop.zoomed(v),
            com.joeysretro.joey64.video.GameCrop.zoomOf(v), target ?: stringResource(R.string.video_global),
            trim = v.on(VideoKey.Trim), onTrim = { set(VideoKey.Trim, if (it) "on" else "off") },
            onHow = { set(VideoKey.CropHow, if (it) "zoom" else "crop") }, onZoom = { set(VideoKey.Zoom, it.toString()) },
            onDismiss = { popup = null }) { set(VideoKey.Crop, it) }
        VPopup.Colour -> ColourPopup(context, v, onDismiss = { popup = null }, onSet = { k, n -> set(k, n) },
            onReset = { set(COLOUR_ROW_KEYS.associateWith { it.default }) })
        is VPopup.Picture -> PicturePopups(p.page, picCtx) { next -> popup = next?.let { VPopup.Picture(it) } }
        VPopup.Sharpen -> SharpenPopup(v, onDismiss = { popup = null }, onSet = { k, s -> set(k, s) })
        is VPopup.Filters -> FiltersPopup(v, p.row, { dot(it) }, onDismiss = { popup = null },
            onLook = { popup = VPopup.Look },
            onChoice = { k, row -> popup = VPopup.Choice(k, VPopup.Filters(row)) },
            onToggle = { k -> set(k, if (k == VideoKey.Deinterlace) (if (v[k] == "bob") "weave" else "bob") else if (v.filterOn(k)) "off" else "on") })
        is VPopup.Extra -> {
            val key = if (p.kind == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
            val x = extras
            if (target == null) ExtraPopup(stringResource(if (p.kind == ExtraKind.Widescreen) R.string.video_row_widescreen else R.string.video_row_60fps), stringResource(R.string.video_global),
                VideoChoices.extrasAll.map { ch -> ExtraOption(ch.value, ch.label(words), if (ch.value == GameExtras.ALL) countsLine(words, p.kind, counts) else ch.detail(words), false) },
                v[key], if (p.kind == ExtraKind.Fps) stringResource(FPS_NOTE) else null, onDismiss = { popup = null }) { set(key, it); popup = null }
            else if (p.kind == ExtraKind.Widescreen && wideListed == true) ExtraPopup(stringResource(R.string.video_row_widescreen), target,
                wideOptions(), wideCurrent(), null, onDismiss = { popup = null }) { set(key, it); popup = null }
            else if (x != null && p.kind == ExtraKind.Fps) ExtraPopup(if (p.kind == ExtraKind.Widescreen) stringResource(R.string.video_row_widescreen) else fpsTitle, target,
                listOf(ExtraOption("off", stringResource(R.string.common_off), null, false)) + x.of(p.kind).map { ExtraOption(it.name, it.label(words), it.detail(words), it.wip) },
                x.pick(p.kind, v[key])?.name ?: "off",
                listOfNotNull(if (p.kind == ExtraKind.Fps) stringResource(FPS_NOTE) else null, credit(words, x.source[p.kind])).joinToString(" "),
                onDismiss = { popup = null }) { set(key, it); popup = null }
            // Still loading the game's lists: the popup opens once they're read.
        }
        VPopup.HdrSteps -> HdrCalibration(onPicked = { if (!v.on(VideoKey.Hdr)) set(VideoKey.Hdr, "on") }) { version++; popup = null }
        is VPopup.HdrNumber -> hdrNumbers(p.peak).let { (all, cur) ->
            ChoicePopup(words.get(if (p.peak) R.string.video_row_hdr_peak else R.string.video_row_hdr_white), words.get(R.string.video_hdr_screen),
                all.map { Choice(words.get(R.string.video_hdr_nits, it), null, it == cur) }, { popup = null }) { i -> setHdrNumber(p.peak, all[i]); popup = null }
        }
        is VPopup.Interp -> InterpolationPopup(interpInfo(p.row, words.get(when (p.row) {
            "interp" -> R.string.video_row_interp; "interpto" -> R.string.video_row_interp_to; else -> R.string.video_row_ls_file }), interp.help(p.row))) { popup = null }
        VPopup.Look -> LookPopup(v.look, onDismiss = { popup = VPopup.Filters("look") }) { set(VideoSettings.LOOKS.getValue(it)); popup = VPopup.Filters("look") }
    }
}

/** Screens' rows that are every game's, on a game's page too. */
/** Whether any of [keys] isn't at its default in [v]. */
internal fun differs(v: VideoSettings, keys: Collection<VideoKey>) = keys.any { v[it] != VideoSettings.DEFAULTS[it] }

private val EVERY_GAME_ROWS = setOf("tvo", "cmp", "portrait", "swp")

/** What each row of the tab and its pages sets, by the rows' focus ids. */
internal val VIDEO_ROW_KEYS: Map<String, List<VideoKey>> by lazy { mapOf(
    "res" to listOf(VideoKey.Resolution), "asp" to listOf(VideoKey.Aspect), "crop" to listOf(VideoKey.Crop, VideoKey.Trim, VideoKey.CropHow, VideoKey.Zoom), "int" to listOf(VideoKey.Integer),
    "ori" to listOf(VideoKey.Orientation, VideoKey.OrientationUse), "tvo" to listOf(VideoKey.TvOutput), "cmp" to listOf(VideoKey.CompanionScreen), "portrait" to listOf(VideoKey.PortraitPage), "hints" to listOf(VideoKey.Hints), "swp" to listOf(VideoKey.SwapScreens), "cut" to listOf(VideoKey.Cutout), "col" to COLOUR_ROW_KEYS,
    "sh" to SHADER_KEYS, "sd" to SIDES_KEYS, "ov" to OVERLAY_KEYS,
    "ws" to listOf(VideoKey.Widescreen), "hud" to listOf(VideoKey.HudPosition), "fps" to listOf(VideoKey.Fps), "interp" to listOf(VideoKey.Interp), "interpto" to listOf(VideoKey.InterpTo),
    "shp" to listOf(VideoKey.Sharpen, VideoKey.SharpenStrength), "bfi" to listOf(VideoKey.Bfi), "hdr" to listOf(VideoKey.Hdr),
    "rend" to listOf(VideoKey.Renderer), "drv" to listOf(VideoKey.Driver), "pace" to listOf(VideoKey.Pacing), "filt" to FILTER_KEYS,
    "tex" to listOf(VideoKey.TexPack)) }

/** A page's rows, by their focus ids. */
internal fun videoRowIds(page: SettingsPage): List<String> = when (page) {
    SettingsPage.FrameRate -> listOf("fps", "interp", "interpto", "lsfile", "bfi")
    SettingsPage.Size -> listOf("crop", "int", "sd", "ov")
    SettingsPage.Colour -> listOf("col", "shp", "filt", "hdr", "hdrcal", "hdrpeak", "hdrwhite")
    SettingsPage.Screens -> listOf("tvo", "cmp", "portrait", "hints", "swp", "ori", "cut")
    SettingsPage.VideoAdvanced -> listOf("rend", "drv", "pace")
    else -> emptyList()
}

/** The page of a row, given as a changed row names it ("sd", "adv:driver", "filters:ss", "at:bfi"); null: on the tab itself. */
internal fun videoPage(start: String?): SettingsPage? {
    val id = start?.removePrefix(AT) ?: return null
    return when {
        id.startsWith("filters:") -> SettingsPage.Colour
        id == "adv:renderer" || id == "adv:driver" || id == "adv:pacing" -> SettingsPage.VideoAdvanced
        id.startsWith("adv:") -> SettingsPage.Colour
        else -> SettingsPage.entries.firstOrNull { id in videoRowIds(it) }
    }
}

internal val COLOUR_KEYS = listOf(VideoKey.Brightness, VideoKey.Contrast, VideoKey.Saturation, VideoKey.Gamma)
/** The Colour row: the four values and Colour-blind help. */
internal val COLOUR_ROW_KEYS = COLOUR_KEYS + VideoKey.ColourBlind
private val SHADER_KEYS = listOf(VideoKey.Shader, VideoKey.ShaderParams, VideoKey.ShaderScale, VideoKey.ShaderResolution, VideoKey.SlangParams)
private val SIDES_KEYS = listOf(VideoKey.Sides, VideoKey.SidesImage, VideoKey.SidesPlace, VideoKey.SidesRa, VideoKey.SidesRaOther)
private val OVERLAY_KEYS = listOf(VideoKey.Overlay, VideoKey.OverlayImage, VideoKey.OverlayOpacity)

private sealed class VPopup {
    /** [row]: the tab row it opened from, whose description is the popup's subtitle (review sheet L9). */
    data class Choice(val key: VideoKey, val back: VPopup? = null, val row: String? = null) : VPopup()
    object Colour : VPopup()
    object Crop : VPopup()
    object Sharpen : VPopup()
    data class Filters(val row: String) : VPopup()
    data class Extra(val kind: ExtraKind) : VPopup()
    data class Interp(val row: String) : VPopup()
    object Look : VPopup()
    object HdrSteps : VPopup()
    data class HdrNumber(val peak: Boolean) : VPopup()
    data class Picture(val page: PicPage) : VPopup()
}

internal fun sharpenValue(words: Words, v: VideoSettings) = if (v[VideoKey.Sharpen] == "off") words.get(R.string.common_off)
    else "${VideoChoices.label(words, VideoKey.Sharpen, v[VideoKey.Sharpen])} · ${v.int(VideoKey.SharpenStrength)}%"

private fun describe(words: Words, row: String, v: VideoSettings): Pair<String, String> = when (row) {
    "res" -> R.string.video_row_resolution to R.string.video_help_resolution
    "hud" -> R.string.video_row_hud_position to R.string.video_help_hud_position
    "asp" -> R.string.video_row_aspect to R.string.video_help_aspect
    "crop" -> R.string.video_row_crop to R.string.video_help_crop
    "int" -> R.string.video_row_integer to R.string.video_help_integer
    "ori" -> R.string.video_row_orientation to R.string.video_help_orientation
    "tvo" -> R.string.video_row_tv to R.string.video_help_tv
    "portrait" -> R.string.video_row_portrait_page to R.string.video_help_portrait_page
    "hints" -> R.string.video_row_hints to R.string.video_help_hints
    "cmp" -> R.string.video_row_companion to R.string.video_help_companion
    "swp" -> R.string.video_row_swap to (if (com.joeysretro.joey64.video.OtherScreen.PAGES) R.string.video_help_swap_page else R.string.video_help_swap)
    "cut" -> R.string.video_row_cutout to R.string.video_help_cutout
    "col" -> R.string.video_row_colour to R.string.video_help_colour
    "shp" -> R.string.video_row_sharpening to (if (com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader]))
        R.string.video_help_sharpening_preset else R.string.video_help_sharpening)
    "sh" -> R.string.video_row_shader to R.string.video_help_shader
    "sd" -> R.string.video_row_sides to R.string.video_help_sides
    "ov" -> R.string.video_row_overlay to R.string.video_help_overlay
    "hdr" -> R.string.video_row_hdr to R.string.video_help_hdr
    "hdrcal" -> R.string.video_row_hdr_calibrate to R.string.video_help_hdr_calibrate
    "hdrpeak" -> R.string.video_row_hdr_peak to R.string.video_help_hdr_calibrate
    "hdrwhite" -> R.string.video_row_hdr_white to R.string.video_help_hdr_calibrate
    "bfi" -> R.string.video_row_bfi to (if (VideoKey.bfiScreen) R.string.video_help_bfi else 0)
    "rend" -> R.string.video_row_renderer to R.string.video_help_renderer
    "drv" -> R.string.video_row_driver to R.string.video_help_driver
    "pace" -> R.string.video_row_pacing to R.string.video_help_pacing
    else -> R.string.video_row_filters to R.string.video_help_filters
}.let { (t, h) -> words.get(t) to (if (h == 0) words.get(R.string.video_help_bfi_needs, words.get(BFI_NEEDS), VideoKey.refreshHz) else words.get(h)) }

private fun allGamesNote(words: Words, row: String, all: VideoSettings, gameCode: String? = null): String {
    fun g(value: String) = words.get(R.string.video_global_is, value)
    return when (row) {
        "res" -> g(VideoChoices.label(words, VideoKey.Resolution, all[VideoKey.Resolution]))
        "hud" -> g(VideoChoices.label(words, VideoKey.HudPosition, all[VideoKey.HudPosition]))
        "ws" -> g(VideoChoices.label(words, VideoKey.Widescreen, all[VideoKey.Widescreen]))
        "fps" -> g(VideoChoices.label(words, VideoKey.Fps, all[VideoKey.Fps]))
        "interp" -> g(VideoChoices.label(words, VideoKey.Interp, all[VideoKey.Interp]))
        "interpto" -> g(VideoChoices.label(words, VideoKey.InterpTo, all[VideoKey.InterpTo]))
        "asp" -> g(VideoChoices.label(words, VideoKey.Aspect, all[VideoKey.Aspect]))
        // A game with its own default (GameCrop) gets that while All games leaves Crop edges unset (code audit 4, D-M1).
        "crop" -> words.get(R.string.video_global_is_trim, com.joeysretro.joey64.video.GameCrop.label(words, gameCode, all),
            VideoChoices.label(words, VideoKey.Trim, all[VideoKey.Trim]).lowercase())
        "int" -> g(VideoChoices.label(words, VideoKey.Integer, all[VideoKey.Integer]))
        "ori" -> g(VideoChoices.label(words, VideoKey.Orientation, all[VideoKey.Orientation]))
        "cut" -> g(VideoChoices.label(words, VideoKey.Cutout, all[VideoKey.Cutout]))
        "shp" -> g(sharpenValue(words, all))
        "hdr" -> g(VideoChoices.label(words, VideoKey.Hdr, all[VideoKey.Hdr]))
        "bfi" -> g(VideoChoices.label(words, VideoKey.Bfi, all[VideoKey.Bfi]))
        "sh" -> g(com.joeysretro.joey64.video.Picture.rowLabel(words, all))
        "sd" -> g(com.joeysretro.joey64.video.Picture.sidesLabel(words, all, false))
        "ov" -> g(com.joeysretro.joey64.video.Picture.overlayLabel(words, all))
        else -> words.get(R.string.video_y_puts_back)
    }
}

private fun title(words: Words, k: VideoKey) = when (k) {
    VideoKey.Resolution -> words.get(R.string.video_row_resolution)
    VideoKey.Aspect -> words.get(R.string.video_row_aspect)
    VideoKey.HudPosition -> words.get(R.string.video_row_hud_position)
    VideoKey.Integer -> words.get(R.string.video_row_integer)
    VideoKey.Orientation -> words.get(R.string.video_row_orientation)
    VideoKey.TvOutput -> words.get(R.string.video_row_tv)
    VideoKey.PortraitPage -> words.get(R.string.video_row_portrait_page)
    VideoKey.CompanionScreen -> words.get(R.string.video_row_companion)
    VideoKey.Hints -> words.get(R.string.video_row_hints)
    VideoKey.SwapScreens -> words.get(R.string.video_row_swap)
    VideoKey.Cutout -> words.get(R.string.video_row_cutout)
    VideoKey.Bfi -> words.get(R.string.video_row_bfi)
    VideoKey.Hdr -> words.get(R.string.video_row_hdr)
    VideoKey.Renderer -> words.get(R.string.video_row_renderer)
    VideoKey.Driver -> words.get(R.string.video_row_driver)
    VideoKey.Pacing -> words.get(R.string.video_row_pacing)
    VideoKey.Supersample -> words.get(R.string.video_filter_ss)
    VideoKey.NativeTexLod -> words.get(R.string.video_filter_lod)
    VideoKey.Widescreen -> words.get(R.string.video_row_widescreen)
    VideoKey.Fps -> words.get(R.string.video_row_60fps)
    else -> k.key
}

/** Black frame insertion's row on a screen with no 120 Hz mode at all ([VideoKey.bfiScreen]; a 60/120 Hz switch keeps it). */
private val BFI_NEEDS = R.string.video_bfi_needs
private val FPS_NOTE = R.string.video_fps_note

/** The line under the focused Widescreen / 60 fps row (version A, screens 1, 3, 5 and 6). */
private fun extraText(words: Words, k: ExtraKind, hardcore: Boolean, none: Boolean): String = when {
    hardcore && k == ExtraKind.Fps -> words.get(R.string.video_fps_hardcore)
    none -> words.get(if (k == ExtraKind.Widescreen) R.string.video_no_widescreen_code else R.string.video_no_fps_code)
    k == ExtraKind.Widescreen -> words.get(R.string.video_help_widescreen)
    else -> words.get(R.string.video_help_fps, words.get(FPS_NOTE))
}

/** Global's "When a game has one": how many games that is, automatic widescreen's own list or the downloaded list of 60 fps codes. */
private fun countsLine(words: Words, kind: ExtraKind, c: Pair<Int, Int>?): String? =
    if (kind == ExtraKind.Widescreen) words.get(R.string.video_extras_wide, com.joeysretro.joey64.video.AutoWide.QUALIFIED.size)
    else c?.let { (_, fps) -> words.get(R.string.video_extras_fps, fps) }

/** Where a game's codes came from, in small type (version A, screen 2). */
private fun credit(words: Words, source: String?): String? = when (source) {
    null -> null
    "joey64" -> words.get(R.string.video_codes_joey64)
    "project64" -> words.get(R.string.video_codes_project64)
    "libretro" -> words.get(R.string.video_codes_libretro)
    "fz-retroben" -> words.get(R.string.video_codes_fz)
    "rmg-custom" -> words.get(R.string.video_codes_rmg)
    else -> words.get(R.string.video_codes_from, source)
}

private data class ExtraOption(val value: String, val label: String, val detail: String?, val wip: Boolean)

/** Widescreen or 60 fps (version A, screens 2 to 4): Off and the game's versions (or All games' two), the one in use filled. */
@Composable
private fun ExtraPopup(title: String, subtitle: String?, options: List<ExtraOption>, current: String, note: String?,
                       onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 490.dp) {
        Column {
            PopupTitle(title, subtitle)
            for (o in options) {
                val on = o.value == current
                JoeyRow(o.label, Modifier.initialFocus(on), detail = o.detail,
                    set = on, trailing = if (o.wip) { _ -> RowTag(stringResource(R.string.video_wip), c.gold, c.chip) } else null) { onPick(o.value) }
            }
            if (note != null) PopupNote(note)
        }
    }
}

/** The small popup: a title and the choices with their lines, the one in use filled. */
@Composable
private fun ChoicePopup(k: VideoKey, current: String, sub: String? = null,
                        onAddDriver: (() -> Unit)? = null, addDriverOff: String? = null, onUserDriver: ((String) -> Unit)? = null,
                        land: String? = null, already: String? = null, use: String? = null, onUse: ((String) -> Unit)? = null,
                        autoDetail: String? = null, note: String? = null, resTop: com.joeysretro.joey64.video.ResTop.Here? = null, resNote: String? = null, resPlays: Boolean = true,
                        onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val hud = k == VideoKey.HudPosition
    val choices = VideoChoices.of(k)
    val failed = if (k == VideoKey.Driver) failedDrivers(LocalContext.current) else emptyMap()
    val tried = if (k == VideoKey.Driver) speedTried(LocalContext.current) else emptyList()
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(if (hud) R.string.hint_back else R.string.hint_close))), width = if (hud) 350.dp else 470.dp) {
        Column {
            PopupTitle(title(words, k), sub.takeUnless { hud })
            if (k == VideoKey.Resolution) { resNote?.let { DeviceNote(it) } }
            PopupRows {
            for (ch in choices) {
                val on = ch.value == current
                val bad = com.joeysretro.joey64.GpuRules.failedText(words, failed[ch.value])
                val fastest = if (k == VideoKey.Driver && ch.value == "auto") speedDetail(words, tried) else null
                val user = k == VideoKey.Driver && ch.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX)
                if (user && choices.first { it.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) } == ch)
                    com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.video_added_by_you))
                val lands = if (land != null && land != DRV_ADD_ROW && choices.any { it.value == land }) ch.value == land else on && land != DRV_ADD_ROW
                JoeyRow(ch.label(words), Modifier.initialFocus(lands), detail = bad ?: (if (user && ch.value == already) stringResource(R.string.video_already_added) else null) ?: fastest ?: autoDetail?.takeIf { ch.value == "auto" } ?: com.joeysretro.joey64.video.ResTop.detail(words, resTop, ch.value, current, resPlays) ?: ch.detail(words),
                    detailWarn = bad != null, experimental = ch.experimental, enabled = com.joeysretro.joey64.video.ResTop.open(resTop, ch.value, current),
                    value = when {
                        hud && on -> stringResource(R.string.video_hud_selected)
                        user && !on -> stringResource(R.string.video_added)
                        else -> null
                    },
                    set = on) { if (user && onUserDriver != null) onUserDriver(ch.value) else onPick(ch.value) }
            }
            if (k == VideoKey.Orientation && onUse != null) {
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.video_orient_use))
                for (u in VideoChoices.orientationUse) JoeyRow(u.label(words), detail = u.detail(words),
                    set = u.value == use) { onUse(u.value) }
            }
            if (note != null) PopupNote(note)
            // Queue 5k: Add a driver…, always last; greyed with a lock off Adreno (screen 6).
            // Not in the Google Play build (UserDrivers.allowed).
            if (k == VideoKey.Driver && com.joeysretro.joey64.video.UserDrivers.allowed) JoeyRow(stringResource(ADD_DRIVER), Modifier.initialFocus(land == DRV_ADD_ROW), detail = if (onAddDriver != null) stringResource(ADD_DRIVER_LINE) else addDriverOff(words, addDriverOff),
                enabled = onAddDriver != null, lock = onAddDriver == null) { onAddDriver?.invoke() }
            }
        }
    }
}

/** A number's row in a popup or a tab ([NumberRow]); [first]: focus lands on it. */
@Composable
internal fun StepRow(label: String, value: String, range: IntRange, current: Int, focused: Boolean, first: Boolean,
                     enabled: Boolean = true, dot: Boolean = false, decimals: Int = 0, onFocused: (Boolean) -> Unit, onStep: (Int) -> Unit) =
    com.joeysretro.joey64.launcher.components.NumberRow(label, current, range, value, Modifier.initialFocus(first), enabled = enabled, dot = dot,
        decimals = decimals, unit = if (decimals > 0) "" else "%", onFocused = onFocused, onSet = onStep)

/** The colour values' places after the point: gamma counts hundredths. */
internal fun placesOf(k: VideoKey) = if (k == VideoKey.Gamma) 2 else 0

/** Colour (mockup 3): the four values with Left / Right, the picture beside them showing the result. Y resets the
 *  focused one, Start all of them (review sheet L5, 2026-11-11; X reset all four). */
@Composable
private fun ColourPopup(context: Context, v: VideoSettings, onDismiss: () -> Unit, onSet: (VideoKey, String) -> Unit, onReset: () -> Unit) {
    var row by remember { mutableStateOf(VideoKey.Brightness) }
    var blind by remember { mutableStateOf(false) }
    val source by produceSource(context)
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    val b = v.int(VideoKey.Brightness); val c = v.int(VideoKey.Contrast); val s = v.int(VideoKey.Saturation); val g = v.int(VideoKey.Gamma)
    val cbChoices = com.joeysretro.joey64.video.Picture.COLOUR_BLIND
    val cb = cbChoices.indexOfFirst { it.value == v[VideoKey.ColourBlind] }.coerceAtLeast(0)
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    LaunchedEffect(source, b, c, s, g, cb) {
        val src = source ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { colourPreview(src, b, c, s, g, cb) }
    }
    JoeyDialog(onDismiss = onDismiss, width = 520.dp,
        hints = listOf(Hint(if (row == VideoKey.ColourBlind) "A" else "◀▶", stringResource(R.string.hint_change)), Hint("Y", stringResource(R.string.hint_reset_to_default)),
            Hint("Start", stringResource(R.string.hint_reset_all)), Hint("B", stringResource(R.string.hint_close))),
        onOptions = onReset,
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_Y) onSet(row, row.default) }) {
        Column {
            PopupTitle(stringResource(R.string.video_row_colour))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val img = preview
                val shape = RoundedCornerShape(6.dp)
                if (img != null) Image(img, contentDescription = stringResource(R.string.video_preview), contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(start = 8.dp, end = 12.dp).width(170.dp).aspectRatio(4f / 3f).clip(shape))
                else ColourBars(Modifier.padding(start = 8.dp, end = 12.dp).width(170.dp).aspectRatio(4f / 3f).clip(shape), b, c, s, g)
                Column(Modifier.weight(1f)) {
                    for ((i, k) in COLOUR_KEYS.withIndex()) {
                        val n = v.int(k)
                        StepRow(title2(words, k), VideoSettings.colourLabel(k, n), VideoSettings.COLOUR_RANGE.getValue(k), n,
                            focused = row == k, first = i == 0, decimals = placesOf(k), onFocused = { if (it) row = k }) { onSet(k, it.toString()) }
                    }
                    com.joeysretro.joey64.launcher.components.PopupDivider()
                    JoeyRow(stringResource(R.string.video_colour_blind), value = cbChoices[cb].label(words) + "  ▾", sideways = true,
                        onFocused = { if (it) row = VideoKey.ColourBlind }) { blind = true }
                }
            }
            Spacer(Modifier.height(6.dp))
            DescriptionLine(title2(words, row), when (row) {
                VideoKey.Gamma -> stringResource(R.string.video_help_gamma)
                VideoKey.ColourBlind -> if (cb == 0) stringResource(R.string.video_help_colour_blind_off)
                    else stringResource(R.string.video_help_colour_blind, cbChoices[cb].label(words).lowercase())
                VideoKey.Saturation -> stringResource(R.string.video_help_saturation)
                VideoKey.Contrast -> stringResource(R.string.video_help_contrast)
                else -> stringResource(R.string.video_help_brightness)
            })
        }
        if (blind) ChoiceList(stringResource(R.string.video_colour_blind), cbChoices.mapIndexed { i, ch -> Triple(ch.label(words), ch.detail(words), i == cb) }, { blind = false }) {
            onSet(VideoKey.ColourBlind, cbChoices[it].value); blind = false
        }
    }
}

internal fun title2(words: Words, k: VideoKey) = words.get(when (k) { VideoKey.Brightness -> R.string.video_brightness; VideoKey.Contrast -> R.string.video_contrast
    VideoKey.Saturation -> R.string.video_saturation; VideoKey.ColourBlind -> R.string.video_colour_blind; else -> R.string.video_gamma })

/** Colour's own stock picture (Yoshi's Story, [stockPicture]), small; null when it can't be read. */
@Composable
private fun produceSource(context: Context) = androidx.compose.runtime.produceState<Bitmap?>(null) {
    value = withContext(Dispatchers.IO) { stockPicture(context, "colour")?.let { Bitmap.createScaledBitmap(it, 240, 180, true) } }
}

/** The same sums as the present pass (vk_context colour step), so the preview shows what the game will. */
internal fun colourMap(x: Float, b: Int, c: Int, gamma: Int): Float {
    var y = (x - 0.5f) * (1f + c / 100f) + 0.5f + b / 100f
    y = y.coerceIn(0f, 1f)
    return y.pow(100f / gamma)
}

private fun colourPreview(src: Bitmap, b: Int, c: Int, s: Int, g: Int, cb: Int = 0): ImageBitmap {
    val w = src.width; val h = src.height
    val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
    val lut = FloatArray(256) { colourMap(it / 255f, b, c, g) }
    val sat = 1f + s / 100f
    for (i in px.indices) {
        val p = px[i]
        var r = lut[(p shr 16) and 0xFF]; var gg = lut[(p shr 8) and 0xFF]; var bl = lut[p and 0xFF]
        val l = 0.2126f * r + 0.7152f * gg + 0.0722f * bl
        r = (l + (r - l) * sat).coerceIn(0f, 1f); gg = (l + (gg - l) * sat).coerceIn(0f, 1f); bl = (l + (bl - l) * sat).coerceIn(0f, 1f)
        if (cb != 0) { val o = com.joeysretro.joey64.video.LookPreview.colourBlind(r, gg, bl, cb); r = o[0]; gg = o[1]; bl = o[2] }
        px[i] = (0xFF shl 24) or ((r * 255).toInt() shl 16) or ((gg * 255).toInt() shl 8) or (bl * 255).toInt()
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** No screenshot yet: colour bars and a grey ramp, through the same sums. */
@Composable
private fun ColourBars(modifier: Modifier, b: Int, c: Int, s: Int, g: Int) {
    Canvas(modifier) {
        val hues = listOf(0f, 60f, 120f, 180f, 240f, 300f)
        val bw = size.width / hues.size
        val sat = 1f + s / 100f
        for ((i, hue) in hues.withIndex()) {
            val base = Color.hsv(hue, 0.85f, 0.8f)
            var r = colourMap(base.red, b, c, g); var gg = colourMap(base.green, b, c, g); var bl = colourMap(base.blue, b, c, g)
            val l = 0.2126f * r + 0.7152f * gg + 0.0722f * bl
            r = (l + (r - l) * sat).coerceIn(0f, 1f); gg = (l + (gg - l) * sat).coerceIn(0f, 1f); bl = (l + (bl - l) * sat).coerceIn(0f, 1f)
            drawRect(Color(r, gg, bl), topLeft = androidx.compose.ui.geometry.Offset(i * bw, 0f),
                size = androidx.compose.ui.geometry.Size(bw + 1f, size.height * 0.7f))
        }
        val steps = 8
        val sw = size.width / steps
        for (i in 0 until steps) {
            val y = colourMap(i / (steps - 1f), b, c, g)
            drawRect(Color(y, y, y), topLeft = androidx.compose.ui.geometry.Offset(i * sw, size.height * 0.7f),
                size = androidx.compose.ui.geometry.Size(sw + 1f, size.height * 0.3f))
        }
    }
}

/** Sharpening (mockup 4): Off, CAS, FSR or SGSR, and Strength (Left / Right) when one is on. */
@Composable
private fun SharpenPopup(v: VideoSettings, onDismiss: () -> Unit, onSet: (VideoKey, String) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    var strengthFocused by remember { mutableStateOf(false) }
    val cur = v[VideoKey.Sharpen]
    JoeyDialog(onDismiss = onDismiss, width = 470.dp,
        hints = if (strengthFocused) listOf(Hint("◀▶", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close)))
            else listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(stringResource(R.string.video_row_sharpening))
            for (ch in VideoChoices.sharpen) {
                val on = ch.value == cur
                JoeyRow(ch.label(words), Modifier.initialFocus(on), detail = ch.detail(words), set = on) { onSet(VideoKey.Sharpen, ch.value) }
            }
            val n = v.int(VideoKey.SharpenStrength)
            StepRow(stringResource(R.string.video_strength), stringResource(R.string.video_percent, n), VideoSettings.STRENGTH_RANGE, n, focused = strengthFocused, first = false,
                enabled = cur != "off", onFocused = { strengthFocused = it }) { onSet(VideoKey.SharpenStrength, it.toString()) }
        }
    }
}

/** What Auto picked at the last game start (MainActivity writes it). */
private fun lastPick(context: Context, what: String): String? = context.getSharedPreferences("device", Context.MODE_PRIVATE).getString(what, null)

/** Drivers picked here that didn't work on this device with this install (the game screen notes them; drvnote mockup 2026-11-15). */
private fun failedDrivers(context: Context): Map<String, String> = try {
    com.joeysretro.joey64.GpuRules.failedPicks(lastPick(context, "driver_failed"), installOf(context))
} catch (e: Exception) { emptyMap() }

/** This install, as the game screen's trial and speed check keys have it. */
private fun installOf(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()

/**
 * The drivers Auto's speed check tried on this device (drvspeed mockup 2026-11-15, screen 5): driver id to its
 * work a frame (ms), or null for one that didn't start; the one in use first. MainActivity writes "speed_note"; one from
 * before an app update isn't shown (GpuSpeed.noteOf).
 */
private fun speedTried(context: Context): List<Pair<String, Double?>> = com.joeysretro.joey64.GpuSpeed.noteOf(lastPick(context, "speed_note"), installOf(context)).split(',').mapNotNull { e ->
    val id = e.substringBefore(':'); if (com.joeysretro.joey64.GpuRules.Driver.byId(id) == null) null else id to e.substringAfter(':', "").toDoubleOrNull()
}

/** Auto's line when the speed check compared drivers here: "fastest of 3 tried". */
private fun speedDetail(words: Words, tried: List<Pair<String, Double?>>): String? = if (tried.size >= 2) words.get(R.string.video_fastest_of, tried.size) else null

/** "Tried here: Joey64 Turnip 9.8 ms a frame, Turnip Gen8 11.6 ms, Turnip R2 didn't start." */
private fun speedLine(words: Words, tried: List<Pair<String, Double?>>): String? {
    if (tried.size < 2) return null
    var unit = true
    return words.get(R.string.video_tried_here, tried.joinToString(", ") { (id, ms) ->
        val name = com.joeysretro.joey64.GpuRules.Driver.byId(id)?.shown ?: id
        if (ms == null) words.get(R.string.video_tried_failed, name)
        else words.get(if (unit) R.string.video_tried_ms_frame else R.string.video_tried_ms, name, "%.1f".format(java.util.Locale.ROOT, ms)).also { unit = false }
    })
}

/** The GPU driver row's help line when the picked driver didn't work here last time. */
private fun driverFailNote(words: Words, picked: String, failed: Map<String, String>): String? {
    val why = failed[picked] ?: return null
    val name = com.joeysretro.joey64.GpuRules.Driver.byId(picked)?.shown ?: return null
    return when (why) {
        com.joeysretro.joey64.GpuRules.PRDP -> words.get(R.string.video_driver_failed_prdp, name)
        com.joeysretro.joey64.GpuRules.CPU -> words.get(R.string.video_driver_failed_cpu, name)
        com.joeysretro.joey64.GpuRules.OS -> words.get(R.string.video_driver_failed_os, name,
            com.joeysretro.joey64.GpuRules.androidName(com.joeysretro.joey64.GpuRules.Driver.byId(picked)?.minSdk ?: 0))
        else -> words.get(R.string.video_driver_failed_load, name)
    }
}

/** The rows inside N64 video filters: a dot on its row when the game has any of them (code audit 2026-11-07 note). */
private val FILTER_KEYS = VideoKey.LOOK_KEYS + listOf(VideoKey.Deinterlace, VideoKey.Supersample, VideoKey.NativeTexLod, VideoKey.NativeTexRect)

/** N64 video filters (mockup 6): the Look preset, then each filter; upscale-only rows are dim at Native (1x). */
@Composable
private fun FiltersPopup(v: VideoSettings, startRow: String, own: (VideoKey) -> Boolean, onDismiss: () -> Unit, onLook: () -> Unit,
                         onChoice: (VideoKey, String) -> Unit, onToggle: (VideoKey) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    var row by remember { mutableStateOf(startRow) }
    val native = v.step.native
    val look = v.lookLabel(words)
    @Composable
    fun toggle(id: String, label: String, k: VideoKey) {
        val dim = native && k in VideoKey.UPSCALE_ONLY
        JoeyRow(label, Modifier.initialFocus(startRow == id),
            value = if (k in VideoKey.LOOK_KEYS && v[k] == VideoSettings.AUTO) stringResource(if (v.filterOn(k)) R.string.common_on else R.string.common_off) else VideoChoices.label(words, k, v[k]), enabled = !dim, sideways = true, dot = own(k),
            onFocused = { if (it) row = id }) { if (k == VideoKey.Supersample || k == VideoKey.NativeTexLod) onChoice(k, id) else onToggle(k) }
    }
    JoeyDialog(onDismiss = onDismiss, width = 680.dp, hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_back)))) {
        Column {
            PopupTitle(stringResource(R.string.video_row_filters))
            TwoColumns(Modifier.weight(1f, fill = false), gap = 18.dp, left = {
                JoeyRow(stringResource(R.string.video_look), Modifier.initialFocus(startRow == "look"), value = look, sideways = true, dot = VideoKey.LOOK_KEYS.any(own), onFocused = { if (it) row = "look" }) { onLook() }
                toggle("aa", stringResource(R.string.video_filter_aa_row), VideoKey.ViAa)
                toggle("bil", stringResource(R.string.video_filter_bil_row), VideoKey.ViBilinear)
                toggle("dith", stringResource(R.string.video_filter_dith), VideoKey.DitherFilter)
                toggle("div", stringResource(R.string.video_filter_div), VideoKey.Divot)
            }) {
                toggle("gd", stringResource(R.string.video_filter_gd), VideoKey.GammaDither)
                toggle("di", stringResource(R.string.video_filter_di), VideoKey.Deinterlace)
                toggle("ss", stringResource(R.string.video_filter_ss), VideoKey.Supersample)
                toggle("lod", stringResource(R.string.video_filter_lod), VideoKey.NativeTexLod)
                toggle("tr", stringResource(R.string.video_filter_tr_row), VideoKey.NativeTexRect)
            }
            Spacer(Modifier.height(6.dp))
            @Composable
            fun upscale(id: Int) = stringResource(id).let { if (native) stringResource(R.string.video_filter_upscale_only, it) else it }
            when (row) {
                "look" -> DescriptionLine(stringResource(R.string.video_look), stringResource(R.string.video_help_look))
                "aa" -> DescriptionLine(stringResource(R.string.video_filter_aa), stringResource(R.string.video_help_filter_aa))
                "bil" -> DescriptionLine(stringResource(R.string.video_filter_bil), stringResource(R.string.video_help_filter_bil))
                "dith" -> DescriptionLine(stringResource(R.string.video_filter_dith), stringResource(R.string.video_help_filter_dith))
                "div" -> DescriptionLine(stringResource(R.string.video_filter_div), stringResource(R.string.video_help_filter_div))
                "gd" -> DescriptionLine(stringResource(R.string.video_filter_gd), stringResource(R.string.video_help_filter_gd))
                "di" -> DescriptionLine(stringResource(R.string.video_filter_di), stringResource(R.string.video_help_filter_di))
                "ss" -> DescriptionLine(stringResource(R.string.video_filter_ss), upscale(R.string.video_help_filter_ss))
                "lod" -> DescriptionLine(stringResource(R.string.video_filter_lod), stringResource(R.string.video_detail_lod_auto))
                else -> DescriptionLine(stringResource(R.string.video_filter_tr), upscale(R.string.video_help_filter_tr))
            }
        }
    }
}

@Composable
private fun LookPopup(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.video_look), if (current == "custom") stringResource(R.string.video_look_custom) else null)
            for (ch in VideoChoices.look) {
                val on = ch.value == current
                JoeyRow(ch.label(words), Modifier.initialFocus(on || (current == "custom" && ch == VideoChoices.look.first())), detail = ch.detail(words),
                    set = on) { onPick(ch.value) }
            }
        }
    }
}

/** drvLand for the Add a driver… row (not a driver value). */
private const val DRV_ADD_ROW = "+add"

/** Screen orientation's row value: Which way, and on All games what it's used for when that isn't games only. */
private fun orientValue(words: com.joeysretro.joey64.launcher.text.Words, v: VideoSettings, allGames: Boolean): String {
    val which = VideoChoices.label(words, VideoKey.Orientation, v[VideoKey.Orientation])
    return when (if (allGames) v[VideoKey.OrientationUse] else com.joeysretro.joey64.video.ScreenTurn.GAMES) {
        com.joeysretro.joey64.video.ScreenTurn.BOTH -> words.get(R.string.video_orient_value_both, which)
        com.joeysretro.joey64.video.ScreenTurn.LIBRARY -> words.get(R.string.video_orient_value_library, which)
        else -> which
    }
}

/** A game's own Which way: the library keeps All games' setting, said under the choices. */
private fun orientGameNote(words: com.joeysretro.joey64.launcher.text.Words, all: VideoSettings): String {
    val use = all[VideoKey.OrientationUse]
    val lib = if (use == com.joeysretro.joey64.video.ScreenTurn.GAMES) words.get(R.string.video_orient_lib_turns)
        else words.get(R.string.video_orient_lib_held, VideoChoices.label(words, VideoKey.Orientation, all[VideoKey.Orientation]))
    return words.get(R.string.video_orient_game_note, lib)
}

/** The launcher turns with All games' Screen orientation at once ([com.joeysretro.joey64.launcher.LauncherActivity.applyTurn]). */
private fun turnLibrary(context: android.content.Context) { launcher(context)?.applyTurn() }

/** The library this tab is open in; null over a game. */
private fun launcher(context: android.content.Context): com.joeysretro.joey64.launcher.LauncherActivity? {
    var c: android.content.Context? = context
    while (c is android.content.ContextWrapper && c !is com.joeysretro.joey64.launcher.LauncherActivity) c = c.baseContext
    return c as? com.joeysretro.joey64.launcher.LauncherActivity
}
