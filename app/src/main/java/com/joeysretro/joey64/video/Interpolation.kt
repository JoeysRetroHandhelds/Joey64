package com.joeysretro.joey64.video

import android.content.Context
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import java.io.File

/**
 * Settings › Video › Interpolation: what the picks give on this screen, GPU and game. One place for the rows' greyed
 * states and for a game's start, so both say the same. Pure but for [InterpGpu].
 */
internal object Interpolation {
    /** Why neither engine can run: the row is greyed, [value] in place of its value and [help] in the panel. */
    enum class Off(@StringRes val value: Int, @StringRes val help: Int) {
        Renderer(R.string.video_interp_off_renderer, R.string.video_interp_off_renderer_help),
        Room(R.string.video_interp_off_room, R.string.video_interp_off_room_help),
        Bfi(R.string.video_interp_off_bfi, R.string.video_interp_off_bfi_help),
        RunAhead(R.string.video_interp_off_run_ahead, R.string.video_interp_off_run_ahead_help),
        FrameSkip(R.string.video_interp_off_frame_skip, R.string.video_interp_off_frame_skip_help),
        /** Both take the 60 fps row's name (50 fps for a PAL game). */
        Fps(R.string.video_interp_off_fps, R.string.video_interp_off_fps_help),
    }

    /** Why 120 can't be picked. */
    enum class No120(@StringRes val text: Int) {
        Screen(R.string.video_bfi_needs),
        SetLower(R.string.video_interp_120_set),
        Pal(R.string.video_interp_120_pal),
        /** Our engine fills this game at 60 only ([InterpList]). */
        Game(R.string.video_interp_not_here_why),
    }

    /**
     * [target]: the rate it runs at, 60 where 120 can't be used. [fps]: this game's 60 fps setting is on, which only
     * 120 can go with. [notHere]: what this game is listed for ([InterpList]).
     */
    data class State(val off: Off?, val engine: FrameGeneration.Engine, val target: Int, val no120: No120?,
                     val lsRuns: Boolean, val lsFile: Boolean, val fps: Boolean, val notHere: Set<String> = emptySet(),
                     /** Only 60 keeps an engine from running beside the 60 fps setting: the rows stay open for 120. */
                     val fps120: Boolean = false)

    /** [lsRuns]: the GPU driver can run Lossless Scaling's shaders; [lsFile]: the player's file is added; [bfi]: black frames work on this screen. */
    fun of(v: VideoSettings, parallel: Boolean, room: Boolean, runAhead: Boolean, frameSkip: Boolean, fps: Boolean,
           pal: Boolean, lsRuns: Boolean, lsFile: Boolean, notHere: Set<String> = emptySet(), screen120: Boolean = VideoKey.screen120,
           screenAt120: Boolean = VideoKey.screenAt120, bfi: Boolean = VideoKey.bfiScreen): State {
        val never120 = when { !screen120 -> No120.Screen; !screenAt120 -> No120.SetLower; pal -> No120.Pal; else -> null }
        val no120 = never120 ?: No120.Game.takeIf { v[VideoKey.Interp] == OWN && OWN_120 in notHere }
        val target = if (v[VideoKey.InterpTo] == "120" && no120 == null) 120 else 60
        val ls = v[VideoKey.Interp] == LS
        val off = when {
            !parallel -> Off.Renderer
            room -> Off.Room
            bfi && v.on(VideoKey.Bfi) -> Off.Bfi
            runAhead -> Off.RunAhead
            frameSkip -> Off.FrameSkip
            fps && target != 120 -> Off.Fps
            else -> null
        }
        val engine = when {
            off != null || v[VideoKey.Interp] in notHere -> FrameGeneration.Engine.OFF
            ls -> if (lsRuns && lsFile) FrameGeneration.Engine.LS else FrameGeneration.Engine.OFF
            v[VideoKey.Interp] == OWN -> FrameGeneration.Engine.P2
            else -> FrameGeneration.Engine.OFF
        }
        return State(off, engine, target, no120, lsRuns, lsFile, fps, notHere, off == Off.Fps && never120 == null)
    }

    /**
     * A game's start: [now] with run-ahead as it is set, and [without], what it is should the game turn out to run without
     * run-ahead; null where that changes nothing. [of] gives the state with run-ahead on or off.
     */
    data class Start(val now: State, val without: State?) {
        /** The state it runs with. [runAhead]: still on once the game is loaded. */
        fun loaded(runAhead: Boolean) = if (runAhead) now else without ?: now
    }

    fun start(runAhead: Boolean, of: (runAhead: Boolean) -> State): Start {
        val now = of(runAhead)
        return Start(now, if (now.off == Off.RunAhead) of(false) else null)
    }

