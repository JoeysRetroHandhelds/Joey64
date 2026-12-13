package com.joeysretro.joey64.launcher.storage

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
    /** Couldn't be copied (no space, permission gone, ...): left where it was. */
    val failed: List<String>,
    /**
     * Saves of the same name already in the new place, kept in its `backups/` before Joey64's own took their place
     * ([DataMover.settleSaves]); counted in [moved] too.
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
    const val PART_SUFFIX = FileCopy.PART_SUFFIX

    fun move(from: FileSpace, to: FileSpace, kinds: Collection<DataKind> = DataKind.entries): MoveResult {
        var moved = 0
        var already = 0
        val conflicts = ArrayList<String>()
        val failed = ArrayList<String>()

        fun moveFile(path: List<String>, shown: String) {
            when {
                to.exists(path) -> {
                    if (FileCopy.sameContent(from, path, to, path)) {
                        if (from.delete(path)) already++ else failed += shown
                    } else conflicts += shown
                }
                else -> if (FileCopy.copyChecked(from, path, to, path)) {
                    if (from.delete(path)) moved++ else failed += shown
                } else failed += shown
            }
        }

        // A folder is deleted only when its listing showed entries that then all moved (settings audit 2026-12-10, DF1):
        // a provider whose listings came back empty (the Duo, 2026-12-08) made every folder look empty, and each was
        // deleted whole with everything still in it. An empty folder that was empty from the start stays.
        fun walk(dir: List<String>): Boolean {
            val entries = from.list(dir)
            val names = entries.mapTo(HashSet()) { it.name }
            for (e in entries) {
                val path = dir + e.name
                val shown = path.joinToString("/")
                when {
                    // The host's state ring (states/ring/<md5>, ~84 MB each) is Joey64's own scratch, never the player's:
                    // it stays in files/ and doesn't move (code audit 4, C-M4).
                    e.isDir && path == DataKind.RING -> Unit
                    e.isDir -> {
                        if (walk(path) && from.list(path).isEmpty()) from.delete(path)
                    }
                    // A copy this move left half done in the old place is junk.
                    e.name.endsWith(PART_SUFFIX) -> from.delete(path)
                    // The old copy a replace set aside (FileCopy.swapIn). Cut off between its two renames, the file had no
                    // copy under its own name: this one goes back under it and moves; after a whole swap it's junk (code
                    // audit 3, p3 L3). By the names listed, as the file under the real name may have moved already.
                    e.name.endsWith(FileCopy.OLD_SUFFIX) -> {
                        val real = e.name.removeSuffix(FileCopy.OLD_SUFFIX)
                        when {
                            real in names -> from.delete(path)
                            from.rename(path, real) -> moveFile(dir + real, (dir + real).joinToString("/"))
                            else -> failed += shown
                        }
                    }
                    else -> moveFile(path, shown)
                }
            }
            return entries.isNotEmpty()
        }

        for (kind in kinds) {
            val root = listOf(kind.dir)
            if (walk(root) && from.list(root).isEmpty()) from.delete(root)
        }
        return MoveResult(moved, already, conflicts, failed)
    }

    /**
     * After [move]: a save in `saves/` that the new place already had under the same name, with other content (code
     * audit 3, H1). Left as a conflict, Joey64's copy stayed in the old place, which for Joey64's own storage is the
     * core's working copy, and the game's next start pulled the folder's copy over it (the data folder's switch forgets
     * what was in step), so everything played since was lost. Now the new place's copy is kept in its `backups/`
     * ([com.joeysretro.joey64.saves.SaveBackups.keepAside]: Restore a backup lists it), Joey64's goes in its place, checked,
     * and leaves the old place. Joey64's copy is the one in use: the old place is the data folder it plays from (its
     * working copies were pushed there first).
     *
     * One that can't be settled stays a conflict. When [from] is Joey64's own storage ([fromIsWorkingCopy]), its copy
     * then goes to the old place's `backups/` instead, out of the working copies the next start would overwrite.
     */
    fun settleSaves(from: FileSpace, to: FileSpace, res: MoveResult, fromIsWorkingCopy: Boolean, now: Long = System.currentTimeMillis()): MoveResult {
        var kept = 0
        var joined = 0
        val left = ArrayList<String>()
        for (shown in res.conflicts) {
            val path = shown.split("/")
            // The Transfer Pak's copy names: both folders' notes merged (GameBoyFiles.mergePorts), newest line winning.
            val gbf = com.joeysretro.joey64.controls.GameBoyFiles
            if (path == listOf(DataKind.Saves.dir, gbf.COPY_DIR, gbf.PORTS)) {
                // Only when both were read: one that couldn't be (a stale listing, a read error) would lose its lines, so
                // both stay as they are (a conflict) then.
                val merged = try {
                    val a = from.openRead(path)?.use { it.readBytes().decodeToString() }
                    val b = to.openRead(path)?.use { it.readBytes().decodeToString() }
                    a != null && b != null &&
                        FileCopy.writeChecked(gbf.portsText(gbf.mergePorts(gbf.parsePorts(a), gbf.parsePorts(b))).toByteArray().inputStream(), to, path)
                } catch (e: Exception) { false }
                if (merged) { joined++; from.delete(path); continue }
            }
            // Save RAM and disk saves in saves/, and the Transfer Pak's Game Boy copies in saves/transferpak/.
            val save = path[0] == DataKind.Saves.dir && (path.size == 2 && com.joeysretro.joey64.saves.SaveBackups.isSaveFile(path[1]) ||
                path.size == 3 && path[1] == com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR && path[2].endsWith(".srm"))
            val name = path.drop(1).joinToString("/")
            if (save && com.joeysretro.joey64.saves.SaveBackups.keepAside(to, name, now) && FileCopy.replaceChecked(from, path, to, path)) {
                kept++
                from.delete(path)
                continue
            }
            left += shown
            if (save && fromIsWorkingCopy && com.joeysretro.joey64.saves.SaveBackups.keepAside(from, name, now)) from.delete(path)
        }
        if (kept == 0 && joined == 0) return res
        val saves = listOf(DataKind.Saves.dir)
        // The Transfer Pak's folder first, when one of its files was settled here (as for saves/: only a folder whose
        // listed files moved, never one a listing showed empty from the start).
        val gbDir = saves + com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        if (res.conflicts.any { it.split("/").let { p -> p.size == 3 && p.take(2) == gbDir } && it !in left } && from.list(gbDir).isEmpty()) from.delete(gbDir)
        if (from.list(saves).isEmpty()) from.delete(saves)
        return res.copy(moved = res.moved + kept + joined, conflicts = left, keptAside = res.keptAside + kept)
    }
}
