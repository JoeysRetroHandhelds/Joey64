package com.joeysretro.joey64.achievements

import org.json.JSONObject

/** Local-only cold start. No login, network calls, score changes or leaderboard support.
 * The caller supplies progress known to belong to this user and game, never a shared display list.
 * Keep evaluation and persistence on a single worker, away from the frame and UI threads. */
internal class OfflineCasualSession private constructor(
    val definitions: ByteArray,
    val total: Int,
    private val eligible: Set<Int>,
    val pendingAtStart: Int,
    val knownHardcore: Set<Int>,
    private val user: String,
    private val hash: String,
    private val queue: RaUnlockQueue,
    private val active: MutableSet<Int>,
    private val times: MutableMap<Int, Long>,
) {
    /** When the unlocks made here were earned (ms since 1970): this play's, and those waiting as it began. */
    @Synchronized fun earnedAt(): Map<Int, Long> = times.toMap()
    @Synchronized fun earnedIds(): Set<Int> = eligible - active
    @Synchronized fun remaining(): Set<Int> = active.toSet()
    fun has(id: Int): Boolean = id in eligible
    /** RetroAchievements refused [id]: it's locked again here too. */
    @Synchronized fun refused(id: Int): Boolean = id in eligible && active.add(id)

    /** A native trigger fires once. Retry short storage failures on the serial worker only,
     * keeping the original account and time. Never wait with a session or file lock held. */
    fun record(id: Int, nowMs: Long): Boolean {
        if (nowMs <= 0) return false
        val award = RaUnlockQueue.Award(user, id, hash, 0, hardcore = false)
        for (attempt in 0..2) {
            synchronized(this) {
                if (id !in active) return false
                if (queue.add(award, nowMs)) {
                    active.remove(id)
                    times[id] = nowMs
                    return true
                }
                if (attempt == 2) {
                    // A staged trigger is not a confirmed award. Keep the UI unchanged
                    // until it can be merged with the profile's saved progress.
                    queue.stageCasual(award, nowMs)
                    return false
                }
            }
            try {
                Thread.sleep(if (attempt == 0) 25L else 100L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    fun badge(profile: String, libraryId: Long, gameId: Int) =
        OfflineGame.Badge(profile,libraryId,gameId,hash,total-remaining().size,total,pendingAtStart)

    data class Progress(val user: String, val gameId: Int, val earned: Set<Int>, val hardcore: Set<Int> = emptySet())

    companion object {
        fun start(sets: OfflineSets, queue: RaUnlockQueue, user: String, hash: String, gameId: Int,
                  progress: Progress?, enabled: Boolean, hardcore: Boolean, by: OfflineBy,
                  disconnected: Boolean): OfflineCasualSession? {
            if (!disconnected || !enabled || hardcore || by != OfflineBy.Joey64) return null
            return load(sets,queue,user,hash,gameId,progress)
        }

        /** Only counts leave this check. Never return a playable session to an online lookup. */
        fun readiness(sets: OfflineSets, queue: RaUnlockQueue, user: String, hash: String,
                      gameId: Int, progress: Progress?, libraryId: Long): OfflineGame.Badge? {
            val saved = load(sets,queue,user,hash,gameId,progress) ?: return null
            return saved.badge(user, libraryId, gameId)
        }

        /** A receipt may extend a verified profile snapshot, never seed one from a single award. */
        fun rememberReceipt(sets: OfflineSets, history: OfflineProgressStore, queue: RaUnlockQueue,
                            item: RaUnlockQueue.Unlock, gameForHash: (String) -> Int?): Boolean {
            if (item.hardcore) return false
            val game = gameForHash(item.hash) ?: return false
            val saved = history.read(item.user, game) ?: return false
            val session = load(sets, queue, item.user, item.hash, game, saved) ?: return false
            if (item.id !in session.eligible) return false
            return history.merge(item.user, game, setOf(item.id))
        }

        private fun load(sets: OfflineSets, queue: RaUnlockQueue, user: String, hash: String,
                         gameId: Int, progress: Progress?): OfflineCasualSession? {
            if (user.isBlank()) return null
            if (progress == null || !progress.user.equals(user, true) || progress.gameId != gameId) return null
            val body = sets.read(hash, gameId) ?: return null
            val pending = queue.snapshot() ?: return null
            val ids = mutableSetOf<Int>()
            try {
                val root = JSONObject(String(body, Charsets.UTF_8))
                if (root.getInt("GameId") != gameId || root.getInt("ConsoleId") != 2) return null
                val groups = root.getJSONArray("Sets")
                for (i in 0 until groups.length()) {
                    val group = groups.getJSONObject(i)
                    if (group.getString("Type") != "core") continue
                    val rows = group.getJSONArray("Achievements")
                    for (j in 0 until rows.length()) {
                        val row = rows.getJSONObject(j)
                        val id = row.getInt("ID")
                        if (id > 0 && id != RaAchievement.WARNING_ID && row.getInt("Flags") == 3)
                            ids.add(id)
                    }
                }
            } catch (_: Exception) { return null }
            if (ids.isEmpty()) return null
            val total = ids.size
            val eligible = ids.toSet()
            val waiting = pending.count { it.user.equals(user,true) && it.id in ids }
            ids.removeAll(progress.earned)
            // Achievement IDs are global. Another revision can share the same set.
            for (u in pending) if (u.user.equals(user, true)) ids.remove(u.id)
            // Prior online modes are for display only. Offline awards remain Casual.
            val hard = progress.hardcore.intersect(progress.earned).intersect(eligible).toMutableSet()
            pending.filter { it.hardcore && it.id in eligible && it.user.equals(user, true) }
                .forEach { hard.add(it.id) }
            return OfflineCasualSession(body, total, eligible, waiting, hard, user, hash.lowercase(), queue, ids,
                pending.filter { it.user.equals(user, true) && it.id in eligible }.associateTo(HashMap()) { it.id to it.atMs })
        }
    }
}
