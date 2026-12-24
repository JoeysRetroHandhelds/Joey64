package com.joeysretro.joey64.achievements

import android.content.Context
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.launcher.settings.SignIn
import com.joeysretro.joey64.launcher.settings.SignInStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * RetroAchievements (plan Phase 7): the Kotlin half of the native host's rcheevos client
 * (cpp/achievements.cpp). rc_client asks for each server call through [serverCall]; this does it over
 * HTTP and answers with [serverResponse]. Everything rc_client reports comes to [onEvent] as JSON and
 * goes to the [listeners] (the pop-ups, later steps). Softcore only until RetroAchievements approves
 * Joey64. The launcher and the game run in one process, so they share one rc_client and one account.
 *
 * The account: the user name and the token from a sign-in, sealed with the Android Keystore
 * ([SignInStore]); the password is never kept or logged, and the token is never logged.
 */
object RaBridge {
    private const val TAG = "joey64ra"
    private const val PREFS = "ra" // nothing kept now (the RAOfflineProxy host was, until 2026-12-09); the account is in SignInStore
    private const val SEND_RETRY_MS = 60_000L
    /** How long a game start waits for RAOfflineProxy's provider before it takes the proxy as not running. */
    private const val PROXY_START_WAIT_MS = 500L
    /** After a start gave up waiting, a late answer doesn't move the route for this long (the game is loading). */
    private const val START_HOLD_MS = 30_000L
    private const val LOCAL_SUMMARY_MS = 1_000L
    /** From a game's last look-up to the next one its page may ask for ([lookAgain]). RetroAchievements gives no number. */
    private const val ASK_AGAIN_MS = 30_000L
    private const val KEPT_WAIT_MS = 2_000L

    /** Events from rc_client, as it sent them: {"event": "unlocked", "achievement": {...}, "game": {...}}. */
    fun interface Listener { fun onEvent(event: JSONObject) }
    val listeners = CopyOnWriteArrayList<Listener>()

    /** The signed-in account, for Settings › RetroAchievements. Points are null until the server answers. */
    data class Account(val user: String, val display: String, val score: Int?, val softcore: Int?, val avatar: File?)

    sealed interface SignInState {
        data object Idle : SignInState
        data object Busy : SignInState
        /** "Wrong username or password" under the password (sign-in screen d). */
        data object Wrong : SignInState
        data class Failed(val message: String) : SignInState
    }

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account
    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signInState: StateFlow<SignInState> = _signIn
    /** The kept sign-in was refused (password changed on the website): the game's "Sign-in expired" pop-up. */
    private val _expired = MutableStateFlow(false)
    val expired: StateFlow<Boolean> = _expired
    /**
     * RAOfflineProxy's address while its own status provider says it runs ([RaProxyStatus]), null when it isn't:
     * Settings › Offline unlocks. Never taken from the host-override broadcast, which any app can send.
     */
    private val _proxyHost = MutableStateFlow<String?>(null)
    val proxyHost: StateFlow<String?> = _proxyHost
    /** Offline unlocks' route ([OfflineRoute]): set while no game runs, fixed for a game once it starts. */
    @Volatile private var route = OfflineRoute.of(OfflineBy.Joey64, null)
    @Volatile private var opts: RaOptions? = null
    /** This game started without achievements: RAOfflineProxy is picked and isn't running. */
    @Volatile var offThisGame = false
        private set
    /** [checkProxy]'s own lock: a provider query can take a cold start of RAOfflineProxy's process, and init and the
     *  rest of RaBridge mustn't wait behind it. */
    private val proxyLock = Any()
    /** When a game start asked the proxy, then again if it stopped waiting for the answer: while held, an answer
     *  leaves that start's route and options alone (0 once a start used an answer that came in time). */
    @Volatile private var startGaveUpAt = 0L

