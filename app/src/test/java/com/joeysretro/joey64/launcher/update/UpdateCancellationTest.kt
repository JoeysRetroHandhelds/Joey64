package com.joeysretro.joey64.launcher.update

import com.joeysretro.joey64.launcher.update.UpdateModel.Prompt
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.coroutines.*

class UpdateCancellationTest {
    private val release = Releases.Release("1.2.3", "", "", 100)
    private val initial = Prompt.Downloading(release, 1, 0)
    private val prompt = MutableStateFlow<Prompt?>(initial)

    @Test fun lateBytesDoNotJumpTheRetry() = runBlocking {
        lateinit var progress: (Long) -> Unit
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            downloadPrompt(prompt, release, { progress = it; awaitCancellation() }) { _, _ -> fail() }
        }
        progress(20)
        assertEquals(initial.copy(bytes = 20), prompt.value)
        job.cancel()
        prompt.value = initial
        progress(90)
        job.join()
        assertEquals(initial, prompt.value)
    }

    @Test fun lateReadFailureCannotReopenCancelledPopup() = runBlocking {
        lateinit var read: Continuation<File>
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            downloadPrompt(prompt, release, { suspendCoroutine { read = it } }) { _, _ -> }
        }
        job.cancel()
        prompt.value = null
        read.resumeWithException(IOException("late"))
        job.join()
        assertNull(prompt.value)
    }

    @Test fun lateSuccessDoesNotStartInstall() = runBlocking {
        lateinit var read: Continuation<File>
        var returned = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            downloadPrompt(prompt, release, { suspendCoroutine { read = it } }) { _, _ -> fail() }
            returned = true
        }
        job.cancel()
        read.resume(File("unused"))
        job.join()
        assertFalse(returned)
    }

    @Test fun currentFailureKeepsByteCount() = runBlocking {
        assertNull(downloadPrompt(prompt, release, { it(35); throw IOException("current") }) { bytes, _ -> assertEquals(35L, bytes) })
        assertEquals(Prompt.Failed(release, 35), prompt.value)
    }
}
