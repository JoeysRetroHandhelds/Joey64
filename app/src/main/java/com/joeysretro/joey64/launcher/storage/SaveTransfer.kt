package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.states.GameStates
import java.io.File

/** IO thread only. Both imports and folder moves need the same settled view of saves. */
internal object SaveTransfer {
    fun awaitWrites() = GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)

    /** Before a folder move, a backup or a restore. An empty working copy is no save and doesn't stop them ([readyForImport]). */
    fun prepare(context: Context) = settle(
        ::awaitWrites,
        { SrmSync.pushAll(context, skipEmpty = true) },
        { GameStates.commitAllNow(context) },
        { GameStates.waiting(context).isNotEmpty() },
    )

    /**
     * [prepare] for an import, before it plans: null once every waiting save is in the data folder, else why not, so the
     * page can say so. An empty working copy (a core cut off while it rewrote it) is no save and doesn't stop the import.
     */
    fun readyForImport(context: Context): ImportHold? {
        var written = false
        val left = ArrayList<File>()
        val ready = checked {
            settle(
                { awaitWrites().also { written = it } },
                { SrmSync.pushAll(context, skipEmpty = true, left = left) },
                { GameStates.commitAllNow(context) },
                { GameStates.waiting(context).isNotEmpty() },
            )
        }
        if (ready) return null
        // A working copy that wouldn't go stops [settle] before the staged saves: those count as waiting too.
        val sizes = try { left.filter { it.isFile && it.length() > 0 }.map { it.length() } + GameStates.waitingSizes(context) }
            catch (e: Exception) { JLog.w("Joey64Import", "can't size the waiting saves: $e"); emptyList() }
        val hold = ImportHold.of(context, written, sizes)
        JLog.w("Joey64Import", "why: ${hold.why}, ${sizes.size} saves waiting, largest ${sizes.maxOrNull() ?: 0} bytes, free ${hold.place?.free}")
        return hold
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
