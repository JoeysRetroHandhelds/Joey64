package com.joeysretro.joey64.companion

/** UI-thread ownership of the one outstanding render. Results become visible
 * only beside a fresh sample for the requested level, never in a callback. */
internal class LevelSwitch<T> {
    private var requested: Int? = null
    private var running: Int? = null
    private var current: T? = null
    private var titleSince: Long? = null
    private var played = false

    fun reset() {
        requested = null
        current = null
        titleSince = null
    }

    fun allowTitle(title: Boolean, now: Long): Boolean {
        if (!title) {
            played = true
            titleSince = null
            return false
        }
        if (!played) return true
        // A transient title ID is common while course data is being replaced.
        val since = titleSince ?: now.also { titleSince = it }
        if (now - since < 750L) return false
        played = false
        reset()
        return true
    }

    fun select(key: Int, launch: (Int) -> Unit): T? {
        if (key != requested) {
            requested = key
            current = null
        }
        if (current == null && running == null) {
            running = key
            launch(key)
        }
        return current
    }

    /** The level's pictures got another one since. */
    fun revise(with: (Int, T) -> T) {
        val key = requested ?: return
        current = current?.let { with(key, it) }
    }

    fun complete(key: Int, value: T) {
        check(running == key)
        running = null
        if (requested == key) current = value
    }
}
