package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.settings.SignInStore
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Every library game's achievements before it's played (approved D3 2026-11-11: "fetch every library game's
 * achievements when the ROMs folder is scanned, once signed in"; the look-up joins the library's scan, no
 * progress page of its own). For each game RetroAchievements has a set for ([RaGameList]) and the progress
 * cache has nothing yet, rcheevos' two read-only requests: `achievementsets` by the ROM's hash (the sets and
 * their achievements, rc_api_init_fetch_game_sets_request) and `unlocks` (which ones this account has,
 * softcore, rc_api_init_fetch_user_unlocks_request). The answer goes into `ra_sets` in the same JSON shapes
 * rc_client's progress cache writes ([RaCache]), marked `"fetched":true`; a game that's played replaces it with
 * rc_client's own, and fetched ones are looked up again after a week (unlocks on other devices). One request at
 * a time; the sign-in key is sent only in the POST body, never logged.
 */
object RaLibraryFetch {
    private const val TAG = "joey64ra"
    private const val URL_DOREQUEST = "https://retroachievements.org/dorequest.php"
    private const val MEDIA = "https://media.retroachievements.org"
    private const val AGAIN_MS = 7 * 24 * 60 * 60 * 1000L
    /** Kept look-ups from an older [build] are looked up again (2: the Unknown Emulator warning no longer counted;
     *  3: Hardcore unlocks marked Hardcore). */
    const val FETCH_VERSION = 3
    private const val CORE = 3
    private const val UNOFFICIAL = 5

    private val running = kotlinx.coroutines.sync.Mutex()

    /** Blocking (call off the main thread). The number of games whose sets were kept. */
    suspend fun fetchMissing(context: Context, userAgent: String, afterScan: Boolean = false): Int {
        // A scan finishing during a regular lookup still needs its profile backfill.
        if (afterScan) running.lock() else if (!running.tryLock()) return 0
        try {
            val app = context.applicationContext
            val sets = RaGameList.hashes(app) ?: return 0
            val kept = try { SignInStore(app).load() } catch (e: Exception) { null } ?: return 0
            val contextJob = kotlinx.coroutines.currentCoroutineContext()
            fun active() = contextJob.isActive && RaBridge.account.value?.user.equals(kept.user, true)
            if (!active()) return 0
            val db = LibraryDb.get(app)
            val cutoff = System.currentTimeMillis() - AGAIN_MS
            val todo = db.md5sNeedingSets(cutoff).filter { it in sets }
            if (todo.isEmpty() && !afterScan) return 0
            JLog.i(TAG, "library achievements: looking up ${todo.size} games")
            val offline = OfflineSets(java.io.File(app.noBackupFilesDir, "ra/sets"), RaBridge::validOfflineSet)
            val history = OfflineProgressStore(java.io.File(app.noBackupFilesDir, "ra/progress"))
            val shown = shown(app, kept.user)
            var done = 0
            for (md5 in todo) {
                if (!active()) return done
                fetchOne(md5, kept.user, kept.token, userAgent, offline, history, ::active, shown)?.let { (game, list) ->
                    if (db.saveFetchedAchievements(md5, game, list)) done++
                }
                kotlinx.coroutines.delay(200)
            }
            // Backfill only at scan completion, never just for opening the launcher.
            // Played games have a richer display record. Keep it intact and seed only private progress.
            if (afterScan) {
                val games = db.librarySetGames()
                val base = "u=" + enc(kept.user) + "&t=" + enc(kept.token)
                backfill(games, sets, todo.toSet(), cutoff, kept.user, offline, history, ::active,
                    { hash -> post("r=achievementsets&$base&m=$hash", userAgent) },
                    { game, mode -> post("r=unlocks&$base&g=$game&h=$mode", userAgent) },
                    { kotlinx.coroutines.delay(200) }, shown)
            }
            JLog.i(TAG, "library achievements: $done of ${todo.size} kept")
            return done
        } finally {
            running.unlock()
        }
    }

    /** The kept lists take the account's answer too, its unlocks still waiting to be sent on top. */
    private fun shown(app: Context, user: String): (Int, Set<Int>, Set<Int>) -> Unit = { game, earned, hard ->
        val waiting = RaUnlockQueue.of(app).all().filter { it.user.equals(user, true) }
        val all = earned + waiting.map { it.id }
        val allHard = hard + waiting.filter { it.hardcore }.map { it.id }
        if (LibraryDb.get(app).changeSets(game) { g, l -> RaCache.answered(g, l, all, allHard) }) RaBridge.progressChanged()
    }

