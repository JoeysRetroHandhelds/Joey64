package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PageChip
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.HdrPick
import com.joeysretro.joey64.video.HdrStore
import com.joeysretro.joey64.video.Picture
import com.joeysretro.joey64.video.VideoChoice
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import kotlinx.coroutines.delay

/** Video's rows with one list of choices that open [VideoPanel] in game, by their id on the tab. */
internal val LIVE_ROWS = mapOf("res" to VideoKey.Resolution, "asp" to VideoKey.Aspect, "int" to VideoKey.Integer, "cut" to VideoKey.Cutout, "hdr" to VideoKey.Hdr)
/** The rows that open [VideoPanel] in game: those, and Colour, Sharpening and N64 video filters. */
internal val PANEL_ROWS = LIVE_ROWS.keys + setOf("col", "shp", "filt")

/** NativeBridge.redrawState: the paused picture waits for its new drawing, or can't be drawn again here. */
private const val REDRAW_WAITS = 1
private const val REDRAW_CANT = 3

/**
 * Game settings › Video in game (see-the-game mockup 2026-12-26): one row's choices down the right with no dim, over the paused
 * game, which shows each of them at once. [onChanged] applies what is saved now; its argument is the row that was
 * picked, as [playedPick] says. [onCalibrate]: HDR's first On on a screen needs its two steps; its argument says whose On it is, Global's or this game's.
 */
