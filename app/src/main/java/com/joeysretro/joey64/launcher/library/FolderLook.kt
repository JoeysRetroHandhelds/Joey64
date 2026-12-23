package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry

/**
 * What an import saw of the picked folder, for its record in reports (reports/ImportRecords; server
 * migrations/0019-import-folder.sql), so one that found nothing can be told from one that looked in the wrong place. Fixed
 * words and numbers only: a folder with any other name is [Picked.Other] when picked and nothing at all when seen.
 */
data class FolderLook(
    val picked: Picked,
    /** Each known name seen, and how many folders below the picked one the nearest is (1: right in it). */
    val seen: Map<Known, Int> = emptyMap(),
    /** Saves of a format or size this import can't use. */
    val unusable: Int = 0,
    /** The picked folder, or one in it that was looked at, couldn't be read. */
    val readFailed: Boolean = false,
) {
    /** The kind of folder picked; [id] is the word sent (validate.js PICKED). */
    enum class Picked(val id: String) {
        Storage("storage"), RetroArch("retroarch"), M64Plus("m64plus"), GameData("gamedata"),
        Saves("saves"), States("states"), Game("game"), Other("other"),
    }

    /** The folder names looked out for, in any case; [key] is the number sent (validate.js IMPORT_SEEN). */
    enum class Known(val folder: String, val key: String, val picked: Picked) {
        RetroArch("RetroArch", "seenRetroArch", Picked.RetroArch),
        M64Plus("M64Plus", "seenM64Plus", Picked.M64Plus),
        GameData(FzImport.GAME_DATA, "seenGameData", Picked.GameData),
        Saves("saves", "seenSaves", Picked.Saves),
        States("states", "seenStates", Picked.States);

        companion object { fun of(name: String) = entries.firstOrNull { it.folder.equals(name, ignoreCase = true) } }
    }

    companion object {
        /** [folders]: the picked folder's path in its storage; empty for the storage itself. */
        fun pickedKind(folders: List<String>): Picked {
            val name = folders.lastOrNull() ?: return Picked.Storage
            return Known.of(name)?.picked ?: if (FzSaves.romMd5(name) != null) Picked.Game else Picked.Other
        }

        /** Import from RetroArch: another emulator's save format, or an `.srm` that isn't the N64 cores' size (another system's too). */
        fun retroArchCantUse(e: SpaceEntry): Boolean {
            val ext = e.name.substringAfterLast('.', "").lowercase()
            return ext in RetroArchImport.OTHER_FORMAT_SAVES || ext == "srm" && e.size != RetroArchImport.N64_SRM_SIZE
        }

        /** Import from M64Plus FZ: RetroArch's `.srm`, or an FZ save file that is empty or larger than its kind can be. */
        fun fzCantUse(e: SpaceEntry): Boolean =
            e.name.endsWith(".srm", ignoreCase = true) || FzSaves.Part.of(e.name)?.let { e.size !in 1..it.max.toLong() } ?: false
    }
}

/**
 * [inner] as it is, noting what its listings show for a [FolderLook]. Lists nothing itself, so a look costs what it did and
 * finds what it did. [listing]: one folder's entries, null when it couldn't be read.
 */
class LookedAt(
    private val inner: FileSpace,
    private val cantUse: (SpaceEntry) -> Boolean,
    private val listing: (List<String>) -> List<SpaceEntry>?,
) : FileSpace by inner {
    private val listed = HashSet<List<String>>()
    private val seen = HashMap<FolderLook.Known, Int>()
    private var unusable = 0
    private var readFailed = false

    override fun list(dir: List<String>): List<SpaceEntry> {
        val entries = listing(dir)
        note(dir, entries)
        return entries ?: emptyList()
    }

    @Synchronized private fun note(dir: List<String>, entries: List<SpaceEntry>?) {
        if (entries == null) { readFailed = true; return }
        if (!listed.add(dir)) return
        for (e in entries) when {
            // Hidden files and Syncthing's conflict copies, as the imports leave them out.
            e.name.startsWith(".") || ".sync-conflict-" in e.name -> {}
            e.isDir -> FolderLook.Known.of(e.name)?.let { seen.merge(it, dir.size + 1, ::minOf) }
            cantUse(e) -> unusable++
        }
    }

    /** [failed]: the look itself ended in an error. */
    @Synchronized fun look(picked: FolderLook.Picked, failed: Boolean = false) = FolderLook(picked, seen.toMap(), unusable, readFailed || failed)
}
