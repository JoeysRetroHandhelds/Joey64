package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.states.StateLabels

/**
 * The data Joey64 keeps, one subfolder each in the data folder (plan: Storage). [hiddenFromGallery]
 * folders get a `.nomedia` file, so covers and texture PNGs stay out of the photo gallery;
 * screenshots stay visible there.
 */
enum class DataKind(val dir: String, val hiddenFromGallery: Boolean = false) {
    Saves("saves"),
    States("states"),
    Screenshots("screenshots"),
    Textures("textures", hiddenFromGallery = true),
    Cheats("cheats", hiddenFromGallery = true),
    BoxArt("boxart", hiddenFromGallery = true),
    /** Save RAM backups (Settings › Saves › Back up saves). */
    Backups("backups", hiddenFromGallery = true),
    /** BIOS files (the 64DD IPLs, BiosImport / BiosSync). */
    Bios("bios", hiddenFromGallery = true),
    ;

    companion object {
        const val NO_MEDIA = ".nomedia"
        /** The host's state ring, under states/: never moved with the player's data. */
        val RING = listOf("states", "ring")
    }
}

/** What a move did. Nothing is lost either way: a file only leaves the old place once its copy reads back equal. */
data class MoveResult(
    /** Copied over, checked and removed from the old place. */
    val moved: Int,
    /** The same file was already in the new place: only the old copy was removed. */
    val alreadyThere: Int,
    /** A different file with the same name is in the new place: both kept, the old one left where it was. */
    val conflicts: List<String>,
    /** Couldn't be copied or removed from the old place (no space, permission gone, ...). */
    val failed: List<String>,
    /**
     * Saves of the same name already in the new place, kept in its `backups/` before Joey64's own took their place
     * ([DataMover.settleSaves]); also counted in [moved] when the old copy was removed.
     */
    val keptAside: Int = 0,
    /** Saves that are another one in each place: both stay, and the player picks when the game starts ([MoveJoin]). */
    val toPick: Int = 0,
) {
    val complete get() = conflicts.isEmpty() && failed.isEmpty()
}

/**
 * A move into a picked folder that has saves and save states already, which another device may play from too: none of them is
 * replaced by this device's.
 */
internal interface MoveJoin {
    /** [path], a save, is another one in the new place. True: this device's is in its working copy, and the player picks at the
     * game's start. False: it goes as without a join. Null: it can't be made sure, and the move stops. */
    fun save(from: FileSpace, to: FileSpace, path: List<String>): Boolean?
    /** [path], a save state, is another one in the new place: this device's goes to that place's replaced ones. What was kept, or null. */
    fun state(from: FileSpace, to: FileSpace, path: List<String>, picture: List<String>?): SaveCheck.Sum?
}

/**
 * Moves Joey64's data from one place to another (plan: "until a folder is picked, data stays in
 * Joey64's own storage; anything already there moves over when a folder is picked", and again
 * whenever the data folder changes).
 *
 * Each file is copied under a temporary name, read back and compared, then renamed into place,
 * and only then removed from the old place. So a move cut off at any point (app killed, card
 * pulled) leaves every file whole in at least one place, and the next move picks up where this
 * one stopped: a leftover temporary file is replaced, a file already moved is recognised.
 * A name in use in the new place by a different file is never overwritten.
 *
 * Must not run while a game is running: the core writes saves while it plays.
 */
object DataMover {
    private const val TAG = "Joey64Storage"
    const val PART_SUFFIX = FileCopy.PART_SUFFIX
    /** RetroArch's picture of a state is `<state file>.png` (StateSlots.thumbnailName). */
    private const val PICTURE = ".png"

    // Only DirSpace has a non-recursive directory delete. A document provider can return
    // partial or empty listings repeatedly, and deleting a document tree takes unseen saves too.
    private fun FileSpace.pruneEmpty(path: List<String>) {
        if (this is DirSpace && list(path).isEmpty()) delete(path)
    }

    // A provider can change bytes on rename, or a game can update the
    // source while we copy it. Never remove the source on a failed check.
    private fun published(from: FileSpace, to: FileSpace, path: List<String>, modified: Long): Boolean {
        if (modified > 0) {
            try { to.setModified(path, modified) } catch (_: Exception) { /* optional metadata */ }
        }
        return try { FileCopy.sameContent(from, path, to, path) } catch (_: Exception) { false }
    }

    fun move(from: FileSpace, to: FileSpace, kinds: Collection<DataKind> = DataKind.entries,
             onTransfer: () -> Unit = {}): MoveResult =
        prepare(from, to, kinds, onTransfer = onTransfer).invoke()

    /** Whether everything in [from] that would move can be listed, in every folder below too, and nothing there is named [without]. */
    internal fun listed(from: FileSpace, kinds: Collection<DataKind>, without: String? = null): Boolean {
        fun whole(dir: List<String>): Boolean {
            if (from.unlisted(dir)) { JLog.w(TAG, "${dir.joinToString("/")}: can't be listed whole"); return false }
            return from.list(dir).all { it.name != without && (!it.isDir || dir + it.name == DataKind.RING || whole(dir + it.name)) }
        }
        return kinds.all { whole(listOf(it.dir)) }
    }

