package com.joeysretro.joey64.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SevenZGateTest {
    private val mb = 1024L * 1024

    @Test fun permitsFollowTheHeap() {
        assertEquals(1, SevenZGate.permitsFor(128 * mb))
        assertEquals(1, SevenZGate.permitsFor(192 * mb))   // Retroid Pocket 2S: six at a time ran out of memory
        assertEquals(2, SevenZGate.permitsFor(256 * mb))
        assertEquals(4, SevenZGate.permitsFor(512 * mb))
        assertEquals(6, SevenZGate.permitsFor(2048 * mb))
    }
}
