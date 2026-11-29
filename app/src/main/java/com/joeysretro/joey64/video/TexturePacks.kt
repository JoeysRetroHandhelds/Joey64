package com.joeysretro.joey64.video

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.joeysretro.joey64.JLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Texture packs (approved mockup 2026-11-15, scratchpad build_texpacks3.py, "Approve as drawn"): GLideN64 packs in folders
 * the user picks with Android's folder picker, read in place, each found by the game's header name (RomHeader.packName),
 * as GLideN64 files them. parallel-RDP reads them (core `N64_RDP_TEXPACK=<dir>`: `<name>_HIRESTEXTURES.hts`, or a
 * `<name>/` folder of PNGs).
 *
 * A .hts is handed to the core as it is: the game screen opens it through the folder's grant and puts a link
 * `<name>_HIRESTEXTURES.hts` -> `/proc/self/fd/<n>` in a folder of its own ([prepare]). A folder of PNGs can't go that
 * way (Joey 2026-11-15, "Convert once"): its PNGs are copied into Joey64's storage once ([convert]), the core builds the
 * .hts from them at the game's next start (GLideN64's own cache dump, written entry by entry), and the PNG copy goes once
 * that .hts is whole ([finishConversions]).
 */
data class TexPack(
    /** The .hts's document URI, or the PNG folder's. */
    val id: String,
    /** The pack folder (tree URI) it was found in. */
    val folder: String,
    /** The header name it's filed under. */
    val packName: String,
    /** What the lists call it: the folder holding it when it isn't the pack folder itself, else [packName]. */
    val shown: String,
    /** Its file name ("GOLDENEYE_HIRESTEXTURES.hts"), or the PNG folder's. */
    val file: String,
    val size: Long,
    /** A folder of PNGs (needs converting once). */
    val png: Boolean,
    /** A .htc, GLideN64's zlib cache (queue 5ab, Joey 2026-11-28): converted once into a .hts, entry by entry. */
    val htc: Boolean = false,
    /**
     * In a .zip or .7z (queue 5t): the archive's document URI. Then [id] is "<archive URI>!<entry>", [file] the entry's
     * own name, [size] its size unpacked (a PNG pack's: its PNGs'), and the pack is taken out once ([converts]).
     */
    val archiveUri: String? = null,
    /** The archive's file name ("Paper Mario HD.zip"). */
    val archive: String? = null,
    /** The entry's path in the archive (a .hts or .htc), or a PNG pack's folder there ending in "/" ("" at the top). */
    val entry: String? = null,
) {
    /** Played from a .hts Joey64 makes from it once ([png], [htc], or one in an archive), not read where it is. */
    val converts get() = png || htc || archiveUri != null

    /** A .hts in an archive: taken out as it is (no conversion). */
    val takenOut get() = archiveUri != null && !png && !htc

    fun toJson(): JSONObject = JSONObject().put("id", id).put("folder", folder).put("packName", packName).put("shown", shown)
        .put("file", file).put("size", size).put("png", png).put("htc", htc)
        .apply { if (archiveUri != null) put("archiveUri", archiveUri).put("archive", archive).put("entry", entry) }

    companion object {
        fun of(o: JSONObject) = TexPack(o.getString("id"), o.getString("folder"), o.getString("packName"), o.getString("shown"),
            o.getString("file"), o.optLong("size"), o.optBoolean("png"), o.optBoolean("htc"),
            o.optString("archiveUri").ifEmpty { null }, o.optString("archive").ifEmpty { null }, if (o.has("entry")) o.getString("entry") else null)
    }
}

object TexPacks {
    const val SUFFIX = "_HIRESTEXTURES.hts"
    const val HTC_SUFFIX = "_HIRESTEXTURES.htc"
    /** A game's own choice of pack: "pack:<id>". "on" is Auto (All games' On), "off" None. */
    const val PICK = "pack:"

    /** One file the scan saw: its path below the pack folder (folder names, then its own), document id, and size. */
    data class Seen(val path: List<String>, val docId: String, val size: Long)

