package com.joeysretro.joey64

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.storage.FileLaunch
import com.joeysretro.joey64.patch.RomPatch

/** One answer for one launch, including the filename fallback used by existing saves. */
internal data class GameSource(val name: String, val bytes: Long, val document: Uri?) {
    companion object {
        // Leave room for slow storage. A provider can ignore cancellation or block in query itself.
        const val TIMEOUT_MS = 45_000L

        // Give the replacement activity its own temporary read grant. The
        // previous screen may finish before the ROM has been copied.
        internal fun <T> forwardRead(flags: Int, clip: T?, grant: (Int, T?) -> Unit) {
            val read = flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (read != 0) grant(read, clip)
        }

        private fun read(context: Context, uri: Uri, signal: CancellationSignal): GameSource? {
            val resolver = context.contentResolver
            val file = uri.scheme == "file"
            val document = if (file) runCatching { FileLaunch.documentFor(
                resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }, uri.path.orEmpty()
            ) }.getOrNull() else null
            var size = 0L
            val shown = if (file) null else providerName {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null, signal)?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val index = c.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0) size = runCatching { c.getLong(index) }.getOrDefault(0L)
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(c::getString)
                }
            }
            signal.throwIfCanceled()
            val name = nameOf(shown, uri.lastPathSegment) {
                LibraryDb.get(context).fileRow((document ?: uri).toString())?.name
            } ?: return null
            return GameSource(name, size, document)
        }

        // Some providers allow opening the file but not reading its metadata.
        // A timeout ends the lookup separately and never reaches this fallback.
        internal fun providerName(query: () -> String?): String? =
            try { query() } catch (_: Exception) { null }

        // Keep the same final path part as older versions, even for opaque IDs.
        // A patch launched by a frontend may also have a library-assigned name.
        internal fun nameOf(shown: String?, segment: String?, libraryName: () -> String?): String? {
            val part = segment?.substringAfterLast('/')
            val patch = RomPatch.kindOf(shown.orEmpty()) != null ||
                RomPatch.kindOf(part.orEmpty()) != null
            val assigned = if (patch) try { libraryName() } catch (_: Exception) { null } else null
            return assigned ?: shown?.takeIf { it.isNotBlank() } ?: part
        }
    }

    /** Never occupy the game's single I/O worker with an unresponsive provider.
     * Completion, timeout and leaving the screen compete only on the main looper.
     * The worker keeps the application context and drops the activity callback on cancellation. */
    class Lookup(private var done: ((GameSource?) -> Unit)?) {
        private val main = Handler(Looper.getMainLooper())
        private val signal = CancellationSignal()
        private val timeout = Runnable {
            val callback = done ?: return@Runnable
            cancel()
            callback(null)
        }

        fun start(app: Context, uri: Uri) {
            main.postDelayed(timeout, TIMEOUT_MS)
            kotlin.concurrent.thread(name = "game-source") {
                val source = try { read(app, uri, signal) } catch (_: Exception) { null }
                main.post {
                    val callback = done ?: return@post
                    done = null
                    main.removeCallbacks(timeout)
                    callback(source)
                }
            }
        }

        fun cancel() {
            if (done == null) return
            done = null
            main.removeCallbacks(timeout)
            // Cancellation itself may call into the same provider over Binder.
            kotlin.concurrent.thread(name = "cancel-source") { runCatching { signal.cancel() } }
        }
    }
}
