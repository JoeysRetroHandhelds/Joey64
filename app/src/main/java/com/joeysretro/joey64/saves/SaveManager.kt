package com.joeysretro.joey64.saves

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SrmSync
import com.joeysretro.joey64.launcher.storage.raw
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.states.ReplacedStates
import com.joeysretro.joey64.states.StateSlots
import java.io.File
import java.io.IOException

/**
 * One game's Saves page (mockup 2026-11-08, scratchpad build_savemgr.py / savemgr_mock.png):
 * its in-game saves (save RAM, a 64DD disk save), its states and its save backups, in the data folder. Every call
 * blocks: call it off the main thread.
 *
 * With a picked data folder the core still writes `files/saves` as a working copy ([SrmSync]): the folder's copy is
 * made current first, and a restored or deleted save's working copy goes too, or the next start would push it back.
 */
class SaveManager(private val context: Context, val saveName: String) {
    private val folder = DataFolders.current(context)
    private val space: FileSpace = folder.space

    /** An in-game save file: [name] in `saves/`. */
    data class GameSave(val name: String, val size: Long, val modified: Long) {
        /** A 64DD disk's whole-disk save, or the cartridge's save RAM. */
        val isDisk get() = name.endsWith(".disk_save")
        fun label(words: com.joeysretro.joey64.launcher.text.Words) =
            words.get(if (isDisk) com.joeysretro.joey64.R.string.saves_page_label_disk else com.joeysretro.joey64.R.string.saves_page_label_in_game)
    }

    /** A backup of [of] (a [GameSave]'s name) in `backups/`, taken [at]. */
    data class Backup(val name: String, val of: String, val at: Long, val size: Long)

    /** A state that's there: [slot] (StateSlots, or [RECOVERY]). */
    data class State(val slot: Int, val savedAt: Long, val size: Long, val picture: ByteArray?,
                     val label: com.joeysretro.joey64.states.StateLabels.Label = com.joeysretro.joey64.states.StateLabels.Label("")) {
        /** Its own name, else the slot's. */
        fun title(words: com.joeysretro.joey64.launcher.text.Words) = label.name.ifEmpty { stateLabel(words, slot) }
        /** "Slot 3 · Before Bowser", or the slot alone. */
        fun row(words: com.joeysretro.joey64.launcher.text.Words) = stateLabel(words, slot).let { if (label.name.isEmpty()) it else it + words.get(com.joeysretro.joey64.R.string.common_separator) + label.name }
        /** Named and pinned: the numbered slots only. */
        val canLabel get() = slot != RECOVERY && !StateSlots.isAuto(slot)
    }

