package com.joeysretro.joey64.sync

import java.io.Closeable
import java.io.File
import java.io.IOException

/** One version of a save, for the question. [device]: null for this one, "" when it isn't known. */
data class SaveVersion(val device: String?, val at: Long, val sha: String)

/**
 * Keeps one file (a save, or a save state) the same here ([mine]) and at a shared place ([theirs]) by [SyncRules]. No save is
 * ever lost: a save another one takes the place of is in the backups first, read back there ([keep] throws when it can't be);
 * the new one is written beside the old and only takes its name while the old is still the one that was looked at; and only
 * then is it noted. Cut off anywhere, the next [look] finds both sides as they are and goes on from there.
 *
 * One at a time for a place. Blocks: never on the main thread.
 */
internal class SaveSync(
    private val mine: SyncPlace,
    private val theirs: SyncPlace,
    private val book: SyncBook,
    private val tmp: File,
    private val notes: DeviceNotes?,
    /** Puts [File], which holds a version of the save at this path, in the backups and reads it back. Throws when it isn't there. */
    private val keep: (path: List<String>, file: File, got: Got) -> Unit,
    /** Save states: one that another device played on from isn't kept as well, as a slot saved over on one device isn't. */
    private val linesDo: Boolean = false,
    /** The place going back to one of this save's older versions is asked about, unless another device says that one is in use. */
    private val asksOld: Boolean = false,
    /** Only for showing when both were last the same. */
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Why { Mine, Theirs, Offline }

    /** What a look found. Holds copies of both sides until it's closed. */
    inner class Look internal constructor(val path: List<String>, internal val a: Got?, internal val b: Got?, internal val fa: File, internal val fb: File,
                                          val move: SyncRules.Move, val why: Why?, val other: SaveVersion?, val coming: SaveVersion?,
                                          internal val clash: List<String>? = null, internal val line: List<String> = emptyList(), internal val reason: String? = null) : Closeable {
        val isClash get() = clash != null
        /** The place's file is there but isn't whole: still being copied, or damaged. */
        val unread get() = move == SyncRules.Move.Stay && why == Why.Theirs
        val own: SaveVersion? get() = a?.let { SaveVersion(null, it.at, it.sha) }
        internal val there: SaveVersion? get() = b?.let { SaveVersion(null, it.at, it.sha) }
        override fun close() { fa.delete(); fb.delete() }
        override fun toString() = "${path.last()}: $move${why?.let { " ($it: $reason)" } ?: ""}${if (clash != null) ", clash copy" else ""}${if (coming != null) ", a newer one is on its way" else ""}"
    }

    private fun temp() = File.createTempFile("sync-", ".tmp", tmp.apply { mkdirs() })
    private fun key(path: List<String>) = path.joinToString("/")

    /** Looks at both sides of [path]; changes nothing but what is known to be the same. Close it. */
    fun look(path: List<String>): Look {
        val fa = temp(); val fb = temp()
        try {
            val page = book.page(key(path))
            // One that came from another device has the time it was saved there, not the one it arrived.
            val a = try { mine.fetch(path, fa)?.let { if (it.sha == page.base && page.saved > 0) it.copy(at = page.saved) else it } } catch (e: IOException) { return stay(path, fa, fb, null, Why.Mine, e) }
            val b: Got?; val others: List<DeviceNote>
            try {
                val got = theirs.fetch(path, fb)
                others = notes?.others().orEmpty()
                b = got?.copy(at = version(got, path, others).at)
            } catch (e: PlaceOffline) { return stay(path, fa, fb, a, Why.Offline, e) } catch (e: IOException) { return stay(path, fa, fb, a, Why.Theirs, e) }
            // What the devices that have the place's save say came before it.
            val lines = b?.let { g -> others.mapNotNull { it.saves[key(path)] }.filter { it.sha == g.sha }.map { it.past } }.orEmpty()
            val move = SyncRules.decide(side(a), side(b), page.known()).let {
                // It replaced this device's save without having had it (two devices sent at once): that is a choice too. A
                // line of full length has lost its start, so it says nothing, unless this device had the place's save before its
                // own: then the place went back, and its notes with it.
                if (it == SyncRules.Move.Fetch && a != null && b != null && lines.isNotEmpty() && lines.none { l -> a.sha in l || l.size >= SyncBook.PAST && !(asksOld && b.sha in page.past) }) SyncRules.Move.Ask
                // Nobody says whose the place's save is, and a note that can't be read might: the player tells. A state's is kept.
                else if (it == SyncRules.Move.Fetch && asksOld && !linesDo && a != null && lines.isEmpty() && notes?.unread == true) SyncRules.Move.Ask
                else if (it == SyncRules.Move.Fetch && asksOld && a != null && b != null && b.sha in page.past && lines.isEmpty()) SyncRules.Move.Ask else it
            }
            // The program that keeps the folder the same had to choose, and this device's save lost: it is the clash copy.
            val lost = move == SyncRules.Move.Fetch && a != null && clashes(path).any { n -> temp().let { f -> try { theirs.fetch(path.dropLast(1) + n, f)?.sha == a.sha } catch (e: IOException) { false } finally { f.delete() } } }
            if (lost) return Look(path, a, b, fa, fb, SyncRules.Move.Ask, null, b?.let { version(it, path, others) }, null, line = lines.flatten())
            if (move == SyncRules.Move.Ask) return Look(path, a, b, fa, fb, move, null, b?.let { version(it, path, others) }, null, line = lines.flatten())
            val clash = clash(path, a, b, page, others)
            if (clash != null) return Look(path, a, clash.second, fa, clash.third, SyncRules.Move.Ask, null, version(clash.second, path, others), null, clash.first).also { if (clash.third != fb) fb.delete() }
            return Look(path, a, b, fa, fb, move, null, null, coming(path, a, b, page, others), line = lines.flatten())
        } catch (e: Throwable) { fa.delete(); fb.delete(); throw e }
    }

    private fun stay(path: List<String>, fa: File, fb: File, a: Got?, why: Why, e: IOException) =
        Look(path, a, null, fa, fb, SyncRules.Move.Stay, why, null, null, reason = e.message)
    private fun side(g: Got?) = if (g == null) SyncRules.Side.None else SyncRules.Side.Has(g.sha)

    private fun version(g: Got, path: List<String>, others: List<DeviceNote>): SaveVersion {
        others.firstOrNull { it.saves[key(path)]?.past.orEmpty().contains(g.sha) }?.let { old ->
            // One it had and has gone on from: whose it is, at the file's own time.
            if (others.none { it.saves[key(path)]?.sha == g.sha }) return SaveVersion(old.device, g.at, g.sha)
        }
        val by = others.firstOrNull { it.saves[key(path)]?.sha == g.sha }
        return SaveVersion(by?.device ?: "", by?.saves?.get(key(path))?.at ?: g.at, g.sha)
    }

    /**
     * A clash copy that holds a save neither side nor any device's line has, asked about once both sides agree or one simply
     * goes over: the choice is then between the save in use and that one. One that can't be read is left alone.
     */
    private fun clash(path: List<String>, a: Got?, b: Got?, page: SyncBook.Page, others: List<DeviceNote>): Triple<List<String>, Got, File>? {
        // First the two sides: with one still to go over, the next look sees to it.
        if (a == null || b == null || a.sha != b.sha) return null
        val known = page.past.toSet() + others.flatMap { it.saves[key(path)]?.past.orEmpty() } + setOfNotNull(a.sha, page.base)
        for (n in clashes(path)) {
            val f = temp()
            val got = try { theirs.fetch(path.dropLast(1) + n, f) } catch (e: IOException) { null }
            if (got != null && got.sha !in known) return Triple(path.dropLast(1) + n, got, f)
            f.delete()
        }
        return null
    }

    private fun clashes(path: List<String>): List<String> =
        try { theirs.names(path.dropLast(1)).filter { SyncRules.clashOf(it) == path.last() } } catch (e: IOException) { emptyList() }

    /** What both sides' files are marked with now; null when one of them isn't there or can't be told. */
    fun marks(path: List<String>, a: Map<String, String>, b: Map<String, String>): String? =
        a[path.last()]?.let { x -> b[path.last()]?.let { y -> "$x|$y" } }

    /** Whether [marks] are the ones both sides had when they were last read and the same: nothing to do, without reading either. */
    fun still(path: List<String>, marks: String?): Boolean = book.page(key(path)).let { marks != null && it.marks == marks && it.base != null && it.sent.isEmpty() && it.deleted == null }

    /** Both sides were the same with [marks] taken before they were read. */
    fun mark(path: List<String>, marks: String?) { val k = key(path); val p = book.page(k); if (marks != null && p.base != null && p.marks != marks) book.write(k, p.copy(marks = marks)) }

    /** Another device's note names a save that neither side has, nor ever had in this save's line. */
    private fun coming(path: List<String>, a: Got?, b: Got?, page: SyncBook.Page, others: List<DeviceNote>): SaveVersion? {
        val lines = others.associateWith { it.saves[key(path)] }
        val known = page.past.toSet() + page.sent + setOfNotNull(a?.sha, b?.sha, page.base, page.deleted, page.passed) + lines.values.flatMap { it?.past.orEmpty() }
        return lines.entries.filter { it.value != null && it.value!!.sha !in known }.maxByOrNull { it.value!!.at }
            ?.let { SaveVersion(it.key.device, it.value!!.at, it.value!!.sha) }
    }

    /** The player won't wait for [look]'s coming save: it isn't asked about again. When it comes, both are there to choose from. */
    fun pass(look: Look) { look.coming?.let { c -> val k = key(look.path); book.write(k, book.page(k).copy(passed = c.sha)) } }

    /**
     * Does what [look] found needs no question. True when both sides are the same now (or there's nothing to do); false
     * when one changed meanwhile or something failed: nothing was lost and the next look tells. [sendOnly]: during play,
     * when nothing comes in.
     */
    fun settle(look: Look, sendOnly: Boolean = false): Boolean {
        val k = key(look.path)
        return when (look.move) {
            SyncRules.Move.Nothing -> true
            SyncRules.Move.Note -> { same(k, look.a!!); true }
            SyncRules.Move.Send -> send(look, null)
            SyncRules.Move.SendKeeping -> { keep(look.path, look.fb, look.b!!); send(look, look.b.sha) }
            SyncRules.Move.Fetch -> if (sendOnly) false else fetch(look)
            SyncRules.Move.Ask, SyncRules.Move.Stay -> false
        }
    }

    /** The player's choice in an Ask: this device's save ([own]) or the other one. The one not chosen is in the backups first. */
    fun choose(look: Look, own: Boolean): Boolean {
        check(look.move == SyncRules.Move.Ask)
        val a = look.a!!; val b = look.b!!; val k = key(look.path)
        if (look.clash == null) {
            if (own) keep(look.path, look.fb, b)
            if (!(if (own) send(look, b.sha) else fetch(look))) return false
            // One of the two is in use on both sides now, the other in the backups: a clash copy that holds either can go.
            for (n in clashes(look.path)) {
                val f = temp(); val c = look.path.dropLast(1) + n
                try { theirs.fetch(c, f)?.let { if (it.sha == a.sha || it.sha == b.sha) theirs.remove(c, it) } } catch (_: IOException) { } finally { f.delete() }
            }
            return true
        }
        same(k, a)
        if (own) keep(look.path, look.fb, b)
        else {
            keep(look.path, look.fa, a)
            if (!mine.put(look.path, look.fb, b, a)) return false
            // From here this device's save is the chosen one, and the place still has the one it was the same as.
            tell(look.path, b, a.sha)
            if (!theirs.put(look.path, look.fb, b, a)) return false
            same(k, b, a.sha)
        }
        if (own) book.write(k, book.page(k).after(b.sha))
        if (own) tell(look.path, a, b.sha)
        // Kept, or in use on both sides now: its copy can go. One that can't is known from here on and never asked about again.
        try { theirs.remove(look.clash, b) } catch (_: IOException) { }
        return true
    }

    private fun send(look: Look, kept: String?): Boolean {
        val a = look.a!!; val k = key(look.path); val page = book.page(k)
        // Before it goes: cut off after it landed, the next look knows the place's copy as this device's own.
        // Too many undecided ones and nothing new goes until the place could be read and one is noted.
        if (a.sha !in page.sent && page.sent.size >= SENT_MOST) return false
        book.write(k, page.copy(sent = page.sent + a.sha))
        tell(look.path, a, look.b?.sha, kept)
        if (!theirs.put(look.path, look.fa, a, look.b)) return false
        same(k, a, look.b?.sha, kept)
        return true
    }

    private fun fetch(look: Look): Boolean {
        val b = look.b!!
        if (look.a != null && !(linesDo && look.a.sha in look.line)) keep(look.path, look.fa, look.a)
        if (!mine.put(look.path, look.fb, b, look.a)) return false
        same(key(look.path), b, *look.line.toTypedArray(), look.a?.sha)
        tell(look.path, b)
        return true
    }

    private fun same(k: String, now: Got, vararg before: String?) {
        val page = book.page(k)
        book.write(k, page.before(now.sha, page.base, *before).let { it.copy(base = now.sha, at = now(), saved = now.at, sent = emptySet(), deleted = null, passed = null, marks = null) })
    }

    /** This device's note says it has [now]. It goes before the save: another device then knows one is on its way. */
    private fun tell(path: List<String>, now: Got, vararg before: String?) {
        val k = key(path); val page = book.page(k)
        val past = page.before(now.sha, page.base, *page.sent.toTypedArray(), *before).past
        try { notes?.write(k, DeviceNote.Saved(now.sha, now.at, past)) } catch (e: PlaceOffline) { throw e }
    }

    /** The player deleted the save here: the place's copy stays there and doesn't come back by itself. */
    fun deleted(path: List<String>) { val k = key(path); val p = book.page(k); p.base?.let { book.write(k, p.copy(deleted = it)) } }

    companion object { const val SENT_MOST = 100 }
}
