package com.joeysretro.joey64.states

import com.joeysretro.joey64.saves.SavesOptions
import com.joeysretro.joey64.saves.TimedSaveClock

/** Called only by the serial state handler. Capture here, stage via the same writer as quit.
 * Only quit can clear recovery. Dropped captures never change any slot. */
internal class TimedAuto(private val st: GameStates, options: SavesOptions) {
    private val clock = TimedSaveClock(options)
    private val keep = options.quitSaves

    fun tick(now: Long, playing: Boolean, allowed: Boolean, nearRecovery: Boolean, stillPlaying: () -> Boolean): Boolean {
        if (!clock.due(now, playing, allowed, GameStates.writing(st.saveName), nearRecovery)) return false
        if (!stillPlaying()) return false
        val shot = st.takeQuit() ?: return false
        if (!stillPlaying()) return false
        GameStates.writeLater(st.saveName) { st.writeQuit(shot, keep) }
        return true
    }
}
