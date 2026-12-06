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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.pow

/**
 * Settings › Video (approved mockup, 2026-11-07: scratchpad build_video.py). Left, Picture:
 * Resolution, Aspect ratio, Crop edges (approved mockup 2026-11-09, CropPopups.kt), Widescreen, 60 fps (approved version A, 2026-11-08: build_enh.py), Integer scaling,
 * Screen orientation, Fill the camera cutout. Right,
 * Look: Colour (popup with a preview), Sharpening, Shader, Sides of the picture, Overlay (approved Picture mockup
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
             onPicturePanel: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val store = remember { VideoStore(context) }
    var version by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version, target) { target?.let { store.game(it) } ?: emptyMap() }
    val v = VideoSettings.resolve(all, own)
    val startRow = when {
        start == null -> "res"
        // The Advanced rows are on the tab since 2026-11-13 (Joey: "we dont need a popup for renderer driver pacing").
        start == "adv:renderer" -> "rend"
        start == "adv:driver" -> "drv"
        start == "adv:pacing" -> "pace"
        start.startsWith("adv:") || start.startsWith("filters:") -> "filt"
        else -> start
    }
    var focused by remember { mutableStateOf(startRow) }
    var popup by remember { mutableStateOf<VPopup?>(when {
        start == "col" -> VPopup.Colour
        start == "shp" -> VPopup.Sharpen
        start?.startsWith("filters:") == true -> VPopup.Filters(start.substringAfter(':'))
        else -> null
    }) }

    // From the store, not this composition's maps: the Y handler and popups can hold an older composition's
    // functions, which wrote the tab as it was then and undid the changes since (code audit 3, M26).
    fun set(changes: Map<VideoKey, String>) {
        if (target == null) store.saveAll(store.all() + changes) else store.saveGame(target, (store.game(target) ?: emptyMap()) + changes)
        version++
    }
    fun set(k: VideoKey, value: String) = set(mapOf(k to value))
    /** Y: the focused row back to All games (a game) or to its default (All games). */
    fun reset(keys: Collection<VideoKey>) {
        if (target == null) store.saveAll(store.all() - keys.toSet()) else store.saveGame(target, (store.game(target) ?: emptyMap()) - keys.toSet())
        version++
    }
    fun dot(vararg keys: VideoKey) = target != null && keys.any { it in own }

    // Picture rows: presets and what Auto gives on this screen at this resolution.
    val pictures = remember { com.joeysretro.joey64.video.PictureStore(context) }
    var presetsVersion by remember { mutableIntStateOf(0) }
    val presets = remember(presetsVersion) { pictures.presets() }
    val screenH = remember { context.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) } }
    val autoSharp = com.joeysretro.joey64.video.Picture.autoSharp(v.int(VideoKey.Resolution), screenH)
    val widescreenOn = target != null && v[VideoKey.Widescreen] != "off"
    val picCtx = PictureCtx(v, target, autoSharp, widescreenOn, pictures, presets, set = { set(it) }, presetsChanged = { presetsVersion++ })

    // Widescreen and 60 fps: a game's versions from its cheat lists (downloaded now if they aren't kept); All games
    // shows how many games have them. Null while loading.
    val extras by androidx.compose.runtime.produceState<GameExtras?>(null, target) {
        value = if (target == null) GameExtras.NONE else withContext(Dispatchers.IO) {
            // A library error leaves the game without versions, as Emulation's look-up does (code audit 3, p2 L3).
            try {
                val game = com.joeysretro.joey64.launcher.data.LibraryDb.get(context).gameWithFile(target, com.joeysretro.joey64.states.GameStates::saveNameOf)
                val keys = com.joeysretro.joey64.cheats.CheatLogic.keys(game?.headerKey)
                val lists = com.joeysretro.joey64.cheats.CheatLists(context).sourcesForGame(keys, download = true)
                if (lists == null) GameExtras.NONE else GameExtras.from(lists, keys.firstOrNull())
            } catch (e: Exception) { com.joeysretro.joey64.JLog.e("Joey64Video", "can't look up $target's versions: $e"); GameExtras.NONE }
        }
    }
    // The game's header code: Crop edges shows a game's own default (GameCrop: Ocarina of Time).
    val gameCode by androidx.compose.runtime.produceState<String?>(null, target) {
        value = target?.let { t -> withContext(Dispatchers.IO) { com.joeysretro.joey64.video.GameCrop.codeFor(context, t) } }
    }
    // The cheat index (91 KB) is read off the main thread: only the popup shows it (code audit 3, p2 L8).
    val counts by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null, target) {
        value = if (target == null) withContext(Dispatchers.IO) { com.joeysretro.joey64.cheats.CheatLists(context).extrasCounts() } else null
    }
    val hardcore = com.joeysretro.joey64.achievements.RaHardcore.on()
    val fpsTitle = if (extras?.pal == true) "50 fps" else "60 fps"
    /** The row's value, and whether it can be changed (greyed: Hardcore, or no code for this game). */
    fun extraValue(k: ExtraKind): Pair<String, Boolean> {
        val key = if (k == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
        val x = extras
        return when {
            hardcore && k == ExtraKind.Fps -> "Off in Hardcore" to false // widescreen stays in Hardcore (Joey 2026-11-16)
            target == null -> VideoChoices.label(key, v[key]) to true
            x == null -> "" to false
            x.of(k).isEmpty() -> "None for this game" to false
            else -> (x.pick(k, v[key])?.label ?: "Off") to true
        }
    }

    // Texture packs (approved mockup 2026-11-15; TexPackScreens.kt): folders and packs read off the main thread, again after a folder changes.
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
    // Global's Texture packs popup (approved texpopup mockup 2026-11-29): open while a card or picker over it runs, so it comes back.
    var texAll by remember { mutableStateOf(false) }
    // The panel choice a card was opened from: closing the popup lands back on it (queue 5ac;
    // a pick leaves the panel, so B went to the list's Texture packs row). Cleared once focus leaves the panel again.
    var texBack by remember { mutableStateOf<Int?>(null) }
    // GPU driver › Add a driver… (queue 5k, approved mockup drivers5k): the zip is checked and copied in, then the new
    // driver is focused in the panel; A on an added one opens its card, a zip that isn't a driver gets the card that says why.
    var drvVersion by remember { mutableIntStateOf(0) }
    val userDrivers = remember(drvVersion) { com.joeysretro.joey64.video.UserDrivers.load(context) }
    val drvAdreno = remember { com.joeysretro.joey64.video.UserDrivers.adreno(context) }
    var drvCard by remember { mutableStateOf<com.joeysretro.joey64.video.UserDriver?>(null) }
    // A driver other than Auto, or GLideN64, waiting on its confirm popup (approved drvconfirm mockup 2026-12-06): the
    // key, the value and what follows the pick (the choices popup closing).
    var confirmPick by remember { mutableStateOf<Triple<VideoKey, String, () -> Unit>?>(null) }
    /** A pick from a list: a driver other than Auto, or GLideN64, asks first (DriverConfirm); [after] runs once it's set. */
    fun pick(k: VideoKey, value: String, after: () -> Unit = {}) {
        if (DriverConfirm.asks(k, value, v[k])) confirmPick = Triple(k, value, after) else { set(k, value); after() }
    }
    var drvBad by remember { mutableStateOf<String?>(null) }
    var drvAlready by remember { mutableStateOf<String?>(null) }
    var drvLand by remember { mutableStateOf<String?>(null) }
    val drvPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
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
    val texPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) texLookAt(uri, false)
    }
    // Add a pack file (queue 5t): a .zip, .7z, .hts or .htc; the picker shows archives and plain binary files (it can't
    // filter by extension, and .rar's own types are left out), and anything else picked isn't added. Android's type for
    // .htc is text/x-component (the old HTML Component), so without it a .htc was greyed in the picker (RG477M 2026-11-29).
    val texFilePicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) texLookAt(uri, true)
    }
    // PNG packs converting in the background (approved mockup texpacks4): their bars move while shown, and the first time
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
    val texInfo = if (target == null) texAllPanel(tex, v[VideoKey.TexPack], { set(VideoKey.TexPack, it) }, { p, i -> texBack = i; texPackOpen = p }, { i -> texBack = i; texPicker.launch(null) },
            { i -> texBack = i; texFilePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/x-7z-compressed", "application/octet-stream", "text/x-component")) }, texBack)
        else texGamePanel(context, tex, v[VideoKey.TexPack], target) { set(VideoKey.TexPack, it) }

    val rowKeys: Map<String, List<VideoKey>> = mapOf(
        "res" to listOf(VideoKey.Resolution), "asp" to listOf(VideoKey.Aspect), "crop" to listOf(VideoKey.Crop, VideoKey.Trim), "int" to listOf(VideoKey.Integer),
        "ori" to listOf(VideoKey.Orientation), "cut" to listOf(VideoKey.Cutout), "col" to COLOUR_ROW_KEYS,
        "sh" to SHADER_KEYS, "sd" to SIDES_KEYS, "ov" to OVERLAY_KEYS,
        "ws" to listOf(VideoKey.Widescreen), "fps" to listOf(VideoKey.Fps),
        "shp" to listOf(VideoKey.Sharpen, VideoKey.SharpenStrength), "bfi" to listOf(VideoKey.Bfi),
        "rend" to listOf(VideoKey.Renderer), "drv" to listOf(VideoKey.Driver), "pace" to listOf(VideoKey.Pacing), "filt" to FILTER_KEYS,
        "tex" to listOf(VideoKey.TexPack))

    // The handler is set once per target; it calls this composition's Y through rememberUpdatedState.
    val onY by rememberUpdatedState { if (popup == null) { rowKeys[focused]?.let { reset(it) }; true } else false }
    LaunchedEffect(target) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    // A greyed row (a focus stop where A does nothing) has no "A Change": BFI with no 120 Hz mode, Sharpening under a RetroArch preset.
    val greyed = (focused == "bfi" && !VideoKey.bfiScreen) || (focused == "shp" && com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader]))
    val hints = listOfNotNull(Hint("A", "Change").takeIf { !greyed }, Hint("Y", if (target == null) "Reset to default" else "Use global"), Hint("B", "Back"))

    // One list with the panel beside it (approved 2026-11-11, setlist_mock.png): Picture, then Look, then Advanced.
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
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
    val resNote = remember { com.joeysretro.joey64.video.ResNote.of(context) }
    val lowRam = remember { com.joeysretro.joey64.video.ResNote.lowRam(context) }
    // A RetroArch preset that takes the source size plays the game at Native (Joey 2026-12-06): the Resolution row says so.
    val slangNative = remember(v[VideoKey.Shader]) { com.joeysretro.joey64.video.SlangStore(context).wantsNative(v[VideoKey.Shader]) }
    // 8 Gen 2's note: "Use 2x and the Sharp look" sets both (approved resnote2 A, Joey 2026-11-17), hidden once they're set.
    val sharpLink = if (com.joeysretro.joey64.video.ResNote.sharpLink(resNote, v[VideoKey.Resolution], v.look))
        com.joeysretro.joey64.video.ResNote.SHARP_LINK to { set(mapOf(VideoKey.Resolution to "2") + VideoSettings.LOOKS.getValue("sharp")) } else null
    val speedTried = remember { speedTried(context) }
    val changed = target != null && rowKeys[focused].orEmpty().any { it in own }
    val (title, text) = when (focused) {
        "ws" -> "Widescreen" to extraText(ExtraKind.Widescreen, hardcore, target != null && extras?.widescreen?.isEmpty() == true)
        "fps" -> fpsTitle to extraText(ExtraKind.Fps, hardcore, target != null && extras?.fps?.isEmpty() == true)
        else -> describe(focused, v)
    }
    val help = if (changed) "Changed for this game. ${allGamesNote(focused, VideoSettings.resolve(all, null), gameCode)}" else text
        .let { h -> if (focused != "drv") h else driverFailNote(v[VideoKey.Driver], failedDrivers)?.let { "$h $it" } ?: h }
        .let { h -> if (focused != "drv" || v[VideoKey.Driver] != "auto") h else speedLine(speedTried)?.let { "$h $it" } ?: h }
        .let { h -> if (focused == "res" && com.joeysretro.joey64.video.ResNote.greyed(v[VideoKey.Resolution], lowRam)) "$h On this device it runs at 2x." else h }
        .let { h -> if (focused == "res" && slangNative) "$h With ${com.joeysretro.joey64.video.Slang.name(v[VideoKey.Shader])} on, the game draws at Native (1x): the shader asks for the game's own size." else h }
    val choiceKey = mapOf("res" to VideoKey.Resolution, "asp" to VideoKey.Aspect, "int" to VideoKey.Integer, "ori" to VideoKey.Orientation,
        "cut" to VideoKey.Cutout, "bfi" to VideoKey.Bfi, "rend" to VideoKey.Renderer, "drv" to VideoKey.Driver, "pace" to VideoKey.Pacing)[focused]
        ?.takeIf { it != VideoKey.Bfi || VideoKey.bfiScreen } // greyed on a 60 Hz screen: its help only, no choices
    val info = when {
        choiceKey == VideoKey.Driver -> {
            @Suppress("UNUSED_EXPRESSION") userDrivers
            val chs = VideoChoices.of(VideoKey.Driver)
            val firstUser = chs.indexOfFirst { it.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) }
            val rows = chs.mapIndexed { i, it ->
                val bad = com.joeysretro.joey64.GpuRules.failedLabel(failedDrivers[it.value])
                val fastest = if (it.value == "auto") speedDetail(speedTried) else null
                val user = i >= firstUser && firstUser >= 0
                val already = if (user && it.value == drvAlready) "Already added" else null
                com.joeysretro.joey64.launcher.components.PanelChoice(it.label, bad ?: already ?: fastest ?: it.detail, it.value == v[VideoKey.Driver],
                    it.experimental, detailWarn = bad != null, section = if (i == firstUser) "Added by you" else null,
                    value = if (user) "added" else null)
            } + com.joeysretro.joey64.launcher.components.PanelChoice(ADD_DRIVER,
                if (drvAdreno.first) ADD_DRIVER_LINE else addDriverOff(drvAdreno.second), enabled = drvAdreno.first, lock = !drvAdreno.first)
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
        choiceKey != null -> VideoChoices.of(choiceKey).let { chs ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help, note = if (choiceKey == VideoKey.Resolution) resNote else null,
                noteAction = sharpLink.takeIf { choiceKey == VideoKey.Resolution }, choices =
                chs.map { val bad = if (choiceKey == VideoKey.Driver) com.joeysretro.joey64.GpuRules.failedLabel(failedDrivers[it.value]) else null
                    val fastest = if (choiceKey == VideoKey.Driver && it.value == "auto") speedDetail(speedTried) else null
                    val grey = choiceKey == VideoKey.Resolution && com.joeysretro.joey64.video.ResNote.greyed(it.value, lowRam)
                    com.joeysretro.joey64.launcher.components.PanelChoice(it.label, if (grey) com.joeysretro.joey64.video.ResNote.NEEDS_RAM else bad ?: fastest ?: it.detail,
                        it.value == v[choiceKey], it.experimental, enabled = !grey, detailWarn = bad != null) }) { i ->
                if (!(choiceKey == VideoKey.Resolution && com.joeysretro.joey64.video.ResNote.greyed(chs[i].value, lowRam))) pick(choiceKey, chs[i].value) }
        }
        focused == "ws" || focused == "fps" -> {
            val kind = if (focused == "ws") ExtraKind.Widescreen else ExtraKind.Fps
            val key = if (kind == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
            val x = extras
            val opts = when {
                !extraValue(kind).second -> emptyList()
                target == null -> VideoChoices.extrasAll.map { ch -> ExtraOption(ch.value, ch.label, if (ch.value == GameExtras.ALL) countsLine(counts) else ch.detail, false) }
                x != null -> listOf(ExtraOption("off", "Off", null, false)) + x.of(kind).map { ExtraOption(it.name, it.label, it.detail, it.wip) }
                else -> emptyList()
            }
            val cur = if (target == null) v[key] else x?.pick(kind, v[key])?.name ?: "off"
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
                opts.map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label, it.detail, it.value == cur, it.wip) }) { i -> set(key, opts[i].value) }
        }
        // Rows that open a page of their own: the panel shows what's set inside (mockup screen 5), A opens it.
        focused == "col" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = COLOUR_KEYS.map { k ->
            (when (k) { VideoKey.Brightness -> "Brightness"; VideoKey.Contrast -> "Contrast"; VideoKey.Saturation -> "Saturation"; else -> "Gamma" }) to
                VideoSettings.colourLabel(k, v.int(k)) })
        focused == "shp" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf("Sharpening" to sharpenValue(v)))
        focused == "filt" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf("Look" to lookLabel(v, at = true)))
        focused == "tex" -> if (target == null) com.joeysretro.joey64.launcher.components.PanelInfo(texInfo.title, texInfo.help) else texInfo
        focused == "crop" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf("Trim the game's border" to VideoChoices.label(VideoKey.Trim, v[VideoKey.Trim]),
            "Crop edges" to com.joeysretro.joey64.video.GameCrop.label(gameCode, v)))
        else -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help)
    }

    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        run {
            SectionLabel("Picture")
            @Composable
            fun row(id: String, label: String, k: VideoKey) =
                JoeyRow(label, Modifier.initialFocus(startRow == id), value = VideoChoices.label(k, v[k]), sideways = true,
                    dot = dot(k), onFocused = { if (it) focused = id }) { if (!panel.enter()) popup = VPopup.Choice(k, row = id) }
            row("res", "Resolution", VideoKey.Resolution)
            row("asp", "Aspect ratio", VideoKey.Aspect)
            JoeyRow("Crop edges", Modifier.initialFocus(startRow == "crop"), value = com.joeysretro.joey64.video.GameCrop.label(gameCode, v), sideways = true,
                dot = dot(VideoKey.Crop, VideoKey.Trim), onFocused = { if (it) focused = "crop" }) {
                if (onPicturePanel != null) onPicturePanel("crop") else popup = VPopup.Crop
            }
            for ((id, k) in listOf("ws" to ExtraKind.Widescreen, "fps" to ExtraKind.Fps)) {
                val key = if (k == ExtraKind.Widescreen) VideoKey.Widescreen else VideoKey.Fps
                val (value, enabled) = extraValue(k)
                JoeyRow(if (k == ExtraKind.Widescreen) "Widescreen" else fpsTitle, Modifier.initialFocus(startRow == id), value = value,
                    enabled = enabled, sideways = true, dot = dot(key), experimental = true, onFocused = { if (it) focused = id }) { if (!panel.enter()) popup = VPopup.Extra(k) }
            }
            row("int", "Integer scaling", VideoKey.Integer)
            // A TV is always landscape and has no camera hole (Android TV mockup 2026-11-09, screen 7).
            if (!remember { com.joeysretro.joey64.launcher.layout.Tv.isTv(context) }) {
                row("ori", "Screen orientation", VideoKey.Orientation)
                row("cut", "Fill the camera cutout", VideoKey.Cutout)
            }
            SectionLabel("Look")
            val colourDefault = COLOUR_ROW_KEYS.all { v[it] == it.default }
            JoeyRow("Colour", Modifier.initialFocus(startRow == "col"), value = (if (colourDefault) "Default" else "Changed") + "  ›", sideways = true, dot = dot(*COLOUR_ROW_KEYS.toTypedArray()),
                onFocused = { if (it) focused = "col" }) { popup = VPopup.Colour }
            // Approved RetroArch preset mockup, screen 4: Sharpening is off while a RetroArch preset is used.
            val slangOn = com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader])
            JoeyRow("Sharpening", Modifier.initialFocus(startRow == "shp"), value = if (slangOn) "Off with a RetroArch preset" else sharpenValue(v),
                enabled = !slangOn, sideways = true, dot = dot(VideoKey.Sharpen, VideoKey.SharpenStrength),
                onFocused = { if (it) focused = "shp" }) { popup = VPopup.Sharpen }
            val slangFailed = remember(v) { if (slangOn) com.joeysretro.joey64.video.SlangStore(context).failures().keys else emptySet() }
            JoeyRow("Shader", Modifier.initialFocus(startRow == "sh"), value = com.joeysretro.joey64.video.Picture.rowLabel(v, slangFailed) + "  ›", sideways = true,
                dot = dot(*SHADER_KEYS.toTypedArray()), onFocused = { if (it) focused = "sh" }) {
                if (onPicturePanel != null) onPicturePanel("sh") else popup = VPopup.Picture(PicPage.Shader)
            }
            JoeyRow(if (target == null) "Texture packs" else "Texture pack", Modifier.initialFocus(startRow == "tex"),
                value = texRowValue(tex, v[VideoKey.TexPack], target != null) + "  ›", sideways = true, dot = dot(VideoKey.TexPack),
                experimental = true, onFocused = { if (it) focused = "tex" }) {
                if (onPicturePanel != null) onPicturePanel("tex") else if (target == null) texAll = true else if (!panel.enter()) texPopup = true
            }
            JoeyRow("Sides of the picture", Modifier.initialFocus(startRow == "sd"), value = com.joeysretro.joey64.video.Picture.sidesLabel(v, widescreenOn) + "  ›",
                sideways = true, dot = dot(*SIDES_KEYS.toTypedArray()), onFocused = { if (it) focused = "sd" }) {
                if (onPicturePanel != null) onPicturePanel("sd") else popup = VPopup.Picture(PicPage.Sides)
            }
            JoeyRow("Overlay", Modifier.initialFocus(startRow == "ov"), value = com.joeysretro.joey64.video.Picture.overlayLabel(v) + "  ›", sideways = true,
                dot = dot(*OVERLAY_KEYS.toTypedArray()), onFocused = { if (it) focused = "ov" }) {
                if (onPicturePanel != null) onPicturePanel("ov") else popup = VPopup.Picture(PicPage.Overlay)
            }
            JoeyRow("Black frame insertion", Modifier.initialFocus(startRow == "bfi"),
                value = if (VideoKey.bfiScreen) VideoChoices.label(VideoKey.Bfi, v[VideoKey.Bfi]) else BFI_NEEDS, enabled = VideoKey.bfiScreen,
                sideways = true, dot = dot(VideoKey.Bfi), experimental = true,
                onFocused = { if (it) focused = "bfi" }) { if (!panel.enter()) popup = VPopup.Choice(VideoKey.Bfi, row = "bfi") }
            SectionLabel("Advanced")
            // On the tab, each with its choices in the panel (Joey 2026-11-13; they were a popup of their own).
            fun auto(k: VideoKey, pick: String?) = if (v[k] == "auto" && pick != null) "Auto · $pick" else VideoChoices.label(k, v[k])
            val renderer = when (lastPick(context, "auto_renderer")) { "parallel" -> "parallel-RDP"; "gliden64" -> "GLideN64"; else -> null }
            val driver = when (val d = lastPick(context, "driver")) { "system" -> "System"; "custom" -> "Your own"; else -> com.joeysretro.joey64.GpuRules.Driver.byId(d)?.shown }
            for ((id, k, label) in listOf(Triple("rend", VideoKey.Renderer, "Renderer"), Triple("drv", VideoKey.Driver, "GPU driver"), Triple("pace", VideoKey.Pacing, "Frame pacing"))) {
                val pace = VideoChoices.label(VideoKey.Pacing, VideoKey.pacingAuto)
                JoeyRow(label, Modifier.initialFocus(startRow == id), value = auto(k, when (k) { VideoKey.Renderer -> renderer; VideoKey.Driver -> driver; else -> pace }),
                    sideways = true, dot = dot(k), experimental = VideoChoices.of(k).any { it.value == v[k] && it.experimental },
                    onFocused = { if (it) focused = id }) { if (!panel.enter()) popup = VPopup.Choice(k, row = id) }
            }
            JoeyRow("N64 video filters", Modifier.initialFocus(startRow == "filt"), value = "${lookLabel(v)}  ›", sideways = true,
                dot = dot(*FILTER_KEYS.toTypedArray()), onFocused = { if (it) focused = "filt" }) { popup = VPopup.Filters("look") }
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
        is VPopup.Choice -> androidx.compose.runtime.key(if (p.key == VideoKey.Driver) "$drvLand|$drvVersion" else "") { ChoicePopup(p.key, v[p.key], sub = p.row?.let { describe(it, v).second },
            land = if (p.key == VideoKey.Driver) drvLand else null, already = if (p.key == VideoKey.Driver) drvAlready else null,
            // The choices stay open under the picker and the driver card (narrow screens; TV audit 2026-11-29: they closed and
            // B from the card landed on the list row), as Texture packs' popup does.
            onAddDriver = if (drvAdreno.first) { { pickDriver() } } else null, addDriverOff = drvAdreno.second,
            onUserDriver = { value -> drvCard = userDrivers.firstOrNull { it.value == value } },
            noteAction = if (p.key == VideoKey.Resolution) sharpLink?.let { (l, act) -> l to { act(); popup = p.back } } else null,
            onDismiss = { popup = p.back; drvLand = null }) { pick(p.key, it) { popup = p.back; drvLand = null } } }
        VPopup.Crop -> CropPopup(com.joeysretro.joey64.video.GameCrop.of(gameCode, v), target ?: "Global",
            trim = v.on(VideoKey.Trim), onTrim = { set(VideoKey.Trim, if (it) "on" else "off") }, onDismiss = { popup = null }) { set(VideoKey.Crop, it.toString()) }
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
            if (target == null) ExtraPopup(if (p.kind == ExtraKind.Widescreen) "Widescreen" else "60 fps", "Global",
                VideoChoices.extrasAll.map { ch -> ExtraOption(ch.value, ch.label, if (ch.value == GameExtras.ALL) countsLine(counts) else ch.detail, false) },
                v[key], if (p.kind == ExtraKind.Fps) FPS_NOTE else null, onDismiss = { popup = null }) { set(key, it); popup = null }
            else if (x != null) ExtraPopup(if (p.kind == ExtraKind.Widescreen) "Widescreen" else fpsTitle, target,
                listOf(ExtraOption("off", "Off", null, false)) + x.of(p.kind).map { ExtraOption(it.name, it.label, it.detail, it.wip) },
                x.pick(p.kind, v[key])?.name ?: "off",
                listOfNotNull(if (p.kind == ExtraKind.Fps) FPS_NOTE else null, credit(x.source[p.kind])).joinToString(" "),
                onDismiss = { popup = null }) { set(key, it); popup = null }
            // Still loading the game's lists: the popup opens once they're read.
        }
        VPopup.Look -> LookPopup(v.look, onDismiss = { popup = VPopup.Filters("look") }) { set(VideoSettings.LOOKS.getValue(it)); popup = VPopup.Filters("look") }
    }
}

