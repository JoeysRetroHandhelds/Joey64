package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.focus.focusProperties
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PanelChoice
import com.joeysretro.joey64.launcher.components.PanelInfo
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.TexArchives
import com.joeysretro.joey64.video.TexPack
import com.joeysretro.joey64.video.LivePack
import com.joeysretro.joey64.video.TexPackStore
import com.joeysretro.joey64.video.TexPacks
import com.joeysretro.joey64.video.TexConvert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings › Video › Texture packs (mockup 2026-11-15, scratchpad build_texpacks3.py; the data
 * side is video/TexturePacks.kt). All games (queue 5ad, mockup teximport5ad, 2026-11-28, the
 * Add rows above the list): On / Off, Add packs from a folder, Add a pack file, YOUR PACKS; card 2 before adding, card 3
 * on a pack, card 4 when the room isn't there. One game: Auto (the pack found for it), each of its packs when it has more than one, None, with the two
 * pictures taken in play and the pack's file, the name it's made for and its folder (screen 3).
 */

/** What the Video tab knows about texture packs: the packs added, which library game each name is, older folders to ask about. */
data class TexState(
    /** Folders picked before queue 5ad with .hts packs still read where they are (card 2 asks once a look). */
    val old: List<TexPackStore.Look>,
    val index: List<TexPack>,
    /** Pack name (upper-case) to the library's titles for it. */
    val games: Map<String, List<String>>,
    /** The game in the chip's pack name (null: All games, or not read yet). */
    val packName: String?,
    /** PNG packs' conversions as last read (by pack id), so the panel reads no files while it draws. */
    val conv: Map<String, TexConv> = emptyMap(),
) {
    fun gameFor(p: TexPack): String? = games[p.packName.uppercase()]?.firstOrNull()
    fun forGame() = TexPacks.forGame(index, packName)
    companion object { val EMPTY = TexState(emptyList(), emptyList(), emptyMap(), null) }
}

/** A PNG pack's conversion as last read: the .hts once whole (its name and size), and whether an older core left it for the game to make. */
data class TexConv(val htsName: String?, val htsSize: Long?, val gameMakesIt: Boolean)

/** Reads the packs (tidying conv/ when [rescan]), the library's names, and [target]'s own. Off the main thread. */
fun readTexState(context: Context, target: String?, rescan: Boolean): TexState {
    val store = TexPackStore(context)
    if (rescan) store.tidy() else store.migrate()
    try { store.adoptKept() } catch (e: Exception) { }
    val index = store.index().orEmpty()
    val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(context)
    val library = try { db.libraryGames().filter { !it.packName.isNullOrEmpty() } } catch (e: Exception) { emptyList() }
    val games = library.groupBy({ it.packName!!.uppercase() }, { it.shown })
    val name = LivePack.of(target)?.romName ?: target?.let { t -> try { db.gameWithFile(t, com.joeysretro.joey64.states.GameStates::saveNameOf)?.packName } catch (e: Exception) { null } }
    // PNG packs for library games are converted in the background (mockup texpacks4).
    TexConvert.kick(context)
    TexConvert.refresh(context)
    val conv = index.filter { it.converts }.associate { p ->
        val hts = store.made(p)
        p.id to TexConv(hts?.first, hts?.second, store.isCopied(p))
    }
    return TexState(store.oldFolders(), index, games, name, conv)
}

/** Whether [p] isn't in Joey64's storage yet: copied, taken out or converted in the background (its bar shows; the screens poll the status meanwhile). */
fun TexState.converting(p: TexPack) = p.converts && conv[p.id]?.let { it.htsSize == null && !it.gameMakesIt } != false

/** Polls the conversion's status while shown (once a second), so its bar and lines move. */
@Composable
fun TexConvPoll(on: Boolean) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(on) {
        while (on) {
            withContext(Dispatchers.IO) { TexConvert.refresh(context) }
            kotlinx.coroutines.delay(1000)
        }
    }
}

/**
 * A pack's line while it isn't in yet (mockup teximport5ad): "Copying · 42%", "Taking it out · 42%", "Converting · Step 2 of
 * 2 · 42%", "Waits for room", or the word alone while it waits its turn; null once it's in.
 */
