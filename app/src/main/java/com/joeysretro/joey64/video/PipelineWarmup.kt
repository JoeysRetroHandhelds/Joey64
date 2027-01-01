package com.joeysretro.joey64.video

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.joeysretro.joey64.BundledDriverFile
import com.joeysretro.joey64.CpuFeatures
import com.joeysretro.joey64.GammaOsNano
import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.GpuSwitches
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import java.io.File

/**
 * Pipeline warm-up at library import (2026-12-17), part of the ROM import like the box art and achievements. A
 * game's first start with an empty pipeline cache compiles parallel-RDP's pipelines while it plays (Duo 722
 * and Mangmi 650: about 0.6 s more to the first gameplay picture than a warm start). With the library's
 * box-art and achievements step, [kick] starts [PipelineWarmupService] in its own process (:warm): it loads
 * the driver a game start would use (Auto's pick, or Settings' bundled pick), sets the same GPU switches, and
 * has the core build the known pipelines and a short list of common ones (assets/pipelines/common.bin) into
 * that driver's cache file (files/system/Mupen64plus/parallel-rdp-pipeline-cache-<uuid>.bin), the file a game
 * start loads. Once per install, GPU driver and resolution ([key]): a cache file already there is read and
 * added to, and [done] remembers the run. A pipeline cache only skips compiles, so no game's output changes.
 * No UI. A game start stops a warm-up still running ([stop]): the game builds what it needs itself, as before.
 */
object PipelineWarmup {
    private const val TAG = "Joey64Warm"
    const val LIST_ASSET = "pipelines/common.bin"

    fun dir(ctx: Context) = File(ctx.filesDir, "warm").apply { mkdirs() }
    /** [dir], or the second-driver warm-up's own folder ([PipelineWarmup2Service]): its progress, stop and done files. */
    fun dir(ctx: Context, second: Boolean) = if (second) File(dir(ctx), "second").apply { mkdirs() } else dir(ctx)
    fun doneFile(ctx: Context, second: Boolean = false) = File(dir(ctx, second), "done.txt")
    fun cacheFolder(ctx: Context) = File(ctx.filesDir, "system/Mupen64plus").apply { mkdirs() }

    /**
     * What a run depends on that the launcher can read without Vulkan: the install, Settings' renderer, driver and
     * resolution, the driver Auto last ran here (the trial or the speed check can move it) and the system build (an OTA
     * can bring a new system driver, whose cache is another file). A changed key warms again; a cache file is named by
     * its driver's pipelineCacheUUID, so a wrong driver's never loads whatever the key says.
     */
    fun key(ctx: Context, own: Own? = null): String = key(ctx, picked(ctx), own)
    fun key(ctx: Context, picked: Picked, own: Own? = null): String = picked.key(system(), PipelineRecords.stamp(ctx), own)
    private fun system() = Integer.toHexString(Build.FINGERPRINT.hashCode())

    /**
     * What decides the driver, renderer and resolution a run builds for: Settings' picks, and what the `device` prefs say of
     * the drivers tried here. Read once a run ([picked]): its [key], the line it keeps and the driver it takes ([driver]) come
     * from the same read, so a setting changed while it starts can't put one setup's result under another's key.
     */
    data class Picked(val install: String, val renderer: String, val driver: String, val step: ResStep, val driverRan: String? = null,
                      val driverFirst: String? = null, val fell: Boolean = false, val driverFailed: String? = null) {
        /** [system]: the system build; [stamp]: the library's records ([PipelineRecords.stamp]); [own]: the own setup in Global's place. */
        fun key(system: String, stamp: String, own: Own? = null): String {
            val autoRan = ranField(driverRan, driverFirst, fell)
            // The picks noted as failed on this install (MainActivity's driver_failed): a pick failing after a warm-up moves
            // the game to Auto's driver, so the warm-up runs again for that one (Mobile 10).
            val failed = failedKey(driverFailed, install)
            if (own != null) return "$install|${own.renderer}|${own.driver}|${own.step}|$autoRan|$system|$stamp|$failed|${if (own.pack) "pack" else "own"}"
            return "$install|$renderer|$driver|${step.value}|$autoRan|$system|$stamp|$failed"
        }
        /** [warmDriver] for this read. [pickId]: the driver picked, "bundled" already made its id, null for Auto. */
        fun driver(pickId: String?, auto: GpuRules.Driver, chain: List<GpuRules.Driver>, tested: Boolean, cpuLse: Boolean, sdk: Int, family: GpuRules.Family) =
            warmDriver(pickId, GpuRules.failedPicks(driverFailed, install), driverRan, auto, chain, tested, cpuLse, sdk, driverFirst, family, fell)
    }

    fun picked(ctx: Context): Picked {
        val v = VideoStore(ctx).forGame(null)
        val install = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        val d = ctx.getSharedPreferences("device", Context.MODE_PRIVATE)
        return Picked(install, v[VideoKey.Renderer], v[VideoKey.Driver], v.step, d.getString("driver", null), d.getString("driver_first", null),
            d.getString(FELL_PREF, null) == install, d.getString("driver_failed", null))
    }

    /**
     * A setup some games run at that isn't Global's, which the main warm-up builds for: a game's own renderer, driver or
     * resolution, or a texture pack (its rasterizers are other programs, 1 to 3 s each on a slow GPU). They are built
     * behind the library after Global's ([kickOwns]): what starts ran ([noteOwn]), then what the games' own settings and
     * the added packs say ([savedOwn]). A start never begins one: it waits for one that is running, else the core's own
     * wait for the biggest shaders is shorter (Mali-G52: 0.8-2 s less from the tap to the picture, the play as smooth).
     */
    data class Own(val renderer: String, val driver: String, val step: String, val pack: Boolean) {
        /** The same setup without its pack, which a start knows only once its game is unpacked. */
        fun base() = copy(pack = false)
        override fun toString() = "$renderer|$driver|$step|${if (pack) "pack" else "-"}"
        companion object {
            fun of(line: String?): Own? {
                val p = line?.trim()?.split('|') ?: return null
                return if (p.size == 4 && p.none { it.isEmpty() || ' ' in it }) Own(p[0], p[1], p[2], p[3] == "pack") else null
            }
        }
    }

    /** The setups starts ran, the last one first, [OWN_KEPT] at most; and the result lines of their runs ([doneLine]). */
    fun ownFile(ctx: Context) = File(dir(ctx), "own-setups.txt")
    fun ownDoneFile(ctx: Context) = File(dir(ctx), "own-done.txt")
    const val OWN_KEPT = 6
    fun ownSetups(ctx: Context): List<Own> = readOwn(ownFile(ctx))
    fun readOwn(f: File): List<Own> = try { f.readLines().mapNotNull { Own.of(it) }.distinct() } catch (_: Exception) { emptyList() }
    fun withOwn(kept: List<Own>, own: Own): List<Own> = (listOf(own) + kept).distinct().take(OWN_KEPT)
    fun noteOwn(ctx: Context, own: Own) {
        val kept = ownSetups(ctx); val now = withOwn(kept, own)
        if (now != kept) writeWhole(ownFile(ctx), now.joinToString("\n", postfix = "\n"))
    }

    /** The own setups' result lines with [line] added: one a setup, the newest [OWN_KEPT] + 2. */
    fun withOwnDone(kept: List<String>, line: String): List<String> {
        val key = line.substringBefore(' ')
        return (kept.filter { it.isNotBlank() && !sameKey(it.substringBefore(' '), key) } + line).takeLast(OWN_KEPT + 2)
    }
    fun ownDoneLines(ctx: Context): List<String> = try { ownDoneFile(ctx).readLines() } catch (_: Exception) { emptyList() }
    fun ownDone(ctx: Context, own: Own): Boolean {
        val key = key(ctx, own)
        return ownDoneLines(ctx).any { l -> doneLine(l.trim(), key) { File(cacheFolder(ctx), "parallel-rdp-pipeline-cache-$it.bin").isFile } }
    }

    /** The setup [v] plays, or null when it is one nothing can be built ahead for: GLideN64, a driver the user added. */
    fun ownOf(v: VideoSettings, step: ResStep, pack: Boolean, ruleDriver: String? = null): Own? {
        val renderer = v[VideoKey.Renderer].ifEmpty { "auto" }; val driver = v[VideoKey.Driver].ifEmpty { "auto" }
        if (renderer == "gliden64" || driver.startsWith(UserDriver.PREFIX)) return null
        return Own(renderer, if (renderer == "auto" && driver == "auto" && ruleDriver != null) ruleDriver else driver, step.value, pack)
    }

    /** 1 builds a pack setup. 2 adds the pack rasterizers to the ordinary list. */
    internal fun packMode(own: Own?, installed: () -> Boolean): String? = when {
        own?.pack == true -> "1"
        own == null && installed() -> "2"
        else -> null
    }

    /** The setups besides Global's ([global]) the settings hold: Global's with a pack when packs are added, then the [games]' own. */
    fun savedOwn(global: VideoSettings, games: List<VideoSettings>, packs: Boolean): List<Own> {
        val main = ownOf(global, global.step, false)
        val out = ArrayList<Own>()
        if (packs && global[VideoKey.TexPack] != "off") ownOf(global, global.step, true)?.let { out += it }
        for (g in games) ownOf(g, g.step, false)?.let { if (it != main) out += it }
        return out.distinct()
    }

    /** The own setups to have built, the ones starts ran first; [OWN_KEPT] at most. */
    fun ownWanted(ctx: Context): List<Own> {
        val store = VideoStore(ctx)
        val packs = try { !TexPackStore(ctx).index().isNullOrEmpty() } catch (_: Exception) { false }
        return (ownSetups(ctx) + savedOwn(store.forGame(null), store.gamesWithOwn().map { store.forGame(it) }, packs)).distinct().take(OWN_KEPT)
    }

    /** A warm-up the library asked for: one with no progress line yet can't be read ([handoff]). */
    private class Asked(val second: Boolean, val own: Own?)

