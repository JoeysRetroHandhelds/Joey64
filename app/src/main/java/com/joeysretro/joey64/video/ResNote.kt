package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.R
import java.io.File

/**
 * The note in Settings › Video › Resolution (resnote layout A, 2026-11-16; picked by specs, never by model name): one
 * box under the panel's text when this device's memory or GPU makes the higher sizes slow. It never changes the setting;
 * Native stays the default everywhere.
 *
 * It starts at the first step where a game we played stays below 58 fps for 5 seconds, with the tile cover on
 * (2026-12-27; the six heaviest games of the bench, with the speed limit; a pause while shaders are built doesn't count). In [text]'s order:
 * - 2 GB of memory or less (total RAM up to 2.2 GB as Android reports it): [RAM]. It wins over the GPU's.
 * - Adreno 610 and 613: [GPU1X]. 2x is below 60 fps in every game played, 1.5x in 2 of 4 on the 613.
 * - Mali-G52: [GPU2X_MANY]. 10 of 23 games below 60 fps at 2x.
 * - Adreno 722: [GPU4X_FEW]. One of 33 scenes at 4x (Gauntlet Legends, 57 fps).
 * - A GPU with a first step in [slowFrom]: [FROM] with that step.
 * - None of these: no note. The Adreno 735 and 740 hold 4x, the most they can draw, in 23 of 23 games.
 *
 * The launcher doesn't open Vulkan, so the GPU comes from what the game screen found at its last start ([remember],
 * "gpu_family" in the "device" prefs), else what the pipeline warm-up found, else kgsl's gpu_model (Adreno only).
 */
object ResNote {
    /** A note: its string, and the step the string names (as [ResStep.value]: "2.5"), when it takes one. */
    data class Note(val text: Int, val step: String? = null) {
        fun words(get: (Int, Array<Any>) -> String): String =
            get(text, if (step == null) emptyArray() else arrayOf(ResStep.of(step)?.label ?: step))
    }

    val RAM = Note(R.string.resnote_ram)
    val GPU1X = Note(R.string.resnote_gpu1x)
    val GPU2X_MANY = Note(R.string.resnote_gpu2x_many)
    val GPU4X_FEW = Note(R.string.resnote_gpu4x_few)

    /** "On this device [step] and higher can run below full speed in heavier games." */
    fun from(step: String) = Note(R.string.resnote_from, step)

    /** The first step that is slow in heavier games, for the GPUs we played (games below 58 fps, of the heaviest). */
    private val SLOW_FROM = mapOf(
        "mali57" to "2.5",    // 2x 0 of 3; 2.5x 3 of 3; 3x 5 of 6
        "adreno710" to "3",   // 2.5x 0 of 3; 3x 3 of 6; 4x 5 of 6
        "adreno650" to "3",   // 2.5x 0 of 3; 3x 2 of 6; 4x 3 of 6
        "mali615" to "5",     // 5x 2 of 6; 6x 3 of 6; 8x 6 of 6
        "adreno830" to "8",   // 8x 2 of 6; 9x 3 of 6
        "adreno840" to "8", "adreno850" to "8", // the 830's; one player's report only (GoldenEye 35-40 fps at 8x on an 850)
        "adreno735" to null, "adreno740" to null, // 4x at full speed in 23 of 23
    )

    /** The first slow step for the GPU of [familyKey], or null: [SLOW_FROM], else the tier it was in before (not measured). */
    fun slowFrom(familyKey: String?): String? = when {
        familyKey in SLOW_FROM -> SLOW_FROM[familyKey]
        lowGpu(familyKey) -> "2"
        adreno(familyKey) in 730..749 -> "4"
        else -> null
    }

    /** Whether [totalMem] bytes is a 2 GB device (the note's [RAM_LIMIT] rule). 4x and up stay choosable on one. */
    fun lowRam(totalMem: Long) = totalMem in 1..RAM_LIMIT

    /** This device's total memory, as ActivityManager counts it. */
    fun totalMem(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        return android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }

    fun lowRam(context: Context) = lowRam(totalMem(context))

    /**
     * Settings › Emulation › Run-ahead's note (runahead mockup screen 2, 2026-11-17). Run-ahead costs processor time, so
     * it has a list of its own, whatever Resolution's note says: 2 GB devices and [lowGpu] (Flip: 2 frames 27-34 fps
     * without the limit; the Duo's 722: 4 frames 54-65).
     */
    val RUN_AHEAD = R.string.resnote_run_ahead

    /** Run-ahead's note for a device with [totalMem] bytes and the GPU [familyKey], or null. */
    fun runAhead(totalMem: Long, familyKey: String?): Int? = if (lowRam(totalMem) || lowGpu(familyKey)) RUN_AHEAD else null

    /** Run-ahead's note for this device. */
    fun runAhead(context: Context): Int? = runAhead(totalMem(context), family(context))

    /** 2.2 GB, in bytes, as ActivityManager's totalMem counts them. */
    const val RAM_LIMIT = 2_200L * 1024 * 1024

    private val LOW_MALI = setOf(31, 51, 52, 57, 68, 71, 72, 76, 77, 78)

    /** The Adreno's number in [familyKey] (GpuRules.familyKey: "adreno722"), 0 for another GPU or none known. */
    private fun adreno(familyKey: String?): Int =
        familyKey?.takeIf { it.startsWith("adreno") }?.removePrefix("adreno")?.toIntOrNull() ?: 0

    /** Whether the GPU of [familyKey] is in a slower chip: an Adreno below 730, or a Mali below the G610. */
    fun lowGpu(familyKey: String?): Boolean = adreno(familyKey) in 1..729 ||
        familyKey?.takeIf { it.startsWith("mali") }?.removePrefix("mali")?.toIntOrNull() in LOW_MALI

    /** The note for a device with [totalMem] bytes and the GPU [familyKey], or null for none. */
    fun text(totalMem: Long, familyKey: String?): Note? = when {
        lowRam(totalMem) -> RAM
        familyKey == "adreno610" || familyKey == "adreno613" -> GPU1X
        familyKey == "mali52" -> GPU2X_MANY
        familyKey == "adreno722" -> GPU4X_FEW
        else -> slowFrom(familyKey)?.let(::from)
    }

    /** This device's note (reads the memory and the kept GPU; cheap enough for the main thread). */
    fun of(context: Context): Note? = text(totalMem(context), family(context))

    /** This device's GPU family key: the one the game screen kept, else the warm-up's (before the first game), else kgsl's. */
    fun family(context: Context): String? =
        family(context.getSharedPreferences("device", Context.MODE_PRIVATE).getString(PREF, null), PipelineWarmup.family(context), ::kgslFamily)

    fun family(game: String?, warmUp: String?, kgsl: () -> String?): String? = PipelineWarmup.ruleFamily(game, warmUp) ?: kgsl()

    /** The game screen keeps the GPU it found ([com.joeysretro.joey64.GpuRules.familyKey]) for [of]. */
    fun remember(context: Context, familyKey: String) {
        context.getSharedPreferences("device", Context.MODE_PRIVATE).edit().putString(PREF, familyKey).apply()
    }

    private fun kgslFamily(): String? = try {
        File("/sys/class/kgsl/kgsl-3d0/gpu_model").readText().trim().takeIf { it.isNotEmpty() }
            ?.let { com.joeysretro.joey64.GpuRules.familyKey(com.joeysretro.joey64.GpuRules.family(0x5143, "", it)) }
    } catch (e: Exception) { null }

    private const val PREF = "gpu_family"
}
