package com.joeysretro.joey64

import android.content.Context
import java.io.File

/**
 * Bundled drivers an update renamed or dropped: their copies in files/gpu_driver (about 12 MB each) go once this version has
 * been started. What the player added (user/) and a developer's own (dev/) are never looked at. OldDriversTest.
 */
internal object OldDrivers {
    private const val TAG = "Joey64"
    private const val STAMP = ".stamp"
    private val PART = Regex("\\.part\\.\\d+$")
    private val NOT_OURS = setOf("user", "dev")
    @Volatile private var looked = false

    /** Once a process, off the main thread. */
    fun tidyLater(context: Context) {
        if (looked) return
        looked = true
        val app = context.applicationContext
        Thread({
            try {
                val listed = BundledDrivers.files(app.assets.open(BundledDrivers.ASSET).use { String(it.readBytes()) })
                val install = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
                val gone = tidy(File(app.filesDir, "gpu_driver"), listed, install)
                if (gone.isNotEmpty()) JLog.i(TAG, "drivers: ${gone.joinToString()} of an earlier version deleted")
            } catch (e: Exception) { JLog.w(TAG, "drivers: old ones not looked for: $e") }
        }, "joey64-old-drivers").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * Deletes from [dir] every file that isn't one of the [listed] drivers, and the folders that leaves empty. One written since
     * the [install] stays, whatever its name: only this version can have made it, and a game or the warm-up may be loading it.
     * An empty list is one that couldn't be read: nothing goes. Returns the drivers deleted.
     */
    fun tidy(dir: File, listed: Set<String>, install: Long): List<String> {
        if (listed.isEmpty()) return emptyList()
        val gone = ArrayList<String>()
        for (top in dir.listFiles().orEmpty()) {
            if (top.name in NOT_OURS) continue
            for (f in top.walkBottomUp()) {
                if (f.isDirectory) { f.delete(); continue }   // only goes when empty
                val path = f.relativeTo(dir).invariantSeparatorsPath
                val half = PART.containsMatchIn(path)
                val driver = path.replace(PART, "").removeSuffix(STAMP)
                if (driver in listed && !half) continue
                if (f.lastModified() >= install || stampOf(dir, driver) == install.toString()) continue
                if (f.delete() && f.name.endsWith(".so")) gone += path
            }
        }
        return gone
    }

    private fun stampOf(dir: File, driver: String) = File(dir, driver + STAMP).takeIf { it.isFile }?.readText()
}
