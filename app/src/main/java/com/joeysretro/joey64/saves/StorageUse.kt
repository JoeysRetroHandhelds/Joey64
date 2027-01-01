package com.joeysretro.joey64.saves

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.MainActivity
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.storage.DataFolderMove
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DataMover
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.raw
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.video.PipelineWarmup
import com.joeysretro.joey64.video.TexPackStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Settings › Saves › Storage (storage mockup 2026-12-26): what Joey64 keeps on the device, by kind. Counted on one slow thread
 * of its own, in parts, so the page shows what's known while the rest is still counted: a picked data folder on an SD card with
 * thousands of files takes seconds. ROMs aren't counted, Joey64 only reads them. The one thing [clearShaders] deletes is the
 * prepared shaders, which are made again by themselves.
 */
object StorageUse {
    private const val TAG = "Joey64Storage"

    enum class Kind { TexturePacks, States, Screenshots, BoxArt, Shaders, Badges, Backups, Saves, Other }

    /** [sizes] so far; [done] once everything is counted. [parts]: a kind's biggest games or packs, the biggest first. */
    data class Use(val sizes: Map<Kind, Long>, val parts: Map<Kind, List<Pair<String, Long>>>, val free: Long, val done: Boolean, val incomplete: Boolean = false) {
        val total get() = sizes.values.sum()
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "joey64-storage")
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val _use = MutableStateFlow<Use?>(null)
    val use: StateFlow<Use?> = _use
    private var job: kotlinx.coroutines.Job? = null

    /** The last whole count's total, from the start before too; null: never counted. */
    fun lastTotal(ctx: Context): Long? = prefs(ctx).getLong("total", -1).takeIf { it >= 0 }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("storage_use", Context.MODE_PRIVATE)

