package com.joeysretro.joey64.launcher

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.library.FzFound
import com.joeysretro.joey64.launcher.library.FzImport
import com.joeysretro.joey64.launcher.library.FzItem
import com.joeysretro.joey64.launcher.library.FzPlan
import com.joeysretro.joey64.launcher.library.GameLauncher
import com.joeysretro.joey64.launcher.library.FolderLook
import com.joeysretro.joey64.launcher.library.LookedAt
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolderRules
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.reports.ImportRecords
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where Import from M64Plus FZ is (approved mockup 2026-11-13, pages 2-6). */
sealed interface FzStep {
    /** "Copy your saves from M64Plus FZ": where FZ keeps its data, Choose FZ folder. */
    data object Offer : FzStep
    data object Looking : FzStep
    /** Nothing was planned or copied: a save is still on its way to the data folder. [hold] says why. Try again looks in [tree] again. */
    data class SavesWaiting(val tree: Uri, val hold: com.joeysretro.joey64.launcher.storage.ImportHold) : FzStep
    data class Found(val tree: Uri, val place: String, val folders: List<String>, val found: FzFound, val plan: FzPlan,
                     /** What the look saw of the folder, for the import's record. */
                     val look: FolderLook? = null) : FzStep
    data class Copying(val saves: Int, val states: Int, val progress: Progress) : FzStep
    /**
     * [saves], [states]: FZ's now in Joey64 (written, or the same already there); [kept]: clashes left as Joey64 had them,
     * [keptItems] those clashes (the Done page names their games).
     */
    data class Done(val saves: Int, val states: Int, val kept: Int, val failed: Int, val keptItems: List<FzItem> = emptyList()) : FzStep
}

/** Import from M64Plus FZ ([FzImport]): reads FZ's game data folder, writes into Joey64's data folder. */
class FzImportModel(app: Application) : AndroidViewModel(app) {
    private val _step = MutableStateFlow<FzStep>(FzStep.Offer)
    val step: StateFlow<FzStep> = _step

    fun restart() { lookJob?.cancel(); _step.value = FzStep.Offer }

    /** From Found or Nothing found back to the first page. */
    fun back() { lookJob?.cancel(); if (_step.value is FzStep.Found || _step.value is FzStep.SavesWaiting) _step.value = FzStep.Offer }

    /** The picker opens at internal storage's M64Plus folder, where FZ's guides put the external game data. */
    fun pickerUri(): Uri = DocumentsContract.buildDocumentUri(RomFolders.EXTERNAL_STORAGE, RomFolderRules.PRIMARY + ":M64Plus")

    /** The look in progress: Back or a new pick cancels it, so an abandoned folder's result can't land later (audit 0.2.9). */
    private var lookJob: kotlinx.coroutines.Job? = null