    /**
     * The game screens up in this process, and the library's newest kick until it is done. The kick runs behind a
     * download, so the player can be in a game by the time it comes: nothing is built beside the game, and a kick that
     * came during one, or that one cut short, runs once the last game has ended ([gameEnded]). A game start's own kick (no
     * list of games) isn't in here. The lock covers these fields only, never a file, a service or another call to
     * Android: a game start takes it on the main thread.
     */
    class LibraryKicks<T : Any, A : Any>(private val keepMs: Long, private val now: () -> Long) {
        /** One go at a kick: void once a game starts or another turn begins. */
        class Turn<T>(val kick: T)
        private var games = 0
        private var open: T? = null
        private var turn: Turn<T>? = null
        /** Being asked for: kept until [sent], however long Android takes. */
        private val sending = ArrayList<A>()
        /** Asked for, and when: kept for [keepMs], by which its own progress line says what it is. */
        private val asked = ArrayList<Pair<A, Long>>()

        /** A new kick, in the place of an older one; null: a game is up, it waits for the end. */
        @Synchronized fun ask(kick: T): Turn<T>? { open = kick; return next() }
        /** Another go at the kick that isn't done; null: none, or a game is up. */
        @Synchronized fun next(): Turn<T>? = (if (games > 0) null else open?.let { Turn(it) }).also { turn = it }
        @Synchronized fun current(t: Turn<T>) = turn === t
        /**
         * True: [service] may be asked for now, after this call, then [sent]. A game start from here on gets it from [gameStarts].
         * False: a game has started or a newer kick came; the kick is kept, or the newer one does it.
         */
        @Synchronized fun reserve(t: Turn<T>, service: A): Boolean {
            if (turn !== t) return false
            asked.removeAll { it.first === service } // asked for a second time
            sending.add(service)
            return true
        }
        /** Android has taken [service]'s start (or refused it). */
        @Synchronized fun sent(service: A) {
            val t = now()
            asked.removeAll { t - it.second >= keepMs }
            if (sending.remove(service)) asked.add(service to t)
        }
        /** Nothing left to build for this turn's kick. */
        @Synchronized fun over(t: Turn<T>) { if (turn === t) { open = null; turn = null } }
        /** A game is up from here on. The services being asked for or asked for a moment ago, for the start to look at. */
        @Synchronized fun gameStarts(): List<A> {
            games++; turn = null
            val t = now()
            return (sending + asked.filter { t - it.second < keepMs }.map { it.first }).also { asked.clear() }
        }
        /** True: that was the last game and a kick waits ([next]). */
        @Synchronized fun gameEnds(): Boolean { if (games > 0) games--; return games == 0 && open != null }
        @Synchronized fun gameUp() = games > 0
    }
    private val libraryKicks = LibraryKicks<Collection<String>, Asked>(OWN_SHOWS_MS) { android.os.SystemClock.elapsedRealtime() }

    /** A game screen that went through [handoff] is gone: the library's kick that isn't done runs now, off the main thread. */
    fun gameEnded(ctx: Context) {
        val waits = libraryKicks.gameEnds()
        if (!libraryKicks.gameUp()) gameMark?.end()
        if (!waits) return
        val app = ctx.applicationContext
        Thread({ libraryKicks.next()?.let { runKick(app, it) } }, "j64-kick").apply { isDaemon = true; start() }
    }

    /**
     * Tells the warm-ups' processes that a game is up: this process holds a lock on [file] from its first game screen to
     * the end of its last. A service the library asked for looks here before it builds ([PipelineWarmupService.onStartCommand]),
     * so one that Android delivers late, after any check on this side, still builds nothing beside a game. The lock goes with
     * the process however that ends, so nothing old is left to read. The file itself says the library may be answered: it is
     * made before a service is asked for ([ready]), and without it the answer is no. So a game start that can't take the lock
     * takes the file away instead. This process must not open the file otherwise: closing it again would drop the lock.
     */
    class GameMark(private val file: File) {
        private var up = false
        private var held: java.io.RandomAccessFile? = null

        /** The library's, before it asks for a service. False: a game is up (its file stays away), or it can't be made: the service would build nothing. */
        @Synchronized fun ready(): Boolean = try { !up && (file.isFile || file.createNewFile()) } catch (_: Exception) { false }

        /** A game is up. False: neither the lock nor the file's removal worked. */
        @Synchronized fun begin(): Boolean {
            if (held != null) return true
            up = true
            var f: java.io.RandomAccessFile? = null
            try {
                f = java.io.RandomAccessFile(file, "rw")
                if (f.channel.tryLock() != null) { held = f; return true }
            } catch (_: Exception) {}
            // Not taken: the disk, or a service looking just now (its process is up, [handoff] stops it).
            try { f?.close() } catch (_: Exception) {}
            return file.delete() || !file.exists()
        }
        @Synchronized fun end() { up = false; try { held?.close() } catch (_: Exception) {}; held = null }

        companion object {
            /** From another process: [file] is there and no game holds it. */
            fun free(file: File): Boolean = try {
                file.isFile && java.io.RandomAccessFile(file, "r").use { f -> f.channel.tryLock(0, Long.MAX_VALUE, true)?.also { it.release() } != null }
            } catch (_: Exception) { false }
        }
    }
    fun gameUpFile(ctx: Context) = File(dir(ctx), "game-up.lock")
    @Volatile private var gameMark: GameMark? = null
    private val gameMarkMade = Any() // not this object's lock, which is held over file writes: a game start asks on the main thread
    private fun gameMark(ctx: Context) = gameMark ?: synchronized(gameMarkMade) { gameMark ?: GameMark(gameUpFile(ctx.applicationContext)).also { gameMark = it } }

    /**
     * Asks Android for one of the library's warm-ups, with no lock held. A game that starts meanwhile: the service finds
     * it up ([GameMark]), or was there before that and is stopped by [handoff].
     */
    private fun request(app: Context, turn: LibraryKicks.Turn<Collection<String>>, a: Asked): Boolean {
        if (!gameMark(app).ready()) { JLog.w(TAG, "pipeline warm-up: not asked for: a game has started, or its file can't be made"); return false }
        if (!libraryKicks.reserve(turn, a)) { JLog.i(TAG, "pipeline warm-up: not asked for: a game has started (the library's kick waits for its end) or a newer kick came"); return false }
        noteAsked(app, a.second)
        return try { start(app, if (a.second) PipelineWarmup2Service::class.java else PipelineWarmupService::class.java, a.own?.toString(), library = true) }
            finally { libraryKicks.sent(a) }
    }

    /** There from the library's ask until the service comes, whatever it then does ([PipelineWarmupService.onStartCommand]). */
    fun askedFile(ctx: Context, second: Boolean = false) = File(dir(ctx, second), "asked")
    private fun noteAsked(ctx: Context, second: Boolean) { try { askedFile(ctx, second).writeText("") } catch (_: Exception) {} }

    /**
     * MediaTek's Android can refuse the service without an error ([knock]), and the library then had nothing built until a
     * game start waited for it (Pocket Block, 2026-12-27). So [KICK_RETRY_MS] after the library asked, with no process and a
     * service that never came, it asks once more behind the provider. On the worker of [kickOwns], before that goes on: the
     * kick isn't over, and no other warm-up is asked for, until this is decided.
     */
    private fun secondTry(app: Context, turn: LibraryKicks.Turn<Collection<String>>, a: Asked) = try {
        secondTry({ Thread.sleep(KICK_RETRY_MS) }, { libraryKicks.current(turn) }, { !processUp(app, a.second) }, { askedFile(app, a.second).exists() }, {
            JLog.i(TAG, "pipeline warm-up: the library's ${if (a.second) "second-driver " else ""}service didn't come in $KICK_RETRY_MS ms, asked again behind its provider")
            val door = app.contentResolver.acquireUnstableContentProviderClient("${app.packageName}.warm${if (a.second) "2" else ""}")
            AutoCloseable { door?.close() }
        }) { request(app, turn, a) }
    } catch (e: InterruptedException) { throw e } catch (e: Exception) { JLog.w(TAG, "pipeline warm-up: the library's second try didn't start: $e"); false }

    /**
     * True: asked again. [current]: no game and no newer kick since; [unanswered]: the service never came. Both looked at
     * before the [door] opens and after: a first start can come late, and the door's own process says nothing about it.
     */
    fun secondTry(nap: () -> Unit, current: () -> Boolean, noProcess: () -> Boolean, unanswered: () -> Boolean, door: () -> AutoCloseable, ask: () -> Boolean): Boolean {
        nap()
        if (!current() || !noProcess() || !unanswered()) return false
        return door().use { current() && unanswered() && ask() }
    }

    /**
     * Has the own setups that aren't built yet built one after another behind the library, each in a process of its own (one
     * can load one driver only), after the warm-ups for Global and the second driver. A thread of this process waits for
     * each to end; it ends itself at a game start (the kick then goes on after the game) or a newer kick (which has its own),
     * when Android refuses the service (the library went to the background) or after [OWN_WATCH_MS]. The next kick carries on.
     * [first]: the one just asked for, Global's or the second driver's, seen to before that ([secondTry]).
     */
    private fun kickOwns(app: Context, turn: LibraryKicks.Turn<Collection<String>>, first: Asked?) {
        Thread({
            val until = android.os.SystemClock.elapsedRealtime() + OWN_WATCH_MS
            val tries = HashMap<Own, Int>()
            try {
                if (first != null) secondTry(app, turn, first)
                var secondAsked = first?.second == true
                while (libraryKicks.current(turn) && android.os.SystemClock.elapsedRealtime() < until) {
                    val busy = running(app) != null || running(app, second = true) != null || processUp(app) || processUp(app, second = true)
                    if (!busy && done(app) && !secondAsked && secondWanted(app) && askedFile(app, second = true).exists()) {
                        // Global's warm-up asked for this one as it ended ([kickSecond]) and it hasn't come. One that came and
                        // failed has no such file: it is tried again by the next kick, as ever.
                        secondAsked = true
                        secondTry(app, turn, Asked(second = true, null))
                    } else if (!busy && done(app)) {
                        // One that failed is tried again by the next kick, not a second later: its cause is likely still there.
                        val own = ownWanted(app).firstOrNull { o -> !ownDone(app, o) && (tries[o] ?: 0).let { n ->
                            n == 0 || n < 2 && key(app, o).let { k -> ownDoneLines(app).none { failedBefore(it, k) } } } }
                        if (own == null) { libraryKicks.over(turn); return@Thread }
                        tries[own] = (tries[own] ?: 0) + 1
                        val a = Asked(second = false, own)
                        if (!request(app, turn, a)) return@Thread
                        secondTry(app, turn, a)
                    }
                    Thread.sleep(1000)
                }
            } catch (e: Exception) { JLog.w(TAG, "own-setup warm-up not started: $e") }
        }, "j64-own").apply { isDaemon = true; start() }
    }
    const val OWN_WATCH_MS = 180_000L
    /** A warm-up has written its first progress line by then. */
    const val OWN_SHOWS_MS = 10_000L
    const val EXTRA_OWN = "own"
    /** The run is for one game's start ([PipelineRecords.target]): the shared list and that game's own, no other game's. */
    const val EXTRA_GAME = "game"
    /** The library asked for it, not a game start: not beside a game ([GameMark]). */
    const val EXTRA_LIBRARY = "library"

