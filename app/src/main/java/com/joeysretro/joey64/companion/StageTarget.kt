package com.joeysretro.joey64.companion

import org.json.JSONObject

/**
 * GoldenEye's target times. The results screen prints a stage's target beside the player's own time, so a finished stage's
 * target is known to whoever has a time saved for it. [open] is 1 while such a target is still to be beaten and can be.
 */
internal object StageTarget {
    const val OPEN = "targetOpen"
    const val TICKS = "targetTicks"
    private const val SAVES = 5
    private const val STAGES = 20
    private const val NO_TIME = 0x3ff

    /** [stages] gives each stage's place in the save. */
    fun of(stages: JSONObject, row: Map<String, Int>): Map<String, Int> {
        val stage = stages.optInt(row.getValue("stage").toString(), -1)
        val difficulty = row.getValue("difficulty")
        val limit = if (stage in 0 until STAGES && difficulty in 0..2) half(row, "limit", stage * 3 + difficulty) else 0
        val best = if (limit > 0) best(row, stage + STAGES * difficulty) else 0
        val open = best in limit + 1 until NO_TIME && row.getValue("ticks") in 1..limit * 60
        return mapOf(OPEN to if (open) 1 else 0, TICKS to limit * 60)
    }

    /** The chosen folder's best time in seconds, ten bits a stage, or 0. */
    private fun best(row: Map<String, Int>, place: Int): Int {
        val save = (0 until SAVES).firstOrNull {
            val flags = row.getValue("save$it") ushr 24
            flags and 0x80 == 0 && flags and 7 == row.getValue("folder")
        } ?: return 0
        val bit = place * 10
        val pair = (half(row, "times${save}_", bit / 16 + 1) shl 16) or (if (bit / 16 + 2 < 40) half(row, "times${save}_", bit / 16 + 2) else 0)
        return pair ushr (22 - bit % 16) and NO_TIME
    }

    /** The [n]th half of a run of words. */
    private fun half(row: Map<String, Int>, name: String, n: Int): Int =
        row.getValue(name + n / 2) ushr (if (n % 2 == 0) 16 else 0) and 0xffff
}
