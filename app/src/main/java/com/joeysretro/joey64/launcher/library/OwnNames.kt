package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.data.LibraryGame

/**
 * The names the user gave their games (Rename, finished-rename mockup 2026-12-26). Name style and Tidy names leave them as they
 * were typed: "Mario (hard)" isn't cut at its bracket, and a page that only has the name as text knows it by this list.
 */
object OwnNames {
    const val MAX = 60

    @Volatile private var names: Set<String> = emptySet()

    fun set(games: List<LibraryGame>) { val now = games.mapNotNullTo(HashSet()) { it.ownName }; if (now != names) names = now }
    /** The game screen's own process: the name its game was started with. */
    fun add(name: String) { if (name !in names) names = names + name }
    operator fun contains(name: String) = name in names

    /** What was typed as a name: one line, [MAX] at most; null when nothing is left. */
    fun clean(typed: String?): String? = typed?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX)?.trim()?.ifEmpty { null }
}