    /** Counts again in the background; what's shown stays until the new count is whole. One at a time. */
    @Synchronized fun count(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            val began = System.currentTimeMillis()
            val tally = Tally()
            var titles = emptyMap<String, String>()
            try {
                val before = _use.value?.takeIf { it.done }
                titles = names(app)
                fun out(done: Boolean) = Use(tally.sizes(), tally.parts(titles), app.filesDir.usableSpace, done)
                own(app).forEach { root -> walk(root) { path, size -> if (!isActive) throw InterruptedException(); tally.add(path, size) } }
                packs(app, tally)
                if (before == null) _use.value = out(false)
                val space = DataFolders.current(app).space.raw()
                if (DataFolders.treeUri(app) != null) for (dir in PICKED) {
                    walk(space, listOf(dir)) { path, size -> if (!isActive) throw InterruptedException(); tally.addPicked(path, size) }
                    if (before == null) _use.value = out(false)
                }
                val whole = out(true)
                _use.value = whole
                prefs(app).edit().putLong("total", whole.total).apply()
                JLog.i(TAG, "counted ${tally.files} files, ${whole.total shr 20} MB, in ${System.currentTimeMillis() - began} ms: " + whole.sizes.entries.joinToString { "${it.key} ${it.value shr 10} KB" })
            } catch (e: InterruptedException) { throw kotlinx.coroutines.CancellationException("stopped") }
            catch (e: Exception) {
                JLog.w(TAG, "count stopped: $e")
                _use.value = tally.interrupted(titles, _use.value?.free ?: 0L)
            }
        }
    }

    /** Joey64's own folders in a picked data folder. Nothing else in it is Joey64's to count. */
    private val PICKED = DataKind.entries.map { it.dir } + listOf("settings", "drivers")

    /** The app's own folders: its private one and the one on the shared storage. */
    private fun own(ctx: Context) = listOfNotNull(ctx.dataDir, ctx.getExternalFilesDir(null)?.parentFile)

    private fun walk(root: File, each: (List<String>, Long) -> Unit) {
        fun go(dir: File, at: List<String>) {
            for (f in dir.listFiles().orEmpty()) {
                val path = at + f.name
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                if (f.isDirectory) go(f, path) else each(path, f.length())
            }
        }
        go(root, emptyList())
    }

    private fun walk(space: FileSpace, dir: List<String>, each: (List<String>, Long) -> Unit) {
        for (e in space.list(dir)) if (e.isDir) walk(space, dir + e.name, each) else each(dir + e.name, maxOf(0, e.size))
    }

    /** The packs' own sizes, by the names their page shows. */
    private fun packs(ctx: Context, tally: Tally) {
        val store = TexPackStore(ctx)
        for (p in store.index().orEmpty()) {
            val made = store.convDir(p).listFiles().orEmpty().sumOf { it.length() } + (if (p.kept != null) p.size else 0)
            if (made > 0) tally.name(Kind.TexturePacks, p.shown, made)
        }
    }

    /** A save name's game, as the library shows it. */
    private fun names(ctx: Context): Map<String, String> = try {
        val db = LibraryDb.get(ctx)
        val games = db.libraryGames().associateBy { it.id }
        db.gameFileNames().mapNotNull { (id, file) -> games[id]?.let { g -> GameStates.saveNameOf(file) to (g.ownName ?: LibraryArrange.fileTitle(LibraryArrange.tidyTitle(g.title))) } }.toMap()
    } catch (e: Exception) { JLog.w(TAG, "names: $e"); emptyMap() }

    /** The sums, by kind and by game. Pure, so StorageUseTest checks what counts as what. */
    internal class Tally {
        private val sums = LongArray(Kind.entries.size)
        private val games = HashMap<Kind, HashMap<String, Long>>()
        private val named = HashMap<Kind, HashMap<String, Long>>()
        var files = 0; private set

        /** A file in the app's own storage, by its path from there ("files", "states", ...). */
        fun add(path: List<String>, size: Long) = put(kindOf(path), if (path.firstOrNull() == "files") path.drop(1) else emptyList(), size)
        /** A file in a picked data folder. */
        fun addPicked(path: List<String>, size: Long) = put(kindOf(listOf("files") + path), path, size)

        private fun put(kind: Kind, path: List<String>, size: Long) {
            files++
            sums[kind.ordinal] += size
            gameOf(path)?.let { g -> games.getOrPut(kind) { HashMap() }.merge(g, size, Long::plus) }
        }

        fun name(kind: Kind, name: String, size: Long) { named.getOrPut(kind) { HashMap() }.merge(name, size, Long::plus) }

        fun interrupted(titles: Map<String, String>, free: Long) =
            Use(sizes().filterValues { it > 0L }, parts(titles), free, done = false, incomplete = true)

        fun sizes(): Map<Kind, Long> = Kind.entries.associateWith { sums[it.ordinal] }
        fun parts(names: Map<String, String>): Map<Kind, List<Pair<String, Long>>> {
            val out = named.mapValuesTo(HashMap()) { HashMap(it.value) }
            for ((kind, by) in games) for ((save, size) in by)
                out.getOrPut(kind) { HashMap() }.merge(names[save] ?: LibraryArrange.fileTitle(LibraryArrange.tidyTitle(save)), size, Long::plus)
            return out.mapValues { (_, by) -> by.map { it.key to it.value }.sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first }) }
        }
    }

    internal fun kindOf(path: List<String>): Kind {
        if (isShaders(path)) return Kind.Shaders
        if (path.firstOrNull() != "files") return Kind.Other
        return when (path.getOrNull(1)) {
            "textures" -> Kind.TexturePacks
            "video" -> if (path.getOrNull(2) == "texpacks") Kind.TexturePacks else Kind.Other
            // The state ring is Joey64's own scratch, not a state of the player's.
            "states" -> if (path.getOrNull(2) == "ring") Kind.Other else Kind.States
            "slotsave", "quitsave", "recovery" -> Kind.States
            "screenshots" -> Kind.Screenshots
            "boxart" -> Kind.BoxArt
            "ra" -> if (path.getOrNull(2) == "badges") Kind.Badges else Kind.Other
            "backups" -> Kind.Backups
            "saves" -> Kind.Saves
            else -> Kind.Other
        }
    }

    /** The core's names: one for each driver, the one from before there were several, and a write on its way. */
    private val PIPELINES = Regex("""parallel-rdp-pipeline-cache(-[0-9A-Fa-f]+)?\.bin(\.tmp)?""")

    /** The prepared shaders: the core's file for each driver, and the ones made of a RetroArch preset. */
    internal fun isShaders(path: List<String>): Boolean =
        (path.size == 4 && path.subList(0, 3) == listOf("files", "system", "Mupen64plus") && PIPELINES.matches(path[3])) ||
            (path.size > 2 && path[0] == "cache" && path[1] == "librashader")

    private val STATE = Regex("""^(.+)\.state(\d*|\.auto\d*)(\.(png|json|png\.json))?$""")
    private val SHOT = Regex("""^(.+)-\d{6}-\d{6}(-\d+)?\.png$""")

    /** The save name a state's or a screenshot's file is for; null: none of a game's. */
    internal fun gameOf(path: List<String>): String? = when (path.firstOrNull()) {
        "states" -> path.last().let { STATE.matchEntire(it)?.groupValues?.get(1) }
        "slotsave", "quitsave" -> path.getOrNull(1).takeIf { path.size > 2 }
        "recovery" -> path.getOrNull(2).takeIf { path.size > 3 && path[1] == "games" }
        "screenshots" -> SHOT.matchEntire(path.last())?.groupValues?.get(1)
        else -> null
    }

    enum class Clear { Done, InPlay, Preparing }

    /** Whether the prepared shaders can go now: not under a game (one may run behind the library), and not while they're being made. */
    fun canClear(ctx: Context): Clear = when {
        MainActivity.gameRunning -> Clear.InPlay
        PipelineWarmup.running(ctx) != null || PipelineWarmup.running(ctx, second = true) != null || PipelineWarmup.starting(ctx) -> Clear.Preparing
        else -> Clear.Done
    }

    /** Deletes the prepared shaders; the library has them made again, and so does each game's next start. The bytes freed with it. */
    suspend fun clearShaders(context: Context): Pair<Clear, Long> = kotlinx.coroutines.withContext(worker) {
        val app = context.applicationContext
        canClear(app).let { if (it != Clear.Done) return@withContext it to 0L }
        // No game starts while they go.
        if (!DataFolderMove.beginChange()) return@withContext Clear.InPlay to 0L
        synchronized(PipelineWarmup.starts) { clearing = true }
        try {
            canClear(app).let { if (it != Clear.Done) return@withContext it to 0L }
            var freed = 0L
            val pipelines = own(app, PipelineWarmup.cacheFolder(app))
            for (f in pipelines)
                if (f.isFile && isShaders(listOf("files", "system", "Mupen64plus", f.name))) { val n = f.length(); if (f.delete()) freed += n }
            val libra = File(app.cacheDir, "librashader").takeIf { inPlace(app, it) }
            // Files only, never through a link; the folders stay.
            if (libra != null) walk(libra) { path, size -> if (File(libra, path.joinToString("/")).delete()) freed += size }
            // What's left is counted, not taken for nothing.
            var left = 0L
            for (f in pipelines) if (isShaders(listOf("files", "system", "Mupen64plus", f.name))) left += f.length()
            if (libra != null) walk(libra) { _, size -> left += size }
            JLog.i(TAG, "prepared shaders cleared: ${freed shr 10} KB, ${left shr 10} KB left")
            _use.value = _use.value?.let { u -> u.copy(sizes = u.sizes + (Kind.Shaders to left), free = app.filesDir.usableSpace) }
            Clear.Done to freed
        } finally { clearing = false; DataFolderMove.endChange() }
    }

    /** Whether [dir] is where its name says, inside the app's own storage: no link on the way. */
    private fun inPlace(ctx: Context, dir: File): Boolean = try {
        dir.canonicalFile == File(ctx.dataDir.canonicalFile, dir.relativeTo(ctx.dataDir).path)
    } catch (_: Exception) { false }

    private fun own(ctx: Context, dir: File) = if (inPlace(ctx, dir)) dir.listFiles().orEmpty().filter { !java.nio.file.Files.isSymbolicLink(it.toPath()) } else emptyList()

    /** While they're deleted nothing makes new ones ([PipelineWarmup.kick]). */
    @Volatile var clearing = false
        private set
}
