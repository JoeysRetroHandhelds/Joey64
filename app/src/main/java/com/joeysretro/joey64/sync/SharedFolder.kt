package com.joeysretro.joey64.sync

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException

/**
 * The picked data folder, when another program may keep it the same on two devices: the questions Save sync has, asked only
 * where the player alone can tell. Nothing is switched on. What one device plays from costs a listing at a start.
 */
internal class SharedFolder(private val space: FileSpace, files: FileSpace, private val book: SyncBook, tmp: File, device: String, id: String,
                            private val steps: Steps, onChoice: (String, Set<String>) -> Unit = { _, _ -> }, private val now: () -> Long = System::currentTimeMillis) {
    /** What the data folder's own rules know of a save. */
    interface Steps {
        fun inStep(name: String): String?
        fun changed(name: String): Boolean
        /** Both stay until the player has picked: the folder had its own when it was chosen. */
        fun joined(name: String): Boolean
        fun picked(name: String)
    }

    private val place = FolderPlace(space) { SyncGames.alive(space) }
    private val notes = DeviceNotes(place, tmp, device, id, hold = 1_500L)
    private val work = FolderPlace(files) { true }
    private val quiet = SyncGames(space, place, book, tmp, null, mine = work, now = now, onChoice = onChoice)
    private val asking = SyncGames(space, place, book, tmp, notes, mine = work, now = now, onChoice = onChoice)

    /** Whether another device plays from this folder. */
    fun others(): Boolean = notes.others().isNotEmpty()

    /** Before the saves of a game are brought in. [shared]: what [others] said when it was last looked at. False: back to the library. */
    fun atStart(names: List<String>, shared: Boolean, asker: SyncAsk.Asker): Boolean {
        val lists = HashMap<List<String>, List<String>>()
        val devices = if (shared) notes.others() else emptyList()
        for (name in names) {
            val path = listOf(DataKind.Saves.dir) + name.split('/'); val k = path.joinToString("/")
            val there = lists.getOrPut(path.dropLast(1)) { try { place.names(path.dropLast(1)) } catch (e: PlaceOffline) { throw e } catch (e: IOException) { emptyList() } }
            if (steps.joined(name)) {
                val r = SyncGames.Result()
                if (!asking.atStart(name, asker, r)) return false
                if (r.whole) steps.picked(name) else JLog.w(TAG, "$name: both saves stay until they can be read")
                continue
            }
            val base = steps.inStep(name); val page = book.page(k)
            val clash = there.any { SyncRules.clashOf(it) == path.last() }
            val news = devices.any { d -> d.saves[k]?.sha?.let { it != base && it != page.base && it !in page.past && it != page.passed } == true }
            // A 64DD disk's save is 64 MB: it's read for a question only when there can be one.
            // Known once and not in step now: the data folder's rules found both changed while nothing was played.
            val changed = if (base == null) page.base != null else (shared || !name.endsWith(".disk_save")) && steps.changed(name)
            if (!clash && !news && !changed) continue
            if (!(if (shared) asking else quiet).onlyAsk(name, base, asker, shared)) return false
        }
        return true
    }

    /**
     * What this device has in step with the folder, by path: remembered here, so the next version's line is whole, and with
     * [say] in this device's note, for the others. After the saves are in the folder.
     */
    fun tell(saves: Map<String, Pair<String, Long>>, say: Boolean) {
        val pages = saves.mapValues { (k, s) -> book.page(k).let { p -> if (p.base == s.first) p else p.before(s.first, p.base).copy(base = s.first, at = now(), saved = s.second, sent = emptySet(), deleted = null, marks = null) } }
        book.writeAll(pages)
        if (say) notes.writeAll(saves.mapValues { (k, s) -> DeviceNote.Saved(s.first, s.second, pages.getValue(k).past) })
    }

    fun clashStates(stop: () -> Boolean) = quiet.clashStates(stop)

    private companion object { const val TAG = "Joey64Sync" }
}
