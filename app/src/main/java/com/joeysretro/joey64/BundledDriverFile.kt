package com.joeysretro.joey64

import android.content.Context
import java.io.File

/**
 * A bundled driver's file in files/gpu_driver, copied from the APK once per install (its stamp is the install's
 * lastUpdateTime). Shared by the game screen (MainActivity.setupGpu) and the pipeline warm-up (video/PipelineWarmup),
 * so both load the same copy.
 */
object BundledDriverFile {
    private const val TAG = "Joey64"

    fun dir(ctx: Context) = File(ctx.filesDir, "gpu_driver").apply { mkdirs() }

    fun get(ctx: Context, name: String): File? {
        val gpuDriverDir = dir(ctx)
        val dst = File(gpuDriverDir, name)
        val stamp = File(gpuDriverDir, "$name.stamp")
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        if (dst.exists() && stamp.exists() && stamp.readText() == version) return dst
        return try {
            dst.parentFile?.mkdirs()
            val tmp = File(gpuDriverDir, "$name.part.${android.os.Process.myPid()}")
            ctx.assets.open("drivers/$name").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            // Stamped only once the new copy is in place: a failed rename left the old (or no) driver stamped as this
            // version's (code audit 3, p1 L8). Not stamped, the next start copies it again. The part file is per process:
            // the game screen and the warm-up (:warm) may copy at the same time.
            if (!tmp.renameTo(dst)) { tmp.delete(); JLog.e(TAG, "Driver $name: can't put the new copy in place"); return dst.takeIf { it.exists() } }
            stamp.writeText(version)
            dst
        } catch (e: java.io.IOException) {
            JLog.w(TAG, "Driver $name is not bundled"); null
        }
    }
}
