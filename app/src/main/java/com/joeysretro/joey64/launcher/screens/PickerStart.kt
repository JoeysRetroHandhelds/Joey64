package com.joeysretro.joey64.launcher.screens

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

internal fun <T> pickerDocument(scheme: String?, authority: String?, segments: List<String>, build: (String, String) -> T): T? {
    if (scheme != "content" || authority.isNullOrBlank() || segments.firstOrNull() != "tree") return null
    val id = segments.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
    return build(authority, id)
}
