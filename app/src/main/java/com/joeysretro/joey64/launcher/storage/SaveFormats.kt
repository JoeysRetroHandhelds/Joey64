package com.joeysretro.joey64.launcher.storage

import android.content.Context
import android.net.Uri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings › Saves › Save format and Save a copy as. The format belongs to the picked data folder: noted here by its tree, and
 * in the folder itself ([SaveFormatSpace.MARKER]), so another device or a reinstall that picks the folder reads it the same way.
 * A folder that was never changed has neither and works as it always did. App storage is always RetroArch's format.
 */
internal object SaveFormats {
    private const val TAG = "Joey64SaveFormat"
    private const val PREFS = "data_folder"
    private const val FORMAT = "format|"
    private const val KEPT = "format_kept|"
    /** A change to the folder's format under way; still there after it: the change was cut off. */
    private const val CHANGING = "format_changing|"

    data class Setup(val format: SaveFormat, val owners: Map<String, String> = emptyMap()) {
        fun toJson(): String = JSONObject().put("format", format.name.lowercase()).put("owners", JSONObject(owners)).toString(1)
        companion object {
            /** Null for anything else than a format this version knows. */
            fun of(text: String?): Setup? = try {
                val o = JSONObject(text ?: "")
                val format = SaveFormat.entries.first { it.name.equals(o.getString("format"), true) }
                val owners = o.optJSONObject("owners")
                Setup(format, owners?.keys()?.asSequence()?.associateWith { owners.getString(it) }.orEmpty())
            } catch (_: Exception) { null }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun setup(context: Context, tree: String): Setup? = prefs(context).getString(FORMAT + tree, null)?.let(Setup::of)
    private fun raw(context: Context, tree: String): FileSpace = TreeSpace(context.contentResolver, Uri.parse(tree))
    private val marker = listOf(DataKind.Saves.dir, SaveFormatSpace.MARKER)

    /** The format the data folder in use has. */
    fun current(context: Context): SaveFormat = DataFolders.treeUri(context)?.let { setup(context, it)?.format } ?: SaveFormat.RetroArch

    /** [space] (the picked folder [tree]) through its save format, when it has one. */
    fun over(context: Context, space: FileSpace, tree: String): FileSpace {
        val s = setup(context, tree) ?: return space
        val app = context.applicationContext
        return SaveFormatSpace(space, s.format, { index(app, s.owners) }) { name -> noteKept(app, tree, name) }
    }

    @Volatile private var names: RmgNames? = null
    private fun names(context: Context): RmgNames = names ?: context.assets.open("rmgnames.tsv").bufferedReader().useLines { RmgNames(it) }.also { names = it }

    fun index(context: Context, owners: Map<String, String> = emptyMap()): RmgIndex {
        val db = LibraryDb.get(context)
        val games = db.libraryGames().associateBy { it.id }
        // A disk has no header name, and its save is a file of its own (SrmSync.names).
        val files = db.gameFileNames().mapNotNull { (id, file) ->
            val g = games[id] ?: return@mapNotNull null
            RmgIndex.Game(GameStates.saveNameOf(file), g.md5, g.headerKey?.split('-')?.take(2)?.joinToString("").orEmpty(), g.packName ?: return@mapNotNull null)
        }
        return RmgIndex(names(context), known(context, files), owners)
    }

    /** Every game seen on this device, in a file of its own: a frontend starts games that aren't in the library. */
    private const val GAMES = "save_format_games"
    @Volatile private var seen: List<RmgIndex.Game>? = null
    private val seenLock = Any()

    /** [RmgIndex.merged] with [now], kept for the next time. */
    private fun known(context: Context, now: List<RmgIndex.Game>): List<RmgIndex.Game> = synchronized(seenLock) {
        val p = context.getSharedPreferences(GAMES, Context.MODE_PRIVATE)
        val before = seen ?: try {
            JSONArray(p.getString("games", null) ?: "[]").let { a -> List(a.length()) { i -> a.getJSONArray(i).let { RmgIndex.Game(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) } } }
        } catch (e: Exception) { JLog.w(TAG, "can't read the games seen before: $e"); emptyList() }
        RmgIndex.merged(before, now).also { all ->
            if (all != before) p.edit().putString("games", JSONArray(all.map { JSONArray(listOf(it.saveName, it.md5, it.crc, it.header)) }).toString()).commit()
            seen = all
        }
    }

    /** Whether the data folder in use has a save format of its own, so a game's MD5 is needed to find its save. */
    fun needsGame(context: Context): Boolean = DataFolders.treeUri(context)?.let { setup(context, it) } != null

    /** A game about to start, in the library or not, before its save is looked for. [rom]: in any byte order. Blocks. */
    fun started(context: Context, saveName: String, md5: String, rom: () -> java.io.InputStream) {
        val h = rom().use { com.joeysretro.joey64.launcher.library.RomReader.readHeader(it) } ?: return
        known(context, listOf(RmgIndex.Game(saveName, md5, "%08X%08X".format(h.crc1.toInt(), h.crc2.toInt()), h.packName)))
    }

    private fun noteKept(context: Context, tree: String, name: String) = synchronized(this) {
        val all = kept(context, tree) + name
        prefs(context).edit().putString(KEPT + tree, JSONArray(all.distinct()).toString()).apply()
    }
    private fun kept(context: Context, tree: String): List<String> = try {
        JSONArray(prefs(context).getString(KEPT + tree, null) ?: "[]").let { a -> List(a.length()) { a.getString(it) } }
    } catch (_: Exception) { emptyList() }
    /** The games that had a save in both formats: the older one is in the backups. Until the next change of format. */
    fun kept(context: Context): List<String> = DataFolders.treeUri(context)?.let { kept(context, it) }.orEmpty()

    private fun note(context: Context, tree: String, s: Setup?): Boolean =
        prefs(context).edit().apply { if (s == null) remove(FORMAT + tree) else putString(FORMAT + tree, s.toJson()) }.commit()

    /** The folder's own note as this device's, else this device's (another program took it away) into the folder. Blocks. */
    fun look(context: Context) {
        val tree = DataFolders.treeUri(context) ?: return
        try {
            val space = raw(context, tree)
            val here = setup(context, tree)
            val there = Setup.of(space.openRead(marker)?.use { it.readBytes().decodeToString() })
            if (there != null && there != here) { note(context, tree, there); JLog.i(TAG, "the data folder's saves are in ${there.format}'s format") }
            else if (there == null && here != null && space.knownAbsent(marker)) mark(context, tree)
        } catch (e: Exception) { JLog.w(TAG, "can't read the data folder's save format: $e") }
    }

    /** Before a move to [tree]: its own format if it has one, else [from]'s. */
    fun bring(context: Context, from: String?, tree: String) {
        val there = Setup.of(raw(context, tree).openRead(marker)?.use { it.readBytes().decodeToString() })
        note(context, tree, there ?: from?.let { setup(context, it) })
        prefs(context).edit().remove(KEPT + tree).apply()
    }

    /** Writes [tree]'s format into the folder. True too when it has none. */
    fun mark(context: Context, tree: String): Boolean {
        val s = setup(context, tree) ?: return true
        return FileCopy.writeChecked(s.toJson().byteInputStream(), raw(context, tree), marker)
    }

    /** Every save moved out of [tree]. */
    fun leave(context: Context, tree: String) {
        try { if (setup(context, tree) != null) raw(context, tree).delete(marker) } catch (e: Exception) { JLog.w(TAG, "can't remove the old folder's save format: $e") }
        prefs(context).edit().remove(FORMAT + tree).remove(KEPT + tree).remove(CHANGING + tree).apply()
    }

    sealed interface State {
        data object Idle : State
        data object Converting : State
        data object Copying : State
        data class Converted(val done: SaveFormatWork.Changed, val left: List<SaveFormatWork.Left>) : State
        data class Copied(val done: SaveFormatWork.Copied, val left: List<SaveFormatWork.Left>) : State
        /** [copying]: which of the two. [inPlay]: a game is open. Nothing was changed. */
        data class Failed(val copying: Boolean, val inPlay: Boolean = false) : State
    }
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val busy get() = _state.value is State.Converting || _state.value is State.Copying

    /** The finished job, once. */
    fun take(): State? = synchronized(this) { _state.value.takeIf { it !is State.Idle && !busy }?.also { _state.value = State.Idle } }

    /** Not a screen's scope: leaving Settings doesn't cut a conversion off. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What changing the data folder in use to [to] would do; null when it can't be told now (a save still on its way there). */
    fun survey(context: Context, to: SaveFormat): SaveFormatWork.Survey? {
        val folder = DataFolders.current(context)
        if (folder.isInternal || !SaveTransfer.prepare(context)) return null
        return SaveFormatWork.survey(folder.space.raw(), to, index(context, folder.treeUri?.toString()?.let { setup(context, it) }?.owners.orEmpty()))
    }

    fun change(context: Context, to: SaveFormat) = start(context, State.Converting, copying = false, exclusive = true) { app ->
        val tree = DataFolders.treeUri(app) ?: return@start null
        val plan = survey(app, to) ?: return@start null
        val before = setup(app, tree)
        val next = Setup(to, before?.owners.orEmpty() + plan.owners)
        // The format first: from here each save is found in either one, so a change cut off can go on later ([carryOn]).
        if (!begin(prefs(app), tree, next) { mark(app, tree) }) return@start null
        val done = SaveFormatWork.change(DataFolders.current(app).space as SaveFormatSpace, plan.names)
        prefs(app).edit().remove(CHANGING + tree).apply()
        JLog.i(TAG, "saves changed to $to: ${done.names.size}, left ${plan.left.size}, failed ${done.failed.size}")
        State.Converted(done, plan.left)
    }

    /**
     * Notes [to] as [tree]'s format before any save is changed, and in the same write that the change is under way: one cut
     * off from there on goes on later ([carryOn]). [mark] writes the format into the folder. False when either can't be
     * written, and the notes are as they were.
     */
    internal fun begin(p: android.content.SharedPreferences, tree: String, to: Setup, mark: () -> Boolean): Boolean {
        val before = p.getString(FORMAT + tree, null)
        val under = p.contains(CHANGING + tree)
        if (p.edit().putString(FORMAT + tree, to.toJson()).putBoolean(CHANGING + tree, true).commit() &&
            try { mark() } catch (e: Exception) { JLog.w(TAG, "can't note the format in the folder: $e"); false }) {
            p.edit().remove(KEPT + tree).commit()
            return true
        }
        p.edit().apply {
            if (before == null) remove(FORMAT + tree) else putString(FORMAT + tree, before)
            if (!under) remove(CHANGING + tree)
        }.commit()
        return false
    }

    /**
     * The rest of a change that was cut off (Joey64 closed, the card pulled), when the launcher is in front again. Blocks. A game
     * can start meanwhile: it settles its own save first, under the same lock, and the rest waits for the next time.
     */
    fun carryOn(context: Context) {
        val tree = DataFolders.treeUri(context) ?: return
        synchronized(this) {
            if (busy || !prefs(context).contains(CHANGING + tree) || !DataFolderMove.beginTidy()) return
            _state.value = State.Converting
        }
        var end: State = State.Idle
        try {
            val s = setup(context, tree)
            val space = DataFolders.current(context).space as? SaveFormatSpace
            if (s == null || space == null) { prefs(context).edit().remove(CHANGING + tree).apply(); return }
            // A folder that can't be read now has nothing to say about what is left.
            if ((space.inner as? TreeSpace)?.readable() != true) return
            val plan = SaveFormatWork.survey(space.inner, s.format, index(context, s.owners))
            space.settleAll()
            val done = SaveFormatWork.change(space, plan.names, goOn = DataFolderMove::mayTidy)
            JLog.i(TAG, "a change to ${s.format} carried on: ${done.names.size}, left ${plan.left.size}, failed ${done.failed.size}")
            if (done.names.size + done.failed.size < plan.names.size) return
            prefs(context).edit().remove(CHANGING + tree).apply()
            end = State.Converted(done, plan.left)
        } catch (e: Exception) { JLog.w(TAG, "a change of the save format can't be carried on now: $e") }
        finally { DataFolderMove.endTidy(); _state.value = end }
    }

    /** The save names of the working copies that can't go to the data folder now; null when that can't be told. */
    private fun waiting(context: Context): Set<String>? {
        val left = ArrayList<java.io.File>()
        val ok = SrmSync.pushAll(context, skipEmpty = true, left = left)
        return if (ok) emptySet() else if (left.isEmpty()) null
            else left.filter { it.name.endsWith(".srm") && it.parentFile == SrmSync.workDir(context) }.mapTo(HashSet()) { it.name.removeSuffix(".srm") }
    }

    /** The games with a save to copy; [only]: this one. One whose newest save isn't in the data folder counts too. Blocks. */
    fun saved(context: Context, only: String? = null): List<String> {
        val waiting = waiting(context).orEmpty().filter { only == null || it == only }
        return (SaveFormatWork.saved(DataFolders.current(context).space, only) + waiting).distinct()
    }

    fun copyPlan(context: Context, names: List<String>, format: SaveFormat, tree: Uri): SaveFormatWork.CopyPlan =
        SaveFormatWork.copyPlan(DataFolders.current(context).space, names, format, TreeSpace(context.contentResolver, tree), index(context))

    fun copy(context: Context, plan: SaveFormatWork.CopyPlan, replace: Boolean) = start(context, State.Copying, copying = true, exclusive = false) { app ->
        val stale = waiting(app) ?: plan.names.toSet()
        if (stale.isNotEmpty()) JLog.w(TAG, "not copied, the newest save can't go to the data folder: $stale")
        State.Copied(SaveFormatWork.copy(DataFolders.current(app).space, plan, replace, stale), plan.left)
    }

    private fun start(context: Context, now: State, copying: Boolean, exclusive: Boolean, job: (Context) -> State?) {
        val app = context.applicationContext
        synchronized(this) {
            if (busy) return
            if (exclusive && !DataFolderMove.beginChange()) { _state.value = State.Failed(copying, inPlay = true); return }
            _state.value = now
        }
        scope.launch {
            val done = try { job(app) } catch (e: Exception) { JLog.e(TAG, "${if (copying) "copying" else "changing"} the saves failed: $e"); null }
                finally { if (exclusive) DataFolderMove.endChange() }
            _state.value = done ?: State.Failed(copying)
        }
    }
}
