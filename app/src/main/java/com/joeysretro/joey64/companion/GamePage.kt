package com.joeysretro.joey64.companion

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * The page from the running game on another screen (Settings ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Âº Video ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Âº Screens): a map, items or goals, drawn with the
 * pictures of the player's own cartridge from a few numbers the host reads between frames (companion.h). Made only when a
 * screen has a use for it. A game has one when its cartridge is exactly the one a profile in assets/companion was made for.
 * Main thread, but for reading the cartridge and its pictures.
 */
internal class GamePage(context: Context, private val rom: String, private val host: Host = Native,
                        private val loadingState: () -> Boolean = { false },
                        private val hints: () -> Boolean = { false },
                        private val changed: () -> Unit) {
    /** The host's side ([com.joeysretro.joey64.NativeBridge]). */
    interface Host {
        fun plan(token: Int, rows: IntArray?): Boolean
        fun visible(token: Int, on: Boolean)
        fun values(token: Int): IntArray?
        fun textures(token: Int, epoch: Int): ByteArray?
        fun retry(token: Int, epoch: Int)
        /** The app holds the game still (its menu, a pop-up): nothing is read then. */
        fun paused(): Boolean
        /** Changes when the game goes to another moment: a state, a reset. */
        fun jumps(): Int
    }
    object Native : Host {
        override fun plan(token: Int, rows: IntArray?) = com.joeysretro.joey64.NativeBridge.pagePlan(token, rows)
        override fun visible(token: Int, on: Boolean) = com.joeysretro.joey64.NativeBridge.pageVisible(token, on)
        override fun values(token: Int) = com.joeysretro.joey64.NativeBridge.pageValues(token)
        override fun textures(token: Int, epoch: Int) = com.joeysretro.joey64.NativeBridge.pageTextures(token, epoch)
        override fun retry(token: Int, epoch: Int) = com.joeysretro.joey64.NativeBridge.pageRetry(token, epoch)
        override fun paused() = com.joeysretro.joey64.NativeBridge.pagePaused()
        override fun jumps() = com.joeysretro.joey64.NativeBridge.pageJumps()
    }

    private val assets = context.applicationContext.assets
    private val app = context.applicationContext
    private val token = tokens.incrementAndGet()
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var closed = false

    /** This game has a page and it can be shown. [changed] is called when that turns. */
    var ready = false
        private set

    private var names = emptyList<String>()
    private var profile: JSONObject? = null
    private var scorePlans: ScorePlans? = null
    private var raceGrid: SpeedwayPlans? = null
    private var matchPlans: MatchPlans? = null
    private var survey: HallSurvey? = null
    /** Pictures that come with each scene, read from the game's memory; else all are from the cartridge. */
    private var perScene = false
    private var resident: ResidentTitle? = null
    private var part: ByteArray? = null
    private var artwork: PageArtwork? = null
    /** The cartridge's own pictures, the background and the title among them: there before the game gives a first reading. */
    private var still = emptyMap<String, Bitmap>()
    private var epoch: Int? = null
    private var tries = 0
    private val hold = PageHold()
    private var levels: LevelPictures? = null
    private val background = LevelSwitch<Map<String, Bitmap>>()
    private var detached: PagePanel.Scene? = null
    private var decoding = false
    private var panel: PagePanel? = null

    init { Thread({ prepare() }, "joey64-page").start() }

    private fun prepare() {
        yieldToGame()
        val began = android.os.SystemClock.elapsedRealtime()
        try {
            val code = RomImage.code(rom) ?: return
            val catalog = try { assets.open("companion/$code.json").bufferedReader().use { JSONObject(it.readText()) } } catch (_: FileNotFoundException) { return }
            val sceneCatalog = catalog.has("chunks")
            val piece = catalog.optJSONObject("cartridge")
            val base = if (sceneCatalog) piece?.getInt("base") ?: 0 else 0
            val size = if (sceneCatalog) piece?.getInt("size")?.also { require(it in 1..MAX_PIECE) } ?: 0 else null
            // The title may lie anywhere on the cartridge.
            val whole = sceneCatalog && (catalog.has("hallArchive") || catalog.has("words") || catalog.has("copies") && piece != null ||
                catalog.has("logo") && catalog.optJSONObject("logo")?.has("resident") != true)
            val keep = if (whole || size == null) com.joeysretro.joey64.HeldRom.length(rom) else size.toLong()
            val free = Runtime.getRuntime().run { maxMemory() - (totalMemory() - freeMemory()) }
            val room = "${free shr 20} MB of memory free, ${keep shr 20} MB to keep"
            if (!RomImage.fits(keep, free)) { JLog.w(TAG, "$code: no page, $room"); return }
            JLog.i(TAG, "$code: $room")
            val (sum, read) = RomImage.read(rom, if (whole) 0 else base, if (whole) null else size) { closed } ?: return
            val spec = resolve(assets, code, catalog, sum) ?: run {
                JLog.i(TAG, "another version of $code: no page")
                return
            }
            val scenes = spec.has("chunks")
            val fromCartridge = scenes && !sceneCatalog
            val bytes = if (fromCartridge || (whole && size != null)) {
                val part = spec.optJSONObject("cartridge")
                val start = part?.getInt("base") ?: 0
                val length = part?.getInt("size") ?: 0
                require(length in 0..MAX_PIECE && start in 0..read.size - length)
                read.copyOfRange(start, start + length)
            } else read
            PageRules.cartridgeChecks(spec, bytes)
            if (spec.has("scanner")) DigScanner.prepare(spec,read)
            // A page drawn from the game's memory can still have words from the cartridge.
            if (scenes) PageArtwork.words(spec, "words", read)
            val soloPlan = PagePlan.of(spec)
            val scores = if (spec.optString("versus") == "scores") ScorePlans(soloPlan) else null
            val grid = if (spec.has("splitGrid")) SpeedwayPlans(spec,soloPlan) else null
            val plan = scores?.scores ?: grid?.probe ?: soloPlan
            val matches = if (spec.has("matchChunkOffsets")) MatchPlans(spec, plan) else null
            val halls = if (spec.has("hallArchive")) HallSurvey(spec,read,plan) else null
            val cache = PageCache(app.cacheDir, installed(), sum)
            val art = if (scenes) null else PageArtwork.ofCartridge(spec, bytes, cache)
            val backgrounds = try {
                art?.let { LevelPictures.prepare(it.spec, bytes) }
            } catch (e: Exception) {
                JLog.w(TAG, "level pictures unavailable: $e")
                null
            } catch (_: OutOfMemoryError) { null }
            val levelMaps = art?.let { made ->
                LevelPictures.maps(made.spec).orEmpty().mapNotNull { (level, name) ->
                    made.maps[name]?.let { level to (name to it) }
                }.toMap()
            }.orEmpty()
            val levelArt = (backgrounds ?: if (levelMaps.isEmpty()) null else LevelPictures.mapsOnly())
                ?.with(levelMaps, cache)
            val first = art?.pictures ?: when {
                halls != null -> mapOf("@hallTitle" to Bitmap.createBitmap(halls.title,320,240,Bitmap.Config.ARGB_8888))
                whole || (fromCartridge && spec.optJSONObject("logo")?.has("resident") != true) ->
                    PageBanks.titlePictures(ByteBuffer.wrap(read), spec)
                else -> emptyMap()
            }
            ui.post {
                if (closed) return@post
                levels = levelArt
                resident = plan.title
                scorePlans = scores
                raceGrid = grid
                matchPlans = matches
                survey = halls
                names = plan.names; profile = art?.spec ?: spec; perScene = scenes; part = bytes.takeIf { scenes && it.isNotEmpty() }; artwork = art; still = first
                if (!host.plan(token, plan.rows)) { JLog.e(TAG, "$code: the host didn't take it"); return@post }
                JLog.i(TAG, "$code: ${names.size} values, ready in ${android.os.SystemClock.elapsedRealtime() - began} ms")
                ready = true
                changed()
            }
            val castle = art?.maps?.get(LevelPictures.CASTLE)
            if (castle != null) lateCastle(levelArt, castle)
        } catch (e: Exception) { JLog.e(TAG, "no page: $e")
        } catch (e: OutOfMemoryError) { JLog.e(TAG, "no page: no memory for the cartridge")
        } finally {
            // Ordered after the plan on the UI queue. Release any first-frame reservation on failure.
            ui.post { if (!closed && !ready) changed() }
        }
    }

    /** The title's castle takes seconds to draw the first time: the page doesn't wait for it. */
    private fun lateCastle(source: LevelPictures?, draw: () -> Bitmap) {
        val began = android.os.SystemClock.elapsedRealtime()
        val image = try { source?.late(LevelPictures.CASTLE, draw) ?: draw() } catch (e: Exception) {
            JLog.w(TAG, "no castle: $e")
            return
        } catch (_: OutOfMemoryError) { return }
        JLog.i(TAG, "castle in ${android.os.SystemClock.elapsedRealtime() - began} ms")
        ui.post {
            if (closed) return@post
            still = still + (LevelPictures.CASTLE to image)
            artwork = artwork?.let { PageArtwork(it.spec, it.pictures + (LevelPictures.CASTLE to image), it.map, it.maps) }
            background.revise { key, pictures -> source?.withExisting(key, pictures + (LevelPictures.CASTLE to image)) ?: pictures }
        }
    }

    /** The page as a view for one window; the one before it is no longer drawn. Null when there is none. */
    fun attach(context: Context): View? {
        val spec = profile?.takeIf { ready && !closed } ?: return null
        val v = try { PagePanel(context, spec) { ui.post { fail("a picture is missing") } } } catch (e: Exception) { fail("$e"); return null
        } catch (e: OutOfMemoryError) { fail("$e"); return null }
        val scene = panel?.scene() ?: detached
        detached = null
        if (hold.jumped(host.jumps(), loadingState(), android.os.SystemClock.uptimeMillis())) background.reset()
        if (hold.dark) v.forget(black = true)
        else if (scene != null) {
            v.bind(scene.spec)
            v.present(scene.row, scene.pictures, scene.route, scene.plane)
            v.present(if (host.paused() || scene.dimmed) PageRules.HELD else null, still, null)
        }
        panel = v
        ui.removeCallbacks(tick)
        host.visible(token, true)
        ui.post(tick)
        return v
    }

    /** The window [v] was on is gone. */
    fun detach(v: View) {
        if (v !== panel) return
        detached = panel?.scene()
        panel = null
        ui.removeCallbacks(tick)
        host.visible(token, false)
    }

    /** The game is over, or may have no page any more. */
    fun close() {
        if (closed) return
        closed = true
        ready = false
        panel?.let { it.forget(); detach(it) }
        detached = null
        ui.removeCallbacksAndMessages(null)
        host.plan(token, null)
        artwork = null; still = emptyMap(); part = null; profile = null
        scorePlans = null
        raceGrid = null
        matchPlans = null
        survey = null
        background.reset()
        levels = null
    }

    private fun fail(why: String) {
        if (closed) return
        JLog.e(TAG, "page closed: $why")
        close()
        changed()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (closed || panel == null) return
            try { poll() } catch (e: Exception) { fail("$e"); return
            } catch (e: OutOfMemoryError) { fail("$e"); return }
            ui.postDelayed(this, if (profile?.optBoolean("indexedSize") == true) 250L else EVERY_MS)
        }
    }

    private fun poll() {
        val to = panel ?: return
        val spec = profile ?: return
        val time = android.os.SystemClock.uptimeMillis()
        val loading = loadingState()
        if (hold.jumped(host.jumps(), loading, time)) {
            background.reset()
            to.forget(black = true)
        }

        fun show(row: Map<String, Int>?, pictures: Map<String, Bitmap>, route: MapLayer?, plane: IntArray? = null) {
            if (hold.dark) {
                val placed = row != null && !PageHold.retain(row) &&
                    (row[PageRows.TITLE] == 1 || PageRows.hasPlace(spec, row))
                if (hold.waitForScene(row, placed, loading, time)) return
                to.forget()
            }
            if (!PageHold.retain(row)) to.bind(spec)
            to.present(row, pictures, route, plane)
        }
        val got = if (loading) null else host.values(token)
        // A state may have replaced the game on its thread during the snapshot.
        if (got != null && hold.jumped(host.jumps(), loadingState(), time)) {
            background.reset()
            to.forget(black = true)
            return
        }
        if (survey != null && !loading && !host.paused()) {
            survey?.change(got,time)?.let { plan ->
                check(host.plan(token,plan.rows))
                names=plan.names
                epoch=null
                artwork=null
                host.visible(token,true)
                show(null,still,null)
                return
            }
        }
        if (raceGrid != null && !loading && !host.paused() && !decoding) {
            raceGrid?.change(got)?.let { plan ->
                check(host.plan(token,plan.rows))
                names = plan.names
                epoch = null
                artwork = null
                host.visible(token,true)
                show(null,still,null)
                return
            }
        }
        if (raceGrid?.waiting == true) {
            show(null,still,null)
            return
        }
        if (scorePlans != null && !loading && !host.paused()) {
            scorePlans?.change(got, time)?.let { plan ->
                check(host.plan(token, plan.rows))
                names = plan.names
                host.visible(token, true)
                return
            }
        }
        val map = spec.has("indexedMap") || spec.has("sparseBoard")
        if (got == null || got.size != names.size + 2 + (if (map) MAP_WORDS else 0)) {
            val held = host.paused()
            show(if (held) PageRules.HELD else null, still, null)
            return
        }
        val now = got[names.size]
        if (now != epoch) {
            epoch = now
            tries = 0
            // A fixed roster's names and letters are the cartridge's for good, so they stay once they were right.
            if (perScene && !(spec.optBoolean("fixedRosterArt") && artwork != null && artwork?.map == null)) artwork = null
        }
        if (resident != null && got[names.lastIndex] == 1) {
            val title = mapOf(PageRows.TITLE to 1)
            show(title, still, null)
            if ("logo" !in still && !decoding && tries < TITLE_TRIES)
                host.textures(token, now)?.let { decode(it, now, resident) }
            return
        }
        val matches = matchPlans
        if (survey!=null && survey?.current==null) {
            show(null,still,null)
            return
        }
        if (matches != null && !matches.ready(got) { installMatch(matches, it) }) {
            show(mapOf(PageRows.TITLE to 1), still, null)
            return
        }
        if (artwork == null) {
            // The title, a film and the game's pause need no pictures of the scene.
            // The survey grid tracks position even where we have no verified terrain.
            val signal = if (spec.has("harvestTerrain")) PageRules.values(spec, names, got, emptySet())
                         else PageRules.signal(spec, names, got)
            show(signal, still, null)
            if (!decoding && tries < TRIES) host.textures(token, now)?.let { decode(it, now) }
            return
        }
        val art = artwork ?: return
        val row = PageRules.values(spec, names, got, art.pictures.keys, hints())
        val source = levels
        if (source != null && row != null && PageRows.MOMENT !in row && !PageHold.retain(row)) {
            val title = row[PageRows.TITLE] == 1
            val allowed = background.allowTitle(title, time)
            if (title && !allowed) return
            if (!title) {
                val key = source.key(row)
                val pictures = background.select(key) { loadLevel(source, it, art.pictures) }
                // Draw the live counters and map on a neutral field during a change.
                show(row, pictures ?: art.pictures, art.map)
                return
            }
        }
        show(row, art.pictures, art.map, got.takeIf { map && row != null })
    }

    /** The game's own threads go first. Not Android's background group: that leaves one small core on some devices. */
    private fun yieldToGame() = android.os.Process.setThreadPriority(
        android.os.Process.THREAD_PRIORITY_BACKGROUND + android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE)

    private fun installed(): String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime.toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) { "0" }

    private fun loadLevel(source: LevelPictures, key: Int, base: Map<String, Bitmap>) {
        if (!source.needsWorker(key)) {
            background.complete(key, source.withExisting(key, base))
            return
        }
        Thread({
            yieldToGame()
            val began = android.os.SystemClock.elapsedRealtime()
            val added = source.render(key) { JLog.w(TAG, "level $key unavailable: $it") }
            JLog.i(TAG, "level $key: ${added.size} pictures in ${android.os.SystemClock.elapsedRealtime() - began} ms")
            if (!closed) ui.post {
                // The castle may have come meanwhile.
                if (!closed) background.complete(key, source.withExisting(key, (artwork?.pictures ?: base) + added))
            }
        }, "joey64-level").start()
    }

    private fun installMatch(matches: MatchPlans, rows: IntArray): Boolean {
        if (!host.plan(token, rows)) return false
        // Reject any pending decode and start with unresolved captions.
        epoch = null
        artwork = null
        profile = matches.source
        host.visible(token, true) // A new plan starts hidden.
        return true
    }

    private fun decode(bytes: ByteArray, at: Int, title: ResidentTitle? = null) {
        decoding = true
        tries++
        val spec = profile ?: return
        val extra = part
        val halls = survey
        val level = halls?.current
        Thread({
            var mark: Bitmap? = null
            var scenery = emptyMap<String,Bitmap>()
            val art = try {
                if (title==null && halls!=null) halls.decode(requireNotNull(level),bytes)
                else if (title == null) PageArtwork.ofScene(spec, bytes, extra)
                else {
                    val logo = ResidentDrawing.bitmap(title, bytes)
                    if (title.scene == "tackleCard") {
                        scenery = PageBanks.decode(ByteBuffer.wrap(requireNotNull(extra)), spec.getJSONObject("cartridge"))
                    }
                    mark = logo
                    null
                }
            } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            // Another scene's pictures still loading: once more in a moment.
            ui.postDelayed({
                decoding = false
                if (closed || epoch != at) return@postDelayed
                if (mark != null) still = still + scenery + ("logo" to requireNotNull(mark))
                else if (art != null) {
                    profile = art.spec
                    val metal = still["logo"]?.takeIf {
                        art.spec.optJSONObject("logo")?.optJSONObject("resident")?.optString("layout") == "legionLock"
                    }
                    artwork = if (metal == null) art else
                        PageArtwork(art.spec,art.pictures + ("metal" to metal),art.map)
                }
                else if (tries < (if (title != null) TITLE_TRIES else TRIES)) host.retry(token, at)
            }, if (art != null || mark != null) 0L else if (title != null) TITLE_RETRY_MS else RETRY_MS)
        }, "joey64-page-art").start()
    }

    companion object {
        private fun resolve(assets: android.content.res.AssetManager, code: String, base: JSONObject, sum: String) =
            PageCopies.resolve(base, sum) {
                try {
                    assets.open("companion-editions/$code/$sum.json").bufferedReader().use { JSONObject(it.readText()) }
                } catch (_: FileNotFoundException) { null }
            }

        /** Check the exact copy off the UI thread before reserving space for the first frame.
         * No artwork or cartridge is retained. The page worker still verifies the bytes it draws. */
        fun supports(context: Context, rom: String, stop: () -> Boolean): Boolean {
            return try {
                val code = RomImage.code(rom) ?: return false
                val spec = context.assets.open("companion/$code.json").bufferedReader().use { JSONObject(it.readText()) }
                val sum = RomImage.read(rom, 0, 0, stop)?.first ?: return false
                resolve(context.assets, code, spec, sum) != null
            } catch (_: Exception) { false }
        }

        /** Whether a play may have a page: a cartridge played alone, not in Hardcore, with a screen that has a use for it. */
        fun may(wanted: Boolean, playing: Boolean, room: Boolean, hardcore: Boolean, disk: Boolean) = wanted && playing && !room && !hardcore && !disk

        private const val TAG = "Joey64Page"
        private val tokens = AtomicInteger()
        private const val EVERY_MS = 125L
        private const val RETRY_MS = 300L
        private const val TRIES = 3
        /** A title is known before its picture has finished loading, and may stay up for a while. */
        private const val TITLE_RETRY_MS = 1000L
        private const val TITLE_TRIES = 60
        /** One 64 x 64 map of bytes and its 256 colours, as words. */
        /** The most of a cartridge a page drawn from the running game keeps. */
        private const val MAX_PIECE = 3 shl 20
        private const val MAP_WORDS = 1280
    }
}
