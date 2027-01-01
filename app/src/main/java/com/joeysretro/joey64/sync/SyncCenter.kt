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
    private const val HURRY_MS = 500L
    private const val STATES_MS = 8_000L

    /** What the Settings popup and the Saves page show. [busy]: a pass is running. [unsent]: null while it isn't known. */
    data class Now(val busy: Boolean = false, val unsent: Int? = null, val lastAt: Long = 0L, val reached: Boolean = true, val turn: Int = 0, val denied: Boolean = false)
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

    /** The WebDAV sign-in, without its password. */
    internal class Dav(val address: String, val user: String) {
        private val url get() = WebDavPlace.address(address)
        val host get() = url?.host ?: address
        /** Where Joey64's folder is there, without what every Nextcloud address has in front. */
        val folders: List<String> get() = url?.pathSegments.orEmpty().filter { it.isNotEmpty() }.let { s -> if ("remote.php" in s) s.drop((s.indexOf("files").takeIf { it >= 0 } ?: s.lastIndex) + 2) else s }
            .let { if (it.lastOrNull().equals(OWN, ignoreCase = true)) it else it + OWN }
    }
    internal fun dav(context: Context): Dav? = prefs(context).let { p -> p.getString("dav_address", null)?.let { Dav(it, p.getString("dav_user", null).orEmpty()) } }

    /** What tells one place from another: what both sides last had is kept for each. Null when Save sync is off. */
    private fun place(context: Context): String? = folder(context) ?: dav(context)?.let { "dav ${it.address} ${it.user}" }
    fun on(context: Context) = place(context) != null

    /** What goes over mobile data (WebDAV): small saves only unless the player says otherwise. */
    enum class Mobile { All, Saves, None }
    fun mobile(context: Context): Mobile = Mobile.entries.firstOrNull { it.name == prefs(context).getString("mobile", null) } ?: Mobile.Saves
    fun setMobile(context: Context, m: Mobile) { prefs(context).edit().putString("mobile", m.name).apply() }
    private fun goes(context: Context): Mobile = if (dav(context) != null && com.joeysretro.joey64.launcher.BigDownloads.limited(context)) mobile(context) else Mobile.All
    /** A 64DD disk's save is the whole disk. */
    private fun goes(m: Mobile, file: String) = m == Mobile.All || m == Mobile.Saves && !file.endsWith(".disk_save")

    private fun part(context: Context) = device(context).second + ".part"

    /** Tries a sign-in without keeping it. Blocks. */
    internal fun tryDav(context: Context, address: String, user: String, password: String) = WebDavPlace.tryOut(address, user.trim(), password, part(context), tmp(context))

    /** Uses the WebDAV folder at [address] from now on. The password is kept sealed by this device's key store, here and nowhere else. */
    internal fun useDav(context: Context, address: String, user: String, password: String) {
        val sealed = com.joeysretro.joey64.launcher.settings.KeystoreBox.seal(password.toByteArray(Charsets.UTF_8))
        val before = place(context)
        prefs(context).edit().remove("folder").putString("dav_address", address).putString("dav_user", user.trim()).putString("dav_sealed", sealed).remove("denied").remove("denied_asked").commit()
        if (place(context) != before) prefs(context).edit().putLong("lastAt", 0L).commit()
        _now.value = Now(turn = _now.value.turn + 1)
        JLog.i(TAG, "WebDAV is used from now on")
        sendAndGet(context)
    }

    fun denied(context: Context) = prefs(context).getBoolean("denied", false)
    /** The sign-in ended and the player hasn't been told over the library yet. */
    fun tellDenied(context: Context) = denied(context) && !prefs(context).getBoolean("denied_asked", false)
    fun toldDenied(context: Context) { prefs(context).edit().putBoolean("denied_asked", true).apply() }
    fun states(context: Context) = prefs(context).getBoolean("states", true)
    fun setStates(context: Context, on: Boolean) { prefs(context).edit().putBoolean("states", on).apply() }

    /** Uses the folder [tree] from now on. False for the data folder itself, or one inside the other. */
    fun useFolder(context: Context, tree: String): Boolean {
        if (sameAsData(context, tree)) return false
        try { context.contentResolver.takePersistableUriPermission(Uri.parse(tree), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        catch (e: SecurityException) { JLog.w(TAG, "the folder's grant can't be kept: $e") }
        prefs(context).edit().forget().putString("folder", tree).putLong("lastAt", 0L).commit()
        JLog.i(TAG, "a folder is used from now on")
        sendAndGet(context)
        return true
    }

    fun sameAsData(context: Context, tree: String): Boolean {
        val data = Uri.parse(DataFolders.treeUri(context) ?: return false); val t = Uri.parse(tree)
        return TreeRules.overlaps(data.authority, DocumentsContract.getTreeDocumentId(data), t.authority, DocumentsContract.getTreeDocumentId(t))
    }

    /** Off. A pass that runs stops at its next file ([left]), so the screen never waits for one. Nothing is deleted on either side. What both sides last had is kept, for when the same folder is picked again. */
    fun stop(context: Context) { prefs(context).edit().forget().commit(); running?.stop(); _now.value = Now(turn = _now.value.turn + 1); JLog.i(TAG, "off") }

    private fun android.content.SharedPreferences.Editor.forget() = apply { for (k in listOf("folder", "dav_address", "dav_user", "dav_sealed", "denied", "denied_asked")) remove(k) }

    /** Whether the place a pass began with is no longer the one that is set up. */
    private fun left(context: Context, was: String?) = place(context) != was

    /** The server a pass is talking to. */
    @Volatile private var running: WebDavPlace? = null

    /** This device's name for the others, and its id. */
    private fun device(context: Context): Pair<String, String> {
        val named = try { android.provider.Settings.Global.getString(context.contentResolver, "device_name") } catch (e: Exception) { null }
        val id = prefs(context).getString("id", null) ?: java.util.UUID.randomUUID().toString().take(8).also { prefs(context).edit().putString("id", it).commit() }
        return (named?.takeIf { it.isNotBlank() } ?: com.joeysretro.joey64.saves.AppBackup.deviceModel()) to id
    }

    private fun tmp(context: Context) = File(context.cacheDir, DIR)
    private fun book(context: Context, of: String) = SyncBook(File(File(context.filesDir, DIR), FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(of.toByteArray())).take(16) + ".json"))

    /** The games' side for the place that's set up; null when none is. */
    private fun games(context: Context, quick: Boolean = false): SyncGames? {
        dav(context)?.let { d ->
            // Asking again with a password that was refused can lock the account: only a new sign-in goes on.
            if (denied(context)) return null
            val password = prefs(context).getString("dav_sealed", null)?.let { com.joeysretro.joey64.launcher.settings.KeystoreBox.open(it) }
            if (password == null) { refused(context); return null }
            val url = WebDavPlace.address(d.address) ?: return null
            val (name, id) = device(context)
            val there = WebDavPlace(url, WebDavPlace.auth(d.user, String(password, Charsets.UTF_8)), part(context), tmp(context), quick).also { running = it }
            return SyncGames(DataFolders.current(context).space, there, book(context, place(context)!!), tmp(context), DeviceNotes(there, tmp(context), name, id, hold = 5_000L))
        }
        val tree = folder(context) ?: return null
        val whole = TreeSpace(context.contentResolver, Uri.parse(tree))
        val space = own(whole, Uri.parse(tree))
        val place = FolderPlace(space) { whole.readable() }
        val (name, id) = device(context)
        return SyncGames(DataFolders.current(context).space, place, book(context, tree), tmp(context), DeviceNotes(place, tmp(context), name, id, hold = 1_500L))
    }

    private fun refused(context: Context) {
        prefs(context).edit().putBoolean("denied", true).commit()
        JLog.w(TAG, "WebDAV: the sign-in isn't taken any more")
        _now.value = _now.value.copy(reached = false, denied = true, turn = _now.value.turn + 1)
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
        // A pass stops at its next file; one that is at a long file, or waits for its server, is cut off.
        running?.let { r -> Thread { Thread.sleep(HURRY_MS); if (hurry) r.stop() }.start() }
        try {
            synchronized(lock) {
                hurry = false
                if (asker == null || saveName.isEmpty()) { SrmSync.pull(context, saveName); return true }
                val r = SyncGames.Result()
                try { if (!sharedFolder(context, saveName, asker)) return false } catch (e: Exception) { JLog.w(TAG, "the data folder's two saves can't be compared: $e") }
                SrmSync.pull(context, saveName)
                val g = games(context, quick = true) ?: return true
                val goes = goes(context); val began = android.os.SystemClock.elapsedRealtime()
                try {
                    for (file in SrmSync.syncNames(context, saveName)) { if (!goes(goes, file)) continue; if (!g.atStart(file, asker, r)) return false; if (r.offline) break }
                    if (states(context) && !r.offline && goes == Mobile.All) {
                        commitStates(context)
                        // Over a slow connection the game doesn't wait for the rest: it comes when the library is in front.
                        g.pass(g.allStates(saveName), r, stop = { dav(context) != null && android.os.SystemClock.elapsedRealtime() - began > STATES_MS })
                    }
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
                    val tree = place(app); val goes = goes(app)
                    val files = SrmSync.syncNames(app, saveName).filter { goes(goes, it) }.map { SrmSync.savePath(it) }
                    val r = g.pass(files, sendOnly = true, stop = { hurry || left(app, tree) })
                    if (states(app) && !hurry && !r.offline && goes == Mobile.All) { commitStates(app); g.pass(g.allStates(saveName), r, sendOnly = true, stop = { hurry || left(app, tree) }) }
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
                    val tree = place(app); val goes = goes(app)
                    val r = SyncGames.Result()
                    try {
                        // What a play left only in the working copies is the newest: it has to be in the data folder before anything is compared.
                        val left = ArrayList<File>(); SrmSync.pushAll(app, skipEmpty = true, left = left)
                        val skip = left.mapTo(HashSet()) { it.name }
                        fun stop() = hurry || playing != null || left(app, tree)
                        g.pass(g.allSaves().filter { it.last() !in skip && goes(goes, it.last()) }, r, stop = ::stop)
                        if (states(app) && !stop() && !r.offline && goes == Mobile.All) { commitStates(app); g.pass(g.allStates(), r, stop = ::stop) }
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
        _now.value = Now(_now.value.busy, unsent, lastAt(context), !r.offline, _now.value.turn + 1, denied(context))
        if (dav(context) != null && running?.denied == true) refused(context) else if (r.offline && dav(context) != null) whenOnline(context.applicationContext)
    }

    private var waiting: android.net.ConnectivityManager.NetworkCallback? = null
    /** Without a connection now: everything goes once there is one, if Joey64 still runs then. */
    @Synchronized private fun whenOnline(app: Context) {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        if (waiting != null || cm.activeNetwork != null) return
        val w = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                synchronized(SyncCenter) { if (waiting !== this) return; waiting = null }
                try { cm.unregisterNetworkCallback(this) } catch (_: RuntimeException) { }
                sendAndGet(app)
            }
        }
        try { cm.registerDefaultNetworkCallback(w); waiting = w } catch (e: RuntimeException) { JLog.w(TAG, "the connection isn't followed: $e") }
    }

    fun lastAt(context: Context) = prefs(context).getLong("lastAt", 0L)

    /** For the Saves page: whether Save sync is on, and when this save was last the same at the place (null: not sent yet). Reads storage. */
    fun sentAt(context: Context, file: String): Long? = try { games(context)?.sentAt(SrmSync.savePath(file)) } catch (e: Exception) { null }

    /** The Saves page is about to delete `saves/[file]`: the place keeps its copy, and it doesn't come back by itself. */
    fun deleted(context: Context, file: String) { try { synchronized(lock) { games(context)?.deleted(SrmSync.savePath(file)) } } catch (e: Exception) { JLog.w(TAG, "$file: $e") } }
}
