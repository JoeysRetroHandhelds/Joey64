package com.joeysretro.joey64.video

import android.content.Context

/**
 * The popup at game start for a game with a 16:9 mode of its own ([OwnWidescreen]) that Widescreen stretches to 16:9
 * (2026-12-21): the picture is only right with the game's own option on, and Joey64 can't see whether it is. OK, or Don't
 * show again for this game (kept per game, by ROM MD5, else the save name).
 */
object OwnWideNote {
    private const val PREFS = "own_wide_note"
    private const val HIDDEN = "hidden"

    /**
     * Whether this start shows it: the picture is stretched for the game's own mode ([ExtrasOn.ownMode]) and Aspect ratio
     * leaves it so, no widescreen code on in Cheats (that fills 16:9 without the game's option), not in a netplay room
     * (the popup pauses the game, for everyone there), and not turned off for this game.
     */
    fun due(on: ExtrasOn, v: VideoSettings, cheats: List<String>, room: Boolean, hidden: Boolean): Boolean =
        on.ownMode && VideoApply.aspect(v, on.shape) == 16 to 9 && !room && !hidden && !AutoWide.userHasWideCode(cheats, on.wideCodes)

    /** What a game is remembered by, or null when there's nothing to know it by. */
    fun key(md5: String?, saveName: String): String? = md5?.lowercase()?.ifEmpty { null } ?: saveName.ifEmpty { null }

    fun hidden(c: Context, key: String?): Boolean =
        key != null && key in c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(HIDDEN, emptySet()).orEmpty()

    fun hide(c: Context, key: String?) {
        if (key == null) return
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // A new set: the one getStringSet gives must not be changed.
        p.edit().putStringSet(HIDDEN, p.getStringSet(HIDDEN, emptySet()).orEmpty() + key).apply()
    }
}