fun texConvShort(words: Words, s: TexState, p: TexPack): String? {
    if (!s.converting(p)) return null
    val st = TexConvert.status.value
    val cur = st?.cur?.takeIf { st.fresh && it.id == p.id }
    val doing = words.get(when { p.copies -> R.string.texpack_copying; p.takenOut -> R.string.texpack_taking_out; else -> R.string.texpack_converting })
    return when {
        cur != null -> words.get(R.string.texpack_percent_line, when (cur.step) {
            1, 2 -> words.get(R.string.texpack_converting_step, cur.step); 3 -> words.get(R.string.texpack_converting)
            4 -> words.get(R.string.texpack_taking_out); else -> words.get(R.string.texpack_copying) }, cur.percent)
        st?.room?.containsKey(p.id) == true -> words.get(R.string.texpack_waits_room)
        else -> doing
    }
}

/** "a · b", the separator the pack lines use. */
private fun join(words: Words, a: String, b: String) = words.get(R.string.texpack_join, a, b)

/** What [p] takes in Joey64's storage: the .hts once in, else the pack's own size. */
fun texStored(s: TexState, p: TexPack): Long = s.conv[p.id]?.htsSize ?: p.size

/** "Mario Kart 64" from "Mario Kart 64 (USA)", as the panel's rows name games. */
private fun shortGame(title: String) = com.joeysretro.joey64.launcher.library.LibraryArrange.untagged(title)

/** "MK64 4K.7z, Nov 28": what a pack was added from and when (card 3, the game panel's Added from). */
private fun addedFrom(s: TexState, p: TexPack): String {
    if (!p.converts) return s.old.firstOrNull { it.uri == p.folder }?.name ?: p.source
    if (p.addedAt <= 0) return p.source
    return p.source + ", " + java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(p.addedAt))
}

/**
 * What a pack in a .zip or .7z is (queue 5t, mockup texzip5t): "An HTS pack in MK64 HD.zip", "PNGs in GoldenEye 4K.7z";
 * [inFile] (the pack file's own popup) says "in the .zip".
 */
private fun archiveKind(words: Words, p: TexPack, inFile: Boolean): String {
    val where = if (inFile) words.get(R.string.texpack_the_kind, TexArchives.kind(p.archive ?: "")) else (p.archive ?: "")
    return when {
        p.png -> words.get(R.string.texpack_pngs_in, where)
        p.htc -> words.get(R.string.texpack_htc_in, where)
        else -> words.get(R.string.texpack_hts_in, where)
    }
}

/**
 * A pack's line in the lists: a .hts's file and size; a PNG pack "A folder of PNGs · Converted · 565 MB" once made (the
 * .hts it plays, not the PNGs' size), "· Converting · 42%" while it is, else the PNGs' size.
 */
fun texPackLine(words: Words, s: TexState, p: TexPack, inFile: Boolean = false): String {
    if (!p.converts) return join(words, p.file, TexPacks.sizeLabel(p.size))
    if (p.copies) return join(words, p.file, texConvShort(words, s, p) ?: TexPacks.sizeLabel(texStored(s, p)))
    val made = s.conv[p.id]?.htsSize
    return join(words, if (p.archiveUri != null) archiveKind(words, p, inFile) else words.get(if (p.htc) R.string.texpack_htc_pack else R.string.texpack_png_folder), when {
        made != null -> join(words, words.get(if (p.takenOut) R.string.texpack_taken_out else R.string.texpack_converted), TexPacks.sizeLabel(made))
        else -> texConvShort(words, s, p) ?: TexPacks.sizeLabel(p.size)
    })
}

