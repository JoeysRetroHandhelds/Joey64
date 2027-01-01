package com.joeysretro.joey64.launcher.boxart

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.ArtKind
import com.joeysretro.joey64.launcher.data.ShownFile
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.storage.TreeSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * The player's own box art folder: which of its pictures is which game's ([OwnArtRules]). Only ever read: a picture is
 * shown straight from the folder. What was matched is kept, so covers show at once at the next start and stay matched
 * while the folder's card is out.
 */
object OwnArt {
    /** [folders]: where the pictures were found, from the storage [place] down. [open]: the folder could be read last time. */
    data class State(val tree: String, val place: String, val folders: List<String>, val pictures: Map<String, OwnPicture> = emptyMap(),
                     val games: Int = 0, val open: Boolean = true) {
        /** Keep matches while the card is out, but don't offer to replace a chosen cover with one. */
        fun available(md5: String) = if (open) pictures[md5] else null

        /** Matches also include hidden games and games on another card. Count only the current library. */
        fun matched(visible: List<com.joeysretro.joey64.launcher.data.LibraryGame>) =
            visible.count { it.md5 in pictures }
    }

    /** What a folder picked during setup has, before there is a library. */
    data class Look(val tree: Uri, val place: String, val folders: List<String>, val games: Int)

    /** Read while drawing, so a tile follows it. Null: no folder. */
    var state by mutableStateOf<State?>(null); private set
    var looking by mutableStateOf(false); private set
    /** Games that show their downloaded cover although the folder has a picture (Box art, Downloaded art). */
    private var notFor by mutableStateOf<Set<String>>(emptySet())
    /** The folder was looked at since Joey64 started, or since it was picked. */
    @Volatile private var looked = false
    private var space: TreeSpace? = null
    private val one = Mutex()

    fun picture(md5: String): OwnPicture? = state?.pictures?.get(md5)
    /** [md5]'s game shows its picture from the folder, unless one was chosen for that game. */
    fun covers(md5: String) = picture(md5) != null && md5 !in notFor
    /** As [covers], and the folder can be read. */
    fun cover(md5: String): Cover? = picture(md5)?.takeIf { state?.open == true && md5 !in notFor }?.let { Cover.own(md5, it) }

    /** What was matched last time, for the folder [tree] in use. Before the first covers are drawn. */
    fun start(context: Context, tree: String?) {
        notFor = prefs(context).getStringSet(NOT_FOR, null)?.toSet().orEmpty()
        if (tree == null) { state = null; return }
        if (state?.tree == tree) return
        state = read(context)?.takeIf { it.tree == tree } ?: empty(context, tree)
    }

    private fun empty(context: Context, tree: String) = FolderNames.of(context, tree.toUri()).let { State(tree, it.place, it.folders) }

    @Synchronized private fun space(context: Context, tree: String): TreeSpace =
        space?.takeIf { it.treeUri.toString() == tree } ?: TreeSpace(context.applicationContext.contentResolver, tree.toUri()).also { space = it }

    internal fun open(context: Context, picture: OwnPicture): java.io.InputStream? {
        val tree = state?.tree ?: return null
        if (picture.size > MAX_BYTES) return null
        return try { space(context, tree).openDirect(picture.path) } catch (_: Exception) { null }
    }

    private fun readable(context: Context, picture: OwnPicture) = coverOrNull {
        open(context, picture)?.use { it.read() >= 0 }
    } == true

    private fun bytes(context: Context, picture: OwnPicture) = coverOrNull {
        open(context, picture)?.use { it.readBytes() }?.takeIf { it.isNotEmpty() }
    }

    /** [md5]'s picture didn't read: the folder can't be opened, or this file is gone or no picture (left out until the next look). */
    fun failed(context: Context, md5: String, picture: OwnPicture) {
        val s = state ?: return
        if (s.pictures[md5] != picture) return
        val open = space(context, s.tree).readable()
        synchronized(this) {
            val now = state?.takeIf { it.tree == s.tree } ?: return
            state = if (!open) now.copy(open = false) else now.copy(pictures = now.pictures - md5)
        }
        JLog.w(TAG, if (open) "own box art: a picture can't be read, left out" else "own box art: the folder can't be opened now")
    }

    /** Whether the folder has to be looked at before covers are looked up. */
    fun toLook(tree: String?) = tree != null && (!looked || state?.tree != tree)
    /** The folder couldn't be opened last time and can be now. */
    fun back(context: Context) = state?.let { !it.open && space(context, it.tree).readable() } == true