private val COLOUR_KEYS = listOf(VideoKey.Brightness, VideoKey.Contrast, VideoKey.Saturation, VideoKey.Gamma)
/** The Colour row: the four values and Colour-blind help. */
internal val COLOUR_ROW_KEYS = COLOUR_KEYS + VideoKey.ColourBlind
private val SHADER_KEYS = listOf(VideoKey.Shader, VideoKey.ShaderParams, VideoKey.ShaderScale, VideoKey.SlangParams)
private val SIDES_KEYS = listOf(VideoKey.Sides, VideoKey.SidesImage, VideoKey.SidesPlace, VideoKey.SidesRa, VideoKey.SidesRaOther)
private val OVERLAY_KEYS = listOf(VideoKey.Overlay, VideoKey.OverlayImage, VideoKey.OverlayOpacity)
private fun lookLabel(v: VideoSettings, at: Boolean = false) = v.lookLabel(at)

private sealed class VPopup {
    /** [row]: the tab row it opened from, whose description is the popup's subtitle (review sheet L9). */
    data class Choice(val key: VideoKey, val back: VPopup? = null, val row: String? = null) : VPopup()
    object Colour : VPopup()
    object Crop : VPopup()
    object Sharpen : VPopup()
    data class Filters(val row: String) : VPopup()
    data class Extra(val kind: ExtraKind) : VPopup()
    object Look : VPopup()
    data class Picture(val page: PicPage) : VPopup()
}