    fun look(tree: Uri, dataFolder: String?) {
        lookJob?.cancel()
        _step.value = FzStep.Looking
        lookJob = viewModelScope.launch {
            val app = getApplication<Application>()
            // FZ's games are matched to the library: in first run the library is still being read, and a plan made now left
            // the unread games out ("no game in your library is the same copy") and marked the import as having read the
            // flat layout, so the import-again card never offered another try (settings audit 2026-12-10, I2).
            if (com.joeysretro.joey64.launcher.LibraryReads.running.value) {
                JLog.i(TAG, "FZ import: waiting for the library read to end")
                com.joeysretro.joey64.launcher.LibraryReads.running.first { !it }
            }
            _step.value = withContext(Dispatchers.IO) {
                val name = FolderNames.of(app, tree)
                val t0 = android.os.SystemClock.elapsedRealtime()
                val picked = FolderLook.pickedKind(name.folders)
                val fz = TreeSpace(app.contentResolver, tree)
                val seen = LookedAt(fz, FolderLook::fzCantUse, fz::listOrNull)
                var look: FolderLook? = null
                try {
                    val found = FzImport.find(seen, fzNames(app))
                    look = seen.look(picked)
                    if (found.unmatched.isNotEmpty()) JLog.i(TAG, "loose FZ files for no game: ${found.unmatched.take(20).joinToString()}" +
                        if (found.unmatched.size > 20) " and ${found.unmatched.size - 20} more" else "")
                    val md5s = found.games.map { it.md5 }.toSet()
                    // Saves still on their way to the data folder go in first, so what's already there is seen whole; one that
                    // can't stops the import here, before anything is planned or copied.
                    if (found.games.isNotEmpty()) com.joeysretro.joey64.launcher.storage.SaveTransfer.readyForImport(app)?.let { return@withContext FzStep.SavesWaiting(tree, it) }
                    val plan = FzImport.plan(fz, found, saveNames(app, md5s), DataFolder.of(app, dataFolder).space, playSeconds(app, md5s))
                    JLog.i(TAG, "found ${found.games.size} FZ games in ${android.os.SystemClock.elapsedRealtime() - t0} ms (root ${found.root}): " +
                        "${plan.saves} saves, ${plan.states} states for the library; ${plan.toCopy.size} new, ${plan.alreadyThere.size} already there, " +
                        "${plan.clashes.size} clashes, ${plan.notInLibrary.size} games not in the library; " +
                        "${found.loose} loose files, ${found.inFolders} in game folders")
                    // Nothing to copy: no copy follows, so the import's record is kept now (with something, copy keeps it).
                    if (plan.all.isEmpty()) ImportRecords.keep(app, record(found, plan, ImportRecords.Counts(0, 0, 0, 0), look))
                    FzStep.Found(tree, name.place, name.folders, found, plan, look)
                } catch (e: Exception) {
                    JLog.w(TAG, "can't read $tree" + "\n" + Log.getStackTraceString(e))
                    val none = FzFound(emptyList(), emptyList())
                    val nothing = FzPlan(emptyList(), emptyList(), emptyList(), emptyList())
                    // The folder itself couldn't be looked through: a record too, or the report shows no import at all.
                    if (look == null) ImportRecords.keep(app, record(none, nothing, ImportRecords.Counts(0, 0, 0, 0), seen.look(picked, failed = true)))
                    FzStep.Found(tree, name.place, name.folders, none, nothing)
                }
            }
        }
    }

    /** The import's record for reports (reports/ImportRecords): [c]'s copy counts, the found counts from [found] and [plan]. */
    private fun record(found: FzFound, plan: FzPlan, c: ImportRecords.Counts, look: FolderLook?) = ImportRecords.record("fz", ImportRecords.fzLayout(found.loose, found.inFolders),
        c.copy(games = found.games.size, inLibrary = found.games.size - plan.notInLibrary.size,
            savesFound = found.games.count { it.parts.isNotEmpty() }, statesFound = found.games.sumOf { it.states.size },
            unmatched = found.unmatched.size), look)

    /** FZ's GoodNames by ROM MD5 (assets/fznames.tsv), for FZ's flat layout ([FzImport.find]). */
    private fun fzNames(app: Application): Map<String, List<String>> = try {
        app.assets.open("fznames.tsv").bufferedReader().useLines { FzImport.goodNames(it) }
    } catch (e: Exception) {
        JLog.w(TAG, "can't read fznames.tsv: $e"); emptyMap()
    }

    /** ROM MD5 (upper case) to the save name the game plays under, for the library games among [md5s]. */
    private fun saveNames(app: Application, md5s: Set<String>): Map<String, String> {
        val db = LibraryDb.get(app)
        val launcher = GameLauncher(app, db)
        return db.libraryGames().filter { it.md5.uppercase() in md5s }.mapNotNull { g ->
            val name = launcher.saveNameFor(g) ?: db.filesOf(g.id).firstOrNull()?.let { GameStates.saveNameOf(it.name) }
            name?.let { g.md5.uppercase() to it }
        }.toMap()
    }

    /** ROM MD5 (upper case) to the game's play time in Joey64, for the clash popup's focus ([com.joeysretro.joey64.launcher.library.FzClash.fzFirst]). */
    private fun playSeconds(app: Application, md5s: Set<String>): Map<String, Long> =
        LibraryDb.get(app).libraryGames().filter { it.md5.uppercase() in md5s }
            .groupBy({ it.md5.uppercase() }, { it.playSeconds }).mapValues { (_, l) -> l.max() }

