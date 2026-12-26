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

    @Test fun aGameMayStartWhileTheRestOfAChangeIsDoneAndAMoveMayNot() {
        val users = GameFolderUsers()
        assertTrue(users.beginTidy())
        assertTrue(users.mayTidy())
        assertFalse(users.beginMove())
        assertTrue(users.openGame())
        assertFalse(users.mayTidy())
        users.endTidy()
        assertFalse(users.beginTidy())
        users.closeGame()
        assertTrue(users.beginMove())
        assertFalse(users.beginTidy())
    }

    private fun checkOtherProcess(root: java.io.File, expected: String) {
        val cp = listOf(DestinationProbe::class.java, TextureDestination::class.java, Unit::class.java)
            .joinToString(java.io.File.pathSeparator) { java.io.File(it.protectionDomain.codeSource.location.toURI()).path }
        val javaBin = java.io.File(System.getProperty("java.home"), "bin/java")
        val child = ProcessBuilder(javaBin.path, "-cp", cp, DestinationProbe::class.java.name, root.path, expected)
            .inheritIO().start()
        try {
            assertTrue(child.waitFor(20, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(0, child.exitValue())
        } finally { if (child.isAlive) child.destroyForcibly() }
    }


    @Test fun converterAndMoveCannotShareADestinationLease() {
        val root = java.nio.file.Files.createTempDirectory("destination").toFile()
        try {
            TextureDestination.acquire(root)!!.use { lock ->
                lock.publish("tree:A")
                assertEquals("tree:A", TextureDestination.current(root))
                assertTrue(TextureDestination.acquire(root) == null)
                checkOtherProcess(root, "busy")
            }
            TextureDestination.acquire(root)!!.use { move ->
                move.clear()
                assertTrue(TextureDestination.current(root) == null)
                move.publish("tree:B")
            }
            checkOtherProcess(root, "tree:B")
            TextureDestination.acquire(root)!!.use { copy ->
                assertEquals("tree:B", TextureDestination.current(root))
                copy.publish(null)
                assertTrue(TextureDestination.current(root) == null)
            }
        } finally {
            root.listFiles()?.forEach { it.delete() }
            root.delete()
        }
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

internal object DestinationProbe {
    @JvmStatic fun main(args: Array<String>) {
        val root = java.io.File(args[0])
        val actual = TextureDestination.acquire(root)?.use { TextureDestination.current(root) ?: "internal" } ?: "busy"
        check(actual == args[1]) { "Expected ${args[1]}, saw $actual" }
    }
}
