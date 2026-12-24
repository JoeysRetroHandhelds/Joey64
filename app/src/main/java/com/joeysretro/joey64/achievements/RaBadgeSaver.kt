package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Save badges for offline, for every library game (approved 2026-12-23): after the achievement look-up the earned
 * version of each game's main set is fetched in the background, two at a time; a locked one is drawn from it
 * ([BadgeFiles.grey]). Only on an unmetered connection, never while a game runs, and never into the storage's last free
 * space. The files are the progress: a stop, or the app closing, leaves off at a file and goes on from there.
 */
object RaBadgeSaver {
    private const val TAG = "joey64ra"
    private val worker = Executors.newSingleThreadScheduledExecutor { r ->
        Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "ra-badge-saver").apply { isDaemon = true }
    }
    @Volatile private var playing = false
    @Volatile private var saver: BadgeSaver? = null
    private var next: java.util.concurrent.ScheduledFuture<*>? = null

    /** Looks for badges to fetch, now or in [delayMs]; nothing when none are missing or it can't be done now. */
    fun wake(context: Context, delayMs: Long = 0) {
        val app = context.applicationContext
        synchronized(this) {
            if (next?.isDone == false) next?.cancel(false)
            next = worker.schedule({ run(app) }, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    /** [gameId]'s page was opened: it goes before the others. */
    fun opened(context: Context, gameId: Long) { get(context.applicationContext).first(gameId); wake(context) }

    fun gameStarting() { playing = true }
    fun gameEnded(context: Context) { playing = false; wake(context, AFTER_GAME_MS) }

    private fun get(app: Context) = saver ?: synchronized(this) {
        saver ?: run {
            val db = LibraryDb.get(app)
            val files = RaBadges.files(app)
            BadgeSaver(File(File(app.filesDir, "ra"), "badges-saved.txt"), files,
                games = { db.badgeGames().map { it.gameId to it.stamp } },
                urls = { id -> db.achievementsOf(id)?.let { BadgeSaver.urls(it.first, it.second) }.orEmpty() },
                may = { !playing && RaBridge.account.value != null && RaBridge.debugCache == null && RaSettings.current(app).saveBadges && RaBadges.unmetered(app) },
                pace = { Thread.sleep(PACE_MS) }).also { saver = it }
        }
    }

    private fun run(app: Context) {
        try {
            val r = get(app).run()
            if (r.fetched > 0 || r.stopped) JLog.i(TAG, "badges in the background: ${r.fetched} fetched, ${r.done} of ${r.games} games done" + if (r.stopped) ", stopped for now" else "")
            if (r.againMs > 0) wake(app, r.againMs)
        } catch (e: Exception) { JLog.w(TAG, "badges in the background: $e") }
    }

    private const val PACE_MS = 50L
    private const val AFTER_GAME_MS = 5_000L
}

/** [RaBadgeSaver]'s pass over the library, apart from Android for tests. [ledger]: the games whose set is all here. */
internal class BadgeSaver(
    private val ledger: File, private val files: BadgeFiles, private val games: () -> List<Pair<Long, Long>>,
    private val urls: (Long) -> List<String>, private val may: () -> Boolean, private val pace: () -> Unit = {},
) {
    /** [againMs]: try again after this long (the server asked for a break, or downloads failed); 0: when something changes. */
    data class Result(val fetched: Int, val done: Int, val games: Int, val stopped: Boolean, val againMs: Long)

    private val first = LinkedHashSet<Long>()
    private var failedFor = 0L

    fun first(gameId: Long) { synchronized(first) { first.remove(gameId); first.add(gameId) } }

    fun run(): Result {
        fun ready() = may() && files.hasSpace()
        if (!ready()) return Result(0, 0, 0, stopped = false, againMs = 0)
        if (files.busyMs() > 0) return Result(0, 0, 0, stopped = false, againMs = files.busyMs())
        val list = games()
        val saved = read().filter { (id, stamp) -> list.any { it.first == id && it.second == stamp } }.toMutableMap()
        val left = list.filter { saved[it.first] != it.second }.associateTo(LinkedHashMap()) { it }
        var fetched = 0
        fun stop(againMs: Long) = Result(fetched, saved.size, list.size, stopped = true, againMs)
        while (left.isNotEmpty()) {
            if (!ready()) return stop(0)
            // The page opened last goes first.
            val id = synchronized(first) { first.lastOrNull { it in left } } ?: left.keys.first()
            for (pair in urls(id).filter { files.kept(it) == null && !files.gone(it) }.chunked(AT_ONCE)) {
                if (!ready()) return stop(0)
                val asked: List<Future<File?>> = pair.map { files.get(it, BadgeFiles.Rank.Background) }
                val got = asked.count { try { it.get(60, TimeUnit.SECONDS) != null } catch (e: Exception) { false } }
                fetched += got
                if (got < pair.count { !files.gone(it) }) {
                    if (!ready()) return stop(0) // the connection went: its return wakes this
                    failedFor = (if (failedFor == 0L) RETRY_FIRST_MS else failedFor * 2).coerceAtMost(RETRY_MOST_MS)
                    return stop(maxOf(files.busyMs(), failedFor))
                }
                failedFor = 0
                pace()
            }
            saved[id] = left.remove(id)!!
            write(saved)
        }
        return Result(fetched, saved.size, list.size, stopped = false, againMs = 0)
    }

    private fun read(): Map<Long, Long> = try {
        ledger.readLines().mapNotNull { l -> l.split(' ').let { p -> if (p.size == 2) (p[0].toLongOrNull() ?: return@let null) to (p[1].toLongOrNull() ?: return@let null) else null } }.toMap()
    } catch (e: Exception) { emptyMap() }

    private fun write(saved: Map<Long, Long>) {
        val tmp = File(ledger.path + ".tmp")
        try {
            ledger.parentFile?.mkdirs()
            tmp.writeText(saved.entries.joinToString("\n") { "${it.key} ${it.value}" })
            if (!tmp.renameTo(ledger)) { ledger.delete(); tmp.renameTo(ledger) }
        } catch (e: Exception) { tmp.delete() } // looked through again next time
    }

    companion object {
        const val AT_ONCE = 2
        private const val RETRY_FIRST_MS = 60_000L
        private const val RETRY_MOST_MS = 60 * 60_000L

        /** The game's icon and its main set's badges, the earned version of each. */
        fun urls(gameJson: String, listJson: String): List<String> = try {
            val game = JSONObject(gameJson)
            val main = game.optJSONArray("sets")?.optJSONObject(0)?.optInt("id")
            val list = JSONArray(listJson)
            val out = LinkedHashSet<String>()
            out += game.optString("badge")
            for (i in 0 until list.length()) {
                val a = list.optJSONObject(i) ?: continue
                if (a.optInt("id") == RaAchievement.WARNING_ID || a.optInt("sectionType") == RaAchievement.UNOFFICIAL) continue
                if (main == null || a.optInt("set") == main) out += a.optString("badge")
            }
            out.filter { it.isNotEmpty() }
        } catch (e: org.json.JSONException) { emptyList() }
    }
}
