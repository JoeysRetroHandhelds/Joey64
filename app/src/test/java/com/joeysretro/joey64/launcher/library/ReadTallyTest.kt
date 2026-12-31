package com.joeysretro.joey64.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadTallyTest {
    @Test fun countsWhatIsBeingRead() {
        val t = ReadTally(mapOf("a" to 100L, "b" to 50L))
        assertEquals(150, t.total); assertEquals(0, t.done)
        val s = t.counted("a", ByteArray(100).inputStream())
        s.read(ByteArray(30)); s.read(); s.skip(9)
        assertEquals(40, t.done)
        t.finished("b")
        assertEquals(90, t.done)
        t.finished("a")
        assertEquals(150, t.done)
    }

    @Test fun aSecondReadDoesNotGoBack() {
        val t = ReadTally(mapOf("a" to 100L))
        t.counted("a", ByteArray(100).inputStream()).read(ByteArray(60))
        val again = t.counted("a", ByteArray(100).inputStream())
        again.read(ByteArray(10)); assertEquals(60, t.done)
        again.read(ByteArray(70)); assertEquals(80, t.done)
    }

    @Test fun neverPastTheFileAndNoTotalWithoutEverySize() {
        val t = ReadTally(mapOf("a" to 100L))
        t.reading("a") { 130 }
        assertEquals(100, t.done)
        assertEquals(0, ReadTally(mapOf("a" to 100L, "b" to 0L)).total)
    }

    @Test fun oneFileIsSaidInMegabytes() {
        val mb = 1L shl 20
        val one = Progress(0, 1, 5, 3 * mb + 9, 12 * mb + 1).oneInMegabytes()
        assertEquals(Progress(3, 13, 5, 3 * mb + 9, 12 * mb + 1, true), one)
        assertEquals(13, Progress(1, 1, 5, 12 * mb + 1, 12 * mb + 1).oneInMegabytes().done)
        val two = Progress(0, 2, 5, mb, 9 * mb)
        assertEquals(two, two.oneInMegabytes())
        val unknown = Progress(0, 1, 5)
        assertEquals(unknown, unknown.oneInMegabytes())
    }
}
