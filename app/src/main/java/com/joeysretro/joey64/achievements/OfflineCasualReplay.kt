package com.joeysretro.joey64.achievements

/** Isolated replay policy. No network dependency. No production caller until account and route integration. */
internal class OfflineCasualReplay(private val queue: RaUnlockQueue) {
    enum class Result { Accepted, AlreadyEarned, RetryLater }

    /** Called only by the isolated host. Capture the connected interval before scheduling work.
     * An account name alone cannot distinguish reconnects or sign-out followed by sign-in.
     * One interval can have only one outstanding drain, even across queue handles.
     */
    fun <T : Any> onReconnect(binding: OfflineBinding<T>, lease: OfflineBinding.State<T>,
                              nowMs: Long, eligible: () -> Boolean,
                              remember: (RaUnlockQueue.Unlock) -> Boolean,
                              deliver: (RaUnlockQueue.Unlock, Long) -> Result): Int {
        val user = lease.user ?: return 0
        if (binding.connected(user) !== lease || !lease.sending.compareAndSet(false, true)) return 0
        return try {
            replay(user, nowMs, { eligible() && binding.connected(user) === lease }, remember, deliver)
        } finally {
            lease.sending.set(false)
        }
    }

    /** Re-read the session gate before each item. Stop at a transient error or an uncertain local commit. */
    fun replay(user: String, nowMs: Long, eligible: () -> Boolean,
               remember: (RaUnlockQueue.Unlock) -> Boolean,
               deliver: (RaUnlockQueue.Unlock, Long) -> Result): Int {
        if (user.isBlank() || !eligible()) return 0
        val waiting = queue.snapshot() ?: return 0
        var count = 0
        for (item in waiting) {
            if (!item.user.equals(user, true) || item.hardcore) continue
            if (!eligible()) break
            if (item.atMs <= 0 || item.atMs > nowMs) continue
            // Another delivery can settle or upgrade later entries while a reply is in flight.
            // Never hold the queue lock across transport. The exact acknowledgement below
            // still protects against a replacement during this item's own delivery.
            val latest = queue.snapshot() ?: break
            if (item !in latest) continue
            if (!eligible()) break
            val elapsedSeconds = ((nowMs - item.atMs) / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong())
            val result = try { deliver(item, elapsedSeconds) } catch (_: java.io.IOException) { break }
            if (result == Result.RetryLater || !eligible()) break
            // A crash between these writes leaves a retryable record. Reversing the order
            // would lose the only offline evidence of a confirmed unlock.
            val saved = try { remember(item) } catch (_: java.io.IOException) { false }
            if (!saved || !queue.acknowledgeCasual(item)) break
            count++
        }
        return count
    }
}
