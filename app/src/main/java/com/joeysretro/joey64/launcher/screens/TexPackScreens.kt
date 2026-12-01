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
import com.joeysretro.joey64.video.TexPackStore
import com.joeysretro.joey64.video.TexPacks
import com.joeysretro.joey64.video.TexConvert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings › Video › Texture packs (approved mockup 2026-11-15, scratchpad build_texpacks3.py, "Approve as drawn"; the data
 * side is video/TexturePacks.kt). All games (queue 5ad, mockup teximport5ad, Joey 2026-11-28 "Approve as drawn", the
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
    val index = store.index().orEmpty()
    val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(context)
    val library = try { db.libraryGames().filter { !it.packName.isNullOrEmpty() } } catch (e: Exception) { emptyList() }
    val games = library.groupBy({ it.packName!!.uppercase() }, { it.title })
    val name = target?.let { t -> try { db.gameWithFile(t, com.joeysretro.joey64.states.GameStates::saveNameOf)?.packName } catch (e: Exception) { null } }
    // PNG packs for library games are converted in the background (approved mockup texpacks4).
    TexConvert.kick(context)
    TexConvert.refresh(context)
    val conv = index.filter { it.converts }.associate { p ->
        val hts = store.converted(p)?.takeIf { TexPacks.htsWhole(it) }
        p.id to TexConv(hts?.name, hts?.length(), store.isCopied(p))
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
fun texConvShort(s: TexState, p: TexPack): String? {
    if (!s.converting(p)) return null
    val st = TexConvert.status.value
    val cur = st?.cur?.takeIf { st.fresh && it.id == p.id }
    val doing = when { p.copies -> "Copying"; p.takenOut -> "Taking it out"; else -> "Converting" }
    return when {
        cur != null -> when (cur.step) { 1, 2 -> "Converting · Step ${cur.step} of 2"; 3 -> "Converting"; 4 -> "Taking it out"; else -> "Copying" } + " · ${cur.percent}%"
        st?.room?.containsKey(p.id) == true -> "Waits for room"
        else -> doing
    }
}

/** What [p] takes in Joey64's storage: the .hts once in, else the pack's own size. */
fun texStored(s: TexState, p: TexPack): Long = s.conv[p.id]?.htsSize ?: p.size

/** "Mario Kart 64" from "Mario Kart 64 (USA)", as the panel's rows name games. */
private fun shortGame(title: String) = title.substringBefore(" (").ifBlank { title }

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
private fun archiveKind(p: TexPack, inFile: Boolean): String {
    val where = if (inFile) "the " + TexArchives.kind(p.archive ?: "") else (p.archive ?: "")
    return when {
        p.png -> "PNGs in $where"
        p.htc -> "An HTC pack in $where"
        else -> "An HTS pack in $where"
    }
}

/**
 * A pack's line in the lists: a .hts's file and size; a PNG pack "A folder of PNGs · Converted · 565 MB" once made (the
 * .hts it plays, not the PNGs' size), "· Converting · 42%" while it is, else the PNGs' size.
 */
fun texPackLine(s: TexState, p: TexPack, inFile: Boolean = false): String {
    if (!p.converts) return "${p.file} · ${TexPacks.sizeLabel(p.size)}"
    if (p.copies) return "${p.file} · ${texConvShort(s, p) ?: TexPacks.sizeLabel(texStored(s, p))}"
    val made = s.conv[p.id]?.htsSize
    return (if (p.archiveUri != null) archiveKind(p, inFile) + " · " else if (p.htc) "An HTC pack · " else "A folder of PNGs · ") + when {
        made != null -> "${if (p.takenOut) "Taken out" else "Converted"} · ${TexPacks.sizeLabel(made)}"
        else -> texConvShort(s, p) ?: TexPacks.sizeLabel(p.size)
    }
}

/** A pack's File line: a PNG pack's .hts once made (texpacks4 screen 2), else the folder of PNGs, or the .hts as it is. */
private fun fileLine(s: TexState, p: TexPack): String {
    if (!p.converts || p.copies) return "${p.file} · ${TexPacks.sizeLabel(texStored(s, p))}"
    val c = s.conv[p.id]
    // In an archive (queue 5t): "Paper Mario HD.zip › PAPER MARIO_HIRESTEXTURES.hts · 2.9 GB".
    if (p.archiveUri != null) {
        val inside = if (p.png) "${p.archive} › ${p.entry?.removeSuffix("/")?.ifEmpty { null } ?: "PNGs"}" else "${p.archive} › ${p.file}"
        return if (c?.htsName != null && c.htsSize != null && !p.takenOut) "${c.htsName} · ${TexPacks.sizeLabel(c.htsSize)}, made from $inside"
            else "$inside · ${TexPacks.sizeLabel(c?.htsSize ?: p.size)}"
    }
    val from = if (p.htc) "made from ${p.file}" else "made from the PNG folder"
    return if (c?.htsName != null && c.htsSize != null) "${c.htsName} · ${TexPacks.sizeLabel(c.htsSize)}, $from"
        else if (p.htc) "${p.file} · ${TexPacks.sizeLabel(p.size)}"
        else "A folder of PNGs · ${TexPacks.sizeLabel(p.size)}"
}

/**
 * Under a PNG pack's details while it converts (approved mockup texpacks4, screens 2 and 3): the step and how far, a bar,
 * what it's doing, and that it stops while you play (or the game it waits for); no room, in orange.
 */
@Composable
private fun TexConvBar(s: TexState, p: TexPack) {
    val c = JoeyTheme.colors
    val st = TexConvert.status.value
    val pad = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)
    val cur = st?.cur?.takeIf { st.fresh && it.id == p.id }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
        val room = st?.room?.get(p.id)
        val failed = st?.failed?.get(p.id)
        when {
            cur != null -> {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(when (cur.step) { 3 -> "Converting · "; 4 -> "Taking it out · "; 5 -> "Copying · "; else -> "Converting · step ${cur.step} of 2 · " })
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c.accent)); append("${cur.percent}%"); pop()
                }, style = JoeyTheme.type.small, color = c.text, modifier = pad)
                Box(pad.padding(vertical = 3.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.separator)) {
                    Box(Modifier.fillMaxWidth(cur.percent / 100f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.accent))
                }
                Text(if (cur.step == 3) "Making the pack file · ${gb(cur.done)} of ${gb(cur.total)} read"
                    else if (cur.step == 5) "Copying the pack into Joey64's storage · ${gb(cur.done)} of ${gb(cur.total)}"
                    else if (cur.step == 4) "Taking the pack out of the ${TexArchives.kind(p.archive ?: "")} · ${gb(cur.done)} of ${gb(cur.total)}"
                    else if (cur.step == 1 && p.archiveUri != null) "Taking the PNGs out of the ${TexArchives.kind(p.archive ?: "")} · ${gb(cur.done)} of ${gb(cur.total)}"
                    else if (cur.step == 1) "Copying the PNGs · ${gb(cur.done)} of ${gb(cur.total)}"
                    else "Making the pack file · ${"%,d".format(cur.done)} of ${"%,d".format(cur.total)} textures",
                    style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
                if (cur.playing != null) Text("Waiting: you're playing ${cur.playing}", style = JoeyTheme.type.small, color = c.accent, modifier = pad)
                else Text("Stops while you play, then goes on.", style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
            }
            room != null -> Text("Needs ${TexPacks.sizeLabel(room.first)}, ${TexPacks.sizeLabel(room.second)} free. Goes on by itself once there's room.",
                style = JoeyTheme.type.small, color = c.warn, modifier = pad)
            failed != null -> Text(failedLine(failed), style = JoeyTheme.type.small, color = c.warn, modifier = pad)
            else -> Text((if (p.copies) "Copying" else if (p.takenOut) "Taking it out" else "Converting") + " · waits its turn. Stops while you play, then goes on", style = JoeyTheme.type.small, color = c.textDim, modifier = pad)
        }
    }
}

