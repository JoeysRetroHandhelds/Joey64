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
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.raw

/**
 * Texture packs (mockup 2026-11-15, scratchpad build_texpacks3.py): GLideN64 packs in folders
 * the user picks with Android's folder picker, read in place, each found by the game's header name (RomHeader.packName),
 * as GLideN64 files them. parallel-RDP reads them (core `N64_RDP_TEXPACK=<dir>`: `<name>_HIRESTEXTURES.hts`, or a
 * `<name>/` folder of PNGs).
 *
 * A .hts is handed to the core as it is: the game screen opens it through the folder's grant and puts a link
 * `<name>_HIRESTEXTURES.hts` -> `/proc/self/fd/<n>` in a folder of its own ([prepare]). A folder of PNGs can't go that
 * way (2026-11-15): its PNGs are copied into Joey64's storage once ([convert]), the core builds the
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
    /** A .htc, GLideN64's zlib cache (queue 5ab, 2026-11-28): converted once into a .hts, entry by entry. */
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
    /** A plain .hts copied into Joey64's storage (queue 5ad), not read where it is. */
    val copy: Boolean = false,
    /** What it was added from (queue 5ad, card 3): the archive, the .hts or .htc, or the PNG folder's name. */
    val addedFrom: String? = null,
    /** When it was added (ms), 0 when unknown. */
    val addedAt: Long = 0,
    /**
     * Its .hts's name in the data folder's `textures/` (2026-12-07: packs go with the chosen folder, into its textures
     * folder, and like box art are found by new installs): made or copied in conv/, then moved there, and played from
     * there. Null while it's still in conv/ (or always, with no data folder picked and nothing moved back).
     */
    val kept: String? = null,
) {
    /** Played from a .hts Joey64 makes or copies into its storage ([png], [htc], one in an archive, [copy]), not read where it is. */
    val converts get() = png || htc || archiveUri != null || copy

    /** A plain .hts copied in as it is (queue 5ad, step 5). */
    val copies get() = copy && archiveUri == null && !png && !htc

    /** What card 3 and the game panel's Added from name. */
    val source get() = addedFrom ?: archive ?: file

    /** A .hts in an archive: taken out as it is (no conversion). */
    val takenOut get() = archiveUri != null && !png && !htc

    fun toJson(): JSONObject = JSONObject().put("id", id).put("folder", folder).put("packName", packName).put("shown", shown)
        .put("file", file).put("size", size).put("png", png).put("htc", htc)
        .apply { if (archiveUri != null) put("archiveUri", archiveUri).put("archive", archive).put("entry", entry) }
        .apply { if (copy) put("copy", true); if (addedFrom != null) put("addedFrom", addedFrom); if (addedAt > 0) put("addedAt", addedAt) }
        .apply { if (kept != null) put("kept", kept) }

    companion object {
        fun of(o: JSONObject) = TexPack(o.getString("id"), o.getString("folder"), o.getString("packName"), o.getString("shown"),
            o.getString("file"), o.optLong("size"), o.optBoolean("png"), o.optBoolean("htc"),
            o.optString("archiveUri").ifEmpty { null }, o.optString("archive").ifEmpty { null }, if (o.has("entry")) o.getString("entry") else null,
            o.optBoolean("copy"), o.optString("addedFrom").ifEmpty { null }, o.optLong("addedAt"), o.optString("kept").ifEmpty { null })
    }
}

object TexPacks {
    const val SUFFIX = "_HIRESTEXTURES.hts"
    const val HTC_SUFFIX = "_HIRESTEXTURES.htc"
    /** A game's own choice of pack: "pack:<id>". "on" is Auto (All games' On), "off" None. */
    const val PICK = "pack:"

    /** The scan already matched this marker without regard to case. Keep the original game spelling. */
    internal fun keptGame(name: String, metadata: JSONObject?): String? {
        if (metadata != null && !metadata.isNull("packName")) {
            metadata.optString("packName").takeIf { it.isNotBlank() }?.let { return it }
        }
        val marker = name.lastIndexOf("_HIRESTEXTURES", ignoreCase = true)
        return if (marker > 0) name.substring(0, marker).takeIf { it.isNotBlank() } else null
    }

    /** Rebuild only missing index entries from the data folder, preserving provider filenames. */
    internal fun newKept(hts: List<com.joeysretro.joey64.launcher.storage.SpaceEntry>, have: Set<String>, side: JSONObject?): List<TexPack> =
        hts.filter { it.name !in have }.mapNotNull { e ->
            val o = side?.optJSONObject(e.name)
            val packName = keptGame(e.name, o) ?: return@mapNotNull null
            TexPack("kept:" + e.name, "", packName, o?.optString("shown")?.ifEmpty { null } ?: packName, e.name, e.size, png = false,
                copy = true, addedFrom = o?.optString("addedFrom")?.ifEmpty { null } ?: e.name,
                addedAt = o?.optLong("addedAt")?.takeIf { it > 0 } ?: e.modified, kept = e.name)
        }

    // keptName writes collision copies with " (2)", " (3)", ... before the .hts extension.
    private val numberedHts = Regex("""_HIRESTEXTURES \((?:[2-9]|[1-9][0-9]+)\)\.hts\z""", RegexOption.IGNORE_CASE)

    private fun fileGame(file: String, htc: Boolean): String? {
        val suffix = if (htc) HTC_SUFFIX else SUFFIX
        if (file.endsWith(suffix, ignoreCase = true)) return file.dropLast(suffix.length).takeIf { it.isNotEmpty() }
        if (htc || !file.endsWith(").hts", ignoreCase = true)) return null
        val marker = numberedHts.find(file) ?: return null
        return file.substring(0, marker.range.first).takeIf { it.isNotBlank() }
    }

