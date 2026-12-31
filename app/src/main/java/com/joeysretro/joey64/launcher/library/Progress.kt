package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * How far a long job has got (copying saves and states, reading the games), for a progress bar
 * with "37 of 211 · about 20 s left". [doneBytes]/[totalBytes] are 0 when the job counts files
 * only. Apart from Android so it's unit tested (ProgressTest).
 */
data class Progress(
    val done: Int,
    val total: Int,
    val startedAt: Long,
    val doneBytes: Long = 0,
    val totalBytes: Long = 0,
    /** The counts are megabytes, for a download ("12 of 28 MB"). */
    val megabytes: Boolean = false,
) {
    /** 0..1, by bytes when they're known, else by count. */
    val fraction: Float
        get() = when {
            totalBytes > 0 -> (doneBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
            total > 0 -> (done.toFloat() / total).coerceIn(0f, 1f)
            else -> 0f
        }

    /**
     * Seconds left at [now], from the pace so far; null until there's enough to go on (2 s in and
     * 3% done), so the first guesses, which swing most, aren't shown.
     */
    fun secondsLeft(now: Long): Long? {
        val elapsed = now - startedAt
        val f = fraction
        if (elapsed < 2000 || f < 0.03f) return null
        if (f >= 1f) return 0
        return ((elapsed * (1 - f) / f) / 1000).toLong()
    }

    /** One file: how much of it, as "0 of 1" would stand there until its end. */
    fun oneInMegabytes(): Progress = if (total != 1 || totalBytes <= 0) this else {
        val all = ((totalBytes + MB - 1) / MB).toInt()
        copy(done = if (doneBytes >= totalBytes) all else (doneBytes / MB).toInt(), total = all, megabytes = true)
    }

    /** "37 of 211", "12 of 28 MB": the count alone. */
    fun count(words: Words): String = words.get(if (megabytes) R.string.progress_of_mb else R.string.progress_of, done, total)

    /** "37 of 211 · about 20 s left", "… about 2 min left", "… about 2 h left" (from 90 min), "37 of 211". */
    fun text(words: Words, now: Long): String {
        val eta = left(words, now) ?: return count(words)
        return words.get(R.string.progress_with_eta, count(words), eta)
    }

    /** "about 20 s left", or null until there's enough to go on. */
    fun left(words: Words, now: Long): String? {
        val left = secondsLeft(now) ?: return null
        return when {
            left < 5 -> words.get(R.string.progress_few_seconds)
            left < 60 -> ((left + 4) / 5 * 5).toInt().let { words.plural(R.plurals.progress_seconds_left, it, it) }
            left < 90 * 60 -> ((left + 30) / 60).toInt().let { words.plural(R.plurals.progress_minutes_left, it, it) }
            else -> ((left + 1800) / 3600).toInt().let { words.plural(R.plurals.progress_hours_left, it, it) }
        }
    }

    private companion object { const val MB = 1L shl 20 }
}
