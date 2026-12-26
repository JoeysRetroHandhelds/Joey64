package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileCopy.readNBytesCompat
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.ReadOnlySpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import com.joeysretro.joey64.states.StateFormat
import com.joeysretro.joey64.states.StateSlots
import java.io.ByteArrayInputStream

/** An FZ save file of one part ([FzSaves.Part]) in a game's `SramData`. */
data class FzPart(val part: FzSaves.Part, val path: List<String>, val size: Long, val modified: Long)

/** An FZ state: [slot] is the Joey64 slot it goes to (FZ's `.st0` is Slot 1 ... `.st9` Slot 10; its auto save the Auto save state). */
data class FzState(val slot: Int, val path: List<String>, val size: Long, val modified: Long)

/**
 * One game in FZ's GameData: its folder `<header name> <country> <ROM MD5>`, or for a game with only loose files (FZ's
 * flat layout, [FzImport.find]) their GoodName.
 */
data class FzGame(val md5: String, val folder: String, val parts: List<FzPart>, val states: List<FzState>) {
    val saveModified get() = parts.maxOfOrNull { it.modified } ?: 0L
}

/**
 * [root]: the folder the game folders were in, inside the picked one (`GameData`, or the picked folder itself, or one further down).
 * [unmatched]: loose save and state files (FZ's flat layout) no game could be found for, for the log. [loose], [inFolders]:
 * the saves and slot states found loose in GameData and in the games' own folders, for the import record's layout
 * (reports/ImportRecords.fzLayout).
 */
data class FzFound(val root: List<String>, val games: List<FzGame>, val unmatched: List<String> = emptyList(),
                   val loose: Int = 0, val inFolders: Int = 0)

/** What one FZ game gives Joey64: its save ([slot] null) or a state. [saveName]: the game's save name in this library. */
data class FzItem(val game: FzGame, val saveName: String, val kind: DataKind, val slot: Int?) {
    val name get() = if (kind == DataKind.Saves) "$saveName.srm" else StateSlots.fileName(saveName, slot!!)
    val target get() = listOf(kind.dir, name)
    val modified get() = if (kind == DataKind.Saves) game.saveModified else game.states.first { it.slot == slot }.modified
}

/**
 * [playedSeconds]: how long the game has been played in Joey64. The popup starts on FZ's file when it is the newer one, or
 * when Joey64's comes from a short play (under [FzImport.LITTLE_PLAY_S]): a test play's file is always the newer one
 * (fzclash mockup 2026-11-30, a Retroid Duo player whose import kept those). No play at all (a file from
 * RetroArch's import, say) keeps the newer-file rule.
 */
data class FzClash(val item: FzItem, val ours: SpaceEntry, val playedSeconds: Long = 0) {
    val fzFirst get() = item.modified > ours.modified || playedSeconds in 1 until FzImport.LITTLE_PLAY_S
}

/** [notInLibrary]: FZ games whose MD5 no library game has, named on the Found page and left out. */
data class FzPlan(val toCopy: List<FzItem>, val alreadyThere: List<FzItem>, val clashes: List<FzClash>, val notInLibrary: List<FzGame>) {
    val all get() = toCopy + alreadyThere + clashes.map { it.item }
    val saves get() = all.count { it.kind == DataKind.Saves }
    val states get() = all.count { it.kind == DataKind.States }
}

/**
 * Import from M64Plus FZ (mockup 2026-11-13, scratchpad build_fzimport.py / fzimport_all.png). Reads FZ's game
 * data folder: the one set in FZ's Settings › Data › External game data location, or a copy made with Tools › Import/
 * Export Data › Export Game Data (FZ's CopyToSdService copies its GameData folder, as a folder, into the one picked).
 * Either the GameData folder or the one holding it can be picked. Games are matched to the library by the MD5 in each
 * game folder's name (or, in FZ's flat layout, by a loose file's name or state header: [find]); their saves are converted ([FzSaves.toSrm]) and their states unzipped ([FzSaves.stateForCore])
 * and written in RetroArch's state format. Copies only: FZ's folder is read through [ReadOnlySpace].
 */
