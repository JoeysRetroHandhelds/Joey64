package com.joeysretro.joey64.launcher.storage

import android.content.Context
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Moves Joey64's data (saves, states, screenshots, cheats, save backups, the settings' copy) to a
 * picked folder, or back to Joey64's own storage, and switches to it. Settings › Saves › Data folder
 * and first run's "Where should Joey64 keep saves, states and screenshots?" both use it.
 */
object DataFolderMove {
    private const val TAG = "Joey64DataFolder"

    /** What a move came to. */
    sealed interface Outcome {
        /** Moved and switched; [result] counts the files. */
        data class Moved(val result: MoveResult) : Outcome
        /**
         * Switched without moving anything: the folder in use couldn't be read (its card out, its permission taken away in
         * Android's settings; code audit 3, M4: it "moved" 0 files and gave the folder's permission up). Its files stay there
         * and so does the permission, so picking it again later moves them over. The newest saves come along anyway: the
         * core's working copies and the waiting quit saves go to the new folder at once ([sendWaiting]).
         */
        data object OldUnreadable : Outcome
        /** Not switched: the picked folder can't be written, overlaps the one in use, or the move failed. */
        data object Failed : Outcome
        data object InPlay : Outcome
        data object Unchanged : Outcome
    }

    /** A move under way, or the last one's outcome until the screen showing it takes it ([take]). */
    enum class Phase { Preparing, Loading, Transferring }

    sealed interface State {
        data object Idle : State
        data class Moving(val tree: String?, val phase: Phase = Phase.Preparing) : State {
            // Loading the settings copy at the end must not relabel a real move.
            fun showing(next: Phase) = if (phase == Phase.Transferring) this else copy(phase = next)
        }
        data class Done(val tree: String?, val outcome: Outcome) : State
    }

    private val users = GameFolderUsers()
    internal fun openGame() = users.openGame()
    internal fun closeGame() = users.closeGame()
    /** A change to every save in the folder (Save format): no game and no move while it runs. */
    internal fun beginChange() = users.beginMove()
    internal fun endChange() = users.endMove()
    /** The rest of a change that was cut off: a game may start meanwhile ([mayTidy] then says to stop), a move may not. */
    internal fun beginTidy() = users.beginTidy()
    internal fun mayTidy() = users.mayTidy()
    internal fun endTidy() = users.endTidy()

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Not a screen's scope (code audit 3, M5: leaving Settings › Saves mid-move cancelled it half done, the switch half made). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts a move to [tree] ([to]); false when one is already under way. Watch [state] for the outcome. */
    fun start(context: Context, tree: String?): Boolean {
        val app = context.applicationContext
        synchronized(this) {
            if (_state.value is State.Moving) return false
            if (!users.beginMove()) {
                _state.value = State.Done(tree, Outcome.InPlay)
                return true
            }
            _state.value = State.Moving(tree)
        }
        scope.launch {
            val outcome = try {
                to(app, tree) { phase ->
                    val current = _state.value as? State.Moving
                    if (current != null) _state.value = current.showing(phase)
                }.also { if (it is Outcome.Unchanged || it is Outcome.OldUnreadable) sendWaiting(app) }
            } finally {
                users.endMove()
            }
            _state.value = State.Done(tree, outcome)
        }
        return true
    }

    /** The folder was out of reach and can be written now: what waited for it goes in. The saves before a game can start. */
    internal fun sendWaiting(app: Context) {
        try { SrmSync.pushAll(app) } catch (e: Exception) { JLog.e(TAG, "data folder: can't push the saves: $e") }
        com.joeysretro.joey64.states.GameStates.commitAllLater(app)
    }

    /** The finished move's outcome, once (the screen that shows it takes it); null while none is waiting. */
    fun take(): State.Done? = synchronized(this) {
        (_state.value as? State.Done)?.also { _state.value = State.Idle }
    }