/** A pack's File line: a PNG pack's .hts once made (texpacks4 screen 2), else the folder of PNGs, or the .hts as it is. */
private fun fileLine(words: Words, s: TexState, p: TexPack): String {
    if (!p.converts || p.copies) return join(words, p.file, TexPacks.sizeLabel(texStored(s, p)))
    val c = s.conv[p.id]
    // In an archive (queue 5t): "Paper Mario HD.zip › PAPER MARIO_HIRESTEXTURES.hts · 2.9 GB".
    if (p.archiveUri != null) {
        val inside = words.get(R.string.texpack_inside, p.archive ?: "null",
            if (p.png) p.entry?.removeSuffix("/")?.ifEmpty { null } ?: words.get(R.string.texpack_pngs) else p.file)
        return if (c?.htsName != null && c.htsSize != null && !p.takenOut) words.get(R.string.texpack_made_from, c.htsName, TexPacks.sizeLabel(c.htsSize), inside)
            else join(words, inside, TexPacks.sizeLabel(c?.htsSize ?: p.size))
    }
    return if (c?.htsName != null && c.htsSize != null) (if (p.htc) words.get(R.string.texpack_made_from, c.htsName, TexPacks.sizeLabel(c.htsSize), p.file)
            else words.get(R.string.texpack_made_from_pngs, c.htsName, TexPacks.sizeLabel(c.htsSize)))
        else if (p.htc) join(words, p.file, TexPacks.sizeLabel(p.size))
        else join(words, words.get(R.string.texpack_png_folder), TexPacks.sizeLabel(p.size))
}

/**
 * Under a PNG pack's details while it converts (mockup texpacks4, screens 2 and 3): the step and how far, a bar,
 * what it's doing, and that it stops while you play (or the game it waits for); no room, in orange.
 */
@Composable
private fun TexConvBar(s: TexState, p: TexPack) {
    val c = JoeyTheme.colors
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val st = TexConvert.status.value
    val pad = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)
    val cur = st?.cur?.takeIf { st.fresh && it.id == p.id }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
        val room = st?.room?.get(p.id)
        val failed = st?.failed?.get(p.id)
        when {
            cur != null -> {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(words.get(R.string.texpack_bar_prefix, when (cur.step) { 3 -> words.get(R.string.texpack_converting); 4 -> words.get(R.string.texpack_taking_out)
                        5 -> words.get(R.string.texpack_copying); else -> words.get(R.string.texpack_converting_step_lower, cur.step) }))
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c.accentText)); append(words.get(R.string.texpack_percent, cur.percent)); pop()
                }, style = JoeyTheme.type.small, color = c.text, modifier = pad)
                Box(pad.padding(vertical = 3.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.separator)) {
                    Box(Modifier.fillMaxWidth(cur.percent / 100f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accent))
                }
                Text(if (cur.step == 3) words.get(R.string.texpack_bar_making_read, gb(words, cur.done), gb(words, cur.total))
                    else if (cur.step == 5) words.get(R.string.texpack_bar_copying_pack, gb(words, cur.done), gb(words, cur.total))
                    else if (cur.step == 4) words.get(R.string.texpack_bar_taking_pack, TexArchives.kind(p.archive ?: ""), gb(words, cur.done), gb(words, cur.total))
                    else if (cur.step == 1 && p.archiveUri != null) words.get(R.string.texpack_bar_taking_pngs, TexArchives.kind(p.archive ?: ""), gb(words, cur.done), gb(words, cur.total))
                    else if (cur.step == 1) words.get(R.string.texpack_bar_copying_pngs, gb(words, cur.done), gb(words, cur.total))
                    else words.get(R.string.texpack_bar_making_textures, "%,d".format(cur.done), "%,d".format(cur.total)),
                    style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
                if (cur.playing != null) Text(words.get(R.string.texpack_bar_waiting, cur.playing), style = JoeyTheme.type.small, color = c.accentText, modifier = pad)
                else Text(words.get(R.string.texpack_bar_stops), style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
            }
            room != null -> Text(words.get(R.string.texpack_bar_room, TexPacks.sizeLabel(room.first), TexPacks.sizeLabel(room.second)),
                style = JoeyTheme.type.small, color = c.warn, modifier = pad)
            failed != null -> Text(failedLine(words, failed), style = JoeyTheme.type.small, color = c.warn, modifier = pad)
            else -> Text(words.get(R.string.texpack_bar_waits_turn, words.get(if (p.copies) R.string.texpack_copying else if (p.takenOut) R.string.texpack_taking_out else R.string.texpack_converting)), style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
        }
    }
}

/** A conversion's failure: the archives' own sentences (queue 5t, "Can't open it: ..."), else "Can't convert it: <why>". */
private fun failedLine(words: Words, why: com.joeysretro.joey64.video.TexFail) =
    words.get(R.string.texpack_failed_line, if (why.cant) why.text(words) else words.get(R.string.texpack_cant_convert, why.text(words)))

