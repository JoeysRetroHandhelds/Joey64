package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.RomFolderRules
import com.joeysretro.joey64.BuildConfig
import java.io.File
import kotlinx.coroutines.Job
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import com.joeysretro.joey64.launcher.storage.withChannel
import com.joeysretro.joey64.launcher.storage.openChannel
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
        /**
         * Files that couldn't be opened this time (removed mid-scan, I/O error): tried again next scan. A zip neither
         * reader can read counts here once, then is kept as not a ROM until it changes (0.2.13 audit M6).
         */
        val failed: Int,
        /** Unchanged files whose header alone was read again for a library update (LibrarySchema.V9). */
        val headers: Int = 0,
        /** Games told from pieces of the file or the zip's directory, as the storage is slow ([RomPrints]). */
        val quick: Int = 0,
        val games: Int,
        val listMillis: Long,
        val readMillis: Long,
    )

    /**
     * [onProgress] gets (files read so far, files to read) as reading starts and after each one. Cancellable between files. [everything]: the player
     * asked, so files that failed before are tried again too ([UnreadFiles]).
     */
    suspend fun scan(treeUris: List<Uri>, everything: Boolean = false, onTally: (ReadTally) -> Unit = {}, onProgress: (Int, Int) -> Unit = { _, _ -> }): Result = withContext(Dispatchers.IO) {
        val t0 = SystemClock.uptimeMillis()
        val resolver = context.contentResolver
        val found = ArrayList<FoundRom>()
        // ROM patches, looked at once the ROMs are known, and the folder each file is in
        val patches = ArrayList<FoundRom>()
        val folderOf = HashMap<String, String>()
        val scanned = HashSet<String>()
        var skipped = 0
        val known = db.knownFiles()
        val knownGames by lazy { known.asSequence().filter { it.gameId != null }.map { it.uri }.toHashSet() }
        val keepUnder = HashSet<String>()
        val skips = RomFolders.Skips()
        val failedNames = java.util.Collections.synchronizedList(ArrayList<String>())
        val again = java.util.Collections.synchronizedList(ArrayList<FoundRom>())
        val scanPrefs = context.getSharedPreferences(SCAN_PREFS, android.content.Context.MODE_PRIVATE)
        val build = com.joeysretro.joey64.BuildConfig.VERSION_CODE
        val unread = UnreadFiles(if (scanPrefs.getInt(UNREAD_BUILD_KEY, 0) == build) scanPrefs.getStringSet(UNREAD_KEY, null).orEmpty() else emptySet())
        for (tree in treeUris) {
            coroutineContext.ensureActive()
            // Permission gone, the folder isn't there (card out) or a folder in it couldn't be listed: skipped, its games kept.
            // Each listing notes its left-out files apart; only the one used counts (0.2.11 audit low: a folder listed
            // again counted them twice).
            var listSkips = RomFolders.Skips()
            val listPatches = ArrayList<com.joeysretro.joey64.launcher.storage.RomFile>()
            fun list(): List<com.joeysretro.joey64.launcher.storage.RomFile>? = if (RomFolders.readableNow(context, tree)) {
                listSkips = RomFolders.Skips(); listPatches.clear()
                try { val keep = HashSet<String>(); RomFolders.scan(resolver, tree, keep, listSkips, listPatches).also { keepUnder += keep } } catch (e: Exception) { JLog.w(TAG, "can't list $tree" + "\n" + Log.getStackTraceString(e)); null }
            } else null
            var files = list()
            coroutineContext.ensureActive()
            // A folder that had games and now lists none is read again before they count as gone: the listing of a held,
            // readable folder once came back empty while the picker showed its 6 games (Odin 3 Portal 2026-11-14).
            val hadGames = known.count { it.treeUri == tree.toString() && it.gameId != null }
            for (wait in RELIST_WAITS_MS) {
                if (files == null || hadGames == 0) break
                val listed = if (files.any { RomFolderRules.countsForListing(it.name) { it.uri.toString() in knownGames } }) 1 else 0
                if (!ScanPlanner.relist(listed, hadGames)) break
                JLog.w(TAG, "$tree listed no ROMs but had $hadGames games: reading it again in $wait ms")
                kotlinx.coroutines.delay(wait)
                files = list()
                coroutineContext.ensureActive()
            }
            if (files == null) { skipped++; unread.away(tree.toString()); continue }
            skips.files += listSkips.files
            skips.dirs += listSkips.dirs
            // With opaque document IDs we cannot tell which missing rows belong to the
            // unreadable subtree. Only prune after a complete walk. Still process found rows.
            listSkips.includeCompleteTree(scanned, tree.toString())
            files.mapTo(found) { FoundRom(it.uri.toString(), tree.toString(), it.name, it.size, it.modified) }
            listPatches.mapTo(patches) { FoundRom(it.uri.toString(), tree.toString(), it.name, it.size, it.modified) }
            for (f in files + listPatches) folderOf[f.uri.toString()] = tree.toString() + "/" + f.path.dropLast(1).joinToString("/")
        }
        // Once after the 2026-12-16 ZIP name fix: zips an older scan kept as not ROMs get another read (ZIP_REREAD_KEY).
        val rereadZips = !scanPrefs.getBoolean(ZIP_REREAD_KEY, false)
        val patchUris = patches.mapTo(HashSet()) { it.uri }
        val plan = ScanPlanner.plan(found, known.filter { it.uri !in patchUris }, scanned, keepUnder, rereadZips)
        if (rereadZips) JLog.i(TAG, "looking again at the ${plan.recheck.size} zips kept as not ROMs (once, after the zip fix)")
        // Uptime, less any time a game was in front: read time was elapsed time, so a scan left behind a game or a
        // sleeping device reported the whole span (daily reports 2026-12-11: 25-31 minutes on a player's Duo)
        val t1 = SystemClock.uptimeMillis()
        val played1 = GameInFront.millis()

        val now = System.currentTimeMillis()
        coroutineContext.ensureActive()
        db.markSeen(plan.unchanged.map { it.uri }, now)
        db.forgetFiles(plan.gone)

        // The zips kept as not ROMs come after the rest: each is read whole only when its directory says java.util.zip
        // may have missed its ROM (ArchiveReader.javaZipMayHaveMissed, 0.2.13 audit M7)
        unread.keepFound(found.mapTo(HashSet()) { it.uri }, scanned)
        val first = if (everything) plan.toRead + plan.unchanged.filter(unread::failedBefore) else plan.toRead.filterNot(unread::settled)
        if (first.size < plan.toRead.size) JLog.i(TAG, "${plan.toRead.size - first.size} file(s) that couldn't be read before left as they are")
        val toRead = if (everything) first + plan.recheck.filterNot(unread::failedBefore) else first + plan.recheck
        val firstRecheck = first.size
        val rechecked = AtomicInteger()
        val read = AtomicInteger(); val notRoms = AtomicInteger(); val failed = AtomicInteger(); val done = AtomicInteger()
        // Several files at a time: each is inflated and hashed whole, one core's work, and the
        // picked-folder reads wait on storage (Thor, 82 zips one at a time: 32 s, six at a time: 8.8 s).
        val threads = readThreads()
        val meter = meter(played1)
        val quick = AtomicInteger()
        // On slow storage: files whose whole read was given up (their pieces are looked at next), and files that aren't
        // known from their pieces (read whole after the rest)
        val givenUp = java.util.Collections.synchronizedList(ArrayList<FoundRom>())
        val unknown = java.util.Collections.synchronizedList(ArrayList<FoundRom>())
        val sevenZ = found.count { ArchiveReader.is7z(it.name) }
        // For reports (2026-12-07): a scan still reading after 2 minutes keeps a "running" record every minute, and
        // one that fails a "failed" record, so a scan that never ends shows in the reports (Retroid Pocket 2S).
        val reporting = com.joeysretro.joey64.reports.ReportPrefs.on(context)
        val job = coroutineContext[Job]
        val window = ScanWindow(t1) { job?.isActive != false }
        fun scanRecord(outcome: String, error: String? = null) = com.joeysretro.joey64.reports.LibraryRecords.partial(
            treeUris.size, skipped, found.size, db.gameCount(), notRoms.get(), failed.get(),
            com.joeysretro.joey64.reports.LibraryRecords.ScanTime(outcome, read.get(), done.get(), toRead.size,
                SystemClock.uptimeMillis() - t1 - (GameInFront.millis() - played1), sevenZ, error))
        // From the start, not from the first file's end: one big file on a slow card was read with nothing said (2026-12-31).
        val tally = ReadTally(toRead.associate { it.uri to it.size })
        if (toRead.isNotEmpty()) { onTally(tally); onProgress(0, toRead.size) }
        fun step(n: Int) {
            if (job?.isActive == false) return
            onProgress(n, toRead.size)
            if (!reporting) return
            window.progress(SystemClock.uptimeMillis()) {
                com.joeysretro.joey64.reports.LibraryRecords.keep(context, scanRecord("running"))
            }
        }
        fun step(f: FoundRom) { tally.finished(f.uri); step(done.incrementAndGet()) }
        JLog.i(TAG, "reading $threads files at a time, 7z ${NativeSevenZ.permits} at a time natively, ${SevenZGate.permits} through Java (heap ${Runtime.getRuntime().maxMemory() shr 20} MB)")
        // Below the game's threads, and each read waits while a game is in front (the scan runs in the launcher's
        // view model, which a game start doesn't stop)
        val pool = Executors.newFixedThreadPool(threads) { r ->
            Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "joey64-scan")
        }
        /** [whole]: the second round, for files that can only be told by reading all of them. */
        fun submit(files: List<FoundRom>, whole: Boolean = false) = files.mapIndexed { i, f ->
            pool.submit {
                GameInFront.waitWhilePlaying { job?.isActive != false }
                if (job?.isActive == false) return@submit   // cancelled: the rest wait for the next scan
                if (!whole && i >= firstRecheck) {
                    if (!mayHaveMissed(f)) { step(f); return@submit }
                    rechecked.incrementAndGet()
                }
                meter.begin()
                val info = try {
                    if (!whole && meter.slow) {
                        val told = readQuick(f, meter)
                        if (told == null) { unknown += f; return@submit }
                        synchronized(db) { db.saveRead(f, told.info, ScanPlanner.titleOf(f.name), now, unchecked = if (told.fromZip) LibraryDb.Unchecked.Play else LibraryDb.Unchecked.Later) }
                        unread.read(f)
                        quick.incrementAndGet(); read.incrementAndGet()
                        step(f)
                        return@submit
                    }
                    readFile(f, meter, giveUp = !whole, tally = tally)
                } catch (e: ReadMeter.SlowRead) {
                    givenUp += f
                    return@submit
                } catch (e: Exception) {   // IOException, SecurityException (grant gone mid-scan)
                    JLog.w(TAG, "can't read ${f.name}" + "\n" + Log.getStackTraceString(e))
                    // Read again once, alone, after the rest (below)
                    if (ScanPlanner.readAgain(e)) { again += f; return@submit }
                    failed.incrementAndGet()
                    // Why, first (FileKind's tag style: a cut-off long name keeps it), for the report's record
                    failedNames += if (e is ArchiveReader.ZipUnreadable) "[zip: ${e.kind}] ${f.name}" else f.name
                    // A zip neither reader can read is kept as not a ROM under its size and date, so the next scans
                    // don't read it whole and count it failed again; a changed file is read again (0.2.13 audit M6).
                    // Other errors (a card pulled, a grant gone) leave it to be tried again.
                    if (e is ArchiveReader.ZipUnreadable) { synchronized(db) { db.saveRead(f, null, ScanPlanner.titleOf(f.name), now) }; unread.failed(f, always = true) }
                    step(f)
                    return@submit
                }
                synchronized(db) { db.saveRead(f, info, ScanPlanner.titleOf(f.name), now) }
                unread.read(f)
                if (info != null) read.incrementAndGet()
                else if (!RomFolderRules.sharedExtension(f.name)) notRoms.incrementAndGet()
                step(f)
            }
        }
        fun finish(workers: List<java.util.concurrent.Future<*>>) = workers.forEach { worker ->
            if (!reporting) worker.get()
            else window.await(worker, { SystemClock.uptimeMillis() }, { job?.isActive != false }) {
                if (com.joeysretro.joey64.reports.ReportPrefs.on(context))
                    com.joeysretro.joey64.reports.LibraryRecords.keep(context, scanRecord("running"))
            }
        }
        try {
            finish(submit(toRead))
            // The storage was found slow while these were being read whole: the meter says so from the start now
            if (givenUp.isNotEmpty()) finish(submit(ArrayList(givenUp)))
            if (meter.slow) JLog.i(TAG, "slow storage (${meter.label()}): ${quick.get()} games told from pieces of their files, ${unknown.size} files to read whole")
            if (unknown.isNotEmpty()) finish(submit(unknown.sortedBy { it.name }, whole = true))
            // Files whose read failed get one more, one at a time, after a short wait (2026-12-10, reports 1414, 768,
            // 1253, 1773: 3 to 47 plain .z64 files failed and the next scan read them all, so the errors don't last).
            if (again.isNotEmpty()) {
                JLog.i(TAG, "${again.size} file(s) couldn't be read: reading them again, one at a time")
                kotlinx.coroutines.delay(RETRY_WAIT_MS)
                var ok = 0
                for (f in again.sortedBy { it.name }) {
                    coroutineContext.ensureActive()
                    val info = try {
                        readFile(f, meter, tally = tally)
                    } catch (e: Exception) {
                        coroutineContext.ensureActive()
                        JLog.w(TAG, "can't read ${f.name} again" + "\n" + Log.getStackTraceString(e))
                        failed.incrementAndGet()
                        failedNames += if (e is ArchiveReader.ZipUnreadable) "[zip: ${e.kind}] ${f.name}"
                            else com.joeysretro.joey64.reports.LibraryRecords.readFailTag(e) + f.name
                        if (e is ArchiveReader.ZipUnreadable) { synchronized(db) { db.saveRead(f, null, ScanPlanner.titleOf(f.name), now) }; unread.failed(f, always = true) }
                        // Not when its folder went away while reading: that says nothing about the file.
                        else if (RomFolders.readableNow(context, android.net.Uri.parse(f.treeUri))) unread.failed(f) else unread.away(f.treeUri)
                        step(f)
                        continue
                    }
                    coroutineContext.ensureActive()
                    ok++
                    synchronized(db) { db.saveRead(f, info, ScanPlanner.titleOf(f.name), now) }
                    unread.read(f)
                    if (info != null) read.incrementAndGet()
                    else if (!RomFolderRules.sharedExtension(f.name)) notRoms.incrementAndGet()
                    step(f)
                }
                JLog.i(TAG, "read again: $ok of ${again.size}")
            }
            // On the pool, so below the game's threads like the other reads; one at a time
            if (patches.isNotEmpty()) pool.submit { scanPatches(patches, found, folderOf, known, now, job, skips) }.get()
        } catch (e: Throwable) {
            window.close()
            if (e !is kotlinx.coroutines.CancellationException && reporting) {
                val why = com.joeysretro.joey64.reports.LibraryRecords.errorText(e)
                try { com.joeysretro.joey64.reports.LibraryRecords.keep(context, scanRecord("failed", why)) } catch (k: Exception) { JLog.w(TAG, "reports: $k") }
            }
            throw e
        } finally {
            scanPrefs.edit().putInt(UNREAD_BUILD_KEY, build).putStringSet(UNREAD_KEY, unread.save()).apply()
            window.close()
            pool.shutdown()
        }
        coroutineContext.ensureActive()
        // Done once every folder was there, or after 3 tries: a folder that stays unreachable (SD card out, grant gone)
        // made every later scan read every not-ROM zip in full again (code review 2026-12-05 of 7d6a4cef).
        if (rereadZips) {
            JLog.i(TAG, "zips kept as not ROMs: ${rechecked.get()} of ${plan.recheck.size} read again")
            val tries = scanPrefs.getInt(ZIP_REREAD_TRIES_KEY, 0) + 1
            if (skipped == 0 || tries >= 3) {
                scanPrefs.edit().putBoolean(ZIP_REREAD_KEY, true).remove(ZIP_REREAD_TRIES_KEY).apply()
                if (skipped > 0) JLog.i(TAG, "zips read again ($tries scans); $skipped unreachable folder(s) keep their old reads")
            } else scanPrefs.edit().putInt(ZIP_REREAD_TRIES_KEY, tries).apply()
        }
        // Header re-reads (LibrarySchema.V9): 64 bytes each, one at a time; a file that can't be read now keeps its mark.
        var headers = 0
        for (f in plan.headers) {
            coroutineContext.ensureActive()
            val got = try { readHeader(f) } catch (e: Exception) { JLog.w(TAG, "can't read the header of ${f.name}: $e"); continue }
            db.saveHeader(f.uri, plan.gameIds.getValue(f.uri), got?.header)
            headers++
        }
        // 64DD IPL dumps in the ROM folders (2026-12-09, reports 316 and 356): counted as BIOS files, not as not-ROMs,
        // and given to the 64DD BIOS import; they stay out of the games as before.
        val bios = biosDumps()
        offerBios(bios)
        val t2 = SystemClock.uptimeMillis()
        Result(
            folders = treeUris.size, foldersSkipped = skipped, files = found.size, read = read.get(), notRoms = notRoms.get(),
            unchanged = plan.unchanged.size, gone = plan.gone.size, threads = threads,
            failed = failed.get(), headers = headers, quick = quick.get(), games = db.gameCount(), listMillis = t1 - t0, readMillis = t2 - t1 - (GameInFront.millis() - played1),
        ).also {
            JLog.i(TAG, "scan: $it")
            // For reports (2026-11-30: a player's Ocarina of Time never showed and no report could say why). With
            // Send reports off nothing is kept, so the not-ROM files aren't opened for it either (0.2.11 audit low).
            if (it.foldersSkipped < it.folders && com.joeysretro.joey64.reports.ReportPrefs.on(context))
                com.joeysretro.joey64.reports.LibraryRecords.keep(context,
                com.joeysretro.joey64.reports.LibraryRecords.record(it, skips.files, skips.dirs, notRomsTagged(), failedNames.toList(),
                    bios = bios.size,
                    // Only a scan that read files: a quiet one's time changes every scan, and the record would be sent again every day
                    time = if (toRead.isEmpty()) null else com.joeysretro.joey64.reports.LibraryRecords.ScanTime("done", it.read, toRead.size, toRead.size, it.readMillis, sevenZ)))
        }
    }

    /**
     * The library's patches: a new or changed one is tried on the ROMs it could be for and becomes a game of its own; one
     * whose ROM left is looked at again and leaves too when no other fits. One without a ROM isn't kept: it counts as a
     * skipped file, and is looked at again once the ROMs are others.
     */
    private fun scanPatches(patches: List<FoundRom>, found: List<FoundRom>, folderOf: Map<String, String>, known: List<KnownFile>,
                            now: Long, job: Job?, skips: RomFolders.Skips) {
        val store = com.joeysretro.joey64.patch.RomPatches(context)
        val crcs = db.crcOfFiles()
        val roms = found.filter { it.uri in crcs && !RomReader.isDiskName(it.name) }
            .map { com.joeysretro.joey64.patch.PatchBases.Rom(it.uri, folderOf[it.uri].orEmpty(), it.name, crcs[it.uri]) }
        val library = roms.sortedBy { it.uri }.hashCode()
        val byUri = roms.associateBy { it.uri }
        val games = known.filter { it.gameId != null }.mapTo(HashSet()) { it.uri }
        // What each patch goes by, against every file of the library, those of a folder that isn't there now too
        val files = db.namesOfFiles()
        val here = patches.associateBy { it.uri }
        val others = files.filterKeys { it !in here }.values.map { (name, md5) -> com.joeysretro.joey64.patch.PatchNames.Other(name, md5) }
        val named = HashMap<String, com.joeysretro.joey64.patch.PatchNames.Patch>()
        for (p in patches) files[p.uri]?.let { (name, md5) ->
            named[p.uri] = com.joeysretro.joey64.patch.PatchNames.Patch(p.uri, p.name, byUri[store.known(p.uri)?.base]?.name.orEmpty(), md5, name) }
        /** One saved under the name of another game gets its own; the save that is there stays with the other. */
        fun settle() {
            for ((uri, name) in com.joeysretro.joey64.patch.PatchNames.of(named.values, others)) {
                val old = named.getValue(uri)
                if (old.was == name) continue
                db.renameFile(uri, name)
                store.known(uri)?.let { store.keep(uri, it.copy(name = name)) }
                named[uri] = old.copy(was = name)
                JLog.i(TAG, "patch ${old.file}: was ${old.was}, goes by $name now")
            }
        }
        settle()
        store.keepOnly(patches.mapTo(HashSet()) { it.uri })
        for (p in patches) {
            GameInFront.waitWhilePlaying { job?.isActive != false }
            if (job?.isActive == false) return
            val last = store.known(p.uri)
            val was = last?.takeIf { it.size == p.size && it.modified == p.modified }
            // Its ROM's file may hold another game by now
            if (was?.base != null && was.holds(byUri[was.base]) && p.uri in games) { db.markSeen(listOf(p.uri), now); continue }
            if (was != null && was.base == null && was.library == library) { skips.files += p.name; continue }
            val made = try { store.find(p, folderOf[p.uri].orEmpty(), roms) }
                catch (e: Exception) { JLog.w(TAG, "patch ${p.name}: can't be tried now: $e"); skips.files += p.name; continue }
            var name = named[p.uri]?.was ?: last?.name
            if (made == null) { db.forgetFiles(listOf(p.uri)); named -= p.uri; skips.files += p.name }
            else {
                named[p.uri] = com.joeysretro.joey64.patch.PatchNames.Patch(p.uri, p.name, made.base.name, made.info.md5, name)
                name = com.joeysretro.joey64.patch.PatchNames.of(named.values, others).getValue(p.uri)
                named[p.uri] = named.getValue(p.uri).copy(was = name)
                db.saveRead(p.copy(name = name), made.info, ScanPlanner.titleOf(name), now)
                JLog.i(TAG, "patch ${p.name}: for ${made.base.name}, MD5 ${made.info.md5}")
            }
            store.keep(p.uri, com.joeysretro.joey64.patch.RomPatches.Known(p.size, p.modified, library, made?.base?.uri, made?.base?.crc32, name))
        }
        settle()
    }

    /**
     * The files kept as not N64 ROMs (read once and never again), each tagged with what its first bytes are (`FileKind`,
     * 2026-11-30): a peek of 8 bytes each, at most [com.joeysretro.joey64.reports.LibraryRecords.MAX_NAMES] files.
     * Logged one a line, so Share logs says it too.
     */
    private fun notRomsTagged(): List<String> =
        db.notRomFiles(com.joeysretro.joey64.reports.LibraryRecords.MAX_NAMES).map { f ->
            val kind = try {
                context.contentResolver.openInputStream(f.uri.toUri())?.use { s ->
                    val b = ByteArray(FileKind.PEEK)
                    var n = 0
                    while (n < b.size) { val r = s.read(b, n, b.size - n); if (r <= 0) break; n += r }
                    FileKind.of(b, n, f.size)
                }
            } catch (e: Exception) { null }
            FileKind.tagged(f.name, kind, f.size).also { JLog.i(TAG, "scan: not an N64 ROM: $it") }
        }

    /**
     * The not-ROM files that are 64DD IPL dumps: 4 MiB, starting like an IPL in any byte order. A 4-byte peek of each
     * 4 MiB not-ROM file (the IPL's size), every scan, so the count follows the folders.
     */
    private fun biosDumps(): List<LibraryDb.FileRow> =
        db.notRomFilesOfSize(com.joeysretro.joey64.launcher.storage.BiosImport.IPL_SIZE).filter { f ->
            try {
                context.contentResolver.openInputStream(f.uri.toUri())?.use { s ->
                    val b = ByteArray(4)
                    var n = 0
                    while (n < b.size) { val r = s.read(b, n, b.size - n); if (r <= 0) break; n += r }
                    n == b.size && com.joeysretro.joey64.launcher.storage.BiosImport.isIplStart(b)
                } ?: false
            } catch (e: Exception) { false }
        }

    /**
     * [dumps] not offered before (by file, size and date) go to the 64DD BIOS import, which saves an IPL it knows in
     * bios/ unless the one there is as good ([com.joeysretro.joey64.launcher.storage.BiosImport.toWrite]); nothing is
     * read once bios/ has the best of each. A failed save is tried again at the next scan.
     */
    private fun offerBios(dumps: List<LibraryDb.FileRow>) {
        if (dumps.isEmpty()) return
        val bios = com.joeysretro.joey64.launcher.storage.BiosImport
        val prefs = context.getSharedPreferences(SCAN_PREFS, android.content.Context.MODE_PRIVATE)
        val offered = prefs.getStringSet(BIOS_OFFERED_KEY, emptySet()) ?: emptySet()
        val byKey = dumps.associateBy { "${it.uri}|${it.size}|${it.modified}" }
        val new = byKey.filterKeys { it !in offered }.values
        if (new.isEmpty()) return
        try {
            if (bios.complete(bios.installed(context))) JLog.i(TAG, "scan: ${new.size} 64DD IPL dump(s) in the ROM folders; bios/ already has the best of each")
            else {
                val got = bios.importFromLibrary(context, new.map { com.joeysretro.joey64.launcher.storage.BiosImport.Candidate(it.uri.toUri(), it.name, it.size) })
                JLog.i(TAG, "scan: ${new.size} 64DD IPL dump(s) in the ROM folders, known: " + got.joinToString { it.label }.ifEmpty { "none" })
            }
            prefs.edit().putStringSet(BIOS_OFFERED_KEY, HashSet(byKey.keys)).apply()
        } catch (e: Exception) {
            JLog.w(TAG, "scan: can't take the 64DD BIOS from the ROM folders: $e")
        }
    }

    /** Debug builds: the KB a second in `files/dev_read_kbs` the reads are held to, to measure a slow card; else no limit (0). */
    private fun devReadLimit(): Long =
        if (!BuildConfig.DEBUG) 0 else try { File(context.filesDir, "dev_read_kbs").readText().trim().toLong() * 1024 } catch (e: Exception) { 0 }

    /** [READ_THREADS]; debug builds: the number in `files/dev_read_threads` when there is one (for measuring). */
    private fun readThreads(): Int {
        if (BuildConfig.DEBUG) {
            val n = try { File(context.filesDir, "dev_read_threads").readText().trim().toInt() } catch (e: Exception) { 0 }
            if (n in 1..16) return n
        }
        return READ_THREADS
    }

    /**
     * The 7z [f] read by the native reader ([NativeSevenZ], each entry offered to [take]); one it can't read goes
     * through Commons Compress ([java]) under [SevenZGate], as every 7z did before 2026-12-07.
     */
    private fun <T : Any> sevenZ(f: FoundRom, take: (String, java.io.InputStream) -> T?, tally: ReadTally? = null, java: (java.nio.channels.SeekableByteChannel) -> T?): T? {
        when (val o = NativeSevenZ.read(context.contentResolver, f.uri.toUri(), tally?.let { t -> { soFar -> t.reading(f.uri, soFar) } }, take)) {
            is NativeSevenZ.Outcome.Read -> return o.value
            is NativeSevenZ.Outcome.Unavailable -> JLog.w(TAG, "${f.name}: the native 7z reader can't read it (${o.why}), using Commons Compress")
        }
        return SevenZGate.run(f.name) { context.contentResolver.withChannel(f.uri.toUri()) { java(it) } }
    }

    /** Only the header of [f] (a 64DD disk: none). Null = no ROM in it any more. Throws when the file can't be opened. */
    private fun readHeader(f: FoundRom): ArchiveReader.HeaderRead? {
        if (ArchiveReader.is7z(f.name)) return sevenZ(f, ArchiveReader::headerOf) { ArchiveReader.headerIn7z(it) }
        val input = context.contentResolver.openInputStream(f.uri.toUri()) ?: throw IOException("no stream")
        val seven = input.buffered(64 * 1024).use { s ->
            when (ArchiveReader.kindOf(f.name, s)) {
                ArchiveReader.Kind.ZIP -> return zipOrCompat(f, { ArchiveReader.headerInZip(s) }, ArchiveReader::headerInZipCompat)
                ArchiveReader.Kind.SEVEN_Z -> true   // a 7z under a ROM's name: read through a channel below
                ArchiveReader.Kind.PLAIN -> return ArchiveReader.headerOf(f.name, s)
            }
        }
        return if (seven) sevenZ(f, ArchiveReader::headerOf) { ArchiveReader.headerIn7z(it) } else null
    }

    /**
     * [first] (java.util.zip on the open stream); a zip it can't read is opened again for [again] (Commons Compress,
     * Deflate64 and the like). When that fails too, [ArchiveReader.ZipUnreadable] goes up: the scan counts the file as
     * failed (with the reason, for the report) and keeps it as not a ROM until its size or date changes (0.2.13 audit
     * M6; on 2026-12-05 it was read whole again at every scan).
     */
    private fun <T> zipOrCompat(f: FoundRom, first: () -> T,
                                again: (() -> java.nio.channels.SeekableByteChannel?, () -> java.io.InputStream?) -> T): T = try {
        first()
    } catch (e: ArchiveReader.ZipUnreadable) {
        JLog.w(TAG, "${f.name}: java.util.zip can't read it (${e.reason}), trying Commons Compress")
        val uri = f.uri.toUri()
        // Through the file's descriptor (Commons' ZipFile, nothing held in memory), else a stream (0.2.13 audit S1)
        again({ context.contentResolver.openChannel(uri) }, { context.contentResolver.openInputStream(uri) })
            .also { JLog.i(TAG, "${f.name}: read by Commons Compress") }
    }

    /** [ArchiveReader.javaZipMayHaveMissed] for [f]; true when it can't be told (the zip is then read whole). */
    private fun mayHaveMissed(f: FoundRom): Boolean = try {
        context.contentResolver.openChannel(f.uri.toUri())?.let { ArchiveReader.javaZipMayHaveMissed(it) } ?: true
    } catch (e: Exception) {   // IOException, SecurityException
        true
    }

    /** Read time in milliseconds: uptime, less what a game was in front for since [played] (see [scan]). */
    private fun meter(played: Long) = ReadMeter(devReadLimit()) { SystemClock.uptimeMillis() - (GameInFront.millis() - played) }

    /** A game told without reading its whole file. [fromZip]: by the CRC-32 its directory gives; only a damaged zip isn't that ROM. */
    private class Told(val info: RomInfo, val fromZip: Boolean)

    /** [f] when it is a known ROM ([RomPrints]), from a small part of it; null when it has to be read whole. */
    private fun readQuick(f: FoundRom, meter: ReadMeter): Told? {
        val prints = prints ?: return null
        if (ArchiveReader.is7z(f.name) || RomFolderRules.sharedExtension(f.name) || RomReader.isDiskName(f.name)) return null
        return try {
            context.contentResolver.openChannel(f.uri.toUri())?.use { ch ->
                if (ArchiveReader.isZip(f.name)) prints.zip(ch)?.let { Told(it, fromZip = true) }
                else prints.plain(ch)?.let { meter.add(RomPrints.BLOCKS * RomPrints.BLOCK.toLong()); Told(it, fromZip = false) }
            }
        } catch (e: Exception) {   // a provider whose files can't seek, a card pulled: the whole read says what it is
            JLog.w(TAG, "${f.name}: can't look at pieces of it: $e")
            null
        }
    }

    private val prints: RomPrints? by lazy {
        try { context.assets.open("romprints.bin").use(RomPrints::read) } catch (e: Exception) { JLog.e(TAG, "can't read romprints.bin: $e"); null }
    }

    /**
     * Reads the files whose game was told from pieces of them whole, one at a time and never while a game is in front,
     * and gives a file that turns out to be another ROM its own game (a changed copy with the same pieces). A file that
     * can't be read now is tried again after the next scan. While a game is in front or [starting] says one is being
     * started, a read stops where it is and the file is read from its start again after the game. Returns how many
     * games changed. Cancellable between files.
     */
    suspend fun checkQuick(starting: () -> Boolean = { false }): Int = withContext(Dispatchers.IO) {
        val files = db.uncheckedFiles()
        if (files.isEmpty()) return@withContext 0
        val t0 = SystemClock.uptimeMillis()
        val meter = meter(GameInFront.millis())
        var changed = 0; var same = 0; var stopped = 0
        val job = coroutineContext[Job]
        val busy = { GameInFront.playing || starting() || checkingForPlay || job?.isActive == false }
        for ((f, md5) in files) {
            var info: RomInfo?
            while (true) {
                while (busy()) { coroutineContext.ensureActive(); Thread.sleep(500) }
                meter.begin()
                try { info = readFile(f, meter, stop = busy) }
                catch (e: ReadMeter.Stopped) { stopped++; JLog.i(TAG, "${f.name}: a game starts, checked after it"); continue }
                catch (e: Exception) { JLog.w(TAG, "can't check ${f.name}: $e"); info = null; break }
                when (settle(f, md5, info)) { true -> changed++; false -> same++; null -> {} }
                break
            }
        }
        JLog.i(TAG, "checked: $same of ${files.size} files are the games they were told to be, $changed another, ${meter.label()}, ${SystemClock.uptimeMillis() - t0} ms" +
            if (stopped > 0) ", stopped $stopped times for a game" else "")
        changed
    }

    /**
     * Before a play of the file [uri]: one told from pieces of it is read whole first, so a changed copy (or a damaged
     * zip) never plays as the ROM it looks like (its MD5 decides per-game fixes, widescreen and the reports). The start then finds the file
     * in the system's cache. True when it has another game now.
     */
    fun checkBeforePlay(uri: String, read: com.joeysretro.joey64.GameRead? = null): Boolean {
        val (f, md5) = synchronized(db) { db.uncheckedFiles(uri) }.firstOrNull() ?: return false
        val t0 = SystemClock.uptimeMillis()
        checkingForPlay = true
        val info = try { read?.begin(f.size, timed = true); readFile(f, ReadMeter(devReadLimit()) { SystemClock.uptimeMillis() }.also { it.begin() }, read = read) }
            catch (e: com.joeysretro.joey64.GameRead.Cancelled) { throw e }
            catch (e: Exception) { JLog.w(TAG, "can't check ${f.name} before it plays: $e"); return false }   // the start says what's wrong
            finally { checkingForPlay = false }
        return (settle(f, md5, info) == true).also { JLog.i(TAG, "${f.name}: checked before its first play in ${SystemClock.uptimeMillis() - t0} ms") }
    }

    /** The game of the file [uri] was told without reading the file whole. */
    fun unchecked(uri: String): Boolean = synchronized(db) { db.uncheckedFiles(uri) }.isNotEmpty()

    /** [checkBeforePlay] for an archive its start unpacked: [info] is the ROM it held. True when it has another game now. */
    fun checkedAs(uri: String, info: RomInfo?): Boolean {
        val (f, md5) = synchronized(db) { db.uncheckedFiles(uri) }.firstOrNull() ?: return false
        return (settle(f, md5, info) == true).also { JLog.i(TAG, "${f.name}: checked as its first play unpacked it") }
    }

    /** A start is reading its file ([checkBeforePlay]): [checkQuick] keeps off the storage. */
    @Volatile private var checkingForPlay = false

    /** [f], told to be [md5], was read whole ([LibraryDb.checked]); a picture chosen for it goes along when its game's MD5 changes. */
    private fun settle(f: FoundRom, md5: String, info: RomInfo?): Boolean? {
        val other = synchronized(db) { db.checked(f, md5, info, ScanPlanner.titleOf(f.name), System.currentTimeMillis()) }
        if (other == true) {
            JLog.i(TAG, "${f.name}: not the ROM its pieces look like, MD5 ${info?.md5}")
            if (info != null && db.gameOfFile(f.uri)?.id?.let { db.hasCustomArt(it) } == true) com.joeysretro.joey64.launcher.boxart.BoxArt(context, db).moveCustom(md5, info.md5)
        }
        return other
    }

    /** Null = not an N64 ROM (recorded so it isn't read again). Throws when the file can't be opened or read; with
     * [giveUp], [ReadMeter.SlowRead] for a plain file once the storage is found slow; [ReadMeter.Stopped] at the next
     * read once [stop] says so (not for a 7z). */
    private fun readFile(f: FoundRom, meter: ReadMeter, giveUp: Boolean = false, stop: (() -> Boolean)? = null,
                         read: com.joeysretro.joey64.GameRead? = null, tally: ReadTally? = null): RomInfo? {
        if (ArchiveReader.is7z(f.name)) return sevenZ(f, { n, s -> RomReader.read(n, s) }, tally) { ArchiveReader.read7z(it)?.info }.also { meter.add(f.size) }
        val input = (context.contentResolver.openInputStream(f.uri.toUri()) ?: throw IOException("no stream")).let { read?.counted(it) ?: it }.let { tally?.counted(f.uri, it) ?: it }
        var plain = false
        val seven = meter.counted(input, stop) { giveUp && plain }.buffered(256 * 1024).use { s ->
            when (ArchiveReader.kindOf(f.name, s)) {
                ArchiveReader.Kind.ZIP -> return zipOrCompat(f, { ArchiveReader.readZip(s) }, ArchiveReader::readZipCompat)?.info
                ArchiveReader.Kind.SEVEN_Z -> true   // a 7z under a ROM's name: read through a channel below
                ArchiveReader.Kind.PLAIN -> {
                    plain = RomPrints.sampled(f.size) && !RomReader.isDiskName(f.name)
                    return RomReader.read(f.name, s)
                }
            }
        }
        return if (seven) sevenZ(f, { n, s -> RomReader.read(n, s) }, tally) { ArchiveReader.read7z(it)?.info } else null
    }

    // A failed Future.get leaves sibling reads running even after pool.shutdown().
    // Finish any report already being saved and prevent later steps from replacing a failure.
    internal class ScanWindow(private val start: Long, private val jobActive: () -> Boolean = { true }) {
        /** A blocked read cannot call step(). Wake only when a running record could be due.
         * A timeout observes the worker, never retries or cancels the read. */
        fun await(worker: java.util.concurrent.Future<*>, now: () -> Long, active: () -> Boolean, write: () -> Unit) {
            while (!worker.isDone && active()) {
                val next = synchronized(this) {
                    if (closed) null else maxOf(start + RUNNING_AFTER_MS, lastKept + RUNNING_EVERY_MS)
                } ?: break
                try {
                    worker.get((next - now()).coerceAtLeast(1L), java.util.concurrent.TimeUnit.MILLISECONDS)
                    return
                } catch (_: java.util.concurrent.TimeoutException) {
                    if (active() && !worker.isDone) progress(now()) {
                        try { write() }
                        catch (e: Exception) { JLog.w(TAG, "scan progress unavailable: ${e.javaClass.simpleName}") }
                    }
                }
            }
            worker.get()
        }

        private var lastKept = 0L
        private var closed = false

        @Synchronized
        fun progress(at: Long, write: () -> Unit) {
            if (closed || at - start < RUNNING_AFTER_MS || at - lastKept < RUNNING_EVERY_MS) return
            // Workers can finish after cancellation while the coordinator is draining the pool.
            lastKept = at
            if (jobActive()) write()
        }

        @Synchronized
        fun close() { closed = true }
    }

    private companion object {
        const val TAG = "Joey64Library"
        /** Files read at once on a first read. Thor, 82 zips: 1 = 32.0 s, 2 = 18.5, 4 = 11.2, 6 = 8.8, 8 = 8.6. */
        const val READ_THREADS = 6
        /** A scan still reading this long keeps a "running" record for reports, again every [RUNNING_EVERY_MS]. */
        const val RUNNING_AFTER_MS = 120_000L
        const val RUNNING_EVERY_MS = 60_000L
        /** The wait before the files whose read failed are read again (see scan). */
        const val RETRY_WAIT_MS = 2_000L
        const val SCAN_PREFS = "library_scan"
        /** [UnreadFiles], and the build that wrote it: an update may read them. */
        private const val UNREAD_KEY = "unread_files"
        private const val UNREAD_BUILD_KEY = "unread_files_build"
        /** Set once a whole scan has read again the zips older scans kept as not ROMs (ScanPlanner.plan rereadNotRomZips). */
        const val ZIP_REREAD_KEY = "zips_reread_20261216"
        private const val ZIP_REREAD_TRIES_KEY = "zips_reread_20261216_tries"
        /** The 64DD IPL dumps in the ROM folders already given to the BIOS import ("uri|size|modified"). */
        private const val BIOS_OFFERED_KEY = "bios_offered"
        /** A folder that had games and lists none is read again after these waits (see scan). */
        val RELIST_WAITS_MS = longArrayOf(1000, 3000)
    }
}
