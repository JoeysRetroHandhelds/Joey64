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
    )

    const val ENV = "N64_WIDE"
    const val VALUE = "1" // 4:3 to 16:9

    /** Whether Video's Widescreen row can turn it on for this game: the switch is set and the game is on the list. */
    fun listed(enabled: Boolean, md5: String?): Boolean = enabled && md5 != null && md5.lowercase() in QUALIFIED

    /** The row's stored value is Off. Any other ("auto", or a code's name stored before 2026-12-20) means on. */
    fun rowOff(value: String): Boolean = value == "off" || value.isEmpty()

    /** [quiet]: the development switch is off, so nothing at all changes (not even the log line). */
    data class Decision(val on: Boolean, val why: String, val quiet: Boolean = false) {
        /** The process environment to set for this start (empty when off: the core's default, nothing widened). */
        val env: Map<String, String> get() = if (on) mapOf(ENV to VALUE) else emptyMap()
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
               wideCodes: List<String>, room: Boolean, devEnvWide: Boolean): Decision = when {
        !enabled -> Decision(false, "off (development switch not set)", quiet = true)
        devEnvWide -> Decision(false, "off (--es env sets N64_WIDE)")
        md5 == null || md5.lowercase() !in QUALIFIED -> Decision(false, "off (not a qualified game)")
        room -> Decision(false, "off in a netplay room")
        rowOff(widescreenRow) -> Decision(false, "off (Widescreen is off)")
        extras.shape != null -> Decision(false, "off (the game's own 16:9 mode)")
        userHasWideCode(userLines, wideCodes) -> Decision(false, "off (a widescreen code is on in Cheats: no stacking)")
        else -> Decision(true, "on for ${QUALIFIED[md5.lowercase()]} ($ENV=$VALUE)")
    }

    /** Aspect ratio's Auto follows the widened picture: 16:9 while on. */
    fun shaped(on: ExtrasOn, d: Decision): ExtrasOn = when {
        d.quiet -> on
        !d.on -> on.copy(autoWide = false, log = on.log + ", automatic widescreen ${d.why}")
        else -> on.copy(shape = 16 to 9, autoWide = true, log = on.log + ", automatic widescreen ${d.why}")
    }

    /**
     * A mid-game change on the Cheats page while widened: a widescreen code turned on is kept (the user's pick; codes only
     * in Cheats) and the core stands down on its projection for the rest of the play; true when that happened.
     */
    fun cheatsStackNow(widened: Boolean, userLines: List<String>, wideCodes: List<String>): Boolean =
        widened && userHasWideCode(userLines, wideCodes)
}
