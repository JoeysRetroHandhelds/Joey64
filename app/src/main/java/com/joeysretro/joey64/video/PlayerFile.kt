package com.joeysretro.joey64.video

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import com.joeysretro.joey64.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Debug-only picker contract. No persistence, write grant, file path, backup or report. */
internal object PlayerFile {
    private val gate = Mutex()

    fun picker() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun selected(resolver: ContentResolver, result: Uri?): Boolean = withContext(Dispatchers.IO) {
        gate.withLock {
            NativeBridge.importPlayerModules(-1)
            if (result?.scheme != ContentResolver.SCHEME_CONTENT) return@withLock false
            try {
                resolver.openFileDescriptor(result, "r")?.use {
                    NativeBridge.importPlayerModules(it.fd)
                } == true
            } catch (_: java.io.IOException) {
                NativeBridge.importPlayerModules(-1)
            } catch (_: SecurityException) {
                NativeBridge.importPlayerModules(-1)
            }
        }
    }
}
