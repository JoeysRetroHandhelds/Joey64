package com.joeysretro.joey64.states

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TimedOrderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir get() = File(tmp.root,"staged/fixture")
    private val older get() = File(tmp.root,"older/fixture")
    private fun put(id:Int, keep:Int) = QuitStage.replace(dir,older,keep) { next ->
        val data = byteArrayOf(id.toByte())
        QuitStage.write(next,data,data,data,id.toLong(),keep,data)
    }
    private fun ids() = QuitStage.all(dir,older).map { (_, stage) ->
        val data=stage.mem()
        assertArrayEquals(data,stage.achv())
        assertArrayEquals(data,stage.picture())
        assertArrayEquals(data,stage.vru())
        data.single().toInt()
    }

    @Test fun failedTimedSaveCannotRetireTheLastReadableAuto() {
        assertTrue(put(1,1))
        assertFalse(QuitStage.replace(dir,older,1) { next ->
            next.mkdirs()
            File(next,"mem").writeBytes(byteArrayOf(2))
            false
        })
        assertEquals(listOf(1),ids())
        assertFalse(QuitStage.replace(dir,older,1) { true })
        assertEquals(listOf(1),ids())
        assertTrue(put(3,1))
        assertEquals(listOf(3),ids())
    }

    @Test fun failedPromotionLeavesPriorHistoryReadableAndRetryCommitsNewestFirst() {
        for(i in 1..3) assertTrue(put(i,3))
        assertFalse(QuitStage.replace(dir,older,3) { next ->
            // Occupy the highest index so rotation safely refuses it.
            File(older,Int.MAX_VALUE.toString()).mkdirs()
            QuitStage.write(next,byteArrayOf(4),null,null,4L,3)
        })
        assertEquals(listOf(3,2,1),ids())
        assertTrue(File(older,Int.MAX_VALUE.toString()).delete())
        assertTrue(put(5,3))
        assertEquals(listOf(5,3,2),ids())
    }

    @Test fun cutAfterRotationKeepsEarlierRowsAndNextExitWins() {
        assertTrue(put(1,3))
        assertTrue(put(2,3))
        assertTrue(QuitStage.pushOlder(dir,older,3))
        assertEquals(listOf(2,1),ids())
        assertTrue(put(3,3))
        assertEquals(listOf(3,2,1),ids())
        assertTrue(put(4,1))
        assertEquals(listOf(4),ids())
    }

    @Test fun realWriterSerializesSlowTimerBeforeQuitWithoutClearingRecoveryEarly() {
        val game=tmp.root.name
        val recovery=File(tmp.root,"recovery").apply { writeText("untouched") }
        val started=CountDownLatch(1)
        val proceed=CountDownLatch(1)
        val done=CountDownLatch(1)
        val results=mutableListOf<Boolean>()
        GameStates.writeLater(game) {
            started.countDown()
            if (proceed.await(5,TimeUnit.SECONDS)) results.add(put(1,3))
        }
        try {
            assertTrue(started.await(5,TimeUnit.SECONDS))
            GameStates.writeLater(game) {
                try {
                    val ok=put(2,3)
                    results.add(ok)
                    if (ok) recovery.delete()
                } finally { done.countDown() }
            }
            assertFalse(done.await(50,TimeUnit.MILLISECONDS))
            assertTrue(recovery.isFile)
        } finally { proceed.countDown() }
        assertTrue(done.await(5,TimeUnit.SECONDS))
        assertEquals(listOf(true,true),results)
        assertEquals(listOf(2,1),ids())
        assertFalse(recovery.exists())
    }
}
