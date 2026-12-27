package com.joeysretro.joey64.patch

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.joeysretro.joey64.GameRead
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.RomFiles
import com.joeysretro.joey64.launcher.library.FoundRom
import com.joeysretro.joey64.launcher.library.RomByteOrder
import com.joeysretro.joey64.launcher.library.RomInfo
import com.joeysretro.joey64.launcher.library.RomReader
import com.joeysretro.joey64.launcher.library.ScanPlanner
import com.joeysretro.joey64.launcher.storage.openChannel
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Patches in the ROM folders as games of their own: a scan finds the ROM each is for ([PatchBases]) and hashes the result,
 * a start makes the patched ROM in the cache. The ROM itself is only read. Which ROM a patch goes with is kept here, by
 * the patch's document URI.
 */
class RomPatches(private val context: Context) {
    private val prefs = context.getSharedPreferences("rom_patches", Context.MODE_PRIVATE)

    /**
     * What the last look at a patch of [size] and [modified] found: its ROM ([base], with the checksum [crc] then), or none
     * among the ROMs of [library]. [name]: the name the library gave it ([PatchNames]), kept while the patch is out of the library.
     */
    data class Known(val size: Long, val modified: Long, val library: Int, val base: String?, val crc: String? = null, val name: String? = null) {
        /** [rom], the file at [base] now, is still the game the patch was made for. */
        fun holds(rom: PatchBases.Rom?) = base != null && rom?.uri == base && crc != null && crc.equals(rom.crc32, ignoreCase = true)

        fun kept() = "$size|$modified|$library|${base.orEmpty()}\n${crc.orEmpty()}\n${name.orEmpty()}"
        companion object {
            fun of(s: String?): Known? {
                val lines = s?.split('\n', limit = 3) ?: return null
                val (a, b, c, d) = lines[0].split('|', limit = 4).takeIf { it.size == 4 } ?: return null
                return Known(a.toLongOrNull() ?: return null, b.toLongOrNull() ?: return null, c.toIntOrNull() ?: return null, d.ifEmpty { null },
                    lines.getOrNull(1)?.ifEmpty { null }, lines.getOrNull(2)?.ifEmpty { null })
            }
        }
    }

    fun known(uri: String): Known? = Known.of(prefs.getString(uri, null))
    fun keep(uri: String, k: Known) = prefs.edit().putString(uri, k.kept()).apply()
    /** Only the patches of [uris] stay remembered. */
    fun keepOnly(uris: Set<String>) {
        val old = prefs.all.keys.filter { it !in uris }
        if (old.isNotEmpty()) prefs.edit().also { e -> old.forEach { e.remove(it) } }.apply()
    }

    /** The game a patch makes: the ROM it is for, and what the result is. */
    class Made(val base: PatchBases.Rom, val info: RomInfo)

    /** Tries [patch] on the ROMs of [roms] it could be for, the likeliest first. Null when none fits; throws when a file can't be read. */
    fun find(patch: FoundRom, folder: String, roms: List<PatchBases.Rom>): Made? = work { dir ->
        val kind = RomPatch.kindOf(patch.name) ?: return@work null
        val file = copy(patch.uri.toUri(), dir)
        val about = try { RomPatch.about(kind, file) } catch (e: PatchException) { JLog.w(TAG, "${patch.name}: ${e.message}"); return@work null }
        val fits = PatchBases.of(about, patch.name, folder, roms)
        var unread: IOException? = null
        for (rom in fits) {
            val out = File(dir, "out")
            try { patched(kind, file, rom.uri.toUri(), rom.name, dir, out, null) }
            catch (e: PatchException) { JLog.i(TAG, "${patch.name} on ${rom.name}: ${e.message}"); if (e.wrongBase) continue else return@work null }
            catch (e: IOException) { JLog.w(TAG, "${patch.name} on ${rom.name}: $e"); if (noRoom(e)) throw e; unread = e; continue }
            val info = out.inputStream().buffered(256 * 1024).use { RomReader.read(it) }
            out.delete()
            if (info != null) return@work Made(rom, info)
            JLog.i(TAG, "${patch.name} on ${rom.name}: the result isn't an N64 ROM")
        }
        unread?.let { throw it }
        if (fits.isEmpty()) JLog.i(TAG, "${patch.name}: left out, " + if (about.checked) "the ROM it is for isn't in the library"
            else "it can't tell which ROM it is for, and no ROM beside it has its name")
        null
    }

