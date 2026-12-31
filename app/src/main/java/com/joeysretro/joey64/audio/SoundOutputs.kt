package com.joeysretro.joey64.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.reports.SoundOut
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Every sound output's id and kind ([SoundOut]'s code), and which are the device's own speaker (0: none). */
class SoundOutputsNow(val ids: IntArray, val kinds: IntArray, val speaker: Int, val speaker2: Int) {
    companion object {
        /** From [outs], each output's id and AudioDeviceInfo type. */
        fun of(outs: List<Pair<Int, Int>>): SoundOutputsNow {
            val speakers = outs.filter { it.second == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }.map { it.first }
            return SoundOutputsNow(outs.map { it.first }.toIntArray(), outs.map { SoundOut.of(it.second).code }.toIntArray(),
                speakers.getOrElse(0) { 0 }, speakers.getOrElse(1) { 0 })
        }
    }
}

/**
 * Tells the host which sound outputs there are. Android's list can take seconds while a USB or Bluetooth output comes up
 * (reports 5995-5997: the game screen stopped answering at a start), so everything that asks for it runs on [thread]: the
 * list itself, the callback for changes (Android reads the list to add one, too) and audio focus.
 */
class SoundOutputs(context: Context) {
    private val app = context.applicationContext
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val told = CountDownLatch(1)

    /** Asks for the outputs once; [ready] waits for the answer. */
    fun ask() = run("outputs") { try { tell() } finally { told.countDown() } }

    /**
     * Whether the host has them, after [ms] at most. The host's queue is shorter on the device's own speaker and is set as the
     * stream opens, so a start waits here off the main thread. Later than that the sound still plays, with the longer queue.
     */
    fun ready(ms: Long): Boolean = told.await(ms, TimeUnit.MILLISECONDS)

    /** Follows outputs coming and going until [unwatch]. */
    fun watch() = run("watch") { audio.registerAudioDeviceCallback(changes, handler) }
    fun unwatch() = run("unwatch") { audio.unregisterAudioDeviceCallback(changes) }

    /** [work] with the audio service, after what was asked for before. */
    fun run(what: String, work: (AudioManager) -> Unit) {
        handler.post { try { work(audio) } catch (e: Exception) { JLog.w("Joey64Sound", "$what: $e") } }
    }

    private fun tell() {
        val now = SoundOutputsNow.of(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.id to it.type })
        NativeBridge.setSpeakers(now.speaker, now.speaker2)
        NativeBridge.setOutputs(now.ids, now.kinds)
    }

    /** A headset or speaker connected or gone: a paused game's stream doesn't notice until it starts again. */
    private val changes = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = changed(added)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = changed(removed)
        private fun changed(devices: Array<out AudioDeviceInfo>) {
            if (!devices.any { it.isSink }) return
            try { tell() } catch (e: Exception) { JLog.w("Joey64Sound", "changed: $e") }
            NativeBridge.audioDevicesChanged()
        }
    }

    companion object {
        /** How long a start waits for [ready]. */
        const val WAIT_MS = 1_000L
        private val thread by lazy { HandlerThread("joey64-sound").apply { start() } }
        private val handler by lazy { Handler(thread.looper) }
    }
}
