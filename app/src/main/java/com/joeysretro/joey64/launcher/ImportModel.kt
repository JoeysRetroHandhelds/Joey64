package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.JLog
import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.joeysretro.joey64.launcher.library.FolderLook
import com.joeysretro.joey64.launcher.library.LookedAt
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.library.RaFile
import com.joeysretro.joey64.launcher.library.RaFound
import com.joeysretro.joey64.launcher.library.RaImportPlan
import com.joeysretro.joey64.launcher.library.RetroArchImport
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolderRules
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.reports.ImportRecords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where Import from RetroArch is (first-run screens 5-7). */
sealed interface ImportStep {
    /** "Copy your saves from RetroArch?" */
    data object Offer : ImportStep
    data object Looking : ImportStep
    /** Nothing was planned or copied: a save is still on its way to the data folder. [hold] says why. Try again looks in [tree] again. */
    data class SavesWaiting(val tree: Uri, val hold: com.joeysretro.joey64.launcher.storage.ImportHold) : ImportStep
    /**
     * "Found N saves and N states" in [place] › [folders]; [subs]: the folders inside that were
     * read ("saves · states"). [onlyKind]: the folder picked is RetroArch's saves or states folder
     * (or one inside it), so only that half can be found; the screen says so first.
     */
    data class Found(
        val tree: Uri,
        val place: String,
        val folders: List<String>,
        val subs: String?,
        val found: RaFound,
        val plan: RaImportPlan,
        val onlyKind: DataKind? = null,
        /** What the look saw of the folder, for the import's record. */
        val look: FolderLook? = null,
    ) : ImportStep {
        val total get() = found.saves.size + found.states.size
    }
    data class Copying(val saves: Int, val states: Int, val progress: Progress) : ImportStep
    /** [saves], [states]: RetroArch's files now in Joey64 (copied, or the same file already there). */
    data class Done(val saves: Int, val states: Int, val failed: Int) : ImportStep
}

/**
 * Import from RetroArch (plan, Phase 1; approved 2026-11-05). Copies only: RetroArch's folder is
 * read through [RetroArchImport], which can't write there. The copies go into Joey64's data folder
 * (its own storage until a data folder is picked), where the emulator reads its saves.
 */
class ImportModel(app: Application) : AndroidViewModel(app) {
    private val _step = MutableStateFlow<ImportStep>(ImportStep.Offer)
    val step: StateFlow<ImportStep> = _step

    /**
     * The picker opens at RetroArch's folder on internal storage, where RetroArch keeps it by
     * default; after a saves or states folder was picked, at the folder that holds it.
     */
    fun pickerUri(): Uri {
        val f = _step.value as? ImportStep.Found
        if (f?.onlyKind != null) {
            val docId = DocumentsContract.getTreeDocumentId(f.tree)
            val path = docId.substringAfter(':', "").split('/').filter { it.isNotEmpty() }
            val at = path.indexOfFirst { it.lowercase() == "saves" || it.lowercase() == "states" }
            if (at >= 0) return DocumentsContract.buildDocumentUri(f.tree.authority, docId.substringBefore(':') + ":" + path.take(at).joinToString("/"))
        }
        return DocumentsContract.buildDocumentUri(RomFolders.EXTERNAL_STORAGE, RomFolderRules.PRIMARY + ":RetroArch")
    }

    /** The look in progress: Back or a new pick cancels it, so an abandoned folder's result can't land later (audit 0.2.9). */
    private var lookJob: kotlinx.coroutines.Job? = null

    fun look(tree: Uri, dataFolder: String?) {
        lookJob?.cancel()
        _step.value = ImportStep.Looking
        lookJob = viewModelScope.launch {
            val app = getApplication<Application>()
            _step.value = withContext(Dispatchers.IO) {
                val name = FolderNames.of(app, tree)
                val t0 = android.os.SystemClock.elapsedRealtime()
                val picked = FolderLook.pickedKind(name.folders)
                val ra = TreeSpace(app.contentResolver, tree)
                val seen = LookedAt(ra, FolderLook::retroArchCantUse, ra::listOrNull)
                var look: FolderLook? = null
                try {
                    val top = ra.list(emptyList()).filter { it.isDir }.map { it.name }
                    val subs = listOf("saves", "states").filter { it in top }.joinToString(" · ").ifEmpty { null }
                    val found = RetroArchImport.find(seen, threads = THREADS)
                    look = seen.look(picked)
                    // Saves still on their way to the data folder go in first, so what's already there is seen whole; one that
                    // can't stops the import here, before anything is planned or copied.
                    if ((found.saves.isNotEmpty() || found.states.isNotEmpty())) com.joeysretro.joey64.launcher.storage.SaveTransfer.readyForImport(app)?.let { return@withContext ImportStep.SavesWaiting(tree, it) }
                    val plan = RetroArchImport.plan(ra, found, DataFolder.of(app, dataFolder).space)
                    JLog.i(TAG, "found ${found.saves.size} saves, ${found.states.size} states in ${android.os.SystemClock.elapsedRealtime() - t0} ms; ${plan.toCopy.size} new, " +
                        "${plan.alreadyThere.size} already there, ${plan.clashes.size} clashes, ${found.olderCopies.size} older copies, " +
                        "${found.otherFormatSaves.size} other-format saves")
                    // Nothing found: no copy follows, so the import's record is kept now (with something, copy keeps it).
                    if (found.saves.isEmpty() && found.states.isEmpty()) ImportRecords.keep(app, record(found, ImportRecords.Counts(0, 0, 0, 0), look))
                    ImportStep.Found(tree, name.place, name.folders, subs, found, plan, RetroArchImport.onlyKindOf(name.folders), look)
                } catch (e: Exception) {
                    JLog.w(TAG, "can't read $tree" + "\n" + Log.getStackTraceString(e))
                    val none = RaFound(emptyList(), emptyList(), emptyList(), emptyList())
                    // The folder itself couldn't be looked through: a record too, or the report shows no import at all.
                    if (look == null) ImportRecords.keep(app, record(none, ImportRecords.Counts(0, 0, 0, 0), seen.look(picked, failed = true)))
                    ImportStep.Found(tree, name.place, name.folders, null, none,
                        RaImportPlan(emptyList(), emptyList(), emptyList()))
                }
            }
        }
    }

