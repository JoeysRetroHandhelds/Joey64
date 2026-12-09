package com.joeysretro.joey64.achievements

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import com.joeysretro.joey64.JLog
import java.net.URI

/**
 * RAOfflineProxy's own word on whether it runs and where: its ContentProvider (ProxyConfigProvider, authority
 * `com.raofflineproxy.config`, exported without a read permission since RAOfflineProxy 3.3.0). `query()` gives one row:
 * `proxy_running` (1 while its socket listens), `proxy_value` ("127.0.0.1:<port>"), and it calls notifyChange on the
 * URI at every start and stop.
 *
 * The host-override broadcast is open to every app and carries no sender, so its address is never used: it only
 * prompts a fresh look here. While the proxy listens on 127.0.0.1:<port> no other app can bind that address and port,
 * so "running at 127.0.0.1:<port>" from the provider that package com.raofflineproxy owns means the port is the
 * proxy's. A proxy that was killed sends nothing, so every request to a local address asks again ([RaBridge]).
 * The provider's signing certificate is not pinned.
 */
object RaProxyStatus {
    private const val TAG = "joey64ra"
    const val PACKAGE = "com.raofflineproxy"
    const val AUTHORITY = "com.raofflineproxy.config"
    const val COL_RUNNING = "proxy_running"
    const val COL_VALUE = "proxy_value"

    private fun uri(): Uri = Uri.parse("content://$AUTHORITY")

    /**
     * The proxy's address from what its provider answered, or null: the authority isn't owned by RAOfflineProxy's
     * package, it isn't running, or the address isn't plain http on this device with a port ([RaBridge.isLocalHost]).
     */
    fun hostFrom(owner: String?, running: Int?, value: String?): String? {
        if (owner != PACKAGE || running != 1 || value.isNullOrBlank()) return null
        val host = "http://" + value.trim()
        return host.takeIf { RaBridge.isLocalHost(it) }
    }

    /**
     * Asks the provider now (one binder call; it can start the proxy's process, which then answers "not running").
     * Null when RAOfflineProxy isn't installed, another package owns the authority, it isn't running, or the query
     * fails.
     */
    fun query(context: Context): String? {
        val owner = try {
            context.packageManager.resolveContentProvider(AUTHORITY, 0)?.packageName
        } catch (e: Exception) { null } ?: return null
        if (owner != PACKAGE) {
            JLog.e(TAG, "RAOfflineProxy's status provider is owned by $owner, not $PACKAGE: not used")
            return null
        }
        return try {
            context.contentResolver.query(uri(), arrayOf(COL_RUNNING, COL_VALUE), null, null, null)?.use { c ->
                val r = c.getColumnIndex(COL_RUNNING)
                val v = c.getColumnIndex(COL_VALUE)
                if (!c.moveToFirst() || r < 0 || v < 0) null
                else hostFrom(owner, c.getInt(r), c.getString(v))
            }
        } catch (e: Exception) {
            JLog.w(TAG, "RAOfflineProxy's status not read (${e.javaClass.simpleName})")
            null
        }
    }

    @Volatile private var observer: ContentObserver? = null

    /**
     * Follows the proxy's start and stop (its notifyChange). Registering needs the provider to be there, so this is
     * tried again at each look until it works.
     */
    @Synchronized
    fun observe(context: Context, onChange: () -> Unit) {
        if (observer != null) return
        val o = object : ContentObserver(null) { override fun onChange(selfChange: Boolean) { onChange() } }
        try {
            context.contentResolver.registerContentObserver(uri(), false, o)
            observer = o
        } catch (e: Exception) { /* not installed (Android refuses an observer on an unknown authority) */ }
    }

    /** Whether a request URL goes to the same scheme, host and port as [host]. */
    fun sameServer(url: String, host: String): Boolean {
        val a = try { URI(url.trim()) } catch (e: Exception) { return false }
        val b = try { URI(host.trim()) } catch (e: Exception) { return false }
        if (a.scheme == null || a.host == null || a.port < 0) return false
        return a.scheme.equals(b.scheme, ignoreCase = true) && a.host.equals(b.host, ignoreCase = true) && a.port == b.port
    }

    /** A request URL to an address on this device (the only place the proxy route sends to). */
    fun isLocalUrl(url: String): Boolean {
        val h = try { URI(url.trim()).host } catch (e: Exception) { return false } ?: return false
        return h == "127.0.0.1" || h.equals("localhost", ignoreCase = true) || h == "[::1]" || h == "::1"
    }

    /** A sign-in with a password (rcheevos' login2 with "p="): it only ever goes to RetroAchievements itself. */
    fun isPasswordLogin(post: String?): Boolean {
        if (post == null) return false
        val fields = post.split('&')
        return fields.any { it == "r=login2" || it == "r=login" } && fields.any { it.startsWith("p=") }
    }
}
