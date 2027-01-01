package com.joeysretro.joey64.saves

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.WholeFile
import java.io.IOException

/** The four Controller Paks in a game's save, read, and changed one note at a time ([PakFile]). */
internal object PakChange {
    private const val TAG = "Joey64Paks"

    enum class Done { Ok, Same, Full, Room, Damaged, InPlay, Failed }

    private fun path(saveName: String) = listOf(DataKind.Saves.dir, "$saveName.srm")
    private fun at(player: Int) = FzSaves.MEMPAK_AT + player * FzSaves.MEMPAK_SIZE

    fun pakOf(srm: ByteArray, player: Int): ByteArray = srm.copyOfRange(at(player), at(player) + FzSaves.MEMPAK_SIZE)

    /** The save of [saveName], null when there is none; an IOException when it can't be read whole. */
    fun save(space: FileSpace, saveName: String): WholeFile.Was? =
        WholeFile.read(space, path(saveName), most = FzSaves.SRM_SIZE, possible = { it == FzSaves.SRM_SIZE })?.also {
            if (it.bytes.size != FzSaves.SRM_SIZE) throw IOException("$saveName.srm has ${it.bytes.size} bytes")
        }

    /** The four players' paks; all unused without a save. */
    fun paks(space: FileSpace, saveName: String): List<PakFile.Pak> {
        val save = save(space, saveName) ?: return List(FzSaves.MEMPAKS) { PakFile.Unused }
        return (0 until FzSaves.MEMPAKS).map { PakFile.read(pakOf(save.bytes, it)) }
    }

    /** [note], as the page showed it, off [player]'s pak. [keep] puts the save as it is in backups first. */
    fun delete(space: FileSpace, saveName: String, player: Int, note: PakFile.Note, keep: (hasSave: Boolean) -> Boolean): Done {
        val was = save(space, saveName) ?: return Done.Failed
        val pak = pakOf(was.bytes, player)
        val there = find(pak, note) ?: return if (PakFile.read(pak) == PakFile.Damaged) Done.Damaged else Done.Failed
        return write(space, saveName, was, player, PakFile.delete(pak, there), gone = there.key, keep = keep)
    }

    /**
     * [note], as the page showed it on [player]'s pak of [saveName], onto [toPlayer]'s of [toName]. A pak never used is
     * formatted and a game without a save gets a blank one, as the core starts them. The note itself stays where it is.
     */
    fun copy(space: FileSpace, saveName: String, player: Int, note: PakFile.Note, toName: String, toPlayer: Int, keep: (hasSave: Boolean) -> Boolean): Done {
        val from = save(space, saveName) ?: return Done.Failed
        val source = pakOf(from.bytes, player)
        val there = find(source, note) ?: return if (PakFile.read(source) == PakFile.Damaged) Done.Damaged else Done.Failed
        val was = if (toName == saveName) from else save(space, toName)
        var pak = was?.let { pakOf(it.bytes, toPlayer) } ?: pakOf(FzSaves.blankSrm(), toPlayer)
        val now = PakFile.read(pak)
        when (PakFile.refuses(now, there)) {
            PakFile.No.Same -> return Done.Same
            PakFile.No.Full -> return Done.Full
            PakFile.No.Room -> return Done.Room
            PakFile.No.Damaged -> return Done.Damaged
            null -> {}
        }
        if (now == PakFile.Unused) pak = pakOf(FzSaves.blankSrm(), toPlayer)
        return write(space, toName, was, toPlayer, PakFile.add(pak, there, PakFile.data(source, there)), came = there.key, keep = keep)
    }

    /** The note the page showed, if the pak still has it byte for byte in the same place. */
    private fun find(pak: ByteArray, note: PakFile.Note): PakFile.Note? =
        (PakFile.read(pak) as? PakFile.Good)?.notes?.firstOrNull { it.index == note.index && it.entry.contentEquals(note.entry) && it.chain == note.chain }

    private fun write(space: FileSpace, saveName: String, was: WholeFile.Was?, player: Int, pak: ByteArray, gone: String? = null, came: String? = null, keep: (hasSave: Boolean) -> Boolean): Done {
        val before = was?.bytes ?: FzSaves.blankSrm()
        // Read as a game would: every other note is there with the same bytes, and nothing but this pak changed.
        val old = pakOf(before, player)
        fun held(p: ByteArray, without: String?) = (PakFile.read(p) as? PakFile.Good)?.notes?.filter { it.key != without }
            ?.map { n -> n.key to PakFile.data(p, n).asList() }?.sortedBy { it.first }
        val others = if (PakFile.read(old) == PakFile.Unused) emptyList() else held(old, gone)
        if (others == null || held(pak, came) != others || came != null && (PakFile.read(pak) as PakFile.Good).notes.none { it.key == came }) {
            JLog.e(TAG, "$saveName player ${player + 1}: the changed pak doesn't read back right, nothing written")
            return Done.Failed
        }
        if (!keep(was != null)) { JLog.e(TAG, "$saveName: not changed, it couldn't be backed up first"); return Done.Failed }
        val out = before.copyOf().also { pak.copyInto(it, at(player)) }
        val ok = if (was == null) WholeFile.create(space, path(saveName), out) else WholeFile.replace(space, path(saveName), was, out)
        JLog.i(TAG, "$saveName player ${player + 1}: ${if (gone != null) "note deleted" else "note copied here"}: $ok")
        return if (ok) Done.Ok else Done.Failed
    }
}
