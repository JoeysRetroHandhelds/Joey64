package com.joeysretro.joey64.states

/**
 * The repeating saves of a play. Each one goes on by posting itself again, and ends for good when it finds the game quitting.
 * A restart that is given up sets that back, so [again] starts all of them anew. [cancel] takes a queued run back, so none
 * runs twice. [start] and [again] run on the thread the saves run on, or before the first of them.
 */
class PlaySaves(private val cancel: (Runnable) -> Unit) {
    private val jobs = LinkedHashMap<Runnable, () -> Unit>()

    fun start(job: Runnable, post: () -> Unit) {
        jobs[job] = post
        post()
    }

    fun again() = jobs.forEach { (job, post) -> cancel(job); post() }
}