    /**
     * One game's unlocks again, for its page (a week is long after a reset on the website): the account's whole answer
     * replaces the offline record and the kept lists. False with no whole answer, which changes nothing.
     */
    internal fun lookUp(context: Context, user: String, token: String, agent: String, gameId: Int, current: () -> Boolean): Boolean {
        val app = context.applicationContext
        val base = "u=" + enc(user) + "&t=" + enc(token)
        return keepAnswer(OfflineProgressStore(java.io.File(app.noBackupFilesDir, "ra/progress")), user, gameId, current, shown(app, user)) { mode ->
            post("r=unlocks&$base&g=$gameId&h=$mode", agent)
        }
    }

    internal fun keepAnswer(history: OfflineProgressStore, user: String, gameId: Int, current: () -> Boolean,
                            shown: (Int, Set<Int>, Set<Int>) -> Unit, request: (Int) -> JSONObject?): Boolean {
        val began = history.mark()
        val (earned, hard) = unlocks { mode -> if (current()) request(mode) else null } ?: return false
        if (!current()) return false
        history.replace(user, gameId, earned, hard, began, current)
        val (late, lateHard) = history.since(user, gameId, began)
        if (current()) shown(gameId, earned + late, hard + lateHard)
        return true
    }

    /** No shared display writes but [shown]. Share progress by game, but validate definitions per hash.
     * Cancellation cannot recall an in-flight request. Stop before using its result or starting another. */
    internal suspend fun backfill(games: Map<String, Int>, supported: Set<String>, ordinary: Set<String>,
                                  cutoff: Long, user: String, offline: OfflineSets, history: OfflineProgressStore,
                                  active: () -> Boolean, definitions: (String) -> JSONObject?,
                                  unlocks: (Int, Int) -> JSONObject?, pace: suspend () -> Unit,
                                  shown: (Int, Set<Int>, Set<Int>) -> Unit = { _, _, _ -> }) {
        val job = kotlinx.coroutines.currentCoroutineContext()
        fun current() = job.isActive && active()
        if (!current() || user.isBlank()) return
        val saved = history.savedGames(user, cutoff).toMutableSet()
        val due = offline.due(games.keys, supported, ordinary, cutoff) { hash ->
            val id = games.getValue(hash)
            id > 0 && id !in saved
        }
        for (hash in due) {
            if (!current()) break
            val known = games.getValue(hash)
            val stale = offline.stale(hash, cutoff)
            if (!stale && known in saved) continue
            val cached = if (stale) null else offline.read(hash, known)
            if (!current()) break
            val sets = if (cached == null) definitions(hash) ?: break else JSONObject(String(cached, Charsets.UTF_8))
            val id = sets.optInt("GameId")
            if (!current() || id <= 0 || !sets.optBoolean("Success")) break
            // Backfill leaves the played library row untouched. A different game ID
            // would make its last good definitions unreadable at the next cold start.
            // Let an ordinary library update reconcile the mapping first.
            if (known > 0 && known != id) {
                pace()
                continue
            }
            val publish = if (cached != null) null else try {
                offline.prepare(hash, id, sets)
            } catch (_: UnsatisfiedLinkError) {
                break // The native parser is unavailable for every game.
            }
            if (!current()) break
            if (cached == null && publish == null) {
                pace()
                continue
            }
            if (id !in saved) {
                var earned = emptySet<Int>()
                var hard = emptySet<Int>()
                val began = history.mark()
                fetched(hash, sets, { ids, modes -> earned = ids; hard = modes }) { mode ->
                    if (current()) unlocks(id, mode) else null
                } ?: break
                if (!current()) break
                if (publish != null && !publish()) break
                if (!current() || !history.replace(user, id, earned, hard, began, ::current)) break
                val (late, lateHard) = history.since(user, id, began)
                shown(id, earned + late, hard + lateHard)
                saved.add(id)
            } else if (publish != null && !publish()) break
            pace()
        }
    }

