package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A failed warm-up runs once more at the next library kick, then counts as done until the setup changes. */
class PipelineWarmupDoneTest {
    private val key = "1|parallel|auto|4|tested|ab12|28|-"
    private val uuid = "807b9603435100000000000005440000"
    private val there = { u: String -> u == uuid }
    private val gone = { _: String -> false }

    @Test fun successWithItsFileIsDone() = assertTrue(PipelineWarmup.doneLine("$key $uuid 0 3200 system,built=44", key, there))

    @Test fun successWithoutItsFileIsNot() = assertFalse(PipelineWarmup.doneLine("$key $uuid 0 3200 x", key, gone))

    @Test fun nothingToWarmIsDone() = assertTrue(PipelineWarmup.doneLine("$key none 2 0 GLideN64_picked", key, gone))

    @Test fun anotherKeyIsNot() = assertFalse(PipelineWarmup.doneLine("1|parallel|auto|2|tested|ab12|28|- $uuid 0 1 x", key, there))

    // The bug: an export that failed (-7) beside an older file of the same uuid read as done for good
    @Test fun failedExportBesideAnOldFileIsNot() = assertFalse(PipelineWarmup.doneLine("$key $uuid -7 900 x", key, there))

    // ...and a cache that couldn't be made wrote "none", which read as "nothing to warm"
    @Test fun failedWithNoUuidIsNot() = assertFalse(PipelineWarmup.doneLine("$key none -8 40 x", key, gone))

    @Test fun secondFailureIsDone() = assertTrue(PipelineWarmup.doneLine("$key none -8 40 x ${PipelineWarmup.RETRIED}", key, gone))

    @Test fun oldLinesWithoutRcKeepTheirMeaning() = assertTrue(PipelineWarmup.doneLine("$key $uuid", key, there))

    @Test fun failedBeforeOnlyForTheSameKey() {
        assertTrue(PipelineWarmup.failedBefore("$key none -8 40 x\n", key))
        assertFalse(PipelineWarmup.failedBefore("$key $uuid 0 3200 x\n", key))
        assertFalse(PipelineWarmup.failedBefore("1|parallel|auto|2|tested|ab12|28|- none -8 40 x", key))
        assertFalse(PipelineWarmup.failedBefore(null, key))
    }

    // A run on a tested GPU keeps "tested" in the Auto-ran field; the next run's key has the driver there
    @Test fun failedBeforeMatchesTheKeptTestedKey() =
        assertTrue(PipelineWarmup.failedBefore("$key none -7 40 x", "1|parallel|auto|4|system|ab12|28|-"))

    // The first game start after an install: the warm-up it kicks reads no driver yet, the next start's key has it
    private fun setup(ran: String) = "1|auto|auto|1|$ran|ab12|28|-"
    private fun keptFirst(ran: String?) = PipelineWarmup.keptKey(setup("-"), false, ran) + " $uuid 0 3200 joey64,built=98"

    @Test fun firstRunCountsOnceAutoRanItsDriver() = assertTrue(PipelineWarmup.doneLine(keptFirst("joey64"), setup("joey64"), there))

    @Test fun firstRunCountsWhileNoGameRan() = assertTrue(PipelineWarmup.doneLine(keptFirst("joey64"), setup("-"), there))

    @Test fun firstRunIsNotForAnotherDriver() = assertFalse(PipelineWarmup.doneLine(keptFirst("joey64"), setup("system"), there))

    @Test fun firstRunThatGotToNoDriverRunsAgain() = assertFalse(PipelineWarmup.doneLine(keptFirst(null), setup("joey64"), there))

    @Test fun firstRunIsNotForAnotherResolution() =
        assertFalse(PipelineWarmup.doneLine(keptFirst("joey64"), "1|auto|auto|2|joey64|ab12|28|-", there))

    @Test fun failedFirstRunIsTheSameSetupLater() =
        assertTrue(PipelineWarmup.failedBefore(PipelineWarmup.keptKey(setup("-"), false, "joey64") + " none -8 40 x", setup("joey64")))

    @Test fun keptKeyLeavesTheOtherFields() {
        assertEquals(setup("first:joey64"), PipelineWarmup.keptKey(setup("-"), false, "joey64"))
        assertEquals(setup("system"), PipelineWarmup.keptKey(setup("system"), false, "joey64"))
        assertEquals(setup("tested"), PipelineWarmup.keptKey(setup("-"), true, "joey64"))
    }
}
