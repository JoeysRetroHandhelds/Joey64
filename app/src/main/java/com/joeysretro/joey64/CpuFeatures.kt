package com.joeysretro.joey64

import java.io.File

/**
 * What the CPU can run, from /proc/cpuinfo's Features line (the kernel's HWCAP names). Read once per process.
 * Used to leave out bundled drivers built for newer CPUs ([GpuRules.Driver.needsLse]).
 */
object CpuFeatures {
    private val features: Set<String> by lazy {
        try { parse(File("/proc/cpuinfo").readText()) } catch (e: Exception) { emptySet() }
    }

    /** The Features of every core listed (a big.LITTLE CPU's cores all have them or none do on arm64). */
    fun parse(cpuinfo: String): Set<String> = cpuinfo.lineSequence()
        .filter { it.substringBefore(':').trim().equals("Features", ignoreCase = true) }
        .flatMap { it.substringAfter(':').trim().split(Regex("\\s+")).asSequence() }
        .filter { it.isNotEmpty() }.toSet()

    /**
     * ARMv8.1 LSE atomics ("atomics"). An unreadable cpuinfo counts as having them: every arm64 device we know of
     * lists Features, and leaving drivers out on a guess would take Apex away from devices that run it.
     */
    fun lse(): Boolean = features.isEmpty() || "atomics" in features

    /** For tests: [lse] over a given cpuinfo text. */
    fun lse(cpuinfo: String): Boolean = parse(cpuinfo).let { it.isEmpty() || "atomics" in it }
}
