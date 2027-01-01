package com.joeysretro.joey64.sync

/**
 * What to do with one save that this device and a shared place both keep. Decided by content alone, against what both held
 * when they were last the same ([Known.base]); never by a clock, as a device's date can be wrong.
 */
internal object SyncRules {
    /** One side's file: [None] only when it is known not to be there. */
    sealed interface Side {
        object None : Side
        data class Has(val sha: String) : Side
        /** Can't be read, only part of it can, or it can't be told. */
        object Unknown : Side
    }

    /**
     * [sent]: copies that were on their way to the place when it was last tried, one of which may have got there unseen.
     * [deleted]: what the place held when the player deleted the save here.
     */
    data class Known(val base: String? = null, val sent: Set<String> = emptySet(), val deleted: String? = null)

    enum class Move {
        Nothing,
        /** Both hold the same, which isn't noted yet. */
        Note,
        Send,
        /** [Send] over a save the player deleted here: that one is kept first. */
        SendKeeping,
        Fetch,
        Ask,
        /** Something can't be told: nothing is replaced anywhere. */
        Stay,
    }

    fun decide(mine: Side, theirs: Side, known: Known): Move = when {
        mine is Side.Unknown || theirs is Side.Unknown -> Move.Stay
        mine is Side.None -> when {
            theirs !is Side.Has || theirs.sha == known.deleted -> Move.Nothing
            else -> Move.Fetch
        }
        // Gone from the place: nothing is deleted here.
        theirs is Side.None -> Move.Send
        else -> {
            val a = (mine as Side.Has).sha; val b = (theirs as Side.Has).sha
            when {
                a == b -> if (a == known.base && known.sent.isEmpty() && known.deleted == null) Move.Nothing else Move.Note
                b == known.deleted -> Move.SendKeeping
                b == known.base || b in known.sent -> Move.Send
                a == known.base -> Move.Fetch
                else -> Move.Ask
            }
        }
    }

    private val CLASH = Regex("""\.sync-conflict-\d{8}-\d{6}-[A-Z0-9]{7}""")

    /** The file [name] is Syncthing's clash copy of, or null: it puts its mark before the last dot. */
    fun clashOf(name: String): String? {
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: return null
        val at = CLASH.findAll(name.substring(0, dot)).lastOrNull() ?: return null
        return if (at.range.last == dot - 1 && at.range.first > 0) name.substring(0, at.range.first) + name.substring(dot) else null
    }
}
