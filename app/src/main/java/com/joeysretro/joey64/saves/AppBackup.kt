package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.theme.ConsoleColour
import com.joeysretro.joey64.R
import androidx.annotation.StringRes
import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.settings.GameBoyFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.launcher.theme.PopupTheme
import com.joeysretro.joey64.launcher.theme.ThemeChoice
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a backup holds, or what a restore brings back (Saves mockup 2026-11-07, screens 7 and 8). */
enum class BackupPart { Saves, Screenshots, Settings }

/** Back up Joey64's popup: Everything, Saves only, Settings only. */
enum class BackupChoice(@StringRes val label: Int, @StringRes val detail: Int, val parts: Set<BackupPart>) {
    Everything(R.string.saves_choice_backup_everything, R.string.saves_choice_backup_everything_detail, BackupPart.entries.toSet()),
    SavesOnly(R.string.saves_choice_backup_saves_only, R.string.saves_choice_backup_saves_only_detail, setOf(BackupPart.Saves)),
    SettingsOnly(R.string.saves_choice_backup_settings_only, R.string.saves_choice_backup_settings_only_detail, setOf(BackupPart.Settings)),
}

/** A backup's `joey64-backup.json`: when it was made and what's in it. */
data class BackupInfo(val madeAt: Long, val parts: Set<BackupPart>, val saves: Int, val states: Int, val screenshots: Int,
                      /** The device model it was made on ([AppBackup.deviceModel]; settings audit 2026-12-10, C4), null in older ones. */
                      val model: String? = null) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 1); put("made_at", madeAt); put("parts", JSONArray(parts.map { it.name }))
        put("saves", saves); put("states", states); put("screenshots", screenshots)
        model?.let { put("model", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = BackupInfo(
            madeAt = o.optLong("made_at"),
            parts = o.optJSONArray("parts")?.let { a -> (0 until a.length()).mapNotNull { i -> BackupPart.entries.firstOrNull { it.name == a.optString(i) } }.toSet() } ?: emptySet(),
            saves = o.optInt("saves"), states = o.optInt("states"), screenshots = o.optInt("screenshots"),
            model = o.optString("model").takeIf { it.isNotEmpty() },
        )
    }
}

/**
 * Settings › Saves › Back up Joey64 and Restore a backup: one .zip in a folder the user picks.
 *  - Saves: `saves/` (save RAM), `states/` (with their pictures) and `backups/`, from the data folder.
 *  - Screenshots: `screenshots/` (Everything only).
 *  - Settings: Video, Audio, Controls (with hotkeys), On screen and Saves settings, the cheats turned
 *    on, RetroAchievements' settings, Appearance, and the library's lists (favourites, collections,
 *    play time) by MD5.
 * ROMs, box art, downloaded cheat lists and the RetroAchievements sign-in never go in. Restoring
 * replaces files with the same name and leaves the rest. Blocking: call it off the main thread.
 */