    /** Back from the Found screen to the offer. */
    /** From the start again (Settings › Saves › Import from RetroArch). */
    private var pickerRequested = false
    fun restart(openPicker: Boolean = false) {
        lookJob?.cancel()
        pickerRequested = openPicker
        _step.value = ImportStep.Offer
    }

    internal fun takePickerRequest(): Boolean = pickerRequested.also { pickerRequested = false }

    fun back() {
        lookJob?.cancel()
        if (_step.value is ImportStep.Found || _step.value is ImportStep.SavesWaiting) _step.value = ImportStep.Offer
    }

    /** Copies what [f] found. [useTheirs]: the clashes the user answered "Use RetroArch's"; the other clashes keep Joey64's file. */
    fun copy(f: ImportStep.Found, useTheirs: Set<RaFile>, dataFolder: String?) {
        if (_step.value != f) return
        val replace = f.plan.clashes.map { it.file }.filter { it in useTheirs }
        val all = f.plan.toCopy + replace
        fun bytes(x: RaFile) = x.size + (x.thumbnail?.size ?: 0)
        val totalBytes = all.sumOf(::bytes)
        val started = android.os.SystemClock.elapsedRealtime()
        val doneFiles = java.util.concurrent.atomic.AtomicInteger()
        val doneBytes = java.util.concurrent.atomic.AtomicLong()
        fun progress() = Progress(doneFiles.get(), all.size, started, doneBytes.get(), totalBytes)
        _step.value = ImportStep.Copying(f.found.saves.size, f.found.states.size, progress())
        val onFile = { x: RaFile ->
            doneFiles.incrementAndGet()
            doneBytes.addAndGet(bytes(x))
            _step.value = ImportStep.Copying(f.found.saves.size, f.found.states.size, progress())
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            _step.value = withContext(Dispatchers.IO) {
                val ra = TreeSpace(app.contentResolver, f.tree)
                val joey = DataFolder.of(app, dataFolder).space
                val t0 = android.os.SystemClock.elapsedRealtime()
                var saves = 0
                var states = 0
                var failed = 0
                var replaced = 0
                val why = ArrayList<String>()
                fun run(files: List<RaFile>, replace: Boolean) {
                    for ((kind, group) in files.groupBy { it.kind }) {
                        val r = RetroArchImport.copy(ra, joey, group, replace, threads = THREADS, onFile = onFile)
                        if (kind == DataKind.Saves) saves += r.copied else states += r.copied
                        if (replace) replaced += r.copied
                        failed += r.failed.size
                        repeat(r.failed.size) { why += if (kind == DataKind.Saves) "save: not copied" else "state: not copied" }
                        r.failed.forEach { JLog.w(TAG, "not copied: $it") }
                    }
                }
                run(f.plan.toCopy, replace = false)
                run(replace, replace = true)
                val savesCopied = saves
                val statesCopied = states
                saves += f.plan.alreadyThere.count { it.kind == DataKind.Saves }
                states += f.plan.alreadyThere.count { it.kind == DataKind.States }
                ImportRecords.keep(app, record(f.found, ImportRecords.Counts(0, 0, 0, 0, savesCopied = savesCopied, statesCopied = statesCopied,
                    already = f.plan.alreadyThere.size, replaced = replaced, kept = f.plan.clashes.size - replace.size, failed = failed,
                    failedWhy = ImportRecords.reasons(why)), f.look))
                JLog.i(TAG, "copied in ${android.os.SystemClock.elapsedRealtime() - t0} ms: $saves saves, $states states in Joey64, $failed failed, " +
                    "$replaced replaced, ${f.plan.clashes.size - replace.size} kept")
                ImportStep.Done(saves, states, failed)
            }
        }
    }

    /**
     * The import's record for reports (reports/ImportRecords): [c]'s copy counts and what [found] has. RetroArch's files go by
     * name, so its games are the names they go by, in the library when a library game's ROM file has that name.
     */
    private fun record(found: RaFound, c: ImportRecords.Counts, look: FolderLook?): org.json.JSONObject {
        val games = (found.saves + found.states).map { ImportRecords.raGame(it.name) }.toSet()
        val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(getApplication())
        val names = db.libraryGames().flatMap { g -> db.filesOf(g.id).map { com.joeysretro.joey64.states.GameStates.saveNameOf(it.name) } }.toSet()
        val inLibrary = games.count { it in names }
        return ImportRecords.record("retroarch", ImportRecords.raLayout((found.saves + found.states).map { it.path }),
            c.copy(games = games.size, inLibrary = inLibrary, savesFound = found.saves.size, statesFound = found.states.size, unmatched = games.size - inLibrary), look)
    }

    private companion object {
        const val TAG = "Joey64Import"
        /** Files read at once through RetroArch's folder: each open is slow, the reads themselves aren't. */
        const val THREADS = 6
    }
}