    /**
     * Looks through the folder and matches it to the library, then removes downloaded covers of games it has a picture for.
     * A folder that can't be read, or only in part, changes no match. True when covers may look different.
     */
    suspend fun look(context: Context, db: LibraryDb): Boolean = withContext(Dispatchers.IO) {
        one.withLock {
            val before = state ?: return@withLock false
            looking = true
            try {
                val at = space(context, before.tree)
                at.invalidateAfterSync()
                val seen = see(at, before.tree)
                // Some storages list a folder as empty that isn't: then what was there still opens.
                val lost = seen != null && seen.second.isEmpty() && before.pictures.values.firstOrNull()?.let { readable(context, it) } == true
                if (seen == null || lost) {
                    val open = lost || at.readable() && before.pictures.values.firstOrNull()?.let { readable(context, it) } == true
                    change(before.tree) { it.copy(open = open) }
                    JLog.w(TAG, "own box art: the folder couldn't be listed, nothing changes")
                    return@withLock before.open != open
                }
                val games = db.filesByGame().groupBy { it.md5 }
                val table = BoxArtTable.get(context)
                val pictures = OwnArtRules.Pictures(seen.second)
                val hits = games.mapNotNull { (md5, files) -> pictures.of(files.map(::nameOf), table[md5])?.let { md5 to it } }.toMap()
                val good = whole(at, hits.values.toSet() - before.pictures.values.toSet()) + before.pictures.values
                val name = FolderNames.of(context, before.tree.toUri())
                val inside = seen.first.firstOrNull().orEmpty()
                val now = State(before.tree, name.place, name.folders + inside, hits.filterValues { it in good }, games.count { (_, f) -> !f[0].hidden })
                if (!change(before.tree) { now }) return@withLock false
                looked = true
                write(context, now)
                JLog.i(TAG, "own box art: ${seen.second.size} pictures, ${now.pictures.size} of ${games.size} games have one")
                retire(context, db)
                now.pictures != before.pictures || !before.open
            } finally { looking = false }
        }
    }

    /** As [state] is now, unless another folder was picked or it was let go meanwhile. */
    @Synchronized private fun change(tree: String, to: (State) -> State): Boolean {
        val now = state?.takeIf { it.tree == tree } ?: return false
        state = to(now)
        return true
    }

    private fun see(at: TreeSpace, tree: String): Pair<List<List<String>>, List<OwnPicture>>? {
        val picked = DocumentsContract.getTreeDocumentId(tree.toUri()).substringAfter(':').split('/').filter { it.isNotEmpty() }
        val folders = OwnArtRules.coverFolders(picked, at::listKnown) ?: return null
        return folders to (OwnArtRules.pictures(folders, at::listKnown) ?: return null)
    }

    /** Those of [pictures] that are pictures: their first bytes give a size. A few at a time. */
    private suspend fun whole(at: TreeSpace, pictures: Set<OwnPicture>): Set<OwnPicture> = coroutineScope {
        val few = Dispatchers.IO.limitedParallelism(4)
        pictures.map { p -> async(few) {
            coverOrNull {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (p.size <= MAX_BYTES) at.openDirect(p.path)?.use { BitmapFactory.decodeStream(it, null, o) }
                p.takeIf { o.outWidth > 0 && o.outHeight > 0 }
            }
        } }.awaitAll().filterNotNull().toSet()
    }

    /** What the picked folder [tree] has for the game files [roms] (paths), before there is a library. Null: it can't be read. */
    suspend fun preview(context: Context, tree: Uri, roms: List<List<String>>): Look? = withContext(Dispatchers.IO) {
        val at = TreeSpace(context.applicationContext.contentResolver, tree)
        val (folders, all) = see(at, tree.toString()) ?: return@withContext null
        val pictures = OwnArtRules.Pictures(all)
        val hits = roms.map { p -> pictures.of(listOf(RomName(p.dropLast(1), p.last().substringBeforeLast('.'))), null) }
        val good = whole(at, hits.filterNotNull().toSet())
        val name = FolderNames.of(context, tree)
        Look(tree, name.place, name.folders + folders.firstOrNull().orEmpty(), hits.count { it in good })
    }

    /** A game's file by name and folders, from its document's address. */
    private fun nameOf(f: ShownFile): RomName {
        val id = try { DocumentsContract.getDocumentId(f.uri.toUri()) } catch (e: Exception) { "" }
        return RomName(id.substringAfter(':').split('/').dropLast(1), f.name.substringBeforeLast('.'))
    }

    /** After a game went back to its picture here: its downloaded cover goes. */
    suspend fun tidy(context: Context, db: LibraryDb) = withContext(Dispatchers.IO) { one.withLock { retire(context, db) } }

