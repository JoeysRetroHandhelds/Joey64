package com.joeysretro.joey64.sync

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.launcher.library.ImportStateBackup
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.raw
import com.joeysretro.joey64.saves.SaveBackups
import com.joeysretro.joey64.saves.SavePictures
import com.joeysretro.joey64.states.StateLabels
import com.joeysretro.joey64.states.StateSlots
import java.io.File
import java.io.IOException

/** What a game start asks the player, and what they can answer. */
sealed interface SyncAsk {
    /** This device's save; null when it has none. */
    val own: SaveVersion?
    val picture: ByteArray?
    class Two(override val own: SaveVersion?, override val picture: ByteArray?, val other: SaveVersion, val otherPicture: ByteArray?) : SyncAsk
    class Coming(override val own: SaveVersion?, override val picture: ByteArray?, val other: SaveVersion) : SyncAsk
    class Unread(override val own: SaveVersion?, override val picture: ByteArray?) : SyncAsk

    enum class Answer { Own, Other, Again, Back }
    /** Blocks until it's answered. [changed] is asked every few seconds: true ends the question by itself, as [Answer.Again]. */
    fun interface Asker { fun ask(q: SyncAsk, changed: () -> Boolean): Answer }
}

/**
 * The saves and save states of games, between the data folder [space] and a [place], by [SaveSync]. What to do with each is
 * decided there; here is which files there are, in which order, and their pictures. Blocks.
 */