    fun gameSaves(): List<GameSave> {
        SrmSync.push(context, saveName)
        (space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.invalidateAfterSync()
        val there = space.list(listOf(DataKind.Saves.dir)).filter { !it.isDir }.associateBy { it.name }
        return SrmSync.names(saveName).mapNotNull { n -> there[n]?.let { GameSave(n, it.size, it.modified) } }
    }

    /** The picture of the save [s] as it is now, or null. */
    fun savePicture(s: GameSave): ByteArray? = SavePictures.find(space, s.name)

    /** Auto, the older quit saves, Recovery when it's this game's, then the slots: only the ones that are there. */
    fun states(): List<State> {
        val sizes = space.list(listOf(DataKind.States.dir)).associate { it.name to it.size }
        val files = GameStates(context, saveName, space).slotFiles().filter { it.savedAt != null }
            .map { State(it.slot, it.savedAt!!, sizes[StateSlots.fileName(saveName, it.slot)] ?: 0L, it.picture, it.label ?: com.joeysretro.joey64.states.StateLabels.Label("")) }
        val rec = GameStates.Recovery.find(context, saveName)?.let {
            State(RECOVERY, it.savedAt, it.size, null)
        }
        val autos = files.filter { StateSlots.isAuto(it.slot) }.sortedBy { StateSlots.autoNumber(it.slot) }
        // With Increment save state automatically on, newest first (slotinc mockup 2026-12-14).
        val numbered = files.filter { !StateSlots.isAuto(it.slot) }.sortedBy { it.slot }
        return autos + listOfNotNull(rec) + if (com.joeysretro.joey64.saves.SavesStore(context).read().increment) numbered.reversed() else numbered
    }

    private fun picks(): List<TransferBackups.Pick> {
        val gb = com.joeysretro.joey64.controls.GameBoyFiles
        val players = com.joeysretro.joey64.controls.ControlsStore(context).forGame(saveName).players
        return gb.copyNames(players, gb.keptTags(context)).mapIndexedNotNull { index, path ->
            path?.let { TransferBackups.Pick(it, players[index].gbSave?.uri ?: "new") }
        }
    }

    internal fun keptCopies(): List<TransferBackups.Copy> = try {
        val chosen = picks()
        if (chosen.isEmpty()) emptyList()
        else TransferBackups.list(chosen, space.list(listOf(DataKind.Backups.dir)))
    } catch (e: Exception) {
        JLog.w(TAG, "Could not list Transfer Pak copies: ${e.javaClass.simpleName}")
        emptyList()
    }

    internal fun restoreCopy(copy: TransferBackups.Copy): Boolean = synchronized(SrmSync) {
        val ok = TransferBackups.restore(space, context.filesDir, !folder.isInternal, picks(), copy)
        if (ok && !folder.isInternal) SrmSync.forgetFile(context, copy.pick.path)
        ok
    }

    /** Every backup of this game's saves, newest first. */
    fun backups(): List<Backup> {
        val list = space.list(listOf(DataKind.Backups.dir)).filter { !it.isDir }
        return backupRows(saveName, list)
    }

    /** Back up now: the new backups' names; empty when each save is the same as its newest backup; null when one couldn't be backed up. */
    fun backUpNow(): List<String>? {
        SrmSync.push(context, saveName)
        val keep = SavesStore(context).read().backupsKeep.coerceAtLeast(1)
        val run = SaveBackups.backUp(space, saveName, BackupWhen.OnStart, keep)
        return if (run.ok) run.made else null
    }

    /** Puts [b] back in place of its save. Today's save is backed up first (kept when it's the same as a backup already). */
    fun restore(b: Backup): Boolean = synchronized(SrmSync) {
        try {
            BackupRestore.restore(space, context.cacheDir, b) { change(b.of).keep { backUpNow() != null } }
            dropWorkingCopy(b.of)
            JLog.i(TAG, "restored ${b.of} from ${b.name}")
            true
        } catch (e: Exception) {
            JLog.e(TAG, "can't restore ${b.name}: $e"); false
        }
    }

    private fun change(name: String): SaveChange {
        val working = if (folder.isInternal) null else File(File(context.filesDir, DataKind.Saves.dir), name)
        return SaveChange(space, working, name)
    }

    /** Deletes [save] after backing it up; not when the backup fails (code audit 3, M6: the popup promises Restore a backup brings it back). */
    fun delete(save: GameSave): Boolean = synchronized(SrmSync) {
        val change = change(save.name)
        if (!change.keep { backUpNow() != null }) { JLog.e(TAG, "${save.name} not deleted: it couldn't be backed up first"); return false }
        val ok = change.delete { dropWorkingCopy(save.name) }
        if (ok) com.joeysretro.joey64.launcher.storage.RetroArchSaves.deleted(context, save.name)
        JLog.i(TAG, "deleted ${save.name}: $ok")
        return ok
    }

    /** The four players' Controller Paks; null when the save can't be read. */
    internal fun paks(): List<PakFile.Pak>? = synchronized(SrmSync) {
        try {
            SrmSync.push(context, saveName)
            (space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.invalidateAfterSync()
            PakChange.paks(space, saveName)
        } catch (e: IOException) { JLog.w(TAG, "can't read the Controller Paks: $e"); null }
    }

    /** The names that have an in-game save here ("Hexen (USA).srm"). */
    internal fun savedFiles(): Set<String> = space.list(listOf(DataKind.Saves.dir)).mapTo(HashSet()) { it.name }

    /** [player]'s pak in [name]'s save. */
    internal fun pakIn(name: String, player: Int): PakFile.Pak =
        try { synchronized(SrmSync) { PakChange.paks(space, name)[player] } } catch (e: IOException) { PakFile.Damaged }

    internal fun deleteNote(player: Int, note: PakFile.Note): PakChange.Done = pakWork(saveName) {
        PakChange.delete(space, saveName, player, note) { keepSave(saveName) }
    }

    internal fun copyNote(player: Int, note: PakFile.Note, toName: String, toPlayer: Int): PakChange.Done = pakWork(toName) {
        PakChange.copy(space, saveName, player, note, toName, toPlayer) { keepSave(toName) }
    }

    /** A running game would write its own paks over the change. */
    private fun pakWork(changed: String, job: () -> PakChange.Done): PakChange.Done = synchronized(SrmSync) {
        if (com.joeysretro.joey64.MainActivity.gameRunning) return PakChange.Done.InPlay
        try {
            for (n in setOf(saveName, changed)) SrmSync.push(context, n)
            (space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.invalidateAfterSync()
            job().also { if (it == PakChange.Done.Ok) dropWorkingCopy("$changed.srm") }
        } catch (e: Exception) { JLog.e(TAG, "Controller Pak: $e"); PakChange.Done.Failed }
    }

    /** The save as it is, in backups; no older backup goes for it, however many notes are changed in a row. */
    private fun keepSave(name: String): Boolean = change("$name.srm").keep { SaveBackups.keepAside(space, "$name.srm") }

    fun labelState(slot: Int, label: com.joeysretro.joey64.states.StateLabels.Label): Boolean =
        GameStates(context, saveName, space).setLabel(slot, label.name, label.pinned)

    fun deleteState(slot: Int): Boolean =
        if (slot == RECOVERY) { GameStates.Recovery.clear(context, saveName); true }
        else GameStates(context, saveName, space).deleteSlot(slot)

    /** The save states another one replaced, kept in backups/ ([ReplacedStates]). */
    internal fun replaced(): List<ReplacedStates.Kept> = try {
        space.invalidateListing(listOf(DataKind.Backups.dir))
        ReplacedStates.list(space.list(listOf(DataKind.Backups.dir)), saveName)
    } catch (e: Exception) { JLog.w(TAG, "can't list the replaced save states: $e"); emptyList() }

    internal fun replacedPicture(k: ReplacedStates.Kept): ByteArray? = ReplacedStates.picture(space, k)

    /** Puts [k] in [into]; the state that is there takes its place in the list ([mayReplace]), else the slot must be empty. */
    internal fun putReplaced(k: ReplacedStates.Kept, into: Int, mayReplace: Boolean): Boolean =
        GameStates(context, saveName, space).putReplaced(k, into, mayReplace)

    internal fun deleteReplaced(k: ReplacedStates.Kept): Boolean = ReplacedStates.delete(space, k)

    /** A picked folder: the core's working copy in `files/saves` goes, so the next start takes the folder's. */
    private fun dropWorkingCopy(name: String) {
        if (folder.isInternal) return
        File(File(context.filesDir, DataKind.Saves.dir), name).delete()
        SrmSync.forgetFile(context, name)
    }

    companion object {
        private const val TAG = "Joey64SaveManager"
        /** The recovery state's place in [states]. */
        const val RECOVERY = -1

        internal fun backupRows(saveName: String, list: List<com.joeysretro.joey64.launcher.storage.SpaceEntry>): List<Backup> {
            val names = list.map { it.name }
            val sizes = list.associate { it.name to it.size }
            return SrmSync.names(saveName).flatMap { save ->
                val ext = backupExt(saveName, save)
                // Preserve numeric suffix order within a minute when the stable sort merges save types.
                listOf(ext, BackupRules.KEPT + ext).flatMap { e -> BackupRules.backupsOf(saveName, names, e).asReversed().map {
                    Backup(it, save, BackupRules.stampOf(saveName, it, e), sizes[it] ?: 0L)
                } }
            }.sortedByDescending { it.at }
        }

        /** The backups' ending for [saveFile], as SaveBackups names them: ".srm", or ".ndd.disk_save.zip" for a disk save. */
        fun backupExt(saveName: String, saveFile: String): String =
            if (saveFile.endsWith(".srm")) ".srm" else saveFile.removePrefix(saveName) + ".zip"

        fun stateLabel(words: com.joeysretro.joey64.launcher.text.Words, slot: Int) = if (slot == RECOVERY) words.get(com.joeysretro.joey64.R.string.state_recovery) else StateSlots.label(words, slot)

        /** "290 KB", "1.1 MB", "64.9 MB". */
        fun sizeLabel(words: com.joeysretro.joey64.launcher.text.Words, bytes: Long): String = when {
            bytes < 1024 -> words.plural(com.joeysretro.joey64.R.plurals.saves_page_size_bytes, bytes.toInt(), bytes.toInt())
            bytes < 1024 * 1024 -> words.get(com.joeysretro.joey64.R.string.saves_page_size_kb, ((bytes + 512) / 1024).toInt())
            else -> words.get(com.joeysretro.joey64.R.string.saves_page_size_mb, bytes / (1024.0 * 1024.0))
        }

        /** The empty slots in one line: "Slots 3-10 are empty", "Slots 2, 4-10 are empty", "Slot 10 is empty"; null when none are. */
        fun emptySlots(words: com.joeysretro.joey64.launcher.text.Words, used: Set<Int>): String? {
            val empty = (1..StateSlots.COUNT).filter { it !in used }
            if (empty.isEmpty()) return null
            val runs = mutableListOf<IntRange>()
            for (n in empty) if (runs.isNotEmpty() && runs.last().last == n - 1) runs[runs.lastIndex] = runs.last().first..n else runs += n..n
            val text = runs.joinToString(words.get(com.joeysretro.joey64.R.string.saves_page_slots_separator)) { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
            return words.plural(com.joeysretro.joey64.R.plurals.saves_page_empty_slots, empty.size, text)
        }
    }
}
