package com.joeysretro.joey64.states

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.ImportStateBackup
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import java.io.File
import java.io.IOException
import java.util.Properties

/**
 * Saves by hand on their way to the data folder. Reading the slot's old state for Undo, packing the new one and writing
 * it took up to seconds before the player saw Saved; so the state goes as the core gave it into Joey64's own storage
 * first ([stage]), which is when it is saved, and [commit] does the rest on the commit thread.
 *
 * One folder per save, `files/slotsave/<save name>/<id>/`, ids counting up: `mem`, `achv`, `vru`, `wide`, `cheats`, `capture` (the frame
 * as the core drew it) or `picture.png`, and `info.properties`. It is built as `next-<id>` and renamed, so it is whole or
 * absent; the highest id of a slot is that slot everywhere until it is in the data folder. `undo-<id>` holds the save an
 * uncommitted one replaced, for Undo save state.
 *
 * [view] is the game's view lock: held while slots are read and while a commit puts files in place. [Shared.lock] is only
 * for moments, and [stage] takes only that one, so a save never waits for the data folder.
 *
 * Increment save state automatically ([stageNext]): the save takes the number after the highest one known, and the folder is
 * read again when it goes in. A number that is taken by then (another app, a sync, a changed card) is left alone and the
 * save moves on to the next free one ([moveOn]).
 */