    /** [tree] null: back to Joey64's own storage. A file that couldn't move stays where it was (the result counts it). */
    private suspend fun to(context: Context, tree: String?, progress: (Phase) -> Unit = {}): Outcome = withContext(Dispatchers.IO) {
        var transferStarted = false
        var newGrant: String? = null
        var lease: TextureDestination? = null
        try {
            // Wait before taking a new grant or touching either tree. Keep the old folder
            // selected if the writer cannot finish in time.
            if (!SaveTransfer.awaitWrites()) return@withContext Outcome.Failed
            val from = DataFolders.current(context)
            val target = if (tree == null) DataFolder.internal(context) else {
                val uri = tree.toUri()
                val alreadyHeld = context.contentResolver.persistedUriPermissions.any { it.uri == uri }
                RomFolders.keep(context, uri, write = true)
                if (!alreadyHeld) newGrant = tree
                // The folder's own save format if it has one, else the one in use.
                if (tree != from.treeUri?.toString()) SaveFormats.bring(context, from.treeUri?.toString(), tree)
                DataFolder.picked(context, tree.toUri())
            }
            // Keep a renewed permission for the selected tree. No probe or transfer is needed.
            if (from.treeUri == target.treeUri) {
                newGrant = null
                // Repair a stale launcher mirror on selection after an interrupted write.
                SettingsStore(context).setDataFolder(tree)
                return@withContext Outcome.Unchanged
            }
            if (!from.canMoveTo(target)) return@withContext Outcome.Failed
            // Before anything moves: a folder Joey64 can't write would take every file and keep none.
            // Nor one that is the folder in use under another id, or is inside it: each file would be its own copy, and go. A
            // folder that answers but doesn't list would "move" nothing and be given up with everything in it.
            val oldReadable = from.isInternal || (from.space.raw() as? TreeSpace)?.readable() == true
            if (!canWrite(target.space, notIn = from.space.raw().takeIf { oldReadable })) return@withContext Outcome.Failed
            lease = TextureDestination.acquire(context.noBackupFilesDir) ?: return@withContext Outcome.Failed
            val old = DataFolders.treeUri(context)
            if (oldReadable && !SaveTransfer.prepare(context)) return@withContext Outcome.Failed
            // Nor is one where a game has two saves and not both can be kept: they stay, and so does the folder.
            if (oldReadable && !DataMover.settled(from.space)) return@withContext Outcome.Failed
            lease.clear()
            transferStarted = true
            var stopped = false
            // Other devices play from the old folder too: it stays as it is for them.
            val leave = oldReadable && !from.isInternal && com.joeysretro.joey64.sync.SyncCenter.shared(context, from.space)
            val join = if (tree == null || !oldReadable) null else FolderJoin(context, from)
            val data = if (!oldReadable) null else DataMover.prepare(from.space, target.space, DataFolders.KINDS, settle = true, stop = { stopped = true }, join = join, leave = leave) {
                progress(Phase.Transferring)
            }
            // Nothing has left the old folder yet.
            if (stopped) return@withContext Outcome.Failed
            // Covers in Joey64's own storage go over by themselves afterwards, while the library is up ([Covers.switched]).
            if (oldReadable && !from.isInternal) com.joeysretro.joey64.launcher.boxart.Covers.store(context).settle()
            com.joeysretro.joey64.launcher.boxart.Covers.moving(true)
            val covers = if (!oldReadable || from.isInternal) null
                else DataMover.prepare(from.space, target.space, listOf(DataKind.BoxArt), leave = leave) { progress(Phase.Transferring) }
            DataFolderRules.hideFromGallery(target.space, if (covers != null) DataFolders.KINDS + DataKind.BoxArt else DataFolders.KINDS)
            if (tree != null && !SaveFormats.mark(context, tree)) return@withContext Outcome.Failed
            if (tree != null && !SrmSync.join(context, tree, join?.names.orEmpty() + SrmSync.joinedNames(context))) return@withContext Outcome.Failed
            if (!DataFolders.set(context, tree, oldLost = !oldReadable)) return@withContext Outcome.Failed
            try {
                SettingsStore(context).setDataFolder(tree)
            } catch (e: Exception) {
                if (!DataFolders.set(context, old)) JLog.e(TAG, "failed to restore folder after mirror error")
                throw e
            }
            // The converter may only target a selection committed by both stores.
            // Leave it invalid on failure. Its next kick republishes the active tree.
            try { lease.publish(tree) }
            catch (e: Exception) { JLog.w(TAG, "texture destination deferred until next kick: $e") }
            val res = data?.let {
                DataMover.settleSaves(from.space, target.space, it(), fromIsWorkingCopy = from.isInternal, leave = leave)
            }
            val art = covers?.invoke()
            com.joeysretro.joey64.launcher.boxart.Covers.moving(false)
            com.joeysretro.joey64.launcher.boxart.Covers.switched(context, lost = !oldReadable || art != null && (art.conflicts.isNotEmpty() || art.failed.isNotEmpty()))
            // The settings' copy follows (2026-11-07).
            com.joeysretro.joey64.saves.SettingsMirror.moved(context, old) { progress(Phase.Loading) }
            // GPU drivers the user added: the new folder's come in (a reinstall), this install's go out.
            com.joeysretro.joey64.video.DriverMirror.sync(context)
            // A folder that couldn't be read keeps its permission: its files are still there.
            // One with files left in it (a clash, or one that failed to copy) keeps it too, so they can still be reached
            // and moved again (code audit 4, B-M2).
            val leftBehind = res != null && (res.conflicts.isNotEmpty() || res.failed.isNotEmpty()) ||
                art != null && (art.conflicts.isNotEmpty() || art.failed.isNotEmpty())
            if (oldReadable && old != null && old != tree && !leftBehind) SaveFormats.leave(context, old)
            if (oldReadable && old != null && old != tree && !leftBehind) RomFolders.releaseIfUnused(context, old)
            else if (leftBehind) JLog.i(TAG, "data folder: the old folder keeps its permission, files were left there")
            if (res == null) {
                JLog.e(TAG, "data folder: switched without moving, the old folder can't be read")
                Outcome.OldUnreadable
            } else {
                JLog.i(TAG, "data folder: moved ${res.moved}, already there ${res.alreadyThere}, saves kept aside ${res.keptAside}, " +
                    "to pick ${res.toPick}${if (leave) ", the old folder left as it is" else ""}, left ${res.conflicts.size}, failed ${res.failed.size}")
                Outcome.Moved(res)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            JLog.e(TAG, "data folder: move failed: $e"); Outcome.Failed
        } finally {
            lease?.close()
            com.joeysretro.joey64.launcher.boxart.Covers.moving(false)
            // After the first transfer the destination may hold the only copy of a save.
            // Before that, return only a newly acquired permission unused by any other role.
            if (!transferStarted) newGrant?.let { uri ->
                withContext(kotlinx.coroutines.NonCancellable) {
                    try { RomFolders.releaseIfUnused(context, uri) }
                    catch (e: Exception) { JLog.w(TAG, "data folder: grant cleanup failed: $e") }
                }
            }
        }
    }

    /** Whether [name] is known not to be in [space], nor in a folder of it that would move. A file that is listed but can't be opened is there. */
    private fun lacks(space: FileSpace, name: String): Boolean {
        val root = emptyList<String>()
        space.invalidateListing(root)
        // The app's own storage says so itself when it has nothing yet; from any other an empty answer isn't one.
        val absent = space.knownAbsent(root, listOf(name)) || space is DirSpace && space.root.list()?.isEmpty() == true
        return absent && !space.exists(listOf(name)) && space.openRead(listOf(name))?.use { true } != true &&
            DataMover.listed(space, DataFolders.KINDS + DataKind.BoxArt, without = name)
    }

    /**
     * Exercise the same publish and read-back operations the move needs before touching a save. [notIn]: a folder this one must
     * not be, or be inside: false unless the file written here is known not to be there, in any folder that would move.
     */
    internal fun canWrite(space: FileSpace, notIn: FileSpace? = null): Boolean {
        val token = java.util.UUID.randomUUID().toString()
        val part = listOf(".joey64-write-check-$token")
        val published = listOf(".joey64-read-check-$token")
        var owned: List<String>? = null
        return try {
            if (space.exists(part) || space.exists(published)) return false
            val bytes = token.toByteArray()
            space.openWrite(part).use {
                owned = part
                it.write(bytes)
            }
            if (!space.rename(part, published.last())) return false
            owned = published
            val matched = space.openRead(published)?.use { input ->
                bytes.all { input.read() == it.toInt() } && input.read() == -1
            } == true
            if (notIn != null && !lacks(notIn, published.last())) {
                JLog.w(TAG, "data folder: the picked folder is the one in use under another id, is inside it, or that can't be told")
                return false
            }
            val removed = space.delete(published) && !space.exists(published)
            if (removed) owned = null
            matched && removed
        } catch (e: Exception) {
            JLog.e(TAG, "data folder check failed: ${e.javaClass.simpleName}")
            false
        } finally {
            owned?.let { path -> runCatching { space.delete(path) } }
        }
    }
}

/** Both activities share the app process. A new screen can arrive before the previous one closes. */
internal class GameFolderUsers {
    private var games = 0
    private var moving = false
    private var tidying = false

    @Synchronized fun openGame(): Boolean {
        if (moving) return false
        games++
        return true
    }

    @Synchronized fun closeGame() {
        check(games > 0)
        games--
    }

    @Synchronized fun beginMove(): Boolean {
        if (games != 0 || moving || tidying) return false
        moving = true
        return true
    }

    @Synchronized fun beginTidy(): Boolean {
        if (games != 0 || moving || tidying) return false
        tidying = true
        return true
    }
    @Synchronized fun mayTidy() = tidying && games == 0
    @Synchronized fun endTidy() { tidying = false }

    @Synchronized fun endMove() { moving = false }
}
