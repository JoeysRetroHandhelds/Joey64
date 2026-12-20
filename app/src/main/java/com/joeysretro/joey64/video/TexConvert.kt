package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.TextureDestination

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import com.joeysretro.joey64.JLog

/**
 * PNG packs' background conversion, from Joey64's own process (approved mockup texpacks4): which packs wait
 * ([pending]), starting TexConvertService for them ([kick]: when Joey64 opens, a folder is added, the Video tab is
 * read, a game starts with a pack not ready), and the service's status for the screens ([status], read by [refresh]).
 */
object TexConvert {
    const val EXTRA_SAVE = "texpack_save"
    const val EXTRA_TITLE = "texpack_title"
    private const val TAG = "Joey64TexPacks"
    private const val PREFS = "texpacks"
    private const val ASKED = "askedNotifications"

    /** The service's last status (null: none written yet); the screens poll it while they show a conversion. */
    val status = mutableStateOf<TexConvStatus?>(null)

    /** A conversion notification was tapped: the game (save name, title) whose Texture pack row Settings › Video opens on. */
    val openPanel = mutableStateOf<Pair<String, String>?>(null)

    fun refresh(context: Context) { status.value = TexConvStatus.read(TexPackStore(context)) }

    /**
     * The added packs not in Joey64's storage yet (queue 5ad: every one, with or without a library game): .hts to copy or
     * take out, PNG and .htc packs to make into one (nor left for the game to make, with an older core). Named after the
     * library game's header name when there is one, else the pack's.
     */
    fun pending(context: Context, store: TexPackStore = TexPackStore(context)): List<TexJob> {
        val index = store.index() ?: return emptyList()
        index.forEach { store.endCrashedRepack(it) }
        // Made ones still in conv/ move to the picked data folder's textures/ (2026-12-07).
        val todo = index.filter { it.converts && ((!store.isConverted(it) && !store.isCopied(it)) || store.needsRepack(it) || store.needsKeep(it)) }
        if (todo.isEmpty()) return emptyList()
        val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(context)
        val games = try { db.libraryGames().filter { !it.packName.isNullOrEmpty() && it.hiddenAt == null }.groupBy { it.packName!!.uppercase() } }
            catch (e: Exception) { emptyMap() }
        val launcher by lazy { com.joeysretro.joey64.launcher.library.GameLauncher(context, db) }
        return todo.map { p ->
            val g = games[p.packName.uppercase()]?.firstOrNull() ?: return@map TexJob(p, p.packName, null, p.shown)
            TexJob(p, g.packName!!, try { launcher.saveNameFor(g) } catch (e: Exception) { null }, g.title)
        }
    }

    fun jobFor(context: Context, id: String): TexJob? = pending(context).firstOrNull { it.pack.id == id }
        ?: TexPackStore(context).index()?.firstOrNull { it.id == id }?.let { p -> TexJob(p, p.packName, null, p.shown) }

    /**
     * Starts the conversion when packs wait and it isn't running already. Off the main thread; only from a screen Joey64 shows.
     * Running means the :texconv process is alive, not only a recent status: a converter killed seconds before Joey64 opens
     * leaves a status under STALE_MS old, and nothing else would start it again (Pocket Block 2026-11-16). On the Pocket
     * Block's ROM a package in the stopped state (after a force-stop or an install) gets no service started
     * ("bringUpServiceLocked, suppress to start service!") until it's opened from the launcher; started that way it converts.
     */
    fun kick(context: Context) {
        val app = context.applicationContext
        val store = TexPackStore(app)
        try {
            val lease = TextureDestination.acquire(app.noBackupFilesDir) ?: return
            lease.use { it.publish(com.joeysretro.joey64.launcher.storage.DataFolders.treeUri(app)) }
        } catch (e: Exception) {
            JLog.w(TAG, "texture packs: cannot publish destination: $e")
            return
        }
        // Packs in the data folder's textures/ that aren't on the list (a new install on the same folder) are added.
        try { store.adoptKept() } catch (e: Exception) { JLog.w(TAG, "texture packs: reading the data folder's textures/: $e") }
        // Grants of packs now in are given back here, in Joey64's own process (audit 0.2.9): :texconv read the settings
        // through its own cache, which may not have a folder picked since.
        try { store.index()?.map { it.folder }?.distinct()?.forEach { store.releaseIfDone(it) } }
        catch (e: Exception) { JLog.w(TAG, "texture packs: giving grants back: $e") }
        val running = converterAlive(app) && TexConvStatus.read(store)?.let { it.fresh && it.cur != null } == true
        if (running) return
        val jobs = pending(app)
        if (jobs.isEmpty()) return
        try {
            androidx.core.content.ContextCompat.startForegroundService(app, Intent(app, TexConvertService::class.java))
            JLog.i(TAG, "texture packs: converting ${jobs.size} in the background: ${jobs.joinToString { it.pack.shown }}")
        } catch (e: Exception) { JLog.w(TAG, "texture packs: can't start converting: $e") }
    }

    /** The :texconv process is running (Android lists an app's own processes). */
    private fun converterAlive(context: Context): Boolean = try {
        context.getSystemService(android.app.ActivityManager::class.java)?.runningAppProcesses
            ?.any { it.processName.endsWith(":texconv") } == true
    } catch (e: Exception) { false }

    /**
     * A pack is being removed (card 3): its copy or conversion stops now (the process is ended; TexPackStore.tidy deletes
     * what it wrote after, and [kick] goes on with the rest).
     */
    fun stopFor(context: Context, packId: String) {
        val store = TexPackStore(context)
        val st = TexConvStatus.read(store)?.takeIf { it.fresh } ?: return
        val id = st.cur?.id ?: return
        if (id != packId) return
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        am.runningAppProcesses?.firstOrNull { it.processName.endsWith(":texconv") }?.let { proc ->
            JLog.i(TAG, "texture packs: stopping the conversion of ${st.cur.shown} (it was removed)")
            android.os.Process.killProcess(proc.pid)
        }
        store.statusFile.delete()
    }

    /**
     * The game screen tells the conversion a game is played (it waits) or not ([title] null). Its process id goes with it,
     * so a game screen that dies without saying so doesn't hold the conversion.
     */
    fun playing(context: Context, title: String?) {
        val f = TexPackStore(context).playingFile
        try {
            if (title == null) f.delete() else { f.parentFile?.mkdirs(); f.writeText("${android.os.Process.myPid()}\n$title") }
        } catch (e: Exception) { JLog.w(TAG, "texture packs: playing file: $e") }
    }

    /** Screen 1 of texpacks4 is shown once: Android 13+, not on a TV, notifications not allowed yet, not asked before. */
    fun shouldAsk(context: Context): Boolean = Build.VERSION.SDK_INT >= 33 &&
        !com.joeysretro.joey64.launcher.layout.Tv.isTv(context) &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ASKED, false)

    fun asked(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
}