    internal fun pickedFile(key: String, file: String, size: Long): TexPack? {
        val htc = file.endsWith(HTC_SUFFIX, ignoreCase = true)
        val game = fileGame(file, htc) ?: return null
        return TexPack(key, key, game, game, file, size, png = false, htc = htc)
    }

    /** One file the scan saw: its path below the pack folder (folder names, then its own), document id, and size. */
    data class Seen(val path: List<String>, val docId: String, val size: Long)

    /**
     * The packs among [seen] (everything below one pack folder): every `*_HIRESTEXTURES.hts` and `.htc`, and every folder of
     * GLideN64 PNGs (Rice names, `<NAME>#<crc>#...png`) whose own name is that NAME, its size the PNGs'. Pure, for tests.
     */
    fun find(seen: List<Seen>, folder: String, docUri: (String) -> String, dirUri: (List<String>) -> String?): List<TexPack> {
        val out = ArrayList<TexPack>()
        for (s in seen) {
            val name = fileGame(s.path.last(), htc = false) ?: continue
            out.add(TexPack(docUri(s.docId), folder, name, s.path.dropLast(1).lastOrNull() ?: name, s.path.last(), s.size, png = false))
        }
        for (s in seen) {
            val name = fileGame(s.path.last(), htc = true) ?: continue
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
     * (read, copied or taken out) before a pack made into one (a PNG folder, a .htc), then the first by name. A picked
     * pack that isn't found any more falls back to Auto. [ready] (the game start's TexPackStore.playable) puts the packs
     * that can play now first (audit 0.2.9: a .hts not taken out of its .zip yet won over a converted PNG pack, so the
     * game played with none).
     */
    fun pick(index: List<TexPack>, packName: String?, value: String, ready: (TexPack) -> Boolean = { true }): TexPack? {
        if (value == "off") return null
        val mine = forGame(index, packName)
        if (value.startsWith(PICK)) mine.firstOrNull { it.id == value.removePrefix(PICK) }?.let { return it }
        val now = mine.filter(ready)
        return now.firstOrNull { !it.png && !it.htc } ?: now.firstOrNull() ?: mine.firstOrNull { !it.png && !it.htc } ?: mine.firstOrNull()
    }

    /** The same pack added twice (queue 5ad, "already added"): its name and size. */
    fun same(a: TexPack, b: TexPack) = a.packName.equals(b.packName, ignoreCase = true) && a.size == b.size

    /**
     * A .hts and a .htc of one game (2026-11-29): the same pack in GLideN64's two forms, so only one
     * is added. A pick's .hts goes in before its .htc ([pickOrder]); one already added keeps its place.
     */
    fun twin(a: TexPack, b: TexPack) = !a.png && !b.png && a.htc != b.htc && a.packName.equals(b.packName, ignoreCase = true)

    /** Which of a pick's packs, in [found]'s order, are added: one already in [have] or earlier in the pick ([same] or [twin]) is left out. */
    fun pickOrder(found: List<TexPack>, have: List<TexPack>): Pair<List<TexPack>, List<TexPack>> {
        val add = ArrayList<TexPack>()
        val out = ArrayList<TexPack>()
        for (p in found.sortedBy { it.htc }) {
            if ((have + add).any { same(it, p) || twin(it, p) }) out.add(p) else add.add(p)
        }
        return add to out
    }


    /** Card 4: which packs fit in [free], smallest first, by place in [needs]. Pure, for tests. */
    fun fits(needs: List<Long>, free: Long): Set<Int> {
        var left = free
        val out = HashSet<Int>()
        for (i in needs.indices.sortedBy { needs[it] }) if (needs[i] <= left) { left -= needs[i]; out.add(i) }
        return out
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
        htsLoadable(r.length()) { pos, dst -> r.seek(pos); r.readFully(dst) }
    }

    /**
     * [htsLoadable] for an open descriptor, read with pread (its offset untouched): the core reads a pack opened through
     * Android's storage access by its descriptor, since reopening it by path is refused on some devices (AYANEO Pocket
     * S2, Android 14: EACCES through /proc/self/fd).
     */
    fun htsLoadable(fd: java.io.FileDescriptor): Boolean =
        htsLoadable(android.system.Os.fstat(fd).st_size) { pos, dst ->
            var done = 0
            while (done < dst.size) {
                val n = android.system.Os.pread(fd, dst, done, dst.size - done, pos + done)
                if (n <= 0) throw java.io.EOFException()
                done += n
            }
        }

    private inline fun htsLoadable(len: Long, read: (Long, ByteArray) -> Unit): Boolean {
        if (len < 20) return false
        val head = ByteArray(16); read(0, head)
        val b = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val version = b.getInt(0)
        val (config, pos, first) = if (version == FORMAT_VERSION) Triple(b.getInt(4), b.getLong(8), 16L) else Triple(version, b.getLong(4), 12L)
        if (config == FAKE_CONFIG || pos <= first || pos > len - 4) return false
        val n = ByteArray(4); read(pos, n)
        return java.nio.ByteBuffer.wrap(n).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0) > 0
    }