    /**
     * The system GPU's family key as the warm-up found it, for a game start before any game has run here (the device
     * pref gpu_family is written at a game start, so the first start after an install doesn't know it yet).
     */
    fun familyFile(ctx: Context) = File(dir(ctx), "gpu-family.txt")
    fun family(ctx: Context): String? = readFamily(familyFile(ctx))

    /**
     * The metadata files one process writes and another reads (the family file: :warm / :warm2 write, the game screen
     * reads; the rule games: the launcher writes, :warm2 reads). Written whole ([writeWhole]: temp file, then rename in
     * the same folder, so a reader sees the old file or the new one) and read defensively: a file cut short or empty
     * (an interrupted write before a power loss, no fsync) reads as nothing, i.e. today's behaviour without the rule,
     * and the next write puts it right (each warm-up run and each library kick compares and rewrites).
     */
    fun readFamily(f: File): String? = try { f.readText().trim().takeIf { FAMILY.matches(it) } } catch (_: Exception) { null }
    fun readRuleGames(f: File): List<String> =
        try { f.readLines().map { it.trim().lowercase() }.filter { MD5.matches(it) }.distinct() } catch (_: Exception) { emptyList() }
    private val FAMILY = Regex("[a-z]+[0-9a-z]*")
    private val MD5 = Regex("[0-9a-f]{32}")

    /**
     * [text] into [f] whole: a temp file beside it, then a rename over it. One writer at a time in a process (the lock;
     * the two files each have one writing process at a time: :warm and :warm2 never run together, the rule games come
     * from the launcher only). A temp file left by a process that died is overwritten by the next write. False: not
     * written (the old file, or none, stays).
     */
    @Synchronized fun writeWhole(f: File, text: String): Boolean = try {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        // rename(2) over the old file (ATOMIC_MOVE + REPLACE_EXISTING; File.renameTo gives no reason on failure)
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        true
    } catch (_: Exception) { try { File(f.path + ".tmp").delete() } catch (_: Exception) {}; false }

    /**
     * Second-driver warm-up (CX-1220-006, private prototype): a game with a per-game driver rule (GpuRules.gameDriver,
     * today Pokemon Snap on the Mali-G615: the system driver, where Auto's pick is malisx2) runs a driver the main
     * warm-up never loads, so its cache stayed empty and a completed import still stalled it 1.1 s (p23m game 40). The
     * library notes its rule games in [ruleGamesFile] ([kick]); when there are any, [PipelineWarmup2Service] runs after
     * the main warm-up in its own process (:warm2, as one process can't load a second driver), for the rule's driver
     * only, into that driver's own cache file (another pipelineCacheUUID). It decides there whether a rule applies on
     * this GPU and setup; it does nothing for a library without rule games, and a start of any other game stops it.
     */
    fun ruleGamesFile(ctx: Context) = File(dir(ctx), "rule-games.txt")
    fun ruleGames(ctx: Context): List<String> = readRuleGames(ruleGamesFile(ctx))

    /** The second warm-up's key: the main [key] and the rule games it is for. */
    fun secondKey(ctx: Context): String = secondKey(ctx, picked(ctx), ruleGames(ctx))
    fun secondKey(ctx: Context, picked: Picked, games: List<String>): String = key(ctx, picked) + "|" + games.joinToString(",").hashCode().toString(16)

    /** The last run's uuid, when it was for [key] and its cache file is still there. */
    fun done(ctx: Context, key: String = key(ctx), second: Boolean = false): Boolean {
        val line = try { doneFile(ctx, second).readText().trim() } catch (_: Exception) { return false }
        return doneLine(line, key) { File(cacheFolder(ctx), "parallel-rdp-pipeline-cache-$it.bin").isFile }
    }

    /**
     * [done] on the kept line "<key> <uuid|none> <rc> <ms> <what>[ retried]". A failed run (rc below 0: the cache
     * couldn't be made, -8, or written, -7, or the driver didn't come up) counts as not done once, so the next library
     * kick runs it again; its second failure in a row for the same key is marked [RETRIED] and then counts as done, so a
     * setup that always fails doesn't start the service at every kick. Before this a failed run wrote "none" (no uuid in
     * the native result) or the uuid of an older file still there, and both read as done for good (scaling 02 follow-up).
     */
    fun doneLine(line: String, key: String, cacheThere: (String) -> Boolean): Boolean {
        val p = line.split(' ')
        if (p.size < 2 || !sameKey(p[0], key)) return false
        if ((p.getOrNull(2)?.toIntOrNull() ?: 0) < 0) return p.contains(RETRIED)
        // "none": nothing to warm on this setup (GLideN64, a user driver, no driver loads)
        return p[1] == "none" || cacheThere(p[1])
    }

    /**
     * Starts whose own part is built while the library's other lists still wait: "<kept key> <uuid> <target>"
     * ([PipelineRecords.target]), the newest first. A run a game start asked for builds the shared list and that game's
     * own only ([EXTRA_GAME]) and keeps its line here; [doneFile] stays as it was, so the next library kick builds the rest.
     */
    fun gameDoneFile(ctx: Context) = File(dir(ctx), "game-done.txt")
    private const val GAMES_KEPT = 64
    fun gameDone(ctx: Context, target: String, key: String = key(ctx)): Boolean {
        val lines = try { gameDoneFile(ctx).readLines() } catch (_: Exception) { return false }
        return lines.any { gameDoneLine(it, key, target) { u -> File(cacheFolder(ctx), "parallel-rdp-pipeline-cache-$u.bin").isFile } }
    }
    /** The library's own stamp may differ: [target] has this game's. Any game's line has the shared list built too. */
    fun gameDoneLine(line: String, key: String, target: String, cacheThere: (String) -> Boolean): Boolean {
        val p = line.trim().split(' ')
        return p.size == 3 && sameKey(unstamped(p[0]), unstamped(key)) && (p[2] == target || target == PipelineRecords.COMMON) && cacheThere(p[1])
    }
    fun withGameDone(kept: List<String>, line: String): List<String> {
        val n = line.split(' ')
        return (listOf(line) + kept.filter { val p = it.split(' '); p.size == 3 && (p[2] != n[2] || unstamped(p[0]) != unstamped(n[0])) }).take(GAMES_KEPT)
    }
    private fun unstamped(key: String) = key.split('|').toMutableList().also { if (it.size > STAMP) it[STAMP] = "" }.joinToString("|")

    /** True when [line] is a failed run for [key]: the next failure for it is the retry ([doneLine]). */
    fun failedBefore(line: String?, key: String): Boolean {
        val p = line?.trim()?.split(' ') ?: return false
        return p.size >= 3 && sameKey(p[0], key) && (p[2].toIntOrNull() ?: 0) < 0
    }

    const val RETRIED = "retried"

    /**
     * [AUTO_RAN] is left out when the run's GPU is one we test: there the warm-up reads the driver Auto last ran only
     * after a fall-back on this install ([FELL]), which is another setup.
     * A run from before any game ran here ([FIRST]) also counts once Auto has run the driver it built for.
     */
    private fun sameKey(kept: String, now: String): Boolean {
        val a = kept.split('|'); val b = now.split('|')
        return a.size == b.size && a.indices.all { sameField(it, a[it], b[it]) }
    }
    private fun sameField(i: Int, kept: String, now: String) = kept == now || (i == AUTO_RAN && ((kept == TESTED && !now.startsWith(FELL)) ||
        (kept.startsWith(FIRST) && (now == NOT_RUN || now == kept.removePrefix(FIRST)))))

    /**
     * A running warm-up's key ([Running.key]) is for the setup of [now], a start's: the same renderer, driver and resolution,
     * and for Auto the same driver behind it (it can have fallen back to another one since the warm-up began, or a pick failed).
     * The library's lists ([PipelineRecords.stamp]) don't matter: they are the same setup's. The [second] warm-up runs its rule's
     * driver whatever Auto runs. No key: not known, so not this one.
     */
    fun sameSetup(kept: String?, now: String, second: Boolean = false): Boolean {
        val a = kept?.split('|') ?: return false; val b = now.split('|')
        return a.size > FAILED && b.size > FAILED && (if (second) PICKS else PICKS + AUTO_RAN + FAILED).all { sameField(it, a[it], b[it]) }
    }
    /** [key]'s renderer, driver and resolution, and its failed picks. */
    private val PICKS = listOf(1, 2, 3)
    private const val FAILED = 7
    private const val STAMP = 6

    /**
     * [key]'s field of the driver Auto last ran ([NOT_RUN] before the first game), what a run on a tested GPU writes
     * there, and what a run before the first game writes there on another GPU: the driver it built for.
     */
    const val AUTO_RAN = 4
    /**
     * [key]'s [AUTO_RAN] field. A driver that was only Auto's first pick ([first], the device pref driver_first) reads as
     * [NOT_RUN], as does one Auto no longer uses ([GpuRules.autoRan]): the run takes the chain's first
     * either way, and after an update that brings a new first pick the first game start changes both prefs, which would warm the same driver again.
     */
    fun ranField(driver: String?, first: String?, fell: Boolean = false): String =
        driver?.takeIf { it != first && it !in VideoChoices.REMOVED_DRIVERS }?.let { if (fell) FELL + it else it } ?: NOT_RUN
    const val NOT_RUN = "-"
    const val TESTED = "tested"
    const val FIRST = "first:"
    /** [ranField] of a driver the trial fell back to on this install, on a GPU we test. */
    const val FELL = "fell:"
    /** The `device` pref with the install the trial fell back on, on a GPU we test (MainActivity writes it beside "driver"). */
    const val FELL_PREF = "driver_fell"

