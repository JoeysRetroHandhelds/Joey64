package com.joeysretro.joey64.achievements

/**
 * When a game's unlocks may be asked for again: one look-up of a game at a time, and [gapMs] from the last one (its
 * start, answered or not, or an answer kept since, a game's own online start included) to the next, so going in and out
 * of a page is no burst of requests.
 */
internal class LookUps(private val gapMs: Long) {
    private val last = HashMap<Pair<String, Int>, Long>()
    private val asking = HashSet<Pair<String, Int>>()
    private fun key(user: String, game: Int) = user.lowercase() to game

    /** How long to wait at [now] with the last whole answer at [answeredAt]; 0: ask now. A time ahead of the clock counts for nothing. */
    @Synchronized fun wait(user: String, game: Int, now: Long, answeredAt: Long): Long =
        listOf(last[key(user, game)] ?: 0L, answeredAt).filter { it <= now }.maxOfOrNull { it + gapMs - now }?.coerceAtLeast(0L) ?: 0L

    /** False while one of the game is under way. */
    @Synchronized fun begin(user: String, game: Int, now: Long): Boolean {
        if (!asking.add(key(user, game))) return false
        last[key(user, game)] = now
        return true
    }

    @Synchronized fun end(user: String, game: Int) { asking.remove(key(user, game)) }
}
