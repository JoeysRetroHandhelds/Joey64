package com.joeysretro.joey64.video

/**
 * Automatic widescreen (the core's N64_WIDE: a 4:3 perspective widened, the 2D kept in proportion; development prototype,
 * CX-1220-069/070). Never stacked on a widescreen code: the code's picture is the code's alone, and the core stands down
 * by itself on a widescreen projection too (core 569ab4d6). Decided once per start, like Video's Widescreen row (AT_START):
 * a change to the row, to the game's cheats or a restart gets a fresh decision at the next start.
 *
 * Video's Widescreen row is this alone since 2026-12-20: it never picks a widescreen code (those are on the Cheats page,
 * turned on by hand), and a game not on [QUALIFIED] gets nothing from it.
 *
 * On only when all hold: the development switch ([enabled]: debug builds with files/dev_autowide; never in release
 * until approved), a game on the working list ([QUALIFIED], by ROM MD5: checked on a device, 4:3 unchanged and the 2D in
 * proportion), the Widescreen row not Off, no 16:9 mode of the game's own, none of the user's cheats is one of the
 * game's widescreen codes, not in a netplay room, and no N64_WIDE from --es env.
 */
object AutoWide {
    /** Verified copies (Odin 3 Portal 2026-12-20 panel: 4:3 exact, 3D widened, 2D corrected), by ROM MD5. */
    val QUALIFIED = mapOf(
        "20b854b239203baf6c961b850a4a51a2" to "Super Mario 64 (USA)",
        "80e5019c9dd12648f909b3a5715ed580" to "Super Mario Star Road Final - Deluxe Edition",
        "b29599651a13f681c9923d69354bf4a3" to "Banjo-Kazooie (USA)",
        "b11f476d4bc8e039355241e871dc08cf" to "Banjo-Kazooie (USA) (Rev 1)",
        "06a43bacf5c0687f596df9b018ca6d7f" to "Banjo-Kazooie (Europe) (En,Fr,De)",
    )

    const val ENV = "N64_WIDE"
    const val VALUE = "1" // 4:3 to 16:9

    /**
     * Games whose items at the picture's side move on to the wide picture's side, by ROM MD5 (the core's N64_WIDE_EDGE).
     * Per game: in others an item near the side belongs with its neighbours (about 50 of 324 save states come apart).
     * Pokemon Snap: its film counter runs off the right side, and squeezed with the rest it stops in mid-picture.
     * Not a list of games that are widened: that is [QUALIFIED] alone.
     */
    val EDGE_GAMES = mapOf(
        "fc3c9329b7cdd67cf7650abf63b9a580" to "Pokemon Snap (USA)",
    )
    const val EDGE_ENV = "N64_WIDE_EDGE"

    /** One halfword of the game's memory: where, the value for a 16:9 picture, and the game's own. */
    data class Poke(val address: Int, val wide: Int, val own: Int)

    /**
     * Games that leave out the scenery at the sides themselves, by ROM MD5: their own camera is made 16:9, so the game
     * draws it, and the core only keeps the 2D in proportion (its N64_WIDE_CODE). Never without the core's part.
     * It writes the game's memory, so it is off in Hardcore and in a netplay room, and a save state is written with the
     * game's own values ([NativeBridge.setWideCamera]), so it loads the same with widescreen off.
     * Banjo-Kazooie: the USA addresses are Project64's "16:9 Widescreen" enhancement (project64/project64,
     * Config/Enhancements); Europe's are the same words found in its data. All three ROMs hold these own values there.
     */
    val CAMERA_GAMES = mapOf(
        "b29599651a13f681c9923d69354bf4a3" to banjo(0x277A0C, 0x277A10, 0x275D24),
        "b11f476d4bc8e039355241e871dc08cf" to banjo(0x27683C, 0x276840, 0x274B74),
        "06a43bacf5c0687f596df9b018ca6d7f" to banjo(0x27773C, 0x277740, 0x275A74),
    )
    const val CAMERA_ENV = "N64_WIDE_CODE"

    /** The two angles scenery is left out past (45 degrees to 180) and the camera's aspect (1.35 to 1.80). */
    private fun banjo(left: Int, right: Int, aspect: Int) =
        listOf(Poke(left, 0x4334, 0x4234), Poke(right, 0x4334, 0x4234), Poke(aspect, 0x3FE6, 0x3FAD))

    fun cameraOf(md5: String?): List<Poke>? = md5?.let { CAMERA_GAMES[it.lowercase()] }

    /** [pokes] as a code line for the core. */
    fun cameraLine(pokes: List<Poke>): String = pokes.joinToString(",") { "81%06X %04X".format(it.address, it.wide) }

