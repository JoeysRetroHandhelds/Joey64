package com.joeysretro.joey64.launcher.storage

import android.content.Context
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** [RetroArchSaves] for the screens: a pick, its question and the copy run on their own, so leaving the tab doesn't cut them off. */
object RetroArchShare {
    private const val TAG = "Joey64RaShare"

    /** What the list of different saves is for. */
    enum class Why { FirstPick, Later, Leaving }
    enum class Said { NotRetroArch, InPlay, Failed, Unreachable }

    data class State(val busy: Boolean = false, val ask: List<RetroArchSaves.Clash> = emptyList(), val why: Why = Why.FirstPick,
                     val said: Said? = null, /** Saves that couldn't be copied. */ val failed: Int = 0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var found: RetroArchSaves.Found? = null
    private var newGrant = false

    private fun run(context: Context, work: suspend (Context) -> State) {
        if (_state.value.busy) return
        val app = context.applicationContext
        if (MainActivity.gameRunning) { _state.value = State(said = Said.InPlay); return }
        _state.value = State(busy = true)
        scope.launch {
            _state.value = try { work(app) } catch (e: Exception) { JLog.e(TAG, "sharing saves failed: $e"); State(said = Said.Failed) }
        }
    }

    fun pick(context: Context, tree: String) = run(context) { app ->
        newGrant = app.contentResolver.persistedUriPermissions.none { it.uri == tree.toUri() && it.isWritePermission }
        RomFolders.keep(app, tree.toUri(), write = true)
        val f = RetroArchSaves.look(app, tree)
        when {
            f == null -> { if (newGrant) RomFolders.releaseIfUnused(app, tree); State(said = Said.NotRetroArch) }
            f.clashes.isEmpty() -> finish(app, f, emptyMap())
            else -> { found = f; State(ask = f.clashes, why = Why.FirstPick) }
        }
    }

    private suspend fun finish(app: Context, f: RetroArchSaves.Found, answers: Map<String, Boolean>): State {
        val old = RetroArchSaves.treeUri(app)
        val done = RetroArchSaves.finish(app, f, answers)
        found = null
        if (old != null && old != f.tree) RomFolders.releaseIfUnused(app, old)
        return State(failed = done.failed.size)
    }

    /** Back to Joey64: the newest saves come back first. */
    fun leave(context: Context) = run(context) { app -> leaveNow(app, emptyMap()) }

    private suspend fun leaveNow(app: Context, answers: Map<String, Boolean>): State {
        val tree = RetroArchSaves.treeUri(app) ?: return State()
        // Out of reach: Joey64's own copies are what there is.
        val done = RetroArchSaves.syncAll(app, answers)
        if (done != null && done.clashes.isNotEmpty()) return State(ask = done.clashes, why = Why.Leaving)
        if (done != null && done.failed.isNotEmpty()) return State(said = Said.Failed)
        RetroArchSaves.leave(app)
        RomFolders.releaseIfUnused(app, tree)
        return State()
    }

    /** The library is in front: what either app changed is brought in step, and only two changed copies are asked about. */
    fun check(context: Context) {
        if (RetroArchSaves.treeUri(context) == null || MainActivity.gameRunning || _state.value.ask.isNotEmpty()) return
        run(context) { app ->
            val done = RetroArchSaves.syncAll(app)
            if (done == null) State(said = Said.Unreachable) else State(ask = done.clashes, why = Why.Later, failed = done.failed.size)
        }
    }

    /** [theirs]: the names whose RetroArch save is used; Joey64's for the rest. */
    fun answer(context: Context, theirs: Set<String>) {
        val asked = _state.value.takeIf { it.ask.isNotEmpty() } ?: return
        val answers = asked.ask.associate { it.name to (it.name in theirs) }
        run(context) { app ->
            when (asked.why) {
                Why.FirstPick -> found?.let { finish(app, it, answers) } ?: State()
                Why.Leaving -> leaveNow(app, answers)
                Why.Later -> RetroArchSaves.syncAll(app, answers).let { State(ask = it?.clashes.orEmpty(), why = Why.Later, failed = it?.failed?.size ?: 0) }
            }
        }
    }

    /** B on the list: a first pick is dropped, sharing goes on otherwise, and both copies stay as they are. */
    fun close(context: Context) {
        val asked = _state.value
        _state.value = State()
        val f = found ?: return
        found = null
        if (asked.why == Why.FirstPick && newGrant) scope.launch { RomFolders.releaseIfUnused(context.applicationContext, f.tree) }
    }
}