internal fun sharpenValue(v: VideoSettings) = if (v[VideoKey.Sharpen] == "off") "Off"
    else "${VideoChoices.label(VideoKey.Sharpen, v[VideoKey.Sharpen])} · ${v.int(VideoKey.SharpenStrength)}%"

private fun describe(row: String, v: VideoSettings): Pair<String, String> = when (row) {
    "res" -> "Resolution" to "Native draws the game at the N64's own size, the most accurate and the fastest. Higher is sharper but slower. Applies when the game next starts."
    "asp" -> "Aspect ratio" to "The shape of the picture. Auto is 4:3, and 16:9 when Widescreen is on."
    "crop" -> "Crop edges" to "Trims the black border a game leaves around its picture, and can cut off more. The picture keeps its shape and grows to fill the space."
    "int" -> "Integer scaling" to "Scales by whole numbers only, so every pixel is the same size. Leaves a border."
    "ori" -> "Screen orientation" to "Which way the game is shown. Landscape on handhelds."
    "cut" -> "Fill the camera cutout" to "Draws the picture behind the camera hole, for Stretch to the screen."
    "col" -> "Colour" to "Brightness, contrast, saturation, gamma and colour-blind help."
    "shp" -> "Sharpening" to (if (com.joeysretro.joey64.video.Slang.isSlang(v[VideoKey.Shader]))
        "Off while a RetroArch preset is used: it would sharpen before the preset softens the picture." else "Makes edges crisper after scaling.")
    "sh" -> "Shader" to "How the picture is drawn on your screen: sharp pixels, a TV's scanlines, a handheld's LCD grid."
    "sd" -> "Sides of the picture" to "What fills the screen beside the picture: the game blurred, the Joey64 frame or your own image."
    "ov" -> "Overlay" to "An image drawn over the game and its shader, such as a screen-glass or grid PNG."
    "bfi" -> "Black frame insertion" to (if (VideoKey.bfiScreen)
        "Experimental. On 120 Hz screens, a black frame between pictures: less motion blur, a darker picture and a little more lag."
        else "$BFI_NEEDS: this screen runs at ${VideoKey.refreshHz} Hz, so there's no spare refresh for a black frame between pictures.")
    "rend" -> "Renderer" to "parallel-RDP draws like the real N64. GLideN64 is the fallback for GPUs that can't run it. Auto picks by GPU and game. Applies when the game next starts."
    "drv" -> "GPU driver" to "Joey64's Turnip fixes parallel-RDP on Adreno GPUs. A driver picked here that doesn't load or can't run parallel-RDP gives way to Auto's pick, with a pop-up. Applies when the game next starts."
    "pace" -> "Frame pacing" to "Auto picks by this screen's refresh rate. Lowest lag shows each frame as soon as it's ready. Steady shows each for the same time, with a little more lag. Applies when the game next starts."
    else -> "N64 video filters" to "The N64's own picture filters, for parallel-RDP."
}