    /**
     * The packs among [seen] (everything below one pack folder): every `*_HIRESTEXTURES.hts` and `.htc`, and every folder of
     * GLideN64 PNGs (Rice names, `<NAME>#<crc>#...png`) whose own name is that NAME, its size the PNGs'. Pure, for tests.
     */
    fun find(seen: List<Seen>, folder: String, docUri: (String) -> String, dirUri: (List<String>) -> String?): List<TexPack> {
        val out = ArrayList<TexPack>()
        for (s in seen) {
            if (!s.path.last().endsWith(SUFFIX, ignoreCase = true)) continue
            val name = s.path.last().dropLast(SUFFIX.length)
            if (name.isEmpty()) continue
            out.add(TexPack(docUri(s.docId), folder, name, s.path.dropLast(1).lastOrNull() ?: name, s.path.last(), s.size, png = false))
        }
        for (s in seen) {
            if (!s.path.last().endsWith(HTC_SUFFIX, ignoreCase = true)) continue
            val name = s.path.last().dropLast(HTC_SUFFIX.length)
            if (name.isEmpty()) continue
            out.add(TexPack(docUri(s.docId), folder, name, s.path.dropLast(1).lastOrNull() ?: name, s.path.last(), s.size, png = false, htc = true))
        }
        // PNG packs: the folder named as the PNGs' NAME, nearest above them.
        val sizes = LinkedHashMap<List<String>, Long>()
        for (s in seen) {
            if (!s.path.last().endsWith(".png", ignoreCase = true)) continue
            val name = s.path.last().substringBefore('#', "")
            if (name.isEmpty()) continue
            val at = (s.path.size - 1 downTo 1).firstOrNull { s.path[it - 1].equals(name, ignoreCase = true) } ?: continue
            val root = s.path.take(at)
            sizes[root] = (sizes[root] ?: 0L) + s.size
        }
        for ((root, size) in sizes) {
            val dir = dirUri(root) ?: continue
            out.add(TexPack(dir, folder, root.last(), root.dropLast(1).lastOrNull() ?: root.last(), root.last(), size, png = true))
        }
        return out.sortedWith(compareBy({ it.shown.lowercase(Locale.ROOT) }, { it.file.lowercase(Locale.ROOT) }))
    }

    /**
     * The packs in an archive (queue 5t) found in [folder] (a pack folder, or the picked file itself): [find] over its
     * entries, each pack keyed "<archive URI>!<entry>" (a PNG pack's folder ends in "/"). Pure, for tests.
     */
    fun findInArchive(entries: List<TexArchives.Entry>, folder: String, archiveUri: String, archive: String): List<TexPack> {
        val seen = entries.map { Seen(it.path, it.path.joinToString("/"), it.size) }
        return find(seen, folder, { it }, { root -> root.joinToString("/") + "/" }).map { p ->
            val entry = if (p.png) p.id.removeSuffix("/").let { if (it.isEmpty()) "" else "$it/" } else p.id
            p.copy(id = "$archiveUri!$entry", archiveUri = archiveUri, archive = archive, entry = entry)
        }
    }

    /** The archive's entries a PNG pack takes out: its PNGs under its folder. */
    fun pngsOf(p: TexPack, name: String): Boolean = p.entry != null && name.replace('\\', '/').let { n ->
        n.startsWith(p.entry) && n.endsWith(".png", ignoreCase = true) && '#' in n.substringAfterLast('/')
    }

    /** The packs for a game filed under [packName] (GLideN64 matches the name as it is; folders differ only in case on SD cards). */
    fun forGame(index: List<TexPack>, packName: String?): List<TexPack> =
        if (packName.isNullOrEmpty()) emptyList() else index.filter { it.packName.equals(packName, ignoreCase = true) }

    /**
     * The pack a game plays with: [value] is VideoKey.TexPack's ("on" Auto, "off" None, "pack:<id>"). Auto takes a .hts
     * before a pack that converts (a PNG folder, a .htc), then the first by name. A picked pack that isn't found any more falls back to Auto.
     */
    fun pick(index: List<TexPack>, packName: String?, value: String): TexPack? {
        if (value == "off") return null
        val mine = forGame(index, packName)
        if (value.startsWith(PICK)) mine.firstOrNull { it.id == value.removePrefix(PICK) }?.let { return it }
        return mine.firstOrNull { !it.converts } ?: mine.firstOrNull()
    }

