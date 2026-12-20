package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.GameCrop
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore

/*
 * Crop edges (approved mockup 2026-11-09, scratchpad build_crop.py): Settings › Video's popup with the two pictures,
 * and in game the live panel down the right. The amount is lines of the N64's 240 off every edge (Exact: 1% of the
 * picture); How (approved zoom mockup 2026-12-11, issue 25) adds Zoom, the picture made bigger with only what runs off
 * the screen cut. The present passes cut it (display_opts.h cutOf, zoomCut), so it works on both renderers, paused too.
 */

@Composable
private fun cropHints() = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("◀▶", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close)))

/** The trim row's line under the popup. */
private val TRIM_TEXT = R.string.crop_trim to R.string.crop_trim_help

/**
 * Trim the game's border (2026-11-12, on by default): A or ◀ ▶
 * turns it on and off. The core reports the black outside the part of the screen a game draws in (display_opts.h cutOf).
 */
@Composable
private fun TrimRow(on: Boolean, short: Boolean, focusFirst: Boolean, onFocus: () -> Unit, onSet: (Boolean) -> Unit) {
    JoeyRow(stringResource(R.string.crop_trim), Modifier.initialFocus(focusFirst).onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.keyCode != KeyEvent.KEYCODE_DPAD_LEFT && k.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return@onPreviewKeyEvent false
        if (k.action == KeyEvent.ACTION_DOWN) onSet(!on)
        true
    }, detail = if (short) null else stringResource(R.string.crop_trim_detail), value = stringResource(if (on) R.string.common_on else R.string.common_off),
        sideways = true, onFocused = { if (it) onFocus() }) { onSet(!on) }
    PopupDivider()
}


/** What has the popup's focus: the trim row, a How row, a crop amount, a zoom size (null on their Exact rows). */
private sealed interface CropFocus {
    object Trim : CropFocus
    data class How(val zoom: Boolean) : CropFocus
    data class Amount(val value: String?) : CropFocus
    data class Size(val percent: Int?) : CropFocus
}

/** The line under the popup for what has the focus. */
private fun cropText(words: com.joeysretro.joey64.launcher.text.Words, f: CropFocus): Pair<String, String> = when (f) {
    CropFocus.Trim -> words.get(TRIM_TEXT.first) to words.get(TRIM_TEXT.second)
    is CropFocus.How -> if (f.zoom) words.get(R.string.crop_how_zoom) to words.get(R.string.crop_how_zoom_help)
        else words.get(R.string.crop_how_crop) to words.get(R.string.crop_how_crop_help)
    is CropFocus.Amount -> when (val v = f.value) {
        null -> words.get(R.string.crop_exact) to words.get(R.string.crop_exact_help)
        "0" -> words.get(R.string.common_off) to words.get(R.string.crop_off_help)
        else -> {
            // An Exact amount has no named choice: it reads as Exact (code audit 4, D-H1: `first` crashed).
            val label = VideoChoices.crop.firstOrNull { it.value == v }?.label(words) ?: words.get(R.string.crop_exact)
            label to when (v) {
                "4" -> words.get(R.string.crop_4_help)
                "8" -> words.get(R.string.crop_8_help)
                else -> if (v.endsWith("%")) words.get(R.string.crop_pct_help, GameCrop.percentOf(v))
                    else words.get(R.string.crop_n_help, v.toIntOrNull() ?: 0)
            }
        }
    }
    is CropFocus.Size -> when (val n = f.percent) {
        null -> words.get(R.string.crop_exact) to words.get(R.string.zoom_exact_help)
        100 -> words.get(R.string.common_off) to words.get(R.string.zoom_off_help)
        else -> (VideoChoices.zoom.firstOrNull { it.value == n.toString() }?.label(words) ?: words.get(R.string.crop_exact)) to
            words.get(if (n < 100) R.string.zoom_smaller_help else R.string.zoom_n_help, n)
    }
}

/** Crop edges › How (approved zoom mockup 2026-12-11): Crop or Zoom, the one in use ticked. */
@Composable
private fun HowRows(zoom: Boolean, short: Boolean, onFocus: (Boolean) -> Unit, onPick: (Boolean) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.crop_how))
    for (ch in VideoChoices.cropHow) {
        val z = ch.value == "zoom"
        JoeyRow(ch.label(words), detail = if (short) null else ch.detail(words),
            trailing = if (z == zoom) { _ -> PickerTick() } else null, onFocused = { if (it) onFocus(z) }) { onPick(z) }
    }
    com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.crop_how_much))
}

