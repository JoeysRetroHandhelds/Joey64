package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.LookPreview
import com.joeysretro.joey64.video.Picture
import com.joeysretro.joey64.video.PictureImages
import com.joeysretro.joey64.video.PictureStore
import com.joeysretro.joey64.video.ShaderDef
import com.joeysretro.joey64.video.ShaderPreset
import com.joeysretro.joey64.video.ShaderSetup
import com.joeysretro.joey64.video.Shaders
import com.joeysretro.joey64.video.Slang
import com.joeysretro.joey64.video.SlangStore
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Settings › Video's Picture popups (mockup 2026-11-08, scratchpad build_picture2.py): Shader
 * (a list and a live preview), Adjust, Advanced (stack and scale), Save as preset and the presets'
 * Rename / Delete, Sides of the picture, Place the game, Overlay; and the in-game Picture panel
 * (2026-11-05 layout) over the paused game. The preview is [LookPreview], the host's own sums.
 */
internal class PictureCtx(
    /** The settings for the chip's target (All games, or the game over All games). */
    val v: VideoSettings,
    /** The game in the chip, null on All games. */
    val target: String?,
    /** What Auto gives on this screen at this resolution. */
    val autoSharp: Boolean,
    val widescreenOn: Boolean,
    val store: PictureStore,
    val presets: List<ShaderPreset>,
    val set: (Map<VideoKey, String>) -> Unit,
    /** A preset was saved, renamed or deleted. */
    val presetsChanged: () -> Unit,
) {
    val setup: ShaderSetup get() = Picture.setup(v, { n -> presets.firstOrNull { it.name.equals(n, ignoreCase = true) } }, autoSharp)
    fun set(k: VideoKey, value: String) = set(mapOf(k to value))
}

/** The chip's target for a popup's subtitle: the game's name, or Global. */
@Composable
internal fun PictureCtx.whoName(): String = target?.let { com.joeysretro.joey64.launcher.components.gameName(it) }
    ?: com.joeysretro.joey64.launcher.components.gameName(stringResource(R.string.picture_global))

internal sealed class PicPage {
    data object Shader : PicPage()
    data class Adjust(val id: String) : PicPage()
    data object Advanced : PicPage()
    /** Pick a shader for stack place [index] (-1: add one). */
    data class StackPick(val index: Int) : PicPage()
    data object Scale : PicPage()
    data object ShaderResolution : PicPage()
    data class Save(val setup: ShaderSetup, val name: String) : PicPage()
    data class Replace(val setup: ShaderSetup, val name: String) : PicPage()
    data class PresetOptions(val name: String) : PicPage()
    data class Rename(val name: String) : PicPage()
    data class Delete(val name: String) : PicPage()
    data object Sides : PicPage()
    /** Sides › RetroArch overlay: the overlays list (RaOverlayPopups.kt). */
    data object RaOverlays : PicPage()
    /** Place the game; [ra] a RetroArch overlay's files, read before it opens (rememberPlaceOpener). */
    data class Place(val ra: RaPlace?) : PicPage()
    data object Overlay : PicPage()
    /** Your own RetroArch preset: the presets list (SlangPopups.kt). */
    data object Slang : PicPage()
    data class SlangAdjust(val value: String) : PicPage()
}

/** The Shader list's entries, in the order. */
private sealed class ShEntry(val key: String) {
    data object Auto : ShEntry("auto")
    data object None : ShEntry("none")
    data class BuiltIn(val def: ShaderDef) : ShEntry(def.id)
    data class Preset(val p: ShaderPreset) : ShEntry(Picture.PRESET + p.name)
    data object Own : ShEntry("own")
    data object Advanced : ShEntry("advanced")
}

/** The page for [page]; [onPage] null closes the popups. */
@Composable
internal fun PicturePopups(page: PicPage, ctx: PictureCtx, onPage: (PicPage?) -> Unit) {
    val context = LocalContext.current
    // The RetroArch previews' own GL context goes with the popups.
    DisposableEffect(Unit) { onDispose { slangPreviewClose() } }
    // The row each list (Shader, Sides, Advanced) was left from for a page over it: coming back lands there, not on
    // the current choice (found on the Odin 3 Portal 2026-11-11: Place the game's Done focused RetroArch overlay).
    val rows = remember { HashMap<PicPage, String>() }
    val slangAt = remember { SlangAt() }
    when (page) {
        PicPage.Shader -> ShaderPopup(ctx, rows, onPage)
        PicPage.Slang -> SlangPopup(ctx, slangAt, onPage)
        is PicPage.SlangAdjust -> SlangAdjustPopup(ctx, page.value) { onPage(PicPage.Slang) }
        is PicPage.Adjust -> Shaders.of(page.id)?.let { AdjustPopup(it, ctx) { onPage(PicPage.Shader) } } ?: onPage(PicPage.Shader)
        PicPage.Advanced -> AdvancedShaderPopup(ctx, rows, onPage)
        is PicPage.StackPick -> StackPickPopup(ctx, page.index) { onPage(PicPage.Advanced) }
        PicPage.Scale -> ScalePopup(ctx) { onPage(PicPage.Advanced) }
        PicPage.ShaderResolution -> ShaderResolutionPopup(ctx) { onPage(PicPage.Advanced) }
        is PicPage.Save -> SavePresetPopup(page.setup, page.name, { onPage(PicPage.Shader) }) { n ->
            if (ctx.presets.any { it.name.equals(n, ignoreCase = true) }) onPage(PicPage.Replace(page.setup, n))
            else { ctx.store.save(ShaderPreset(n, page.setup)); ctx.presetsChanged(); onPage(PicPage.Shader) }
        }
        is PicPage.Replace -> ResetTabPopup(stringResource(R.string.picture_replace_title, page.name),
            stringResource(R.string.picture_replace_note, page.name, page.setup.label(rememberWords())),
            stringResource(R.string.picture_keep_it), stringResource(R.string.picture_replace), { onPage(PicPage.Save(page.setup, page.name)) }) {
            ctx.store.save(ShaderPreset(page.name, page.setup)); ctx.presetsChanged(); onPage(PicPage.Shader)
        }
        is PicPage.PresetOptions -> ChoicePopup(page.name, null, listOf(Choice(stringResource(R.string.picture_rename), null, false), Choice(stringResource(R.string.picture_delete), null, false)),
            { onPage(PicPage.Shader) }) { i -> onPage(if (i == 0) PicPage.Rename(page.name) else PicPage.Delete(page.name)) }
        is PicPage.Rename -> NameEntryPopup(stringResource(R.string.picture_rename_title, page.name), page.name, null,
            taken = { n -> ctx.presets.any { it.name != page.name && it.name.equals(n, ignoreCase = true) } },
            onDismiss = { onPage(PicPage.Shader) }) { n ->
            ctx.store.rename(page.name, n, VideoStore(context)); ctx.presetsChanged(); rows[PicPage.Shader] = Picture.PRESET + n; onPage(PicPage.Shader)
        }
        is PicPage.Delete -> ResetTabPopup(stringResource(R.string.picture_delete_title, page.name), stringResource(R.string.picture_delete_note),
            stringResource(R.string.picture_keep_it), stringResource(R.string.picture_delete),
            { onPage(PicPage.Shader) }) { ctx.store.delete(page.name, VideoStore(context)); ctx.presetsChanged(); onPage(PicPage.Shader) }
        PicPage.Sides -> SidesPopup(ctx, rows, onPage)
        PicPage.RaOverlays -> RaOverlayPopup(ctx, onPage)
        is PicPage.Place -> PlacePopup(ctx, page.ra) { onPage(PicPage.Sides) }
        PicPage.Overlay -> OverlayPopup(ctx) { onPage(null) }
    }
}

// ---- the preview ----

/**
 * A window's own stock picture (assets/previews/<name>.png): a game we captured ourselves, a different game in each
 * window (2026-11-12).
 * crop Banjo-Kazooie (its border shows), shader Ocarina of Time, adjust Majora's Mask, sides Mario Kart 64, place
 * Donkey Kong 64, overlay Paper Mario, retroarch Super Mario 64, slang Pokemon Snap, slangadjust Perfect Dark,
 * colour Yoshi's Story, touch Super Smash Bros. Null when it can't be read, and always in the Google Play build, which
 * shows no games (2026-12-07; the pictures are in src/previews, packed in the GitHub builds only).
 */
