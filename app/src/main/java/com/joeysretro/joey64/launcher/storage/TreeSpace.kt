package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.InputStream
import java.io.OutputStream

/**
 * A folder the user picked, through the Storage Access Framework. [treeUri] is the tree URI the
 * picker returned (its permission taken with takePersistableUriPermission), [rootDocId] the
 * document the space starts at: the picked folder itself, or a folder inside it (the `n64`
 * folder in a picked `ROMs`).
 *
 * Listing uses one query per folder with only the columns we read
 * (buildChildDocumentsUriUsingTree + a projection), not DocumentFile.listFiles(), which makes a
 * query per child for each property. Paths resolve folder by folder, and each folder's listing
 * is cached until something in it changes here (create, write, rename, delete), so opening many
 * files in one folder costs one listing: without it every open listed its folder again, and
 * Import from RetroArch spent ~25 s listing 30 folders over a thousand times on the Thor.
 * Safe to read from several threads.
 */
class TreeSpace(
    private val resolver: ContentResolver,
    val treeUri: Uri,
    val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri),
    private val scanningRoms: Boolean = false,
) : FileSpace {

    internal data class Child(val docId: String, val entry: SpaceEntry)

    /** Folder path → its document id. Cleared on anything that changes the tree's shape. */
    private val dirIds = HashMap<List<String>, String>().apply { put(emptyList(), rootDocId) }
    /** Folder document id → its listing. */
    private val listings = HashMap<String, List<Child>>()
    private val lock = Any()

    fun documentUri(docId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    private fun children(docId: String): List<Child> = childrenOrNull(docId) ?: emptyList()

    /**
     * The folder's listing, or null when it couldn't be read. A failed listing isn't kept: kept as empty, the next
     * write took the file for missing and created "name (1)" beside it, which then got the save (code audit 2026-11-07).
     */
    private fun childrenOrNull(docId: String): List<Child>? {
        val seen = synchronized(lock) { listings[docId]?.let { return it }; generation(docId) }
        val out = query(docId) ?: return null
        // Kept only when nothing in the folder changed while it was read. A listing begun before another thread
        // created its file, and finished after, left that file out of the cache for good: its rename found nothing
        // and its clean-up delete took it for gone, so the copy stayed a .joey64-part (Thor 2026-11-13, Import from
        // RetroArch on 4 threads into an SD card folder: 41 of 222 files).
        synchronized(lock) { if (generation(docId) == seen) listings[docId] = out }
        return out
    }

    /** Folder document id → how many times something in it changed here; [forgetDirs] bumps [epoch] for all. */
    private val generations = HashMap<String, Long>()
    private var epoch = 0L
    private fun generation(docId: String) = (generations[docId] ?: 0L) + (epoch shl 32)

    /** Drops the cached listing of the folder [docId], after something in it changed. */
    private fun changed(docId: String) = synchronized(lock) {
        listings.remove(docId)
        generations[docId] = (generations[docId] ?: 0L) + 1
    }

    private fun query(docId: String, recovering: Boolean = false): List<Child>? {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val out = ArrayList<Child>()
        try {
            val cursor = resolver.query(uri, PROJECTION, null, null, null) ?: run { JLog.w(TAG, "listing $docId: no answer"); return null }
            cursor.use { c ->
                if (scanningRoms) return readChildren(c) { c.incomplete() }
                if (recovering && c.incomplete()) return null
                while (c.moveToNext()) {
                    if (recovering && (c.isNull(0) || c.isNull(1) || c.isNull(2))) return null
                    val isDir = c.getString(2) == Document.MIME_TYPE_DIR
                    out += Child(
                        docId = c.getString(0),
                        entry = SpaceEntry(
                            name = c.getString(1) ?: continue,
                            isDir = isDir,
                            size = if (c.isNull(3)) 0 else c.getLong(3),
                            modified = if (c.isNull(4)) 0 else c.getLong(4),
                        ),
                    )
                }
                if (recovering && (c.incomplete() || out.size != c.count)) return null
            }
        } catch (e: Exception) {
            // A folder deleted under us, or the permission was revoked in system settings.
            JLog.w(TAG, "listing $docId failed: $e")
            return null
        }
        return out
    }

    /**
     * Forgets the cached ids of [dir] and every folder inside it, after it was deleted or
     * renamed. Never the root: clearing the whole cache once dropped the root's own entry, and
     * the next lookup recursed until the stack overflowed (found on the Thor, moving data back).
     */
    private fun forgetDirs(dir: List<String>) {
        if (dir.isEmpty()) return
        synchronized(lock) {
            dirIds.keys.removeAll { it.size >= dir.size && it.subList(0, dir.size) == dir }
            // Folder ids below it may be gone too; listings are cheap to read again.
            listings.clear()
            epoch++
        }
    }

    /** A separate handle changed the tree. Even cached directory IDs can now be stale. */
    internal fun invalidateAfterSync() = synchronized(lock) {
        dirIds.clear()
        dirIds[emptyList()] = rootDocId
        listings.clear()
        epoch++
    }

    private fun dirId(dir: List<String>, create: Boolean): String? {
        if (dir.isEmpty()) return rootDocId
        synchronized(lock) { dirIds[dir] }?.let { return it }
        val parent = dirId(dir.dropLast(1), create) ?: return null
        val name = dir.last()
        val listing = childrenOrNull(parent) ?: return null
        val listed = listing.filter { it.entry.name == name }.let { l -> l.firstOrNull { it.entry.isDir } ?: l.firstOrNull() }
            ?: if (create || listing.isEmpty()) direct(parent, name) else null
        // A plain file has the name: Android would make "states (1)" beside it, which nothing reads, and count the save as in.
        if (listed != null && !listed.entry.isDir) { if (create) JLog.w(TAG, "$name in $parent is a file, not a folder"); return null }
        val found = listed?.docId ?: if (create) createFolder(parent, name) else null
        if (found != null) synchronized(lock) { dirIds[dir] = found }
        return found
    }

    /** The document at [path], or null when there's none (a screenshot to share). */
    fun uriOf(path: List<String>): Uri? = childId(path)?.let { documentUri(it.docId) }

    private fun childId(path: List<String>): Child? {
        if (path.isEmpty()) return null
        val parent = dirId(path.dropLast(1), create = false) ?: return null
        val listing = children(parent)
        return listing.firstOrNull { it.entry.name == path.last() } ?: if (listing.isEmpty()) direct(parent, path.last()) else null
    }

    /**
     * Does [action] to [path]'s document, for a rename to [newName] or, with none, a delete. The kept listing answers when
     * it has the file once and [newName] not at all; anything else is read again first. A folder that can't be listed is a
     * failure: read as empty, a delete that never happened counted as done.
     */
    private fun changeChild(path: List<String>, newName: String?, action: (Child) -> Boolean): Boolean {
        if (path.isEmpty()) return false
        val parent = dirId(path.dropLast(1), create = false) ?: return newName == null && absent(path.dropLast(1))
        var rows = childrenOrNull(parent)
        if (rows == null || rows.count { it.entry.name == path.last() } != 1 || rows.any { it.entry.name == newName }) {
            changed(parent)
            rows = childrenOrNull(parent)
        }
        return changeListedChild(rows, path.last(), newName, { direct(parent, it) }) { child ->
            try {
                action(child)
            } finally {
                changed(parent)
                if (child.entry.isDir) forgetDirs(path)
            }
        }
    }

    /** Whether the folder [dir] is known not to be there: a listing says so, not one that failed. */
    private fun absent(dir: List<String>): Boolean {
        if (dir.isEmpty()) return false
        val parent = dirId(dir.dropLast(1), create = false) ?: return absent(dir.dropLast(1))
        changed(parent)
        val rows = childrenOrNull(parent) ?: return false
        return rows.none { it.entry.name == dir.last() } && direct(parent, dir.last()) == null
    }

    /**
     * [name] in the folder [parentId], looked up by its document id instead of the folder's listing, for providers whose
     * ids are paths ("primary:Joey64Data/saves": the device's own storage and SD cards). Asked before anything is
     * created, and when a listing comes back empty: the Duo's storage provider (Android 16, 2026-12-08) listed every
     * folder of the data folder as empty while each one could still be opened by name, so every write took "saves" and
     * "states" for missing and created "saves (1)" up to "saves (32)", until the provider ran out of names and the
     * saves and save states stopped going in at all. Null when there's none, or the id can't be guessed.
     */
    private fun direct(parentId: String, name: String): Child? {
        if (':' !in parentId || '/' in name) return null
        val id = if (parentId.endsWith(":")) parentId + name else "$parentId/$name"
        val child = try {
            resolver.query(documentUri(id), PROJECTION, null, null, null)?.use { c ->
                if (!c.moveToFirst() || c.getString(1) != name) null
                else Child(
                    docId = c.getString(0),
                    entry = SpaceEntry(
                        name = name,
                        isDir = c.getString(2) == Document.MIME_TYPE_DIR,
                        size = if (c.isNull(3)) 0 else c.getLong(3),
                        modified = if (c.isNull(4)) 0 else c.getLong(4),
                    ),
                )
            }
        } catch (e: Exception) {
            null // Not there (the provider throws FileNotFoundException), or not a provider with path ids.
        }
        if (child != null && !listingSaidSo) {
            listingSaidSo = true
            JLog.w(TAG, "the listing of $parentId left out $name, found it by name: this storage's folder listings are incomplete")
        }
        return child
    }

    /** Whether [direct] found something a listing left out yet (logged once per folder picked). */
    @Volatile private var listingSaidSo = false

    /**
     * Creates the folder [name]. Another writer can make it between the look and here; the provider then answers with a new
     * "name (1)", which goes again (when empty), and the folder already there is used.
     */
    private fun createFolder(parentId: String, name: String): String? {
        val id = createDocument(parentId, Document.MIME_TYPE_DIR, name) ?: return null
        if (!isNumberedCopy(parentId, name, id)) return id
        if (query(id)?.isEmpty() == true) try { DocumentsContract.deleteDocument(resolver, documentUri(id)) } catch (e: Exception) {
            JLog.w(TAG, "a second $name stays: $e")
        } finally { changed(parentId) }
        return direct(parentId, name)?.takeIf { it.entry.isDir }?.docId
    }

    private fun createDocument(parentId: String, mime: String, name: String): String? = try {
        DocumentsContract.createDocument(resolver, documentUri(parentId), mime, name)
            ?.let { DocumentsContract.getDocumentId(it) }
    } catch (e: Exception) {
        JLog.w(TAG, "creating $name failed: $e")
        null
    } finally {
        changed(parentId)
    }

    /**
     * Finds the file, or creates it. Created as application/octet-stream, which the external
     * storage provider keeps as named (a typed MIME would let it change the extension); PNGs as
     * image/png. Its name is checked first, since createDocument adds " (1)" to a name in use.
     */
    private fun fileIdForWrite(path: List<String>): String? {
        val parent = dirId(path.dropLast(1), create = true) ?: return null
        // The write changes the file's size and date in the folder's listing.
        changed(parent)
        val name = path.last()
        (childrenOrNull(parent) ?: return null).firstOrNull { it.entry.name == name }?.let { return if (it.entry.isDir) null else it.docId }
        direct(parent, name)?.let { return if (it.entry.isDir) null else it.docId }
        val mime = if (name.endsWith(".png", ignoreCase = true)) "image/png" else "application/octet-stream"
        return createDocument(parent, mime, name)
    }

    /**
     * Whether the picked folder itself can be read now. Android keeps a folder's permission when its
     * SD card is taken out, and a listing that fails reads as empty, so without this a scan with the
     * card out took every game on it for gone.
     */
    fun readable(): Boolean = try {
        resolver.query(documentUri(rootDocId), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } ?: false
    } catch (e: Exception) {
        JLog.w(TAG, "can't read the picked folder $rootDocId: $e")
        false
    }

    override fun invalidateListing(dir: List<String>) {
        dirId(dir, create = false)?.let { changed(it) }
    }

    override fun knownAbsent(path: List<String>): Boolean {
        if (path.isEmpty()) return false
        val parent = dirId(path.dropLast(1), create = false) ?: return false
        val rows = query(parent, recovering = true) ?: return false
        // An empty answer isn't taken: some providers list a folder that has files as empty ([direct]).
        return rows.isNotEmpty() && rows.none { it.entry.name == path.last() } && direct(parent, path.last()) == null
    }

    override fun knownAbsent(dir: List<String>, names: Collection<String>): Boolean {
        if (names.isEmpty()) return true
        val parent = dirId(dir, create = false) ?: return false
        // Android's own storage finds a file by its path, whatever the listing left out. Any other is listed once more.
        val byPath = treeUri.authority == "com.android.externalstorage.documents"
        val rows = (if (byPath) childrenOrNull(parent) else query(parent, recovering = true)) ?: return false
        return (byPath || rows.isNotEmpty()) && rows.none { it.entry.name in names } && names.all { direct(parent, it) == null }
    }

    override fun unlisted(dir: List<String>): Boolean {
        if (dir.isEmpty()) return query(rootDocId, recovering = true) == null
        val parent = dirId(dir.dropLast(1), create = false) ?: return !absent(dir.dropLast(1))
        changed(parent)
        val rows = childrenOrNull(parent) ?: return true
        // Left out of its parent's listing but there by its path ([direct]): what is in it can't be trusted to be listed either.
        val row = rows.firstOrNull { it.entry.name == dir.last() } ?: return direct(parent, dir.last()) != null
        if (!row.entry.isDir) return false
        changed(row.docId)
        return query(row.docId, recovering = true) == null
    }

    override fun list(dir: List<String>): List<SpaceEntry> =
        dirId(dir, create = false)?.let { id -> children(id).map { it.entry } } ?: emptyList()

    override fun listKnown(dir: List<String>): List<SpaceEntry>? {
        // Asked again each time, and only a whole answer counts.
        val id = dirId(dir, create = false)
        if (id != null) return query(id, recovering = true)?.map { it.entry }
        // Not there only when its parent's listing worked and says so.
        if (dir.isEmpty()) return null
        val beside = listKnown(dir.dropLast(1)) ?: return null
        return if (beside.any { it.name == dir.last() } || beside.isEmpty() && dir.size > 1) null else emptyList()
    }

    override fun exists(path: List<String>) = path.isEmpty() || childId(path) != null

    override fun entry(path: List<String>): SpaceEntry? = childId(path)?.entry

    override fun openRead(path: List<String>): InputStream? {
        val child = childId(path)?.takeIf { !it.entry.isDir } ?: return null
        return resolver.openInputStream(documentUri(child.docId))
    }

    override fun openDirect(path: List<String>): InputStream? {
        if (treeUri.authority != "com.android.externalstorage.documents") return openRead(path)
        val id = (if (rootDocId.endsWith(":")) rootDocId else "$rootDocId/") + path.joinToString("/")
        return try { resolver.openInputStream(documentUri(id)) } catch (e: java.io.FileNotFoundException) { null }
    }

    override fun openWrite(path: List<String>): OutputStream {
        val id = fileIdForWrite(path) ?: throw java.io.IOException("can't create ${path.joinToString("/")}")
        // "wt": plain "w" doesn't truncate on some providers (Android 10), which left old bytes
        // at the end of a shorter file.
        return resolver.openOutputStream(documentUri(id), "wt") ?: throw java.io.IOException("can't open ${path.joinToString("/")}")
    }

    private fun android.database.Cursor.incomplete() =
        extras.getBoolean(DocumentsContract.EXTRA_LOADING) ||
            extras.getCharSequence(DocumentsContract.EXTRA_ERROR) != null

    /** Fresh root and child reads for choosing a new numbered save. Only a confirmed absent folder is empty. */
    internal fun freshNames(folder: String): List<String>? {
        val root = query(rootDocId, recovering = true) ?: return null
        val matches = root.filter { it.entry.name.equals(folder, ignoreCase = true) }
        if (matches.isEmpty()) return emptyList()
        val dir = matches.singleOrNull()?.takeIf { it.entry.isDir && it.entry.name == folder } ?: return null
        return query(dir.docId, recovering = true)?.map { it.entry.name }
    }

    // Listing slots must not issue a rename based only on a cached or partial directory.
    // Android external storage supports a second, independent lookup by path. Leave other
    // providers' backups in place for the existing read fallback.
    internal fun recoverOld(dir: List<String>, name: String): Boolean {
        if (treeUri.authority != "com.android.externalstorage.documents") return false
        val parent = dirId(dir, create = false) ?: return false
        val rows = query(parent, recovering = true) ?: return false
        val source = rows.singleOrNull { it.entry.name == "$name.old" } ?: return false
        if (source.entry.isDir || rows.any { it.entry.name == name }) return false
        val target = recoveryTarget(parent, name, source.docId) { id ->
            resolver.query(documentUri(id), PROJECTION, null, null, null)?.use { c ->
                !c.incomplete() && c.count == 0 && !c.moveToFirst() && !c.incomplete()
            }
        } ?: return false
        return try {
            val result = DocumentsContract.renameDocument(resolver, documentUri(source.docId), name)
            result != null && DocumentsContract.getDocumentId(result) == target
        } finally {
            changed(parent)
        }
    }

    override fun rename(path: List<String>, newName: String): Boolean = changeChild(path, newName) { child ->
        try {
            val to = DocumentsContract.renameDocument(resolver, documentUri(child.docId), newName)
            if (to != null && treeUri.authority == "com.android.externalstorage.documents" &&
                !isRenamed(child.docId, newName, DocumentsContract.getDocumentId(to))) {
                // Another program made a [newName] between the look and here: Android gave this one a number instead.
                JLog.w(TAG, "$newName is taken: ${child.entry.name} keeps its name")
                DocumentsContract.renameDocument(resolver, to, child.entry.name)
                false
            } else to != null
        } catch (e: Exception) {
            JLog.w(TAG, "renaming ${child.entry.name} failed: $e")
            false
        }
    }

    override fun delete(path: List<String>): Boolean = changeChild(path, null) { child ->
        // deleteDocument takes a folder with everything in it: a folder goes only when a fresh listing shows it empty
        // (every caller checked a listing first, but a stale or empty-by-mistake one, as on the Duo 2026-12-08, would
        // have taken the files with it; release audit 0.2.16 rc3).
        if (child.entry.isDir) {
            val inside = query(child.docId)
            if (inside == null || inside.isNotEmpty()) {
                JLog.w(TAG, "${child.entry.name}: not deleted, ${if (inside == null) "can't list it" else "${inside.size} entries in it"}")
                return@changeChild false
            }
        }
        try {
            DocumentsContract.deleteDocument(resolver, documentUri(child.docId))
        } catch (e: Exception) {
            JLog.w(TAG, "deleting ${child.entry.name} failed: $e")
            false
        }
    }

    override fun openFd(path: List<String>, mode: String): ParcelFileDescriptor? {
        val id = if (mode == "r") childId(path)?.takeIf { !it.entry.isDir }?.docId else fileIdForWrite(path)
        id ?: return null
        // "w" through SAF is truncating only as "wt"; "rw" keeps the contents.
        val safMode = if (mode == "w") "wt" else mode
        return resolver.openFileDescriptor(documentUri(id), safMode)
    }

    /**
     * Through the opened file: Android has no call for a document's date, so every file a data folder move took along had the
     * time of the move, and Load state showed it. Android 14 and 16 take it this way, 12 refuses. "rw" keeps the contents.
     */
    override fun setModified(path: List<String>, time: Long): Boolean {
        if (time <= 0 || treeUri.authority != "com.android.externalstorage.documents") return false
        val id = childId(path)?.takeIf { !it.entry.isDir }?.docId ?: return false
        return try {
            val set = resolver.openFileDescriptor(documentUri(id), "rw")
                ?.use { java.io.File("/proc/self/fd/${it.fd}").setLastModified(time) } == true
            dirId(path.dropLast(1), false)?.let { changed(it) }
            if (!set) JLog.w(TAG, "no date for ${path.lastOrNull()}: Android doesn't take one here")
            set
        } catch (e: Exception) {
            JLog.w(TAG, "no date for ${path.lastOrNull()}: $e")
            false
        }
    }

    /**
     * Every file below [dir] (folders walked to [maxDepth]), with its document id, for the ROM scan. A folder that couldn't
     * be listed is left out; [walkOrNull] says so instead.
     */
    fun walk(dir: List<String> = emptyList(), maxDepth: Int = 4): List<Pair<List<String>, Pair<String, SpaceEntry>>> {
        val root = dirId(dir, create = false) ?: return emptyList()
        return TreeWalk.walk(root, dir, maxDepth, lenient = true) { id -> childrenOrNull(id)?.map { it.docId to it.entry } } ?: emptyList()
    }

    /**
     * [walk], or null when [dir] or any folder below it couldn't be listed. The ROM scan uses it: a failed listing read as
     * empty made a readable folder's games all look gone (Odin 3 Portal 2026-11-14: files=0, the library said No N64 games
     * found, picking the same folder again brought all 6 back).
     */
    fun walkOrNull(dir: List<String> = emptyList(), maxDepth: Int = 4): List<Pair<List<String>, Pair<String, SpaceEntry>>>? {
        val root = (if (dir.isEmpty()) rootDocId else dirId(dir, create = false)) ?: return null
        return TreeWalk.walk(root, dir, maxDepth, lenient = false) { id -> childrenOrNull(id)?.map { it.docId to it.entry } }
    }

    /** [walkOrNull], but a folder below [dir] that can't be listed is left out and named to [failed] (parent id, its id); null only when [dir] itself can't be. */
    fun walkLenient(dir: List<String>, failed: (parent: String, id: String) -> Unit, maxDepth: Int = 4): List<Pair<List<String>, Pair<String, SpaceEntry>>>? {
        val root = (if (dir.isEmpty()) rootDocId else dirId(dir, create = false)) ?: return null
        var rootFailed = false
        val out = TreeWalk.walk(root, dir, maxDepth, lenient = true, failed = { p, id -> if (id == root) rootFailed = true else failed(p, id) }) { id ->
            childrenOrNull(id)?.map { it.docId to it.entry } }
        return if (rootFailed) null else out
    }

    /** The folders and files in [dir], or null when it couldn't be listed (unlike [list], which reads that as empty). */
    fun listOrNull(dir: List<String>): List<SpaceEntry>? =
        dirId(dir, create = false)?.let { id -> childrenOrNull(id)?.map { it.entry } }

    internal companion object {
        /** Whether [id], just created in [parent], is "[name] (n)" and not [name]; false for providers whose ids aren't paths. */
        internal fun isNumberedCopy(parent: String, name: String, id: String): Boolean {
            if (':' !in parent) return false
            val base = if (parent.endsWith(":")) parent + name else "$parent/$name"
            return id.startsWith("$base (") && id.endsWith(")") && id.substring(base.length + 2, id.length - 1).toIntOrNull() != null
        }

        /** Whether the file [from] is now [name] in the same folder, by the id [to] it has since; ids are paths ("primary:a/b"). */
        internal fun isRenamed(from: String, name: String, to: String): Boolean {
            val cut = maxOf(from.lastIndexOf('/'), from.indexOf(':'))
            return cut < 0 || to == from.substring(0, cut + 1) + name
        }

        /** [changeChild]'s rule over one listing [rows] (null: it couldn't be read); [direct] looks a name up by its path. */
        internal fun changeListedChild(rows: List<Child>?, name: String, newName: String?,
                                       direct: (String) -> Child?, action: (Child) -> Boolean): Boolean {
            if (rows == null) return false
            val matches = rows.filter { it.entry.name == name }
            if (matches.size > 1) return false
            val child = matches.firstOrNull() ?: direct(name) ?: return newName == null
            if (newName != null && (rows.any { it.entry.name == newName } || direct(newName) != null)) return false
            return action(child)
        }

        // A provider can return partial rows while loading or report an
        // error after iteration. Neither snapshot can prove a ROM is absent.
        internal fun readChildren(c: android.database.Cursor, incomplete: () -> Boolean): List<Child>? {
            if (incomplete()) return null
            val out = ArrayList<Child>()
            while (c.moveToNext()) {
                val id = c.getString(0)?.takeIf { it.isNotEmpty() } ?: return null
                val name = c.getString(1)?.takeIf { it.isNotEmpty() } ?: return null
                val mime = c.getString(2)?.takeIf { it.isNotEmpty() } ?: return null
                out += Child(id, SpaceEntry(name, mime == Document.MIME_TYPE_DIR,
                    if (c.isNull(3)) 0 else c.getLong(3),
                    if (c.isNull(4)) 0 else c.getLong(4)))
            }
            return if (incomplete() || out.size != c.count) null else out
        }



        internal fun recoveryTarget(parent: String, name: String, source: String,
                                    absent: (String) -> Boolean?): String? {
            if (':' !in parent || name.isEmpty() || '/' in name || name == "." || name == "..") return null
            val target = if (parent.endsWith(":")) parent + name else "$parent/$name"
            return target.takeIf { source == "$it.old" && absent(it) == true }
        }
        private const val TAG = "joey64storage"
        private val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