    /**
     * Whether the .hts at [f] is whole: GLideN64 writes -1 where the index's place goes while it's still adding (TxCache.cpp
     * TxFileStorage::add, "prevent attempts to load unsaved storage file") and the real place once saved. After the
     * format version and the options (two ints), or in a file of the layout before the version (one made from an old
     * .htc keeps it, joey64_texpack_htc) after the options alone.
     */
    fun htsWhole(f: File): Boolean = try {
        if (!f.isFile || f.length() < 16) false else RandomAccessFile(f, "r").use { r ->
            val b = ByteArray(16); r.readFully(b)
            val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val pos = if (bb.getInt(0) == FORMAT_VERSION) bb.getLong(8) else bb.getLong(4)
            pos > 0
        }
    } catch (e: Exception) { false }

    /** GLideNHQ's cache format version (TxFilterExport.h UNDEFINED_1) and the options it writes while still adding. */
    private const val FORMAT_VERSION = 0x08000000
    private const val FAKE_CONFIG = -1

    /**
     * Whether the core will load the .hts at [f] as it is: the checks of GLideN64's TxFileStorage::load (version, options,
     * the index's place past the header and inside the file, at least one entry there), for a load with no PNG folder
     * next to it (options of any GLideN64 build are taken). A file that fails them is never handed over, as GLideN64
     * "clears" a cache it can't load by writing a new empty one over it. Throws when [f] can't be opened at all.
     */
    fun htsLoadable(f: File): Boolean = RandomAccessFile(f, "r").use { r ->
        val len = r.length()
        if (len < 20) return@use false
        val head = ByteArray(16); r.readFully(head)
        val b = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val version = b.getInt(0)
        val (config, pos, first) = if (version == FORMAT_VERSION) Triple(b.getInt(4), b.getLong(8), 16L) else Triple(version, b.getLong(4), 12L)
        if (config == FAKE_CONFIG || pos <= first || pos > len - 4) return@use false
        r.seek(pos)
        val n = ByteArray(4); r.readFully(n)
        java.nio.ByteBuffer.wrap(n).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0) > 0
    }

    /** "593 MB", "3.6 GB". */
    fun sizeLabel(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.1f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "${bytes shr 20} MB"
        else -> "${maxOf(1L, bytes shr 10)} KB"
    }

    /**
     * The core's replacement image in MB (N64_RDP_TEXPACK_MB) for a device with [totalMemMb] of RAM: 512 from 8 GB
     * devices (they report ~7.3-7.6 GB), else the core's 256. 5u, Odin 3 Portal 2026-11-28, Mario Kart 64 with an
     * 11.2 GB pack: at 256 MB the races' textures didn't fit and replacements used 8 frames before were evicted over and
     * over (3443 in 2 minutes, flickering between the pack's and the N64's); 512 with the core's row reclaim: 383.
     */
    fun bufferMb(totalMemMb: Long): Int = if (totalMemMb >= 7000) 512 else 256
}

/**
 * Where texture packs live: `files/video/texpacks/` with `folders.json` (the picked pack folders), `index.json` (the packs
 * the last scan found), `conv/<key>/` (a PNG pack's conversion: its PNG copy while converting, then the .hts),
 * `shots/` (each game's pictures, with and without its pack) and `run/` (the game screen's links to the open .hts).
 */
class TexPackStore(private val context: Context) {
    val dir = File(context.filesDir, "video/texpacks")
    private val foldersFile = File(dir, "folders.json")
    private val indexFile = File(dir, "index.json")
    val shots = File(dir, "shots")

    /** A picked pack folder, or (queue 5t) a picked pack file ([file]: a .zip, .7z, .hts or .htc, its [size]). */
    data class Folder(val uri: String, val name: String, val file: Boolean = false, val size: Long = 0)