    private val http = Executors.newFixedThreadPool(2) { r -> Thread(r, "ra-http").apply { isDaemon = true } }
    // An exception in one of these jobs is logged, not left to end the app (code audit 3, M10: a keystore that misbehaves
    // or a damaged sign-in file made signing in or out crash every time).
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> JLog.e(TAG, "achievements job failed: $e") })
    @Volatile private var ready = false
    @Volatile private var appContext: Context? = null
    @Volatile private var richPresence = true
    @Volatile private var goodNetwork = false
    private var userAgent = "Joey64/${BuildConfig.VERSION_NAME}"
    /** The User-Agent RetroAchievements gets from Joey64 (with rcheevos' clause once it's loaded), for [RaGameList]. */
    val agent: String get() = userAgent

    /** Which sign-in is under way, so its answer is read right; a cancelled one is undone when it lands. */
    private enum class Login { None, Password, Token, Cancelled }
    @Volatile private var login = Login.None

    /** Once per process, before any other call; signs in with the kept account if there is one. */
    @Synchronized
    fun init(context: Context) {
        if (ready) return
        val app = context.applicationContext
        appContext = app
        queue = RaUnlockQueue.of(app)
        NativeBridge // loads libjoey64host, where the native half lives
        nativeInit()
        userAgent = agentFor(BuildConfig.VERSION_NAME, android.os.Build.VERSION.RELEASE, coreVersion(app), userAgentClause())
        ready = true
        localNativeReady = true
        localBinding.bind(OfflineGame.Catalog(app), null, offlineNow())
        val p = prefs(app)
        // Until 2026-11-07 a dev build kept the account here unsealed; it lives in SignInStore now.
        if (p.contains("token") || p.contains("user")) p.edit().remove("token").remove("user").apply()
        // The broadcast's saved host isn't trusted any more: RAOfflineProxy's provider says where it runs.
        if (p.contains("host")) p.edit().remove("host").apply()
        optionsChanged(RaSettings.current(app)) // sets the route too
        // Only with RAOfflineProxy picked: a query starts its process when it isn't running.
        if (opts?.offlineBy == OfflineBy.Proxy) io.launch { checkProxy("start") }
        // Back online: the waiting unlocks go (sendUnsent checks there's an account and no game).
        try {
            val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
            cm?.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                // A kept sign-in that got no answer (Joey64 opened offline) is tried again first: until it's in,
                // rc_client has no account, so no game loads its set and no waiting unlock can be sent
                // (2026-12-02).
                override fun onAvailable(network: android.net.Network) { signInAgain("back online"); sendLater(5_000); refreshConnection(); RaBadges.connected() }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                    refreshConnection()
                    // Checked by Android, or no longer metered: the badges that wait for that.
                    val good = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    if (good && !goodNetwork) { RaBadges.connected(); RaBadgeSaver.wake(app, 5_000) }
                    goodNetwork = good
                }
                override fun onLost(network: android.net.Network) { goodNetwork = false; refreshConnection() }
            })
        } catch (e: Exception) { JLog.w(TAG, "no network callback: $e") }
        // The kept account, read off the main thread: a DataStore read and a Keystore decrypt (code audit 3, p4 L1). A game
        // that starts first loads its set once this sign-in is done (achievements.cpp, g_loadAgain).
        io.launch {
            val kept = try {
                try { SignInStore(app).load() } catch (e: Exception) { JLog.e(TAG, "kept sign-in unreadable: $e"); null }?.also {
                    _account.value = Account(it.user, it.user, null, null, avatarFile(app).takeIf { f -> f.exists() })
                    refreshConnection()
                }
            } finally { keptRead.countDown() } ?: return@launch
            restoreWebKey(app, kept.user)
            JLog.i(TAG, "signing in (kept account)")
            com.joeysretro.joey64.reports.ReportPrefs.addMaskNames(app, listOf(kept.user))
            login = Login.Token
            loginWithToken(kept.user, kept.token)
        }
    }

    /** Sign-in from the Sign in popup. The answer shows in [signInState] and [account]. */
    fun signIn(user: String, password: String) {
        JLog.i(TAG, "signing in (password)")
        _signIn.value = SignInState.Busy
        // Debug builds (RA_FAKE --ez hold true): stays at "Signing in…" and sends nothing, for focus checks.
        if (com.joeysretro.joey64.BuildConfig.DEBUG && debugHoldSignIn) { JLog.i(TAG, "sign-in held (debug)"); return }
        login = Login.Password
        loginWithPassword(user.trim(), password)
    }

    /** B while signing in: the popup closes, and a sign-in that still goes through is signed out again. */
    fun cancelSignIn() {
        if (_signIn.value == SignInState.Busy) login = Login.Cancelled
        _signIn.value = SignInState.Idle
    }

    /** Debug builds (RA_FAKE --ez hold true): sign-in waits at Busy without sending anything. */
    @Volatile var debugHoldSignIn = false

    /** Debug builds (RA_EVENT --ez expired): as if the kept sign-in were refused, without touching the account. */
    fun debugExpired(on: Boolean) { _expired.value = on }

    fun clearSignInError() { if (_signIn.value != SignInState.Busy) _signIn.value = SignInState.Idle }

    /** One write of the Web API key at a time, each of what's in use then, so the last change is the one kept. */
    private val webKeyGate = kotlinx.coroutines.sync.Mutex()

    /** Settings › RetroAchievements › Web API key: used at once and kept with the sign-in; null takes it away. */
    fun setWebKey(key: String?) {
        val user = _account.value?.user ?: return
        if (key == null) RaComments.clear() else RaComments.connect(user, key)
        val ctx = appContext ?: return
        io.launch { webKeyGate.withLock { SignInStore(ctx).saveWebKey(user, RaComments.session(user)?.key) } }
    }

    private suspend fun restoreWebKey(ctx: Context, user: String) = webKeyGate.withLock {
        val key = try { SignInStore(ctx).loadWebKey(user) } catch (e: Exception) { null }
        if (key == null || !RaComments.valid(key) || RaComments.state.value != null || _account.value?.user != user) return@withLock
        RaComments.connect(user, key)
        if (_account.value?.user != user) RaComments.clear() // signed out meanwhile
    }

    fun signOut() {
        val user = _account.value?.user
        logout()
        _account.value = null
        RaComments.clear()
        _expired.value = false
        localBinding.signedOut()
        // The progress cache was that account's (LibrarySchema.RA_CACHE).
        appContext?.let { ctx -> io.launch {
            try { webKeyGate.withLock { SignInStore(ctx).clear() } } catch (e: Exception) { JLog.e(TAG, "sign-in not cleared: $e") }
            avatarFile(ctx).delete()
            if (user != null) { queue?.clear(user); localBinding.source?.forget(user) }
            try { com.joeysretro.joey64.launcher.data.LibraryDb.get(ctx).clearAchievementCache() } catch (e: Exception) { JLog.e(TAG, "progress cache not cleared: $e") }
        } }
        JLog.i(TAG, "signed out")
    }

    /** Settings › RetroAchievements changed (or the process started): the parts the engine uses. */
    fun optionsChanged(o: RaOptions) {
        richPresence = o.richPresence
        val was = opts
        opts = o
        if (was != null && !OfflineGame.sameEvaluation(was, o)) localBinding.optionsChanged()
        if (!ready) return
        if (o.saveBadges && was?.saveBadges == false) appContext?.let { RaBadgeSaver.wake(it) }
        if (!gameLoaded()) applyRoute(o)
        setOptions(o.achievements && !route.blocked, o.encore, o.spectator, o.unofficial)
        if (o.offlineBy == OfflineBy.Proxy && was?.offlineBy != OfflineBy.Proxy) io.launch { checkProxy("RAOfflineProxy picked") }
    }

    /**
     * Offline unlocks: the route from the choice and RAOfflineProxy's address, given to rc_client. Only
     * while no game runs, so a change applies from the next game (mockup 2026-11-08).
     */
    private fun applyRoute(o: RaOptions, proxyHost: String? = _proxyHost.value) {
        val next = OfflineRoute.of(o.offlineBy, proxyHost)
        if (next != route) JLog.i(TAG, "offline unlocks: ${o.offlineBy.label}" + when {
            next.blocked -> ", RAOfflineProxy not running: achievements off"
            next.host != null -> " at ${next.host}"
            else -> ""
        })
        val moved = next.host != route.host
        route = next
        setHost(next.host)
        // The kept sign-in went to the old server and got no answer (a proxy that wasn't there): try it at the new one.
        if (moved && !next.blocked) signInAgain("the server changed")
    }

    /** Signs in again with the kept account when the last try got no answer (no points yet) and none is under way. */
    private fun signInAgain(why: String) {
        val ctx = appContext ?: return
        // Only a kept account whose sign-in got no answer (init's own first sign-in isn't under way yet here).
        fun waiting() = _account.value.let { it != null && it.score == null } && login == Login.None
        if (!waiting()) return
        io.launch {
            val kept = try { SignInStore(ctx).load() } catch (e: Exception) { null } ?: return@launch
            if (!waiting()) return@launch
            JLog.i(TAG, "signing in again ($why)")
            login = Login.Token
            loginWithToken(kept.user, kept.token)
        }
    }

    @JvmStatic fun localEarned(generation: Int, id: Int) {
        // The kept sign-in was refused since (back online in this play): the play's own account goes on, its unlocks wait
        // for the next sign-in. Signed out by hand: nothing more is kept.
        OfflineGame.earned(generation, id, _account.value?.user ?: OfflineGame.active.value?.badge?.user?.takeIf { _expired.value }, ::localSaved)
    }

    @JvmStatic private external fun stageCasual(hash: String?, bytes: ByteArray?, ids: IntArray?, generation: Int): Boolean
    private val localBinding = OfflineBinding<OfflineGame.Catalog> {
        OfflineGame.clear()
        if (localNativeReady) cancelLocalPlay()
    }
    @Volatile private var localNativeReady = false
    /** Open once init has read the kept account (or found none). */
    private val keptRead = java.util.concurrent.CountDownLatch(1)
    @JvmStatic private external fun cancelLocalPlay()
    @JvmStatic private external fun localStartOnly(on: Boolean)

    /**
     * The account or the connection changed: what the pages say, and where the next game's achievements come from. A play
     * that started offline goes on from its kept set until it ends, back online or not, so nothing earned in it is lost.
     */
    private fun refreshConnection() {
        if (!ready) return
        val user = _account.value?.user
        val playing = OfflineGame.active.value?.badge?.user
        if (playing != null && (playing.equals(user, true) || (user == null && _expired.value))) return
        localBinding.transition(user, offlineNow())
    }

    /** RetroAchievements gave this play no answer: it counts as one without a connection until it answers or the play ends. */
    @Volatile private var unanswered = false
    /** The last sign-in or set request got no answer ([OfflineGame.noAnswer]). */
    @Volatile private var lastUnanswered = false
    /** Goes up as a game starts and as it ends. */
    private val plays = java.util.concurrent.atomic.AtomicInteger()
    private val keptGate = Any()

    /**
     * The sign-in or the game's set got no answer, though Android says there's a connection (the website is down, or this
     * network can't reach it): the game plays from its kept set, as without a connection. The emulation thread takes it at
     * its next frame (achievements.cpp, takeLocal). Not for a refused sign-in, RAOfflineProxy or Hardcore.
     */
    private fun keptSetInstead() {
        val o = opts ?: return
        if (!lastUnanswered || !o.achievements || o.offlineBy != OfflineBy.Joey64) return
        val play = plays.get()
        io.launch {
            synchronized(keptGate) {
                val hash = gameWithoutSet()
                if (hash.isEmpty() || OfflineGame.active.value != null || plays.get() != play) return@launch
                unanswered = true
                refreshConnection()
                JLog.i(TAG, "no answer from RetroAchievements: looking for the game's kept set")
                val kept = prepareLocalGame(hash)
                if (kept && plays.get() == play) return@launch
                // None kept, or the game ended or changed meanwhile.
                if (kept) { cancelLocalPlay(); OfflineGame.clear() } else JLog.i(TAG, "no kept set for this game")
                if (plays.get() == play) unanswered = false
                refreshConnection()
            }
        }
    }

    /** No connection achievements could use now ([OfflineGame.disconnected]), or one RetroAchievements didn't answer on. */
    private fun offlineNow(): Boolean = unanswered || try {
        val cm = appContext?.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        cm != null && OfflineGame.disconnected(
            internet = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            checked = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            signedIn = _account.value?.score != null)
    } catch (e: Exception) { JLog.w(TAG, "connection not read: $e"); false }

    /** MainActivity: the game stopped. The next one looks at the connection again, and what was earned goes. */
    fun localGameEnded() {
        appContext?.let { RaBadgeSaver.gameEnded(it) }
        plays.incrementAndGet()
        unanswered = false
        OfflineGame.gameEnded()
        if (!ready) return
        localStartOnly(false)
        refreshConnection()
        if (unsentCount() > 0) sendLater(5_000)
    }

    /** An unlock earned from the kept set is on disk: the pop-up, the library's row, and the send when there's a connection. */
    private fun localSaved(play: OfflineGame.Prepared, id: Int, atMs: Long) {
        JLog.i(TAG, "unlocked offline: $id")
        val offline = offlineNow()
        val shown = OfflineGame.display(play)
        val a = shown?.let { org.json.JSONArray(it.second) }?.let { l -> (0 until l.length()).map { l.getJSONObject(it) }.firstOrNull { it.optInt("id") == id } }
        if (a != null) onEvent(JSONObject().put("event", "unlocked").put("achievement", a.put("unlockTime", atMs / 1000))
            .put("game", JSONObject(shown.first)).put("offline", offline).toString())
        try { appContext?.let { com.joeysretro.joey64.launcher.data.LibraryDb.get(it).markEarned(play.badge.libraryId, id, atMs) } }
        catch (e: Exception) { JLog.e(TAG, "progress cache: $e") }
        if (!offline || unanswered) sendLater(5_000) // no network callback comes when only the website was away
    }

    internal val localRevision get() = localBinding.revision

    private fun localOptions(): RaOptions? {
        val saved = opts ?: return null
        val available = if (saved.hardcore) appContext?.let { RaHardcore.available(it) } else null
        return OfflineGame.localOptions(saved, available, RaHardcore.on())
    }

    /** Refresh open screens on source changes. Connected checks publish counts only. */
    internal fun refreshReadiness(id: Long): Boolean {
        val user=account.value?.user ?: return false
        val lease=localBinding.connected(user) ?: return localLookup(id,null)
        val o=localOptions() ?: return false
        return try {
            lease.source.preview(user,o,id) {
                localBinding.connected(account.value?.user) === lease && OfflineGame.sameEvaluation(o, localOptions())
            }
        } catch (_: Exception) { false }
    }

    private val _progress = MutableStateFlow(0)
    /** Goes up when a look-up changed kept lists: open pages read them again. */
    val progress: StateFlow<Int> = _progress
    internal fun progressChanged() { _progress.value++ }

    private val asks = LookUps(ASK_AGAIN_MS)

    /**
     * A game's page is open while online: its unlocks are asked for again on every opening, so one reset on the website
     * doesn't stay. A page opened within [ASK_AGAIN_MS] of the last look-up waits out the rest and asks then, if it's
     * still open ([LookUps]). The page keeps what it shows until the answer. Whatever stops a look-up is logged.
     */
    internal suspend fun lookAgain(id: Long) {
        fun skipped(what: String, why: String) { JLog.i(TAG, "unlocks not asked for, $what: $why") }
        val ctx = appContext ?: return
        if (debugCache != null) return
        while (true) {
            val user = _account.value?.user ?: return skipped("library game $id", "signed out")
            val lease = localBinding.connected(user) ?: return skipped("library game $id", "no connection")
            val (game, answered) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                lease.source.gameOf(id)?.let { it to lease.source.answeredAt(user, it) }
            } ?: return skipped("library game $id", "no RetroAchievements set kept for it")
            val wait = asks.wait(user, game, System.currentTimeMillis(), answered)
            if (wait > 0) {
                JLog.i(TAG, "unlocks not asked for yet, game $game: looked up less than ${ASK_AGAIN_MS / 1000} s ago, again in ${(wait + 999) / 1000} s if its page is still open")
                kotlinx.coroutines.delay(wait)
                continue
            }
            if (!asks.begin(user, game, System.currentTimeMillis())) return skipped("game $game", "a look-up is under way")
            // Goes on when the page closes: the answer is kept for the next time.
            io.launch {
                try {
                    val kept = SignInStore(ctx).load()?.takeIf { it.user.equals(user, true) } ?: return@launch skipped("game $game", "no kept sign-in")
                    val ok = RaLibraryFetch.lookUp(ctx, kept.user, kept.token, userAgent, game) { localBinding.connected(_account.value?.user) === lease }
                    JLog.i(TAG, if (ok) "unlocks asked for again, game $game" else "unlocks asked for, game $game: no whole answer, nothing changed")
                } finally { asks.end(user, game) }
            }
            return
        }
    }

    /** What [game], a list as kept or shown, has still to send, for the signed-in account. */
    internal fun withWaiting(game: String, list: String): Pair<String, String> {
        val user = _account.value?.user ?: return game to list
        if (debugCache != null) return game to list
        return RaCache.withWaiting(game, list, queue?.all().orEmpty().filter { it.user.equals(user, true) })
    }

    /** [OfflineProgressStore.mark] as this game started: unlocks confirmed since are newer than the list it loads. */
    @Volatile private var gameBegan = 0L

    /** rc_client's own list of the game that just loaded online takes the offline record's place. */
    private fun keepLoaded(hash: String) {
        val user = _account.value?.user ?: return
        // Not a proxy's kept answers, a play from the kept set, or a mode that shows earned ones as locked.
        if (route.host != null || OfflineGame.active.value != null || debugCache != null || opts?.encore == true) return
        val source = localBinding.source ?: return
        val began = gameBegan
        io.launch {
            val list = org.json.JSONArray(achievementList())
            val game = JSONObject(gameInfo().takeIf { it != "null" } ?: return@launch)
            if (list.length() == 0 || !game.optString("hash").equals(hash, true)) return@launch
            val rows = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.filter { it.optInt("id") > 0 && it.optInt("id") != RaAchievement.WARNING_ID }
            val earned = rows.filter { it.optInt("unlocked") != 0 }.map { it.optInt("id") }.toSet()
            val hard = rows.filter { it.optInt("unlocked") and 2 != 0 }.map { it.optInt("id") }.toSet()
            if (!source.loaded(user, game.optInt("id"), earned, hard, began) { _account.value?.user.equals(user, true) })
                JLog.w(TAG, "the game's unlocks not kept for offline")
        }
    }

    internal fun localLookup(id: Long?, hash: String?): Boolean {
        val user=account.value?.user ?: return false
        val lease=localBinding.acquire(user) ?: return false
        val o=localOptions() ?: return false
        if (!o.achievements || o.offlineBy!=OfflineBy.Joey64 || o.spectator || o.encore) return false
        return try {
            lease.source.select(user,o,id,hash) {
                localBinding.current(lease,account.value?.user) && OfflineGame.sameEvaluation(o, localOptions())
            }
        } catch (_: Exception) { false }
    }

    /** Called once at native game load, after the actual cartridge hash and memory are known. */
    @JvmStatic fun prepareLocalGame(hash: String): Boolean {
        // Started by a frontend: the kept account may still be on its way out of the keystore.
        if (!keptRead.await(KEPT_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) JLog.w(TAG, "kept sign-in not read in time")
        if (!localLookup(null,hash)) return false
        val play=OfflineGame.forLaunch(account.value?.user,localOptions(),RaHardcore.on()) ?: return false
        if (play.badge.hash!=hash) return false
        if (!stageCasual(hash,play.session.definitions,play.session.remaining().toIntArray(),play.generation)) return false
        if (!OfflineGame.activated(play)) {
            cancelLocalPlay()
            return false
        }
        JLog.i(TAG, "${if (unanswered) "no answer" else "no connection"}: ${play.badge.earned} of ${play.badge.total} unlocked, from the kept set")
        // The start summary, once the game screen listens.
        io.launch {
            kotlinx.coroutines.delay(LOCAL_SUMMARY_MS)
            if (OfflineGame.active.value?.play !== play) return@launch
            OfflineGame.display(play)?.let { onEvent(JSONObject().put("event", "gameLoaded").put("game", JSONObject(it.first)).toString()) }
        }
        return true
    }

    /** MainActivity, just before the game loads. */
    fun gameStarting() {
        RaBadgeSaver.gameStarting()
        val o = opts ?: return
        if (!ready) return
        plays.incrementAndGet()
        unanswered = false
        gameBegan = localBinding.source?.mark() ?: 0L
        // The last play's panel never shows on this one.
        OfflineGame.clear()
        refreshConnection()
        // The proxy's own answer, now: a proxy killed since the last look sent nothing. Asked on the io threads and
        // waited for at most PROXY_START_WAIT_MS (this runs on the main thread, and the query can cold-start the proxy's
        // process); no answer by then counts as not running for this game.
        var host = _proxyHost.value
        var answered = false
        if (o.offlineBy == OfflineBy.Proxy) {
            // Held before the query goes out, so its answer (on time or late) never moves the route or the options
            // itself: this start is their only writer, and a late answer leaves them alone for START_HOLD_MS.
            startGaveUpAt = System.currentTimeMillis()
            val asked = io.async { checkProxy("a game is starting") }
            val answer = runBlocking { withTimeoutOrNull(PROXY_START_WAIT_MS) { Result.success(asked.await()) } }
            if (answer == null) {
                startGaveUpAt = System.currentTimeMillis()
                JLog.w(TAG, "RAOfflineProxy didn't answer in $PROXY_START_WAIT_MS ms: taken as not running for this game")
            }
            host = answer?.getOrNull()
            answered = answer != null
        }
        applyRoute(o, host)
        setOptions(o.achievements && !route.blocked, o.encore, o.spectator, o.unofficial)
        // The kept sign-in never got an answer (opened offline, back online since): try it now, so the set loads
        // once it's in (achievements.cpp g_loadAgain) instead of the whole play going without achievements.
        if (o.achievements && !route.blocked) signInAgain("a game is starting")
        offThisGame = o.achievements && route.blocked
        // No connection: the game's kept set first ([prepareLocalGame], asked once its hash is known). One that isn't kept
        // starts as always: its set loads if the connection comes back.
        localStartOnly(o.achievements && o.offlineBy == OfflineBy.Joey64 && offlineNow())
        if (offThisGame) JLog.i(TAG, "game starts without achievements: RAOfflineProxy is picked and isn't running")
        // An answer in time was used above: later changes move the route again (once the route and options are set).
        if (answered) startGaveUpAt = 0L
    }

    /**
     * RAOfflineProxy's host-override broadcast (SET or CLEAR). Any app can send it, so its address isn't used: it only
     * makes Joey64 ask RAOfflineProxy's provider again ([checkProxy]). [done] runs once that is over.
     */
    fun proxyNudge(context: Context, host: String?, done: () -> Unit) {
        JLog.i(TAG, if (host == null) "host override cleared (broadcast): asking RAOfflineProxy" else "host override (broadcast): asking RAOfflineProxy")
        if (!ready) { done(); return } // init asks it anyway
        io.launch {
            try {
                val live = checkProxy("its broadcast")
                // RAOfflineProxy sends SET as it starts, before its provider says it runs (it says so ~10 s later, and the
                // ContentObserver picks that up): not a failure, so not logged as one.
                if (host != null && live == null)
                    JLog.i(TAG, "host override: RAOfflineProxy not running yet, waiting for its status")
                else if (host != null && !RaProxyStatus.sameServer(host, live!!))
                    JLog.w(TAG, "host override not used: RAOfflineProxy runs elsewhere")
            } finally { done() }
        }
    }

    /**
     * Asks RAOfflineProxy's provider whether it runs and where ([RaProxyStatus.query]) and keeps [proxyHost] to that.
     * A change moves the route while no game runs (from the next game otherwise). Returns the proxy's address or null.
     * A binder call: off the main thread (game start waits for it on the io threads with a timeout).
     */
    fun checkProxy(why: String): String? = synchronized(proxyLock) { checkProxyLocked(why) }

    private fun checkProxyLocked(why: String): String? {
        val ctx = appContext ?: return null
        RaProxyStatus.observe(ctx) { io.launch { checkProxy("its status changed") } }
        val live = RaProxyStatus.query(ctx)
        if (live == _proxyHost.value) return live
        _proxyHost.value = live
        JLog.i(TAG, (if (live == null) "RAOfflineProxy not running" else "RAOfflineProxy running at $live") + " ($why)")
        val o = opts
        val startHeld = System.currentTimeMillis() - startGaveUpAt < START_HOLD_MS
        if (ready && o != null && !gameLoaded() && !startHeld) {
            applyRoute(o)
            setOptions(o.achievements && !route.blocked, o.encore, o.spectator, o.unofficial)
        }
        if (live != null) sendLater(5_000)
        return live
    }

    /** Settings › RetroAchievements, while open: RAOfflineProxy's line follows the provider (a killed proxy sends nothing). */
    fun recheckProxy() {
        if (!ready || opts?.offlineBy != OfflineBy.Proxy) return
        io.launch { checkProxy("Settings") }
    }

    /**
     * Why a request mustn't go out, or null. Only requests to an address on this device are checked: a password
     * sign-in never goes there, and anything else goes only while RAOfflineProxy's provider says it runs at that
     * same address (asked again for each request: a killed proxy's port can be taken by another app).
     */
    private fun refuse(url: String, post: String?): String? {
        if (!RaProxyStatus.isLocalUrl(url)) return null
        if (RaProxyStatus.isPasswordLogin(post)) return "a password goes to RetroAchievements only"
        val live = checkProxy("a request")
        if (live == null) return "RAOfflineProxy isn't running"
        if (!RaProxyStatus.sameServer(url, live)) return "RAOfflineProxy runs at another address"
        return null
    }

    /**
     * PPSSPP's rules (its AchievementsHostOverrideReceiver.isAllowedHost, the strictest of the emulators RAOfflineProxy
     * reaches; 2026-11-07): plain http to a loopback address with a port, nothing else in it (no user info, path
     * past "/", query or fragment). RAOfflineProxy sends "http://127.0.0.1:<port>". [::1] is taken as well.
     */
    fun isLocalHost(host: String): Boolean {
        val uri = try { URI(host.trim()) } catch (e: Exception) { return false }
        if (uri.scheme != "http" || uri.isOpaque) return false
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return false
        if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") return false
        if (uri.port !in 0..65535) return false
        val h = uri.host ?: return false
        return h == "127.0.0.1" || h.equals("localhost", ignoreCase = true) || h == "[::1]" || h == "::1"
    }

    /**
     * Rich presence Off: the ping still goes (it keeps the session alive), without the "m=" field
     * that tells the website what you're doing in the game.
     */
    fun withoutRichPresence(post: String): String {
        val fields = post.split('&')
        return if ("r=ping" !in fields) post else fields.filterNot { it.startsWith("m=") }.joinToString("&")
    }

    /** What a refused password sign-in means for the popup, from rcheevos' result code. */
    fun signInResult(result: Int): SignInState = when (result) {
        0 -> SignInState.Idle
        RC_INVALID_CREDENTIALS, RC_EXPIRED_TOKEN -> SignInState.Wrong
        RC_NO_RESPONSE, RC_API_FAILURE_RETRY -> SignInState.Failed("Couldn't reach RetroAchievements. Check the connection and try again.")
        else -> SignInState.Failed("RetroAchievements didn't sign you in. Try again later.")
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun avatarFile(context: Context) = File(File(context.filesDir, "ra"), "avatar.png")

    /** The account picture for the Account block, kept so it shows offline too. */
    private fun fetchAvatar(context: Context, url: String) {
        if (url.isBlank()) return
        io.launch {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", userAgent)
                val bytes = try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
                val f = avatarFile(context)
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, "avatar.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
                _account.value = _account.value?.copy(avatar = f)
            } catch (e: Exception) {
                JLog.w(TAG, "avatar not fetched: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun loginDone(ev: JSONObject) {
        val kind = login
        login = Login.None
        val result = ev.optInt("result", -1)
        val user = ev.optJSONObject("user")
        val ctx = appContext
        if (result == 0 && user != null) {
            val token = user.optString("token")
            user.remove("token") // the listeners don't get it
            if (kind == Login.Cancelled) { JLog.i(TAG, "sign-in cancelled; signing out again"); logout(); return }
            val name = user.optString("user")
            // Reports mask the account's names in logs (release audit 0.2.8: whole logs carried them).
            if (ctx != null) com.joeysretro.joey64.reports.ReportPrefs.addMaskNames(ctx, listOf(name, user.optString("display")))
            if (ctx != null && token.isNotEmpty()) io.launch { SignInStore(ctx).save(SignIn(name, token)) }
            _account.value = Account(name, user.optString("display").ifEmpty { name }, user.optInt("score"), user.optInt("softcore"),
                ctx?.let { avatarFile(it) }?.takeIf { it.exists() })
            ctx?.let { fetchAvatar(it, user.optString("avatar")) }
            _expired.value = false
            unanswered = false
            refreshConnection()
            _signIn.value = SignInState.Idle
            // Hardcore On for a new sign-in (part B mockup 2026-11-16, screen 1).
            if (kind == Login.Password && ctx != null) RaSettings.newSignIn(ctx)
            sendLater(0)
            JLog.i(TAG, "signed in: ${user.optInt("score")} points, ${user.optInt("softcore")} softcore points")
            return
        }
        JLog.e(TAG, "sign-in failed ($result): ${ev.optString("error")}")
        when (kind) {
            Login.Password -> _signIn.value = signInResult(result)
            Login.Token -> if (result == RC_INVALID_CREDENTIALS || result == RC_EXPIRED_TOKEN) {
                // The website no longer takes the kept key: the account goes, and the game says so.
                _expired.value = true
                _account.value = null
                RaComments.clear()
                refreshConnection()
                if (ctx != null) io.launch { webKeyGate.withLock { SignInStore(ctx).clear() } }
            } else keptSetInstead() // offline or the server is down: the account stays
            else -> {}
        }
    }

    /** Debug builds only: shows the signed-in screens with a made-up account, nothing sent anywhere. */
    fun debugFakeAccount(on: Boolean) {
        if (!BuildConfig.DEBUG) return
        _account.value = if (on) Account("JoeyRetro", "JoeyRetro", 4210, 312, null) else null
        debugCache = if (on) RaFake.cache() else null
    }

    /** Debug builds, with the made-up account: made-up cached sets (game id -> summary JSON, list JSON), in memory only. */
    @Volatile var debugCache: Map<Long, Pair<String, String>>? = null
        private set

    // rcheevos' result codes (rc_error.h).
    private const val RC_API_FAILURE_RETRY = -2
    private const val RC_NO_RESPONSE = -32
    private const val RC_INVALID_CREDENTIALS = -34
    private const val RC_EXPIRED_TOKEN = -35
    /** What a game's set waits for. */
    private val SET_CALLS = setOf("r=login2", "r=achievementsets", "r=startsession")

    // --- called from native -----------------------------------------------------------------------

    @JvmStatic
    fun serverCall(url: String, post: String?, handle: Long) {
        http.execute {
            var status = -2 // RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR: rc_client retries (offline queue)
            var body: ByteArray? = null
            try {
                val requestAward = RaUnlockQueue.parseAward(post)
                val pending = requestAward?.let { queue?.pendingFor(it) }
                val refused = try { refuse(url, post) } catch (e: Throwable) { "RAOfflineProxy's status not read" }
                if (refused != null) JLog.w(TAG, "server call not sent ($refused): ${endpoint(url, post)}")
                else try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15_000
                    c.readTimeout = 30_000
                    c.setRequestProperty("User-Agent", userAgent)
                    if (post != null) {
                        c.requestMethod = "POST"
                        c.doOutput = true
                        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                        // Rich presence always goes in a Hardcore play (RetroAchievements' compliance rule B5: it can't
                        // be turned off in Hardcore); the Rich presence switch applies to Casual plays only.
                        val form = if (richPresence || RaHardcore.on()) post else withoutRichPresence(post)
                        c.outputStream.use { it.write(form.toByteArray()) }
                    }
                    try {
                        status = c.responseCode
                        body = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() }
                    } finally {
                        c.disconnect()
                    }
                } catch (e: Throwable) {
                    // Offline or the server didn't answer, or anything else the HTTP stack throws (code audit 3, p4 L2):
                    // rc_client retries. Not logged with the request: it can hold the token.
                    JLog.w(TAG, "server call failed (${e.javaClass.simpleName}): ${endpoint(url, post)}")
                    status = -2; body = null
                }
                requestAward?.let { award ->
                    val q = queue ?: return@let
                    // With RAOfflineProxy picked, it keeps them: Joey64's queue only takes its own (Offline unlocks). One the
                    // proxy never answered is kept here too (code audit 3, M9: Android closed the proxy mid-game, and every
                    // unlock after that was lost); it goes once the proxy, or RetroAchievements itself, answers.
                    if (RaUnlockQueue.settled(status, body)) {
                        if (RaUnlockQueue.earned(body)) remember(award.user, award.hash, award.id, award.hardcore, System.currentTimeMillis() - award.secondsAgo * 1000)
                        else refused(award.user, award.hash, award.id, body)
                        if (pending != null && !q.acknowledge(pending)) sendLater()
                    } else if (RaUnlockQueue.authRefused(status, body)) {
                        // rc_client gives up on it: kept for the next sign-in, which sends the queue (loginDone).
                        JLog.w(TAG, "unlock ${award.id}: sign-in key refused, kept until you sign in again")
                        q.add(award, System.currentTimeMillis())
                    }
                    else if (route.queue || (status == -2 && body == null)) { q.add(award, System.currentTimeMillis()); sendLater() }
                }
            } catch (e: Throwable) {
                JLog.e(TAG, "unlock queue: ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                if (endpoint(url, post) in SET_CALLS) lastUnanswered = OfflineGame.noAnswer(status, body)
                // rc_client waits for this answer (a sign-in, a game's set): it always gets one (code audit 3, p4 L2).
                serverResponse(handle, status, body)
            }
        }
    }

    // --- the offline queue that outlives a game (RaUnlockQueue) ----------------------------------

    @Volatile private var queue: RaUnlockQueue? = null
    private val sender = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ra-unsent").apply { isDaemon = true } }
    private val sendTimer = SendTimer(sender) { sendUnsent() }

    /** The signed-in account's unlocks still waiting to reach RetroAchievements (Sign out asks first while there are any). */
    fun unsentCount(): Int {
        val user = _account.value?.user ?: return 0
        return localBinding.source?.count(user) ?: queue?.count(user) ?: 0
    }

    /** Tries the waiting unlocks in a minute (and again each minute while some wait and no answer comes). */
    private fun sendLater(delayMs: Long = SEND_RETRY_MS) = sendTimer.within(delayMs)

    /**
     * Sends the signed-in account's waiting unlocks, rebuilt with how long ago each was earned. Only
     * while no game is loaded: in a game rc_client still retries its own (they come off the queue
     * when its tries get an answer), and one left over from an earlier game simply waits for the next
     * time no game runs. On the sender thread.
     */
    private fun sendUnsent() {
        val q = queue ?: return
        val user = _account.value?.user ?: return
        if (!ready || BuildConfig.DEBUG && debugCache != null) return
        val waiting = q.all().filter { it.user.equals(user, ignoreCase = true) }
        if (waiting.isEmpty()) return
        if (gameLoaded()) { sendLater(); return }
        // Left over from before RAOfflineProxy was picked: they go through it, so they wait while it isn't running.
        if (route.blocked) { JLog.i(TAG, "offline queue: ${waiting.size} waiting for RAOfflineProxy"); return }
        var left = 0
        var no = 0
        for (u in waiting) {
            val secs = ((System.currentTimeMillis() - u.atMs) / 1000).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            // No live sign-in yet (the kept one got no answer): they wait for it, tried again each minute, rather than
            // stopping here for good as they did (the queue only moved again at the next app start online).
            val req = awardRequest(u.id, u.hash, secs, u.hardcore).takeIf { it.isNotEmpty() }?.let { JSONObject(it) }
            if (req == null) {
                JLog.i(TAG, "offline queue: ${waiting.size} waiting for the sign-in")
                signInAgain("unlocks are waiting")
                sendLater()
                return
            }
            val (status, body) = httpPost(req.optString("url"), req.optString("post"))
            if (RaUnlockQueue.authRefused(status, body)) {
                // The live sign-in's key is refused: trying each minute would only be refused again. They wait for the
                // next sign-in (loginDone sends the queue) or the next time the network comes back.
                JLog.w(TAG, "offline queue: ${waiting.size} waiting, the sign-in key was refused; they go after the next sign-in")
                return
            }
            if (RaUnlockQueue.settled(status, body)) {
                unanswered = false
                val took = RaUnlockQueue.earned(body)
                // Kept as earned first: closed between the two, it's only sent once more.
                if (took) remember(u.user, u.hash, u.id, u.hardcore, u.atMs) else { no++; refused(u.user, u.hash, u.id, body) }
                if (!q.acknowledge(u)) left++ else OfflineGame.delivered(u.user, u.id, refused = !took)
            } else left++
        }
        if (left > 0) sendLater()
        else JLog.i(TAG, if (no == 0) "offline queue: all sent" else "offline queue: ${waiting.size - no} sent, $no refused by RetroAchievements")
    }

    /** RetroAchievements answered that it won't take an unlock: it isn't shown as earned any more. */
    private fun refused(user: String, hash: String, id: Int, body: ByteArray?) {
        val why = try { JSONObject(String(body!!)).optString("Error") } catch (e: Exception) { "" }
        JLog.e(TAG, "unlock $id refused: $why")
        try { localBinding.source?.refused(user, hash, id) } catch (e: Exception) { JLog.w(TAG, "unlock $id still shown as earned: $e") }
    }

    /** An unlock RetroAchievements has: the offline sets know it, so a game started offline doesn't give it again. */
    private fun remember(user: String, hash: String, id: Int, hardcore: Boolean, atMs: Long) {
        try { localBinding.source?.remember(user, hash, id, hardcore, atMs) } catch (e: Exception) { JLog.w(TAG, "unlock $id not kept with the offline sets: $e") }
    }

    /** One POST to RetroAchievements (or the proxy): the status (-2 without an answer) and the body. */
    private fun httpPost(url: String, post: String): Pair<Int, ByteArray?> {
        refuse(url, post)?.let { JLog.w(TAG, "waiting unlock not sent ($it)"); return -2 to null }
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", userAgent)
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(post.toByteArray()) }
            try {
                val status = c.responseCode
                return status to (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() }
            } finally {
                c.disconnect()
            }
        } catch (e: IOException) {
            JLog.w(TAG, "waiting unlock not sent (${e.javaClass.simpleName})")
            return -2 to null
        }
    }

    /** "r=awardachievement" and the like, for logs: the request's kind, never its parameters. */
    private fun endpoint(url: String, post: String?): String =
        (post ?: url.substringAfter('?', "")).split('&').firstOrNull { it.startsWith("r=") } ?: url.substringBefore('?')

    @JvmStatic
    fun onEvent(json: String) {
        // Not logged with the text: JSONException's message quotes the whole input, and a sign-in event carries the token.
        val ev = try { JSONObject(json) } catch (e: Exception) { JLog.e(TAG, "bad event from native (${json.length} characters, ${eventKind(json)})"); return }
        when (ev.optString("event")) {
            "login" -> loginDone(ev)
            "gameLoaded" -> {
                val g = ev.optJSONObject("game")
                if (g != null) JLog.i(TAG, "game: ${g.optString("title")}, ${g.optInt("unlocked")} of ${g.optInt("achievements")} unlocked")
                // Only native's own event has a result: a play from the kept set, or a debug one, isn't the account's answer.
                if (g != null && ev.optInt("result", -1) == 0) keepLoaded(ev.optString("hash"))
                else JLog.i(TAG, "game not identified (${ev.optString("hash")}): ${ev.optString("error")}")
                if (g == null && ev.optInt("result", -1) != 0) keptSetInstead()
            }
            "unlocked" -> ev.optJSONObject("achievement")?.let { JLog.i(TAG, "unlocked: ${it.optString("title")} (${it.optInt("points")} points)") }
            "serverError" -> JLog.e(TAG, "server error in ${ev.optString("api")}: ${ev.optString("error")}")
            "disconnected" -> JLog.w(TAG, "offline: unlocks wait until the server answers")
            "reconnected" -> JLog.i(TAG, "back online: waiting unlocks sent")
        }
        for (l in listeners) try { l.onEvent(ev) } catch (e: Exception) { JLog.e(TAG, "listener failed: $e") }
    }

    /** The "event" name from an event's text, for a log line about one that didn't parse (nothing else of it). */
    internal fun eventKind(json: String): String =
        Regex("^\\{\"event\":\"([A-Za-z]{1,32})\"").find(json)?.groupValues?.get(1) ?: "unknown"

    // --- native ----------------------------------------------------------------------------------
    @JvmStatic external fun validOfflineSet(body: ByteArray, gameId: Int): Boolean
    @JvmStatic private external fun nativeInit()
    @JvmStatic private external fun userAgentClause(): String
    @JvmStatic private external fun serverResponse(handle: Long, status: Int, body: ByteArray?)
    @JvmStatic private external fun loginWithPassword(user: String, password: String)
    @JvmStatic private external fun loginWithToken(user: String, token: String)
    @JvmStatic private external fun logout()
    @JvmStatic private external fun setHost(host: String?)
    @JvmStatic private external fun setOptions(enabled: Boolean, encore: Boolean, spectator: Boolean, unofficial: Boolean)
    /** The loaded game and the user's progress in it, as JSON, or "null". */
    @JvmStatic external fun gameInfo(): String
    /** Every achievement of the loaded game, in RetroArch's sections (Active challenges, Recently unlocked...), as JSON. */
    @JvmStatic external fun achievementList(): String
    @JvmStatic external fun lastHash(): String
    /** The loaded game's leaderboards as JSON ([RaBoard.parseList]); "[]" with none or no game. */
    @JvmStatic external fun leaderboardList(): String
    /** Asks the server for a board's entries; the answer is an "lbEntries" event with [req] ([RaLeaderboards.entries]). */
    @JvmStatic external fun fetchEntries(id: Int, around: Boolean, first: Int, count: Int, req: Int)
    @JvmStatic private external fun awardRequest(id: Int, hash: String, secondsSince: Int, hardcore: Boolean): String
    /** RaHardcore: rc_client's hardcore mode. Turned on with a game loaded, the host restarts the game at its next frame. */
    @JvmStatic external fun setHardcore(on: Boolean)
    /**
     * rc_client_can_pause: 0 when the game may pause now (the pause is counted), else the frames still to run first
     * (Hardcore: 20 frames after the last pause, more for pauses close together, up to 5 s). Always 0 in Casual.
     */
    @JvmStatic external fun pauseWait(): Int

    /** The bundled core's commit (core-version.txt), 7 digits, or "unknown". */
    private fun coreVersion(ctx: Context): String = try {
        coreVersionOf(ctx.assets.open("core-version.txt").bufferedReader().readText())
    } catch (e: Exception) { "unknown" }
    @JvmStatic private external fun gameLoaded(): Boolean
    @JvmStatic private external fun gameWithoutSet(): String
}

