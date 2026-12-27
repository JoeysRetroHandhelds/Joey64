package com.joeysretro.joey64.launcher

import android.content.Intent
import com.joeysretro.joey64.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A game the launcher started that could not start (code audit 2, finding 2): a 64DD disk whose region has no IPL BIOS
 * (only IPL_DEV.n64 there and a Japanese disk) made the core shut down and the game screen close. The library, in the
 * same process, asks for the BIOS again with the existing popup ([LibraryModel.needsBios]). A start from another app
 * just closes.
 */
object GameStartFailed {
    /**
     * What the disk needed: its region's IPL BIOS, or its cartridge (EXTRA_DD_CART didn't unpack, code audit 2 finding 4);
     * or [Rom]: any other game that didn't start, which the library says with "<game> won't start" (problem
     * screens 2026-11-08, screens 1-2) and [why].
     */
    enum class Need { Bios, Cart, Rom,
        /** Netplay (screens): the room was lost mid-game, couldn't be reached, or has another copy of the game. */
        NetLost, NetUnreachable, NetMismatch,
        /** The room turned the player down: full, or the player asked for is taken (mockup B 2026-11-10, with Try again). */
        NetTurnedDown,
        /** The host closed the room mid-game (2026-11-12, not "lost the connection"). */
        NetHostClosed,
        /** The room's host has another version of Joey64. */
        NetVersion }

    /** Why a game didn't start, for its Details' What happened line. */
    enum class Why(@androidx.annotation.StringRes val text: Int) {
        Unreadable(com.joeysretro.joey64.R.string.problem_why_unreadable),
        NoRoom(com.joeysretro.joey64.R.string.problem_why_no_room),
        Refused(com.joeysretro.joey64.R.string.problem_why_refused),
        Stopped(com.joeysretro.joey64.R.string.problem_why_stopped),
        Playing(com.joeysretro.joey64.R.string.problem_why_playing),
    }
    /** Only for the generic shutdown case. Disk, network and GPU errors have their own paths.
     * Compare with the counter before this start, as the host may have run another game. */
    internal fun stopped(startDrawn: Int, drawn: Int): Why =
        if (drawn > startDrawn) Why.Playing else Why.Stopped

    /** [development]: a [Need.Bios] for a development disk, which starts from IPL_DEV.n64 or IPL.n64, not Japan v1.2. */
    class Failed(val need: Need, val intent: Intent, val why: Why? = null, val development: Boolean = false)

    private val _failed = MutableStateFlow<Failed?>(null)
    /** The disk start that failed, until the library takes it. */
    val failed: StateFlow<Failed?> = _failed

    fun diskNeedsBios(intent: Intent, development: Boolean = false) { _failed.value = Failed(Need.Bios, intent, development = development) }
    fun diskNeedsCart(intent: Intent) { _failed.value = Failed(Need.Cart, intent) }
    fun romFailed(intent: Intent, why: Why) { _failed.value = Failed(Need.Rom, intent, why) }
    /** A netplay game that ended or didn't start: [code] is [com.joeysretro.joey64.NativeBridge.coreShutDown]'s 3, 4, 5, 6 or 8. */
    fun netEnded(intent: Intent, code: Int) {
        _failed.value = Failed(needOf(code), intent)
    }
    internal fun needOf(code: Int) = when (code) {
        3 -> Need.NetLost; 4 -> Need.NetUnreachable; 5 -> Need.NetTurnedDown; 8 -> Need.NetHostClosed; else -> Need.NetMismatch
    }

    /** The library took it. */
    fun take() { _failed.value = null }

    /** The "<game> won't start" the library has up now; null once it was closed. */
    @Volatile var showing: Failed? = null

    private const val CARRY = "com.joeysretro.joey64.START_FAILED_"
    /** What the library's popup reads of the game's start. */
    private val CARRIED get() = listOf(MainActivity.EXTRA_MD5, MainActivity.EXTRA_SOURCE_URI, MainActivity.EXTRA_SOURCE_NAME)

    /** The process ends for a stuck game while the popup is still up: [library], the fresh library's start, takes it along. */
    fun carry(library: Intent) {
        val f = showing?.takeIf { it.need == Need.Rom } ?: return
        library.putExtra(CARRY + "why", (f.why ?: Why.Refused).name)
        for (k in CARRIED) f.intent.getStringExtra(k)?.let { library.putExtra(CARRY + k, it) }
    }

    /** The fresh library's start: says again what [carry] brought, once. */
    fun carried(library: Intent?) {
        val why = library?.getStringExtra(CARRY + "why") ?: return
        val game = Intent()
        for (k in CARRIED) { library.getStringExtra(CARRY + k)?.let { game.putExtra(k, it) }; library.removeExtra(CARRY + k) }
        library.removeExtra(CARRY + "why")
        romFailed(game, Why.entries.firstOrNull { it.name == why } ?: Why.Refused)
    }
}
