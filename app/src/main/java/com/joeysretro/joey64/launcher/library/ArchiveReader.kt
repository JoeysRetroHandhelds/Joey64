package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.RomFolderRules
import com.joeysretro.joey64.ZipNames
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.IOException
import java.io.InputStream
import java.nio.channels.SeekableByteChannel

/** A ROM found inside an archive: the entry's name in it, and what [RomReader] read. */
data class ArchivedRom(val entry: String, val info: RomInfo)

/**
 * ROMs inside `.zip` and `.7z` files (plan, Phase 1: Scan). Each entry is offered to [RomReader]
 * as it comes, which turns down anything that doesn't start like an N64 ROM after reading its
 * first bytes, so an archive is hashed without unpacking it anywhere. The first ROM in the archive
 * is the game, as in RetroArch and FZ; No-Intro archives hold exactly one.
 *
 * A zip is streamed. A 7z keeps its index at the end, so it is read through a seekable channel
 * (the picked file's descriptor), with Apache Commons Compress, the library the emulator side
 * (RomFiles) unpacks 7z ROMs with.
 */
object ArchiveReader {
    fun isZip(name: String) = name.substringAfterLast('.', "").equals("zip", ignoreCase = true)
    fun is7z(name: String) = name.substringAfterLast('.', "").equals("7z", ignoreCase = true)

    /** What a ROM-named file holds. */
    enum class Kind { ZIP, SEVEN_Z, PLAIN }

    /**
     * By the name first, else by the first bytes [head]: a `.z64` that is really a zip or 7z (a player's Ocarina of
     * Time never showed, report 278, 2026-11-30: a zip renamed .z64). The game screen's RomFiles already goes by bytes.
     */
    fun kindOf(name: String, head: ByteArray): Kind = when {
        RomFolderRules.sharedExtension(name) -> Kind.PLAIN
        isZip(name) -> Kind.ZIP
        is7z(name) -> Kind.SEVEN_Z
        com.joeysretro.joey64.RomFiles.isZip(head) -> Kind.ZIP
        com.joeysretro.joey64.RomFiles.is7z(head) -> Kind.SEVEN_Z
        else -> Kind.PLAIN
    }

    /** [kindOf] reading the first bytes from [open] only when the name doesn't say (null stream: PLAIN). */
    fun kindOf(name: String, open: () -> InputStream?): Kind =
        if (isZip(name)) Kind.ZIP else if (is7z(name)) Kind.SEVEN_Z
        else kindOf(name, open()?.use { s -> ByteArray(4).let { b -> b.copyOf(readFully(s, b)) } } ?: ByteArray(0))

    /** [kindOf] for a stream that keeps its place: the first bytes are looked at and given back (mark/reset). */
    fun kindOf(name: String, s: java.io.BufferedInputStream): Kind {
        if (isZip(name)) return Kind.ZIP
        if (is7z(name)) return Kind.SEVEN_Z
        s.mark(8)
        val b = ByteArray(4)
        val n = readFully(s, b)
        s.reset()
        return kindOf(name, b.copyOf(n))
    }