object FzImport {
    const val GAME_DATA = "GameData"
    private val SLOT = Regex("""\.st(\d)$""", RegexOption.IGNORE_CASE)
    private const val AUTO = ".v2.sav"
    private const val COMPLETE = ".complete"
    /** Under this much play in Joey64 a clash starts on FZ's file ([FzClash.fzFirst]). */
    const val LITTLE_PLAY_S = 600L

    /**
     * Reads FZ's GameData. Each game's folder has SramData (in-game saves), SlotSaves and AutoSaves; with FZ's Settings ›
     * Data › Use flat game data folder structure on, the saves (`<GoodName>.eep`, `.sra`, `.fla`, `.mpk`) and slot states
     * (`<GoodName>.st0`-`.st9`) are loose in GameData itself and only AutoSaves stays in the game's folder (mupen64plus-ae
     * GamePrefs.setGameDirs; 2026-11-30, a Retroid Duo player whose import found only the auto save states). Loose files
     * are read too: a slot state by the ROM MD5 in its header, a save by its name ([looseGame]). [goodNames]: ROM MD5 upper
     * case to the GoodNames FZ names files by ([goodNames] of assets/fznames.tsv). A game with files in both places gets
     * the newest of each part and slot.
     *
     * When the picked folder has no games, the same is looked for in a folder named M64Plus or GameData up to two folders
     * below it ([NamedFolders]). Two such folders with games in both give what the picked folder gave, nothing: which one
     * is played and which is a copy can't be told. A folder with games is never looked at again, so it gives what it always did.
     */
    fun find(fz: FileSpace, goodNames: Map<String, List<String>> = emptyMap()): FzFound {
        val space = fz as? ReadOnlySpace ?: ReadOnlySpace(fz)
        val found = findIn(space, emptyList(), goodNames)
        if (found.games.isNotEmpty()) return found
        return NamedFolders.below(space, setOf("M64Plus", GAME_DATA)).map { findIn(space, it, goodNames) }
            .filter { it.games.isNotEmpty() }.singleOrNull() ?: found
    }

    /** [find] in the folder [base] alone. */
    private fun findIn(space: FileSpace, base: List<String>, goodNames: Map<String, List<String>>): FzFound {
        val top = space.list(base)
        val root = top.firstOrNull { it.isDir && it.name.equals(GAME_DATA, ignoreCase = true) }?.let { base + it.name } ?: base
        val listed = if (root == base) top else space.list(root)
        val dirs = listed.filter { it.isDir }
        val folders = dirs.mapNotNull { d -> FzSaves.romMd5(d.name)?.let { it to d.name } }.toMap()
        val loose = looseFiles(space, root, listed.filter { !it.isDir }, goodNames, folders)
        var inFolders = 0
        val games = dirs.mapNotNull { d ->
            val md5 = FzSaves.romMd5(d.name) ?: return@mapNotNull null
            val at = root + d.name
            val subs = space.list(at).filter { it.isDir }.associateBy { it.name.lowercase() }
            fun files(sub: String) = subs[sub.lowercase()]?.let { s -> space.list(at + s.name).filter { !it.isDir }.map { (at + s.name) to it } } ?: emptyList()
            // Two files of one part (FZ names them after the ROM's name in its database, which can change): the newest.
            val parts = newestParts(files("SramData").mapNotNull { (dir, e) -> FzSaves.Part.of(e.name)?.takeIf { e.size > 0 }?.let { FzPart(it, dir + e.name, e.size, e.modified) } }
                + loose.parts[md5].orEmpty())
            val folderParts = files("SramData").count { (_, e) -> FzSaves.Part.of(e.name) != null && e.size > 0 }
            val folderSlots = files("SlotSaves").mapNotNull { (dir, e) ->
                SLOT.find(e.name)?.let { FzState(it.groupValues[1].toInt() + 1, dir + e.name, e.size, e.modified) }
            }
            inFolders += folderParts + folderSlots.size
            val slots = newestSlots(folderSlots + loose.states[md5].orEmpty())
            // FZ marks a finished auto save with a .complete file beside it; the newest finished one.
            val autoFiles = files("AutoSaves")
            val names = autoFiles.map { it.second.name }.toSet()
            val auto = autoFiles.filter { (_, e) -> e.name.endsWith(AUTO, ignoreCase = true) && e.name + COMPLETE in names }
                .maxByOrNull { (_, e) -> e.name }?.let { (dir, e) -> FzState(StateSlots.AUTO, dir + e.name, e.size, e.modified) }
            val states = (slots + listOfNotNull(auto)).sortedBy { it.slot }
            if (parts.isEmpty() && states.isEmpty()) null else FzGame(md5, d.name, parts, states)
        }
        // Loose files of a game with no folder (FZ makes one when the game starts, but it may have been left out of a copy).
        val onlyLoose = (loose.parts.keys + loose.states.keys).filter { it !in folders }.map { md5 ->
            FzGame(md5, loose.names.getValue(md5), newestParts(loose.parts[md5].orEmpty()), newestSlots(loose.states[md5].orEmpty()).sortedBy { it.slot })
        }
        return FzFound(root, (games + onlyLoose).sortedBy { it.folder.lowercase() }, loose.unmatched,
            loose = loose.parts.values.sumOf { it.size } + loose.states.values.sumOf { it.size }, inFolders = inFolders)
    }