internal fun stockPicture(context: Context, name: String): Bitmap? = if (com.joeysretro.joey64.BuildConfig.PLAY) null else try {
    context.assets.open("previews/$name.png").use { BitmapFactory.decodeStream(it) }
} catch (e: Exception) { com.joeysretro.joey64.JLog.e("Joey64Video", "stock picture $name: $e"); null }

/**
 * At the N64's size (320 x 240): in game, the frame being played (Thor 2026-11-08: the newest screenshot
 * there was another game's); else the window's [stock] picture ([stockPicture]), or the drawn one.
 */
@Composable
internal fun producePictureSource(context: Context, stock: String) = produceState<LookPreview.Img?>(null) {
    value = withContext(Dispatchers.IO) {
        val img = (if (com.joeysretro.joey64.MainActivity.gameRunning) try {
            com.joeysretro.joey64.NativeBridge.captureFrame(1000)?.let { cap ->
                val (w, h) = com.joeysretro.joey64.states.FramePicture.size(cap) ?: return@let null
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(cap, 8, cap.size - 8))
                Bitmap.createScaledBitmap(bmp, 320, 240, true)
            }
        } catch (e: Exception) { null } else null)
        ?: stockPicture(context, stock)?.let { if (it.width == 320 && it.height == 240) it else Bitmap.createScaledBitmap(it, 320, 240, true) }
        if (img == null) LookPreview.builtIn() else {
            val px = IntArray(320 * 240); img.getPixels(px, 0, 320, 0, 0, 320, 240); LookPreview.Img(px, 320, 240)
        }
    }
}

internal fun LookPreview.Img.bitmap(): ImageBitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()

private fun Bitmap.img(): LookPreview.Img { val p = IntArray(width * height); getPixels(p, 0, width, 0, 0, width, height); return LookPreview.Img(p, width, height) }

/** A picked image from images/ (or a full path) for the preview, small. */
private fun previewImage(store: PictureStore, name: String, w: Int): LookPreview.Img? {
    val f = if (name.startsWith("/")) File(name) else File(store.imagesDir, name)
    if (!f.isFile) return null
    // Decoded premultiplied: scaling draws through a Canvas, which refuses a non-premultiplied bitmap (a PNG with
    // see-through parts crashed the launcher, Thor 2026-11-08); getPixels gives the colours back unpremultiplied.
    return BitmapFactory.decodeFile(f.path)?.let { b -> Bitmap.createScaledBitmap(b, w, (w.toLong() * b.height / b.width).toInt().coerceAtLeast(1), true).img() }
}

/** What a preview draws: the setup, colour-blind help, sides and overlay; [ra] a RetroArch overlay's value (sides 4). */
internal data class PreviewSpec(val setup: ShaderSetup, val colourBlind: Int = 0, val sides: Int = 0, val sidesImage: String? = null,
                                val overlay: String? = null, val opacity: Int = 0, val wide: Boolean = false, val ra: String? = null,
                                val browsing: Boolean = false, val browseOverlay: Boolean = false)

/**
 * A RetroArch overlay for a [w] x [h] preview: its copied image (copied in first when it isn't yet) and where the game goes
 * (its Place the game, else the hole found in the image, else the middle).
 */
private fun raPreview(context: Context, pictures: PictureStore, value: String, w: Int, h: Int,
                      browsing: Boolean): Pair<LookPreview.Img?, Triple<Int, Int, Int>?>? {
    val store = com.joeysretro.joey64.video.RaOverlayStore(context)
    fun draw(img: File, durable: Boolean): Pair<LookPreview.Img?, Triple<Int, Int, Int>?> {
        val place = store.place(value) ?: store.holeOf(img, durable)?.let { (hole, iw, ih) ->
            hole?.let { com.joeysretro.joey64.video.RaOverlay.placeIn(it, iw, ih, w, h) }
        }
        return previewImage(pictures, img.path, w) to place
    }
    if (browsing) return store.preview(value, ::draw)
    if (store.ensure(value) != null) return null
    return draw(store.imageFile(value, false) ?: return null, true)
}

/** Sides › RetroArch overlay's overlay for Place the game: the one picked, or with Match each game the game in the chip's. */
internal fun raPlaceValue(context: Context, ctx: PictureCtx): String? {
    if (ctx.v[VideoKey.Sides] != "retroarch") return null
    val sel = ctx.v[VideoKey.SidesRa]
    return when {
        com.joeysretro.joey64.video.RaOverlay.isOverlay(sel) -> sel
        com.joeysretro.joey64.video.RaOverlay.isMatch(sel) && ctx.target != null ->
            com.joeysretro.joey64.video.RaOverlayStore(context).matchFor(listOf(ctx.target))
        else -> null
    }
}

/** A RetroArch overlay's part of Place the game: its copied image, the place saved with it, the hole found in the image and the image's size. */
internal class RaPlace(val value: String, val image: File?, val saved: Triple<Int, Int, Int>?,
                       val hole: Triple<com.joeysretro.joey64.video.RaOverlay.Hole?, Int, Int>?)

/** Reads [RaPlace] for [value]. Blocking: the first time, the image is decoded and searched for its hole. */
private fun raPlaceOf(context: Context, value: String): RaPlace {
    val store = com.joeysretro.joey64.video.RaOverlayStore(context)
    val img = store.imageFile(value, false)
    return RaPlace(value, img, store.place(value), img?.let { store.holeOf(it) })
}

/**
 * [raPlaceValue] without reading on the main thread: Match each game reads the overlays' index (code audit 3, p4 L5).
 * A picked overlay is there at once, a match a moment later.
 */
@Composable
private fun rememberRaPlaceValue(ctx: PictureCtx): String? {
    val context = LocalContext.current
    val sel = if (ctx.v[VideoKey.Sides] == "retroarch") ctx.v[VideoKey.SidesRa] else ""
    val picked = sel.takeIf { com.joeysretro.joey64.video.RaOverlay.isOverlay(it) }
    val latest by rememberUpdatedState(ctx)
    return produceState(picked, sel, ctx.target) {
        val c = latest
        value = picked ?: if (sel.isEmpty()) null else withContext(Dispatchers.IO) { raPlaceValue(context, c) }
    }.value
}

/**
 * Opens Place the game. For a RetroArch overlay ([raValue]) its files are read first, off the main thread: the copied
 * image, the place saved with it and the hole in its PNG, decoded and searched the first time (code audit 3, p4 L5).
 */