/** "1.3 GB" (one decimal from 1 GB, else MB), for the copy line. */
private fun gb(words: Words, bytes: Long): String = if (bytes >= 1L shl 30) words.get(R.string.texpack_gb, String.format(java.util.Locale.ROOT, "%.1f", bytes / (1L shl 30).toDouble()))
    else words.get(R.string.texpack_mb, bytes shr 20)

/**
 * The All games panel (queue 5ad, mockup teximport5ad screen 1, the Add rows above the list, 2026-11-28): On / Off,
 * Add packs from a folder, Add a pack file, then YOUR PACKS with the total and each pack: its game, and its size or how far
 * it is. A on a pack opens card 3.
 */
fun texAllPanel(words: Words, s: TexState, value: String, onSet: (String) -> Unit, onPack: (TexPack, Int) -> Unit, onAdd: (Int) -> Unit,
                onAddFile: (Int) -> Unit, landAt: Int? = null): PanelInfo {
    val choices = ArrayList<PanelChoice>()
    choices.add(PanelChoice(words.get(R.string.common_on), words.get(R.string.texpack_on_detail), on = value != "off"))
    choices.add(PanelChoice(words.get(R.string.common_off), words.get(R.string.texpack_off_detail), on = value == "off"))
    choices.add(PanelChoice(words.get(R.string.texpack_add_folder), words.get(R.string.texpack_add_folder_detail)))
    choices.add(PanelChoice(words.get(R.string.texpack_add_file), words.get(R.string.texpack_add_file_detail)))
    val packs = s.index.sortedWith(compareBy({ it.shown.lowercase() }, { it.file.lowercase() }))
    val total = packs.sumOf { texStored(s, it) }
    for ((i, p) in packs.withIndex()) {
        val game = s.gameFor(p)?.let(::shortGame) ?: words.get(R.string.texpack_no_game)
        choices.add(PanelChoice(p.shown, join(words, game, texConvShort(words, s, p) ?: TexPacks.sizeLabel(texStored(s, p))),
            section = if (i == 0) words.get(R.string.texpack_your_packs_total, TexPacks.sizeLabel(total)) else null, value = "›"))
    }
    return PanelInfo(words.get(R.string.video_row_texture_packs), words.get(R.string.texpack_all_help), choices,
        landAt = landAt?.coerceAtMost(choices.lastIndex)) { i: Int ->
        when (i) {
            0 -> onSet("on")
            1 -> onSet("off")
            2 -> onAdd(i)
            3 -> onAddFile(i)
            else -> packs.getOrNull(i - 4)?.let { onPack(it, i) }
        }
    }
}

/** The row's value: All games "On · 4 packs" / "Off"; a game the pack it plays with, "None", or "None for this game". */
fun texRowValue(words: Words, s: TexState, value: String, game: Boolean): String = when {
    !game -> if (value == "off") words.get(R.string.common_off) else words.plural(R.plurals.texpack_row_on, s.index.size, s.index.size)
    value == "off" -> words.get(R.string.texpack_none)
    else -> TexPacks.pick(s.index, s.packName, value)?.shown ?: words.get(R.string.texpack_none_for_game)
}

