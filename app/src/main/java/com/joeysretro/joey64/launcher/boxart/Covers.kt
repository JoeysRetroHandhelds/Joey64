package com.joeysretro.joey64.launcher.boxart

import android.content.Context
import android.graphics.BitmapFactory
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.raw
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** The [CoverStore] of the data folder in use, one for the whole app. */
internal object Covers {
    private var tree: String? = null
    private var store: CoverStore? = null
    @Volatile private var moving = false

    private val _switched = MutableStateFlow(0)
    /** Counts data folder changes: covers left in Joey64's own storage go to the new one. */
    val switched: StateFlow<Int> = _switched

    @Synchronized fun store(context: Context): CoverStore {
        val app = context.applicationContext
        val now = DataFolders.treeUri(app)
        store?.takeIf { tree == now }?.let { return it }
        return CoverStore(DirSpace(app.filesDir), now?.let { DataFolder.of(app, it).space.raw() }, ::whole,
            mayWrite = { !moving && DataFolders.treeUri(app) == now }, onChanged = CoverImages::replaced).also { store = it; tree = now }
    }

    internal fun whole(bytes: ByteArray): Boolean {
        val b = coverOrNull {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })
        } ?: return false
        b.recycle()
        return true
    }

    /** The data folder is being changed: nothing goes in either one meanwhile. */
    fun moving(on: Boolean) = synchronized(CoverStore.lock) { moving = on }

    /** [lost]: covers were left where Joey64 can't get them, so the missing ones are looked up again. */
    fun switched(context: Context, lost: Boolean) {
        if (lost) prefs(context).edit().putBoolean(LOST, true).apply()
        CoverImages.changed()
        _switched.update { it + 1 }
    }

    fun lost(context: Context) = prefs(context).getBoolean(LOST, false)
    fun lostDone(context: Context) = prefs(context).edit().remove(LOST).apply()
    private fun prefs(context: Context) = context.getSharedPreferences("box_art", Context.MODE_PRIVATE)
    private const val LOST = "lost_with_folder"
}