    /** Before anything is copied: every game's save in [from] is one, the others in the backups. False when one can't be. */
    internal fun settled(from: FileSpace): Boolean =
        !saveOpen(from, listOf(DataKind.Saves.dir)) && oneEach(from)

    /**
     * Every game's save in [space] becomes one ([SaveFormatSpace.settleToMove]). A replace cut off there is finished first:
     * until its old copy has its name back, a save is missing, or one of two isn't seen.
     */
    private fun oneEach(space: FileSpace, taken: Set<String> = emptySet()): Boolean {
        val root = listOf(DataKind.Saves.dir)
        for (dir in listOf(root, root + com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR))
            try { FileCopy.settleSwaps(space.raw(), dir) } catch (e: Exception) { JLog.w(TAG, "saves: $e") }
        return (space as? SaveFormatSpace)?.settleToMove(taken) != false
    }

    /** Whether [path] is a save with another one beside it, which no copy of [path] has. */
    private fun hides(from: FileSpace, path: List<String>) = (from as? SaveFormatSpace)?.hides(path) == true

    /** Save RAM and disk saves in saves/, and the Transfer Pak's Game Boy copies in saves/transferpak/. */
    private fun isGameSave(path: List<String>) = path[0] == DataKind.Saves.dir &&
        (path.size == 2 && com.joeysretro.joey64.saves.SaveBackups.isSaveFile(path[1]) ||
            path.size == 3 && path[1] == com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR && path[2].endsWith(".srm"))

    private fun backupNames(space: FileSpace) = space.list(listOf(DataKind.Backups.dir)).mapTo(HashSet()) { it.name }

    /**
     * [from]'s save goes in the place of [to]'s, which is in [to]'s backups first, under a name none of [from]'s backups has.
     * Only while [to] has that one save of the game, and only what went to the backups is replaced.
     */
    private fun takePlace(from: FileSpace, to: FileSpace, path: List<String>, now: Long): Boolean = try {
        fun there(): SaveCheck.Sum? { to.invalidateListing(path.dropLast(1)); return to.openRead(path)?.use { SaveCheck.sum(it) } }
        val was = if (hides(to, path)) null else there()
        was != null && SaveCheck.mayReplace(from, path, to, path) &&
            com.joeysretro.joey64.saves.SaveBackups.keepAside(to, path.drop(1).joinToString("/"), now, taken = backupNames(from)) &&
            there() == was && FileCopy.replaceChecked(from, path, to, path, was = was)
    } catch (e: Exception) { JLog.w(TAG, "${path.last()}: the save in the new place stays: $e"); false }

    /** File dates on a card can go in steps of 2 seconds. */
    private const val DATE_STEP = 2_100L
    /** Waits for the next step of a card's clock; tests count it. */
    internal var pause: (Long) -> Unit = { Thread.sleep(it) }

    private val SLOT = Regex("""\.state\d*$""")

