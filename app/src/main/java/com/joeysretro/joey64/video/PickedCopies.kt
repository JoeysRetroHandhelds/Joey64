package com.joeysretro.joey64.video

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Which of the files copied from the picked RetroArch folders (`files/video/slang/<folder>/`, `files/video/overlays/<folder>/`)
 * are in use. Looking through the lists copies every preset and overlay that gets drawn, tens of MB for some presets, so
 * only the used ones go in backups and the data folder's settings copy ([com.joeysretro.joey64.saves.AppBackup]). A copy
 * left out is made again from the picked folder when it's needed ([SlangStore.ensure], [RaOverlayStore.ensure]).
 */
object PickedCopies {
    private const val SLANG = "video/slang/"
    private const val OVERLAYS = "video/overlays/"

    /** [path] ("video/slang/<folder>/crt/a.slang", relative to files/) is such a copy, not one of the lists' own files. */
    fun isCopy(path: String): Boolean = listOf(SLANG, OVERLAYS).any { path.startsWith(it) && '/' in path.removePrefix(it) }

    /** The copies in use, as paths relative to files/: [files] one by one, and everything under [folders]. */
    class Used(val files: Set<String>, val folders: Set<String>)

    /** Whether [path] (relative to files/) goes in a backup. */
    fun keeps(path: String, used: Used): Boolean = !isCopy(path) || path in used.files || used.folders.any { path.startsWith(it) }

    /**
     * What the settings in [video] (`files/video`) use: every Shader and Sides value in All games, the games and Your
     * presets, the lists' Recent, and the overlays with a Place the game of their own. A folder is kept whole when Match
     * each game is set to it, and when a preset in it can't be followed to all its files.
     */
    fun used(video: File): Used {
        val values = LinkedHashSet<String>()
        fun json(f: File) {
            try { if (f.isFile) strings(JSONObject(f.readText()), values) } catch (e: Exception) { }
        }
        json(File(video, "all.json"))
        for (d in listOf("games", "presets")) File(video, d).listFiles()?.filter { it.name.endsWith(".json") }?.forEach { json(it) }
        json(File(video, "slang/recent.json")); json(File(video, "overlays/recent.json")); json(File(video, "overlays/places.json"))

        val files = HashSet<String>()
        val folders = HashSet<String>()
        for (v in values) try {
            when {
                Slang.isSlang(v) -> {
                    val (folder, rel) = split(v.removePrefix(Slang.PREFIX)) ?: continue
                    val root = Slang.under(File(video, "slang"), folder)
                    if (!Slang.under(root, rel).isFile) continue // no copy yet
                    val deps = Slang.deps(rel, { p -> Slang.under(root, p).takeIf { it.isFile }?.readText() }, { p -> Slang.under(root, p).isFile })
                    if (deps.missing.isEmpty()) deps.files.mapTo(files) { "$SLANG$folder/$it" } else folders += "$SLANG$folder/"
                }
                RaOverlay.isOverlay(v) -> {
                    val (folder, rel) = split(v.removePrefix(RaOverlay.PREFIX)) ?: continue
                    val cfg = Slang.under(File(video, "overlays"), "$folder/$rel")
                    if (!cfg.isFile) continue
                    files += "$OVERLAYS$folder/$rel"
                    RaOverlay.parse(cfg.readText(), rel).images.mapTo(files) { "$OVERLAYS$folder/${it.path}" }
                }
                RaOverlay.isMatch(v) -> v.removePrefix(RaOverlay.MATCH).takeIf { it.isNotEmpty() }?.let { folders += "$OVERLAYS$it/" }
            }
        } catch (e: Exception) {
            // A value that can't be followed: its folder is kept whole, as before.
            val at = v.substringAfter(':').substringBefore('/')
            if (at.isNotEmpty()) folders += (if (Slang.isSlang(v)) SLANG else OVERLAYS) + "$at/"
        }
        return Used(files, folders)
    }

    /** "<folder>" and the path in it. */
    private fun split(value: String): Pair<String, String>? =
        value.indexOf('/').takeIf { it > 0 && it < value.length - 1 }?.let { value.substring(0, it) to value.substring(it + 1) }

    /** Every string in [o] that names a preset or overlay, keys included (places.json has them as keys). */
    private fun strings(o: Any?, out: MutableSet<String>) {
        when (o) {
            is JSONObject -> for (k in o.keys()) { strings(k, out); strings(o.opt(k), out) }
            is JSONArray -> for (i in 0 until o.length()) strings(o.opt(i), out)
            is String -> if (Slang.isSlang(o) || RaOverlay.isOverlay(o) || RaOverlay.isMatch(o)) out += o
        }
    }
}
