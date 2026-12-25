package com.joeysretro.joey64.states

import android.content.Context
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException
import java.util.Properties

/**
 * A quit save waiting to go into the data folder (2026-11-14):
 * Joey64's own storage takes it in a few tenths of a second, where the Thor's SD card
 * took 1.5-8 s, and [GameStates] shows it as the Auto save state until it's in. One per game, in
 * `files/quitsave/<save name>/`: `mem` (the core's state as it gave it, unpacked: packing it took longer than the
 * write), `achv` (the achievements' progress, when there is some), `picture.png`, `info.properties` (saved_at, keep).
 * Each file is written to `.part` and renamed, the info last, so a staged save is whole or absent.
 *
 * Quit saves staged before it that couldn't go in yet (the data folder out of reach) wait in
 * `files/quitsave-older/<save name>/1, 2, ...` (1 the newest of them), so a new quit doesn't write over them (review
 * 2026-11-15); they go in oldest first.
 */
internal object QuitStage {
    private const val TAG = "Joey64States"
    private const val DIR = "quitsave"
    private const val OLDER = "quitsave-older"
    private const val STATE = "mem"
    private const val ACHV = "achv"
    private const val VRU = "vru"
    private const val WIDE = "wide"
    private const val CHEATS = "cheats"
    private const val PICTURE = "picture.png"
    private const val INFO = "info.properties"
    private const val DAMAGED = "damaged"

    private fun checksum(data: ByteArray) = java.util.zip.CRC32().apply { update(data) }.value

    /** A staged file isn't the one written: trying again can't help, unlike a data folder out of reach. */
    class Damaged(message: String) : IOException(message)

    /** Takes a damaged save in [dir] out of the queue, so later ones go in; the newest such one is kept in [older]. */
    fun setAside(dir: File, older: File): Boolean {
        val to = File(older, DAMAGED)
        clear(to)
        older.mkdirs()
        return !to.exists() && dir.renameTo(to)
    }

    class Staged(private val dir: File, val savedAt: Long, val keep: Int, private val info: Properties) {
        private fun payload(name: String): ByteArray? {
            val file = File(dir, name)
            if (!info.containsKey("format")) return file.takeIf { it.isFile }?.readBytes()
            val expected = info.getProperty("$name.size").toLong()
            if (expected < 0) return null
            if (!file.isFile || file.length() != expected) throw Damaged("missing staged $name")
            val bytes = file.readBytes()
            if (bytes.size.toLong() != expected || checksum(bytes) != info.getProperty("$name.crc").toLong())
                throw Damaged("damaged staged $name")
            return bytes
        }

        fun mem(): ByteArray = payload(STATE) ?: throw Damaged("missing staged state")
        fun achv(): ByteArray? = payload(ACHV)
        fun vru(): ByteArray? = payload(VRU)
        /** Null too for one staged before Joey64 kept it. */
        fun wide(): ByteArray? = if (info.containsKey("$WIDE.size")) payload(WIDE) else null
        fun cheats(): ByteArray? = if (info.containsKey("$CHEATS.size")) payload(CHEATS) else null
        fun picture(): ByteArray? = try { File(dir, PICTURE).takeIf { it.isFile }?.readBytes() } catch (e: IOException) { null } catch (e: OutOfMemoryError) { null } // report 1385: shown without its picture
    }

    fun rootOf(context: Context) = File(context.filesDir, DIR)
    fun dirOf(context: Context, saveName: String) = File(rootOf(context), saveName)
    fun olderOf(context: Context, saveName: String) = File(File(context.filesDir, OLDER), saveName)

    /** The save names with a quit save staged (the newest, or only older ones). */
    fun waiting(context: Context): List<String> = waitingIn(rootOf(context), File(context.filesDir, OLDER))
    internal fun waitingIn(root: File, olderRoot: File? = null): List<String> =
        ((root.listFiles() ?: emptyArray()).filter { read(it) != null }.map { it.name } +
            (olderRoot?.listFiles() ?: emptyArray()).filter { olderIn(it).isNotEmpty() }.map { it.name }).distinct().sorted()

    /** The older staged saves in [older], newest first, with their folders. */
    private fun olderIn(older: File): List<Pair<File, Staged>> =
        (older.listFiles() ?: emptyArray()).mapNotNull { f -> f.name.toIntOrNull()?.let { it to f } }.sortedBy { it.first }
            .mapNotNull { (_, f) -> read(f)?.let { f to it } }

    /** Every staged quit save of one game, newest first: [dir]'s, then the older ones in [older]. */
    fun all(dir: File, older: File): List<Pair<File, Staged>> = listOfNotNull(read(dir)?.let { dir to it }) + olderIn(older)

    /**
     * [dir]'s staged save becomes the newest older one in [older] (1), those there move one on, and any past
     * [maxOlder] go (they'd go anyway as it goes in: past what's kept). False when one couldn't be moved.
     */
    fun pushOlder(dir: File, older: File, maxOlder: Int): Boolean {
        if (read(dir) == null) return true
        older.mkdirs()
        val olds = (older.listFiles() ?: emptyArray()).mapNotNull { f -> f.name.toIntOrNull()?.let { it to f } }.sortedByDescending { it.first }
        for ((n, f) in olds) {
            if (n + 1 > maxOlder) clear(f)
            else if (!f.renameTo(File(older, "${n + 1}"))) return false
        }
        if (maxOlder < 1) { clear(dir); return true }
        return dir.renameTo(File(older, "1"))
    }

