package com.joeysretro.joey64.launcher.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.ZipNames
import com.joeysretro.joey64.launcher.library.ArchiveReader
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Settings › Library › 64DD BIOS (approved 2026-11-07): the files the user picks (plain, or inside a .zip or .7z, any
 * of the three byte orders) are matched by the MD5 of their big-endian bytes and the ones Joey64 knows are saved in
 * the data folder's `bios/` under the names the core looks for ([BiosSync], which copies them where the core reads
 * them before a disk starts). Anything else (the Drive Controller .bin files, font.ttf) is left out.
 */
object BiosImport {
    private const val TAG = "Joey64Bios"
    /** A 64DD IPL is 4 MiB; anything much bigger isn't one (and isn't read whole). */
    private const val MAX_SIZE = 8L * 1024 * 1024

    /** A known IPL: [label] for the row and popup, [file] its name in bios/, [rank] which wins the same name (higher). */
    data class Ipl(val md5: String, val label: String, val file: String, val rank: Int)

    val KNOWN = listOf(
        Ipl("8d3d9f294b6e174bc7b1d2fd1c727530", "Japan v1.2", "IPL_JPN.n64", 3),
        Ipl("7630650c7fc16e199911269647186e79", "Japan v1.1 (beta)", "IPL_JPN.n64", 2),
        Ipl("94dba2d79615deed567aa85f4cf74162", "Japan v1.0 (beta)", "IPL_JPN.n64", 1),
        Ipl("37c36e4286d36892a9fc70eafe4104be", "USA (prototype)", "IPL_USA.n64", 1),
        Ipl("aad37b1492886b892f1821f37fd3ae34", "Development", "IPL_DEV.n64", 1),
    )
    private val BY_MD5 = KNOWN.associateBy { it.md5 }

    /** An IPL's first word in its three byte orders (z64 80 27 07 40). */
    private val Z64 = byteArrayOf(0x80.toByte(), 0x27, 0x07, 0x40)
    private val V64 = byteArrayOf(0x27, 0x80.toByte(), 0x40, 0x07)
    private val N64 = byteArrayOf(0x40, 0x07, 0x27, 0x80.toByte())

    private fun starts(b: ByteArray, m: ByteArray) = b.size >= 4 && (0 until 4).all { b[it] == m[it] }

    /** [bytes] in big-endian (.z64) order, or null when they don't start like an IPL. */
    fun toBigEndian(bytes: ByteArray): ByteArray? = when {
        starts(bytes, Z64) -> bytes
        starts(bytes, V64) -> bytes.copyOf().also { b -> var i = 0; while (i + 1 < b.size) { val t = b[i]; b[i] = b[i + 1]; b[i + 1] = t; i += 2 } }
        starts(bytes, N64) -> bytes.copyOf().also { b ->
            var i = 0
            while (i + 3 < b.size) { val a = b[i]; val c = b[i + 1]; b[i] = b[i + 3]; b[i + 1] = b[i + 2]; b[i + 2] = c; b[i + 3] = a; i += 4 }
        }
        else -> null
    }

    fun md5(bytes: ByteArray): String = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Which IPL [bytes] (any byte order) are, with their big-endian bytes; null when Joey64 doesn't know them. */
    fun identify(bytes: ByteArray): Pair<Ipl, ByteArray>? {
        val z64 = toBigEndian(bytes) ?: return null
        return BY_MD5[md5(z64)]?.let { it to z64 }
    }

    /**
     * Which of [found] to write, per file name: the highest rank, and only over a file already there of a lower rank
     * ([have]: file name -> the IPL there now). A beta never replaces Japan v1.2.
     */
    fun toWrite(found: List<Ipl>, have: Map<String, Ipl?>): List<Ipl> =
        found.groupBy { it.file }.mapNotNull { (file, ipls) ->
            val best = ipls.maxBy { it.rank }
            val there = have[file]
            if (there != null && there.rank >= best.rank) null else best
        }

