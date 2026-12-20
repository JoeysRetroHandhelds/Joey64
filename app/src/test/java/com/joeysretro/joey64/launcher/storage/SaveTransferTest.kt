package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTransferTest {
    @Test fun moveWaitsForBothTasksAndExcludesNewStarts() {
        val users = GameFolderUsers()
        assertTrue(users.openGame())
        assertTrue(users.openGame())
        users.closeGame()
        assertFalse(users.beginMove())
        users.closeGame()
        assertTrue(users.beginMove())
        assertFalse(users.openGame())
        assertFalse(users.beginMove())
        users.endMove()
        assertTrue(users.openGame())
        users.closeGame()
    }

    @Test fun rejectedPushBlocksTransferBeforeCommit() {
        assertFalse(SaveTransfer.settle({ true }, { false }, { error("commit") }, { false }))
    }

    @Test fun timeoutLeavesBothDestinationsAlone() {
        assertFalse(SaveTransfer.settle({ false }, { error("push") }, { error("commit") }, { error("pending") }))
    }

    @Test fun pendingAutoPreventsTransferEvenWhenCommitReturnsNormally() {
        val calls = mutableListOf<String>()
        assertFalse(SaveTransfer.settle({ calls.add("wait") }, { calls.add("push") },
            { calls.add("commit") }, { calls.add("pending") }))
        assertEquals(listOf("wait", "push", "commit", "pending"), calls)
    }

    @Test fun committedAutoCanBeComparedDuringPlanning() {
        var staged = true
        assertTrue(SaveTransfer.settle({ true }, { true }, { staged = false }, { staged }))
    }
}
