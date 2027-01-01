package com.joeysretro.joey64.launcher.boxart

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolderRules
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** A cover by its place in boxart/ ("<md5>.jpg", "custom/<md5>.jpg" for a chosen picture), a plain [file] (a room's), or a picture in the player's own folder ([own]). */
data class Cover(val name: String, val file: File? = null, val own: OwnPicture? = null) {
    companion object {
        fun downloaded(md5: String) = Cover("$md5.jpg")
        fun custom(md5: String) = Cover("$CUSTOM/$md5.jpg")
        /** [md5]'s [picture] in the box art folder; one replaced there is another cover. */
        fun own(md5: String, picture: OwnPicture) = Cover("own/$md5/${picture.size}-${picture.modified}", own = picture)
        internal const val CUSTOM = "custom"
    }
}

/**
 * Every cover once (2026-12-31): in the picked data [folder]'s boxart/, or in Joey64's own storage ([own]) while none is
 * picked. The folder is the truth: a file replaced there shows, a deleted one is gone. In [own] only what the folder doesn't
 * have yet: a new cover it couldn't take (boxart/new/, goes over the folder's), and covers from before (boxart/ itself, the
 * folder's wins except for a later custom picture here). One leaves [own] only when the folder's copy is there and [decodes] ([settle]).
 * [mayWrite]: false while the data folder is being changed; [onChanged]: a cover's picture isn't what it was.
 */
internal class CoverStore(private val own: FileSpace, private val folder: FileSpace?, private val decodes: (ByteArray) -> Boolean,
                          private val mayWrite: () -> Boolean = { true }, private val onChanged: (String) -> Unit = {}) {
    val inFolder get() = folder != null

    private data class Stamp(val size: Long, val modified: Long)
    /** The folder's covers as last listed, null before a listing worked. [OURS]: written here since. */
    @Volatile private var listed: ConcurrentHashMap<String, Stamp>? = null
    private var hidden = false

    private fun at(name: String) = BOX + name.split('/')
    private fun waiting(name: String) = NEW + name.split('/')
    private fun FileSpace.bytes(path: List<String>): ByteArray? =
        try { openDirect(path)?.use { it.readBytes() }?.takeIf { it.isNotEmpty() } } catch (e: Exception) { null }

    /** [name]'s picture file, null when there's none or it can't be read now. */
    fun read(name: String): ByteArray? =
        own.bytes(waiting(name)) ?: folder?.bytes(at(name)) ?: own.bytes(at(name))

    private fun here(name: String) = listOf(waiting(name), at(name)).any { p -> own.entry(p).let { it != null && !it.isDir && it.size > 0 } }

    /** Whether [name] is there, by the last listing (true when the folder hasn't answered yet). No folder access. */
    fun has(name: String): Boolean = here(name) || folder != null && listed?.containsKey(name) != false

    /** The folder answered and has no [name] any more, nor does one wait here: the user deleted it. */
    fun deleted(name: String): Boolean = folder != null && listed?.containsKey(name) == false && !here(name)

    /** Keeps [bytes], a whole picture, as [name]. False when it couldn't be kept anywhere. */
    fun put(name: String, bytes: ByteArray): Boolean = synchronized(lock) {
        val to = if (folder == null) at(name) else waiting(name)
        val kept = try { FileCopy.writeChecked(bytes.inputStream(), own, to) } catch (e: Exception) { false }
        if (!kept) { JLog.w(TAG, "cover $name: not kept"); return false }
        if (folder != null) send(name)
        onChanged(name)
        true
    }

    /** The waiting cover [name] to the folder, over the one there. It stays here when that fails. */
    private fun send(name: String): Boolean {
        val folder = folder
        if (folder == null || !mayWrite()) return false
        hide(folder)
        val done = try { FileCopy.replaceChecked(own, waiting(name), folder, at(name)) && folder.bytes(at(name))?.let(decodes) == true }
            catch (e: Exception) { false }
        if (!done) { JLog.w(TAG, "cover $name: the data folder didn't take it, it waits here"); return false }
        listed?.put(name, OURS)
        own.delete(waiting(name)); own.delete(at(name))
        return true
    }

    private fun hide(folder: FileSpace) {
        if (!hidden) hidden = try { DataFolderRules.hideFromGallery(folder, listOf(DataKind.BoxArt)); true } catch (e: Exception) { false }
    }

    fun drop(name: String) = synchronized(lock) {
        own.delete(waiting(name)); own.delete(at(name))
        if (folder != null) {
            val gone = try { folder.delete(at(name)) } catch (e: Exception) { false }
            if (gone) listed?.remove(name)
            else JLog.w(TAG, "cover $name: not removed from the data folder")
        }
        onChanged(name)
    }

    /** [from]'s picture is [to]'s, unless that has one. */
    fun move(from: String, to: String) {
        val bytes = read(from) ?: return
        if (read(to) == null && put(to, bytes)) drop(from)
    }

    private fun names(space: FileSpace, dir: List<String>) = space.list(dir).filter { !it.isDir && it.name.endsWith(".jpg") }.map { it.name }

    /** What is in [own] and should be in the folder (or, with none picked, out of new/): waiting ones, then older ones. */
    private fun left(): List<Pair<String, Boolean>> {
        fun all(dir: List<String>) = names(own, dir) + names(own, dir + Cover.CUSTOM).map { "${Cover.CUSTOM}/$it" }
        return all(NEW).map { it to true } + if (folder == null) emptyList() else all(BOX).map { it to false }
    }

    /**
     * Takes every cover still in [own] to where it belongs, one at a time, so it can stop anywhere ([goOn]). Returns how many
     * stay. A folder that can't be read or written changes nothing.
     */
    fun settle(goOn: () -> Boolean = { true }): Int {
        val todo = left()
        if (todo.isEmpty()) return 0
        if (folder == null) {
            var stay = 0
            for ((name, _) in todo) synchronized(lock) {
                val bytes = own.bytes(waiting(name))
                if (bytes == null || !put(name, bytes)) stay++ else own.delete(waiting(name))
            }
            return stay
        }
        if (names() == null) return todo.size
        folder.invalidateListing(BOX)
        var done = 0; var failed = 0
        for ((name, new) in todo) {
            if (!goOn() || !mayWrite()) break
            // A folder that stops answering, or is full: the rest another time.
            if (failed >= GIVE_UP) break
            when (synchronized(lock) { if (new) send(name) else hand(name, folder) }) {
                true -> done++
                false -> failed++
                null -> Unit // Two undated pictures can stay without blocking other games.
            }
        }
        JLog.i(TAG, "covers: $done now only in the data folder, ${todo.size - done} still here")
        return todo.size - done
    }

    /** A cover from before: only its copy in the folder stays, which is made or mended from this one first. */
    private fun hand(name: String, folder: FileSpace): Boolean? {
        val mine = own.bytes(at(name)) ?: return true
        val there = folder.bytes(at(name))
        val whole = there != null && decodes(there)
        val later = if (whole && name.startsWith("${Cover.CUSTOM}/") && !mine.contentEquals(there) && decodes(mine)) {
            // With no reliable order, leave both pictures in place.
            val here = own.entry(at(name))?.modified ?: return null
            val away = folder.entry(at(name))?.modified ?: return null
            if (here <= 0 || away <= 0 || here == away) return null
            here > away
        } else false
        if (!whole || later) {
            if (!later && !decodes(mine)) return false
            hide(folder)
            val copied = try { FileCopy.replaceChecked(own, at(name), folder, at(name)) } catch (e: Exception) { false }
            if (!copied || folder.bytes(at(name))?.let(decodes) != true) return false
        }
        if (later) onChanged(name)
        listed?.putIfAbsent(name, OURS)
        return own.delete(at(name))
    }

    /** The covers there are, asked anew; null when that can't be told: the folder can't be read, or its listing isn't whole. */
    fun names(): Set<String>? = list()?.keys?.toSet()

    private fun list(): Map<String, Stamp>? {
        val space = folder ?: own
        val top = space.listKnown(BOX) ?: return null
        val chosen = (if (top.any { it.isDir && it.name == Cover.CUSTOM }) space.listKnown(BOX + Cover.CUSTOM) else emptyList()) ?: return null
        return (top.map { it.name to it } + chosen.map { "${Cover.CUSTOM}/${it.name}" to it })
            .filter { !it.second.isDir && it.first.endsWith(".jpg") }.associate { it.first to Stamp(it.second.size, it.second.modified) }
    }

    /**
     * Looks at the folder again: what was replaced or deleted there since the last look goes to [onChanged]. True when
     * something may look different now. A folder that can't be read, or is suddenly empty, says nothing.
     */
    fun refresh(): Boolean {
        if (folder == null) return false
        val now = list() ?: return false
        val before = listed
        if (now.isEmpty() && !before.isNullOrEmpty()) return false
        folder.invalidateListing(BOX); folder.invalidateListing(BOX + Cover.CUSTOM)
        listed = ConcurrentHashMap(now)
        if (before == null) return true
        val changed = (before.keys + now.keys).filter { n -> before[n] != now[n] && before[n] != OURS }
        changed.forEach(onChanged)
        return changed.isNotEmpty()
    }

    companion object {
        private const val TAG = "Joey64BoxArt"
        private val BOX = listOf(DataKind.BoxArt.dir)
        private val NEW = BOX + "new"
        private val OURS = Stamp(-1, -1)
        private const val GIVE_UP = 5
        /** One change at a time; [Covers.moving] is set with it held, so none is under way when the folder changes. */
        val lock = Any()
    }
}
