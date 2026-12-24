package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.ContextWords
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.ingame.InGamePopup
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The words on each achievement pop-up (approved 2026-11-04: toast.html, toast2.html, ach3.html
 * "Challenge failed"). Plain functions of rcheevos' event JSON, so they're tested without a device.
 * Casual (RetroAchievements renamed Softcore, docs #394) until RetroAchievements approves Joey64 (then "Hardcore" where it applies).
 */
object RaPopupText {
    /** How long the small ones stay at most (rcheevos hides a progress one itself, about 2 s after its last change). */
    const val SHORT_MS = 3_000L

    private fun points(words: Words, n: Int) = words.plural(R.plurals.ra_pop_points, n, n)

    /** "Achievement unlocked · *10 points* · 19 of 40", the name, its description; the offline line when the server didn't answer. */
    fun unlock(words: Words, a: JSONObject, game: JSONObject?, offline: Boolean, badge: File?): InGamePopup {
        val pts = points(words, a.optInt("points"))
        val label = game?.takeIf { it.optInt("achievements") > 0 }
            ?.let { words.get(R.string.ra_pop_unlocked_of, pts, it.optInt("unlocked"), it.optInt("achievements")) }
            ?: words.get(R.string.ra_pop_unlocked, pts)
        return InGamePopup("unlock-${a.optInt("id")}", InGamePopup.Kind.Achievement,
            label, a.optString("title"), a.optString("description"),
            badge = badge, extra = if (offline) words.get(R.string.ra_pop_offline) else null)
    }

    /** "Time Trialist / 4 / 16": one at a time, each new count in place of the last. */
    fun progress(a: JSONObject, badge: File?) = InGamePopup("progress", InGamePopup.Kind.Progress,
        a.optString("title"), a.optString("progress"), "", badge = badge, compact = true, stayMs = SHORT_MS + 1_000)

    fun challengeFailed(words: Words, a: JSONObject, badge: File?) = InGamePopup("failed-${a.optInt("id")}", InGamePopup.Kind.ChallengeFailed,
        words.get(R.string.ra_pop_challenge_failed), a.optString("title"), "", badge = badge, compact = true, stayMs = SHORT_MS)

    /**
     * When a game starts (Settings › Game start summary; approved as built, 2026-11-07):
     * the game's icon, "RetroAchievements · Casual", its name, and how
     * much of the set is unlocked.
     */
    fun summary(words: Words, game: JSONObject, badge: File?, hardcore: Boolean = false, full: Boolean = true): InGamePopup {
        val n = game.optInt("achievements")
        val got = game.optInt("unlocked")
        val line = when {
            n == 0 -> words.get(R.string.ra_pop_no_achievements)
            got >= n -> words.get(R.string.ra_pop_all, n, game.optInt("points"))
            else -> words.get(R.string.ra_pop_some, got, n, game.optInt("pointsUnlocked"), game.optInt("points"))
        }
        return InGamePopup("summary", InGamePopup.Kind.Game,
            words.get(if (hardcore) R.string.ra_pop_banner_hardcore else R.string.ra_pop_banner_casual), game.optString("title"),
            if (full) line else "", badge = badge)
    }

    /**
     * Leaderboard pop-ups (approved 2026-11-04, toast2.html: the small card, top left with the unlocks). Started: the
     * flag, "Leaderboard started" and its name. Keyed by board ("lb-<id>"), so a failure or result replaces the start notice.
     */
    fun lbFailed(words: Words, lb: JSONObject, enabled: Boolean): InGamePopup? =
        if (enabled) InGamePopup("lb-${lb.optInt("id")}", InGamePopup.Kind.Leaderboard,
            words.get(R.string.ra_pop_lb_failed), lb.optString("title"), "", compact = true, stayMs = SHORT_MS)
        else null

    fun lbStarted(words: Words, lb: JSONObject) = InGamePopup("lb-${lb.optInt("id")}", InGamePopup.Kind.Leaderboard,
        words.get(R.string.ra_pop_lb_started), lb.optString("title"), "", compact = true, stayMs = SHORT_MS)

    /**
     * The result: "Mario Raceway · *1:23.45*" over "Rank 12 of 340" (the scoreboard, once the server answers), adding
     * the best when this one isn't it. Until then the score is being sent, or waits for a connection.
     */
    fun lbResult(words: Words, lb: JSONObject, score: String, board: JSONObject?, offline: Boolean): InGamePopup {
        val line = when {
            board != null && board.optInt("rank") > 0 -> {
                val best = board.optString("best").takeIf { it.isNotEmpty() && it != board.optString("submitted") }
                if (best != null) words.get(R.string.ra_pop_lb_rank_best, board.optInt("rank"), board.optInt("entries"), best)
                else words.get(R.string.ra_pop_lb_rank, board.optInt("rank"), board.optInt("entries"))
            }
            offline -> words.get(R.string.ra_pop_offline)
            else -> words.get(R.string.ra_pop_lb_sending)
        }
        return InGamePopup("lb-${lb.optInt("id")}", InGamePopup.Kind.LeaderboardResult,
            words.get(R.string.ra_pop_lb_result, lb.optString("title"), score), line, "", compact = true)
    }

    /** The play's mode: the start banner has Hardcore in yellow (approved part B mockup 2026-11-16, screen 4), these in words. */
    fun mode(words: Words, hardcore: Boolean = RaHardcore.on()) = words.get(if (hardcore) R.string.ra_pop_mode_hardcore else R.string.ra_pop_mode_casual)

    /** "*Beaten* · Casual / Mario Tennis / Finished the game · 26 of 40 achievements" (after the unlock that beats it). */
    fun beaten(words: Words, game: JSONObject, badge: File?) = InGamePopup("beaten", InGamePopup.Kind.Game, words.get(R.string.ra_pop_beaten, mode(words)),
        game.optString("title"), words.get(R.string.ra_pop_beaten_line, game.optInt("unlocked"), game.optInt("achievements")),
        badge = badge, framed = true)

    fun mastered(words: Words, game: JSONObject, badge: File?) = InGamePopup("mastered", InGamePopup.Kind.Game, words.get(R.string.ra_pop_mastered, mode(words)),
        game.optString("title"), words.get(R.string.ra_pop_all, game.optInt("achievements"), game.optInt("points")),
        badge = badge, framed = true)

    /** Every badge picture of the loaded game's list ([RaBridge.achievementList]), unlocked and locked, for Save badges for offline. */
    fun badgeUrls(list: JSONArray): List<String> {
        val out = LinkedHashSet<String>()
        for (i in 0 until list.length()) {
            val a = list.optJSONObject(i) ?: continue
            a.optString("badge").takeIf { it.isNotEmpty() }?.let(out::add)
            a.optString("badgeLocked").takeIf { it.isNotEmpty() }?.let(out::add)
        }
        return out.toList()
    }
}

/**
 * The game screen's achievement pop-ups: rcheevos' events (on the emulation thread or an HTTP
 * thread) are handled one at a time on a thread of their own, which waits a moment for a badge
 * picture that isn't kept yet, then hands the pop-up to [show]. Challenge badges and the leaderboard timers go to
 * [badges] (the bottom-right stack: badges above the timer, approved 2026-11-04). Every callback is called on that thread: the caller posts to the main
 * thread. Settings › RetroAchievements is read at each event, so a change applies at once.
 */
class RaPopups(
    context: Context,
    private val show: (InGamePopup) -> Unit,
    private val hide: (key: String) -> Unit,
    private val badges: (ids: List<Int>, files: List<File?>, timers: List<String>) -> Unit,
    private val screenshot: () -> Unit,
) : RaBridge.Listener {
    private val app = context.applicationContext
    /** The pop-ups' words, read at each event (so they follow the locale). */
    private val words = ContextWords(app)
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ra-popups").apply { isDaemon = true } }
    private val challenges = LinkedHashMap<Int, File?>()
    private val unlocked = HashSet<Int>()
    /** rcheevos' leaderboard trackers showing (tracker id -> its value), and the boards sent and waiting for a rank. */
    private val trackers = LinkedHashMap<Int, String>()
    private val sent = HashMap<Int, Pair<JSONObject, String>>()
    private var offline = false
    /** Whether the game was beaten when it was loaded (or by an unlock since): Beaten shows once, when that changes. */
    private var beaten = true

    override fun onEvent(event: JSONObject) {
        worker.execute { try { handle(event) } catch (e: Exception) { JLog.e(TAG, "pop-up for ${event.optString("event")} failed: $e") } }
    }

    fun stop() { RaBridge.listeners.remove(this); worker.shutdownNow(); UnlockSound.stop() }

    private fun badge(url: String?): File? = url?.takeIf { it.isNotEmpty() }?.let { RaBadges.await(app, it, BADGE_WAIT_MS) }

    /** An achievement's badge: the earned one, else the locked one that's kept (no connection), else the pop-up's own icon. */
    private fun badgeOf(a: JSONObject): File? = badge(a.optString("badge")) ?: RaBadges.kept(app, a.optString("badgeLocked"))

    private fun handle(ev: JSONObject) {
        val o = RaSettings.current(app)
        val a = ev.optJSONObject("achievement")
        val game = ev.optJSONObject("game")
        when (ev.optString("event")) {
            "gameLoaded" -> {
                if (game == null) return
                beaten = game.optDouble("beaten", 0.0) > 0
                if (o.saveBadges) worker.execute {
                    val list = try { JSONArray(RaBridge.achievementList()) } catch (e: Exception) { JSONArray() }
                    val urls = RaPopupText.badgeUrls(list) + listOfNotNull(game.optString("badge").takeIf { it.isNotEmpty() })
                    RaBadges.fetchSet(app, urls)
                    JLog.i(TAG, "badges for offline: ${urls.size} asked for")
                }
                // Hardcore is shown at every Hardcore start (RetroAchievements' compliance rules; approved part B mockup
                // 2026-11-16, screen 4): with Game start summary off, only the first line and the name.
                val hc = RaHardcore.on()
                if (o.popSummary || hc) show(RaPopupText.summary(words, game, badge(game.optString("badge")), hc, full = o.popSummary))
            }
            "unlocked" -> {
                if (a == null) return
                // Unknown emulator warning Off (approved rawarn mockup 2026-12-14): no pop-up, sound or screenshot.
                if (a.optInt("id") == RaAchievement.WARNING_ID && !o.popWarning) { JLog.i(TAG, "unknown emulator warning: not shown (Settings)"); return }
                unlocked += a.optInt("id")
                if (o.screenshotOnUnlock) screenshot()
                UnlockSound.play(app, o.unlockSound, o.soundVolume)
                if (o.popUnlocks) show(RaPopupText.unlock(words, a, game, ev.optBoolean("offline", offline), badgeOf(a)))
                // The unlock that beats the game (a progression or win one): the Beaten card after it.
                val nowBeaten = game != null && game.optDouble("beaten", 0.0) > 0
                if (nowBeaten && !beaten && o.popUnlocks) show(RaPopupText.beaten(words, game!!, badge(game.optString("badge"))))
                if (nowBeaten) beaten = true
            }
            "gameCompleted" -> if (game != null && o.popUnlocks) show(RaPopupText.mastered(words, game, badge(game.optString("badge"))))
            "progressShow", "progressUpdate" -> if (a != null && o.popProgress) show(RaPopupText.progress(a, badgeOf(a)))
            "progressHide" -> hide("progress")
            "challengeShow" -> if (a != null) {
                challenges[a.optInt("id")] = badgeOf(a)
                stack(o)
            }
            "challengeHide" -> if (a != null) {
                val id = a.optInt("id")
                challenges.remove(id)
                stack(o)
                // rcheevos hides the badge both when the challenge is won and when it's lost; an unlock
                // comes in the same frame when it's won, so it's lost if none came by now.
                worker.schedule({
                    if (id !in unlocked && RaSettings.current(app).popChallenges) show(RaPopupText.challengeFailed(words, a, RaBadges.kept(app, a.optString("badge"))))
                }, FAILED_WAIT_MS, TimeUnit.MILLISECONDS)
            }
            // Leaderboards (approved 2026-11-04): only Hardcore plays have them, rcheevos runs them only then.
            "leaderboardStarted" -> ev.optJSONObject("leaderboard")?.let { if (o.popLeaderboards) show(RaPopupText.lbStarted(words, it)) }
            "leaderboardSubmitted" -> ev.optJSONObject("leaderboard")?.let { lb ->
                val score = lb.optString("value")
                sent[lb.optInt("id")] = lb to score
                if (o.popLeaderboards) show(RaPopupText.lbResult(words, lb, score, null, offline))
            }
            "scoreboard" -> ev.optJSONObject("scoreboard")?.let { b ->
                val (lb, score) = sent.remove(b.optInt("id")) ?: (ev.optJSONObject("leaderboard") ?: return) to b.optString("submitted")
                if (o.popLeaderboards) show(RaPopupText.lbResult(words, lb, b.optString("submitted").ifEmpty { score }, b, offline))
            }
            // A failed attempt has no pop-up of its own in the approved drawing: its timer goes.
            "leaderboardFailed" -> ev.optJSONObject("leaderboard")?.let { lb ->
                JLog.i(TAG, "leaderboard failed: ${lb.optString("title")}")
                RaPopupText.lbFailed(words, lb, o.popLeaderboards)?.let { show(it) }
            }
            "trackerShow", "trackerUpdate" -> ev.optJSONObject("tracker")?.let { t ->
                val changed = trackers.put(t.optInt("id"), t.optString("display")) != t.optString("display")
                if (changed) stack(o)
            }
            "trackerHide" -> ev.optJSONObject("tracker")?.let { t -> if (trackers.remove(t.optInt("id")) != null) stack(o) }
            "disconnected" -> offline = true
            "reconnected" -> offline = false
            "reset" -> { challenges.clear(); trackers.clear(); sent.clear(); stack(o) }
        }
    }

    /** The bottom-right stack as it is now, each part as its row in Settings › RetroAchievements says. */
    private fun stack(o: RaOptions) {
        val ids = if (o.popChallenges) challenges.keys.toList() else emptyList()
        val files = if (o.popChallenges) challenges.values.toList() else emptyList()
        badges(ids, files, if (o.popLeaderboards) trackers.values.toList() else emptyList())
    }

    private companion object {
        const val TAG = "joey64ra"
        const val BADGE_WAIT_MS = 1_500L
        const val FAILED_WAIT_MS = 400L
    }
}
