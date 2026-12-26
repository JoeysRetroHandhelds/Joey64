package com.joeysretro.joey64.video

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The app's one download of RetroArch's shader pack ([SlangPackRun]): it goes on while the player leaves the page or
 * plays, and ends with the app. What such an end leaves is deleted at the next start ([sweep]).
 */
object SlangPackJob {
    private const val TAG = "Joey64Video"
    private val _state = MutableStateFlow<PackState>(PackState.Idle)
    val state: StateFlow<PackState> = _state
    /** Goes up when a pack was taken or removed. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    private var run: SlangPackRun? = null
    private val sweeping = Any()
    private var swept = false

    /** Once per process, before its first download makes a file: what a download that ended with the app left goes. Not on the main thread. */
    fun sweep(context: Context) = synchronized(sweeping) {
        if (!swept) {
            swept = true
            val n = SlangStore(context).pack.sweep()
            if (n > 0) JLog.i(TAG, "shader pack: $n left from a download that ended with the app, deleted")
        }
    }

    /** Starts downloading [SlangPack.CURRENT], unless it already is. */
    @Synchronized fun start(context: Context) {
        if (run != null) return
        val app = context.applicationContext
        val v = SlangPack.CURRENT
        val first = SlangStore(app).pack.installed() == null
        lateinit var mine: SlangPackRun
        mine = SlangPackRun(SlangStore(app).pack, v, base(app) + v.commit, { free(app) }, { online(app) },
            { try { app.assets.open("slangpack-licences.tsv") } catch (e: java.io.IOException) { null } }) { s -> show(mine, s) }
        run = mine
        _state.value = PackState.Getting(0)
        JLog.i(TAG, "shader pack: downloading ${v.commit.take(8)}")
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            sweep(app)
            val end = try { mine.run() } catch (e: Throwable) { JLog.e(TAG, "shader pack: $e"); PackState.Failed(PackState.Why.BrokeOff) }
            ended(app, mine, end, first)
        }, "joey64-shaderpack").start()
    }

    @Synchronized private fun show(from: SlangPackRun, s: PackState) { if (run === from) _state.value = s }

    private fun ended(app: Context, from: SlangPackRun, end: PackState?, first: Boolean) {
        if (end == null) {
            JLog.i(TAG, "shader pack: ${SlangPack.CURRENT.commit.take(8)} checked and in use")
            val store = SlangStore(app)
            // An update changes nothing about what the lists show.
            if (first) store.showPack(true)
            _changes.value++
            // The pack before. This download still counts as running, so no other has files there yet.
            store.pack.sweep()
        }
        synchronized(this) {
            if (run !== from) return
            run = null
            _state.value = end ?: PackState.Idle
        }
    }

    /** Ends the download; a new one can start at once. */
    @Synchronized fun stop() {
        val r = run ?: return
        if (!r.stop()) return // already in use
        JLog.i(TAG, "shader pack: stopped")
        run = null
        _state.value = PackState.Idle
    }

    /** Takes the pack off the device (and stops a download of a newer one). Not on the main thread. */
    fun remove(context: Context): Boolean {
        stop()
        val store = SlangStore(context)
        val gone = store.pack.remove()
        _changes.value++
        // A download that was just stopped may still have a file open there: what is left goes at the next start.
        if (gone && synchronized(this) { run == null }) store.pack.sweep()
        return gone
    }

    /** Bytes free where the pack goes. */
    fun free(context: Context): Long = File(context.filesDir.path).usableSpace

    fun online(context: Context): Boolean = caps(context)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    /** Whether the connection now is the phone network's. */
    fun mobile(context: Context): Boolean = caps(context)?.let {
        it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    } == true

    private fun caps(context: Context): NetworkCapabilities? = try {
        context.getSystemService(ConnectivityManager::class.java)?.let { cm -> cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } }
    } catch (e: Exception) { JLog.w(TAG, "connection not read: $e"); null }

    /** GitHub; in debug builds the address in files/dev_slangpack_base, for the checks of a download that goes wrong. */
    private fun base(context: Context): String {
        if (BuildConfig.DEBUG) try {
            File(context.filesDir, "dev_slangpack_base").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        } catch (e: java.io.IOException) { }
        return SlangPack.HOST
    }
}