    private fun readFully(s: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) { val r = s.read(b, n, b.size - n); if (r <= 0) break; n += r }
        return n
    }

    /** Reads [input] as a zip. Null when no entry is an N64 ROM; [ZipUnreadable] when java.util.zip can't read it. Doesn't close [input]. */
    fun readZip(input: InputStream): ArchivedRom? = firstInZip(input) { name, s -> RomReader.read(name, s)?.let { ArchivedRom(name, it) } }

    /**
     * The header of the first N64 ROM in an archive (zip from [input], or 7z through [channel]), for a library update
     * that needs header columns again: only the entry's first 64 bytes are unpacked. A 64DD disk is taken with no
     * header ([HeaderRead.header] null). Null when no entry is a ROM.
     */
    fun headerInZip(input: InputStream): HeaderRead? = firstInZip(input, ::headerOf)
    fun headerIn7z(channel: SeekableByteChannel): HeaderRead? = firstIn7z(channel, ::headerOf)

    /** A header read for an entry or file [name]: [header] null for a 64DD disk. */
    data class HeaderRead(val header: RomHeader?)

    fun headerOf(name: String, input: InputStream): HeaderRead? =
        if (RomReader.isDiskName(name)) HeaderRead(null) else RomReader.readHeader(input)?.let { HeaderRead(it) }

    /**
     * A zip java.util.zip couldn't read: a compression it lacks (Deflate64, method 9, which Windows and 7-Zip can write),
     * a stored entry with a data descriptor, or damaged or cut-off data. [reason] is the library's message, for the
     * scan's report record (2026-12-05: a Nova player's library found 260 of 303 Myrient zips, an RP5's scan marked 30
     * zips of 10-13 MB "not a ROM"; such a zip was saved as not a ROM and never read again).
     */
    class ZipUnreadable(val reason: String, cause: Throwable? = null, kind: String? = null) : IOException("zip: $reason", cause) {
        /**
         * Why, in words that hold no names (the library's message can quote an entry's name), for the scan's report
         * record: "encrypted", "method 9", "data descriptor", "split", "cut off" or "damaged" (reports 3310: three
         * zips of 13-26 MB on an RP5 came in only as "unreadable").
         */
        val kind: String = kind ?: kindOf(cause)
    }

    /** [ZipUnreadable.kind] from what the zip library threw. */
    internal fun kindOf(cause: Throwable?): String = when (cause) {
        is org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException -> when (cause.feature) {
            org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException.Feature.ENCRYPTION -> "encrypted"
            org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException.Feature.METHOD ->
                cause.entry?.method?.let { "method $it" } ?: "method"
            org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException.Feature.DATA_DESCRIPTOR -> "data descriptor"
            org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException.Feature.SPLITTING -> "split"
            else -> "damaged"
        }
        is java.io.EOFException -> "cut off"
        is OutOfMemoryError -> "data descriptor"
        else -> "damaged"
    }

    /** "encrypted" or "method N" for an entry the reader can't give the data of. */
    private fun cantRead(e: org.apache.commons.compress.archivers.zip.ZipArchiveEntry): ZipUnreadable =
        if (e.generalPurposeBit.usesEncryption()) ZipUnreadable("the entry is encrypted", kind = "encrypted")
        else ZipUnreadable("compression method ${e.method} isn't supported", kind = "method ${e.method}")

    /**
     * Offers each file in the zip [input] to [take] until it returns non-null. Null when nothing was taken.
     * Throws [ZipUnreadable] when java.util.zip can't read the zip: the caller tries [firstInZipCompat] on it.
     */
    private fun <T : Any> firstInZip(input: InputStream, take: (String, InputStream) -> T?): T? = try {
        val zip = ZipNames.romZip(input)
        var found: T? = null
        while (found == null) {
            val e = ZipNames.nextEntry(zip) ?: break
            if (e.isDirectory || skip(e.name)) continue
            checkStored(e)
            found = take(e.name, zip)
        }
        found
    } catch (e: java.util.zip.ZipException) {
        throw ZipUnreadable(e.message ?: "ZipException", e)
    }

    /**
     * [firstInZip] through Apache Commons Compress (already here for 7z), which also reads Deflate64 and stored entries
     * with a data descriptor. The second try for a zip java.util.zip couldn't read; throws [ZipUnreadable] when this
     * can't either (an entry's method it lacks too, or damaged or cut-off data). Names that aren't UTF-8 are read with
     * stand-ins, as only extensions and folders are looked at.
     *
     * The zip is read through the seekable channel [channel] opens when it gives one: Commons' ZipFile takes each
     * entry's sizes from the central directory and streams it. Only when there is no channel, or the zip's directory
     * can't be read through it (a pipe that can't seek, a cut-off zip), is the zip read from the stream [open] gives
     * ([firstInZipStream]), which holds a stored entry with a data descriptor whole in memory (0.2.13 audit S1: a
     * folder of 32-64 MB such zips, read 6 at a time, ran the scan out of memory).
     */
    fun <T : Any> firstInZipCompat(channel: (() -> SeekableByteChannel?)?, open: () -> InputStream?, take: (String, InputStream) -> T?): T? {
        val ch = try { channel?.invoke() } catch (e: IOException) { null } catch (e: SecurityException) { null }
        if (ch != null) {
            val zip = try {
                org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(ch).get()
            } catch (e: IOException) {
                ch.close()
                null   // the stream below
            }
            if (zip != null) return zip.use { firstInZipFile(it, take) }
        }
        val input = open() ?: throw IOException("no stream")
        return input.buffered(256 * 1024).use { firstInZipStream(it, take) }
    }

    /** [firstInZipCompat] on a zip Commons' ZipFile opened: the entries in the central directory's order. */
    private fun <T : Any> firstInZipFile(zip: org.apache.commons.compress.archivers.zip.ZipFile, take: (String, InputStream) -> T?): T? = try {
        var found: T? = null
        val entries = zip.entries
        while (found == null && entries.hasMoreElements()) {
            val e = entries.nextElement()
            if (e.isDirectory || skip(e.name)) continue
            if (!zip.canReadEntryData(e)) throw cantRead(e)
            found = zip.getInputStream(e).use { take(e.name, it) }
        }
        found
    } catch (e: java.util.zip.ZipException) {   // Commons' UnsupportedZipFeatureException is one too
        throw e as? ZipUnreadable ?: ZipUnreadable(e.message ?: "ZipException", e)
    } catch (e: java.io.EOFException) {         // the data ends before the directory's sizes say
        throw ZipUnreadable(e.message ?: "cut off", e)
    }

    /**
     * The most a stored entry with a data descriptor may take from a stream: an N64 ROM is at most 64 MB, a 64DD disk
     * 64.9 MB, and Commons holds such an entry whole in memory before giving any of it.
     */
    const val MAX_STREAMED_STORED = 72L * 1024 * 1024

    /**
     * [firstInZipCompat] from a stream, the last try when there is no seekable channel. A stored entry with a data
     * descriptor that runs past [maxHeld] bytes of the stream, or runs the app out of memory, is [ZipUnreadable]
     * instead of a crash (an OutOfMemoryError isn't an Exception: the scan stopped, a game start closed the app;
     * 0.2.13 audit S1). Doesn't close [input].
     */
    fun <T : Any> firstInZipStream(input: InputStream, take: (String, InputStream) -> T?, maxHeld: Long = MAX_STREAMED_STORED): T? = try {
        val counted = CountedStream(input)
        val zip = org.apache.commons.compress.archivers.zip.ZipArchiveInputStream(counted, "UTF-8", true, true)
        var found: T? = null
        while (found == null) {
            val e = zip.nextEntry ?: break
            if (e.isDirectory || skip(e.name)) continue
            if (!zip.canReadEntryData(e)) throw cantRead(e)
            val held = e.method == java.util.zip.ZipEntry.STORED && e.generalPurposeBit.usesDataDescriptor()
            found = if (!held) take(e.name, zip) else try {
                counted.limit = counted.count + maxHeld
                take(e.name, zip)
            } catch (oom: OutOfMemoryError) {
                throw ZipUnreadable("a stored entry with a data descriptor too big to read from a stream", oom)
            } finally {
                counted.limit = Long.MAX_VALUE
            }
        }
        found
    } catch (e: java.util.zip.ZipException) {   // Commons' UnsupportedZipFeatureException is one too
        throw e as? ZipUnreadable ?: ZipUnreadable(e.message ?: "ZipException", e)
    } catch (e: java.io.EOFException) {
        throw ZipUnreadable(e.message ?: "cut off", e)
    }

    /** [input] counting what is read from it; past [limit] it throws [ZipUnreadable]. */
    private class CountedStream(input: InputStream) : java.io.FilterInputStream(input) {
        var count = 0L
        var limit = Long.MAX_VALUE
        override fun read(): Int = super.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) add(it) }
        override fun skip(n: Long): Long = super.skip(n).also { if (it > 0) add(it) }
        private fun add(n: Number) {
            count += n.toLong()
            if (count > limit) throw ZipUnreadable("a stored entry with a data descriptor too long to read from a stream", kind = "data descriptor")
        }
    }

    /**
     * Whether an older scan's "not a ROM" for the zip in [channel] may be wrong, read from its central directory alone
     * (no entry is unpacked). Retry unsupported methods, stored entries with a data descriptor,
     * falsely flagged UTF-8 names and unreadable directories. Closes [channel].
     */
    fun javaZipMayHaveMissed(channel: SeekableByteChannel): Boolean = try {
        org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(channel).setIgnoreLocalFileHeader(true).get().use { zip ->
            // A preamble used to look like an empty archive to ZipInputStream.
            (zip.entries.asSequence().firstOrNull()?.localHeaderOffset ?: 0L) > 0L ||
            zip.entries.asSequence().any { e ->
                // A bad name can stop nextEntry before we can skip a directory or a sidecar.
                (e.generalPurposeBit.usesUTF8ForNames() && ZipNames.malformedUtf8(e.rawName)) ||
                    (!e.isDirectory && !skip(e.name) && (e.method !in JAVA_ZIP_METHODS ||
                        (e.method == java.util.zip.ZipEntry.STORED && e.generalPurposeBit.usesDataDescriptor())))
            }
        }
    } catch (e: IOException) {
        channel.close()
        true
    }
    private val JAVA_ZIP_METHODS = setOf(java.util.zip.ZipEntry.STORED, java.util.zip.ZipEntry.DEFLATED)

    /** [readZip] through [firstInZipCompat]. */
    fun readZipCompat(channel: (() -> SeekableByteChannel?)?, open: () -> InputStream?): ArchivedRom? =
        firstInZipCompat(channel, open) { name, s -> RomReader.read(name, s)?.let { ArchivedRom(name, it) } }

    /** [headerInZip] through [firstInZipCompat]. */
    fun headerInZipCompat(channel: (() -> SeekableByteChannel?)?, open: () -> InputStream?): HeaderRead? =
        firstInZipCompat(channel, open, ::headerOf)

    /** Reads the 7z in [channel]. Null when no entry is an N64 ROM (or the 7z is damaged). Closes [channel]. */
    fun read7z(channel: SeekableByteChannel): ArchivedRom? = firstIn7z(channel) { name, input ->
        RomReader.read(name, input)?.let { ArchivedRom(name, it) }
    }

    /**
     * Offers each file in the 7z in [channel] to [take] until it returns non-null: its name and
     * contents. Null when nothing was taken, or the 7z is damaged. Closes [channel].
     */
    fun <T : Any> firstIn7z(channel: SeekableByteChannel, take: (String, InputStream) -> T?): T? = try {
        SevenZFile.builder().setSeekableByteChannel(channel).get().use { sz ->
            var found: T? = null
            while (found == null) {
                val e = sz.nextEntry ?: break
                if (e.isDirectory || !e.hasStream() || skip(e.name)) continue
                found = take(e.name, sz.getInputStream(e))
            }
            found
        }
    } catch (e: IOException) {
        null
    }

    /**
     * Throws a ZipException for a stored entry whose sizes are only in a data descriptor after its data. The JDK's
     * ZipInputStream throws for one itself, but Android's reads it as an empty entry, so such a zip was kept as "not a ROM"
     * with nothing in the log and never reached Commons Compress (RG477M, batch item 56, 2026-12-06). Each reader of ROM
     * zips calls this after nextEntry; its existing ZipException catch then opens the zip with Commons Compress.
     * A real empty stored file is sent there too, which reads it the same.
     */
    fun checkStored(e: java.util.zip.ZipEntry) {
        if (!e.isDirectory && e.method == java.util.zip.ZipEntry.STORED && e.compressedSize <= 0)
            throw java.util.zip.ZipException("a stored entry with a data descriptor")
    }

    /** macOS adds `__MACOSX/` and `._name` copies of every file; they're never the game. */
    fun skip(entry: String): Boolean {
        val name = entry.substringAfterLast('/')
        return entry.startsWith("__MACOSX/") || name.startsWith("._")
    }
}
