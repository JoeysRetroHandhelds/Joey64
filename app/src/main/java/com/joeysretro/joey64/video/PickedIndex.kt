package com.joeysretro.joey64.video

import android.database.Cursor
import android.provider.DocumentsContract.Document

internal data class PickedEntry(val id: String, val dir: Boolean, val size: Long = 0)

/** A refresh bypasses the cache without deleting the last complete list. */
internal class PickedIndex {
    private var revision = 0L
    @Volatile var refresh = false
        private set

    @Synchronized fun selected() { revision++; refresh = true }
    @Synchronized fun begin() = ++revision
    @Synchronized fun finish(request: Long, complete: Boolean, publish: () -> Unit): Boolean {
        if (revision != request) return false
        refresh = false
        if (!complete) return false
        publish()
        return true
    }
}

internal fun pickedEntries(c: Cursor, incomplete: () -> Boolean): Map<String, PickedEntry>? {
    if (incomplete()) return null
    val size = c.getColumnIndex(Document.COLUMN_SIZE)
    val out = HashMap<String, PickedEntry>()
    while (c.moveToNext()) {
        val id = c.getString(0)?.takeIf { it.isNotEmpty() } ?: return null
        val name = c.getString(1)?.takeIf { it.isNotEmpty() } ?: return null
        val mime = c.getString(2)?.takeIf { it.isNotEmpty() } ?: return null
        if (name == "." || name == ".." || '/' in name || '\\' in name || name in out) return null
        out[name] = PickedEntry(id, mime == Document.MIME_TYPE_DIR,
            if (size < 0 || c.isNull(size)) 0 else c.getLong(size))
    }
    return if (incomplete()) null else out
}

/** Some providers report an ancestor as its own descendant. Never publish a cyclic or partial walk. */
internal fun walkPicked(root: String, children: (String) -> Map<String, PickedEntry>?, onFile: (String) -> Unit): Boolean {
    val pending = ArrayDeque<Pair<String, String>>()
    pending.add(root to "")
    val seen = HashSet<String>()
    while (pending.isNotEmpty()) {
        val (id, prefix) = pending.removeLast()
        if (!seen.add(id)) return false
        for ((name, child) in children(id) ?: return false) {
            val path = prefix + name
            if (child.dir) pending.add(child.id to "$path/") else onFile(path)
        }
    }
    return true
}
