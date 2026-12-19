package com.joeysretro.joey64

/** Each driver can try the native path. Recreated sessions keep the original renderer. */
internal class Rg353pRenderer {
    private val started = java.util.concurrent.atomic.AtomicBoolean()
    fun fresh(restored: Boolean) = !started.getAndSet(true) && !restored

    fun eligible(first: Boolean, resolution: String, option: String?, scale: String?, localParallel: Boolean) =
        first && resolution == "1" && option == "1x" && scale == "1x" && localParallel
}
