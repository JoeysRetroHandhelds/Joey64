package com.joeysretro.joey64.launcher

import android.content.Intent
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
     * or [Rom]: any other game that didn't start, which the library says with "<game> won't start" (approved problem
     * screens 2026-11-08, screens 1-2) and [why].
     */
    enum class Need { Bios, Cart, Rom,
        /** Netplay (approved screens): the room was lost mid-game, couldn't be reached, or has another copy of the game. */
        NetLost, NetUnreachable, NetMismatch,
        /** The room turned the player down: full, or the player asked for is taken (approved mockup B 2026-11-10, with Try again). */
        NetTurnedDown,
        /** The host closed the room mid-game (2026-11-12, not "lost the connection"). */
        NetHostClosed }

    /** Why a game didn't start, for its Details' What happened line. */
    enum class Why(@androidx.annotation.StringRes val text: Int) {
        Unreadable(com.joeysretro.joey64.R.string.problem_why_unreadable),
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
}