    // Two files of one part or slot (a folder's and a loose one, or two names): the newest.
    private fun newestParts(l: List<FzPart>) = l.groupBy { it.part }.map { (_, p) -> p.maxBy { it.modified } }.sortedBy { it.part.at }
    private fun newestSlots(l: List<FzState>) = l.groupBy { it.slot }.map { (_, p) -> p.maxBy { it.modified } }

    /** The loose files' parts and slot states by ROM MD5, the name each game's were found under, and the files left over. */
    private class Loose(val parts: Map<String, List<FzPart>>, val states: Map<String, List<FzState>>, val names: Map<String, String>, val unmatched: List<String>)

    /**
     * FZ's flat layout's loose files ([find]). A slot state names its ROM's MD5 in its header. A save goes by its name, the
     * core's GoodName for the ROM (main.c get_*_path): first a slot state's name beside it (what this FZ called the game),
     * then `<header name> (unknown rom)` by the game folders' names (the core's name for a ROM not in its list), then
     * [goodNames]. A name that fits several games is taken for the one with a game folder, else left over.
     */
    private fun looseFiles(space: FileSpace, root: List<String>, files: List<SpaceEntry>, goodNames: Map<String, List<String>>,
                           folders: Map<String, String>): Loose {
        val parts = HashMap<String, MutableList<FzPart>>()
        val states = HashMap<String, MutableList<FzState>>()
        val names = HashMap<String, String>()
        val unmatched = ArrayList<String>()
        val fromStates = HashMap<String, MutableSet<String>>()
        for (e in files) {
            val m = SLOT.find(e.name) ?: continue
            val md5 = if (e.size > 0) runCatching { space.openRead(root + e.name)?.use { FzSaves.stateRomMd5(it.buffered()) } }.getOrNull() else null
            if (md5 == null) { unmatched += e.name; continue }
            val name = e.name.substring(0, m.range.first)
            fromStates.getOrPut(name.lowercase()) { HashSet() } += md5
            names.putIfAbsent(md5, name)
            states.getOrPut(md5) { ArrayList() } += FzState(m.groupValues[1].toInt() + 1, root + e.name, e.size, e.modified)
        }
        val fromHeaders = HashMap<String, MutableSet<String>>()
        for ((md5, folder) in folders) headerName(folder, md5)?.let { fromHeaders.getOrPut("$it (unknown rom)".lowercase()) { HashSet() } += md5 }
        val fromList = HashMap<String, MutableSet<String>>()
        for ((md5, l) in goodNames) for (n in l) fromList.getOrPut(n.lowercase()) { HashSet() } += md5
        fun gameOf(name: String): String? {
            for (tier in listOf(fromStates, fromHeaders, fromList)) {
                val md5s = tier[name.lowercase()] ?: continue
                return md5s.singleOrNull() ?: md5s.filter { it in folders }.singleOrNull()
            }
            return null
        }
        for (e in files) {
            val part = FzSaves.Part.of(e.name)?.takeIf { e.size > 0 } ?: continue
            val name = e.name.substring(0, e.name.length - part.ext.length - 1)
            val md5 = gameOf(name)
            if (md5 == null) { unmatched += e.name; continue }
            names.putIfAbsent(md5, name)
            parts.getOrPut(md5) { ArrayList() } += FzPart(part, root + e.name, e.size, e.modified)
        }
        return Loose(parts, states, names, unmatched)
    }