    fun folders(): List<Folder> = readJson(foldersFile)?.optJSONArray("folders")?.let { a ->
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
            Folder(o.optString("uri"), o.optString("name"), o.optBoolean("file"), o.optLong("size")) }?.takeIf { it.uri.isNotEmpty() } }
    } ?: emptyList()

    /**
     * Keeps [uri]'s read grant and adds it as a pack file (queue 5t), when it's a .zip, .7z, .hts or .htc (Android's
     * picker can't filter by extension); false otherwise. Then [scan].
     */
    fun addFile(uri: Uri): Boolean {
        var name: String? = null
        var size = 0L
        try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0); size = if (c.isNull(1)) 0 else c.getLong(1) }
            }
        } catch (e: Exception) { JLog.w(TAG, "texture packs: can't read the picked file's name: $e") }
        val n = name ?: return false
        if (!TexArchives.isArchive(n) && !n.endsWith(".hts", ignoreCase = true) &&
            !n.endsWith(".htc", ignoreCase = true)) { JLog.w(TAG, "texture packs: $n isn't a .zip, .7z, .hts or .htc"); return false }
        try {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) { JLog.e(TAG, "can't keep the file's permission: $e") }
        val list = folders()
        if (list.any { it.uri == uri.toString() }) return true
        writeFolders(list + Folder(uri.toString(), n, file = true, size = size))
        return true
    }

    /** Why a picked pack file can't be used, by its URI (the last scan's; mockup 5t screen 4). */
    fun problems(): Map<String, String> = readJson(indexFile)?.optJSONObject("problems")?.let { o ->
        o.keys().asSequence().associateWith { o.getString(it) }
    } ?: emptyMap()

    /** Keeps [uri]'s read grant and adds it (a folder already listed isn't added twice). Then [scan]. */
    fun addFolder(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) { JLog.e(TAG, "can't keep the folder's permission: $e") }
        val list = folders()
        if (list.any { it.uri == uri.toString() }) return
        writeFolders(list + Folder(uri.toString(), displayName(uri) ?: "Texture packs"))
    }

    /** Takes [uri] off the list and its packs out of the index (the grant is released by the caller, RomFolders.releaseIfUnused). */
    fun removeFolder(uri: String) {
        writeFolders(folders().filter { it.uri != uri })
        val index = index() ?: return
        writeIndex(index.filter { p -> p.folder != uri })
        // What Joey64 made from its packs goes with it: PNG packs' conversions (can be GBs) and the pictures.
        for (p in index) if (p.folder == uri) forget(p)
    }

    private fun forget(p: TexPack) {
        if (p.converts) convDir(p).deleteRecursively()
        // Its "is ready" / "waits for room" note goes too (Pocket Block 2026-11-16: it stayed after the folder was removed).
        try { context.getSystemService(android.app.NotificationManager::class.java)?.cancel(TexConvertService.resultId(p.id)) }
        catch (e: Exception) { }
        for (which in listOf("pack", "own")) shot(p, which).delete()
    }

    /** The packs found last time, or null before the first scan. */
    fun index(): List<TexPack>? = readJson(indexFile)?.optJSONArray("packs")?.let { a ->
        (0 until a.length()).mapNotNull { i -> try { TexPack.of(a.getJSONObject(i)) } catch (e: Exception) { null } }
    }

    /**
     * Looks through every pack folder (off the main thread: a PNG pack's folders are many). A folder that can't be read keeps
     * the packs it had, and is named in the result's second part.
     */
    fun scan(): Pair<List<TexPack>, List<String>> {
        val old = index().orEmpty()
        val out = ArrayList<TexPack>()
        val unreadable = ArrayList<String>()
        val problems = HashMap<String, String>()
        for (f in folders()) {
            if (f.file) { scanFile(f, old, out, problems, unreadable); continue }
            val tree = Uri.parse(f.uri)
            val space = try { com.joeysretro.joey64.launcher.storage.TreeSpace(context.contentResolver, tree) } catch (e: Exception) { null }
            val walked = try { space?.walkOrNull(maxDepth = 6) } catch (e: Exception) { null }
            if (space == null || walked == null) { unreadable.add(f.uri); out.addAll(old.filter { it.folder == f.uri }); continue }
            val seen = walked.map { (path, e) -> TexPacks.Seen(path, e.first, e.second.size) }
            JLog.i(TAG, "texture packs: ${seen.size} files in ${f.name}")
            out.addAll(TexPacks.find(seen, f.uri, { id -> DocumentsContract.buildDocumentUriUsingTree(tree, id).toString() },
                { p -> space.uriOf(p)?.toString() }))
            // Packs inside the folder's archives too (queue 5t); one that can't be used is left out, said in the log.
            for ((path, e) in walked) {
                if (e.second.isDir || !TexArchives.isArchive(path.last())) continue
                val uri = space.documentUri(e.first)
                val l = TexArchives.list(context, uri, path.last())
                val found = if (l.problem == null) TexPacks.findInArchive(l.entries, f.uri, uri.toString(), path.last()) else emptyList()
                if (l.problem != null) JLog.w(TAG, "texture packs: ${path.joinToString("/")}: ${l.problem}")
                else if (found.isNotEmpty()) JLog.i(TAG, "texture packs: ${found.size} in ${path.joinToString("/")}")
                out.addAll(found)
            }
        }
        writeIndex(out, problems)
        // Packs gone from their folders (deleted or moved on the SD card) leave their conversions and pictures behind.
        val ids = out.map { it.id }.toSet()
        for (p in old) if (p.id !in ids) forget(p)
        // And anything a stopped conversion wrote after its pack went (the conversion process is stopped, not waited for).
        val keep = out.filter { it.converts }.map { convDir(it).name }.toSet()
        File(dir, "conv").listFiles()?.forEach { if (it.isDirectory && it.name !in keep) it.deleteRecursively() }
        JLog.i(TAG, "texture packs: ${out.size} in ${folders().size} folders" + if (unreadable.isEmpty()) "" else ", ${unreadable.size} can't be read")
        return out to unreadable
    }

    // ---- PNG packs: converted once (Joey 2026-11-15) -------------------------------------------------------------

    /** A PNG pack's conversion folder (by its document id, so two packs for one game don't share it). */
    fun convDir(p: TexPack): File = File(dir, "conv/" + Integer.toHexString(p.id.hashCode()) + "-" + com.joeysretro.joey64.controls.ControlsStore.safe(p.packName))
    /** The .hts the core made from [p]'s PNGs (named after the ROM it was made at), or null before. */
    fun converted(p: TexPack): File? = convDir(p).listFiles { f -> f.isFile && f.name.endsWith(TexPacks.SUFFIX) }?.firstOrNull()
    fun isConverted(p: TexPack) = converted(p)?.let { TexPacks.htsWhole(it) } == true
    /** The PNG copy is in place (the core builds the .hts from it at the game's next start). */
    fun isCopied(p: TexPack) = File(convDir(p), "copied").isFile

    /** The room [p]'s conversion still needs (the PNGs not copied yet, then the .hts, about the pack's size; a .htc only
     *  the .hts, a little bigger than it; one in an archive also the .htc taken out first; a .hts in an archive itself)
     *  and the room free.
     */
    fun room(p: TexPack): Pair<Long, Long> {
        if (p.takenOut) return (p.size + (64L shl 20)) to dir.apply { mkdirs() }.usableSpace
        if (p.htc) return (p.size + p.size / 20 + (if (p.archiveUri != null) p.size else 0L) + (64L shl 20)) to dir.apply { mkdirs() }.usableSpace
        val copied = convDir(p).walkTopDown().filter { it.isFile && it.name.endsWith(".png", ignoreCase = true) }.sumOf { it.length() }
        val need = (p.size - copied).coerceAtLeast(0) + p.size + (64L shl 20)
        return need to dir.apply { mkdirs() }.usableSpace
    }

    /** What [copyPngs] did: the PNGs in the pack (the build's total), or why not. */
    data class Copied(val pngs: Int, val why: String?)

    /**
     * Copies [p]'s PNGs into its conversion folder as `<romName>/...` ([romName] the game's header name exactly: the core
     * looks for that folder on a file system where case counts). Picks up where it left off: each file goes through
     * `.part` and a rename, and a file already there at its size is kept (Joey64 closed, the device restarted).
     * [progress] gets the bytes done and the total; [hold] is called between files (it waits while a game is played).
     * Files that fail are counted and the copy goes on; then it's not done (tried again later, the rest kept).
     */
    fun copyPngs(p: TexPack, romName: String, progress: (Long, Long) -> Unit, hold: () -> Unit): Copied {
        val out = convDir(p)
        nameFor(p, romName)
        val tree = Uri.parse(p.folder)
        val space = try {
            com.joeysretro.joey64.launcher.storage.TreeSpace(context.contentResolver, tree, DocumentsContract.getDocumentId(Uri.parse(p.id)))
        } catch (e: Exception) { return Copied(0, "the folder can't be read") }
        val files = space.walkOrNull(maxDepth = 6) ?: return Copied(0, "the folder can't be read")
        val pngs = files.filter { (_, e) -> !e.second.isDir && e.second.name.endsWith(".png", ignoreCase = true) }
        if (pngs.isEmpty()) return Copied(0, "no PNGs found in it")
        val total = pngs.sumOf { it.second.second.size }.coerceAtLeast(1)
        var done = 0L
        var failed = 0
        for ((n, f) in pngs.withIndex()) {
            val (path, e) = f
            if (n % 256 == 255 && folders().none { it.uri == p.folder }) return Copied(pngs.size, "its folder was removed")
            val to = File(out, (listOf(romName) + path).joinToString("/"))
            if (!(to.isFile && to.length() == e.second.size)) {
                hold()
                to.parentFile?.mkdirs()
                val part = File(to.path + ".part")
                val ok = try {
                    context.contentResolver.openInputStream(space.documentUri(e.first))?.use { i -> part.outputStream().use { o -> i.copyTo(o, 1 shl 16) } } != null &&
                        (part.renameTo(to) || run { to.delete(); part.renameTo(to) })
                } catch (x: Exception) { false }
                if (!ok) { part.delete(); failed++; JLog.w(TAG, "texture packs: can't copy ${e.second.name}"); continue }
            }
            done += e.second.size
            progress(done, total)
        }
        if (failed > 0) {
            JLog.w(TAG, "texture packs: $failed of ${pngs.size} PNGs of ${p.shown} couldn't be copied")
            return Copied(pngs.size, "$failed of ${pngs.size} files couldn't be copied")
        }
        JLog.i(TAG, "texture packs: ${pngs.size} PNGs of ${p.shown} copied for converting, ${TexPacks.sizeLabel(done)}")
        return Copied(pngs.size, null)
    }

    /** With a core that can't make a pack outside play: the PNG copy is marked done, and the game makes the .hts at its start. */
    fun markCopied(p: TexPack) = File(convDir(p), "copied").writeText(p.id)

    /** The PNG copy goes once the .hts is whole. */
    fun dropPngs(p: TexPack) {
        convDir(p).listFiles { f -> f.isDirectory }?.forEach { it.deleteRecursively() }
        File(convDir(p), "copied").delete()
    }

    /** The game screen is running a game (MainActivity writes it, the conversion waits): its process id and title. */
    val playingFile = File(dir, "playing")
    /** What the conversion process is doing, for the screens in Joey64's own process (TexConvertService writes it). */
    val statusFile = File(dir, "status.json")

    /** Names [p]'s PNG copy and .hts after [romName] exactly (a game whose header name differs in case from the pack's). */
    private fun nameFor(p: TexPack, romName: String) {
        convDir(p).listFiles()?.forEach { f ->
            val want = if (f.isDirectory) romName else if (f.name.endsWith(TexPacks.SUFFIX)) romName + TexPacks.SUFFIX else return@forEach
            if (f.name != want && !f.renameTo(File(f.parentFile, want))) JLog.w(TAG, "texture packs: can't rename ${f.name} to $want")
        }
    }

    /** Removes the PNG copies of conversions whose .hts is whole (each game start calls it). */
    fun finishConversions() {
        File(dir, "conv").listFiles()?.forEach { d ->
            val hts = d.listFiles { f -> f.name.endsWith(TexPacks.SUFFIX) }?.firstOrNull() ?: return@forEach
            if (!TexPacks.htsWhole(hts)) return@forEach
            d.listFiles { f -> f.isDirectory }?.forEach { it.deleteRecursively() }
            File(d, "copied").delete()
        }
    }

    // ---- The game screen ---------------------------------------------------------------------------------------

    /** What [prepare] made of a pack: ready for the core, or why not. */
    sealed interface Prep
    /** The folder for N64_RDP_TEXPACK, and the pack. */
    data class Ready(val dir: File, val pack: TexPack) : Prep
    data class NotReady(val why: Why) : Prep
    enum class Why {
        /** The folder's grant is gone, the SD card is out, or Android won't let the core open the file. */
        Unreachable,
        /** The .hts isn't one the core can load (another format, or one GLideN64 never finished writing). */
        NotAPack,
        /** A PNG pack whose copy isn't done, or a .htc not converted yet (or failed: TexConvert.failed says why). */
        NotCopied,
    }

    /**
     * Gets [p] ready for the core, named after [romName] (the game's header name exactly: the core looks for
     * `<romName>_HIRESTEXTURES.hts` or `<romName>/` where case counts, while packs are matched without it). A .hts is
     * opened through its folder's grant and linked as `run/<romName>_HIRESTEXTURES.hts` (the descriptor stays open for
     * the process), then read back through the link as the core will read it, and checked to load whole (else GLideN64
     * would write an empty cache over it); a PNG pack runs from its conversion folder.
     */
    fun prepare(p: TexPack, romName: String): Prep {
        release()
        if (p.converts) {
            nameFor(p, romName)
            return if (isConverted(p) || (p.png && isCopied(p))) Ready(convDir(p), p) else NotReady(Why.NotCopied)
        }
        val run = File(dir, "run")
        run.deleteRecursively(); run.mkdirs()
        val pfd = try { context.contentResolver.openFileDescriptor(Uri.parse(p.id), "r") } catch (e: Exception) { JLog.w(TAG, "texture packs: can't open ${p.file}: $e"); null }
            ?: return NotReady(Why.Unreachable)
        heldFd = pfd
        val link = File(run, romName + TexPacks.SUFFIX)
        val why = try {
            android.system.Os.symlink("/proc/self/fd/${pfd.fd}", link.path)
            if (TexPacks.htsLoadable(link)) null else { JLog.w(TAG, "texture packs: ${p.file} isn't a pack the core loads whole"); Why.NotAPack }
        } catch (e: Exception) { JLog.w(TAG, "texture packs: can't read ${p.file} through its link: $e"); Why.Unreachable }
        if (why == null) return Ready(run, p)
        release()
        run.deleteRecursively()
        return NotReady(why)
    }

    private fun release() {
        heldFd?.let { try { it.close() } catch (e: Exception) {} }
        heldFd = null
    }

    /** [p]'s picture with it ("pack") or the game's own ("own"); taken in play (Joey 2026-11-15). By pack, so two packs for one game keep their own. */
    fun shot(p: TexPack, which: String) = File(shots, Integer.toHexString(p.id.hashCode()) + "-" +
        com.joeysretro.joey64.controls.ControlsStore.safe(p.packName) + "-" + which + ".png")

    private fun writeFolders(list: List<Folder>) = writeJson(foldersFile, JSONObject().put("folders",
        JSONArray(list.map { f -> JSONObject().put("uri", f.uri).put("name", f.name).apply { if (f.file) put("file", true).put("size", f.size) } })))
    private fun writeIndex(list: List<TexPack>, problems: Map<String, String> = problems()) = writeJson(indexFile,
        JSONObject().put("packs", JSONArray(list.map { it.toJson() })).put("problems", JSONObject(problems as Map<*, *>)))

    /**
     * A picked pack file (queue 5t): a .hts or .htc is one pack, read where it is (a .htc converted once); a .zip or .7z
     * is listed ([TexArchives.list]). A file that can't be read keeps the packs it had; one that can't be used is a
     * problem with no packs.
     */
    private fun scanFile(f: Folder, old: List<TexPack>, out: MutableList<TexPack>, problems: MutableMap<String, String>, unreadable: MutableList<String>) {
        val uri = Uri.parse(f.uri)
        if (TexArchives.isArchive(f.name)) {
            val readable = try { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } == true } catch (e: Exception) { false }
            if (!readable) { unreadable.add(f.uri); out.addAll(old.filter { it.folder == f.uri }); return }
            val l = TexArchives.list(context, uri, f.name)
            val found = if (l.problem == null) TexPacks.findInArchive(l.entries, f.uri, f.uri, f.name) else emptyList()
            val why = l.problem ?: if (found.isEmpty()) TexArchives.NO_PACK else null
            if (why != null) { problems[f.uri] = why; JLog.w(TAG, "texture packs: ${f.name}: $why") }
            else JLog.i(TAG, "texture packs: ${found.size} in ${f.name}")
            out.addAll(found)
            return
        }
        val htc = f.name.endsWith(TexPacks.HTC_SUFFIX, ignoreCase = true)
        val suffix = if (htc) TexPacks.HTC_SUFFIX else TexPacks.SUFFIX
        if (!f.name.endsWith(suffix, ignoreCase = true) || f.name.length == suffix.length) {
            problems[f.uri] = TexArchives.NO_PACK; return
        }
        val name = f.name.dropLast(suffix.length)
        out.add(TexPack(f.uri, f.uri, name, name, f.name, f.size, png = false, htc = htc))
    }

    private fun displayName(uri: Uri): String? = StoreFiles.treeName(context, uri)
    private fun readJson(f: File): JSONObject? = StoreFiles.readJson(f)
    private fun writeJson(f: File, o: JSONObject) = StoreFiles.writeJson(f, o, TAG)

    companion object {
        private const val TAG = "Joey64TexPacks"
        /** The open .hts the core reads through /proc/self/fd (one game at a time). */
        @Volatile private var heldFd: android.os.ParcelFileDescriptor? = null
    }
}