/** A row whose ◀ ▶ steps through [steps] from [current]; A does nothing more (the value is set as it moves). */
@Composable
private fun ExactRow(label: String, detail: String?, value: String, focusFirst: Boolean, ticked: Boolean, steps: List<Int>, current: Int,
                     onFocus: () -> Unit, onPick: (Int) -> Unit) {
    // The row's own count: presses (a held ◀ ▶ repeats) can come faster than the saved value comes back.
    val at = remember(current) { intArrayOf(current) }
    JoeyRow(label, Modifier.initialFocus(focusFirst).onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        val step = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        if (step == 0) return@onPreviewKeyEvent false
        if (k.action == KeyEvent.ACTION_DOWN) {
            val now = at[0]
            val i = (steps.indexOf(now).takeIf { it >= 0 } ?: steps.indexOfFirst { it >= now }.coerceAtLeast(0)) + step
            at[0] = steps[i.coerceIn(0, steps.lastIndex)]
            onPick(at[0])
        }
        true
    }, detail = detail, value = "◀ $value ▶", sideways = true,
        trailing = if (ticked) { _ -> PickerTick() } else null, onFocused = { if (it) onFocus() })
}

/**
 * Crop's amounts: Off, Thin, Normal, Wide, Widest (lines of 240; the tick on the one in use), then Exact: ◀ ▶ steps
 * it 1% of the picture from 0 to 15% ("8%"). [current]: the value in use ("8", "8%"). [short]: the in-game panel's form.
 */
@Composable
private fun CropRows(current: String, short: Boolean, focusFirst: Boolean, onFocus: (String?) -> Unit, onPick: (String) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val exact = VideoChoices.crop.none { it.value == current }
    for (ch in VideoChoices.crop) {
        val on = ch.value == current
        JoeyRow(ch.label(words), Modifier.initialFocus(focusFirst && on),
            detail = if (short) (if (ch.value == "0") null else stringResource(R.string.crop_pct, GameCrop.percentOf(ch.value))) else ch.detail(words),
            trailing = if (on) { _ -> PickerTick() } else null, onFocused = { if (it) onFocus(ch.value) }) { onPick(ch.value) }
    }
    val pct = GameCrop.percentOf(current)
    ExactRow(stringResource(R.string.crop_exact), if (short) null else stringResource(R.string.crop_exact_detail), "$pct%",
        focusFirst && exact, exact, VideoChoices.CROP_STEPS, pct, onFocus = { onFocus(null) }) { onPick("$it%") }
}

/** Zoom's sizes: Smaller (85%), Off (100%), A little (110%), More (120%), then Exact, 70-150% in 1% steps. */
@Composable
private fun ZoomRows(current: Int, short: Boolean, focusFirst: Boolean, onFocus: (Int?) -> Unit, onPick: (Int) -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val exact = VideoChoices.zoom.none { it.value == current.toString() }
    for (ch in VideoChoices.zoom) {
        val n = ch.value.toInt()
        val on = n == current
        JoeyRow(ch.label(words), Modifier.initialFocus(focusFirst && on), detail = if (short) ch.detail(words) else ch.detail(words),
            trailing = if (on) { _ -> PickerTick() } else null, onFocused = { if (it) onFocus(n) }) { onPick(n) }
    }
    ExactRow(stringResource(R.string.crop_exact), if (short) null else stringResource(R.string.zoom_exact_detail), "$current%",
        focusFirst && exact, exact, VideoChoices.ZOOM_STEPS, current, onFocus = { onFocus(null) }) { onPick(it) }
}

/**
 * Banjo-Kazooie's border in the crop stock picture (assets/previews/crop.png): left, top, right, bottom in ten
 * thousandths, as the core reports it for that spot (Odin 2 Portal 2026-11-12: VI H 140..725, V 61..488).
 */
private val STOCK_CROP_TRIM = intArrayOf(625, 541, 468, 583)

/**
 * The border the previews take off with Trim the game's border on, as fractions (left, top, right, bottom): over the
 * paused game what the core reports, else the stock picture's; with the trim off, none (as `Display::cutOf`).
 */
