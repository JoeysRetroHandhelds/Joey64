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
) {
    val complete get() = conflicts.isEmpty() && failed.isEmpty()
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
        prepare(from, to, kinds, onTransfer).invoke()

    /** Copy first. The caller must durably select the destination before invoking the
     * returned cleanup. Discarding it leaves both trees usable for a retry. */
    internal fun prepare(from: FileSpace, to: FileSpace, kinds: Collection<DataKind>,
                         onTransfer: () -> Unit = {}): () -> MoveResult {
        val copies = linkedMapOf<List<String>, Boolean>()
        val directories = mutableListOf<List<String>>()
        val markers = mutableListOf<List<String>>()
        var mergedList: PackMetadata.Merge? = null
        var announced = false
        var moved = 0
        var already = 0
        val conflicts = ArrayList<String>()
        val failed = ArrayList<String>()

        // Keep the original packs until both lists have been reconciled. Otherwise a refused
        // metadata rename leaves no source bytes for the next attempt to verify against.
        val pendingPacks = mutableMapOf<List<String>, Boolean>()
        val mergingPacks by lazy { from.exists(PackMetadata.path) }

        var metadataTime: Long? = null
        fun moveFile(path: List<String>, shown: String, modified: Long, deferList: Boolean = true) {
            if (deferList && path == PackMetadata.path) {
                metadataTime = modified
                return
            }
            if (!announced) {
                announced = true
                onTransfer()
            }
            val existed = to.exists(path)
            if (existed) {
                if (!FileCopy.sameContent(from, path, to, path)) {
                    conflicts += shown
                    return
                }
            } else if (!FileCopy.copyChecked(from, path, to, path, readBack = SaveCheck.isSave(path)) || !published(from, to, path, modified)) {
                failed += shown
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
            fun stay(state: List<String>) { if (copies.remove(state) != null) failed += state.joinToString("/") }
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
                    null -> { if (state.last() in states) failed += shown else JLog.i(TAG, "$shown is of no state: it stays"); continue }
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

        // Preserve directories that were empty from the start.
        fun walk(dir: List<String>): Boolean {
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
            val names = entries.mapTo(HashSet()) { it.name }
            for (e in entries) {
                val path = dir + e.name
                val shown = path.joinToString("/")
                when {
                    // The host's state ring (states/ring/<md5>, ~84 MB each) is Joey64's own scratch, never the player's:
                    // it stays in files/ and doesn't move (code audit 4, C-M4).
                    e.isDir && path == DataKind.RING -> Unit
                    e.isDir -> {
                        if (walk(path)) directories.add(path)
                    }
                    // A list of files put here together says something only beside them.
                    WholeFiles.isGroup(e.name) -> Unit
                    e.name in held -> failed += shown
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
                            else -> failed += shown
                        }
                    }
                    dir == StateLabels.DIR -> labels += path to e.modified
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
            val root = listOf(kind.dir)
            // A pack list or pack a cut-off replace set aside in the new place goes back under its name first: the moved
            // list is joined with it (without it the source's list took its place and its packs lost their names).
            if (kind == DataKind.Textures) try { FileCopy.settleSwaps(to, root) } catch (_: Exception) { }
            // Files put together as one save and cut off there, here or in the new place, are finished or taken back first. While
            // that can't be done, no save moves: which of their names mean the same save can't be told on both sides.
            if (kind == DataKind.Saves && (saveOpen(from, root) || saveOpen(to, root))) {
                JLog.w(TAG, "saves: a cut-off save can't be settled, all of them stay")
                leave(root)
                continue
            }
            val hadEntries = walk(root)
            if (kind == DataKind.States) moveLabels(if (labels.isEmpty()) emptySet() else from.list(root).mapTo(HashSet()) { it.name })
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
        return {
            // Recheck after the preference writes. A provider may have changed either
            // side. Keep the source list until its last pack has been retired.
            val metadata = copies.remove(PackMetadata.path)
            fun listMatches() = mergedList?.unchanged(from, to)
                ?: FileCopy.sameContent(from, PackMetadata.path, to, PackMetadata.path)
            var keepList = false
            fun retire(path: List<String>, existed: Boolean) {
                // A state that changed since stays, and so does its label.
                if (path.dropLast(1) == StateLabels.DIR && listOf(DataKind.States.dir, StateLabels.stateOf(path.last())).joinToString("/") in failed) {
                    failed += path.joinToString("/")
                    return
                }
                val pack = path.size == 2 && path.first() == DataKind.Textures.dir && path.last().endsWith(".hts", true)
                val ok = try {
                    val match = if (path == PackMetadata.path) listMatches()
                        else (!pack || metadata == null || listMatches()) && FileCopy.sameContent(from, path, to, path)
                    match && from.delete(path)
                } catch (_: Exception) { false }
                if (!ok) {
                    failed += path.joinToString("/")
                    if (pack) keepList = true
                } else if (existed) already++ else moved++
            }
            for ((path, existed) in copies) retire(path, existed)
            if (metadata != null && (!keepList || mergedList == null)) {
                if (mergedList != null && !listMatches()) conflicts += PackMetadata.path.joinToString("/")
                else retire(PackMetadata.path, metadata)
            }
            // In a picked folder they stay: a provider deletes by document id, and another app may have renamed that document
            // to a save's name meanwhile. By path only a file still named so and empty goes; one beside files that stay
            // keeps them out of the gallery.
            if (from is DirSpace) for (path in markers)
                if (from.entry(path)?.size == 0L && from.list(path.dropLast(1)).all { it.name == DataKind.NO_MEDIA }) from.delete(path)
            directories.forEach { from.pruneEmpty(it) }
            MoveResult(moved, already, conflicts, failed)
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
    fun settleSaves(from: FileSpace, to: FileSpace, res: MoveResult, fromIsWorkingCopy: Boolean, now: Long = System.currentTimeMillis()): MoveResult {
        var kept = 0
        var joined = 0
        val left = ArrayList<String>()
        // A successful write doesn't guarantee the provider let us remove the source.
        // DataFolderMove needs these failures to keep the old tree grant and warn the user.
        val retained = ArrayList<String>()
        fun removeSource(path: List<String>, shown: String) {
            if (!from.delete(path)) retained += shown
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
            // Save RAM and disk saves in saves/, and the Transfer Pak's Game Boy copies in saves/transferpak/.
            val save = path[0] == DataKind.Saves.dir && (path.size == 2 && com.joeysretro.joey64.saves.SaveBackups.isSaveFile(path[1]) ||
                path.size == 3 && path[1] == com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR && path[2].endsWith(".srm"))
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
            if (save && here == Content.Some && SaveCheck.mayReplace(from, path, to, path) && com.joeysretro.joey64.saves.SaveBackups.keepAside(to, name, now) && FileCopy.replaceChecked(from, path, to, path)) {
                kept++
                if (published(from, to, path, 0L)) removeSource(path, shown) else retained += shown
                continue
            }
            left += shown
            if (save && fromIsWorkingCopy && SaveCheck.look(to, path) == SaveCheck.Answer.Whole && SaveCheck.look(from, path) != SaveCheck.Answer.Unknown &&
                com.joeysretro.joey64.saves.SaveBackups.keepAside(from, name, now)) from.delete(path)
        }
        if (kept == 0 && joined == 0) return res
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