    /** The header name in a game folder's name, `THE MISSING LINK (U) B87B…61` -> `THE MISSING LINK`, or null. */
    internal fun headerName(folder: String, md5: String): String? =
        folder.trim().removeSuffix(md5).removeSuffix(md5.lowercase()).trim().replace(Regex("""\s*\([^()]*\)$"""), "").trim().takeIf { it.isNotEmpty() }

    /** assets/fznames.tsv (devtools/make-fznames.py): ROM MD5 upper case to the GoodNames FZ may name its files by. */
    fun goodNames(lines: Sequence<String>): Map<String, List<String>> = lines.filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { l -> l.split('\t').takeIf { it.size >= 2 && it[0].length == 32 }?.let { it[0].uppercase() to it.drop(1) } }.toMap()

    /**
     * Sorts what [found] has against the library ([saveNames]: ROM MD5 upper case to save name) and Joey64's data folder
     * [joey]. [playSeconds]: ROM MD5 upper case to the game's play time in Joey64, for the clashes.
     */
    fun plan(fz: FileSpace, found: FzFound, saveNames: Map<String, String>, joey: FileSpace, playSeconds: Map<String, Long> = emptyMap()): FzPlan {
        val space = fz as? ReadOnlySpace ?: ReadOnlySpace(fz)
        val toCopy = ArrayList<FzItem>()
        val already = ArrayList<FzItem>()
        val clashes = ArrayList<FzClash>()
        val notIn = ArrayList<FzGame>()
        val there = DataKind.entries.filter { it == DataKind.Saves || it == DataKind.States }
            .associateWith { k -> runCatching { joey.list(listOf(k.dir)) }.getOrDefault(emptyList()).associateBy { it.name } }
        for (g in found.games) {
            val saveName = saveNames[g.md5] ?: run { notIn += g; null } ?: continue
            val items = (if (g.parts.isEmpty()) emptyList() else listOf(FzItem(g, saveName, DataKind.Saves, null))) +
                g.states.map { FzItem(g, saveName, DataKind.States, it.slot) }
            for (item in items) {
                val ours = there.getValue(item.kind)[item.name]
                when {
                    ours == null -> toCopy += item
                    same(space, joey, item) -> already += item
                    else -> clashes += FzClash(item, ours, playSeconds[g.md5] ?: 0)
                }
            }
        }
        return FzPlan(toCopy, already, clashes, notIn)
    }

    /** Whether Joey64's file for [item] already holds what FZ's would give (an earlier import). */
    private fun same(fz: FileSpace, joey: FileSpace, item: FzItem): Boolean = runCatching {
        val ours = joey.openRead(item.target)?.use { it.readBytes() } ?: return false
        if (item.kind == DataKind.Saves) bytesFor(fz, item, ours).contentEquals(ours)
        else StateFormat.unwrap(ours)?.contentEquals(stateFor(fz, item)) == true
    }.getOrDefault(false)

    // Read one byte past the limit so oversized or unbounded streams cannot be mistaken for valid parts.
    private fun readSave(space: FileSpace, path: List<String>, max: Int, reported: Long): ByteArray {
        val buffer = ByteArray(max + 1)
        val count = space.openRead(path)?.use { it.readNBytesCompat(buffer) }
            ?: throw java.io.IOException("save unreadable")
        if (count !in 1..max || (reported > 0 && reported != count.toLong()))
            throw java.io.IOException("invalid save length")
        return buffer.copyOf(count)
    }

    /** Only a new destination starts blank. A merge requires an entire Joey64 save. */
    fun bytesFor(fz: FileSpace, item: FzItem, ours: ByteArray?): ByteArray {
        val parts = item.game.parts.associate { p -> p.part to readSave(fz, p.path, p.part.max, p.size) }
        return FzSaves.toSrm(parts, ours)
    }

