package com.joeysretro.joey64

import android.content.Context
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.onscreen.OnScreenStore
import com.joeysretro.joey64.touch.TouchStore
import com.joeysretro.joey64.video.ScreenTurn
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import java.io.File

/** Read once on game I/O after resolving the save name, before configuring the window or the core. */
internal class StartFiles(context: Context, save: String?) {
    // Emulation migrates an older Video setting before Video reads its files.
    val emulation = EmuStore(context).forGame(save)
    private val store = VideoStore(context)
    private val all = store.all()
    private val game = save?.takeIf { it.isNotEmpty() }?.let { store.game(it) }
    val video = VideoSettings.resolve(all, game)
    val global = VideoSettings.resolve(all, null)
    val orientation = ScreenTurn.game(all, game)
    val audioLow = AudioStore(context).forGame(save).latencyMode == 1
    val onScreen = OnScreenStore(context).read()
    val touch = TouchStore(context).forGame(save)

    val core = listOf("libjoey64_libretro_android.so", "libmupen64plus_next_libretro_android.so", "mupen64plus_next_libretro_android.so")
        .map { File(context.applicationInfo.nativeLibraryDir, it) }
        .firstOrNull { it.exists() } ?: File(context.applicationInfo.nativeLibraryDir, "libjoey64_libretro_android.so")
    val system = File(context.filesDir, "system").apply { mkdirs() }
    val saves = File(context.filesDir, "saves").apply { mkdirs() }
    val cpuInfo = try { File("/proc/cpuinfo").readText() } catch (_: Exception) { null }
    val gpuModel = try { File("/sys/class/kgsl/kgsl-3d0/gpu_model").readText().trim().takeIf { it.isNotEmpty() } }
        catch (_: Exception) { null }
}