    /**
     * Makes the patched ROM of the library's patch [uri] in [out]. False when the library knows no ROM for it or a file
     * can't be read, or when it makes another game than [md5], the library's: its ROM was replaced, and an .ips takes any,
     * so that game would play on the patch's save. [read]: how far reading the ROM is; given up there, this throws [GameRead.Cancelled].
     */
    fun make(uri: String, name: String, out: File, md5: String?, read: GameRead? = null): Boolean = work { dir ->
        val base = known(uri)?.base ?: run { JLog.w(TAG, "$name: no ROM is known for this patch"); return@work false }
        val kind = RomPatch.kindOf(name) ?: return@work false
        if (md5 == null) { JLog.w(TAG, "$name: the library has no game for this patch"); return@work false }
        try {
            read?.begin(GameRead.sizeOf(context.contentResolver, base.toUri()), timed = false)
            patched(kind, copy(uri.toUri(), dir), base.toUri(), null, dir, out, read)
            val made = out.inputStream().buffered(256 * 1024).use { RomReader.read(it) }?.md5
            if (made != null && made.equals(md5, ignoreCase = true)) true
            else { JLog.w(TAG, "$name: makes another ROM now, MD5 $made"); out.delete(); false }
        } catch (e: PatchException) { JLog.w(TAG, "$name can't be made: ${e.message}"); false }
    }

    /** The ROM behind [base] in .z64 order with [patch] applied; an xdelta may have been made for another byte order, which is then tried too. */
    private fun patched(kind: RomPatch.Kind, patch: File, base: Uri, name: String?, dir: File, out: File, read: GameRead?) {
        val rom = File(dir, "rom-${System.nanoTime()}")
        try {
            RomFiles.extract({ context.contentResolver.openInputStream(base)?.let { read?.counted(it) ?: it } }, rom, name) { context.contentResolver.openChannel(base) }
                ?: throw IOException("the ROM can't be read")
            read?.check()
            reorder(rom, null)
            try { return RomPatch.apply(kind, patch, rom, out) { read?.check() } } catch (e: PatchException) { if (!e.wrongBase || kind != RomPatch.Kind.XDELTA) throw e }
            for (order in listOf(RomByteOrder.ByteSwapped, RomByteOrder.LittleEndian)) {
                val other = File(dir, "rom-$order")
                rom.copyTo(other, overwrite = true)
                try { reorder(other, order); return RomPatch.apply(kind, patch, other, out) { read?.check() } }
                catch (e: PatchException) { if (!e.wrongBase) throw e } finally { other.delete() }
            }
            throw PatchException("made for another ROM", wrongBase = true)
        } finally { rom.delete() }
    }

    /** Puts [rom] into .z64 order, or from that into [to] (each swap is its own way back). */
    private fun reorder(rom: File, to: RomByteOrder?) = RandomAccessFile(rom, "rw").use { f ->
        val order = to ?: ByteArray(4).let { b -> f.readFully(b); f.seek(0); RomByteOrder.of(b) } ?: throw IOException("not an N64 ROM")
        if (order == RomByteOrder.BigEndian) return@use
        val buf = ByteArray(256 * 1024)
        var at = 0L
        while (true) {
            var n = 0
            while (n < buf.size) { val r = f.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            if (n == 0) break
            order.toBigEndian(buf, n)
            f.seek(at); f.write(buf, 0, n); at += n
        }
    }

    private fun copy(uri: Uri, dir: File): File = File(dir, "patch").also { to ->
        (context.contentResolver.openInputStream(uri) ?: throw IOException("the patch can't be read")).use { i ->
            to.outputStream().use { com.joeysretro.joey64.Capped.copy(i, it, RomFiles.MAX_FILE, "The patch") } }
    }

    private fun <T> work(block: (File) -> T): T {
        val dir = File(context.cacheDir, "patch/${System.nanoTime()}")
        dir.mkdirs()
        try { return block(dir) } finally { dir.deleteRecursively() }
    }

    companion object {
        private const val TAG = "Joey64Patch"

        /** After the name of a patch whose own is another game's ([PatchNames]). */
        const val MARK = "(patched)"

        /** [e] says the storage is full. */
        fun noRoom(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any { it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m } }
    }
}

/**
 * The names patches are in the library under, and their saves and states with them. No Android in it, so it is unit tested.
 * A patch goes by its own file name, unless another game of the library is saved under that name: its ROM (RetroArch wants
 * a patch named like it), a ROM beside it or another patch. Then it gets [RomPatches.MARK], and a number after that when
 * that is taken too. A file of the very same game may share its name.
 */
object PatchNames {
    /** The patch [file] on the ROM named [base] makes the game [md5]; [was]: the name the library gave it before, null for a new one. */
    data class Patch(val uri: String, val file: String, val base: String, val md5: String, val was: String?)
    /** Any other file of the library and the game it is. */
    data class Other(val name: String, val md5: String)

