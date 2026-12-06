package com.joeysretro.joey64.launcher.library

import java.nio.channels.SeekableByteChannel
import com.joeysretro.joey64.launcher.storage.FileCopy.readNBytesCompat
import java.io.InputStream
import com.joeysretro.joey64.ZipNames
import java.util.zip.ZipInputStream

/**
 * A quick look at whether a file is an N64 game, for the first run's "Found N N64 games": its
 * first four bytes (or, in a zip, the first four of an entry) are an N64 ROM's in one of the
 * three byte orders. [RomReader] reads the whole ROM; this reads a few bytes, so a folder of
 * another system's zips (an `atari2600` folder picked by mistake) counts as no N64 games.
 *
 * A `.7z` needs seeking, so it has its own call, [isN64In7z].
 */
object RomCheck {
    /**
     * A zip goes by its name or, for a buffered [input], by its first bytes too (a zip renamed .z64, report 278). A zip
     * java.util.zip can't read is looked in again through Commons Compress: the file's [channel], else a stream from
     * [open]; with neither it doesn't count.
     */
    fun isN64(name: String, input: InputStream, channel: (() -> SeekableByteChannel?)? = null, open: (() -> InputStream?)? = null): Boolean {
        val zip = if (input is java.io.BufferedInputStream) ArchiveReader.kindOf(name, input) == ArchiveReader.Kind.ZIP
                  else ArchiveReader.isZip(name)
        return if (zip) zipHoldsRom(input, channel, open)
               else if (RomReader.isDiskName(name)) RomReader.diskSized(input) else startsLikeRom(input)
    }

    /** The 7z in [channel] holds an N64 ROM or 64DD disk. Closes [channel]. */
    fun isN64In7z(channel: SeekableByteChannel): Boolean =
        ArchiveReader.firstIn7z(channel) { name, input -> if (if (RomReader.isDiskName(name)) RomReader.diskSized(input) else startsLikeRom(input)) true else null } ?: false

    private fun startsLikeRom(input: InputStream): Boolean {
        val head = ByteArray(4)
        return input.readNBytesCompat(head) == 4 && RomByteOrder.of(head) != null
    }

    /** An entry that is an N64 game: a ROM by its extension or first bytes, a 64DD disk by its name and size. */
    private fun entryIsN64(name: String, input: InputStream): Boolean {
        val leaf = name.substringAfterLast('/')
        return when {
            leaf.substringAfterLast('.', "").lowercase() in ROM_EXTENSIONS -> true
            RomReader.isDiskName(leaf) -> RomReader.diskSized(input)
            else -> startsLikeRom(input)
        }
    }
    private val ROM_EXTENSIONS = setOf("z64", "n64", "v64")

    private fun zipHoldsRom(input: InputStream, channel: (() -> SeekableByteChannel?)?, open: (() -> InputStream?)?): Boolean = try {
        val zip = ZipInputStream(input, ZipNames)
        var found = false
        while (!found) {
            val e = zip.nextEntry ?: break
            val leaf = e.name.substringAfterLast('/')
            if (e.isDirectory || e.name.startsWith("__MACOSX/") || leaf.startsWith("._")) continue
            ArchiveReader.checkStored(e)
            found = if (RomReader.isDiskName(leaf)) RomReader.diskSized(zip) else startsLikeRom(zip)
        }
        found
    } catch (e: java.util.zip.ZipException) {
        // A zip java.util.zip can't read (Deflate64 and the like) may still hold a ROM: looked in with Commons Compress,
        // as the scan reads it (LibraryScanner.zipOrCompat), so a folder of them isn't turned away (2026-12-05), and it
        // counts only when a ROM is found in it: a damaged zip of another system's game isn't an N64 game (0.2.13 audit M9).
        if (channel == null && open == null) false
        else try {
            ArchiveReader.firstInZipCompat(channel, open ?: { null }) { name, s -> if (entryIsN64(name, s)) true else null } ?: false
        } catch (e2: java.io.IOException) {
            false
        }
    } catch (e: IllegalArgumentException) {   // an entry flagged UTF-8 whose name isn't (code audit 3, p3 L2)
        false
    }
}