/** A conversion's failure: the archives' own sentences (queue 5t, "Can't open it: ..."), else "Can't convert it: <why>". */
private fun failedLine(why: String) = (if (why.startsWith("Can't")) why else "Can't convert it: $why") + ". Tried again when Joey64 next opens."

/** "1.3 GB" (one decimal from 1 GB, else MB), for the copy line. */
private fun gb(bytes: Long): String = if (bytes >= 1L shl 30) String.format(java.util.Locale.ROOT, "%.1f GB", bytes / (1L shl 30).toDouble()) else "${bytes shr 20} MB"

/**
 * The All games panel (queue 5ad, mockup teximport5ad screen 1, the Add rows above the list, Joey 2026-11-28): On / Off,
 * Add packs from a folder, Add a pack file, then YOUR PACKS with the total and each pack: its game, and its size or how far
 * it is. A on a pack opens card 3.
 */
fun texAllPanel(s: TexState, value: String, onSet: (String) -> Unit, onPack: (TexPack, Int) -> Unit, onAdd: (Int) -> Unit,
                onAddFile: (Int) -> Unit, landAt: Int? = null): PanelInfo {
    val choices = ArrayList<PanelChoice>()
    choices.add(PanelChoice("On", "Every game with a pack uses it.", on = value != "off"))
    choices.add(PanelChoice("Off", "Every game uses its own textures.", on = value == "off"))
    choices.add(PanelChoice("Add packs from a folder", "Every pack in it is copied into Joey64. The folder isn't kept or changed."))
    choices.add(PanelChoice("Add a pack file", "A .zip, .7z, .hts or .htc, copied into Joey64. The file isn't kept or changed."))
    val packs = s.index.sortedWith(compareBy({ it.shown.lowercase() }, { it.file.lowercase() }))
    val total = packs.sumOf { texStored(s, it) }
    for ((i, p) in packs.withIndex()) {
        val game = s.gameFor(p)?.let(::shortGame) ?: "No game in your library"
        choices.add(PanelChoice(p.shown, "$game · ${texConvShort(s, p) ?: TexPacks.sizeLabel(texStored(s, p))}",
            section = if (i == 0) "Your packs · ${TexPacks.sizeLabel(total)}" else null, value = "›"))
    }
    return PanelInfo("Texture packs", "Experimental: some packs don't show right yet. HD textures made for one game, drawn in place of its own. Joey64 copies GLideN64 packs (.hts, .htc, " +
        "or a folder of PNGs) into its own storage and finds each game's by its name. parallel-RDP only. Applies when the game next starts.", choices,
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
fun texRowValue(s: TexState, value: String, game: Boolean): String = when {
    !game -> if (value == "off") "Off" else "On · ${s.index.size} ${if (s.index.size == 1) "pack" else "packs"}"
    value == "off" -> "None"
    else -> TexPacks.pick(s.index, s.packName, value)?.shown ?: "None for this game"
}

/** The one-game panel (screen 3): the pictures, Auto · its pack (and each pack when there's more than one), None, then the pack's details. */
fun texGamePanel(context: Context, s: TexState, value: String, target: String, onSet: (String) -> Unit): PanelInfo {
    val mine = s.forGame()
    val auto = TexPacks.pick(s.index, s.packName, "on")
    val inUse = TexPacks.pick(s.index, s.packName, value)
    val opts = ArrayList<Pair<String, PanelChoice>>()
    opts.add("on" to PanelChoice(if (auto != null) "Auto · ${auto.shown}" else "Auto", if (auto != null) "The pack made for this game" else "No pack for this game in your packs",
        on = value == "on" || (value.startsWith(TexPacks.PICK) && inUse == auto && mine.size < 2)))
    if (mine.size > 1) for (p in mine) opts.add(TexPacks.PICK + p.id to PanelChoice(p.shown, texPackLine(s, p),
        on = value.startsWith(TexPacks.PICK) && inUse == p))
    opts.add("off" to PanelChoice("None", "The game's own textures", on = value == "off"))
    val lines = inUse?.let { p ->
        listOf("File" to fileLine(s, p),
            "Made for" to (if (s.packName != null) "${p.packName} · this game's name" else p.packName),
            "Added from" to addedFrom(s, p))
    } ?: emptyList()
    val top: (@Composable () -> Unit)? = if (inUse == null) null else { { TexPictures(context, target, inUse) } }
    val bottom: (@Composable () -> Unit)? = if (inUse == null || !s.converting(inUse)) null else { { TexConvBar(s, inUse) } }
    return PanelInfo("Texture pack", if (mine.isEmpty()) "No pack for this game in your packs. Add one in Global." else
        "Experimental: some packs don't show right yet. HD textures made for this game. Applies when the game next starts.", opts.map { it.second }, lines, onPick = { i -> onSet(opts[i].first) }, top = top, bottom = bottom)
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
        Text("Pictures after you play with it", style = JoeyTheme.type.note, color = c.textDim,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((img, label) in listOf(own to "The game's own", pack to shown)) {
            Column(Modifier.weight(1f)) {
                if (img != null) Image(img, contentDescription = label, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(6.dp)))
                else Text("No screenshot yet", style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                Text(label, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Card 2's line for a pack to add (mockup teximport5ad): "An HTS pack in MK64 4K.7z · 11.2 GB", "PNGs in GE PNG.7z · 96 KB · converted after". */
private fun addLine(p: TexPack): String {
    val size = TexPacks.sizeLabel(p.size)
    return when {
        p.archiveUri != null -> archiveKind(p, false) + " · " + size + if (p.takenOut) "" else " · converted after"
        p.htc -> "An HTC pack · $size · converted after"
        p.png -> "A folder of PNGs · $size · converted after"
        else -> "An HTS pack · $size"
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
    val short = need > look.free
    val fit = if (short) TexPacks.fits(look.needs, look.free) else look.packs.indices.toSet()
    val pad = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)
    val no = if (look.old) "Not now" else "Cancel"
    JoeyDialog(onDismiss = onCancel, hints = listOf(Hint("A", "Select"), Hint("B", no)), width = 640.dp) {
        Column {
            if (n == 0) {
                PopupTitle("No texture packs in ${look.name}", "Joey64 adds GLideN64 packs: a .hts, a .htc, a folder of PNGs, or one in a .zip or .7z.")
            } else {
                val they = if (n == 1) "It's" else "They're"
                Text("Add $n ${if (n == 1) "pack" else "packs"} from ${look.name}?", style = JoeyTheme.type.popupTitle, color = c.text, modifier = pad)
                Text(if (short) "Needs ${TexPacks.sizeLabel(need)}, ${TexPacks.sizeLabel(look.free)} free. Free up space" + (if (n > 1 && fit.isNotEmpty()) ", or add the smaller ones." else ".")
                    else "$they copied into Joey64's storage: ${TexPacks.sizeLabel(look.packs.sumOf { it.size })}, ${TexPacks.sizeLabel(look.free)} free. " +
                        "The ${if (look.file) "file" else "folder"} isn't changed, and it can be deleted once ${they.lowercase()} in.",
                    style = JoeyTheme.type.note, color = if (short) c.warn else c.textDim, modifier = pad.padding(bottom = 6.dp))
            }
            for ((i, p) in look.packs.withIndex()) {
                val fits = i in fit
                val game = s.gameFor(p)
                JoeyRow(p.shown, detail = addLine(p) + if (fits) "" else " · doesn't fit", enabled = fits,
                    trailing = { _ -> Text(game?.let(::shortGame) ?: "No game in your library", style = JoeyTheme.type.small,
                        color = if (game != null && fits) c.accent else c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis) }) {}
            }
            if (look.leftOut.isNotEmpty()) Text("Left out: " + look.leftOut.joinToString(" · ") { "${it.first} (${it.second})" },
                style = JoeyTheme.type.note, color = c.warn, modifier = pad.padding(vertical = 6.dp))
            val adding = look.packs.filterIndexed { i, _ -> i in fit }
            if (adding.isNotEmpty()) JoeyRow(when {
                !short -> "Add them"
                adding.size == 1 -> "Add the one that fits"
                else -> "Add the ${adding.size} that fit"
            }, Modifier.initialFocus(true)) { onAdd(adding) }
            JoeyRow(if (n == 0) "OK" else no, Modifier.initialFocus(adding.isEmpty())) { onCancel() }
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
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Back")), width = 560.dp) {
        Column {
            PopupTitle(p.shown, if (p.converts) "For $game · $size in Joey64's storage · added from ${addedFrom(s, p)}"
                else "For $game · $size · read from ${addedFrom(s, p)}")
            if (s.converting(p)) TexConvBar(s, p)
            // Cancel first and focused, B the same (approved texcancel mockup 2026-11-29, "Approve as drawn"; TV audit).
            JoeyRow("Cancel", Modifier.initialFocus(true)) { onDismiss() }
            JoeyRow("Remove this pack", detail = if (p.converts)
                "Deletes Joey64's copy and frees $size. ${p.source} isn't touched, wherever it is."
                else "Games stop using it. ${p.file} isn't touched, wherever it is.") { onRemove() }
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
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 520.dp) {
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
            for ((label, value) in info.lines) Text("$label: $value", style = JoeyTheme.type.small, color = c.textDim,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 2.dp))
            info.bottom?.invoke()
        }
    }
}

/**
 * Global's Texture packs as a popup (Joey 2026-11-29: "it's too long for the side"; approved mockup joey64-notes
 * docs/img/texpopup.png, "Approve as drawn"): the Shader popup's frame, [info] from [texAllPanel]. Left: On, Off, a divider,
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
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Pick"), Hint("B", "Close")), width = 720.dp) {
        Column {
            PopupTitle(info.title, "Global")
            Row(Modifier.weight(1f, fill = false), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                Column(Modifier.weight(1.3f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    for (i in 0 until minOf(4, info.choices.size)) {
                        if (i == 2) com.joeysretro.joey64.launcher.components.PopupDivider()
                        row(i)
                    }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    val first = info.choices.getOrNull(4)
                    com.joeysretro.joey64.launcher.components.SectionLabel((first?.section ?: "Your packs").uppercase())
                    for (i in 4 until info.choices.size) row(i)
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
            // As drawn: the setting in use, "On · <help>" (a pack's name there pushed the help past the line's two lines).
            com.joeysretro.joey64.launcher.components.DescriptionLine(info.choices.firstOrNull { it.on }?.label ?: info.title, info.help)
        }
    }
}

/**
 * Screen 4: pause menu › Game settings › Video › Texture pack, down the right over the paused game (as the Picture panel):
 * Auto · its pack (and each pack when there's more than one) and None. The pack is read when the game starts, so leaving
 * Game settings asks "Restart to use the new settings?" (VideoKey.AT_START). No folder rows: Android's folder picker
 * isn't offered over a paused game.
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
    val s by produceState<TexState?>(null, saveName) { value = withContext(Dispatchers.IO) { readTexState(context, saveName, rescan = false) } }
    val info = s?.let { st -> texGamePanel(context, st, cur, saveName) { v ->
        store.saveGame(saveName, (store.game(saveName) ?: emptyMap()) + (com.joeysretro.joey64.video.VideoKey.TexPack to v)); version++
    } }
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDone, sidePanel = true, width = 300.dp, hints = listOf(Hint("A", "Pick"), Hint("B", "Done"))) {
        Column {
            PopupTitle("Texture pack", "Game settings › Video · This game")
            if (info != null) for ((i, ch) in info.choices.withIndex()) {
                JoeyRow(ch.label, Modifier.initialFocus(ch.on), detail = ch.detail,
                    trailing = if (ch.on) { _ -> PickerTick() } else null) { info.onPick?.invoke(i) }
            }
            Text("Used when the game starts again. Leaving Game settings asks \"Restart to use the new settings?\" as other start-up rows do.",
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
    JoeyDialog(onDismiss = onNotNow, hints = listOf(Hint("A", "Select"), Hint("B", "Not now")), width = 520.dp) {
        Column {
            // What happens, by the pack's kind (queue 5t: a pack in a .zip or .7z is taken out; 5ab's .htc read as a PNG folder here).
            val what = when {
                p.copies -> "The pack (${TexPacks.sizeLabel(p.size)}) is copied into Joey64's storage, "
                p.takenOut -> "The pack in ${p.archive} (${TexPacks.sizeLabel(p.size)}) is taken out into Joey64's storage, "
                p.htc -> "An HTC pack (${TexPacks.sizeLabel(p.size)}) is made into one pack file in Joey64's storage, "
                else -> "A folder of PNGs (${TexPacks.sizeLabel(p.size)}) is made into one pack file in Joey64's storage, "
            }
            PopupTitle(if (p.copies) "Copying ${p.shown}" else if (p.takenOut) "Taking out ${p.shown}" else "Converting ${p.shown}", what +
                "once. It takes a while and keeps going after you leave Joey64. It stops while you play and goes on after. " +
                "Joey64 can show how it's going in your notifications.")
            JoeyRow("Show it in notifications", Modifier.initialFocus(true), detail = "Then Android asks to allow Joey64's notifications.") { onShow() }
            JoeyRow("Not now", detail = if (p.takenOut || p.copies) "It still goes on: Settings › Video › Texture pack shows how far." else "It still converts: Settings › Video › Texture pack shows how far.") { onNotNow() }
        }
    }
}
