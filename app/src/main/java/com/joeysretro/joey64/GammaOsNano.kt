package com.joeysretro.joey64

import java.util.concurrent.TimeUnit

/**
 * GammaOS Nano (Retroid Pocket Duo / Duo Lite firmware) holds both screens over DRM until a game is launched from its own
 * menu: its home sets the launch props, SystemServer starts the app as the home and Nano stops DRM (read from the Duo
 * Lite's gammaos-nano.rc and services.jar, 2026-11-29). An app started any other way (adb, another launcher) is never
 * composited while `sys.gammaos.nano.drm_active` is 1, so Joey64's first frame waits in dequeueBuffer forever and the
 * device looks hung. A note can't reach the screen then either, so (Joey 2026-12-06, "Log it and close") the screen logs
 * why and closes at once.
 */
object GammaOsNano {
    /** Whether Nano still holds the screens: `sys.gammaos.minimal_boot` and `sys.gammaos.nano.drm_active` both 1. */
    fun holdsScreens(): Boolean = holds(prop("sys.gammaos.minimal_boot"), prop("sys.gammaos.nano.drm_active"))

    internal fun holds(minimalBoot: String?, drmActive: String?) = minimalBoot?.trim() == "1" && drmActive?.trim() == "1"

    /** The log line said when [holdsScreens]. */
    const val WHY = "GammaOS Nano still holds the screens (sys.gammaos.minimal_boot=1, sys.gammaos.nano.drm_active=1): " +
        "nothing Joey64 draws can be shown until it is started from GammaOS's game menu, so this screen closes"

    /** A system property; android.os.SystemProperties through reflection, else the getprop tool; null if neither answers. */
    internal fun prop(name: String): String? {
        try {
            val c = Class.forName("android.os.SystemProperties")
            return (c.getMethod("get", String::class.java).invoke(null, name) as String).ifEmpty { null }
        } catch (_: Throwable) {}
        return try {
            val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(500, TimeUnit.MILLISECONDS)) p.destroy()
            out.trim().ifEmpty { null }
        } catch (_: Throwable) { null }
    }
}