@Composable
private fun rememberPlaceOpener(raValue: String?, open: (PicPage) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val value by rememberUpdatedState(raValue)
    val go by rememberUpdatedState(open)
    var opening by remember { mutableStateOf(false) }
    return {
        val ra = value
        if (ra == null) go(PicPage.Place(null))
        else if (!opening) {
            opening = true
            scope.launch {
                val place = try {
                    withContext(Dispatchers.IO) { raPlaceOf(context, ra) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.joeysretro.joey64.JLog.e("Joey64Video", "overlay $ra: $e"); RaPlace(ra, null, null, null)
                } finally { opening = false }
                go(PicPage.Place(place))
            }
        }
    }
}

/** The live preview: 4:3 (or 16:9 with the picture in its middle for the sides), drawn by [LookPreview] off the main thread. */
@Composable
internal fun PicturePreview(spec: PreviewSpec, store: PictureStore, label: String?, width: Dp, modifier: Modifier = Modifier,
                            /** The window's stock picture ([stockPicture]). */
                            stock: String,
                            /** A RetroArch preset (spec.setup.slang) that librashader couldn't load: it, the message. */
                            onSlangError: ((String, String) -> Unit)? = null, onSlangLoaded: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val source by producePictureSource(context, stock)
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(source, spec) {
        var src = source ?: return@LaunchedEffect
        var setup = spec.setup
        val slang = setup.slang
        if (slang != null) {
            // Moving through the list doesn't build every preset passed.
            kotlinx.coroutines.delay(350)
            val (img, err) = withContext(Dispatchers.IO) { slangPreview(context, words, slang, setup, src, spec.browsing) }
            if (img != null) { src = img; onSlangLoaded?.invoke(slang) } else if (err != null) onSlangError?.invoke(slang, err)
            setup = ShaderSetup(emptyList())
        }
        shown = withContext(Dispatchers.Default) {
            // 480 lines, so 240 scanlines come out even.
            val h = 480
            val w = if (spec.wide) 854 else 640
            var rw = 640; var rh = h
            var rx = (w - rw) / 2; var ry = 0
            val ra = if (spec.sides == 4) spec.ra?.let { withContext(Dispatchers.IO) { raPreview(context, store, it, w, h, spec.browseOverlay) } } else null
            ra?.second?.let { (x, y, pw) -> rw = (w * pw / 1000).coerceAtLeast(8); rh = rw * 3 / 4; rx = w * x / 1000; ry = h * y / 1000 }
            val sidesImg = when (spec.sides) {
                2 -> PictureImages.frame(context, w, h).img()
                3 -> spec.sidesImage?.let { previewImage(store, it, w) }
                4 -> ra?.first
                else -> null
            }
            val ov = spec.overlay?.let { previewImage(store, it, w) }
            LookPreview.render(src, setup, w, h, rx, ry, rw, rh, if (spec.sides == 4 && sidesImg == null) 0 else spec.sides, sidesImg,
                spec.colourBlind, ov, spec.opacity).bitmap()
        }
    }
    val shape = RoundedCornerShape(6.dp)
    // At most 40% of the window's width: a 300 dp preview on a narrow portrait screen left the list beside it a quarter of
    // the popup, its names cut off ("Pick a fol...", "Your own RetroArc..."; 2026-12-07, Fold 8 cover screen).
    val shownW = minOf(width, (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp * 0.4f).dp)
    Box(modifier.width(shownW).aspectRatio(if (spec.wide) 16f / 9f else 4f / 3f).clip(shape).background(JoeyTheme.colors.page)) {
        shown?.let { Image(it, contentDescription = stringResource(R.string.picture_preview), contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
        if (label != null) Text(label, style = JoeyTheme.type.small, color = JoeyTheme.colors.text,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(JoeyTheme.colors.surface, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
    }
}

/** Imported presets use the selected scale within the 640 x 480 preview. */
private fun slangPreview(context: Context, words: com.joeysretro.joey64.launcher.text.Words, value: String, setup: ShaderSetup, src: LookPreview.Img, browsing: Boolean): Pair<LookPreview.Img?, String?> {
    val store = SlangStore(context)
    if (!slangAvailable()) return null to words.get(R.string.picture_no_librashader)
    val scale = when (setup.scale) { "game" -> 1; "3" -> 3; else -> 2 }
    fun draw(file: File) = renderSlang(file, words, setup.slangParams, src, 320 * scale, 240 * scale)
    if (browsing) return store.preview(value, ::draw) { null to it }
    store.ensure(value)?.let { return null to it }
    return draw(store.localFile(value))
}

private fun renderSlang(file: File, words: com.joeysretro.joey64.launcher.text.Words, params: Map<String, Float>,
                        src: LookPreview.Img, width: Int, height: Int): Pair<LookPreview.Img?, String?> {
    val names = params.keys.toTypedArray()
    val values = FloatArray(names.size) { params.getValue(names[it]) }
    val err = arrayOfNulls<String>(1)
    val out = try {
        com.joeysretro.joey64.NativeBridge.slangPreview(file.path, names, values, src.px, src.w, src.h, width, height, err)
    } catch (e: LinkageError) { null }
    return if (out != null) LookPreview.Img(out, width, height) to null else null to (err[0] ?: words.get(R.string.picture_librashader_failed))
}

/** Whether this build has librashader (its .so is built separately); false when the host lib isn't there either. */
internal fun slangAvailable(): Boolean = try { com.joeysretro.joey64.NativeBridge.slangAvailable() } catch (e: LinkageError) { false }

private fun slangPreviewClose() { try { com.joeysretro.joey64.NativeBridge.slangPreviewClose() } catch (e: LinkageError) {} }

// ---- Shader (screens 2 and 6) ----

private fun entries(ctx: PictureCtx): List<ShEntry> = buildList {
    add(ShEntry.Auto); add(ShEntry.None)
    for (d in Shaders.BUILT_IN) add(ShEntry.BuiltIn(d))
    for (p in ctx.presets) add(ShEntry.Preset(p))
    add(ShEntry.Own); add(ShEntry.Advanced)
}

/** What the entry draws, for its preview and Save as preset. */
private fun setupOf(e: ShEntry, ctx: PictureCtx): ShaderSetup = when (e) {
    ShEntry.Auto -> Picture.setup(VideoSettings(ctx.v.values + (VideoKey.Shader to "auto")), { null }, ctx.autoSharp)
    ShEntry.None -> ShaderSetup(emptyList(), Picture.paramsOf(ctx.v[VideoKey.ShaderParams]), ctx.v[VideoKey.ShaderScale])
    is ShEntry.BuiltIn -> ShaderSetup(listOf(e.def.id), Picture.paramsOf(ctx.v[VideoKey.ShaderParams]), ctx.v[VideoKey.ShaderScale])
    is ShEntry.Preset -> e.p.setup
    ShEntry.Own -> if (Slang.isSlang(ctx.v[VideoKey.Shader])) ctx.setup else ShaderSetup(emptyList())
    ShEntry.Advanced -> ctx.setup
}

@Composable
private fun entryLabel(e: ShEntry, v: VideoSettings? = null): String = when (e) {
    ShEntry.Auto -> stringResource(R.string.picture_auto)
    ShEntry.None -> stringResource(R.string.picture_none)
    is ShEntry.BuiltIn -> stringResource(e.def.label)
    is ShEntry.Preset -> e.p.name
    ShEntry.Own -> v?.get(VideoKey.Shader)?.takeIf { Slang.isSlang(it) }?.let { stringResource(R.string.picture_your_own_named, Slang.name(it)) }
        ?: stringResource(R.string.picture_your_own_preset)
    ShEntry.Advanced -> stringResource(R.string.picture_advanced)
}

@Composable
private fun entryText(e: ShEntry, ctx: PictureCtx): String = when (e) {
    ShEntry.Auto -> stringResource(R.string.picture_auto_text, Picture.autoLabel(rememberWords(), ctx.autoSharp))
    ShEntry.None -> stringResource(R.string.picture_none_text)
    is ShEntry.BuiltIn -> stringResource(e.def.detail)
    is ShEntry.Preset -> stringResource(R.string.picture_preset_text, e.p.setup.label(rememberWords()))
    ShEntry.Own -> ctx.v[VideoKey.Shader].takeIf { Slang.isSlang(it) }?.let { v ->
        val from = Slang.folder(v.removePrefix(Slang.PREFIX).substringAfter('/', "")).ifEmpty { null }
        if (from != null) stringResource(R.string.picture_own_text_from, from) else stringResource(R.string.picture_own_text)
    } ?: if (slangAvailable()) stringResource(R.string.picture_own_pick_text)
        else stringResource(R.string.picture_own_no_librashader_text)
    ShEntry.Advanced -> stringResource(R.string.picture_advanced_text)
}

private fun isOn(e: ShEntry, v: VideoSettings): Boolean {
    val value = v[VideoKey.Shader]
    return when (e) {
        ShEntry.Auto -> value == "auto"
        ShEntry.None -> value == "none"
        is ShEntry.BuiltIn -> value == e.def.id
        is ShEntry.Preset -> value.equals(Picture.PRESET + e.p.name, ignoreCase = true)
        ShEntry.Own -> Slang.isSlang(value)
        ShEntry.Advanced -> !Slang.isSlang(value) && Picture.stackOf(value).size > 1
    }
}

/** Picks [e] for the row (A). */
private fun pick(e: ShEntry, ctx: PictureCtx, onPage: (PicPage?) -> Unit) {
    when (e) {
        ShEntry.Own -> if (slangAvailable()) onPage(PicPage.Slang)
        ShEntry.Advanced -> onPage(PicPage.Advanced)
        else -> ctx.set(VideoKey.Shader, e.key)
    }
}

@Composable
private fun ShaderPopup(ctx: PictureCtx, rows: MutableMap<PicPage, String>, onPage: (PicPage?) -> Unit) {
    val pWords = rememberWords()
    val list = entries(ctx)
    // Back from a page over it (Adjust, Save as preset, a preset's options, Advanced): the row you left from.
    val back = remember { rows[PicPage.Shader]?.takeIf { k -> list.any { it.key == k } } }
    var focused by remember { mutableStateOf<ShEntry>(list.firstOrNull { it.key == back } ?: list.firstOrNull { isOn(it, ctx.v) } ?: ShEntry.Auto) }
    val f = focused
    val ownOn = Slang.isSlang(ctx.v[VideoKey.Shader])
    val adjustable = (f is ShEntry.BuiltIn && f.def.params.isNotEmpty()) || (f == ShEntry.Own && ownOn)
    val savable = f != ShEntry.Own || ownOn
    val hPick = stringResource(R.string.hint_pick)
    val hAdjust = stringResource(R.string.hint_adjust)
    val hSave = stringResource(R.string.hint_save_as_preset)
    val hOptions = stringResource(R.string.hint_options)
    val hClose = stringResource(R.string.hint_close)
    val hints = buildList {
        add(Hint("A", hPick))
        if (adjustable) add(Hint("X", hAdjust))
        if (savable) add(Hint("Y", hSave))
        if (f is ShEntry.Preset) add(Hint("Start", hOptions))
        add(Hint("B", hClose))
    }
    JoeyDialog(onDismiss = { onPage(null) }, hints = hints, width = 720.dp,
        onOptions = { (focused as? ShEntry.Preset)?.let { onPage(PicPage.PresetOptions(it.p.name)) } },
        onPadButton = { code ->
            val e = focused
            when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> if (e is ShEntry.BuiltIn && e.def.params.isNotEmpty()) onPage(PicPage.Adjust(e.def.id))
                    else if (e == ShEntry.Own && ownOn) onPage(PicPage.SlangAdjust(ctx.v[VideoKey.Shader]))
                KeyEvent.KEYCODE_BUTTON_Y -> if (e != ShEntry.Own || ownOn) {
                    val s = setupOf(e, ctx)
                    onPage(PicPage.Save(s, if (e is ShEntry.Preset) e.p.name else s.label(pWords)))
                }
            }
        }) {
        Column {
            PopupTitle(stringResource(R.string.video_row_shader), ctx.whoName())
            // What's left of the card, so the description line shows on a short screen too (it was cut off on the Thor).
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    for (e in list) {
                        if (e is ShEntry.Preset && e == list.first { it is ShEntry.Preset }) SectionLabel(stringResource(R.string.picture_your_presets))
                        if (e == ShEntry.Own) PopupDivider()
                        val on = isOn(e, ctx.v)
                        JoeyRow(entryLabel(e, ctx.v), Modifier.initialFocus(if (back != null) e.key == back else on || (e == ShEntry.Auto && list.none { isOn(it, ctx.v) })),
                            detail = when (e) {
                                ShEntry.Auto -> Picture.autoLabel(rememberWords(), ctx.autoSharp)
                                is ShEntry.Preset -> stringResource(R.string.picture_preset_detail, e.p.setup.label(rememberWords()))
                                ShEntry.Own -> if (on) stringResource(R.string.picture_retroarch_preset) else null
                                else -> null
                            },
                            value = when (e) { ShEntry.Own -> if (on) null else "›"; ShEntry.Advanced -> stringResource(R.string.picture_stack_scale); else -> null },
                            enabled = e != ShEntry.Own || slangAvailable(), sideways = true,
                            set = on && e != ShEntry.Advanced,
                            onFocused = { if (it) { focused = e; rows[PicPage.Shader] = e.key } }) { pick(e, ctx, onPage) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                PicturePreview(PreviewSpec(setupOf(f, ctx)), ctx.store, if (f == ShEntry.Own && !ownOn) null else setupOf(f, ctx).label(rememberWords()), 300.dp,
                    Modifier.padding(top = 4.dp), stock = "shader")
            }
            Spacer(Modifier.height(6.dp))
            DescriptionLine(entryLabel(f, ctx.v), entryText(f, ctx))
        }
    }
}

// ---- Adjust (screen 3) ----

private fun setParam(ctx: PictureCtx, id: String, k: Int, value: Int) {
    val m = Picture.paramsOf(ctx.v[VideoKey.ShaderParams]).toMutableMap()
    val cur = ShaderSetup(listOf(id), m).paramsOf(id).toMutableList()
    cur[k] = value
    m[id] = cur
    ctx.set(VideoKey.ShaderParams, Picture.paramsString(m))
}

@Composable
private fun AdjustPopup(def: ShaderDef, ctx: PictureCtx, onDone: () -> Unit) {
    var row by remember { mutableIntStateOf(0) }
    // The setting whose few choices are open, or null.
    var names by remember { mutableStateOf<Int?>(null) }
    val params = Picture.paramsOf(ctx.v[VideoKey.ShaderParams])
    val setup = ShaderSetup(listOf(def.id), params, ctx.v[VideoKey.ShaderScale])
    val values = setup.paramsOf(def.id)
    // Y the focused value, Start all of them (review sheet L5; X reset all).
    JoeyDialog(onDismiss = onDone, width = 720.dp,
        hints = listOf(Hint(if (def.params.getOrNull(row)?.names != null) "A" else "◀▶", stringResource(R.string.hint_change)), Hint("Y", stringResource(R.string.hint_reset_to_default)),
            Hint("Start", stringResource(R.string.hint_reset_all)), Hint("B", stringResource(R.string.hint_close))),
        onOptions = { ctx.set(VideoKey.ShaderParams, Picture.paramsString(params - def.id)) },
        onPadButton = { code ->
            if (code == KeyEvent.KEYCODE_BUTTON_Y) def.params.getOrNull(row)?.let { setParam(ctx, def.id, row, it.default) }
        }) {
        Column {
            PopupTitle(stringResource(def.label), stringResource(R.string.picture_adjust_sub, ctx.whoName()))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    for ((k, p) in def.params.withIndex()) {
                        val n = values[k]
                        if (p.names != null) JoeyRow(stringResource(p.label), Modifier.initialFocus(k == 0), value = p.label(rememberWords(), n) + "  ›", sideways = true,
                            onFocused = { if (it) row = k }) { names = k }
                        else StepRow(stringResource(p.label), p.label(rememberWords(), n), p.range, n, focused = row == k, first = k == 0, onFocused = { if (it) row = k }) {
                            setParam(ctx, def.id, k, it)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                PicturePreview(PreviewSpec(setup), ctx.store, stringResource(def.label), 300.dp, Modifier.padding(top = 4.dp), stock = "adjust")
            }
            Spacer(Modifier.height(6.dp))
            def.params.getOrNull(row)?.let { DescriptionLine(stringResource(it.label), paramText(def, row)) }
        }
        names?.let { k ->
            val p = def.params[k]
            ChoiceList(stringResource(p.label), p.range.map { Triple(p.label(rememberWords(), it), null, it == values[k]) }, { names = null }) { setParam(ctx, def.id, k, it); names = null }
        }
    }
}

@Composable
private fun paramText(def: ShaderDef, k: Int): String = stringResource(def.params[k].help)

// ---- Advanced (screen 4) ----

/** Sets the stack (and the scale), keeping a preset's own settings when it was a preset. */
private fun setStack(ctx: PictureCtx, stack: List<String>, scale: String? = null) {
    val value = ctx.v[VideoKey.Shader]
    val changes = HashMap<VideoKey, String>()
    if (value.startsWith(Picture.PRESET)) {
        val s = ctx.setup
        changes[VideoKey.ShaderParams] = Picture.paramsString(Picture.paramsOf(ctx.v[VideoKey.ShaderParams]) + s.params)
        changes[VideoKey.ShaderScale] = s.scale
    }
    changes[VideoKey.Shader] = if (stack.isEmpty()) "none" else stack.joinToString("+")
    if (scale != null) changes[VideoKey.ShaderScale] = scale
    ctx.set(changes)
}

@Composable
private fun AdvancedShaderPopup(ctx: PictureCtx, rows: MutableMap<PicPage, String>, onPage: (PicPage?) -> Unit) {
    val setup = ctx.setup
    if (setup.slang != null) {
        AdvancedSlangPopup(ctx, rows, onPage)
        return
    }
    val stack = setup.stack
    // Back from a stack row's list, Add a shader or Shader scale: the row you left from (after Add, the shader added).
    // Fixed as the popup opens: the popup's first-item fallback moves [row] before a marked row can land.
    val landRow = remember {
        rows[PicPage.Advanced]?.toIntOrNull()?.let { r ->
            when { r == 99 -> 99; r < stack.size -> r; stack.size < Shaders.MAX_STACK -> stack.size; else -> stack.size - 1 }
        } ?: 0
    }
    var row by remember { mutableIntStateOf(landRow) }
    androidx.compose.runtime.SideEffect { rows[PicPage.Advanced] = row.toString() }
    JoeyDialog(onDismiss = { rows.remove(PicPage.Advanced); onPage(PicPage.Shader) }, width = 520.dp,
        hints = if (row < stack.size) listOf(Hint("A", stringResource(R.string.hint_change)), Hint("X", stringResource(R.string.hint_remove)),
                Hint("Y", stringResource(R.string.hint_move_up)), Hint("B", stringResource(R.string.hint_close)))
            else listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close))),
        onPadButton = { code ->
            if (row < stack.size) when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> { setStack(ctx, stack.filterIndexed { i, _ -> i != row }); row = row.coerceAtMost(stack.size - 2).coerceAtLeast(0) }
                KeyEvent.KEYCODE_BUTTON_Y -> if (row > 0) {
                    val m = stack.toMutableList(); val t = m[row]; m[row] = m[row - 1]; m[row - 1] = t
                    setStack(ctx, m); row--
                }
            }
        }) {
        Column {
            PopupTitle(stringResource(R.string.picture_advanced_title), ctx.whoName())
            SectionLabel(stringResource(R.string.picture_stack_order))
            for ((i, id) in stack.withIndex()) {
                JoeyRow(stringResource(R.string.picture_stack_row, i + 1, Shaders.of(id)?.let { stringResource(it.label) } ?: id), Modifier.initialFocus(i == landRow), value = "›", sideways = true,
                    onFocused = { if (it) row = i }) { onPage(PicPage.StackPick(i)) }
            }
            if (stack.size < Shaders.MAX_STACK)
                JoeyRow(stringResource(R.string.picture_add_shader), Modifier.initialFocus(landRow == stack.size), detail = stringResource(R.string.picture_up_to_four), value = "+", sideways = true,
                    onFocused = { if (it) row = stack.size }) { onPage(PicPage.StackPick(-1)) }
            PopupDivider()
            ShaderScaleRow(setup.scale, landRow == 99, { row = 99 }) { onPage(PicPage.Scale) }
            Spacer(Modifier.height(6.dp))
            when {
                row < stack.size -> DescriptionLine(Shaders.of(stack[row])?.let { stringResource(it.label) } ?: "", stringResource(R.string.picture_stack_row_text))
                row == 99 -> DescriptionLine(stringResource(R.string.picture_shader_scale), stringResource(R.string.picture_shader_scale_text))
                else -> DescriptionLine(stringResource(R.string.picture_add_shader), stringResource(R.string.picture_add_shader_text))
            }
        }
    }
}

@Composable
private fun ShaderScaleRow(scale: String, first: Boolean, onFocus: () -> Unit, onScale: () -> Unit) {
    JoeyRow(stringResource(R.string.picture_shader_scale), Modifier.initialFocus(first), detail = stringResource(R.string.picture_shader_scale_detail),
        value = Picture.SCALES.firstOrNull { it.value == scale }?.label(rememberWords()) ?: stringResource(R.string.picture_auto),
        sideways = true, onFocused = { if (it) onFocus() }, onClick = onScale)
}

/** A RetroArch preset supplies its own stack. Shader scale controls the output viewport. */
@Composable
private fun AdvancedSlangPopup(ctx: PictureCtx, rows: MutableMap<PicPage, String>, onPage: (PicPage?) -> Unit) {
    val inputFirst = remember { rows[PicPage.Advanced] == "input" }
    var row by remember { mutableIntStateOf(if (inputFirst) 2 else 1) }
    JoeyDialog(onDismiss = { rows.remove(PicPage.Advanced); onPage(PicPage.Shader) }, width = 520.dp, hints = listOf(Hint("A", stringResource(R.string.hint_change)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(stringResource(R.string.picture_advanced_title), ctx.whoName())
            SectionLabel(stringResource(R.string.picture_stack_order))
            JoeyRow(stringResource(R.string.picture_stack_row, 1, Slang.name(ctx.setup.slang ?: "")), detail = stringResource(R.string.picture_off_with_preset), enabled = false,
                onFocused = { if (it) row = 0 })
            PopupDivider()
            ShaderScaleRow(ctx.setup.scale, !inputFirst, { row = 1 }) {
                rows.remove(PicPage.Advanced)
                onPage(PicPage.Scale)
            }
            ShaderResolutionRow(ctx, inputFirst, { row = 2 }) {
                rows[PicPage.Advanced] = "input"
                onPage(PicPage.ShaderResolution)
            }
            Spacer(Modifier.height(6.dp))
            if (row == 0) DescriptionLine(stringResource(R.string.picture_stack), stringResource(R.string.picture_stack_slang_text))
            else if (row == 2) DescriptionLine(stringResource(R.string.shader_resolution), stringResource(R.string.shader_resolution_detail))
            else DescriptionLine(stringResource(R.string.picture_shader_scale), stringResource(R.string.picture_shader_scale_text))
        }
    }
}

@Composable
private fun ShaderResolutionRow(ctx: PictureCtx, first: Boolean, onFocus: () -> Unit, onPick: () -> Unit) {
    val current = ctx.v[VideoKey.ShaderResolution]
    val choice = VideoChoices.shaderResolution.firstOrNull { it.value == current } ?: VideoChoices.shaderResolution.first()
    JoeyRow(stringResource(R.string.shader_resolution), Modifier.initialFocus(first),
        detailLead = choice.label(rememberWords()), detail = stringResource(R.string.shader_resolution_next), value = "›",
        sideways = true, onFocused = { if (it) onFocus() }, onClick = onPick)
}

@Composable
private fun ShaderResolutionPopup(ctx: PictureCtx, onDone: () -> Unit) {
    val choices = VideoChoices.shaderResolution
    val current = choices.firstOrNull { it.value == ctx.v[VideoKey.ShaderResolution] } ?: choices.first()
    val words = rememberWords()
    ChoicePopup(stringResource(R.string.shader_resolution), stringResource(R.string.shader_resolution_detail),
        choices.map { Choice(it.label(words), it.detail(words), it == current) }, onDone) { i ->
        ctx.set(VideoKey.ShaderResolution, choices[i].value)
        onDone()
    }
}

@Composable
private fun StackPickPopup(ctx: PictureCtx, index: Int, onDone: () -> Unit) {
    val stack = ctx.setup.stack
    val cur = stack.getOrNull(index)
    ChoicePopup(if (index < 0) stringResource(R.string.picture_add_shader) else stringResource(R.string.picture_shader_n, index + 1), null,
        Shaders.BUILT_IN.map { Choice(stringResource(it.label), null, it.id == cur) }, onDone) { i ->
        val id = Shaders.BUILT_IN[i].id
        setStack(ctx, if (index < 0) stack + id else stack.mapIndexed { j, s -> if (j == index) id else s })
        onDone()
    }
}

@Composable
private fun ScalePopup(ctx: PictureCtx, onDone: () -> Unit) {
    val cur = ctx.setup.scale
    val words = rememberWords()
    ChoicePopup(stringResource(R.string.picture_shader_scale), stringResource(R.string.picture_shader_scale_detail), Picture.SCALES.map { Choice(it.label(words), it.detail(words), it.value == cur) }, onDone) { i ->
        val scale = Picture.SCALES[i].value
        if (ctx.setup.slang != null) ctx.set(VideoKey.ShaderScale, scale)
        else setStack(ctx, ctx.setup.stack, scale)
        onDone()
    }
}

// ---- Save as preset (screen 7) ----

@Composable
private fun SavePresetPopup(setup: ShaderSetup, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    fun save() { val n = name.trim(); if (n.isNotEmpty()) onSave(n) }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_type)), Hint("Start", stringResource(R.string.hint_save)), Hint("B", stringResource(R.string.hint_cancel))), width = 500.dp,
        atTop = true, onOptions = ::save) {
        Column {
            PopupTitle(stringResource(R.string.picture_save_title), stringResource(R.string.picture_save_sub, setup.label(rememberWords())))
            ControllerTextField(name, { name = it }, stringResource(R.string.picture_name), Modifier.initialFocus().padding(horizontal = 4.dp), startTyping = true, onSubmit = ::save, name = true, doneWord = R.string.hint_save)
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 2.dp)) {
                JoeyButton(stringResource(R.string.picture_save), primary = true, onClick = ::save)
                JoeyButton(stringResource(R.string.picture_cancel), primary = false, onClick = onDismiss)
            }
        }
    }
}

