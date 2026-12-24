package com.joeysretro.joey64.achievements

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.joeysretro.joey64.JLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Achievement badges and game icons, kept in `files/ra/badges/` by their file name on
 * RetroAchievements' media server (badges never change once made, so a kept one is always right).
 * Settings › Save badges for offline fetches a game's whole set when it starts or its page is opened, and every
 * library game's in the background ([RaBadgeSaver]); otherwise each one is fetched the first time it's shown.
 */
object RaBadges {
    private const val TAG = "joey64ra"
    @Volatile private var made: BadgeFiles? = null
    private val _again = MutableStateFlow(0)
    /** Goes up when the connection comes back: an open page asks for its missing badges again. */
    val again: StateFlow<Int> = _again

    internal fun files(context: Context): BadgeFiles = made ?: synchronized(this) {
        made ?: context.applicationContext.let { app ->
            BadgeFiles(File(File(app.filesDir, "ra"), "badges"), { online(app) }, { JLog.w(TAG, it) }, { RaBridge.agent }).also { made = it }
        }
    }

    fun fileName(url: String): String? = BadgeFiles.fileName(url)

    /** The kept file, or null when it isn't here yet. */
    fun kept(context: Context, url: String): File? = files(context).kept(url)

    /** Waits up to [timeoutMs] for [url] (a pop-up shows its badge if it comes in time). Not on the main thread. */
    fun await(context: Context, url: String, timeoutMs: Long): File? =
        try { files(context).get(url, BadgeFiles.Rank.Shown).get(timeoutMs, TimeUnit.MILLISECONDS) } catch (e: Exception) { null }

    /** A game's whole set, behind whatever is on screen. */
    fun fetchSet(context: Context, urls: Collection<String>) { val f = files(context); for (u in urls) f.get(u, BadgeFiles.Rank.Set) }

    /** Worth asking for [url] again in a while: there's a connection and the server hasn't said it has no such file. */
    fun canRetry(context: Context, url: String): Boolean = online(context) && !files(context).gone(url)

    fun connected() { _again.value++ }

    private fun caps(context: Context): NetworkCapabilities? = try {
        context.getSystemService(ConnectivityManager::class.java)?.let { it.getNetworkCapabilities(it.activeNetwork) }
    } catch (e: Exception) { null }

    fun online(context: Context): Boolean = caps(context)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    fun unmetered(context: Context): Boolean = caps(context)?.let {
        it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } == true
}
