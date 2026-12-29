package com.joeysretro.joey64.video

/**
 * The shape the state's picture held over a start is shown at (HeldPicture), known before the ROM is unpacked: the
 * decisions prepareGame makes ([ExtrasOn]), from what the start already says of the game. Without it the picture went up
 * at 4:3 and stretched to 16:9 once the game was ready (~0.15 s later).
 */
object HeldShape {
    /**
     * What is known of a game without its ROM: [md5], the header game code and the cheat lists' key ("CRC1-CRC2-CC").
     * Kept from play to play by save name, as a start from another app says none of it and the library's says no key.
     */
    data class Game(val md5: String? = null, val gameCode: String? = null, val headerKey: String? = null) {
        /** This, with what it doesn't say taken from [kept], unless that is another ROM's. */
        fun or(kept: Game?): Game = if (kept == null || (md5 != null && kept.md5 != null && !md5.equals(kept.md5, true))) this
            else Game(md5 ?: kept.md5, gameCode ?: kept.gameCode, headerKey ?: kept.headerKey)

        val cropKey: String? get() = GameCrop.keyOf(gameCode, md5)

        fun text(): String = listOf(md5, gameCode, headerKey).joinToString("|") { it.orEmpty() }

        companion object {
            fun of(text: String?): Game? = text?.split('|')?.takeIf { it.size == 3 }?.map { s -> s.ifEmpty { null } }?.let { (m, c, k) -> Game(m, c, k) }
        }
    }

    /**
     * The shape this start's game will have, as prepareGame decides it. [cheats]: the codes left on, [wideShapes]: the
     * game's widescreen codes in the lists. [mark]: the picture's shape saved with it (FramePicture.shapeOf). A start from a
     * state plays in Casual, so Hardcore changes nothing here.
     */
    fun extras(v: VideoSettings, game: Game, mark: Int?, cheats: List<String>, wideShapes: Map<String, Pair<Int, Int>>,
               room: Boolean, devEnvWide: Boolean, parallel: Boolean): ExtrasOn {
        val base = ExtrasOn.NONE.copy(wideCodes = wideShapes.keys.toList(), wideShapes = wideShapes)
        // (A mark is only on a widened game's picture, so without the MD5 it says the own mode wasn't used.)
        val on = if (game.md5 == null && mark != null) base else ExtrasOn.withOwnMode(base, game.gameCode, v, false, game.md5)
        // Only a game on the list has a marked picture, so the mark says so when nothing else does.
        val md5 = game.md5 ?: if (mark != null) AutoWide.QUALIFIED.keys.first() else null
        val d = AutoWide.decide(md5, v[VideoKey.Widescreen], on, cheats, on.wideCodes, room, devEnvWide, false, parallel)
        return ExtrasOn.withUserCode(AutoWide.shaped(on, d), cheats)
    }

    /**
     * Whether the picture is a 4:3 one in a game now widened, so shown at 4:3: a menu, or a state saved with Widescreen
     * off (no [mark]: the mark is as old as automatic widescreen).
     */
    fun flat(on: ExtrasOn, mark: Int?): Boolean = on.autoWide && mark != 2
}