// ---- Sides of the picture (screen 8) ----

@Composable
private fun rememberImagePicker(ctx: PictureCtx, onPicked: (String) -> Unit) = run {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val store = ctx.store
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        // The copy reads the whole pick: off the main thread (code audit 3, M20).
        if (uri != null) scope.launch { withContext(Dispatchers.IO) { PictureImages.copyIn(context, uri, store) }?.let { picked(it) } }
    }
}

private fun sidesMode(value: String) = when (value) { "blur" -> 1; "frame" -> 2; "image" -> 3; "retroarch" -> 4; else -> 0 }

@Composable
private fun SidesPopup(ctx: PictureCtx, rows: MutableMap<PicPage, String>, onPage: (PicPage?) -> Unit) {
    val v = ctx.v
    val image = v[VideoKey.SidesImage].ifEmpty { null }
    val picker = rememberImagePicker(ctx) { name ->
        ctx.set(mapOf(VideoKey.Sides to "image", VideoKey.SidesImage to name, VideoKey.SidesPlace to ""))
    }
    val context = LocalContext.current
    val raSel = if (v[VideoKey.Sides] == "retroarch") v[VideoKey.SidesRa] else ""
    val raPlace = rememberRaPlaceValue(ctx)
    val openPlace = rememberPlaceOpener(raPlace) { onPage(it) }
    val canPlace = (v[VideoKey.Sides] == "image" && image != null) || raPlace != null
    // Back from Place the game or the overlays list: the row you left from, not the current choice. Read as the popup
    // opens (the popup's first-item fallback would move it); Place the game only once it can open (an overlay found
    // for Match each game is read after the first frame).
    val left = remember { rows[PicPage.Sides] }
    val back = left?.takeIf { it != "place" || canPlace }
    var focused by remember { mutableStateOf(back ?: v[VideoKey.Sides]) }
    JoeyDialog(onDismiss = { onPage(null) }, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close))), width = 760.dp) {
        Column {
            PopupTitle(stringResource(R.string.video_row_sides), if (Picture.sidesHidden(v, ctx.widescreenOn)) stringResource(R.string.picture_sides_none_here, ctx.whoName()) else ctx.whoName())
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    for (ch in Picture.SIDES) {
                        val on = v[VideoKey.Sides] == ch.value && (ch.value != "image" || image != null) && (ch.value != "retroarch" || raSel.isNotEmpty())
                        JoeyRow(ch.label(rememberWords()), Modifier.initialFocus(if (back != null) back == ch.value else v[VideoKey.Sides] == ch.value),
                            detail = when {
                                ch.value == "image" && image != null -> image
                                ch.value == "retroarch" && raSel.isNotEmpty() -> Picture.raName(rememberWords(), raSel)
                                else -> ch.detail(rememberWords())
                            },
                            value = if (ch.value == "image" || ch.value == "retroarch") "›" else null, sideways = true,
                            set = on, onFocused = { if (it) { focused = ch.value; rows[PicPage.Sides] = ch.value } }) {
                            when (ch.value) {
                                "image" -> picker.launch(arrayOf("image/png"))
                                "retroarch" -> onPage(PicPage.RaOverlays)
                                else -> ctx.set(VideoKey.Sides, ch.value)
                            }
                        }
                    }
                    PopupDivider()
                    JoeyRow(stringResource(R.string.picture_place), Modifier.initialFocus(back == "place"), detail = stringResource(R.string.picture_place_detail), value = "›",
                        enabled = canPlace, sideways = true, onFocused = { if (it) { focused = "place"; rows[PicPage.Sides] = "place" } }) { if (canPlace) openPlace() }
                }
                Spacer(Modifier.width(12.dp))
                val raShown = if (focused == "retroarch" || (focused == "place" && v[VideoKey.Sides] == "retroarch")) raPlace else null
                val mode = if (raShown != null) 4 else if (focused == "place") 3 else if (focused == "retroarch") 0 else sidesMode(focused)
                PicturePreview(PreviewSpec(ctx.setup, sides = mode, sidesImage = image, wide = true, ra = raShown), ctx.store,
                    raShown?.let { com.joeysretro.joey64.video.RaOverlay.name(it) }, 320.dp, Modifier.padding(top = 4.dp), stock = "sides")
            }
            Spacer(Modifier.height(6.dp))
            when (focused) {
                "none" -> DescriptionLine(stringResource(R.string.picture_none), stringResource(R.string.picture_sides_none_text))
                "blur" -> DescriptionLine(stringResource(R.string.picture_sides_blur), stringResource(R.string.picture_sides_blur_text))
                "frame" -> DescriptionLine(stringResource(R.string.picture_sides_frame), stringResource(R.string.picture_sides_frame_text))
                "image" -> DescriptionLine(stringResource(R.string.picture_your_own_image), stringResource(R.string.picture_sides_image_text))
                "retroarch" -> DescriptionLine(stringResource(R.string.picture_sides_retroarch), stringResource(R.string.picture_sides_retroarch_text))
                else -> DescriptionLine(stringResource(R.string.picture_place), if (v[VideoKey.Sides] == "retroarch" && ctx.target == null && com.joeysretro.joey64.video.RaOverlay.isMatch(v[VideoKey.SidesRa]))
                    stringResource(R.string.picture_place_match_text)
                    else stringResource(R.string.picture_place_text))
            }
        }
    }
}

