package com.joeysretro.joey64

import com.joeysretro.joey64.companion.RomImage
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldRomTest {
    private class Memory(val room: Boolean = true) : HeldRom.Memory {
        val held = HashMap<Int, ByteBuffer>()
        override fun hold(id: Int, size: Int) = if (room) ByteBuffer.allocate(size).also { held[id] = it } else null
        override fun drop(id: Int) { held.remove(id) }
    }
    private val game = ByteArray(700_000) { (it * 31).toByte() }.also { it[0] = 0x80.toByte(); it[1] = 0x37; it[2] = 0x12; it[3] = 0x40 }
    private var opened = 0
    private fun file(): InputStream { opened++; return ByteArrayInputStream(game) }

    @Test fun readFromMemoryThenFromTheFile() {
        val memory = Memory()
        val rom = HeldRom(memory, ::file)
        assertTrue(rom.fill(ByteArrayInputStream(game), game.size.toLong()))
        assertTrue(HeldRom.isHeld(rom.path))
        assertArrayEquals(game, HeldRom.open(rom.path).use { it.readBytes() })
        assertEquals(game.size.toLong(), HeldRom.length(rom.path))
        assertEquals(0, opened)
        rom.drop()
        assertTrue(memory.held.isEmpty())
        assertArrayEquals(game, HeldRom.open(rom.path).use { it.readBytes() })
        assertEquals(1, opened)
        assertEquals(game.size.toLong(), HeldRom.length(rom.path))
    }

    /** A reader's memory never goes from under it, however often it closes. */
    @Test fun theMemoryWaitsForItsReaders() {
        val memory = Memory()
        val rom = HeldRom(memory, ::file)
        rom.fill(ByteArrayInputStream(game), game.size.toLong())
        val a = rom.open(); val b = rom.open()
        assertEquals(0x80, a.read())
        rom.kept { rom.drop(); a.close(); a.close(); assertEquals(1, memory.held.size) }
        assertEquals(1, memory.held.size)
        assertArrayEquals(game, b.readBytes())
        b.close()
        assertTrue(memory.held.isEmpty())
    }

    @Test fun anotherLengthThanSaidIsNotHeld() {
        for (said in listOf(game.size - 1L, game.size + 1L, 0L, -1L, RomFiles.MAX_FILE + 1)) {
            val memory = Memory()
            assertFalse("$said", HeldRom(memory, ::file).fill(ByteArrayInputStream(game), said))
            assertTrue(memory.held.isEmpty())
        }
        assertFalse(HeldRom(Memory(room = false), ::file).fill(ByteArrayInputStream(game), game.size.toLong()))
    }

    /** The card is pulled out while it is read, or later. */
    @Test fun aLostCardIsAnErrorAndNothingElse() {
        val memory = Memory()
        val broken = object : InputStream() {
            override fun read() = throw IOException("I/O error")
            override fun read(b: ByteArray, off: Int, len: Int) = throw IOException("I/O error")
        }
        assertThrows(IOException::class.java) { HeldRom(memory, ::file).fill(broken, 1000) }
        assertTrue(memory.held.isEmpty())
        val gone = HeldRom(memory) { null }
        gone.fill(ByteArrayInputStream(game), game.size.toLong()); gone.drop()
        assertThrows(IOException::class.java) { HeldRom.open(gone.path) }
        gone.forget()
        assertThrows(IOException::class.java) { HeldRom.open(gone.path) }
        assertEquals(0L, HeldRom.length(gone.path))
    }

    @Test fun thePageReadsIt() {
        val rom = HeldRom(Memory(), ::file)
        val cart = game.copyOf(0x10000).also { "NSME".forEachIndexed { i, c -> it[0x3b + i] = c.code.toByte() } }
        rom.fill(ByteArrayInputStream(cart), cart.size.toLong())
        assertEquals("NSME", RomImage.code(rom.path))
        assertArrayEquals(cart, RomImage.read(rom.path, 0, null) { false }!!.second)
    }
}
