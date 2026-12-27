package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AutoRemountCutTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "first"
    private val dir = listOf(DataKind.States.dir)
    private fun name(n: Int) = StateSlots.fileName(game, StateSlots.auto(n))
    private fun picture(n: Int) = StateSlots.thumbnailName(game, StateSlots.auto(n))
    private fun bytes(n: Int) = StateFormat.wrap(byteArrayOf(n.toByte()))
    private class Cut : Error()

    // Full slots 1,2,3 with matching pictures. Incoming 4. Interrupt each journaled rename.
    private fun sweep(reopen: String) {
        val wrong = mutableListOf<String>()
        for (cut in 1..7) for (after in listOf(false, true)) {
            val disk = DirSpace(tmp.newFolder())
            val stage = tmp.newFolder()
            for (n in 1..3) {
                StateWriter.write(disk, name(n), bytes(n))
                StateWriter.write(disk, picture(n), byteArrayOf(n.toByte()))
            }
            fun prepare() {
                StateWriter.write(disk, name(1) + ".new", bytes(4))
                StateWriter.write(disk, picture(1) + ".new", byteArrayOf(4))
            }
            prepare()
            val broken = object : FileSpace by disk {
                var count = 0
                override fun rename(path: List<String>, newName: String): Boolean {
                    count++
                    if (count == cut && !after) throw Cut()
                    val result = disk.rename(path, newName)
                    if (count == cut && after) throw Cut()
                    return result
                }
            }
            assertThrows(Cut::class.java) { AutoInstall(broken, game, stage, "first").install(3, bytes(4)) }
            val fresh = DirSpace(disk.root)
            val next = object : FileSpace by fresh {
                var missed = false
                override fun openRead(path: List<String>): java.io.InputStream? {
                    if (reopen == "once" && !missed && fresh.exists(path)) { missed = true; return null }
                    return fresh.openRead(path)
                }
            }
            val install = AutoInstall(next, game, stage, reopen)
            // The folder's listing fails all through one recovery, then works again.
            val unlisted = object : FileSpace by fresh {
                override fun openRead(path: List<String>): java.io.InputStream? = null
                override fun exists(path: List<String>) = false
                override fun knownAbsent(path: List<String>) = false
                override fun list(dir: List<String>) = emptyList<SpaceEntry>()
                override fun unlisted(dir: List<String>) = true
            }
            val first = (if (reopen == "listing") AutoInstall(unlisted, game, stage, reopen) else install).recover(3, bytes(4))
            when (if (first == null && reopen in listOf("once", "listing")) install.recover(3, bytes(4)) else first) {
                null -> { wrong += "$cut/$after blocked"; continue }
                false -> {
                    prepare()
                    if (!install.install(3, bytes(4))) { wrong += "$cut/$after refused"; continue }
                }
                true -> Unit
            }
            val states = (1..3).map { n ->
                next.openRead(dir + name(n))?.use { StateFormat.unwrap(it)?.single()?.toInt() } ?: 0
            }
            val images = (1..3).map { n -> next.openRead(dir + picture(n))?.use { it.read() } ?: 0 }
            if (states != listOf(4, 1, 2) || states != images) {
                wrong += "$cut/${if (after) "after" else "before"} " +
                    states.joinToString("") + "/" + images.joinToString("")
            }
        }
        assertTrue(wrong.joinToString(", "), wrong.isEmpty())
    }
    /** Another folder picked after a cut rotation, with or without a stale copy beside its slots: none of its files move. */
    @Test fun anotherFolderIsLeftAlone() {
        for (stale in listOf(false, true)) {
            val first = DirSpace(tmp.newFolder())
            val stage = tmp.newFolder()
            for (n in 1..3) StateWriter.write(first, name(n), bytes(n))
            StateWriter.write(first, name(1) + ".new", bytes(4))
            var count = 0
            val broken = object : FileSpace by first {
                override fun rename(path: List<String>, newName: String) = if (++count == 3) throw Cut() else first.rename(path, newName)
            }
            assertThrows(Cut::class.java) { AutoInstall(broken, game, stage, "first").install(3, bytes(4)) }
            val second = DirSpace(tmp.newFolder())
            for (n in 2..3) StateWriter.write(second, name(n), bytes(n + 4))
            if (stale) StateWriter.write(second, name(1) + ".new", bytes(9))
            fun files() = second.list(dir).associate { f -> f.name to second.openRead(dir + f.name)!!.use { it.readBytes().toList() } }
            val before = files()
            assertEquals(false, AutoInstall(second, game, stage, "second").recover(3, bytes(4)))
            assertEquals(before, files())
        }
    }

    /** The copy beside the slots can't be read now: nothing is decided, and the next try finishes it. */
    @Test fun waitsWhileTheCopyCantBeRead() {
        val disk = DirSpace(tmp.newFolder())
        val stage = tmp.newFolder()
        for (n in 1..3) StateWriter.write(disk, name(n), bytes(n))
        StateWriter.write(disk, name(1) + ".new", bytes(4))
        var count = 0
        val broken = object : FileSpace by disk {
            override fun rename(path: List<String>, newName: String) = if (++count == 3) throw Cut() else disk.rename(path, newName)
        }
        assertThrows(Cut::class.java) { AutoInstall(broken, game, stage, "first").install(3, bytes(4)) }
        val blind = object : FileSpace by disk { override fun openRead(path: List<String>): java.io.InputStream? = null }
        assertNull(AutoInstall(blind, game, stage, "second").recover(3, bytes(4)))
        val again = AutoInstall(disk, game, stage, "second")
        assertEquals(false, again.recover(3, bytes(4)))
        assertTrue(again.install(3, bytes(4)))
        assertEquals(listOf(4, 1, 2), (1..3).map { n -> disk.openRead(dir + name(n))!!.use { StateFormat.unwrap(it)!!.single().toInt() } })
    }

    /** A new folder with nothing in it: known to be another one, so the save doesn't wait. */
    @Test fun anEmptyFolderIsAnotherOne() {
        val first = DirSpace(tmp.newFolder())
        val stage = tmp.newFolder()
        StateWriter.write(first, name(1) + ".new", bytes(4))
        assertTrue(AutoInstall(first, game, stage, "first").install(3, bytes(4)))
        val second = DirSpace(tmp.newFolder())
        val again = AutoInstall(second, game, stage, "second")
        assertEquals(false, again.recover(3, bytes(4)))
        StateWriter.write(second, name(1) + ".new", bytes(4))
        assertTrue(again.install(3, bytes(4)))
    }

    @Test fun listingFailsDuringOneRecovery() = sweep("listing")
    @Test fun firstOpenNullThenHealthy() = sweep("once")
    @Test fun originalTree() = sweep("first")
    @Test fun sameFilesNewTree() = sweep("second")
}
