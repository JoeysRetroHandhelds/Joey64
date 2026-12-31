package com.joeysretro.joey64.launcher.boxart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.ArtKind
import com.joeysretro.joey64.launcher.data.ArtLookup
import com.joeysretro.joey64.launcher.data.LibraryDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** The MD5 -> No-Intro name table built from libretro-database (assets/boxart/n64-names.tsv, devtools/boxart/build-table.py). */
object BoxArtTable {
    fun parse(text: String): Map<String, String> {
        val m = HashMap<String, String>(2048)
        for (line in text.lineSequence()) {
            if (line.isEmpty() || line[0] == '#') continue
            val tab = line.indexOf('\t')
            if (tab == 32) m[line.substring(0, 32)] = line.substring(33)
        }
        return m
    }

    @Volatile private var table: Map<String, String>? = null

    fun get(context: Context): Map<String, String> =
        table ?: synchronized(this) {
            table ?: parse(context.assets.open("boxart/n64-names.tsv").bufferedReader().use { it.readText() }).also { table = it }
        }
}

/**
 * Box art (plan, Phase 2; ScreenScraper since 2026-11-07, libretro-thumbnails before):
 * covers from [ScreenScraper], downloaded once and kept in the data folder ([CoverStore]). One request at
 * a time (its limit without a user account). Each game is looked up by its ROM's MD5; when the game
 * found doesn't fit the name (most hacks hash to the original game), by name, so a hack with a cover
 * of its own gets it, else the original game's cover. A game in [BoxArtFixes] gets the cover that
 * names, whatever the lookup would find. Nothing found: "none",
 * looked up again a week later. Busy, closed or out of quota: the rest wait for the next run.
 * Covers from libretro already here stay.
 */
class BoxArt(private val context: Context, private val db: LibraryDb) {

    sealed interface Outcome {
        /** [found] covers downloaded, [none] games with no cover; [busy]: ScreenScraper stopped answering, the rest wait for a later run. */
        data class Done(val found: Int, val none: Int, val failed: Int, val busy: Boolean = false) : Outcome
        /** No connection (or the server didn't answer): nothing changed, try again once online. */
        data object Offline : Outcome
        /** The connection is limited and big downloads wait for Wi-Fi: the rest is for the next run. [found] came before. */
        data class Waits(val found: Int) : Outcome
    }

    /** Joey64's own storage: rooms' covers, and every cover while no data folder is picked. */
    val dir: File get() = File(context.filesDir, "boxart")

    private val store get() = Covers.store(context)

    /** Removes [md5]'s chosen picture. */
    fun dropCustom(md5: String) = store.drop(Cover.custom(md5).name)

    /** The picture chosen for a game whose MD5 was [from] is [to]'s. */
    fun moveCustom(from: String, to: String) = store.move(Cover.custom(from).name, Cover.custom(to).name)

    /** [cover] is there (no folder access: safe while drawing). */
    fun has(cover: Cover) = store.has(cover.name)

