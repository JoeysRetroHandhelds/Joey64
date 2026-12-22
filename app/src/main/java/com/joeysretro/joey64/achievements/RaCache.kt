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
            a.put("unlocked", 1).put("state", 2).put("unlockTime", atMs / 1000).put("bucket", RaAchievement.UNLOCKED)
                .put("section", "Unlocked").put("sectionType", RaAchievement.UNLOCKED)
            fun count(o: JSONObject) { o.put("unlocked", o.optInt("unlocked") + 1).put("pointsUnlocked", o.optInt("pointsUnlocked") + a.optInt("points")) }
            count(game)
            game.optJSONArray("sets")?.let { s -> (0 until s.length()).map { s.getJSONObject(it) }.firstOrNull { it.optInt("id") == a.optInt("set") }?.let(::count) }
            return game to list.toString()
        }

        private const val TAG = "joey64ra"
        private const val DELAY_MS = 2_000L
    }
}