    /**
     * The key a finished run keeps. [ran]: the driver the run took for the main warm-up's, null when it got to none. The
     * first game start after an install kicks the warm-up before it saves the driver Auto ran, so without [FIRST] the
     * second start found another key and waited while a full cache was warmed again (Adreno 610, 2026-12-22).
     */
    fun keptKey(key: String, tested: Boolean, ran: String? = null): String {
        val p = key.split('|').toMutableList()
        if (p.size <= AUTO_RAN) return key
        if (p[AUTO_RAN].startsWith(FELL)) return key
        if (tested) p[AUTO_RAN] = TESTED else if (p[AUTO_RAN] == NOT_RUN && ran != null) p[AUTO_RAN] = FIRST + ran
        return p.joinToString("|")
    }

    /**
     * From the library's box-art and achievements step: starts the warm-up unless it ran for this setup. [md5s]: the
     * library's games, whose rule games ([ruleGamesFile]) the second-driver warm-up is for; null keeps the last list.
     * [target]: a game start's kick, for its own part only ([EXTRA_GAME]).
     */
    fun kick(ctx: Context, md5s: Collection<String>? = null, target: String? = null) {
        if (com.joeysretro.joey64.BuildConfig.DEBUG && File(ctx.filesDir, "dev_no_warmup").exists()) return
        val app = ctx.applicationContext
        if (md5s != null) {
            val turn = libraryKicks.ask(md5s) ?: run { JLog.i(TAG, "pipeline warm-up: a game is up, the library's kick waits for its end"); return }
            runKick(app, turn)
            return
        }
        try {
            if (done(app)) kickSecond(app)
            // Never two warm-ups at once: a second one still running finishes first (the next kick starts this one).
            else if (running(app, second = true) == null) start(app, PipelineWarmupService::class.java, target = target)
        } catch (e: Exception) { JLog.w(TAG, "pipeline warm-up not started: $e") }
    }

    /** The library's kick, off the main thread: Global's setup, else the second driver's, then the own ones ([kickOwns]). */
    private fun runKick(app: Context, turn: LibraryKicks.Turn<Collection<String>>) {
        try {
            noteRuleGames(app, GpuRules.ruleGames(turn.kick))
            // Never two warm-ups at once, as in [kick].
            val ask = if (!done(app)) (if (running(app, second = true) == null) Asked(second = false, null) else null)
                else if (secondWanted(app)) Asked(second = true, null) else null
            if (ask != null && !request(app, turn, ask)) return
            kickOwns(app, turn, ask)
        } catch (e: Exception) {
            // Not allowed to start a service now (the launcher went to the background): the next step tries again.
            JLog.w(TAG, "pipeline warm-up not started: $e")
        }
    }

    /**
     * A warm-up a game start kicked that never got a process: some devices' Android refuses the service without an error
     * (MediaTek, Pocket Block 2026-12-22: "bringUpServiceLocked, suppress to start service!"), and nothing then writes a
     * done line, so every later start would wait the whole [KICK_REFUSED_MS] again. The key it was refused for is kept:
     * the next starts ask again, [knock] included, but give it [KICK_AGAIN_MS] only. [PipelineWarmupService] removes it
     * whenever it does run.
     */
    fun refusedFile(ctx: Context, second: Boolean = false) = File(dir(ctx, second), "refused.txt")
    fun noteRefused(ctx: Context, second: Boolean = false) { writeWhole(refusedFile(ctx, second), (if (second) secondKey(ctx) else key(ctx)) + "\n") }
    fun refused(ctx: Context, second: Boolean = false): Boolean = try {
        sameRefusal(refusedFile(ctx, second).readText().trim(), if (second) secondKey(ctx) else key(ctx))
    } catch (_: Exception) { false }

    /** The driver Auto last ran is left out: the first game sets it, right after the start that noted the refusal. */
    fun sameRefusal(kept: String, now: String): Boolean {
        val a = kept.split('|'); val b = now.split('|')
        return a.size == b.size && a.indices.all { it == AUTO_RAN || a[it] == b[it] }
    }

    /** The warm-up service's process is there (this app's own processes are listed to it), before its first progress line. */
    fun processUp(ctx: Context, second: Boolean = false): Boolean = try {
        val name = ctx.packageName + if (second) ":warm2" else ":warm"
        ctx.getSystemService(android.app.ActivityManager::class.java).runningAppProcesses?.any { it.processName == name } == true
    } catch (_: Exception) { true }

    enum class KickStep { WAIT, RETRY, REFUSED, LATE }
    const val KICK_RETRY_MS = 500L
    const val KICK_RETRIES = 3
    const val KICK_REFUSED_MS = 2_500L
    /** After a refused start: one [knock], at [KICK_RETRY_MS], and as long again for its process to show. */
    const val KICK_AGAIN_MS = 1_000L

    /**
     * The service asked for again behind a content provider of the same process ([WarmDoor]). MediaTek's Android
     * (DuraSpeed) refuses the services of an app on its list, which a force stop or its own clean-up puts there, and takes
     * an app off the list when it lets another part of it start; a provider it lets start. Off the main thread: the
     * provider waits for its process. Held as unstable, so the warm-up's end never takes this process with it. [waiting]:
     * the start still waits for the warm-up; one that has gone on to load the game gets none beside it. Asked, and the
     * service started, on the main thread, where the start gives up or ends: nothing comes between the two.
     */
    fun knock(ctx: Context, second: Boolean, target: String? = null, waiting: () -> Boolean) {
        val app = ctx.applicationContext
        Thread({
            val door = try { app.contentResolver.acquireUnstableContentProviderClient("${app.packageName}.warm${if (second) "2" else ""}") }
            catch (e: Exception) { JLog.w(TAG, "pipeline warm-up: its provider didn't start: $e"); null }
            Handler(Looper.getMainLooper()).post {
                if (waiting()) { if (second) kickSecond(app) else kick(app, target = target) }
                door?.close()
            }
        }, "j64-warm-knock").start()
    }

    /**
     * A game start's step [ms] after it kicked a warm-up that shows no progress yet: with no process it is kicked again
     * every [KICK_RETRY_MS] ([retries] so far, [KICK_RETRIES] at most) and given up as refused at [refusedMs]; with
     * one it has until [lateMs]. Always once before giving up: a slow device's first look can come 2.5 s in.
     */
    fun kickStep(ms: Long, processUp: Boolean, retries: Int, lateMs: Long, refusedMs: Long = KICK_REFUSED_MS): KickStep = when {
        !processUp && retries == 0 && ms >= KICK_RETRY_MS -> KickStep.RETRY
        ms >= lateMs -> if (processUp) KickStep.LATE else KickStep.REFUSED
        processUp -> KickStep.WAIT
        ms >= refusedMs -> KickStep.REFUSED
        retries < KICK_RETRIES && ms >= KICK_RETRY_MS * (retries + 1) -> KickStep.RETRY
        else -> KickStep.WAIT
    }

    /** One rule game a start knows of, added to the kept list (a start before the library's first kick noted any). */
    fun noteRuleGame(ctx: Context, md5: String?) {
        val games = GpuRules.ruleGames(listOfNotNull(md5))
        if (games.isNotEmpty()) noteRuleGames(ctx, (ruleGames(ctx) + games).distinct().sorted())
    }

    /** The library's rule games, written only when they change (each kick would otherwise rewrite it). */
    private fun noteRuleGames(ctx: Context, games: List<String>) = noteRuleGamesIn(ruleGamesFile(ctx), games)

    /** [games] into [f] when they differ from what it reads as (so a damaged file is rewritten); none: no file. */
    fun noteRuleGamesIn(f: File, games: List<String>) {
        if (games.isEmpty()) { if (f.exists()) f.delete(); return }
        if (readRuleGames(f) != games || !f.isFile) writeWhole(f, games.joinToString("\n", postfix = "\n"))
    }

    /** The warm-up's [key] into [f] when it doesn't already read as it. */
    fun noteFamilyIn(f: File, key: String) { if (readFamily(f) != key) writeWhole(f, "$key\n") }

    /** Held for a moment while a warm-up's start is noted, and while Settings' Clear begins: one or the other. Never while Android is asked. */
    val starts = Any()
    /** Being asked for, however long Android takes, and when it last took one. */
    private var asking = 0
    private var startedAt = 0L

    /**
     * Every start of a warm-up's service goes through here. [own]: the own setup it builds instead of Global's; [library]: [EXTRA_LIBRARY].
     * False: not asked for, Clear is taking the prepared graphics away; the next kick finds them gone and makes them again.
     */
    private fun start(app: Context, service: Class<*>, own: String? = null, library: Boolean = false, target: String? = null): Boolean {
        synchronized(starts) {
            if (com.joeysretro.joey64.saves.StorageUse.clearing) return false
            asking++
        }
        var asked = false
        try {
            app.startService(Intent(app, service).apply { if (own != null) putExtra(EXTRA_OWN, own); if (library) putExtra(EXTRA_LIBRARY, true); if (target != null) putExtra(EXTRA_GAME, target) })
            asked = true
        } finally {
            synchronized(starts) { asking--; if (asked) startedAt = android.os.SystemClock.elapsedRealtime() }
        }
        return true
    }

    /** A warm-up is being started or just was, or its process is there, with no progress to read yet. */
    fun starting(ctx: Context) = synchronized(starts) { asking > 0 || startedAt > 0 && android.os.SystemClock.elapsedRealtime() - startedAt < KICK_REFUSED_MS } ||
        processUp(ctx) || processUp(ctx, second = true)

    private fun secondWanted(app: Context) = ruleGames(app).isNotEmpty() && !done(app, secondKey(app), second = true)

    /** The second-driver warm-up, when the library has rule games and it hasn't run for them on this setup. True: asked for. [library]: [EXTRA_LIBRARY]. */
    fun kickSecond(ctx: Context, library: Boolean = false): Boolean {
        val app = ctx.applicationContext
        if (!secondWanted(app)) return false
        if (library) noteAsked(app, second = true)
        return try { start(app, PipelineWarmup2Service::class.java, library = library) }
        catch (e: Exception) { JLog.w(TAG, "second-driver warm-up not started: $e"); false }
    }

