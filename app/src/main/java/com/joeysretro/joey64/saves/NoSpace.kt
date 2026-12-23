package com.joeysretro.joey64.saves

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.PlaceKind

/**
 * Not enough space to save (approved problem screens, scratchpad build_problems2.py / problems2_mock.png, "Approve as
 * drawn" 2026-11-08, screen 5): a state, a screenshot or the game's own save that couldn't be written because the
 * storage is full says why, over the paused game, instead of "wasn't saved · The log has the details".
 */
object NoSpace {
    enum class What { State, Screenshot, GameSave }

    /** Where a write went and how much room it has; [free] null when Android doesn't say. */
    class Place(val name: String, val free: Long?, val kind: PlaceKind = PlaceKind.Named)

    /** Room a write leaves for the file system's own use: under this much free, a failed write counts as a full disk. */
    const val MARGIN = 256L * 1024

    /** True when [need] bytes can't fit in [free] (a failed write on a disk that still has room is some other problem). */
    fun isFull(free: Long?, need: Long) = free != null && free < need + MARGIN

    /** The popup's title. */
    val TITLE = R.string.ingame_nospace_title

    /** The popup's text. [slot] names the state ("Slot 3", "Auto"); [own] is the game's own save, which is in [place] always. */
    fun text(words: Words, what: What, slot: String?, place: String, kind: PlaceKind, free: Long, need: Long): String {
        val f = SaveManager.sizeLabel(words, free)
        val on = on(words, place, kind)
        val n = SaveManager.sizeLabel(words, need)
        return when (what) {
            What.State -> words.get(R.string.ingame_nospace_state, slot ?: words.get(R.string.ingame_nospace_the_state), on, f, n)
            What.Screenshot -> words.get(R.string.ingame_nospace_screenshot, on, f, n)
            What.GameSave -> words.get(R.string.ingame_nospace_game_save, place, f, n)
        }
    }

    /**
     * "on the SD card" as drawn, "in internal storage", "on SanDisk SD card" for a named one. [place] is the storage's
     * name as placeOf / FolderNames give it, [kind] which storage it is.
     */
    fun on(words: Words, place: String, kind: PlaceKind): String = when (kind) {
        PlaceKind.SdCard -> words.get(R.string.ingame_nospace_on_the, place)
        PlaceKind.Internal -> words.get(R.string.ingame_nospace_in_internal)
        PlaceKind.Named -> words.get(R.string.ingame_nospace_on, place)
    }

    /** Joey64's own storage (the app's files), or the volume a picked data folder is on. */
    fun placeOf(context: Context, tree: Uri?): Place {
        if (tree == null) return Place(context.getString(R.string.storage_internal), freeAt(context.filesDir.path), PlaceKind.Internal)
        val name = try { FolderNames.of(context, tree) } catch (e: Exception) { null }
        val volume = try { DocumentsContract.getTreeDocumentId(tree).substringBefore(':') } catch (e: Exception) { null }
        return Place(name?.place ?: context.getString(R.string.storage_picked_folder), volume?.let { freeOnVolume(context, it) }, name?.kind ?: PlaceKind.Named)
    }

    private fun freeOnVolume(context: Context, volume: String): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val sm = context.getSystemService(StorageManager::class.java) ?: return null
        val v = sm.storageVolumes.firstOrNull { if (volume == "primary") it.isPrimary else it.uuid.equals(volume, ignoreCase = true) } ?: return null
        return v.directory?.path?.let { freeAt(it) }
    }

    private fun freeAt(path: String): Long? = try { StatFs(path).availableBytes } catch (e: Exception) {
        JLog.w("Joey64NoSpace", "can't read the free space at $path: $e"); null
    }
}
