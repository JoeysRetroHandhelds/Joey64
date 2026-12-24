package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The progress cache (decided by 2026-11-04): while a game runs, what rc_client knows about
 * its set (the game summary and every achievement with its measured progress) is kept in the
 * library's `ra_sets`, replaced each time. The Achievements pages read it when no game runs, so
 * the bars there are from the last session (stale if the game later resets a counter). Kept when
 * the game loads, a moment after an unlock or a progress change, and when the game is left
 * ([keepNow], from onPause, while rc_client still has the game).
 */
class RaCache(context: Context) : RaBridge.Listener {
    private val app = context.applicationContext
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ra-cache").apply { isDaemon = true } }
    private var pending: ScheduledFuture<*>? = null

    override fun onEvent(event: JSONObject) {
        when (event.optString("event")) {
            "gameLoaded" -> later(0)
            "unlocked", "gameCompleted", "progressHide", "reset" -> later(DELAY_MS)
        }
    }

    @Synchronized
    private fun later(ms: Long) {
        pending?.cancel(false)
        pending = try { worker.schedule({ keep() }, ms, TimeUnit.MILLISECONDS) } catch (e: Exception) { null }
    }

    /** Keeps it now and waits for that (the game is being left). */
    fun keepNow() {
        try { worker.submit { keep() }.get(2, TimeUnit.SECONDS) } catch (e: Exception) { JLog.w(TAG, "progress cache: not kept in time ($e)") }
    }

    fun stop() { RaBridge.listeners.remove(this); worker.shutdown() }

    private fun keep() {
        try {
            val game = JSONObject(RaBridge.gameInfo().takeIf { it != "null" } ?: return)
            val hash = game.optString("hash").ifEmpty { return }
            val list = RaBridge.achievementList()
            if (!LibraryDb.get(app).saveAchievements(hash, game, list)) JLog.i(TAG, "progress cache: ${game.optString("title")} isn't in the library")
        } catch (e: Exception) {
            JLog.e(TAG, "progress cache: $e")
        }
    }

