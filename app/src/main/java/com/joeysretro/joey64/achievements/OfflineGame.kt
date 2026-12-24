package com.joeysretro.joey64.achievements

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** A game started without a connection, from its kept set. Needs a verified local profile, the game's own definitions
 * and Joey64's own route for offline unlocks ([RaBridge] decides when). */
internal object OfflineGame {
    // A first password sign-in stores Hardcore on even while that setting is unavailable.
    // Mirror RaHardcore.wanted for this lookup only, without changing the preference.
    fun localOptions(saved: RaOptions, available: Boolean?, active: Boolean): RaOptions? = when {
        active -> null
        !saved.hardcore -> saved
        available == false -> saved.copy(hardcore = false)
        else -> null
    }

    // Changing how an unlock is announced must not cancel evaluation or discard a ready game.
    // Keep all other options (including future ones) significant by default.
    fun sameEvaluation(a: RaOptions, b: RaOptions?): Boolean = b != null && (a == b || a.copy(
        popUnlocks = b.popUnlocks, popProgress = b.popProgress, popChallenges = b.popChallenges,
        popLeaderboards = b.popLeaderboards, popSummary = b.popSummary, popWarning = b.popWarning,
        popPlace = b.popPlace, badgePlace = b.badgePlace, popSeconds = b.popSeconds,
        screenshotOnUnlock = b.screenshotOnUnlock, unlockSound = b.unlockSound, soundVolume = b.soundVolume
    ) == b)

    /** Whether a game starts from its kept set: no network, or one Android couldn't reach the internet through and
     * RetroAchievements hasn't answered on either (some networks never pass Android's check and still work). */
    fun disconnected(internet: Boolean, checked: Boolean, signedIn: Boolean) = !internet || (!checked && !signedIn)

    /** Whether RetroAchievements gave no answer it could be asked about: none at all, a server error, too many requests,
     * or a page in place of its own answer (Cloudflare's, or a Wi-Fi sign-in page). A refusal is an answer. */
    fun noAnswer(status: Int, body: ByteArray?): Boolean = status < 0 || status == 429 || status >= 500 ||
        body?.firstOrNull { !it.toInt().toChar().isWhitespace() } != '{'.code.toByte()

