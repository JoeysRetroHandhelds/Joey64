package com.joeysretro.joey64.launcher.library

/** A ROM file the scan found in a picked folder ([com.joeysretro.joey64.launcher.storage.RomFolders.scan]). */
data class FoundRom(val uri: String, val treeUri: String, val name: String, val size: Long, val modified: Long)

/**
 * A file the library already knows (the `files` table). [gameId] is null when it couldn't be read as a ROM.
 * [headerOnly]: a library update asked for its header again (`files.reread`, LibrarySchema.V9).
 */
data class KnownFile(val uri: String, val treeUri: String, val size: Long, val modified: Long, val gameId: Long?, val headerOnly: Boolean = false)

/**
 * What one scan has to do (plan, Phase 1: "cached by file size and date"):
 *  - [toRead]: new files, and known ones whose size or date changed, are read and hashed.
 *  - [unchanged]: known files with the same size and date keep their game; only `seen_at` moves.
 *  - [gone]: known files no longer in a folder that was scanned leave the library. A folder that
 *    couldn't be scanned (card out, permission taken away) loses nothing: its files stay, so
 *    pulling the SD card doesn't empty the library.
 *  - [headers]: unchanged files a library update marked: only their header is read, for their game ([gameIds]).
 */
data class ScanPlan(
    val toRead: List<FoundRom>, val unchanged: List<FoundRom>, val gone: List<String>,
    val headers: List<FoundRom> = emptyList(), val gameIds: Map<String, Long> = emptyMap(),
)

object ScanPlanner {
    /** A folder that listed [found] ROMs is read again when it lists none but had [hadGames] games last time. */
    fun relist(found: Int, hadGames: Int) = found == 0 && hadGames > 0

    /** What every document URI inside the folder at [folderUri] starts with (a path id's "/" is encoded). */
    fun childPrefix(folderUri: String) = "$folderUri%2F"

    /**
     * [keepUnder]: URI prefixes of folders that couldn't be listed ([childPrefix]); their known files aren't gone.
     * [rereadNotRomZips]: zips kept as not ROMs are read again even when unchanged (once after 2026-12-05: a zip
     * java.util.zip couldn't read, Deflate64 or a failed read, was kept as not a ROM for good; now it's read again).
     */
    fun plan(found: List<FoundRom>, known: List<KnownFile>, scannedTrees: Set<String>, keepUnder: Set<String> = emptySet(),
             rereadNotRomZips: Boolean = false): ScanPlan {
        val byUri = known.associateBy { it.uri }
        val toRead = ArrayList<FoundRom>()
        val unchanged = ArrayList<FoundRom>()
        val headers = ArrayList<FoundRom>()
        val gameIds = HashMap<String, Long>()
        for (f in found) {
            val k = byUri[f.uri]
            val again = rereadNotRomZips && k != null && k.gameId == null && ArchiveReader.isZip(f.name)
            if (k != null && k.size == f.size && k.modified == f.modified && !again) {
                unchanged += f
                if (k.headerOnly && k.gameId != null) { headers += f; gameIds[f.uri] = k.gameId }
            } else toRead += f
        }
        val foundUris = found.mapTo(HashSet()) { it.uri }
        val gone = known.filter { k -> k.treeUri in scannedTrees && k.uri !in foundUris && keepUnder.none { k.uri.startsWith(it) } }.map { it.uri }
        return ScanPlan(toRead, unchanged, gone, headers, gameIds)
    }

    /**
     * The name a game is listed under until box art brings a better one (Phase 2): the file's
     * name without its extension, so "Super Mario 64 (USA).zip" is "Super Mario 64 (USA)", as in
     * RetroArch's playlists; the header's name is upper-case and cut at 20 characters.
     */
    fun titleOf(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }
}