    companion object {
        /** The kept set with [id] unlocked at [atMs] (a game started offline, where rc_client has none); null when there's nothing to change. */
        fun earned(gameJson: String, listJson: String, id: Int, atMs: Long): Pair<JSONObject, String>? {
            val game = JSONObject(gameJson); val list = org.json.JSONArray(listJson)
            val a = (0 until list.length()).map { list.getJSONObject(it) }.firstOrNull { it.optInt("id") == id } ?: return null
            if (a.optInt("unlocked") != 0) return null
            mark(game, a, 1, atMs)
            return game to list.toString()
        }

        /** Row [a] of [game]'s list becomes [now] (rc_client's bits; 0 locked), and the game's and its set's counts follow. */
        private fun mark(game: JSONObject, a: JSONObject, now: Int, atMs: Long) {
            val was = a.optInt("unlocked")
            a.put("unlocked", now)
            if ((was != 0) == (now != 0)) return
            a.put("state", if (now != 0) 2 else 1).put("unlockTime", if (now != 0) atMs / 1000 else 0)
            // Unofficial ones keep their place in the list and are in no count.
            if (a.optInt("sectionType") == RaAchievement.UNOFFICIAL || a.optInt("category") == 2) return
            val bucket = if (now != 0) RaAchievement.UNLOCKED else RaAchievement.LOCKED
            a.put("bucket", bucket).put("section", if (now != 0) "Unlocked" else "Locked").put("sectionType", bucket)
            if (a.optInt("id") == RaAchievement.WARNING_ID) return
            val step = if (now != 0) 1 else -1
            fun count(o: JSONObject) {
                o.put("unlocked", (o.optInt("unlocked") + step).coerceAtLeast(0))
                    .put("pointsUnlocked", (o.optInt("pointsUnlocked") + step * a.optInt("points")).coerceAtLeast(0))
                if (step < 0) {
                    o.put("completed", 0)
                    if (a.optInt("type") >= PROGRESSION) o.put("beaten", 0)
                }
            }
            val sets = game.optJSONArray("sets")
            val main = sets?.optJSONObject(0)
            // rc_client's game summary counts the main set, a look-up's every set.
            if (main == null || main.optInt("id") == a.optInt("set") || main.optInt("achievements") != game.optInt("achievements")) count(game)
            sets?.let { s -> (0 until s.length()).map { s.getJSONObject(it) }.firstOrNull { it.optInt("id") == a.optInt("set") }?.let(::count) }
        }

        /**
         * The kept set with the account's own unlocks ([earned], [hardcore] of them in Hardcore); null when nothing changes.
         * The unlocks request is for the main set's game, so a subset's achievements only gain from it.
         */
        fun answered(gameJson: String, listJson: String, earned: Set<Int>, hardcore: Set<Int>): Pair<JSONObject, String>? {
            val main = JSONObject(gameJson).optJSONArray("sets")?.optJSONObject(0)?.optInt("id")
            return changed(gameJson, listJson) { a, was ->
                val id = a.optInt("id")
                val now = if (id in hardcore) 3 else if (id in earned) 1 else 0
                if (id == RaAchievement.WARNING_ID || (main != null && a.optInt("set") != main)) was or now else now
            }
        }

        /** The kept set with [id] as [now] (0 locked), for an unlock RetroAchievements refused; null when it already is. */
        fun put(gameJson: String, listJson: String, id: Int, now: Int): Pair<JSONObject, String>? =
            changed(gameJson, listJson) { a, was -> if (a.optInt("id") == id) now else was }

        /** The kept set with [id], which RetroAchievements took, earned at [atMs]; null when it already is. */
        fun taken(gameJson: String, listJson: String, id: Int, hardcore: Boolean, atMs: Long): Pair<JSONObject, String>? =
            changed(gameJson, listJson, atMs, id) { a, was -> if (a.optInt("id") == id) was or (if (hardcore) 3 else 1) else was }

        private fun changed(gameJson: String, listJson: String, atMs: Long = 0L, dateOf: Int = 0, value: (JSONObject, Int) -> Int): Pair<JSONObject, String>? {
            val game = JSONObject(gameJson); val list = org.json.JSONArray(listJson)
            var any = false
            for (i in 0 until list.length()) {
                val a = list.optJSONObject(i) ?: continue
                val was = a.optInt("unlocked"); val now = value(a, was)
                // One a look-up put in while it still waited has no date yet.
                val dated = atMs > 0 && a.optInt("id") == dateOf && now != 0 && a.optLong("unlockTime") == 0L
                if (now == was && !dated) continue
                mark(game, a, now, atMs)
                if (dated) a.put("unlockTime", atMs / 1000)
                any = true
            }
            return if (any) game to list.toString() else null
        }

        /** A list as it's shown: [waiting], the account's unlocks not sent yet, are earned and say so ([RaAchievement.waiting]). */
        internal fun withWaiting(gameJson: String, listJson: String, waiting: List<RaUnlockQueue.Unlock>): Pair<String, String> {
            if (waiting.isEmpty()) return gameJson to listJson
            val game = JSONObject(gameJson); val list = org.json.JSONArray(listJson)
            for (i in 0 until list.length()) {
                val a = list.optJSONObject(i) ?: continue
                val u = waiting.firstOrNull { it.id == a.optInt("id") } ?: continue
                mark(game, a, a.optInt("unlocked") or (if (u.hardcore) 3 else 1), u.atMs)
                if (a.optLong("unlockTime") == 0L) a.put("unlockTime", u.atMs / 1000)
                a.put("waiting", true)
            }
            return game.toString() to list.toString()
        }

        /** rc_client's types from here on count for beating the game (1 is Missable, 2 Progression, 3 Win condition). */
        private const val PROGRESSION = 2

        private const val TAG = "joey64ra"
        private const val DELAY_MS = 2_000L
    }
}
