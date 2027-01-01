package com.joeysretro.joey64.sync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SrmSync
import com.joeysretro.joey64.launcher.storage.SubSpace
import com.joeysretro.joey64.launcher.storage.TreeRules
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Save sync in the app: which place is set up, and when saves go and come. A game's save comes in only at its start, before
 * the core reads it, and everything else when the library is in front with no game running; it goes out after a play, when
 * Joey64 leaves the screen, and every few minutes of play. What to do with a save is [SaveSync]'s.
 */
object SyncCenter {
    private const val TAG = "Joey64Sync"
    private const val PREFS = "save_sync"
    private const val DIR = "sync"
    private const val OWN = "Joey64"
    const val SEND_MS = 5 * 60_000L
    private const val LOOK_MS = 60_000L

    /** What the Settings popup and the Saves page show. [busy]: a pass is running. [unsent]: null while it isn't known. */
    data class Now(val busy: Boolean = false, val unsent: Int? = null, val lastAt: Long = 0L, val reached: Boolean = true, val turn: Int = 0)
    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now

    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "joey64-sync").apply { priority = Thread.MIN_PRIORITY } }
    /** The game that is up, from before its save is read until its last write is in the data folder. */
    @Volatile private var playing: String? = null
    /** A game start is waiting: a pass stops after the file it is at. */
    @Volatile private var hurry = false
    @Volatile private var lookedAt = 0L
    /** The library asked while the last game was still being put away. */
    @Volatile private var missed = false

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** The picked folder, or null when Save sync is off. */
    fun folder(context: Context): String? = prefs(context).getString("folder", null)
    fun on(context: Context) = folder(context) != null
    fun states(context: Context) = prefs(context).getBoolean("states", true)
    fun setStates(context: Context, on: Boolean) { prefs(context).edit().putBoolean("states", on).apply() }

    /** Uses the folder [tree] from now on. False for the data folder itself, or one inside the other. */
    fun useFolder(context: Context, tree: String): Boolean {
        if (sameAsData(context, tree)) return false
        try { context.contentResolver.takePersistableUriPermission(Uri.parse(tree), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        catch (e: SecurityException) { JLog.w(TAG, "the folder's grant can't be kept: $e") }
        prefs(context).edit().putString("folder", tree).putLong("lastAt", 0L).commit()
        JLog.i(TAG, "a folder is used from now on")
        sendAndGet(context)
        return true
    }

    fun sameAsData(context: Context, tree: String): Boolean {
        val data = Uri.parse(DataFolders.treeUri(context) ?: return false); val t = Uri.parse(tree)
        return TreeRules.overlaps(data.authority, DocumentsContract.getTreeDocumentId(data), t.authority, DocumentsContract.getTreeDocumentId(t))
    }

    /** Off. A pass that runs stops at its next file ([left]), so the screen never waits for one. Nothing is deleted on either side. What both sides last had is kept, for when the same folder is picked again. */
    fun stop(context: Context) { prefs(context).edit().remove("folder").commit(); _now.value = Now(turn = _now.value.turn + 1); JLog.i(TAG, "off") }

    /** Whether the place a pass began with is no longer the one that is set up. */
    private fun left(context: Context, tree: String?) = folder(context) != tree

    /** This device's name for the others, and its id. */
    private fun device(context: Context): Pair<String, String> {
        val named = try { android.provider.Settings.Global.getString(context.contentResolver, "device_name") } catch (e: Exception) { null }
        val id = prefs(context).getString("id", null) ?: java.util.UUID.randomUUID().toString().take(8).also { prefs(context).edit().putString("id", it).commit() }
        return (named?.takeIf { it.isNotBlank() } ?: com.joeysretro.joey64.saves.AppBackup.deviceModel()) to id
    }

    private fun tmp(context: Context) = File(context.cacheDir, DIR)
    private fun book(context: Context, of: String) = SyncBook(File(File(context.filesDir, DIR), FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(of.toByteArray())).take(16) + ".json"))

    /** The games' side for the place that's set up; null when none is. */
    private fun games(context: Context): SyncGames? {
        val tree = folder(context) ?: return null
        val whole = TreeSpace(context.contentResolver, Uri.parse(tree))
        val space = own(whole, Uri.parse(tree))
        val place = FolderPlace(space) { whole.readable() }
        val (name, id) = device(context)
        return SyncGames(DataFolders.current(context).space, place, book(context, tree), tmp(context), DeviceNotes(place, tmp(context), name, id, hold = 1_500L))
    }

    /** Joey64's own folder in the one that was picked, which can hold other things; that one itself when it is called Joey64. */
    private fun own(whole: TreeSpace, tree: Uri): FileSpace {
        val name = DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/')
        val space: FileSpace = if (name.equals(OWN, ignoreCase = true)) whole else SubSpace(whole, listOf(OWN))
        // Its pictures stay out of the gallery.
        try { if (whole.readable() && !space.exists(listOf(DataKind.NO_MEDIA))) space.openWrite(listOf(DataKind.NO_MEDIA)).close() } catch (e: Exception) { }
        return space
    }

    /**
     * A game's start, on its file thread: its save as the picked data folder has it ([SrmSync.pull]) and as the place has it,
     * asking where only the player can tell. False: they went back to the library. [asker] null: nothing is asked and nothing
     * comes in (a netplay room).
     */
    internal fun atStart(context: Context, saveName: String, asker: SyncAsk.Asker?): Boolean {
        playing = saveName; hurry = true
        try {
            synchronized(lock) {
                hurry = false
                if (asker == null || saveName.isEmpty()) { SrmSync.pull(context, saveName); return true }
                val r = SyncGames.Result()
                try { if (!sharedFolder(context, saveName, asker)) return false } catch (e: Exception) { JLog.w(TAG, "the data folder's two saves can't be compared: $e") }
                SrmSync.pull(context, saveName)
                val g = games(context) ?: return true
                try {
                    for (file in SrmSync.syncNames(context, saveName)) { if (!g.atStart(file, asker, r)) return false; if (r.offline) break }
                    if (states(context) && !r.offline) { commitStates(context); g.pass(g.allStates(saveName), r) }
                } catch (e: PlaceOffline) { r.offline = true } catch (e: Exception) { r.failed++; JLog.w(TAG, "$saveName: $e") }
                JLog.i(TAG, "at the start: $r")
                if (r.got > 0 || r.asks > 0 || !DataFolders.current(context).isInternal) SrmSync.pull(context, saveName)
                done(context, g, r, all = false)
            }
            return true
        } finally { hurry = false }
    }

    /**
     * The data folder can itself be one that another program keeps the same on two devices: both the save here and the folder's
     * changed since they were the same, or that program put this device's aside as a clash copy. Today's rules ([SrmSync]) see
     * to everything else. False: back to the library.
     */
    private fun sharedFolder(context: Context, saveName: String, asker: SyncAsk.Asker): Boolean {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return true
        val book = book(context, "data " + DataFolders.treeUri(context))
        val work = FolderPlace(DirSpace(context.filesDir)) { true }
        val g = SyncGames(folder.space, FolderPlace(folder.space) { SyncGames.alive(folder.space) }, book, tmp(context), null, mine = work)
        for (file in SrmSync.syncNames(context, saveName)) {
            if (!file.endsWith(".srm")) continue
            val base = SrmSync.inStep(context, file)
            if (!g.onlyAsk(file, base, asker)) return false
        }
        return true
    }

    private fun commitStates(context: Context) { GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS); GameStates.commitAllNow(context) }

    /** The game's last write is in the data folder: it goes, and other games' saves may come again. */
    fun afterPlay(context: Context, saveName: String) { send(context, saveName) { if (playing == saveName) { playing = null; if (missed) { missed = false; resumed(context.applicationContext) } } } }

    /** While a game is up: what it saved goes; nothing comes in. */
    fun duringPlay(context: Context, saveName: String) = send(context, saveName) { }

    private fun send(context: Context, saveName: String, then: () -> Unit) {
        val app = context.applicationContext
        if (saveName.isEmpty() || !on(app)) { then(); return }
        worker.execute {
            try {
                synchronized(lock) {
                    val g = games(app) ?: return@synchronized
                    val tree = folder(app)
                    val files = SrmSync.syncNames(app, saveName).map { SrmSync.savePath(it) }
                    val r = g.pass(files, sendOnly = true, stop = { hurry || left(app, tree) })
                    if (states(app) && !hurry && !r.offline) { commitStates(app); g.pass(g.allStates(saveName), r, sendOnly = true, stop = { hurry || left(app, tree) }) }
                    JLog.i(TAG, "after play: $r")
                    if (!left(app, tree)) done(app, g, r, all = false)
                }
            } catch (e: Exception) { JLog.w(TAG, "sending $saveName: $e") } finally { then() }
        }
    }

    /** The library is in front: what changed on either side goes and comes, at most once a minute. */
    fun resumed(context: Context) {
        val t = android.os.SystemClock.elapsedRealtime()
        if (!on(context) || lookedAt != 0L && t - lookedAt < LOOK_MS) return
        sendAndGet(context)
    }

    /** Everything both ways, except what the player has to choose: that waits for the game's start. */
    fun sendAndGet(context: Context) {
        val app = context.applicationContext
        if (!on(app)) return
        lookedAt = android.os.SystemClock.elapsedRealtime()
        _now.value = _now.value.copy(busy = true)
        worker.execute {
            try {
                synchronized(lock) {
                    val g = games(app) ?: return@synchronized
                    val tree = folder(app)
                    val r = SyncGames.Result()
                    try {
                        // What a play left only in the working copies is the newest: it has to be in the data folder before anything is compared.
                        val left = ArrayList<File>(); SrmSync.pushAll(app, skipEmpty = true, left = left)
                        val skip = left.mapTo(HashSet()) { it.name }
                        fun stop() = hurry || playing != null || left(app, tree)
                        g.pass(g.allSaves().filter { it.last() !in skip }, r, stop = ::stop)
                        if (states(app) && !stop() && !r.offline) { commitStates(app); g.pass(g.allStates(), r, stop = ::stop) }
                        if (stop()) { lookedAt = 0L; missed = true }
                    } catch (e: PlaceOffline) { r.offline = true } catch (e: IOException) { r.failed++; JLog.w(TAG, "$e") }
                    JLog.i(TAG, "both ways: $r")
                    if (!left(app, tree)) done(app, g, r, all = true)
                }
            } catch (e: Exception) { JLog.w(TAG, "both ways: $e") } finally { _now.value = _now.value.copy(busy = false) }
        }
    }

    private fun done(context: Context, g: SyncGames, r: SyncGames.Result, all: Boolean) {
        val unsent = try { g.unsent(states(context)) } catch (e: Exception) { null }
        if (r.whole && (all || unsent == 0)) prefs(context).edit().putLong("lastAt", System.currentTimeMillis()).apply()
        _now.value = Now(_now.value.busy, unsent, lastAt(context), !r.offline, _now.value.turn + 1)
    }
    fun lastAt(context: Context) = prefs(context).getLong("lastAt", 0L)

    /** For the Saves page: whether Save sync is on, and when this save was last the same at the place (null: not sent yet). Reads storage. */
    fun sentAt(context: Context, file: String): Long? = try { games(context)?.sentAt(SrmSync.savePath(file)) } catch (e: Exception) { null }

    /** The Saves page is about to delete `saves/[file]`: the place keeps its copy, and it doesn't come back by itself. */
    fun deleted(context: Context, file: String) { try { synchronized(lock) { games(context)?.deleted(SrmSync.savePath(file)) } } catch (e: Exception) { JLog.w(TAG, "$file: $e") } }
}
