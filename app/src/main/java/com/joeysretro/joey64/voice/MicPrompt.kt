package com.joeysretro.joey64.voice

/** Do not show "Microphone off" while Android is still asking. */
internal class MicPrompt {
    private var pending = false

    fun requested() { pending = true }
    fun ready() = !pending

    /** True once for a late grant while a voice game is waiting for permission. */
    fun answered(granted: Boolean, watching: Boolean): Boolean {
        val startDiagnostics = pending && granted && watching
        pending = false
        return startDiagnostics
    }
}
