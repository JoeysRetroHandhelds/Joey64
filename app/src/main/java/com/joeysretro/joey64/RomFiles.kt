package com.joeysretro.joey64

import java.io.File
import java.io.InputStream
import java.io.PushbackInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import com.joeysretro.joey64.launcher.library.NativeSevenZ

/**
 * ROM files as the app is handed them: a plain ROM in any byte order (.z64/.v64/.n64/.bin/.u1 and so on; the core
 * reads the order from the first word), or a `.zip` or `.7z` holding one. An archive is unpacked to a cache file, since
 * the core loads ROMs from a path; the first entry that starts like an N64 ROM is the game, as in RetroArch and FZ
 * (No-Intro archives hold exactly one). Archives are told apart by their first bytes, not the file name. A 7z needs
 * random access, so a stream is first copied to a cache file (Apache Commons Compress + XZ for Java decode it).
 * 64DD disks (.ndd, .d64) have no common first word, so they are told by their file name: a plain one by the name
 * the caller gives, one in an archive by its entry's name.
 */
object RomFiles {
    /** First words of an N64 ROM in its three byte orders (z64, v64, n64), as the core's is_valid_rom checks. */
    private val MAGICS = listOf(
        byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40),
        byteArrayOf(0x37, 0x80.toByte(), 0x40, 0x12),
        byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte()),
    )
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val SEVENZ_MAGIC = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte()) // "7z" BC AF 27 1C

    fun isRom(head: ByteArray) = MAGICS.any { m -> head.size >= 4 && (0 until 4).all { head[it] == m[it] } }
    fun isZip(head: ByteArray) = head.size >= 4 && (0 until 4).all { head[it] == ZIP_MAGIC[it] }
    fun is7z(head: ByteArray) = head.size >= 4 && (0 until 4).all { head[it] == SEVENZ_MAGIC[it] }
    fun isArchive(head: ByteArray) = isZip(head) || is7z(head)

    private val DISK_EXTENSIONS = setOf("ndd", "d64")
    /** A 64DD disk image by its file name. */
    fun isDiskName(name: String?) = name != null && name.substringAfterLast('.', "").lowercase() in DISK_EXTENSIONS

    /** The first 4 bytes of a stream without consuming them. */
    fun peek(input: PushbackInputStream): ByteArray {
        val head = ByteArray(4)
        var n = 0
        while (n < 4) {
            val r = input.read(head, n, 4 - n)
            if (r < 0) break
            n += r
        }
        if (n > 0) input.unread(head, 0, n)
        return head.copyOf(n)
    }

    /**
     * Copies the ROM in [input] to [out]: the stream itself when it is a ROM, the first ROM inside it when it is a
     * zip or 7z. Returns the ROM's own file name for an archive entry ("" for a plain ROM, whose name the caller knows),
     * or null when there is no N64 ROM in it. [name]: the file's own name, which says when a plain file is a 64DD disk.
     */
    fun extract(input: InputStream, out: File, name: String? = null): String? {
        val pb = PushbackInputStream(input, 4)
        val head = peek(pb)
        if (isRom(head) || (isDiskName(name) && !isArchive(head))) {
            write(pb, out)
            return ""
        }
        if (is7z(head)) {
            val archive = File(out.parentFile, out.name + ".7z")
            try {
                write(pb, archive)
                return extract7z(archive, out)
            } finally {
                archive.delete()
            }
        }
        if (!isZip(head) && name?.endsWith(".zip", ignoreCase = true) != true) return null
        return try {
            val zip = ZipNames.romZip(pb)
            while (true) {
                val e = ZipNames.nextEntry(zip) ?: return null
                val name = e.name.substringAfterLast('/')
                if (e.isDirectory || skip(e.name)) continue
                com.joeysretro.joey64.launcher.library.ArchiveReader.checkStored(e)
                val entry = PushbackInputStream(zip, 4)
                if (!isDiskName(name) && !isRom(peek(entry))) continue
                write(entry, out)
                return name
            }
            @Suppress("UNREACHABLE_CODE") null
        } catch (e: java.util.zip.ZipException) {
            throw ZipNeedsCompat(e)
        }
    }

    /** java.util.zip couldn't read the zip (Deflate64 and the like): [extract] with an opener tries Commons Compress. */
    class ZipNeedsCompat(cause: java.util.zip.ZipException) : java.io.IOException(cause.message, cause)

    /**
     * [extract] from the stream [open] gives; a zip java.util.zip can't read (Deflate64, a stored entry with a data
     * descriptor) is opened again and read with Commons Compress, as the library's scan does (2026-12-05): through the
     * seekable [channel] when there is one (sizes from the zip's directory, nothing held in memory; 0.2.13 audit S1),
     * else from [open] again. Null as [extract], also when the stream can't be opened or neither reader can read the zip.
     */
    fun extract(open: () -> InputStream?, out: File, name: String? = null,
                channel: (() -> java.nio.channels.SeekableByteChannel?)? = null): String? = try {
        open()?.use { extract(it, out, name) }
    } catch (e: ZipNeedsCompat) {
        File(out.parentFile, out.name + ".part").delete()
        try {
            com.joeysretro.joey64.launcher.library.ArchiveReader.firstInZipCompat(channel, open) { entry, s ->
                val leaf = entry.substringAfterLast('/')
                val p = PushbackInputStream(s, 4)
                if (!isDiskName(leaf) && !isRom(peek(p))) null else { write(p, out); leaf }
            }
        } catch (e2: java.io.IOException) {
            null
        }
    }

    /** [extract] of the file [f], read through its channel when java.util.zip can't read it. */
    fun extract(f: File, out: File, name: String? = null): String? =
        extract({ f.inputStream() }, out, name) { java.io.FileInputStream(f).channel }

    private fun skip(entry: String): Boolean {
        val name = entry.substringAfterLast('/')
        return entry.startsWith("__MACOSX/") || name.startsWith("._")
    }

    private fun extract7z(archive: File, out: File): String? = try {
        fun take(name: String, stream: InputStream): String? {
            val entry = PushbackInputStream(stream, 4)
            val head = peek(entry)
            if (head.isEmpty() || (!isDiskName(name) && !isRom(head))) return null
            write(entry, out)
            return name.substringAfterLast('/')
        }
        when (val native = NativeSevenZ.read(archive, ::take)) {
            is NativeSevenZ.Outcome.Read -> native.value
            is NativeSevenZ.Outcome.Unavailable -> {
                // Reopen from the beginning for unsupported methods, just as the scanner does.
                SevenZFile.builder().setFile(archive).setMaxMemoryLimitKb(MAX_7Z_MEMORY_KB).get().use { sz ->
                    var found: String? = null
                    while (found == null) {
                        val e = sz.nextEntry ?: break
                        if (e.isDirectory || !e.hasStream() || skip(e.name)) continue
                        found = take(e.name, sz.getInputStream(e))
                    }
                    found
                }
            }
        }
    } catch (e: java.io.IOException) {
        null
    }

    /**
     * The biggest file unpacked: a cartridge is at most 64 MB, a 64DD disk image 64.9 MB. A file handed over that's
     * bigger filled the cache, and a made-up 7z could ask for more memory than the app has (code audit 3, p1 L6):
     * 7-Zip's Ultra (a 64 MB dictionary) needs about 70 MB.
     */
    const val MAX_FILE = 128L * 1024 * 1024
    private const val MAX_7Z_MEMORY_KB = 256 * 1024

    private fun write(input: InputStream, out: File) {
        val tmp = File(out.parentFile, out.name + ".part")
        try {
            tmp.outputStream().use { Capped.copy(input, it, MAX_FILE, "The game file") }
        } catch (e: java.io.IOException) { tmp.delete(); throw e }
        try {
            java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }
}
