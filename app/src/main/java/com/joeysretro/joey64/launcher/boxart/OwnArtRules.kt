package com.joeysretro.joey64.launcher.boxart

import com.joeysretro.joey64.launcher.storage.RomFolderRules
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import java.text.Normalizer
import java.util.Locale

/** A picture in the player's box art folder: [path] from the picked folder, its size and date as listed. */
data class OwnPicture(val path: List<String>, val size: Long, val modified: Long) {
    val name get() = path.last()
    internal val stem get() = name.substringBeforeLast('.')
    internal val dirs get() = path.dropLast(1)
}

/** One of a game's files: its [name] without extension and the folders it's in. */
data class RomName(val dirs: List<String>, val name: String)

/** Box art folder: where the covers are in a picked folder, and which one is which game's. */
object OwnArtRules {
    private val PICTURES = listOf("png", "jpg", "jpeg", "webp")
    private const val MEDIA = "downloaded_media"
    private const val COVERS = "covers"
    private const val NAMED_COVERS = "named_boxarts"
    /** ES-DE's other kinds of pictures (its user guide, "Manually copying game media files") and RetroArch's: never box art. */
    private val OTHER_KINDS = setOf("3dboxes", "backcovers", "custom", "fanart", "manuals", "marquees", "miximages", "physicalmedia",
        "screenshots", "titlescreens", "videos", "named_snaps", "named_titles", "named_logos")
    private const val MAX_DEPTH = 8
    private const val MAX_PICTURES = 50_000

    private fun low(s: String) = s.lowercase(Locale.ROOT)
    private fun isN64(name: String) = RomFolderRules.isN64FolderName(name) || low(name).trim() == "nintendo - nintendo 64" || low(name).trim() == "nintendo - nintendo 64dd"

    /**
     * The folders with covers, from the picked one ([picked]: its path, the last its own name). ES-DE, downloaded_media, a
     * system's folder and covers itself all lead to n64/covers; RetroArch's thumbnails to Named_Boxarts. Another folder is
     * taken whole. Empty: no N64 covers in it. Null: a folder couldn't be listed. [list] has a folder's entries.
     */
    fun coverFolders(picked: List<String>, list: (List<String>) -> List<SpaceEntry>?): List<List<String>>? {
        val top = dirs(emptyList(), list) ?: return null
        val media = top.firstOrNull { low(it) == MEDIA }
        val base = if (media != null) listOf(media) else emptyList()
        val systems = if (media != null) dirs(base, list) ?: return null else top
        val inMedia = media != null || picked.any { low(it) == MEDIA }
        val n64 = systems.filter(::isN64)
        if (n64.isNotEmpty()) return n64.map { s ->
            val dir = base + s
            val kinds = dirs(dir, list) ?: return null
            covers(kinds)?.let { dir + it } ?: dir
        }
        if (media != null || low(picked.lastOrNull().orEmpty()) == MEDIA) return emptyList()
        covers(top)?.let { return listOf(listOf(it)) }
        // One of ES-DE's other kinds picked itself, or another system's covers.
        if (inMedia) {
            val below = picked.drop(picked.indexOfLast { low(it) == MEDIA } + 1)
            if (below.isEmpty() || !isN64(below[0]) || below.getOrNull(1)?.let { low(it) in OTHER_KINDS } == true) return emptyList()
        }
        return listOf(emptyList())
    }

    /** The short name of the folder [folders] (from its storage down), null at the storage's top: every ES-DE player's is called covers. */
    fun label(folders: List<String>): String? = if (folders.any { low(it) == MEDIA }) "ES-DE" else folders.lastOrNull()

    private fun covers(kinds: List<String>) = kinds.firstOrNull { low(it) == COVERS } ?: kinds.firstOrNull { low(it) == NAMED_COVERS }

    private fun dirs(at: List<String>, list: (List<String>) -> List<SpaceEntry>?) =
        list(at)?.filter { it.isDir && !it.name.startsWith(".") }?.map { it.name }

    /** Every picture in [folders] and the folders inside them; null when one couldn't be listed, so nothing is taken for gone. */
    fun pictures(folders: List<List<String>>, list: (List<String>) -> List<SpaceEntry>?): List<OwnPicture>? {
        val out = ArrayList<OwnPicture>()
        fun walk(dir: List<String>, depth: Int, mirrors: Boolean): Boolean {
            for (e in list(dir) ?: return false) {
                if (e.name.startsWith(".")) continue
                if (e.isDir) {
                    // Inside covers the folders are the ROMs folder's own, whatever they're called.
                    if (depth < MAX_DEPTH && (mirrors || low(e.name) !in OTHER_KINDS) && !walk(dir + e.name, depth + 1, mirrors)) return false
                } else if (rank(e.name) >= 0 && e.size > 0) {
                    if (out.size >= MAX_PICTURES) return true
                    out += OwnPicture(dir + e.name, e.size, e.modified)
                }
            }
            return true
        }
        for (f in folders) if (!walk(f, 0, f.lastOrNull()?.let(::low) == COVERS)) return null
        return out
    }