    /**
     * The driver the warm-up builds for, as the game screen will pick it. [pickId]: Settings' pick ("bundled" already
     * made Auto's Turnip, else Gen8), null on Auto. A pick noted failed on this install ([failed]) or that this CPU or
     * Android can't run is replaced as MainActivity does ([GpuRules.insteadOf]: the driver Auto last ran here, [autoRan],
     * else Auto's). Auto: our pick on the GPUs we test, unless the trial fell back from it on this install ([fell]: then the
     * driver it fell back to), elsewhere the one Auto last ran (in the chain) when the
     * trial or the speed check moved there, else the chain's first: after an update that brings a new first pick, the
     * game drops a driver that was only the first pick then ([firstThen], [GpuRules.carryOver]).
     */
    fun warmDriver(pickId: String?, failed: Map<String, String>, autoRan: String?, auto: GpuRules.Driver, chain: List<GpuRules.Driver>,
                   tested: Boolean, cpuLse: Boolean, sdk: Int, firstThen: String?, family: GpuRules.Family, fell: Boolean = false): GpuRules.Driver {
        val pick = pickId?.let { GpuRules.Driver.byId(it) }
        val pickFailed = pickId != null && (failed[pickId] != null || pick?.let { !GpuRules.runsOnCpu(it, cpuLse) || !GpuRules.runsOnOs(it, sdk) } == true)
        if (pick != null && !pickFailed) return pick
        if (pickFailed) return GpuRules.insteadOf(pickId, autoRan, auto, chain)
        return (if (tested && !fell) null else GpuRules.carryOver(GpuRules.Driver.byId(autoRan), firstThen, family)?.takeIf { it in chain }) ?: chain.firstOrNull() ?: GpuRules.Driver.SYSTEM
    }

    /** [key]'s last field: this install's failed picks, sorted, or "-". */
    fun failedKey(driverFailed: String?, install: String): String =
        GpuRules.failedPicks(driverFailed, install).toSortedMap().entries.joinToString(",") { "${it.key}:${it.value}" }.ifEmpty { "-" }

    /**
     * Launch handoff (2026-12-19, CX-1219-024): the running warm-up's progress, written by [PipelineWarmupService] every
     * [PROGRESS_MS] as "<pid> <wall ms> <built> <queued> <driver> <scale> <start> <window built> <window ms> <own|-> <key> <game lists>" and removed when it ends. A game start whose
     * renderer, driver and resolution are Global's waits for it ([handoff]) instead of killing it: its builds, done and
     * in flight, reach the cache file the game then loads, with one writer at a time.
     */
    fun progressFile(ctx: Context, second: Boolean = false) = File(dir(ctx, second), "progress")
    /** A game start asks the warm-up to stop early ([askStop]): its builds in flight finish and what it built is saved. */
    fun stopFile(ctx: Context, second: Boolean = false) = File(dir(ctx, second), "stop")
    fun askStop(ctx: Context, second: Boolean = false) { try { stopFile(ctx, second).writeText("${System.currentTimeMillis()}\n") } catch (_: Exception) {} }
    /** The core's result for a warm-up stopped early: built pipelines saved, not done (the next kick builds the rest). */
    const val RC_STOPPED = 3
    /** How long a waiting game start gives the library's lists to finish downloading ([listsWait]). */
    const val LISTS_GAME_MS = 1_500L

    /**
     * Waits for the download of the library's lists while [running] (which naps); behind the library for as long as it
     * takes. Once a game start waits ([gameWaits]) for [LISTS_GAME_MS] at most: nothing builds meanwhile, so its card
     * can't show and a slow server would hold the start. False: given up, the lists aren't all here.
     */
    fun listsWait(running: () -> Boolean, gameWaits: () -> Boolean, now: () -> Long): Boolean {
        var since = -1L
        while (running()) {
            if (!gameWaits()) { since = -1L; continue }
            val t = now()
            if (since < 0) since = t else if (t - since >= LISTS_GAME_MS) return false
        }
        return true
    }
    const val PROGRESS_MS = 100L
    /** No new line for this long, or its process gone: the warm-up isn't running. */
    const val STALE_MS = 3000L

    /**
     * [startAt]: the warm-up's own start (wall ms); [windowBuilt] built [windowMs] ago, from the warm-up's own samples,
     * so a game start judges its pace at once instead of measuring it (0 / 0 from an older line). [key]: the setup it
     * builds for ([keptKey] once it knows its driver), for [sameSetup]. [lists]: the games it has lists of, 0 in a run
     * for one game's start, -1 until it knows its class.
     */
    data class Running(val pid: Int, val built: Int, val queued: Int, val driver: String, val scale: Int,
                       val startAt: Long = 0, val windowBuilt: Int = 0, val windowMs: Long = 0, val second: Boolean = false,
                       val own: Own? = null, val key: String? = null, val lists: Int = 0)

    /** The pace window the warm-up publishes, and the warm-up time past which no build in it means far from done. */
    const val WINDOW_MS = 300L
    const val FAR_MS = 1_000L

    /**
     * A game start's call on a running warm-up (CX-1219-029, no measuring wait): null = wait for it; else why it is
     * clearly far from done and should stop now. Its pace over the last [WINDOW_MS] projects the rest against [budgetMs];
     * no build in that window once it has run [FAR_MS] (the driver still loading, or one long build) is far too.
     */
    fun farFromDone(r: Running, now: Long, budgetMs: Long): String? {
        val left = (r.queued - r.built).coerceAtLeast(0)
        val ran = if (r.startAt > 0) now - r.startAt else 0L
        if (r.queued > 0 && left == 0) return null
        if (r.windowMs >= WINDOW_MS * 2 / 3) {
            val gained = r.built - r.windowBuilt
            if (gained > 0) {
                val projected = left.toLong() * r.windowMs / gained
                return if (projected > budgetMs) "about $projected ms left at ${r.built} of ${r.queued}, ${ran} ms in" else null
            }
            if (r.windowMs >= WINDOW_MS && ran >= FAR_MS) return "no build in ${r.windowMs} ms at ${r.built} of ${r.queued}, ${ran} ms in"
        }
        return null
    }

    /** What a game start that would wait for [r], the library's run for its setup, does instead for its [target]. */
    enum class Narrow { WAIT, LOOK_AGAIN, LOAD, OWN }
    /** How long a library's run may still take with other games' lists in it before the start has its own part built in its place. */
    const val NARROW_MS = 1_500L
    /**
     * The library's run builds every game's lists: a start needs the shared one and its own. Those already there
     * ([ownDone]): load at once. Else its own part is built in the run's place, unless that one is nearly through or has
     * no other game's lists. [r] stops at its checkpoint either way and the next library kick carries on from it.
     */
    fun narrow(r: Running, target: String, ownDone: Boolean, now: Long): Narrow = when {
        r.second || r.own != null -> Narrow.WAIT
        r.lists < 0 -> if (ownDone) Narrow.LOAD else Narrow.LOOK_AGAIN
        r.lists <= (if (PipelineRecords.gameOf(target) != null) 1 else 0) -> Narrow.WAIT
        ownDone -> Narrow.LOAD
        r.queued > 0 && (r.built >= r.queued || r.windowMs >= WINDOW_MS * 2 / 3 && farFromDone(r, now, NARROW_MS) == null && r.built > r.windowBuilt) -> Narrow.WAIT
        else -> Narrow.OWN
    }

    /** [progressFile]'s line, when its process is alive and the line is fresh. */
    fun running(ctx: Context, now: Long = System.currentTimeMillis(), second: Boolean = false): Running? {
        val line = try { progressFile(ctx, second).readText().trim() } catch (_: Exception) { return null }
        val r = parseProgress(line, now) ?: return null
        return r.takeIf { com.joeysretro.joey64.OwnProcess.alive(it.pid) }?.copy(second = second)
    }

    fun parseProgress(line: String, now: Long): Running? {
        val p = line.split(' ')
        if (p.size < 6) return null
        val pid = p[0].toIntOrNull() ?: return null
        val at = p[1].toLongOrNull() ?: return null
        if (now - at > STALE_MS || at - now > STALE_MS) return null
        return Running(pid, p[2].toIntOrNull() ?: 0, p[3].toIntOrNull() ?: 0, p[4], p[5].toIntOrNull() ?: 0,
            p.getOrNull(6)?.toLongOrNull() ?: 0, p.getOrNull(7)?.toIntOrNull() ?: 0, p.getOrNull(8)?.toLongOrNull() ?: 0,
            own = Own.of(p.getOrNull(9)), key = p.getOrNull(10), lists = p.getOrNull(11)?.toIntOrNull() ?: 0)
    }