/** The one-game panel (screen 3): the pictures, Auto · its pack (and each pack when there's more than one), None, then the pack's details. */
fun texGamePanel(words: Words, context: Context, s: TexState, value: String, target: String, onSet: (String) -> Unit): PanelInfo {
    val mine = s.forGame()
    val auto = TexPacks.pick(s.index, s.packName, "on")
    val inUse = TexPacks.pick(s.index, s.packName, value)
    val opts = ArrayList<Pair<String, PanelChoice>>()
    opts.add("on" to PanelChoice(if (auto != null) words.get(R.string.texpack_auto_pack, auto.shown) else words.get(R.string.texpack_auto),
        words.get(if (auto != null) R.string.texpack_auto_detail else R.string.texpack_no_pack_for_game),
        on = value == "on" || (value.startsWith(TexPacks.PICK) && inUse == auto && mine.size < 2)))
    if (mine.size > 1) for (p in mine) opts.add(TexPacks.PICK + p.id to PanelChoice(p.shown, texPackLine(words, s, p),
        on = value.startsWith(TexPacks.PICK) && inUse == p))
    opts.add("off" to PanelChoice(words.get(R.string.texpack_none), words.get(R.string.texpack_none_detail), on = value == "off"))
    val lines = inUse?.let { p ->
        listOf(words.get(R.string.texpack_file) to fileLine(words, s, p),
            words.get(R.string.texpack_made_for) to (if (s.packName != null) words.get(R.string.texpack_made_for_this, p.packName) else p.packName),
            words.get(R.string.texpack_added_from) to addedFrom(s, p))
    } ?: emptyList()
    val top: (@Composable () -> Unit)? = if (inUse == null) null else { { TexPictures(context, target, inUse) } }
    val bottom: (@Composable () -> Unit)? = if (inUse == null || !s.converting(inUse)) null else { { TexConvBar(s, inUse) } }
    return PanelInfo(words.get(R.string.texpack_title_one), words.get(if (mine.isEmpty()) R.string.texpack_game_none_help
        // The game that is played (mockup texture-packs-1226): a pick shows at once.
        else if (LivePack.of(target) != null) R.string.texpack_game_help_playing else R.string.texpack_game_help),
        opts.map { it.second }, lines, onPick = { i -> onSet(opts[i].first) }, top = top, bottom = bottom)
}