    /** Build the replacement away from the visible slots. A full disk or failed rename must
     * leave every previously readable Auto available, including when the user keeps just one.
     * The caller holds the game and view locks. Only numeric children are visible to readers. */
    fun replace(dir: File, older: File, keep: Int, build: (File) -> Boolean): Boolean {
        require(keep >= 1)
        val next = File(older, "next")
        clear(next)
        if (next.exists() || !build(next) || read(next)?.keep != keep) return false
        if (read(dir) != null) {
            val children = older.listFiles() ?: return false
            val entries = children.mapNotNull { f -> f.name.toIntOrNull()?.let { it to f } }
            for ((n, f) in entries.sortedByDescending { it.first }) {
                if (n < 1 || n == Int.MAX_VALUE) return false
                val to = File(older, (n + 1).toString())
                if (to.exists() || !f.renameTo(to)) return false
            }
            if (!dir.renameTo(File(older, "1"))) return false
        } else if (dir.exists()) {
            // An incomplete stage goes; one with a manifest that no longer fits its files is kept aside, not overwritten.
            if (File(dir, INFO).exists()) { if (!setAside(dir, older)) return false } else clear(dir)
        }
        dir.parentFile?.mkdirs()
        if (!next.renameTo(dir)) return false
        olderIn(older).drop(keep - 1).forEach { clear(it.first) }
        return true
    }

    /** The staged quit save in [dir], or null when there's none (or only part of one). */
    fun read(dir: File): Staged? {
        val info = File(dir, INFO)
        if (!info.isFile || !File(dir, STATE).isFile) return null
        val p = Properties()
        try { info.inputStream().use { p.load(it) } }
        catch (_: IOException) { return null }
        catch (_: IllegalArgumentException) { return null }
        val at = p.getProperty("saved_at")?.toLongOrNull() ?: return null
        val keep = p.getProperty("keep")?.toIntOrNull() ?: return null
        if (keep !in 1..StateSlots.AUTO_MAX || File(dir, STATE).length() <= 0) return null
        // Old info files have only saved_at and keep. Validate lengths while
        // listing, then verify checksums when loading or committing the bytes.
        if (p.containsKey("format")) {
            if (p.getProperty("format") != "2") return null
            for (name in listOf(STATE, ACHV, VRU, WIDE, CHEATS)) {
                if ((name == WIDE || name == CHEATS) && !p.containsKey("$name.size")) continue // staged before Joey64 kept it
                val size = p.getProperty("$name.size")?.toLongOrNull() ?: return null
                if (size == -1L && name != STATE) continue
                val file = File(dir, name)
                if (size < 0 || !file.isFile || file.length() != size) return null
                val crc = p.getProperty("$name.crc")?.toLongOrNull() ?: return null
                if (crc !in 0L..0xffffffffL) return null
            }
        }
        return Staged(dir, at, keep, p)
    }

    /** Stages [mem] (and [achv], [picture], [vru], [wide], [cheats]) in [dir], replacing what's there; false when it couldn't be written. */
    fun write(dir: File, mem: ByteArray, achv: ByteArray?, picture: ByteArray?, savedAt: Long, keep: Int, vru: ByteArray? = null, wide: ByteArray? = null,
              cheats: ByteArray? = null): Boolean =
        if (mem.isEmpty() || keep !in 1..StateSlots.AUTO_MAX) false else writeStage(dir, mem, achv, picture, savedAt, keep, vru, wide, cheats)

    private fun writeStage(dir: File, mem: ByteArray, achv: ByteArray?, picture: ByteArray?, savedAt: Long,
                           keep: Int, vru: ByteArray?, wide: ByteArray?, cheats: ByteArray?): Boolean = try {
        clear(dir)
        dir.mkdirs()
        put(dir, STATE, mem)
        if (achv != null) put(dir, ACHV, achv)
        if (vru != null) put(dir, VRU, vru)
        if (wide != null) put(dir, WIDE, wide)
        if (cheats != null) put(dir, CHEATS, cheats)
        if (picture != null) put(dir, PICTURE, picture)
        val p = Properties().apply {
            setProperty("format", "2")
            setProperty("saved_at", savedAt.toString())
            setProperty("keep", keep.toString())
            for ((name, bytes) in listOf(STATE to mem, ACHV to achv, VRU to vru, WIDE to wide, CHEATS to cheats)) {
                setProperty("$name.size", (bytes?.size ?: -1).toString())
                if (bytes != null) setProperty("$name.crc", checksum(bytes).toString())
            }
        }
        val part = File(dir, "$INFO.part")
        part.outputStream().use { p.store(it, null) }
        if (!part.renameTo(File(dir, INFO))) throw IOException("can't rename $INFO.part")
        true
    } catch (e: IOException) {
        JLog.e(TAG, "can't stage the quit save in ${dir.name}: $e")
        clear(dir); false
    }

    /** Removes [dir]'s staged quit save (the info first, so a cut-off clear leaves nothing that reads as staged). */
    fun clear(dir: File) {
        File(dir, INFO).delete()
        for (f in dir.listFiles() ?: emptyArray()) f.delete()
        dir.delete()
    }

    private fun put(dir: File, name: String, bytes: ByteArray) {
        val part = File(dir, "$name.part")
        part.writeBytes(bytes)
        if (part.length() != bytes.size.toLong()) throw IOException("short staged $name")
        if (!part.renameTo(File(dir, name))) throw IOException("can't rename $name.part")
    }
}