    /**
     * Keeps the picked image [uri] as [md5]'s own cover: decoded at most [CUSTOM_WIDTH] wide (a
     * phone photo is far bigger than any tile), as a JPEG, written whole or not at all.
     */
    fun saveCustom(md5: String, uri: android.net.Uri) {
        val r = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // A bounds-only decode always returns null; the size is in [bounds].
        (r.openInputStream(uri) ?: throw IOException("can't open $uri")).use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = customSample(bounds.outWidth, bounds.outHeight)
        val decoded = r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw IOException("not an image")
        val bmp = if (decoded.width > CUSTOM_WIDTH) Bitmap.createScaledBitmap(decoded, CUSTOM_WIDTH, customHeight(decoded.width, decoded.height), true)
            .also { decoded.recycle() } else decoded
        val out = java.io.ByteArrayOutputStream()
        try { if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) throw IOException("can't encode") } finally { bmp.recycle() }
        if (!store.put(Cover.custom(md5).name, out.toByteArray())) throw IOException("can't keep the picture")
    }

    /** Looks up and downloads the cover of every library game not looked up yet (or found with none over a week ago). [onCover] after each new one. */
    suspend fun fetch(maxWidth: Int = HIGH_WIDTH, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
                      /** True while a lookup got no answer and waits to try again (offline, most likely); false once one answers. */
                      onNoAnswer: (Boolean) -> Unit = {},
                      /** Asked before each download: false leaves the rest for a run on Wi-Fi. The data folder's covers come either way. */
                      may: () -> Boolean = { true }, onCover: () -> Unit = {}): Outcome = withContext(Dispatchers.IO) {
        // Every look is at the data folder's covers as they are now. One that can't be read (its card is out): nothing is
        // known to be missing, so nothing is looked up.
        val names = store.names()
        if (names == null) { JLog.w(TAG, "box art: the data folder can't be read, not now"); return@withContext Outcome.Done(0, 0, 0) }
        store.refresh()
        val back = fromDataFolder(names, onCover)
        fetchHere(maxWidth, onProgress, onNoAnswer, may, onCover).let { o -> if (back > 0 && o is Outcome.Done) o.copy(found = o.found + back) else o }
    }

    /**
     * Games not looked up yet whose cover is in the data folder already (a new install, or another device on the same
     * folder): a chosen picture is the game's own (Custom), a downloaded one Downloaded ("datafolder"), without asking
     * ScreenScraper. Returns how many.
     */
    private fun fromDataFolder(names: Set<String>, onCover: () -> Unit): Int {
        if (!store.inFolder) return 0
        val now = System.currentTimeMillis()
        var n = 0
        for (g in toLookUp(now)) {
            val custom = Cover.custom(g.md5).name; val got = Cover.downloaded(g.md5).name
            if (custom in names && isPicture(custom)) db.chooseArt(g.gameId, ArtKind.Custom)
            else if (got in names && isPicture(got)) db.setLookedUpArt(g.gameId, ArtKind.Downloaded.db, "datafolder", now)
            else continue
            n++
            onCover()
        }
        if (n > 0) JLog.i(TAG, "box art: $n covers from the data folder")
        return n
    }

    /** Games the player's own folder has a picture for are never looked up. */
    private fun toLookUp(now: Long) = db.artToLookUp(now - RETRY_NONE_MS).filter { !OwnArt.covers(it.md5) }

    private fun isPicture(name: String): Boolean {
        val bytes = store.read(name) ?: return false
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return o.outWidth > 0 && o.outHeight > 0
    }

    private suspend fun fetchHere(maxWidth: Int, onProgress: (done: Int, total: Int) -> Unit,
                                  onNoAnswer: (Boolean) -> Unit, may: () -> Boolean, onCover: () -> Unit): Outcome {
        val t0 = SystemClock.elapsedRealtime()
        val now = System.currentTimeMillis()
        // A game found with no cover before this build was installed, that this build's fixes.tsv lists with a game,
        // is looked up again now, not a week later (2026-11-07: Star Road Deluxe, checked before its line was added).
        val listed = BoxArtFixes.get(context).filterValues { it is BoxArtFixes.Fix.Game }.keys
        val installed = try { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime } catch (e: Exception) { 0L }
        db.retryNone(listed, installed).takeIf { it > 0 }?.let { JLog.i(TAG, "box art: $it games without a cover are listed in fixes.tsv now, looking them up again") }
        // On mobile data only when there is something to look up: a library with all its covers says nothing.
        val waiting = { toLookUp(now).isNotEmpty() }
        if (!may()) return if (waiting()) Outcome.Waits(0) else CoverRun(0, 0).done()
        val ours = joeyCovers(now, may, onCover)
        val todo = toLookUp(now)
        val run = CoverRun(ours, todo.size)
        if (todo.isEmpty()) return run.done()
        if (!ScreenScraper.usable) {
            JLog.w(TAG, "box art: this build has no ScreenScraper login (local.properties), ${todo.size} games not looked up")
            return run.done()
        }
        File(dir, "listing.txt").delete() // libretro's cover listing, no longer used
        val table = BoxArtTable.get(context)
        val fixes = BoxArtFixes.get(context)
        dir.mkdirs()
        for ((i, g) in todo.withIndex()) {
            coroutineContext.ensureActive()
            if (OwnArt.covers(g.md5)) continue // its picture came into the folder since
            if (!may()) {
                JLog.i(TAG, "box art: waits for Wi-Fi with ${todo.size - i} of ${todo.size} to look up")
                return Outcome.Waits(run.done().found)
            }
            onProgress(i, todo.size)
            // A slow answer or a dropped connection is retried after a wait (2026-11-07: one 30 s timeout
            // ended a 1,216-game run after 44 covers); only when it keeps failing is the network taken as gone.
            var r = lookUp(g, table, fixes, now, maxWidth)
            for (wait in OFFLINE_RETRY_MS) {
                if (r != Result.Offline) break
                onNoAnswer(true)
                JLog.w(TAG, "box art: ${g.fileName}: no answer, trying again in ${wait / 1000} s")
                delay(wait)
                r = lookUp(g, table, fixes, now, maxWidth)
            }
            if (r != Result.Offline) onNoAnswer(false)
            when (r) {
                Result.Found -> { run.downloaded++; onCover() }
                Result.None -> run.none++
                Result.Failed -> run.failed++
                Result.Busy -> { run.busyAt(i); break }
                Result.Offline -> {
                    val done = run.done()
                    JLog.w(TAG, "box art: offline after ${done.found} covers")
                    return if (done.found == 0) Outcome.Offline else done
                }
            }
        }
        JLog.i(TAG, "box art: ${todo.size} to look up, ${run.downloaded} downloaded ($ours of Joey64's own before), ${run.none} without a cover, ${run.failed} failed, ${run.remaining} left for later (busy), " +
            "${SystemClock.elapsedRealtime() - t0} ms")
        return run.done()
    }

    internal class CoverRun(private val ours: Int, private val total: Int) {
        var downloaded = 0
        var none = 0
        var failed = 0
        var remaining = 0
            private set

        // The current lookup still needs a retry. Our own covers were never in this list.
        fun busyAt(index: Int) { remaining = total - index }

        fun done() = Outcome.Done(ours + downloaded, none, failed, busy = remaining > 0)
    }

    /**
     * Joey64's own covers ([JoeyCovers]) for the library games they're for, ahead of any lookup: they win over
     * ScreenScraper's, and a changed picture replaces the one kept. A cover the user chose (Custom) or No box art
     * (Hidden) stays. Returns how many were downloaded.
     */
    private fun joeyCovers(now: Long, may: () -> Boolean, onCover: () -> Unit): Int {
        val covers = JoeyCovers(context)
        val index = covers.index()
        var n = 0
        for (row in db.artOfGames(index.keys)) {
            if (row.kind == ArtKind.Custom.db || row.kind == ArtKind.Hidden.db || OwnArt.covers(row.md5)) continue
            val hash = index[row.md5] ?: continue
            val want = JoeyCovers.PREFIX + hash
            val name = Cover.downloaded(row.md5).name
            // One the user deleted from the data folder stays away.
            if (row.kind == ArtKind.Downloaded.db && (row.cover == want && store.has(name) || store.deleted(name))) continue
            if (!may()) break
            try {
                keep(JoeyCovers.checked(covers.picture(row.md5), hash), name)
                db.setLookedUpArt(row.gameId, ArtKind.Downloaded.db, want, now)
                JLog.i(TAG, "cover for ${row.md5}: Joey64's own")
                n++
                onCover()
            } catch (e: IOException) {
                // No change: tried again next run.
                JLog.w(TAG, "box art: Joey64's cover for ${row.md5} not downloaded ($e)")
            }
        }
        return n
    }

    /** A room's game cover (a game not in the library): boxart/rooms/<md5>.jpg. */
    fun roomCoverFile(md5: String) = File(File(dir, "rooms"), "$md5.jpg")

    /**
     * Looks up the cover of a room's game by its [md5] (Joey64's own, fixes.tsv, then ScreenScraper by MD5 and by
     * [title], as for the library), kept as [roomCoverFile]; null when there's none (asked again after a week), it
     * failed, or this build has no ScreenScraper login. Blocking: one ScreenScraper request at a time (the caller's lock).
     */
    fun roomCover(md5: String, title: String, maxWidth: Int): File? {
        val to = roomCoverFile(md5)
        if (to.isFile && to.length() > 0) return to
        val none = File(to.parentFile, "$md5.none")
        val now = System.currentTimeMillis()
        if (none.exists() && now - none.lastModified() < RETRY_NONE_MS) return null
        return try {
            to.parentFile?.mkdirs()
            val covers = JoeyCovers(context)
            covers.index()[md5]?.let { hash ->
                keep(JoeyCovers.checked(covers.picture(md5), hash), to)
                JLog.i(TAG, "room cover for $md5: Joey64's own")
                return to
            }
            if (!ScreenScraper.usable) return null
            val base = ScreenScraper.base(devBase())
            val noIntro = BoxArtTable.get(context)[md5]
            val fix = BoxArtFixes.get(context)[md5]
            if (fix is BoxArtFixes.Fix.Game && fix.region != null) {
                val got = try { download(ScreenScraper.coverUrl(base, fix.id, fix.region, maxWidth), to); true } catch (e: NotAnImage) { false }
                if (got) { JLog.i(TAG, "room cover for $md5: game ${fix.id} (${fix.region}, listed)"); return to }
            }
            val term = ScreenScraperPick.searchTerm(noIntro ?: title)
            val info = { p: Map<String, String> -> ScreenScraperPick.game(ScreenScraper.jeuInfos(base, mapOf("systemeid" to "${ScreenScraper.N64}") + p))?.takeIf { it.covers.isNotEmpty() } }
            val game = when {
                fix == BoxArtFixes.Fix.None -> null
                fix is BoxArtFixes.Fix.Game -> info(mapOf("gameid" to fix.id))
                else -> {
                    val hashed = info(mapOf("romtype" to "rom", "romnom" to "$title.z64", "md5" to md5))
                    if (hashed != null && hashed.fits(term)) hashed
                    else (if (term.isEmpty()) null else ScreenScraper.jeuRecherche(base, term).firstOrNull()?.let { j ->
                        val hit = ScreenScraperPick.game(j)
                        if (hit == null || !hit.fits(term)) null else info(mapOf("gameid" to hit.id))
                    }) ?: hashed
                }
            }
            val cover = game?.let { ScreenScraperPick.cover(it, noIntro ?: title) }
            if (game == null || cover == null) {
                none.writeText(""); none.setLastModified(now)
                JLog.i(TAG, "room cover for $md5: none")
                null
            } else {
                download(ScreenScraper.mediaUrl(cover.second, maxWidth), to)
                JLog.i(TAG, "room cover for $md5: ${game.name} (${cover.first})")
                to
            }
        } catch (e: ScreenScraper.Busy) {
            JLog.w(TAG, "room cover for $md5: ScreenScraper busy or closed (${e.code})"); null
        } catch (e: IOException) {
            JLog.w(TAG, "room cover for $md5: $e"); null
        }
    }

    /** Library games whose year, developer and genre haven't been looked up (or nothing was found a month ago). */
    fun infoToLookUp(): List<ArtLookup> =
        if (ScreenScraper.usable) db.infoToLookUp(System.currentTimeMillis() - RETRY_INFO_MS) else emptyList()

    /**
     * Looks up one game's year, developer and genre (Details, under the box art): the game its cover came from, else the
     * ROM's hash. Nothing is kept from a game that isn't this one ([ScreenScraperPick.isItself]). False: ScreenScraper
     * or the network stopped answering, so the rest wait. Blocking: one ScreenScraper request at a time (the caller's lock).
     */
    fun lookUpInfo(g: ArtLookup): Boolean {
        val noIntro = BoxArtTable.get(context)[g.md5]
        return try {
            val p = mutableMapOf("systemeid" to "${ScreenScraper.N64}")
            val known = g.cover?.takeIf { it.startsWith("screenscraper:") }?.split(':')?.getOrNull(1)
            if (known != null) p["gameid"] = known
            else {
                p["romtype"] = "rom"; p["romnom"] = g.fileName + ".z64"; p["md5"] = g.md5
                if (g.romSize > 0) p["romtaille"] = "${g.romSize}"
                if (g.crc32.isNotEmpty()) p["crc"] = g.crc32
            }
            saveInfo(g, ScreenScraperPick.game(ScreenScraper.jeuInfos(ScreenScraper.base(devBase()), p)), noIntro)
            true
        } catch (e: ScreenScraper.Busy) {
            JLog.w(TAG, "game info: ScreenScraper busy or closed (${e.code}), stopping until next time"); false
        } catch (e: IOException) {
            JLog.w(TAG, "game info: ${g.fileName}: $e, stopping until next time"); false
        }
    }

    private fun saveInfo(g: ArtLookup, game: ScreenScraperPick.Game?, noIntro: String?) {
        val info = game?.takeIf { ScreenScraperPick.isItself(it, noIntro, g.fileName) }?.let { ScreenScraperPick.info(it, noIntro ?: g.fileName) }
        db.setInfo(g.gameId, info, System.currentTimeMillis())
    }

    private enum class Result { Found, None, Failed, Busy, Offline }

    /** Waits before trying a game again after no answer (timeout, connection refused, no DNS). */
    private val OFFLINE_RETRY_MS = longArrayOf(10_000, 60_000)

    private fun lookUp(g: ArtLookup, table: Map<String, String>, fixes: Map<String, BoxArtFixes.Fix>, now: Long, maxWidth: Int): Result { return try {
        val base = ScreenScraper.base(devBase())
        val noIntro = table[g.md5]
        val byHash = {
            val p = mutableMapOf("systemeid" to "${ScreenScraper.N64}", "romtype" to "rom", "romnom" to g.fileName + ".z64", "md5" to g.md5)
            if (g.romSize > 0) p["romtaille"] = "${g.romSize}"
            if (g.crc32.isNotEmpty()) p["crc"] = g.crc32
            ScreenScraperPick.game(ScreenScraper.jeuInfos(base, p))?.takeIf { it.covers.isNotEmpty() }
        }
        val term = ScreenScraperPick.searchTerm(noIntro ?: g.fileName)
        val byName = {
            if (term.isEmpty()) null else ScreenScraper.jeuRecherche(base, term).firstOrNull()?.let { j ->
                // Search answers carry no media list: the game's own lookup has them.
                val hit = ScreenScraperPick.game(j)
                if (hit == null || !hit.fits(term)) null
                else ScreenScraperPick.game(ScreenScraper.jeuInfos(base, mapOf("systemeid" to "${ScreenScraper.N64}", "gameid" to hit.id)))
                    ?.takeIf { it.covers.isNotEmpty() }
            }
        }
        // The MD5's game counts when its name fits: hacks (some are in the table too, Sealed Palace as a
        // "Pirate" OoT) mostly hash to the original game, whose cover is kept for when a name search finds none.
        val fix = fixes[g.md5]
        // A known game with its cover's region: straight to the cover, no lookup. Not there (NOMEDIA, or
        // anything that isn't an image): the lookups below, as for any game.
        if (fix is BoxArtFixes.Fix.Game && fix.region != null) {
            val got = try { download(ScreenScraper.coverUrl(base, fix.id, fix.region, maxWidth), Cover.downloaded(g.md5).name); true }
                catch (e: NotAnImage) { JLog.w(TAG, "box art: ${g.fileName}: the listed cover isn't there, looking it up"); false }
            if (got) {
                db.setLookedUpArt(g.gameId, ArtKind.Downloaded.db, "screenscraper:${fix.id}:${fix.region}", now)
                JLog.i(TAG, "cover for ${g.fileName}: game ${fix.id} (${fix.region}, listed)")
                return Result.Found
            }
        }
        val hashed = if (fix == null) byHash() else null
        val (game, how) = when {
            fix == BoxArtFixes.Fix.None -> null to "fix"
            fix is BoxArtFixes.Fix.Game -> ScreenScraperPick.game(ScreenScraper.jeuInfos(base, mapOf("systemeid" to "${ScreenScraper.N64}", "gameid" to fix.id))) to "fix"
            hashed != null && hashed.fits(term) -> hashed to "MD5"
            else -> byName()?.let { it to "name" } ?: hashed?.let { it to "MD5, the original game" } ?: (null to "")
        }
        // The answer has the year, developer and genre too. No game: the hash alone is asked later ([lookUpInfo]).
        if (game != null) saveInfo(g, game, noIntro)
        val pick = game?.let { ScreenScraperPick.cover(it, noIntro ?: g.fileName) }
        // A cover whose address answers with something that isn't a picture: the game's other covers, then none (looked
        // up again in a week). It was Failed, with no row, so the game was looked up again on every run and never got
        // one (box-art audit 2026-11-22).
        val cover = if (game == null || pick == null) null else (listOf(pick) + game.covers.filter { it != pick }).firstOrNull { c ->
            try { download(ScreenScraper.mediaUrl(c.second, maxWidth), Cover.downloaded(g.md5).name); true }
            catch (e: NotAnImage) { JLog.w(TAG, "box art: ${g.fileName}: ${game.name}'s ${c.first} cover isn't a picture"); false }
        }
        if (game == null || cover == null) {
            db.setLookedUpArt(g.gameId, "none", "screenscraper", now)
            Result.None
        } else {
            db.setLookedUpArt(g.gameId, ArtKind.Downloaded.db, "screenscraper:${game.id}:${cover.first}", now)
            JLog.i(TAG, "cover for ${g.fileName}: ${game.name} (${cover.first}, by $how)")
            Result.Found
        }
    } catch (e: ScreenScraper.Busy) {
        JLog.w(TAG, "box art: ScreenScraper busy or closed (${e.code}), stopping until next time")
        Result.Busy
    } catch (e: IOException) {
        // No row either way: looked up again next time.
        if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException) Result.Offline
        else { JLog.w(TAG, "box art: ${g.fileName}: $e"); Result.Failed }
    }
    }

    /** Downloads [url] and keeps it as a JPEG, written whole or not at all: a room's file, or a library cover by name. */
    private fun download(url: String, to: File) = keep(ScreenScraper.get(url, "cover"), to)
    private fun download(url: String, name: String) = keep(ScreenScraper.get(url, "cover"), name)

    private fun keep(bytes: ByteArray, name: String) {
        if (!store.put(name, jpeg(bytes))) throw IOException("can't keep $name")
    }

    /** Keeps the picture [bytes] as a JPEG at [to], written whole or not at all. */
    private fun keep(bytes: ByteArray, to: File) {
        val jpeg = jpeg(bytes)
        val part = File(to.parentFile, to.name + ".part")
        try {
            part.writeBytes(jpeg)
            if (!part.renameTo(to)) throw IOException("can't rename ${part.name}")
        } finally {
            part.delete()
        }
    }

    private fun jpeg(bytes: ByteArray): ByteArray {
        // Its size first: a picture many times a cover's size is read at a fraction of it, so it can't take all the
        // memory there is (that ends the launcher; code audit 3, p3 L9). Covers come 640 wide or less.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw NotAnImage(bytes.size)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > KEEP_MAX_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw NotAnImage(bytes.size)
        val out = java.io.ByteArrayOutputStream()
        try { if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) throw IOException("can't encode") } finally { bmp.recycle() }
        return out.toByteArray()
    }

    /** Debug builds read a stand-in API address from `files/dev_boxart_base` (a feed on the PC, for testing offline and failures). */
    private fun devBase(): String? {
        if (!BuildConfig.DEBUG) return null
        return try { File(context.filesDir, "dev_boxart_base").readText().trim() } catch (e: IOException) { null }
    }

    companion object {
        /** A downloaded picture's longest side past this is read at a half, a quarter...: [keep]. */
        private const val KEEP_MAX_SIDE = 2048
        /** Settings › Library › Box art quality: High (the default) and Low, covers' widths in pixels. */
        const val HIGH_WIDTH = 640
        const val LOW_WIDTH = 320
        private const val TAG = "Joey64BoxArt"
        private const val RETRY_NONE_MS = 7 * 24 * 3600_000L
        private const val RETRY_INFO_MS = 30 * 24 * 3600_000L
        private const val CUSTOM_WIDTH = 1024

        /** Keep the usual width for photos, but also bound tall screenshots before allocating a bitmap. */
        internal fun customSample(width: Int, height: Int): Int {
            if (width <= 0 || height <= 0) throw IOException("not an image")
            var sample = 1
            while (width / sample >= 2 * CUSTOM_WIDTH || height.toLong() > KEEP_MAX_SIDE.toLong() * sample) sample *= 2
            return sample
        }

        internal fun customHeight(width: Int, height: Int): Int =
            (height.toLong() * CUSTOM_WIDTH / width).coerceAtLeast(1L).toInt()
    }
}
