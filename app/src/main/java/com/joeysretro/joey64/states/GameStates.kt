package com.joeysretro.joey64.states

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.launcher.storage.raw
import java.io.File
import java.io.IOException
import java.util.Properties

/**
 * The running game's save states (plan, Phase 3), in Joey64's `states/` folder under RetroArch's
 * names ([StateSlots]), so imported RetroArch states load and ours can go back. Every call here
 * blocks (the core's data is ~10-20 MB before compression): call it off the main thread.
 *
 * Note: the data folder is always Joey64's own storage for now, like the saves the core writes to
 * `files/saves` (DataFolder's note). This goes through [FileSpace], so a picked folder only
 * changes which [DataFolder] it is given.
 */
class GameStates(
    context: Context,
    /** The ROM's file name without extension, as the save is named ([saveNameOf]). */
    val saveName: String,
    private val space: FileSpace = com.joeysretro.joey64.launcher.storage.DataFolders.current(context).space,
) {
    private val recoveryDir = Recovery.dirOf(context, saveName)
    private val appContext = context.applicationContext
    /** A quit save waiting to go into the data folder ([writeQuit], [commitStaged]). */
    private val stagedDir = QuitStage.dirOf(context, saveName)
    /** Earlier quit saves of this game still staged behind it ([QuitStage.replace]). */
    private val olderDir = QuitStage.olderOf(context, saveName)

    /** This game's staged quit saves, newest first. */
    private fun staged() = QuitStage.all(stagedDir, olderDir)

    private val shared = sharedOf(saveName)
    /** The data folder [space] is in. Another can be picked while a commit waits: what waits then goes there. */
    private val tree = (space.raw() as? TreeSpace)?.treeUri?.toString()
    private fun letGo(taken: () -> Unit) = com.joeysretro.joey64.launcher.storage.DataFolders.ifStill(appContext, tree, taken).also {
        if (!it) JLog.i(TAG, "$saveName: another data folder was picked meanwhile, the save goes in there")
    }
    private fun left() = com.joeysretro.joey64.launcher.storage.DataFolders.treeUri(appContext) != tree
    /** Saves by hand on their way to the data folder: until they're there, they are their slots ([SlotSaves]). */
    private val slots = SlotSaves(space, saveName, File(File(context.filesDir, SlotSaves.DIR), saveName), viewLock(saveName), shared,
        { capture, trim -> FramePicture.encodePng(capture, PICTURE_MAX_WIDTH, trim) }, stopping = { stopping || left() }, letGo = ::letGo,
        deleting = { p, delete -> com.joeysretro.joey64.sync.SyncCenter.deleting(appContext, p, delete) },
        moved = { from, to, last ->
            // The slot in use goes with it here, before a load could read the other save that has the number.
            val prefs = appContext.getSharedPreferences(SLOT_PREFS, Context.MODE_PRIVATE)
            if (prefs.getInt(SLOT_KEY + saveName, 1) == from) prefs.edit().putInt(SLOT_KEY + saveName, to).apply()
            if (last) onSaveMoved?.invoke(saveName, to)
        })

    private fun path(name: String) = listOf(DataKind.States.dir, name)

    /** The changes to the folder this one's listing knows of: another instance's commit made it stale. */
    private var listedAt = shared.changes
    private fun fresh() {
        val now = shared.changes
        if (now != listedAt) { space.invalidateListing(listOf(DataKind.States.dir)); listedAt = now }
    }

    /** The game screen opened with this game: nothing to undo yet, and the slots are looked at behind it. */
    fun opened() {
        slots.forgetUndo()
        slots.forgetNumbers()
        committer.execute { try { synchronized(viewLock(saveName)) { listed() } } catch (e: Exception) { JLog.w(TAG, "slots of $saveName: $e") } }
        lookAgain()
    }

    /** Reads which numbered slots there are, behind the game, for [saveNext] (the game opened, or came back to the front). */
    fun lookAgain() = committer.execute { try { slots.lookAtNumbers() } catch (e: Exception) { JLog.w(TAG, "numbered slots of $saveName: $e") } }

    /** Reads the folder's numbers now when they aren't known (not on the main thread). */
    fun findNumbers() { if (!slots.known()) try { slots.lookAtNumbers() } catch (e: Exception) { JLog.w(TAG, "numbered slots of $saveName: $e") } }

    /** The slot [saveNext] would give now; null until the folder's numbers are known. */
    fun nextSlot(): Int? = slots.nextFree()

    /** The game screen closed: Undo save state's copy goes. */
    fun closed() = slots.closed()

    /** Waits for this game's quit save still being written ([writeLater]), so what's read here is the newest. */
    private fun settled() { awaitWrites(saveName, WRITE_WAIT_MS) }

    fun exists(slot: Int): Boolean {
        settled()
        return synchronized(viewLock(saveName)) {
            fresh()
            val from = shownFrom(slot, staged())
            when {
                slots.staged(slot) != null -> true
                from == NONE -> false
                from <= STAGED -> true
                else -> space.exists(path(StateSlots.fileName(saveName, from)))
            }
        }
    }

    /**
     * Where [slot] is read from now: while a quit save waits in [stagedDir] the folder's Auto is about to become Auto
     * 2 and so on, so the slots are shown as they'll be once it's in ([folderSlotWhileStaged]); [STAGED] - i is
     * [st]'s i-th (newest first). Call under [viewLock].
     */
    private fun shownFrom(slot: Int, st: List<Pair<File, QuitStage.Staged>>): Int =
        if (st.isEmpty()) slot else folderSlotWhileStaged(slot, st[0].second.keep, st.size)

    // ---- Undo load state / Undo save state (mockup 2026-11-08, scratchpad build_undo.py) ----
    // One of each, in memory, until the game closes. Undo load: where the game was just before the last
    // load by hand. Undo save: the slot's file, picture and date just before the last save wrote over it.

    private class UndoLoad(val slot: Int, val mem: ByteArray, val achv: ByteArray?, val vru: ByteArray?, val wide: ByteArray?, val cheats: ByteArray?,
        val hold: RecoveryHold.Before)
    internal class UndoSave(val slot: Int, val state: ByteArray?, val picture: ByteArray?, val savedAt: Long?, val label: StateLabels.Label? = null)
    @Volatile private var undoLoad: UndoLoad? = null

    /** What Undo save state put back: the slot, and when its old save was from (null: the slot was empty). */
    class UndoneSave(val slot: Int, val savedAt: Long?)

    // The Save state / Load state windows' undo rows (undomenu2 mockup 2026-11-23): shown only with something to undo.
    /** The slot Undo load state goes back to before, or null with nothing to undo. */
    fun undoLoadSlot(): Int? = undoLoad?.slot
    /** What Undo save state would put back (the slot, its old save's date or null when it was empty), or null with nothing to undo. */
    fun undoSavePending(): UndoneSave? = slots.undoPending()?.let { UndoneSave(it.first, it.second) }

    /** Goes back to just before the last load by hand: the slot that load was from, or null with nothing to undo. */
    fun undoLoad(): Int? {
        val u = undoLoad ?: return null
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { JLog.w(TAG, "undo load: refused, Hardcore"); return null }
        val ok = give(u.mem, u.achv, u.vru, u.wide, u.cheats, false)
        if (!ok) { JLog.e(TAG, "undo load: FAILED"); return null }
        undoLoad = null
        recoveryHold.undone(u.hold)
        JLog.i(TAG, "undo load: back to before ${StateSlots.logName(u.slot)} was loaded" + if (recoveryHold.failed) ", where the state asked for at start hadn't loaded" else "")
        return u.slot
    }

    /** Puts the slot the last save wrote over back as it was, or null with nothing to undo. */
    fun undoSave(): UndoneSave? {
        val (slot, at) = slots.undo() ?: return null
        // A save that was itself still on its way goes to the data folder again.
        commitLater(appContext, saveName)
        JLog.i(TAG, "undo save: ${StateSlots.logName(slot)} back to " + (at?.toString() ?: "empty"))
        return UndoneSave(slot, at)
    }

    /** How many bytes the last save or screenshot that couldn't be written needed (Not enough space to save); 0 after one that was. */
    @Volatile var failedNeed = 0L
        private set

    /**
     * Saves the game as it is now into [slot]. False if the core's state couldn't be taken or written. [taken] runs
     * once the moment is taken, before anything is written: the game can go on from then (the pause menu closes).
     * True once Joey64's own storage has it whole ([SlotSaves.stage]); packing it and the data folder come after, on the
     * commit thread. With no room there it goes straight to the data folder, as before.
     */
    fun save(slot: Int, taken: () -> Unit = {}): Boolean {
        failedNeed = 0
        if (pinned(slot)) { JLog.w(TAG, "${StateSlots.logName(slot)} is pinned: not saved over"); return false }
        val t0 = SystemClock.elapsedRealtime()
        val shot = take(slot) ?: return false
        taken()
        val t1 = SystemClock.elapsedRealtime()
        if (!StateSlots.isAuto(slot) && slots.stage(slot, shot.data, shot.achv, shot.vru, shot.capture, System.currentTimeMillis(), shot.trim, shot.wide, shot.cheats)) {
            JLog.i(TAG, "${StateSlots.logName(slot)} saved: ${shot.data.size} bytes, taking it ${shot.tookMs} ms, keeping it ${SystemClock.elapsedRealtime() - t1} ms, all ${SystemClock.elapsedRealtime() - t0} ms")
            commitLater(appContext, saveName)
            return true
        }
        return synchronized(gameLock(saveName)) {
            if (!StateSlots.isAuto(slot) && synchronized(viewLock(saveName)) { slots.held(slot) }) { JLog.w(TAG, "${StateSlots.logName(slot)} is pinned, or can't be told: not saved over"); false }
            else write(slot, shot)
        }
    }

    /**
     * One moment of the game, taken before anything is written: the core's state, its achievements' progress, its
     * picture as the core drew it (made a PNG while the state is written, [write]).
     */
    class Shot internal constructor(internal val data: ByteArray, internal val achv: ByteArray?, internal val capture: ByteArray?,
        internal val tookMs: Long, internal val vru: ByteArray? = null, internal val trim: IntArray? = null, internal val wide: ByteArray? = null,
        internal val cheats: ByteArray? = null)

    // Only what must be the same moment happens here: the state and the frame it holds (~25 ms on the Thor). Undo's
    // copy of the slot and the picture's PNG moved to [write] (2026-11-14, : with
    // them here a save held the game 0.2-0.4 s on the Thor at 4x).
    private fun take(slot: Int): Shot? {
        val t0 = SystemClock.elapsedRealtime()
        val data = NativeBridge.saveState(TIMEOUT_MS) ?: return null.also { JLog.e(TAG, "slot $slot: the core gave no state") }
        val achv = NativeBridge.stateProgress()
        val vru = NativeBridge.stateVru()
        val wide = NativeBridge.stateWide()
        val cheats = NativeBridge.stateCheats()
        // The same moment's picture (the game is paused or between frames, so it's the frame the state holds).
        val capture = NativeBridge.captureFrame(2000)
        return Shot(data, achv, capture, SystemClock.elapsedRealtime() - t0, vru, FramePicture.trimNow(), wide, cheats)
    }

    /**
     * Writes [shot] as [slot]'s state and picture, each whole or not at all. [aside]: under the slot's names plus
     * [ASIDE], for [saveQuit] to put in place once the slot is free.
     */
    private fun write(slot: Int, shot: Shot, aside: Boolean = false): Boolean {
        val t1 = SystemClock.elapsedRealtime()
        val end = if (aside) ASIDE else ""
        val name = StateSlots.fileName(saveName, slot) + end
        // The picture beside it, as RetroArch names it.
        val thumb = StateSlots.thumbnailName(saveName, slot) + end
        // What the slot held before, for Undo save state (a slot's own quit save rotation isn't kept); read before
        // anything of the slot is written.
        val before = if (StateSlots.isAuto(slot)) null else try {
            val previous = readWhole(StateSlots.fileName(saveName, slot))
            val picture = try { space.openRead(path(thumb))?.use { it.readBytes() } } catch (_: Exception) { null }
            UndoSave(slot, previous, picture, savedAt(slot), label(slot))
        } catch (e: Exception) {
            failedNeed = 0
            JLog.e(TAG, "slot $slot left unchanged: could not read the previous state")
            return false
        }
        val readMs = SystemClock.elapsedRealtime() - t1
        // The picture is made and written on its own thread while the state is packed and written (on an SD card
        // data folder each took 0.3-2 s, one after the other). It goes to a file of its own and takes the old one's
        // place only once the state is written, so a state that can't be written keeps its old picture.
        var png: ByteArray? = null
        var pictureWritten = false
        var pictureMs = 0L
        val pictureJob = Thread({
            val p0 = SystemClock.elapsedRealtime()
            png = shot.capture?.let { FramePicture.encodePng(it, PICTURE_MAX_WIDTH, shot.trim, shot.wide) }
            png?.let { bytes ->
                pictureWritten = try { space.openWrite(path(thumb + NEXT)).use { it.write(bytes) }; true } catch (e: IOException) {
                    JLog.e(TAG, "slot $slot: can't write its picture: $e"); false
                }
            }
            pictureMs = SystemClock.elapsedRealtime() - p0
        }, "joey64-statepicture").apply { start() }
        return try {
            val file = StateFormat.wrap(shot.data, shot.achv, vru = shot.vru, wide = shot.wide, cheats = shot.cheats)
            val packMs = SystemClock.elapsedRealtime() - t1 - readMs
            failedNeed = file.size.toLong() + (shot.capture?.size ?: 0) / 8
            writeWhole(name, file)
            val stateMs = SystemClock.elapsedRealtime() - t1 - readMs - packMs
            pictureJob.join()
            // The old picture (RetroArch's, or ours) shows the moment before, so it goes even when there's no new one.
            // The picture is extra: the state is saved even when it can't be written.
            runCatching { space.delete(path(thumb)) }
            val pictureOk = pictureWritten && space.rename(path(thumb + NEXT), thumb)
            if (!pictureOk) {
                runCatching { space.delete(path(thumb + NEXT)) }
                if (png == null) JLog.e(TAG, "slot $slot: no picture from the core")
                else if (pictureWritten) JLog.e(TAG, "slot $slot: can't put its picture in place")
            }
            if (!StateSlots.isAuto(slot)) slots.wroteDirect(slot, before?.state, before?.picture, before?.savedAt, before != null, before?.label)
            failedNeed = 0
            JLog.i(TAG, "saved $name: ${shot.data.size} bytes, ${file.size} written, picture ${png?.size ?: 0}; " +
                "taking it ${shot.tookMs} ms, then ${SystemClock.elapsedRealtime() - t1} ms " +
                "(undo copy $readMs, packing $packMs, the state $stateMs; the picture alongside $pictureMs)")
            true
        } catch (e: IOException) {
            pictureJob.join()
            runCatching { space.delete(path(thumb + NEXT)) }
            JLog.e(TAG, "can't write slot $slot" + "\n" + Log.getStackTraceString(e)); false
        }
    }

    /** A slot as the slot picker shows it: when it was saved (null: empty) and the picture beside it. */
    class SlotFile(val slot: Int, val savedAt: Long?, val picture: ByteArray?, val label: StateLabels.Label? = null)

    // ---- names and pins ([StateLabels]) ----

    /** The name and pin of [slot]'s state, or null. Reads the folder only when they aren't known yet. */
    fun label(slot: Int): StateLabels.Label? = if (StateSlots.isAuto(slot)) null else synchronized(viewLock(saveName)) { slots.labels()[slot] }

    /** Whether [slot]'s state is pinned: nothing saves over it or deletes it by itself. One that can't be told is asked again as the save goes in. */
    fun pinned(slot: Int) = label(slot)?.pinned == true

    /**
     * Names or pins [slot]'s state. One still on its way to the data folder goes there first, as the label is that file's.
     * False when it can't be done; nothing changed then.
     */
    fun setLabel(slot: Int, name: String, pinned: Boolean): Boolean {
        settled()
        val to = StateLabels.Label(StateLabels.clean(name), pinned)
        return synchronized(gameLock(saveName)) {
            commitNow()
            synchronized(viewLock(saveName)) { listed(); slots.label(slot, to) }
        }.also { JLog.i(TAG, "${StateSlots.logName(slot)}: ${if (to.name.isEmpty()) "no name" else "named"}, ${if (pinned) "pinned" else "not pinned"}: $it") }
    }

    /** The slot a save goes to when [slot] is pinned: the next empty one of Slots 1-10, or null when none is. */
    fun nextEmpty(slot: Int): Int? = StateLabels.nextEmpty(slot, slots.taken() ?: usedSlots())

    /** The slot [keepAuto] would use: the first empty one of Slots 1-10, or with [increment] the one after the newest. */
    fun keepAutoIn(increment: Boolean): Int? = usedSlots().let { used ->
        ReplacedStates.firstEmpty(used) ?: if (increment) StateSlots.nextNumbered(used) else null
    }

    /** Copies auto save state [auto], with its picture and date, into [into], which must be empty. False when it couldn't be. */
    fun keepAuto(auto: Int, into: Int): Boolean {
        settled()
        return synchronized(gameLock(saveName)) {
            commitNow()
            synchronized(viewLock(saveName)) {
                val entries = listed()
                val from = StateSlots.fileName(saveName, auto)
                val to = StateSlots.fileName(saveName, into)
                if (stopping || staged().isNotEmpty() || slots.staged(into) != null || space.exists(path(to))) return false
                val bytes = try { readWhole(from) } catch (e: IOException) { null } ?: return false
                try { writeWhole(to, bytes) } catch (e: IOException) { JLog.e(TAG, "auto save state not kept: $e"); return false }
                val png = try { space.openRead(path("$from.png"))?.use { it.readBytes() } } catch (e: IOException) { null }
                if (png != null) try { writeWhole("$to.png", png) } catch (e: IOException) { JLog.w(TAG, "its picture: $e") }
                entries[from]?.modified?.takeIf { it > 0 }?.let { space.setModified(path(to), it); if (png != null) space.setModified(path("$to.png"), it) }
                slots.wrote(into)
                JLog.i(TAG, "${StateSlots.logName(auto)} kept in ${StateSlots.logName(into)}")
                true
            }
        }
    }

    /** When [slot] was saved, or null if it's empty. */
    fun savedAt(slot: Int): Long? {
        settled()
        return synchronized(viewLock(saveName)) {
            slots.staged(slot)?.let { return it.savedAt }
            val st = staged()
            val from = shownFrom(slot, st)
            when {
                from == NONE -> null
                from <= STAGED -> st[STAGED - from].second.savedAt
                else -> {
                    val name = StateSlots.fileName(saveName, from)
                    listed()[name]?.modified
                }
            }
        }
    }

    /** Auto, then Slots 1-10, then the older quit saves there are (Auto 2 ...), read from the folder in one listing.
     * A picture that doesn't fit in memory is left out ([SlotFile.picture] null): report 1385, a Retroid Pocket 2S
     * (192 MB heap) closed the launcher on Play with an OutOfMemoryError reading one. */
    fun slotFiles(): List<SlotFile> {
        settled()
        return synchronized(viewLock(saveName)) {
            val entries = listed()
            val st = staged()
            val byHand = slots.staged()
            fun from(slot: Int) = shownFrom(slot, st)
            fun there(slot: Int) = from(slot).let { f -> f <= STAGED || (f != NONE && StateSlots.fileName(saveName, f) in entries) }
            val older = (2..StateSlots.AUTO_MAX).map { StateSlots.auto(it) }.filter { there(it) }
            // Slots past 10 (Increment save state automatically, 2026-12-14). Only the newest [HIGH_PICTURES] of them get
            // their pictures read: up to 999 slots' pictures don't fit in memory.
            val high = (entries.keys.mapNotNull { StateSlots.slotOf(saveName, it) } + byHand.keys).distinct().filter { it > StateSlots.COUNT }.sorted()
            val noPicture = high.dropLast(HIGH_PICTURES).toSet()
            val labels = slots.labels(again = true)
            (listOf(StateSlots.AUTO) + (1..StateSlots.COUNT) + high + older).map { slot ->
                val f = from(slot)
                val s = byHand[slot]
                when {
                    s != null -> SlotFile(slot, s.savedAt, if (slot in noPicture) null else slots.picture(s))
                    f <= STAGED -> st[STAGED - f].second.let { SlotFile(slot, it.savedAt, it.picture()) }
                    f == NONE -> SlotFile(slot, null, null)
                    else -> {
                        val state = entries[StateSlots.fileName(saveName, f)]
                        val thumb = StateSlots.thumbnailName(saveName, f)
                        val picture = if (state != null && thumb in entries && slot !in noPicture) {
                            try { space.openRead(path(thumb))?.use { it.readBytes() } } catch (e: IOException) { null }
                            catch (e: OutOfMemoryError) { JLog.w(TAG, "slot $slot picture: no memory for it, shown without"); null }
                        } else null
                        SlotFile(slot, state?.modified, picture, if (state == null) null else labels[slot])
                    }
                }
            }
        }
    }

    /**
     * The quit save: with [keep] above 1 the ones before move down (Auto to Auto 2, ...), and any past
     * [keep] go. [keep] 1: as [save]. One that can't be taken or written changes none of the kept ones
     * (code audit 3, M1: the oldest went and the rest moved down even then, which a quit while a netplay
     * room waited or a stuck game thread cost every time): the state is taken first and written beside
     * them, and only then do they move.
     */
    fun saveQuit(keep: Int): Boolean { val shot = takeQuit() ?: return false; return writeQuit(shot, keep) }

    /**
     * The quit save's moment, taken now (the core's state and picture, about 0.15 s); [writeQuit] writes it, which on
     * an SD card can take seconds (Thor 2026-11-13: 8 s), so quitting needn't wait for it ([writeLater]).
     */
    fun takeQuit(): Shot? { settled(); failedNeed = 0; return take(StateSlots.AUTO) }

    /**
     * Writes [takeQuit]'s [shot] as [saveQuit] does, in two steps (2026-11-14:
     * Play waited for this write, 1.5-8 s on the Thor's SD card). First
     * to Joey64's own storage ([QuitStage], a few tenths of a second): from then on it's the Auto save state everywhere
     * here, and Play waits only for this. Then [commitLater] puts it in the data folder on a thread of its own; a
     * process that ends first leaves it staged, and the next launcher or game start carries on ([commitAllLater]).
     */
    fun writeQuit(shot: Shot, keep: Int): Boolean {
        val k = keep.coerceIn(1, StateSlots.AUTO_MAX)
        val t0 = SystemClock.elapsedRealtime()
        var earlierLeft = false
        val ok = synchronized(gameLock(saveName)) {
            // Earlier quit saves of this game still waiting go in first (two quits a few seconds apart). One that can't
            // (the data folder out of reach) stays staged behind this one, not written over (review 2026-11-15).
            // Whatever stops it, the new one is still staged.
            earlierLeft = staged().isNotEmpty() && !try { commitStaged() } catch (e: Exception) {
                JLog.e(TAG, "quit save of $saveName: an earlier one can't go in: $e"); false
            } catch (e: OutOfMemoryError) { JLog.e(TAG, "quit save of $saveName: no memory for an earlier one"); false }
            // Staged as the core gave it: packing (deflate, 0.6-0.9 s on the Portal) waits for the commit.
            val png = shot.capture?.let { FramePicture.encodePng(it, PICTURE_MAX_WIDTH, shot.trim, shot.wide) }
            synchronized(viewLock(saveName)) {
                QuitStage.replace(stagedDir, olderDir, k) { next ->
                    QuitStage.write(next, shot.data, shot.achv, png, System.currentTimeMillis(), k, shot.vru, shot.wide, shot.cheats)
                }
            }.also { if (it) JLog.i(TAG, "quit save of $saveName staged: ${shot.data.size} bytes, picture ${png?.size ?: 0}; " +
                    "taking it ${shot.tookMs} ms, then ${SystemClock.elapsedRealtime() - t0} ms" + if (earlierLeft) "; an earlier one waits behind it" else "") }
        }
        if (ok) commitLater(appContext, saveName)
        // Joey64's own storage refused it (full): straight to the data folder, as before; not ahead of an earlier one
        // still staged, which would then go in on top of it.
        return ok || (!earlierLeft && staged().isEmpty() && writeQuitDirect(shot, k))
    }

    private fun writeQuitDirect(shot: Shot, k: Int): Boolean {
        if (!write(StateSlots.AUTO, shot, aside = true)) return false
        val bytes = StateFormat.wrap(shot.data, shot.achv, vru = shot.vru, wide = shot.wide, cheats = shot.cheats)
        return synchronized(viewLock(saveName)) { AutoInstall(space,saveName).install(k,bytes) }
    }

    /**
     * Puts the staged quit saves in the data folder, oldest first, the kept ones moving down; the caller holds
     * [gameLock]. False when one is still staged (to try again later).
     */
    private fun commitStaged(): Boolean {
        for ((dir, st) in staged().asReversed()) if (!commitOne(dir, st)) return false
        return true
    }

    /**
     * [commitStaged] for one, the oldest still staged ([dir]). The slow part (writing it beside them, [ASIDE]) is outside
     * [viewLock], so reads go on meanwhile; the renames are inside it, so a read sees the slots before or after, never
     * halfway.
     */
    private fun commitOne(dir: File, st: QuitStage.Staged): Boolean {
        val t0 = SystemClock.elapsedRealtime()
        // Asked before the packing (0.6-0.9 s): each time the library comes up tries again.
        if ((space.raw() as? TreeSpace)?.readable() == false) {
            JLog.w(TAG, "quit save of $saveName: the data folder can't be read now, kept staged"); return false
        }
        val name = StateSlots.fileName(saveName, StateSlots.AUTO)
        val thumb = StateSlots.thumbnailName(saveName, StateSlots.AUTO)
        val bytes: ByteArray
        val install = AutoInstall(space,saveName,dir,(space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.treeUri?.toString() ?: "internal")
        try {
            bytes = StateFormat.wrap(st.mem(), st.achv(), vru = st.vru(), wide = st.wide(), cheats = st.cheats())
            synchronized(viewLock(saveName)) {
                if (stopping || left()) return false
                when (install.recover(st.keep,bytes)) {
                    null -> return false
                    true -> {
                        space.setModified(path(name),st.savedAt)
                        if (space.exists(path(thumb))) space.setModified(path(thumb),st.savedAt)
                        shared.changes++
                        return letGo { QuitStage.clear(dir) }
                    }
                    false -> Unit
                }
            }
            failedNeed = bytes.size.toLong()
            writeWhole(name + ASIDE, bytes)
            val png = st.picture()
            if (png == null) space.delete(path(thumb + ASIDE))
            else try { writeWhole(thumb + ASIDE, png) } catch (e: IOException) {
                JLog.e(TAG, "quit save of $saveName: can't write its picture: $e"); space.delete(path(thumb + ASIDE))
            }
            failedNeed = 0
        } catch (e: QuitStage.Damaged) {
            // Left in the queue it would hold back every later quit save of this game.
            val moved = synchronized(viewLock(saveName)) { QuitStage.setAside(dir, olderDir).also { if (it) shared.changes++ } }
            JLog.e(TAG, "quit save of $saveName: $e, ${if (moved) "kept aside" else "kept staged"}"); return moved
        } catch (e: IOException) {
            JLog.e(TAG, "quit save of $saveName: can't put it in the data folder yet, kept staged: $e"); return false
        }
        val writeMs = SystemClock.elapsedRealtime() - t0
        synchronized(viewLock(saveName)) {
            // The process is about to end (switchGame): the renames wait for the next start rather than be cut off.
            if (stopping) { JLog.i(TAG, "quit save of $saveName: written beside, put in place at the next start"); return false }
            if (left() || !install.install(st.keep,bytes)) return false
            space.setModified(path(name), st.savedAt)
            if (space.exists(path(thumb))) space.setModified(path(thumb), st.savedAt)
            shared.changes++
            if (!letGo { QuitStage.clear(dir) }) return false
        }
        JLog.i(TAG, "quit save of $saveName in the data folder: writing $writeMs ms, " +
            "all ${SystemClock.elapsedRealtime() - t0} ms")
        return true
    }

    /** [commitStaged] for this game, now (the Saves page's Delete, a backup, a data folder move). */
    fun commitNow(): Boolean = synchronized(gameLock(saveName)) {
        val auto = commitStaged()
        slots.commitAll { slot, need -> JLog.e(TAG, "${StateSlots.logName(slot)} of $saveName waits in Joey64's own storage"); onSaveWaits?.invoke(saveName, slot, need) } && auto
    }

    /** Puts [write]'s aside files in [slot]'s place, which must be free; false (and the aside files gone) when it can't. */
    /** Deletes [slot]'s state and picture (the Saves page); true when it's gone. */
    fun deleteSlot(slot: Int): Boolean {
        settled()
        if (StateSlots.isAuto(slot)) commitNow()
        // Still staged (the data folder out of reach): the one the Saves page shows as [slot] goes, staged or in the
        // folder (review 2026-11-15: the folder's own Auto n went while the page showed its Auto n-1 there).
        return synchronized(gameLock(saveName)) {
            synchronized(viewLock(saveName)) {
                fresh()
                if (!StateSlots.isAuto(slot)) slots.drop(slot)
                val st = staged()
                val from = shownFrom(slot, st)
                when {
                    from == NONE -> true
                    from <= STAGED -> { QuitStage.clear(st[STAGED - from].first); true }
                    else -> removeSlot(from)
                }
            }
        }
    }

    /**
     * Puts a kept state ([ReplacedStates]) in [into], keeping the one that is there first when [mayReplace]. Saves still on
     * their way go in the folder before, so none can land on it after; false when one can't, or nothing was put.
     */
    internal fun putReplaced(k: ReplacedStates.Kept, into: Int, mayReplace: Boolean): Boolean {
        settled()
        return synchronized(gameLock(saveName)) {
            commitNow()
            synchronized(viewLock(saveName)) {
                listed()
                if (stopping || slots.staged(into) != null || (StateSlots.isAuto(into) && staged().isNotEmpty()) || (!StateSlots.isAuto(into) && slots.held(into))) return false
                val ok = ReplacedStates.put(space, saveName, k, into, mayReplace)
                shared.changes++
                // Undo save state no longer has this slot's save before to go back to.
                if (!StateSlots.isAuto(into)) slots.wroteDirect(into, null, null, null, known = false)
                ok
            }
        }
    }

    /** The numbered slots there are, in the folder or on their way to it (staged quit saves are auto slots, so none of them). */
    fun usedSlots(): List<Int> {
        settled()
        return synchronized(viewLock(saveName)) {
            (listed().keys.mapNotNull { StateSlots.slotOf(saveName, it) } + slots.staged().keys).distinct().sorted()
        }
    }

    /**
     * The states folder by name, with any slot whose write was cut off put back first ([healCutWrites]). Call under
     * [viewLock].
     */
    private fun listed(): Map<String, com.joeysretro.joey64.launcher.storage.SpaceEntry> {
        fresh()
        var entries = space.list(listOf(DataKind.States.dir)).associateBy { it.name }
        if (healCutWrites(space, saveName, entries.keys).isNotEmpty()) entries = space.list(listOf(DataKind.States.dir)).associateBy { it.name }
        slots.lookAtAll(entries)
        return entries
    }

    /**
     * Increment save state automatically (slotinc mockup 2026-12-14): the slot after the newest numbered one
     * (Slot 1 when there's none), counting up past 10 as RetroArch's do.
     */
    private fun incrementSlot(): Int? {
        val slot = synchronized(viewLock(saveName)) { IncrementTarget.choose(space, saveName, slots.staged().keys) }
        if (slot == null) JLog.e(TAG, "Cannot confirm a free numbered slot (folder read failed or slot limit reached)")
        return slot
    }

    /** What became of [saveNext]: [slot] null when no free number could be confirmed. */
    class NextSave(val slot: Int?, val ok: Boolean)

    /**
     * Increment save state automatically: takes the moment first, then finds its slot from the numbers known, without
     * reading the folder (only when they aren't known yet, with the moment already taken). [kept] is told the slot once the
     * save is safe and before it starts for the data folder, where it can still move on ([onSaveMoved]).
     */
    fun saveNext(taken: () -> Unit = {}, kept: (Int) -> Unit = {}): NextSave? {
        failedNeed = 0
        val t0 = SystemClock.elapsedRealtime()
        val shot = take(StateSlots.AUTO) ?: return null
        taken()
        val t1 = SystemClock.elapsedRealtime()
        if (!slots.known()) slots.lookAtNumbers()
        val t2 = SystemClock.elapsedRealtime()
        if (slots.nextFree() == null) { JLog.e(TAG, "Cannot confirm a free numbered slot (folder read failed or slot limit reached)"); return NextSave(null, false) }
        val slot = slots.stageNext(shot.data, shot.achv, shot.vru, shot.capture, System.currentTimeMillis(), shot.trim, shot.wide, shot.cheats, kept)
        if (slot != null) {
            JLog.i(TAG, "${StateSlots.logName(slot)} saved: ${shot.data.size} bytes, taking it ${shot.tookMs} ms, keeping it ${SystemClock.elapsedRealtime() - t2} ms, all ${SystemClock.elapsedRealtime() - t0} ms (the next slot, ${t2 - t1} ms to know it)")
            commitLater(appContext, saveName)
            return NextSave(slot, true)
        }
        // No room in Joey64's own storage: straight to the data folder, into a number read from it now.
        return synchronized(gameLock(saveName)) {
            val direct = incrementSlot() ?: return NextSave(null, false)
            val ok = write(direct, shot)
            if (ok) { slots.wroteNext(direct); kept(direct) }
            NextSave(direct, ok)
        }
    }

    /** Save states to keep: deletes the oldest numbered slots past [keep] (0 keeps every one), never the last one saved. */
    fun trimSlots(keep: Int): List<Int> {
        if (keep <= 0) return emptyList()
        val justSaved = slots.lastSlot()
        // Pinned ones aren't counted and never go.
        val pins = synchronized(viewLock(saveName)) { slots.labels() }.filterValues { it.held }.keys
        val used = usedSlots() - pins
        if (used.size <= keep) return emptyList()
        val old = used.filter { it != justSaved }.take(used.size - keep)
        // Pinned, saved over or newest since they were picked: those stay. Looked at under the locks a pin takes too.
        val gone = synchronized(gameLock(saveName)) { synchronized(viewLock(saveName)) {
            fresh()
            old.filter { s -> s != slots.lastSlot() && !slots.held(s, known = true) && removeSlot(s).also { if (it) slots.drop(s) } }
        } }
        JLog.i(TAG, "save states to keep $keep: deleted ${gone.joinToString { StateSlots.logName(it) }}")
        return gone
    }

    /** [trimSlots] behind the game, after the saves on their way: it lists the folder and waits for them. */
    fun trimLater(keep: Int) {
        if (keep > 0) committer.execute { try { trimSlots(keep) } catch (e: Exception) { JLog.e(TAG, "save states to keep: $e") } }
    }

    /** False when its file is still there: its name, pin and undo stay too then. */
    private fun removeSlot(slot: Int): Boolean {
        val state = path(StateSlots.fileName(saveName, slot))
        if (!com.joeysretro.joey64.sync.SyncCenter.deleting(appContext, state) { space.delete(state) && !space.exists(state) }) { JLog.w(TAG, "${StateSlots.logName(slot)} couldn't be deleted"); return false }
        space.delete(path(StateSlots.thumbnailName(saveName, slot)))
        shared.changes++
        slots.removed(slot)
        return true
    }

    /**
     * Loads [slot] into the running game; right after start it waits for the core to be ready. [undoable]
     * (a load by hand: the hotkey or the pause menu): where the game was first is kept for Undo load state.
     * [atStart]: the state this start asked for ([NativeBridge.loadState]).
     */
    fun load(slot: Int, undoable: Boolean = false, atStart: Boolean = false): Boolean {
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { JLog.w(TAG, "load: refused, Hardcore"); return false }
        loadUnseen = false
        settled()
        val name = StateSlots.fileName(saveName, slot)
        // A staged quit save is the core's own data, not packed ([writeQuit]).
        var staged: StateFormat.Parts? = null
        val bytes = synchronized(viewLock(saveName)) {
            fresh()
            val st = staged()
            val from = shownFrom(slot, st)
            val byHand = slots.staged(slot)
            when {
                byHand != null -> { staged = try { byHand.parts() } catch (e: IOException) { null }; null }
                from <= STAGED -> { staged = try { st[STAGED - from].second.let { StateFormat.Parts(it.mem(), it.achv(), it.vru(), it.wide(), it.cheats()) } } catch (e: IOException) { null }; null }
                from == NONE -> null
                else -> try { readWhole(StateSlots.fileName(saveName, from)) } catch (e: IOException) {
                    JLog.e(TAG, "could not read slot $slot: $e")
                    return false
                }
            }
        }
        if (bytes == null && staged == null) return false.also { JLog.e(TAG, "no $name") }
        val before = if (undoable) NativeBridge.saveState(TIMEOUT_MS)?.let { UndoLoad(slot, it, NativeBridge.stateProgress(), NativeBridge.stateVru(), NativeBridge.stateWide(), NativeBridge.stateCheats(), recoveryHold.now()) } else null
        val ok = staged?.let { p ->
            give(p.mem, p.achv, p.vru, p.wide, p.cheats, atStart).also {
                loadUnseen = !it && NativeBridge.loadUnseen()
                if (it) JLog.i(TAG, "load $name (staged): done (${p.mem.size} bytes)") else JLog.e(TAG, "load $name (staged): FAILED")
            }
        } ?: loadBytes(name, bytes!!, atStart)
        if (ok && before != null) undoLoad = before
        recoveryHold.loaded(ok)
        return ok
    }

    /** The running 64DD game's drive; null for every other game. */
    @Volatile var drive: com.joeysretro.joey64.disks.DiskDrive? = null
    /** The last load failed because its disk isn't in the library: the disk's name, "" when that isn't known. Null: not that. */
    @Volatile var missingDisk: String? = null; private set

    /** The state itself to the core, with the disk it was made with in the drive first. */
    private fun give(mem: ByteArray, achv: ByteArray?, vru: ByteArray?, wide: ByteArray?, cheats: ByteArray?, atStart: Boolean): Boolean {
        missingDisk = null
        val d = drive ?: return NativeBridge.loadState(mem, achv, vru, wide, cheats, null, null, atStart, TIMEOUT_MS)
        return when (val need = d.forState(NativeBridge.stateDiskId(mem))) {
            is com.joeysretro.joey64.disks.DiskDrive.Need.Missing -> false.also { missingDisk = need.title }
            is com.joeysretro.joey64.disks.DiskDrive.Need.Put ->
                NativeBridge.loadState(mem, achv, vru, wide, cheats, need.disk?.path.orEmpty(), d.now?.path.orEmpty(), atStart, TIMEOUT_MS).also { if (it) d.isIn(need.disk) }
            com.joeysretro.joey64.disks.DiskDrive.Need.Nothing -> NativeBridge.loadState(mem, achv, vru, wide, cheats, null, null, atStart, TIMEOUT_MS)
        }
    }

    private fun loadBytes(name: String, bytes: ByteArray, atStart: Boolean): Boolean {
        val parts = StateFormat.read(bytes) ?: return false.also { JLog.e(TAG, "$name isn't a state Joey64 can read (${bytes.size} bytes)") }
        val data = parts.mem
        val ok = give(data, parts.achv, parts.vru, parts.wide, parts.cheats, atStart)
        loadUnseen = !ok && NativeBridge.loadUnseen()
        val achv = parts.achv?.let { ", achievements ${it.size} bytes" } ?: ""
        if (ok) JLog.i(TAG, "load $name: done (${data.size} bytes$achv)") else JLog.e(TAG, "load $name: FAILED (${data.size} bytes)")
        return ok
    }

    /**
     * A screenshot into `screenshots/`, named like RetroArch's (`<save name>-yyMMdd-HHmmss.png`).
     * The file name, or null if the core had no picture or it couldn't be written.
     */
    fun screenshot(): String? {
        failedNeed = 0
        val png = FramePicture.capturePng() ?: return null.also { JLog.e(TAG, "screenshot: no picture from the core") }
        val stamp = java.text.SimpleDateFormat("yyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        var name = "$saveName-$stamp.png"
        var n = 1
        while (space.exists(listOf(DataKind.Screenshots.dir, name))) name = "$saveName-$stamp-${n++}.png"
        return try {
            failedNeed = png.size.toLong()
            space.openWrite(listOf(DataKind.Screenshots.dir, name)).use { it.write(png) }
            failedNeed = 0
            JLog.i(TAG, "screenshot $name (${png.size} bytes)")
            name
        } catch (e: IOException) {
            JLog.e(TAG, "can't write screenshot $name" + "\n" + Log.getStackTraceString(e)); null
        }
    }

    // ---- recovery state (2026-11-05) ----------------------------------------------------
    // Written every few minutes while playing, apart from the slots and the auto slot, in Joey64's own
    // storage (it isn't the user's data). Quitting cleanly deletes the one that play wrote, so one still there on
    // the next start means Joey64 closed while a game was being played: the launcher offers to carry on. Not now is
    // the answer for that state for good (kept in its info): it stays on the Saves page until a newer one is written.
    // Each game has its own (2026-11-12, F3): `files/recovery/games/<save name>/`, so quitting one
    // game cleanly, or playing another, never takes away a game's state still waiting to be offered.

    fun saveRecovery(trigger: String): Boolean {
        if (recoveryHold.holds) { JLog.w(TAG, "recovery state: not written ($trigger), the state this play was to start from hasn't loaded"); return false }
        JLog.i(TAG, "recovery state: starting ($trigger)")
        val data = NativeBridge.saveState(TIMEOUT_MS) ?: return false
        val achv = NativeBridge.stateProgress()
        val vru = NativeBridge.stateVru()
        val wide = NativeBridge.stateWide()
        val cheats = NativeBridge.stateCheats()
        return try {
            Recovery.write(recoveryDir, saveName, StateFormat.wrap(data, achv, vru = vru, wide = wide, cheats = cheats), trigger) {
                NativeBridge.captureFrame(2000)?.let {
                    JLog.i(TAG, "recovery state: encoding picture (${it.size} bytes)")
                    FramePicture.encodePng(it, PICTURE_MAX_WIDTH, wide = wide)
                }
            }
            recoveryOwn = true
            recoveryHold.wrote()
            true
        } catch (e: IOException) {
            JLog.e(TAG, "can't write the recovery state" + "\n" + Log.getStackTraceString(e)); false
        }
    }

    fun loadRecovery(): Boolean {
        loadUnseen = false
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { JLog.w(TAG, "recovery load: refused, Hardcore"); return false }
        val f = File(recoveryDir, RECOVERY_STATE)
        val bytes = try { f.readBytes() } catch (e: IOException) { return false.also { JLog.e(TAG, "no recovery state") } }
        return loadBytes("recovery state", bytes, atStart = true).also { recoveryHold.loaded(it) }
    }

    /**
     * The picture of the state a start loads (MainActivity.EXTRA_LOAD_STATE): the quit save's or a slot's [slot], or
     * the recovery state's ([slot] null). Null when there's none (a recovery state from before pictures were kept).
     */
    fun startPicture(slot: Int?): ByteArray? = try {
        if (slot != null) settled()
        if (slot == null) File(recoveryDir, RECOVERY_PICTURE).takeIf { it.exists() }?.readBytes()
        else synchronized(viewLock(saveName)) {
            fresh()
            slots.staged(slot)?.let { return slots.picture(it) }
            val st = staged()
            val from = shownFrom(slot, st)
            when {
                from <= STAGED -> st[STAGED - from].second.picture()
                from == NONE -> null
                else -> space.openRead(path(StateSlots.thumbnailName(saveName, from)))?.use { it.readBytes() }
            }
        }
    } catch (e: IOException) { null }

    /** This play wrote the waiting recovery state (or is the restart that state was written for). */
    @Volatile private var recoveryOwn = false
    /** This play was started with Continue on the waiting recovery state. */
    @Volatile private var recoveryFrom = false
    private val recoveryHold = RecoveryHold()
    /** The last [load] or [loadRecovery] failed before the core looked at the state ([StartLoad]). */
    @Volatile var loadUnseen = false
        private set
    /** The state this start asked for didn't load, whichever it was. */
    fun startLoadFailed() = recoveryHold.startFailed()
    /** The game runs from power-on because of that: no state has loaded since, or the one that did was undone. */
    val withoutItsState get() = recoveryHold.failed

    /**
     * The game was quit cleanly: nothing to recover of this play, so its own recovery state goes. An earlier play's stays
     * until a newer one is written; one this play started from isn't asked about again, unless it never loaded.
     */
    fun endRecovery() {
        when (recoveryEnd()) {
            RecoveryHold.End.CLEAR -> Recovery.clear(recoveryDir)
            RecoveryHold.End.ANSWERED -> Recovery.answered(recoveryDir)
            RecoveryHold.End.KEEP -> if (recoveryHold.waiting) JLog.i(TAG, "recovery state: kept, it hasn't loaded in this play")
        }
    }

    /** What closing the game now does with its recovery state ([endRecovery]). */
    fun recoveryEnd(): RecoveryHold.End = recoveryHold.end(recoveryOwn, recoveryFrom)

    /** The game is in front again after its state was written on leaving it. */
    fun recoveryCameBack() = Recovery.cameBack(recoveryDir, System.currentTimeMillis())
    /** A play starts, from the recovery state ([fromIt]) or not. [asked]: it was to, but Hardcore started the game fresh. */
    fun recoveryPlayStarts(fromIt: Boolean, asked: Boolean) {
        recoveryFrom = asked
        recoveryHold.playStarts(fromIt)
        recoveryOwn = fromIt && Recovery.triggerOf(recoveryDir) == Recovery.RESTART
        Recovery.playStarts(recoveryDir, fromIt, System.currentTimeMillis())
    }

    // ---- files -------------------------------------------------------------------------------------

    /** Written whole or not at all: to `.part`, then put in place; the old file goes only once the new one is in. */
    private fun writeWhole(name: String, bytes: ByteArray) = StateWriter.write(space, name, bytes)

    /** The file, or the copy set aside by a write that was cut off before it finished. */
    private fun readWhole(name: String): ByteArray? = StateReader.read(space, name)

    /** A recovery state waiting to be offered, for the launcher (crash popup) and the Saves page. */
    /**
     * [trigger] is why it was written (null: before 2026-12-24, or not known any more). [backAt]: since when the game was
     * played on from it without a newer state (0: it wasn't). [answered]: the question about it was answered with Not now.
     */
    data class Recovery(val saveName: String, val savedAt: Long, val size: Long = 0L, val trigger: String? = null, val backAt: Long = 0L,
                        val answered: Boolean = false) {
        /** Written on leaving the game, and the game was never in front again: it closed in the background. */
        val closedInBackground get() = trigger == BACKGROUND && backAt == 0L && savedAt > 0L
        /** The play this state doesn't have starts here. */
        val playedFrom get() = maxOf(savedAt, backAt)

        companion object {
            const val BACKGROUND = "background"
            const val RESTART = "restart"

            /** The newest waiting one not answered yet, of a game [gameOf] knows. */
            fun <G : Any> toOffer(waiting: List<Recovery>, gameOf: (String) -> G?): Pair<Recovery, G>? =
                waiting.asSequence().filter { !it.answered }.firstNotNullOfOrNull { r -> gameOf(r.saveName)?.let { r to it } }

            /** Every game's waiting recovery state, newest first. */
            fun all(context: Context): List<Recovery> = allIn(rootOf(context))

            /** The folder [saveName]'s recovery state lives in. */
            fun dirOf(context: Context, saveName: String) = dirIn(rootOf(context), saveName)
            internal fun rootOf(context: Context) = File(context.filesDir, RECOVERY_DIR)
            internal fun dirIn(root: File, saveName: String) = File(File(root, GAMES_DIR), saveName)

            /** [saveName]'s waiting recovery state. */
            fun find(context: Context, saveName: String): Recovery? = findIn(rootOf(context), saveName)

            /** Deletes [saveName]'s recovery state only. */
            fun clear(context: Context, saveName: String) = clear(dirOf(context, saveName))

            /** Not now for [saveName]'s recovery state from [savedAt]: it stays, and isn't asked about again. */
            fun notNow(context: Context, saveName: String, savedAt: Long) = answered(dirOf(context, saveName), savedAt)

            /** Every game's waiting recovery state under [root], newest first. */
            internal fun allIn(root: File): List<Recovery> {
                moveOldOne(root)
                return (File(root, GAMES_DIR).listFiles() ?: emptyArray()).mapNotNull { read(it) }.sortedByDescending { it.savedAt }
            }

            internal fun findIn(root: File, saveName: String): Recovery? {
                moveOldOne(root)
                return read(dirIn(root, saveName))?.takeIf { it.saveName == saveName }
            }

            internal fun write(dir: File, saveName: String, packed: ByteArray, trigger: String? = null, picture: () -> ByteArray?) {
                dir.mkdirs()
                val file = File(dir, RECOVERY_STATE)
                val part = File(dir, "$RECOVERY_STATE.part")
                part.writeBytes(packed)
                // An interruption after publishing the state must never leave the last save's preview beside it, nor its
                // details: an answer to the old one would keep the new one from being offered. A stop before the rename asks
                // about the old one once more.
                File(dir, RECOVERY_PICTURE).delete()
                File(dir, RECOVERY_INFO).delete()
                if (!part.renameTo(file)) throw IOException("can't rename ${part.name}")
                // The state is whole and counts without its details; an earlier one's never stand beside it.
                try {
                    writeInfo(dir, Recovery(saveName, System.currentTimeMillis(), trigger = trigger))
                } catch (e: IOException) {
                    JLog.w(TAG, "recovery state: its details can't be written: $e")
                    File(dir, RECOVERY_INFO).delete()
                }
                JLog.i(TAG, "recovery state: committed (${file.length()} bytes), requesting picture")
                // Only the preview is optional. Failure here must not cancel a restart from the saved state.
                val tmp = File(dir, "$RECOVERY_PICTURE.part")
                val size = try {
                    picture()?.let { png ->
                        tmp.writeBytes(png)
                        if (!tmp.renameTo(File(dir, RECOVERY_PICTURE))) throw IOException("can't rename ${tmp.name}")
                        png.size
                    } ?: 0
                } catch (e: IOException) {
                    JLog.w(TAG, "recovery picture: $e")
                    0
                } catch (e: RuntimeException) {
                    JLog.w(TAG, "recovery picture: $e")
                    0
                } catch (e: OutOfMemoryError) {
                    JLog.w(TAG, "recovery picture: out of memory")
                    0
                } finally {
                    tmp.delete()
                }
                JLog.i(TAG, "recovery state written (${file.length()} bytes, picture $size)")
            }

            private fun writeInfo(dir: File, r: Recovery) {
                val info = Properties().apply {
                    setProperty("save_name", r.saveName)
                    setProperty("saved_at", r.savedAt.toString())
                    if (r.trigger != null) setProperty("trigger", r.trigger)
                    if (r.backAt > 0L) setProperty("back_at", r.backAt.toString())
                    if (r.answered) setProperty("answered", "true")
                }
                val infoPart = File(dir, "$RECOVERY_INFO.part")
                infoPart.outputStream().use { info.store(it, null) }
                if (!infoPart.renameTo(File(dir, RECOVERY_INFO))) throw IOException("can't rename ${infoPart.name}")
            }

            /** In front again: a close from here on is one while playing, counted from [now] and not from when it was left. */
            internal fun cameBack(dir: File, now: Long) {
                val r = read(dir)?.takeIf { it.closedInBackground } ?: return
                note(dir, r.copy(backAt = now))
            }

            /**
             * A play starts with this state waiting. From it: as [cameBack], whatever wrote it. Not from it: it belongs to
             * an earlier play, so a close now has nothing to do with when that one was left.
             */
            internal fun playStarts(dir: File, fromIt: Boolean, now: Long) {
                val r = read(dir) ?: return
                if (fromIt) note(dir, r.copy(backAt = now)) else if (r.trigger != null || r.backAt > 0L) note(dir, r.copy(trigger = null, backAt = 0L))
            }

            /** The question about the state in [dir] is answered; not when it's another one than [savedAt]'s by now. */
            internal fun answered(dir: File, savedAt: Long? = null) {
                val r = read(dir) ?: return
                if (!r.answered && (savedAt == null || savedAt == r.savedAt)) note(dir, r.copy(answered = true))
            }

            internal fun triggerOf(dir: File) = read(dir)?.trigger

            private fun note(dir: File, r: Recovery) = try {
                writeInfo(dir, r)
            } catch (e: IOException) { JLog.w(TAG, "recovery state: can't note the play: $e") }

            internal fun clear(dir: File) {
                File(dir, RECOVERY_STATE).delete()
                File(dir, RECOVERY_INFO).delete()
                File(dir, RECOVERY_PICTURE).delete()
                dir.delete()
            }

            private fun read(dir: File): Recovery? {
                val state = File(dir, RECOVERY_STATE)
                if (!state.isFile) return null
                val p = Properties()
                val info = File(dir, RECOVERY_INFO)
                // Its details are written after it: older ones (the app killed in between) are an earlier state's.
                if (info.lastModified() + 2000 >= state.lastModified())
                    try { info.inputStream().use { p.load(it) } } catch (e: IOException) { p.clear() }
                // Without them, what the file itself says: whose folder it's in, and when it was written.
                val name = p.getProperty("save_name") ?: return Recovery(dir.name, state.lastModified(), state.length())
                return Recovery(name, p.getProperty("saved_at")?.toLongOrNull() ?: 0L, state.length(), p.getProperty("trigger"),
                    p.getProperty("back_at")?.toLongOrNull() ?: 0L, p.getProperty("answered") == "true")
            }

            /**
             * Builds before 2026-11-12 kept one recovery state for every game, in `files/recovery/` itself: it moves
             * (renamed, the bytes unchanged) into its game's own folder the first time one is looked for.
             */
            @Synchronized internal fun moveOldOne(root: File) {
                val state = File(root, RECOVERY_STATE)
                val info = File(root, RECOVERY_INFO)
                if (!state.isFile) return
                val p = Properties()
                val name = try { info.inputStream().use { p.load(it) }; p.getProperty("save_name") } catch (e: IOException) { null }
                if (name.isNullOrEmpty() || name.contains('/') || name == "." || name == "..") {
                    JLog.i(TAG, "old recovery state with no game: dropped"); state.delete(); info.delete(); return
                }
                val dir = File(File(root, GAMES_DIR), name)
                dir.mkdirs()
                val newer = read(dir)
                val oldAt = p.getProperty("saved_at")?.toLongOrNull() ?: 0L
                if (newer != null && newer.savedAt >= oldAt) { state.delete(); info.delete(); return }
                if (state.renameTo(File(dir, RECOVERY_STATE)) && info.renameTo(File(dir, RECOVERY_INFO)))
                    JLog.i(TAG, "old recovery state moved to its game's folder")
                else JLog.e(TAG, "can't move the old recovery state to its game's folder")
            }
        }
    }

    companion object {
        private const val TAG = "Joey64States"

        /** State menus have 4:3 cells. Leave the original pixels for HeldPicture, which places them itself. */
        fun decodePreview(bytes: ByteArray, sample: Int = 1): android.graphics.Bitmap? {
            val picture = decodePicture(bytes, sample) ?: return null
            return try {
                val width = picture.width
                val (height, top) = FramePicture.previewBox(bytes, width) ?: return picture
                android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888).also {
                    val canvas = android.graphics.Canvas(it)
                    canvas.drawColor(android.graphics.Color.BLACK)
                    canvas.drawBitmap(picture, null, android.graphics.Rect(0, top, width, height - top),
                        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                }
            } catch (e: OutOfMemoryError) { JLog.w(TAG, "slot picture: no memory for wide preview"); null }
        }

        /** A slot picture as a Bitmap, or null when it can't be read or doesn't fit in memory (report 1385). */
        fun decodePicture(bytes: ByteArray, sample: Int = 1): android.graphics.Bitmap? = try {
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: OutOfMemoryError) { JLog.w(TAG, "slot picture: no memory to show it"); null }

        // ---- quit saves written after quitting (2026-11-13) ----
        // One thread for the whole app, so they're written in order; it outlives the game screen.

        /** The longest a read waits for a quit save still being written. */
        const val WRITE_WAIT_MS = 60_000L
        @Volatile private var writerThread: Thread? = null
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "joey64-quit-save").also { writerThread = it }
        }
        private val pending = HashMap<String, Int>()
        private val lock = Object()

        /** Runs [job] (writing [saveName]'s quit save) on the quit-save thread; [awaitWrites] waits for it. */
        internal fun writing(saveName: String) = synchronized(lock) { saveName in pending }

        fun writeLater(saveName: String, job: () -> Unit) {
            synchronized(lock) { pending[saveName] = (pending[saveName] ?: 0) + 1 }
            writer.execute {
                try { job() } catch (e: Exception) { JLog.e(TAG, "quit save for $saveName: $e") }
                finally {
                    synchronized(lock) {
                        val n = (pending[saveName] ?: 1) - 1
                        if (n <= 0) pending.remove(saveName) else pending[saveName] = n
                        lock.notifyAll()
                    }
                }
            }
        }

        // ---- staged quit saves going into the data folder ([writeQuit], [commitStaged]) ----
        private val committer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "joey64-quit-commit") }
        private val shareds = java.util.concurrent.ConcurrentHashMap<String, SlotSaves.Shared>()
        private fun sharedOf(saveName: String) = shareds.getOrPut(saveName) { SlotSaves.Shared() }

        /** Told, once for each save by hand, that the data folder couldn't take it yet: save name, slot, bytes needed. */
        @Volatile var onSaveWaits: ((String, Int, Long) -> Unit)? = null
        /** Told when an incremented save got another number because its own was taken in the data folder: save name, slot now. */
        @Volatile var onSaveMoved: ((String, Int) -> Unit)? = null
        /** The slot in use of each game. */
        const val SLOT_PREFS = "states"
        const val SLOT_KEY = "slot/"
        private val retrying = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        private const val RETRY_S = 30L
        private val gameLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        private fun gameLock(saveName: String): Any = gameLocks.getOrPut(saveName) { Any() }
        /**
         * One per game, held while its slots are read and while a commit renames them (one for every game before review
         * 2026-11-15: a slow read of one game's state held up the others' reads and commits).
         */
        private val viewLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        private fun viewLock(saveName: String): Any = viewLocks.getOrPut(saveName) { Any() }
        @Volatile private var stopping = false

        /** Puts [saveName]'s staged quit save in the data folder, on the commit thread. */
        fun commitLater(context: Context, saveName: String) {
            val app = context.applicationContext
            committer.execute {
                val ok = try { GameStates(app, saveName).commitNow() } catch (e: Exception) { JLog.e(TAG, "save of $saveName: $e"); false }
                // A save by hand the folder couldn't take (card out or full) is tried again while the process lives.
                if (!ok && !stopping && SlotSaves.allIn(File(File(app.filesDir, SlotSaves.DIR), saveName)).isNotEmpty() && retrying.add(saveName))
                    committer.schedule({ retrying.remove(saveName); commitLater(app, saveName) }, RETRY_S, java.util.concurrent.TimeUnit.SECONDS)
            }
        }

        /** The save names with anything still on its way to the data folder. */
        fun waiting(context: Context): List<String> =
            (QuitStage.waiting(context) + SlotSaves.waitingIn(File(context.filesDir, SlotSaves.DIR))).distinct()

        /** What each of those saves takes in the data folder, without its picture; one that can't be read is left out. */
        fun waitingSizes(context: Context): List<Long> = waiting(context).flatMap { name ->
            fun size(what: () -> ByteArray): Long? = try { what().size.toLong() } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            QuitStage.all(QuitStage.dirOf(context, name), QuitStage.olderOf(context, name)).mapNotNull { (_, s) -> size { StateFormat.wrap(s.mem(), s.achv(), vru = s.vru(), cheats = s.cheats()) } } +
                SlotSaves.allIn(File(File(context.filesDir, SlotSaves.DIR), name)).mapNotNull { s -> size { s.parts().let { StateFormat.wrap(it.mem, it.achv, vru = it.vru, cheats = it.cheats) } } }
        }

        /** The numbered slots of every game still on their way, by save name. */
        fun waitingSlots(context: Context): Map<String, Set<Int>> = File(context.filesDir, SlotSaves.DIR).let { root ->
            SlotSaves.waitingIn(root).associateWith { g -> SlotSaves.allIn(File(root, g)).map { it.slot }.toSet() }
        }
        private var swept = false

        /** Every game's staged quit save into the data folder, on the commit thread (launcher and game start). */
        fun commitAllLater(context: Context) {
            // Once a process, before any game is open: what the last one left for its Undo.
            synchronized(shareds) { if (!swept) { swept = true; SlotSaves.sweep(File(context.filesDir, SlotSaves.DIR)) } }
            for (name in waiting(context)) commitLater(context, name)
        }

        /** Every staged quit save into the data folder before returning (a backup, a data folder move). */
        fun commitAllNow(context: Context) {
            for (name in waiting(context)) try { GameStates(context, name).commitNow() } catch (e: Exception) {
                JLog.e(TAG, "quit save of $name: $e")
            }
        }

        /**
         * The process ends soon (switchGame, a stuck core): a commit's renames don't start from here, and one
         * renaming now is waited for, so none is cut off halfway. What's left stays staged for the next start.
         */
        fun stopCommits() { stopping = true; for (l in viewLocks.values) synchronized(l) {} }

        /** [folderSlotWhileStaged]: the newest staged quit save; [STAGED] - i the i-th staged (newest first). */
        internal const val STAGED = -2
        /** [folderSlotWhileStaged]: nothing (an older one past what's kept, going when it goes in). */
        internal const val NONE = -1
        /** Slots past 10 whose pictures [slotFiles] reads (the newest). */
        private const val HIGH_PICTURES = 30

        /**
         * The folder's slot that [slot] shows while [count] quit saves wait staged, the newest with [keep] kept: Auto n
         * for n up to [count] is the n-th staged one ([STAGED] - (n - 1)), Auto n past them the folder's Auto n - [count]
         * (while n is kept, else [NONE]), other slots themselves.
         */
        internal fun folderSlotWhileStaged(slot: Int, keep: Int, count: Int = 1): Int {
            if (!StateSlots.isAuto(slot)) return slot
            val n = StateSlots.autoNumber(slot)
            return when {
                n <= count -> STAGED - (n - 1)
                n <= keep.coerceIn(1, StateSlots.AUTO_MAX) -> StateSlots.auto(n - count)
                else -> NONE
            }
        }

        /** Waits until no quit save of [saveName] (null: of any game) is being written; false if [timeoutMs] ran out. */
        fun awaitWrites(saveName: String?, timeoutMs: Long): Boolean {
            if (Thread.currentThread() === writerThread) return true
            val t0 = SystemClock.elapsedRealtime()
            val end = t0 + timeoutMs
            var waited = false
            synchronized(lock) {
                while (if (saveName == null) pending.isNotEmpty() else saveName in pending) {
                    val left = end - SystemClock.elapsedRealtime()
                    if (left <= 0) { JLog.e(TAG, "a quit save is still being written after $timeoutMs ms"); return false }
                    waited = true
                    lock.wait(left)
                }
            }
            if (waited) JLog.i(TAG, "waited ${SystemClock.elapsedRealtime() - t0} ms for a quit save to be written")
            return true
        }
        private const val TIMEOUT_MS = 10_000
        /** A state's picture is shown at most about half the screen wide (the Play popup, Saves): 960 keeps it sharp there. */
        private const val PICTURE_MAX_WIDTH = 960
        private const val RECOVERY_DIR = "recovery"
        private const val RECOVERY_STATE = "state"
        private const val RECOVERY_INFO = "info.properties"
        private const val RECOVERY_PICTURE = "picture.png"
        /** A state's new picture while the state is written ([write]). */
        private const val NEXT = ".next"
        private const val GAMES_DIR = "games"
        /** A new quit save's files wait under their names plus this until the kept ones have moved down ([saveQuit]). */
        private const val ASIDE = ".new"

        /**
         * A slot write cut off after the old file went aside ([writeWhole]: `<state>.old`) and before the new one went in
         * leaves no `<state>`: a load read the `.old` ([readWhole]), but the slot lists, Saves page, Increment and Save
         * states to keep looked for the plain name and took the slot as empty, so the next save there threw the `.old`
         * away. Puts each such `.old` of [saveName]'s slots, auto save states and their pictures back under its own name
         * when that name is free; [names] is the states folder's listing. The names put back.
         */
        internal fun healCutWrites(space: FileSpace, saveName: String, names: Collection<String>): List<String> {
            val autos = (1..StateSlots.AUTO_MAX).map { StateSlots.fileName(saveName, StateSlots.auto(it)) }.toSet()
            val back = ArrayList<String>()
            for (n in names) {
                if (!n.endsWith(".old")) continue
                val base = n.removeSuffix(".old")
                if (base in names) continue
                val state = base.removeSuffix(".png")
                if (StateSlots.slotOf(saveName, state) == null && state !in autos) continue
                val dir = listOf(DataKind.States.dir)
                try {
                    if (space.exists(dir + base)) continue
                    val restored = if (space.raw() is TreeSpace) (space.raw() as TreeSpace).recoverOld(dir, base)
                                   else space.rename(dir + n, base)
                    if (restored) back += base
                } catch (_: Exception) {
                    // Access can disappear while the slot list is open. Never delete the fallback.
                    JLog.w(TAG, "interrupted slot recovery unavailable")
                }
            }
            if (back.isNotEmpty()) JLog.i(TAG, "put back after a cut-off write: ${back.joinToString()}")
            return back
        }

        /** The name a ROM's save and states go by: its file name without extension, as RetroArch names them. */
        fun saveNameOf(fileName: String) = fileName.substringBeforeLast('.').replace('/', '_')
    }
}