    private fun fetchOne(md5: String, user: String, token: String, agent: String, offline: OfflineSets,
                         history: OfflineProgressStore, active: () -> Boolean,
                         shown: (Int, Set<Int>, Set<Int>) -> Unit): Pair<JSONObject, String>? {
        val base = "u=" + enc(user) + "&t=" + enc(token)
        val sets = post("r=achievementsets&$base&m=$md5", agent) ?: return null
        return forProfile(md5, user, sets, offline, history, { user.takeIf { active() } }, shown) { h ->
            post("r=unlocks&$base&g=${sets.optInt("GameId")}&h=$h", agent)
        }
    }

    /** Only a full authenticated lookup establishes progress. A definitions-only scan
     * must never be interpreted as evidence that the player has earned nothing. */
    internal fun forProfile(md5: String, user: String, sets: JSONObject, offline: OfflineSets,
                            history: OfflineProgressStore, activeUser: () -> String?,
                            request: (Int) -> JSONObject?): Pair<JSONObject, String>? =
        forProfile(md5, user, sets, offline, history, activeUser, { _, _, _ -> }, request)

    internal fun forProfile(md5: String, user: String, sets: JSONObject, offline: OfflineSets,
                            history: OfflineProgressStore, activeUser: () -> String?,
                            shown: (Int, Set<Int>, Set<Int>) -> Unit,
                            request: (Int) -> JSONObject?): Pair<JSONObject, String>? {
        val gameId = sets.optInt("GameId")
        fun current() = user.isNotBlank() && user.equals(activeUser(), ignoreCase = true)
        if (gameId <= 0 || !sets.optBoolean("Success", false) || !current()) return null
        var earned = emptySet<Int>()
        var hard = emptySet<Int>()
        val began = history.mark()
        val display = fetched(md5, sets, { ids, modes -> earned = ids; hard = modes }) { mode ->
            if (current()) request(mode) else null
        } ?: return null
        if (!current()) return null
        if (keepDefinitions(offline, md5, sets) && current()) history.replace(user, gameId, earned, hard, began, ::current)
        // Copies of the game a play kept: this answer goes into their lists too.
        val (late, lateHard) = history.since(user, gameId, began)
        if (current()) shown(gameId, earned + late, hard + lateHard)
        if (late.isEmpty()) return display.takeIf { current() }
        return (build(md5, sets, earned + late, hard + lateHard) ?: display).takeIf { current() }
    }

    private fun keepDefinitions(offline: OfflineSets, md5: String, sets: JSONObject): Boolean {
        val gameId = sets.optInt("GameId")
        // Preserve the display path if native validation is unavailable.
        return try {
            offline.keep(md5, gameId, sets)
        } catch (_: UnsatisfiedLinkError) {
            JLog.w(TAG, "offline set parser unavailable")
            false
        }
    }

    internal fun fetched(md5: String, sets: JSONObject, onSuccess: (Set<Int>, Set<Int>) -> Unit = { _, _ -> },
                         request: (Int) -> JSONObject?): Pair<JSONObject, String>? {
        val (all, hard) = unlocks(request) ?: return null
        return build(md5, sets, all, hard)?.also { onSuccess(all, hard) }
    }

    /** Every unlock the account has in a game and which are Hardcore; null unless both answers came whole. */
    private fun unlocks(request: (Int) -> JSONObject?): Pair<Set<Int>, Set<Int>>? {
        fun ids(h: Int): Set<Int>? {
            val response = request(h)?.takeIf { it.optBoolean("Success", false) } ?: return null
            val rows = response.optJSONArray("UserUnlocks") ?: return null
            val result = HashSet<Int>()
            for (i in 0 until rows.length()) {
                val id = rows.opt(i)?.toString()?.toIntOrNull() ?: return null
                if (id <= 0) return null
                result.add(id)
            }
            return result
        }
        val unlocks = ids(0) ?: return null
        // A failed request does not establish that all unlocks are Casual.
        // Leave cached results intact and retry on the next scan.
        val hard = if (unlocks.isEmpty()) emptySet() else ids(1) ?: return null
        return unlocks + hard to hard
    }