    /** What bios/ holds now: file name -> the IPL it is (null for a file Joey64 doesn't know). Reads up to 12 MB. */
    fun installed(space: FileSpace): Map<String, Ipl?> = buildMap {
        for (name in KNOWN.map { it.file }.distinct()) {
            val bytes = try { space.openRead(listOf(BiosSync.DIR, name))?.use { it.readBytes() } } catch (e: Exception) { null } ?: continue
            if (!usable(bytes)) continue // an empty or cut copy is as good as none: the row says Not set
            put(name, BY_MD5[md5(bytes)])
        }
    }

    fun installed(context: Context) = installed(DataFolders.current(context).space)

    /** The row's value: the Japan IPL there (the one retail disks need), else any other, "Set" for a file Joey64 doesn't know, else null (Not set). */
    fun label(words: com.joeysretro.joey64.launcher.text.Words, have: Map<String, Ipl?>): String? =
        (have["IPL_JPN.n64"] ?: KNOWN.map { it.file }.distinct().firstNotNullOfOrNull { have[it] })?.label
            ?: if (have.isNotEmpty()) words.get(com.joeysretro.joey64.R.string.library_tab_bios_set) else null

    /** True when a disk can start: an IPL is in bios/ (the core picks it by the disk's region). */
    /** True when bios/ has what every retail (Japanese) disk starts from: IPL_JPN.n64, or IPL.n64, which the core falls back on. */
    fun readyForRetail(context: Context): Boolean {
        val space = DataFolders.current(context).space
        return listOf("IPL_JPN.n64", "IPL.n64").any { usable(space, it) }
    }

    /** A development disk starts from IPL_DEV.n64, else IPL.n64 (the core never tries IPL_JPN.n64 for one: a41be3e). */
    fun readyForDevelopment(context: Context): Boolean {
        val space = DataFolders.current(context).space
        return listOf("IPL_DEV.n64", "IPL.n64").any { usable(space, it) }
    }

    fun ready(context: Context): Boolean {
        val space = DataFolders.current(context).space
        return BiosSync.IPL_NAMES.any { usable(space, it) }
    }

    /** Every 64DD IPL is 4 MiB, in each byte order. */
    const val IPL_SIZE = 4L * 1024 * 1024

    /**
     * True when bios/[name] in [space] is an IPL the core can start: exactly [IPL_SIZE] bytes, starting like an IPL in
     * any byte order. An empty or cut copy counts as missing (the core turns it down, "Invalid DD IPL ROM: Disabling
     * 64DD", and the disk never boots), so the disk's Play asks for the BIOS instead (RA review 2026-12-16, item 4).
     */
    fun usable(space: FileSpace, name: String): Boolean =
        try { space.openRead(listOf(BiosSync.DIR, name))?.use { usable(it) } ?: false } catch (e: Exception) { false }

    /** [usable] for a file's bytes. */
    fun usable(bytes: ByteArray): Boolean = bytes.size.toLong() == IPL_SIZE && isIplStart(bytes)

    /** [usable] for a stream: its first 4 bytes, then its length, read no further than [IPL_SIZE] + 1. */
    fun usable(input: InputStream): Boolean {
        val head = ByteArray(4)
        var n = 0
        while (n < 4) { val k = input.read(head, n, 4 - n); if (k < 0) break; n += k }
        if (n < 4 || !isIplStart(head)) return false
        var total = 4L
        val buf = ByteArray(64 * 1024)
        while (true) {
            val k = input.read(buf)
            if (k < 0) break
            total += k
            if (total > IPL_SIZE) return false
        }
        return total == IPL_SIZE
    }

    /** True when [head] (at least its first 4 bytes) starts like an IPL in any byte order. */
    fun isIplStart(head: ByteArray): Boolean = head.size >= 4 && (starts(head, Z64) || starts(head, V64) || starts(head, N64))