    /** Writes what [f] found. [useFz]: the clashes answered "Use M64Plus FZ's"; the rest keep Joey64's. */
    fun copy(f: FzStep.Found, useFz: Set<FzItem>, dataFolder: String?) {
        if (_step.value != f) return
        val replace = f.plan.clashes.map { it.item }.filter { it in useFz }
        val all = f.plan.toCopy + replace
        fun bytes(x: FzItem) = if (x.kind == DataKind.Saves) x.game.parts.sumOf { it.size } else x.game.states.first { it.slot == x.slot }.size
        val totalBytes = all.sumOf(::bytes)
        val started = android.os.SystemClock.elapsedRealtime()
        var doneFiles = 0
        var doneBytes = 0L
        fun progress() = Progress(doneFiles, all.size, started, doneBytes, totalBytes)
        _step.value = FzStep.Copying(f.plan.saves, f.plan.states, progress())
        viewModelScope.launch {
            val app = getApplication<Application>()
            _step.value = withContext(Dispatchers.IO) {
                val fz = TreeSpace(app.contentResolver, f.tree)
                val joey = DataFolder.of(app, dataFolder)
                joey.hideFromGallery()
                val t0 = android.os.SystemClock.elapsedRealtime()
                var saves = 0
                var states = 0
                var failed = 0
                var replaced = 0
                val why = ArrayList<String>()
                for (item in all) {
                    val no = FzImport.writeWhy(fz, joey.space, item, replace = item in replace)
                    if (no == null) {
                        if (item in replace) replaced++
                        if (item.kind == DataKind.Saves) saves++ else states++
                    } else {
                        failed++
                        why += (if (item.kind == DataKind.Saves) "save: " else "state: ") + no
                        JLog.w(TAG, "not copied ($no): ${item.game.folder} -> ${item.name}")
                    }
                    doneFiles++
                    doneBytes += bytes(item)
                    _step.value = FzStep.Copying(f.plan.saves, f.plan.states, progress())
                }
                val savesCopied = saves
                val statesCopied = states
                saves += f.plan.alreadyThere.count { it.kind == DataKind.Saves }
                states += f.plan.alreadyThere.count { it.kind == DataKind.States }
                val keptItems = f.plan.clashes.map { it.item }.filterNot { it in replace }
                val kept = keptItems.size
                ImportRecords.keep(app, record(f.found, f.plan, ImportRecords.Counts(0, 0, 0, 0, savesCopied = savesCopied, statesCopied = statesCopied,
                    already = f.plan.alreadyThere.size, replaced = replaced, kept = kept, failed = failed,
                    failedWhy = ImportRecords.reasons(why)), f.look))
                JLog.i(TAG, "copied in ${android.os.SystemClock.elapsedRealtime() - t0} ms: $saves saves, $states states in Joey64, $failed failed, " +
                    "$replaced replaced, $kept kept")
                app.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
                    .putLong("at", System.currentTimeMillis()).putInt("saves", saves).putInt("states", states)
                    .putBoolean(FLAT, true).apply()
                FzStep.Done(saves, states, kept, failed, keptItems)
            }
        }
    }

    /** The last import, for Settings › Saves' panel. */
    data class LastImport(val at: Long, val saves: Int, val states: Int)

    companion object {
        private const val TAG = "Joey64FzImport"
        private const val PREFS = "fz_import"
        /** Set by every import since FZ's flat layout is read (joey64 a486976); an import without it may have missed files. */
        private const val FLAT = "flat"
        private const val AGAIN_ASKED = "again_asked"

        /**
         * When the last import ran, if it ran before the import read FZ's flat layout and the import-again card hasn't been
         * answered (approved fzagain mockup 2026-11-30, joey64-notes docs/img/fzagain.png); else null.
         */
        fun askAgainAt(context: android.content.Context): Long? {
            val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            val at = p.getLong("at", 0L)
            return at.takeIf { it > 0 && !p.getBoolean(FLAT, false) && !p.getBoolean(AGAIN_ASKED, false) }
        }

        /** The card is asked once: either answer. */
        fun againAnswered(context: android.content.Context, go: Boolean) {
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(AGAIN_ASKED, true).apply()
            JLog.i(TAG, "import-again card: " + if (go) "Choose FZ folder" else "Not now")
        }

        fun lastImport(context: android.content.Context): LastImport? {
            val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            val at = p.getLong("at", 0L).takeIf { it > 0 } ?: return null
            return LastImport(at, p.getInt("saves", 0), p.getInt("states", 0))
        }
    }
}