/** Screen 3's two pictures: the game's newest screenshot and the frame kept with its pack, or the line before there are any. */
@Composable
private fun TexPictures(context: Context, target: String, p: TexPack) {
    val c = JoeyTheme.colors
    val shown = p.shown
    val pics by produceState<Pair<ImageBitmap?, ImageBitmap?>?>(null, target, p.id) {
        value = withContext(Dispatchers.IO) {
            val own = try {
                val g = com.joeysretro.joey64.saves.GameScreenshots(context, target)
                g.list().firstOrNull()?.let { g.picture(it.name, 320)?.first?.asImageBitmap() }
            } catch (e: Exception) { null }
            val pack = TexPackStore(context).shot(p, "pack").takeIf { it.isFile }?.let { f ->
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }
            own to pack
        }
    }
    val (own, pack) = pics ?: return
    if (pack == null) {
        Text(stringResource(R.string.texpack_pictures_after), style = JoeyTheme.type.note, color = c.textDim,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((img, label) in listOf(own to stringResource(R.string.texpack_games_own), pack to shown)) {
            Column(Modifier.weight(1f)) {
                if (img != null) Image(img, contentDescription = label, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(6.dp)))
                else Text(stringResource(R.string.texpack_no_screenshot), style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                Text(label, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Card 2's line for a pack to add (mockup teximport5ad): "An HTS pack in MK64 4K.7z · 11.2 GB", "PNGs in GE PNG.7z · 96 KB · converted after". */
private fun addLine(words: Words, p: TexPack): String {
    val size = TexPacks.sizeLabel(p.size)
    fun after(t: String) = words.get(R.string.texpack_converted_after, t)
    return when {
        p.archiveUri != null -> join(words, archiveKind(words, p, false), size).let { if (p.takenOut) it else after(it) }
        p.htc -> after(join(words, words.get(R.string.texpack_htc_pack), size))
        p.png -> after(join(words, words.get(R.string.texpack_png_folder), size))
        else -> join(words, words.get(R.string.texpack_hts_pack), size)
    }
}

/**
 * Card 2 (mockup teximport5ad): after a pick, what will be copied in, the room it takes, and what's left out; Add them /
 * Cancel. Card 4 when the room isn't there: the packs that don't fit greyed, "Add the 2 that fit". An older folder's
 * packs ([TexPackStore.Look.old]) ask the same way, with Not now.
 */
@Composable
fun TexAddPopup(s: TexState, look: TexPackStore.Look, onAdd: (List<TexPack>) -> Unit, onCancel: () -> Unit) {
    val c = JoeyTheme.colors
    val n = look.packs.size
    val need = look.needs.sum()
    // Made here (Joey64's storage needs the working room), then moved to a picked data folder's textures/ (it needs their size).
    val herShort = need > look.free
    val placeShort = look.placeShort(look.packs.indices.toList())
    val short = herShort || placeShort
    val fit = if (!short) look.packs.indices.toSet() else {
        val here = TexPacks.fits(look.needs, look.free)
        if (look.placeFree == null || look.place == null) here
        else here.intersect(TexPacks.fits(look.packs.map { it.size }, look.placeFree))
    }
    val pad = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val no = stringResource(if (look.old) R.string.texpack_not_now else R.string.texpack_cancel)
    JoeyDialog(onDismiss = onCancel, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", no)), width = 640.dp) {
        Column {
            if (n == 0) {
                PopupTitle(stringResource(R.string.texpack_none_in, look.name), stringResource(R.string.texpack_none_in_note))
            } else {
                Text(pluralStringResource(R.plurals.texpack_add_title, n, n, look.name), style = JoeyTheme.type.popupTitle, color = c.text, modifier = pad)
                val total = look.packs.sumOf { it.size }
                Text(if (placeShort && !herShort) stringResource(if (n > 1 && fit.isNotEmpty()) R.string.texpack_short_place_smaller else R.string.texpack_short_place,
                        TexPacks.sizeLabel(total), TexPacks.sizeLabel(look.placeFree ?: 0L), look.place ?: "")
                    else if (short) stringResource(if (n > 1 && fit.isNotEmpty()) R.string.texpack_short_smaller else R.string.texpack_short, TexPacks.sizeLabel(need), TexPacks.sizeLabel(look.free))
                    else if (look.place != null) pluralStringResource(if (look.file) R.plurals.texpack_add_note_file_place else R.plurals.texpack_add_note_folder_place, n,
                        TexPacks.sizeLabel(total), look.placeFree?.let { TexPacks.sizeLabel(it) } ?: "?", look.place)
                    else pluralStringResource(if (look.file) R.plurals.texpack_add_note_file else R.plurals.texpack_add_note_folder, n,
                        TexPacks.sizeLabel(total), TexPacks.sizeLabel(look.free)),
                    style = JoeyTheme.type.note, color = if (short) c.warn else c.textDim, modifier = pad.padding(bottom = 6.dp))
            }
            for ((i, p) in look.packs.withIndex()) {
                val fits = i in fit
                val game = s.gameFor(p)
                JoeyRow(p.shown, detail = addLine(words, p).let { if (fits) it else words.get(R.string.texpack_doesnt_fit, it) }, enabled = fits,
                    trailing = { _ -> Text(game?.let(::shortGame) ?: stringResource(R.string.texpack_no_game), style = JoeyTheme.type.small,
                        color = if (game != null && fits) c.accentText else c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }) {}
            }
            if (look.leftOut.isNotEmpty()) Text(words.get(R.string.texpack_left_out,
                look.leftOut.map { words.get(R.string.texpack_left_out_item, it.first, it.second.short(words)) }.reduce { a, b -> join(words, a, b) }),
                style = JoeyTheme.type.note, color = c.warn, modifier = pad.padding(vertical = 6.dp))
            val adding = look.packs.filterIndexed { i, _ -> i in fit }
            if (adding.isNotEmpty()) JoeyRow(if (!short) pluralStringResource(R.plurals.texpack_add_them, adding.size)
                else pluralStringResource(R.plurals.texpack_add_fit, adding.size, adding.size), Modifier.initialFocus(true)) { onAdd(adding) }
            JoeyRow(if (n == 0) stringResource(R.string.common_ok) else no, Modifier.initialFocus(adding.isEmpty())) { onCancel() }
        }
    }
}

/**
 * Card 3 (mockup teximport5ad): A on a pack. Its game, what it takes and what it was added from; Cancel (focused, mockup
 * texcancel 2026-11-29), then Remove this pack, which deletes Joey64's copy only. While it isn't in yet, how far it is under it.
 */
@Composable
fun TexPackPopup(s: TexState, p: TexPack, onDismiss: () -> Unit, onRemove: () -> Unit) {
    val size = TexPacks.sizeLabel(texStored(s, p))
    val game = s.gameFor(p) ?: p.packName
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 560.dp) {
        Column {
            PopupTitle(p.shown, stringResource(if (p.converts) R.string.texpack_card_stored else R.string.texpack_card_read, game, size, addedFrom(s, p)))
            if (s.converting(p)) TexConvBar(s, p)
            // Cancel first and focused, B the same (texcancel mockup 2026-11-29; TV audit).
            JoeyRow(stringResource(R.string.texpack_cancel), Modifier.initialFocus(true)) { onDismiss() }
            JoeyRow(stringResource(R.string.texpack_remove), detail = if (p.converts)
                stringResource(R.string.texpack_remove_copy_detail, size, p.source)
                else stringResource(R.string.texpack_remove_read_detail, p.file)) { onRemove() }
        }
    }
}

/** Card 3's Remove: a copy or conversion of it stops, then it goes (off the main thread). */
internal fun removeTexPack(context: Context, p: TexPack, done: () -> Unit) {
    CoroutineScope(Dispatchers.IO).launch {
        TexConvert.stopFor(context, p.id)
        TexPackStore(context).remove(p)
        withContext(Dispatchers.Main) { done() }
    }
}

/** A narrow screen has no panel: the row's panel as a popup (its pictures, choices and lines). */
@Composable
fun TexInfoPopup(info: PanelInfo, onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
        Column {
            PopupTitle(info.title, info.help)
            info.top?.invoke()
            for ((i, ch) in info.choices.withIndex()) {
                ch.section?.let { Text(it.uppercase(), style = JoeyTheme.type.small, color = c.textDim,
                    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 6.dp)) }
                JoeyRow(ch.label, Modifier.initialFocus(ch.on), detail = ch.detail,
                    trailing = if (ch.on) { _ -> PickerTick() } else ch.value?.let { v -> { _ -> Text(v, style = JoeyTheme.type.small, color = c.textDim) } }) {
                    info.onPick?.invoke(i)
                }
            }
            for ((label, value) in info.lines) Text(stringResource(R.string.texpack_line, label, value), style = JoeyTheme.type.small, color = c.textDim,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 2.dp))
            info.bottom?.invoke()
        }
    }
}

/**
 * Global's Texture packs as a popup (2026-11-29; mockup joey64-notes
 * docs/img/texpopup.png): the Shader popup's frame, [info] from [texAllPanel]. Left: On, Off, a divider,
 * Add packs from a folder, Add a pack file; right: YOUR PACKS · total and each pack (A opens card 3); the panel's help
 * under both, after the choice in use. Focus lands on [info]'s landAt (the row a card was opened from), else the ticked choice.
 */
@Composable
fun TexPacksPopup(info: PanelInfo, onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    val land = info.landAt ?: info.choices.indexOfFirst { it.on }.coerceAtLeast(0)
    @Composable
    fun row(i: Int) {
        val ch = info.choices[i]
        // sideways: ◀ ▶ move between the two columns (a plain row cancels them).
        // Down stops at each column's end: with 4+ packs the right column reaches below Add a pack file, and Down there
        // jumped into it (TV audit 2026-11-29).
        val end = i == minOf(4, info.choices.size) - 1 || i == info.choices.lastIndex
        JoeyRow(ch.label, Modifier.initialFocus(i == land)
            .then(if (end) Modifier.focusProperties { down = androidx.compose.ui.focus.FocusRequester.Cancel } else Modifier),
            detail = ch.detail, sideways = true,
            trailing = if (ch.on) { _ -> PickerTick() } else ch.value?.let { v -> { _ -> Text(v, style = JoeyTheme.type.body, color = c.textDim) } }) { info.onPick?.invoke(i) }
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close))), width = 720.dp) {
        Column {
            PopupTitle(info.title, stringResource(R.string.texpack_global))
            val left: @Composable () -> Unit = {
                for (i in 0 until minOf(4, info.choices.size)) {
                    if (i == 2) com.joeysretro.joey64.launcher.components.PopupDivider()
                    row(i)
                }
            }
            val right: @Composable () -> Unit = {
                val first = info.choices.getOrNull(4)
                com.joeysretro.joey64.launcher.components.SectionLabel((first?.section ?: stringResource(R.string.texpack_your_packs)).uppercase())
                for (i in 4 until info.choices.size) row(i)
            }
            // A narrow window (one column, as the Settings tabs): one list, the packs under the rows; side by side the
            // rows' lines were cut ("The folder isn't kept or cha..."; 2026-12-07, a 475 x 751 dp sweep).
            if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { left(); right() }
            else Row(Modifier.weight(1f, fill = false), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                Column(Modifier.weight(1.3f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { left() }
                androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { right() }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
            // As drawn: the setting in use, "On · <help>" (a pack's name there pushed the help past the line's two lines).
            com.joeysretro.joey64.launcher.components.DescriptionLine(info.choices.firstOrNull { it.on }?.label ?: info.title, info.help,
                // Narrow: its help is long and 3 lines cut it ("...finds ea..."; 2026-12-07, a 475 x 751 dp sweep).
                lines = if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings) 6 else null)
        }
    }
}

/**
 * Screen 4: pause menu › Game settings › Video › Texture pack, down the right over the paused game (as the Picture panel):
 * Auto · its pack (and each pack when there's more than one) and None, shown on the paused picture at once
 * (mockup texture-packs-1226). On GLideN64 the pack is read when the game starts, so leaving Game settings asks
 * "Restart to use the new settings?" (VideoKey.AT_START).
 */
@Composable
internal fun TexPanel(saveName: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val store = remember { com.joeysretro.joey64.video.VideoStore(context) }
    var version by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") version
    val cur = remember(version) { com.joeysretro.joey64.video.VideoSettings.resolve(store.all(), store.game(saveName))[com.joeysretro.joey64.video.VideoKey.TexPack] }
    // Null until the packs are read: rows drawn from an empty state took the landing first (Auto, or the first pack with None
    // picked), and the real rows came in under it (TV audit 2026-11-29).
    val live = LivePack.of(saveName)
    val s by produceState<TexState?>(null, saveName) { value = withContext(Dispatchers.IO) { readTexState(context, saveName, rescan = false) } }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val info = s?.let { st -> texGamePanel(words, context, st, cur, saveName) { v ->
        store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) + (com.joeysretro.joey64.video.VideoKey.TexPack to v)); version++
        live?.picked()
    } }
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDone, sidePanel = true, width = 300.dp, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_done)))) {
        Column {
            PopupTitle(stringResource(R.string.texpack_title_one), stringResource(R.string.texpack_panel_where))
            if (info != null) for ((i, ch) in info.choices.withIndex()) {
                JoeyRow(ch.label, Modifier.initialFocus(ch.on), detail = ch.detail,
                    trailing = if (ch.on) { _ -> PickerTick() } else null) { info.onPick?.invoke(i) }
            }
            Text(stringResource(if (live != null) R.string.texpack_game_help_playing else R.string.texpack_panel_note),
                style = JoeyTheme.type.note, color = c.textDim, modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 8.dp))
        }
    }
}

