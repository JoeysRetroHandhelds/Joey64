package com.joeysretro.joey64.sync

import android.content.Context
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.PartNotes
import com.joeysretro.joey64.launcher.storage.RetroArchSaves
import com.joeysretro.joey64.launcher.storage.SrmSync
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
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
    data class Now(val busy: Boolean = false, val unsent: Int? = null, val lastAt: Long = 0L, val reached: Boolean = true, val turn: Int = 0, val denied: Boolean = false, val changed: Boolean = false)
    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now

    private val lock = Any()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "joey64-sync").apply { priority = Thread.MIN_PRIORITY } }
    /** The game that is up, from before its save is read until its last write is in the data folder. */
    @Volatile private var playing: String? = null
    /** Which start [playing] is from: the end of one before it, which can come later, leaves it alone. */
    @Volatile internal var turn = 0; private set
    /** A game start is waiting: a pass stops after the file it is at. */
    @Volatile private var hurry = false
    @Volatile private var lookedAt = 0L
    @Volatile private var folderAt = 0L
    /** The library asked while the last game was still being put away. */
    @Volatile private var missed = false

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The WebDAV sign-in, without its password. */
    internal class Dav(val address: String, val user: String) {
        private val url get() = WebDavPlace.address(address)
        val host get() = url?.host ?: address
        /** Where Joey64's folder is there, without what every Nextcloud address has in front. */
        val folders: List<String> get() = url?.pathSegments.orEmpty().filter { it.isNotEmpty() }.let { s -> if ("remote.php" in s) s.drop((s.indexOf("files").takeIf { it >= 0 } ?: s.lastIndex) + 2) else s }
            .let { if (it.lastOrNull().equals(OWN, ignoreCase = true)) it else it + OWN }
    }
    internal fun dav(context: Context): Dav? = prefs(context).let { p -> p.getString("dav_address", null)?.let { Dav(it, p.getString("dav_user", null).orEmpty()) } }

    /** An online service that is signed in to, without its key. [who] tells one account from another, [name] is for showing. */
    internal class Online(val service: OnlineService, val who: String, val name: String)
    /** The services this build can sign in to. A debug build can have all of them at a stand-in on the PC (`files/dev_online_base`). */
    internal fun services(context: Context): List<OnlineService> {
        if (BuildConfig.DEBUG) try { File(context.filesDir, "dev_online_base").readText().trim().ifEmpty { null }?.let { at -> return OnlineService.Kind.entries.map { OnlineService.at(it, at.toHttpUrl()) } } } catch (_: java.io.IOException) { }
        return OnlineService.all()
    }
    /** Null too for a service this build isn't registered with. */
    internal fun online(context: Context): Online? = prefs(context).let { p -> val key = p.getString("online", null); if (key == null) null else services(context).firstOrNull { it.kind.key == key }?.let { Online(it, p.getString("online_who", null).orEmpty(), p.getString("online_name", null).orEmpty()) } }

    /** The place that is set up, as it is shown: what kind it is ([kind]; null: WebDAV), whose, and what it is called in a sentence. */
    internal class Spot(val kind: OnlineService.Kind?, val account: String, val name: String, val folders: List<String>)
    internal fun spot(context: Context): Spot? = dav(context)?.let { Spot(null, "${it.user}@${it.host}", it.host, it.folders) }
        ?: online(context)?.let { Spot(it.service.kind, it.name, it.service.kind.title, it.service.kind.folders) }

    /** What tells one place from another: what both sides last had is kept for each. Null when Save sync is off. */
    private fun place(context: Context): String? = dav(context)?.let { "dav ${it.address} ${it.user}" } ?: online(context)?.let { "${it.service.kind.key} ${it.who}" }
    fun on(context: Context) = place(context) != null

    /** What goes over mobile data: small saves only unless the player says otherwise. */
    enum class Mobile { All, Saves, None }
    fun mobile(context: Context): Mobile = Mobile.entries.firstOrNull { it.name == prefs(context).getString("mobile", null) } ?: Mobile.Saves
    fun setMobile(context: Context, m: Mobile) { prefs(context).edit().putString("mobile", m.name).apply() }
    private fun goes(context: Context): Mobile = if (on(context) && com.joeysretro.joey64.launcher.BigDownloads.limited(context)) mobile(context) else Mobile.All
    /** A 64DD disk's save is the whole disk. */
    private fun goes(m: Mobile, file: String) = m == Mobile.All || m == Mobile.Saves && !file.endsWith(".disk_save")

    /** Nextcloud takes no file that ends in .part. */
    private fun part(context: Context) = device(context).second + ".tmp"

    /** Tries a sign-in without keeping it. Blocks. */
    internal fun tryDav(context: Context, address: String, user: String, password: String, plain: Boolean = false, cert: String? = null) =
        // Under a name of its own: a pass can be sending at the same time.
        WebDavPlace.tryOut(address, user.trim(), password, device(context).second + "-try.tmp", tmp(context), plain, cert)

    /** Uses the WebDAV folder at [address] from now on. The password is kept sealed by this device's key store, here and nowhere else. */
    internal fun useDav(context: Context, address: String, user: String, password: String, home: HomeServer = HomeServer()) {
        val sealed = seal(password)
        val before = place(context)
        prefs(context).edit().forget().putString("dav_address", address).putString("dav_user", user.trim()).putString("dav_sealed", sealed)
            .putString("dav_plain", home.plain).putString("dav_cert", home.cert).commit()
        used(context, before, "WebDAV")
    }

    private fun used(context: Context, before: String?, what: String) {
        account = null
        if (place(context) != before) prefs(context).edit().putLong("lastAt", 0L).commit()
        _now.value = Now(turn = _now.value.turn + 1)
        JLog.i(TAG, "$what is used from now on")
        sendAndGet(context)
    }

    /** Uses [service] from now on, with what the player's sign-in gave. Its key is kept as [useDav]'s password is. */
    internal fun useOnline(context: Context, service: OnlineService, signed: SignedIn) {
        val sealed = seal(signed.refresh); val before = place(context)
        // An account that isn't named is one of its own each time: nothing another one had is taken for its own.
        prefs(context).edit().forget().putString("online", service.kind.key).putString("online_who", signed.who.ifEmpty { java.util.UUID.randomUUID().toString() }).putString("online_name", signed.name).putString("online_sealed", sealed).commit()
        used(context, before, service.kind.title)
    }
    private fun seal(s: String) = com.joeysretro.joey64.launcher.settings.KeystoreBox.seal(s.toByteArray(Charsets.UTF_8))
    private fun opened(context: Context, name: String) = prefs(context).getString(name, null)?.let { com.joeysretro.joey64.launcher.settings.KeystoreBox.open(it) }?.let { String(it, Charsets.UTF_8) }

    /** The signed-in account with the key it has now, which lasts for more than one pass. */
    @Volatile private var account: OnlineAccount? = null
    private fun account(context: Context, o: Online): OnlineAccount? = account ?: opened(context, "online_sealed")?.let { refresh ->
        val of = place(context)
        OnlineAccount(o.service, refresh) { new -> val sealed = seal(new); if (place(context) == of) prefs(context).edit().putString("online_sealed", sealed).commit() }.also { account = it }
    }

    fun denied(context: Context) = prefs(context).getBoolean("denied", false)
    /** The sign-in ended and the player hasn't been told over the library yet. */
    fun tellDenied(context: Context) = denied(context) && !prefs(context).getBoolean("denied_asked", false)
    fun toldDenied(context: Context) { prefs(context).edit().putBoolean("denied_asked", true).apply() }

    /** The certificate the server shows now, when it isn't the one the player trusts any more. */
    internal fun changed(context: Context): ServerCert? = prefs(context).let { p -> p.getString("dav_new", null)?.let { ServerCert(it, p.getString("dav_new_name", null).orEmpty(), p.getLong("dav_new_until", 0L)) } }
    internal fun trusted(context: Context): String? = prefs(context).getString("dav_cert", null)
    fun tellChanged(context: Context) = changed(context) != null && !prefs(context).getBoolean("dav_new_told", false)
    fun toldChanged(context: Context) { prefs(context).edit().putBoolean("dav_new_told", true).apply() }
    /** Trusts [cert] from now on, in the other one's place. */
    internal fun trust(context: Context, cert: ServerCert) {
        prefs(context).edit().putString("dav_cert", cert.sha).same().commit()
        _now.value = Now(turn = _now.value.turn + 1)
        JLog.i(TAG, "the server's new certificate is trusted")
        sendAndGet(context)
    }
    private fun android.content.SharedPreferences.Editor.same() = apply { for (k in listOf("dav_new", "dav_new_name", "dav_new_until", "dav_new_told")) remove(k) }
    /** Notes a certificate that isn't the trusted one, once for each. */
    private fun noteCert(context: Context, home: HomeServer?) {
        val c = home?.shown?.takeIf { home.cert != null && home.cert == prefs(context).getString("dav_cert", null) } ?: return
        if (changed(context)?.sha == c.sha) return
        prefs(context).edit().same().putString("dav_new", c.sha).putString("dav_new_name", c.name).putLong("dav_new_until", c.until).commit()
        JLog.w(TAG, "WebDAV: the server has another certificate")
    }

    fun states(context: Context) = prefs(context).getBoolean("states", true)
    fun setStates(context: Context, on: Boolean) { prefs(context).edit().putBoolean("states", on).apply() }

    /** Off. A pass that runs stops at its next file ([left]), so the screen never waits for one. Nothing is deleted on either side. What both sides last had is kept, for when the same place is picked again. */
    fun stop(context: Context) { prefs(context).edit().forget().commit(); account = null; running?.stop(); _now.value = Now(turn = _now.value.turn + 1); JLog.i(TAG, "off") }

    private fun android.content.SharedPreferences.Editor.forget() = apply { for (k in listOf("dav_address", "dav_user", "dav_sealed", "dav_plain", "dav_cert", "online", "online_who", "online_name", "online_sealed", "denied", "denied_asked")) remove(k) }.same()

    /** Whether the place a pass began with is no longer the one that is set up. */
    private fun left(context: Context, was: String?) = place(context) != was

    /** The server a pass is talking to. */
    @Volatile private var running: ServerPlace? = null

    /** This device's name for the others, and its id. */
    private fun device(context: Context): Pair<String, String> {
        val named = try { android.provider.Settings.Global.getString(context.contentResolver, "device_name") } catch (e: Exception) { null }
        // The same after a reinstall, so a folder's own note stays this device's; of no use to anyone else.
        val own = try { android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) } catch (e: Exception) { null }
        val id = own?.takeIf { it.isNotBlank() }?.let { FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest("joey64 sync $it".toByteArray())).take(8) }
            ?: prefs(context).getString("id", null) ?: java.util.UUID.randomUUID().toString().take(8).also { prefs(context).edit().putString("id", it).commit() }
        return (named?.takeIf { it.isNotBlank() } ?: com.joeysretro.joey64.saves.AppBackup.deviceModel()) to id
    }

    private fun tmp(context: Context) = File(context.cacheDir, DIR)
    private fun openParts(context: Context) = PartNotes.open(File(File(context.filesDir, DIR), "parts.txt"))
    /** What an earlier run was writing when it ended. */
    private fun sweepParts(context: Context) {
        if (PartNotes.left().isEmpty()) return
        try {
            synchronized(lock) {
                if (playing != null) return
                val data = DataFolders.current(context)
                val n = sweepParts(DirSpace(context.filesDir), data.space.takeIf { !data.isInternal }, RetroArchSaves.space(context))
                if (n > 0) JLog.i(TAG, "$n unfinished files of an earlier run removed")
            }
        } catch (e: Exception) { JLog.w(TAG, "unfinished files: $e") }
    }
    internal fun sweepParts(local: FileSpace, data: FileSpace?, retro: FileSpace?): Int {
        val spaces = listOfNotNull(local, data, retro)
        return PartNotes.sweep(spaces, all = spaces.all { SyncGames.alive(it) })
    }

    private fun book(context: Context, of: String) = SyncBook(File(File(context.filesDir, DIR), FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(of.toByteArray())).take(16) + ".json"))

    /** The games' side for the place that's set up; null when none is. [talks]: it's what [running] is from here on. */
    private fun games(context: Context, quick: Boolean = false, limit: Long = ServerCalls.START_MS, talks: Boolean = true): SyncGames? {
        // Asking again with a sign-in that was refused can lock the account: only a new one goes on.
        if (!on(context) || denied(context)) return null
        val (name, id) = device(context)
        val there: ServerPlace = dav(context)?.let { d ->
            val password = opened(context, "dav_sealed") ?: run { refused(context); return null }
            WebDavPlace(WebDavPlace.address(d.address) ?: return null, WebDavPlace.auth(d.user, password), part(context), tmp(context), quick, limit, HomeServer(prefs(context).getString("dav_plain", null), prefs(context).getString("dav_cert", null)))
        } ?: online(context)?.let { o -> online(o.service, account(context, o) ?: run { refused(context); return null }, ServerCalls(quick, limit), context) } ?: return null
        if (talks) running = there
        val of = place(context) ?: return null
        return SyncGames(DataFolders.current(context).space, there, book(context, of), tmp(context), DeviceNotes(there, tmp(context), name, id, hold = 5_000L), deletes = deletes(context), of = of, autos = com.joeysretro.joey64.saves.SavesStore(context).read().quitSaves)
    }

    private fun online(service: OnlineService, account: OnlineAccount, calls: ServerCalls, context: Context): OnlinePlace = when (service.kind) {
        OnlineService.Kind.OneDrive -> OneDrivePlace(service, account, calls, tmp(context))
        OnlineService.Kind.Dropbox -> DropboxPlace(service, account, calls, tmp(context))
        OnlineService.Kind.Google -> GoogleDrivePlace(service, account, calls, tmp(context), device(context).second)
    }

    private fun refused(context: Context) {
        prefs(context).edit().putBoolean("denied", true).commit()
        JLog.w(TAG, "the sign-in isn't taken any more")
        _now.value = _now.value.copy(reached = false, denied = true, turn = _now.value.turn + 1)
    }

    /**
     * A game's start, on its file thread: its save as the picked data folder has it ([SrmSync.pull]) and as the place has it,
     * asking where only the player can tell. False: they went back to the library. [asker] null: nothing is asked and nothing
     * comes in (a netplay room).
     */
    internal fun atStart(context: Context, saveName: String, asker: SyncAsk.Asker?): Boolean {
        turn++; playing = saveName; hurry = true; openParts(context)
        // A pass stops at its next file; one that is at a long file, or waits for its server, is cut off.
        running?.let { r -> Thread { Thread.sleep(HURRY_MS); if (hurry) r.stop() }.start() }
        val asked = android.os.SystemClock.elapsedRealtime()
        try {
            synchronized(lock) {
                hurry = false
                val waited = android.os.SystemClock.elapsedRealtime() - asked
                if (asker == null || saveName.isEmpty()) { SrmSync.pull(context, saveName); return true }
                val r = SyncGames.Result()
                try { if (!folder(context)?.atStart(SrmSync.syncNames(context, saveName), isShared(context), asker).let { it != false }) return false } catch (e: Exception) { JLog.w(TAG, "the data folder's two saves can't be compared: $e") }
                SrmSync.pull(context, saveName)
                try { folder(context)?.tell(SrmSync.allInStep(context), say = false) } catch (e: Exception) { JLog.w(TAG, "$e") }
                val g = games(context, quick = true, limit = (ServerCalls.START_MS - waited).coerceAtLeast(500L)) ?: return true
                val server = running
                val online = SyncAsk.Asker { q, changed -> if (server == null) asker.ask(q, changed) else server.question { asker.ask(q, changed) } }
                val goes = goes(context); val began = android.os.SystemClock.elapsedRealtime()
                try {
                    for (file in SrmSync.syncNames(context, saveName)) { if (!goes(goes, file) || g.unknown(file)) continue; if (!g.atStart(file, online, r)) return false; if (r.offline) break }
                    if (states(context) && !r.offline && goes == Mobile.All) {
                        commitStates(context)
                        // Over a slow connection the game doesn't wait for the rest: it comes when the library is in front.
                        g.pass(g.allStates(saveName), r, stop = { android.os.SystemClock.elapsedRealtime() - began > STATES_MS })
                    }
                } catch (e: PlaceOffline) { r.offline = true } catch (e: Exception) { r.failed++; JLog.w(TAG, "$saveName: $e") }
                JLog.i(TAG, "at the start: $r")
                if (r.got > 0 || r.asks > 0 || !DataFolders.current(context).isInternal) SrmSync.pull(context, saveName)
                done(context, g, r, all = false)
            }
            return true
        } finally { hurry = false }
    }

    /** The picked data folder, which another program may keep the same on two devices; null for Joey64's own storage. */
    private fun folder(context: Context): SharedFolder? {
        val data = DataFolders.current(context)
        if (data.isInternal) return null
        val (name, id) = device(context)
        val steps = object : SharedFolder.Steps {
            override fun inStep(name: String) = SrmSync.inStep(context, name)
            override fun changed(name: String) = SrmSync.folderChanged(context, data.space, name)
            override fun joined(name: String) = SrmSync.joined(context, name)
            override fun picked(name: String) = SrmSync.picked(context, name)
        }
        return SharedFolder(data.space, DirSpace(context.filesDir), book(context, "data " + DataFolders.treeUri(context)), tmp(context), name, id, steps, onChoice = { path, shas ->
            // The online place can still have either: the player has decided about both, so neither is asked about there.
            place(context)?.let { p -> val b = book(context, p); b.page(path).let { b.write(path, it.copy(sent = (it.sent + shas).toList().takeLast(SaveSync.SENT_MOST - 1).toSet())) } }
        })
    }

    /** Whether another device was seen to play from the data folder in use. */
    private fun isShared(context: Context) = DataFolders.treeUri(context)?.let { prefs(context).getString("shared", null) == it } == true

    /** Whether another device plays from [space], the data folder in use, as of now. */
    internal fun shared(context: Context, space: FileSpace): Boolean = synchronized(lock) {
        val (name, id) = device(context)
        try { DeviceNotes(FolderPlace(space) { SyncGames.alive(space) }, tmp(context), name, id).others().isNotEmpty() || isShared(context) } catch (e: Exception) { isShared(context) }
    }

    /** What is in step with the data folder is noted, and said there when another device plays from it. [look]: first whether one does, and its states' clash copies are seen to. */
    private fun folderTold(context: Context, look: Boolean) {
        val tree = DataFolders.treeUri(context) ?: return
        try {
            synchronized(lock) {
                val f = folder(context) ?: return
                if (look) f.others().let { if (it != isShared(context)) { prefs(context).edit().putString("shared", if (it) tree else null).commit(); JLog.i(TAG, "data folder: ${if (it) "another device plays from it too" else "only this device plays from it"}") } }
                val shared = isShared(context)
                f.tell(SrmSync.allInStep(context), say = look || shared)
                if (look && shared && playing == null && !hurry) { commitStates(context); f.clashStates { hurry || playing != null }.let { if (it > 0) JLog.i(TAG, "data folder: $it clash copies of save states kept among the replaced ones") } }
            }
        } catch (e: Exception) { JLog.w(TAG, "the data folder's devices: $e") }
    }

    private fun commitStates(context: Context) { GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS); GameStates.commitAllNow(context) }

    /** The game's last write is in the data folder: it goes, and other games' saves may come again. */
    fun afterPlay(context: Context, saveName: String) { val from = turn; send(context, saveName) { if (playing == saveName) over(context, from) } }

    /** The start of that [turn] ended before there was a game: back to the library, a file that can't be read. Nothing to send, and saves may come again. */
    fun notPlayed(context: Context, from: Int) { worker.execute { over(context, from) } }

    private fun over(context: Context, from: Int) {
        if (turn != from) return
        playing = null
        if (missed) { missed = false; resumed(context.applicationContext) }
    }

    /** While a game is up: what it saved goes; nothing comes in. */
    fun duringPlay(context: Context, saveName: String) = send(context, saveName) { }

    private fun send(context: Context, saveName: String, then: () -> Unit) {
        val app = context.applicationContext
        if (saveName.isEmpty() || !on(app) && DataFolders.treeUri(app) == null) { then(); return }
        worker.execute {
            folderTold(app, look = false)
            try {
                synchronized(lock) {
                    val g = games(app) ?: return@synchronized
                    val tree = place(app); val goes = goes(app)
                    val files = SrmSync.syncNames(app, saveName).filter { goes(goes, it) && !SrmSync.joined(app, it) }.map { SrmSync.savePath(it) }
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
        val app = context.applicationContext
        openParts(app)
        if (PartNotes.left().isNotEmpty() && (folderAt == 0L || t - folderAt >= LOOK_MS)) worker.execute { sweepParts(app) }
        if (DataFolders.treeUri(app) != null && (folderAt == 0L || t - folderAt >= LOOK_MS)) { folderAt = t; worker.execute { folderTold(app, look = true) } }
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
                    val goes = goes(app)
                    // Nothing on mobile data: not even a look. The next time the library is in front it's asked again.
                    if (goes == Mobile.None) { lookedAt = 0L; return@synchronized }
                    val g = games(app) ?: return@synchronized
                    val tree = place(app)
                    val r = SyncGames.Result()
                    try {
                        // What a play left only in the working copies is the newest: it has to be in the data folder before anything is compared.
                        val left = ArrayList<File>(); SrmSync.pushAll(app, skipEmpty = true, left = left)
                        val skip = left.mapTo(HashSet()) { it.name }
                        fun stop() = hurry || playing != null || left(app, tree)
                        running?.sweep()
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
        if (r.offline) noteCert(context, (running as? WebDavPlace)?.home) else if (changed(context) != null) prefs(context).edit().same().commit()
        _now.value = Now(_now.value.busy, unsent, lastAt(context), !r.offline, _now.value.turn + 1, denied(context), changed(context) != null)
        if (on(context) && running?.denied == true) refused(context) else if (r.offline && on(context)) whenOnline(context.applicationContext)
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
    fun sentAt(context: Context, file: String): Long? = try { games(context, talks = false)?.sentAt(SrmSync.savePath(file)) } catch (e: Exception) { null }

    private var gone: Deletes? = null
    @Synchronized private fun deletes(context: Context): Deletes = gone ?: prefs(context.applicationContext).let { p ->
        Deletes({ p.getStringSet("gone", null)?.toSet().orEmpty() }, { p.edit().putStringSet("gone", it).commit() }) }.also { gone = it }

    /** [delete]s the save or save state at [path]: the place keeps its copy, and it doesn't come back by itself. Never waits for a pass. True when it's gone. */
    fun deleting(context: Context, path: List<String>, delete: () -> Boolean): Boolean {
        val of = place(context) ?: return delete()
        val k = path.joinToString("/"); val d = deletes(context); var ok = false
        d.begin(of, k)
        try { ok = delete() } finally { d.end(of, k, ok) }
        return ok
    }
}
