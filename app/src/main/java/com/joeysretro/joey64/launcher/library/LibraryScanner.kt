package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.BuildConfig
import java.io.File
import kotlinx.coroutines.Job
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import com.joeysretro.joey64.launcher.storage.withChannel
import com.joeysretro.joey64.JLog
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.storage.RomFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.coroutineContext

/**
 * Brings the library up to date with the picked ROM folders (plan, Phase 1: Scan): lists each
 * folder, reads and hashes only new or changed files ([ScanPlanner]), and records the result in
 * [LibraryDb]. Folders whose permission is gone or whose card is out are skipped and keep their
 * games.
 */
class LibraryScanner(private val context: Context, private val db: LibraryDb) {

    data class Result(
        val folders: Int,
        val foldersSkipped: Int,
        val files: Int,
        val read: Int,
        val notRoms: Int,
        val unchanged: Int,
        val gone: Int,
        /** Files read at once. */
        val threads: Int,
        /** Files that couldn't be opened this time (removed mid-scan, I/O error): tried again next scan. */
        val failed: Int,
        /** Unchanged files whose header alone was read again for a library update (LibrarySchema.V9). */
        val headers: Int = 0,
        val games: Int,
        val listMillis: Long,
        val readMillis: Long,
    )

    /** [onProgress] gets (files read so far, files to read) after each one. Cancellable between files. */
    suspend fun scan(treeUris: List<Uri>, onProgress: (Int, Int) -> Unit = { _, _ -> }): Result = withContext(Dispatchers.IO) {
        val t0 = SystemClock.elapsedRealtime()
        val resolver = context.contentResolver
        val found = ArrayList<FoundRom>()
        val scanned = HashSet<String>()
        var skipped = 0
        val known = db.knownFiles()
        val keepUnder = HashSet<String>()
        val skips = RomFolders.Skips()
        val failedNames = java.util.Collections.synchronizedList(ArrayList<String>())
        for (tree in treeUris) {
            coroutineContext.ensureActive()
            // Permission gone, the folder isn't there (card out) or a folder in it couldn't be listed: skipped, its games kept.
            fun list(): List<com.joeysretro.joey64.launcher.storage.RomFile>? = if (RomFolders.readableNow(context, tree)) {
                try { val keep = HashSet<String>(); RomFolders.scan(resolver, tree, keep, skips).also { keepUnder += keep } } catch (e: Exception) { JLog.w(TAG, "can't list $tree" + "\n" + Log.getStackTraceString(e)); null }
            } else null
            var files = list()
            // A folder that had games and now lists none is read again before they count as gone: the listing of a held,
            // readable folder once came back empty while the picker showed its 6 games (Odin 3 Portal 2026-11-14).
            val hadGames = known.count { it.treeUri == tree.toString() && it.gameId != null }
            for (wait in RELIST_WAITS_MS) {
                if (files == null || !ScanPlanner.relist(files.size, hadGames)) break
                JLog.w(TAG, "$tree listed no ROMs but had $hadGames games: reading it again in $wait ms")
                kotlinx.coroutines.delay(wait)
                files = list()
            }
            if (files == null) { skipped++; continue }
            scanned += tree.toString()
            files.mapTo(found) { FoundRom(it.uri.toString(), tree.toString(), it.name, it.size, it.modified) }
        }
        val plan = ScanPlanner.plan(found, known, scanned, keepUnder)
        val t1 = SystemClock.elapsedRealtime()

        val now = System.currentTimeMillis()
        db.markSeen(plan.unchanged.map { it.uri }, now)
        db.forgetFiles(plan.gone)

        val toRead = plan.toRead
        val read = AtomicInteger(); val notRoms = AtomicInteger(); val failed = AtomicInteger(); val done = AtomicInteger()
        // Several files at a time: each is inflated and hashed whole, one core's work, and the
        // picked-folder reads wait on storage (Thor, 82 zips one at a time: 32 s, six at a time: 8.8 s).
        val threads = readThreads()
        val job = coroutineContext[Job]
        val pool = Executors.newFixedThreadPool(threads)
        try {
            toRead.map { f ->
                pool.submit {
                    if (job?.isActive == false) return@submit   // cancelled: the rest wait for the next scan
                    val info = try {
                        readFile(f)
                    } catch (e: Exception) {   // IOException, SecurityException (grant gone mid-scan)
                        JLog.w(TAG, "can't read ${f.name}" + "\n" + Log.getStackTraceString(e))
                        failed.incrementAndGet()
                        failedNames += f.name
                        onProgress(done.incrementAndGet(), toRead.size)
                        return@submit
                    }
                    synchronized(db) { db.saveRead(f, info, ScanPlanner.titleOf(f.name), now) }
                    if (info == null) notRoms.incrementAndGet() else read.incrementAndGet()
                    onProgress(done.incrementAndGet(), toRead.size)
                }
            }.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
        coroutineContext.ensureActive()
        // Header re-reads (LibrarySchema.V9): 64 bytes each, one at a time; a file that can't be read now keeps its mark.
        var headers = 0
        for (f in plan.headers) {
            coroutineContext.ensureActive()
            val got = try { readHeader(f) } catch (e: Exception) { JLog.w(TAG, "can't read the header of ${f.name}: $e"); continue }
            db.saveHeader(f.uri, plan.gameIds.getValue(f.uri), got?.header)
            headers++
        }
        val t2 = SystemClock.elapsedRealtime()
        Result(
            folders = treeUris.size, foldersSkipped = skipped, files = found.size, read = read.get(), notRoms = notRoms.get(),
            unchanged = plan.unchanged.size, gone = plan.gone.size, threads = threads,
            failed = failed.get(), headers = headers, games = db.gameCount(), listMillis = t1 - t0, readMillis = t2 - t1,
        ).also {
            JLog.i(TAG, "scan: $it")
            // For reports (Joey 2026-11-30: a player's Ocarina of Time never showed and no report could say why).
            if (it.foldersSkipped < it.folders) com.joeysretro.joey64.reports.LibraryRecords.keep(context,
                com.joeysretro.joey64.reports.LibraryRecords.record(it, skips.files, skips.dirs, notRomsTagged(), failedNames.toList()))
        }
    }

    /**
     * The files kept as not N64 ROMs (read once and never again), each tagged with what its first bytes are (`FileKind`,
     * Joey 2026-11-30): a peek of 8 bytes each, at most [com.joeysretro.joey64.reports.LibraryRecords.MAX_NAMES] files.
     * Logged one a line, so Share logs says it too.
     */
    private fun notRomsTagged(): List<String> =
        db.notRomFiles(com.joeysretro.joey64.reports.LibraryRecords.MAX_NAMES).map { f ->
            val kind = try {
                context.contentResolver.openInputStream(f.uri.toUri())?.use { s ->
                    val b = ByteArray(FileKind.PEEK)
                    var n = 0
                    while (n < b.size) { val r = s.read(b, n, b.size - n); if (r <= 0) break; n += r }
                    FileKind.of(b, n)
                }
            } catch (e: Exception) { null }
            FileKind.tagged(f.name, kind, f.size).also { JLog.i(TAG, "scan: not an N64 ROM: $it") }
        }

    /** [READ_THREADS]; debug builds: the number in `files/dev_read_threads` when there is one (for measuring). */
    private fun readThreads(): Int {
        if (BuildConfig.DEBUG) {
            val n = try { File(context.filesDir, "dev_read_threads").readText().trim().toInt() } catch (e: Exception) { 0 }
            if (n in 1..16) return n
        }
        return READ_THREADS
    }

    /** Only the header of [f] (a 64DD disk: none). Null = no ROM in it any more. Throws when the file can't be opened. */
    private fun readHeader(f: FoundRom): ArchiveReader.HeaderRead? {
        if (ArchiveReader.is7z(f.name)) return context.contentResolver.withChannel(f.uri.toUri()) { ArchiveReader.headerIn7z(it) }
        val input = context.contentResolver.openInputStream(f.uri.toUri()) ?: throw IOException("no stream")
        val seven = input.buffered(64 * 1024).use { s ->
            when (ArchiveReader.kindOf(f.name, s)) {
                ArchiveReader.Kind.ZIP -> return ArchiveReader.headerInZip(s)
                ArchiveReader.Kind.SEVEN_Z -> true   // a 7z under a ROM's name: read through a channel below
                ArchiveReader.Kind.PLAIN -> return ArchiveReader.headerOf(f.name, s)
            }
        }
        return if (seven) context.contentResolver.withChannel(f.uri.toUri()) { ArchiveReader.headerIn7z(it) } else null
    }

    /** Null = not an N64 ROM (recorded so it isn't read again). Throws when the file can't be opened. */
    private fun readFile(f: FoundRom): RomInfo? {
        if (ArchiveReader.is7z(f.name)) return context.contentResolver.withChannel(f.uri.toUri()) { ArchiveReader.read7z(it)?.info }
        val input = context.contentResolver.openInputStream(f.uri.toUri()) ?: throw IOException("no stream")
        val seven = input.buffered(256 * 1024).use { s ->
            when (ArchiveReader.kindOf(f.name, s)) {
                ArchiveReader.Kind.ZIP -> return ArchiveReader.readZip(s)?.info
                ArchiveReader.Kind.SEVEN_Z -> true   // a 7z under a ROM's name: read through a channel below
                ArchiveReader.Kind.PLAIN -> return RomReader.read(f.name, s)
            }
        }
        return if (seven) context.contentResolver.withChannel(f.uri.toUri()) { ArchiveReader.read7z(it)?.info } else null
    }

    private companion object {
        const val TAG = "Joey64Library"
        /** Files read at once on a first read. Thor, 82 zips: 1 = 32.0 s, 2 = 18.5, 4 = 11.2, 6 = 8.8, 8 = 8.6. */
        const val READ_THREADS = 6
        /** A folder that had games and lists none is read again after these waits (see scan). */
        val RELIST_WAITS_MS = longArrayOf(1000, 3000)
    }
}
