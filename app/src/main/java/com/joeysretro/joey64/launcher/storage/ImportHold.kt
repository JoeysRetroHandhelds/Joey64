package com.joeysretro.joey64.launcher.storage

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.saves.NoSpace

/** Why an import stopped before its plan ([SaveTransfer.readyForImport]); [place]: where the data folder is. */
data class ImportHold(val why: Why, val place: NoSpace.Place? = null) {
    enum class Why {
        CardOut, AccessLost, Full,
        /** None of those for certain, and the saves are whole in Joey64's own storage. */
        StillHere,
        /** Nor that: a save is still being written, or what waits couldn't be read. The page says only that nothing was copied. */
        Unknown,
    }

    fun text(words: Words): String? = when (why) {
        Why.CardOut -> words.get(R.string.import_wait_card)
        Why.AccessLost -> words.get(R.string.import_wait_access)
        Why.Full -> place?.let { words.get(R.string.import_wait_full, NoSpace.on(words, it.name, it.kind)) }
        Why.StillHere -> words.get(R.string.import_wait_other)
        Why.Unknown -> null
    }

    companion object {
        /** A volume whose state Android didn't give. */
        private const val NOT_TOLD = "not told"
        private val OUT = setOf(null, Environment.MEDIA_REMOVED, Environment.MEDIA_BAD_REMOVAL, Environment.MEDIA_UNMOUNTED, Environment.MEDIA_EJECTING)

        /** [sizes]: the bytes of each save still waiting in Joey64's own storage; [written]: no save is still being written there. */
        fun of(context: Context, written: Boolean, sizes: List<Long>): ImportHold {
            val tree = DataFolders.current(context).treeUri
            val out = tree != null && cardOut(context, tree)
            val held = tree == null || context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }
            val place = NoSpace.placeOf(context, tree)
            return ImportHold(why(out, held, place.free, sizes, written), place)
        }

        /** The card first: one that's out can look like lost access, and its free space can't be read. */
        internal fun why(cardOut: Boolean, held: Boolean, free: Long?, sizes: List<Long>, written: Boolean): Why = when {
            cardOut -> Why.CardOut
            !held -> Why.AccessLost
            // The largest alone: each goes by itself, so ones that only don't fit together would have gone in part.
            sizes.isNotEmpty() && NoSpace.isFull(free, sizes.max()) -> Why.Full
            written && sizes.isNotEmpty() -> Why.StillHere
            else -> Why.Unknown
        }

        fun cardOut(context: Context, tree: Uri): Boolean = cardOut(tree.authority, volumeOf(tree)) { stateOf(context, it) }

        /** Android's own storage only, and a card's volume id ("1A2B-3C4D"): "primary" and "home" are internal storage. */
        internal fun cardOut(authority: String?, volume: String?, state: (String) -> String?): Boolean =
            authority == RomFolders.EXTERNAL_STORAGE && volume != null && volume.matches(Regex("[0-9A-Fa-f-]{4,}")) && state(volume) in OUT

        private fun volumeOf(tree: Uri): String? = try { DocumentsContract.getTreeDocumentId(tree).substringBefore(':') } catch (e: Exception) { null }

        /** Null: Android doesn't list the volume at all. */
        private fun stateOf(context: Context, volume: String): String? = try {
            val sm = context.getSystemService(StorageManager::class.java)
            if (sm == null) NOT_TOLD else sm.storageVolumes.firstOrNull { it.uuid.equals(volume, ignoreCase = true) }?.state
        } catch (e: Exception) { JLog.w("Joey64Import", "can't read the storage volumes: $e"); NOT_TOLD }
    }
}
