package com.joeysretro.joey64.launcher

import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only a real lookup consumes the once-per-launch attempt. A library scan can
 * hold the scraper for minutes, so read permission and quality after waiting. */
internal class RoomCoverRequests(private val scraper: Mutex) {
    private val asked = HashSet<String>()

    suspend fun once(key: String, width: suspend () -> Int?, fetch: (Int) -> File?): File? =
        scraper.withLock {
            if (key in asked) return@withLock null
            val allowedWidth = width() ?: return@withLock null
            asked.add(key)
            fetch(allowedWidth)
        }
}
