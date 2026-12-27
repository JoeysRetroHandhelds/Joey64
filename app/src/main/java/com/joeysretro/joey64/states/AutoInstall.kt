package com.joeysretro.joey64.states

import java.io.File
import java.io.FileOutputStream
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.launcher.storage.raw

/** Under the game's view lock. Keep the outgoing tail until the new Auto reads back intact.
 * A refused rollback leaves the old bytes in place for recovery, never overwritten on retry. */
internal class AutoInstall(private val space: FileSpace, private val game: String, private val stage: File? = null,
                           /** Names the data folder [space] is (kept only as a checksum): a journal of another one isn't undone here. */
                           private val folder: String? = null) {
    private fun path(name: String) = listOf(DataKind.States.dir, name)
    private fun name(n: Int) = StateSlots.fileName(game, StateSlots.auto(n))
    private fun picture(n: Int) = StateSlots.thumbnailName(game, StateSlots.auto(n))

    private fun matches(name: String, bytes: ByteArray): Boolean = holds(name, bytes) == true

    /** Whether the folder has [name] with exactly [bytes]; null when it couldn't be opened just now and isn't known to be gone. */
    private fun holds(name: String, bytes: ByteArray): Boolean? {
        val input = space.openRead(path(name)) ?: return if (gone(name)) false else null
        input.use {
            val buffer = ByteArray(65536)
            var pos = 0
            while (pos < bytes.size) {
                val n = it.read(buffer, 0, minOf(buffer.size, bytes.size - pos))
                if (n <= 0) return false
                for (i in 0 until n) if (bytes[pos+i] != buffer[i]) return false
                pos += n
            }
            return it.read() == -1
        }
    }

    /** A listing that worked shows no [name], or a folder with nothing in it yet; never a look that failed. */
    private fun gone(name: String): Boolean {
        if (space.knownAbsent(path(name))) return true
        val names = when (val raw = space.raw()) {
            is TreeSpace -> raw.freshNames(DataKind.States.dir)
            else -> if (space.unlisted(listOf(DataKind.States.dir))) null else space.list(listOf(DataKind.States.dir)).map { it.name }
        }
        // Some providers list a folder that has files as empty: asked by name too.
        return names != null && names.isEmpty() && !space.exists(path(name))
    }

    // A private, per-stage record of rename intents. Never take provider paths from disk.
    // Each byte identifies one legal move. A killed process can leave the last move unperformed.
    private val journal = stage?.let { File(it,"auto.moves") }
    private val folderMark = stage?.let { File(it,"auto.folder") }
    private val folderSum = folder?.let { f -> java.util.zip.CRC32().apply { update(f.toByteArray()) }.value.toString(16) }
    /** The journal was written in another data folder, picked since: its moves were made there, none of them here. */
    private fun ofAnotherFolder(): Boolean {
        val mark = folderMark?.takeIf { it.isFile } ?: return false
        return folderSum != null && mark.readText() != folderSum
    }
    private val moves by lazy {
        buildList {
            for (n in 1..StateSlots.AUTO_MAX) {
                for ((a,b) in listOf(name(n) to name(minOf(n+1,StateSlots.AUTO_MAX)),picture(n) to picture(minOf(n+1,StateSlots.AUTO_MAX)))) {
                    if (n < StateSlots.AUTO_MAX) add(a to b)
                    add(a to "$a.old")
                    add("$a.old" to "$a.old2")
                }
            }
            add(name(1)+".new" to name(1))
        }
    }

    private fun record(move: Pair<String,String>) {
        val file = journal ?: return
        val index = moves.indexOf(move)
        check(index >= 0)
        if (!file.exists() && folderSum != null) FileOutputStream(folderMark!!).use { it.write(folderSum.toByteArray()); it.fd.sync() }
        FileOutputStream(file,true).use { it.write(index); it.fd.sync() }
    }

    private fun rollback(undo: List<Pair<String,String>>): Boolean {
        for ((a,b) in undo.asReversed()) {
            if (!space.exists(path(a))) {
                if (!space.exists(path(b)) || !space.rename(path(b),a)) return false
            }
        }
        return journal == null || !journal.exists() || journal.delete()
    }

    /** Called before rewriting .new. Null means pending provider recovery. True means
     * this exact staged item already reached Auto and must not be rotated a second time. */
    fun recover(keep: Int, expected: ByteArray): Boolean? {
        val file = journal ?: return false
        if (!file.exists()) return false
        return try {
            // This very save still waits beside the slots, written whole before the first move: the same folder, picked again
            // under another name, whose moves are undone as ever.
            val other = ofAnotherFolder() && !(holds(name(1)+".new",expected) ?: return null)
            val undo = if (file.length() > StateSlots.AUTO_MAX * 2 + 3) null
                else file.readBytes().map { moves.getOrNull(it.toInt()) }.takeIf { null !in it }?.filterNotNull()
            // Every move made and Auto is this very save: the same folder, also when it was picked again under another name.
            if (undo != null && undo.lastOrNull() == moves.last() && !space.exists(path(name(1)+".new")) &&
                (if (other) holds(name(1),expected) ?: return null else matches(name(1),expected))) {
                finish(keep,undo)
                true
            } else if (other) { if (file.delete()) false else null }
            else if (undo != null && rollback(undo)) false else null
        } catch (_: Exception) { null }
    }

    // Only retire the outgoing files after a verified publication. One refused delete
    // can leave a shadow alongside a good tail. Use a different name on the next rotation.
    private fun finish(keep: Int, undo: List<Pair<String,String>>) {
        runCatching {
            val thumb = picture(1)
            if (space.exists(path("$thumb.new"))) {
                // A cold listing may have restored the old picture before publication resumed.
                if (space.exists(path(thumb))) space.delete(path(thumb))
                space.rename(path("$thumb.new"),thumb)
            }
        }
        for ((a,b) in undo) if (b=="$a.old") {
            for (old in listOf("$a.old","$a.old2")) runCatching { space.delete(path(old)) }
        }
        for (n in keep+1..StateSlots.AUTO_MAX) {
            runCatching { space.delete(path(name(n))) }
            runCatching { space.delete(path(picture(n))) }
        }
        // QuitStage.clear removes the journal along with the successfully committed stage.
    }

    fun install(keep: Int, expected: ByteArray): Boolean {
        require(keep in 1..StateSlots.AUTO_MAX)
        val undo = mutableListOf<Pair<String,String>>()
        fun move(a: String, b: String) {
            check(!space.exists(path(b)))
            val item=a to b
            record(item)
            undo.add(item)
            check(space.rename(path(a),b))
        }
        try {
            if (journal?.exists()==true) return false
            val incoming = name(1) + ".new"
            if (expected.isEmpty() || !matches(incoming, expected)) return false
            for (n in keep downTo 1) {
                for ((a,b) in listOf(name(n) to name(minOf(n+1,StateSlots.AUTO_MAX)), picture(n) to picture(minOf(n+1,StateSlots.AUTO_MAX)))) {
                    if (!space.exists(path(a))) continue
                    if (n == keep) {
                        // The normal recovery reader knows .old. Keep the newest backup there.
                        if (space.exists(path("$a.old"))) move("$a.old","$a.old2")
                        move(a,"$a.old")
                    } else move(a,b)
                }
            }
            move(incoming,name(1))
            check(matches(name(1), expected))
        } catch (_: Exception) {
            runCatching { rollback(undo) }
            return false
        }
        finish(keep,undo)
        return true
    }
}
