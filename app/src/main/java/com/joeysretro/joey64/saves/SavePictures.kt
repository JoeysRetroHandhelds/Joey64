package com.joeysretro.joey64.saves

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SrmSync
import java.io.File
import java.security.MessageDigest

/**
 * A small picture beside each in-game save: the game as it last was before the player quit or left Joey64, when the save
 * changed in that play. `saves/pictures/<save>.<fingerprint of the save>.jpg`, so it only ever shows with the very save it
 * was made for: one another program changed has none, and a restored backup finds its own again. The save file itself stays as
 * it is, and other programs look for that by its own name. The last [MOST] of a save are kept. The save is always written
 * first; a picture that fails is only a picture.
 */
internal object SavePictures {
    private const val TAG = "Joey64SavePictures"
    val DIR = listOf(DataKind.Saves.dir, "pictures")
    const val MOST = 12
    const val WIDTH = 320
    private const val PRINT = 16
    private val NAME = Regex("""\.[0-9a-f]{$PRINT}\.jpg$""")

    /** [file]'s picture's name ("<game>.srm", a disk save) while it holds the bytes with SHA-256 [sha]. */
    fun name(file: String, sha: String) = "${file.removeSuffix(".srm")}.${sha.take(PRINT)}.jpg"

    private fun of(file: String, names: List<String>) = file.removeSuffix(".srm").let { b -> names.filter { NAME.find(it)?.range?.first == b.length && it.startsWith(b) } }

    /** The SHA-256 of `saves/[file]` in [space]; null when it isn't there or can't be read. */
    fun print(space: FileSpace, file: String): String? = try { space.openRead(SrmSync.savePath(file))?.use { i ->
        val d = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(1 shl 16)
        while (true) { val n = i.read(buf); if (n < 0) break; d.update(buf, 0, n) }
        d.digest().joinToString("") { "%02x".format(it) }
    } } catch (e: Exception) { null }

    /** The picture made for `saves/[file]` as it is now, or null. */
    fun find(space: FileSpace, file: String): ByteArray? = try {
        // No picture at all: a 64 MB disk save isn't read for nothing.
        if (of(file, space.list(DIR).map { it.name }).isEmpty()) null
        else print(space, file)?.let { read(space, name(file, it)) }
    } catch (e: Exception) { null }

    /** The picture of the version of [file] with SHA-256 [sha], or null. */
    fun of(space: FileSpace, file: String, sha: String): ByteArray? = try { read(space, name(file, sha)) } catch (e: Exception) { null }

    private fun read(space: FileSpace, name: String) = space.openRead(DIR + name)?.use { it.readBytes() }?.takeIf { it.isNotEmpty() }

    /** Keeps [jpeg] for `saves/[file]` as it is now. */
    fun keep(space: FileSpace, file: String, jpeg: ByteArray): Boolean = try { print(space, file)?.let { put(space, name(file, it), jpeg) } == true }
        catch (e: Exception) { JLog.w(TAG, "$file: no picture: $e"); false }

    /** [jpeg] as the picture [name] (from [name]), then the oldest past [MOST] go. */
    fun put(space: FileSpace, name: String, jpeg: ByteArray): Boolean {
        if (!space.exists(DIR + DataKind.NO_MEDIA)) space.openWrite(DIR + DataKind.NO_MEDIA).close()
        if (!FileCopy.writeChecked(jpeg.inputStream(), space, DIR + name)) return false
        space.invalidateListing(DIR)
        val at = NAME.find(name)?.range?.first ?: return true
        val all = space.list(DIR).filter { it.name.length > at && it.name.startsWith(name.substring(0, at)) && NAME.find(it.name)?.range?.first == at && it.name != name }
        for (old in all.sortedByDescending { it.modified }.drop(MOST - 1)) space.delete(DIR + old.name)
        return true
    }

    /** How a game's working saves are as a play starts, to tell whether it changed them. */
    class Start(private val work: File, private val files: List<String>) {
        private fun state(f: String): Any? = File(work, f).let { if (!it.isFile) null else if (it.length() > SMALL) it.length() to it.lastModified() else MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList() }
        private val was = files.associateWith { try { state(it) } catch (e: Exception) { null } }
        /** The ones that are other than they were. */
        fun changed(): List<String> = files.filter { f -> try { state(f).let { it != null && it != was[f] } } catch (e: Exception) { false } }
        private companion object { const val SMALL = 2L shl 20 }
    }

    /** The game's picture now as it's kept here, or null. Blocks up to [timeoutMs]; the core draws no menu into it. */
    fun take(timeoutMs: Int): ByteArray? = try {
        val wide = com.joeysretro.joey64.NativeBridge.stateWide()
        com.joeysretro.joey64.NativeBridge.captureFrame(timeoutMs)?.takeIf { com.joeysretro.joey64.GpuRules.lit(it) }
            ?.let { com.joeysretro.joey64.states.FramePicture.encodePng(it, WIDTH, trim = null, wide = wide) }
            ?.let { com.joeysretro.joey64.states.GameStates.decodePreview(it) }?.let { b ->
                java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it); b.recycle() }.toByteArray()
            }
    } catch (e: Throwable) { JLog.w(TAG, "no picture of the game: $e"); null }
}