internal class SyncGames(private val space: FileSpace, private val place: SyncPlace, private val book: SyncBook, private val tmp: File,
                         private val notes: DeviceNotes?, mine: SyncPlace? = null, private val now: () -> Long = System::currentTimeMillis,
                         /** The player picked between two saves of the file at this path. */
                         private val onChoice: (path: String, shas: Set<String>) -> Unit = { _, _ -> },
                         /** What the player deleted at the place called [of]. */
                         private val deletes: Deletes? = null, private val of: String = "",
                         /** How many auto save states a game keeps here: older ones neither come nor go. */
                         private val autos: Int = StateSlots.AUTO_MAX) {
    private val own: SyncPlace = mine ?: FolderPlace(space) { alive(space) }
    internal val saves = SaveSync(own, place, book, tmp, notes, ::keep, asksOld = mine == null, now = now)
    private val states = SaveSync(own, place, book, tmp, notes, ::keep, linesDo = true, asksOld = mine == null, now = now)
    private fun engine(path: List<String>) = if (path[0] == STATES[0]) states else saves

    private fun keep(path: List<String>, file: File, got: Got) {
        if (path[0] != STATES[0]) { SaveBackups.keepSynced(space, path.drop(1).joinToString("/"), file); return }
        if (!ImportStateBackup.keepFile(space, path.last(), file, got.sum, statePicture(path))) throw IOException("${path.last()} can't be kept")
    }
    /** The picture of the version that is kept: the place's while this device's own goes on, and only ever a picture. */
    private var keptFrom: SyncPlace = place
    private fun statePicture(path: List<String>): ByteArray? = bytes(keptFrom, path.dropLast(1) + "${path.last()}.png")

    private fun bytes(from: SyncPlace, path: List<String>): ByteArray? {
        val f = File.createTempFile("pic-", ".tmp", tmp.apply { mkdirs() })
        return try { from.fetch(path, f)?.let { f.readBytes() } } catch (e: IOException) { null } finally { f.delete() }
    }

    /** What was deleted here since is noted. True while [path] is being deleted: it's left alone. */
    private fun going(path: List<String>): Boolean {
        val d = deletes ?: return false
        for (k in d.over(of)) { val p = k.split('/'); engine(p).deleted(p); d.noted(of, k) }
        return d.waits(of, path.joinToString("/"))
    }

    private val listed = HashMap<List<String>, Pair<Set<String>, Set<String>>>()
    /**
     * Nobody has or had the save [file]: neither side lists it or a clash copy of it, and neither the book nor another
     * device's note names it. A game's start asks for every kind of save a game can have, and one listing answers for
     * those it hasn't. Listed once for each of these, which are made for one start.
     */
    fun unknown(file: String): Boolean {
        val path = listOf(DataKind.Saves.dir) + file.split('/'); val dir = path.dropLast(1)
        fun has(names: Set<String>) = names.any { it == path.last() || SyncRules.clashOf(it) == path.last() }
        val (here, there) = listed.getOrPut(dir) { own.names(dir).toSet() to place.names(dir).toSet() }
        val k = path.joinToString("/")
        return !has(here) && !has(there) && book.page(k) == SyncBook.Page() && notes?.others().orEmpty().none { k in it.saves }
    }

    /** What came of a pass over files. */
    class Result {
        var sent = 0; var got = 0; var asks = 0; var failed = 0; var offline = false
        val whole get() = failed == 0 && !offline
        override fun toString() = "$sent sent, $got got, $asks to choose, $failed failed${if (offline) ", no connection" else ""}"
    }

    /** At a game's start, for its save [file] ("<name>.srm", "transferpak/<name>.srm", a disk save). False: back to the library. */
    fun atStart(file: String, asker: SyncAsk.Asker, r: Result): Boolean {
        val path = listOf(DataKind.Saves.dir) + file.split('/')
        // Each round changes something or ends; a place that changes under every look isn't followed for ever.
        repeat(20) {
            if (going(path)) return true
            val before = marks(path)
            val look = saves.look(path)
            look.use { l ->
                if (deletes?.waits(of, path.joinToString("/")) == true) return@use
                if (l.move != SyncRules.Move.Nothing || l.coming != null) JLog.i(TAG, "$l")
                fun picture() = l.own?.let { SavePictures.of(space, file, it.sha) }
                when (l.move) {
                    SyncRules.Move.Stay -> when (l.why) {
                        SaveSync.Why.Offline -> { r.offline = true; return true }
                        SaveSync.Why.Theirs -> when (asker.ask(SyncAsk.Unread(l.own, picture())) { try { saves.look(path).use { !it.unread && it.why != SaveSync.Why.Offline } } catch (e: IOException) { false } }) {
                            SyncAsk.Answer.Back -> return false
                            SyncAsk.Answer.Again -> return@use
                            else -> { r.failed++; return true }
                        }
                        else -> { r.failed++; return true }
                    }
                    SyncRules.Move.Ask -> {
                        val q = SyncAsk.Two(l.own, picture(), l.other!!, l.other.let { bytes(place, SavePictures.DIR + SavePictures.name(file, it.sha)) })
                        when (val a = asker.ask(q) { false }) {
                            SyncAsk.Answer.Back -> return false
                            SyncAsk.Answer.Again -> return@use
                            else -> { val done = saves.choose(l, a == SyncAsk.Answer.Own); if (done) chosen(path, l); JLog.i(TAG, "$file: ${if (a == SyncAsk.Answer.Own) "this device's" else "the other"} save picked${if (done) "" else ", it changed meanwhile"}") }
                        }
                    }
                    SyncRules.Move.Nothing -> {
                        saves.mark(path, before)
                        if (l.coming == null) { pictures(file, r); return true }
                        when (asker.ask(SyncAsk.Coming(l.own, picture(), l.coming)) { try { saves.look(path).use { it.why != SaveSync.Why.Offline && (it.move != SyncRules.Move.Nothing && !it.unread || it.move == SyncRules.Move.Nothing && it.coming == null) } } catch (e: IOException) { false } }) {
                            SyncAsk.Answer.Back -> return false
                            SyncAsk.Answer.Again -> return@use
                            else -> { saves.pass(l); return true }
                        }
                    }
                    else -> if (saves.settle(l)) count(l.move, r)
                }
            }
        }
        r.failed++
        return true
    }

    /**
     * For a data folder another program keeps the same on two devices: only what needs the player. Two saves that both changed
     * since they were [base], a clash copy, and with [shared] (another device uses the folder) a save that is on its way or
     * only half there. Everything else is the data folder's own rules'. False: back to the library.
     */
    fun onlyAsk(file: String, base: String?, asker: SyncAsk.Asker, shared: Boolean = false): Boolean {
        val path = listOf(DataKind.Saves.dir) + file.split('/')
        val k = path.joinToString("/")
        repeat(20) {
            book.page(k).let { if (base != null && it.base != base) book.write(k, it.after(it.base).copy(base = base, sent = emptySet(), deleted = null)) }
            saves.look(path).use { l ->
                fun picture() = l.own?.let { SavePictures.of(space, file, it.sha) }
                if (l.move != SyncRules.Move.Nothing || l.coming != null) JLog.i(TAG, "data folder: $l")
                val answer = when {
                    shared && l.unread -> asker.ask(SyncAsk.Unread(l.own, picture())) { again(path) { !it.unread } }
                    // Also when one that isn't the newest has arrived: that is what Play anyway starts with.
                    shared && l.coming != null && (l.move == SyncRules.Move.Nothing || l.move == SyncRules.Move.Fetch) -> (if (l.move == SyncRules.Move.Fetch) l.there else l.own).let { starts ->
                        asker.ask(SyncAsk.Coming(starts, starts?.let { SavePictures.of(space, file, it.sha) }, l.coming)) { again(path) { !it.unread && (it.coming == null || it.move == SyncRules.Move.Ask) } }
                            .also { if (it != SyncAsk.Answer.Back && it != SyncAsk.Answer.Again) saves.pass(l) }
                    }
                    // With nothing known of when they were the same, two that differ are for the data folder's own rules.
                    l.move != SyncRules.Move.Ask || base == null && book.page(k).base == null && !l.isClash -> return true
                    else -> asker.ask(SyncAsk.Two(l.own, picture(), l.other!!, SavePictures.of(space, file, l.other.sha))) { false }
                }
                when {
                    answer == SyncAsk.Answer.Back -> return false
                    answer == SyncAsk.Answer.Again -> return@use
                    l.move != SyncRules.Move.Ask -> return true
                    else -> if (saves.choose(l, answer == SyncAsk.Answer.Own)) { chosen(path, l); return true }
                }
            }
        }
        return true
    }
    private fun again(path: List<String>, done: (SaveSync.Look) -> Boolean) = try { saves.look(path).use(done) } catch (e: IOException) { false }
    private fun chosen(path: List<String>, l: SaveSync.Look) = onChoice(path.joinToString("/"), setOfNotNull(l.own?.sha, l.other?.sha))

    /**
     * Clash copies of save states: the one the sync program left in the slot stays, on every device alike, and the other one
     * goes to the replaced ones with its picture. Nothing goes that isn't kept and read back there. How many were.
     */
    fun clashStates(stop: () -> Boolean = { false }): Int {
        var n = 0
        val all = place.names(STATES)
        for (name in all) {
            if (stop()) break
            val slot = SyncRules.clashOf(name)?.takeIf { it.lastIndexOf(".state").let { at -> at > 0 && slotOf(it.substring(0, at), it) } } ?: continue
            val f = temp(); val g = temp()
            try {
                val got = place.fetch(STATES + name, f) ?: continue
                // Its picture's clash copy has the mark before its own last dot: the same one, in another place.
                val mark = name.removePrefix(slot.substringBeforeLast('.')).removeSuffix("." + slot.substringAfterLast('.'))
                val picture = (STATES + "$slot$mark.png").takeIf { it.last() in all }
                val shown = picture?.let { p -> place.fetch(p, g)?.let { it to g.readBytes() } }
                val same = temp().let { h -> try { place.fetch(STATES + slot, h)?.sha == got.sha } catch (e: IOException) { false } finally { h.delete() } }
                if (!same && !ImportStateBackup.keepFile(space, slot, f, got.sum, shown?.second)) { JLog.w(TAG, "$name can't be kept, it stays"); continue }
                if (!place.remove(STATES + name, got)) continue
                if (picture != null && shown != null) place.remove(picture, shown.first)
                n++
            } catch (e: IOException) { JLog.w(TAG, "$name: $e") } finally { f.delete(); g.delete() }
        }
        return n
    }

    private fun count(m: SyncRules.Move, r: Result) { if (m == SyncRules.Move.Fetch) r.got++ else if (m != SyncRules.Move.Note && m != SyncRules.Move.Nothing) r.sent++ }

    /**
     * Each of [paths] as far as it goes without a question; [sendOnly]: nothing comes in. One that fails doesn't hold up the
     * others; without a connection none is tried. [stop] is asked before each.
     */
    fun pass(paths: List<List<String>>, r: Result = Result(), sendOnly: Boolean = false, stop: () -> Boolean = { false }): Result {
        var a: Pair<List<String>, Pair<Map<String, String>, Map<String, String>>>? = null
        if (paths.any { it[0] == STATES[0] }) try { meet() } catch (x: PlaceOffline) { r.offline = true; return r } catch (x: IOException) { r.failed++; JLog.w(TAG, "$x"); return r }
        for (path in paths) {
            if (r.offline || stop()) return r
            val dir = path.dropLast(1); val e = engine(path)
            try {
                if (a?.first != dir) a = dir to (own.marks(dir) to place.marks(dir))
                val marks = e.marks(path, a!!.second.first, a!!.second.second)
                if (e.still(path, marks) || path[0] == STATES[0] && pinned(path, marks)) continue
                one(path, r, sendOnly)
            } catch (x: PlaceOffline) { r.offline = true } catch (x: IOException) { r.failed++; JLog.w(TAG, "${path.last()}: $x") }
        }
        return r
    }

    /** The states that were here when this place was first met, as they were then: what the book has under [STATES] itself. */
    private fun meet() {
        val k = STATES[0]
        if (book.page(k) != SyncBook.Page()) return
        book.write(k, SyncBook.Page(at = now().coerceAtLeast(1), sent = own.marks(STATES).filterKeys { book.page("$k/$it").base == null }.map { (n, m) -> "$n|$m" }.toSet()))
    }
    /** Whether [state] is from before this place was first met. One saved since is this device's own, whatever the place has. */
    private fun metNow(state: List<String>) = book.page(state.joinToString("/")).base == null && own.marks(STATES)[state.last()]?.let { "${state.last()}|$it" in book.page(STATES[0]).sent } == true

    /** The name and pin of the state in this slot here; null without one. */
    private fun label(state: List<String>): StateLabels.Label? {
        val (save, slot) = StateLabels.slotIn(state.last()) ?: return null
        val size = space.entry(state)?.size ?: return StateLabels.UNKNOWN
        space.invalidateListing(StateLabels.DIR)
        return StateLabels.read(space, save, slot, size)
    }
    /** With [marks] the place's state didn't come in because this device's is pinned, and it still is: neither is read again. */
    private fun pinned(state: List<String>, marks: String?) = marks != null && book.page(state.joinToString("/")).passed == PINNED + marks && label(state)?.pinned == true

    private fun one(path: List<String>, r: Result, sendOnly: Boolean) {
        val e = engine(path); val state = path[0] == STATES[0]
        repeat(6) {
            if (going(path)) return
            val before = marks(path)
            e.look(path).use { l ->
                // Deleted while it was looked at: what came of the look would bring it back.
                if (deletes?.waits(of, path.joinToString("/")) == true) return@use
                if (l.move != SyncRules.Move.Nothing) JLog.i(TAG, "$l")
                when (l.move) {
                    SyncRules.Move.Nothing -> { if (state && !picture(path, sendOnly)) return; e.mark(path, before); if (!state) pictures(path.drop(1).joinToString("/"), r); return }
                    SyncRules.Move.Stay -> { if (l.why == SaveSync.Why.Offline) r.offline = true else r.failed++; return }
                    // A save waits for the player, at the game's start. A state doesn't: this device's stays in its slot and the
                    // other is in its replaced ones. Both from before the two met (a first sign-in): the place's stays, as other devices
                    // have it, unless this device's is pinned.
                    SyncRules.Move.Ask -> {
                        if (!state) { r.asks++; return }
                        var mine = l.isClash || !metNow(path)
                        if (!mine && sendOnly) return
                        if (!mine) label(path)?.let { if (it.unknown) { r.failed++; return }; mine = it.pinned }
                        keptFrom = if (mine) place else own
                        goes(path, if (mine) SyncBook.SEND else SyncBook.GET)
                        if (!e.choose(l, mine)) { r.failed++; return }
                        if (!mine) StateLabels.replaced(space, path.last())
                        picture(path, sendOnly)
                        if (mine) r.sent++ else r.got++
                    }
                    SyncRules.Move.Fetch -> {
                        if (sendOnly) return
                        // Nothing replaces a pinned state: it stays in its slot here, the place's stays there.
                        val label = if (state && l.own != null) label(path) else null
                        if (label?.unknown == true) { r.failed++; return }
                        if (label?.pinned == true) { if (before != null) path.joinToString("/").let { k -> book.write(k, book.page(k).copy(passed = PINNED + before)) }; return }
                        keptFrom = own
                        if (state) goes(path, SyncBook.GET)
                        if (!e.settle(l)) return@use
                        // A name belongs to the state it was given to.
                        if (state) { StateLabels.replaced(space, path.last()); picture(path, sendOnly) }
                        r.got++
                    }
                    else -> {
                        keptFrom = place
                        if (state && l.move != SyncRules.Move.Note) goes(path, SyncBook.SEND)
                        if (e.settle(l)) { count(l.move, r); if (state) picture(path, sendOnly) }
                    }
                }
            }
        }
        // Six times over and still not the same.
        r.failed++
    }

    private fun marks(path: List<String>): String? = try { path.dropLast(1).let { d -> saves.marks(path, own.marks(d), place.marks(d)) } } catch (e: IOException) { null }

    /** Written down before a state goes: a pass that ends between it and its picture leaves the picture to the next one. */
    private fun goes(state: List<String>, way: String) { val k = state.joinToString("/"); book.write(k, book.page(k).copy(picture = way)) }

    /** [state]'s picture follows it, once it's there. False when it's still to come. */
    private fun picture(state: List<String>, sendOnly: Boolean): Boolean {
        val k = state.joinToString("/")
        val way = book.page(k).picture ?: return true
        if (way == SyncBook.GET && sendOnly) return false
        if (!(if (way == SyncBook.GET) picture(place, own, state) else picture(own, place, state))) return false
        book.write(k, book.page(k).copy(picture = null))
        return true
    }

    /** A state's picture goes along with it; one that can't is only a picture, and a wrong one goes. */
    private fun picture(from: SyncPlace, to: SyncPlace, state: List<String>): Boolean {
        val path = state.dropLast(1) + "${state.last()}.png"
        val f = temp(); val g = temp()
        try {
            val new = from.fetch(path, f); val old = to.fetch(path, g)
            return if (new == null) old == null || to.remove(path, old) else new.sha == old?.sha || to.put(path, f, new, old)
        } catch (e: IOException) { JLog.w(TAG, "${path.last()}: $e"); return false } finally { f.delete(); g.delete() }
    }
    private fun temp() = File.createTempFile("pic-", ".tmp", tmp.apply { mkdirs() })

    /** The picture of the save both sides now have, on the side that lacks it. The place keeps those of a save's last few versions. */
    private fun pictures(file: String, r: Result) {
        if (file.contains('/')) return
        val page = book.page("${DataKind.Saves.dir}/$file"); val sha = page.base ?: return
        val name = SavePictures.name(file, sha); val path = SavePictures.DIR + name
        try {
            val there = place.names(SavePictures.DIR).toSet()
            val here = SavePictures.of(space, file, sha)
            if (name in there && here == null) bytes(place, path)?.let { SavePictures.put(space, name, it) }
            if (name !in there && here != null) {
                val f = temp()
                try {
                    f.writeBytes(here)
                    place.put(path, f, Got(FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(here)), com.joeysretro.joey64.launcher.storage.SaveCheck.Sum.of(here), 0L), null)
                } finally { f.delete() }
                for (old in page.past.dropLast(SavePictures.MOST - 1).map { SavePictures.name(file, it) }.filter { it in there }) {
                    val g = temp()
                    try { place.fetch(SavePictures.DIR + old, g)?.let { place.remove(SavePictures.DIR + old, it) } } finally { g.delete() }
                }
            }
        } catch (e: PlaceOffline) { r.offline = true } catch (e: IOException) { JLog.w(TAG, "$name: $e") }
    }

    /** Every in-game save either side has, by path. */
    fun allSaves(): List<List<String>> = TRANSFER.let { t ->
        both(SAVES) { SaveBackups.isSaveFile(it) } + both(t) { it.endsWith(".srm") }
    }
    /** Every save state either side has; only [saveName]'s when given. */
    fun allStates(saveName: String? = null): List<List<String>> = both(STATES) { n ->
        (if (saveName != null) slotOf(saveName, n) else n.lastIndexOf(".state").let { it > 0 && slotOf(n.substring(0, it), n) }) && keeps(n)
    }
    private fun keeps(n: String) = (n.substringAfterLast(".state.auto", "").toIntOrNull() ?: 1) <= autos
    private fun slotOf(saveName: String, n: String) = StateSlots.slotOf(saveName, n) != null || n.startsWith("$saveName.state.auto") && n.removePrefix("$saveName.state.auto").let { it.isEmpty() || it.toIntOrNull() in 2..StateSlots.AUTO_MAX }

    private fun both(dir: List<String>, ok: (String) -> Boolean) =
        (own.names(dir) + place.names(dir)).distinct().filter { ok(it) && SyncRules.clashOf(it) == null }.sorted().map { dir + it }

    /** How many files here the place doesn't have yet, as far as is known without reading them. */
    fun unsent(states: Boolean): Int = (listOf(SAVES to { n: String -> SaveBackups.isSaveFile(n) }, TRANSFER to { n: String -> n.endsWith(".srm") }) +
        if (states) listOf(STATES to { n: String -> n.lastIndexOf(".state").let { it > 0 && slotOf(n.substring(0, it), n) } && keeps(n) }) else emptyList()).sumOf { (dir, ok) ->
        try { own.marks(dir).count { (n, m) -> ok(n) && SyncRules.clashOf(n) == null && !sent(dir + n, m) } } catch (e: IOException) { 0 }
    }
    private fun sent(path: List<String>, mark: String) = book.page(path.joinToString("/")).let { it.base != null && it.sent.isEmpty() && it.marks?.substringBefore('|') == mark }

    /** When [path] was last the same at the place; null while what's here isn't there yet. */
    fun sentAt(path: List<String>): Long? = try { own.marks(path.dropLast(1))[path.last()]?.let { m -> if (sent(path, m)) book.page(path.joinToString("/")).at else null } } catch (e: IOException) { null }

    fun deleted(path: List<String>) = engine(path).deleted(path)

    companion object {
        /** Whether [space] can be read at all: a picked folder whose card is out lists as an empty one. */
        fun alive(space: FileSpace) = (space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.readable() != false
        private const val TAG = "Joey64Sync"
        private const val PINNED = "pinned:"
        val SAVES = listOf(DataKind.Saves.dir)
        val TRANSFER = listOf(DataKind.Saves.dir, GameBoyFiles.COPY_DIR)
        val STATES = listOf(DataKind.States.dir)
    }
}
