package com.joeysretro.joey64.video

import android.content.Context
import java.io.IOException

/**
 * Trim the game's border, one border for the whole play (Joey 2026-12-08: "we were just cropping the black border
 * that is consistent throughout the game, not doing it scene by scene"). The core reports the game's VI area as it
 * plays and the border used to follow it: Pokemon Stadium 2 blanks the screen at every screen change, so its picture
 * showed uncut for 20 pictures and then zoomed in each time (player video, 2026-12-08).
 *
 * `assets/gametrim.tsv`: each game's border by its full header code (region letter included: PAL copies have their
 * own), left / top / right / bottom in ten thousandths of the picture, the smallest the game showed on each edge over
 * every VI area held 2 s or more in our compat logs (blanked screens left out), so no scene loses picture. Made by
 * scratchpad trimtable.py from ~9800 result folders (2026-12-08): 791 codes, 786 with a border. A game not listed
 * keeps the first border the core reports for the play (libretro_host.cpp readViTrim).
 */
object GameTrim {
    @Volatile private var table: Map<String, IntArray>? = null

    /** [gameCode]'s measured border (4 values), or null when it has none listed. */
    fun of(ctx: Context, gameCode: String?): IntArray? {
        val code = gameCode?.takeIf { it.length >= 4 }?.take(4)?.uppercase() ?: return null
        return load(ctx)[code]
    }

    private fun load(ctx: Context): Map<String, IntArray> = table ?: synchronized(this) {
        table ?: (try {
            ctx.assets.open("gametrim.tsv").bufferedReader().use { parse(it.readText()) }
        } catch (e: IOException) {
            emptyMap()
        }).also { table = it }
    }

    /** "code<TAB>l<TAB>t<TAB>r<TAB>b" lines; '#' lines and bad lines are skipped. */
    internal fun parse(text: String): Map<String, IntArray> = text.lineSequence()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 5 || f[0].length != 4) return@mapNotNull null
            val v = f.subList(1, 5).map { it.trim().toIntOrNull() ?: return@mapNotNull null }
            if (v.any { it < 0 || it > 4000 }) return@mapNotNull null
            f[0].uppercase() to v.toIntArray()
        }.toMap()
}
