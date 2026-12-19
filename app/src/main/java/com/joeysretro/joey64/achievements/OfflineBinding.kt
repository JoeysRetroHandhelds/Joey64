package com.joeysretro.joey64.achievements

/** Locally provisioned source only. Each transition invalidates outstanding work, even A -> B -> A. */
internal class OfflineBinding<T:Any>(private val invalidate: () -> Unit) {
    class State<T>(val source:T, val user:String?, val disconnected:Boolean) {
        val sending = java.util.concurrent.atomic.AtomicBoolean()
        fun allows(profile:String?) = disconnected && !user.isNullOrBlank() && user.equals(profile,true)
    }

    private val changes = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val revision: kotlinx.coroutines.flow.StateFlow<Long> = changes
    private fun changed() {
        invalidate()
        changes.value++
    }

    @Volatile private var state: State<T>? = null
    val source get() = state?.source

    @Synchronized fun bind(source:T?, user:String?, disconnected:Boolean) {
        state = source?.let { State(it,user,disconnected) }
        changed()
    }
    @Synchronized fun transition(user:String?, disconnected:Boolean) {
        val old = state ?: return
        if (old.user==user && old.disconnected==disconnected) return
        state = State(old.source,user,disconnected)
        changed()
    }
    // Refresh open screens without replacing the connection or its single sender.
    @Synchronized fun optionsChanged() {
        if (state != null) changed()
    }
    @Synchronized fun signedOut() {
        val old = state ?: return
        transition(null,old.disconnected)
    }
    /** A reply belongs to one connected interval, even if the same account reconnects. */
    fun connected(user: String?): State<T>? = state?.takeIf {
        !it.disconnected && !user.isNullOrBlank() && user.equals(it.user, true)
    }

    fun acquire(user:String?) = state?.takeIf { it.allows(user) }
    fun current(lease:State<T>, user:String?) = state===lease && lease.allows(user)
}