    private fun rank(name: String) = PICTURES.indexOf(low(name.substringAfterLast('.', "")))

    /** A name as compared: upper and lower case alike, and characters RetroArch's packs can't have in a file name as "_". */
    private fun plain(name: String) = low(Normalizer.normalize(name.trim(), Normalizer.Form.NFC)).map { if (it in "&*/:`<>?\\|\"") '_' else it }.joinToString("")

    private const val REGION = "usa|europe|japan|world|asia|australia|austria|brazil|canada|china|france|germany|hong kong|italy|korea|netherlands|new zealand|" +
        "scandinavia|spain|sweden|taiwan|uk|united kingdom|u|e|j|g|f|s|i|a|w|ju|je|ue|jue|ntsc|pal|ntsc-u|ntsc-j"
    private const val LANGUAGE = "(?:en|fr|de|es|it|nl|ja|pt|sv|no|da|fi|zh|ko|ca|pl|ru)(?:-[a-z]{2,4})?"
    private val TAG = Regex("^(?:(?:$REGION)(?:\\s*,\\s*(?:$REGION))*|$LANGUAGE(?:\\s*[,+]\\s*$LANGUAGE)*|m\\d{1,2}|rev\\s*[0-9a-z.]+|v(?:ersion)?\\s*\\d[0-9a-z.]*)$")
    private val ROUND = Regex("\\(([^()]*)\\)")
    private val DUMP = Regex("\\[(?:!|[aboft]\\d*)]", RegexOption.IGNORE_CASE)
    private val ARTICLE = Regex("^(.*?), (the|a|an)\\b(.*)$")

    /** The title alone: no region, language, version or dump tag, no punctuation. A tag that says anything else (a hack, a translation) stays. */
    fun title(name: String): String {
        val bare = DUMP.replace(ROUND.replace(low(Normalizer.normalize(name, Normalizer.Form.NFC))) { m -> if (TAG.matches(m.groupValues[1].trim())) " " else m.value }, " ").trim()
        val straight = ARTICLE.replace(bare) { m -> "${m.groupValues[2]} ${m.groupValues[1]}${m.groupValues[3]}" }
        return straight.filter { it.isLetterOrDigit() }
    }

    /** The pictures of one look, ready to be asked for games. */
    class Pictures(all: List<OwnPicture>) {
        private val byName = all.groupBy { plain(it.stem) }
        private val byTitle = all.groupBy { title(it.stem) }

        /**
         * The picture of the game with [files], whose full name in the N64 list is [listed]: by a file's name, then by
         * [listed], then by title when only one picture has it.
         */
        fun of(files: List<RomName>, listed: String?): OwnPicture? {
            files.flatMap { f -> byName[plain(f.name)].orEmpty().map { it to alike(it.dirs, f.dirs) } }.takeIf { it.isNotEmpty() }?.let { return best(it) }
            listed?.let { byName[plain(it)] }?.let { hits -> return best(hits.map { it to (files.maxOfOrNull { f -> alike(it.dirs, f.dirs) } ?: 0) }) }
            for (t in (files.map { title(it.name) } + listOfNotNull(listed?.let(::title))).distinct()) {
                val hits = byTitle[t].orEmpty()
                // The same picture as .png and .jpg is one.
                if (t.isNotEmpty() && hits.distinctBy { it.dirs to plain(it.stem) }.size == 1) return best(hits.map { it to 0 })
            }
            return null
        }

        /** How many folders [picture] and [rom] have in common, from the file up. */
        private fun alike(picture: List<String>, rom: List<String>): Int {
            var n = 0
            while (n < picture.size && n < rom.size && picture[picture.size - 1 - n].equals(rom[rom.size - 1 - n], ignoreCase = true)) n++
            return n
        }

        private fun best(hits: List<Pair<OwnPicture, Int>>) = hits.minWith(compareByDescending<Pair<OwnPicture, Int>> { it.second }
            .thenBy { it.first.path.size }.thenBy { rank(it.first.name) }.thenBy { it.first.path.joinToString("/") }).first
    }
}
