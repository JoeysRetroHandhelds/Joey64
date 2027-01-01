package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageKeyUpsTest {
    private val queue = mutableListOf<Pair<Long, () -> Unit>>()
    private val released = mutableListOf<Pair<Int, Int>>()
    private val ups = PageKeyUps({ delay, action -> queue.add(delay to action) }, { p, code -> released.add(p to code) })

    private fun runThrough(ms: Long) {
        val ready = queue.filter { it.first <= ms }.sortedBy { it.first }
        queue.removeAll(ready)
        ready.forEach { it.second() }
    }

    @Test fun pageTouchThenCanceledUpThenRepeatKeepsTheButtonDown() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 101)
        runThrough(59)
        assertTrue(released.isEmpty())
        ups.key(21, 96)
        runThrough(60)
        assertTrue(released.isEmpty())
    }

    @Test fun returningToTheGameCanDeliverCancellationBeforeTouch() {
        ups.cancel(21, 96, 0, true, 103)
        ups.touch(false, 100)
        runThrough(0)
        assertTrue(released.isEmpty())
        ups.key(21, 96)
        runThrough(60)
        assertTrue(released.isEmpty())
    }

    @Test fun missingRepeatExpiresOnceAtSixtyEvenWithDuplicateCancellation() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 101)
        ups.cancel(21, 96, 0, false, 110)
        runThrough(59)
        assertTrue(released.isEmpty())
        runThrough(60)
        assertEquals(listOf(0 to 96), released)
        assertTrue(queue.isEmpty())
    }

    @Test fun unrelatedOrMissingTouchDoesNotWaitForRepeat() {
        ups.cancel(21, 96, 0, true, 1)
        runThrough(0)
        ups.touch(true, 100)
        ups.cancel(21, 97, 0, true, 101)
        ups.cancel(21, 98, 0, false, 150)
        runThrough(0)
        assertEquals(listOf(0 to 96, 0 to 97, 0 to 98), released)
        runThrough(60)
        assertEquals(3, released.size)
    }

    @Test fun otherDeviceAndOtherKeyCannotCancelAnExpiry() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 102)
        ups.key(22, 96)
        ups.key(21, 97)
        runThrough(60)
        assertEquals(listOf(0 to 96), released)
    }

    @Test fun realUpDisarmsTimerBeforeTheNextPress() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 101)
        ups.key(21, 96)
        ups.key(21, 96)
        runThrough(60)
        assertTrue(released.isEmpty())
    }

    @Test fun unplugReleasesOnlyThatPadImmediately() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 101)
        ups.cancel(22, 96, 1, false, 101)
        ups.unplug(22)
        assertEquals(listOf(1 to 96), released)
        runThrough(60)
        assertEquals(listOf(1 to 96, 0 to 96), released)
    }

    @Test fun pauseQuitOrMenuReleaseInvalidatesOldTimersAndTouch() {
        ups.touch(true, 100)
        ups.cancel(21, 96, 0, false, 101)
        ups.reset()
        ups.cancel(21, 96, 0, false, 102)
        runThrough(0)
        assertEquals(listOf(0 to 96), released)
        runThrough(60)
        assertEquals(1, released.size)
    }
}