    /** Downloaded covers of games whose picture here decodes go, so none is kept twice; they're looked up again if the folder goes. */
    private suspend fun retire(context: Context, db: LibraryDb) {
        val store = Covers.store(context)
        val there = store.names() ?: return
        val s = state ?: return
        val twice = s.pictures.filterKeys { covers(it) && Cover.downloaded(it).name in there }
        var gone = 0
        for (row in db.artOfGames(twice.keys)) {
            kotlin.coroutines.coroutineContext.ensureActive()
            if (row.kind == ArtKind.Custom.db || row.kind == ArtKind.Hidden.db) continue
            if (state?.tree != s.tree) return
            val bytes = bytes(context, twice.getValue(row.md5)) ?: continue
            if (!Covers.whole(bytes)) continue
            store.drop(Cover.downloaded(row.md5).name)
            db.forgetArt(row.gameId)
            gone++
        }
        if (gone > 0) JLog.i(TAG, "own box art: $gone downloaded covers removed, the folder has those games")
    }

    /** Games without a picture in the folder or one chosen for that game, by name, with the file name a picture needs. */
    suspend fun without(db: LibraryDb): List<Pair<ShownFile, String>> = withContext(Dispatchers.IO) {
        val have = state?.pictures.orEmpty()
        val left = db.filesByGame().filter { !it.hidden }.distinctBy { it.md5 }.filter { it.md5 !in have }
        val chosen = db.artOfGames(left.map { it.md5 }.toSet()).filter { it.kind == ArtKind.Custom.db }.map { it.md5 }.toSet()
        left.filter { it.md5 !in chosen }
            .sortedBy { it.title.lowercase() }.map { it to it.name.substringBeforeLast('.') + ".png" }
    }

    /** [md5]'s game shows its picture from the folder (true) or its downloaded cover. */
    fun use(context: Context, md5: String, own: Boolean) {
        notFor = if (own) notFor - md5 else notFor + md5
        prefs(context).edit().putStringSet(NOT_FOR, notFor).apply()
    }

    /** The folder [tree] is the box art folder from now on; null: there is none. */
    @Synchronized fun set(context: Context, tree: String?) {
        looked = false
        space = null
        notFor = emptySet()
        prefs(context).edit().remove(NOT_FOR).apply()
        file(context).delete()
        state = tree?.let { empty(context, it) }
    }

    /** Where Android's picker opens: ES-DE's covers on any storage, as far down as there is a folder. Null: none. May wait for a card. */
    fun pickerStart(context: Context): Uri? {
        val storage = context.getSystemService(StorageManager::class.java)
        for (dir in context.getExternalFilesDirs(null).filterNotNull()) {
            val root = File(dir.path.substringBefore("/Android/data/"))
            val volume = storage.getStorageVolume(root) ?: continue
            val id = if (volume.isPrimary) "primary" else volume.uuid ?: continue
            val at = START.firstOrNull { File(root, it).isDirectory } ?: continue
            return DocumentsContract.buildDocumentUri(RomFolders.EXTERNAL_STORAGE, "$id:$at")
        }
        return null
    }

    private fun write(context: Context, s: State) { try {
        val games = JSONObject()
        for ((md5, p) in s.pictures) games.put(md5, JSONArray().put(p.size).put(p.modified).apply { p.path.forEach { put(it) } })
        val o = JSONObject().put("tree", s.tree).put("place", s.place).put("folders", JSONArray(s.folders)).put("games", s.games).put("pictures", games)
        val part = File(context.filesDir, "$FILE.part")
        part.writeText(o.toString())
        if (!part.renameTo(file(context))) throw IOException("can't rename")
    } catch (e: Exception) { JLog.w(TAG, "own box art: the matches weren't kept: $e") } }

    private fun read(context: Context): State? = try {
        file(context).takeIf { it.isFile }?.let { f ->
            val o = JSONObject(f.readText())
            val games = o.getJSONObject("pictures")
            State(o.getString("tree"), o.getString("place"), o.getJSONArray("folders").let { a -> List(a.length()) { a.getString(it) } },
                games.keys().asSequence().associateWith { k -> games.getJSONArray(k).let { a -> OwnPicture(List(a.length() - 2) { a.getString(it + 2) }, a.getLong(0), a.getLong(1)) } }, o.getInt("games"))
        }
    } catch (e: Exception) { null }

    private fun file(context: Context) = File(context.filesDir, FILE)
    private fun prefs(context: Context) = context.getSharedPreferences("box_art", Context.MODE_PRIVATE)
    private const val TAG = "Joey64BoxArt"
    private const val FILE = "own-boxart.json"
    private const val NOT_FOR = "not_from_folder"
    /** No cover is this big; one read whole would take the app's memory. */
    private const val MAX_BYTES = 32L * 1024 * 1024
    private val START = listOf("ES-DE/downloaded_media/n64/covers", "ES-DE/downloaded_media/n64", "ES-DE/downloaded_media", "ES-DE")
}