private fun trimFractions(on: Boolean): FloatArray {
    if (!on) return FloatArray(4)
    val t = if (com.joeysretro.joey64.MainActivity.gameRunning) try { com.joeysretro.joey64.NativeBridge.viTrim() } catch (e: Throwable) { null }
        else if (com.joeysretro.joey64.BuildConfig.PLAY) null else STOCK_CROP_TRIM // Play: the drawn scene has no border
    if (t == null || t.size < 4) return FloatArray(4)
    val f = FloatArray(4) { t[it] / 10000f }
    return if (f[0] + f[2] >= 0.5f || f[1] + f[3] >= 0.5f) FloatArray(4) else f
}


/**
 * What a preview keeps of the picture (left, top, right, bottom as fractions of the whole) with the border [trim]
 * takes off, then Crop's [tenths] of a line on every edge, or [zoom] percent on a screen of shape [screen] (width over
 * height): as display_opts.h cutOf / zoomCut do it for a 4:3 picture. Below 100 nothing more is cut (the picture is
 * shown smaller instead, [CropPreviews]' shrink).
 */
internal fun previewKept(trim: FloatArray, tenths: Int, zoom: Int, screen: Float): FloatArray {
    val kw = 1f - trim[0] - trim[2]; val kh = 1f - trim[1] - trim[3]
    var sx = 0f; var sy = 0f
    if (zoom > 100) {
        val ratio = 4f / 3f * kw / kh
        var fw = screen; var fh = 1f // the screen as screen x 1
        if (fh * ratio <= fw) fw = fh * ratio else fh = fw / ratio
        val z = zoom / 100f; val zw = fw * z; val zh = fh * z
        sx = if (zw > screen) (zw - screen) / zw / 2 else 0f
        sy = if (zh > 1f) (zh - 1f) / zh / 2 else 0f
    } else if (zoom == 100 && tenths > 0) { sx = tenths / 2400f; sy = sx }
    return floatArrayOf(trim[0] + kw * sx, trim[1] + kh * sy, trim[2] + kw * sx, trim[3] + kh * sy)
}

/**
 * On top what the game draws, a dashed box round what stays ([kept], fractions); below what's on this screen (shape
 * [screen], width over height): the kept part at its own shape, fitted and centred, [shrink] of that size (Zoom below 100).
 */