private fun allGamesNote(row: String, all: VideoSettings, gameCode: String? = null): String = when (row) {
    "res" -> "Global is ${VideoChoices.label(VideoKey.Resolution, all[VideoKey.Resolution])}."
    "ws" -> "Global is ${VideoChoices.label(VideoKey.Widescreen, all[VideoKey.Widescreen])}."
    "fps" -> "Global is ${VideoChoices.label(VideoKey.Fps, all[VideoKey.Fps])}."
    "asp" -> "Global is ${VideoChoices.label(VideoKey.Aspect, all[VideoKey.Aspect])}."
    // A game with its own default (GameCrop) gets that while All games leaves Crop edges unset (code audit 4, D-M1).
    "crop" -> "Global is ${com.joeysretro.joey64.video.GameCrop.label(gameCode, all)}, trim ${VideoChoices.label(VideoKey.Trim, all[VideoKey.Trim]).lowercase()}."
    "int" -> "Global is ${VideoChoices.label(VideoKey.Integer, all[VideoKey.Integer])}."
    "ori" -> "Global is ${VideoChoices.label(VideoKey.Orientation, all[VideoKey.Orientation])}."
    "cut" -> "Global is ${VideoChoices.label(VideoKey.Cutout, all[VideoKey.Cutout])}."
    "shp" -> "Global is ${sharpenValue(all)}."
    "bfi" -> "Global is ${VideoChoices.label(VideoKey.Bfi, all[VideoKey.Bfi])}."
    "sh" -> "Global is ${com.joeysretro.joey64.video.Picture.rowLabel(all)}."
    "sd" -> "Global is ${com.joeysretro.joey64.video.Picture.sidesLabel(all, false)}."
    "ov" -> "Global is ${com.joeysretro.joey64.video.Picture.overlayLabel(all)}."
    else -> "Y puts it back to global."
}