    /** `achievementsets` + the unlocked ids as rc_client's gameJson / achievementList would give them. Kept apart for tests. */
    fun build(md5: String, sets: JSONObject, unlocked: Set<Int>, hardcore: Set<Int> = emptySet()): Pair<JSONObject, String>? {
        val arr = sets.optJSONArray("Sets") ?: return null
        val gameId = sets.optInt("GameId")
        val list = JSONArray()
        val setsOut = JSONArray()
        var total = 0; var got = 0; var points = 0; var pointsGot = 0
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val setId = s.optInt("GameId").takeIf { it > 0 } ?: gameId
            val ach = s.optJSONArray("Achievements") ?: JSONArray()
            var sTotal = 0; var sGot = 0; var sPoints = 0; var sPointsGot = 0
            for (j in 0 until ach.length()) {
                val a = ach.optJSONObject(j) ?: continue
                val flags = a.optInt("Flags", CORE)
                if (flags != CORE && flags != UNOFFICIAL) continue
                val id = a.optInt("ID")
                val pts = a.optInt("Points")
                val isHard = id in hardcore
                val isGot = id in unlocked || isHard
                // The server's "Warning: Unknown Emulator" (while it doesn't know the client) is shown, never counted,
                // as rc_client does for a played game: counted, every looked-up game had one achievement too many,
                // earned (2026-12-14).
                if (flags == CORE && id != RaAchievement.WARNING_ID) {
                    sTotal++; sPoints += pts
                    if (isGot) { sGot++; sPointsGot += pts }
                }
                val badge = a.optString("BadgeName")
                val bucket = when { flags == UNOFFICIAL -> RaAchievement.UNOFFICIAL; isGot -> RaAchievement.UNLOCKED; else -> RaAchievement.LOCKED }
                list.put(JSONObject()
                    .put("id", id).put("title", a.optString("Title")).put("description", a.optString("Description")).put("points", pts)
                    .put("badge", a.optString("BadgeURL").ifEmpty { "$MEDIA/Badge/$badge.png" })
                    .put("badgeLocked", a.optString("BadgeLockedURL").ifEmpty { "$MEDIA/Badge/${badge}_lock.png" })
                    .put("progress", "").put("percent", 0).put("rarity", a.optDouble("Rarity", 0.0)).put("rarityHardcore", a.optDouble("RarityHardcore", 0.0))
                    .put("unlockTime", 0).put("state", if (isGot) 2 else 1).put("category", if (flags == UNOFFICIAL) 2 else 1)
                    .put("bucket", bucket).put("unlocked", if (isHard) 3 else if (isGot) 1 else 0).put("type", typeOf(a.optString("Type")))
                    .put("section", when (bucket) { RaAchievement.UNLOCKED -> "Unlocked"; RaAchievement.UNOFFICIAL -> "Unofficial"; else -> "Locked" })
                    .put("sectionType", bucket).put("set", setId))
            }
            setsOut.put(JSONObject().put("id", setId).put("title", s.optString("Title").ifEmpty { sets.optString("Title") })
                .put("achievements", sTotal).put("unlocked", sGot).put("points", sPoints).put("pointsUnlocked", sPointsGot))
            total += sTotal; got += sGot; points += sPoints; pointsGot += sPointsGot
        }
        val game = JSONObject().put("id", gameId).put("title", sets.optString("Title")).put("hash", md5.lowercase())
            .put("badge", sets.optString("ImageIconUrl")).put("achievements", total).put("unlocked", got)
            .put("points", points).put("pointsUnlocked", pointsGot).put("beaten", 0).put("completed", 0).put("fetched", true)
            .put("fetchedV", FETCH_VERSION)
        if (setsOut.length() > 1) game.put("sets", setsOut)
        return game to list.toString()
    }

    /** rc_client's types: 1 missable, 2 progression, 3 win condition. */
    private fun typeOf(t: String) = when (t) { "missable" -> 1; "progression" -> 2; "win_condition" -> 3; else -> 0 }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun post(body: String, agent: String): JSONObject? = try {
        val c = URL(URL_DOREQUEST).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", agent)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(body.toByteArray()) }
        try {
            val status = c.responseCode
            val bytes = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() }
            if (status != 200) { JLog.w(TAG, "library achievements: ${body.substringBefore('&')} answered $status"); null }
            else bytes?.let { JSONObject(String(it)) }
        } finally { c.disconnect() }
    } catch (e: Exception) {
        JLog.w(TAG, "library achievements: ${body.substringBefore('&')} failed: ${e.javaClass.simpleName}")
        null
    }
}
