package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.states.QuitStage

/** IO thread only. Both imports and folder moves need the same settled view of saves. */
internal object SaveTransfer {
    fun awaitWrites() = GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)

    fun prepare(context: Context) = settle(
        ::awaitWrites,
        { SrmSync.pushAll(context) },
        { GameStates.commitAllNow(context) },
        { QuitStage.waiting(context).isNotEmpty() },
    )

    internal fun settle(await: () -> Boolean, push: () -> Unit, commit: () -> Unit, pending: () -> Boolean): Boolean {
        if (!await()) return false
        push()
        commit()
        // commitAllNow logs individual failures. Staged files must not disappear from the clash list.
        return !pending()
    }
}
