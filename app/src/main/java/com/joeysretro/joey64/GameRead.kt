package com.joeysretro.joey64

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.joeysretro.joey64.launcher.library.Progress
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/**
 * How far a game's file has been read for its start, counted in the file's own bytes (an archive's, not its ROM's), and
 * the way to give that up. From a slow card a 64 MB game takes 20 s or more, which the loading screen (LoadingGame)
 * shows once it takes longer than [SHOW_AFTER_MS]. The library and the game screen each have one for what they read.
 * [now]: milliseconds (elapsedRealtime), passed in for the test.
 */
class GameRead(private val now: () -> Long = android.os.SystemClock::elapsedRealtime) {
    @Volatile private var startedAt = -1L
    @Volatile private var total = 0L
    @Volatile private var done = 0L
    @Volatile private var timed = false

    /** Back: the next read stops with [Cancelled]. */
    @Volatile var cancelled = false
        private set
    fun cancel() { cancelled = true }

    class Cancelled : IOException("the start was given up")

    /** Reading starts: [total] bytes, 0 when not known. [timed]: false when more work than the reading follows (a 7z), so the time left would be a guess. */
    fun begin(total: Long, timed: Boolean) {
        done = 0; this.total = total.coerceAtLeast(0); this.timed = timed
        if (startedAt < 0) startedAt = now()
    }

    fun counted(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int { check(); return super.read().also { if (it >= 0) done++ } }
        override fun read(b: ByteArray, off: Int, len: Int): Int { check(); return super.read(b, off, len).also { if (it > 0) done += it } }
        override fun skip(n: Long): Long { check(); return super.skip(n).also { done += it } }
    }

    /** [block] on [context]. [Cancelled] also for Back between its end and its result getting here. */
    suspend fun <T> on(context: kotlin.coroutines.CoroutineContext, block: () -> T): T =
        kotlinx.coroutines.withContext(context) { block().also { check() } }.also { check() }

    fun check() { if (cancelled) throw Cancelled() }

    /**
     * Whether the loading screen comes up now: a second in, unless the rest is about to be there (a card that takes 1.1 s
     * shouldn't flash it), and two seconds in whatever is left.
     */
    fun slow(): Boolean {
        val s = startedAt
        if (s < 0 || cancelled) return false
        val ms = now() - s
        if (ms < SHOW_AFTER_MS) return false
        if (ms >= 2 * SHOW_AFTER_MS || total <= 0 || done <= 0) return true
        return ms * (total - done) / done >= SHOW_AFTER_MS / 2
    }

    /** "24 of 64 MB" with the time left; null when the file's size isn't known. */
    fun progress(): Progress? {
        val t = total
        if (t <= 0) return null
        val d = done.coerceAtMost(t)
        val all = ((t + MB / 2) / MB).toInt().coerceAtLeast(1)
        // Read whole: what's left (unpacking, the start itself) has no time to go by.
        return Progress((d / MB).toInt().let { if (d >= t) all else it.coerceAtMost(all) }, all, if (timed && d < t) startedAt else Long.MAX_VALUE, d, t, megabytes = true)
    }

    companion object {
        const val SHOW_AFTER_MS = 1_000L
        private const val MB = 1024L * 1024

        fun is7z(name: String?) = name?.endsWith(".7z", ignoreCase = true) == true

        /** The size of the file behind [uri] as its provider says, 0 when it doesn't. */
        fun sizeOf(resolver: ContentResolver, uri: Uri): Long = try {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L } ?: 0L
        } catch (e: Exception) { 0L }
    }
}
