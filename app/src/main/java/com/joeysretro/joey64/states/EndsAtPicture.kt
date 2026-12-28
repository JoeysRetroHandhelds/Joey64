package com.joeysretro.joey64.states

import java.io.File

/**
 * The games closed for another start, whose recovery states end once that one shows its first picture: until then it can
 * still fail (a file that is no game, Back, its process ended), and the state is the only copy of the place left. The start
 * goes on in a fresh process, so they go along in its intent ([packed], [take]); one that never shows a picture hands them
 * to the start that takes over from it. One for the process, on the main thread. No Android in it: EndsAtPictureTest.
 */
class EndsAtPicture {
    /** [until]: when the game was closed. A state written later belongs to a newer play, which ends it itself. */
    data class Closed(val save: String, val how: RecoveryHold.End, val until: Long)
    private val waiting = LinkedHashMap<String, Closed>()

    val any get() = waiting.isNotEmpty()

    /** [save] was closed for a start, [how]: what closing it does with its state. */
    fun add(save: String, how: RecoveryHold.End, until: Long) {
        // Closed without an own state of this play: one still waited with stays as it was asked for.
        if (how != RecoveryHold.End.KEEP) waiting[save] = Closed(save, how, until)
    }

    fun packed(): Array<String> = waiting.values.map { "${it.how.name}|${it.until}|${it.save}" }.toTypedArray()

    fun take(packed: Array<String>?) {
        for (p in packed ?: return) {
            val (how, until, save) = p.split('|', limit = 3).takeIf { it.size == 3 } ?: continue
            if (save.isEmpty() || save.contains('/') || save == "." || save == "..") continue
            add(save, RecoveryHold.End.entries.firstOrNull { it.name == how } ?: continue, until.toLongOrNull() ?: continue)
        }
    }

    /** The start was given up or failed, and none took over: the places stay. */
    fun drop() = waiting.clear()

    /** [playing] showed its picture: gives what is to be ended now, never the state of [playing] itself. */
    fun shown(playing: String?): List<Closed> = waiting.values.filter { it.save != playing }.also { waiting.clear() }

    companion object {
        /** Ends [closed]'s state under [root]. False: there is none from that play. */
        fun end(root: File, closed: Closed): Boolean {
            val r = GameStates.Recovery.findIn(root, closed.save)?.takeIf { it.savedAt <= closed.until } ?: return false
            val dir = GameStates.Recovery.dirIn(root, closed.save)
            when (closed.how) {
                RecoveryHold.End.CLEAR -> GameStates.Recovery.clear(dir)
                RecoveryHold.End.ANSWERED -> GameStates.Recovery.answered(dir, r.savedAt)
                RecoveryHold.End.KEEP -> return false
            }
            return true
        }
    }
}