private fun title(k: VideoKey) = when (k) {
    VideoKey.Resolution -> "Resolution"
    VideoKey.Aspect -> "Aspect ratio"
    VideoKey.Integer -> "Integer scaling"
    VideoKey.Orientation -> "Screen orientation"
    VideoKey.Cutout -> "Fill the camera cutout"
    VideoKey.Bfi -> "Black frame insertion"
    VideoKey.Renderer -> "Renderer"
    VideoKey.Driver -> "GPU driver"
    VideoKey.Pacing -> "Frame pacing"
    VideoKey.Supersample -> "Supersampling"
    VideoKey.Widescreen -> "Widescreen"
    VideoKey.Fps -> "60 fps"
    else -> k.key
}

/** Black frame insertion's row on a screen with no 120 Hz mode at all ([VideoKey.bfiScreen]; a 60/120 Hz switch keeps it). */
private const val BFI_NEEDS = "Needs a 120 Hz screen"
private const val FPS_NOTE = "The game runs at 60 frames a second instead of 30. Joey64 also runs the N64's CPU faster for it, so a weaker device may slow down."

/** The line under the focused Widescreen / 60 fps row (approved version A, screens 1, 3, 5 and 6). */
private fun extraText(k: ExtraKind, hardcore: Boolean, none: Boolean): String = when {
    hardcore && k == ExtraKind.Fps -> "Off while RetroAchievements Hardcore is on. Your pick comes back when it's off."
    none -> if (k == ExtraKind.Widescreen) "There's no widescreen code for this game yet." else "There's no 60 fps code for this game yet."
    k == ExtraKind.Widescreen -> "Experimental: some games glitch with it. Shows more of the game at the sides, for a wide screen. The picture switches to 16:9 with it. Some games draw the HUD wider. Applies when the game next starts."
    else -> "Experimental: some games glitch with it. $FPS_NOTE Applies when the game next starts."
}