    /** Copy first. The caller must durably select the destination before invoking the
     * returned cleanup. Discarding it leaves both trees usable for a retry. [settle]: a save the new place
     * has another one of takes its place here already ([takePlace]), so a stop right after the switch doesn't start
     * the game from the other one. [stop]: called when the new place mustn't be selected, with the file or folder it is
     * for; nothing more is copied then. That is a folder that can't be listed whole, a save that is there twice and
     * can't be kept both times, and a save or save state that didn't arrive: the new place would start the game without it,
     * or from an older one. The states copied until then are taken out of the new place again: one saved over here
     * before the next try would meet its older self there. Any other file that can't be copied stays, and is counted.
     * [leave]: other devices use the old place too, so nothing is removed from it. */
    internal fun prepare(from: FileSpace, to: FileSpace, kinds: Collection<DataKind>,
                         settle: Boolean = false, stop: ((String) -> Unit)? = null, join: MoveJoin? = null, leave: Boolean = false, onTransfer: () -> Unit = {}): () -> MoveResult {
        var stopped = false
        var toPick = 0
        /** States of this device the new place keeps among its replaced ones, each with what was kept. */
        val aside = LinkedHashMap<List<String>, SaveCheck.Sum>()
        fun halt(shown: String) {
            JLog.w(TAG, "$shown: the move can't go on past it")
            if (stop != null && !stopped) { stopped = true; stop(shown) }
        }
        /** States and their pictures this move put in the new place, where there were none, each with what was written. */
        val made = LinkedHashMap<List<String>, SaveCheck.Sum>()
        /**
         * Whether the new place's file holds what the one here does: both read the same, as what was written when this move
         * wrote it, and no size says that one of them ended early. [sure]: only when both places give the size.
         */
        fun arrived(path: List<String>, sure: Boolean = false) = try {
            for (space in listOf(from, to)) space.invalidateListing(path.dropLast(1))
            val here = from.openRead(path)?.use { SaveCheck.sum(it) }
            fun fits(space: FileSpace) = SaveCheck.hasLength(space, path, here!!.length) ?: !sure
            here != null && (made[path] ?: here) == here && here == to.openRead(path)?.use { SaveCheck.sum(it) } && fits(from) && fits(to)
        } catch (_: Exception) { false }
        /** Takes back what this move put at [path]: only while the old place is known to have all of it. A picture is no state. */
        fun takeBack(path: List<String>) { if (path in made && arrived(path, sure = !path.last().endsWith(PICTURE))) to.delete(path) }
        /** [path] couldn't be moved: a save or a state the new place doesn't have now stops the move. One known to be empty doesn't. */
        fun missing(path: List<String>) {
            if ((path[0] == DataKind.Saves.dir || path[0] == DataKind.States.dir && path.dropLast(1) != StateLabels.DIR && !path.last().endsWith(PICTURE)) &&
                !arrived(path) && !SaveCheck.empty(from, path)) halt(path.joinToString("/"))
        }
        /** A state's path → its picture's: they go together, or both stay. */
        val pictures = HashMap<List<String>, List<String>>()
        /** Each game's newest date among the states handled so far, as the new place has it. */
        val newest = HashMap<String, Long>()
        /** Each game's states the player saved, all there are in the old place, with their dates there. */
        val slots = LinkedHashMap<String, MutableList<Pair<List<String>, Long>>>()
        /** Those of them the new place has too, the same byte for byte. */
        val inBoth = HashSet<List<String>>()
        /**
         * The folders there are before anything is copied, and the files in them, when the move can still be stopped: one that
         * turns up on the way was made by it, so the new place is inside the old one.
         */
        val before = if (stop == null) null else HashSet<List<String>>().also { all ->
            fun note(dir: List<String>) { for (e in from.list(dir)) if (dir + e.name != DataKind.RING) {
                all += dir + e.name
                if (e.isDir) note(dir + e.name) else if (e.name.endsWith(FileCopy.OLD_SUFFIX)) all += dir + e.name.removeSuffix(FileCopy.OLD_SUFFIX)
            } }
            for (kind in kinds) note(listOf(kind.dir))
        }
        val copies = linkedMapOf<List<String>, Boolean>()
        val directories = mutableListOf<List<String>>()
        val markers = mutableListOf<List<String>>()
        var mergedList: PackMetadata.Merge? = null
        var announced = false
        var moved = 0
        var already = 0
        var kept = 0
        val conflicts = ArrayList<String>()
        val failed = ArrayList<String>()

        // Keep the original packs until both lists have been reconciled. Otherwise a refused
        // metadata rename leaves no source bytes for the next attempt to verify against.
        val pendingPacks = mutableMapOf<List<String>, Boolean>()
        val mergingPacks by lazy { from.exists(PackMetadata.path) }

        var metadataTime: Long? = null
        fun moveFile(path: List<String>, shown: String, modified: Long, deferList: Boolean = true, same: Boolean? = null) {
            if (deferList && path == PackMetadata.path) {
                metadataTime = modified
                return
            }
            if (!announced) {
                announced = true
                onTransfer()
            }
            var existed = to.exists(path)
            if (existed) {
                if (!(same ?: FileCopy.sameContent(from, path, to, path))) {
                    val content = if (settle && isGameSave(path)) contentOf(from, path) else null
                    if (content == Content.Some && join != null && !hides(from, path) && !hides(to, path) &&
                        SaveCheck.look(from, path) == SaveCheck.Answer.Whole && SaveCheck.look(to, path) == SaveCheck.Answer.Whole) when (join.save(from, to, path)) {
                        true -> { toPick++; return }
                        null -> { conflicts += shown; halt(shown); return }
                        false -> {}
                    }
                    if (content != Content.Some || !takePlace(from, to, path, System.currentTimeMillis())) {
                        conflicts += shown
                        // The game would go on from the other save. Not so for an empty or a damaged one here ([settleSaves]).
                        if (content == Content.Unsure || content == Content.Some && SaveCheck.look(from, path) != SaveCheck.Answer.Damaged) halt(shown)
                        return
                    }
                    kept++
                    existed = false
                } else if (path.first() == DataKind.States.dir && modified > 0) {
                    // The newest state is the one Continue takes: this one's date is the one in use.
                    try { to.setModified(path, modified) } catch (_: Exception) { /* optional metadata */ }
                }
            } else if (!FileCopy.copyChecked(from, path, to, path, readBack = SaveCheck.isSave(path),
                    named = { if (path[0] == DataKind.States.dir) made[path] = it }) || !published(from, to, path, modified)) {
                failed += shown
                missing(path)
                return
            }
            // Another save of the game beside this one couldn't be put in the backups: both stay here too.
            if (hides(from, path)) {
                failed += shown
                halt(shown)
                return
            }
            if (path.size == 2 && path.first() == DataKind.Textures.dir &&
                path.last().endsWith(".hts", ignoreCase = true) && mergingPacks) {
                pendingPacks[path] = existed
            } else copies[path] = existed
        }

        // A state's name and pin go with it: looked at after the states.
        val labels = ArrayList<Pair<List<String>, Long>>()
        fun moveLabels(states: Set<String>) {
            // Its picture stays with it.
            fun stay(state: List<String>) {
                if (copies.remove(state) == null) return
                failed += state.joinToString("/")
                pictures.remove(state)?.let { copies.remove(it); failed += it.joinToString("/") }
            }
            val moving = copies.keys.filter { it.size == 2 && it[0] == DataKind.States.dir && StateLabels.slotIn(it[1]) != null }
            // Which of them have a label can't be told: they stay with it.
            if (moving.isNotEmpty() && from.listKnown(StateLabels.DIR) == null) moving.forEach(::stay)
            // One without a label takes over none that was there without a state.
            else for (state in moving) if (copies[state] == false && labels.none { StateLabels.stateOf(it.first.last()) == state[1] } &&
                !StateLabels.replaced(to, state[1])) stay(state)
            for ((path, modified) in labels) {
                val shown = path.joinToString("/")
                val state = listOf(DataKind.States.dir, StateLabels.stateOf(path.last()))
                when (copies[state]) {
                    // The state stays (it differs from the one there, or couldn't be copied), and its label beside it. One of a
                    // state that's gone says nothing, and stays too.
                    null -> { if (state.last() in states && state !in aside) failed += shown else JLog.i(TAG, "$shown is of no state: it stays"); continue }
                    // The new place had no such state, so a label there was of none: not this one's.
                    false -> if (to.exists(path) && !FileCopy.sameContent(from, path, to, path)) to.delete(path)
                    // The same state is there. Its own label there wins over none, never over another one.
                    true -> Unit
                }
                moveFile(path, shown, modified)
                // Not taken over: the state here stays with it, and what's there is as it was.
                if (path !in copies) stay(state)
            }
            labels.clear()
        }

        /** The state [e] in [dir] with its picture [pic]: both, or neither. Never one beside the other place's own. */
        fun moveState(dir: List<String>, e: SpaceEntry, itsPicture: SpaceEntry?) {
            val path = dir + e.name
            val picture = dir + (e.name + PICTURE)
            val shown = path.joinToString("/")
            val shownPic = picture.joinToString("/")
            // An empty picture shows nothing: where it can't be copied the state goes without it.
            val pic = itsPicture?.takeUnless { from.raw() !is DirSpace && SaveCheck.empty(from, picture) }
            if (pic == null && itsPicture != null) failed += shownPic
            fun same(p: List<String>) = try { FileCopy.sameContent(from, p, to, p) } catch (_: Exception) { false }
            val game = e.name.substringBeforeLast(".state")
            if (SLOT.containsMatchIn(e.name)) slots.getOrPut(game) { mutableListOf() } += path to e.modified
            val there = to.exists(path)
            /**
             * Where the new place takes no dates, a state it had already can have a later or an earlier date than it should: the
             * states come oldest first, so one dated before the last is written once more.
             */
            fun has() {
                inBoth += path
                fun date() = to.entry(path)?.modified ?: 0L
                var at = date()
                val last = newest[game] ?: 0L
                if (there && at in 1 until last) {
                    if (!FileCopy.replaceChecked(from, path, to, path)) missing(path)
                    at = date()
                }
                newest[game] = maxOf(at, last)
            }
            val picThere = to.exists(picture)
            if (there && !same(path) || picThere && (if (pic == null) !there else !same(picture))) {
                conflicts += shown
                if (pic != null) conflicts += shownPic
                // Only another state's picture is there: the game would have no state in the new place.
                if (!there) missing(path)
                else when (FileCopy.compare(from, path, to, path)) {
                    // The state is the same, its picture isn't: both places keep theirs, and the state counts for Continue.
                    true -> {
                        if (e.modified > 0) try { to.setModified(path, e.modified) } catch (_: Exception) { /* optional metadata */ }
                        has()
                    }
                    // Not known to be another state.
                    null -> halt(shown)
                    false -> join?.state(from, to, path, picture.takeIf { pic != null })?.let { kept ->
                        aside[path] = kept
                        conflicts.remove(shown); if (pic != null) conflicts.remove(shownPic)
                        // It is no slot of the new place's: Continue goes by those.
                        slots[game]?.removeAll { it.first == path }; if (slots[game]?.isEmpty() == true) slots.remove(game)
                    }
                }
                return
            }
            if (pic != null) {
                moveFile(picture, shownPic, pic.modified, same = true)
                if (picture !in copies) { failed += shown; missing(path); return }
            }
            moveFile(path, shown, e.modified, same = true)
            if (path !in copies) {
                if (pic != null) {
                    copies.remove(picture)
                    takeBack(picture)
                    failed += shownPic
                }
                return
            }
            if (pic != null) pictures[path] = picture
            has()
        }

        /**
         * Continue takes the game's newest state, of those with one date the first slot's (LibraryModel's alwaysSlot): it must
         * take the same one in the new place. Where that takes no dates, or rounds them, it can be another: the right one is then
         * written once more, a step of the clock later. When that doesn't make it the newest either, the move stops.
         * A newer state only the new place has comes first there when it can be read, and so may any where another state has that one's name: that
         * one is never written over, both stay and it's counted.
         */
        fun newestLast() {
            val dir = listOf(DataKind.States.dir)
            fun taken(states: List<Pair<List<String>, Long>>?) =
                states?.sortedBy { it.first.last().substringAfterLast(".state").toIntOrNull() ?: 0 }?.maxByOrNull { it.second }
            fun wrong(): List<List<String>> {
                to.invalidateListing(dir)
                val there = to.list(dir).filter { !it.isDir && SLOT.containsMatchIn(it.name) }.map { (dir + it.name) to it.modified }
                    .groupBy { it.first.last().substringBeforeLast(".state") }
                return slots.mapNotNull { (game, all) ->
                    val (path, at) = taken(all)!!
                    val now = taken(there[game])
                    path.takeIf { it in inBoth && now?.first != it && (now == null || now.first in inBoth || now.second <= at || !SaveCheck.readable(to, now.first)) }
                }
            }
            val again = wrong()
            if (again.isEmpty()) return
            pause(DATE_STEP)
            val failed = again.filterNot { FileCopy.replaceChecked(from, it, to, it) }
            for (path in (failed + wrong()).distinct()) {
                JLog.w(TAG, "${path.last()}: its date can't be made the newest")
                halt(path.joinToString("/"))
            }
        }

        // Preserve directories that were empty from the start.
        fun walk(dir: List<String>): Boolean {
            if (from.unlisted(dir)) {
                failed += dir.joinToString("/")
                halt(dir.joinToString("/"))
                return true
            }
            var entries = from.list(dir)
            // A save's replace cut off here is finished first: which of the two copies is the good one is told by both.
            // So are files put here together, as one save; of those that can't be finished or taken back none moves.
            var held = emptySet<String>()
            val groups = entries.any { !it.isDir && WholeFiles.isGroup(it.name) }
            if (groups || entries.any { it.name.endsWith(FileCopy.OLD_SUFFIX) && SaveCheck.isSave(dir + it.name) }) {
                try { FileCopy.settleSwaps(from, dir) } catch (_: Exception) { }
                if (groups) held = WholeFiles.settleGroups(from, dir)
                entries = from.list(dir)
            }
            val inStates = dir == listOf(DataKind.States.dir)
            // A state whose replace was cut off gets its name back first, for its picture to be found.
            if (inStates && entries.any { it.name.endsWith(FileCopy.OLD_SUFFIX) }) {
                val listed = entries.mapTo(HashSet()) { it.name }
                for (e in entries) if (!e.isDir && e.name.endsWith(FileCopy.OLD_SUFFIX))
                    e.name.removeSuffix(FileCopy.OLD_SUFFIX).let { if (it !in listed) from.rename(dir + e.name, it) }
                entries = from.list(dir)
            }
            val names = entries.mapTo(HashSet()) { it.name }
            // States oldest first: where the new place takes no dates, the newest is still the one written last.
            if (dir.first() == DataKind.States.dir) entries = entries.sortedBy { it.modified }
            val states = if (!inStates) emptySet() else entries.filter { !it.isDir && !it.name.endsWith(PICTURE) && !it.name.endsWith(PART_SUFFIX) &&
                !it.name.endsWith(FileCopy.OLD_SUFFIX) && !WholeFiles.isGroup(it.name) && it.name != DataKind.NO_MEDIA && it.name !in held }.mapTo(HashSet()) { it.name }
            val pics = entries.filter { !it.isDir && it.name.endsWith(PICTURE) && it.name.removeSuffix(PICTURE) in states }.associateBy { it.name }
            // Shared storage takes "G.srm" and "g.srm" for one file, whatever it lists. Joey64's own doesn't.
            val taken = if (to.raw() is DirSpace) null else to.list(dir).groupByTo(HashMap(), { it.name.lowercase() }, { it.name })
            fun clash(name: String) = taken != null && name !in taken.getOrPut(name.lowercase()) { mutableListOf(name) }
            for (e in entries) {
                if (stopped) return true
                val path = dir + e.name
                val shown = path.joinToString("/")
                when {
                    e.name in pics -> Unit
                    // The game asks for the exact name, and wouldn't find it there.
                    e.name in states -> if (clash(e.name)) { conflicts += shown; pics[e.name + PICTURE]?.let { conflicts += (dir + it.name).joinToString("/") }; halt(shown) }
                        else moveState(dir, e, pics[e.name + PICTURE])
                    // The host's state ring (states/ring/<md5>, ~84 MB each) is Joey64's own scratch, never the player's:
                    // it stays in files/ and doesn't move (code audit 4, C-M4).
                    e.isDir && path == DataKind.RING -> Unit
                    // Right in saves/ or backups/ a save put in order just now can have a new name.
                    before != null && (e.isDir || dir.size > 1) && path !in before -> { failed += shown; halt(shown) }
                    e.isDir -> {
                        if (walk(path)) directories.add(path)
                    }
                    // A list of files put here together says something only beside them.
                    WholeFiles.isGroup(e.name) -> Unit
                    e.name in held -> { failed += shown; missing(path) }
                    // Not the player's file, and Android writes into it on shared storage: the new place gets an empty one of
                    // its own, and it's never counted.
                    e.name == DataKind.NO_MEDIA -> {
                        runCatching { if (!to.exists(path)) to.openWrite(path).close() }
                        markers += path
                    }
                    // A temporary copy left half done here is junk. A save's goes only when it's damaged itself or its file here
                    // is whole; else it stays, and is counted.
                    e.name.endsWith(PART_SUFFIX) ->
                        if (!SaveCheck.isSave(path) || SaveCheck.look(from, path) == SaveCheck.Answer.Damaged ||
                            SaveCheck.look(from, dir + SaveCheck.realName(e.name)) == SaveCheck.Answer.Whole) from.delete(path)
                        else failed += shown
                    // The old copy a replace set aside (FileCopy.swapIn). Cut off between its two renames, the file had no
                    // copy under its own name: this one goes back under it and moves; after a whole swap it's junk (code
                    // audit 3, p3 L3). By the names listed, as the file under the real name may have moved already. A save's
                    // still beside its file here is one settleSwaps couldn't tell: it stays, and is counted.
                    e.name.endsWith(FileCopy.OLD_SUFFIX) -> {
                        val real = e.name.removeSuffix(FileCopy.OLD_SUFFIX)
                        when {
                            real in names -> if (SaveCheck.isSave(path)) failed += shown else from.delete(path)
                            from.rename(path, real) -> if (dir == StateLabels.DIR) labels += (dir + real) to e.modified else moveFile(dir + real, (dir + real).joinToString("/"), e.modified)
                            // Here it gets its name back at a later start; in the new place it's missing.
                            else -> { failed += shown; missing(path) }
                        }
                    }
                    dir == StateLabels.DIR -> labels += path to e.modified
                    clash(e.name) -> { conflicts += shown; if (isGameSave(path)) halt(shown) }
                    // The picture of a state that isn't here never goes beside the new place's own.
                    inStates && e.name.endsWith(PICTURE) && to.exists(dir + e.name.removeSuffix(PICTURE)) && !to.exists(path) -> conflicts += shown
                    else -> moveFile(path, shown, e.modified)
                }
            }
            return entries.isNotEmpty()
        }

        /** Every file under [dir] stays and is counted; only what [walk] never counts isn't. */
        fun leave(dir: List<String>) {
            for (e in from.list(dir)) when {
                e.isDir -> leave(dir + e.name)
                e.name != DataKind.NO_MEDIA && !WholeFiles.isGroup(e.name) -> failed += (dir + e.name).joinToString("/")
            }
        }

        for (kind in kinds) {
            if (stopped) break
            val root = listOf(kind.dir)
            // What the new place has must be known as well.
            if (stop != null && to.unlisted(root)) { halt(root[0]); break }
            // A pack list or pack a cut-off replace set aside in the new place goes back under its name first: the moved
            // list is joined with it (without it the source's list took its place and its packs lost their names).
            if (kind == DataKind.Textures) try { FileCopy.settleSwaps(to, root) } catch (_: Exception) { }
            // Files put together as one save and cut off there, here or in the new place, are finished or taken back first. While
            // that can't be done, no save moves: which of their names mean the same save can't be told on both sides.
            if (kind == DataKind.Saves && (saveOpen(from, root) || saveOpen(to, root))) {
                JLog.w(TAG, "saves: a cut-off save can't be settled, all of them stay")
                leave(root)
                halt(root[0])
                continue
            }
            // Before the backups go: the saves the ones in use hide are put there.
            if (kind == DataKind.Saves && !oneEach(from)) halt(root[0])
            // So are those in the new place, before one of them is taken for the game's only save there ([takePlace] looks again).
            if (kind == DataKind.Saves && !stopped) oneEach(to, backupNames(from))
            val hadEntries = walk(root)
            if (kind == DataKind.States && !stopped) moveLabels(if (labels.isEmpty()) emptySet() else from.list(root).mapTo(HashSet()) { it.name })
            if (kind == DataKind.States && !stopped) newestLast()
            if (kind == DataKind.Textures) {
                val file = PackMetadata.path.joinToString("/")
                // Never publish a name for a pack that failed its final readback.
                // Visit the list last even when both sides initially have identical lists.
                fun packProblem(item: String) = item.startsWith(DataKind.Textures.dir + "/") && item.endsWith(".hts", true)
                val blocked = failed.any(::packProblem) || conflicts.any(::packProblem)
                metadataTime?.let {
                    if (!blocked) moveFile(PackMetadata.path, file, it, deferList = false)
                    else if (file !in conflicts) conflicts += file
                }
                val merge = if (!blocked && file in conflicts)
                    PackMetadata.combine(from, to, pendingPacks.keys.map { it.last() }.toSet()) else null
                if (merge != null) conflicts.remove(file)
                if (file !in conflicts && file !in failed) {
                    for ((path, existed) in pendingPacks) {
                        if (FileCopy.sameContent(from, path, to, path)) copies[path] = existed
                        else conflicts += path.joinToString("/")
                    }
                    if (merge != null && pendingPacks.keys.none { it.joinToString("/") in failed || it.joinToString("/") in conflicts }) {
                        if (merge.unchanged(from, to)) {
                            mergedList = merge
                            copies[PackMetadata.path] = false
                        } else conflicts += file
                    }
                }
                pendingPacks.clear()
            }
            if (hadEntries) directories.add(root)
        }
        if (stopped) for (path in made.keys) takeBack(path)
        return {
            // Recheck after the preference writes. A provider may have changed either
            // side. Keep the source list until its last pack has been retired.
            val metadata = copies.remove(PackMetadata.path)
            fun listMatches() = mergedList?.unchanged(from, to)
                ?: FileCopy.sameContent(from, PackMetadata.path, to, PackMetadata.path)
            var keepList = false
            fun retire(path: List<String>, existed: Boolean): Boolean {
                if (leave) { if (existed) already++ else moved++; return true }
                // A state that changed since stays, and so does its label.
                if (path.dropLast(1) == StateLabels.DIR && listOf(DataKind.States.dir, StateLabels.stateOf(path.last())).joinToString("/") in failed) {
                    failed += path.joinToString("/")
                    return false
                }
                val pack = path.size == 2 && path.first() == DataKind.Textures.dir && path.last().endsWith(".hts", true)
                val ok = try {
                    val match = if (path == PackMetadata.path) listMatches()
                        else (!pack || metadata == null || listMatches()) && FileCopy.sameContent(from, path, to, path)
                    match && !hides(from, path) && from.delete(path)
                } catch (_: Exception) { false }
                if (!ok) {
                    failed += path.joinToString("/")
                    if (pack) keepList = true
                } else if (existed) already++ else moved++
                return ok
            }
            for ((path, kept) in aside) {
                val gone = leave || try { FileCopy.deleteStill(from.raw(), path, kept) } catch (_: Exception) { false }
                if (!gone) { failed += path.joinToString("/"); continue }
                moved++
                val picture = path.dropLast(1) + (path.last() + PICTURE)
                if (!leave) try { if (from.exists(picture)) from.delete(picture) } catch (_: Exception) { /* only a picture */ }
            }
            val withState = pictures.values.toSet()
            for ((path, existed) in copies) {
                if (path in withState) continue
                val gone = retire(path, existed)
                // Its picture goes after the state, and stays with one that stays.
                pictures[path]?.let { if (gone) retire(it, copies[it] == true) else failed += it.joinToString("/") }
            }
            if (metadata != null && (!keepList || mergedList == null)) {
                if (mergedList != null && !listMatches()) conflicts += PackMetadata.path.joinToString("/")
                else retire(PackMetadata.path, metadata)
            }
            // In a picked folder they stay: a provider deletes by document id, and another app may have renamed that document
            // to a save's name meanwhile. By path only a file still named so and empty goes; one beside files that stay
            // keeps them out of the gallery.
            if (from is DirSpace && !leave) for (path in markers)
                if (from.entry(path)?.size == 0L && from.list(path.dropLast(1)).all { it.name == DataKind.NO_MEDIA }) from.delete(path)
            if (!leave) directories.forEach { from.pruneEmpty(it) }
            MoveResult(moved, already, conflicts, failed, kept, toPick)
        }
    }