    /**
     * Each patch's name, by its URI. A name once given stays while it is free, so a save stays with its patch when the
     * file that took the plain name goes; the plain name is never kept from a ROM, whose file can't be renamed.
     */
    fun of(patches: Collection<Patch>, others: Collection<Other>): Map<String, String> {
        val taken = HashMap<String, MutableSet<String>>()
        fun take(name: String, md5: String) { taken.getOrPut(key(name)) { HashSet() } += md5.lowercase() }
        for (o in others) take(o.name, o.md5)
        fun free(p: Patch, name: String) = key(name) != key(p.base) && taken[key(name)].orEmpty().all { it == p.md5.lowercase() }
        fun marked(p: Patch) = p.was != null && key(p.was) != key(p.file)
        val out = HashMap<String, String>()
        fun name(p: Patch, name: String) { take(name, p.md5); out[p.uri] = name }
        val inOrder = patches.sortedWith(compareByDescending<Patch> { marked(it) }.thenByDescending { it.was != null }.thenBy { it.uri })
        // Every name that can stay goes first: one that has to move, or a new one, would take another's, and its save
        // The file's own ending: it says which kind of patch it is, and one address may hold another kind by now
        for (p in inOrder) if (p.was != null && given(p.was, p.file) && free(p, p.was)) name(p, "${ScanPlanner.titleOf(p.was)}.${p.file.substringAfterLast('.')}")
        for (p in inOrder) if (p.uri !in out) {
            val title = ScanPlanner.titleOf(p.file)
            val ext = p.file.substringAfterLast('.')
            val own = generateSequence(0) { it + 1 }.map { n ->
                when (n) { 0 -> p.file; 1 -> "$title ${RomPatches.MARK}.$ext"; else -> "$title ${RomPatches.MARK.dropLast(1)} $n).$ext" }
            }
            name(p, own.first { free(p, it) })
        }
        return out
    }

    /** [name] is one this made for the patch [file] (a renamed file starts over). */
    private fun given(name: String, file: String): Boolean {
        val title = ScanPlanner.titleOf(file)
        val rest = ScanPlanner.titleOf(name).let { if (it.startsWith(title, ignoreCase = true)) it.substring(title.length) else return false }
        return rest.isEmpty() || MARKED.matches(rest)
    }
    private val MARKED = Regex(" \\(patched(?: \\d+)?\\)")

    /** What a save is named by (GameStates.saveNameOf); storage often tells no capitals apart. */
    private fun key(name: String) = ScanPlanner.titleOf(name).replace('/', '_').lowercase(java.util.Locale.ROOT)
}

/** Which ROMs a patch could be for; no Android in it, so it is unit tested. */
object PatchBases {
    /** A ROM file of the library in [folder]; [crc32] as the library keeps it (upper-case hex of the .z64 bytes), null when not known. */
    data class Rom(val uri: String, val folder: String, val name: String, val crc32: String?)

    /** At most this many ROMs of the folder are tried with an xdelta, whose checksum says whether one fits. */
    const val MAX_TRIES = 12

    /**
     * The ROMs to try, the likeliest first. A BPS names its ROM by checksum: that one, wherever it is. Others: ROMs in the
     * patch's own folder, by name. One that is checked as it is applied (an xdelta with its checksums) may try them all,
     * names only give the order. An IPS or an xdelta without them would take any ROM, so only one whose name says so counts.
     */
    fun of(about: RomPatch.About, patch: String, folder: String, roms: List<Rom>): List<Rom> {
        if (about.kind == RomPatch.Kind.BPS) {
            val crc = "%08X".format(about.crc32)
            return roms.filter { it.crc32.equals(crc, ignoreCase = true) }.sortedByDescending { it.folder == folder }.take(2)
        }
        val beside = roms.filter { it.folder == folder }
        val title = ScanPlanner.titleOf(patch)
        val source = about.source?.let(ScanPlanner::titleOf)
        if (!about.checked) {
            val named = beside.filter { r -> ScanPlanner.titleOf(r.name).let { it.isNotBlank() && (title.startsWith(it, ignoreCase = true) || it.equals(source, ignoreCase = true)) } }
            return listOfNotNull(named.maxByOrNull { it.name.length })
        }
        val words = words(title)
        fun likely(r: Rom): Int {
            val t = ScanPlanner.titleOf(r.name)
            if (t.equals(title, ignoreCase = true) || t.equals(source, ignoreCase = true)) return 1000
            val own = words(t)
            return if (own.isEmpty()) 0 else 100 * own.count { it in words } / own.size
        }
        return beside.map { it to likely(it) }.sortedWith(compareByDescending<Pair<Rom, Int>> { it.second }.thenBy { it.first.name }).take(MAX_TRIES).map { it.first }
    }

    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
    private fun words(s: String) = s.lowercase().split(SPLIT).filter { it.isNotEmpty() }.toSet()
}
