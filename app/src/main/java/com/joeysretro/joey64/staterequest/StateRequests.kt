package com.joeysretro.joey64.staterequest

import android.content.Context
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.DataFeed
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Asking players for a state of games we need data for (2026-11-12, joey64-notes queue.md "Ask players for a
 * state of games we need data for"): a wanted list in joey64-data names the games and what we need; when a listed game
 * is quit and both checks pass, the app asks once (Yes / No / Don't ask again for this game / Don't ask again ever).
 * Yes sends a state from a few minutes before the quit and the game's save ([StateUpload]). The popup waits on a
 * design: nothing here draws anything, [check] only says whether there is something to ask.
 *
 * The two checks: (1) at least [MIN_PLAY_SECONDS] of counted play (the host counts only the game running: paused, our
 * menus and background time don't count); (2) a state taken while the game drew a 3D scene, not a title screen, menu
 * or logo. Problem games skip (2). Both come from the host's ring of recent states, `files/states/ring/<md5>/meta.json`,
 * written when a session ends (agreed with the host side 2026-11-12).
 */
object StateRequests {
    private const val TAG = "Joey64StateReq"
    /** Three minutes of counted play (2026-11-29: five minutes let 2 of 470 reported plays
     * through, median play 75 s; 2026-11-12 had five). */
    const val MIN_PLAY_SECONDS = 3 * 60L
    /** A gameplay state taken after this much counted play, past most start menus (it was [MIN_PLAY_SECONDS]). */
    const val MIN_STATE_PLAY_SECONDS = 2 * 60L
    /** A state at least this long before the quit: not the pause menu moment (queue.md; 2 minutes until 2026-11-29). */
    const val BEFORE_QUIT_MS = 60_000L

    enum class Kind {
        /** A gameplay state (the widescreen finder): needs the 3D check. */
        Gameplay,
        /** A state near a problem: any recent state will do. */
        Problem;

        companion object {
            fun parse(s: String) = when (s.trim().lowercase()) { "gameplay" -> Gameplay; "problem" -> Problem; else -> null }
        }
    }

    /** One game on the wanted list: its ROM [md5], [title], what [kind] of state we need, and [need], the line players see. */
    data class Wanted(val md5: String, val kind: Kind, val need: String, val title: String = "", val why: String = "")

    /**
     * One state in the ring: [path] (absolute, files/states/ring/<md5>/<n>.raw: the core's raw M64+SAVE data), taken at
     * [takenAt] (epoch ms) after [playAt] seconds of counted play, [drew3d] when a 3D scene was on screen.
     */
    data class RingEntry(val path: String, val takenAt: Long, val drew3d: Boolean, val playAt: Long = MIN_PLAY_SECONDS)

    /** A session's ring: its counted play and when it ended (epoch ms), then its states. */
    data class Ring(val playSeconds: Long, val quitAt: Long, val entries: List<RingEntry>)

    /** What to ask about: the game, the state to send and why it's wanted. */
    data class Ask(val wanted: Wanted, val state: RingEntry, val source: Ring? = null)

    /** The popup's answers (queue.md). No asks again after another session that passes. */
    enum class Answer { Yes, No, NotThisGame, Never }

    private val MD5 = Regex("[0-9a-f]{32}")

    /**
     * joey64-data's `wanted/wanted.json` (the host side's format, 2026-11-12): {"version":1,"games":[{md5 (the ROM's,
     * .z64 byte order, lower case), title, kind "gameplay"|"problem", need (the line players see), why, enough}]}.
     * A game that isn't one is skipped; a list that isn't one is empty.
     */
    fun parseWanted(text: String): Map<String, Wanted> {
        val m = LinkedHashMap<String, Wanted>()
        if (text.isBlank()) return m
        val games = try { JSONObject(text).optJSONArray("games") } catch (e: org.json.JSONException) { null } ?: return m
        for (i in 0 until games.length()) {
            val g = games.optJSONObject(i) ?: continue
            val md5 = g.optString("md5").trim().lowercase()
            val kind = Kind.parse(g.optString("kind")) ?: continue
            if (MD5.matches(md5)) m[md5] = Wanted(md5, kind, g.optString("need").trim(), g.optString("title").trim(), g.optString("why").trim())
        }
        return m
    }

    /** The ring's meta.json; null when it isn't one. */
    fun parseRing(json: String): Ring? = try {
        val o = JSONObject(json)
        val a = o.optJSONArray("entries")
        val entries = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val e = a.optJSONObject(i) ?: return@mapNotNull null
            val path = e.optString("path")
            if (path.isEmpty() || path.contains("..")) null
            else RingEntry(path, e.optLong("takenAt"), e.optBoolean("drew3d"), e.optLong("playAt", 0L))
        }
        Ring(o.optLong("playSeconds"), o.optLong("quitAt"), entries)
    } catch (e: org.json.JSONException) { null }

    /**
     * The state to send for [kind] from [ring]: the newest taken at least [BEFORE_QUIT_MS] before the quit, and for a
     * gameplay state one with a 3D scene taken after [MIN_STATE_PLAY_SECONDS] of play (the 3D check alone passes a title drawn
     * in 3D: Batman's did, host side 2026-11-12). A problem state may be any of them, newest first. Null: none passes.
     */
    fun pick(ring: Ring, kind: Kind): RingEntry? {
        if (ring.quitAt <= 0) return null  // no quitAt: the session didn't end cleanly (meta.json is written at the end)
        val early = ring.entries.filter { it.takenAt <= ring.quitAt - BEFORE_QUIT_MS }.sortedByDescending { it.takenAt }
        return when (kind) {
            Kind.Gameplay -> early.firstOrNull {
                // Missing legacy timing is not evidence of sustained play.
                it.drew3d && it.takenAt > 0 && it.playAt in MIN_STATE_PLAY_SECONDS..ring.playSeconds
            }
            Kind.Problem -> early.firstOrNull() ?: ring.entries.maxByOrNull { it.takenAt }
        }
    }

    /**
     * The don't-ask answers kept on the device: Don't ask again ever, the games not to ask about, and the games done
     * (sent from here, or the server said it has enough or doesn't want it).
     */
    data class Prefs(val never: Boolean, val skipped: Set<String>, val sent: Set<String>)

    /**
     * Whether to ask about [md5] after a session: it's wanted, no don't-ask answer covers it, this install hasn't sent
     * one for it, the session had [MIN_PLAY_SECONDS] of play, and a state passes [pick].
     */
    fun decide(md5: String, wanted: Map<String, Wanted>, prefs: Prefs, ring: Ring?): Ask? {
        val w = wanted[md5.lowercase()] ?: return null
        if (prefs.never || w.md5 in prefs.skipped || w.md5 in prefs.sent) return null
        if (ring == null || ring.playSeconds < MIN_PLAY_SECONDS) return null
        val state = pick(ring, w.kind) ?: return null
        return Ask(w, state, ring)
    }

    // ---- On the device ----

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("state_requests", Context.MODE_PRIVATE)

    fun prefsOf(ctx: Context, wanted: Map<String, Wanted>): Prefs {
        val p = prefs(ctx)
        val done = p.getStringSet("sent", emptySet()).orEmpty() + p.getStringSet("queued", emptySet()).orEmpty() +
            enoughFor(p.getStringSet("enough", emptySet()).orEmpty(), wanted)
        return Prefs(p.getBoolean("never", false), p.getStringSet("skipped", emptySet()).orEmpty(), done)
    }

    /**
     * What the wanted list says about a game, so a server's "have enough" holds only while the list says the same: a
     * changed entry (a new need, kind or why) asks again (code audit 4, C-M2).
     */
    fun entryOf(w: Wanted) = "${w.kind}|${w.need}|${w.why}"

    /** The md5s in [enough] ("md5|entry", from [enough]) whose wanted entry is still the same. */
    fun enoughFor(enough: Set<String>, wanted: Map<String, Wanted>): Set<String> =
        enough.mapNotNull { e -> val md5 = e.substringBefore('|'); wanted[md5]?.takeIf { e == "$md5|${entryOf(it)}" }?.md5 }.toSet()

    /**
     * Whether [md5]'s ring folder holds an ended play (its meta.json has a quitAt), read now. A crashed play's ring has
     * none and stays: [sweep] or that game's next start (the host clears it) removes it.
     */
    internal fun sameEndedPlay(source: Ring?, current: Ring?): Boolean =
        source != null && source.quitAt > 0 && source == current

    // A later play reuses the numbered .raw files. A matching path alone is insufficient.
    internal fun currentRequest(ask: Ask, current: Ring?): Boolean =
        sameEndedPlay(ask.source, current) && current != null && ask.state in current.entries

    /** [md5]'s ring from the session just ended, if the host wrote one. */
    fun ringOf(ctx: Context, md5: String): Ring? {
        val f = File(ringDir(ctx, md5), "meta.json")
        return try { if (f.exists()) parseRing(f.readText()) else null } catch (e: IOException) { null }
    }

    /** The host's ring for [md5] (its stateRingDir). */
    /** Waits for the ring's meta.json to be renamed into place with a quitAt, up to [maxMs]; the ring then, else null. */
    private fun awaitQuit(ctx: Context, md5: String, maxMs: Long = 5000): Ring? {
        val dir = ringDir(ctx, md5)
        val renamed = java.util.concurrent.LinkedBlockingQueue<Unit>()
        @Suppress("DEPRECATION")
        val watch = object : android.os.FileObserver(dir.path, MOVED_TO or CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) { if (path == "meta.json") renamed.offer(Unit) }
        }
        watch.startWatching()
        try {
            val end = android.os.SystemClock.elapsedRealtime() + maxMs
            while (true) {
                // Read after watching starts, so a rename between the first read and the watch isn't missed.
                ringOf(ctx, md5)?.takeIf { it.quitAt > 0 }?.let { return it }
                val left = end - android.os.SystemClock.elapsedRealtime()
                if (left <= 0 || renamed.poll(left, java.util.concurrent.TimeUnit.MILLISECONDS) == null) return null
            }
        } finally { watch.stopWatching() }
    }

    fun ringDir(ctx: Context, md5: String) = File(File(File(ctx.filesDir, "states"), "ring"), md5.lowercase())

    /**
     * The server has enough of [md5] (410) or doesn't want it (404 "not wanted"): not asked about again while the kept
     * wanted list has the same entry for it. A changed entry, or the game leaving the list and coming back, asks again
     * (code audit 4, C-M2: this used to be for good).
     */
    fun enough(ctx: Context, md5: String) {
        val m = md5.lowercase()
        val w = keptWanted(ctx)[m]
        val p = prefs(ctx)
        val kept = p.getStringSet("enough", emptySet()).orEmpty().filterNot { it.substringBefore('|') == m }.toSet()
        p.edit().putStringSet("enough", if (w != null) kept + "$m|${entryOf(w)}" else kept)
            .putStringSet("queued", p.getStringSet("queued", emptySet()).orEmpty() - m).apply()
    }

    /** The server took [md5]'s state (2xx): not asked about again from this install. */
    fun accepted(ctx: Context, md5: String) {
        val m = md5.lowercase()
        val p = prefs(ctx)
        p.edit().putStringSet("sent", p.getStringSet("sent", emptySet()).orEmpty() + m)
            .putStringSet("queued", p.getStringSet("queued", emptySet()).orEmpty() - m).apply()
    }

    /** [md5]'s upload was dropped without the server taking it (400, 413, too many tries, the outbox cap): it may be asked again. */
    fun dropped(ctx: Context, md5: String) {
        val p = prefs(ctx)
        p.edit().putStringSet("queued", p.getStringSet("queued", emptySet()).orEmpty() - md5.lowercase()).apply()
    }

    /** The wanted list as kept on the device, with no network read. */
    private fun keptWanted(ctx: Context): Map<String, Wanted> {
        val f = File(dir(ctx), WANTED_FILE)
        return try { if (f.exists()) parseWanted(f.readText()) else emptyMap() } catch (e: IOException) { emptyMap() }
    }

    /**
     * Deletes the host's rings that no ask will use: games off the kept list or covered by an answer, so ~84 MB doesn't
     * stay for each wanted game played (code audit 4, C-M1). The game just played keeps its ring until it's answered.
     */
    fun sweep(ctx: Context) {
        val root = File(File(ctx.filesDir, "states"), "ring")
        for (d in root.listFiles { f -> f.isDirectory }.orEmpty()) {
            if (!ringFor(ctx, d.name) && d.deleteRecursively()) JLog.i(TAG, "state ring for ${d.name} deleted (nothing to ask)")
        }
    }

    /** After a session of [md5]: something to ask about, or null. Reads the network for the wanted list (call off the main thread). */
    fun check(ctx: Context, md5: String): Ask? {
        val wanted = wanted(ctx)
        if (md5.lowercase() !in wanted) return null
        // The launcher comes back before the game screen has ended its session: meta.json gets its quitAt about 70 ms
        // after (Thor 2026-11-12, the first end-to-end run asked nothing). The host renames meta.json into place when
        // the session ends, so this waits for that rename (a FileObserver, no polling), 5 s at most: a game that
        // crashed never writes one, and then nothing is asked.
        // A ring with no meta.json yet (no state taken: under a minute of play) waits too: deleting its folder below
        // while the host was still ending made its last meta.json write fail (player report 210, 2026-11-30).
        var ring = ringOf(ctx, md5)
        if (ring?.let { it.quitAt <= 0 } ?: ringDir(ctx, md5).isDirectory) ring = awaitQuit(ctx, md5) ?: ring
        val ask = decide(md5, wanted, prefsOf(ctx, wanted), ring)
        JLog.i(TAG, "state request for $md5: ${if (ask == null) "nothing to ask" else "ask (${ask.wanted.kind}, ${ask.state.path})"}")
        // Nothing to ask: its ring is no use (code audit 4, C-M1). Only a ring whose session has ended (meta.json with a
        // quitAt) goes: the same game started again at once has the same folder, and its start removes meta.json; this
        // check, 5 s late, deleted that new play's folder and every state it took failed (report 783, RP5, 2026-12-02:
        // Ocarina of Time quit and started again 4 s later, "state ring: meta.json not written" through the new play).
        if (ask == null) {
            if (sameEndedPlay(ring, ringOf(ctx, md5))) ringDir(ctx, md5).deleteRecursively()
            else JLog.i(TAG, "state ring for $md5 kept: no ended play in it (a new play may be using it)")
        }
        return ask
    }

    /**
     * The popup's [answer] to [ask]. Yes queues the state and save ([StateUpload]) and marks the game sent, so it isn't
     * asked about again from this install; NotThisGame and Never are kept; No only closes.
     */
    fun answer(ctx: Context, ask: Ask, answer: Answer, saveName: String?): Boolean {
        var queued = false
        val p = prefs(ctx)
        fun add(key: String) = p.edit().putStringSet(key, p.getStringSet(key, emptySet()).orEmpty() + ask.wanted.md5).apply()
        when (answer) {
            // Not "sent" until the server takes it (StateUpload marks it), so a drop can ask again (code audit 4, C-M2).
            Answer.Yes -> {
                queued = StateUpload.queue(ctx, ask, saveName)
                if (queued) add("queued")
            }
            Answer.No -> Unit
            Answer.NotThisGame -> add("skipped")
            Answer.Never -> p.edit().putBoolean("never", true).apply()
        }
        JLog.i(TAG, "state request for ${ask.wanted.md5}: $answer")
        // Answered: the ring is no use any more; a Yes has its state in the outbox (code audit 4, C-M1).
        if ((answer != Answer.Yes || queued) && currentRequest(ask, ringOf(ctx, ask.wanted.md5)) &&
            ringDir(ctx, ask.wanted.md5).deleteRecursively()) JLog.i(TAG, "state ring for ${ask.wanted.md5} deleted")
        return queued
    }

    /** Settings › About › Ask for save states (approved mockup 2026-11-12, screen 4): Off is Don't ask again's answer. */
    fun asking(ctx: Context) = !prefs(ctx).getBoolean("never", false)
    fun setAsking(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("never", !on).apply() }

    // ---- The wanted list, read from joey64-data like our covers ----

    /**
     * Whether a start of [md5] should keep the host's ring of recent states: it's on the kept wanted list (no network
     * read: this runs as the game starts) and no don't-ask answer covers it, so a game nobody will be asked about
     * doesn't pay for the ring.
     */
    fun ringFor(ctx: Context, md5: String): Boolean {
        val f = File(dir(ctx), WANTED_FILE)
        val wanted = try { if (f.exists()) parseWanted(f.readText()) else return false } catch (e: IOException) { return false }
        val w = wanted[md5.lowercase()] ?: return false
        val p = prefsOf(ctx, wanted)
        return !p.never && w.md5 !in p.skipped && w.md5 !in p.sent
    }

    /** The host's switch for the ring (MainActivity.EXTRA_STATE_RING on the host side's branch). */
    const val EXTRA_STATE_RING = "com.joeysretro.joey64.STATE_RING"

    /** The wanted list, looked at again when the kept one is 15 minutes old ([DataFeed]); the kept one when the network is down, empty when there's none yet. */
    fun wanted(ctx: Context): Map<String, Wanted> {
        val f = File(dir(ctx), WANTED_FILE)
        if (DataFeed.due(f)) {
            try {
                val got = DataFeed.get(base(ctx) + WANTED, f, MAX_REPLY, WANTED_FILE)
                if (got !is DataFeed.Got.New) return try { parseWanted(f.readText()) } catch (e: IOException) { emptyMap() }
                val text = String(got.bytes, Charsets.UTF_8)
                f.parentFile?.mkdirs()
                val part = File(f.parentFile, f.name + ".part")
                part.writeText(text)
                if (!part.renameTo(f)) { part.delete(); throw IOException("can't keep ${f.name}") }
                DataFeed.keep(f, got)
                val now = try { parseWanted(text) } catch (e: Exception) { null }
                if (now != null) {
                    val p = prefs(ctx)
                    val enough = p.getStringSet("enough", emptySet()).orEmpty()
                    val still = enough.filter { it.substringBefore('|') in now }.toSet()
                    if (still.size != enough.size) p.edit().putStringSet("enough", still).apply()
                }
            } catch (e: DataFeed.NotPublished) {
                // No list published yet: nothing is wanted. Kept as empty so it isn't asked for every session.
                f.parentFile?.mkdirs(); f.writeText(""); DataFeed.forget(f)
            } catch (e: IOException) {
                JLog.w(TAG, "wanted list not read ($e), ${if (f.exists()) "using the kept one" else "none yet"}")
            }
        }
        return try { if (f.exists()) parseWanted(f.readText()) else emptyMap() } catch (e: IOException) { emptyMap() }
    }

    internal fun dir(ctx: Context) = File(ctx.filesDir, "staterequests")

    /** joey64-data's release branch; debug builds read a stand-in from files/dev_wanted_base (a feed on the PC). */
    private fun base(ctx: Context): String {
        if (BuildConfig.DEBUG) {
            val dev = try { File(ctx.filesDir, "dev_wanted_base").readText().trim() } catch (e: IOException) { "" }
            if (dev.isNotEmpty()) return dev.trimEnd('/') + "/"
        }
        return BASE
    }

    const val BASE = "https://raw.githubusercontent.com/JoeysRetroHandhelds/joey64-data/release/"
    private const val WANTED = "wanted/wanted.json"
    private const val WANTED_FILE = "wanted.json"
    private const val MAX_REPLY = 2 * Capped.MB
}
