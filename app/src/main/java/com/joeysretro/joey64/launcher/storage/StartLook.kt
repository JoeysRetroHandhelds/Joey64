package com.joeysretro.joey64.launcher.storage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * An answer that takes a storage read ([read]), worked out ahead in [scope] so a press never waits for a slow card: the
 * newest answer there is, else [fallback]. One read at a time: a stuck one isn't joined by more.
 */
class StartLook<T : Any>(private val scope: CoroutineScope, private val fallback: T, private val read: () -> T) {
    @Volatile private var last: T? = null
    private var running: Deferred<T?>? = null

    /** Reads again, unless a read is on its way. */
    @Synchronized fun refresh() {
        if (running?.isActive == true) return
        running = scope.async { (try { read() } catch (e: Exception) { null })?.also { last = it } }
    }

    /** The answer, waiting [ms] at most for a read on its way. */
    suspend fun get(ms: Long): T {
        val r = synchronized(this) { running }
        if (r != null && r.isActive) withTimeoutOrNull(ms) { r.await() }
        return last ?: fallback
    }
}