// ---- Place the game (screen 9) ----

@Composable
private fun PlacePopup(ctx: PictureCtx, ra: RaPlace?, onDone: () -> Unit) {
    val context = LocalContext.current
    // A RetroArch overlay: its image, drawn over the game as in game, and where it was found to go; saved with the overlay.
    // Its files were read before the page opened (rememberPlaceOpener).
    val raValue = ra?.value
    val raStore = remember { com.joeysretro.joey64.video.RaOverlayStore(context) }
    val raImage = ra?.image
    val image = ctx.v[VideoKey.SidesImage]
    val bg by produceState<ImageBitmap?>(null, image) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile((raImage ?: File(ctx.store.imagesDir, image)).path)?.asImageBitmap() }
    }
    val source by producePictureSource(context, "place")
    val game = remember(source) { source?.bitmap() }
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1920, 1080)) }
    val start = if (ra != null) ra.saved else Picture.place(ctx.v)
    /** Where the hole found in the overlay's image puts the game at this size; null when none was found. */
    fun found(): Triple<Int, Int, Int>? = ra?.hole?.let { (hole, iw, ih) ->
        hole?.let { com.joeysretro.joey64.video.RaOverlay.placeIn(it, iw, ih, size.width.coerceAtLeast(1), size.height.coerceAtLeast(1)) } }
    // Centred and as tall as the screen until moved.
    fun centredW() = (1000L * size.height * 4 / 3 / size.width.coerceAtLeast(1)).toInt().coerceIn(100, 1000)
    var x by remember { mutableIntStateOf(start?.first ?: -1) }
    var y by remember { mutableIntStateOf(start?.second ?: 0) }
    var w by remember { mutableIntStateOf(start?.third ?: -1) }
    // Until the game is moved, the place follows the area's size (the system bars can still be leaving when it's
    // first measured, Thor 2026-11-08: the found place came out 5% too high).
    var moved by remember { mutableStateOf(start != null) }
    // The area has the screen's own shape, so a place saved here is where the game shows in game (the hint row
    // takes the bottom; drawn at 1920x1005, the bezel was cut differently from the 1920x1080 game screen).
    val screenShape = remember {
        val dm = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") context.getSystemService(android.view.WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
        dm.widthPixels.toFloat() / dm.heightPixels.coerceAtLeast(1)
    }
    fun hOf(wt: Int) = (wt.toLong() * size.width * 3 / 4 / size.height.coerceAtLeast(1)).toInt()
    fun centre() {
        found()?.let { (fx, fy, fw) -> x = fx; y = fy; w = fw; return }
        if (w < 0) w = centredW(); x = (1000 - w) / 2; y = ((1000 - hOf(w)) / 2).coerceAtLeast(0)
    }
    fun save() {
        if (raValue != null) { raStore.setPlace(raValue, Triple(x, y, w)); ctx.set(emptyMap()) }
        else ctx.set(VideoKey.SidesPlace, Picture.placeString(x, y, w))
    }
    val focus = remember { FocusRequester() }
    /** The game [nw] wide, about its centre (L/R, a pinch). */
    fun sizeTo(nw: Int) { moved = true; val c = x + w / 2; val m = y + hOf(w) / 2; w = nw.coerceIn(100, 1000); x = c - w / 2; y = m - hOf(w) / 2 }
    /** Half the game may leave the area, no more (as the D-pad). */
    fun keepOn() { x = x.coerceIn(-w / 2, 1000 - w / 2); y = y.coerceIn(-hOf(w) / 2, 1000 - hOf(w) / 2) }
    val xAction = if (raValue != null) stringResource(R.string.picture_use_found) else stringResource(R.string.picture_centre)
    fun doX() { if (raValue != null) { moved = false; centre(); raStore.setPlace(raValue, null); ctx.set(emptyMap()) } else { centre(); save() } }
    JoeyDialog(onDismiss = onDone, fullScreen = true,
        hints = listOf(Hint("D-pad", stringResource(R.string.hint_move)), Hint("L/R", stringResource(R.string.hint_size)), Hint("X", xAction), Hint("B", stringResource(R.string.hint_done))),
        onPadButton = { code ->
            when (code) {
                KeyEvent.KEYCODE_BUTTON_L1 -> { sizeTo(w - 10); save() }
                KeyEvent.KEYCODE_BUTTON_R1 -> { sizeTo(w + 10); save() }
                KeyEvent.KEYCODE_BUTTON_X -> doX()
            }
        }) {
        Box(Modifier.fillMaxSize().background(JoeyTheme.colors.page), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(screenShape)
            .onSizeChanged { size = it; if (w < 0 || !moved) centre() }
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                val n = e.nativeKeyEvent
                if (n.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent n.keyCode in DPAD
                when (n.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> x -= 5
                    KeyEvent.KEYCODE_DPAD_RIGHT -> x += 5
                    KeyEvent.KEYCODE_DPAD_UP -> y -= 5
                    KeyEvent.KEYCODE_DPAD_DOWN -> y += 5
                    else -> return@onPreviewKeyEvent false
                }
                moved = true
                keepOn()
                save(); true
            }
            // Touch (review sheet M32): a drag moves the game, a pinch sizes it; the corners below size it too.
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (size.width <= 0 || size.height <= 0) return@detectTransformGestures
                    if (zoom != 1f) sizeTo((w * zoom).toInt())
                    moved = true
                    x += (pan.x * 1000 / size.width).toInt(); y += (pan.y * 1000 / size.height).toInt()
                    keepOn(); save()
                }
            }) {
            if (raImage == null) bg?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            if (w > 0) {
                val d = LocalDensity.current
                val left = with(d) { (size.width * x / 1000f).toDp() }
                val top = with(d) { (size.height * y / 1000f).toDp() }
                val bw = with(d) { (size.width * w / 1000f).toDp() }
                val bh = with(d) { (size.height * hOf(w) / 1000f).toDp() }
                val gold = JoeyTheme.colors.gold
                Box(Modifier.offset(left, top).size(bw, bh)) {
                    game?.let { Image(it, contentDescription = stringResource(R.string.picture_the_game), contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize().padding(2.dp)) }
                }
                // A RetroArch overlay goes over the game, as in game.
                if (raImage != null) bg?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                Box(Modifier.offset(left, top).size(bw, bh).drawBehind {
                    drawRect(gold, style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                })
                // The corners: drag one to size the game, the opposite corner staying where it is.
                for ((cx, cy) in listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)) {
                    Box(Modifier.offset(left + bw * cx - 16.dp, top + bh * cy - 16.dp).size(32.dp)
                        .pointerInput(cx, cy) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                if (size.width <= 0) return@detectDragGestures
                                val right = x + w; val bottom = y + hOf(w)
                                val dw = (drag.x * 1000 / size.width).toInt() * (if (cx == 1) 1 else -1)
                                w = (w + dw).coerceIn(100, 1000); moved = true
                                if (cx == 0) x = right - w
                                if (cy == 0) y = bottom - hOf(w)
                                keepOn(); save()
                            }
                        }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(12.dp).background(gold, RoundedCornerShape(2.dp)))
                    }
                }
                val f = if (raValue != null) found() else null
                val label = if (raValue != null && f == Triple(x, y, w)) stringResource(R.string.picture_found_in_image, Picture.placeLabel(rememberWords(), x, y, w)) else Picture.placeLabel(rememberWords(), x, y, w)
                Text(label, style = JoeyTheme.type.note, color = gold, modifier = Modifier.offset(left, (top - 24.dp).coerceAtLeast(4.dp))
                    .background(JoeyTheme.colors.page.copy(alpha = 0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            com.joeysretro.joey64.launcher.components.PopupBackButton(Modifier.align(Alignment.TopStart).padding(12.dp))
            // Centre (or Use what was found) and Done, for touch: never a focus stop, so the D-pad still moves the game.
            Row(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                JoeyButton(xAction, primary = false, modifier = Modifier.focusProperties { canFocus = false }) { doX() }
                JoeyButton(stringResource(R.string.hint_done), primary = true, modifier = Modifier.focusProperties { canFocus = false }) { onDone() }
            }
        }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

private val DPAD = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)

// ---- Overlay (screen 10) ----

@Composable
private fun OverlayPopup(ctx: PictureCtx, onDone: () -> Unit) {
    val v = ctx.v
    val image = v[VideoKey.OverlayImage].ifEmpty { null }
    val on = v[VideoKey.Overlay] == "image" && image != null
    var row by remember { mutableStateOf(if (on) "image" else "off") }
    val picker = rememberImagePicker(ctx) { name -> ctx.set(mapOf(VideoKey.Overlay to "image", VideoKey.OverlayImage to name)) }
    val opacity = v.int(VideoKey.OverlayOpacity)
    JoeyDialog(onDismiss = onDone, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("◀▶", stringResource(R.string.hint_change)),
        Hint("B", stringResource(R.string.hint_close))), width = 720.dp) {
        Column {
            PopupTitle(stringResource(R.string.video_row_overlay), ctx.whoName())
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    JoeyRow(stringResource(R.string.common_off), Modifier.initialFocus(!on), set = !on,
                        onFocused = { if (it) row = "off" }) { ctx.set(VideoKey.Overlay, "off") }
                    JoeyRow(stringResource(R.string.picture_your_own_image), Modifier.initialFocus(on), detail = image ?: stringResource(R.string.picture_png_you_pick), value = "›", sideways = true,
                        set = on, onFocused = { if (it) row = "image" }) { picker.launch(arrayOf("image/png")) }
                    PopupDivider()
                    StepRow(stringResource(R.string.picture_opacity), stringResource(R.string.picture_percent, opacity), Picture.OPACITY_RANGE, opacity, focused = row == "opacity", first = false, enabled = on,
                        onFocused = { if (it) row = "opacity" }) { ctx.set(VideoKey.OverlayOpacity, it.toString()) }
                }
                Spacer(Modifier.width(12.dp))
                PicturePreview(PreviewSpec(ctx.setup, overlay = if (row == "off") null else image, opacity = opacity), ctx.store,
                    if (image != null && row != "off") stringResource(R.string.picture_overlay_at, image, opacity) else null, 300.dp, Modifier.padding(top = 4.dp), stock = "overlay")
            }
            Spacer(Modifier.height(6.dp))
            when (row) {
                "off" -> DescriptionLine(stringResource(R.string.common_off), stringResource(R.string.picture_overlay_off_text))
                "image" -> DescriptionLine(stringResource(R.string.picture_your_own_image), stringResource(R.string.picture_overlay_image_text))
                else -> DescriptionLine(stringResource(R.string.picture_opacity), stringResource(R.string.picture_opacity_text))
            }
        }
    }
}