internal class SlotSaves(
    private val space: FileSpace,
    private val game: String,
    private val dir: File,
    private val view: Any,
    private val shared: Shared,
    /** A capture as PNG, with the game's border at that moment. */
    private val encode: (ByteArray, IntArray?) -> ByteArray?,
    private val keepOld: (FileSpace, String) -> Boolean = ImportStateBackup::keep,
    private val stopping: () -> Boolean = { false },
    /** Lets go of a save that is in the folder, unless another folder was picked meanwhile (false). */
    private val letGo: (() -> Unit) -> Boolean = { it(); true },
    /** What the states folder holds, read now, or null when it can't be. */
    private val names: () -> List<String>? = { IncrementTarget.names(space) },
    /** An incremented save got another number, before anything can read it: from, to, and whether it is the last one made. */
    private val moved: (from: Int, to: Int, last: Boolean) -> Unit = { _, _, _ -> },
    /** Deletes the state at a path, so that Save sync knows it was meant to go. */
    private val deleting: (List<String>, () -> Boolean) -> Boolean = { _, delete -> delete() },
) {
    /** One game's, for the whole process: the game screen's and the commit thread's [SlotSaves] both use it. */
    class Shared {
        val lock = Any()
        /** What each slot's file in the data folder was when last looked at. */
        val seen = HashMap<Int, Print>()
        var seenAll = false
        /** What this process last put there itself. */
        val ours = HashMap<Int, Print>()
        var undo: Undo? = null
        /** Goes up with each change to the folder, so another instance's listing isn't trusted ([GameStates.fresh]). */
        @Volatile var changes = 0
        /** The numbered slots in the folder when last looked at and what went in since; null: not known. */
        var numbers: MutableSet<Int>? = null
        /** The last incremented save: its id and its slot now. */
        var last: Pair<Long, Int>? = null
        /** The save (id) the player was already told couldn't go in. */
        var told = 0L
        /** The names and pins of the states in the folder ([StateLabels]); null: not read yet. */
        var labels: MutableMap<Int, StateLabels.Label>? = null
    }

    /** A slot file's size and date; [size] below 0: no file. Dates within 2 s are the same (FAT keeps even seconds). */
    class Print(val size: Long, val modified: Long) {
        fun same(o: Print?) = o != null && size == o.size && (size < 0 || Math.abs(modified - o.modified) <= 2000)
        override fun toString() = "$size:$modified"
        companion object {
            val NONE = Print(-1, 0)
            fun of(s: String?): Print? {
                val p = s?.split(':') ?: return null
                return Print(p.getOrNull(0)?.toLongOrNull() ?: return null, p.getOrNull(1)?.toLongOrNull() ?: return null)
            }
        }
    }

    /** What the last save by hand wrote over: [prev], a save that was still staged, or the folder's own file once read. */
    class Undo(val owner: SlotSaves, val slot: Int, val id: Long, val prev: Staged?) {
        var read = false
        var state: ByteArray? = null
        var picture: ByteArray? = null
        var savedAt: Long? = null
        /** The name it had: it comes back with it. */
        var label: StateLabels.Label? = null
        fun at(slot: Int) = Undo(owner, slot, id, prev).also { it.read = read; it.state = state; it.picture = picture; it.savedAt = savedAt; it.label = label }
    }

    class Staged(val dir: File, val id: Long, val slot: Int, val savedAt: Long, val base: Print?, val trim: IntArray? = null,
        /** Its number was given by [stageNext]: it moves on when the number is taken. */
        val next: Boolean = false) {
        fun parts() = StateFormat.Parts(File(dir, MEM).readBytes(), bytes(ACHV), bytes(VRU), bytes(WIDE), bytes(CHEATS))
        fun capture() = bytes(CAPTURE)
        fun png(): ByteArray? = bytes(PICTURE)
        fun wide(): ByteArray? = bytes(WIDE)
        private fun bytes(name: String) = File(dir, name).takeIf { it.isFile }?.readBytes()
    }

    enum class Went { In, Failed, Stopping }

    /** How many bytes the last commit that failed needed. */
    @Volatile var need = 0L
        private set

    private fun path(name: String) = listOf(DataKind.States.dir, name)
    private fun name(slot: Int) = StateSlots.fileName(game, slot)
    private fun thumb(slot: Int) = StateSlots.thumbnailName(game, slot)

    // ---- what is staged ----

    /** The staged saves, the newest of each slot. */
    fun staged(): Map<Int, Staged> = all().associateBy { it.slot }
    fun staged(slot: Int): Staged? = all().lastOrNull { it.slot == slot }

    private fun all(): List<Staged> = allIn(dir)

    /**
     * The picture of [s] as PNG, made from its capture when the commit hasn't yet. The commit renames the PNG into place and
     * then deletes the capture, so when both reads miss, the PNG has come in between: it is read once more.
     */
    fun picture(s: Staged): ByteArray? = try { s.png() ?: (try { s.capture() } catch (e: java.io.FileNotFoundException) { null })?.let { encode(it, s.trim) }?.let { FramePicture.withShape(it, s.wide()) } ?: s.png() } catch (e: IOException) { null } catch (e: OutOfMemoryError) { null }

    // ---- saving ----

    /**
     * Keeps a save in Joey64's own storage. False when it can't be written whole; the slot is then as it was. From
     * true on it is [slot]'s save.
     */
    fun stage(slot: Int, mem: ByteArray, achv: ByteArray?, vru: ByteArray?, capture: ByteArray?, now: Long, trim: IntArray? = null, wide: ByteArray? = null,
              cheats: ByteArray? = null): Boolean =
        keep(slot, mem, achv, vru, capture, now, trim, wide, cheats) != null

    /**
     * [stage] into the slot after the highest one; that slot, or null when it can't be kept or there's no number. [kept] is
     * told the slot before a commit can move it on, and must not wait for anything.
     */
    fun stageNext(mem: ByteArray, achv: ByteArray?, vru: ByteArray?, capture: ByteArray?, now: Long, trim: IntArray? = null, wide: ByteArray? = null,
                  cheats: ByteArray? = null, kept: (Int) -> Unit = {}): Int? =
        keep(null, mem, achv, vru, capture, now, trim, wide, cheats, kept)

    /** The number [stageNext] would give now; null when the folder isn't known or the numbers are used up. */
    fun nextFree(): Int? = synchronized(shared.lock) { shared.numbers?.let { StateSlots.nextNumbered(it + staged().keys) } }

    /** Whether the folder's numbers are known. */
    fun known() = synchronized(shared.lock) { shared.numbers != null }

    /** Reads the folder's numbers. One that can't be read keeps what was known: a save checks again as it goes in. */
    fun lookAtNumbers() = synchronized(view) {
        val now = IncrementTarget.numbers(game, names())
        if (now != null) synchronized(shared.lock) { shared.numbers = now.toMutableSet() }
    }

    fun forgetNumbers() = synchronized(shared.lock) { shared.numbers = null; shared.last = null; shared.labels = null }

    private fun keep(into: Int?, mem: ByteArray, achv: ByteArray?, vru: ByteArray?, capture: ByteArray?, now: Long, trim: IntArray?, wide: ByteArray?,
                     cheats: ByteArray?, kept: (Int) -> Unit = {}): Int? {
        val id = maxOf(now, ((dir.listFiles() ?: emptyArray()).mapNotNull { idOf(it.name) }.maxOrNull() ?: 0L) + 1)
        val next = File(dir, "$NEXT$id")
        try {
            clear(next)
            if (!next.mkdirs()) throw IOException("can't make ${next.name}")
            File(next, MEM).writeBytes(mem)
            if (achv != null) File(next, ACHV).writeBytes(achv)
            if (vru != null) File(next, VRU).writeBytes(vru)
            if (wide != null) File(next, WIDE).writeBytes(wide)
            if (cheats != null) File(next, CHEATS).writeBytes(cheats)
            // The picture is extra: a save goes on without it.
            if (capture != null) try { File(next, CAPTURE).writeBytes(capture) } catch (e: IOException) { File(next, CAPTURE).delete() }
            return synchronized(shared.lock) {
                val slot = into ?: nextFree()
                if (slot == null) { clear(next); return null }
                val prev = staged(slot)
                // The folder's file is as it was before a save still staged; else as last seen.
                val base = if (into == null) Print.NONE else if (prev != null) prev.base else shared.seen[slot] ?: if (shared.seenAll) Print.NONE else null
                val p = Properties().apply {
                    setProperty("slot", "$slot"); setProperty("saved_at", "$now"); setProperty("size", "${mem.size}")
                    if (base != null) setProperty("base", "$base")
                    if (into == null) setProperty("next", "1")
                    // The game may be gone when the picture is made.
                    if (trim != null) setProperty("trim", trim.joinToString(","))
                }
                File(next, INFO).outputStream().use { p.store(it, null) }
                val to = File(dir, "$id")
                if (!next.renameTo(to)) throw IOException("can't rename ${next.name}")
                replaced(slot, id, prev)
                if (into == null) { shared.last = id to slot; kept(slot) }
                slot
            }
        } catch (e: IOException) {
            JLog.e(TAG, "can't stage slot ${into ?: "after the newest"}: $e")
            clear(next)
            return null
        }
    }

    /** Save [id] took [slot]'s place: what Undo goes back to is [prev], or the folder's file. Under [Shared.lock]. */
    private fun replaced(slot: Int, id: Long, prev: Staged?) {
        dropUndo()
        val kept = prev?.let { File(dir, "$UNDO${it.id}").let { to -> if (it.dir.renameTo(to)) Staged(to, it.id, slot, it.savedAt, it.base, it.trim, it.next) else null } }
        for (s in all()) if (s.slot == slot && s.id < id) clear(s.dir)
        shared.undo = if (prev != null && kept == null) null else Undo(this, slot, id, kept)
    }

    private fun dropUndo() {
        shared.undo?.prev?.let { clear(it.dir) }
        shared.undo = null
    }

    /** [GameStates] wrote [slot] straight to the data folder (own storage was full); [state] null: the slot was empty. */
    fun wroteDirect(slot: Int, state: ByteArray?, picture: ByteArray?, savedAt: Long?, known: Boolean, label: StateLabels.Label? = null) = synchronized(view) {
        synchronized(shared.lock) {
            val prev = staged(slot)
            val id = (prev?.id ?: 0L) + 1
            replaced(slot, id, prev)
            if (prev == null) shared.undo = if (!known) null else Undo(this, slot, id, null).also { it.read = true; it.state = state; it.picture = picture; it.savedAt = savedAt; it.label = label }
        }
        dropLabel(slot)
        wrote(slot)
    }

    /** [slot], an incremented save, was written straight to the folder. */
    fun wroteNext(slot: Int) = synchronized(shared.lock) { shared.last = 0L to slot }

    /** The slot of the last incremented save, or null. */
    fun lastSlot(): Int? = synchronized(shared.lock) { shared.last?.second }

    /** [slot]'s file was deleted from the folder. */
    fun removed(slot: Int) {
        synchronized(shared.lock) {
            shared.numbers?.remove(slot)
            if (shared.undo?.slot == slot) dropUndo()
        }
        dropLabel(slot)
    }

    // ---- names and pins ----

    /** The names and pins of the states in the folder, read once; [again]: read now. Under [view]. A slot with a staged save has none. */
    fun labels(again: Boolean = false): Map<Int, StateLabels.Label> {
        val known = synchronized(shared.lock) { shared.labels?.toMap() }.takeIf { !again && it?.values?.any { l -> l.unknown } != true } ?: run {
            val sizes = synchronized(shared.lock) { if (shared.seenAll) shared.seen.mapValues { it.value.size } else null }
                ?: space.listKnown(listOf(DataKind.States.dir))?.mapNotNull { e -> StateSlots.slotOf(game, e.name)?.let { it to e.size } }?.toMap()
                // Not read, so not kept either.
                ?: return emptyMap()
            StateLabels.all(space, game, sizes.filterValues { it >= 0 }).also { synchronized(shared.lock) { shared.labels = it.toMutableMap() } }
        }
        return if (known.isEmpty()) known else known - staged().keys
    }

    /**
     * Whether the state in the folder's [slot] must stay: pinned, or it can't be told. Read now, for whatever is about to
     * replace or delete it. [known]: there is a state, so one that isn't seen now can't be told either. Under [view].
     */
    fun held(slot: Int, known: Boolean = false): Boolean = labelNow(slot, known)?.held == true

    private fun labelNow(slot: Int, known: Boolean = false): StateLabels.Label? {
        val now = look(slot)
        if (now.size < 0) return if (known) StateLabels.UNKNOWN else null
        space.invalidateListing(StateLabels.DIR)
        val label = StateLabels.read(space, game, slot, now.size)
        synchronized(shared.lock) { shared.labels?.let { if (label == null) it.remove(slot) else it[slot] = label } }
        return label
    }

    /** Gives the state in [slot] this label; false when there's no state in the folder or it can't be written. Under [view]. */
    fun label(slot: Int, to: StateLabels.Label): Boolean {
        val now = look(slot)
        if (staged(slot) != null || now.size < 0 || !StateLabels.write(space, game, slot, now.size, to)) return false
        synchronized(shared.lock) {
            shared.labels?.let { if (to.empty) it.remove(slot) else it[slot] = to }
            // Undo would write over a pinned state.
            if (to.pinned && shared.undo?.slot == slot) dropUndo()
        }
        return true
    }

    /** Another state is in [slot] now, or none. */
    private fun dropLabel(slot: Int) {
        if (synchronized(shared.lock) { shared.labels?.containsKey(slot) } == false) return
        if (!StateLabels.drop(space, game, slot)) JLog.w(TAG, "the old label of ${StateSlots.logName(slot)} couldn't be deleted")
        synchronized(shared.lock) { shared.labels?.remove(slot) }
    }

    /** The numbered slots known to be taken, without reading the folder; null when they aren't known. */
    fun taken(): Set<Int>? = synchronized(shared.lock) { shared.numbers?.let { it + staged().keys } }

    // ---- into the data folder ----

    /** Every staged save, oldest first. The caller holds the game's lock, so commits never overlap. */
    fun commitAll(failed: (slot: Int, need: Long) -> Unit = { _, _ -> }): Boolean {
        var ok = true
        // Looked up again each time: one that moved on can have moved those after it.
        for (id in staged().values.map { it.id }.sorted()) {
            val s = staged().values.firstOrNull { it.id == id } ?: continue
            when (commit(s)) {
                Went.In -> Unit
                Went.Stopping -> return false
                Went.Failed -> {
                    ok = false
                    val tell = synchronized(shared.lock) {
                        staged().values.firstOrNull { it.id == id && shared.told != id }?.slot.also { if (it != null) shared.told = id }
                    }
                    if (tell != null) failed(tell, need)
                }
            }
        }
        return ok
    }

    /** Whether [s] is still its slot's save (not replaced, undone or deleted meanwhile). */
    private fun current(s: Staged) = synchronized(shared.lock) { staged(s.slot)?.id == s.id }

    fun commit(s: Staged): Went {
        val name = name(s.slot)
        val thumb = thumb(s.slot)
        val t0 = System.nanoTime()
        need = 0
        try {
            val png = picture(s)
            // Kept made, so the slot lists don't make it again.
            if (png != null && s.png() == null) try {
                File(s.dir, "$PICTURE.part").writeBytes(png)
                if (File(s.dir, "$PICTURE.part").renameTo(File(s.dir, PICTURE))) File(s.dir, CAPTURE).delete()
            } catch (e: IOException) { }
            val bytes = s.parts().let { StateFormat.wrap(it.mem, it.achv, vru = it.vru, wide = it.wide, cheats = it.cheats) }
            val packMs = ms(t0)
            space.invalidateListing(listOf(DataKind.States.dir))
            var in_ = false
            if (s.next) {
                val numbers = IncrementTarget.numbers(game, names()) ?: throw IOException("can't tell which slots are free")
                if (s.slot in numbers || look(s.slot).size >= 0) {
                    // Ours already, when the process ended before the staged one went.
                    if (look(s.slot).size >= 0 && readWhole(name)?.contentEquals(bytes) == true) in_ = true
                    else return moveOn(s, numbers)
                }
            }
            val there = look(s.slot)
            // Pinned since, or it couldn't be told as the save was taken (the folder was out of reach): it goes to another slot.
            val label = if (in_ || s.next) null else synchronized(view) { labelNow(s.slot) }
            if (label?.held == true) {
                if (readWhole(name)?.contentEquals(bytes) == true) in_ = true
                else if (label.unknown) throw IOException("can't tell whether $name is pinned")
                else return moveOn(s, IncrementTarget.numbers(game, names()) ?: throw IOException("can't tell which slots are free"))
            }
            if (!in_ && there.size >= 0 && !there.same(s.base) && !there.same(synchronized(shared.lock) { shared.ours[s.slot] })) {
                // Not the file this save was made over. Ours already, when the process ended before the staged one went.
                if (readWhole(name)?.contentEquals(bytes) == true) in_ = true
                else if (!keepOld(space, name)) throw IOException("$name changed since the save and can't be kept")
                else JLog.i(TAG, "$name changed in the data folder since the save (${s.base} to $there): kept in ${DataKind.Backups.dir}")
            }
            readForUndo(s)
            need = bytes.size.toLong() + (png?.size ?: 0)
            if (!in_) writePart(name, bytes)
            val pictureThere = png != null && try { space.openWrite(path(thumb + PICTURE_NEXT)).use { it.write(png) }; true } catch (e: IOException) {
                JLog.e(TAG, "slot ${s.slot}: can't write its picture: $e"); false
            }
            val writeMs = ms(t0) - packMs
            val placed = synchronized(view) {
                if (stopping()) return Went.Stopping
                if (!current(s)) { dropParts(s.slot); return Went.In }
                if (!in_) {
                    val then = look(s.slot)
                    // Taken while this one was written: the next try gives it another number.
                    if (s.next && then.size >= 0) { dropParts(s.slot); return@synchronized false }
                    if (!then.same(there)) throw IOException("$name changed while it was being replaced")
                    if (synchronized(shared.lock) { shared.labels?.get(s.slot) }?.held == true) throw IOException("$name was pinned while it was being replaced")
                    place(name, bytes)
                }
                runCatching { space.delete(path(thumb)) }
                if (pictureThere) runCatching { space.rename(path(thumb + PICTURE_NEXT), thumb) }
                space.setModified(path(name), s.savedAt)
                if (pictureThere) space.setModified(path(thumb), s.savedAt)
                if (!in_) dropLabel(s.slot)
                wrote(s.slot)
                if (!letGo { synchronized(shared.lock) { clear(s.dir) } }) return Went.Stopping
                true
            }
            if (!placed) return commit(s)
            need = 0
            JLog.i(TAG, "saved $name: ${bytes.size} written, picture ${png?.size ?: 0}; behind the game ${ms(t0)} ms (picture and packing $packMs, undo copy and writing $writeMs)")
            return Went.In
        } catch (e: Throwable) {
            if (e !is Exception && e !is OutOfMemoryError) throw e
            if (!current(s)) return Went.In
            JLog.e(TAG, "slot ${s.slot} can't go in the data folder yet, kept: $e")
            runCatching { dropParts(s.slot) }
            return Went.Failed
        }
    }

    /**
     * The number of [s] is taken in the folder ([inFolder]: the numbers there): it gets the next free one, and incremented
     * saves made after it that are still staged stay after it. Then it goes in.
     */
    private fun moveOn(s: Staged, inFolder: Set<Int>): Went {
        var free = StateSlots.nextNumbered(inFolder + s.slot) ?: throw IOException("no free slot after ${s.slot}")
        // A folder whose listing leaves files out: asked for by name.
        while (look(free).size >= 0) { free++; if (free > StateSlots.SLOT_MAX) throw IOException("no free slot") }
        val now = synchronized(shared.lock) {
            if (!current(s)) return Went.In
            val all = staged().values
            val later = all.filter { it.next && it.id > s.id }.sortedBy { it.id }
            var n = maxOf(free, (all.filter { it.id != s.id && it !in later }.maxOfOrNull { it.slot } ?: 0) + 1)
            val to = ArrayList<Pair<Staged, Int>>()
            to += s to n
            for (o in later) { n = maxOf(n + 1, o.slot); to += o to n }
            if (n > StateSlots.SLOT_MAX) throw IOException("no free slot after ${s.slot}")
            shared.numbers = inFolder.toMutableSet()
            // The highest first, so no two ever have the same number, also when the process ends in between.
            for ((o, slot) in to.reversed()) if (slot != o.slot) {
                relabel(o.dir, slot)
                shared.undo?.takeIf { it.id == o.id }?.let { u ->
                    shared.undo = u.at(slot)
                }
                val last = shared.last?.first == o.id
                if (last) shared.last = o.id to slot
                JLog.i(TAG, "${StateSlots.logName(o.slot)} is taken in the data folder: the save goes to ${StateSlots.logName(slot)}")
                moved(o.slot, slot, last)
            }
            all().first { it.id == s.id }
        }
        return commit(now)
    }

    private fun relabel(d: File, slot: Int) {
        val p = Properties()
        File(d, INFO).inputStream().use { p.load(it) }
        p.setProperty("slot", "$slot")
        val part = File(d, "$INFO.part")
        part.outputStream().use { p.store(it, null) }
        if (!part.renameTo(File(d, INFO))) throw IOException("can't renumber ${d.name}")
    }

    private fun ms(from: Long) = (System.nanoTime() - from) / 1_000_000

    private fun readForUndo(s: Staged) {
        val u = synchronized(shared.lock) { shared.undo }?.takeIf { it.id == s.id && it.prev == null } ?: return
        val state = readWhole(name(s.slot))
        val picture = try { space.openRead(path(thumb(s.slot)))?.use { it.readBytes() } } catch (e: IOException) { null }
        val at = if (state == null) null else space.entry(path(name(s.slot)))?.modified
        val label = if (state == null) null else synchronized(view) { shared.labels?.get(s.slot) ?: StateLabels.read(space, game, s.slot, state.size.toLong()) }
        // A file that was there and can't be read now isn't an empty slot (the card is out): Undo then has nothing, where
        // taking it for empty would delete the older save.
        synchronized(shared.lock) { u.state = state; u.picture = picture; u.savedAt = at; u.label = label; u.read = state != null || (s.base?.size ?: 0) < 0 }
    }

    // ---- Undo save state ----

    /** The slot Undo save state would put back and when its save before was from (null: empty); null with nothing to undo. */
    fun undoPending(): Pair<Int, Long?>? = synchronized(view) {
        val u = synchronized(shared.lock) { shared.undo } ?: return null
        u.slot to when { u.prev != null -> u.prev.savedAt; u.read -> u.savedAt; else -> look(u.slot).takeIf { it.size >= 0 }?.modified }
    }

    /** Puts it back; null with nothing to undo or when it can't. One put back as staged still has to be committed. */
    fun undo(): Pair<Int, Long?>? = synchronized(view) {
        val u = synchronized(shared.lock) { shared.undo } ?: return null
        val cur = staged(u.slot)
        val name = name(u.slot)
        val thumb = thumb(u.slot)
        try {
            val at: Long?
            if (u.prev != null) {
                synchronized(shared.lock) {
                    // The save it goes back to first, so a cut here leaves one of the two, never neither.
                    val to = File(dir, "${(cur?.id ?: u.id) + 1}")
                    if (!u.prev.dir.renameTo(to)) throw IOException("can't put the staged save back")
                    if (cur != null) clear(cur.dir)
                }
                at = u.prev.savedAt
            } else if (cur?.id == u.id) {
                // Not in the folder yet: what was there still is.
                at = look(u.slot).takeIf { it.size >= 0 }?.modified
                synchronized(shared.lock) { clear(cur.dir) }
            } else {
                if (!u.read) return null
                val state = u.state
                if (state == null) { deleting(path(name)) { space.delete(path(name)) && !space.exists(path(name)) }; space.delete(path(thumb)) }
                else {
                    writePart(name, state); place(name, state)
                    val picture = u.picture
                    if (picture != null) { writePart(thumb, picture); place(thumb, picture) } else space.delete(path(thumb))
                    u.savedAt?.let { space.setModified(path(name), it); if (picture != null) space.setModified(path(thumb), it) }
                }
                at = u.savedAt
                dropLabel(u.slot)
                wrote(u.slot)
                // Its name and pin belong to it: one that can't be written leaves the undo there to ask for again.
                val was = u.label
                if (was != null && !label(u.slot, was) && !label(u.slot, was)) throw IOException("its name can't be put back")
            }
            synchronized(shared.lock) { shared.undo = null }
            u.slot to at
        } catch (e: Exception) {
            JLog.e(TAG, "undo save: can't put ${StateSlots.logName(u.slot)} back: $e"); null
        }
    }

    // ---- the game opening and closing, slots going ----

    /** This game screen closed: what it kept for Undo goes, not a later one's. */
    fun closed() = synchronized(shared.lock) { if (shared.undo?.owner === this) dropUndo() }

    /** A game starts: nothing to undo from before. */
    fun forgetUndo() = synchronized(shared.lock) {
        dropUndo()
        for (f in dir.listFiles() ?: emptyArray()) if (f.name.startsWith(UNDO) || f.name.startsWith(NEXT)) clear(f)
    }

    /** Notes what the slots' files are now, so a save can tell when one changed after it. */
    fun lookAtAll(entries: Map<String, com.joeysretro.joey64.launcher.storage.SpaceEntry>) {
        val now = entries.values.mapNotNull { e -> StateSlots.slotOf(game, e.name)?.let { it to Print(e.size, e.modified) } }
        synchronized(shared.lock) { shared.seen.clear(); shared.seen.putAll(now); shared.seenAll = true }
    }

    /** [slot] is being deleted: its staged save goes. Under [view]. */
    fun drop(slot: Int) = synchronized(shared.lock) { for (s in all()) if (s.slot == slot) clear(s.dir) }

    // ---- files ----

    private fun look(slot: Int): Print = space.entry(path(name(slot)))?.let { Print(it.size, it.modified) } ?: Print.NONE

    /** The slot's file is ours now. */
    fun wrote(slot: Int) {
        space.invalidateListing(listOf(DataKind.States.dir))
        val now = look(slot)
        synchronized(shared.lock) {
            shared.ours[slot] = now; shared.seen[slot] = now; shared.changes++
            shared.numbers?.let { if (now.size >= 0) it += slot else it -= slot }
        }
    }

    private fun writePart(name: String, bytes: ByteArray) {
        space.openWrite(path("$name.part")).use { it.write(bytes) }
        space.invalidateListing(listOf(DataKind.States.dir))
        val size = space.entry(path("$name.part"))?.size
        if (size != bytes.size.toLong()) throw IOException("$name.part is $size bytes, not ${bytes.size}")
    }

    /**
     * `<name>.part` takes [name]'s place; the old file goes only once the new one reads back as [bytes] (a rename can cut or
     * change a file and still say it worked), else it's put back.
     */
    private fun place(name: String, bytes: ByteArray) {
        // Only `.old` is there after a write cut off half way: it stays until the new one is in.
        if (space.exists(path(name))) {
            space.delete(path("$name.old"))
            if (!space.rename(path(name), "$name.old")) throw IOException("can't move the old $name aside")
        }
        if (!space.rename(path("$name.part"), name)) {
            space.rename(path("$name.old"), name)
            throw IOException("can't put $name in place")
        }
        space.invalidateListing(listOf(DataKind.States.dir))
        val there = SaveCheck.readBack(space, path(name), SaveCheck.Sum.of(bytes))
        if (there != SaveCheck.Answer.Whole) {
            if (space.delete(path(name))) space.rename(path("$name.old"), name)
            throw IOException("$name doesn't read back in place as the ${bytes.size} bytes written: $there")
        }
        space.delete(path("$name.old"))
    }

    private fun dropParts(slot: Int) { space.delete(path(name(slot) + ".part")); space.delete(path(thumb(slot) + PICTURE_NEXT)) }

    private fun readWhole(name: String): ByteArray? =
        (space.openRead(path(name)) ?: space.openRead(path("$name.old")))?.use { it.readBytes() }

    companion object {
        private const val TAG = "Joey64States"
        const val DIR = "slotsave"
        private const val NEXT = "next-"
        private const val UNDO = "undo-"
        private const val MEM = "mem"
        private const val ACHV = "achv"
        private const val VRU = "vru"
        private const val WIDE = "wide"
        private const val CHEATS = "cheats"
        private const val CAPTURE = "capture"
        private const val PICTURE = "picture.png"
        private const val INFO = "info.properties"
        private const val PICTURE_NEXT = ".next"

        private fun idOf(name: String) = name.removePrefix(NEXT).removePrefix(UNDO).toLongOrNull()

        /** The save names with a save staged. */
        fun waitingIn(root: File): List<String> = (root.listFiles() ?: emptyArray()).filter { allIn(it).isNotEmpty() }.map { it.name }

        /** What a process that ended left half made or only for its Undo. */
        fun sweep(root: File) {
            for (g in root.listFiles() ?: emptyArray()) {
                for (f in g.listFiles() ?: emptyArray()) if (f.name.startsWith(NEXT) || f.name.startsWith(UNDO)) clear(f)
                g.delete()
            }
        }

        /** Oldest first. */
        fun allIn(dir: File): List<Staged> = (dir.listFiles() ?: emptyArray()).mapNotNull(::read).sortedBy { it.id }

        private fun read(d: File): Staged? {
            val id = d.name.toLongOrNull() ?: return null
            val p = Properties()
            try { File(d, INFO).inputStream().use { p.load(it) } } catch (e: IOException) { return null }
            val slot = p.getProperty("slot")?.toIntOrNull() ?: return null
            val at = p.getProperty("saved_at")?.toLongOrNull() ?: return null
            // Power lost before the bytes reached the storage: shorter than it was, so not a save.
            if (File(d, MEM).length() != p.getProperty("size")?.toLongOrNull()) return null
            return Staged(d, id, slot, at, Print.of(p.getProperty("base")),
                p.getProperty("trim")?.split(',')?.mapNotNull { it.toIntOrNull() }?.toIntArray(), p.getProperty("next") != null)
        }

        /** The info first, so a cut-off clear leaves nothing that reads as a save. */
        private fun clear(d: File) {
            File(d, INFO).delete()
            for (f in d.listFiles() ?: emptyArray()) f.delete()
            d.delete()
        }
    }
}
