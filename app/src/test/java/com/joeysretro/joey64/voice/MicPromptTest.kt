package com.joeysretro.joey64.voice

import org.junit.Assert.*
import org.junit.Test

class MicPromptTest {
    @Test fun grantAfterStartEnablesDiagnosticsOnlyOnce() {
        val prompt = MicPrompt()
        prompt.requested()
        assertFalse(prompt.ready())
        assertTrue(prompt.answered(granted = true, watching = true))
        assertTrue(prompt.ready())
        assertFalse(prompt.answered(granted = true, watching = true))
    }

    @Test fun denialOrCancellationAllowsTheExistingFirstListenWarning() {
        val prompt = MicPrompt()
        repeat(2) {
            prompt.requested()
            assertFalse(prompt.ready())
            assertFalse(prompt.answered(granted = false, watching = true))
            assertTrue(prompt.ready())
        }
    }

    @Test fun noMonitoringWhenAlreadyClosedOrNotWaiting() {
        val prompt = MicPrompt()
        assertTrue(prompt.ready())
        assertFalse(prompt.answered(granted = true, watching = true))
        prompt.requested()
        assertFalse(prompt.answered(granted = true, watching = false))
        assertTrue(prompt.ready())
    }
}
