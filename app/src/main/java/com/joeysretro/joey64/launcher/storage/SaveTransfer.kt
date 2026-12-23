package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.states.GameStates

/** IO thread only. Both imports and folder moves need the same settled view of saves. */
internal object SaveTransfer {
    fun awaitWrites() = GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)

    fun prepare(context: Context) = settle(
        ::awaitWrites,
        { SrmSync.pushAll(context) },
        { GameStates.commitAllNow(context) },
        { GameStates.waiting(context).isNotEmpty() },
    )

    /**
     * [prepare] for an import, before it plans: false while a save is still on its way to the data folder, so the page
     * can say so. An empty working copy (a core cut off while it rewrote it) is no save and doesn't stop the import.
     */
    fun readyForImport(context: Context): Boolean = checked {
        settle(
            ::awaitWrites,
            { SrmSync.pushAll(context, skipEmpty = true) },
            { GameStates.commitAllNow(context) },
            { GameStates.waiting(context).isNotEmpty() },
        )
    }

    /** A check that itself fails counts as not ready: never a plan made from half the saves. */
    internal fun checked(ready: () -> Boolean): Boolean {
        val ok = try { ready() } catch (e: Exception) { JLog.w("Joey64Import", "can't settle the waiting saves: $e"); false }
        if (!ok) JLog.w("Joey64Import", "import stopped before its plan: saves still on their way to the data folder")
        return ok
    }

    internal fun settle(await: () -> Boolean, push: () -> Boolean, commit: () -> Unit, pending: () -> Boolean): Boolean {
        if (!await() || !push()) return false
        commit()
        // commitAllNow logs individual failures. Staged files must not disappear from the clash list.
        return !pending()
    }
}
