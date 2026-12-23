package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.FileSpace

/** Finds another emulator's folder by its name when a folder above it was picked (Import from RetroArch and M64Plus FZ). */
object NamedFolders {
    /** Folders listed at most, so a picked SD card with a folder per game stays a short look. */
    const val MAX_LISTED = 200

    /**
     * The folders with one of [names] (in any case) one or two levels below [space]'s root, the nearest first. Lists the
     * root and at most [MAX_LISTED] folders in it, nothing deeper and no files. Not looked into: hidden folders, Android
     * (its app folders can't be read through a picked folder) and a folder already found.
     */
    fun below(space: FileSpace, names: Set<String>): List<List<String>> {
        fun named(name: String) = names.any { it.equals(name, ignoreCase = true) }
        fun dirs(at: List<String>) = space.list(at).filter { it.isDir && !it.name.startsWith(".") }.map { it.name }
        val (near, others) = dirs(emptyList()).partition(::named)
        val further = others.asSequence().filterNot { it.equals("Android", ignoreCase = true) }.take(MAX_LISTED)
            .flatMap { top -> dirs(listOf(top)).filter(::named).map { listOf(top, it) } }
        return near.map { listOf(it) } + further
    }
}