    /** [htsLoadable] for a file that may be missing or unreadable (false then). */
    fun htsLoads(f: File): Boolean = try { f.isFile && htsLoadable(f) } catch (e: Exception) { false }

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
     * Since 2026-12-06 this is a cap: the core starts the image at
     * 128 MB and grows it in 128 MB steps only when what was drawn in the last 10 s doesn't fit. 12 GB devices
     * (they report ~11.2 GB) get 1 GB where the GPU allows a 16384-wide image, else the core keeps 512.
     */
    /**
     * The core's warm-up list for [pack] played as [romName] (N64_RDP_TEXPACK_WARM; 2026-12-08: texture packs warm up
     * the way the pipeline lists do): the replacements this device's plays asked for, loaded before the first frame of the
     * next play. One file per game and pack in app storage (`files/video/texpacks/warm/`); a pack whose file or size
     * changed gets a new list.
     */
    fun warmFile(filesDir: File, pack: TexPack, romName: String): File {
        val d = java.security.MessageDigest.getInstance("SHA-1")
            .digest("${pack.id}|${pack.size}|$romName".toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
        return File(File(filesDir, "video/texpacks/warm").apply { mkdirs() }, "$d.bin")
    }

    fun bufferMb(totalMemMb: Long): Int = when {
        totalMemMb >= 10_500 -> 1024
        totalMemMb >= 7000 -> 512
        else -> 256
    }
}

/**
 * Where texture packs live: `index.json` (the packs added, queue 5ad: Joey64's own, plus .hts packs of folders picked
 * before it, read where they are until card 2 adds them), `folders.json` (those older folders), `conv/<key>/` (each
 * pack's copy: a .hts copied or taken out, or made from PNGs or a .htc; a PNG copy meanwhile),
 * `shots/` (each game's pictures, with and without its pack) and `run/` (the game screen's links to the open .hts).
 */
class TexPackStore(private val context: Context,
                   private val selectedTree: () -> String? = { DataFolders.treeUri(context) }) {
    val dir = File(context.filesDir, "video/texpacks")
    private val foldersFile = File(dir, "folders.json")
    private val indexFile = File(dir, "index.json")
    val shots = File(dir, "shots")

    /** A pack folder or file picked before queue 5ad that still has .hts packs read where they are ([file]: a picked file, its [size]). */
    data class Folder(val uri: String, val name: String, val file: Boolean = false, val size: Long = 0)

    fun folders(): List<Folder> = readJson(foldersFile)?.optJSONArray("folders")?.let { a ->
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
            Folder(o.optString("uri"), o.optString("name"), o.optBoolean("file"), o.optLong("size")) }?.takeIf { it.uri.isNotEmpty() } }
    } ?: emptyList()

    /**
     * What a pick holds (queue 5ad, cards 2 and 4): the packs to add, the room each needs ([needs]) and the room [free], and
     * what's left out with why ([leftOut]: "broken.zip" to "the .zip is damaged", "PM HD.zip" to "already added"). [old]:
     * a folder picked before 5ad, its .hts packs read where they are.
     */
    data class Look(val uri: String, val name: String, val file: Boolean, val packs: List<TexPack>, val needs: List<Long>, val free: Long,
                    val leftOut: List<Pair<String, TexFail>>, val old: Boolean = false,
                    /** A picked data folder, where each pack ends up (textures/): its storage's name, and the room free there (null: unknown). */
                    val place: String? = null, val placeFree: Long? = null) {
        /** The packs at [idx] need more than the data folder has free (they're made here, then moved there at their size). */
        fun placeShort(idx: Collection<Int>): Boolean = place != null && placeFree != null && idx.sumOf { packs[it].size } > placeFree
    }

    /** The picked data folder's storage name and free room, or null with Joey64's own storage (item 15, 2026-12-08). */
    private fun dataPlace(): Pair<String, Long?>? {
        val tree = selectedTree() ?: return null
        val p = try { com.joeysretro.joey64.saves.NoSpace.placeOf(context, android.net.Uri.parse(tree)) } catch (e: Exception) { return null }
        return p.name to p.free
    }

    /**
     * Looks through a picked folder (or, [file], a picked file) for packs, as the scans did: .hts, .htc, folders of PNGs, and
     * those in its .zip and .7z files, down to 6 folders deep. Nothing is kept yet. Off the main thread.
     */
    fun look(uri: Uri, file: Boolean): Look {
        val now = System.currentTimeMillis()
        val leftOut = ArrayList<Pair<String, TexFail>>()
        val found = ArrayList<TexPack>()
        val key = uri.toString()
        var name = context.getString(if (file) com.joeysretro.joey64.R.string.texpack_the_file else com.joeysretro.joey64.R.string.texpack_the_folder)
        if (file) {
            var picked: String? = null
            var size = 0L
            try {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) { picked = c.getString(0); size = if (c.isNull(1)) 0 else c.getLong(1) }
                }
            } catch (e: Exception) { JLog.w(TAG, "texture packs: can't read the picked file's name: $e") }
            val n = picked
            if (n != null) name = n
            when {
                n == null -> leftOut.add(name to TexFail(TexFail.Reason.PickUnreadable))
                TexArchives.isArchive(n) -> {
                    val l = TexArchives.list(context, uri, n)
                    val inIt = if (l.problem == null) TexPacks.findInArchive(l.entries, key, key, n) else emptyList()
                    val why = l.problem ?: if (inIt.isEmpty()) TexArchives.NO_PACK else null
                    if (why != null) { leftOut.add(n to why); JLog.w(TAG, "texture packs: $n: $why") }
                    found.addAll(inIt)
                }
                else -> {
                    val pack = TexPacks.pickedFile(key, n, size)
                    if (pack == null) leftOut.add(n to TexFail(TexFail.Reason.NotAPackFile))
                    else found.add(pack)
                }
            }
        } else {
            name = displayName(uri) ?: context.getString(com.joeysretro.joey64.R.string.texpack_the_folder)
            val space = try { com.joeysretro.joey64.launcher.storage.TreeSpace(context.contentResolver, uri) } catch (e: Exception) { null }
            val walked = try { space?.walkOrNull(maxDepth = 6) } catch (e: Exception) { null }
            if (space == null || walked == null) leftOut.add(name to TexFail(TexFail.Reason.PickUnreadable))
            else {
                val seen = walked.map { (path, e) -> TexPacks.Seen(path, e.first, e.second.size) }
                JLog.i(TAG, "texture packs: ${seen.size} files in $name")
                found.addAll(TexPacks.find(seen, key, { id -> DocumentsContract.buildDocumentUriUsingTree(uri, id).toString() }, { p -> space.uriOf(p)?.toString() }))
                // Packs in its archives too (queue 5t). One with no pack in it isn't named (ROM zips sit in such folders).
                for ((path, e) in walked) {
                    if (e.second.isDir || !TexArchives.isArchive(path.last())) continue
                    val doc = space.documentUri(e.first)
                    val l = TexArchives.list(context, doc, path.last())
                    if (l.problem != null) { leftOut.add(path.last() to l.problem); JLog.w(TAG, "texture packs: ${path.joinToString("/")}: ${l.problem}"); continue }
                    found.addAll(TexPacks.findInArchive(l.entries, key, doc.toString(), path.last()))
                }
            }
        }
        // A plain .hts is copied in (queue 5ad); the rest are taken out or made into one, as before.
        val have = index().orEmpty()
        // The same pack twice, or a .htc beside its game's .hts (queue: fold into one), is left out as already added.
        val (packs, dupes) = TexPacks.pickOrder(found.map { it.copy(copy = !it.converts, addedFrom = it.archive ?: it.file, addedAt = now) }, have)
        // A .htc folded into its .hts from the same pick (one archive holding both) isn't named: that file is being added.
        for (p in dupes) if (packs.none { it.source == p.source } && leftOut.none { it.first == p.source }) leftOut.add(p.source to TexFail(TexFail.Reason.AlreadyAdded))
        JLog.i(TAG, "texture packs: ${packs.size} to add from $name" + if (leftOut.isEmpty()) "" else ", left out: ${leftOut.joinToString { it.first + " (" + it.second + ")" }}")
        val dp = dataPlace()
        return Look(key, name, file, packs, packs.map { room(it).first }, freeSpace(), leftOut, place = dp?.first, placeFree = dp?.second)
    }

    /**
     * Card 2's Add them: [packs] from [look] go on the list and are copied in the background (TexConvert.kick); the pick's
     * grant is kept until they're in ([releaseIfDone]). An older folder's packs ([Look.old]) are copied in from then on.
     */
    fun add(look: Look, packs: List<TexPack>) {
        if (indexFile.exists() && index() == null) setAsideIndex()
        try {
            context.contentResolver.takePersistableUriPermission(Uri.parse(look.uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) { JLog.e(TAG, "texture packs: can't keep the pick's permission: $e") }
        val now = System.currentTimeMillis()
        val ids = packs.map { it.id }.toSet()
        val added = if (look.old) packs.map { it.copy(copy = true, addedAt = now) } else packs
        val list = index().orEmpty().filter { it.id !in ids } + added
        writeIndex(list)
        // Only once none of its packs is read in place any more (audit 0.2.9: adding only the packs that fit dropped the
        // folder, so the rest were never offered again).
        if (look.old && list.none { it.folder == look.uri && !it.converts }) writeFolders(folders().filter { it.uri != look.uri })
        JLog.i(TAG, "texture packs: added ${added.size} from ${look.name}: ${added.joinToString { it.shown }}")
    }

    /** Card 3's Remove: Joey64's copy goes, with its pictures and notes; the pick's grant once nothing reads through it. */
    fun remove(p: TexPack) {
        val current = index() ?: return
        // A stale details card must not remove a newer copy with the same id.
        if (current.singleOrNull { it.id == p.id } != p) return
        if (p.kept != null && !unkeep(p.kept)) return
        val index = current.filter { it.id != p.id }
        writeIndex(index)
        if (index.none { it.folder == p.folder && !it.converts }) folders().let { l -> if (l.any { it.uri == p.folder }) writeFolders(l.filter { it.uri != p.folder }) }
        forget(p)
        releaseIfDone(p.folder)
        JLog.i(TAG, "texture packs: removed ${p.shown}")
    }

    /** A pick's grant is still needed: a pack read where it is or not in yet, or an older folder still listed. */
    fun needsGrant(uri: String): Boolean = folders().any { it.uri == uri } ||
        index().orEmpty().any { it.folder == uri && (!it.converts || !(isConverted(it) || (it.png && isCopied(it)))) }

    /** Gives [uri]'s grant back once nothing needs it (queue 5ad: no access kept), unless another setting uses it. */
    fun releaseIfDone(uri: String) {
        if (needsGrant(uri)) return
        try { kotlinx.coroutines.runBlocking { com.joeysretro.joey64.launcher.storage.RomFolders.releaseIfUnused(context, uri) } }
        catch (e: Exception) { JLog.w(TAG, "texture packs: can't give a grant back: $e") }
    }

    /** Launcher worker, under the texture destination lease. No new permission
     * is taken. Keep the original index if any entry cannot be decoded. */
    internal fun queueLegacy() {
        if (!indexFile.isFile || !foldersFile.isFile) return
        LegacyHts.queue(indexFile, foldersFile, {
            context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }
                .map { it.uri.toString() }.toSet()
        }, { freeSpace() to dataPlace()?.second }) { file, data -> writeJson(file, data) }
    }

    /** Folders picked before queue 5ad whose .hts packs are still read where they are: card 2 asks once a look ("Add 1 pack from test?"). */
    fun oldFolders(): List<Look> {
        val index = index().orEmpty()
        val list = folders().mapNotNull { f -> index.filter { it.folder == f.uri && !it.converts }.takeIf { it.isNotEmpty() }?.let { f to it } }
        if (list.isEmpty()) return emptyList()
        val free = freeSpace()
        val dp = dataPlace()
        return list.map { (f, packs) -> Look(f.uri, f.name, f.file, packs, packs.map { it.size + (64L shl 20) }, free, emptyList(), old = true,
            place = dp?.first, placeFree = dp?.second) }
    }

    /**
     * Once, after the update to queue 5ad: packs converted or taken out (or still on the way) are Joey64's, each with what it
     * was added from; an older folder's .hts packs stay read where they are until card 2 adds them; folders left with none
     * go off the list, their grants given back once nothing reads through them.
     */
    fun migrate() {
        val o = readJson(indexFile)
        if (o == null) {
            // There but unreadable (audit 0.2.9 H2): set aside, never written over as "no list yet".
            if (indexFile.exists()) { setAsideIndex(); return }
            if (folders().isEmpty()) writeIndex(emptyList())
            return
        }
        if (o.optInt("v") >= 2) return
        val now = System.currentTimeMillis()
        val packs = index().orEmpty().map { p ->
            val at = if (p.converts) convDir(p).lastModified() else 0L
            p.copy(addedFrom = p.addedFrom ?: p.archive ?: p.file, addedAt = if (at > 0) at else now)
        }
        writeIndex(packs)
        val all = folders()
        val keep = all.filter { f -> packs.any { it.folder == f.uri && !it.converts } }
        writeFolders(keep)
        for (f in all) if (f !in keep) releaseIfDone(f.uri)
        JLog.i(TAG, "texture packs: moved to added packs: ${packs.size} packs, ${keep.size} older folders still read in place")
    }

    /** [migrate], then deletes what no pack owns in conv/ (a stopped conversion of a removed pack writes on for a moment). */
    fun tidy() {
        migrate()
        // Only with a list that was read (audit 0.2.9 H2): a missing or unreadable one deleted every converted pack. Not
        // while an unreadable list is set aside either: what it listed may still be in conv/.
        val list = index() ?: return
        if (dir.listFiles()?.any { it.name.startsWith("index.json.bad") } == true) return
        val keep = list.filter { it.converts }.map { convDir(it).name }.toSet()
        File(dir, "conv").listFiles()?.forEach { if (it.isDirectory && it.name !in keep) it.deleteRecursively() }
    }

    fun freeSpace(): Long = dir.apply { mkdirs() }.usableSpace

    private fun forget(p: TexPack) {
        if (p.converts) convDir(p).deleteRecursively()
        // Its "is ready" / "waits for room" note goes too (Pocket Block 2026-11-16: it stayed after the folder was removed).
        try { context.getSystemService(android.app.NotificationManager::class.java)?.cancel(TexConvertService.resultId(p.id)) }
        catch (e: Exception) { }
        for (which in listOf("pack", "own")) shot(p, which).delete()
    }

    /** The packs added (queue 5ad), or null before there's a list. */
    /** An index.json that can't be read is renamed index.json.bad-<time> (kept for a report), so Add and Remove start a new one. */
    private fun setAsideIndex() {
        val bad = File(dir, "index.json.bad-${System.currentTimeMillis()}")
        JLog.e(TAG, "texture packs: index.json can't be read (${indexFile.length()} bytes), kept as ${bad.name}; converted packs are kept")
        if (!indexFile.renameTo(bad)) JLog.e(TAG, "texture packs: can't set index.json aside")
    }

    fun index(): List<TexPack>? = readJson(indexFile)?.optJSONArray("packs")?.let { a ->
        (0 until a.length()).mapNotNull { i -> try { TexPack.of(a.getJSONObject(i)) } catch (e: Exception) { null } }
    }

    // ---- PNG packs: converted once (2026-11-15) -------------------------------------------------------------

    /** A PNG pack's conversion folder (by its document id, so two packs for one game don't share it). */
    fun convDir(p: TexPack): File = File(dir, "conv/" + Integer.toHexString(p.id.hashCode()) + "-" + com.joeysretro.joey64.controls.ControlsStore.safe(p.packName))
    /** The .hts the core made from [p]'s PNGs (named after the ROM it was made at), or null before. */
    fun converted(p: TexPack): File? = convDir(p).listFiles { f -> f.isFile && f.name.endsWith(TexPacks.SUFFIX) }?.firstOrNull()
    fun isConverted(p: TexPack) = p.kept != null || converted(p)?.let { TexPacks.htsWhole(it) } == true
    /**
     * The copy's entries were written again as LZ4, or that was tried (research idea 2, 2026-12-07): `lz4` in its folder.
     * Copies made before it get the pass once, in the background, as a conversion step. What the file says: [TexRepack].
     */
    fun isRepacked(p: TexPack) = TexRepack.settled(repackMarker(p))
    /** The `lz4` file's text, "" when it's there but can't be read, null without one. */
    fun repackMarker(p: TexPack): String? = File(convDir(p), "lz4").let { f -> if (!f.isFile) null else runCatching { f.readText().trim() }.getOrDefault("") }
    fun markRepacked(p: TexPack, how: String) = try { File(convDir(p), "lz4").writeText(how) } catch (e: Exception) { }
    /**
     * A pass that never came back (its process is gone and the marker still says "trying"): the pack keeps the file it
     * had. A crash in the core happens once, not at every start (audit of batch-1207, 2026-12-07); a pass cut short any
     * other way (Joey64 closed, the device off) goes on from its last save point ([TexRepack]), so its copy stays.
     */
    fun endStoppedRepack(p: TexPack) {
        val now = TexRepack.after(repackMarker(p), { TexRepack.converterRuns(context, it) }, { TexRepack.converterCrashed(context, it) }) { repackSaved(p) } ?: return
        if (TexRepack.settled(now) || repackSaved(p) == 0L) dropRepackParts(p)
        JLog.i(TAG, "texture packs: the LZ4 pass of ${p.shown} was stopped before its end: $now")
        markRepacked(p, now)
    }
    /** How far an unfinished LZ4 pass of [p] is saved, in bytes of its copy. */
    private fun repackSaved(p: TexPack): Long = converted(p)?.let { TexRepack.savedBytes(TexRepack.noteOf(it)) } ?: 0L
    /** An unfinished LZ4 pass's copy and note go ([but]: these stay). */
    fun dropRepackParts(p: TexPack, but: List<File> = emptyList()) {
        convDir(p).listFiles { f -> TexRepack.isPart(f) && f !in but }?.forEach { it.delete() }
    }
    /** Made, but its LZ4 pass is still to do. */
    fun needsRepack(p: TexPack) = p.kept == null && p.converts && isConverted(p) && !isRepacked(p)
    /** The PNG copy is in place (the core builds the .hts from it at the game's next start). */
    fun isCopied(p: TexPack) = File(convDir(p), "copied").isFile

    /** [p] can play now: read in place (a .hts still being copied in is read where it is meanwhile), or its copy is made. */
    fun playable(p: TexPack) = !p.converts || (p.copies && !isConverted(p)) || isConverted(p) || (p.png && isCopied(p))

    /** There is room for [p]'s LZ4 pass now. */
    fun roomToRepack(p: TexPack): Boolean = repackRoom(p).let { (need, free) -> free >= need }
    private fun repackRoom(p: TexPack): Pair<Long, Long> =
        (converted(p).let { f -> if (f == null) 0L else TexRepack.room(f.length(), TexRepack.copyOf(f).length()) } + (64L shl 20)) to dir.apply { mkdirs() }.usableSpace

    /** The room [p]'s conversion still needs (the PNGs not copied yet, then the .hts, about the pack's size; a .htc only
     *  the .hts, a little bigger than it; one in an archive also the .htc taken out first; a .hts in an archive itself)
     *  and the room free.
     */
    fun room(p: TexPack): Pair<Long, Long> {
        // Moving a made pack to the data folder needs no room here (the folder's own is found out by the copy).
        if (needsKeep(p)) return 0L to 1L
        // The LZ4 pass writes a second copy beside the first (about as big, a little smaller) before replacing it;
        // what an unfinished pass left of it is there already.
        if (needsRepack(p)) return repackRoom(p)
        if (p.copies) return (p.size + (64L shl 20)) to freeSpace()
        if (p.takenOut) return (p.size + (64L shl 20)) to dir.apply { mkdirs() }.usableSpace
        if (p.htc) return (p.size + p.size / 20 + (if (p.archiveUri != null) p.size else 0L) + (64L shl 20)) to dir.apply { mkdirs() }.usableSpace
        val copied = convDir(p).walkTopDown().filter { it.isFile && it.name.endsWith(".png", ignoreCase = true) }.sumOf { it.length() }
        val need = (p.size - copied).coerceAtLeast(0) + p.size + (64L shl 20)
        return need to dir.apply { mkdirs() }.usableSpace
    }

    /** What [copyPngs] did: the PNGs in the pack (the build's total), or why not. */
    data class Copied(val pngs: Int, val why: TexFail?)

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
        } catch (e: Exception) { return Copied(0, TexFail(TexFail.Reason.FolderUnreadable)) }
        val files = space.walkOrNull(maxDepth = 6) ?: return Copied(0, TexFail(TexFail.Reason.FolderUnreadable))
        val pngs = files.filter { (_, e) -> !e.second.isDir && e.second.name.endsWith(".png", ignoreCase = true) }
        if (pngs.isEmpty()) return Copied(0, TexFail(TexFail.Reason.NoPngs))
        val total = pngs.sumOf { it.second.second.size }.coerceAtLeast(1)
        var done = 0L
        var failed = 0
        for ((n, f) in pngs.withIndex()) {
            val (path, e) = f
            // The storage filled meanwhile: stopped with the rest free, not each file failed and the pack given up for good.
            if (freeSpace() < TexArchives.MIN_ROOM) return Copied(pngs.size, TexArchives.NO_ROOM)
            if (n % 256 == 255 && index().orEmpty().none { it.id == p.id }) return Copied(pngs.size, TexFail(TexFail.Reason.Removed))
            val to = File(out, (listOf(romName) + path).joinToString("/"))
            // Display names come from the documents provider (audit 0.2.9): one that is "..", or holds a '/', must not
            // write outside the conversion folder.
            if (path.any { it.isEmpty() || it == "." || it == ".." || '/' in it || '\\' in it } ||
                !to.canonicalPath.startsWith(out.canonicalPath + File.separator)) {
                failed++; JLog.w(TAG, "texture packs: left out a file with an unsafe name: ${e.second.name}"); continue
            }
            if (!resumePng(to, e.second.size, hold) {
                    context.contentResolver.openInputStream(space.documentUri(e.first))
                }) {
                failed++
                JLog.w(TAG, "texture packs: can't copy ${e.second.name}")
                continue
            }
            done += e.second.size
            progress(done, total)
        }
        if (failed > 0) {
            JLog.w(TAG, "texture packs: $failed of ${pngs.size} PNGs of ${p.shown} couldn't be copied")
            return Copied(pngs.size, TexFail.filesNotCopied(failed, pngs.size))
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

    /**
     * Packs whose conversion failed for a reason that would come again (audit 0.2.9: a cut-short 11 GB .hts was copied in
     * full at every start): id -> why, kept while the pack is the same (its size and when it was added). A read failure
     * (a card taken out) isn't kept, so it's tried again; Remove and Add again tries it again too.
     */
    private val failuresFile = File(dir, "failures.json")
    private fun failKey(p: TexPack) = "${p.size}:${p.addedAt}"

    /** Saved as a reason code; one saved as English before the codes is still read ([TexFail.read]). */
    fun lastingFailure(p: TexPack): TexFail? =
        TexFail.read(readJson(failuresFile)?.optJSONObject(p.id)?.takeIf { it.optString("key") == failKey(p) }?.optString("why"))

    @Synchronized fun noteFailure(p: TexPack, why: TexFail?) {
        val o = readJson(failuresFile) ?: JSONObject()
        if (why == null) { if (!o.has(p.id)) return; o.remove(p.id) }
        else o.put(p.id, JSONObject().put("key", failKey(p)).put("why", why.encode()))
        writeJson(failuresFile, o)
    }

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
     * opened through its folder's grant and linked as `run/<n>/<romName>_HIRESTEXTURES.hts` (the descriptor stays open while
     * the core may read it; the core reads the descriptor it points to), checked through the descriptor to load whole (else GLideN64
     * would write an empty cache over it); a PNG pack runs from its conversion folder. [more]: beside the one the core
     * has now, which stays open and linked until [letGo].
     */
    fun prepare(p: TexPack, romName: String, more: Boolean = false): Prep {
        if (!more) letGo(null)
        // In the data folder's textures/: read there through a descriptor, as a pack read in place.
        p.kept?.let { name ->
            val pfd = try { DataFolders.current(context).openFd(DataKind.Textures, name, "r") } catch (e: Exception) {
                JLog.w(TAG, "texture packs: can't open textures/$name: $e"); null } ?: return NotReady(Why.Unreachable)
            return linked(pfd, p, romName, name)
        }
        // A .hts still being copied in (queue 5ad) is read where it is meanwhile; its pick's grant is held until it's in.
        if (p.converts && !(p.copies && !isConverted(p))) {
            // A copied or taken-out .hts the core can't load whole is never handed over (audit 0.2.9: GLideN64 writes an
            // empty cache over a pack it can't load, and conv/ is writable): it goes, so it's copied again.
            val made = converted(p)
            if (made != null && !p.png && TexPacks.htsWhole(made) && !TexPacks.htsLoads(made)) {
                JLog.w(TAG, "texture packs: ${made.name} of ${p.shown} doesn't load whole, made again")
                convDir(p).deleteRecursively()
                return NotReady(Why.NotCopied)
            }
            // Renamed only once it's made (audit 0.2.9): a header name differing in case renamed the folder the
            // converter was copying PNGs into.
            if (!playable(p)) return NotReady(Why.NotCopied)
            nameFor(p, romName)
            return Ready(convDir(p), p)
        }
        val pfd = try { context.contentResolver.openFileDescriptor(Uri.parse(p.id), "r") } catch (e: Exception) { JLog.w(TAG, "texture packs: can't open ${p.file}: $e"); null }
            ?: return NotReady(Why.Unreachable)
        return linked(pfd, p, romName, p.file)
    }

    /** [pfd] (held until [letGo]) linked as `run/<n>/<romName>_HIRESTEXTURES.hts` and checked to load whole through it. */
    private fun linked(pfd: android.os.ParcelFileDescriptor, p: TexPack, romName: String, shownFile: String): Prep {
        val run = synchronized(held) { File(runs, "${++runNo}").also { held.add(it to pfd) } }
        run.deleteRecursively(); run.mkdirs()
        val link = File(run, romName + TexPacks.SUFFIX)
        val why = try {
            android.system.Os.symlink("/proc/self/fd/${pfd.fd}", link.path)
            if (TexPacks.htsLoadable(pfd.fileDescriptor)) null else { JLog.w(TAG, "texture packs: $shownFile isn't a pack the core loads whole"); Why.NotAPack }
        } catch (e: Exception) { JLog.w(TAG, "texture packs: can't read $shownFile: $e"); Why.Unreachable }
        if (why == null) return Ready(run, p)
        letGo { it == run }
        return NotReady(if (p.copies && p.kept == null) Why.NotCopied else why)
    }

    // ---- The data folder's textures/ (2026-12-07) -------------------------------------------------------------

    /** The made .hts's name and size, wherever it is (textures/ or conv/), or null before it's made. */
    fun made(p: TexPack): Pair<String, Long>? = p.kept?.let { it to p.size } ?: converted(p)?.takeIf { TexPacks.htsWhole(it) }?.let { it.name to it.length() }

    /**
     * [p] is made (and past its LZ4 pass) in conv/ while a data folder is picked: it moves to the folder's textures/. One
     * with no room for that pass moves without it: it stayed on the full storage for good.
     */
    fun needsKeep(p: TexPack): Boolean = p.kept == null && p.converts && (!needsRepack(p) || !roomToRepack(p)) &&
        converted(p)?.let { TexPacks.htsWhole(it) } == true && selectedTree() != null

    /** A free name in textures/ for [p]: `<pack name>_HIRESTEXTURES.hts`, else `... (2).hts` and on. */
    fun keptName(space: com.joeysretro.joey64.launcher.storage.FileSpace, p: TexPack, size: Long, same: (String) -> Boolean): String {
        val base = com.joeysretro.joey64.controls.ControlsStore.safe(p.packName) + "_HIRESTEXTURES"
        var n = 1
        while (true) {
            val name = if (n == 1) "$base.hts" else "$base ($n).hts"
            val there = space.list(listOf(DataKind.Textures.dir)).firstOrNull { it.name == name } ?: return name
            // Copied before, cut off before the list was written: the same file is used again.
            if (there.size == size && same(name)) return name
            n++
        }
    }

    /** [p] is now played from textures/[name]: the list says so, the sidecar keeps its names, and its conv/ copy goes. */
    @Synchronized fun markKept(p: TexPack, name: String, size: Long,
                               destination: com.joeysretro.joey64.launcher.storage.FileSpace): Boolean {
        if (!recordKeptPack(p, name, size, destination, sidecarName, ::index, ::writeIndex)) return false
        convDir(p).deleteRecursively()
        JLog.i(TAG, "texture packs: ${p.shown} moved to the data folder as textures/$name")
        return true
    }

    private val sidecarName = "joey64-packs.json"

    /** Remove: the kept file goes from textures/, and its sidecar line. */
    private fun unkeep(name: String): Boolean = try {
        removeKeptPack(DataFolders.current(context).space, name, sidecarName).also {
            if (!it) JLog.w(TAG, "texture packs: removal not confirmed for textures/$name")
        }
    } catch (e: Exception) {
        JLog.w(TAG, "texture packs: removing textures/$name: $e")
        false
    }

    /**
     * The data folder's textures/ against the list (each launcher start and Video tab read, through TexConvert.kick): a
     * .hts there that isn't on the list is added, played where it is (a new install on the same folder, or one put
     * there by hand), named as the sidecar says; a kept pack whose file is gone from a folder that was read goes off the list.
     */
    @Synchronized fun adoptKept() {
        if (indexFile.exists() && index() == null) return
        val space = DataFolders.current(context).space
        val files = ((space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace).let { if (it != null) it.listOrNull(listOf(DataKind.Textures.dir))
            else space.list(listOf(DataKind.Textures.dir)) }) ?: return
        val hts = files.filter { !it.isDir && it.name.endsWith(".hts", ignoreCase = true) && it.name.contains("_HIRESTEXTURES", ignoreCase = true) }
        val list = index().orEmpty()
        val names = hts.map { it.name }.toSet()
        val gone = list.filter { it.kept != null && it.kept !in names }
        val have = list.mapNotNullTo(mutableSetOf()) { it.kept }
        have += pendingKeptNames(list, hts.filter { it.name !in have }, ::converted)
        val found = adoptNewKept(space, files, hts, have, sidecarName) ?: return
        if (found.isEmpty() && gone.isEmpty()) return
        writeIndex(list.filter { it !in gone } + found)
        for (p in gone) JLog.w(TAG, "texture packs: textures/${p.kept} is gone from the data folder, ${p.shown} off the list")
        if (found.isNotEmpty()) JLog.i(TAG, "texture packs: found ${found.size} in the data folder's textures/: ${found.joinToString { it.shown }}")
    }

    private val runs = File(dir, "run")

    /** The core has [inUse] now (null: nothing): the files opened for the others are closed and their links go. */
    fun letGo(inUse: File?) {
        letGo { it != inUse }
        if (inUse == null) runs.deleteRecursively()
    }
    /** [run], made ready, won't be given to the core. */
    fun drop(run: File) = letGo { it == run }
    private fun letGo(which: (File) -> Boolean) = synchronized(held) {
        for (h in held.filter { which(it.first) }) {
            h.first.deleteRecursively()
            try { h.second.close() } catch (e: Exception) {}
            held.remove(h)
        }
    }

    /** [p]'s picture with it ("pack") or the game's own ("own"); taken in play (2026-11-15). By pack, so two packs for one game keep their own. */
    fun shot(p: TexPack, which: String) = File(shots, Integer.toHexString(p.id.hashCode()) + "-" +
        com.joeysretro.joey64.controls.ControlsStore.safe(p.packName) + "-" + which + ".png")

    private fun writeFolders(list: List<Folder>) = writeJson(foldersFile, JSONObject().put("folders",
        JSONArray(list.map { f -> JSONObject().put("uri", f.uri).put("name", f.name).apply { if (f.file) put("file", true).put("size", f.size) } })))
    /** v 2: the list of added packs (queue 5ad, [migrate]). */
    private fun writeIndex(list: List<TexPack>) = writeJson(indexFile, JSONObject().put("v", 2).put("packs", JSONArray(list.map { it.toJson() })))

    private fun displayName(uri: Uri): String? = StoreFiles.treeName(context, uri)
    private fun readJson(f: File): JSONObject? = StoreFiles.readJson(f)
    private fun writeJson(f: File, o: JSONObject) = StoreFiles.writeJson(f, o, TAG)

    companion object {
        private const val TAG = "Joey64TexPacks"
        /** The open .hts files the core reads through /proc/self/fd, by their links' folders (one game at a time; two while a pack changes). */
        private val held = ArrayList<Pair<File, android.os.ParcelFileDescriptor>>()
        private var runNo = 0
    }
}