@Composable
private fun CropPreviews(img: ImageBitmap?, kept: FloatArray, screen: Float, width: Dp, modifier: Modifier = Modifier, shrink: Float = 1f) {
    val c = JoeyTheme.colors
    val shape = RoundedCornerShape(6.dp)
    @Composable
    fun label(text: String) = Text(text, style = JoeyTheme.type.small, color = c.text,
        modifier = Modifier.padding(6.dp).background(c.surface, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(width).aspectRatio(4f / 3f).clip(shape).background(c.page)) {
            if (img != null) Image(img, contentDescription = stringResource(R.string.crop_preview_game_desc), contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            if (kept.any { it > 0f }) Canvas(Modifier.fillMaxSize()) {
                val w = 2.dp.toPx()
                drawRect(c.gold, topLeft = Offset(size.width * kept[0], size.height * kept[1]),
                    size = Size(size.width * (1f - kept[0] - kept[2]), size.height * (1f - kept[1] - kept[3])),
                    style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            }
            Box(Modifier.align(Alignment.BottomStart)) { label(stringResource(R.string.crop_preview_game)) }
        }
        Box(Modifier.width(width).aspectRatio(screen.coerceIn(0.5f, 3f)).clip(shape).background(Color.Black)) {
            if (img != null) Canvas(Modifier.fillMaxSize()) {
                val l = Math.round(img.width * kept[0]); val t = Math.round(img.height * kept[1])
                val kw = img.width - l - Math.round(img.width * kept[2]); val kh = img.height - t - Math.round(img.height * kept[3])
                if (kw > 0 && kh > 0) {
                    // The kept part at its own shape: 4:3 times its share of the width over its share of the height.
                    val ratio = 4f / 3f * (kw.toFloat() / img.width) / (kh.toFloat() / img.height)
                    var dh = size.height; var dw = dh * ratio
                    if (dw > size.width) { dw = size.width; dh = dw / ratio }
                    dw *= shrink; dh *= shrink
                    drawImage(img, srcOffset = IntOffset(l, t), srcSize = IntSize(kw, kh),
                        dstOffset = IntOffset(((size.width - dw) / 2).toInt(), ((size.height - dh) / 2).toInt()),
                        dstSize = IntSize(dw.toInt(), dh.toInt()))
                }
            }
            Box(Modifier.align(Alignment.BottomStart)) { label(stringResource(R.string.crop_preview_screen)) }
        }
    }
}

/** This window's shape, width over height (the screen the game is shown on). */
@Composable
private fun screenShape(): Float {
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    return if (conf.screenHeightDp > 0) conf.screenWidthDp.toFloat() / conf.screenHeightDp else 16f / 9f
}

/**
 * Settings › Video's Crop edges popup (mockup screen 2; How and Zoom, approved zoom mockup 2026-12-11): the choices,
 * the two pictures following the focus. [value]: the crop amount in use ("8", "8%"); [zoomOn] / [zoom]: How and Zoom's size.
 */
@Composable
internal fun CropPopup(value: String, zoomOn: Boolean, zoom: Int, who: String, trim: Boolean, onTrim: (Boolean) -> Unit,
                       onHow: (Boolean) -> Unit, onZoom: (Int) -> Unit, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val source by producePictureSource(context, "crop")
    val img = remember(source) { source?.bitmap() }
    var focus by remember { mutableStateOf<CropFocus>(if (zoomOn) CropFocus.Size(zoom) else CropFocus.Amount(value)) }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val screen = screenShape()
    // The pictures show the focused choice: a How row its way at today's amount, Exact rows the amount in use.
    val (showZoom, showTenths, showSize) = when (val f = focus) {
        is CropFocus.How -> Triple(f.zoom, GameCrop.tenthsOf(value), zoom)
        is CropFocus.Amount -> Triple(false, GameCrop.tenthsOf(f.value ?: value), zoom)
        is CropFocus.Size -> Triple(true, GameCrop.tenthsOf(value), f.percent ?: zoom)
        CropFocus.Trim -> Triple(zoomOn, GameCrop.tenthsOf(value), zoom)
    }
    JoeyDialog(onDismiss = onDismiss, hints = cropHints(), width = 640.dp) {
        Column {
            PopupTitle(stringResource(R.string.video_row_crop), com.joeysretro.joey64.launcher.components.gameName(who))
            // What's left of the card, so the description line shows on a short screen too (as Shader's popup).
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    TrimRow(trim, short = false, focusFirst = false, onFocus = { focus = CropFocus.Trim }, onSet = onTrim)
                    HowRows(zoomOn, short = false, onFocus = { focus = CropFocus.How(it) }, onPick = onHow)
                    if (zoomOn) ZoomRows(zoom, short = false, focusFirst = true, onFocus = { focus = CropFocus.Size(it) }, onPick = onZoom)
                    else CropRows(value, short = false, focusFirst = true, onFocus = { focus = CropFocus.Amount(it) }, onPick = onPick)
                }
                val cut = remember(trim, source) { trimFractions(trim) }
                val kept = previewKept(cut, if (showZoom) 0 else showTenths, if (showZoom) showSize else 100, screen)
                CropPreviews(img, kept, screen, 190.dp, Modifier.padding(start = 12.dp, end = 8.dp),
                    shrink = if (showZoom && showSize < 100) showSize / 100f else 1f)
            }
            Spacer(Modifier.height(6.dp))
            val (t, text) = cropText(words, focus)
            DescriptionLine(t, text)
        }
    }
}

/** Focus returns to the saved picture. Selecting an amount always overrides the
 * game's default, even when both the automatic edges and Off show as "0". */
internal fun panelPreview(code: String?, settings: VideoSettings, key: VideoKey, value: String,
                          selected: Boolean): VideoSettings {
    if (!selected && key == VideoKey.Crop && value == GameCrop.value(code, settings)) return settings
    return VideoSettings.resolve(settings.values, mapOf(key to value))
}

/**
 * In game (mockup screen 3; How and Zoom added 2026-12-11): Game settings › Video › Crop edges as a panel down the right
 * over the paused game, which shows the focused choice at once; A keeps it (◀ ▶ on Exact keeps each step). This game /
 * All games at the top. Leaving puts back what was kept.
 */