// ---- In game: the Picture panel (screen 11; 2026-11-05 layout) ----

/**
 * Game settings › Video's Shader, Sides of the picture and Overlay rows in game: this panel down the right,
 * with no dim, over the paused game, which shows every pick at once ([onChanged] has the game screen draw the
 * picture again). This game / All games at the top. Adjust, Save as preset, presets' options, your own
 * images and Place the game open the same popups over it.
 */
@Composable
internal fun PicturePanel(saveName: String, row: String, onChanged: () -> Unit, onDone: () -> Unit) {
    val pWords = rememberWords()
    val context = LocalContext.current
    val store = remember { VideoStore(context) }
    val pictures = remember { PictureStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var allGames by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<PicPage?>(null) }
    // The row a popup over the panel was opened from (Adjust, Save as preset, Place the game, the overlays list...):
    // the panel comes back on it, not on the row it opened on.
    var back by remember { mutableStateOf<String?>(null) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version) { store.game(saveName) ?: emptyMap() }
    val presets = remember(version) { pictures.presets() }
    val v = if (allGames) VideoSettings.resolve(all, null) else VideoSettings.resolve(all, own)
    val res = if (allGames) all[VideoKey.Resolution] else (own[VideoKey.Resolution] ?: all[VideoKey.Resolution])
    val autoSharp = Picture.autoSharp(com.joeysretro.joey64.video.ResStep.of(res) ?: com.joeysretro.joey64.video.ResStep.NATIVE)
    val ctx = PictureCtx(v, if (allGames) null else saveName, autoSharp, false, pictures, presets,
        set = { changes ->
            // From the store: a picker's result can arrive through an older composition's ctx (code audit 3, M26).
            if (allGames) store.saveAll(store.all() + changes) else store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) + changes)
            version++; onChanged()
        },
        presetsChanged = { version++; onChanged() })
    val list = entries(ctx).filter { it != ShEntry.Advanced && (it != ShEntry.Own || slangAvailable()) }
    DisposableEffect(Unit) { onDispose { slangPreviewClose() } }
    var focused by remember { mutableStateOf<ShEntry?>(null) }
    var opFocus by remember { mutableStateOf(false) }
    val hPick = stringResource(R.string.hint_pick)
    val hAdjust = stringResource(R.string.hint_adjust)
    val hSave = stringResource(R.string.hint_save_as_preset)
    val hClose = stringResource(R.string.hint_close)
    val image = v[VideoKey.SidesImage].ifEmpty { null }
    val overlay = v[VideoKey.OverlayImage].ifEmpty { null }
    val sidesPicker = rememberImagePicker(ctx) { n -> ctx.set(mapOf(VideoKey.Sides to "image", VideoKey.SidesImage to n, VideoKey.SidesPlace to "")) }
    val overlayPicker = rememberImagePicker(ctx) { n -> ctx.set(mapOf(VideoKey.Overlay to "image", VideoKey.OverlayImage to n)) }
    val raPlace = rememberRaPlaceValue(ctx)
    val openPlace = rememberPlaceOpener(raPlace) { page = it }
    val p = page
    val canPlace = (v[VideoKey.Sides] == "image" && image != null) || raPlace != null
    // Read as the panel comes back from a popup: onFocused moves [back] on, and the panel's first-item fallback would too.
    val landOn = remember(p == null) { back }
    val backTo = landOn?.takeIf { b -> when (b) {
        "place" -> canPlace
        "scale", "input" -> ctx.setup.slang != null
        else -> !b.startsWith("sh:") || list.any { "sh:" + it.key == b }
    } }
    // The pause panel opens both preset choices directly, without the Advanced page.
    if (p == PicPage.Scale) { ScalePopup(ctx) { page = null }; return }
    if (p == PicPage.ShaderResolution) { ShaderResolutionPopup(ctx) { page = null }; return }
    // Sub-pages go back to the Video tab's Shader, Sides or Overlay popup; here the panel is that list.
    if (p != null) { PicturePopups(p, ctx) { page = if (it == PicPage.Shader || it == PicPage.Sides || it == PicPage.Overlay) null else it }; return }
    JoeyDialog(onDismiss = onDone, sidePanel = true, width = 300.dp,
        // X and Y only where they do something: a shader row (Adjust only for one with settings).
        hints = buildList {
            add(Hint("A", hPick))
            val f = focused
            val ownOn = Slang.isSlang(v[VideoKey.Shader])
            if ((f is ShEntry.BuiltIn && f.def.params.isNotEmpty()) || (f == ShEntry.Own && ownOn)) add(Hint("X", hAdjust))
            if (f != null && (f != ShEntry.Own || ownOn)) add(Hint("Y", hSave))
            add(Hint("B", hClose))
        },
        onOptions = { (focused as? ShEntry.Preset)?.let { page = PicPage.PresetOptions(it.p.name) } },
        onPadButton = { code ->
            val e = focused ?: return@JoeyDialog
            when (code) {
                KeyEvent.KEYCODE_BUTTON_X -> if (e is ShEntry.BuiltIn && e.def.params.isNotEmpty()) page = PicPage.Adjust(e.def.id)
                    else if (e == ShEntry.Own && Slang.isSlang(v[VideoKey.Shader])) page = PicPage.SlangAdjust(v[VideoKey.Shader])
                KeyEvent.KEYCODE_BUTTON_Y -> if (e != ShEntry.Own || Slang.isSlang(v[VideoKey.Shader])) {
                    val s = setupOf(e, ctx); page = PicPage.Save(s, if (e is ShEntry.Preset) e.p.name else s.label(pWords))
                }
            }
        }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.picture_panel_title), stringResource(R.string.picture_panel_sub))
            Row(Modifier.padding(horizontal = 8.dp).padding(bottom = 4.dp)) {
                com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.picture_this_game), on = !allGames, onFocused = { if (it) focused = null }) { allGames = false }
                Spacer(Modifier.width(6.dp))
                com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.picture_global), on = allGames, onFocused = { if (it) focused = null }) { allGames = true }
            }
            SectionLabel(stringResource(R.string.video_row_shader))
            for (e in list) {
                val on = isOn(e, v)
                // Your own shows the preset's name beside it.
                JoeyRow(if (e == ShEntry.Own) stringResource(R.string.picture_your_own) else entryLabel(e), Modifier.initialFocus(if (backTo != null) backTo == "sh:" + e.key else row == "sh" && on),
                    detail = when (e) { ShEntry.Auto -> Picture.autoGives(rememberWords(), autoSharp); is ShEntry.Preset -> stringResource(R.string.picture_preset); else -> null },
                    value = if (e == ShEntry.Own) (v[VideoKey.Shader].takeIf { Slang.isSlang(it) }?.let { Slang.name(it) + "  ›" } ?: "›") else null,
                    sideways = e == ShEntry.Own,
                    set = on, onFocused = { if (it) { focused = e; back = "sh:" + e.key } }) { pick(e, ctx) { page = it } }
            }
            if (ctx.setup.slang != null) {
                ShaderScaleRow(v[VideoKey.ShaderScale], backTo == "scale", { focused = null; back = "scale" }) { page = PicPage.Scale }
                ShaderResolutionRow(ctx, backTo == "input", { focused = null; back = "input" }) { page = PicPage.ShaderResolution }
            }
            SectionLabel(stringResource(R.string.video_row_sides))
            val raSel = if (v[VideoKey.Sides] == "retroarch") v[VideoKey.SidesRa] else ""
            for (ch in Picture.SIDES) {
                val on = v[VideoKey.Sides] == ch.value && (ch.value != "retroarch" || raSel.isNotEmpty())
                val more = ch.value == "image" || ch.value == "retroarch"
                JoeyRow(ch.label(rememberWords()), Modifier.initialFocus(if (backTo != null) backTo == "sd:" + ch.value else row == "sd" && on),
                    value = when { ch.value == "retroarch" && raSel.isNotEmpty() -> Picture.raName(rememberWords(), raSel) + "  ›"; more -> "›"; else -> null },
                    sideways = more, detail = if (ch.value == "image") image else null,
                    set = on, onFocused = { if (it) { focused = null; back = "sd:" + ch.value } }) {
                    when (ch.value) {
                        "image" -> sidesPicker.launch(arrayOf("image/png"))
                        "retroarch" -> page = PicPage.RaOverlays
                        else -> ctx.set(VideoKey.Sides, ch.value)
                    }
                }
            }
            if (canPlace)
                JoeyRow(stringResource(R.string.picture_place), Modifier.initialFocus(backTo == "place"), value = "›", sideways = true,
                    onFocused = { if (it) { focused = null; back = "place" } }) { openPlace() }
            SectionLabel(stringResource(R.string.video_row_overlay))
            val ovOn = v[VideoKey.Overlay] == "image" && overlay != null
            JoeyRow(stringResource(R.string.common_off), Modifier.initialFocus(backTo == null && row == "ov" && !ovOn), set = !ovOn,
                onFocused = { if (it) focused = null }) { ctx.set(VideoKey.Overlay, "off") }
            JoeyRow(stringResource(R.string.picture_your_own_image), Modifier.initialFocus(backTo == null && row == "ov" && ovOn), detail = overlay, value = "›", sideways = true,
                set = ovOn, onFocused = { if (it) focused = null }) { overlayPicker.launch(arrayOf("image/png")) }
            if (ovOn) {
                val op = v.int(VideoKey.OverlayOpacity)
                StepRow(stringResource(R.string.picture_opacity), stringResource(R.string.picture_percent, op), Picture.OPACITY_RANGE, op, focused = opFocus, first = false, onFocused = { opFocus = it; if (it) focused = null }) { ctx.set(VideoKey.OverlayOpacity, it.toString()) }
            }
        }
    }
}
