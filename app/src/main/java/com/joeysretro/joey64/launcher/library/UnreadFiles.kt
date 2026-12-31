package com.joeysretro.joey64.launcher.library

/**
 * The files a scan couldn't read, so the next ones don't read them again at every look (a broken 7z was: the library moved down
 * and up at every start). One that failed in two scans waits until it changes, its folder has been away, Joey64 is updated
 * or the player asks (Look now). [saved]: what [save] gave last time.
 */
class UnreadFiles(saved: Set<String>) {
    private class Entry(val size: Long, val modified: Long, val scans: Int, val tree: String)
    private val files = HashMap<String, Entry>()

    init {
        for (s in saved) {
            val p = s.split('|', limit = 5)
            if (p.size == 5) files[p[4]] = Entry(p[0].toLongOrNull() ?: continue, p[1].toLongOrNull() ?: continue, p[2].toIntOrNull() ?: continue, p[3])
        }
    }

    private fun entry(f: FoundRom) = files[f.uri]?.takeIf { it.size == f.size && it.modified == f.modified }

    /** [f] failed before, as it is now. */
    @Synchronized fun failedBefore(f: FoundRom) = entry(f) != null

    /** [f] isn't read by itself any more. */
    @Synchronized fun settled(f: FoundRom) = (entry(f)?.scans ?: 0) >= SCANS

    /** [f]'s read failed in this scan. [always]: it fails the same way every time. */
    @Synchronized fun failed(f: FoundRom, always: Boolean = false) {
        files[f.uri] = Entry(f.size, f.modified, if (always) SCANS else minOf(SCANS, (entry(f)?.scans ?: 0) + 1), f.treeUri)
    }

    @Synchronized fun read(f: FoundRom) { files.remove(f.uri) }

    /** The folder [tree] couldn't be reached: its files are tried again once it is back. */
    @Synchronized fun away(tree: String) { files.values.removeAll { it.tree == tree } }

    /** Forgets files that are gone: not [found] in a folder that was [scanned] whole. */
    @Synchronized fun keepFound(found: Set<String>, scanned: Set<String>) { files.entries.removeAll { it.value.tree in scanned && it.key !in found } }

    @Synchronized fun save(): Set<String> = files.mapTo(HashSet()) { (uri, e) -> "${e.size}|${e.modified}|${e.scans}|${e.tree}|$uri" }

    companion object { const val SCANS = 2 }
}