/** All games' "When a game has one": how many games the downloaded lists have codes for. */
private fun countsLine(c: Pair<Int, Int>?): String? = c?.let { (ws, fps) -> "$ws games have a widescreen code, $fps have 60 fps." }

/** Where a game's codes came from, in small type (approved version A, screen 2). */
private fun credit(source: String?): String? = when (source) {
    null -> null
    "joey64" -> "Codes from Joey64's own list."
    "project64" -> "Codes from Project64's enhancements."
    "libretro" -> "Codes from libretro's cheat database."
    "fz-retroben" -> "Codes from M64Plus FZ (retroben)."
    "rmg-custom" -> "Codes from Rosalie's Mupen GUI."
    else -> "Codes from $source."
}

private data class ExtraOption(val value: String, val label: String, val detail: String?, val wip: Boolean)

/** Widescreen or 60 fps (version A, screens 2 to 4): Off and the game's versions (or All games' two), the tick on the one in use. */
@Composable
private fun ExtraPopup(title: String, subtitle: String?, options: List<ExtraOption>, current: String, note: String?,
                       onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 490.dp) {
        Column {
            PopupTitle(title, subtitle)
            for (o in options) {
                val on = o.value == current
                JoeyRow(o.label, Modifier.initialFocus(on), detail = o.detail,
                    trailing = if (on || o.wip) { _ ->
                        if (o.wip) RowTag("WIP", c.gold, c.chip)
                        if (on) PickerTick()
                    } else null) { onPick(o.value) }
            }
            if (note != null) PopupNote(note)
        }
    }
}

/** The approved small popup: a title and the choices with their lines, the tick on the one in use. */
@Composable
private fun ChoicePopup(k: VideoKey, current: String, sub: String? = null, noteAction: Pair<String, () -> Unit>? = null,
                        onAddDriver: (() -> Unit)? = null, addDriverOff: String? = null, onUserDriver: ((String) -> Unit)? = null,
                        land: String? = null, already: String? = null, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val choices = VideoChoices.of(k)
    val lowRam = if (k == VideoKey.Resolution) { val ctx = LocalContext.current; remember { com.joeysretro.joey64.video.ResNote.lowRam(ctx) } } else false
    val failed = if (k == VideoKey.Driver) failedDrivers(LocalContext.current) else emptyMap()
    val tried = if (k == VideoKey.Driver) speedTried(LocalContext.current) else emptyList()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 470.dp) {
        Column {
            PopupTitle(title(k), sub)
            if (k == VideoKey.Resolution) { val ctx = LocalContext.current; remember { com.joeysretro.joey64.video.ResNote.of(ctx) }?.let { DeviceNote(it, action = noteAction?.let { (l, act) -> { JoeyRow(l,
                trailing = { _ -> androidx.compose.material3.Text("›", style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.row,
                    color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.textDim) }) { act() } } }) } }
            PopupRows {
            for (ch in choices) {
                val on = ch.value == current
                val bad = com.joeysretro.joey64.GpuRules.failedLabel(failed[ch.value])
                val fastest = if (k == VideoKey.Driver && ch.value == "auto") speedDetail(tried) else null
                val user = k == VideoKey.Driver && ch.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX)
                if (user && choices.first { it.value.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) } == ch)
                    com.joeysretro.joey64.launcher.components.SectionLabel("Added by you")
                val lands = if (land != null && land != DRV_ADD_ROW && choices.any { it.value == land }) ch.value == land else on && land != DRV_ADD_ROW
                val grey = k == VideoKey.Resolution && com.joeysretro.joey64.video.ResNote.greyed(ch.value, lowRam)
                JoeyRow(ch.label, Modifier.initialFocus(lands), detail = if (grey) com.joeysretro.joey64.video.ResNote.NEEDS_RAM
                    else bad ?: (if (user && ch.value == already) "Already added" else null) ?: fastest ?: ch.detail,
                    detailWarn = bad != null, experimental = ch.experimental, enabled = !grey,
                    value = if (user && !on) "added" else null,
                    trailing = if (on) { _ -> PickerTick() } else null) { if (grey) Unit else if (user && onUserDriver != null) onUserDriver(ch.value) else onPick(ch.value) }
            }
            // Queue 5k: Add a driver…, always last; greyed with a lock off Adreno (screen 6).
            if (k == VideoKey.Driver) JoeyRow(ADD_DRIVER, Modifier.initialFocus(land == DRV_ADD_ROW), detail = if (onAddDriver != null) ADD_DRIVER_LINE else addDriverOff(addDriverOff),
                enabled = onAddDriver != null, lock = onAddDriver == null) { onAddDriver?.invoke() }
            }
        }
    }
}

/** A row that changes its value with Left / Right, or a tap on its ◀ ▶ (review sheet M29), as fast-forward's Speed. */
@Composable
internal fun StepRow(label: String, value: String, steps: List<Int>, current: Int, focused: Boolean, first: Boolean,
                     enabled: Boolean = true, dot: Boolean = false, onFocused: (Boolean) -> Unit, onStep: (Int) -> Unit) {
    JoeyRow(label, Modifier.initialFocus(first).onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        val step = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        if (step == 0 || !enabled) return@onPreviewKeyEvent false
        if (n.action == KeyEvent.ACTION_DOWN) {
            val i = (steps.indexOf(current).takeIf { it >= 0 } ?: steps.indexOfFirst { it >= current }.coerceAtLeast(0)) + step
            onStep(steps[i.coerceIn(0, steps.lastIndex)])
        }
        true
    }, value = "◀ $value ▶", enabled = enabled, sideways = true, dot = dot, onFocused = onFocused)
}