    data class Badge(val user: String, val libraryId: Long, val gameId: Int, val hash: String,
                     val earned: Int, val total: Int, val pending: Int)
    data class Prepared(val generation: Int, val badge: Badge, val session: OfflineCasualSession, val options: RaOptions)
    private val ids = AtomicInteger()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "Casual progress") }
    private val _badge = MutableStateFlow<Badge?>(null)
    val badge: StateFlow<Badge?> = _badge
    @Volatile private var prepared: Prepared? = null
    // A launcher preview is not a running game. Keep the activated session separate even
    // if the launcher looks up a second copy while the first is paused.
    data class Active(val play: Prepared, val badge: Badge) {
        fun forProfile(user: String?) = takeIf { badge.user.equals(user, true) }
    }
    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active
    private val playing get() = _active.value?.play

    @Synchronized fun activated(play: Prepared): Boolean {
        if (prepared!==play) return false
        _active.value = Active(play, play.badge)
        return true
    }

    /** A disconnected source is supplied by the host. No service credentials here.
     * Call from a background lookup or the emulator load thread, never the main thread. */
    class Catalog(context: android.content.Context) {
        private val app=context.applicationContext
        private val sets=OfflineSets(java.io.File(app.noBackupFilesDir,"ra/sets"),RaBridge::validOfflineSet)
        private val history=OfflineProgressStore(java.io.File(app.noBackupFilesDir,"ra/progress"))
        private val queue=RaUnlockQueue.of(app)

        fun count(user:String) = queue.count(user)
        fun forget(user: String) = history.clear(user)

        /** An unlock RetroAchievements has. Only for a player whose progress is known already: one unlock says nothing about the rest. */
        fun remember(user: String, hash: String, id: Int, hardcore: Boolean, atMs: Long): Boolean {
            val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(app)
            val game = db.offlineIdentity(null, hash)?.third ?: return false
            history.note(user, game, id, hardcore)
            db.changeSets(game) { g, l -> RaCache.taken(g, l, id, hardcore, atMs) }
            if (history.read(user, game) == null) return false
            return history.merge(user, game, setOf(id), hardcore = if (hardcore) setOf(id) else emptySet())
        }

        /** An unlock RetroAchievements refused: the kept lists show what the account had before it, and the next look at the game asks again. */
        fun refused(user: String, hash: String, id: Int) {
            val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(app)
            val game = db.offlineIdentity(null, hash)?.third ?: return
            val known = history.read(user, game)
            val was = if (known == null || id !in known.earned) 0 else if (id in known.hardcore) 3 else 1
            db.changeSets(game) { g, l -> RaCache.put(g, l, id, was) }
            history.askAgain(user, game)
        }

        fun gameOf(id: Long): Int? = com.joeysretro.joey64.launcher.data.LibraryDb.get(app).offlineIdentity(id, null)?.third
        fun answeredAt(user: String, game: Int): Long = history.answeredAt(user, game)
        fun mark(): Long = history.mark()

        /** rc_client loaded [game] and has the account's own list: it takes the record's place, and goes into the game's other copies. */
        fun loaded(user: String, game: Int, earned: Set<Int>, hardcore: Set<Int>, began: Long, current: () -> Boolean): Boolean {
            if (!history.replace(user, game, earned, hardcore, began, current)) return false
            val (late, lateHard) = history.since(user, game, began)
            val waiting = queue.all().filter { it.user.equals(user, true) }
            com.joeysretro.joey64.launcher.data.LibraryDb.get(app).changeSets(game) { g, l ->
                RaCache.answered(g, l, earned + late + waiting.map { it.id }, hardcore + lateHard + waiting.filter { it.hardcore }.map { it.id })
            }
            return true
        }

        fun preview(user: String, options: RaOptions, id: Long, current: () -> Boolean): Boolean {
            val target=com.joeysretro.joey64.launcher.data.LibraryDb.get(app).offlineIdentity(id,null) ?: return false
            return previewConnected(sets,history,queue,user,target.second,id,target.third,options,current)
        }

        fun select(user: String, options: RaOptions, id: Long?, hash: String?, current: () -> Boolean): Boolean {
            val target=com.joeysretro.joey64.launcher.data.LibraryDb.get(app).offlineIdentity(id,hash) ?: return false
            return prepare(sets,history,queue,user,target.second,target.first,target.third,options,true,current)
        }
    }

    @Synchronized fun gameEnded() {
        val play = playing ?: return
        _active.value = null
        if (prepared === play) {
            prepared = null
            _badge.value = null
        }
    }

    @Synchronized fun clear() {
        _active.value = null
        prepared = null
        _badge.value = null
    }

    /** Runs off the main thread, before publishing readiness. */
    /** Readiness while connected never replaces the normal list or prepares native evaluation. */
    @Synchronized fun previewConnected(sets: OfflineSets, history: OfflineProgressStore, queue: RaUnlockQueue,
                                       user: String, hash: String, libraryId: Long, gameId: Int,
                                       options: RaOptions, current: () -> Boolean): Boolean {
        if (!current() || playing != null || prepared != null) return false
        // Set once, at the end: null while it's worked out took the badge off an open page and put it back.
        var ready: Badge? = null
        try {
            if (libraryId<=0 || !options.achievements || options.hardcore || options.spectator || options.encore ||
                options.offlineBy!=OfflineBy.Joey64) return false
            ready=OfflineCasualSession.readiness(sets,queue,user,hash,gameId,history.read(user,gameId),libraryId)
                ?.takeIf { current() }
            return ready!=null
        } finally { _badge.value=ready }
    }

    @Synchronized fun prepare(sets: OfflineSets, history: OfflineProgressStore, queue: RaUnlockQueue,
                              user: String, hash: String, libraryId: Long, gameId: Int,
                              options: RaOptions, disconnected: Boolean, current: () -> Boolean = { true }): Boolean {
        if (!current()) return false
        prepared = null
        var ready: Badge? = null
        try {
            if (options.spectator || options.encore || libraryId<=0) return false
            val progress = history.read(user,gameId) ?: return false
            val session = OfflineCasualSession.start(sets,queue,user,hash,gameId,progress,
                options.achievements,options.hardcore,options.offlineBy,disconnected) ?: return false
            val badge = session.badge(user,libraryId,gameId)
            if (!current()) return false
            prepared = Prepared(ids.incrementAndGet(),badge,session,options)
            ready = badge
            return true
        } finally { _badge.value = ready }
    }

    fun forLaunch(user: String?, current: RaOptions?, hardcore: Boolean): Prepared? {
        val candidate = prepared ?: return null
        if (hardcore || !candidate.badge.user.equals(user,true) || !sameEvaluation(candidate.options, current)) return null
        return candidate
    }

    /** Build the same display shape as a scan, including local records. Never write to the shared library cache. */
    fun display(b: Badge): Pair<String,String>? {
        val play=prepared ?: return null
        if (play.badge.libraryId!=b.libraryId || play.badge.user!=b.user || play.badge.hash!=b.hash) return null
        return display(play, b)
    }

    fun pauseDisplay(snapshot: Active, user: String?): Pair<String,String>? {
        if (snapshot !== active.value || snapshot.forProfile(user) == null) return null
        return display(snapshot.play, snapshot.badge)?.takeIf { active.value === snapshot }
    }

    fun display(play: Prepared): Pair<String,String>? = try { display(play, play.badge) } catch (_: org.json.JSONException) { null }

    private fun display(play: Prepared, b: Badge): Pair<String,String>? {
        val root=org.json.JSONObject(String(play.session.definitions,Charsets.UTF_8))
        val groups=root.getJSONArray("Sets")
        for (i in groups.length()-1 downTo 0)
            if (groups.getJSONObject(i).optString("Type")!="core") groups.remove(i)
        val (game,list)=RaLibraryFetch.build(b.hash,root,play.session.earnedIds(),play.session.knownHardcore) ?: return null
        val times=play.session.earnedAt()
        if (times.isEmpty()) return game.toString() to list
        val rows=org.json.JSONArray(list)
        for (i in 0 until rows.length()) rows.getJSONObject(i).let { a ->
            val at=times[a.optInt("id")]
            if (at!=null && a.optInt("unlocked")!=0 && a.optLong("unlockTime")==0L) a.put("unlockTime",at/1000)
        }
        return game.toString() to rows.toString()
    }

    /** JNI calls this on a frame. File I/O and notifications stay on the serial worker. */
    @Synchronized fun earned(generation: Int, id: Int, user: String?, saved: (Prepared, Int, Long) -> Unit = { _, _, _ -> }) {
        val play=playing ?: return
        if (play.generation!=generation || !play.badge.user.equals(user,true)) return
        val at=System.currentTimeMillis()
        worker.execute {
            if (!play.session.record(id,at)) return@execute
            synchronized(this) {
                val current = _active.value ?: return@synchronized
                if (current.play !== play) return@synchronized
                val b = current.badge
                val updated = b.copy(earned = b.earned + 1, pending = b.pending + 1)
                _active.value = Active(play, updated)
                if (prepared === play) _badge.value = updated
            }
            saved(play, id, at)
        }
    }

    /** [user]'s waiting unlock [id] was sent, or [refused] (the pause menu's "waiting" line and rows). */
    @Synchronized fun delivered(user: String, id: Int, refused: Boolean = false) {
        val now = _active.value?.forProfile(user) ?: return
        if (!now.play.session.has(id)) return // another game's
        val back = refused && now.play.session.refused(id)
        val updated = now.badge.copy(pending = (now.badge.pending - 1).coerceAtLeast(0), earned = now.badge.earned - if (back) 1 else 0)
        _active.value = Active(now.play, updated)
        if (prepared === now.play) _badge.value = updated
    }
}
