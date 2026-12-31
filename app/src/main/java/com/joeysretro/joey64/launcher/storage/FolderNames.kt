package com.joeysretro.joey64.launcher.storage

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.joeysretro.joey64.R

/**
 * How a picked folder is named on screen: its storage ("Internal storage", "SD card") and the folders down to it.
 * [kind] says which of those the storage is, so code never compares the shown name.
 */
data class FolderName(val place: String, val folders: List<String>, val kind: PlaceKind = PlaceKind.Named)

/** A storage's kind: Android's own (internal), an SD card Android gives no name, or one with its own name. */
enum class PlaceKind { Internal, SdCard, Named }

object FolderNames {
    /** Android's name of each storage seen, by its id and the language it's in. Pages name folders as they draw, and the list can wait for a card. */
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun key(volume: String) = volume.lowercase() + "|" + java.util.Locale.getDefault().toLanguageTag()

    /** Reads the storages' names, off the main thread, ahead of the first page that shows one. */
    fun warm(context: Context) {
        for (v in context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()) v.uuid?.let { names[key(it)] = v.getDescription(context) }
    }

    fun of(context: Context, tree: Uri): FolderName {
        val docId = DocumentsContract.getTreeDocumentId(tree)
        val path = docId.substringAfter(':', "").split('/').filter { it.isNotEmpty() }
        val (place, kind) = placeName(context, docId.substringBefore(':'))
        return FolderName(place, path, kind)
    }

    private fun placeName(context: Context, volume: String): Pair<String, PlaceKind> {
        if (volume == RomFolderRules.PRIMARY) return context.getString(R.string.storage_internal) to PlaceKind.Internal
        val named = names[key(volume)] ?: run { warm(context); names[key(volume)] }
            ?: return context.getString(R.string.storage_sd_card) to PlaceKind.SdCard
        // Android's own name for an unnamed card ("SD card") reads "on the SD card", as drawn.
        return named to (if (named.equals("SD card", ignoreCase = true)) PlaceKind.SdCard else PlaceKind.Named)
    }
}
