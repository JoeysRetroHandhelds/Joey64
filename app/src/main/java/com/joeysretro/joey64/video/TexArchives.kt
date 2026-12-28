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
 * Texture packs inside a .zip or .7z (queue 5t, mockup texzip5t.png 2026-11-28). Archives are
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
    data class Listing(val entries: List<Entry>, val problem: TexFail?)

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

    /** The problems (mockup 5t screen 4 and its caption), as reason codes ([TexFail]; worded in strings.xml). */
    fun damaged(archive: String) = TexFail.damaged(archive)
    val PASSWORD = TexFail(TexFail.Reason.Password)
    /** The added file was deleted (a lasting failure, not tried again). */
    val GONE = TexFail(TexFail.Reason.Gone)
    val NO_PACK = TexFail(TexFail.Reason.NoPack)
    val OUTSIDE = TexFail(TexFail.Reason.Outside)
    /** Taking a file out stopped with less than [MIN_ROOM] left on Joey64's storage. */
    val NO_ROOM = TexFail(TexFail.Reason.NoRoom)
    const val MIN_ROOM = 64L shl 20
    /** The room free where [f] is; a test sets it. */
    internal var roomAt: (File) -> Long = { f -> f.usableSpace }

    /** Lists the archive at [uri] (named [name]). */
    fun list(context: Context, uri: Uri, name: String): Listing = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch -> listChannel(ch, name) }
        } ?: Listing(emptyList(), damaged(name))
    } catch (e: Throwable) { // an out-of-memory error from a .7z's dictionary too (audit 0.2.9: it ended the launcher)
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
                progress: (Long, Long) -> Unit, hold: () -> Unit): TexFail? {
        // Opening it is told apart from reading it: a refused open (the grant gone, Odin 3 Portal 2026-11-29: "Permission
        // Denial: opening provider") or a file gone was "the .7z is damaged", kept as a lasting failure; "can't be read" is
        // tried again at the next run. extractChannel's null means done, so a missing descriptor is caught here too (an
        // elvis after use{} made every finished take-out a failure).
        // A file deleted since it was added fails for good (audit 0.2.10 Low 4: it was tried again every run); a refused
        // grant (SecurityException) and other errors are still tried again.
        val pfd = try { context.contentResolver.openFileDescriptor(uri, "r") } catch (e: java.io.FileNotFoundException) {
            JLog.e(TAG, "texture packs: $name is gone: $e"); return GONE
        } catch (e: Exception) {
            JLog.e(TAG, "texture packs: can't open $name: $e"); null
        } ?: return TexFail(TexFail.Reason.Unreadable)
        return try {
            pfd.use { FileInputStream(it.fileDescriptor).channel.use { ch -> extractChannel(ch, name, total, want, progress, hold) } }
        } catch (e: Exception) {
            JLog.e(TAG, "texture packs: can't take files out of $name: $e")
            if (com.joeysretro.joey64.patch.RomPatches.noRoom(e)) NO_ROOM else if (passwordError(e)) PASSWORD else damaged(name)
        }
    }

    /** [ch], calling [tick] after each [every] bytes read. */
    private class Ticking(private val ch: SeekableByteChannel, private val every: Long, private val tick: () -> Unit) : SeekableByteChannel by ch {
        private var since = 0L
        override fun read(dst: java.nio.ByteBuffer): Int {
            val n = ch.read(dst)
            if (n > 0) { since += n; if (since >= every) { since = 0; tick() } }
            return n
        }
        override fun position(newPosition: Long): SeekableByteChannel { ch.position(newPosition); return this }
        override fun truncate(size: Long): SeekableByteChannel { ch.truncate(size); return this }
    }

    fun extractChannel(ch: SeekableByteChannel, name: String, total: Long, want: (String) -> File?,
                       progress: (Long, Long) -> Unit, hold: () -> Unit, tickEvery: Long = 4L shl 20): TexFail? {
        var done = 0L
        fun take(entryName: String, size: Long, open: () -> InputStream): TexFail? {
            if (unsafe(entryName)) return OUTSIDE
            val to = want(entryName) ?: return null
            if (to.isFile && to.length() == size) { done += size; progress(done, total); return null }
            hold()
            to.parentFile?.mkdirs()
            val part = File(to.path + ".part")
            // Each file, not only every 4 MB of one: a PNG pack's are smaller.
            if (part.parentFile?.let { roomAt(it) < MIN_ROOM } == true) return NO_ROOM
            // Never more than the entry says it holds, and never the storage's last 64 MB (audit 0.2.9: a zip that
            // unpacks to more than it claims filled internal storage, then read as "damaged").
            var wrote = 0L
            val why = open().use { i ->
                part.outputStream().use { o ->
                    val buf = ByteArray(1 shl 16)
                    var sinceHold = 0L
                    var why: TexFail? = null
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        wrote += n
                        if (size > 0 && wrote > size) { why = damaged(name); break }
                        o.write(buf, 0, n)
                        done += n; sinceHold += n
                        if (sinceHold >= 4L shl 20) {
                            sinceHold = 0
                            if (part.parentFile?.let { roomAt(it) < MIN_ROOM } == true) { why = NO_ROOM; break }
                            progress(done, total); hold()
                        }
                    }
                    why
                }
            }
            if (why != null) { JLog.w(TAG, "texture packs: $entryName in $name: $why"); part.delete(); return why }
            if (!(part.renameTo(to) || run { to.delete(); part.renameTo(to) })) { part.delete(); return TexFail(TexFail.Reason.NotWritten) }
            progress(done, total)
            return null
        }
        if (is7z(name)) {
            // Entries before the wanted one in a solid block are unpacked inside the library's next read, with no callback
            // (audit 0.2.9: LZMA ran on during play, the bar sat at 0%, and the status went stale so Remove couldn't stop
            // it): every 4 MB read from the file calls [hold] and refreshes [progress].
            val ticked = Ticking(ch, tickEvery) { progress(done, total); hold() }
            SevenZFile.builder().setSeekableByteChannel(ticked).get().use { z ->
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
