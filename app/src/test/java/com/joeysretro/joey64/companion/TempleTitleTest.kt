package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class TempleTitleTest {
    private fun unpack(vararg bytes:Int):ByteArray {
        val input = ByteBuffer.wrap(bytes.map { it.toByte() }.toByteArray())
        return TempleTitle.unpack(input,0,bytes.size,bytes.first())
    }

    @Test fun overlappingAndShortCopiesUseEarlierBytes() {
        val actual = unpack(8,0,0,0,0x30,1,2,1,0xb0,1)
        assertArrayEquals(byteArrayOf(1,2,1,2,1,2,1,2),actual)
    }

    @Test fun finalCopyStopsAtDeclaredSize() {
        assertArrayEquals(byteArrayOf(7,7,7),unpack(3,0,0,0,0x40,7,0xf0,0))
    }

    @Test fun badReferencesAndWrongLengthsAreRejected() {
        assertTrue(runCatching { unpack(2,0,0,0,0x80,0) }.isFailure)
        assertTrue(runCatching { unpack(1,0,0,0,0,2,3) }.isFailure)
        assertTrue(runCatching { unpack(2,0,0,0,0,2) }.isFailure)
    }
}