    /**
     * At a game start: the running warm-up to wait for, or null (none, or one that isn't for this start, which is then
     * stopped as before: [stop]). [same]: the game's renderer, driver and resolution are Global's (what the warm-up
     * builds for) and no dev extra picks another driver, renderer or upscale. [now]: this start's [key]; [onStale] gets the
     * warm-up that would be this start's but began before the setup changed ([sameSetup]): stopped like any other, the start
     * then has its own built.
     */
    fun handoff(ctx: Context, same: Boolean, ruleDriver: String? = null, base: Own? = null, now: String = key(ctx), onStale: (Running, Stopping) -> Unit = { _, _ -> }): Running? {
        val asked = libraryKicks.gameStarts()
        if (!gameMark(ctx).begin()) JLog.w(TAG, "pipeline warm-up: a warm-up that comes late can't see this game")
        // One the library asked for that has written nothing yet: from here on it finds the game up as it comes. One that was
        // there before (its process is) has built nothing either, and is stopped; Global's or the second driver's is left
        // when this start waits for that one.
        for (second in listOf(false, true)) {
            if (running(ctx, second = second) != null) continue
            val own = asked.firstOrNull { it.second == second && it.own != null }?.own
            if (own == null && waitFor(same, ruleDriver, second, ruleDriver ?: "")) continue
            val known = asked.any { it.second == second }
            if (!known && !processUp(ctx, second)) continue
            JLog.i(TAG, "pipeline warm-up: the ${if (second) "second driver's" else if (own != null) "one for $own" else "one for Global's setup"}, ${if (known) "just asked for and " else ""}not running yet, is stopped for this start")
            stop(ctx, second)
        }
        var wait: Running? = null
        for (second in listOf(false, true)) {
            val r = running(ctx, second = second) ?: continue
            // One for a setup of its own that this start may be (its pack isn't known yet): left running, the start looks
            // again once its game is unpacked (MainActivity.warmOwnGate) and then waits for it or stops it.
            if (r.own != null && base != null && r.own.base() == base) continue
            when (call(r, same, ruleDriver, now)) {
                Call.WAIT -> { wait = r; continue }
                Call.STALE -> {
                    JLog.i(TAG, "pipeline ${if (second) "second-driver " else ""}warm-up: asked to stop at its checkpoint, the setup changed since it began (${r.key}, now $now)")
                    onStale(r, stopAtCheckpoint(ctx, r)); continue
                }
                Call.OTHER -> {}
            }
            JLog.i(TAG, "pipeline ${if (second) "second-driver " else ""}warm-up: asked to stop at its checkpoint, this start isn't the setup it builds for (${r.driver} ${r.scale}x${if (ruleDriver != null) ", the game's rule runs $ruleDriver" else ""})")
            stopAtCheckpoint(ctx, r)
        }
        return wait
    }

    /** How long a warm-up asked to stop for another setup's start has to save its checkpoint before it is stopped. */
    const val CHECKPOINT_GRACE_MS = 3_000L
    /** Then how long the service's stop has before the process is killed outright. */
    const val CHECKPOINT_KILL_MS = 2_000L

    /**
     * A warm-up that isn't for this start (CX-1220-007): asked to stop, it saves what it built (the core's checkpoint)
     * and ends itself, so the next library kick carries on from there instead of starting over. The game doesn't wait
     * for it: a watcher stops the service after [CHECKPOINT_GRACE_MS] if the same process is still there (no core loaded
     * yet, a core without the stop, a stuck build), and kills it [CHECKPOINT_KILL_MS] later, as before. If this process
     * goes first (Quit), the ask stays in the stop file and the warm-up still ends at its first checkpoint.
     * The service's stop names no process, so it would end one started since: who starts another waits for [Stopping.over].
     */
    fun stopAtCheckpoint(ctx: Context, r: Running): Stopping {
        val app = ctx.applicationContext
        askStop(app, r.second)
        val what = if (r.second) "second-driver warm-up" else "warm-up"
        val process = if (r.second) ":warm2" else ":warm"
        val stopping = Stopping()
        val watcher = Thread({
            stopping.watch(android.os.SystemClock::elapsedRealtime, { com.joeysretro.joey64.OwnProcess.named(app, r.pid, process) }, object : Stopping.Acts {
                override fun ended(ms: Long, stopped: Boolean) { JLog.i(TAG, "pipeline $what: ended ${if (stopped) "after the stop" else "at its checkpoint"} $ms ms after the ask") }
                override fun stop() { JLog.w(TAG, "pipeline $what: no checkpoint in $CHECKPOINT_GRACE_MS ms, stopped"); stop(app, r.second) }
                override fun kill() {
                    val killed = com.joeysretro.joey64.OwnProcess.kill(app, r.pid, process)
                    JLog.w(TAG, "pipeline $what: still there $CHECKPOINT_KILL_MS ms after the stop, ${if (killed) "killed" else "left: Android doesn't name it"}")
                }
            })
        }, "j64-warm-ckpt").apply { isDaemon = true }
        try { watcher.start() } catch (e: Throwable) { stopping.none(); throw e }
        return stopping
    }

    /** The watcher of a warm-up asked to stop ([stopAtCheckpoint]), and whether it may still act. */
    class Stopping {
        interface Acts { fun ended(ms: Long, stopped: Boolean); fun stop(); fun kill() }
        @Volatile private var watched = true
        /** Another warm-up may be started in this one's service: its process is gone, and so is the stop that would end the new one. */
        fun over(alive: Boolean) = !alive && !watched
        fun none() { watched = false }

        fun watch(now: () -> Long, alive: () -> Boolean, acts: Acts, nap: () -> Unit = { Thread.sleep(50) }) {
            try {
                val t0 = now(); var stoppedAt = -1L
                while (true) {
                    val ms = now() - t0
                    when (checkpointStep(ms, alive(), stoppedAt)) {
                        CheckpointStep.WAIT -> {}
                        CheckpointStep.ENDED -> { acts.ended(ms, stoppedAt >= 0); return }
                        CheckpointStep.STOP -> { acts.stop(); stoppedAt = ms }
                        CheckpointStep.KILL -> { acts.kill(); return }
                    }
                    nap()
                }
            } catch (_: InterruptedException) {} finally { watched = false }
        }
    }

    enum class CheckpointStep { WAIT, ENDED, STOP, KILL }

    /**
     * [stopAtCheckpoint]'s watcher at [ms] after the ask: the process gone is the end (its checkpoint, or the stop);
     * else the service's stop at [CHECKPOINT_GRACE_MS], then the kill [CHECKPOINT_KILL_MS] after that stop ([stoppedAt],
     * -1 before it).
     */
    fun checkpointStep(ms: Long, alive: Boolean, stoppedAt: Long): CheckpointStep = when {
        !alive -> CheckpointStep.ENDED
        stoppedAt < 0 -> if (ms >= CHECKPOINT_GRACE_MS) CheckpointStep.STOP else CheckpointStep.WAIT
        ms - stoppedAt >= CHECKPOINT_KILL_MS -> CheckpointStep.KILL
        else -> CheckpointStep.WAIT
    }

    /** The GPU family a game start uses for the driver rules: the last game start's ([pref]), else the warm-up's. */
    fun ruleFamily(pref: String?, warmFamily: String?): String? = pref?.ifEmpty { null } ?: warmFamily

    /**
     * [handoff]'s call on one running warm-up: wait for it when it builds this start's setup. [ruleDriver]: the driver a
     * per-game rule runs for this start (null: none), which only the second warm-up builds; every other start is the
     * main warm-up's, never the second's (so the second costs no other game a wait).
     */
    fun waitFor(same: Boolean, ruleDriver: String?, second: Boolean, driver: String): Boolean =
        same && if (ruleDriver == null) !second else second && driver == ruleDriver

    enum class Call { WAIT, STALE, OTHER }
    /** [handoff]'s call on [r]: this start's, this start's but for a setup that has changed since, or another start's. */
    fun call(r: Running, same: Boolean, ruleDriver: String?, now: String): Call = when {
        r.own != null || !waitFor(same, ruleDriver, r.second, r.driver) -> Call.OTHER
        sameSetup(r.key, now, r.second) -> Call.WAIT
        else -> Call.STALE
    }

    /**
     * This start hosts or joins a netplay room, from the extras and the dev start's environment ([env], "KEY=value,...")
     * alone: the other players wait while it does, so it waits for no warm-up and starts none.
     */
    fun roomStart(host: String?, join: String?, env: String?): Boolean = host != null || join != null ||
        env?.split(',')?.any { it.contains('=') && it.substringBefore('=').trim() in setOf("N64_NETPLAY", "N64_NETPLAY_SERVE") } == true

    /** A game is starting: a warm-up still running ends (its process goes with it). */
    fun stop(ctx: Context, second: Boolean = false) {
        val cls = if (second) PipelineWarmup2Service::class.java else PipelineWarmupService::class.java
        try { ctx.applicationContext.stopService(Intent(ctx.applicationContext, cls)) } catch (_: Exception) {}
    }
}

/** Runs [PipelineWarmup]'s one job in the :warm process, then ends the process (a loaded driver stays loaded). */
open class PipelineWarmupService : Service() {
    /** The second-driver warm-up ([PipelineWarmup2Service], :warm2): its own files, and the rule's driver. */
    protected open val second = false
    @Volatile private var worker: Thread? = null
    /** What the warm-up builds for, for the progress line ("-" until [warm] knows). */
    @Volatile private var warmDriver = "-"
    @Volatile private var warmScale = 0
    /** Its key for the progress line: as it began, then as its result line will have it. */
    @Volatile private var lineKey = "-"
    /** A game start didn't wait for every list ([PipelineWarmup.listsWait]): this run isn't done, the next kick gets the rest. */
    private var listsLeft = false

    /** The setup this run builds for when it isn't Global's ([PipelineWarmup.Own]). */
    @Volatile private var own: PipelineWarmup.Own? = null

    /** The start this run is for alone ([PipelineWarmup.EXTRA_GAME]), and how many other games' lists it left for the library's next kick. */
    @Volatile private var target: String? = null
    private var othersLeft = 0
    /** For the progress line ([PipelineWarmup.Running.lists]). */
    @Volatile private var gameLists = 0

    /** A game start waits for this warm-up (MainActivity.warmBoost binds while its card is up): build at normal priority. */
    @Volatile private var boosted = false

    override fun onBind(intent: Intent?): IBinder? { boost(true); return null }
    override fun onUnbind(intent: Intent?): Boolean { boost(false); return true }
    override fun onRebind(intent: Intent?) = boost(true)

    /**
     * Behind the library the builds run at background priority, which on Android also keeps them on the slow cores. While a
     * game start waits for them they get normal priority; the waiting screen's binding lifts the process itself. Threads
     * started later take the priority of the warm-up thread that starts them, so that one goes first.
     */
    @Synchronized private fun boost(on: Boolean) {
        boosted = on
        if (warmTid == 0) return // runOnce applies it when its thread starts
        val before = cpus(); var n = 0
        // The warm-up thread first, then the builders it (or the core's renderer) started: every one of them takes the
        // priority of the thread that starts it. Only the builds: the service's own and the progress thread stay as they are.
        val from = if (on) android.os.Process.THREAD_PRIORITY_BACKGROUND else android.os.Process.THREAD_PRIORITY_DEFAULT
        val to = if (on) android.os.Process.THREAD_PRIORITY_DEFAULT else android.os.Process.THREAD_PRIORITY_BACKGROUND
        val leave = setOf(android.os.Process.myPid(), progressTid)
        val all = listOf(warmTid) + (File("/proc/self/task").list()?.mapNotNull { it.toIntOrNull() } ?: emptyList())
        for (t in all.distinct()) if (t !in leave) try {
            val name = File("/proc/self/task/$t/comm").readText().trim()
            if (t != warmTid && !name.startsWith("j64-")) continue
            if (android.os.Process.getThreadPriority(t) == from) { android.os.Process.setThreadPriority(t, to); n++ }
        } catch (_: Exception) {} // a thread that has just ended
        JLog.i(TAG, "pipeline warm-up: ${if (on) "a game start waits: normal priority" else "nothing waits: background priority"}, $n threads, cores $before -> ${cpus()}")
    }

    @Volatile private var progressTid = 0
    @Volatile private var warmTid = 0
    /** The cores the warm-up thread may run on now, for the log. */
    private fun cpus(): String = try {
        File("/proc/self/task/${if (warmTid != 0) warmTid else android.os.Process.myTid()}/status").readLines()
            .firstOrNull { it.startsWith("Cpus_allowed_list") }?.substringAfter(':')?.trim() ?: "?"
    } catch (_: Exception) { "?" }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { PipelineWarmup.refusedFile(applicationContext, second).delete(); PipelineWarmup.askedFile(applicationContext, second).delete() } catch (_: Exception) {}
        if (intent?.getBooleanExtra(PipelineWarmup.EXTRA_LIBRARY, false) == true && !PipelineWarmup.GameMark.free(PipelineWarmup.gameUpFile(applicationContext))) {
            JLog.i(TAG, "pipeline ${if (second) "second-driver " else ""}warm-up: the library asked for it and a game is up: nothing built")
            if (worker == null) stopSelf(startId) // not when a game start has asked for it too: that one comes next
            return START_NOT_STICKY
        }
        synchronized(this) {
            if (worker == null) own = PipelineWarmup.Own.of(intent?.getStringExtra(PipelineWarmup.EXTRA_OWN))
            if (worker == null) target = intent?.getStringExtra(PipelineWarmup.EXTRA_GAME).takeIf { own == null && !second }
            if (worker == null) worker = Thread({ runOnce() }, "j64-warm").apply { start() }
        }
        return START_NOT_STICKY
    }

    /** Stopped (a game starting, or Android): the process ends at once, compiles and all; nothing half-written stays. */
    override fun onDestroy() {
        if (worker?.isAlive == true) {
            try { PipelineWarmup.progressFile(applicationContext, second).delete() } catch (_: Exception) {}
            JLog.i(TAG, "pipeline ${if (second) "second-driver " else ""}warm-up: stopped before the end")
            JLog.flush()
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        super.onDestroy()
        if (worker == null) { JLog.flush(); android.os.Process.killProcess(android.os.Process.myPid()) } // nothing built: an empty process would look like one that comes up
    }

    private fun runOnce() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        warmTid = android.os.Process.myTid()
        if (boosted) boost(true) // the game start bound before this thread ran
        val ctx = applicationContext
        val own = own
        // One read for the key and for what is built (PipelineWarmup.Picked).
        val picked = PipelineWarmup.picked(ctx); val games = if (second) PipelineWarmup.ruleGames(ctx) else emptyList()
        val key = if (second) PipelineWarmup.secondKey(ctx, picked, games) else PipelineWarmup.key(ctx, picked, own)
        lineKey = key
        if (own == null && !second && target == null) gameLists = -1
        // A stop request left by an earlier game start isn't this run's.
        try { PipelineWarmup.stopFile(ctx, second).delete() } catch (_: Exception) {}
        // The progress line for a game start that waits (PipelineWarmup.running), until the result is written.
        val progress = Thread({
            progressTid = android.os.Process.myTid()
            val file = PipelineWarmup.progressFile(ctx, second); val tmp = File(file.path + ".tmp")
            val pid = android.os.Process.myPid()
            val stop = PipelineWarmup.stopFile(ctx, second)
            var stopSent = false; var stopSeen = false
            val startAt = System.currentTimeMillis()
            val samples = ArrayDeque<Pair<Long, Int>>() // (wall ms, built), the last WINDOW_MS and one before it
            try {
                while (!Thread.currentThread().isInterrupted) {
                    // Sent once the core is loaded (warmPipelines finds the export); until then, or with a core without it,
                    // the ask waits here and the game screen ends the process after its grace time.
                    if (!stopSent && stop.exists()) {
                        stopSent = NativeBridge.warmStop()
                        if (stopSent || !stopSeen) JLog.i(TAG, "pipeline warm-up: a game start asked it to stop early${if (stopSent) "" else " (no core loaded yet, or one that can't)"}")
                        stopSeen = true
                    }
                    val raw = NativeBridge.warmProgress()
                    val v = if (raw == -1L) 0L else raw
                    // bit 63: the stop ask's checkpoint is saved, so this process ends now with what was built (the builds
                    // still in flight would hold the game's start for seconds on a slow GPU); no result line: not done.
                    if (stopSent && v < 0) {
                        JLog.i(TAG, "pipeline warm-up: stopped early for a game start, the cache saved at ${v and 0xffffffffL} of ${(v ushr 32) and 0x7fffffffL}; ending")
                        try { file.delete(); stop.delete() } catch (_: Exception) {}
                        android.os.Process.killProcess(pid)
                    }
                    val nowMs = System.currentTimeMillis(); val built = (v and 0xffffffffL).toInt()
                    samples.addLast(nowMs to built)
                    while (samples.size > 1 && nowMs - samples[1].first >= PipelineWarmup.WINDOW_MS) samples.removeFirst()
                    val (wAt, wBuilt) = samples.first()
                    tmp.writeText("$pid $nowMs $built ${(v ushr 32) and 0x7fffffffL} $warmDriver $warmScale $startAt $wBuilt ${nowMs - wAt} ${own ?: "-"} $lineKey $gameLists\n")
                    tmp.renameTo(file)
                    Thread.sleep(PipelineWarmup.PROGRESS_MS)
                }
            } catch (_: InterruptedException) {} catch (_: Exception) {}
        }, "j64-warm-prog").apply { isDaemon = true; start() }
        val result = try { warm(ctx, picked, games, key) } catch (e: Throwable) { JLog.w(TAG, "pipeline warm-up failed: $e"); Result(null, -99, 0, "exception") }
        // A result line for the tests and the next kick: "<key> <uuid|none> <rc> <ms> <what>", and " retried" on a
        // failure that follows a failure for the same key (PipelineWarmup.doneLine: one retry, then done)
        // Stopped early for a game start: what was built is in the cache file, but the run isn't done, so no result
        // line (the next library kick runs it again and builds the rest; the cache it reads keeps what is there).
        if (result.rc == PipelineWarmup.RC_STOPPED) JLog.i(TAG, "pipeline warm-up: stopped early for a game, built pipelines saved; the next kick finishes it")
        else if (listsLeft && result.rc >= 0) JLog.i(TAG, "pipeline warm-up: built without every list; the next kick gets the rest")
        else if (othersLeft > 0 && result.rc >= 0 && result.uuid != null) {
            val line = "${PipelineWarmup.keptKey(key, result.tested, result.mainDriver)} ${result.uuid} $target"
            val file = PipelineWarmup.gameDoneFile(ctx)
            PipelineWarmup.writeWhole(file, PipelineWarmup.withGameDone(try { file.readLines() } catch (_: Exception) { emptyList() }, line).joinToString("\n", postfix = "\n"))
            JLog.i(TAG, "pipeline warm-up: this start's own part is built; $othersLeft other games' lists wait for the next library kick")
        } else try {
            val file = PipelineWarmup.doneFile(ctx, second)
            val kept = PipelineWarmup.keptKey(key, result.tested, result.mainDriver)
            val again = result.rc < 0 && if (own != null) PipelineWarmup.ownDoneLines(ctx).any { PipelineWarmup.failedBefore(it, kept) }
                else PipelineWarmup.failedBefore(file.takeIf { it.isFile }?.readText(), kept)
            val line = "$kept ${result.uuid ?: "none"} ${result.rc} ${result.ms} ${result.what}${if (again) " " + PipelineWarmup.RETRIED else ""}"
            if (own == null) file.writeText("$line\n")
            else PipelineWarmup.writeWhole(PipelineWarmup.ownDoneFile(ctx), PipelineWarmup.withOwnDone(PipelineWarmup.ownDoneLines(ctx), line).joinToString("\n", postfix = "\n"))
            if (result.rc < 0) JLog.w(TAG, "pipeline warm-up: rc ${result.rc}, ${if (again) "failed again: not retried until the setup changes" else "retried at the next library kick"}")
        } catch (_: Exception) {}
        // The result is kept: a game start waiting for it (MainActivity's warm gate) sees the line go and the process end.
        progress.interrupt()
        try { progress.join(500) } catch (_: Exception) {}
        try { PipelineWarmup.progressFile(ctx, second).delete() } catch (_: Exception) {}
        try { PipelineWarmup.stopFile(ctx, second).delete() } catch (_: Exception) {}
        // The main warm-up done: the second-driver one next, when the library has rule games (it decides there whether
        // one applies on this GPU). Not after an early stop: a game is starting, and the next kick carries on. Asked for as
        // the library's, so it builds nothing when a game is up by now (one that waited for this warm-up, or one just started).
        if (!second && own == null && result.rc != PipelineWarmup.RC_STOPPED) PipelineWarmup.kickSecond(ctx, library = true)
        stopSelf()
        JLog.flush()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private class Result(val uuid: String?, val rc: Int, val ms: Long, val what: String, val tested: Boolean = false,
                         val mainDriver: String? = null)

    private fun warm(ctx: Context, picked: PipelineWarmup.Picked, games: List<String>, key: String): Result {
        val t0 = android.os.SystemClock.elapsedRealtime()
        fun none(why: String): Result { JLog.i(TAG, "pipeline warm-up: nothing to do ($why)"); return Result(null, 2, 0, why.replace(' ', '_')) }
        val own = own
        val pickedRenderer = own?.renderer ?: picked.renderer
        val pickedDriver = own?.driver ?: picked.driver
        if (pickedRenderer == "gliden64") return none("GLideN64 picked")
        val step = (if (own != null) ResStep.of(own.step) else null) ?: picked.step
        if (own != null) JLog.i(TAG, "pipeline warm-up: for a game's own setup ($own)")
        val upscale = step.whole
        // As MainActivity.setupGpu: the system driver's GPU, Auto's driver (or Settings' bundled pick), the same switches.
        for (st in GpuRules.beforeDriver(Build.MODEL)) if (!st.coreOption) android.system.Os.setenv(st.key, st.value, true)
        val kgsl = try { File("/sys/class/kgsl/kgsl-3d0/gpu_model").readText().trim().takeIf { it.isNotEmpty() } } catch (_: Exception) { null }
        var probed = NativeBridge.probeVulkan(false)
        val system = parse(probed) ?: return none("no Vulkan")
        val systemFamily = GpuRules.family(system.vendor, system.name, kgsl)
            .copy(rk3568 = GpuRules.rk3568(if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null, system.vulkan13))
        // Written whole (temp file + rename): the game screen may read it in another process meanwhile.
        PipelineWarmup.noteFamilyIn(PipelineWarmup.familyFile(ctx), GpuRules.familyKey(systemFamily))
        val cpuLse = CpuFeatures.lse()
        val pageSize = try { android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE) } catch (_: Exception) { 4096L }
        val chain = GpuRules.chain(systemFamily, Build.VERSION.SDK_INT, upscale, pageSize, cpuLse).value
        val auto = GpuRules.autoDriver(systemFamily, upscale).value
        // Settings' pick as MainActivity reads it: "bundled" is Auto's Turnip (else Gen8), then the failure map and the
        // CPU and Android checks for that id. A pick that failed or can't run here warms what the game will run instead:
        // the driver Auto last ran here unless it is the pick, else Auto's (Mobile 10).
        val pickId: String? = when (val v = pickedDriver) {
            "auto", "" -> null
            "bundled" -> auto.id.takeIf { auto != GpuRules.Driver.SYSTEM } ?: "turnip"
            else -> { if (v.startsWith(UserDriver.PREFIX)) return none("a driver added by the user"); v }
        }
        val mainDriver = picked.driver(pickId, auto, chain, GpuRules.tested(systemFamily), cpuLse, Build.VERSION.SDK_INT, systemFamily)
        lineKey = PipelineWarmup.keptKey(key, GpuRules.tested(systemFamily), mainDriver.id)
        // The second warm-up: the driver a rule game runs, as MainActivity.setupGpu picks it (Driver and Renderer on Auto,
        // a GPU we test, the rule's driver bundled), when it isn't the main warm-up's.
        val driver = if (!second) mainDriver else {
            if (pickId != null || pickedRenderer !in setOf("auto", "")) return none("Settings pick the driver or renderer, no rule applies")
            if (!GpuRules.tested(systemFamily)) return none("no game rules on this GPU")
            val ruled = games.mapNotNull { GpuRules.gameDriver(it, systemFamily)?.value }.distinct()
                .filter { it != mainDriver && (it.asset?.let { a -> BundledDriverFile.get(ctx, a) != null } ?: true) }
            ruled.firstOrNull()?.also { JLog.i(TAG, "pipeline second-driver warm-up: ${it.id} for ${games.count { m -> GpuRules.gameDriver(m, systemFamily)?.value == it }} rule game(s), the main warm-up's is ${mainDriver.id}") }
                ?: return none("no rule game needs another driver on ${GpuRules.familyKey(systemFamily)}")
        }
        var custom: Probe? = null
        val asset = driver.asset
        if (asset != null) {
            val lib = BundledDriverFile.get(ctx, asset) ?: return none("driver not bundled")
            val tmp = File(ctx.cacheDir, "gpu_tmp_warm").apply { mkdirs() }
            NativeBridge.setVulkanDriver("${lib.parent}/", lib.name, "${ctx.applicationInfo.nativeLibraryDir}/", "${tmp.absolutePath}/")
            probed = NativeBridge.probeVulkan(true)
            custom = parse(probed) ?: return none("driver does not load")
        }
        InterpGpu.remember(ctx, pickedDriver, probed, NativeBridge.computeGroupLimit(custom != null))
        val gpu = custom ?: system
        val family = GpuRules.family(gpu.vendor, gpu.name, kgsl)
        ResTop.remember(ctx, if (custom == null) GpuRules.Driver.SYSTEM.id else driver.id, family, gpu.rangeMb, upscale.takeIf { !second && pickId == null }, systemFamily.rk3568)
        val cpuinfo = try { File("/proc/cpuinfo").readText() } catch (_: Exception) { null }
        val renderer = GpuRules.autoRenderer(system.vk11, system.parallel, custom != null, family, GpuRules.littleCoresOnly(cpuinfo), upscale)
        if (renderer.value != "parallel" && pickedRenderer != "parallel") return none("GLideN64 on this GPU")
        val settings = GpuSwitches.apply(GpuRules.settings(family, GpuRules.littleCoresOnly(cpuinfo), GammaOsNano.prop("ro.board.platform"),
            VideoKey.refreshRate, upscale, GpuRules.equalCores(cpuinfo), custom != null && driver == GpuRules.Driver.MALISX2), GpuSwitches.cached(ctx), family)
        for (st in settings) if (!st.coreOption) android.system.Os.setenv(st.key, st.value, true)
        // A pack draws with both ordinary and replacement shaders. Start the two
        // general replacement builds alongside Global's, before a launch can
        // interrupt the library's queue of individual setups.
        PipelineWarmup.packMode(own) { runCatching { !TexPackStore(ctx).index().isNullOrEmpty() }.getOrDefault(false) }
            ?.let { android.system.Os.setenv("N64_WARM_TEXPACK", it, true) }
        // Debug: files/dev_warm_env (KEY=VALUE lines) for the warm-up's core, e.g. N64_RDP_COMPILE_LOG=1 to log each build
        // with its thread (scaling 04, 08, 11: duplicate builds, the depth record on Mali, when the helpers start).
        if (com.joeysretro.joey64.BuildConfig.DEBUG) try {
            File(ctx.filesDir, "dev_warm_env").readLines().map { it.trim() }.filter { '=' in it && !it.startsWith("#") }
                .forEach { android.system.Os.setenv(it.substringBefore('='), it.substringAfter('='), true) }
        } catch (_: Exception) {}
        val core = listOf("libjoey64_libretro_android.so", "libmupen64plus_next_libretro_android.so")
            .map { File(ctx.applicationInfo.nativeLibraryDir, it) }.firstOrNull { it.exists() } ?: return none("no core")
        val list = File(PipelineWarmup.dir(ctx), "common.bin")
        val common = try { ctx.assets.open(PipelineWarmup.LIST_ASSET).use { i -> list.outputStream().use { i.copyTo(it) } }; list.absolutePath } catch (_: Exception) { null }
        // Then the library's per-game records for this GPU class (PipelineRecords): this class's lists of the library's
        // games are fetched here, where the driver, GPU and scale are known; a failed fetch warms with what is kept.
        val active = GpuRules.effectiveUpscale(step, family, custom != null, driver, gpu.rangeMb)
        val cls = PipelineRecords.gpuClass(driver.id, family, active)
        val fetch = Thread({ try { if (own?.pack != true) PipelineRecords.fetchFor(ctx, cls, target) } catch (e: Exception) { JLog.w(TAG, "pipeline records: $e") } }, "j64-lists").apply { isDaemon = true; start() }
        listsLeft = !PipelineWarmup.listsWait({ fetch.join(50); fetch.isAlive }, { boosted }, android.os.SystemClock::elapsedRealtime)
        if (listsLeft) JLog.i(TAG, "pipeline records: still downloading after ${PipelineWarmup.LISTS_GAME_MS} ms of a game start's wait; going on without the rest")
        // (the lists name the stock rasterizer's variants, which a pack's play never draws with)
        val lists = if (own?.pack == true) emptyList() else PipelineRecords.listsFor(ctx, cls, target)
        if (target != null) othersLeft = PipelineRecords.others(ctx, cls, target!!) else gameLists = if (own == null && !second) lists.size else 0
        val listPath = (listOfNotNull(common) + lists.map { it.absolutePath }).joinToString(":").ifEmpty { null }
        warmDriver = driver.id; warmScale = active.packed
        // Debug: N64_WARM_HELPERS=<n> in files/dev_warm_env sets the helper count (thread-count sweep, shader-prep idea 4).
        val devHelpers = if (com.joeysretro.joey64.BuildConfig.DEBUG) android.system.Os.getenv("N64_WARM_HELPERS")?.toIntOrNull() else null
        val helpers = devHelpers?.coerceIn(0, 7) ?: (Runtime.getRuntime().availableProcessors() / 2 - 1).coerceIn(0, 3)
        JLog.i(TAG, "pipeline warm-up: ${driver.id} on ${gpu.name}, ${active.label}, requested=${step.label} rangeMB=${gpu.rangeMb}, list ${if (common != null) list.length() / 88 else 0}, ${lists.size} game lists${if (target != null) " for this start alone, $othersLeft left" else ""} ($cls, ${lists.sumOf { it.length() }} bytes), $helpers helpers")
        // force: a cache file already there (games played, or a warm-up at another resolution) is read and added to, not
        // left as it is: a resolution change after a warm-up found the file there and built nothing (Codex review 12-17).
        val out = NativeBridge.warmPipelines(core.absolutePath, PipelineWarmup.cacheFolder(ctx).absolutePath, listPath, active.packed, helpers, true)
        val rc = out.substringBefore('|').toIntOrNull() ?: -99
        val what = out.substringAfter('|')
        val uuid = Regex("uuid=([0-9a-f]{32})").find(what)?.groupValues?.get(1)
        val ms = android.os.SystemClock.elapsedRealtime() - t0
        JLog.i(TAG, "pipeline warm-up: rc $rc in $ms ms: $what")
        return Result(uuid, rc, ms, "${driver.id},${what.replace(' ', ',')}", GpuRules.tested(systemFamily), mainDriver.id)
    }

    /** probeVulkan's "vendor|major.minor|storage|range|name|driver": vendor, name, (Vulkan 1.1, can run parallel-RDP). */
    private data class Probe(val vendor: Int, val name: String, val vk11: Boolean, val parallel: Boolean, val rangeMb: Int, val vulkan13: Boolean)

    private fun parse(s: String): Probe? {
        val p = s.split('|', limit = 6).takeIf { it.size >= 5 } ?: return null
        val v = p[1].split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return null
        val vk11 = v[0] > 1 || (v[0] == 1 && v[1] >= 1)
        val storage = p[2].toIntOrNull() ?: -1
        return Probe(p[0].toIntOrNull() ?: return null, p[4], vk11, vk11 && storage >= 0, p[3].toIntOrNull() ?: 0,
            v[0] > 1 || (v[0] == 1 && v[1] >= 3))
    }

    private companion object { const val TAG = "Joey64Warm" }
}

/** Starts the warm-up's process and nothing else ([PipelineWarmup.knock]). */
open class WarmDoor : android.content.ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: android.net.Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): android.database.Cursor? = null
    override fun getType(uri: android.net.Uri): String? = null
    override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri? = null
    override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: android.net.Uri, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
}

/** [WarmDoor] for the second-driver warm-up's process. */
class Warm2Door : WarmDoor()

/** The second-driver warm-up ([PipelineWarmup.ruleGamesFile]) in its own process, :warm2. */
class PipelineWarmup2Service : PipelineWarmupService() {
    override val second = true
}
