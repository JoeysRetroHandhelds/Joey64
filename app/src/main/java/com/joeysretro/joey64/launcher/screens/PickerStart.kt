package com.joeysretro.joey64.launcher.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/** DocumentsUI wants a document URI. Keep the provider's opaque ID intact, even on a lost grant. */
internal fun pickerStart(tree: String?): Uri? {
    if (tree.isNullOrBlank()) return null
    val uri = Uri.parse(tree)
    return pickerDocument(uri.scheme, uri.authority, uri.pathSegments) { authority, id ->
        DocumentsContract.buildDocumentUri(authority, id)
    }
}

/** Pickers whose folder is only read or written once, so nothing else remembers where it was: the last one picked, by picker. */
internal enum class PickedFolder(val key: String) { TexturePacks("texture_packs"), SaveCopy("save_copy") }

private fun pickedFolders(context: Context) = context.getSharedPreferences("picked_folders", Context.MODE_PRIVATE)

/** Where [which] opens: the folder picked there last, else Android's own choice. */
internal fun pickerStart(context: Context, which: PickedFolder): Uri? = pickerStart(pickedFolders(context).getString(which.key, null))

internal fun rememberPicked(context: Context, which: PickedFolder, tree: Uri) =
    pickedFolders(context).edit().putString(which.key, tree.toString()).apply()

internal fun <T> pickerDocument(scheme: String?, authority: String?, segments: List<String>, build: (String, String) -> T): T? {
    if (scheme != "content" || authority.isNullOrBlank() || segments.firstOrNull() != "tree") return null
    val id = segments.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
    return build(authority, id)
}
