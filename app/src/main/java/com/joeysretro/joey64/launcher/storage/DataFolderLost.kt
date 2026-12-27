package com.joeysretro.joey64.launcher.storage

import android.content.Context
import androidx.core.net.toUri
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/** Whether the picked data folder can be reached, and what the player is told when it can't (the saves then wait in Joey64). */
object DataFolderLost {
    enum class Why { CardOut, NoAccess, Missing }

    /** Null when the folder can be read and written, or is Joey64's own. Blocks: off the main thread. */
    fun now(context: Context, picked: String? = DataFolders.treeUri(context)): Why? {
        val tree = (picked ?: return null).toUri()
        val held = context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }
        val space = TreeSpace(context.contentResolver, tree)
        // Asked twice: a provider that is just starting can miss once.
        val readable = held && (space.readable() || run { Thread.sleep(300); space.readable() })
        return why(held, readable) { ImportHold.cardOut(context, tree) }
    }

    /** The card first: one that's out can look like a lost permission or a deleted folder. */
    internal fun why(held: Boolean, readable: Boolean, cardOut: () -> Boolean): Why? = when {
        held && readable -> null
        cardOut() -> Why.CardOut
        !held -> Why.NoAccess
        else -> Why.Missing
    }

    /** "Internal storage › Joey64". */
    fun path(context: Context, words: Words, tree: String): String = try {
        FolderNames.of(context, tree.toUri()).let { (listOf(it.place) + it.folders).joinToString(" › ") }
    } catch (e: Exception) { words.get(R.string.data_lost_your_folder) }

    /** The popup's first paragraph; [game]: before a game, where the reason matters less than what is missing. */
    fun text(words: Words, why: Why, path: String, game: Boolean): String = when {
        why == Why.CardOut -> words.get(R.string.data_lost_card)
        game -> words.get(R.string.data_lost_game_open, path)
        why == Why.NoAccess -> words.get(R.string.data_lost_access, path)
        else -> words.get(R.string.data_lost_missing, path)
    }

    /** Whether a game started now would begin without the save it may have in the folder: Joey64 has none of its own. */
    internal fun startsWithout(files: List<Long>, waiting: Boolean) = files.none { it > 0L } && !waiting

    /** When the library says it: once as Joey64 opens, and after a game whose saves wait. One per launcher. */
    internal class Ask {
        private var asked = false
        @Synchronized fun now(lost: Boolean, afterGame: Boolean, waits: Boolean): Boolean {
            if (!lost) return false
            val ask = if (afterGame) waits else !asked
            asked = true
            return ask
        }
    }
}
