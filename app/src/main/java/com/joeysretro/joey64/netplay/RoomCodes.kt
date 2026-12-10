package com.joeysretro.joey64.netplay

/**
 * Cheats and codes in a netplay room (settings audit 2026-12-10, N1/P1): off for every player, host and guests alike, so
 * everyone plays the same game. Each player's own cheats, widescreen and 60 fps codes would make the games differ (a
 * desync, or a game only one player sees). The host refuses setCheats / setGameShark in a room and gives the core none.
 */
object RoomCodes {
    /** The cheat lines this play gives the core: the user's and Video's codes, none in a room. */
    fun lines(room: Boolean, user: List<String>, codes: List<String>): List<String> = if (room) emptyList() else user + codes

    /** The room's start pop-up ("Cheats and codes are off"): only when the player had something on. */
    fun says(room: Boolean, user: List<String>, widescreen: String, fps: String): Boolean =
        room && (user.isNotEmpty() || widescreen != "off" || fps != "off")
}
