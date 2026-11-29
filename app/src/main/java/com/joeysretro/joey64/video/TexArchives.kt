package com.joeysretro.joey64.video

import android.content.Context
import android.net.Uri
import com.joeysretro.joey64.JLog
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.channels.SeekableByteChannel

/**
 * Texture packs inside a .zip or .7z (queue 5t, approved mockup texzip5t.png 2026-11-28, "Approve as drawn"). Archives are
 * read through their document's descriptor as a seekable channel, so listing one reads only its directory (a zip's
 * central directory, a 7z's header at the end), however big it is: Apache Commons Compress, as ArchiveReader reads ROMs.
 * Nothing is unpacked to look: a pack in one is taken out by TexConvertService ([extract]).
 */
object TexArchives {
    private const val TAG = "Joey64TexPacks"

    fun isArchive(name: String) = name.endsWith(".zip", ignoreCase = true) || name.endsWith(".7z", ignoreCase = true)
    fun is7z(name: String) = name.endsWith(".7z", ignoreCase = true)

    /** ".zip" or ".7z", for the lines ("An HTS pack in the .zip"). */
    fun kind(name: String) = if (is7z(name)) ".7z" else ".zip"

    /** One file in an archive: its path (segments, "/" or "\" split), and its size unpacked. */
    data class Entry(val name: String, val path: List<String>, val size: Long)

    /** What listing an archive found: its files, or why it can't be used. */
    data class Listing(val entries: List<Entry>, val problem: String?)

    /**
     * A name that would land outside the folder it's taken out into: absolute, a drive letter, or a ".." segment. The
     * whole archive is refused for one (mockup 5t: "a name in it points outside the pack", nothing written).
     */
    fun unsafe(name: String): Boolean {
        val n = name.replace('\\', '/')
        if (n.startsWith("/") || (n.length > 1 && n[1] == ':')) return true
        return n.split('/').any { it == ".." }
    }

    fun pathOf(name: String): List<String> = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }

    /** The problem lines (mockup 5t screen 4 and its caption), whole sentences without the period. */
    fun damaged(archive: String) = "Can't open it: the ${kind(archive)} is damaged"
    const val PASSWORD = "Can't open it: it needs a password"
    const val NO_PACK = "Can't use it: there's no texture pack in it"
    const val OUTSIDE = "Can't use it: a name in it points outside the pack"

    /** Lists the archive at [uri] (named [name]). */
    fun list(context: Context, uri: Uri, name: String): Listing = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch -> listChannel(ch, name) }
        } ?: Listing(emptyList(), damaged(name))
    } catch (e: Exception) {
        JLog.w(TAG, "texture packs: can't list $name: $e")
        Listing(emptyList(), if (passwordError(e)) PASSWORD else damaged(name))
    }

    /** Lists an archive read from [ch]. Public for tests (a file's channel). */
    fun listChannel(ch: SeekableByteChannel, name: String): Listing {
        val out = ArrayList<Entry>()
        var locked = false
        if (is7z(name)) {
            SevenZFile.builder().setSeekableByteChannel(ch).get().use { z ->
                for (e in z.entries) {
                    if (e.isDirectory || !e.hasStream()) continue
                    if (e.contentMethods?.any { it.method == org.apache.commons.compress.archivers.sevenz.SevenZMethod.AES256SHA256 } == true) locked = true
                    out.add(Entry(e.name, pathOf(e.name), e.size))
                }
            }
        } else {
            ZipFile.builder().setSeekableByteChannel(ch).get().use { z ->
                for (e in z.entries) {
                    if (e.isDirectory) continue
                    if (e.generalPurposeBit.usesEncryption()) locked = true
                    out.add(Entry(e.name, pathOf(e.name), e.size.coerceAtLeast(0)))
                }
            }
        }
        return when {
            out.any { unsafe(it.name) } -> Listing(emptyList(), OUTSIDE)
            locked -> Listing(emptyList(), PASSWORD)
            else -> Listing(out, null)
        }
    }

    private fun passwordError(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { it is org.apache.commons.compress.PasswordRequiredException }

    /**
     * Takes files out of the archive at [uri]: each entry [want] says where to (null: skip), written through `.part` and a
     * rename; a file already there at its size is kept (picking up where it left off). [progress] gets bytes done of
     * [total]; [hold] is called between files (it waits while a game is played) and every 4 MB inside one. Returns null
     * when every wanted file is out, else why not.
     */
    fun extract(context: Context, uri: Uri, name: String, total: Long, want: (String) -> File?,
                progress: (Long, Long) -> Unit, hold: () -> Unit): String? = try {
        // extractChannel's null means done, so a missing descriptor is told apart before it (an elvis after use{} made
        // every finished take-out a failure).
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
        if (pfd == null) { JLog.e(TAG, "texture packs: no descriptor for $name ($uri)"); "the file can't be read" }
        else pfd.use { FileInputStream(it.fileDescriptor).channel.use { ch -> extractChannel(ch, name, total, want, progress, hold) } }
    } catch (e: Exception) {
        JLog.e(TAG, "texture packs: can't take files out of $name: $e")
        if (passwordError(e)) PASSWORD else damaged(name)
    }

    fun extractChannel(ch: SeekableByteChannel, name: String, total: Long, want: (String) -> File?,
                       progress: (Long, Long) -> Unit, hold: () -> Unit): String? {
        var done = 0L
        fun take(entryName: String, size: Long, open: () -> InputStream): String? {
            if (unsafe(entryName)) return OUTSIDE
            val to = want(entryName) ?: return null
            if (to.isFile && to.length() == size) { done += size; progress(done, total); return null }
            hold()
            to.parentFile?.mkdirs()
            val part = File(to.path + ".part")
            open().use { i ->
                part.outputStream().use { o ->
                    val buf = ByteArray(1 shl 16)
                    var sinceHold = 0L
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n; sinceHold += n
                        if (sinceHold >= 4L shl 20) { sinceHold = 0; progress(done, total); hold() }
                    }
                }
            }
            if (!(part.renameTo(to) || run { to.delete(); part.renameTo(to) })) { part.delete(); return "a file couldn't be written" }
            progress(done, total)
            return null
        }
        if (is7z(name)) {
            SevenZFile.builder().setSeekableByteChannel(ch).get().use { z ->
                // A 7z is read in order (a solid block can't be entered in the middle).
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory || !e.hasStream()) continue
                    take(e.name, e.size) { object : InputStream() {
                        override fun read(): Int = z.read()
                        override fun read(b: ByteArray, off: Int, len: Int): Int = z.read(b, off, len)
                        override fun close() {}
                    } }?.let { return it }
                }
            }
        } else {
            ZipFile.builder().setSeekableByteChannel(ch).get().use { z ->
                for (e in z.entries) {
                    if (e.isDirectory) continue
                    take(e.name, e.size.coerceAtLeast(0)) { z.getInputStream(e) }?.let { return it }
                }
            }
        }
        return null
    }
}
