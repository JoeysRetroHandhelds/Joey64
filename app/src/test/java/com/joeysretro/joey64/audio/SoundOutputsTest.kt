package com.joeysretro.joey64.audio

import android.media.AudioDeviceInfo
import com.joeysretro.joey64.reports.SoundOut
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SoundOutputsTest {
    @Test fun oneListGivesTheSpeakersAndEveryOutput() {
        val outs = listOf(7 to AudioDeviceInfo.TYPE_USB_HEADSET, 2 to AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, 3 to AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val now = SoundOutputsNow.of(outs)
        assertEquals(2, now.speaker)
        assertEquals(3, now.speaker2)
        assertArrayEquals(intArrayOf(7, 2, 3), now.ids)
        assertArrayEquals(outs.map { SoundOut.of(it.second).code }.toIntArray(), now.kinds)
    }

    @Test fun noSpeakerIsZero() {
        val now = SoundOutputsNow.of(emptyList())
        assertEquals(0, now.speaker); assertEquals(0, now.speaker2); assertEquals(0, now.ids.size)
    }

    /** Android's output list and focus can hold their caller for seconds: the game screen leaves them to SoundOutputs' thread. */
    @Test fun theGameScreenNeverAsksItself() {
        val src = File("src/main/java/com/joeysretro/joey64/MainActivity.kt").readText()
        for (call in listOf(".getDevices(", "registerAudioDeviceCallback(", "AUDIO_SERVICE) as android.media.AudioManager).abandonAudioFocusRequest"))
            assertFalse(call, call in src)
    }
}