    // Providers can alter the file during rename. A read failure must not trigger another
    // write over a potentially newer destination. Keep the prior backup for recovery.
    private fun published(space: FileSpace, path: List<String>, expected: ByteArray): Boolean {
        val buffer = ByteArray(64 * 1024)
        (space.openRead(path) ?: return false).use { input ->
            var offset = 0
            while (offset < expected.size) {
                val n = minOf(buffer.size, expected.size - offset)
                if (input.readNBytesCompat(buffer, 0, n) != n) return false
                for (i in 0 until n) if (buffer[i] != expected[offset + i]) return false
                offset += n
            }
            return input.read() == -1
        }
    }

    private fun stateFor(fz: FileSpace, item: FzItem): ByteArray? {
        val s = item.game.states.first { it.slot == item.slot }
        return fz.openRead(s.path)?.use { FzSaves.stateForCore(it.buffered()) }
    }

    /**
     * Writes [item] into [joey], checked as RetroArch's import writes (a cut-off write leaves the old file whole). [replace]:
     * the user picked FZ's over the file Joey64 has; without it an existing file is left alone. False when FZ's file
     * couldn't be read or isn't one Joey64 can use (a state from a newer FZ, say).
     */
    fun write(fz: FileSpace, joey: FileSpace, item: FzItem, replace: Boolean): Boolean = writeWhy(fz, joey, item, replace) == null

    /**
     * [write], with why it didn't: null when written, else a short reason with no names ("already there", "state not
     * readable", "write failed", or the exception's class), for the import record (report 784: one failed file and no way
     * to know which or why, 2026-12-05).
     */
    fun writeWhy(fz: FileSpace, joey: FileSpace, item: FzItem, replace: Boolean): String? = try {
        val space = fz as? ReadOnlySpace ?: ReadOnlySpace(fz)
        // A pinned state stays: FZ's goes to another slot.
        val place = if (item.kind == DataKind.States && replace) com.joeysretro.joey64.states.StateLabels.placeFor(joey, item.name) else null
        val target = if (place == null) item.target else item.target.dropLast(1) + place.fileName
        val exists = place?.create != true && joey.exists(target)
        if (exists && !replace) "already there"
        else {
            val bytes = if (item.kind == DataKind.Saves) {
                val ours = if (exists) {
                    val size = joey.list(item.target.dropLast(1)).singleOrNull { it.name == item.name }?.size
                        ?: throw java.io.IOException("ambiguous save")
                    if (size > 0 && size != FzSaves.SRM_SIZE.toLong()) throw java.io.IOException("invalid SRM size")
                    readSave(joey, item.target, FzSaves.SRM_SIZE, FzSaves.SRM_SIZE.toLong())
                } else null
                bytesFor(space, item, ours)
            } else stateFor(space, item)?.let { StateFormat.wrap(it) }
            if (bytes == null) "state not readable"
            // Joey64's save replaced: kept in backups/ first (settings audit 2026-12-10, import I1), where Restore a backup lists it.
            else if (exists && item.kind == DataKind.Saves && !com.joeysretro.joey64.saves.SaveBackups.keepAside(joey, item.target.last())) "backup failed"
            else if (exists && item.kind == DataKind.States && !ImportStateBackup.keep(joey, item.name)) "backup failed"
            else if (exists && !FileCopy.writeChecked(ByteArrayInputStream(bytes), joey, target)) "write failed"
            else if (!exists && !FileCopy.createChecked(ByteArrayInputStream(bytes), joey, target)) "already there or write failed"
            else if (!published(joey, target, bytes)) "write failed"
            else {
                joey.setModified(target, item.modified)
                // A state Joey64 had here had its own picture; it isn't of this moment.
                if (item.kind == DataKind.States) runCatching {
                    joey.delete(target.dropLast(1) + (target.last() + ".png"))
                    com.joeysretro.joey64.states.StateLabels.replaced(joey, target.last())
                }
                null
            }
        }
    } catch (e: Exception) { e.javaClass.simpleName.ifEmpty { "error" } }
    catch (e: OutOfMemoryError) { "OutOfMemoryError" } // a huge state: one failed file, not the end of the import (runCatching caught it before 98ba9f95)
}
