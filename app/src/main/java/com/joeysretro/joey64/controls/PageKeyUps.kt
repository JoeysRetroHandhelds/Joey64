package com.joeysretro.joey64.controls

/**
 * Both built-in windows keep focus. When a touch changes which one gets the
 * controller, Android cancels the old window's key before repeating it on the
 * new one. Keep the game binding down across that handoff, on the UI thread.
 */
internal class PageKeyUps(
    private val post: (Long, () -> Unit) -> Unit,
    private val release: (Int, Int) -> Unit
) {
    private class Pending(val player: Int)
    private val pending = mutableMapOf<Pair<Int, Int>, Pending>()
    private var toPage = false
    private var touchedAt = -1L

    fun touch(page: Boolean, time: Long) {
        toPage = page
        touchedAt = time
    }

    fun cancel(device: Int, code: Int, player: Int, fromPage: Boolean, time: Long) {
        val key = device to code
        if (key in pending) return // a second cancellation must not extend the deadline
        val up = Pending(player)
        pending[key] = up
        fun expire() {
            if (pending[key] !== up) return
            pending.remove(key)
            release(player, code)
        }
        // The two input channels can deliver the touch and cancellation in either
        // order. Check for the opposite window's touch after this dispatch.
        fun crossed() = toPage != fromPage && touchedAt >= 0 && time - touchedAt in 0L..30L
        if (!crossed()) post(0) { if (!crossed()) expire() }
        post(60) { expire() }
    }

    /** The real UP or next DOWN is processed normally by the binding. */
    fun key(device: Int, code: Int) {
        if (pending.isNotEmpty()) pending.remove(device to code)
    }

    fun unplug(device: Int) {
        for (key in pending.keys.filter { it.first == device }) {
            val up = pending.remove(key) ?: continue
            release(up.player, key.second)
        }
    }

    /** The host is releasing every player itself. */
    fun reset() {
        pending.clear()
        touchedAt = -1L
    }
}
