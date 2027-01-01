package com.joeysretro.joey64.sync

import com.joeysretro.joey64.sync.SyncRules.Known
import com.joeysretro.joey64.sync.SyncRules.Move
import com.joeysretro.joey64.sync.SyncRules.Side
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncRulesTest {
    private fun has(s: String) = Side.Has(s)
    private fun check(want: Move, mine: Side, theirs: Side, known: Known = Known("base")) = assertEquals("$mine $theirs $known", want, SyncRules.decide(mine, theirs, known))

    @Test fun everyRowOfTheTable() {
        check(Move.Nothing, has("base"), has("base"))
        check(Move.Send, has("new"), has("base"))
        check(Move.Fetch, has("base"), has("new"))
        check(Move.Ask, has("one"), has("two"))
        check(Move.Note, has("new"), has("new"))
        check(Move.Send, has("new"), Side.None)
        check(Move.Send, has("base"), Side.None)
        for (m in listOf(Side.None, has("base"), has("new"), Side.Unknown)) { check(Move.Stay, m, Side.Unknown); check(Move.Stay, Side.Unknown, m) }
    }

    @Test fun theFirstTime() {
        check(Move.Nothing, Side.None, Side.None, Known())
        check(Move.Fetch, Side.None, has("a"), Known())
        check(Move.Send, has("a"), Side.None, Known())
        check(Move.Note, has("a"), has("a"), Known())
        check(Move.Ask, has("a"), has("b"), Known())
    }

    @Test fun aCopyThatLandedUnseenIsThisDevicesOwn() {
        check(Move.Send, has("later"), has("sent"), Known("base", setOf("sent")))
        check(Move.Ask, has("later"), has("other"), Known("base", setOf("sent")))
    }

    @Test fun aSaveDeletedHereStaysAwayUntilAnotherDeviceSaves() {
        val k = Known("base", deleted = "base")
        check(Move.Nothing, Side.None, has("base"), k)
        check(Move.Fetch, Side.None, has("new"), k)
        check(Move.SendKeeping, has("fresh"), has("base"), k)
        // Gone here without being deleted: it comes back.
        check(Move.Fetch, Side.None, has("base"))
    }

    @Test fun clashCopiesByName() {
        fun of(n: String, want: String?) = assertEquals(n, want, SyncRules.clashOf(n))
        of("Zelda.sync-conflict-20261231-140233-ABC1234.srm", "Zelda.srm")
        of("Zelda (USA) v1.0.sync-conflict-20261231-140233-ABC1234.srm", "Zelda (USA) v1.0.srm")
        of("Disk.ndd.sync-conflict-20261231-140233-ABC1234.disk_save", "Disk.ndd.disk_save")
        of("Zelda.sync-conflict-20261231-140233-ABC1234.state3", "Zelda.state3")
        of("Zelda.state.sync-conflict-20261231-140233-ABC1234.auto", "Zelda.state.auto")
        of("Zelda.srm", null); of("Zelda.sync-conflict-2026-1.srm", null); of(".sync-conflict-20261231-140233-ABC1234.srm", null); of("x", null)
    }
}