    /** A 64DD IPL dump by its size and first bytes (a file in a ROM folder the scan didn't take as a game). */
    fun isIplDump(head: ByteArray, size: Long): Boolean = size == IPL_SIZE && isIplStart(head)

    /** True when bios/ ([have]) already holds the best IPL Joey64 knows for each of its names: nothing more to import. */
    fun complete(have: Map<String, Ipl?>): Boolean =
        KNOWN.groupBy { it.file }.all { (file, ipls) -> have[file]?.rank == ipls.maxOf { it.rank } }

    /**
     * IPL dumps the library scan found in a ROM folder (2026-12-09): read like a picked folder's files, so only an IPL
     * Joey64 knows is saved, and only over a lower one ([toWrite]). Blocking: off the main thread.
     */
    fun importFromLibrary(context: Context, files: List<Candidate>): List<Ipl> = importFiles(context, files)

    /** A 7z bigger than this isn't read (its blocks unpack whole; an IPL's 7z is about 3.4 MB). Zips have no limit: their index is read. */
    private const val MAX_7Z = 16L * 1024 * 1024

    /** A file in the picked folder: its document, name and size as the folder listing gave them. */
    data class Candidate(val uri: Uri, val name: String, val size: Long)

    /**
     * The files worth opening, in the order to open them (2026-12-09: a 5,353-file BIOS folder took 94 s, and over 4
     * minutes on a first try, because every file under 16 MB was opened): plain files of exactly [IPL_SIZE] first (every
     * IPL is that size, so no other plain file can be one), then zips (by their index, any size), then 7z files up to
     * [MAX_7Z]. A file whose size the folder doesn't give (0 or less) is opened.
     */
    fun candidates(files: List<Candidate>): List<Candidate> = candidates(files, { it.name }, { it.size })

    /** [candidates] for anything with a name and a size (tests have no Uri). */
    fun <T> candidates(files: List<T>, name: (T) -> String, size: (T) -> Long): List<T> {
        val plain = files.filter { val n = name(it); !ArchiveReader.isZip(n) && !ArchiveReader.is7z(n) && (size(it) == IPL_SIZE || size(it) <= 0) }
        val zips = files.filter { ArchiveReader.isZip(name(it)) }
        val sevens = files.filter { ArchiveReader.is7z(name(it)) && size(it) <= MAX_7Z }
        return plain + zips + sevens
    }

    /**
     * The folder the user picked (2026-11-07: pick a folder, Joey64 searches it): the files in it and in its folders
     * two levels down that [candidates] keeps go through [import]; [progress] hears (read, of). The folder's grant
     * isn't kept: it's read now.
     */
    fun importFolder(context: Context, tree: Uri, progress: (Int, Int) -> Unit = { _, _ -> }): List<Ipl> {
        val space = TreeSpace(context.contentResolver, tree)
        val all = space.walk(maxDepth = 3).map { (_, doc) -> Candidate(space.documentUri(doc.first), doc.second.name, doc.second.size) }
        val files = candidates(all)
        JLog.i(TAG, "looking at ${files.size} of ${all.size} files in the picked folder")
        return importFiles(context, files, progress)
    }

