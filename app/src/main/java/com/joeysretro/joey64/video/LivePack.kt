package com.joeysretro.joey64.video

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import java.io.File
import java.util.concurrent.Executors

/**
 * The running game's texture pack (mockup texture-packs-1226): Settings' pick taken in at once and the hotkey's on and off
 * for this play. One per game screen, made once the game runs on parallel-RDP with a core that can change it
 * ([supported]); the screens over the game find it in [now]. Main thread, the files on its own thread, one change at a
 * time ([pump]): the newest pick waits its turn, and whether the pack shows is a matter of its own ([on]).
 */
class LivePack(private val context: Context, val saveName: String, val romName: String, start: TexPack?,
               private val bufferMb: Int, private val say: (Said) -> Unit) {

    /** What the game screen's pop-ups say. */
    sealed interface Said {
        data class On(val pack: TexPack) : Said
        data object Off : Said
        /** The hotkey, with no pack for this game. */
        data object None : Said
        /** A pick that can't play yet, or at all: the game's own textures. */
        data class NotReady(val pack: TexPack, val why: TexPackStore.NotReady) : Said
    }

    /** The pack in the core, and whether it shows. */
    private data class View(val pack: TexPack? = null, val shown: Boolean = false)

    private var v = View(start, start != null)
    val pack get() = v.pack?.takeIf { v.shown }

    private val store = TexPackStore(context)
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "joey64-texpack").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val ui = Handler(Looper.getMainLooper())
    private var ended = false
    /** Settings' value the play follows; the hotkey changes the play without it. */
    private var setting = value()
    /** The pack is to show: the hotkey's and None's say, also over a pack still on its way. */
    private var on = start != null
    /** A change is being made on the files thread. */
    private var busy = false
    /** The pick on its way, and the one after it (the newest). None leaves both. */
    private var picking: Pick? = null
    private var waiting: Pick? = null
    /** Where the core's pack is, null for the start's. */
    private var inUse: File? = null
    /** The pack was turned on, and the core hasn't said yet whether it has it (a new renderer reads it again). */
    private var asking = false
    /** "On" is said once it has. */
    private var tell = false
    /** A pack made ready that no one has taken yet. */
    @Volatile private var made: File? = null

    private class Pick(val value: String, var told: Boolean)
    /** What the files thread brings: the pack to load and its folder and file, or why it can't be. */
    private class Found(val pack: TexPack?, val file: File? = null, val why: TexPackStore.NotReady? = null)

    init { now = this }

    fun end() {
        if (ended) return
        ended = true
        ui.removeCallbacksAndMessages(null)
        io.execute { made?.let { store.drop(it) } }
        io.shutdown()
        if (now === this) now = null
    }

    private fun value() = VideoStore(context).forGame(saveName)[VideoKey.TexPack]

    /** Back from Game settings: only a changed value does anything, so the hotkey's Off stays through a visit. */
    fun settingChanged() { if (value() != setting) picked() }

    /** A pick in the panel, the ticked one too: it replaces the hotkey's Off. */
    fun picked() {
        setting = value()
        play(setting, hotkey = false)
    }

    /** The hotkey: the game's own textures, and the pack again. A game started with None reads its pack the first time. */
    fun toggle() {
        val p = v.pack
        val coming = waiting ?: picking
        when {
            on -> { show(false); say(Said.Off) }
            coming != null -> { on = true; coming.told = true } // said once it is in
            p != null -> turnOn(true)
            else -> play(if (setting == "off") "on" else setting, hotkey = true)
        }
    }

    /** The pack in the core on, and said so ([told]) once the core has it. */
    private fun turnOn(told: Boolean) {
        show(true)
        asking = true; tell = tell || told
        settleSoon()
    }

    /** The pack in the core on, or the game's own textures with it kept. */
    private fun show(yes: Boolean) {
        on = yes
        if (!yes) { tell = false; asking = false }
        val shown = yes && v.pack != null
        if (shown == v.shown) return
        NativeBridge.showTexPack(shown)
        JLog.i(TAG, "texture packs: " + if (shown) "${v.pack?.shown} on" else "off, the game's own textures")
        v = v.copy(shown = shown)
    }

    private fun play(value: String, hotkey: Boolean) {
        waiting = null; picking = null
        if (value == "off") return show(false)
        on = true
        waiting = Pick(value, hotkey)
        pump()
    }

    /** The next change, once the last is made: the newest pick. */
    private fun pump() {
        val pick = waiting ?: return
        if (busy || ended) return
        waiting = null; picking = pick
        find(pick.value, v.pack) { f -> if (picking === pick) { picking = null; picked(pick, f) } }
    }

    /** Looks [value]'s pack up and makes it ready beside the one in the core, unless it is [has]; then [done], and the next change. */
    private fun find(value: String, has: TexPack?, done: (Found) -> Unit) {
        busy = true
        run {
            val f = try {
                val p = TexPacks.pick(store.index().orEmpty(), romName, value, store::playable)
                if (p == null || (p.id == has?.id && p.addedAt == has.addedAt)) Found(p)
                else {
                    val ready = store.prepare(p, romName, more = true)
                    val file = (ready as? TexPackStore.Ready)?.let { File(it.dir, romName + TexPacks.SUFFIX) }
                    // One opened for its link was checked through its descriptor; its name may not open again everywhere.
                    if (file != null && (file.parentFile != store.convDir(p) || TexPacks.htsLoads(file))) Found(p, file)
                    else Found(p, why = ready as? TexPackStore.NotReady ?: TexPackStore.NotReady(TexPackStore.Why.NotAPack))
                }
            } catch (e: Exception) { JLog.e(TAG, "texture packs: while playing: $e"); Found(null) }
            made = f.file?.parentFile
            ui.post {
                busy = false
                if (!ended) {
                    done(f)
                    made?.takeIf { it != inUse }?.let { d -> run { store.drop(d) } } // a newer pick, or None, came meanwhile
                    made = null
                    settleSoon()
                    pump()
                }
            }
        }
    }

    private fun picked(pick: Pick, f: Found) {
        val p = f.pack
        when {
            p == null -> { show(false); if (pick.told) say(Said.None) }
            f.why != null -> cant(p, f.why)
            f.file == null -> if (on) turnOn(pick.told) // the one in the core
            !load(p, f.file) -> cant(p, TexPackStore.NotReady(TexPackStore.Why.NotAPack))
            else -> { asking = on; tell = pick.told && on }
        }
    }

    private fun cant(p: TexPack, why: TexPackStore.NotReady) {
        JLog.w(TAG, "texture packs: ${p.shown} can't be used now: $why")
        show(false)
        say(Said.NotReady(p, why))
    }

    /** Gives the core [p], shown or not as it is wanted now. Asked only for a pack it can load; the one playing stays until then. */
    private fun load(p: TexPack, file: File): Boolean {
        if (!NativeBridge.setTexPack(file.parent!!, TexPacks.warmFile(context.filesDir, p, romName).path, bufferMb)) return false
        if (!on) NativeBridge.showTexPack(false)
        JLog.i(TAG, "texture packs: ${p.shown} (${p.file}) for $romName while playing" + if (on) "" else ", off")
        inUse = file.parentFile
        v = v.copy(pack = p, shown = on)
        return true
    }

    /** Once the core has taken the last change in: whether it has the pack, and the files of the packs before it are let go. */
    private val settle: Runnable = Runnable {
        if (ended || busy) return@Runnable // the change on its way asks again
        val s = NativeBridge.texPackState() ?: return@Runnable
        if (s[1] == 0) return@Runnable settleLater()
        val p = v.pack
        if (asking && p != null) {
            if (s[0] < 2) return@Runnable settleLater() // its index is being read
            val told = tell
            asking = false; tell = false
            if (s[0] == 2) { if (told) say(Said.On(p)) }
            else { cant(p, TexPackStore.NotReady(TexPackStore.Why.NotAPack)); v = View() } // the next pick tries again
        }
        inUse?.let { d -> run { store.letGo(d) } }
    }
    private fun settleSoon() { ui.removeCallbacks(settle); ui.post(settle) }
    private fun settleLater() { ui.removeCallbacks(settle); ui.postDelayed(settle, SETTLE_MS) }

    /** How many of the textures drawn now come from the pack, and how many there are; null while no pack is on. */
    fun counts(): Pair<Int, Int>? {
        if (!v.shown) return null
        val s = NativeBridge.texPackState() ?: return null
        return if (s[0] == 2) s[2] to s[3] else null
    }

    private fun run(work: () -> Unit) {
        if (!ended) io.execute { try { work() } catch (e: Throwable) { JLog.e(TAG, "texture packs: while playing: $e") } }
    }

    companion object {
        private const val TAG = "Joey64TexPacks"
        private const val SETTLE_MS = 100L

        /** The running game's, for the screens over it. */
        @Volatile var now: LivePack? = null
            private set

        fun of(saveName: String?) = now?.takeIf { it.saveName == saveName }

        /** The core changes packs while a game runs. */
        fun supported() = NativeBridge.texPackState() != null
    }
}