    /** Whether [dir] has a save cut off half way that can't be finished or taken back, or can't be looked at. */
    private fun saveOpen(space: FileSpace, dir: List<String>): Boolean = try {
        val files = space.raw()
        files.list(dir).any { !it.isDir && WholeFiles.isGroup(it.name) } && synchronized(FileCopy.swapLock) {
            WholeFiles.settleGroups(files, dir).isNotEmpty().also { open -> if (!open) FileCopy.settleSwaps(files, dir) }
        }
    } catch (e: Exception) { JLog.w(TAG, "saves: $e"); true }

    private enum class Content { Empty, Some, Unsure }

    /**
     * What [path] holds. Empty only when a fresh listing gives no size above 0 and a read ends at once: a provider can
     * list a size of 0 for a file it doesn't know the size of, and can end a real file's stream without an error.
     * Unsure when the two contradict or it can't be opened or read.
     */
    private fun contentOf(space: FileSpace, path: List<String>): Content = try {
        space.invalidateListing(path.dropLast(1))
        val listed = space.entry(path)?.size ?: 0L
        val first = space.openRead(path)?.use { it.read() }
        when {
            first == null -> Content.Unsure
            first >= 0 -> Content.Some
            listed > 0 -> Content.Unsure
            else -> Content.Empty
        }
    } catch (e: Exception) { Content.Unsure }