    /**
     * Reads every picked file (each entry of an archive), saves the IPLs it knows in bios/ and returns the ones found,
     * best first (empty: none). Blocking: off the main thread.
     */
    fun import(context: Context, uris: List<Uri>): List<Ipl> {
        val r = context.contentResolver
        return importFiles(context, uris.map { uri ->
            val name = try { r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } } catch (e: Exception) { null } ?: ""
            Candidate(uri, name, -1)
        })
    }

    /** The best IPL: once it's found, archives aren't opened any more (plain files still are: they cost little). */
    private val BEST = KNOWN.maxBy { it.rank }

    private fun importFiles(context: Context, files: List<Candidate>, progress: (Int, Int) -> Unit = { _, _ -> }): List<Ipl> {
        val r = context.contentResolver
        val found = ArrayList<Pair<Ipl, ByteArray>>()
        val started = android.os.SystemClock.elapsedRealtime()
        var read = 0
        for ((i, file) in files.withIndex()) {
            progress(i, files.size)
            val archive = ArchiveReader.isZip(file.name) || ArchiveReader.is7z(file.name)
            if (archive && found.any { it.first == BEST }) break
            read++
            try {
                when {
                    ArchiveReader.is7z(file.name) -> r.withChannel(file.uri) { ch -> ArchiveReader.firstIn7z(ch) { _, input -> take(input, found); null } }
                    ArchiveReader.isZip(file.name) -> r.withChannel(file.uri) { ch -> takeZip(ch, found) }
                    else -> r.openInputStream(file.uri)?.use { take(it, found) }
                }
            } catch (e: Exception) {
                JLog.w(TAG, "can't read a picked file: $e")
            }
        }
        progress(files.size, files.size)
        JLog.i(TAG, "read $read of ${files.size} files in ${android.os.SystemClock.elapsedRealtime() - started} ms, found ${found.size}")
        val space = DataFolders.current(context).space
        val write = toWrite(found.map { it.first }, installed(space))
        for (ipl in write) {
            val bytes = found.first { it.first == ipl }.second
            // Written, read back and swapped in: a failed rename puts the old IPL back (code audit 2, finding 5).
            if (!FileCopy.writeChecked(bytes.inputStream(), space, listOf(BiosSync.DIR, ipl.file)))
                throw java.io.IOException("can't save ${ipl.file}")
            JLog.i(TAG, "${ipl.label} saved as ${BiosSync.DIR}/${ipl.file}")
        }
        return found.map { it.first }.distinct().sortedByDescending { it.rank }
    }

    /**
     * The zip in [channel] by its index: only entries of [IPL_SIZE] (or of unknown size) are unpacked, so a big zip
     * of other BIOS files costs one index read. One the index can't be read from is streamed entry by entry instead.
     */
    private fun takeZip(channel: java.nio.channels.SeekableByteChannel, found: MutableList<Pair<Ipl, ByteArray>>) {
        val zip = try {
            org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(channel).setCharset(Charsets.UTF_8).get()
        } catch (e: Exception) {
            JLog.w(TAG, "zip index unreadable, reading it through: $e")
            channel.position(0)
            val stream = ZipInputStream(java.nio.channels.Channels.newInputStream(channel).buffered(), ZipNames)
            while (true) {
                val e2 = stream.nextEntry ?: break
                if (!e2.isDirectory && !ArchiveReader.skip(e2.name) && (e2.size == IPL_SIZE || e2.size < 0)) take(stream, found)
            }
            return
        }
        zip.use {
            for (entry in it.entries) {
                if (entry.isDirectory || ArchiveReader.skip(entry.name)) continue
                if (entry.size != IPL_SIZE && entry.size >= 0) continue
                if (!it.canReadEntryData(entry)) continue
                it.getInputStream(entry).use { input -> take(input, found) }
            }
        }
    }

    /** Adds [input] to [found] when it is a known IPL. Reads at most [MAX_SIZE]. */
    private fun take(input: InputStream, found: MutableList<Pair<Ipl, ByteArray>>) {
        val head = ByteArray(4)
        var n = 0
        while (n < 4) { val k = input.read(head, n, 4 - n); if (k < 0) break; n += k }
        if (n < 4 || toBigEndian(head) == null) return
        val out = java.io.ByteArrayOutputStream(4 * 1024 * 1024)
        out.write(head)
        val buf = ByteArray(64 * 1024)
        while (true) {
            val k = input.read(buf); if (k < 0) break
            out.write(buf, 0, k)
            if (out.size() > MAX_SIZE) return
        }
        // One copy of each IPL: a folder of BIOS dumps can hold the same one many times, 4 MB each (code audit 3, p3 L1).
        identify(out.toByteArray())?.let { got -> if (found.none { it.first == got.first }) found += got }
    }
}
