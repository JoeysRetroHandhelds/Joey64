package com.joeysretro.joey64.controls

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.ZipNames
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Transfer Pak (paks mockup 2026-11-08, scratchpad build_paks2.py / paks2_mock.png, screens 4-5): the Game Boy
 * games and saves Joey64 offers. They come from the ROM folders' gb and gbc folders (a picked ROMs folder's children,
 * or a picked folder that is itself one of them), the Game Boy folders picked for them (Game Boy folder
 * mockup 2026-11-08, build_gbfolder.py: a ROMs folder, a gb folder, or a saves folder like RetroArch's), or a file
 * picked with Android's picker. At game start the game is
 * copied (unzipped) to cache and the save to Joey64's own folder (files/transferpak/), so the original isn't changed.
 */
object GameBoyFiles {
    private const val TAG = "Joey64GameBoy"
    val GAME_EXTENSIONS = setOf("gb", "gbc")
    val SAVE_EXTENSIONS = setOf("sav", "srm")
    /** RetroArch's folder names (the core's library name) for cores that play Game Boy games, lower case. */
    val GAME_BOY_CORES = setOf("gambatte", "mgba", "sameboy", "gearboy", "tgb dual", "vba-m", "vba next", "doublecherrygb", "emux gb")
    /** Folder names read for Game Boy files (any case). */
    val FOLDER_NAMES = setOf("gb", "gbc", "gameboy", "game boy", "gameboy color", "game boy color", "gameboycolor")

    /** A Game Boy game or save: its document [uri] (as a string, how PlayerSetup keeps it) and file [name]. */
    data class Found(val uri: String, val name: String)

    /** "Pokémon Gold (USA)" from "Pokémon Gold (USA).gbc" or ".zip". */
    fun title(name: String) = name.substringBeforeLast('.')

    fun isGame(name: String): Boolean = name.substringAfterLast('.', "").lowercase().let { it in GAME_EXTENSIONS || it == "zip" }
    fun isSave(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in SAVE_EXTENSIONS

    /** True for the gb / gbc folders Joey64 reads. */
    fun isGameBoyFolder(name: String) = name.trim().lowercase() in FOLDER_NAMES

    /**
     * The save that goes with [game] by default: one in [saves] with the same title, .sav first, then .srm. Null: none
     * (the game starts with a new save).
     */
    fun saveFor(game: Found, saves: List<Found>): Found? {
        val t = title(game.name)
        return saves.filter { title(it.name).equals(t, ignoreCase = true) }.minByOrNull { if (it.name.endsWith(".sav", true)) 0 else 1 }
    }

    /**
     * Which folders of a picked folder are read for Game Boy files, by name ("" is the picked folder itself): itself when
     * it's a gb or gbc folder; else its gb and gbc folders. A Game Boy folder ([gbFolder]: picked for Game Boy games or
     * saves, Game Boy folder mockup 2026-11-08, scratchpad build_gbfolder.py) with neither, like RetroArch's
     * saves folder: itself and its Game Boy cores' folders (RetroArch sorts saves by core: saves/Gambatte). Other cores'
     * folders are left out: their games can share a Game Boy game's name (Mario Golf (USA) on the N64, Thor 2026-11-08).
     */
    fun foldersToRead(pickedName: String, childFolders: List<String>, gbFolder: Boolean): List<String> {
        if (isGameBoyFolder(pickedName)) return listOf("")
        val gb = childFolders.filter(::isGameBoyFolder)
        return when {
            gb.isNotEmpty() -> gb
            gbFolder -> listOf("") + childFolders.filter { it.trim().lowercase() in GAME_BOY_CORES }
            else -> emptyList()
        }
    }

    /**
     * True when [save] is named like the game titled [gameTitle]: the same name, or the same name and more (RetroArch's
     * "(1)" copies, Syncthing's ".sync-conflict-..." ones). Any case.
     */
    fun namedLike(save: String, gameTitle: String): Boolean {
        if (!save.startsWith(gameTitle, ignoreCase = true)) return false
        return save.length > gameTitle.length && save[gameTitle.length] in ". "
    }

    /** Where a found file is: the picked folder ([tree], a tree URI) and the folder in it ([sub], "" for the folder itself). */
    data class From(val tree: String, val sub: String)

    /** A Game Boy folder's share of a scan, for the Game Boy folders page. [readable] false: it can't be read now. */
    data class Place(val games: Int, val gameFolders: List<String>, val saves: Int, val saveFolders: List<String>, val readable: Boolean)

    /** What [scan] found: games and saves by name, where each one is (by URI) and each picked folder's share. */
    data class Scan(val games: List<Found>, val saves: List<Found>, val from: Map<String, From>, val places: Map<String, Place>)

    /**
     * Games and saves in [trees] (the ROM folders) and [gbTrees] (the Game Boy folders), read as [foldersToRead] says.
     * A .zip counts as a game only when it holds a .gb/.gbc. Saves from a folder that isn't a gb or gbc folder (a saves
     * folder holds every system's saves) count only when named like a game found ([namedLike]).
     */
    fun scan(context: Context, trees: List<Uri>, gbTrees: List<Uri> = emptyList()): Scan {
        class Hit(val f: Found, val from: From, val gbDir: Boolean)
        val games = ArrayList<Hit>(); val saves = ArrayList<Hit>()
        val unreadable = HashSet<String>()
        for ((tree, gbFolder) in trees.map { it to false } + gbTrees.map { it to true }) {
            // An imported folder is a hint. Require an exact persisted read grant before contacting
            // its provider. The listing below also has to succeed (revoked grant or missing card).
            if (gbFolder && !try {
                    com.joeysretro.joey64.launcher.storage.RomFolders.stillReadable(context, tree)
                } catch (_: SecurityException) { false }) {
                unreadable += tree.toString()
                continue
            }
            val root = try { DocumentsContract.getTreeDocumentId(tree) } catch (e: Exception) { unreadable += tree.toString(); continue }
            val rootName = root.substringAfter(':', "").substringAfterLast('/')
            val children = list(context, tree, root)
            if (children == null) { unreadable += tree.toString(); continue }
            val dirs = children.filter { it.isDir }
            for (sub in foldersToRead(rootName, dirs.map { it.name }, gbFolder)) {
                val dirId = if (sub.isEmpty()) root else dirs.first { it.name == sub }.docId
                val gbDir = isGameBoyFolder(sub.ifEmpty { rootName })
                for (c in (if (sub.isEmpty()) children else list(context, tree, dirId).orEmpty())) {
                    if (c.isDir) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.docId).toString()
                    val from = From(tree.toString(), sub)
                    when {
                        isSave(c.name) -> saves += Hit(Found(uri, c.name), from, gbDir)
                        // Zips only in gb folders: anywhere else they're other systems' games, and each is opened to look.
                        isGame(c.name) && (!c.name.endsWith(".zip", true) || (gbDir && zipHasGame(context, Uri.parse(uri)))) ->
                            games += Hit(Found(uri, c.name), from, gbDir)
                    }
                }
            }
        }
        val titles = games.map { title(it.f.name) }
        val keptSaves = saves.filter { h -> h.gbDir || titles.any { namedLike(h.f.name, it) } }
        val byName = compareBy<Found, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val from = (games + keptSaves).associate { it.f.uri to it.from }
        val places = (trees + gbTrees).map { it.toString() }.distinct().associateWith { t ->
            val g = games.filter { it.from.tree == t }; val sv = keptSaves.filter { it.from.tree == t }
            Place(g.distinctBy { it.f.uri }.size, g.map { it.from.sub }.filter { it.isNotEmpty() }.distinct(),
                sv.distinctBy { it.f.uri }.size, sv.map { it.from.sub }.filter { it.isNotEmpty() }.distinct(), t !in unreadable)
        }
        return Scan(games.map { it.f }.distinctBy { it.uri }.sortedWith(byName), keptSaves.map { it.f }.distinctBy { it.uri }.sortedWith(byName),
            from, places)
    }

    /** The file name of a document (a picked file), or null. */
    fun nameOf(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) { null }

    private class Child(val docId: String, val name: String, val isDir: Boolean)

    private fun list(context: Context, tree: Uri, docId: String): List<Child>? = try {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        context.contentResolver.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE),
            null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(Child(c.getString(0), c.getString(1) ?: continue, c.getString(2) == Document.MIME_TYPE_DIR)) }
        }
    } catch (e: Exception) { JLog.w(TAG, "can't list $docId in $tree: $e"); null }

    private fun zipHasGame(context: Context, uri: Uri): Boolean = try {
        context.contentResolver.openInputStream(uri)?.use { hasGame(it) } ?: false
    } catch (e: Exception) { false }

    private fun hasGame(zip: java.io.InputStream) = ZipInputStream(zip.buffered(), ZipNames).use { z ->
        generateSequence { z.nextEntry }.any { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in GAME_EXTENSIONS }
    }

    /**
     * Copies the game at [uri] to [out] (the .gb/.gbc inside a .zip); returns the file written, named as the game
     * (the core names nothing after it, but the log does), or null when it can't be read.
     */
    fun copyGame(context: Context, uri: String, name: String, outDir: File): File? = try {
        outDir.mkdirs(); outDir.listFiles()?.forEach { it.delete() }
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { s ->
            if (name.endsWith(".zip", true)) ZipInputStream(s.buffered(), ZipNames).use { z ->
                var e = z.nextEntry
                while (e != null && (e.isDirectory || e.name.substringAfterLast('.', "").lowercase() !in GAME_EXTENSIONS)) e = z.nextEntry
                e?.let { entry -> File(outDir, leaf(entry.name)).also { f -> f.outputStream().use { Capped.copy(z, it, Capped.PICKED_FILE, "The Game Boy game") } } }
            } else File(outDir, leaf(name)).also { f -> f.outputStream().use { Capped.copy(s, it, Capped.PICKED_FILE, "The Game Boy game") } }
        }
    } catch (e: Exception) { JLog.e(TAG, "can't copy the Game Boy game $name: $e"); null }

    /**
     * Whether a start would put the Game Boy game [game] in the Transfer Pak, without copying anything: the game opens, and so does
     * the picked [save] when no copy of it ([copy]) is here yet. A start whose copy fails plays with the pak empty.
     */
    internal fun goesIn(game: String, name: String, save: String?, copy: File, open: (String) -> java.io.InputStream?): Boolean {
        fun opens(uri: String, check: (java.io.InputStream) -> Boolean) = try { open(uri)?.use(check) ?: false } catch (e: Exception) { false }
        return opens(game) { !name.endsWith(".zip", true) || hasGame(it) } && (save == null || copy.exists() || opens(save) { true })
    }

    /** Whether any player's Transfer Pak gets a Game Boy game at the next start ([goesIn]). Reads files: off the main thread. */
    fun anyGoesIn(context: Context, players: List<PlayerSetup>): Boolean {
        val tags = tagsFor(players, keptTags(context))
        return players.withIndex().any { (i, p) ->
            val game = p.gbGame
            p.pak == Pak.Transfer && game != null && goesIn(game.uri, game.name, p.gbSave?.uri, File(File(context.filesDir, "saves"), saveFileFor(game.name, tags[i]))) {
                context.contentResolver.openInputStream(Uri.parse(it))
            }
        }
    }

    /**
     * The last part of [name] (from the controls file, or a zip entry's), so the copy stays in its folder: a hand-edited
     * or restored controls file can hold any name (code audit 3, p4 L6).
     */
    private fun leaf(name: String) = name.substringAfterLast('/').substringAfterLast('\\').takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: "game.gb"

    /**
     * The Transfer Pak copy's old name (before 2026-12-12): after the N64 game, `<saveName>.gb.sav`, `.p<n>.gb.sav` for
     * players 2-4. [saveCopy] moves it to [saveFileFor]'s name at the next start.
     */
    fun saveFileName(saveName: String, player: Int = 1) = "${tag(saveName, player)}.gb.sav"
    private fun tag(saveName: String, player: Int) = if (player <= 1) saveName else "$saveName.p$player"

    /** Where the Game Boy copies go in `saves/` (and the data folder's saves/): their own folder, so no name is an N64 save's. */
    const val COPY_DIR = "transferpak"

    /**
     * The Game Boy save copy's path in `saves/` (2026-12-12: a Game Boy save played in Stadium's GB Tower never reached
     * RetroArch's Gambatte save under the N64-named copy): "transferpak/<Game Boy game>.srm", the Game Boy game's own name
     * as RetroArch names its save (a zip's own name, as RetroArch does), in a folder of its own so it can never be an N64
     * game's save RAM (Perfect Dark (USA) is both). Stadium 1 and 2 share it as they would the cartridge, and it copies to
     * and from RetroArch's Gambatte folder as it is. [tagAs] is 1 for the game's own name; a port whose Game Boy game an
     * earlier port also has gets its number, "<game>.p<n>.srm" (one cartridge can't be in two paks; [saveTags]).
     */
    fun saveFileFor(gameName: String, tagAs: Int = 1): String = "$COPY_DIR/${tag(baseOf(gameName), tagAs)}.srm"

    private fun baseOf(gameName: String): String {
        val file = leaf(gameName)
        return if ('.' in file.drop(1)) file.substringBeforeLast('.') else file
    }

    /**
     * Each port's [saveFileFor] tag from its Game Boy game's name (null: none): 1, so the copy has the game's own name and
     * goes to Gambatte as it is (one player trading between Yellow and Blue), unless another port already has that name,
     * then the port's number (two players each with their own copy of Pokemon Red). [kept] is the tag each port was given
     * before in this N64 game ([keptTags], keyed by [portKey]): a port keeps it while no other port holds that name, so
     * player 2's "Blue.p2" stays theirs when player 1 picks another game (it went to player 1's old "Blue" before).
     * Names are told apart by the file they end up at ([copyKey]): a Game Boy game named "Blue.p2" has the same one as
     * player 2's copy of "Blue", and the two overwrote each other.
     */
    fun saveTags(games: List<String?>, kept: Map<String, Int> = emptyMap()): List<Int> {
        val used = HashSet<String>()
        val tags = IntArray(games.size) { 1 }
        val done = BooleanArray(games.size)
        // Ports given a name before first, so a port newly on the same game never takes it from them. Of two noted with one
        // file (before it was told by the file), the game whose own name it is keeps it.
        fun keep(own: Boolean) = games.forEachIndexed { i, g ->
            val k = g?.let { kept[portKey(i + 1, it)] } ?: return@forEachIndexed
            if ((k == 1) == own && used.add(copyKey(baseOf(g), k))) { tags[i] = k; done[i] = true }
        }
        keep(own = true); keep(own = false)
        // A name a note still gives another port (one not playing that game now) stays theirs: P1's old Blue isn't handed to
        // a player newly on Blue while P1 plays Red, or P1 would come back to Blue on another copy and they'd have P1's.
        val held = HashSet<String>()
        for ((k, t) in kept) held += copyKey(k.substringAfter('\t'), t)
        games.forEachIndexed { i, g ->
            if (g == null || done[i]) return@forEachIndexed
            val b = baseOf(g)
            // The plain name, else the port's number (port 1's number is the plain name), else the first free one.
            tags[i] = ((listOf(1, i + 1) + (2..8)).firstOrNull { copyKey(b, it) !in held && copyKey(b, it) !in used }
                ?: generateSequence(i + 1 + 8) { it + 1 }.first { copyKey(b, it) !in used }).also { used.add(copyKey(b, it)) }
        }
        return tags.toList()
    }

    /** The file a Game Boy game named [base] with [tagAs] is kept in, as every storage tells names apart (some ignore the case). */
    private fun copyKey(base: String, tagAs: Int) = tag(base, tagAs).lowercase()

    /** [saveTags]' key for a port and its Game Boy game. */
    internal fun portKey(port: Int, gameName: String) = "$port\t${baseOf(gameName).lowercase().replace('\t', ' ').replace('\n', ' ')}"

    /** Each port's Transfer Pak tag for [players] ([saveTags] over the ports with a Transfer Pak and a Game Boy game). */
    fun tagsFor(players: List<PlayerSetup>, kept: Map<String, Int> = emptyMap()): List<Int> =
        saveTags(players.map { p -> p.gbGame?.name?.takeIf { p.pak == Pak.Transfer } }, kept)

    /**
     * saves/transferpak/ports.txt: "port, Game Boy game, tag, time" lines, the copy name each port was last given
     * ([saveTags]). Every N64 game's, as the copies are (Stadium 1 and 2 share them); beside the copies so backups and
     * data-folder moves carry it, and merged with the data folder's (newest line wins) so another device names them alike.
     */
    const val PORTS = "ports.txt"

    internal data class PortNote(val tag: Int, val at: Long)

    internal fun parsePorts(text: String?): Map<String, PortNote> = text.orEmpty().lines().mapNotNull { l ->
        val p = l.split('\t')
        val tag = p.getOrNull(2)?.toIntOrNull()
        if (p.size == 4 && tag != null && tag in 1..8) "${p[0]}\t${p[1]}" to PortNote(tag, p[3].toLongOrNull() ?: 0L) else null
    }.toMap()

    /** [a] and [b] together: each port and game's newest line, and of the lines naming one copy only the newest. */
    internal fun mergePorts(a: Map<String, PortNote>, b: Map<String, PortNote>): Map<String, PortNote> {
        val all = HashMap(a)
        for ((k, v) in b) if ((all[k]?.at ?: Long.MIN_VALUE) < v.at) all[k] = v
        val holder = HashMap<String, Pair<String, PortNote>>()
        for ((k, v) in all) {
            val copy = copyKey(k.substringAfter('\t'), v.tag)
            val h = holder[copy]
            if (h == null || h.second.at < v.at || (h.second.at == v.at && h.first > k)) holder[copy] = k to v
        }
        return holder.values.associate { it }.toSortedMap()
    }

    internal fun portsText(m: Map<String, PortNote>) = m.entries.joinToString("") { "${it.key}\t${it.value.tag}\t${it.value.at}\n" }

    private fun portsFile(saves: File) = File(File(saves, COPY_DIR), PORTS)

    private class PortsUnreadable : Exception()

    /** The local notes' text, null when there are none; throws [PortsUnreadable] when they're there but can't be read (never written over then). */
    private fun readPorts(f: File): String? = if (!f.exists()) null else try { f.readText() } catch (e: Exception) {
        JLog.w(TAG, "Transfer Pak names: can't read ${f.name}, left as it is: $e"); throw PortsUnreadable()
    }

    /** The tags ports were given before, for [saveTags]. */
    fun keptTags(context: Context): Map<String, Int> = keptTagsIn(File(context.filesDir, "saves"))

    internal fun keptTagsIn(saves: File): Map<String, Int> =
        parsePorts(try { portsFile(saves).takeIf { it.exists() }?.readText() } catch (e: Exception) { null }).mapValues { it.value.tag }

    /** Notes the tags this start gave ([games] by port, null: none); another port's note for the same copy goes. */
    fun keepTags(context: Context, games: List<String?>, tags: List<Int>, now: Long = System.currentTimeMillis()) =
        keepTagsIn(File(context.filesDir, "saves"), games, tags, now)

    internal fun keepTagsIn(saves: File, games: List<String?>, tags: List<Int>, now: Long = System.currentTimeMillis()) {
        val f = portsFile(saves)
        val text = try { readPorts(f) } catch (e: PortsUnreadable) { return }
        val had = parsePorts(text)
        // After every time in the file, so a device whose clock is behind still counts as the newest here.
        val at = maxOf(now, (had.values.maxOfOrNull { it.at } ?: 0L) + 1)
        val mine = games.withIndex().filter { it.value != null }.associate { portKey(it.index + 1, it.value!!) to PortNote(tags[it.index], at) }
        if (mine.isEmpty() || mine.all { (k, v) -> had[k]?.tag == v.tag }) return
        writePorts(f, mergePorts(had, mine))
    }

    /** A backup's [restored] notes over [existing] (the data folder's) and [local] (the working copy's): its lines win, timed after every line there. */
    internal fun restoredPorts(restored: String, existing: String?, local: String?, now: Long): String {
        val base = mergePorts(parsePorts(existing), parsePorts(local))
        val at = maxOf(now, (base.values.maxOfOrNull { it.at } ?: 0L) + 1)
        return portsText(mergePorts(base, parsePorts(restored).mapValues { PortNote(it.value.tag, at) }))
    }

    /**
     * Restores a backup's notes ([restored]) into [data]'s saves/transferpak/ports.txt and the working copy's in [saves]: its
     * names win over newer lines here (else the next sync's newest-wins kept today's names for the restored copies). False
     * when the data folder's can't be written.
     */
    fun restorePorts(saves: File, data: com.joeysretro.joey64.launcher.storage.FileSpace, restored: String, now: Long = System.currentTimeMillis()): Boolean {
        val path = listOf(com.joeysretro.joey64.launcher.storage.DataKind.Saves.dir, COPY_DIR, PORTS)
        val f = portsFile(saves)
        val existing = try { data.openRead(path)?.use { it.readBytes().decodeToString() } } catch (e: Exception) { null }
        val local = try { readPorts(f) } catch (e: PortsUnreadable) { null }
        val text = restoredPorts(restored, existing, local, now)
        if (!com.joeysretro.joey64.launcher.storage.FileCopy.writeChecked(text.toByteArray().inputStream(), data, path)) return false
        writePorts(f, parsePorts(text))
        return true
    }

    private fun writePorts(f: File, m: Map<String, PortNote>) {
        try {
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(portsText(m))
            if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
        } catch (e: Exception) { JLog.e(TAG, "can't note the Transfer Pak names: $e") }
    }

    /**
     * The working copy's notes and the data folder's [space] merged into both (before a start's pull, so its names come
     * from both devices' notes, and with each push). Each side is written only when it changes.
     */
    fun syncPorts(saves: File, space: com.joeysretro.joey64.launcher.storage.FileSpace) {
        val path = listOf(com.joeysretro.joey64.launcher.storage.DataKind.Saves.dir, COPY_DIR, PORTS)
        val f = portsFile(saves)
        try {
            val here = try { readPorts(f) } catch (e: PortsUnreadable) { return }
            var readable = true
            val there = try { space.openRead(path)?.use { it.readBytes().decodeToString() } } catch (e: Exception) { readable = false; null }
            if (here == null && there == null) return
            val m = portsText(mergePorts(parsePorts(here), parsePorts(there)))
            if (m != here) writePorts(f, parsePorts(m))
            // The folder's is written only after it was read, or when it's surely not there (a read that failed, or a stale
            // listing, would write this device's lines over another device's).
            // Not read (none listed): only created, never replacing one a stale listing missed.
            val fc = com.joeysretro.joey64.launcher.storage.FileCopy
            if (m != there && readable) {
                val ok = if (there != null) fc.writeChecked(m.toByteArray().inputStream(), space, path)
                    else fc.createChecked(m.toByteArray().inputStream(), space, path)
                if (!ok) JLog.w(TAG, "Transfer Pak names: the data folder's not written (${if (there == null) "one is there now" else "can't write"})")
            }
        } catch (e: Exception) { JLog.w(TAG, "Transfer Pak names: can't sync with the data folder: $e") }
    }

    /**
     * Each port's Game Boy save copy path in `saves/` for [players] (null: no Transfer Pak game). The one place the
     * game start ([saveCopy]'s name) and the data folder's sync (DataFolders) get the names from, so they can't differ.
     */
    fun copyNames(players: List<PlayerSetup>, kept: Map<String, Int> = emptyMap()): List<String?> {
        val tags = tagsFor(players, kept)
        return players.mapIndexed { i, p -> p.gbGame?.takeIf { p.pak == Pak.Transfer }?.let { saveFileFor(it.name, tags[i]) } }
    }

    /** [saveFileFor]'s bookkeeping tag in files/transferpak (its pick, kept copies, the copy one back). */
    private fun tagOf(file: String) = file.substringAfterLast('/').removeSuffix(".gb.sav").removeSuffix(".srm")

    /**
     * Joey64's own copy of the Game Boy save for a play of [saveName] (the N64 game) with the Game Boy game [gameName]:
     * files/saves/<[saveFileFor]>, with the save RAM, so it goes with the data folder (SrmSync), its moves and backups.
     * The picked save ([save], a document URI, or New save) is copied in when it isn't the one the copy came from
     * (files/transferpak/gb/<game>.source says which; the copy played until then is kept for its pick); New save starts a
     * blank one, unless that pick's kept copy comes back. A copy with no note is kept as this pick's. Returns the copy's path, or null
     * when the picked save couldn't be read or the copy written (code audit 3, M8: it was marked copied anyway, and the old
     * copy played, another game's save maybe, with no word): then nothing changed, and the next start tries again.
     * [moved] is told the old name when the N64-named copy moved to the Game Boy game's name (SrmSync drops the data
     * folder's copy of it).
     */
    fun saveCopy(context: Context, saveName: String, gameName: String, save: String?, player: Int = 1, tagAs: Int = player, moved: (String) -> Unit = {}): File? =
        saveCopyIn(File(context.filesDir, "transferpak"), File(context.filesDir, "saves"), saveName, gameName, save, player, tagAs,
            open = { context.contentResolver.openInputStream(Uri.parse(it)) }, modifiedOf = { modified(context, it) }, sizeOf = { size(context, it) }, moved = moved,
            aside = { f, copyName -> com.joeysretro.joey64.saves.SaveBackups.keepAside(com.joeysretro.joey64.launcher.storage.DataFolders.current(context).space, copyName, from = f) })

    /** [saveCopy] on [dir] (files/transferpak) and [saves] (files/saves), reading a picked save through [open] (unit tests). */
    internal fun saveCopyIn(dir: File, saves: File, saveName: String, gameName: String, save: String?, player: Int, tagAs: Int,
                            open: (String) -> java.io.InputStream?, modifiedOf: (String) -> Long, sizeOf: (String) -> Long, moved: (String) -> Unit = {},
                            aside: (File, String) -> Boolean = { _, _ -> false }): File? = try {
        dir.mkdirs(); saves.mkdirs()
        val name = saveFileFor(gameName, tagAs)
        val copy = File(saves, name).also { it.parentFile?.mkdirs() }
        val t = tagOf(name)
        // The Game Boy copies' bookkeeping has its own folder too: a Game Boy name can be an N64 game's (its old entries).
        val book = File(dir, "gb").apply { mkdirs() }
        // Built 2026-11-08 with the copy in files/transferpak/<saveName>.sav: moved once (to the old name, moved on below).
        val old = File(saves, saveFileName(saveName, player))
        if (player <= 1) File(dir, "$saveName.sav").let { o -> if (o.exists() && !old.exists() && !o.renameTo(old)) { o.copyTo(old); o.delete() } }
        val from = save ?: "new"
        // A copy set aside goes to the data folder's save backups as "<game> (Transfer Pak) <stamp>.srm" (SaveBackups.keepAside,
        // under the Game Boy copy's name [copyName]); only when that can't be written, as "<tag>.replaced-<time>.sav" in [into].
        fun setAside(f: File, copyName: String, into: File, tagHere: String): String {
            if (aside(f, copyName)) return "in the save backups"
            val r = File(into, "$tagHere.replaced-${System.currentTimeMillis()}.sav"); f.copyTo(r, true)
            return "in transferpak/${if (into == book) "gb/" else ""}${r.name}"
        }
        if (old.exists()) moveOld(dir, book, old, tag(saveName, player), copy, t, from, ::setAside)?.let { moved(it) }
        val source = File(book, "$t.source")
        // A copy here with no note (pulled from the data folder, restored from a backup, a fresh install) is the progress
        // to play: it's noted as this start's pick's, never seeded again over (it could be another device's).
        // A picked file changed after that copy (the user's own newer save) still comes in, through the seeding below.
        if (copy.exists() && !source.exists()) {
            if (save != null && modifiedOf(save) > copy.lastModified()) {
                // Kept aside too (prev.sav is one back only): it may be another device's progress.
                val where = setAside(copy, name, book, t)
                JLog.i(TAG, "Game Boy save: ${copy.name} came with no note; the picked file is newer, it comes in (the copy kept $where)")
            }
            else { source.writeText(from); JLog.i(TAG, "Game Boy save: ${copy.name} came with no note, kept as this pick's") }
        }
        val was = source.takeIf { it.exists() }?.readText()
        // Stadium 1 and 2 share the copy but each keeps its own pick: the copy is seeded again only when this N64 game's own
        // pick changed since it last played (or, first time, when it differs and isn't New save), not because the other
        // game was seeded from another file.
        val mineFile = File(book, "$t.pick-${keyOf(saveName)}")
        val mine = mineFile.takeIf { it.exists() }?.readText()
        val keepShared = copy.exists() && was != null && was != from && (mine == from || (mine == null && from == "new"))
        if (keepShared) JLog.i(TAG, "Game Boy save: the shared copy plays on (seeded by another N64 game's pick)")
        if (was != from && !keepShared) {
            // Each pick keeps the copy played with it (code audit 4, D-M2: switching away and back read the picked file
            // again, and the progress made since was lost): <t>.kept/<key>.sav, with the time it was last played.
            val kept = File(book, "$t.kept").apply { mkdirs() }
            // Kept copies from before the Game Boy names stay in the N64-named folder (one per pick, of whichever Game Boy
            // game it was): a file pick's is looked up there too (New save's can't be told apart by game).
            val oldKept = File(dir, "${tag(saveName, player)}.kept")
            val back = File(kept, keyOf(from) + ".sav").takeIf { it.exists() || from == "new" }
                ?: File(oldKept, keyOf(from) + ".sav").takeIf { it.exists() } ?: File(kept, keyOf(from) + ".sav")
            // That copy comes back unless the picked file changed after it (played in another emulator meanwhile).
            val useKept = back.exists() && (save == null || back.lastModified() >= modifiedOf(save))
            // The picked save is read whole first, all the bytes its own size says: a read that fails or ends early changes
            // nothing and notes nothing, so the next start tries again.
            val tmp = File(book, "$t.sav.tmp")
            if (useKept) back.copyTo(tmp, true).setLastModified(back.lastModified())
            else if (save != null) {
                val input = open(save) ?: throw java.io.IOException("no stream")
                val read = input.use { s -> tmp.outputStream().use { s.copyTo(it) } }
                val size = sizeOf(save)
                if (size <= 0 || read != size) throw java.io.IOException("$read of $size bytes read")
            }
            // The copy played until now isn't lost: it stays as <t>.prev.sav (one back), and as its pick's kept copy.
            if (copy.exists()) {
                copy.copyTo(File(book, "$t.prev.sav"), true)
                if (was != null) copy.copyTo(File(kept, keyOf(was) + ".sav"), true).setLastModified(copy.lastModified())
            }
            if (!useKept && save == null) { copy.delete(); tmp.delete() }
            else if (!tmp.renameTo(copy)) { tmp.copyTo(copy, true); tmp.delete() }
            if (useKept) JLog.i(TAG, "Game Boy save: back to the copy played with this pick")
            if (useKept && back.parentFile != kept) back.delete()
            source.writeText(from)
        }
        mineFile.writeText(from)
        copy
    } catch (e: Exception) {
        JLog.e(TAG, "can't copy the Game Boy save $save: $e")
        File(File(dir, "gb"), "${tagOf(saveFileFor(gameName, tagAs))}.sav.tmp").delete()
        null
    }

    /**
     * The N64-named copy [old] (bookkeeping [oldTag] in [dir]) goes to [copy] (bookkeeping [t] in [book]) when it was
     * played with this start's pick [pick], or no pick was noted (then [pick] is noted for it, so the start doesn't seed
     * the copy again over it). One played with another pick is another Game Boy game's maybe: it goes to the N64-named
     * kept folder under that pick and comes back when that pick does (saveCopy). When both exist (Stadium 1 and 2 each
     * had their own copy of one Game Boy game) the newer plays on; the other is kept under its own pick when that isn't
     * the winner's ([book]'s kept folder, so each N64 game's own pick brings its progress back), else it stays as
     * set aside through [setAside] (the save backups, else "<tag>.replaced-<time>.sav"). The N64-named kept folder stays
     * where it is. Returns [old]'s name once moved.
     */
    private fun moveOld(dir: File, book: File, old: File, oldTag: String, copy: File, t: String, pick: String,
                        setAside: (File, String, File, String) -> String): String? {
        val copyName = COPY_DIR + "/" + copy.name
        val oldSource = File(dir, "$oldTag.source")
        val playedWith = oldSource.takeIf { it.exists() }?.readText()
        // An old copy turning up after this one moved (pulled from a device still on the old name, a restored backup) has
        // no note any more: it joins only the copy the first one went to, never another Game Boy game picked since.
        val movedTo = File(dir, "$oldTag.moved").takeIf { it.exists() }?.readText()
        if (playedWith == null && movedTo != null && movedTo != copy.name) {
            val where = setAside(old, if (movedTo.endsWith(".srm")) "$COPY_DIR/$movedTo" else copyName, dir, oldTag); old.delete()
            JLog.i(TAG, "Game Boy save: ${old.name} came back after moving to $movedTo, not ${copy.name}: $where")
            return old.name
        }
        // [f] kept for [with]'s pick in [keptDir], unless one kept there is newer (then aside as replaced).
        fun keepFor(with: String, keptDir: File, f: File): String {
            val at = f.lastModified()
            val to = File(keptDir.apply { mkdirs() }, keyOf(with) + ".sav")
            return if (to.exists() && to.lastModified() >= at) {
                setAside(f, copyName, dir, oldTag)
            } else { f.copyTo(to, true); to.setLastModified(at); "kept for its own pick" }
        }
        fun aside(f: File): String = setAside(f, copyName, dir, oldTag)
        val note: String
        val copySource = File(book, "$t.source")
        val was = copySource.takeIf { it.exists() }?.readText()
        if (playedWith != null && playedWith != pick) {
            note = " (another pick's) " + if (playedWith == "new") aside(old) else keepFor(playedWith, File(dir, "$oldTag.kept"), old)
            old.delete(); oldSource.delete()
            // Never reached a copy: an old copy turning up later joins none (see movedTo above).
            File(dir, "$oldTag.moved").writeText("(kept for its own pick)")
            JLog.i(TAG, "Game Boy save: ${old.name}$note")
            return old.name
        } else {
            val with = playedWith ?: pick
            if (!copy.exists() || old.lastModified() > copy.lastModified()) {
                if (copy.exists()) { if (was != null && was != "new" && was != with) keepFor(was, File(book, "$t.kept"), copy) else aside(copy) }
                val at = old.lastModified()
                if (!old.renameTo(copy)) { old.copyTo(copy, true); old.delete() }
                copy.setLastModified(at)
                copySource.writeText(with); oldSource.delete()
                File(dir, "$oldTag.prev.sav").takeIf { it.exists() }?.let { it.copyTo(File(book, "$t.prev.sav"), true); it.delete() }
                note = " moved to ${copy.name}"
            } else {
                // The newer copy plays on. With no note it's noted as this pick's, and the older one goes aside (kept
                // under the same pick it would come back over the newer one).
                if (was == null) copySource.writeText(with)
                note = " not moved, the newer ${copy.name} plays on; the old one " +
                    if (was != null && with != "new" && with != was) keepFor(with, File(book, "$t.kept"), old) else aside(old)
                old.delete(); oldSource.delete()
            }
        }
        File(dir, "$oldTag.moved").writeText(copy.name)
        JLog.i(TAG, "Game Boy save: ${old.name}$note")
        return old.name
    }

    /** A file name for a pick ("new" or a document URI). */
    private fun keyOf(from: String) =
        java.security.MessageDigest.getInstance("SHA-1").digest(from.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    /** The picked document's last change (ms), 0 when the provider doesn't say. */
    internal fun pickedModified(uri: String, documentTime: () -> Long): Long = try {
        if (uri.startsWith("file:")) File(java.net.URI(uri)).takeIf { it.isFile }?.lastModified() ?: 0L
        else documentTime()
    } catch (e: Exception) { 0L }

    private fun modified(context: Context, uri: String): Long = pickedModified(uri) {
        context.contentResolver.query(Uri.parse(uri), arrayOf(Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
    }

    /** The picked document's size as the provider gives it, or the open file; 0 when neither does. */
    private fun size(context: Context, uri: String): Long = pickedSize(uri,
        { context.contentResolver.query(Uri.parse(uri), arrayOf(Document.COLUMN_SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L },
        { context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { it.statSize } ?: 0L })

    internal fun pickedSize(uri: String, listed: () -> Long, opened: () -> Long): Long {
        fun of(size: () -> Long) = try { size().coerceAtLeast(0L) } catch (e: Exception) { 0L }
        return if (uri.startsWith("file:")) of { File(java.net.URI(uri)).length() } else of(listed).takeIf { it > 0 } ?: of(opened)
    }

    /** "Takes effect when the game next starts": a note for the log. */
    fun describe(game: String?, save: String?) = "Game Boy game ${game ?: "none"}, save ${save ?: "new"}"
}
