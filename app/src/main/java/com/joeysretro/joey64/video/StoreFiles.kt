package com.joeysretro.joey64.video

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File

/** What the Video stores (shader presets, RetroArch overlays, texture packs) share: their JSON files and picked folders' names. */
internal object StoreFiles {
    /** A picked folder's (document tree's) name as Android shows it, or null. */
    fun treeName(context: Context, uri: Uri): String? = try {
        val doc = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) { null }

    fun readJson(f: File): JSONObject? = try { if (f.isFile) JSONObject(f.readText()) else null } catch (e: Exception) { null }

    /**
     * Writes [o] to [f] through a `.part` file and a rename, so a crash mid-write leaves the old file. Each write has its
     * own `.part` (two at once mixed theirs), and a rename that fails keeps the old file instead of deleting it first
     * (audit 0.2.9: a missing texture pack list then deleted every converted pack).
     */
    fun writeJson(f: File, o: JSONObject, tag: String) {
        var part: File? = null
        try {
            f.parentFile?.mkdirs()
            part = File(f.parentFile, "${f.name}.${android.os.Process.myPid()}-${Thread.currentThread().id}-${System.nanoTime()}.part")
            part.writeText(o.toString())
            if (!part.renameTo(f)) JLog.e(tag, "can't write ${f.name}: the rename failed, the old one is kept")
        } catch (e: Exception) { JLog.e(tag, "can't write ${f.name}: $e") }
        finally { part?.takeIf { it.exists() }?.delete() }
    }
}
