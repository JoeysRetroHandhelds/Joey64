package com.joeysretro.joey64.launcher.storage

import android.net.Uri
import android.provider.DocumentsContract

/**
 * A game handed to Joey64 as a file:// path (GammaOS Nano's N64 intent template, `{file.uri}`): Joey64 has no storage
 * permission, so the file is read through a folder grant instead (2026-11-30): a granted
 * tree that holds the path (a library ROM folder usually does), else the player is asked once for the file's folder.
 * Paths map to the external storage provider's document ids: /storage/emulated/0/X (or /sdcard/X) is "primary:X",
 * /storage/ABCD-1234/X is "ABCD-1234:X".
 */
object FileLaunch {
    const val AUTHORITY = "com.android.externalstorage.documents"

    /** The external storage document id of [path], or null for a path outside shared storage. */
    fun docIdOf(path: String): String? {
        if (path.split('/').any { it == "." || it == ".." || '\u0000' in it }) return null
        val p = path.replace(Regex("/+"), "/").trimEnd('/')
        for (prefix in listOf("/storage/emulated/0/", "/sdcard/", "/storage/self/primary/", "/mnt/sdcard/"))
            if (p.startsWith(prefix)) return "primary:" + p.removePrefix(prefix)
        val m = Regex("^/(?:storage|mnt/media_rw)/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})/(.+)$").find(p) ?: return null
        return m.groupValues[1] + ":" + m.groupValues[2]
    }

    /** The document id of [docId]'s folder ("primary:Roms/n64" for "primary:Roms/n64/x.z64"; the root stays the root). */
    fun parentOf(docId: String): String {
        val root = docId.substringBefore(':') + ":"
        val rest = docId.substringAfter(':')
        return root + rest.substringBeforeLast('/', "")
    }

    /** Whether the tree with document id [treeId] holds [docId]. */
    fun covers(treeId: String, docId: String): Boolean {
        if (docId == treeId) return true
        val prefix = if (treeId.endsWith(':') || treeId.endsWith('/')) treeId else "$treeId/"
        return docId.startsWith(prefix)
    }

    /** The document URI of [path] under one of [trees] (granted tree URIs of the external storage provider), or null. */
    fun documentFor(trees: List<Uri>, path: String): Uri? {
        val doc = docIdOf(path) ?: return null
        for (t in trees) {
            if (t.authority != AUTHORITY) continue
            val treeId = runCatching { DocumentsContract.getTreeDocumentId(t) }.getOrNull() ?: continue
            if (covers(treeId, doc)) return DocumentsContract.buildDocumentUriUsingTree(t, doc)
        }
        return null
    }

    /** A restart loses transient grants. Never take a grant for the wrong folder or revoke an existing one. */
    internal fun retainRead(matches: Boolean, held: () -> Boolean, take: () -> Unit): Boolean {
        if (!matches) return false
        return try {
            if (held()) return true
            take()
            held()
        } catch (_: Exception) {
            false
        }
    }

    /** Where the folder picker opens for [path]: its folder, or null when the path isn't in shared storage. */
    fun pickerStart(path: String): Uri? = docIdOf(path)?.let { DocumentsContract.buildDocumentUri(AUTHORITY, parentOf(it)) }
}