    /** Whether a code in [userLines] writes any of [pokes]' bytes: the user's code is the one that stays. */
    fun writesCamera(userLines: List<String>, pokes: List<Poke>): Boolean {
        val at = pokes.flatMap { listOf(it.address, it.address + 1) }.toSet()
        return userLines.flatMap { norm(it) }.any { part ->
            val a = part.substringBefore(' ').toLongOrNull(16) ?: return@any false
            val from = (a and 0xFFFFFF).toInt()
            when ((a shr 24).toInt()) {
                0x80, 0xA0, 0x88, 0xA8 -> from in at
                0x81, 0xA1, 0x89, 0xA9 -> from in at || from + 1 in at
                else -> false
            }
        }
    }

    /** Every variable a start may set: unset before each start, so one game's never reaches the next. */
    val ENVS = listOf(ENV, EDGE_ENV, CAMERA_ENV)

    /** The process environment of a widened start of this game. */
    fun envFor(md5: String?): Map<String, String> = buildMap {
        put(ENV, VALUE)
        if (md5 != null && md5.lowercase() in EDGE_GAMES) put(EDGE_ENV, "1")
        if (cameraOf(md5) != null) put(CAMERA_ENV, "1")
    }

    /** Whether Video's Widescreen row can turn it on for this game: the switch is set and the game is on the list. */
    fun listed(enabled: Boolean, md5: String?): Boolean = enabled && md5 != null && md5.lowercase() in QUALIFIED

    /** The row's stored value is Off. Any other ("auto", or a code's name stored before 2026-12-20) means on. */
    fun rowOff(value: String): Boolean = value == "off" || value.isEmpty()

    /** [quiet]: the development switch is off, so nothing at all changes (not even the log line). */
    data class Decision(val on: Boolean, val why: String, val quiet: Boolean = false, val md5: String? = null) {
        /** The process environment to set for this start (empty when off: the core's default, nothing widened). */
        val env: Map<String, String> get() = if (on) envFor(md5) else emptyMap()
    }

    /** A code line as the core reads it, for comparing the user's cheats with the game's widescreen codes. */
    internal fun norm(line: String): Set<String> =
        line.split(',', ';', '\n').map { it.trim().uppercase().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.toSet()

    /** Whether any of [userLines] (the Cheats page's codes left on) carries one of the game's widescreen codes [wideCodes]. */
    fun userHasWideCode(userLines: List<String>, wideCodes: List<String>): Boolean {
        val wide = wideCodes.map { norm(it) }.filter { it.isNotEmpty() }
        if (wide.isEmpty()) return false
        val user = userLines.flatMap { norm(it) }.toSet()
        return wide.any { user.containsAll(it) }
    }

    fun decide(enabled: Boolean, md5: String?, widescreenRow: String, extras: ExtrasOn, userLines: List<String>,
               wideCodes: List<String>, room: Boolean, devEnvWide: Boolean, hardcore: Boolean = false): Decision = when {
        !enabled -> Decision(false, "off (development switch not set)", quiet = true)
        devEnvWide -> Decision(false, "off (--es env sets N64_WIDE)")
        md5 == null || md5.lowercase() !in QUALIFIED -> Decision(false, "off (not a qualified game)")
        room -> Decision(false, "off in a netplay room")
        rowOff(widescreenRow) -> Decision(false, "off (Widescreen is off)")
        hardcore && cameraOf(md5) != null -> Decision(false, "off in Hardcore (this game's camera is changed in its memory)")
        extras.shape != null -> Decision(false, "off (the game's own 16:9 mode)")
        userHasWideCode(userLines, wideCodes) || cameraOf(md5)?.let { writesCamera(userLines, it) } == true -> Decision(false, "off (a widescreen code is on in Cheats: no stacking)")
        else -> Decision(true, "on for ${QUALIFIED[md5.lowercase()]} (${envFor(md5).entries.joinToString(",")})", md5 = md5)
    }

    /** Aspect ratio's Auto follows the widened picture: 16:9 while on. */
    fun shaped(on: ExtrasOn, d: Decision): ExtrasOn = when {
        d.quiet -> on
        !d.on -> on.copy(autoWide = false, log = on.log + ", automatic widescreen ${d.why}")
        else -> on.copy(shape = 16 to 9, autoWide = true, camera = cameraOf(d.md5).orEmpty(), log = on.log + ", automatic widescreen ${d.why}")
    }

    /**
     * A mid-game change on the Cheats page while widened: a widescreen code turned on is kept (the user's pick; codes only
     * in Cheats) and the core stands down on its projection for the rest of the play; true when that happened.
     */
    fun cheatsStackNow(widened: Boolean, userLines: List<String>, wideCodes: List<String>): Boolean =
        widened && userHasWideCode(userLines, wideCodes)

    /** The game camera's code line to go with [userLines] in this play, or none: a code of the user's on the same memory wins. */
    fun cameraLines(on: ExtrasOn, userLines: List<String>): List<String> =
        if (!on.autoWide || on.camera.isEmpty() || writesCamera(userLines, on.camera) || userHasWideCode(userLines, on.wideCodes)) emptyList()
        else listOf(cameraLine(on.camera))
}