/** Colour (mockup 3): the four values with Left / Right, the picture beside them showing the result. Y resets the
 *  focused one, Start all of them (review sheet L5, 2026-11-11; X reset all four). */
@Composable
private fun ColourPopup(context: Context, v: VideoSettings, onDismiss: () -> Unit, onSet: (VideoKey, String) -> Unit, onReset: () -> Unit) {
    var row by remember { mutableStateOf(VideoKey.Brightness) }
    val source by produceSource(context)
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    val b = v.int(VideoKey.Brightness); val c = v.int(VideoKey.Contrast); val s = v.int(VideoKey.Saturation); val g = v.int(VideoKey.Gamma)
    val cbChoices = com.joeysretro.joey64.video.Picture.COLOUR_BLIND
    val cb = cbChoices.indexOfFirst { it.value == v[VideoKey.ColourBlind] }.coerceAtLeast(0)
    LaunchedEffect(source, b, c, s, g, cb) {
        val src = source ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { colourPreview(src, b, c, s, g, cb) }
    }
    JoeyDialog(onDismiss = onDismiss, width = 520.dp,
        hints = listOf(Hint("◀▶", "Change"), Hint("Y", "Reset to default"), Hint("Start", "Reset all"), Hint("B", "Close")),
        onOptions = onReset,
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_Y) onSet(row, row.default) }) {
        Column {
            PopupTitle("Colour")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val img = preview
                val shape = RoundedCornerShape(6.dp)
                if (img != null) Image(img, contentDescription = "Preview", contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(start = 8.dp, end = 12.dp).width(170.dp).aspectRatio(4f / 3f).clip(shape))
                else ColourBars(Modifier.padding(start = 8.dp, end = 12.dp).width(170.dp).aspectRatio(4f / 3f).clip(shape), b, c, s, g)
                Column(Modifier.weight(1f)) {
                    for ((i, k) in COLOUR_KEYS.withIndex()) {
                        val n = v.int(k)
                        StepRow(title2(k), VideoSettings.colourLabel(k, n), VideoSettings.COLOUR_STEPS.getValue(k).toList(), n,
                            focused = row == k, first = i == 0, onFocused = { if (it) row = k }) { onSet(k, it.toString()) }
                    }
                    com.joeysretro.joey64.launcher.components.PopupDivider()
                    StepRow("Colour-blind help", cbChoices[cb].label, cbChoices.indices.toList(), cb, focused = row == VideoKey.ColourBlind, first = false,
                        onFocused = { if (it) row = VideoKey.ColourBlind }) { onSet(VideoKey.ColourBlind, cbChoices[it].value) }
                }
            }
            Spacer(Modifier.height(6.dp))
            DescriptionLine(title2(row), when (row) {
                VideoKey.Gamma -> "Above 1.0 lifts the dark parts, below darkens them."
                VideoKey.ColourBlind -> if (cb == 0) "Off, Red-weak, Green-weak, Blue-weak. Moves apart the colours a red-, green- or blue-weak eye mixes up."
                    else "Moves apart the colours a ${cbChoices[cb].label.lowercase()} eye mixes up, so they read differently."
                VideoKey.Saturation -> "How strong the colours are."
                VideoKey.Contrast -> "The gap between light and dark."
                else -> "Lighter or darker overall."
            })
        }
    }
}

private fun title2(k: VideoKey) = when (k) { VideoKey.Brightness -> "Brightness"; VideoKey.Contrast -> "Contrast"; VideoKey.Saturation -> "Saturation"
    VideoKey.ColourBlind -> "Colour-blind help"; else -> "Gamma" }

/** Colour's own stock picture (Yoshi's Story, [stockPicture]), small; null when it can't be read. */
@Composable
private fun produceSource(context: Context) = androidx.compose.runtime.produceState<Bitmap?>(null) {
    value = withContext(Dispatchers.IO) { stockPicture(context, "colour")?.let { Bitmap.createScaledBitmap(it, 240, 180, true) } }
}