@Composable
internal fun CropPanel(saveName: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { VideoStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var allGames by remember { mutableStateOf(false) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version) { store.game(saveName) ?: emptyMap() }
    val v = if (allGames) VideoSettings.resolve(all, null) else VideoSettings.resolve(all, own)
    // This game's default (GameCrop: Ocarina of Time) while neither All games nor the game sets Crop edges.
    val gameCode by androidx.compose.runtime.produceState<String?>(null, saveName) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GameCrop.codeFor(context, saveName) }
    }
    val code = if (allGames) null else gameCode
    val current = GameCrop.value(code, v)
    val zoomOn = GameCrop.zoomed(v)
    val zoom = GameCrop.zoomOf(v)
    // The game code arrives asynchronously. Replay the focused settings when it
    // arrives without discarding a choice made while the lookup was running.
    var lastPreview by remember(saveName, allGames) { mutableStateOf<VideoSettings?>(null) }
    fun show(preview: VideoSettings) {
        lastPreview = preview
        try {
            GameCrop.send(code, preview)
            com.joeysretro.joey64.NativeBridge.showAgain()
        } catch (e: LinkageError) {}
    }
    fun showKept() = show(v)
    val trim = v.on(VideoKey.Trim)
    fun showTrim(on: Boolean) {
        try { com.joeysretro.joey64.NativeBridge.setTrim(on); com.joeysretro.joey64.NativeBridge.showAgain() } catch (e: LinkageError) {}
    }
    fun save(change: Map<VideoKey, String>) {
        if (allGames) store.saveAll(store.all() + change) else store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) + change)
        version++
    }
    fun preview(key: VideoKey, value: String, selected: Boolean = false) {
        if (selected) save(mapOf(key to value))
        show(panelPreview(code, v, key, value, selected))
    }
    fun saveTrim(on: Boolean) { save(mapOf(VideoKey.Trim to if (on) "on" else "off")); showTrim(on) }
    // What the game plays with: its own amount, or All games'. Declared before the panel's effect,
    // which Compose disposes first, so the picture is full size again when this one shows it.
    DisposableEffect(Unit) { onDispose {
        val kept = store.forGame(saveName)
        showTrim(kept.on(VideoKey.Trim))
        try { GameCrop.send(gameCode, kept); com.joeysretro.joey64.NativeBridge.showAgain() } catch (e: LinkageError) {}
    } }
    // The whole picture in the space left of the panel while it's up (2026-11-12), so every
    // edge the crop takes off shows; full size again when it closes.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val window = (context as? android.app.Activity)?.window?.decorView
    DisposableEffect(window) {
        val wide = window?.width ?: 0
        val panelPx = with(density) { 300.dp.toPx() }
        if (wide > 0) try { com.joeysretro.joey64.NativeBridge.setPanelRight((panelPx * 1000 / wide).toInt().coerceIn(0, 800)) } catch (e: LinkageError) {}
        onDispose { try { com.joeysretro.joey64.NativeBridge.setPanelRight(0) } catch (e: LinkageError) {} }
    }
    androidx.compose.runtime.LaunchedEffect(window, code, allGames) {
        showTrim(trim)
        show(lastPreview ?: v)
    }
    JoeyDialog(onDismiss = onDone, sidePanel = true, width = 300.dp, hints = cropHints()) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.video_row_crop), stringResource(R.string.crop_panel_where))
            Row(Modifier.padding(horizontal = 8.dp).padding(bottom = 4.dp)) {
                com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.crop_this_game), null, on = !allGames) { allGames = false }
                Spacer(Modifier.width(6.dp))
                com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.crop_global), null, on = allGames) { allGames = true }
            }
            TrimRow(trim, short = true, focusFirst = false, onFocus = { showKept() }, onSet = { saveTrim(it) })
            HowRows(zoomOn, short = true,
                onFocus = { z -> preview(VideoKey.CropHow, if (z) "zoom" else "crop") },
                onPick = { z -> preview(VideoKey.CropHow, if (z) "zoom" else "crop", selected = true) })
            if (zoomOn) ZoomRows(zoom, short = true, focusFirst = true,
                onFocus = { preview(VideoKey.Zoom, (it ?: zoom).toString()) },
                onPick = { preview(VideoKey.Zoom, it.toString(), selected = true) })
            else CropRows(current, short = true, focusFirst = true,
                onFocus = { preview(VideoKey.Crop, it ?: current) },
                onPick = { preview(VideoKey.Crop, it, selected = true) })
        }
    }
}