object AppBackup {
    // Only app-private files. Never unlink the destination to retry a failed replacement.
    // The caller owns the input, which may be positioned inside a multi-entry archive.
    internal fun restoreSetting(target: File, input: InputStream) {
        val parent = requireNotNull(target.parentFile)
        parent.mkdirs()
        val part = File.createTempFile("restore-", ".part", parent)
        try {
            part.outputStream().use { input.copyTo(it) }
            java.nio.file.Files.move(part.toPath(), target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }

    private const val TAG = "Joey64Backup"
    const val MANIFEST = "joey64-backup.json"
    /** The 64DD BIOS goes with the saves: a restored disk save needs it to start. */
    private val SAVE_KINDS = listOf(DataKind.Saves, DataKind.States, DataKind.Backups, DataKind.Bios)
    /** Settings folders in Joey64's own storage. */
    private val SETTINGS_DIRS = listOf("video", "emulation", "audio", "controls", "onscreen", SavesStore.DIR,
        com.joeysretro.joey64.achievements.UnlockSound.DIR)
    /**
     * Folders under [SETTINGS_DIRS] that aren't settings: texture packs' working files (the pack folders' grants, which
     * only this device has; the index; `run/`, links to the open .hts; PNG packs converted to a .hts, hundreds of MB; the
     * packs' pictures). In the Settings part the 0.2.3 settings mirror zipped a 446 MB pack through `run/` in memory
     * and the launcher ran out of it (reports 63-64, Duo).
     */
    private val NOT_SETTINGS = listOf("video/texpacks", CONTROLS_OLD, "controls/" + com.joeysretro.joey64.controls.ControlsStore.BY_NAME_DONE)

    /** Whether `files/<path>` ([path] relative to files/, '/' separated) goes in and comes out of the Settings part. */
    fun settingsFile(path: String): Boolean {
        val seg = path.split('/')
        if (seg.size < 2 || seg[0] !in SETTINGS_DIRS || path.endsWith(".part")) return false
        return NOT_SETTINGS.none { path == it || path.startsWith("$it/") }
    }

    /** SharedPreferences that are settings (not the RetroAchievements account: that's SignInStore's). */
    private val PREFS = listOf("ra_settings", "states")
    private val NAME_OK = Regex("""[^/\\]+""")

    /** This device's model, as backups record it: "AYN Odin2 Portal". */
    fun deviceModel(): String = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

    /** Controls files that belong to the device's built-in pad when carried to another model (C4, [ControlsCarry]). */
    private const val CONTROLS_ALL = "controls/all.json"
    private const val CONTROLS_SEEN = "controls/seen.txt"
    private const val CONTROLS_TOGGLE = "controls/toggleface.done"
    private const val CONTROLS_GAMES = "controls/games/"
    /** This device's controls from before each controller had its own: a copy kept here only. */
    private const val CONTROLS_OLD = "controls/" + com.joeysretro.joey64.controls.ControlsStore.OLD_DIR
    private const val CONTROLS_PADS = "controls/pads.json"
    private const val CONTROLS_HOTKEYS = "controls/hotkeys.json"

    /** "Joey64 backup 2026-11-07 1530.zip". */
    fun fileName(now: Long = System.currentTimeMillis()) =
        "Joey64 backup " + java.text.SimpleDateFormat("yyyy-MM-dd HHmm", java.util.Locale.US).format(java.util.Date(now)) + ".zip"

    /**
     * An empty file, which is no save: left out of a backup, where [appendFile] would stop it. Only when the listing, the
     * file's own [length] and a read all say so: a provider can list 0 for a size it doesn't know, or end a read early,
     * and such a save still stops the backup instead of missing from it.
     */
    internal fun knownEmpty(listed: Long, length: () -> Long?, open: () -> InputStream?): Boolean = listed == 0L &&
        try { length() == 0L && open()?.use { it.read() == -1 } == true } catch (_: Exception) { false }

    private fun knownEmpty(data: FileSpace, path: List<String>, listed: Long): Boolean =
        knownEmpty(listed, { data.openFd(path, "r")?.use { it.statSize } }, { data.openRead(path) })
            .also { if (it) JLog.w(TAG, "${path.joinToString("/")}: empty, left out of the backup") }

    /** [whole]: asked about what was read (a save whose storage gives no size: [SaveCheck.judge]). */
    internal fun appendFile(zip: ZipOutputStream, file: ZipEntry, input: InputStream?, expected: Long,
                            whole: (SaveCheck.Sum) -> Boolean = { true }) {
        if (input == null) throw IOException("Missing backup source")
        input.use {
            zip.putNextEntry(file)
            val crc = java.util.zip.CRC32()
            val copied = java.util.zip.CheckedInputStream(it, crc).copyTo(zip)
            // A provider may report zero when it cannot supply a length.
            if ((expected > 0 && copied != expected) ||
                (copied == 0L && ManualArchive.requiresContent(file.name)) ||
                !whole(SaveCheck.Sum(copied, crc.value)))
                throw IOException("Incomplete backup source")
            zip.closeEntry()
        }
    }

    /** The Transfer Pak's Game Boy copies in [data]'s saves/transferpak/ (GameBoyFiles.COPY_DIR), as paths. */
    internal fun gbCopies(data: FileSpace) = gbEntries(data).map { it.first }

    private fun gbEntries(data: FileSpace): List<Pair<List<String>, Long>> {
        val dir = listOf(DataKind.Saves.dir, com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR)
        return data.list(dir).filter { !it.isDir && (it.name.endsWith(".srm") || it.name == com.joeysretro.joey64.controls.GameBoyFiles.PORTS) }.map { (dir + it.name) to it.size }
    }

    /** The save states' names and pins, beside the states in a folder of their own. */
    private fun labels(data: FileSpace): List<Pair<List<String>, Long>> = com.joeysretro.joey64.states.StateLabels.DIR.let { dir ->
        data.list(dir).filter { !it.isDir && it.name.endsWith(".json") }.map { (dir + it.name) to it.size }
    }

    /** The in-game saves' pictures, in a folder of their own in saves/ ([SavePictures]). */
    internal fun savePictures(data: FileSpace): List<Pair<List<String>, Long>> =
        data.list(SavePictures.DIR).filter { !it.isDir && it.size > 0 && it.name.endsWith(".jpg") }.map { (SavePictures.DIR + it.name) to it.size }

    /** A backup entry that is an in-game save's picture. */
    internal fun isSavePicture(seg: List<String>) = seg.size == 4 && seg[0] == "data" && seg.subList(1, 3) == SavePictures.DIR && seg[3].endsWith(".jpg")

    /** A backup entry that is a save state's name and pin. */
    internal fun isLabel(seg: List<String>) = seg.size == 4 && seg[0] == "data" && seg.subList(1, 3) == com.joeysretro.joey64.states.StateLabels.DIR && seg[3].endsWith(".json")

    /** A backup entry's path segments ("data", "saves", "transferpak", "<game>.srm") that is a Game Boy copy. */
    internal fun isGbCopy(seg: List<String>) = seg.size == 4 && seg[0] == "data" && seg[1] == DataKind.Saves.dir &&
        seg[2] == com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR && (seg[3].endsWith(".srm") || seg[3] == com.joeysretro.joey64.controls.GameBoyFiles.PORTS)

    /**
     * Writes the backup to [out]; [onFile] counts files done. The number of files written. Every
     * entry carries [madeAt] as its time ([SettingsMirror] fixes it, so the same settings give the
     * same bytes); [withCheats] false leaves the cheats turned on out of the Settings part.
     */
    suspend fun write(context: Context, data: FileSpace, parts: Set<BackupPart>, out: OutputStream,
                      withCheats: Boolean = true, madeAt: Long = System.currentTimeMillis(), onFile: (Int) -> Unit = {}): Int {
        var n = 0
        fun kindFiles(k: DataKind) = data.list(listOf(k.dir)).filter {
            !it.isDir && it.name != DataKind.NO_MEDIA && !it.name.endsWith(".part") &&
                !it.name.endsWith(FileCopy.PART_SUFFIX) && !it.name.endsWith(FileCopy.OLD_SUFFIX)
        }
        val saveFiles = if (BackupPart.Saves in parts) SAVE_KINDS.associateWith { k ->
            kindFiles(k).filterNot { (k == DataKind.Saves || k == DataKind.Backups) && knownEmpty(data, listOf(k.dir, it.name), it.size) }
        } else emptyMap()
        val shots = if (BackupPart.Screenshots in parts) kindFiles(DataKind.Screenshots) else emptyList()
        val info = BackupInfo(madeAt, parts,
            saves = saveFiles[DataKind.Saves]?.count { it.name.endsWith(".srm") } ?: 0,
            states = saveFiles[DataKind.States]?.count { !it.name.endsWith(".png") && !it.name.endsWith(".old") } ?: 0,
            screenshots = shots.size, model = deviceModel())
        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(1)
            fun entry(name: String) = ZipEntry(name).apply { time = madeAt }
            fun put(name: String, bytes: ByteArray) { zip.putNextEntry(entry(name)); zip.write(bytes); zip.closeEntry(); onFile(++n) }
            fun putStream(name: String, size: Long, input: InputStream?, whole: (SaveCheck.Sum) -> Boolean = { true }) {
                appendFile(zip, entry(name), input, size, whole)
                onFile(++n)
            }
            fun putData(path: List<String>, size: Long) =
                putStream("data/" + path.joinToString("/"), size, data.openRead(path)) { SaveCheck.judge(data, path, it) != SaveCheck.Answer.Unknown }
            put(MANIFEST, info.toJson().toString(1).toByteArray())
            for ((k, files) in saveFiles) for (f in files) putData(listOf(k.dir, f.name), f.size)
            // The Transfer Pak's Game Boy copies, in their own folder in saves/ (GameBoyFiles.COPY_DIR).
            if (BackupPart.Saves in parts) for ((path, size) in labels(data) + savePictures(data)) putData(path, size)
            if (BackupPart.Saves in parts) for ((path, size) in gbEntries(data)) if (!knownEmpty(data, path, size)) putData(path, size)
            for (f in shots) putStream("data/${DataKind.Screenshots.dir}/${f.name}", f.size, data.openRead(listOf(DataKind.Screenshots.dir, f.name)))
            if (BackupPart.Settings in parts) {
                val used = com.joeysretro.joey64.video.PickedCopies.used(File(context.filesDir, "video"))
                for (dir in SETTINGS_DIRS) {
                    val root = File(context.filesDir, dir)
                    // A link is never followed: what it points at isn't a setting (texture packs' run/ links).
                    root.walkTopDown()
                        .onEnter { d -> settingsFile("$dir/" + d.relativeTo(root).invariantSeparatorsPath) || d == root }
                        .filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) &&
                            settingsFile("$dir/" + it.relativeTo(root).invariantSeparatorsPath) }
                        .filter { com.joeysretro.joey64.video.PickedCopies.keeps("$dir/" + it.relativeTo(root).invariantSeparatorsPath, used) }
                        .forEach { f ->
                            val rel = "$dir/" + f.relativeTo(root).invariantSeparatorsPath
                            // seen.txt whole: restored to the same model, a built-in pad set to None stays seen (left out, its first
                            // press after a restore could give it a free player); on another model it's joined with that device's
                            // (carryControls), where this device's built-in pads never take a player anyway.
                            putStream("files/$rel", f.length(), f.inputStream())
                        }
                }
                if (withCheats) for (f in kindFiles(DataKind.Cheats)) putStream("data/${DataKind.Cheats.dir}/${f.name}", f.size, data.openRead(listOf(DataKind.Cheats.dir, f.name)))
                for (p in PREFS) put("prefs/$p.json", prefsToJson(context.getSharedPreferences(p, Context.MODE_PRIVATE).all).toString(1).toByteArray())
                val s = SettingsStore(context).settings.first()
                put("launcher.json", JSONObject().apply {
                    GameBoyFolders.write(this, s.gbFolders)
                    put("console_colour", s.consoleColour.name)
                    put("theme", s.theme.name); put("popup_theme", s.popupTheme.name); put("keyboard", s.keyboard.name); put("big_downloads", s.bigDownloads.name)
                    put("download_box_art", if (s.artFolder != null) s.artBefore else s.downloadBoxArt); put("download_cheats", s.downloadCheats)
                    put("box_art_low", s.boxArtLow)
                    put("library_sort", s.sortBy.name); put("library_favourites_first", s.favouritesFirst)
                    put("library_regions", org.json.JSONArray(s.regions.map { it.name })); put("library_one_version", s.oneVersion)
                    put("library_betas", s.betas.name)
                    put("library_cover_size", s.coverSize.name); put("library_names", s.names.name)
                    put("library_name_style", s.nameStyle.name); put("library_tidy_names", s.tidyNames); put("library_look_for", s.lookFor.name)
                    putCarried(this, Carried(com.joeysretro.joey64.launcher.text.AppLanguage.chosen(context),
                        context.getSharedPreferences(NETPLAY_PREFS, Context.MODE_PRIVATE).getString(NETPLAY_NAME, null) ?: ""))
                }.toString(1).toByteArray())
                put("library.json", LibraryDb.get(context).exportLists().toString().toByteArray())
            }
        }
        if (withCheats) JLog.i(TAG, "backup written: $n files, parts $parts")
        return n
    }

    /**
     * Check both the directory and every local entry before mirrored deletions are allowed.
     * ZipInputStream alone reports normal EOF when a transfer stops between complete entries.
     */
    internal fun readsWhole(file: File): Boolean = try {
        java.util.zip.ZipFile(file).use { directory ->
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                val seen = HashSet<String>()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!seen.add(entry.name)) return false
                    val expected = directory.getEntry(entry.name) ?: return false
                    while (zip.read(buf) >= 0) {}
                    if (entry.crc != expected.crc || entry.size != expected.size) return false
                }
                MANIFEST in seen && seen.size == directory.size()
            }
        }
    } catch (e: Exception) { false }

    /** The backup's manifest (the first entry), or null when [input] isn't a Joey64 backup. */
    fun info(input: InputStream): BackupInfo? = try {
        ZipInputStream(input.buffered()).use { zip ->
            if (zip.nextEntry?.name != MANIFEST) null
            else BackupInfo.fromJson(JSONObject(com.joeysretro.joey64.Capped.text(zip, 64L * 1024, MANIFEST)))
        }
    } catch (e: Exception) { JLog.e(TAG, "not a backup: $e"); null }

    /**
     * One of a backup's data files, through a checked temporary file: a damaged backup or a restore cut off keeps the old one
     * whole. False for a save of a length no such save has ([SaveCheck.possible]), or when the save here can't be told: it isn't
     * written, and the one here stays.
     */
    internal fun restoreData(zip: InputStream, data: FileSpace, path: List<String>): Boolean {
        var n = 0L
        val counted = object : java.io.FilterInputStream(zip) {
            override fun read(): Int = super.read().also { if (it >= 0) n++ }
            override fun read(buf: ByteArray, off: Int, len: Int): Int = super.read(buf, off, len).also { if (it > 0) n += it }
        }
        var refused = false
        if (FileCopy.writeChecked(counted, data, path, known = true) {
                refused = SaveCheck.isSave(path) && (!SaveCheck.possible(path, n) ||
                    data.exists(path) && SaveCheck.look(data, path) == SaveCheck.Answer.Unknown)
                !refused
            }) return true
        if (!refused) throw IOException("can't restore ${path.joinToString("/")}")
        JLog.w(TAG, "${path.joinToString("/")}: left out ($n bytes in the backup): not a whole save, or the one here can't be read")
        return false
    }

    /**
     * The save states of a backup and their labels, in whatever order they come. A label is brought back only with its own
     * state, and a state brought back without one loses the label of the state it replaced.
     */
    internal class StateRestore(private val data: FileSpace) {
        private val back = HashSet<String>()
        private val labels = HashMap<String, ByteArray>()

        /** The state [fileName]. False when it was left out. */
        fun state(zip: InputStream, fileName: String): Boolean {
            val path = listOf(DataKind.States.dir, fileName)
            val slot = com.joeysretro.joey64.states.StateLabels.slotIn(fileName) != null
            // The same state again keeps the label it has here.
            val sum = java.util.zip.CRC32()
            val there = if (slot) data.entry(path) else null
            val before = if (slot) here(path, there?.size ?: 0L) else null
            // Whose label it is can't be told then: the one here stays.
            if (slot && before == null && (there != null || data.exists(path))) { JLog.w(TAG, "a save state here can't be read: it stays"); return false }
            if (!restoreData(java.util.zip.CheckedInputStream(zip, sum), data, path)) return false
            if (!slot) return true
            if (before == null || before != sum.value) com.joeysretro.joey64.states.StateLabels.replaced(data, fileName)
            back += fileName
            labels.remove(fileName)?.let { put(fileName, it) }
            return true
        }

        private fun here(path: List<String>, size: Long): Long? = try {
            data.openRead(path)?.use { i ->
                val sum = java.util.zip.CRC32(); val buf = ByteArray(1 shl 16); var all = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; sum.update(buf, 0, n); all += n }
                sum.value.takeIf { size <= 0 || all == size }
            }
        } catch (_: Exception) { null }

        fun label(zip: InputStream, fileName: String) {
            val bytes = ByteArray(MOST_LABEL + 1).let { buf -> buf.copyOf(with(FileCopy) { zip.readNBytesCompat(buf) }) }
            if (bytes.size > MOST_LABEL) return
            val state = com.joeysretro.joey64.states.StateLabels.stateOf(fileName)
            if (state in back) put(state, bytes) else labels[state] = bytes
        }

        /** Not worth ending the restore for: the state is back. */
        private fun put(state: String, bytes: ByteArray) {
            val (save, slot) = com.joeysretro.joey64.states.StateLabels.slotIn(state) ?: return
            val ok = try { FileCopy.writeChecked(bytes.inputStream(), data, com.joeysretro.joey64.states.StateLabels.path(save, slot), known = true) } catch (_: Exception) { false }
            if (!ok) JLog.w(TAG, "a save state's name wasn't brought back")
        }
        private companion object { const val MOST_LABEL = 64 shl 10 }
    }

    /** Brings back [parts] of the backup in [input]. The number of files written. */
    suspend fun restore(context: Context, data: FileSpace, parts: Set<BackupPart>, input: InputStream, onFile: (Int) -> Unit = {},
                        here: String = deviceModel()): Int {
        // The copy's controls may be from before passed-on controllers went by their names: also when it stops halfway.
        fun lookAgain() { if (BackupPart.Settings in parts) com.joeysretro.joey64.controls.ControlsStore.restored(File(context.filesDir, "controls")) }
        lookAgain()
        try { return restoreParts(context, data, parts, input, onFile, here) } finally {
            lookAgain()
            if (BackupPart.Settings in parts) com.joeysretro.joey64.video.HdrUpgrade.restored(File(context.filesDir, "video"))
        }
    }

    private suspend fun restoreParts(context: Context, data: FileSpace, parts: Set<BackupPart>, input: InputStream, onFile: (Int) -> Unit, here: String): Int {
        var n = 0
        // Another model (C4): the controls that follow the built-in pad are merged after the loop, not written over.
        var otherModel = false
        val heldControls = HashMap<String, ByteArray>()
        // A copy from before each controller had its own hotkeys: its hotkeys were every controller's.
        var hotkeysIn = false
        var padsIn = false
        var launcher: JSONObject? = null
        var library: JSONObject? = null
        val states = StateRestore(data)
        ZipInputStream(input.buffered()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val name = e.name
                val seg = name.split('/')
                if (!e.isDirectory && seg.all { NAME_OK.matches(it) && it != ".." && it != "." }) {
                    if (name == "files/$CONTROLS_HOTKEYS") hotkeysIn = true
                    if (name == "files/$CONTROLS_PADS") padsIn = true
                    when {
                        name == MANIFEST -> {
                            val from = BackupInfo.fromJson(JSONObject(zip.readBytes().decodeToString())).model
                            otherModel = com.joeysretro.joey64.controls.ControlsCarry.otherModel(from, here)
                            if (otherModel) JLog.i(TAG, "made on another model: this device's built-in controls stay")
                        }
                        otherModel && BackupPart.Settings in parts && seg.size >= 3 && seg[0] == "files" &&
                            seg.drop(1).joinToString("/").let { it == CONTROLS_ALL || it == CONTROLS_SEEN || it == CONTROLS_TOGGLE || it == CONTROLS_PADS ||
                                (it.startsWith(CONTROLS_GAMES) && seg.size == 4) } -> {
                            heldControls[seg.drop(1).joinToString("/")] = zip.readBytes()
                        }
                        isLabel(seg) -> if (BackupPart.Saves in parts) states.label(zip, seg[3])
                        isSavePicture(seg) -> if (BackupPart.Saves in parts && restoreData(zip, data, seg.drop(1))) onFile(++n)
                        // The Transfer Pak's Game Boy copies (data/saves/transferpak/<game>.srm).
                        isGbCopy(seg) -> {
                            if (BackupPart.Saves in parts && seg[3] == com.joeysretro.joey64.controls.GameBoyFiles.PORTS) {
                                // The copy names: merged so the backup's win over newer lines here (GameBoyFiles.restorePorts).
                                if (!com.joeysretro.joey64.controls.GameBoyFiles.restorePorts(File(context.filesDir, "saves"), data, zip.readBytes().decodeToString()))
                                    throw IOException("can't restore $name")
                                onFile(++n)
                            } else if (BackupPart.Saves in parts) {
                                if (restoreData(zip, data, seg.drop(1))) {
                                    // Its note goes: the next start keeps the restored copy as that start's pick's (GameBoyFiles.saveCopy).
                                    if (seg[3].endsWith(".srm")) File(context.filesDir, "transferpak/gb/${seg[3].removeSuffix(".srm")}.source").delete()
                                    onFile(++n)
                                }
                            }
                        }
                        seg.size == 3 && seg[0] == "data" -> {
                            val kind = DataKind.entries.firstOrNull { it.dir == seg[1] }
                            val part = when (kind) {
                                DataKind.Saves, DataKind.States, DataKind.Backups, DataKind.Bios -> BackupPart.Saves
                                DataKind.Screenshots -> BackupPart.Screenshots
                                DataKind.Cheats -> BackupPart.Settings
                                else -> null
                            }
                            if (kind != null && part in parts &&
                                (if (kind == DataKind.States) states.state(zip, seg[2]) else restoreData(zip, data, listOf(kind.dir, seg[2])))) onFile(++n)
                        }
                        BackupPart.Settings !in parts -> {}
                        seg.size >= 3 && seg[0] == "files" && settingsFile(seg.drop(1).joinToString("/")) -> {
                            val f = seg.drop(1).fold(context.filesDir) { d, s -> File(d, s) }
                            restoreSetting(f, zip)
                            onFile(++n)
                        }
                        seg.size == 2 && seg[0] == "prefs" && seg[1].removeSuffix(".json") in PREFS -> {
                            jsonToPrefs(JSONObject(zip.readBytes().decodeToString()), context.getSharedPreferences(seg[1].removeSuffix(".json"), Context.MODE_PRIVATE))
                            onFile(++n)
                        }
                        name == "launcher.json" -> { launcher = JSONObject(zip.readBytes().decodeToString()); onFile(++n) }
                        name == "library.json" -> { library = JSONObject(zip.readBytes().decodeToString()); onFile(++n) }
                    }
                }
                e = zip.nextEntry
            }
        }
        if (heldControls.isNotEmpty()) n += carryControls(context.filesDir, heldControls)
        // Before the files are read below.
        if (BackupPart.Settings in parts) com.joeysretro.joey64.controls.ControlsStore.restored(File(context.filesDir, "controls"))
        if (BackupPart.Settings in parts && hotkeysIn && !padsIn) com.joeysretro.joey64.controls.ControlsStore(context).hotkeysToAll()
        if (BackupPart.Settings in parts) {
            com.joeysretro.joey64.achievements.RaSettings.reload(context)
            launcher?.let { l ->
                val store = SettingsStore(context)
                ThemeChoice.entries.firstOrNull { it.name == l.optString("theme") }?.let { store.setTheme(it) }
                store.restoreGbFolders(GameBoyFolders.read(l))
                ConsoleColour.entries.firstOrNull { it.name == l.optString("console_colour") }?.let { store.setConsoleColour(it) }
                PopupTheme.entries.firstOrNull { it.name == l.optString("popup_theme") }?.let { store.setPopupTheme(it) }
                com.joeysretro.joey64.launcher.BigDownloadsChoice.entries.firstOrNull { it.name == l.optString("big_downloads") }?.let { store.setBigDownloads(it) }
                com.joeysretro.joey64.launcher.components.KeyboardChoice.entries.firstOrNull { it.name == l.optString("keyboard") }?.let { store.setKeyboard(it) }
                if (l.has("download_box_art")) store.restoreDownloadBoxArt(l.optBoolean("download_box_art"))
                if (l.has("download_cheats")) store.setDownloadCheats(l.optBoolean("download_cheats"))
                if (l.has("box_art_low")) store.setBoxArtLow(l.optBoolean("box_art_low"))
                com.joeysretro.joey64.launcher.library.SortBy.entries.firstOrNull { it.name == l.optString("library_sort") }?.let { store.setSortBy(it) }
                if (l.has("library_favourites_first")) store.setFavouritesFirst(l.optBoolean("library_favourites_first"))
                l.optJSONArray("library_regions")?.let { a ->
                    store.setRegions((0 until a.length()).mapNotNull { i -> com.joeysretro.joey64.launcher.library.RegionGroup.entries.firstOrNull { it.name == a.optString(i) } }.toSet())
                }
                if (l.has("library_one_version")) store.setOneVersion(l.optBoolean("library_one_version"))
                com.joeysretro.joey64.launcher.library.BetaMode.entries.firstOrNull { it.name == l.optString("library_betas") }?.let { store.setBetas(it) }
                com.joeysretro.joey64.launcher.library.CoverSize.entries.firstOrNull { it.name == l.optString("library_cover_size") }?.let { store.setCoverSize(it) }
                com.joeysretro.joey64.launcher.library.NamesMode.entries.firstOrNull { it.name == l.optString("library_names") }?.let { store.setNames(it) }
                com.joeysretro.joey64.launcher.library.NameStyle.entries.firstOrNull { it.name == l.optString("library_name_style") }?.let { store.setNameStyle(it) }
                if (l.has("library_tidy_names")) store.setTidyNames(l.optBoolean("library_tidy_names"))
                com.joeysretro.joey64.launcher.library.LookFor.entries.firstOrNull { it.name == l.optString("library_look_for") }?.let { store.setLookFor(it) }
                // Language and Netplay › Your name (L1b); an older copy without them leaves this device's as they are.
                val c = carried(l)
                c.netName?.let { n ->
                    val editor = context.getSharedPreferences(NETPLAY_PREFS, Context.MODE_PRIVATE).edit()
                    if (n.isBlank()) editor.remove(NETPLAY_NAME) else editor.putString(NETPLAY_NAME, n.take(16))
                    if (!editor.commit()) throw IOException("Cannot restore netplay name")
                }
                c.language?.let { com.joeysretro.joey64.launcher.text.AppLanguage.restore(context, it) }
            }
            library?.let { LibraryDb.get(context).importLists(it) }
        }
        JLog.i(TAG, "backup restored: $n files, parts $parts")
        return n
    }

    /**
     * Controls from another model (C4): all.json and each game's own merged slot by slot ([com.joeysretro.joey64.controls.ControlsCarry]),
     * seen.txt and pads.json joined, toggleface.done left as this device has it. The number of files written.
     */
    internal fun carryControls(files: File, held0: Map<String, ByteArray>): Int {
        val carry = com.joeysretro.joey64.controls.ControlsCarry
        // Both sides' passed-on controllers by their names first, each side's files together.
        com.joeysretro.joey64.controls.ControlsStore(File(files, "controls")).goByName()
        val held = held0.toMutableMap()
        held0.entries.filter { it.key.endsWith(".json") }.mapNotNull { (k, b) -> runCatching { k to JSONObject(b.decodeToString()) }.getOrNull() }
            .let { of -> for (i in carry.byName(of.map { it.second })) held[of[i].first] = of[i].second.toString().toByteArray() }
        fun local(rel: String) = File(files, rel).takeIf { it.isFile }
        fun json(b: ByteArray?) = b?.let { runCatching { JSONObject(it.decodeToString()) }.getOrNull() }
        fun put(rel: String, bytes: ByteArray) {
            restoreSetting(File(files, rel), bytes.inputStream())
        }
        var n = 0
        val localAll = json(local(CONTROLS_ALL)?.readBytes())
        val inAll = json(held[CONTROLS_ALL])
        // An unsaved global setup still assigns the built-in pad to Player 1.
        // Respect that default on either side even when only per-game files travel.
        val kept = carry.keptSlots(localAll, inAll ?: com.joeysretro.joey64.controls.ControlsSet.defaults().toJson())
        val mergedAll = inAll?.let { carry.mergeAll(localAll, it, kept) } ?: localAll ?: com.joeysretro.joey64.controls.ControlsSet.defaults().toJson()
        if (inAll != null) { put(CONTROLS_ALL, mergedAll.toString().toByteArray()); n++ }
        for ((rel, bytes) in held) {
            if (!rel.startsWith(CONTROLS_GAMES)) continue
            val inGame = json(bytes) ?: continue
            put(rel, carry.mergeGame(json(local(rel)?.readBytes()), inGame, mergedAll, kept).toString().toByteArray()); n++
        }
        held[CONTROLS_SEEN]?.let { b ->
            val merged = carry.mergeSeen(local(CONTROLS_SEEN)?.readLines().orEmpty(), b.decodeToString().lines())
            put(CONTROLS_SEEN, merged.joinToString("") { it + "\n" }.toByteArray()); n++
        }
        json(held[CONTROLS_PADS])?.let { put(CONTROLS_PADS, carry.mergePads(json(local(CONTROLS_PADS)?.readBytes()), it).toString().toByteArray()); n++ }
        JLog.i(TAG, "controls from another model: slots ${kept.map { it + 1 }} kept this device's built-in setup")
        return n
    }

    /**
     * Settings that travel in launcher.json besides SettingsStore's (settings audit 2026-12-10, L1b): Language ("" = Match
     * system) and Netplay › Your name ("" = none, the default name). Send reports and Ask for save states stay per device.
     * Null: the copy doesn't have it (made before), so this device's stays.
     */
    data class Carried(val language: String?, val netName: String?)
    private const val NETPLAY_PREFS = "netplay"
    private const val NETPLAY_NAME = "name"
    internal fun putCarried(o: JSONObject, c: Carried) {
        c.language?.let { o.put("language", it) }
        c.netName?.let { o.put("netplay_name", it) }
    }
    internal fun carried(o: JSONObject) = Carried(
        language = if (o.has("language")) o.optString("language") else null,
        netName = if (o.has("netplay_name")) o.optString("netplay_name") else null,
    )

    internal fun prefsToJson(all: Map<String, *>): JSONObject = JSONObject().apply {
        for ((k, v) in all) {
            val t = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; is Set<*> -> "ss"; else -> null } ?: continue
            put(k, JSONObject().put("t", t).put("v", if (v is Set<*>) JSONArray(v.map { it.toString() }) else v))
        }
    }

    internal fun jsonToPrefs(o: JSONObject, prefs: android.content.SharedPreferences) {
        // clear() is staged. Never commit a partially understood preferences file.
        fun invalid(): Nothing = throw IOException("Invalid backup preference")
        val ed = prefs.edit().clear()
        for (k in o.keys()) {
            val e = o.optJSONObject(k) ?: invalid()
            val v = e.opt("v")
            when (e.optString("t")) {
                "b" -> ed.putBoolean(k, v as? Boolean ?: invalid())
                "i" -> ed.putInt(k, (v as? Number)?.toString()?.toIntOrNull() ?: invalid())
                "l" -> ed.putLong(k, (v as? Number)?.toString()?.toLongOrNull() ?: invalid())
                "f" -> ed.putFloat(k, (v as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: invalid())
                "s" -> ed.putString(k, v as? String ?: invalid())
                "ss" -> {
                    val a = v as? JSONArray ?: invalid()
                    ed.putStringSet(k, (0 until a.length()).map { a.opt(it) as? String ?: invalid() }.toSet())
                }
                else -> invalid()
            }
        }
        if (!ed.commit()) throw IOException("Cannot restore preferences")
    }
}