/** The same sums as the present pass (vk_context colour step), so the preview shows what the game will. */
internal fun colourMap(x: Float, b: Int, c: Int, gTenths: Int): Float {
    var y = (x - 0.5f) * (1f + c / 100f) + 0.5f + b / 100f
    y = y.coerceIn(0f, 1f)
    return y.pow(10f / gTenths)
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

/** Sharpening (mockup 4): Off, CAS or FSR, and Strength (Left / Right) when one is on. */
@Composable
private fun SharpenPopup(v: VideoSettings, onDismiss: () -> Unit, onSet: (VideoKey, String) -> Unit) {
    var strengthFocused by remember { mutableStateOf(false) }
    val cur = v[VideoKey.Sharpen]
    JoeyDialog(onDismiss = onDismiss, width = 470.dp,
        hints = if (strengthFocused) listOf(Hint("◀▶", "Change"), Hint("B", "Close")) else listOf(Hint("A", "Select"), Hint("B", "Close"))) {
        Column {
            PopupTitle("Sharpening")
            for (ch in VideoChoices.sharpen) {
                val on = ch.value == cur
                JoeyRow(ch.label, Modifier.initialFocus(on), detail = ch.detail, trailing = if (on) { _ -> PickerTick() } else null) { onSet(VideoKey.Sharpen, ch.value) }
            }
            val n = v.int(VideoKey.SharpenStrength)
            StepRow("Strength", "$n%", VideoSettings.STRENGTH_STEPS.toList(), n, focused = strengthFocused, first = false,
                enabled = cur != "off", onFocused = { strengthFocused = it }) { onSet(VideoKey.SharpenStrength, it.toString()) }
        }
    }
}

/** What Auto picked at the last game start (MainActivity writes it). */
private fun lastPick(context: Context, what: String): String? = context.getSharedPreferences("device", Context.MODE_PRIVATE).getString(what, null)

/** Drivers picked here that didn't work on this device with this install (the game screen notes them; approved drvnote mockup 2026-11-15). */
private fun failedDrivers(context: Context): Map<String, String> = try {
    com.joeysretro.joey64.GpuRules.failedPicks(lastPick(context, "driver_failed"),
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString())
} catch (e: Exception) { emptyMap() }

/**
 * The drivers Auto's speed check tried on this device (approved drvspeed mockup 2026-11-15, screen 5): driver id to its
 * work a frame (ms), or null for one that didn't start; the one in use first. MainActivity writes "speed_note".
 */
private fun speedTried(context: Context): List<Pair<String, Double?>> = lastPick(context, "speed_note").orEmpty().split(',').mapNotNull { e ->
    val id = e.substringBefore(':'); if (com.joeysretro.joey64.GpuRules.Driver.byId(id) == null) null else id to e.substringAfter(':', "").toDoubleOrNull()
}

/** Auto's line when the speed check compared drivers here: "fastest of 3 tried". */
private fun speedDetail(tried: List<Pair<String, Double?>>): String? = if (tried.size >= 2) "fastest of ${tried.size} tried" else null

/** "Tried here: ARMSX2 Turnip 9.8 ms a frame, Turnip Gen8 11.6 ms, Turnip R2 didn't start." */
private fun speedLine(tried: List<Pair<String, Double?>>): String? {
    if (tried.size < 2) return null
    var unit = true
    return "Tried here: " + tried.joinToString(", ") { (id, ms) ->
        val name = com.joeysretro.joey64.GpuRules.Driver.byId(id)?.shown ?: id
        if (ms == null) "$name didn't start"
        else ("$name ${"%.1f".format(java.util.Locale.ROOT, ms)} ms" + if (unit) " a frame" else "").also { unit = false }
    } + "."
}

/** The GPU driver row's help line when the picked driver didn't work here last time. */
private fun driverFailNote(picked: String, failed: Map<String, String>): String? {
    val why = failed[picked] ?: return null
    val name = com.joeysretro.joey64.GpuRules.Driver.byId(picked)?.shown ?: return null
    return when (why) {
        com.joeysretro.joey64.GpuRules.PRDP -> "$name can't run parallel-RDP on this GPU, so Joey64 used Auto's pick."
        com.joeysretro.joey64.GpuRules.CPU -> "$name needs a newer CPU than this device has, so Joey64 used Auto's pick."
        com.joeysretro.joey64.GpuRules.OS -> "$name needs Android ${com.joeysretro.joey64.GpuRules.androidName(com.joeysretro.joey64.GpuRules.Driver.byId(picked)?.minSdk ?: 0)} or newer, so Joey64 used Auto's pick."
        else -> "$name didn't load on this GPU the last time it was picked, so Joey64 used Auto's pick."
    }
}

/** The rows inside N64 video filters: a dot on its row when the game has any of them (code audit 2026-11-07 note). */
private val FILTER_KEYS = VideoKey.LOOK_KEYS + listOf(VideoKey.Deinterlace, VideoKey.Supersample, VideoKey.NativeTexLod, VideoKey.NativeTexRect)

/** N64 video filters (mockup 6): the Look preset, then each filter; upscale-only rows are dim at Native (1x). */
@Composable
private fun FiltersPopup(v: VideoSettings, startRow: String, own: (VideoKey) -> Boolean, onDismiss: () -> Unit, onLook: () -> Unit,
                         onChoice: (VideoKey, String) -> Unit, onToggle: (VideoKey) -> Unit) {
    var row by remember { mutableStateOf(startRow) }
    val native = v.int(VideoKey.Resolution) == 1
    val look = lookLabel(v)
    @Composable
    fun toggle(id: String, label: String, k: VideoKey) {
        val dim = native && k in VideoKey.UPSCALE_ONLY
        JoeyRow(label, Modifier.initialFocus(startRow == id),
            value = if (v[k] == VideoSettings.AUTO) (if (v.filterOn(k)) "On" else "Off") else VideoChoices.label(k, v[k]), enabled = !dim, sideways = true, dot = own(k),
            onFocused = { if (it) row = id }) { if (k == VideoKey.Supersample) onChoice(k, id) else onToggle(k) }
    }
    JoeyDialog(onDismiss = onDismiss, width = 680.dp, hints = listOf(Hint("A", "Change"), Hint("B", "Back"))) {
        Column {
            PopupTitle("N64 video filters")
            TwoColumns(Modifier.weight(1f, fill = false), gap = 18.dp, left = {
                JoeyRow("Look", Modifier.initialFocus(startRow == "look"), value = look, sideways = true, dot = VideoKey.LOOK_KEYS.any(own), onFocused = { if (it) row = "look" }) { onLook() }
                toggle("aa", "Edge smoothing (VI AA)", VideoKey.ViAa)
                toggle("bil", "Soft scaling (VI bilinear)", VideoKey.ViBilinear)
                toggle("dith", "Dither smoothing", VideoKey.DitherFilter)
                toggle("div", "Divot filter", VideoKey.Divot)
            }) {
                toggle("gd", "Gamma dither", VideoKey.GammaDither)
                toggle("di", "Interlaced games", VideoKey.Deinterlace)
                toggle("ss", "Supersampling", VideoKey.Supersample)
                toggle("lod", "Native texture detail", VideoKey.NativeTexLod)
                toggle("tr", "Native 2D (TEX_RECT)", VideoKey.NativeTexRect)
            }
            Spacer(Modifier.height(6.dp))
            val upscaleNote = if (native) " Only with Resolution 2x or more." else ""
            when (row) {
                "look" -> DescriptionLine("Look", if (native) "At Native, Auto keeps the N64's own edge smoothing and soft scaling: without them edges are jagged at this size."
                    else "Auto is Sharp at 2x and up, Original at Native, where edge smoothing hides jagged edges. Original is the N64's own soft "
                    + "picture. Sharp turns off edge smoothing and soft scaling; Sharper, dither smoothing too.")
                "aa" -> DescriptionLine("Edge smoothing", "The N64's anti-aliasing on the edges of 3D shapes.")
                "bil" -> DescriptionLine("Soft scaling", "The N64's smooth scaling of the picture to the TV. Off is sharper.")
                "dith" -> DescriptionLine("Dither smoothing", "Blurs away the dither pattern games use for colour. Off shows the grain.")
                "div" -> DescriptionLine("Divot filter", "Cleans up stray dark pixels on edges.")
                "gd" -> DescriptionLine("Gamma dither", "The N64's noise that hides colour banding.")
                "di" -> DescriptionLine("Interlaced games", "How games that draw half the lines each frame are shown.")
                "ss" -> DescriptionLine("Supersampling", "Draws higher, then scales down: smoother edges.$upscaleNote")
                "lod" -> DescriptionLine("Native texture detail", "Picks texture detail as at native size, as some effects expect.$upscaleNote")
                else -> DescriptionLine("Native 2D", "Draws 2D parts at native size, so they line up as on the N64.$upscaleNote")
            }
        }
    }
}

@Composable
private fun LookPopup(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 470.dp) {
        Column {
            PopupTitle("Look", if (current == "custom") "Custom now: picking one sets the rows." else null)
            for (ch in VideoChoices.look) {
                val on = ch.value == current
                JoeyRow(ch.label, Modifier.initialFocus(on || (current == "custom" && ch == VideoChoices.look.first())), detail = ch.detail,
                    trailing = if (on) { _ -> PickerTick() } else null) { onPick(ch.value) }
            }
        }
    }
}

/** drvLand for the Add a driver… row (not a driver value). */
private const val DRV_ADD_ROW = "+add"