@Composable
internal fun VideoPanel(saveName: String, row: String, onChanged: (VideoKey?) -> Unit, onCalibrate: (allGames: Boolean) -> Unit, start: String? = null, onDone: () -> Unit) {
    val route = remember { com.joeysretro.joey64.video.Hdr.tv }
    if (row == "hdr" && (route !== com.joeysretro.joey64.video.Hdr.tv || com.joeysretro.joey64.video.Hdr.active == null)) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val words = rememberWords()
    val context = LocalContext.current
    val store = remember { VideoStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var allGames by remember { mutableStateOf(false) }
    @Suppress("UNUSED_EXPRESSION") version
    val all = remember(version) { store.all() }
    val own = remember(version) { store.game(saveName) ?: emptyMap() }
    val v = if (allGames) VideoSettings.resolve(all, null) else VideoSettings.resolve(all, own)
    var focused by remember { mutableStateOf<String?>(null) }
    // A row of the panel that has its own choices (Look, Colour-blind help, Interlaced games, Supersampling), and the row to come back to.
    var sub by remember { mutableStateOf<String?>(null) }
    var back by remember { mutableStateOf(start) }
    var cant by remember { mutableStateOf(false) }

    fun set(changes: Map<VideoKey, String>) {
        if (allGames) store.saveAll(store.all() + changes) else store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) + changes)
        version++
        onChanged(playedPick(changes.keys.firstOrNull(), allGames, own))
    }
    fun pick(k: VideoKey, value: String) {
        if (k == VideoKey.Hdr && value == "on" && !(com.joeysretro.joey64.video.Hdr.active?.let { HdrStore(context).of(it) } ?: HdrPick()).done) onCalibrate(allGames)
        else set(mapOf(k to value))
    }
    LaunchedEffect(version) {
        if (version == 0) return@LaunchedEffect
        val redraw = { try { NativeBridge.redrawState() } catch (e: LinkageError) { 0 } }
        while (redraw() == REDRAW_WAITS) delay(100)
        cant = redraw() == REDRAW_CANT
    }

    // The steps the running game's driver can't draw: a pick here changes this play.
    val resTop = remember(version, allGames) { if (row == "res") com.joeysretro.joey64.video.ResTop.here(context, v, live = com.joeysretro.joey64.video.ResTop.played(allGames, own)) else null }
    val resSlow = remember { if (row == "res") com.joeysretro.joey64.video.ResNote.of(context) else null }
    // A shader that takes the source size plays the game at Native, whatever is set.
    val resPlays = remember(version, allGames) { row != "res" || !com.joeysretro.joey64.video.SlangStore(context).wantsNative(
        v, com.joeysretro.joey64.video.PictureStore(context)) }
    val inner = sub
    val listKey = LIVE_ROWS[row] ?: when (inner) { "di" -> VideoKey.Deinterlace; "ss" -> VideoKey.Supersample; "lod" -> VideoKey.NativeTexLod; else -> null }
    val stepped = inner == null && (row == "col" && focused != "cb" || row == "shp" && focused == "strength")
    val f = focused
    // X puts the focused value back (Colour's four and the filters): this game's to Global's, Global's to the default.
    val resetKeys = if (inner != null || f == null) emptySet() else when {
            row == "col" -> listOfNotNull(if (f == "cb") VideoKey.ColourBlind else VideoKey.of(f))
            row == "filt" && f == "look" -> VideoKey.LOOK_KEYS
            row == "filt" -> FILTER_ROWS.filter { it.id == f }.map { it.key }
            else -> emptyList()
        }.toSet()
    fun reset() {
        val keys = resetKeys
        if (keys.isEmpty()) return
        if (allGames) store.saveAll(store.all() - keys) else store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) - keys)
        version++
        onChanged(playedPick(keys.first(), allGames, own))
    }
    // Offered only when it would change something: the row isn't at its default, or the game has its own.
    val resets = if (allGames) differs(v, resetKeys) else resetKeys.any { it in own }
    val hints = buildList {
        if (stepped) add(Hint("◀▶", stringResource(R.string.hint_change)))
        else add(Hint("A", stringResource(if (inner == null && (row == "filt" || row == "col")) R.string.hint_change else R.string.hint_pick)))
        if (resets) add(Hint("X", stringResource(if (allGames) R.string.hint_reset_to_default else R.string.hint_use_global)))
        add(Hint("B", stringResource(if (inner != null) R.string.hint_back else R.string.hint_close)))
    }
    val title = when {
        inner == "look" -> stringResource(R.string.video_look)
        inner == "cb" -> stringResource(R.string.video_colour_blind)
        inner == "di" -> stringResource(R.string.video_filter_di)
        inner == "ss" -> stringResource(R.string.video_filter_ss)
        inner == "lod" -> stringResource(R.string.video_filter_lod)
        else -> stringResource(when (row) {
            "res" -> R.string.video_row_resolution; "asp" -> R.string.video_row_aspect; "int" -> R.string.video_row_integer; "cut" -> R.string.video_row_cutout
            "hdr" -> R.string.video_row_hdr; "col" -> R.string.video_row_colour; "shp" -> R.string.video_row_sharpening; else -> R.string.video_row_filters
        })
    }
    @Composable
    fun choices(list: List<VideoChoice>, current: String, onPick: (String) -> Unit) {
        for ((i, ch) in list.withIndex()) {
            val on = ch.value == current
            JoeyRow(ch.label(words), Modifier.initialFocus(on || i == 0 && list.none { it.value == current }), detail = com.joeysretro.joey64.video.ResTop.detail(words, resTop, ch.value, current, resPlays) ?: ch.detail(words), experimental = ch.experimental,
                enabled = com.joeysretro.joey64.video.ResTop.open(resTop, ch.value, current), set = on, onFocused = { if (it) focused = null }) { onPick(ch.value) }
        }
    }
    JoeyDialog(onDismiss = { if (inner != null) { back = inner; sub = null } else onDone() }, sidePanel = true, width = 300.dp, hints = hints,
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X) reset() }) {
        // Another list has its own place: from the top, on its ticked row.
        androidx.compose.runtime.key(inner) { CompositionLocalProvider(LocalFocusLanding provides remember { FocusLanding() }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PopupTitle(title, stringResource(R.string.picture_panel_sub))
                Row(Modifier.padding(horizontal = 8.dp).padding(bottom = 4.dp)) {
                    PageChip(stringResource(R.string.picture_this_game), on = !allGames, onFocused = { if (it) focused = null }) { allGames = false }
                    Spacer(Modifier.width(6.dp))
                    PageChip(stringResource(R.string.picture_global), on = allGames, onFocused = { if (it) focused = null }) { allGames = true }
                }
                if (cant && (row == "res" || inner == "ss" || inner == "lod" || row == "filt" && inner == null))
                    Text(stringResource(R.string.video_panel_when_moves), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim,
                        modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 6.dp))
                com.joeysretro.joey64.video.ResTop.box(words, resTop, v[VideoKey.Resolution], resPlays, resSlow)?.let { com.joeysretro.joey64.launcher.components.DeviceNote(it) }
                when {
                    listKey != null -> choices(VideoChoices.of(listKey), v[listKey]) { pick(listKey, it) }
                    inner == "look" -> choices(VideoChoices.look, v.look) { set(VideoSettings.LOOKS.getValue(it)) }
                    inner == "cb" -> choices(Picture.COLOUR_BLIND, v[VideoKey.ColourBlind]) { pick(VideoKey.ColourBlind, it) }
                    row == "col" -> {
                        for ((i, k) in COLOUR_KEYS.withIndex()) {
                            val n = v.int(k)
                            StepRow(title2(words, k), VideoSettings.colourLabel(k, n), VideoSettings.COLOUR_RANGE.getValue(k), n, decimals = placesOf(k), focused = f == k.key, first = back == null && i == 0,
                                onFocused = { if (it) focused = k.key }) { pick(k, it.toString()) }
                        }
                        JoeyRow(stringResource(R.string.video_colour_blind), Modifier.initialFocus(back == "cb"),
                            value = (Picture.COLOUR_BLIND.firstOrNull { it.value == v[VideoKey.ColourBlind] } ?: Picture.COLOUR_BLIND.first()).label(words) + "  ›", sideways = true,
                            onFocused = { if (it) focused = "cb" }) { sub = "cb" }
                    }
                    row == "shp" -> {
                        choices(VideoChoices.sharpen, v[VideoKey.Sharpen]) { pick(VideoKey.Sharpen, it) }
                        val n = v.int(VideoKey.SharpenStrength)
                        StepRow(stringResource(R.string.video_strength), stringResource(R.string.video_percent, n), VideoSettings.STRENGTH_RANGE, n, focused = f == "strength", first = false,
                            enabled = v[VideoKey.Sharpen] != "off", onFocused = { if (it) focused = "strength" }) { pick(VideoKey.SharpenStrength, it.toString()) }
                    }
                    else -> {
                        JoeyRow(stringResource(R.string.video_look), Modifier.initialFocus(back == null || back == "look"), value = v.lookLabel(words) + "  ›", sideways = true,
                            onFocused = { if (it) focused = "look" }) { sub = "look" }
                        for (r in FILTER_ROWS) {
                            val list = r.key == VideoKey.Deinterlace || r.key == VideoKey.Supersample || r.key == VideoKey.NativeTexLod
                            JoeyRow(stringResource(r.label), Modifier.initialFocus(back == r.id),
                                value = if (list) VideoChoices.label(words, r.key, v[r.key]) + "  ›" else stringResource(if (v.filterOn(r.key)) R.string.common_on else R.string.common_off),
                                enabled = !(v.step.native && r.key in VideoKey.UPSCALE_ONLY), sideways = true, onFocused = { if (it) focused = r.id }) {
                                if (list) sub = r.id else pick(r.key, if (v.filterOn(r.key)) "off" else "on")
                            }
                        }
                    }
                }
            }
        } }
    }
}

/**
 * The row a pick in [VideoPanel] changes for the running game; null: none. A Global pick of a row the game has its [own]
 * value for is only saved: taken as a pick of that value, it undid what the hotkeys had set for this play.
 */
internal fun playedPick(row: VideoKey?, allGames: Boolean, own: Map<VideoKey, String>): VideoKey? = row.takeIf { !allGames || it !in own }

private class FilterRow(val id: String, val key: VideoKey, val label: Int)
private val FILTER_ROWS = listOf(
    FilterRow("aa", VideoKey.ViAa, R.string.video_filter_aa_row), FilterRow("bil", VideoKey.ViBilinear, R.string.video_filter_bil_row),
    FilterRow("dith", VideoKey.DitherFilter, R.string.video_filter_dith), FilterRow("div", VideoKey.Divot, R.string.video_filter_div),
    FilterRow("gd", VideoKey.GammaDither, R.string.video_filter_gd), FilterRow("di", VideoKey.Deinterlace, R.string.video_filter_di),
    FilterRow("ss", VideoKey.Supersample, R.string.video_filter_ss), FilterRow("lod", VideoKey.NativeTexLod, R.string.video_filter_lod),
    FilterRow("tr", VideoKey.NativeTexRect, R.string.video_filter_tr_row))