    /**
     * Whether run-ahead runs in this game, for the settings page (a start asks the core): not with a disk, a voice game, or a
     * Game Boy game ([gameBoy]) in a game that takes the Transfer Pak ([takesPak]).
     */
    fun runAheadRuns(disk: Boolean, gameCode: String?, takesPak: Boolean, gameBoy: Boolean) =
        !disk && gameCode?.takeIf { it.length >= 3 }?.substring(1, 3) !in VOICE && !(takesPak && gameBoy)

    private val VOICE = setOf("PG", "D6")

    /**
     * Lossless Scaling's largest shader group is 1024 invocations; a GPU that reports less (the Mali-G57: 512) loses
     * the device running it. It also needs Vulkan 1.3. 0 for [group]: not known, left to the game's start.
     */
    fun lsRuns(vulkan: String, group: Int): Boolean {
        val v = vulkan.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return true
        return (v[0] > 1 || (v[0] == 1 && v[1] >= 3)) && (group == 0 || group >= LS_GROUP)
    }

    /** What the host and core read, for the engine a game starts with: the set every check was run with. With [fps] the game draws 60 by itself: too heavy at 120, it goes off, not to 60.
     *  [audioLow]: Settings › Audio's Latency is Low for this game; [highRefresh]: a screen of 120 Hz or more. */
    fun env(engine: FrameGeneration.Engine, target: Int, fps: Boolean = false, audioLow: Boolean = false,
            highRefresh: Boolean = VideoKey.highRefresh): Map<String, String> = if (engine == FrameGeneration.Engine.OFF) emptyMap() else
        linkedMapOf(
            "N64_LS_ACTIVE" to if (engine == FrameGeneration.Engine.LS) "1" else "0",
            "N64_INTERP" to if (engine == FrameGeneration.Engine.P2) "1" else "0",
            "N64_INTERP_TARGET" to target.toString(),
            // Timed pacing: the extra pictures are shown on its grid. Low sound (10 ms, never grows) breaks up under it, so there it is
            // Steady (auto), as VideoApply has it without interpolation; both pictures are shown there too. Odin 3 at 120 Hz, Banjo-Kazooie
            // and Super Mario 64, to 60 and to 120: up to 68 gaps in 5 s timed, none after the start with this, every picture filled.
            "N64_SWAP_INTERVAL" to if (audioLow && highRefresh) "3" else "2",
            "N64_INTERP_NOHOLD" to "1", "N64_INTERP_AUTOHOLD" to "1", "N64_INTERP_AUTOOFF" to "1", "N64_P2_WAIT_US" to "6000",
        ).apply {
            if (engine == FrameGeneration.Engine.P2) {
                put("N64_P2_TEX_SPAN", "1")
                // Its drawing thread asks Android for a clock that has a picture done in 1.5 ms: left alone, an Odin 3 Portal ran it so low
                // that Cruis'n USA's pictures came too late and it turned itself off.
                put("N64_P2_HINT_US", "1500")
            }
            if (fps) put("N64_INTERP_ONLY120", "1")
        }

    const val OWN = "own"
    /** In a game's list: our engine at 120 only. */
    const val OWN_120 = "own120"
    const val LS = "ls"
    const val LS_GROUP = 1024
}

/**
 * The GPU driver as the last game start or pipeline warm-up found it, for the launcher, which doesn't open Vulkan. A file,
 * written whole: the warm-up is another process.
 */
internal object InterpGpu {
    private fun file(context: Context) = File(context.noBackupFilesDir, "interp-gpu")

    /** [pick]: Settings' GPU driver then (another pick's answer isn't this one's); [probe]: NativeBridge.probeVulkan's line. */
    fun remember(context: Context, pick: String, probe: String, group: Int) {
        val line = write(pick, probe, group) ?: return
        val f = file(context)
        try {
            if (f.isFile && f.readText() == line) return
            val part = File(f.path + "." + android.os.Process.myPid())
            part.writeText(line)
            if (!part.renameTo(f)) part.delete()
        } catch (_: java.io.IOException) {}
    }

    /** Whether Lossless Scaling runs on [pick], true while nothing has said. */
    fun lsRuns(context: Context, pick: String): Boolean =
        read(try { file(context).readText() } catch (_: java.io.IOException) { null }, pick)

    internal fun write(pick: String, probe: String, group: Int): String? =
        probe.split('|').getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { "$it|$group|$pick" }

    internal fun read(kept: String?, pick: String): Boolean {
        val p = kept?.split('|', limit = 3)?.takeIf { it.size == 3 && it[2] == pick } ?: return true
        return Interpolation.lsRuns(p[0], p[1].toIntOrNull() ?: 0)
    }
}