    /**
     * After [move]: a save in `saves/` that the new place already had under the same name, with other content (code
     * audit 3, H1). Left as a conflict, Joey64's copy stayed in the old place, which for Joey64's own storage is the
     * core's working copy, and the game's next start pulled the folder's copy over it (the data folder's switch forgets
     * what was in step), so everything played since was lost. Now the new place's copy is kept in its `backups/`
     * ([com.joeysretro.joey64.saves.SaveBackups.keepAside]: Restore a backup lists it), Joey64's goes in its place, checked,
     * and leaves the old place. Joey64's copy is the one in use: the old place is the data folder it plays from (its
     * working copies were pushed there first).
     *
     * One that can't be settled stays a conflict, and so does one where either copy can't be told, or a damaged one here when
     * the new place's is whole ([SaveCheck.mayReplace]). When [from] is Joey64's own storage ([fromIsWorkingCopy]), its copy
     * then goes to the old place's `backups/` instead, out of the working copies the next start would overwrite. Only when
     * the new place's can be read whole ([SaveCheck]): else no start can bring it in, and the working copy plays on.
     */
    fun settleSaves(from: FileSpace, to: FileSpace, res: MoveResult, fromIsWorkingCopy: Boolean, now: Long = System.currentTimeMillis(), leave: Boolean = false): MoveResult {
        var kept = 0
        var joined = 0
        val left = ArrayList<String>()
        // A successful write doesn't guarantee the provider let us remove the source.
        // DataFolderMove needs these failures to keep the old tree grant and warn the user.
        val retained = ArrayList<String>()
        fun removeSource(path: List<String>, shown: String) {
            if (!leave && !from.delete(path)) retained += shown
        }
        for (shown in res.conflicts) {
            val path = shown.split("/")
            // The Transfer Pak's copy names: both folders' notes merged (GameBoyFiles.mergePorts), newest line winning.
            val gbf = com.joeysretro.joey64.controls.GameBoyFiles
            if (path == listOf(DataKind.Saves.dir, gbf.COPY_DIR, gbf.PORTS)) {
                // Only when both were read: one that couldn't be (a stale listing, a read error) would lose its lines, so
                // both stay as they are (a conflict) then.
                val merged = try {
                    fun lines(space: FileSpace) = space.openRead(path)?.use { it.readBytes() }
                        ?.takeIf { SaveCheck.judge(space, path, SaveCheck.Sum.of(it)) != SaveCheck.Answer.Unknown }?.decodeToString()
                    val a = lines(from)
                    val b = lines(to)
                    a != null && b != null &&
                        FileCopy.writeChecked(gbf.portsText(gbf.mergePorts(gbf.parsePorts(a), gbf.parsePorts(b))).toByteArray().inputStream(), to, path)
                } catch (e: Exception) { false }
                if (merged) { joined++; removeSource(path, shown); continue }
            }
            val save = isGameSave(path)
            val name = path.drop(1).joinToString("/")
            val here = if (save) contentOf(from, path) else Content.Some
            // An empty one here holds no progress (its copy went to backups/ and the game started new): the new place's save
            // stays when it can be read and holds something. The one here still goes to the old place's backups/ first and is
            // looked at once more before it's removed; anything that doesn't fit leaves both where they are. Only for Joey64's
            // own storage, where a size of 0 is the file's real one: a picked folder's provider can give no size and end
            // every read at once, and the only real copy would go.
            if (here == Content.Empty) {
                if (fromIsWorkingCopy && contentOf(to, path) == Content.Some && com.joeysretro.joey64.saves.SaveBackups.keepAside(from, name, now) &&
                    contentOf(from, path) == Content.Empty) { joined++; removeSource(path, shown) } else left += shown
                continue
            }
            if (save && here == Content.Some && !hides(from, path) && takePlace(from, to, path, now)) {
                kept++
                if (published(from, to, path, 0L)) removeSource(path, shown) else retained += shown
                continue
            }
            left += shown
            if (save && fromIsWorkingCopy && SaveCheck.look(to, path) == SaveCheck.Answer.Whole && SaveCheck.look(from, path) != SaveCheck.Answer.Unknown &&
                com.joeysretro.joey64.saves.SaveBackups.keepAside(from, name, now)) from.delete(path)
        }
        if (kept == 0 && joined == 0) return res
        if (leave) return res.copy(moved = res.moved + kept + joined, conflicts = left, keptAside = res.keptAside + kept)
        val saves = listOf(DataKind.Saves.dir)
        // The Transfer Pak's folder first, when one of its files was settled here (as for saves/: only a folder whose
        // listed files moved, never one a listing showed empty from the start).
        val gbDir = saves + com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        if (res.conflicts.any { it.split("/").let { p -> p.size == 3 && p.take(2) == gbDir } && it !in left }) from.pruneEmpty(gbDir)
        from.pruneEmpty(saves)
        return res.copy(moved = res.moved + kept + joined - retained.size, conflicts = left,
            failed = res.failed + retained, keptAside = res.keptAside + kept)
    }
}
