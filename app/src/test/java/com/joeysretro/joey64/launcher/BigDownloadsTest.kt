package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.screens.packGoesOn
import com.joeysretro.joey64.launcher.update.Releases
import com.joeysretro.joey64.launcher.update.UpdateModel
import com.joeysretro.joey64.launcher.update.closingWaits
import com.joeysretro.joey64.video.PackState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BigDownloadsTest {
    @Test fun `limited is a connection with internet that costs data`() {
        assertTrue(BigDownloads.limited(internet = true, notMetered = false, freeForNow = false))
        assertFalse(BigDownloads.limited(internet = true, notMetered = true, freeForNow = false))
        assertFalse(BigDownloads.limited(internet = true, notMetered = false, freeForNow = true))
        assertFalse(BigDownloads.limited(internet = false, notMetered = false, freeForNow = false))
    }

    @Test fun `only Wi-Fi only waits, and only on a limited connection`() {
        assertTrue(BigDownloads.waits(BigDownloadsChoice.Wifi, true))
        assertFalse(BigDownloads.waits(BigDownloadsChoice.Wifi, false))
        assertFalse(BigDownloads.waits(BigDownloadsChoice.Any, true))
    }

    private fun followed(vararg seen: Boolean?) = runBlocking { BigDownloads.followed(flowOf(*seen)).toList() }

    @Test fun `a lost connection is not Wi-Fi coming back`() {
        assertEquals(listOf(true), followed(true, null))
        assertEquals(listOf(true, false), followed(true, null, false))
        assertEquals(listOf(true), followed(true, null, true))
        assertEquals(listOf(false), followed(false, null))
        assertEquals(listOf(false, true), followed(null, true))
    }

    @Test fun `closing the update question waits only on a limited connection`() {
        val r = Releases.Release("0.4.0", "", "", 1)
        assertTrue(closingWaits(UpdateModel.Prompt.Available(r), limited = true))
        assertFalse(closingWaits(UpdateModel.Prompt.Available(r), limited = false))
        assertFalse(closingWaits(UpdateModel.Prompt.Failed(r, 5), limited = true))
        assertFalse(closingWaits(null, limited = true))
    }

    @Test fun `a broken off shader pack asks again on a limited connection`() {
        assertTrue(packGoesOn(PackState.Why.BrokeOff, limited = false, fits = true))
        assertTrue(packGoesOn(PackState.Why.Damaged, limited = false, fits = true))
        assertFalse(packGoesOn(PackState.Why.BrokeOff, limited = true, fits = true))
        assertFalse(packGoesOn(PackState.Why.BrokeOff, limited = false, fits = false))
        assertFalse(packGoesOn(null, limited = false, fits = true))
    }
}
