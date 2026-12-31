package com.joeysretro.joey64.launcher

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningReduce

/** Settings › General › Big downloads. */
enum class BigDownloadsChoice(@StringRes val label: Int) {
    Wifi(R.string.big_downloads_wifi), Any(R.string.big_downloads_any)
}

/**
 * Updates and box art wait while the connection is mobile data, or a phone's hotspot that Android marks as limited, unless
 * Settings › General › Big downloads says On any connection. What the player asks for by name (the speech model, the shader
 * pack) doesn't wait.
 */
object BigDownloads {
    /** Whether [caps] is a connection that costs data. No connection, or one that can't be read, doesn't count. */
    fun limited(internet: Boolean, notMetered: Boolean, freeForNow: Boolean): Boolean = internet && !notMetered && !freeForNow

    private fun limited(caps: NetworkCapabilities): Boolean = limited(
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET), caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        android.os.Build.VERSION.SDK_INT >= 30 && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED))

    /** The connection now is limited; null without a connection, or with one that can't be read. */
    private fun now(context: Context): Boolean? = try {
        context.getSystemService(ConnectivityManager::class.java)?.let { it.getNetworkCapabilities(it.activeNetwork) }?.let { limited(it) }
    } catch (e: Exception) { JLog.w("Joey64Net", "connection not read: $e"); null }

    /** The connection now is limited. */
    fun limited(context: Context): Boolean = now(context) == true

    /**
     * [changes] as limited or not, where null is no connection: that keeps what the last connection was, so losing mobile
     * data altogether isn't Wi-Fi coming back.
     */
    fun followed(changes: Flow<Boolean?>): Flow<Boolean> = changes.runningReduce { last, now -> now ?: last }.map { it == true }.distinctUntilChanged()

    /** [limited], now and at each change. */
    fun limitedFlow(context: Context): Flow<Boolean> = followed(callbackFlow<Boolean?> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val seen = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(limited(caps)) }
            override fun onLost(network: Network) { trySend(null) }
        }
        trySend(now(context))
        val on = try { cm?.registerDefaultNetworkCallback(seen); cm != null } catch (e: RuntimeException) { JLog.w("Joey64Net", "connection not followed: $e"); false }
        awaitClose { if (on) runCatching { cm?.unregisterNetworkCallback(seen) } }
    }).conflate()

    fun waits(choice: BigDownloadsChoice, limited: Boolean) = choice == BigDownloadsChoice.Wifi && limited
}