/**
 * Screen 1 of texpacks4: the first time a PNG pack starts converting, once. Show it in notifications brings up Android's
 * own ask; Not now (or B) doesn't ask again, and the conversion runs the same.
 */
@Composable
fun TexNotifyAsk(p: TexPack, onShow: () -> Unit, onNotNow: () -> Unit) {
    JoeyDialog(onDismiss = onNotNow, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.texpack_not_now))), width = 520.dp) {
        Column {
            // What happens, by the pack's kind (queue 5t: a pack in a .zip or .7z is taken out; 5ab's .htc read as a PNG folder here).
            val size = TexPacks.sizeLabel(p.size)
            val what = when {
                p.copies -> stringResource(R.string.texpack_notify_copy, size)
                p.takenOut -> stringResource(R.string.texpack_notify_take_out, p.archive ?: "null", size)
                p.htc -> stringResource(R.string.texpack_notify_htc, size)
                else -> stringResource(R.string.texpack_notify_pngs, size)
            }
            PopupTitle(stringResource(if (p.copies) R.string.texpack_notify_title_copy else if (p.takenOut) R.string.texpack_notify_title_take_out
                else R.string.texpack_notify_title_convert, p.shown), what)
            JoeyRow(stringResource(R.string.texpack_notify_show), Modifier.initialFocus(true), detail = stringResource(R.string.texpack_notify_show_detail)) { onShow() }
            JoeyRow(stringResource(R.string.texpack_not_now), detail = stringResource(if (p.takenOut || p.copies) R.string.texpack_notify_later_goes
                else R.string.texpack_notify_later_converts)) { onNotNow() }
        }
    }
}