/** One send at a time is due; an earlier time takes the place of a later one, never the other way round. */
internal class SendTimer(private val on: java.util.concurrent.ScheduledExecutorService, private val send: () -> Unit) {
    private var due: java.util.concurrent.ScheduledFuture<*>? = null

    @Synchronized fun within(delayMs: Long) {
        val d = due
        if (d != null && d.getDelay(java.util.concurrent.TimeUnit.MILLISECONDS) <= delayMs) return
        d?.cancel(false)
        due = try { on.schedule({ synchronized(this) { due = null }; send() }, delayMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (e: Exception) { null }
    }
}

/**
 * The User-Agent RetroAchievements asks emulators for (hardcore compliance: "Name/version (OS) core/version"):
 * "Joey64/0.2.2 (Android 14) mupen64plus_next_libretro/5418b28 rcheevos/12.1.0".
 */
/**
 * The core's version for the User-Agent, from core-version.txt: a release core (built from the core's rel-<version>
 * branch, tagged v<version>) is "v<version>"; any other build its commit, 7 characters (RetroAchievements' compliance
 * page asks for the core's version, 2026-12-01 re-check).
 */
internal fun coreVersionOf(text: String): String {
    val lines = text.lines()
    val branch = lines.firstOrNull { it.startsWith("branch:") }?.substringAfter(':')?.trim().orEmpty()
    Regex("rel-([0-9][0-9A-Za-z.-]*)").matchEntire(branch)?.let { return "v" + it.groupValues[1] }
    return lines.firstOrNull { it.startsWith("commit:") }?.substringAfter(':')?.trim()?.substringBefore(' ')?.take(7)
        ?.takeIf { it.isNotEmpty() } ?: "unknown"
}

internal fun agentFor(app: String, android: String, core: String, clause: String): String =
    "Joey64/$app (Android $android) mupen64plus_next_libretro/$core $clause".trim()
