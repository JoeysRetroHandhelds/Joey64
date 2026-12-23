package com.joeysretro.joey64.video

import android.content.Context
import java.io.File

/**
 * The core's `joey64_texpack_build` (texture packs, approved mockup texpacks4): a PNG pack made into its .hts with no game
 * loaded. Only TexConvertService calls it, in its own process (:texconv), so the core is never opened twice in one
 * process with a game. The host side is cpp/texpack_build.cpp.
 */
object TexBuild {
    init { System.loadLibrary("joey64host") }

    /** Called by the core once per texture added (the count so far), on the building thread; it may hold that thread. */
    fun interface Listener { fun onTexture(n: Int) }

    /** -1: the core has no build call (an older core), -2: the core can't be opened; else the textures made (0: none). */
    @JvmStatic external fun build(corePath: String, dir: String, rom: String, listener: Listener): Int

    @JvmStatic external fun supported(corePath: String): Boolean

    /**
     * A .htc made into a .hts ([out]) by the core's joey64_texpack_htc (queue 5ab); [listener] gets the KB of [htc] read.
     * -1: the core has no such call (an older core: the pack can't be played), -2: the core can't be opened; else the
     * textures written (0: nothing made, [out] removed).
     */
    @JvmStatic external fun htc(corePath: String, htc: String, out: String, listener: Listener): Int

    /**
     * A made .hts ([hts]) written again as [out] with LZ4 entries by the core's joey64_texpack_repack_resume (research idea
     * 2, 2026-12-07: zlib entries took 2-5x as long to unpack in play); [listener] gets the KB of [hts] read. It goes on
     * from the last save point an earlier pass left in [out] and [note]; an older core always starts over. [stats] (5):
     * textures and bytes gone on with, ms checking them, save points, ms on those. -1: the core has no such call, -2: the
     * core can't be opened; else the textures written (0: nothing made, [out] and [note] removed).
     */
    @JvmStatic external fun repack(corePath: String, hts: String, out: String, note: String, stats: LongArray, listener: Listener): Int

    /** The bundled core (as MainActivity finds it; older test builds carry it under upstream's file names). */
    fun corePath(context: Context): String =
        listOf("libjoey64_libretro_android.so", "libmupen64plus_next_libretro_android.so", "mupen64plus_next_libretro_android.so")
            .map { File(context.applicationInfo.nativeLibraryDir, it) }
            .firstOrNull { it.exists() }?.path ?: File(context.applicationInfo.nativeLibraryDir, "libjoey64_libretro_android.so").path
}
