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
    /** A zip goes by its name or, for a buffered [input], by its first bytes too (a zip renamed .z64, report 278). */
    fun isN64(name: String, input: InputStream): Boolean {
        val zip = if (input is java.io.BufferedInputStream) ArchiveReader.kindOf(name, input) == ArchiveReader.Kind.ZIP
                  else ArchiveReader.isZip(name)
        return if (zip) zipHoldsRom(input)
               else if (RomReader.isDiskName(name)) RomReader.diskSized(input) else startsLikeRom(input)
    }

    /** The 7z in [channel] holds an N64 ROM or 64DD disk. Closes [channel]. */
    fun isN64In7z(channel: SeekableByteChannel): Boolean =
        ArchiveReader.firstIn7z(channel) { name, input -> if (if (RomReader.isDiskName(name)) RomReader.diskSized(input) else startsLikeRom(input)) true else null } ?: false

    private fun startsLikeRom(input: InputStream): Boolean {
        val head = ByteArray(4)
        return input.readNBytesCompat(head) == 4 && RomByteOrder.of(head) != null
    }

    private fun zipHoldsRom(input: InputStream): Boolean = try {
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
        // A zip java.util.zip can't read (Deflate64 and the like) may still hold a ROM: the scan reads it with Commons
        // Compress (LibraryScanner.zipOrCompat), so a folder of them isn't turned away here (2026-12-05).
        true
    } catch (e: IllegalArgumentException) {   // an entry flagged UTF-8 whose name isn't (code audit 3, p3 L2)
        false
    }
}
