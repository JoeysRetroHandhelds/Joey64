package com.joeysretro.joey64

import kotlinx.coroutines.flow.catch
import com.joeysretro.joey64.video.Hdr
import com.joeysretro.joey64.video.TvHdr
import com.joeysretro.joey64.video.SessionPick
import com.joeysretro.joey64.video.FrameGeneration
import com.joeysretro.joey64.video.Interpolation
import com.joeysretro.joey64.video.PlayerFile

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.joeysretro.joey64.launcher.storage.openChannel
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.graphics.Color
import android.view.Gravity
import android.graphics.PixelFormat
import android.widget.TextView
import java.io.File
import androidx.compose.ui.graphics.asImageBitmap
import com.joeysretro.joey64.launcher.ingame.InGamePopup
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.states.StateSlots
import com.joeysretro.joey64.controls.TrainController
import com.joeysretro.joey64.controls.ControlsSet
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.DeviceChoice
import com.joeysretro.joey64.controls.RumbleTo
import com.joeysretro.joey64.controls.FastForwardMode
import com.joeysretro.joey64.controls.HatKeys
import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.controls.HotkeyPad
import com.joeysretro.joey64.controls.HotkeyPress
import com.joeysretro.joey64.controls.HotkeyPresses
import com.joeysretro.joey64.controls.Hotkeys
import com.joeysretro.joey64.controls.Pak
import com.joeysretro.joey64.controls.PakDb
import com.joeysretro.joey64.controls.PadDevices
import com.joeysretro.joey64.controls.PadIds
import com.joeysretro.joey64.controls.PlayerInput
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.playing
import com.joeysretro.joey64.controls.QuitTo
import com.joeysretro.joey64.controls.SlowMode

class MainActivity : Activity(), SurfaceHolder.Callback2 {

    private var started = false


    /** This instance only hands its game over (switchGame): it must not touch the native side. */
    @Volatile private var switching = false
    private val mine get() = folderReserved && !switching && (owner == null || owner === this)

    private fun hasRom(i: Intent?) = i?.data != null || (devBuild && i?.getStringExtra("rom") != null) || i?.getStringExtra(EXTRA_ROM_PATH) != null

    /**
     * Debug builds only: the adb switches (--es env/opts/cheats/driver/renderer/rom, --ez sharp/sharp2/nocap,
     * test.z64). This activity takes ROMs from other apps, and those must not set the process environment, core
     * options or cheats of a release build (code audit 2026-11-07).
     */
    private val devBuild get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private fun devString(name: String): String? = if (devBuild) intent?.getStringExtra(name) else null

    /**
     * This start came from Joey64 itself: through the non-exported [GAME_START] alias (the library, switchGame, a settings
     * restart), or a debug build (adb). Other apps can send this exported activity a ROM, but not the launcher's extras:
     * a room with a router port mapping, a server to join, the MD5, a state to load, a cartridge URI or a save name
     * (code audit 3, H9).
     */
    private val fromJoey64 get() = devBuild || intent?.component?.className == GAME_START
    /** One of the launcher's own extras ([LAUNCHER_EXTRAS]), only from a start [fromJoey64]. */
    /**
     * This play is in a netplay room (the room's env, set in onCreate before anything reads it). 2026-11-15:
     * netplay doesn't touch save states, nothing created or loaded: no quit save, recovery state, state-request
     * ring or start load, and an older recovery state of the game is left as it is. The menu, hotkeys and touch
     * buttons refuse saves and loads already ([netBlocked]); the host refuses loads and rewind.
     */
    private var roomPlay = false
    /** The GPU setupGpu found (GpuRules.familyKey), for the room's rollback ([com.joeysretro.joey64.netplay.RollbackCap]). */
    private var gpuFamilyKey: String? = null

    private fun launcherString(name: String): String? = if (fromJoey64) intent?.getStringExtra(name) else null
    private fun launcherBool(name: String): Boolean = fromJoey64 && intent?.getBooleanExtra(name, false) == true

    /**
     * The extras to carry into the next start (switchGame, a settings restart), which goes through [GAME_START] and is
     * trusted: a start from another app loses the launcher's extras here, or they'd be trusted on the way.
     */
    private fun carriedExtras(): Bundle? = try {
        intent?.extras?.let { b -> Bundle(b).apply { if (!fromJoey64) LAUNCHER_EXTRAS.forEach { remove(it) } } }
    } catch (e: RuntimeException) {
        // A bad parcel from another app (BadParcelableException and the like): carry nothing.
        JLog.w(TAG, "can't read the start's extras: $e"); null
    }

    /**
     * The step this start draws at on parallel-RDP, before the GPU's cap ([ResStep.atStart][com.joeysretro.joey64.video.ResStep.Companion.atStart]): Auto's
     * driver and what else goes by resolution are picked by it, not by the saved one.
     */
    private fun startStep(): com.joeysretro.joey64.video.ResStep =
        com.joeysretro.joey64.video.ResStep.atStart(video.step,
            devString("opts")?.split(',')?.map { it.split('=', limit = 2) }?.firstOrNull { it.size == 2 && it[0].trim() == UPSCALE_KEY }
                ?.let { com.joeysretro.joey64.video.ResStep.of(it[1]) },
            roomPlay, sourceSizeShader)
    /** Whether the shader resolution choice forces parallel-RDP to draw at 1x instead of the chosen resolution. */
    private val sourceSizeShader by lazy {
        !video.step.native && devString("renderer") != "gliden64" && video[com.joeysretro.joey64.video.VideoKey.Renderer] != "gliden64" &&
            com.joeysretro.joey64.video.SlangStore(this).wantsNative(video, com.joeysretro.joey64.video.PictureStore(this))
    }
    private fun devFlag(name: String): Boolean = devBuild && intent?.getBooleanExtra(name, false) == true

    /** A save name as a file name only: a "/" or ".." in one handed over put the save outside saves/. */
    private fun cleanSaveName(name: String) = name.replace('/', '_').replace('\\', '_').let { if (it == "." || it == "..") "_" else it }

    /**
     * The ROM switchGame or a settings restart handed over (EXTRA_ROM_PATH, EXTRA_SAVE_NAME). Other apps can send
     * these extras too, so a release build takes only a ROM in Joey64's own cache, where both unpack it.
     */
    private fun handedRom(): Pair<String, String>? {
        val path = launcherString(EXTRA_ROM_PATH) ?: return null
        if (!devBuild) {
            val cache = cacheDir.canonicalFile.path + File.separator
            val f = try { File(path).canonicalFile.path } catch (e: java.io.IOException) { null }
            if (f == null || !f.startsWith(cache)) { JLog.e(TAG, "handed ROM outside Joey64's cache, not loaded: $path"); return null }
        }
        if (!File(path).isFile) { JLog.e(TAG, "handed ROM is gone, not loaded: $path"); return null }
        return path to cleanSaveName(launcherString(EXTRA_SAVE_NAME) ?: "")
    }

    // English plurals and digits where the app has no translation for the device's language (AppLanguage, issue #10).
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.joeysretro.joey64.launcher.text.AppLanguage.apply(this, base)
    }

    private var folderReserved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        com.joeysretro.joey64.video.ScreenRefresh.update(this)
        super.onCreate(savedInstanceState)
        com.joeysretro.joey64.video.HdrUpgrade.start(this)
        folderReserved = com.joeysretro.joey64.launcher.storage.DataFolderMove.openGame()
        if (!folderReserved) {
            android.widget.Toast.makeText(this, R.string.saves_move_wait, android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val firstLaunch = rg353pRenderer.fresh(savedInstanceState != null)
        // Overlap the provider process starting with the normal activity setup.
        // Its callback runs on the main looper, after onCreate returns.
        val restored = savedInstanceState != null
        val fetching = !gameLoaded && owner == null && intent?.data != null && launcherString(EXTRA_ROM_PATH) == null
        if (fetching) withSource { readStart(firstLaunch, restored) }
        LogFiles.start(this, intent)
        Controllers.init(this)
        // The pause menu's Game settings lists only this GPU family's drivers too (VideoChoices.driversFor).
        com.joeysretro.joey64.video.VideoChoices.gpuFamily = com.joeysretro.joey64.video.VideoChoices.familyOf(this)
        // GammaOS Nano still holds the screens: nothing drawn here would show (2026-12-06).
        if (GammaOsNano.holdsScreens()) { JLog.w(TAG, GammaOsNano.WHY); finish(); return }
        if (gameLoaded && hasRom(intent)) {
            switching = true
            lookupClaim.acquire() // before the wait: a stuck core's own end doesn't take the process from this start
            // A start before this one that still reads its file ends here, before this one reads: they share the ROM cache.
            // So does a restart for settings that waits for its core ([stopThenRestart]).
            switchTurn.begin(this) { it.isFinishing || it.isDestroyed }?.let { old ->
                JLog.i(TAG, "a newer start: the one still getting its game ready is given up")
                old.startRead.cancel()
                old.lookup?.cancel()
                old.lookupClaim.cancel()
                old.keepRecovery = true // the newer one decides, once its game is there
                if (old.folderPickedInSwitch != null) old.finishActivity(REQ_FILE_FOLDER)
                old.finish()
            }
            afterLauncherSaved {
                if (isDestroyed || isFinishing || startRead.cancelled) lookupClaim.cancel()
                else withSource {
                    lookupClaim.handOver()
                    switchGame()
                }
            }
            return
        }
        if (savedInstanceState == null && fromJoey64) endsAtPicture.take(try { intent?.getStringArrayExtra(EXTRA_ENDS_AT_PICTURE) } catch (e: RuntimeException) { null })
        // A start with no ROM while a game is up (another app starting this exported screen bare): the setup below
        // would reload the core under the running game and end it with no quit save (code audit 4, A-H1, Thor). This
        // instance closes at once, so the game's own instance comes back to the front, untouched.
        if (owner != null) { JLog.w(TAG, "a start with no ROM while a game runs: ignored"); finish(); return }
        // A game screen from an earlier start that hasn't started its game, at Pick where to start, on the Preparing card or
        // still getting its files (a frontend's Ocarina, Home, then its Paper Mario): this start replaces it. Left there,
        // Back on this one's picker showed the older game's picker under it, and Back again closed Joey64 (2026-12-14); on
        // the Preparing card it went on waiting and could load its game in the process this one uses. Closed as switchGame
        // closes one: no core stop from its onDestroy (this start's core is loaded by then), its recovery state kept.
        if (hasRom(intent)) {
            notStartedYet?.takeIf { it !== this && !it.started }?.let { old ->
                JLog.i(TAG, "a new start replaces the game screen that hasn't started its game yet${if (old.pickingStart) " (at Pick where to start)" else ""}")
                old.switching = true; old.keepRecovery = true; old.pickingStart = false; old.finish()
            }
            notStartedYet = this
        }
        // Render straight into the activity's window, like RetroArch's NativeActivity, not a SurfaceView:
        // Qualcomm's frame pacing library (libpenguin, vendor.perf.framepacing) hooks SurfaceView layers of
        // games and runs a 120 Hz vsync loop in our process (Duo: ~17 ms of CPU a second). The window's
        // views no longer draw, so the FPS counter is its own panel window (showFpsCounter).
        window.takeSurface(this)
        if (!fetching) withSource { readStart(firstLaunch, restored) }
    }

    private fun readStart(firstLaunch: Boolean, restored: Boolean) {
        val app = applicationContext
        val name = earlySaveName()
        gameIo.execute {
            if (startRead.cancelled) return@execute
            val closed = restored && closedUnderLibrary()
            val files = if (closed) null else try { StartFiles(app, name) }
            catch (e: Exception) { JLog.e(TAG, "start settings: $e"); null }
            runOnUiThread {
                if (isFinishing || isDestroyed || startRead.cancelled) return@runOnUiThread
                when {
                    closed -> {
                        JLog.i(TAG, "closed in the background: back to the library, which asks about the state from then")
                        finish()
                    }
                    files == null -> notStarted(cart = false, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
                    else -> startTurn.whenResumed(resumed) {
                        if (!isFinishing && !isDestroyed && !startRead.cancelled) createGame(firstLaunch, files)
                    }
                }
            }
        }
    }

    // A start owns its metadata. A second VIEW normally gets a new activity.
    // A frontend may also request SINGLE_TOP while the first lookup is outstanding.
    override fun onNewIntent(next: Intent) {
        super.onNewIntent(next)
        val trusted = next.component?.packageName == packageName && next.component?.className == GAME_START
        if (next.data == null && !(trusted && hasRom(next))) return
        val fresh = Intent(this, MainActivity::class.java).setAction(next.action).setDataAndType(next.data, next.type)
        GameSource.forwardRead(next.flags, next.clipData) { read, clip ->
            fresh.addFlags(read)
            fresh.clipData = clip
        }
        if (trusted) {
            fresh.component = next.component
            fresh.putExtras(next)
        }
        startActivity(fresh)
    }

    private var source: GameSource? = null
    private var lookup: GameSource.Lookup? = null
    private val lookupClaim = lateClose.LookupClaim()
    private var gameReady = false
    private val waitingForSource = Runnable {
        if (lookup != null && !isDestroyed && !isFinishing && overlay?.screen == null) {
            (overlay ?: newOverlay().also { overlay = it }).screen =
                com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading(launcherString(EXTRA_TITLE).orEmpty(), null)
        }
    }

    private fun withSource(ready: () -> Unit) {
        fun proceed() {
            startName = resolveStartName()
            ready()
        }
        val uri = intent?.data
        if (uri == null || launcherString(EXTRA_ROM_PATH) != null) {
            proceed()
            return
        }
        val request = GameSource.Lookup { result ->
            fpsHandler.removeCallbacks(waitingForSource)
            lookup = null
            if (isFinishing || isDestroyed || startRead.cancelled) {
                lookupClaim.cancel()
                return@Lookup
            }
            if (result == null) {
                lookupClaim.cancel()
                notStarted(cart = false, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
                return@Lookup
            }
            source = result
            if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading) overlay?.screen = null
            proceed()
        }
        lookup = request
        fpsHandler.postDelayed(waitingForSource, GameRead.SHOW_AFTER_MS)
        request.start(applicationContext, uri)
    }

    private var globalAtStart = com.joeysretro.joey64.video.VideoSettings.DEFAULTS
    private var touchAtStart: com.joeysretro.joey64.touch.TouchSettings? = null

    private fun createGame(firstLaunch: Boolean, files: StartFiles) {
        globalAtStart = files.global
        touchAtStart = files.touch
        // Quit saves a process ended before they were in the data folder (switchGame) go in now, behind the game.
        GameStates.commitAllLater(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Dev check (2026-11-05 recheck): whether this device offers sustained performance mode (checked before only on the Flip and Portal)
        JLog.w(TAG, "sustained performance mode supported: " +
            (getSystemService(POWER_SERVICE) as android.os.PowerManager).isSustainedPerformanceModeSupported)
        emuAtStart = files.emulation
        video = files.video
        videoAtStart = video
        applyWindowVideo(files.orientation)
        startHdr()
        startOtherScreen()
        // Fill the camera cutout Off: the cutout's insets as they come (a fold, a turn) go to the host (updateSafeArea).
        window.decorView.setOnApplyWindowInsetsListener { v, insets ->
            updateSafeArea(insets.displayCutout)
            v.onApplyWindowInsets(insets)
        }
        hideSystemBars()
        requestUnbufferedJoystick(late = false)
        registerDebugStick()

        // A pipeline warm-up still running (video/PipelineWarmup, :warm): when it builds for this start's setup the game
        // waits for it before loading (launch handoff, warmGate); otherwise it ends and the game builds what it needs itself.
        // A netplay room's start never waits for one and starts none (warmSameSetup, ownSetup): the other players would wait too.
        roomPlay = com.joeysretro.joey64.video.PipelineWarmup.roomStart(launcherString(EXTRA_NETPLAY_HOST), launcherString(EXTRA_NETPLAY_JOIN), devString("env"))
        val ruleDriver = warmRuleDriver()
        // Smooth start (CX-1220-027/031): a rule game started during the main warm-up waits for its own driver's warm-up
        // on the Preparing card instead of loading at once and compiling in its first seconds: the main one stops at its
        // checkpoint as before, then the second-driver warm-up is started and waited for (warmSecondGate).
        val mainBefore = com.joeysretro.joey64.video.PipelineWarmup.running(this)
        if (ruleDriver != null && warmSameSetup() && mainBefore != null &&
            com.joeysretro.joey64.video.PipelineWarmup.running(this, second = true) == null &&
            !com.joeysretro.joey64.video.PipelineWarmup.done(this, com.joeysretro.joey64.video.PipelineWarmup.secondKey(this), second = true)) {
            warmSecondFor = ruleDriver; warmSecondMain = mainBefore
            JLog.i(TAG, "launch handoff: smooth start: the game's rule runs $ruleDriver; the main warm-up stops at its checkpoint, then the $ruleDriver warm-up is waited for")
        }
        warmKey = com.joeysretro.joey64.video.PipelineWarmup.key(this)
        warmWait = com.joeysretro.joey64.video.PipelineWarmup.handoff(this, warmSameSetup(), ruleDriver, ownSetup(pack = false), warmKey) { old, stopping -> warmReplace(old, stopping, ruleDriver) }
        warmHandedOff = true
        // The library's run has every game's lists in it: this start needs only its own ([warmNarrow]). A start from another
        // app says no header: what this game's last play kept of it, else the unpacked ROM's ([warmGate]).
        warmTarget = (launcherString(EXTRA_HEADER_KEY) ?: com.joeysretro.joey64.video.HeldShape.Game.of(heldGames.getString(earlySaveName() ?: "", null))?.headerKey)
            ?.let { com.joeysretro.joey64.video.PipelineRecords.target(this, com.joeysretro.joey64.video.PipelineRecords.gameKey(it)) }
        if (warmTarget != null) warmNarrow()
        // A start that didn't come through the library (a frontend, a shortcut) never had the library's kick: when the main
        // warm-up hasn't run for this build and driver, nothing is warming and it builds for this start's setup, it is
        // started here and waited for as a running one is (warmKickGate). N64_WARM_KICK=0 in --es env: not started.
        if (warmWait == null && warmSecondFor == null && warmStale == null && !warmOwnDone && devString("env")?.split(',')?.any { it.trim() == "N64_WARM_KICK=0" } != true && warmSameSetup() &&
            com.joeysretro.joey64.video.PipelineWarmup.running(this) == null &&
            com.joeysretro.joey64.video.PipelineWarmup.running(this, second = true) == null &&
            (if (ruleDriver == null) !warmDone() else {
                // A rule game: its driver's warm-up is the one this start can use (the main one runs at the next library kick).
                com.joeysretro.joey64.video.PipelineWarmup.noteRuleGame(this, launcherString(EXTRA_MD5))
                !com.joeysretro.joey64.video.PipelineWarmup.done(this, com.joeysretro.joey64.video.PipelineWarmup.secondKey(this), second = true)
            })) {
            if (ruleDriver == null) {
                if (warmTarget != null || com.joeysretro.joey64.video.PipelineRecords.readWanted(this).isEmpty())
                    com.joeysretro.joey64.video.PipelineWarmup.kick(applicationContext, target = warmTarget)
                else warmTargetLate = true // which lists are this game's is known once it's unpacked
                warmKickAt = android.os.SystemClock.elapsedRealtime()
            } else {
                com.joeysretro.joey64.video.PipelineWarmup.kickSecond(applicationContext)
                warmSecondFor = ruleDriver; warmSecondKickAt = android.os.SystemClock.elapsedRealtime()
            }
            warmKicked(second = ruleDriver != null)
            JLog.i(TAG, "launch handoff: the ${if (ruleDriver == null) "main" else "$ruleDriver (this game's rule)"} warm-up hasn't run for this setup; started it for this start${if (warmRefusedMs == com.joeysretro.joey64.video.PipelineWarmup.KICK_AGAIN_MS) " (refused last time: $warmRefusedMs ms to show)" else ""}")
        }
        if (warmWait != null || warmKickAt != 0L || warmSecondFor != null || warmStale != null) warmBoost(true)
        warmAfterUpdate = firstStartSinceUpdate()
        if (warmWait != null) JLog.i(TAG, "launch handoff: the pipeline ${if (warmWait!!.second) "second-driver " else ""}warm-up is running (${warmWait!!.driver} ${warmWait!!.scale}x, ${warmWait!!.built} of ${warmWait!!.queued}): the game loads when it ends; card text: ${if (warmAfterUpdate) "update" else "import"}")
        // The bundled core (devtools/bundle-core.sh); older test builds still carry it under upstream's file names.
        val coreFile = files.core
        val sys = files.system
        val saves = files.saves

        // Netplay (Play together, 2026-11-10): the room's extras, as the environment the host and core read. A game screen
        // runs in the launcher's process, and the host sets N64_NETPLAY itself when it opens a room, so a game without the
        // extras clears them first: one netplay game must never make the next one a netplay game.
        for (k in NETPLAY_ENV) android.system.Os.unsetenv(k)
        // Only from the library (fromJoey64): another app must not open a room on this device or point it at a server.
        launcherString(EXTRA_NETPLAY_HOST)?.let { android.system.Os.setenv("N64_NETPLAY_SERVE", it, true) }
        launcherString(EXTRA_NETPLAY_JOIN)?.let { android.system.Os.setenv("N64_NETPLAY", it, true) }
        launcherString(EXTRA_NETPLAY_NAME)?.let { android.system.Os.setenv("N64_NETPLAY_NAME", it, true) }
        launcherString(EXTRA_NETPLAY_KEYS)?.let { android.system.Os.setenv("N64_NETPLAY_KEYS", it, true) }
        launcherString(EXTRA_NETPLAY_KEY)?.let { android.system.Os.setenv("N64_NETPLAY_KEY", it, true) }
        // The last start's settings (frame pacing, run-ahead, frame skip, thermal fallback) go first. A guard only:
        // each game already gets a fresh process (release audit 0.2.7 found no game whose settings carried over),
        // but a game screen started again in the same process must not keep the previous start's values
        for (k in settingsEnvKeys) android.system.Os.unsetenv(k)
        settingsEnvKeys.clear()
        // Dev: --es env "PARALLEL_RDP_UBERSHADER=1,KEY=value" (process environment, read by the core).
        // Set before setupGpu: the driver hooks (N64_KGSL_PRIO) read it while the custom driver loads
        devString("env")?.split(',')?.forEach { kv ->
            val (k, v) = kv.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            android.system.Os.setenv(k.trim(), v.trim(), true)
        }
        roomPlay = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
        if (roomPlay) JLog.i(TAG, "netplay: no save states in a room (none written, loaded or cleared)")
        // The per-device switches the driver reads as it loads (GpuRules.beforeDriver: the Odin 3's KGSL priority).
        applyGpuSettings(GpuRules.beforeDriver(Build.MODEL))
        // Frame pacing (Settings › Video), Thermal fallback and Run-ahead (Settings › Emulation) are read by the host
        // from the environment; --es env wins.
        val audioLow = files.audioLow
        for ((k, v) in com.joeysretro.joey64.video.VideoApply.of(video, true, audioLow = audioLow).env +com.joeysretro.joey64.emulation.EmuApply.of(emuAtStart, true, room = roomPlay).env)
            if (android.system.Os.getenv(k) == null) {
                android.system.Os.setenv(k, v, true)
                settingsEnvKeys.add(k)
            }
        // Driver and renderer by GPU (setupGpu), or Settings › Video's choice. Override with: am start ... --es renderer parallel|gliden64
        beginEvidence(knownMd5())
        session?.action("driver")
        val renderer = setupGpu(files)
        // The trial's driver can't work here: the game screen is starting again with the next one.
        if (trialRestarting) return
        // Dev: --es restart_test <any>: starts again once as after a driver that doesn't load ("alone": without the library).
        devString("restart_test")?.let { how ->
            intent.removeExtra("restart_test"); JLog.i(TAG, "restart test $how")
            trialRestarting = true; plannedRestart("trial", "load"); finish()
            if (how == "alone") RestartActivity.restart(this, trialNextStart()) else trialRestart()
            return
        }
        parallel = renderer == "parallel"
        val tvWindow = hdrTv
        if (tvWindow != null) gameDisplay?.on?.let { moveHdr(true, tvWindow, it) }
        else applyHdr() // the drawing is parallel-RDP's only
        NativeBridge.setRenderer(renderer == "parallel")
        onScreen = files.onScreen
        overlay?.onScreen = onScreen
        // Settings > About shows the renderer the last game started with (the launcher can't probe Vulkan itself).
        getSharedPreferences("device", MODE_PRIVATE).edit().putString("renderer", renderer).apply()
        // The switches that differ by GPU (early acquire, single-threaded commands, lazy RDP worker, compile thread,
        // smoother timing, parallel-RDP synchronous): one table, GpuRules.settings, with the reasons. --es env/opts win.
        // joey64-data's switches.json can change a switch here for this GPU without a release (GpuSwitches).
        val cpuinfo = files.cpuInfo
        applyGpuSettings(GpuSwitches.apply(GpuRules.settings(gpuFamily, GpuRules.littleCoresOnly(cpuinfo),
            GammaOsNano.prop("ro.board.platform"), com.joeysretro.joey64.video.VideoKey.refreshRate, startStep().whole,
            GpuRules.equalCores(cpuinfo), bundledDriverInUse == GpuRules.Driver.MALISX2)
            .let { if (trialInfo?.fellInPlay == true) GpuRules.withoutTiles(it) else it }, GpuSwitches.cached(this), gpuFamily))
        // Settings › Emulation's Overclock popup says what Auto gives here: smoother timing on this device or not.
        getSharedPreferences("device", MODE_PRIVATE).edit().putBoolean("smoother", android.system.Os.getenv("N64_SMOOTHER") == "1").apply()
        // Settings › Video: resolution and the N64 video filters (core options), the picture's shape, integer
        // scaling, black frames, colour and sharpening. The dev switches below still win.
        // A netplay room renders at 1x whatever is asked (the host answers the core so, 2026-11-10): the stats
        // overlay says 1x there.
        val room1x = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
        // A RetroArch preset whose first pass takes the source size gets the game at native 1x
        // (2026-12-06); the Resolution row says so while one is on. Read at start, as Resolution is.
        val slangNative = renderer == "parallel" && !room1x && sourceSizeShader
        slangNativeAtStart = slangNative
        if (slangNative) JLog.i(TAG, "shader: drawing at native 1x for ${video[com.joeysretro.joey64.video.VideoKey.Shader]}")
        val native1x = room1x || slangNative
        val vApply = com.joeysretro.joey64.video.VideoApply.of(video, renderer == "parallel")
        for ((k, v) in vApply.coreOptions) NativeBridge.setOption(k, if (slangNative && k == UPSCALE_KEY) "1x" else capUpscaling(k, v))
        // The stats overlay's "parallel-RDP 2x" (after the Duo's cap; a dev --es opts upscale isn't shown).
        statsRenderer = if (renderer == "parallel") "parallel-RDP " + (if (native1x) "1x" else upscaleLabel(capUpscaling("mupen64plus-parallel-rdp-upscaling",
            vApply.coreOptions["mupen64plus-parallel-rdp-upscaling"] ?: "1x"))) else "GLideN64 " + (if (room1x) "1" else vApply.coreOptions["mupen64plus-EnableNativeResFactor"] ?: "1") + "x"
        if (renderer == "parallel") playUpscale = if (native1x) "1x" else capUpscaling(UPSCALE_KEY, vApply.coreOptions[UPSCALE_KEY] ?: "1x")
        if (renderer == "parallel" && !native1x) resolutionNote(com.joeysretro.joey64.video.ResStep.of(vApply.coreOptions[UPSCALE_KEY]))
        // The game's own Crop edges (Smash 4 lines) from the library's header code, so the held picture goes up cut as the
        // game will be: it came from the ROM in launchGame, after the picture was placed, and Continue zoomed in a little
        // as the crop arrived (2026-11-22, Thor: cut [12, 3, 10, 6] then [28, 15, 26, 18] 170 ms later).
        gameCode = com.joeysretro.joey64.video.GameCrop.keyOf(launcherString(EXTRA_GAME_CODE), launcherString(EXTRA_MD5))
        applyVideoDisplay()
        applyPicture()
        devSharp = devFlag("sharp2") || devFlag("sharp")
        // Sharp display (opt-in; the native look stays the default): the VI's anti-aliasing and bilinear
        // blur off, and a sharp-bilinear final scale. Dev: --ez sharp true, until the settings screen exists.
        // --ez sharp2 true (experiment, 2026-11-05): Sharp plus the VI dither filter off. That filter blurs the
        // games' dither pattern away and is most of the native softness (Flip screenshots: edge contrast +28% with it
        // off, +9% for VI AA off); the price is the dither grain showing on flat surfaces.
        val sharp2 = devFlag("sharp2")
        if (sharp2 || devFlag("sharp")) {
            NativeBridge.setOption("mupen64plus-parallel-rdp-vi-aa", "False")
            NativeBridge.setOption("mupen64plus-parallel-rdp-vi-bilinear", "False")
            if (sharp2) NativeBridge.setOption("mupen64plus-parallel-rdp-dither-filter", "False")
            NativeBridge.setSharp(true)
        }
        // Dev: --es opts "mupen64plus-parallel-rdp-synchronous=False,key=value"
        devString("opts")?.split(',')?.forEach { kv ->
            val (k, v) = kv.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            NativeBridge.setOption(k.trim(), capUpscaling(k.trim(), v.trim()))
            // The overlay says the resolution this start runs at, not the saved one (it said 1x on 2x bench starts).
            if (k.trim() == UPSCALE_KEY && parallel && !room1x) {
                val up = capUpscaling(UPSCALE_KEY, v.trim())
                statsRenderer = "parallel-RDP ${upscaleLabel(up)}"; playUpscale = up
            }
        }
        speedMeter = GpuSpeed.Meter(playUpscale)
        rg353pEligible.set(rg353pRenderer.eligible(firstLaunch,
            video[com.joeysretro.joey64.video.VideoKey.Resolution], vApply.coreOptions[UPSCALE_KEY], playUpscale,
            parallel && !native1x && !roomPlay))
        // Dev: --es cheats "D11E3184 2881,811E3184 2001;<next cheat>"
        devString("cheats")?.split(';')?.filter { it.isNotBlank() }?.forEach { NativeBridge.addCheat(it) }
        session?.action("core")
        if (!NativeBridge.loadCore(coreFile.absolutePath, sys.absolutePath, saves.absolutePath)) {
            session?.note("reason", "load")
            JLog.e(TAG, "Core failed to load: $coreFile"); finish(); return
        }
        // The window can attach while its provider is still working. Use only
        // the live holder and its latest size, after the core is ready.
        gameReady = true
        if (window.decorView.isAttachedToWindow && stats == null) makeStats()
        if (resumed) resumeGame()
        if (gameDisplay?.on == null) ownHolder?.let { holder ->
            surfaceIs(holder)
            if (ownW > 0 && ownH > 0) surfaceSize(holder, ownW, ownH)
        }
    }

    // ---- Stats overlay (Settings › On screen, mockup 2026-11-07) ---------------------------
    private val fpsHandler = Handler(Looper.getMainLooper())
    private var stats: StatsOverlay? = null
    private val batteryWatch by lazy { com.joeysretro.joey64.onscreen.BatteryWatch(applicationContext) { NativeBridge.framesRun().toLong() } }
    private val onScreenStore by lazy { com.joeysretro.joey64.onscreen.OnScreenStore(this) }
    private var onScreen = com.joeysretro.joey64.onscreen.OnScreen()
    private var statsDriver = ""
    /** [statsDriver] as the stats overlay says it (the reports keep the English). */
    private var statsDriverShown = ""
    private var statsRenderer = ""

    // Android batches joystick moves (sticks, hat D-pads, analog triggers) to the next frame:
    // Odin 2 Portal 10 ms -> 0.5 ms from event to dispatch. Requested on the decor view because
    // only the focused-view chain counts and nothing here takes focus. The window (ViewRootImpl) only
    // takes the request when it is made while the decor view is attached: made in onCreate alone, the
    // Flip (Android 11) never got it (dumpsys: mUnbufferedInputSource=0; the Portal showed 10). So it
    // is made again once attached and on every focus gain (a focus change recomputes it). The same
    // value twice is ignored by View, hence NONE first.
    private fun requestUnbufferedJoystick(late: Boolean = true) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // Default since 2026-11-06 (Flip, unbuf.sh: stick moves 15.5 -> 1.6 ms, window source 0 -> 10; compat 82/82).
        // N64_UNBUF_LATE=0 goes back to the onCreate request alone.
        if (late && android.system.Os.getenv("N64_UNBUF_LATE") == "0") return
        val decor = window.decorView
        decor.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE)
        decor.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_JOYSTICK)
    }

    // Dev (--es env N64_INPUT_LAT=1): every 5 s, how long joystick moves and key presses took from
    // the kernel event to our dispatch (uptime ms), and how many moves came batched (with history).
    private val inputLat by lazy { android.system.Os.getenv("N64_INPUT_LAT") == "1" } // env is set in onCreate
    private var latStart = 0L
    private var latMoves = 0; private var latMoveSum = 0L; private var latMoveMax = 0L; private var latBatched = 0
    private var latKeys = 0; private var latKeySum = 0L; private var latKeyMax = 0L
    private fun noteInputLat(eventTime: Long, key: Boolean, history: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        val d = now - eventTime
        if (key) { latKeys++; latKeySum += d; latKeyMax = maxOf(latKeyMax, d) }
        else { latMoves++; latMoveSum += d; latMoveMax = maxOf(latMoveMax, d); if (history > 0) latBatched++ }
        if (latStart == 0L) latStart = now
        if (now - latStart < 5000) return
        JLog.e(TAG, "input lat: moves $latMoves mean " + "%.1f".format(latMoveSum.toDouble() / maxOf(latMoves, 1)) +
            " max $latMoveMax ms batched $latBatched; keys $latKeys mean " +
            "%.1f".format(latKeySum.toDouble() / maxOf(latKeys, 1)) + " max $latKeyMax ms")
        latStart = now
        latMoves = 0; latMoveSum = 0; latMoveMax = 0; latBatched = 0; latKeys = 0; latKeySum = 0; latKeyMax = 0
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestUnbufferedJoystick()
        if (!gameReady || stats != null || destroyed) return
        makeStats()
    }

    private val statsPlace = com.joeysretro.joey64.video.OtherScreen.StatsPlace()
    /** The screen the game went to, when the stats belong there: a TV, or the second screen while a separate controller plays. */
    private fun statsWindow() = otherWindow?.takeIf { it !== statsRefused && com.joeysretro.joey64.video.OtherScreen.statsThere(tv = !it.builtIn, statsPlace) }
    private var statsOn: com.joeysretro.joey64.video.OtherWindow? = null
    /** A window the stats couldn't be placed on (its screen was going): they are on the device until there is another. */
    private var statsRefused: com.joeysretro.joey64.video.OtherWindow? = null
    /** After a press and when the menu closes: the stats go where the player looks. Not under an open menu. */
    private fun followStats() { if (stats != null && !destroyed && !menuOpen && statsWindow() !== statsOn) makeStats() }

    /** The stats, over the game or on the other screen ([statsWindow]). */
    private fun makeStats() {
        stats?.destroy()
        val there = statsWindow()
        statsOn = there
        stats = StatsOverlay(this, there?.windows ?: windowManager, there).also {
            it.device = statsDevice()
            it.driver = statsDriverShown
            it.renderer = statsRenderer
            it.game = ::statsGame
            it.sideBar = ::statsSideBar
            it.texPack = { livePack?.counts() }
            it.batteryNow = batteryWatch::now
            it.gone = { fpsHandler.post { if (!destroyed && there != null && statsOn === there) { statsRefused = there; makeStats() } } }
            it.apply(onScreen)
            if (resumed) it.start()
        }
    }

    /**
     * The stats overlay's THIS GAME (stats mockup 2, 2026-11-10): the settings that change how this play runs,
     * only those not at their default, as they are now (the Upscale and shader hotkeys included).
     */
    private fun statsGame(): List<com.joeysretro.joey64.onscreen.GameSetting> {
        val out = ArrayList<com.joeysretro.joey64.onscreen.GameSetting>()
        val w = com.joeysretro.joey64.launcher.text.ContextWords(this)
        fun add(name: Int, value: String) { out += com.joeysretro.joey64.onscreen.GameSetting(w.get(name), value, key = w.get(name)) }
        val inRoom = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
        val res = if (inRoom) "1x" else if (parallel) upscaleLabel(playUpscale ?: "1x") else "${video.step.whole}x"
        if (res != "1x") out += com.joeysretro.joey64.onscreen.GameSetting(w.get(R.string.stats_game_resolution), res, key = com.joeysretro.joey64.onscreen.GameSetting.RESOLUTION)
        // Run-ahead: Settings › Emulation's, or --es env N64_RUNAHEAD (libretro_host.cpp: 1-4, off in a netplay room).
        val ahead = android.system.Os.getenv("N64_RUNAHEAD")?.toIntOrNull()?.coerceIn(0, 4) ?: 0
        if (ahead > 0 && !inRoom) add(R.string.stats_game_run_ahead, "$ahead")
        // Frame skip: Settings › Emulation's, or --es env N64_FRAMESKIP (the core's parallel-RDP: 1 every other, 2 when
        // behind; the host drops it in a netplay room).
        if (parallel && !inRoom) when (android.system.Os.getenv("N64_FRAMESKIP")) {
            "2" -> add(R.string.stats_game_frame_skip, w.get(R.string.stats_game_when_behind)); "1" -> add(R.string.stats_game_frame_skip, w.get(R.string.stats_game_every_other)) }
        extrasOn.shape?.let { (sw, sh) -> add(R.string.stats_game_widescreen, "$sw:$sh") }
        if (extrasOn.fps) add(R.string.stats_game_60fps, w.get(R.string.common_on))
        val shader = playShader ?: video[com.joeysretro.joey64.video.VideoKey.Shader]
        if (shaderOff) add(R.string.stats_game_shader, w.get(R.string.common_off))
        else if (shader != com.joeysretro.joey64.video.VideoKey.Shader.default)
            add(R.string.stats_game_shader, if (com.joeysretro.joey64.video.Slang.isSlang(shader)) com.joeysretro.joey64.video.Slang.name(shader)
                else com.joeysretro.joey64.video.Picture.valueLabel(w, shader))
        if (parallel) out += com.joeysretro.joey64.onscreen.StatsText.videoSettings(
            w, hdrEnabled, NativeBridge.hdrState(), interpRun != null, NativeBridge.videoStats())
        val oc = emuAtStart[com.joeysretro.joey64.emulation.EmuKey.Overclock]
        if (oc != com.joeysretro.joey64.emulation.EmuKey.Overclock.default && !overclockSetAside)
            add(R.string.stats_game_overclock, com.joeysretro.joey64.emulation.EmuChoices.overclock.firstOrNull { it.value == oc }?.label(w) ?: oc)
        return out
    }

    /**
     * The black bar each side of the picture, in px, for the stats overlay's Auto layout: the window's width less the
     * picture's (Aspect ratio, a widescreen code's shape), halved. 0 when the picture is stretched to fill.
     */
    private fun statsSideBar(): Int {
        val far = gameDisplay?.on
        if (far != null && statsOn == null) return 0 // no picture here to sit beside
        val size = android.graphics.Point()
        @Suppress("DEPRECATION") if (far != null) far.getRealSize(size) else window.decorView.let { size.set(it.width, it.height) }
        val w = size.x; val h = size.y
        val (aw, ah) = com.joeysretro.joey64.video.VideoApply.aspect(video, extrasOn.shape)
        if (w <= 0 || h <= 0 || aw <= 0 || ah <= 0) return 0
        val pic = minOf(w.toDouble(), h.toDouble() * aw / ah)
        return ((w - pic) / 2).toInt()
    }

    /** "AYN Thor · SM8550 · Adreno 740": the device, its chip (Android 12+) and GPU. */
    private fun statsDevice(): String {
        val name = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL
            else Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null
        return listOfNotNull(name, soc, gpuName.replace("(TM) ", "").takeIf { it.isNotEmpty() }).joinToString(" · ")
    }

    /** The stats hotkey: the next of Off, Simple, Full, Custom, saved, with a pop-up naming it. */
    private fun stepStats() {
        onScreen = onScreenStore.update { it.copy(stats = it.nextStats) }
        overlay?.onScreen = onScreen
        stats?.apply(onScreen)
        showActionsOn()
        overlay?.show(InGamePopup("stats", InGamePopup.Kind.Stats, getString(R.string.ingame_stats_label), getString(onScreen.stats.label), getString(onScreen.stats.detail), stayMs = 2_000))
    }

    // ---- Rumble Pak ---------------------------------------------------------------------------
    // The core switches each player's pak motor on and off; a background thread waits for each change
    // (a per-vsync poll cost ~60 ms of CPU a second at 120 Hz). Which motor is each player's: RumbleTo.
    private var padDeviceId = -1
    /** Bit p: player p+1's motor is running. */
    private var rumbling = 0
    /** Each shaking player's motor and strength, as [rumbleMix] has them. */
    private val shaking = HashMap<Int, Pair<com.joeysretro.joey64.controls.Motors, Int>>()
    private val rumbleMix = com.joeysretro.joey64.controls.RumbleMix<com.joeysretro.joey64.controls.Motors>({ m, pct -> m.shake(pct) }, { it.stop() })

    /** Player 1's last input was on the touch controls: this device shakes, not the controller lying beside it. */
    private var touchLast = false
    /** The device each player pressed last (a button, or a stick or trigger past halfway: a resting stick's jitter isn't one). */
    private val pressedOn = IntArray(4) { -1 }

    /** Player [p] pressed something on device [id], or (-1) on the touch controls: what shakes goes with it, mid-rumble too. */
    private fun rumbleFollows(p: Int, id: Int) {
        if (p !in 0..3) return
        val touched = id == -1
        if (touched == (p == 0 && touchLast) && (touched || pressedOn[p] == id)) return
        if (p == 0) touchLast = touched
        if (!touched) pressedOn[p] = id
        rumbleAgain()
    }

    /** Who shakes what may have changed while a motor runs. */
    private fun rumbleAgain() { if (rumbling != 0) setRumbling(rumbling, again = true) }

    /** What the Rumble Pak in [port] shakes now ([com.joeysretro.joey64.controls.RumbleTo]). */
    private fun rumbleTarget(port: Int): RumbleTo.Target {
        // The second N64 controller's pak shakes what Player 1 holds.
        val p = if (port == 1 && secondOn) 0 else port
        val setup = controls.players.getOrNull(p) ?: return RumbleTo.Target.Nothing
        // The pads playing as p, the one last used first; then a connected pad that is p's controller but hasn't been pressed yet.
        val playing = playerOfDevice.filterValues { it == p }.keys.sortedByDescending { it == pressedOn[p] }
        val pads = PadDevices.pads()
        val theirs = pads.filter { PadDevices.matches(setup.device, it) && (playerOfDevice[it.id] ?: p) == p }.map { it.id }
        val others = playerOfDevice.keys + pads.filter { d -> controls.players.indices.any { it != p && PadDevices.matches(controls.players[it].device, d) } }.map { it.id }
        return RumbleTo.pick(setup.rumbleOn, setup.device, playing, theirs, p in onTouch || p == 0 && touchLast, RumbleTo.devs(this), others)
    }

    /** [again]: motors already running are chosen anew. */
    private fun setRumbling(mask: Int, again: Boolean = false) {
        for (p in 0..3) {
            if ((mask shr p) and 1 == 0) { shaking.remove(p); continue }
            if ((rumbling shr p) and 1 == 1 && !again) continue
            val to = rumbleTarget(p)
            val v = RumbleTo.motors(this, to)
            if ((rumbling shr p) and 1 == 0 || shaking[p]?.first !== v) JLog.i(TAG, "rumble player ${p + 1} on: ${RumbleTo.say(this, to)}")
            if (v == null) shaking.remove(p) else shaking[p] = v to (controls.players.getOrNull(p)?.rumbleStrength ?: 100)
        }
        rumbling = mask
        rumbleMix.set(shaking)
    }

    @Volatile private var resumed = false
    @Volatile private var destroyed = false
    /** Watches RetroAchievements' sign-in state for the pop-ups; ends with the activity. */
    private val uiScope = kotlinx.coroutines.MainScope()
    private val rumbleWatcher = Thread({
        var on = 0
        while (!destroyed) {
            val now = NativeBridge.waitRumble(on, 1000)
            if (now != on) { on = now; runOnUiThread { if (resumed && !menuOpen && !hotkeyPaused && !quitting) setRumbling(now) } }
        }
    }, "RumbleWatcher").apply { isDaemon = true }

    // ---- Fast-forward -------------------------------------------------------------------------
    // Its hotkey toggles it (hotkey button + R2 by default since 2026-11-07, was R3 on its own;
    // Controls > Hotkeys). Runs up to 4x with audio muted.
    // Its mode and speed are the user's (fast-forward popup, 2026-11-07): Toggle, Hold (on while
    // the hotkey is held) or Adaptive (held, and the speed follows how far the trigger is pressed).
    // Hold to fast-forward is a second hotkey, always held, at the same speed (2026-12-26).
    private var fastForward = false
    /** What keeps it on; [applyFastForward] after every change. */
    private val ff = com.joeysretro.joey64.controls.FastForwardState()
    /** Each controller's latest trigger depths (L2, R2), so Adaptive starts at the right speed on the press. */
    private val triggerDepth = HashMap<Int, FloatArray>()

    private fun applyFastForward() {
        val on = ff.on
        val percent = ff.percent
        NativeBridge.setFastForwardSpeed(percent)
        if (on != fastForward) { sessionMark(); fastForward = on; NativeBridge.setFastForward(on) }
        if (on && slowMotion) setSlowMotion(false) // straight to fast-forward
        // On screen while it's on, as Slow motion's (2026-11-11), as the small chip "4x" (ffchip mockup A,
        // 2026-11-14); Adaptive's speed follows the trigger, so the same chip is shown again with each new speed (an id
        // already showing is updated in place, as Rewind's).
        // With No limit it shows the speed the game reaches, once a second.
        val shown = if (!on) 0 else if (ff.keys.ffSpeed == Hotkeys.FF_NO_LIMIT) FF_REAL else percent
        if (shown == ffShown) return
        ffShown = shown
        fpsHandler.removeCallbacks(ffReached)
        when (shown) {
            0 -> overlay?.hide("ff", waiting = true)
            FF_REAL -> { ffChip(""); ffReachedAt = 0L; ffReached.run() }
            else -> ffChip(speedTimes(percent))
        }
    }
    /** The speed the fast-forward pop-up shows; 0: not shown, [FF_REAL]: the one reached. */
    private var ffShown = 0

    private fun ffChip(speed: String, quiet: Boolean = false) = overlay?.show(InGamePopup("ff", InGamePopup.Kind.FastForward, getString(R.string.ingame_ff_label), speed, "",
        chip = true, stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN, quiet = quiet))

    private var ffReachedAt = 0L
    private var ffReachedFrames = 0
    private val ffReached = object : Runnable {
        override fun run() {
            if (ffShown != FF_REAL || destroyed) return
            val now = android.os.SystemClock.elapsedRealtime(); val run = NativeBridge.framesRun()
            val playing = resumed && !menuOpen && !hotkeyPaused
            val fps = NativeBridge.contentFps()
            val first = ffReachedAt == 0L
            if (playing && !first && fps > 0 && run > ffReachedFrames && now > ffReachedAt)
                ffChip(speedTimes((((run - ffReachedFrames) * 1000.0 / (now - ffReachedAt)) / fps * 10).toInt() * 10), quiet = true)
            ffReachedAt = if (playing) now else 0L; ffReachedFrames = run
            fpsHandler.postDelayed(this, if (first && playing) 500 else 1_000)
        }
    }

    /** 400 -> "4x", 150 -> "1.5x", 125 -> "1.25x" (the fast-forward chip). */
    private fun speedTimes(percent: Int): String {
        val s = "%.2f".format(java.util.Locale.ROOT, percent / 100.0).trimEnd('0').trimEnd('.')
        return getString(R.string.ingame_speed_times, s)
    }

    // ---- Slow motion and Rewind (mockup 2026-11-08; Controls > Hotkeys) -----------------------------
    // Slow motion: Toggle or Hold, at Hotkeys.slowSpeed; a pop-up stays while it's on. Rewind: held, the game goes
    // back while Hotkeys.rewindOn records; the pop-up says how far, and the game goes on from there when let go.
    private var slowMotion = false
    private var slowHeld = false
    @Volatile private var rewindHeld = false
    /** This press of rewind has shown the full "Can't go further back" pop-up. */
    private var rewindEndShown = false
    /** The rewind settings last given to the host (a change starts the recording over). */
    private var rewindApplied: Triple<Boolean, Int, Int>? = null

    private fun setSlowMotion(on: Boolean) {
        if (on == slowMotion) return
        if (on && com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_slow_motion); return }
        sessionMark(); slowMotion = on
        if (on && fastForward) { ff.clear(); applyFastForward() }
        NativeBridge.setSlowMotion(if (on) hotkeys.slowSpeed else 0)
        if (on) overlay?.show(InGamePopup("slow", InGamePopup.Kind.SlowMotion, getString(R.string.ingame_slow_label), getString(R.string.ingame_percent, hotkeys.slowSpeed), "", chip = true,
            stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN))
        else overlay?.hide("slow", waiting = true)
        JLog.i(TAG, "slow motion ${if (on) "on, ${hotkeys.slowSpeed}%" else "off"}")
        showActionsOn()
    }

    /** The slow motion hotkey went down or up (only the press counts for Toggle). */
    private fun slowMotionKey(down: Boolean) {
        if (hotkeys.slowMode == SlowMode.Toggle) { if (down) setSlowMotion(!slowMotion); return }
        slowHeld = down
        setSlowMotion(down)
    }

    private fun slowMotionRelease() { if (slowHeld) { slowHeld = false; setSlowMotion(false) } }

    /**
     * A hotkey Hardcore keeps off ("Hardcore / Load state is off", part B mockup 2026-11-16 screen 6): one
     * pop-up at a time, the same one again only after 3 s (a held or repeated press doesn't stack them).
     */
    private fun popHardcore(@androidx.annotation.StringRes isOff: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        if (isOff == hcPopWhat && now - hcPopAt < 3_000) return
        hcPopWhat = isOff; hcPopAt = now
        pop("hardcore", InGamePopup.Kind.Hardcore, getString(R.string.ingame_hardcore_label), getString(isOff), getString(R.string.ingame_hardcore_still_work))
    }
    private var hcPopWhat = 0
    private var hcPopAt = 0L

    /**
     * Hardcore on or off for the rest of this play (the pause menu's row, option A; the debug broadcast). On
     * restarts the game (the host, at its next frame); macros, slow motion and rewind stop. Off: the pop-up.
     */
    private fun hardcoreMidGame(on: Boolean) {
        // Automatic widescreen that changes the game's memory is off in Hardcore, or goes without the change, and the core reads its part only when a game starts.
        if (on && (overclockedPlay || extrasOn.casualOnly || extrasOn.camera.isNotEmpty())) { restartInHardcore(); return }
        com.joeysretro.joey64.achievements.RaHardcore.setMidGame(on)
        if (on) {
            for (p in 0 until 4) NativeBridge.stopMacro(p, true)
            setSlowMotion(false); rewindRelease()
            stopPortrait()
            endPage()
        } else { overlay?.show(hardcoreOffPop()); startPage(); if (portraitEnabled) syncPortrait() }
        applyRewind()
    }

    /** Gives the host the rewind settings (at start, and when Controls change over the paused game). */
    private fun applyRewind() {
        val on = hotkeys.rewindOn && !com.joeysretro.joey64.achievements.RaHardcore.on()
        val t = Triple(on, hotkeys.rewindEvery, hotkeys.rewindSeconds * 60 / hotkeys.rewindEvery)
        if (t == rewindApplied) return
        rewindApplied = t
        NativeBridge.setRewind(t.first, t.second, t.third)
    }

    private val rewindPoll = object : Runnable {
        override fun run() {
            if (!rewindHeld || destroyed) return
            showRewind()
            fpsHandler.postDelayed(this, 100)
        }
    }

    private fun showRewind() {
        val i = NativeBridge.rewindInfo()
        val kept = Hotkeys.rewindSecondsLabel(com.joeysretro.joey64.launcher.text.ContextWords(this), hotkeys.rewindSeconds)
        val bar = if (i[1] > 0) i[0].toFloat() / i[1] else 0f
        // The small chip (ffchip mockup A, 2026-11-14): how far back, the bar as a thin line; at the end it says
        // so in orange, and the full pop-up with where to keep more shows once per press.
        if (i[3] == 1) {
            overlay?.show(InGamePopup("rewind", InGamePopup.Kind.Rewind, getString(R.string.ingame_rewind_label), getString(R.string.ingame_rewind_cant_further), "", chip = true, warn = true,
                stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN, bar = 0f))
            if (!rewindEndShown) { rewindEndShown = true
                overlay?.show(InGamePopup("rewindend", InGamePopup.Kind.Rewind, getString(R.string.ingame_rewind_label), getString(R.string.ingame_rewind_cant_further_back),
                    getString(R.string.ingame_rewind_kept, kept))) }
        }
        else overlay?.show(InGamePopup("rewind", InGamePopup.Kind.Rewind, getString(R.string.ingame_rewind_label), getString(R.string.ingame_rewind_seconds, (i[2] + 30) / 60), "", chip = true,
            stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN, bar = bar))
    }

    /** The rewind hotkey went down or up: back while held. */
    private fun rewindKey(down: Boolean) {
        if (down) {
            if (rewindHeld) return
            if (com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_rewind); return }
            if (!hotkeys.rewindOn) {
                pop("rewind", InGamePopup.Kind.Problem, getString(R.string.ingame_rewind_title), getString(R.string.ingame_rewind_off), getString(R.string.ingame_rewind_off_line))
                return
            }
            sessionMark()
            session?.interruptPlay()
            rewindHeld = true; rewindEndShown = false
            if (fastForward) { ff.clear(); applyFastForward() }
            NativeBridge.setRewinding(true)
            fpsHandler.removeCallbacks(rewindPoll)
            fpsHandler.post(rewindPoll)
        } else rewindRelease()
    }

    private fun rewindRelease() {
        if (!rewindHeld) return
        rewindHeld = false
        NativeBridge.setRewinding(false)
        fpsHandler.removeCallbacks(rewindPoll)
        val back = NativeBridge.rewindInfo()[2]
        JLog.i(TAG, "rewind: let go after $back frames")
        overlay?.hide("rewind", waiting = true)
    }

    private fun toggleFastForward() { ff.toggle(hotkeys); applyFastForward() }

    /** The fast-forward hotkey went down or up (only the press counts for Toggle). */
    private fun fastForwardKey(down: Boolean) {
        if (hotkeys.ffMode == FastForwardMode.Toggle) { if (down) toggleFastForward(); return }
        ff.modeKey(hotkeyDevice, down, hotkeys, ffDepth(hotkeyDevice))
        applyFastForward()
    }

    /** Hold to fast-forward went down or up. */
    private fun fastForwardHoldKey(down: Boolean) { ff.holdKey(hotkeyDevice, down, hotkeys); applyFastForward() }

    /** Hold, Adaptive and Hold to fast-forward stop when the game loses focus. */
    private fun fastForwardRelease() {
        if (!ff.held && !ff.hold) return
        ff.release(); applyFastForward()
    }

    /** The hotkey button was let go: so do the ones this controller held with it, not the ones on their own. */
    private fun fastForwardHotkeyUp() {
        if (!ff.held && !ff.hold) return
        ff.hotkeyUp(hotkeyDevice, hotkeys)
        applyFastForward()
    }

    private fun ffTrigger(): Int = if (hotkeys.keys[HotkeyAction.FastForward] == KeyEvent.KEYCODE_BUTTON_L2) 0 else 1

    /** How far controller [id]'s Adaptive trigger is pressed; one that has only ever sent a key is pressed fully (as Hold). */
    private fun ffDepth(id: Int): Float {
        val t = ffTrigger()
        return if ((analogTriggers[id] ?: 0) and (1 shl t) == 0) 1f else triggerDepth[id]?.get(t) ?: 0f
    }

    // ---- GPU driver + renderer ------------------------------------------------------------------
    // Until M3's profile DB:
    //  - Adreno 6xx-8xx: bundled Turnip. The stock Adreno 740 driver (676.53) fails to compile a
    //    parallel-RDP shader; Turnip renders it at 60 fps.
    //  - Mali: the system driver, but malisx2 (bundled, our build) on the Mali-G57 up to 3x and the Mali-G615 at 1x; elsewhere malisx2 is what
    //    Auto steps down to, and a pick in Settings (GpuRules.autoDriver has the numbers).
    //  - parallel-RDP when the driver in use is known good (a custom one, or stock Mali), else GLideN64.
    // A driver dropped into <external files>/drivers/ (or files/drivers/) overrides the choice.
    // Dev: --es driver system|turnip

    // storage16: 16-bit and 8-bit storage buffers (1 both, 0 not both, -1 not asked: before Vulkan 1.1). parallel-RDP runs
    // without them (the core's 32-bit fallback, 2026-11-21), so any Vulkan 1.1 GPU that was asked can run it (canParallel).
    private class VkGpu(val vendor: Int, val major: Int, val minor: Int, val storage16: Int, val name: String, val driver: String = "",
                        /** maxStorageBufferRange in MB (0: not known). */ val storageRangeMb: Int = 0) {
        val vulkan11 get() = major > 1 || (major == 1 && minor >= 1)
        val vulkan13 get() = major > 1 || (major == 1 && minor >= 3)
        val canParallel get() = vulkan11 && storage16 >= 0
        val adreno get() = vendor == 0x5143
        val mali get() = vendor == 0x13B5
        override fun toString() = "$name (Vulkan $major.$minor)"
    }

    private fun parseGpu(s: String): VkGpu? {
        // vendor|major.minor|16+8-bit storage|maxStorageBufferRange MB|name|driver
        val p = s.split('|', limit = 6).takeIf { it.size >= 5 } ?: return null
        val v = p[1].split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return null
        return VkGpu(p[0].toIntOrNull() ?: return null, v[0], v[1], p[2].toIntOrNull() ?: -1, p[4], p.getOrNull(5).orEmpty(), p[3].toIntOrNull() ?: 0)
    }

    /** Picks and installs the Vulkan driver; returns the renderer, "parallel" or "gliden64". */
    private fun setupGpu(files: StartFiles): String {
        var probed = NativeBridge.probeVulkan(false)
        val system = parseGpu(probed)
        val kgsl = files.gpuModel
        val systemFamily = GpuRules.family(system?.vendor ?: 0, system?.name.orEmpty(), kgsl)
            .copy(rk3568 = GpuRules.rk3568(if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null, system?.vulkan13 == true))
        // For Settings › Video › Resolution's note (the launcher doesn't open Vulkan).
        if (systemFamily.vendor != GpuRules.Vendor.OTHER) com.joeysretro.joey64.video.ResNote.remember(this, GpuRules.familyKey(systemFamily))
        gpuFamilyKey = if (systemFamily.vendor != GpuRules.Vendor.OTHER) GpuRules.familyKey(systemFamily) else null
        val upscale = startStep().whole
        val auto = GpuRules.autoDriver(systemFamily, upscale)
        // Every driver Auto tries on this GPU, best first (GpuRules.chain; 2026-11-15)
        val cpuLse = CpuFeatures.lse()
        val chain = GpuRules.chain(systemFamily, Build.VERSION.SDK_INT, upscale,
            try { android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE) } catch (e: Exception) { 4096L }, cpuLse)
        if (!cpuLse) JLog.i(TAG, "CPU: no LSE atomics (ARMv8.0), drivers that need them are left out")
        // A driver the user added (queue 5k) is "user:<key>"; one that isn't there any more runs as Auto.
        val userPick = com.joeysretro.joey64.video.UserDrivers.byValue(this, video[com.joeysretro.joey64.video.VideoKey.Driver])
        val videoDriver = when (val v = video[com.joeysretro.joey64.video.VideoKey.Driver]) {
            "auto", null, "" -> null
            "bundled" -> auto.value.id.takeIf { auto.value != GpuRules.Driver.SYSTEM } ?: "turnip"
            // A bundled driver taken out (2026-12-05): Auto, with its trial.
            in com.joeysretro.joey64.video.VideoChoices.REMOVED_DRIVERS -> null
            else -> if (v.startsWith(com.joeysretro.joey64.video.UserDriver.PREFIX) && userPick == null) null else GpuRules.Driver.canonical(v)
        }
        val dev = devDriver()
        // A driver picked in Settings that didn't work here before (drvnote mockup 2026-11-15): this start runs
        // Auto's pick instead (the one Auto last ran here, else Auto's first), and a pop-up says so. Settings keeps the pick.
        val install = packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString()
        val devicePrefs = getSharedPreferences("device", MODE_PRIVATE)
        val glideOnly = devString("renderer") == "gliden64" || video[com.joeysretro.joey64.video.VideoKey.Renderer] == "gliden64"
        val pickChecked = videoDriver != null && dev == null && devString("driver") == null && !glideOnly
        // A pick this CPU can't run (GpuRules.Driver.needsLse) is never loaded: it would end the app with SIGILL. Noted
        // like a failed pick, so Settings marks it and the pop-up says why.
        val cpuBlocked = pickChecked && GpuRules.Driver.byId(videoDriver)?.let { !GpuRules.runsOnCpu(it, cpuLse) } == true
        if (cpuBlocked && GpuRules.failedPicks(devicePrefs.getString("driver_failed", null), install)[videoDriver] != GpuRules.CPU)
            devicePrefs.edit().putString("driver_failed", GpuRules.withFailedPick(devicePrefs.getString("driver_failed", null), install, videoDriver!!, GpuRules.CPU)).commit()
        // A pick that needs a newer Android (GpuRules.OS) is never loaded either.
        val osBlocked = pickChecked && !cpuBlocked && GpuRules.Driver.byId(videoDriver)?.let { !GpuRules.runsOnOs(it, Build.VERSION.SDK_INT) } == true
        if (osBlocked && GpuRules.failedPicks(devicePrefs.getString("driver_failed", null), install)[videoDriver] != GpuRules.OS)
            devicePrefs.edit().putString("driver_failed", GpuRules.withFailedPick(devicePrefs.getString("driver_failed", null), install, videoDriver!!, GpuRules.OS)).commit()
        val pickFailed = if (pickChecked) GpuRules.failedPicks(devicePrefs.getString("driver_failed", null), install)[videoDriver] else null
        val autoInstead = if (pickFailed == null) null else
            GpuRules.insteadOf(videoDriver, devicePrefs.getString("driver", null), auto.value, chain.value)
        // The start-up trial (GpuTrial) runs only on Auto's own choice: nothing in Settings, no dev driver or switch.
        val autoOnly = dev == null && devString("driver") == null && videoDriver == null && devString("renderer") == null &&
            video[com.joeysretro.joey64.video.VideoKey.Renderer] != "gliden64" && video[com.joeysretro.joey64.video.VideoKey.Renderer] != "parallel"
        trialGpuName = system?.name ?: "none"
        trialKey = GpuRules.trialKey(trialGpuName, systemFamily, upscale)
        trialTested = GpuRules.tested(systemFamily)
        fun trialNow() = GpuTrial(trialStore(), install, trialKey, chain.value.size, earlyMd5()).apply {
            // After an update, start on the driver Auto ran before (review 2026-11-15)
            // (not when that was only Auto's first pick then: a new best first replaces it, GpuRules.carryOver; never on
            // a GPU we test, where our pick is the one to run)
            if (!GpuRules.tested(systemFamily)) GpuRules.carryOver(GpuRules.Driver.byId(devicePrefs.getString("driver", null)), devicePrefs.getString("driver_first", null), systemFamily)
                ?.let { d -> carry(chain.value.indexOf(d)) }
        }.also { it.pid = { android.os.Process.myPid() } }
        // Only the renderer was picked (Driver on Auto): the driver is still Auto's, so it is the one the trial settled on,
        // not the chain's first, which may have failed here. The start isn't judged: the renderer is the user's.
        val driverAuto = dev == null && devString("driver") == null && videoDriver == null && devString("renderer") == null
        val glPicked = driverAuto && video[com.joeysretro.joey64.video.VideoKey.Renderer] == "gliden64"
        val startTrial = if (driverAuto && !glPicked) trialNow() else null
        val decision = startTrial?.decide(lastMemoryKillAt, lastMemoryKillPid, ::crashedSince)
        val trialPick = decision?.takeIf { autoOnly }
        trial = startTrial?.takeIf { autoOnly }
        val rendererLevel = decision?.level?.takeUnless { autoOnly }
        val level = trialPick?.level ?: GpuRules.pickedRendererLevel(rendererLevel, chain.value.size)
        trialChain = chain.value
        // The next game's warm-up reads the shared choice. Keep a fallback for this game with its own setup.
        val sharedLevel = startTrial?.deviceLevel() ?: level
        trialGameDriver = chain.value.getOrNull(level)?.takeIf { level > sharedLevel }
        trialInfo = trialPick
        // Auto looks for a faster driver once the trial has a good one (drvspeed mockup 2026-11-15): a try of
        // a later driver for a slow game, or of the players' reports' pick, runs instead of the good level. Not for a
        // dev start (env or opts extras) or a game Auto runs on GLideN64.
        speed = null; speedTry = null; speedGood = level
        val md5Now = earlyMd5()
        var speedGone: GpuSpeed.Start.Gone? = null
        // Not on the GPUs we test ourselves: Auto runs our pick there (GpuRules.tested, 2026-11-15 night)
        if (trialPick != null && trialPick.good && level < chain.value.size && md5Now != null && !GpuRules.tested(systemFamily) && (devString("env") == null || devString("env")!!.matches(Regex("N64_TRIAL_BLACK=[0-9:]+|N64_SWAP_FAIL_TEST=[0-9a-z]+"))) &&
            devString("opts") == null && GpuRules.gameRenderer(md5Now) == null) {
            val sp = GpuSpeed(trialStore(), install, trialKey, chain.value.size, startStep().packed).also { it.pid = { android.os.Process.myPid() } }
            val listLevel = GpuOrder.pick(GpuOrder.cached(this, trialGpuName), chain.value, level)
            val skip = trialPick.history.map { it.first }.toSet() + GpuRules.speedSkip(systemFamily, chain.value)
            when (val st = sp.start(md5Now, level, listLevel, lastMemoryKillAt, lastMemoryKillPid, skip, roomPlay)) {
                is GpuSpeed.Start.Run -> speedTry = st.t
                is GpuSpeed.Start.Gone -> speedGone = st
                GpuSpeed.Start.None -> {}
            }
            if (!roomPlay) { speed = sp; speedMd5 = md5Now; speedInstall = install }
        }
        val runLevel = speedTry?.level ?: level
        speedLevel = runLevel
        // The driver this start runs: a dev driver, a dev switch or Settings' pick, else the trial's level of the chain
        // (past the chain's end: the system driver with GLideN64).
        // A game broken on a tested GPU's pick runs its own driver (GpuRules.gameDriver), only where Auto would run the
        // first one: a trial that stepped down keeps its step.
        // A rule's driver this build doesn't have is left out (the GPU's pick runs). The trial doesn't judge a start on a
        // game's own driver: a failure there would step the GPU's pick down for every game (review 2026-11-15).
        val gameDrv = (if (autoOnly && runLevel == 0 && GpuRules.tested(systemFamily)) GpuRules.gameDriver(md5Now, systemFamily) else null)
            ?.takeIf { g -> g.value.asset?.let { bundledDriver(it) != null } ?: true }
        gameDrv?.let { JLog.i(TAG, "GPU: game rule: ${it.value.shown} (${it.rule}); the trial leaves this start out") }
        if (gameDrv != null) { trial = null; trialInfo = null }
        val trialOn = trialPick != null && gameDrv == null
        // GLideN64 picked: it draws with GLES, so no Vulkan driver is loaded for it.
        val stepDriver: GpuRules.Driver = if (glPicked) GpuRules.Driver.SYSTEM else autoInstead ?: GpuRules.Driver.byId(devString("driver") ?: videoDriver)
            ?: gameDrv?.value ?: chain.value.getOrNull(runLevel) ?: GpuRules.Driver.SYSTEM
        // Settings' added driver, unless it failed here before (then Auto's pick runs, as for a bundled one).
        val userDriver = userPick?.takeIf { dev == null && devString("driver") == null && autoInstead == null }
        userDriver?.let { JLog.i(TAG, "GPU: user driver ${it.name} ${it.version} (${it.library}, md5 ${it.md5}, from ${it.from})") }
        val lib = dev ?: userDriver?.lib ?: stepDriver.asset?.let { bundledDriver(it) }
        // Dev: N64_SWAP_FAIL_TEST=<driver id> fails that driver's swapchains only, so the start after it has a picture.
        GpuRules.Driver.byId(android.system.Os.getenv("N64_SWAP_FAIL_TEST"))?.let { if (it != stepDriver) android.system.Os.unsetenv("N64_SWAP_FAIL_TEST") }
        session?.put("gpu", system?.name.orEmpty())
        driverEvidence(if (userDriver != null) "user" else stepDriver.id, lib)
        if (speedTry != null && stepDriver.asset != null && lib == null) { speedFailNow("not in this build"); return "gliden64" }
        // A bundled driver this build doesn't have: the trial moves on (no game start spent on it)
        if (dev == null && trialOn && !trialPick!!.good && level < chain.value.size && stepDriver.asset != null && lib == null) {
            trialFailNow("not in this build"); return "gliden64"
        }
        var custom: VkGpu? = null
        if (lib != null) {
            val tmp = File(cacheDir, "gpu_tmp").apply { mkdirs() }
            NativeBridge.setVulkanDriver("${lib.parent}/", lib.name, "${applicationInfo.nativeLibraryDir}/", "${tmp.absolutePath}/")
            for ((k, v) in GpuRules.driverEnv(systemFamily)) if (android.system.Os.getenv(k) == null) {
                android.system.Os.setenv(k, v, true)
                JLog.i(TAG, "GPU driver setting $k=$v (Adreno ${systemFamily.model})")
            }
            val probe = NativeBridge.probeVulkan(true)
            custom = parseGpu(probe)
            if (custom != null) probed = probe
            if (custom == null) JLog.w(TAG, "Driver ${lib.name} has no usable GPU, using the system driver")
        }
        // Settings' pick, tried for the first time on this install: it didn't load, or can't run parallel-RDP. Noted, and
        // the game screen starts again in a fresh process (a driver once loaded stays loaded) with Auto's pick.
        if (pickChecked && pickFailed == null && (userDriver != null || stepDriver != GpuRules.Driver.SYSTEM)) {
            val why = when {
                custom == null -> GpuRules.LOAD
                !custom.canParallel -> GpuRules.PRDP
                else -> null
            }
            if (why != null) {
                devicePrefs.edit().putString("driver_failed",
                    GpuRules.withFailedPick(devicePrefs.getString("driver_failed", null), install, userDriver?.value ?: stepDriver.id, why)).commit()
                JLog.w(TAG, "GPU driver ${userDriver?.name ?: stepDriver.shown} picked in Settings: ${GpuRules.failedLabel(why)}; starting again with Auto's pick")
                trialRestarting = true
                plannedRestart("settings", if (why == GpuRules.LOAD) "load" else "unsupported")
                finish()
                trialRestart()
                return "gliden64"
            }
            // It loads and has what parallel-RDP needs, but its swapchain may never come (RG477M,
            // VK_ERROR_INVALID_EXTERNAL_HANDLE on every try; report 928): [swapWatch] notes that as a failed load.
            val id = userDriver?.value ?: stepDriver.id
            val name = userDriver?.name ?: stepDriver.shown
            swapPickFailed = {
                devicePrefs.edit().putString("driver_failed",
                    GpuRules.withFailedPick(devicePrefs.getString("driver_failed", null), install, id, GpuRules.LOAD)).commit()
                JLog.w(TAG, "GPU driver $name picked in Settings: no swapchain in ${SWAP_PICK_MS / 1000} s, ${GpuRules.failedLabel(GpuRules.LOAD)}; starting again with Auto's pick")
            }
        }
        // A speed try's driver that doesn't load, or can't run parallel-RDP: failed, and the next start says so.
        if (speedTry != null && (custom == null || !custom.canParallel)) {
            speedFailNow(if (custom == null) "doesn't load on this GPU" else "can't run parallel-RDP"); return "gliden64"
        }
        speedStartPopup(speedGone)
        if (autoInstead != null) {
            val picked = GpuRules.Driver.byId(videoDriver)?.shown ?: userPick?.name ?: videoDriver.orEmpty()
            JLog.w(TAG, "GPU driver $picked picked in Settings: ${GpuRules.failedLabel(pickFailed)} before; using Auto's pick ${autoInstead.shown}")
            val p = InGamePopup("gpupick", InGamePopup.Kind.GpuNote,
                when (pickFailed) { GpuRules.PRDP -> getString(R.string.ingame_gpu_pick_prdp, picked); GpuRules.CPU -> getString(R.string.ingame_gpu_pick_cpu, picked)
                    GpuRules.OS -> getString(R.string.ingame_gpu_pick_os, picked, GpuRules.androidName(GpuRules.Driver.byId(videoDriver)?.minSdk ?: 0))
                    else -> getString(R.string.ingame_gpu_pick_load, picked) },
                getString(R.string.ingame_gpu_pick_using, autoInstead.shown), getString(R.string.ingame_gpu_pick_another), stayMs = 6_000, warn = true)
            overlay?.show(p) ?: earlyPops.add(p)
        }
        // The trial's checks before any game start (gputry mockup: "checked off quietly"): a driver that
        // doesn't load, or a GPU without what parallel-RDP needs on it, moves to the next level at once.
        if (trialOn && !trialPick!!.good && level < chain.value.size) {
            val g = if (stepDriver == GpuRules.Driver.SYSTEM) system else custom
            val why = when {
                stepDriver != GpuRules.Driver.SYSTEM && custom == null -> "doesn't load on this GPU"
                g == null -> "no Vulkan"
                !g.vulkan11 -> "no Vulkan 1.1"
                g.storage16 < 0 -> "no Vulkan 1.1 features"
                else -> null
            }
            if (why != null) { trialFailNow(why); return "gliden64" }
        }
        val gpu = custom ?: system
        gpuName = gpu?.name ?: ""
        gpuFamily = GpuRules.family(gpu?.vendor ?: 0, gpuName, kgsl)
        storageRangeMb = gpu?.storageRangeMb ?: 0
        customDriverInUse = custom != null
        // Settings › Video › Interpolation: Lossless Scaling needs more than some GPUs report.
        val groupLimit = NativeBridge.computeGroupLimit(custom != null)
        lsRunsHere = Interpolation.lsRuns(probed.split('|').getOrNull(1).orEmpty(), groupLimit)
        if (dev == null && devString("driver") == null)
            com.joeysretro.joey64.video.InterpGpu.remember(this, video[com.joeysretro.joey64.video.VideoKey.Driver], probed, groupLimit)
        // which bundled driver it is (a dev or user driver: null), for the upscale cap
        bundledDriverInUse = if (custom != null && dev == null && userDriver == null) stepDriver else null
        // For Resolution over this game: the driver it plays with.
        com.joeysretro.joey64.video.ResTop.running = if (devFlag("nocap")) null
            else com.joeysretro.joey64.video.ResTop.Running(gpuFamily, custom != null, bundledDriverInUse, storageRangeMb)
        // For Settings' Resolution: how far this driver goes. Auto's own pick only when no game rule or failed pick stood in for it.
        if (dev == null && devString("driver") == null)
            com.joeysretro.joey64.video.ResTop.remember(this, if (custom == null) GpuRules.Driver.SYSTEM.id else userDriver?.value ?: stepDriver.id, gpuFamily, storageRangeMb,
                upscale.takeIf { videoDriver == null && gameDrv == null }, systemFamily.rk3568)
        // A step this driver can't draw plays at a lower one (capUpscaling): the speed check goes by that one, until the first
        // picture says what it was drawn at (speedSample).
        speed?.drawnAt(cappedStep(startStep()).packed)
        statsDriver = if (userDriver != null && custom != null) "Your driver ${userDriver.name} ${userDriver.version}".trim().take(96)
            else statsDriverName(lib?.takeIf { custom != null }, dev != null, gpu?.driver.orEmpty())
        statsDriverShown = com.joeysretro.joey64.launcher.text.ContextWords(this).let { w ->
            val sysName = gpu?.driver.orEmpty().substringAfter(", ", "").takeIf { it.isNotEmpty() && it.length <= 24 }
            when {
                userDriver != null && custom != null -> w.get(R.string.stats_driver_yours, "${userDriver.name} ${userDriver.version}".trim()).take(96)
                lib == null || custom == null -> if (sysName != null) w.get(R.string.stats_driver_system_named, sysName) else w.get(R.string.stats_driver_system)
                else -> statsDriver   // a bundled driver's release name, or a dev driver's file
            }
        }
        driverIdNow = when { custom == null -> "system"; dev != null -> "custom"; userDriver != null -> "user"; else -> stepDriver.id }
        session?.put("driver", if (userDriver == null) statsDriver else "User driver")
        if (custom == null) driverEvidence("system", null)
        userDriverNow = userDriver?.takeIf { custom != null }
        val cpuinfo = files.cpuInfo
        val rendererPick = GpuRules.autoRenderer(gpu != null && gpu.vulkan11, gpu != null && gpu.canParallel, custom != null, gpuFamily,
            GpuRules.littleCoresOnly(cpuinfo), upscale, tryStock = trialPick != null && level < chain.value.size)
        // Past the chain's last driver the trial runs GLideN64 on the system driver.
        val trialGl = trialPick != null && level >= chain.value.size
        val parallelForGpu = rendererPick.value == "parallel" && !trialGl
        // A game Auto runs on GLideN64 (GpuRules.gameRenderer, empty since 2026-12-09); the GPU's own pick still goes to
        // Settings' "Auto · ..." below.
        val gamePick = if (parallelForGpu) GpuRules.gameRenderer(earlyMd5()) else null
        val parallel = parallelForGpu && gamePick == null
        if (!parallel && speed != null) {
            // Only parallel-RDP's speed is compared (the driver doesn't change GLideN64)
            speedTry?.let { speed?.failed(it.level, false) }
            speed = null; speedTry = null
        }
        if (gpu != null && gpu.vulkan11 && gpu.storage16 == 0) JLog.i(TAG, "GPU ${gpu.name}: no 16-bit or 8-bit storage buffers, parallel-RDP uses its 32-bit fallback")
        JLog.i(TAG, "GPU: ${gpu ?: "no Vulkan"}, driver ${if (custom != null) lib!!.relativeTo(gpuDriverDir).path else "system"}, " +
            "default renderer ${if (parallel) "parallel" else "gliden64"}")
        // Which rule picked what (README item 38 e: a tester's log says it).
        JLog.i(TAG, "GPU rules: family $systemFamily; Auto drivers: ${chain.rule}; Auto renderer: ${rendererPick.rule}; " +
            "trial: ${trialPick?.what ?: rendererLevel?.let { "off (renderer picked), Auto's driver at level $level" } ?: "off (driver or renderer not left on Auto)"}${if (trialGl) ", so GLideN64" else ""}" +
            (gamePick?.let { "; this game: ${it.rule}" } ?: ""))
        // The same for reports (2026-11-09): which rules picked the driver and renderer, the trial's level, and
        // whether Auto picked at all (Settings did when autoOnly is false; the rules then say what Auto would pick).
        // trialLevel stays 0-2 for the server (0 Auto's first driver, 1 a later one, 2 GLideN64); the drivers tried and
        // what each did go in the driver rule.
        val pickNote = (if (autoInstead != null) "picked $videoDriver ${pickFailed}, so ${autoInstead.id}; " else "") +
            (speedTry?.let { "speed try ${stepDriver.id}${if (it.fromList) " (list)" else ""} over ${chain.value.getOrNull(level)?.id}; " } ?: "")
        gpuWhy = GpuWhy((pickNote + trialRule(auto.rule, stepDriver, trialPick)).take(120), gamePick?.rule ?: rendererPick.rule,
            trialPick?.level?.let { if (trialGl) 2 else if (it == 0) 0 else 1 }, if (autoOnly) "auto" else "user")
        // What Auto picks here, for Settings › Video's "Auto · ..." (the launcher can't probe Vulkan itself):
        // the renderer by GPU, and the driver that ran when nothing but Auto chose it (a dev driver in
        // files/drivers counts: it is what Auto uses then).
        val prefs = getSharedPreferences("device", MODE_PRIVATE).edit()
        // (GLideN64 picked loads no driver, so it says nothing about either; nor does a start past the chain's end.)
        // A picked renderer on the trial's stock driver reads as GLideN64 here, though Auto runs parallel-RDP there: kept as Auto left it.
        if (!glPicked && (rendererLevel == null || parallelForGpu)) prefs.putString("auto_renderer", if (parallelForGpu) "parallel" else "gliden64")
        // (A game on its own level, after a driver failed with it alone, says nothing about the others.)
        if (devString("driver") == null && videoDriver == null && !glPicked && (rendererLevel == null || rendererLevel == level) && trialPick?.gameOnly != true) {
            prefs.putString("driver", when {
                level > sharedLevel -> chain.value.getOrNull(sharedLevel)?.id
                custom == null -> "system"
                dev != null -> "custom"
                speedTry != null -> chain.value.getOrNull(level)?.id ?: stepDriver.id
                gameDrv != null -> chain.value.getOrNull(runLevel)?.id ?: stepDriver.id
                else -> stepDriver.id
            })
            if (trialTested && sharedLevel in 1 until chain.value.size) prefs.putString(com.joeysretro.joey64.video.PipelineWarmup.FELL_PREF, install) else prefs.remove(com.joeysretro.joey64.video.PipelineWarmup.FELL_PREF)
            // Beside "driver", never alone: after an update with a new first pick, a start with a picked driver would make the old
            // one read as a driver the trial moved to (GpuRules.carryOver, PipelineWarmup.ranField).
            chain.value.firstOrNull()?.let { prefs.putString("driver_first", it.id) }
        }
        speedNote()?.let { prefs.putString("speed_note", it) }
        prefs.apply()
        devString("renderer")?.let { return it }
        // Settings › Video › Renderer: parallel-RDP only where it can start (Vulkan 1.1), else
        // the core crashes; it may still draw wrong on a stock Adreno driver, which is the user's choice there.
        return when (video[com.joeysretro.joey64.video.VideoKey.Renderer]) {
            "gliden64" -> "gliden64"
            "parallel" -> if (gpu != null && gpu.canParallel) "parallel"
                else { JLog.w(TAG, "Renderer parallel-RDP picked, but this GPU can't run it: GLideN64"); "gliden64" }
            else -> if (parallel) "parallel" else "gliden64"
        }
    }

    private var gpuName = ""
    private var gpuFamily = GpuRules.Family(GpuRules.Vendor.OTHER, 0, "")
    private var storageRangeMb = 0
    private var customDriverInUse = false
    private var bundledDriverInUse: GpuRules.Driver? = null
    /** Why this start ran its driver and renderer, for reports (setupGpu's "GPU rules:" line). */
    private data class GpuWhy(val driverRule: String, val rendererRule: String, val trialLevel: Int?, val pickedBy: String)
    private var gpuWhy: GpuWhy? = null
    /** Auto's start-up trial on this GPU; null when the driver or renderer was picked. */
    private var trial: GpuTrial? = null
    /** Whether the trial's start was taken back: once only (code audit 3, p1 L7). */
    private var trialCancelled = false
    private fun cancelTrial() { if (!trialCancelled) { trialCancelled = true; trialLeft = trial; trial?.leave(); if (speedTry != null) speed?.cancel() } }
    /** The trial whose start was taken back, until the game is closed: a driver that crashes while closing still counts. */
    private var trialLeft: GpuTrial? = null
    private fun trialClosed() { trialLeft?.cancel(); trialLeft = null }
    /** The drivers Auto tries on this GPU (GpuRules.chain) and this start's place in the trial, from [setupGpu]. */
    private var trialChain: List<GpuRules.Driver> = emptyList()
    private var trialInfo: GpuTrial.Pick? = null
    /** The system GPU's name, the trial's key with the install. */
    private var trialGpuName = "none"
    /** [trialGpuName] as the trial's levels are kept under ([GpuRules.trialKey]). */
    private var trialKey = "none"
    private var trialGameDriver: GpuRules.Driver? = null
    /** The system GPU is one we test ([GpuRules.tested]): the watch doesn't fail its pick for a black screen. */
    private var trialTested = false
    /** A trial restart is under way: onCreate stops and onDestroy does nothing (the process is ended for the next start). */
    private var trialRestarting = false

    /**
     * Before the game loads: this start's driver can't work ([reason]: it doesn't load, or lacks what parallel-RDP needs),
     * so the trial moves to the next one and the game screen starts again with it, no game start spent (gputry
     * mockup: "checked off quietly").
     */
    private fun trialFailNow(reason: String) {
        val t = trial ?: return
        val name = trialChain.getOrNull(trialInfo?.level ?: 0)?.shown ?: "?"
        if (!t.fail(reason, anyGame = true)) return
        t.decide(); noteFell(t.deviceLevel())
        JLog.w(TAG, "GPU trial: $name $reason, starting again with the next driver")
        trialRestarting = true
        plannedRestart("trial", when (reason) {
            "not in this build" -> "missing"
            "doesn't load on this GPU", GpuRules.LOAD -> "load"
            else -> "unsupported"
        })
        finish()
        trialRestart()
    }

    /**
     * The device trial moved to [level]: its driver is the one the next start runs, noted now, so that start and the library's
     * warm-up prepare that driver's pipelines and not the failed one's (PipelineWarmup.key and warmDriver). Before the start
     * that runs it, which looks for its warm-up before [setupGpu]. Past the last driver (GLideN64) there is nothing to prepare.
     */
    private fun noteFell(level: Int) {
        if (level !in 1 until trialChain.size) return
        val e = getSharedPreferences("device", MODE_PRIVATE).edit().putString("driver", trialChain[level].id).putString("driver_first", trialChain[0].id)
        if (trialTested) e.putString(com.joeysretro.joey64.video.PipelineWarmup.FELL_PREF, packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString())
        e.commit()
    }

    // ---- Auto's speed check (drvspeed mockup 2026-11-15, scratchpad build_drvspeed.py) ----
    private var speed: GpuSpeed? = null
    /** This start's try of a faster driver; null on the good level. */
    private var speedTry: GpuSpeed.Try? = null
    /** The trial's good level, and the level this start runs (the try's or the good one). */
    private var speedGood = 0
    private var speedLevel = 0
    private var speedMd5: String? = null
    private var speedInstall = ""
    /** The try's picture showed. */
    private var speedDrew = false

    private fun chainName(level: Int) = trialChain.getOrNull(level)?.shown ?: "?"

    /** The try's driver can't work here ([reason], for the log): failed, and the game screen starts again on the good level. */
    private fun speedFailNow(reason: String) {
        val t = speedTry ?: return
        speed?.failed(t.level, true)
        JLog.w(TAG, "GPU speed: ${chainName(t.level)} $reason, starting again with ${chainName(speedGood)}")
        trialRestarting = true
        plannedRestart("trial", when (reason) {
            "not in this build" -> "missing"
            "doesn't load on this GPU", GpuRules.LOAD -> "load"
            else -> "unsupported"
        })
        finish()
        trialRestart()
    }

    /** At the start: pop-up 1 or 4 for a try's first start, or the word that the last try didn't start. */
    private fun speedStartPopup(gone: GpuSpeed.Start.Gone?) {
        val p = when {
            gone != null -> {
                JLog.w(TAG, "GPU speed: ${chainName(gone.level)} didn't start (${gone.why.ifEmpty { "checks" }}), back to ${chainName(speedGood)}")
                InGamePopup("gpuspeed", InGamePopup.Kind.GpuBack, getString(R.string.ingame_gpu_speed_gone, chainName(gone.level)),
                    getString(R.string.ingame_gpu_back_to, chainName(speedGood)), "")
            }
            speedTry?.begun == false -> speedTry!!.let { t ->
                JLog.i(TAG, "GPU speed: trying ${chainName(t.level)} over ${chainName(speedGood)}${if (t.fromList) " (the reports' list)" else ""}")
                if (t.fromList) InGamePopup("gpuspeed", InGamePopup.Kind.GpuFaster,
                    getString(R.string.ingame_gpu_faster_reports, trialGpuName.replace("(TM)", "").replace(Regex("\\s+"), " ").trim()),
                    getString(R.string.ingame_gpu_switching, chainName(t.level)), getString(R.string.ingame_gpu_checks))
                else InGamePopup("gpuspeed", InGamePopup.Kind.GpuFaster, getString(R.string.ingame_gpu_trying), chainName(t.level),
                    getString(R.string.ingame_gpu_below_full, chainName(speedGood)))
            }
            else -> null
        } ?: return
        overlay?.show(p) ?: earlyPops.add(p)
    }

    /** No picture in time on the try's driver: card 3, then the game screen starts again on the good level. */
    private fun speedNoPicture() {
        val t = speedTry ?: return
        speed?.failed(t.level, false)
        trial = null; speedTry = null
        JLog.w(TAG, "GPU speed: ${chainName(t.level)} drew no picture, back to ${chainName(speedGood)}")
        if (!menuOpen) overlay?.screen = com.joeysretro.joey64.launcher.ingame.GpuTrialCard.speedCard(com.joeysretro.joey64.launcher.text.ContextWords(this), chainName(t.level), chainName(speedGood))
        fpsHandler.postDelayed({ restartForTrial() }, TRIAL_CARD_MS)
    }

    /** Settings' "speed_note" ([GpuSpeed.savedNote], for this install): each tried driver's work a frame here, the one in use first, then fastest first, failed last. */
    private fun speedNote(): String? {
        val sp = speed ?: return null
        val sum = sp.summary()
        if (sum.size < 2) return null
        val ordered = sum.entries.sortedWith(compareBy({ it.key != speedGood }, { it.value == null }, { it.value ?: 0.0 }))
        return ordered.mapNotNull { (l, ms) -> trialChain.getOrNull(l)?.let { "${it.id}:${ms?.let { m -> "%.1f".format(java.util.Locale.ROOT, m) } ?: "-"}" } }
            .joinToString(",").let { GpuSpeed.savedNote(speedInstall, it) }
    }

    /** Work a frame over stretches of normal play, every [SPEED_POLL_MS]; added to the store every [SPEED_FLUSH_MS]. */
    private val speedBuf = DoubleArray(2)
    /** The work totals when this game loaded (the host's count the whole process). */
    private val workBase = DoubleArray(2)
    /** This start's driver for reports: a [GpuRules.Driver] id, "system" or "custom" (a dev driver). */
    private var driverIdNow = "system"
    /** The user's added driver this start runs (queue 5k). */
    private var userDriverNow: com.joeysretro.joey64.video.UserDriver? = null
    /** Made once the start's resolution is known (onCreate). */
    private var speedMeter = GpuSpeed.Meter(null)
    private var speedFlushAt = 0L
    /** The resolution this start's first picture was drawn at is known, and the speed check goes by it. */
    private var speedStartKnown = false
    private val speedSample = object : Runnable {
        override fun run() {
            if (speed == null || isFinishing || quitting) return
            NativeBridge.workTotals(speedBuf)
            val now = android.os.SystemClock.elapsedRealtime()
            val run = NativeBridge.framesRun()
            val ok = sessionCounting && !slowMotion && !rewindHeld && !net.inRoom && (speedTry == null || speedDrew)
            if (!speedStartKnown && playUpscale != null) com.joeysretro.joey64.video.ResStep.drawn(NativeBridge.resolutionAtStart())?.let {
                speedStartKnown = true
                speed?.startedAt(it, speedMeter)
                JLog.i(TAG, "GPU speed: this start is drawn at ${it.label}")
            }
            speedMeter.sample(GpuSpeed.Measure(speedBuf[0], speedBuf[1].toLong(), now, run.toLong()), ok,
                if (playUpscale == null) null else com.joeysretro.joey64.video.ResStep.drawn(NativeBridge.resolutionSettled())?.option)
            if (now - speedFlushAt >= SPEED_FLUSH_MS) speedFlush(true)
            fpsHandler.postDelayed(this, SPEED_POLL_MS)
        }
    }

    /** Adds the stretch so far and asks what's next; [popups]: on screen (not from onStop). */
    private fun speedFlush(popups: Boolean) {
        speedFlushAt = android.os.SystemClock.elapsedRealtime()
        val sp = speed ?: return
        val md5 = speedMd5 ?: return
        sp.measure(md5, speedLevel, speedMeter.take())
        val skip = trialInfo?.history?.map { it.first }?.toSet().orEmpty() + GpuRules.speedSkip(gpuFamily, trialChain)
        when (val v = sp.judge(md5, speedLevel, speedGood, NativeBridge.contentFps(), skip)) {
            is GpuSpeed.Verdict.Next -> JLog.i(TAG, "GPU speed: ${chainName(speedGood)} is slow in this game, ${chainName(v.level)} next start")
            is GpuSpeed.Verdict.Kept -> {
                GpuTrial(trialStore(), speedInstall, trialKey, trialChain.size, md5).keep(v.level)
                speedGood = v.level; speedTry = null
                JLog.i(TAG, "GPU speed: ${chainName(v.level)} kept, faster than ${chainName(v.from)}")
                if (trialInfo?.gameOnly != true) getSharedPreferences("device", MODE_PRIVATE).edit().putString("driver", trialChain.getOrNull(v.level)?.id).apply()
                if (popups) overlay?.show(InGamePopup("gpuspeed", InGamePopup.Kind.GpuOk, getString(R.string.ingame_gpu_faster_found), chainName(v.level),
                    getString(R.string.ingame_gpu_from_now_on)))
            }
            is GpuSpeed.Verdict.Back -> {
                speedTry = null
                JLog.i(TAG, "GPU speed: ${chainName(v.level)} ${if (v.compared) "wasn't faster than" else "can't be compared at this resolution with"} ${chainName(v.to)}, back to it")
                if (popups && v.compared) overlay?.show(InGamePopup("gpuspeed", InGamePopup.Kind.GpuBack, getString(R.string.ingame_gpu_not_faster, chainName(v.level)),
                    getString(R.string.ingame_gpu_back_to, chainName(v.to)), getString(R.string.ingame_gpu_next_start)))
            }
            GpuSpeed.Verdict.None -> {}
        }
        speedNote()?.let { getSharedPreferences("device", MODE_PRIVATE).edit().putString("speed_note", it).apply() }
    }

    /** The same start again (the same game, state and extras), for the trial's next driver. */
    /** Starts this game again in a new process, over the library when that is where it came from. */
    private fun trialRestart() =
        RestartActivity.restart(this, trialNextStart(), library = com.joeysretro.joey64.launcher.LauncherActivity.started)

    private fun trialNextStart(): Intent = Intent(intent).apply {
        component = intent.component
        removeExtra(EXTRA_PLAY_NOTE)
        keepOutsideAnswer(this)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (data != null) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /**
     * A restart of a start from another app whose Continue on Play was answered keeps that answer (checkOutsideStart):
     * a one-time token in [i], the answer in prefs.
     */
    private fun keepOutsideAnswer(i: Intent) {
        i.removeExtra(EXTRA_TRIAL_TOKEN)
        if (outsideStart && outsideChecked && !pickingStart) outsideAnswer(i, outsideLoad)
    }

    private fun outsideAnswer(i: Intent, load: String?) {
        val tok = java.util.UUID.randomUUID().toString()
        getSharedPreferences(TRIAL_RESTART_PREFS, MODE_PRIVATE).edit()
            .putString("token", tok).putString("load", load ?: "").commit()
        i.putExtra(EXTRA_TRIAL_TOKEN, tok)
    }

    /**
     * The state a restart of this play loads ([load], null: none). A start from another app stays one, with nothing asked
     * this once: when Android builds that screen again after a close in the background, it asks as any start of its kind.
     */
    private fun restartFrom(i: Intent, load: String?) {
        i.removeExtra(EXTRA_LOAD_STATE); i.removeExtra(EXTRA_TRIAL_TOKEN)
        if (outsideStart) { i.putExtra(EXTRA_OUTSIDE_START, true); outsideAnswer(i, load) }
        else { i.removeExtra(EXTRA_OUTSIDE_START); if (load != null) i.putExtra(EXTRA_LOAD_STATE, load) }
    }

    /**
     * The driver rule for reports (at most 120 characters, the server's limit): this start's driver, the ones that failed
     * before it with what each did, then Auto's rule.
     */
    private fun trialRule(rule: String, d: GpuRules.Driver, pick: GpuTrial.Pick?): String {
        if (pick == null) return rule.take(120)
        val failed = pick.history.joinToString(",") { (l, r) -> "${trialChain.getOrNull(l)?.id ?: "l$l"}:${trialShort(r)}" }
        val head = if (pick.good) "${d.id} good" else "trial ${d.id}"
        return (if (failed.isEmpty()) "$head; $rule" else "$head; failed $failed; $rule").take(120)
    }

    private fun trialShort(reason: String) = when (reason) {
        GpuTrial.NO_PICTURE -> "black"
        GpuTrial.NO_SWAPCHAIN -> "noswap"
        GpuTrial.STOPPED -> "died"
        "doesn't load on this GPU" -> "noload"
        "no Vulkan" -> "novk"
        "no Vulkan 1.1" -> "vk10"
        "no 8- or 16-bit storage" -> "nostorage"
        "not in this build" -> "missing"
        else -> reason.take(12)
    }

    /** The trial's card as the game opens: a driver tried before this one failed (screens 1-2), or none worked (3b-3c). */
    private fun trialCardAtStart() {
        val p = trialInfo ?: return
        if (trial == null || p.good) return
        val names = trialChain.map { it.shown }
        val o = overlay ?: return
        if (p.level >= names.size) {
            if (p.told || p.history.isEmpty()) return
            JLog.i(TAG, "GPU trial: no driver drew, GLideN64; the end card is up")
            menuOpen = true; sessionMark(); NativeBridge.pause(true)
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.GpuNone(
                com.joeysretro.joey64.launcher.ingame.GpuTrialCard.steps(com.joeysretro.joey64.launcher.text.ContextWords(this), names, p.history, p.level),
                com.joeysretro.joey64.reports.ReportPrefs.on(this))
            return
        }
        com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(com.joeysretro.joey64.launcher.text.ContextWords(this), names, p.history, p.level)?.let { o.screen = it }
    }

    /** The trial's driver showed a picture: it's the one from now on; the card goes and, after failures, the pop-up says so (3a). */
    private fun trialDrew() {
        val t = trial ?: return
        val before = t.deviceLevel()
        t.drew(); trial = null
        // The same game drew here and not on the drivers before: they are out for every game.
        if (t.deviceLevel() != before) { noteFell(t.deviceLevel()); JLog.i(TAG, "GPU trial: it was the driver, every game starts at level ${t.deviceLevel()} now") }
        if (speedTry != null && !speedDrew) { speedDrew = true; speed?.drew(); JLog.i(TAG, "GPU speed: ${chainName(speedLevel)} drew a picture") }
        JLog.i(TAG, "GPU trial: a picture was drawn, good")
        val p = trialInfo ?: return
        if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.GpuTry) overlay?.screen = null
        if (!p.good && p.history.isNotEmpty() && p.level < trialChain.size) {
            val p2 = InGamePopup("gpuok", InGamePopup.Kind.GpuOk, getString(R.string.ingame_gpu_prdp_running), getString(R.string.ingame_gpu_with, trialChain[p.level].shown),
                getString(R.string.ingame_gpu_from_now_on), stayMs = 5_000)
            overlay?.show(p2) ?: earlyPops.add(p2)
        }
    }

    /**
     * When Android ended this app's last main process for low memory (lmkd): REASON_LOW_MEMORY, or a kill whose
     * description names the low-memory killer; null otherwise. The trial compares it with its start's time.
     */
    private val lastMemoryKill: android.app.ApplicationExitInfo? by lazy {
        if (Build.VERSION.SDK_INT < 30) null else try {
            // The main process's newest end: the :restart and :texconv processes end on their own (a trial restart's
            // :restart exit is newer than the game's).
            val x = getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(packageName, 0, 8)
                .firstOrNull { it.processName == packageName && it.pid != android.os.Process.myPid() }
            val lmk = x != null && (x.reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY ||
                (x.description ?: "").lowercase().let { "lmk" in it || "low memory" in it })
            if (lmk) JLog.i(TAG, "the last process was ended for low memory (${x?.reason}, ${x?.description})")
            if (lmk) x else null
        } catch (e: Exception) { null }
    }
    /** Whether Android recorded a crash of this app's process [pid] since [since] (a driver that crashed while a left start was closing). */
    private fun crashedSince(pid: Int, since: Long): Boolean = Build.VERSION.SDK_INT >= 30 && try {
        getSystemService(android.app.ActivityManager::class.java).getHistoricalProcessExitReasons(packageName, pid, 0)
            .any { it.timestamp >= since && it.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE }
    } catch (e: Exception) { false }

    private val lastMemoryKillAt: Long? get() = if (Build.VERSION.SDK_INT >= 30) lastMemoryKill?.timestamp else null
    private val lastMemoryKillPid: Int? get() = if (Build.VERSION.SDK_INT >= 30) lastMemoryKill?.pid else null

    /** No picture in time (the watch): the next driver, said on the card, then the game screen starts again with it. */
    private fun trialNoPicture() {
        val t = trial ?: return
        val p = trialInfo ?: return
        if (!t.fail(GpuTrial.NO_PICTURE)) return
        trial = null
        val after = t.decide()
        noteFell(t.deviceLevel())
        val names = trialChain.map { it.shown }
        JLog.w(TAG, "GPU trial: ${names.getOrNull(p.level)} drew no picture, restarting with level ${after.level}")
        val card = com.joeysretro.joey64.launcher.ingame.GpuTrialCard.tryCard(com.joeysretro.joey64.launcher.text.ContextWords(this), names, after.history, after.level)
        if (card != null && !menuOpen) overlay?.screen = card
        // Long enough to read the card's line before the screen goes.
        fpsHandler.postDelayed({ restartForTrial() }, TRIAL_CARD_MS)
    }

    /** The game screen again in a fresh process with the trial's next level; nothing is saved (the picture never showed). */
    private fun restartForTrial(why: String = "noPicture") {
        if (quitting || isFinishing) return
        quitting = true
        sessionEnd = "next"
        keepRecovery = true
        stateHandler.removeCallbacks(recoveryTick)
        plannedRestart("trial", why)
        if (owner === this) { NativeBridge.stop(); owner = null }
        finish()
        trialRestart()
    }

    private fun trialStore() = object : GpuTrial.Store {
        val prefs = getSharedPreferences("gpu_trial", MODE_PRIVATE)
        override fun get(key: String) = prefs.getString(key, null)
        // commit: on disk before the start that may crash
        override fun put(key: String, value: String?) { prefs.edit().putString(key, value).commit() }
        override fun keys(): Set<String> = prefs.all.keys
    }

    /** GpuRules' switches, unless --es env (a variable) or --es opts (a core option, applied after these) sets them. */
    private fun applyGpuSettings(list: List<GpuRules.Setting>) {
        val toSet = GpuRules.envToSet(list) { android.system.Os.getenv(it) != null }.toSet()
        for (st in list) {
            if (st.coreOption) NativeBridge.setOption(st.key, st.value)
            else if (st in toSet) {
                android.system.Os.setenv(st.key, st.value, true)
                // The chip table's present lead (GpuRules.PACE_LEAD_US): marked, so the dev switch N64_PACE_DEADLINE=1 can
                // set it aside (vk_context.cpp paceFrame) while a --es env N64_PACE_BASE_US still wins.
                if (st.key == "N64_PACE_BASE_US") { android.system.Os.setenv("N64_PACE_LEAD_TABLE", "1", true); settingsEnvKeys.add("N64_PACE_LEAD_TABLE") }
            }
            else continue
            JLog.i(TAG, "GPU setting ${st.key}=${st.value} (${st.rule})")
        }
    }

    /**
     * Watches a trial start for a picture: a drawn frame that isn't black (a driver that can't run parallel-RDP's shaders
     * draws frames, all black, so a drawn frame alone doesn't count; 2026-11-15). The frame is read back off the main
     * thread. No frame by [TRIAL_NO_FRAME_MS] of play, or only black ones by [TRIAL_BLACK_MS], is "no picture": the next
     * driver. Time with the menu or another popup up doesn't count; in a netplay room it never fails (the room may wait).
     * On a GPU we test the pick is never failed for its picture (2026-11-15 night: it changes only for a broken
     * game, by a per-game rule): a dark first scene after an update stepped it down (review 2026-11-15). Where nothing
     * is judged (that, a known-good level) a drawn frame is enough and no frame is read back: reading one every 0.5 s
     * went on all session in a dark game.
     */
    private var trialRunMs = 0L
    // Shader compiles before the first picture don't count toward no picture (GpuTrial.CompileWait, 2026-12-01).
    private val trialCompile = GpuTrial.CompileWait()
    private var trialBuildLogged = false
    @Volatile private var trialChecking = false
    private val trialCheck by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "joey64-gputrial") } }
    /**
     * Card 4 of the vrudl mockup: a Voice Recognition Unit game without the microphone permission shows "Microphone off"
     * once each play, the first time player 1 holds Z to talk (the game turns the unit's mic on: `vruMicAsks`), for 6 s.
     */
    private var micOffWatch = false
    private val micPrompt = com.joeysretro.joey64.voice.MicPrompt()
    /**
     * 2S Pikachu report (2026-12-08): Android can hand an app's microphone recording silence when another app holds the
     * mic (CDD 5.4, an always-on assistant say), and vru.cpp can't tell that from a quiet room. From Android 10 the
     * recording's own configuration says so: each time our recording starts, stops or changes, the app log gets one
     * "voice:" line with its input and whether Android silenced it, so the next Share log shows it.
     */
    private var micSilencedCb: android.media.AudioManager.AudioRecordingCallback? = null
    private var micSilencedLast: String? = null

    private fun watchMicSilenced() {
        if (android.os.Build.VERSION.SDK_INT < 29 || micSilencedCb != null) return
        val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
        val cb = object : android.media.AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>?) {
                val line = if (configs.isNullOrEmpty()) "voice: microphone recording ended"
                else configs.joinToString("; ", "voice: microphone recording, ") {
                    "source ${it.audioSource}, device type ${it.audioDevice?.type ?: -1}, " + // never its name: a report can carry this log
                        if (it.isClientSilenced) "SILENCED by Android (another app holds the mic)" else "not silenced"
                }
                if (line != micSilencedLast) { micSilencedLast = line; JLog.i(TAG, line) }
            }
        }
        am.registerAudioRecordingCallback(cb, null)
        micSilencedCb = cb
    }
    private var micOffPikachu = true
    private var micOffShown = false
    private val micOffCheck = object : Runnable {
        override fun run() {
            if (!micOffWatch || micOffShown || isFinishing || quitting) return
            if (micPrompt.ready() && NativeBridge.vruMicAsks() > 0) {
                micOffShown = true
                if (micAllowed()) {
                    watchMicSilenced()
                    return
                }
                JLog.i(TAG, "voice: the game listened with the microphone off")
                val p = InGamePopup("micoff", InGamePopup.Kind.MicOff, getString(R.string.ingame_mic_off_label),
                    getString(if (micOffPikachu) R.string.ingame_mic_pikachu else R.string.ingame_mic_game),
                    getString(R.string.ingame_mic_allow), stayMs = 6_000)
                overlay?.show(p) ?: earlyPops.add(p)
                return
            }
            fpsHandler.postDelayed(this, MIC_POLL_MS)
        }
    }

    /** Hey You, Pikachu! (any region): the game card 4 is about. */
    /** [code]'s game listens through a speech model Joey64 has to offer, as askMicForVoice. */
    private fun speech(code: String?) = com.joeysretro.joey64.voice.SpeechModels.forCode(code)?.md5 != null

    /**
     * Only black pictures for [TRIAL_BLACK_MS] of play and as many seconds of the game itself (frames run at its rate),
     * or for [TRIAL_BLACK_MAX_MS] whatever the speed: a device running the game at a third of full speed (reports 250-261,
     * Adreno 610/619 on the system driver) had played only about 7 s of it, often still a dark boot or logo, when the
     * trial called it black (2026-12-01: so the time counts emulated frames, not seconds).
     */
    private fun blackLongEnough(): Boolean {
        if (trialRunMs < TRIAL_BLACK_MS) return false
        if (trialRunMs >= TRIAL_BLACK_MAX_MS) return true
        val fps = NativeBridge.contentFps().takeIf { it > 1.0 } ?: 60.0
        return NativeBridge.framesRun() >= TRIAL_BLACK_MS / 1000.0 * fps
    }

    /** Set when this start runs a driver picked in Settings for the first time: notes it as a failed load. */
    private var swapPickFailed: (() -> Unit)? = null
    /** This start runs one of Auto's bundled drivers that hasn't drawn yet, on trial or tried for speed ([swapWatch]). */
    private var swapAuto = false
    private var swapStall = SwapStall(SWAP_PICK_MS, SWAP_PICK_RISES)

    /**
     * Auto's driver can't make a swapchain here, whatever the game: out for this install at once, not after the 10 s the
     * watch for a picture gives a slow start, and the game screen starts again on the next driver, or on the one from before a
     * speed try (whose pop-up says so).
     */
    private fun swapAutoFailed(fails: Int) {
        val t = trial ?: return
        val st = speedTry
        if (st != null) speed?.failed(st.level, true) else { if (!t.fail(GpuTrial.NO_SWAPCHAIN, anyGame = true)) return; t.decide(); noteFell(t.deviceLevel()) }
        JLog.w(TAG, "GPU ${if (st != null) "speed" else "trial"}: ${chainName(st?.level ?: trialInfo?.level ?: 0)} made no swapchain in $fails tries, " +
            "starting again with ${if (st != null) chainName(speedGood) else "the next driver"}")
        trial = null; speedTry = null
        restartForTrial("swapchain")
    }

    /**
     * A picked driver whose swapchain never comes (every create fails, the run loop retrying every 250 ms, a black screen
     * for good): after 5 s of it ([SwapStall]) before any picture it is a failed pick, and the game screen starts again
     * on Auto's pick with the GpuNote pop-up, as for a driver that doesn't load. Only until the first picture.
     */
    private val swapWatch = object : Runnable {
        override fun run() {
            if (swapPickFailed == null && !swapAuto) return
            if (isFinishing || quitting || NativeBridge.framesDrawn() > 0) { swapPickFailed = null; swapAuto = false; return }
            val n = NativeBridge.swapchainFails()
            val steady = resumed && surfaceUp && !menuOpen && !hotkeyPaused
            if (!swapStall.tick(android.os.SystemClock.elapsedRealtime(), n, steady)) { fpsHandler.postDelayed(this, SWAP_POLL_MS); return }
            if (swapAuto) { swapAuto = false; swapAutoFailed(n); return }
            val fail = swapPickFailed ?: return
            swapPickFailed = null
            fail()
            trialRestarting = true
            plannedRestart("swapWatch", "swapchain")
            finish()
            trialRestart()
        }
    }

    // Preparing graphics (prepgfx mockup 2026-12-07): the core's wait before the first frame for this game's list.
    // The window shows once the wait has had a real compile (state 2) and has run half a second, never over another card
    // or the pause menu; it goes when the wait ends (built, or skipped) or a picture is drawn.
    private var prepStartedAt = 0L
    private var prepSeenAt = 0L
    private var prepShownAt = 0L
    private var prepLeft: Long? = null // the last time left shown, kept while nothing new is built
    private val prepSamples = ArrayDeque<LongArray>() // (time, built) every poll, the last PREP_RATE_MS kept
    private var prepSkipped = false
    private val prepareWatch = object : Runnable {
        override fun run() {
            if (isFinishing || quitting) return
            val raw = NativeBridge.corePrepare()
            if (raw < 0) return // an older core: no wait
            val now = android.os.SystemClock.elapsedRealtime()
            val done = (raw and 0xffff).toInt()
            val total = ((raw ushr 16) and 0xffff).toInt()
            val state = ((raw ushr 32) and 0xff).toInt()
            val o = overlay
            if (state != 0 && prepSeenAt == 0L) { prepSeenAt = now; session?.action("shader") }
            val over = NativeBridge.framesDrawn() > 0 || (state == 0 && prepSeenAt != 0L)
            if (over || now - prepStartedAt > PREP_WATCH_MAX_MS) {
                if (over) session?.action("render")
                // Timed out with the core still waiting: skip what is left (it builds while the game runs), so taking
                // the window down doesn't leave a black screen.
                if (!over && state != 0) {
                    prepSkipped = true
                    NativeBridge.corePrepareSkip()
                    JLog.i(TAG, "Preparing graphics: still waiting after ${PREP_WATCH_MAX_MS / 1000} s, skipped")
                }
                if (o?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing) { o.screen = null; nextCardSoon() }
                if (prepShownAt != 0L) JLog.i(TAG, "Preparing graphics: window closed after ${now - prepShownAt} ms, $done of $total${if (prepSkipped) ", skipped" else ""}")
                return
            }
            if (state == 2 && !prepSkipped && now - prepSeenAt >= PREP_SHOW_AFTER_MS && o != null && !menuOpen &&
                (o.screen == null || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading)) {
                if (prepShownAt == 0L) {
                    prepShownAt = now
                    JLog.i(TAG, "Preparing graphics: window up, $done of $total built")
                }
                // Seconds left from the last PREP_RATE_MS's rate, once 4 s of it are seen; up to 5 s. The first ones come out of
                // the list in a burst (RG353P Conker: 20 in 6 s, then 1 a second), so the rate since the wait began said 10 s
                // with 19 left.
                prepSamples.addLast(longArrayOf(now, done.toLong()))
                while (prepSamples.size > 1 && now - prepSamples.first()[0] > PREP_RATE_MS) prepSamples.removeFirst()
                val first = prepSamples.first()
                val left = if (done < total && now - first[0] >= 4000 && done > first[1]) {
                    val s = (total - done).toLong() * (now - first[0]) / (done - first[1]) / 1000
                    ((s + 4) / 5 * 5).coerceAtLeast(5)
                } else if (done < total) prepLeft else null
                prepLeft = left
                o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing(
                    startTitle() ?: earlySaveName() ?: "", done, total, left, hotkeys.button,
                    importWait = !warmAfterUpdate) // the core waits after no update too: the biggest shaders with an empty cache
            }
            fpsHandler.postDelayed(this, PREP_POLL_MS)
        }
    }

    private val trialWatch = object : Runnable {
        override fun run() {
            if (trial == null || isFinishing || quitting) return
            val scr = overlay?.screen
            val drawn = NativeBridge.framesDrawn() > 0
            if (!menuOpen && !hotkeyPaused && resumed && (scr == null || scr is com.joeysretro.joey64.launcher.ingame.PauseScreen.GpuTry)) {
                if (!drawn && trialCompile.building(NativeBridge.coreCompiling(), TRIAL_POLL_MS)) {
                    if (!trialBuildLogged) { trialBuildLogged = true; JLog.i(TAG, "GPU trial: the driver is compiling shaders, not counted as no picture") }
                } else trialRunMs += TRIAL_POLL_MS
            }
            if (drawn && trialBuildLogged) { trialBuildLogged = false; JLog.i(TAG, "GPU trial: first frame after ${trialCompile.buildingMs} ms of shader compiles") }
            // Out of time, once the last frame check is back (a new one starts every poll, so it's tested first)
            val p = trialInfo
            val net = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
            val speedWait = speedTry != null && !speedDrew
            // (the debug switch N64_TRIAL_BLACK judges a tested GPU too, so the cards can still be seen on our devices)
            val blackDebug = BuildConfig.DEBUG && android.system.Os.getenv("N64_TRIAL_BLACK") != null
            val judged = (p != null && !p.good && p.level < trialChain.size && (!trialTested || blackDebug)) || speedWait
            if (judged && !net && !trialChecking &&
                ((!drawn && trialRunMs >= TRIAL_NO_FRAME_MS) || blackLongEnough())) { if (speedWait) speedNoPicture() else trialNoPicture(); return }
            if (drawn && !judged && !blackDebug) { trialDrew(); return }
            if (drawn && !trialChecking) {
                trialChecking = true
                trialCheck.execute {
                    // Debug: --es env N64_TRIAL_BLACK=0:1 makes those levels' pictures count as black, to see the cards.
                    val fake = BuildConfig.DEBUG && android.system.Os.getenv("N64_TRIAL_BLACK")?.split(':')?.contains("${if (speedTry != null) speedLevel else trialInfo?.level}") == true
                    val lit = !fake && GpuRules.lit(NativeBridge.captureFrame(500))
                    runOnUiThread { trialChecking = false; if (lit && !isFinishing) trialDrew() }
                }
            }
            fpsHandler.postDelayed(this, TRIAL_POLL_MS)
        }
    }

    /**
     * The stats overlay's driver: the bundled ones by their release name (devtools/drivers/bundled.json's "shown", packed
     * as an asset, so it follows a driver update; code audit 3, p7 L2), a dev driver by its file, the system's by what it
     * reports.
     */
    private fun statsDriverName(lib: File?, dev: Boolean, reported: String): String = when {
        lib == null -> "System driver" + reported.substringAfter(", ", "").takeIf { it.isNotEmpty() && it.length <= 24 }?.let { " $it" }.orEmpty()
        dev -> "Dev driver ${lib.name}"
        else -> {
            val file = lib.relativeToOrNull(gpuDriverDir)?.invariantSeparatorsPath ?: lib.name
            val json = try { assets.open(BundledDrivers.ASSET).use { String(it.readBytes(), Charsets.UTF_8) } } catch (e: java.io.IOException) { "" }
            BundledDrivers.shownName(json, file) ?: "Bundled driver $file"
        }
    }

    /** The widescreen and 60 fps codes this game started with (Settings › Video), from [prepareGame]. */
    private var extrasOn = com.joeysretro.joey64.video.ExtrasOn.NONE
    /** The code lines the user left on in Cheats at this start. */
    private var cheatsAtStart: List<String> = emptyList()
    /** This play's [com.joeysretro.joey64.video.GameCrop] key: the header game code ("CZLE"), or "md5:..." for a listed game with none; null before or for a disk alone. */
    private var gameCode: String? = null

    /**
     * On [gameIo]: [rom]'s widescreen and 60 fps versions from its kept cheat lists (the scan downloads them; nothing is
     * fetched here), and the ones Video's rows pick. None while Hardcore is on.
     */
    private fun gameExtras(rom: String, cheats: List<String>, md5: String?): com.joeysretro.joey64.video.ExtrasOn =
        com.joeysretro.joey64.video.ExtrasOn.withOwnMode(gameExtrasFromLists(rom, cheats), romGameCode(rom), videoAtStart,
            com.joeysretro.joey64.achievements.RaHardcore.on(), md5)

    private fun gameExtrasFromLists(rom: String, cheats: List<String>): com.joeysretro.joey64.video.ExtrasOn {
        val keys = headerKeys(rom)
        if (keys.isEmpty()) return com.joeysretro.joey64.video.ExtrasOn.NONE
        // A netplay room (settings audit 2026-12-10, N1/P1): no widescreen or 60 fps codes for any player.
        if (roomPlay && !roomCheatsOld) return com.joeysretro.joey64.video.ExtrasOn.NONE.copy(log = "off in a netplay room")
        val v = videoAtStart
        // With cheats on the lists are read whatever the rows say: one of them may be a widescreen code (its picture's shape, Hardcore).
        if (cheats.isEmpty() && v[com.joeysretro.joey64.video.VideoKey.Widescreen] == "off" && v[com.joeysretro.joey64.video.VideoKey.Fps] == "off")
            return com.joeysretro.joey64.video.ExtrasOn.NONE
        val lists = kotlinx.coroutines.runBlocking { com.joeysretro.joey64.cheats.CheatLists(this@MainActivity).sourcesForGame(keys, download = false) }
            ?: return com.joeysretro.joey64.video.ExtrasOn.NONE.copy(log = "lists not downloaded")
        val x = com.joeysretro.joey64.video.GameExtras.from(lists, keys.first())
        return com.joeysretro.joey64.video.ExtrasOn.of(x, v, com.joeysretro.joey64.achievements.RaHardcore.on())
    }

    /** [rom]'s header (game code, cheat keys, pack name), or null ("" a 64DD disk with no cartridge, or unreadable: logged under [what]). */
    private fun romHeader(rom: String, what: String): com.joeysretro.joey64.launcher.library.RomHeader? = if (rom.isEmpty()) null else try {
        val buf = HeldRom.open(rom).use { i -> ByteArray(0x40).also { b -> if (i.read(b) < b.size) throw java.io.IOException("short ROM") } }
        val order = com.joeysretro.joey64.launcher.library.RomByteOrder.of(buf) ?: throw java.io.IOException("not an N64 ROM")
        order.toBigEndian(buf, buf.size)
        com.joeysretro.joey64.launcher.library.RomReader.parseHeader(buf)
    } catch (e: Exception) {
        JLog.e(TAG, "$what: can't read the ROM header: $e"); null
    }

    /**
     * Voice Recognition Unit games (Hey You, Pikachu!, Densha de Go! 64): the core puts the VRU in controller port 4
     * by the same header game codes, and the host records the microphone while player 1 holds Z (vru.cpp). Android's
     * microphone question comes up here, at the start of such a game only; without the permission the game runs and
     * hears nothing.
     */
    private fun askMicForVoice(rom: String) {
        val code = romHeader(rom, "voice")?.gameCode ?: return
        // Only a game with a speech model to hear it with (audit 0.2.12 app minor); since issue #18 that's all three
        // (Hey You, Pikachu!, Japan's Pikachu, Densha de Go! 64).
        if (com.joeysretro.joey64.voice.SpeechModels.forCode(code)?.md5 == null) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            JLog.i(TAG, "voice: Voice Recognition Unit game, microphone allowed")
            return
        }
        JLog.i(TAG, "voice: Voice Recognition Unit game, asking for the microphone")
        micPrompt.requested()
        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
    }

    private fun micAllowed() =
        checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_MIC) return
        // The game can already be listening while Android's permission dialog is up.
        // On cancellation the result arrays may be empty. Read the current permission.
        if (micPrompt.answered(micAllowed(), micOffWatch && !isFinishing && !isDestroyed && !quitting)) {
            micOffWatch = false
            watchMicSilenced()
        }
    }

    /** [rom]'s header name as texture packs are filed (RomHeader.packName), or null. */
    private fun romPackName(rom: String): String? = romHeader(rom, "texture packs")?.packName?.takeIf { it.isNotEmpty() }

    /** The pack this play uses (null: none), and its name for the picture taken in play. */
    private var texPack: com.joeysretro.joey64.video.TexPack? = null

    /**
     * Texture packs at game start (mockup 2026-11-15, screen 5): the game's pack by Settings › Video's choice, made
     * ready for the core (N64_RDP_TEXPACK), with the pop-up naming it for 4 s; a pack whose folder can't be read gets the
     * orange pop-up and the game plays with its own textures. A minute in, the frame is kept as the pack's picture
     * for Settings (2026-11-15), once.
     */
    private fun setUpTexPack(look: TexLook?) {
        texPack = null
        look ?: return
        val pick = look.pick; val store = look.store; val name = look.name; val ready = look.ready
        if (pick == null || ready == null) {
            if (look.gone) {
                val p = texPackNote(getString(R.string.ingame_texpack_not_found), getString(R.string.ingame_texpack_removed))
                overlay?.show(p) ?: earlyPops.add(p)
            }
            return
        }
        val p = when (ready) {
            is com.joeysretro.joey64.video.TexPackStore.Ready -> {
                android.system.Os.setenv("N64_RDP_TEXPACK", ready.dir.path, true)
                // The pack's warm-up list for this game (the core keeps it and loads its first replacements before the
                // first frame); --es env N64_RDP_TEXPACK_WARM wins.
                if (devString("env")?.contains("N64_RDP_TEXPACK_WARM=") != true)
                    android.system.Os.setenv("N64_RDP_TEXPACK_WARM", com.joeysretro.joey64.video.TexPacks.warmFile(filesDir, pick, name).path, true)
                if (devString("env")?.contains("N64_RDP_TEXPACK_MB=") != true)
                    android.system.Os.setenv("N64_RDP_TEXPACK_MB", texPackMb().toString(), true)
                texPack = pick
                val building = pick.png && !store.isConverted(pick)
                val playsSize = if (pick.png) store.made(pick)?.second ?: pick.size else pick.size
                JLog.i(TAG, "texture packs: ${pick.shown} (${pick.file}, ${com.joeysretro.joey64.video.TexPacks.sizeLabel(playsSize)}) for $name" +
                    if (building) ", converting it this play" else "")
                // The picture waits for a play with the pack whole (while it's converted, HD textures aren't in yet).
                if (!building && !store.shot(pick, "pack").isFile) fpsHandler.postDelayed({ texShot(pick) }, TEXPACK_SHOT_MS)
                InGamePopup("texpack", InGamePopup.Kind.TexPack, getString(R.string.ingame_texpack_label), pick.shown,
                    getString(if (building) R.string.ingame_texpack_getting_ready else R.string.ingame_texpack_hd_as_you_play),
                    stayMs = 4_000)
            }
            is com.joeysretro.joey64.video.TexPackStore.NotReady -> texPackNote(pick, ready, store)
        }
        overlay?.show(p) ?: earlyPops.add(p)
    }

    /** What [lookForTexPack] found: [gone], the pack picked for this game isn't there any more. */
    private class TexLook(val store: com.joeysretro.joey64.video.TexPackStore, val name: String, val gone: Boolean,
                          val pick: com.joeysretro.joey64.video.TexPack?, val ready: com.joeysretro.joey64.video.TexPackStore.Prep?)

    /** On [gameIo]: [setUpTexPack]'s reading. The pack and the data folder's list of packs can be on a card or with another app. */
    private fun lookForTexPack(rom: String): TexLook? {
        val name = romPackName(rom) ?: return null
        val store = com.joeysretro.joey64.video.TexPackStore(this)
        store.finishConversions()
        try { store.adoptKept() } catch (e: Exception) { JLog.w(TAG, "texture packs: reading the data folder's textures/: $e") }
        val index = store.index() ?: return null
        val choice = video[com.joeysretro.joey64.video.VideoKey.TexPack]
        // A pack picked for this game that's gone (its folder removed, or moved on the SD card) falls back to Auto; with no
        // other pack for the game, the orange pop-up says so (Duo 2026-11-16: it started without a word).
        val gone = choice.startsWith(com.joeysretro.joey64.video.TexPacks.PICK) &&
            index.none { it.id == choice.removePrefix(com.joeysretro.joey64.video.TexPacks.PICK) }
        if (gone) JLog.w(TAG, "texture packs: the pack picked for $name isn't in your packs any more, using Auto's")
        val pick = com.joeysretro.joey64.video.TexPacks.pick(index, name, choice, store::playable) ?: return TexLook(store, name, gone, null, null)
        return TexLook(store, name, gone, pick, store.prepare(pick, name))
    }

    private fun texPackNote(title: String, line: String) =
        InGamePopup("texpack", InGamePopup.Kind.TexPackNote, title, getString(R.string.ingame_texpack_own_textures), line)

    /** Why [pick] can't play now: the game goes on with its own textures. */
    private fun texPackNote(pick: com.joeysretro.joey64.video.TexPack, ready: com.joeysretro.joey64.video.TexPackStore.NotReady,
                            store: com.joeysretro.joey64.video.TexPackStore): InGamePopup {
        val words = com.joeysretro.joey64.launcher.text.ContextWords(this)
        val note = { title: String, line: String -> texPackNote(title, line) }
        return when (ready.why) {
            com.joeysretro.joey64.video.TexPackStore.Why.NotCopied -> {
                // Converting in the background, outside play (mockup texpacks4, screen 6): how far, or why it waits.
                val st = com.joeysretro.joey64.video.TexConvStatus.read(store)
                val room = st?.room?.get(pick.id)
                val why = st?.failed?.get(pick.id)
                val cur = st?.cur?.takeIf { st.fresh && it.id == pick.id }
                val doing = getString(if (pick.copies) R.string.ingame_texpack_doing_copying else if (pick.takenOut) R.string.ingame_texpack_doing_taking_out else R.string.ingame_texpack_doing_converting)
                JLog.w(TAG, "texture packs: ${pick.shown} isn't converted yet" + (cur?.let { " (${it.percent}%)" } ?: room?.let { " (waits for room)" }
                    ?: why?.let { " ($it)" } ?: "") + ", playing without it")
                // It starts (or goes on) after this game: the conversion waits while a game is played.
                Thread { com.joeysretro.joey64.video.TexConvert.kick(applicationContext) }.start()
                when {
                    room != null -> note(getString(R.string.ingame_texpack_waits_room), getString(R.string.ingame_texpack_needs_free,
                        com.joeysretro.joey64.video.TexPacks.sizeLabel(room.first), com.joeysretro.joey64.video.TexPacks.sizeLabel(room.second)))
                    why != null && why.cant -> note(getString(R.string.ingame_texpack_cant_use), why.short(words))
                    why != null -> note(getString(R.string.ingame_texpack_cant_convert), why.text(words))
                    cur != null -> note(getString(R.string.ingame_texpack_not_ready), getString(R.string.ingame_texpack_doing_percent, doing, cur.percent))
                    else -> note(getString(R.string.ingame_texpack_not_ready), getString(R.string.ingame_texpack_doing_after, doing))
                }
            }
            com.joeysretro.joey64.video.TexPackStore.Why.NotAPack -> {
                JLog.w(TAG, "texture packs: ${pick.file} doesn't load, playing without it")
                note(getString(R.string.ingame_texpack_cant_read), getString(R.string.ingame_texpack_not_whole, pick.file))
            }
            com.joeysretro.joey64.video.TexPackStore.Why.Unreachable -> {
                JLog.w(TAG, "texture packs: ${pick.file} can't be read, playing without it")
                note(getString(R.string.ingame_texpack_folder_unreachable), getString(R.string.ingame_texpack_pick_again))
            }
        }
    }

    /** The pack while the game runs (mockup texture-packs-1226): null on GLideN64, a core that can't, or a ROM with no header name. */
    private var livePack: com.joeysretro.joey64.video.LivePack? = null

    private fun startLivePack(rom: String, saveName: String) {
        if (!parallel || devString("env")?.contains("N64_RDP_TEXPACK=") == true || !com.joeysretro.joey64.video.LivePack.supported()) return
        val name = romPackName(rom) ?: return
        livePack = com.joeysretro.joey64.video.LivePack(this, saveName, name, texPack, texPackMb()) { s ->
            val label = getString(R.string.ingame_texpack_label)
            showActionsOn()
            when (s) {
                is com.joeysretro.joey64.video.LivePack.Said.On -> pop("texpack", InGamePopup.Kind.TexPackToggle, label, getString(R.string.common_on), s.pack.shown)
                com.joeysretro.joey64.video.LivePack.Said.Off -> pop("texpack", InGamePopup.Kind.TexPackToggle, label, getString(R.string.common_off), getString(R.string.texpack_none_detail))
                com.joeysretro.joey64.video.LivePack.Said.None -> popNoTexPack()
                is com.joeysretro.joey64.video.LivePack.Said.NotReady -> (texPackNote(s.pack, s.why, com.joeysretro.joey64.video.TexPackStore(this))).let { p -> overlay?.show(p) ?: earlyPops.add(p) }
            }
        }
    }

    private fun popNoTexPack() = pop("texpack", InGamePopup.Kind.TexPackToggle, getString(R.string.ingame_texpack_label), getString(R.string.ingame_texpack_none), "", answer = true)

    /** The most memory the core's replacement image may take here. */
    private fun texPackMb(): Int {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        return com.joeysretro.joey64.video.TexPacks.bufferMb(android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem shr 20)
    }

    /** Keeps this frame as [pack]'s picture with it, off the main thread; skipped while paused or in a menu. */
    private fun texShot(pack: com.joeysretro.joey64.video.TexPack) {
        if (destroyed || !gameLoaded || texPack == null) return
        if (livePack != null && livePack?.pack?.id != pack.id) return // turned off or changed in play: not its picture
        if (!resumed || menuOpen || hotkeyPaused) { fpsHandler.postDelayed({ texShot(pack) }, 15_000); return }
        val f = com.joeysretro.joey64.video.TexPackStore(this).shot(pack, "pack")
        Thread {
            val png = com.joeysretro.joey64.states.FramePicture.capturePng(1500, 640) ?: return@Thread
            try { f.parentFile?.mkdirs(); val part = File(f.path + ".part"); part.writeBytes(png); part.renameTo(f) } catch (e: Exception) { JLog.e(TAG, "texture packs: picture: $e") }
        }.start()
    }

    /** [rom]'s header game code ("NDOE"), or null ("" a 64DD disk with no cartridge, or unreadable). */
    private fun romGameCode(rom: String): String? = romHeader(rom, "emulation")?.gameCode

    /**
     * README item 36 (shipped block lists): a game with no block list of its own yet starts from the one in
     * `assets/blocklists/<CRC1-CRC2-country>.txt` (recorded on the Flip), so its first play gets the early compiles too
     * (Mario Kart 64's race-start hitch). The core checks each block against the code in RAM, so a list from another
     * copy only compiles the blocks that match; from then on the core adds to the game's own copy.
     */
    private fun shippedBlockList(rom: String, to: File) {
        val key = headerKeys(rom).firstOrNull() ?: return
        try {
            val part = File(to.path + ".part")
            assets.open("blocklists/$key.txt").use { i -> part.outputStream().use { o -> i.copyTo(o) } }
            if (part.renameTo(to)) JLog.i(TAG, "block list: started from the shipped list for $key")
        } catch (e: java.io.FileNotFoundException) {
            // none shipped for this game
        } catch (e: Exception) {
            JLog.e(TAG, "block list: shipped list for $key: $e")
        }
    }

    /** The cheat lists' keys for [rom]'s header ("" a 64DD disk with no cartridge: none). */
    private fun headerKeys(rom: String): List<String> = romHeader(rom, "cheats")?.let { h ->
        try { com.joeysretro.joey64.cheats.CheatLogic.keys(com.joeysretro.joey64.cheats.CheatLogic.keyOf(h)) }
        catch (e: Exception) { JLog.e(TAG, "cheats: can't key the ROM header: $e"); null }
    } ?: emptyList()

    /** Settings › Video for the game this screen was started for (onCreate), then as Game settings changes it in game. */
    private var video = com.joeysretro.joey64.video.VideoSettings.DEFAULTS
    /** Video as the game started: the rows read only at start (VideoKey.AT_START) keep these values until a restart. */
    private var videoAtStart = com.joeysretro.joey64.video.VideoSettings.DEFAULTS
    /** The start gave the game native 1x for a RetroArch preset that takes the source size (Shader); [pendingAtStart]. */
    private var slangNativeAtStart = false
    private var audioAtStart: com.joeysretro.joey64.audio.AudioSettings? = null
    /** Settings › Emulation as the game started (every row is read only at start). */
    private var emuAtStart = com.joeysretro.joey64.emulation.EmuSettings.DEFAULTS
    /** This game needs the Expansion Pak (ExpansionPak.NEEDED_BY): its row never asks to restart. */
    @Volatile private var pakNeeded = false
    /** `--es env N64_ROOM_CHEATS=1`: cheats and codes in a netplay room as before the 2026-12-10 audit (N1/P1): each player's own. */
    private val roomCheatsOld by lazy { devString("env")?.contains("N64_ROOM_CHEATS=1") == true }
    /** `--es env N64_PAK_FRESH=0`: the Expansion Pak as before the 2026-12-10 audit (E1): no 8 MB marker, Restart now loads the state. */
    private val oldPakRestart by lazy { devString("env")?.contains("N64_PAK_FRESH=0") == true }
    /** This play runs overclocked (2x or 4x, Casual) or with a VI refresh of its own: the core takes both only at start, so
     *  Hardcore turned on mid-game restarts the game screen instead of resetting the core ([restartInHardcore]). */
    @Volatile private var overclockedPlay = false
    /** A Hardcore start set Overclock's 2x or 4x aside: the play runs at Normal (the stats overlay leaves it out). */
    @Volatile private var overclockSetAside = false
    private var parallel = false
    /** --ez sharp / sharp2 (dev): they set the N64 filters themselves, so Game settings leaves those alone. */
    private var devSharp = false
    /** The ROM and save name the game started with, for Restart now. */
    private var startRom: String? = null
    private var startSave: String? = null
    /** [SyncCenter][com.joeysretro.joey64.sync.SyncCenter]'s turn of this screen's start, for one that ends before there's a game. */
    @Volatile private var syncTurn = 0
    /** Start-only rows the restart question was already asked about (key to value), so it's asked once per change. */
    private val restartAsked = HashMap<String, String>()

    /** The fastest of the screen's modes at its current size (null when it has only one rate). */
    private fun topRefreshMode(other: android.view.Display? = null): android.view.Display.Mode? {
        @Suppress("DEPRECATION") val d = other ?: windowManager.defaultDisplay ?: return null
        val now = d.mode
        val same = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        // Dev (Run 3 row 4, 60 Hz panel mode against timed pacing on a 120 Hz screen): `--es env N64_REFRESH=60` asks
        // for the mode nearest that rate at the current size instead of the fastest.
        devString("env")?.let { Regex("N64_REFRESH=([0-9]+)").find(it) }?.groupValues?.get(1)?.toFloatOrNull()?.let { hz ->
            return same.minByOrNull { kotlin.math.abs(it.refreshRate - hz) }
        }
        // only a whole multiple of 60 Hz (120, 180, 240): a 90, 144 or 165 Hz mode shows 60 fps unevenly (release audit
        // 2026-11-22), so a screen without one is left as it is
        val fits = same.filter { val k = Math.round(it.refreshRate / 60f); k >= 1 && kotlin.math.abs(it.refreshRate - 60f * k) < 1f }
        val top = fits.maxByOrNull { it.refreshRate } ?: return null
        return if (same.size > 1) top else null
    }

    private var surfaceW = 0
    private var surfaceH = 0
    private var safeLogged = ""

    /**
     * Fill the camera cutout Off (Fold 8, 2026-12-07): from Android 15 a full-screen window is laid out behind the
     * cutout whatever layoutInDisplayCutoutMode asks, so NEVER no longer kept the picture out of it. The cutout's safe
     * insets go to the host, which fits the picture inside them when it would cover the cutout (display_opts.h fit).
     * On, or no cutout: zeros.
     */
    private fun updateSafeArea(cutout: android.view.DisplayCutout? = window.decorView.rootWindowInsets?.displayCutout) {
        val c = if ((!portraitAtTop && video.on(com.joeysretro.joey64.video.VideoKey.Cutout)) || gameDisplay?.on != null) null else cutout
        val w = if (surfaceW > 0) surfaceW else window.decorView.width
        val h = if (surfaceH > 0) surfaceH else window.decorView.height
        val ins = if (c == null || w <= 0 || h <= 0) intArrayOf(0, 0, 0, 0)
            else intArrayOf(c.safeInsetLeft, c.safeInsetTop, c.safeInsetRight, c.safeInsetBottom)
        NativeBridge.setSafeArea(ins[0], ins[1], ins[2], ins[3], w, h)
        val line = "${ins.joinToString(",")} of ${w}x$h"
        if (line == safeLogged) return
        safeLogged = line
        JLog.i(TAG, "camera cutout kept clear: $line (left, top, right, bottom)")
        held?.place() // the held picture goes where the game's will, cutout included
        if (started) NativeBridge.showAgain()
    }

    /** Fill the camera cutout (the window reaches behind it only when asked; it matters for Stretch) and Screen orientation. */
    private fun applyWindowVideo(orientation: Int? = null) {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = displayCutoutMode(video.on(com.joeysretro.joey64.video.VideoKey.Cutout))
            // Ask for the screen's fastest mode at its current size while the game screen is up (Fractal 0f0cc53b77,
            // 2026-11-21): Android keeps many screens at 60 Hz for an app that asks for
            // nothing, and Steady pacing presents each frame twice at 120 Hz. `--es env N64_TOP_REFRESH=0` (dev) asks
            // for nothing, as before.
            if (devString("env")?.contains("N64_TOP_REFRESH=0") != true) topRefreshMode()?.let {
                if (preferredDisplayModeId != it.modeId) JLog.i(TAG, "display: asking for mode ${it.modeId}, ${it.physicalWidth}x${it.physicalHeight} at ${it.refreshRate} Hz")
                preferredDisplayModeId = it.modeId
            }
        }
        updateSafeArea()
        // Which way: the game's own, else All games' unless Use it for is The library only (orient mockup 2026-12-07).
        requestedOrientation = orientation ?: run {
            val store = com.joeysretro.joey64.video.VideoStore(this)
            com.joeysretro.joey64.video.ScreenTurn.game(store.all(), earlySaveName()?.takeIf { it.isNotEmpty() }?.let { store.game(it) })
        }
    }

    /**
     * Back from Game settings (mockup 2026-11-07, screen 9): Video and Audio read again. What
     * can change while the game runs does now (the picture's shape, colour, sharpening, black frames,
     * the N64 filters, cutout, orientation; volume, mute, mono, fast-forward sound); the rows read
     * only at start (AT_START) keep the values the game started with until it starts again.
     */
    private fun applyGameSettings(saveName: String, picked: com.joeysretro.joey64.video.VideoKey? = null) {
        val fresh = com.joeysretro.joey64.video.VideoStore(this).forGame(saveName)
        // parallel-RDP takes these between frames (see-the-game mockup 2026-12-26): what the play has from now on is its start's.
        val live = liveVideoKeys()
        if (live.isNotEmpty()) videoAtStart = com.joeysretro.joey64.video.VideoSettings(videoAtStart.values.filterKeys { it !in live } + fresh.values.filterKeys { it in live })
        val atStart = com.joeysretro.joey64.video.VideoKey.AT_START
        val next = com.joeysretro.joey64.video.VideoSettings(fresh.values.filterKeys { it !in atStart } + videoAtStart.values.filterKeys { it in atStart })
        livePack?.settingChanged()
        val before = video
        video = next
        if (portraitEnabled || portraitPage != null || portraitReserved) syncPortrait()
        if (devString("screen") == null) gameDisplay?.want = com.joeysretro.joey64.video.ScreenWants.of(next)
        applyVideoDisplay()
        applyPicture()
        applyWindowVideo()
        applyHdr()
        if (!devSharp) {
            val was = com.joeysretro.joey64.video.VideoApply.of(before, parallel)
            val now = com.joeysretro.joey64.video.VideoApply.of(next, parallel)
            // A resolution picked again after the Upscale hotkeys went elsewhere counts as changed.
            val changed = now.coreOptions.filter { (k, v) -> was.coreOptions[k] != v ||
                k == UPSCALE_KEY && picked == com.joeysretro.joey64.video.VideoKey.Resolution && k in liveOptions(live) && capUpscaling(k, v) != playUpscale }
            if (changed.isNotEmpty()) {
                NativeBridge.setOptionsLive(changed.keys.toTypedArray(), changed.map { (k, v) -> capUpscaling(k, v) }.toTypedArray())
                if (parallel) changed[UPSCALE_KEY]?.let {
                    // A hotkey's step still getting ready is overtaken: its pop-up goes, and it doesn't speak for this one.
                    if (resolutionReady != null) { resolutionReady = null; overlay?.hide("upscale", waiting = true) }
                    upscaleChanged(capUpscaling(UPSCALE_KEY, it))
                }
                NativeBridge.redrawPaused()
                JLog.i(TAG, "game settings: core options now ${changed}")
            }
        }
        val a = applyAudioNow(saveName)
        val start = audioAtStart ?: a
        JLog.i(TAG, "game settings: audio volume ${a.volume}, mute ${a.on(com.joeysretro.joey64.audio.AudioKey.Mute)}, ff sound ${a.ffMode}, latency kept ${start.latencyMode}; video aspect ${next[com.joeysretro.joey64.video.VideoKey.Aspect]}")
    }

    /** The start-only Video rows this play takes at once: none with GLideN64, in a room (1x), or drawn at 1x for a RetroArch preset. */
    private fun liveVideoKeys(): Set<com.joeysretro.joey64.video.VideoKey> =
        com.joeysretro.joey64.video.VideoKey.live(parallel, roomPlay || devSharp || slangNativeAtStart || playUpscale == null)
    private fun liveOptions(live: Set<com.joeysretro.joey64.video.VideoKey>) = if (com.joeysretro.joey64.video.VideoKey.Resolution in live) setOf(UPSCALE_KEY) else emptySet()

    /** The start-only rows whose saved value differs from the one the game started with: name (value) for each, in row order. */
    private fun pendingAtStart(saveName: String): List<Triple<String, String, String>> {
        val out = ArrayList<Triple<String, String, String>>()
        val v = com.joeysretro.joey64.video.VideoStore(this).forGame(saveName)
        for (k in com.joeysretro.joey64.video.VideoKey.entries) {
            if (k !in com.joeysretro.joey64.video.VideoKey.AT_START || v[k] == videoAtStart[k]) continue
            if (k == com.joeysretro.joey64.video.VideoKey.TexPack && livePack != null) continue // changed at once
            out += Triple("v:" + k.name, startRowName(k.name), com.joeysretro.joey64.video.VideoChoices.label(com.joeysretro.joey64.launcher.text.ContextWords(this), k, v[k]))
        }
        // Shader applies live, but a change into or out of a RetroArch preset that takes the source size changes the
        // resolution the game draws at, which is set only at start (settings audit 2026-12-10, P6): the card asks then.
        // (A Resolution change is its own row.)
        if (parallel && !roomPlay && !v.step.native &&
            v[com.joeysretro.joey64.video.VideoKey.Resolution] == videoAtStart[com.joeysretro.joey64.video.VideoKey.Resolution] &&
            com.joeysretro.joey64.video.SlangStore(this).wantsNative(v, com.joeysretro.joey64.video.PictureStore(this)) != slangNativeAtStart) {
            val key = com.joeysretro.joey64.video.VideoKey.ShaderResolution
            val words = com.joeysretro.joey64.launcher.text.ContextWords(this)
            if (v[key] != videoAtStart[key])
                out += Triple("v:" + key.name, getString(R.string.shader_resolution),
                    com.joeysretro.joey64.video.VideoChoices.label(words, key, v[key]))
            else out += Triple("v:Shader", getString(R.string.video_row_shader),
                com.joeysretro.joey64.video.Picture.valueLabel(words, v[com.joeysretro.joey64.video.VideoKey.Shader]))
        }
        val e = com.joeysretro.joey64.emulation.EmuStore(this).forGame(saveName)
        for (k in com.joeysretro.joey64.emulation.EmuKey.entries) {
            if (e[k] == emuAtStart[k]) continue
            // The Expansion Pak (E1): turned on, the play keeps its spot and the pak comes at the next fresh start; turned
            // off, the restart card asks to restart fresh ([askRestart]). A game that needs it never asks.
            if (k == com.joeysretro.joey64.emulation.EmuKey.ExpansionPak && !oldPakRestart &&
                !com.joeysretro.joey64.emulation.PakPlay.asksRestart(emuAtStart[k], e[k], pakNeeded)) continue
            out += Triple("e:" + k.name, startRowName(k.name), com.joeysretro.joey64.emulation.EmuChoices.label(com.joeysretro.joey64.launcher.text.ContextWords(this), k, e[k]))
        }
        // A Transfer Pak picked or changed in game (paksmenu mockup 2026-11-17, screen 7): its Game Boy game
        // loads only when the game starts. Going back to what started, or to no Transfer Pak, needs nothing.
        tpakAtStart?.let { was ->
            val now = controlsStore.forGame(saveName).players
            for (i in 0..3) {
                val key = com.joeysretro.joey64.controls.PakSummary.transferKey(now[i])
                if (key.isEmpty() || key == was[i]) continue
                out += Triple("t:$i", getString(R.string.ingame_restart_tpak_row, i + 1), now[i].gbGame?.let { com.joeysretro.joey64.controls.GameBoyFiles.title(it.name) } ?: "")
            }
        }
        val start = audioAtStart
        if (start != null) {
            val a = com.joeysretro.joey64.audio.AudioStore(this).forGame(saveName)
            for (k in com.joeysretro.joey64.audio.AudioKey.entries) {
                if (k !in com.joeysretro.joey64.audio.AudioKey.AT_START || a[k] == start[k]) continue
                out += Triple("a:" + k.name, startRowName(k.name), com.joeysretro.joey64.audio.AudioChoices.label(com.joeysretro.joey64.launcher.text.ContextWords(this), k, a[k]))
            }
        }
        return out
    }

    /** A row read only at start, by its key's name, as the restart question names it. */
    private fun startRowName(key: String) = when (key) {
        "Driver" -> R.string.ingame_restart_row_driver; "Pacing" -> R.string.ingame_restart_row_pacing; "Thermal" -> R.string.ingame_restart_row_thermal
        "Supersample" -> R.string.ingame_restart_row_supersample; "NativeTexLod" -> R.string.ingame_restart_row_native_tex_lod
        "NativeTexRect" -> R.string.ingame_restart_row_native_tex_rect; "Apps" -> R.string.ingame_restart_row_apps; "Fps" -> R.string.ingame_restart_row_fps
        "Interp" -> R.string.ingame_restart_row_interp; "InterpTo" -> R.string.ingame_restart_row_interp_to
        "CpuCore" -> R.string.ingame_restart_row_cpu_core; "ExpansionPak" -> R.string.ingame_restart_row_expansion_pak; "RunAhead" -> R.string.ingame_restart_row_run_ahead
        "RunAheadMethod" -> R.string.ingame_restart_row_run_ahead_method; "FrameSkip" -> R.string.ingame_restart_row_frame_skip; "Resolution" -> R.string.video_row_resolution; "Renderer" -> R.string.ingame_restart_row_renderer
        "Widescreen" -> R.string.ingame_restart_row_widescreen; "TexPack" -> R.string.texpack_title_one; "Overclock" -> R.string.ingame_restart_row_overclock
        "Latency" -> R.string.ingame_restart_row_latency; "ViRefresh" -> R.string.ingame_restart_row_vi_refresh; "SaveType" -> R.string.ingame_restart_row_save_type
        else -> null
    }?.let { getString(it) } ?: key

    /**
     * Resuming after Game settings changed a row read only at start (mockup screen 10): asks once per
     * change whether to restart. True when the question is up instead of the game.
     */
    private fun askRestart(): Boolean {
        val st = states ?: return false
        // In a netplay room a restart would leave the room: no question, the rows apply at the next start
        // (code audit 4, E2-M1).
        if (android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null) return false
        val pending = pendingAtStart(st.saveName)
        if (pending.isEmpty() || pending.all { (id, _, value) -> restartAsked[id] == value }) return false
        for ((id, _, value) in pending) restartAsked[id] = value
        val names = pending.map { (_, name, value) -> getString(R.string.ingame_restart_item, name, value) }
        val list = if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + getString(R.string.controls_list_and) + names.last()
        // Only a Transfer Pak change: the line (paksmenu mockup screen 7).
        val sub = if (pending.all { it.first.startsWith("t:") }) getString(R.string.ingame_restart_tpak_only)
            else getString(if (names.size == 1) R.string.ingame_restart_applies_one else R.string.ingame_restart_applies_many, list)
        // The Expansion Pak turned off (E1): a state of this 8 MB play can't load into 4 MB, so the card asks to restart
        // fresh, with Later focused (the other rows changed with it start fresh too).
        if (!oldPakRestart && pending.any { it.first == "e:" + com.joeysretro.joey64.emulation.EmuKey.ExpansionPak.name }) {
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Restart(getString(R.string.pause_restart_pak_off_text), fresh = true)
            return true
        }
        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Restart(sub)
        return true
    }

    /**
     * Restart now: the auto slot is written, then the game screen starts again in a fresh process
     * (RestartActivity, as switchGame) and loads it. The game's own screen is finished first, so Back
     * from the new one goes where it went before (the library). Without a written state the game
     * starts from the beginning.
     */
    /**
     * Hardcore turned on mid-game in an overclocked play: the core takes its CPU speed only when a game starts (a reset
     * keeps it), so the game screen starts again fresh, in Hardcore at Normal speed ([EXTRA_HARDCORE_PLAY]), with the
     * start's Overclock pop-up. Nothing is saved, as the in-place restart saves nothing; the recovery state stays.
     */
    private fun restartInHardcore() {
        val st = states ?: return
        val rom = startRom ?: return
        if (quitting) return
        sessionEnd = "next"
        quitting = true
        keepRecovery = true
        overlay?.screen = null
        sessionMark(); menuOpen = false
        NativeBridge.pause(true)
        stateHandler.removeCallbacks(recoveryTick)
        JLog.i(TAG, "Hardcore turned on mid-game in an overclocked or own-VI-refresh play, or in a widescreen that changes the game's memory: the game starts again at Normal speed, Auto VI refresh, its memory unchanged")
        val next = gameStart(this).apply {
            carriedExtras()?.let { putExtras(it) }
            removeExtra("rom")
            intent.data?.let { d ->
                if (!hasExtra(EXTRA_SOURCE_URI)) putExtra(EXTRA_SOURCE_URI, d.toString())
                if (!hasExtra(EXTRA_SOURCE_NAME)) source?.name?.let { putExtra(EXTRA_SOURCE_NAME, it) }
            }
            putExtra(EXTRA_SAVE_NAME, startSave ?: st.saveName)
            gameMd5?.let { putExtra(EXTRA_KNOWN_MD5, it) } ?: removeExtra(EXTRA_KNOWN_MD5)
            restartFrom(this, null); removeExtra(EXTRA_PLAY_NOTE)
            putExtra(EXTRA_CASUAL_STATE, false)
            putExtra(EXTRA_WAS_HARDCORE, false)
            putExtra(EXTRA_HARDCORE_PLAY, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        plannedRestart("settings", "hardcore")
        stateHandler.post {
            val romExtras = romHanded(rom)
            runOnUiThread { romExtras(next); stopThenRestart(next) }
        }
    }

    /** [handRom] ahead of the restart's own intent, off the main thread. */
    private fun romHanded(rom: String): (Intent) -> Unit {
        val with = Intent().also { handRom(it, rom) }
        return { next ->
            next.removeExtra(EXTRA_ROM_PATH)
            with.getStringExtra(EXTRA_ROM_PATH)?.let { next.putExtra(EXTRA_ROM_PATH, it) }
            with.data?.let { next.data = it; next.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    /**
     * [fresh]: Restart fresh (the Expansion Pak turned off, E1): no state is written or loaded, the game starts from the
     * beginning with the new settings (the cartridge's own save stays). Hardcore stays as it was, since nothing loads.
     */
    private fun restartForSettings(fresh: Boolean = false) {
        val st = states ?: return
        val rom = startRom ?: return
        if (quitting) return
        val ended = sessionEnd
        sessionEnd = "next"
        quitting = true
        overlay?.screen = null
        sessionMark(); menuOpen = false
        NativeBridge.pause(true)
        stateHandler.removeCallbacks(recoveryTick)
        stateHandler.post {
            // Always saved, Save on quit or not: the restart loads it straight back. As the recovery state, so the quit
            // saves stay as they were (code audit 3, M1: each restart pushed the oldest kept one out); the restarted
            // game replaces or clears it as any play does.
            val saved = !fresh && !startLoadFailed && !roomPlay && !devRestartFails && freezeCheck?.frozen != true && stateAction("recovery") { st.saveRecovery(GameStates.Recovery.RESTART) }
            val failed = startLoadFailed
            if (com.joeysretro.joey64.states.StartLoad.staysInGame(fresh, saved, failed, roomPlay)) {
                runOnUiThread { restartGivenUp(ended) }
                return@post
            }
            if (saved || (failed && !fresh)) keepRecovery = true
            val romExtras = romHanded(rom)
            runOnUiThread {
                val load = com.joeysretro.joey64.states.StartLoad.afterRestart(fresh, saved, failed, startLoad(), STATE_RECOVERY)
                JLog.i(TAG, "game settings: restarting for the new settings, ${if (fresh) "fresh (no state)" else "its state ${if (saved) "kept as the recovery state" else "not written"}"}" +
                    if (load != null && !saved) ", $load didn't load in this play and is asked for again" else "")
                val next = gameStart(this).apply {
                    carriedExtras()?.let { putExtras(it) }
                    removeExtra("rom")
                    intent.data?.let { d ->
                        if (!hasExtra(EXTRA_SOURCE_URI)) putExtra(EXTRA_SOURCE_URI, d.toString())
                        if (!hasExtra(EXTRA_SOURCE_NAME)) source?.name?.let { putExtra(EXTRA_SOURCE_NAME, it) }
                    }
                    romExtras(this)
                    putExtra(EXTRA_SAVE_NAME, startSave ?: st.saveName)
                    gameMd5?.let { putExtra(EXTRA_KNOWN_MD5, it) } ?: removeExtra(EXTRA_KNOWN_MD5)
                    restartFrom(this, load)
                    // Coming back from a state is a state load, so the restarted play is Casual; a Hardcore play says so
                    // with the Hardcore off pop-up (part B mockup 2026-11-16, screen 3).
                    putExtra(EXTRA_CASUAL_STATE, load != null)
                    putExtra(EXTRA_WAS_HARDCORE, load != null && com.joeysretro.joey64.achievements.RaHardcore.on())
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                plannedRestart("settings", "settings")
                stopThenRestart(next)
            }
        }
    }

    /** The debug broadcast's Restart now without a state written. */
    private var devRestartFails = false

    /**
     * Restart now couldn't write where the player is: the game stays, paused with the message over it, and the recovery state
     * from before is kept. The settings are saved already and apply at the next start.
     */
    private fun restartGivenUp(ended: String) {
        if (destroyed) return
        JLog.w(TAG, "game settings: no restart, the state couldn't be written: the game goes on")
        sessionEnd = ended
        quitting = false
        // On the state thread, where they run: one running now has ended or gone on by then.
        stateHandler.post { playSaves.again() }
        if (!menuOpen) openMenu(force = true)
        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NotRestarted
    }

    /**
     * Android ended the process while this game was in the background and now builds its screen again (the app icon, the
     * recent apps): the game would start from its beginning, or from the state its first start loaded, over the place the
     * player left. With the library under it and a state from that moment, the library asks instead ("was closed in the
     * background"). A game screen a frontend started has no library under it: it asks itself ([checkOutsideStart]).
     */
    private fun closedUnderLibrary(): Boolean {
        if (gameLoaded || owner != null) return false
        val task = try { getSystemService(android.app.ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.taskId == taskId }?.taskInfo } catch (_: RuntimeException) { null }
        if (task?.baseActivity?.className != com.joeysretro.joey64.launcher.LauncherActivity::class.java.name) return false
        val name = earlySaveName() ?: return false
        if (GameStates.Recovery.find(this, name)?.let { it.closedInBackground && !it.answered } != true) return false
        // One the library doesn't know: it can't ask, so this screen does ([checkOutsideStart]).
        return try { com.joeysretro.joey64.launcher.data.LibraryDb.get(this).gameWithFile(name, GameStates::saveNameOf) != null }
            catch (e: Exception) { JLog.w(TAG, "recovery: can't read the library: $e"); false }
    }

    /** The save name the launcher gave, or the one the ROM's file name makes, before the ROM is read (null: the dev path). */
    private var startName: String? = null
    private fun earlySaveName(): String? = startName

    private fun resolveStartName(): String? {
        val i = intent ?: return null
        launcherString(EXTRA_SAVE_NAME)?.takeIf { it.isNotEmpty() }?.let { return cleanSaveName(it) }
        val file = launcherString(EXTRA_SOURCE_NAME) ?: (if (devBuild) i.getStringExtra("rom") else null)
            ?: source?.name ?: return null
        return saveName(file)
    }

    /**
     * The game's MD5 before the ROM is loaded, for Auto's per-game renderer ([GpuRules.gameRenderer]): the launcher's
     * EXTRA_MD5, else a handed-over or dev (`--es rom`) ROM hashed here; null when not known.
     */
    private fun earlyMd5(): String? {
        knownMd5()?.let { return it }
        // A handed-over ROM comes with the MD5 the start before took (EXTRA_KNOWN_MD5); hashing it here held the main
        // thread up to a second (code audit 3, M18). Only the dev ROM is still hashed here.
        val path = devString("rom")?.let { n -> listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, "roms/$n") }.firstOrNull { it.exists() }?.path }
            ?: return null
        return romMd5(path)
    }

    /** The ROM's MD5 when the start says it: the library's, or the one the game screen before took. */
    private fun knownMd5(): String? =
        launcherString(EXTRA_MD5)?.takeIf { it.isNotEmpty() } ?: launcherString(EXTRA_KNOWN_MD5)?.takeIf { it.isNotEmpty() }

    /** This play's ROM MD5 (.z64 order), from [knownMd5] or hashed in [prepareGame] on [gameIo]; null when not known. */
    @Volatile private var gameMd5: String? = null
    private var remixRumble = false

    /** The host's display state from [video]: shape, integer scaling, black frames, colour, sharpening. */
    // ---- Settings › Video's Picture rows (mockup 2026-11-08; video/Picture.kt) ----------------
    /** Next shader's pick, for this play only (a Shader value); null: Settings › Video's. */
    private var playShader: String? = null
    /** Shader on/off: the shader off for this play. */
    private var shaderOff = false
    private val lookImageKeys = arrayOfNulls<String>(2)

    /** The screen's size in landscape: width, height. */
    private fun screenSize(): Pair<Int, Int> {
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            else android.graphics.Point().also { @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealSize(it) }.let { it.x to it.y }
        return maxOf(w, h) to minOf(w, h)
    }

    /** What Auto gives here: the resolution this play draws at (Upscale hotkeys included). */
    internal fun autoSharp(v: com.joeysretro.joey64.video.VideoSettings): Boolean {
        val res = (if (parallel) com.joeysretro.joey64.video.ResStep.of(lookUpscale ?: playUpscale) else null) ?: v.step
        return com.joeysretro.joey64.video.Picture.autoSharp(res)
    }

    /**
     * Hands the host Shader, Sides of the picture, Overlay and colour-blind help: [v] (the in-game Picture
     * panel's live pick) or the game's settings with this play's Next shader / Shader on/off.
     */
    internal fun applyPicture(v: com.joeysretro.joey64.video.VideoSettings? = null) {
        val s = v ?: playShader?.let { com.joeysretro.joey64.video.VideoSettings(video.values + (com.joeysretro.joey64.video.VideoKey.Shader to it)) } ?: video
        val store = com.joeysretro.joey64.video.PictureStore(this)
        val setup = if (shaderOff && v == null) com.joeysretro.joey64.video.ShaderSetup(emptyList())
            else com.joeysretro.joey64.video.Picture.setup(s, store::preset, autoSharp(s))
        lastPictureV = v
        shaderShown = setup.label(com.joeysretro.joey64.launcher.text.ContextWords(this)) != getString(R.string.common_off)
        showActionsOn()
        val n = com.joeysretro.joey64.video.Picture.native(s, setup, raOverlayFor(s))
        NativeBridge.setLook(n.ids, n.params, n.scale, n.sides, n.colourBlind, n.overlay, n.placeX, n.placeY, n.placeW)
        handLookImage(0, n.sidesImage, store)
        handLookImage(1, n.overlayImage, store)
        if (setup.slang == null) com.joeysretro.joey64.companion.PageFilter.select(
            if (n.ids.any { it != 0 }) setup else null)
        applySlang(setup.slang, setup.slangParams)
        NativeBridge.showAgain() // paused (the in-game Picture panel): the change shows now
        JLog.i(TAG, "picture: shader ${setup.label(com.joeysretro.joey64.launcher.text.ContextWords(this))}, scale ${setup.scale}, sides ${n.sides}, overlay ${n.overlay}%, colour-blind ${n.colourBlind}")
    }

    @Volatile private var slangKey: String? = null

    // ---- Sides › RetroArch overlay (mockup 2026-11-08; video/RaOverlay.kt) ----
    /** What [raUse] was worked out for: the overlay, the orientation, its Place the game. */
    private var raKey: String? = null
    private var raUse: com.joeysretro.joey64.video.Picture.RaUse? = null
    private var raNoneTold = false
    private var lastPictureV: com.joeysretro.joey64.video.VideoSettings? = null

    /**
     * The RetroArch overlay this game uses with [s], or null (not that Sides choice, none for this game, or not ready:
     * its copy, image and hole are worked out on [gameIo] first, then the picture is handed over again).
     */
    private fun raOverlayFor(s: com.joeysretro.joey64.video.VideoSettings): com.joeysretro.joey64.video.Picture.RaUse? {
        val ra = com.joeysretro.joey64.video.RaOverlay
        if (s[com.joeysretro.joey64.video.VideoKey.Sides] != "retroarch") { raKey = null; raUse = null; return null }
        val sel = s[com.joeysretro.joey64.video.VideoKey.SidesRa]
        val store = com.joeysretro.joey64.video.RaOverlayStore(this)
        val value = when {
            ra.isOverlay(sel) -> sel
            ra.isMatch(sel) -> store.matchFor(listOfNotNull(earlySaveName(), launcherString(EXTRA_TITLE)))
            else -> null
        }
        if (value == null) {
            raKey = null; raUse = null
            if (ra.isMatch(sel) && !raNoneTold) {
                raNoneTold = true
                val other = com.joeysretro.joey64.video.Picture.SIDES_OTHER.firstOrNull { it.value == s[com.joeysretro.joey64.video.VideoKey.SidesRaOther] }?.label(com.joeysretro.joey64.launcher.text.ContextWords(this)) ?: getString(R.string.ingame_sides_none)
                pop("sides", InGamePopup.Kind.Sides, getString(R.string.ingame_sides_label), getString(R.string.ingame_sides_no_overlay), getString(R.string.ingame_sides_using, other))
            }
            return null
        }
        val portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        val place = store.place(value)
        val key = "$value|$portrait|$place"
        if (key == raKey) return raUse
        raKey = key; raUse = null
        val (lw, lh) = screenSize()
        val (sw, sh) = if (portrait) lh to lw else lw to lh
        gameIo.execute {
            val err = store.ensure(value)
            val img = if (err == null) store.imageFile(value, portrait) else null
            val spot = place ?: img?.let { store.holeOf(it) }?.let { (hole, iw, ih) -> hole?.let { ra.placeIn(it, iw, ih, sw, sh) } }
            runOnUiThread {
                if (destroyed || raKey != key) return@runOnUiThread
                if (img == null) {
                    if (err == null) store.fail(value, "its image isn't there")
                    pop("sides", InGamePopup.Kind.Problem, getString(R.string.ingame_sides_label), getString(R.string.ingame_didnt_load, ra.name(value)),
                        getString(R.string.ingame_sides_image_missing))
                    return@runOnUiThread
                }
                JLog.i(TAG, "RetroArch overlay ${ra.name(value)}: ${img.name}, game at ${spot ?: "the middle"}")
                raUse = com.joeysretro.joey64.video.Picture.RaUse(img.path, spot)
                applyPicture(lastPictureV)
            }
        }
        return null
    }

    /**
     * Your own RetroArch preset (video/Slang.kt) to the host: its copy in files/video/slang/ (made on [gameIo] first
     * when there's none), then how it loaded: one that doesn't is recorded (the Shader row says "<name> didn't load")
     * and a pop-up says so; the game then draws with None.
     */
    private fun applySlang(value: String?, params: Map<String, Float>) {
        val names = params.keys.toTypedArray()
        val values = FloatArray(names.size) { params.getValue(names[it]) }
        val key = value?.let { it + "|" + com.joeysretro.joey64.video.Slang.paramsString(params) }
        if (key == slangKey) return
        val newPreset = value != slangKey?.substringBefore('|')
        slangKey = key
        if (value == null) { NativeBridge.setSlang(null, names, values); return }
        val slang = com.joeysretro.joey64.video.SlangStore(this)
        gameIo.execute {
            val err = slang.ensure(value)
            val nativePage = err == null && slang.wantsNative(value)
            val file = slang.localFile(value)
            runOnUiThread {
                if (destroyed || slangKey != key) return@runOnUiThread
                if (err != null) { slangFailed(value, err); return@runOnUiThread }
                NativeBridge.setSlang(file.path, names, values)
                com.joeysretro.joey64.companion.PageFilter.select(
                    com.joeysretro.joey64.video.ShaderSetup(emptyList(), slang = value, slangParams = params), nativePage)
                NativeBridge.showAgain()
                if (newPreset) checkSlang(value, file.path)
            }
        }
    }

    /**
     * Waits for the host's word on [path] (its chain is made at the next frame drawn; the host signals it,
     * HostEvents Slang), 5 s at most, on its own thread; the answer is handled on the main thread.
     */
    private fun checkSlang(value: String, path: String) {
        // Shader audit 2026-12-06 (8): it waited 5 s, but the chain is built at the first present after a start and a big
        // preset compiles for longer than that on a slow GPU (and the first present itself can be seconds away), so its
        // error was never seen and the game ran on with no shader and no word. Now 2 minutes for the first answer, then,
        // after "ok", on for the play: a chain whose frames keep failing is dropped later (libra.cpp, fix 2) and says so.
        Thread({
            val end = android.os.SystemClock.elapsedRealtime() + 120_000
            var ok = false
            while (!destroyed && slangKey?.substringBefore('|') == value) {
                // The count first, then the status: a chain made between the two still wakes the wait.
                val seen = NativeBridge.hostEvent(NativeBridge.EVENT_SLANG)
                val st = NativeBridge.slangStatus().split('\n', limit = 3)
                val mine = st.size >= 2 && st[1] == path
                if (mine && st[0] == "error" && st.size >= 3) {
                    runOnUiThread {
                        if (destroyed || slangKey?.substringBefore('|') != value) return@runOnUiThread
                        slangFailed(value, st[2])
                    }
                    return@Thread
                }
                if (mine && st[0] == "ok" && !ok) {
                    ok = true
                    runOnUiThread {
                        if (destroyed || slangKey?.substringBefore('|') != value) return@runOnUiThread
                        com.joeysretro.joey64.video.SlangStore(this).loaded(value)
                    }
                }
                val left = if (ok) 60_000L else end - android.os.SystemClock.elapsedRealtime()
                if (left <= 0) { JLog.i(TAG, "RetroArch preset $value: no answer from the host in 2 minutes"); return@Thread }
                NativeBridge.waitHostEvent(NativeBridge.EVENT_SLANG, seen + 1, left.toInt())
            }
        }, "joey64-slang").start()
    }

    private fun slangFailed(value: String, message: String) {
        com.joeysretro.joey64.companion.PageFilter.select(null)
        JLog.e(TAG, "RetroArch preset $value didn't load: $message")
        com.joeysretro.joey64.video.SlangStore(this).fail(value, message)
        val name = com.joeysretro.joey64.video.Slang.name(value)
        pop("shader", InGamePopup.Kind.Problem, getString(R.string.ingame_shader_label), getString(R.string.ingame_didnt_load, name), com.joeysretro.joey64.video.Slang.plainError(com.joeysretro.joey64.launcher.text.ContextWords(this), message))
    }

    /** A sides (0) or overlay (1) image to the host, read on [gameIo] when it changed. */
    private fun handLookImage(slot: Int, what: String?, store: com.joeysretro.joey64.video.PictureStore) {
        val f = what?.takeIf { it != com.joeysretro.joey64.video.Picture.FRAME }?.let { if (it.startsWith("/")) File(it) else File(store.imagesDir, it) }
        val key = when { what == null -> null; f == null -> "frame"; else -> "${f.name}:${f.lastModified()}:${f.length()}" }
        if (key == lookImageKeys[slot]) return
        lookImageKeys[slot] = key
        if (key == null) { NativeBridge.setLookImage(slot, null, 0, 0); return }
        val (sw, sh) = screenSize()
        gameIo.execute {
            val img = if (f == null) com.joeysretro.joey64.video.PictureImages.rgba(
                com.joeysretro.joey64.video.PictureImages.frame(this, 960, (960L * sh / maxOf(1, sw)).toInt().coerceAtLeast(1)))
                else com.joeysretro.joey64.video.PictureImages.load(f)
            NativeBridge.setLookImage(slot, img?.bytes, img?.w ?: 0, img?.h ?: 0)
            NativeBridge.showAgain()
        }
    }

    /** Next shader (hotkey): Auto, None, the built-ins, then the presets, for this play. */
    private fun nextShader() {
        val list = com.joeysretro.joey64.video.Picture.cycle(com.joeysretro.joey64.video.PictureStore(this).presets().map { it.name }, video[com.joeysretro.joey64.video.VideoKey.Shader])
        val cur = playShader ?: video[com.joeysretro.joey64.video.VideoKey.Shader]
        val i = (list.indexOf(cur) + 1).mod(list.size)
        playShader = list[i]
        shaderOff = false
        applyPicture()
        JLog.i(TAG, "next shader hotkey: ${list[i]} for this play")
        pop("shader", InGamePopup.Kind.Shader, getString(R.string.ingame_shader_next), com.joeysretro.joey64.video.Picture.valueLabel(com.joeysretro.joey64.launcher.text.ContextWords(this), list[i]), getString(R.string.ingame_shader_n_of, i + 1, list.size))
    }

    /** Shader on/off (hotkey): no shader for this play, and back. */
    private fun toggleShader() {
        shaderOff = !shaderOff
        applyPicture()
        val name = com.joeysretro.joey64.video.Picture.valueLabel(com.joeysretro.joey64.launcher.text.ContextWords(this), playShader ?: video[com.joeysretro.joey64.video.VideoKey.Shader])
        pop("shader", InGamePopup.Kind.Shader, getString(R.string.ingame_shader_toggle), if (shaderOff) getString(R.string.ingame_shader_off) else name, getString(R.string.ingame_shader_this_play))
    }

    // Settings › Video › HDR (video/Hdr.kt): this screen's numbers, the window's side and the host's.
    private var hdrScreen: com.joeysretro.joey64.video.HdrScreen? = null
    private var hdrTv: android.view.Window? = null
    private var hdrRoute: TvHdr? = null
    private var tvPick = SessionPick()
    private var hdrWatch: android.database.ContentObserver? = null
    private var hdrFailed = false
    private var hdrEnabled = false
    private var hdrForPlay: Boolean? = null
    private var hdrLight: Runnable? = null

    private fun toggleHdr() {
        if (!Hdr.available(hdrScreen, parallel, hdrFailed) || hdrRoute !== Hdr.tv ||
            (gameDisplay?.on != null && hdrTv == null) || (hdrTv != null && gameDisplay?.on?.isValid != true)) {
            hdrUnavailable()
            return
        }
        hdrForPlay = !hdrEnabled
        applyHdr()
        if (hotkeyPaused) NativeBridge.showAgain()
        showActionsOn()
        pop("hdr", InGamePopup.Kind.Hdr, getString(R.string.ingame_hdr_toggle),
            getString(if (hdrEnabled) R.string.ingame_hdr_on else R.string.ingame_hdr_off), getString(R.string.ingame_shader_this_play))
    }

    private fun hdrUnavailable() = pop("hdr", InGamePopup.Kind.Hdr, getString(R.string.ingame_hdr_toggle),
        getString(R.string.ingame_hdr_unavailable), "", answer = true)

    private fun cancelHdrLight() {
        hdrLight?.let { window.decorView.removeCallbacks(it) }
        hdrLight = null
    }
    /** The calibration's numbers are up, not the saved ones. */
    private var hdrShown = false
    private val hdrLook = Runnable { hdrOutcome() }

    private fun startHdr() {
        hdrScreen = com.joeysretro.joey64.video.Hdr.screen ?: return
        applyHdr()
        // Normal white moves with the brightness setting; the window's own brightness hides the setting's effect.
        hdrWatch = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            // The calibration's own picture follows the setting by itself: what is saved would replace the sun.
            override fun onChange(selfChange: Boolean) { if (hdrShown || hdrTv != null) return; if (com.joeysretro.joey64.video.HdrDim.factor < 1f || NativeBridge.hdrState() == 1) applyHdr() }
        }.also { contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), false, it) }
    }

    private fun stopHdr() {
        cancelHdrLight()
        window.decorView.removeCallbacks(hdrLook)
        hdrWatch?.let { contentResolver.unregisterContentObserver(it) }
        hdrWatch = null
        if (com.joeysretro.joey64.video.HdrGame.now === hdrGame) com.joeysretro.joey64.video.HdrGame.now = null
        if (Hdr.tv === hdrRoute) Hdr.tv = null
        if (hdrScreen != null) com.joeysretro.joey64.video.HdrDim.set(1f)
    }

    /** What is saved for this game and this screen. */
    private fun applyHdr() {
        val s = hdrScreen ?: return
        if (gameDisplay?.on != null && hdrTv == null) return
        val p = com.joeysretro.joey64.video.HdrStore(this).of(s)
        val settings = if (started) com.joeysretro.joey64.video.VideoStore(this).forGame(earlySaveName()) else videoAtStart
        val saved = settings.on(com.joeysretro.joey64.video.VideoKey.Hdr)
        if (hdrForPlay == saved) hdrForPlay = null
        showHdr(parallel && (hdrForPlay ?: saved), com.joeysretro.joey64.video.Hdr.white(s, p, com.joeysretro.joey64.video.Hdr.gameSetting(this)),
            com.joeysretro.joey64.video.Hdr.peak(s, p), 0)
        com.joeysretro.joey64.video.HdrGame.now = if (parallel) hdrGame else null
    }

    private fun showHdr(asked: Boolean, white: Int, peak: Int, sun: Int) {
        val s = hdrScreen ?: return
        val on = asked && !hdrFailed
        cancelHdrLight()
        val target = hdrTv ?: window
        hdrEnabled = on
        // Drop the override before returning to SDR. On the way up, let the HDR swapchain
        // replace the last SDR frame before raising a handheld to full brightness.
        val waitForPicture = on && Hdr.raise(s) && target.attributes.screenBrightness != 1f && !hdrShown && resumed
        if (!on || waitForPicture) Hdr.window(target, s, on, white, peak, lightReady = false)
        NativeBridge.setHdr(true, on, white, peak, sun)
        if (waitForPicture) {
            val view = window.decorView
            hdrLight = object : Runnable {
                var ready = false
                override fun run() {
                    if (hdrLight !== this || destroyed || !mine) return
                    when (NativeBridge.hdrState()) {
                        2 -> { hdrLight = null; return }
                        1 -> if (ready) {
                            hdrLight = null
                            Hdr.window(target, s, true, white, peak)
                            return
                        } else ready = true
                        else -> ready = false
                    }
                    view.postOnAnimation(this)
                }
            }.also { view.postOnAnimation(it) }
        } else if (on) Hdr.window(target, s, true, white, peak)
        com.joeysretro.joey64.video.HdrDim.set(if (on && hdrTv == null) Hdr.controls(s, Hdr.setting(this)) else 1f)
        window.decorView.removeCallbacks(hdrLook)
        if (on) window.decorView.postDelayed(hdrLook, 1000)
    }

    /** HDR10 couldn't be started: the window goes back to normal too, and the row in Settings says so. */
    private fun hdrOutcome() {
        val s = hdrScreen ?: return
        if (destroyed || !mine || hdrRoute !== Hdr.tv || hdrTv != null && gameDisplay?.on?.isValid != true) return
        val state = NativeBridge.hdrState()
        if (state == 0) { window.decorView.postDelayed(hdrLook, 1000); return }
        val store = com.joeysretro.joey64.video.HdrStore(this)
        val p = store.of(s)
        if (p.failed != (state == 2)) store.save(s, p.copy(failed = state == 2))
        if (state != 2) return
        JLog.i(TAG, "HDR: didn't start on this screen, the normal picture")
        hdrFailed = true
        if (hdrForPlay == true) hdrUnavailable()
        showHdr(false, com.joeysretro.joey64.video.Hdr.white(s, p, com.joeysretro.joey64.video.Hdr.gameSetting(this)), com.joeysretro.joey64.video.Hdr.peak(s, p), 0)
    }

    private val hdrGame = object : com.joeysretro.joey64.video.HdrGame {
        override fun show(on: Boolean, white: Int, peak: Int, sun: Int) { hdrShown = true; showHdr(on, white, peak, sun); NativeBridge.showAgain() }
        override fun saved() { hdrShown = false; applyHdr(); NativeBridge.showAgain() }
        override val running get() = NativeBridge.hdrState() == 1
        override val failed get() = hdrFailed || (hdrTv != null && NativeBridge.hdrState() == 2)
    }

    private fun applyVideoDisplay() {
        val v = video
        val (aw, ah) = com.joeysretro.joey64.video.VideoApply.aspect(v, extrasOn.shape)
        // Black frames are for the device's own screen, whose rate and flicker the setting is about.
        NativeBridge.setDisplay(aw, ah, v.integerMode, v.on(com.joeysretro.joey64.video.VideoKey.Bfi) && gameDisplay?.on == null)
        com.joeysretro.joey64.video.GameCrop.send(gameCode, v) // a game's default when Crop edges isn't set (OoT; Wave Race's edges)
        NativeBridge.setTrim(v.on(com.joeysretro.joey64.video.VideoKey.Trim))
        NativeBridge.setColour(v.int(com.joeysretro.joey64.video.VideoKey.Brightness), v.int(com.joeysretro.joey64.video.VideoKey.Contrast), v.int(com.joeysretro.joey64.video.VideoKey.Saturation), v.int(com.joeysretro.joey64.video.VideoKey.Gamma))
        NativeBridge.setSharpen(v.sharpenMode(parallel), v.int(com.joeysretro.joey64.video.VideoKey.SharpenStrength))
        // The state's picture held over a start goes where the game's will with these (a game's own Crop edges, Smash's
        // 4 lines, came after it was placed: it showed more and the game grew, 2026-11-17).
        held?.let { h -> runOnUiThread { h.place() } }
    }

    // The Adreno 722 (Retroid Pocket Duo) was capped at 2x until 2026-12-09 (4x dropped geometry on the Turnip builds
    // of 2026-11); the 12-09 check drew 4x right on our Turnip and the system driver, so the cap is gone and Auto runs
    // the Duo's 4x on Qualcomm's driver (GpuRules.autoDriver).
    //
    // parallel-RDP binds the upscaled RDRAM (8 MB x factor^2) as one storage buffer, so the factor can't go past
    // what maxStorageBufferRange holds: Adreno reports 128 MB on Qualcomm's driver and Turnip (Thor, 2026-11-07),
    // so 4x (128 MB) is its top and 8x (512 MB) was a black screen at 19-35 fps.
    private fun capUpscaling(key: String, value: String): String {
        if (key != UPSCALE_KEY) return value
        val f = com.joeysretro.joey64.video.ResStep.of(value) ?: return value
        val top = cappedStep(f)
        if (f == top) return value
        JLog.w(TAG, "parallel-RDP upscaling ${f.label} capped at ${top.label} on $gpuName (storage buffer range $storageRangeMb MB)")
        return top.option
    }

    /** The step [s] runs at here. Dev: --ez nocap true lifts the caps, to try other drivers. */
    private fun cappedStep(s: com.joeysretro.joey64.video.ResStep) =
        if (devFlag("nocap")) s else GpuRules.effectiveUpscale(s, gpuFamily, customDriverInUse, bundledDriverInUse, storageRangeMb)

    /** A saved Resolution this GPU can't draw: said at every start until another one is picked, with what it plays at (above-4x mockup A). */
    private fun resolutionNote(saved: com.joeysretro.joey64.video.ResStep?) {
        val plays = cappedStep(saved ?: return)
        if (plays == saved) return
        val p = InGamePopup("restop", InGamePopup.Kind.Problem, getString(R.string.ingame_resolution_label), getString(R.string.restop_start, plays.label, saved.label),
            getString(if (driverStops) R.string.restop_start_line_driver else R.string.restop_start_line, upscaleSteps().last().label), stayMs = 5_000)
        overlay?.show(p) ?: earlyPops.add(p)
    }

    /** The driver in use stops at a lower Resolution than this GPU can do. */
    private val driverStops get() = com.joeysretro.joey64.video.ResTop.byDriver(gpuFamily, customDriverInUse, bundledDriverInUse, storageRangeMb)

    /** The steps this GPU runs as they are, for the Upscale hotkeys. */
    private fun upscaleSteps() = com.joeysretro.joey64.video.ResStep.ALL.filter { cappedStep(it) == it }

    /** A core option's step as it is shown: "1x2" is 1.5x. */
    private fun upscaleLabel(option: String) = com.joeysretro.joey64.video.ResStep.of(option)?.label ?: option

    private val gpuDriverDir get() = File(filesDir, "gpu_driver").apply { mkdirs() }

    /** Dev: the first .so in <external files>/drivers/ or files/drivers/, copied where it can be dlopen'd. */
    private fun devDriver(): File? {
        // Debug builds only (code audit 3, H10): Android/data/.../files/drivers is shared storage other apps can write on
        // Android 10, and a .so there would be loaded as the GPU driver, native code run inside Joey64.
        if (!devBuild) return null
        // Internal files/drivers too, for devices whose adb can't write Android/data (see resolveRom).
        val src = listOfNotNull(getExternalFilesDir("drivers"), File(filesDir, "drivers"))
            .firstNotNullOfOrNull { d -> d.listFiles { f -> f.name.endsWith(".so") }?.firstOrNull() } ?: return null
        // Own directory: dev drivers usually share the bundled one's file name, and overwriting that
        // copy kept it in use (its stamp still matched) after the dev driver was removed.
        val dst = File(File(gpuDriverDir, "dev").apply { mkdirs() }, src.name)
        if (!dst.exists() || dst.length() != src.length() || dst.lastModified() < src.lastModified()) src.copyTo(dst, true)
        return dst
    }

    /** A driver bundled in assets/drivers/, copied out once per app install/update; null if not bundled. */
    private fun bundledDriver(name: String): File? = BundledDriverFile.get(this, name)

    /**
     * [path] when it is a file in Joey64's own external folder (Android/data/<package>, read by path with no grant; the
     * folder picker can't grant Android/data, so asking for it would be a dead end, batch item 36 on the RP5). Compared
     * by canonical path, so /sdcard/... links and ".." can't reach outside it.
     */
    private fun ownExternalFile(path: String): File? = try {
        val own = getExternalFilesDir(null)?.parentFile?.canonicalFile
        val f = File(path).canonicalFile
        if (own != null && f.isFile && f.path.startsWith(own.path + File.separator)) f else null
    } catch (e: Exception) { null }

    /**
     * The ROM path and its save name (the file name without extension, as RetroArch names saves).
     * ROM comes from a VIEW intent, else (dev) `--es rom <file>` in roms/, else test.z64, whose save
     * is named by content hash since different games get pushed there. M5 replaces this with a game list.
     */
    private fun resolveRom(forNext: Boolean = false): Pair<String, String>? {
        romInUse?.let { romDone(it) }
        return findRom(forNext)?.also { RestartActivity.romCache.use(it.first); romInUse = it.first }
    }

    /** What [resolveRom] found last, until the game screen goes ([romDone]). Only on [gameIo]. */
    private var romInUse: String? = null

    /** Nothing reads [rom] for this start any more: its memory, or what was unpacked for it, goes. */
    private fun romDone(rom: String, restartPath: String? = null) {
        romInUse = null
        HeldRom.of(rom)?.forget() ?: RestartActivity.romCache.done(rom, restartPath)
    }

    private fun findRom(forNext: Boolean): Pair<String, String>? {
        // Handed over by switchGame from the process before this one: the ROM is already unpacked.
        if (launcherString(EXTRA_ROM_PATH) != null) return handedRom()
        RestartActivity.unpacking(this)
        RestartActivity.romCache.tidy(cacheDir)
        romCache = RestartActivity.romCache.place(cacheDir, "current", ".rom")
        intent?.data?.let { given ->
            // A file:// path (GammaOS Nano's intent template): read through a granted folder that holds it, else ask
            // for that folder once (fileNeedsFolder, after prepareGame).
            val uri = if (given.scheme != "file") given else {
                val path = given.path.orEmpty()
                ownExternalFile(path)?.let { Uri.fromFile(it) }
                    ?.also { JLog.i(TAG, "ROM file path in Joey64's own Android/data folder: read directly") }
                    ?: (source?.document ?: grantedDocument(given))
                    ?.also { JLog.i(TAG, "ROM file path read through a granted folder") }
                    ?: run {
                        JLog.w(TAG, "ROM file path in no granted folder: asking for its folder")
                        fileNeedsFolder = path; return null
                    }
            }
            val shown = source?.name ?: return null
            val save0 = launcherString(EXTRA_SAVE_NAME)?.let(::cleanSaveName)?.takeIf { it.isNotEmpty() }
                ?: com.joeysretro.joey64.launcher.library.startFileName(launcherString(EXTRA_LOAD_STATE), launcherString(EXTRA_SOURCE_NAME), shown)?.let(::saveName)
            if (save0 != null && !RomFiles.isDiskName(shown)) (unpackedByLibrary(uri) ?: heldRom(uri, shown, forNext))?.let { return it to save0 }
            val inner = copyToCache(uri, shown) ?: run { JLog.e(TAG, "No N64 ROM in $uri"); return null }
            if (inner.isNotEmpty()) JLog.i(TAG, "ROM $inner from archive $uri")
            val save = save0 ?: saveName(inner)
            return placeDisk(inner.ifEmpty { shown }, save) to save
        }
        // Some Android 11 devices (Retroid Pocket Flip) block adb from Android/data: there, copy the
        // ROM into internal storage with run-as instead.
        val dirs = listOfNotNull(getExternalFilesDir(null), filesDir)
        devString("rom")?.let { name ->
            val rom = dirs.map { File(it, "roms/$name") }.firstOrNull { it.exists() }
                ?: run { JLog.e(TAG, "ROM $name not found in roms/"); return null }
            if (!RomFiles.isArchive(rom.inputStream().use { i -> ByteArray(4).also { i.read(it) } }))
                return rom.absolutePath to saveName(rom.name)
            val inner = RomFiles.extract(rom, romCache)
                ?: run { JLog.e(TAG, "No N64 ROM in $name"); return null }
            JLog.i(TAG, "ROM $inner from archive $name")
            return placeDisk(inner, saveName(rom.name)) to saveName(rom.name)
        }
        if (!devBuild) return null
        return dirs.map { File(it, "test.z64") }.firstOrNull { it.exists() }?.let { it.absolutePath to "" }
    }

    private fun saveName(fileName: String) = GameStates.saveNameOf(fileName)

    /** The file behind [uri] when the library unpacked it for this start (GameLauncher, cache/launch): played where it is. */
    private fun unpackedByLibrary(uri: Uri): String? = try {
        if (uri.authority != "$packageName.launch") null
        else {
            val dir = File(cacheDir, com.joeysretro.joey64.launcher.library.GameLauncher.LAUNCH_DIR).canonicalFile
            val f = File(dir, uri.path.orEmpty().removePrefix("/").substringAfter('/')).canonicalFile
            if (f.path.startsWith(dir.path + File.separator) && f.isFile && !RomFiles.isDiskName(f.name) &&
                RomFiles.isRom(f.inputStream().use { i -> ByteArray(4).also { i.read(it) } })) f.path.also { JLog.i(TAG, "ROM: the library's unpacked file, no copy") }
            else null
        }
    } catch (e: java.io.IOException) { null }

    /**
     * The plain ROM behind [uri] read into memory ([HeldRom]); null when it's an archive, a patch or no ROM, or the storage
     * can't give it that way (no size, another length than it says), and it is copied to the cache as before.
     * [forNext]: it is the next process that reads it, when it still may; this one only looks that it is there.
     */
    private fun heldRom(uri: Uri, name: String?, forNext: Boolean): String? {
        if (com.joeysretro.joey64.patch.RomPatch.kindOf(name.orEmpty()) != null) return null
        var rom: HeldRom? = null
        try {
            val fd = contentResolver.openFileDescriptor(uri, "r") ?: return null
            val size = fd.statSize
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { file ->
                val input = java.io.PushbackInputStream(startRead.counted(file), 4)
                if (size !in 0x1000L..RomFiles.MAX_FILE || !RomFiles.isRom(RomFiles.peek(input))) return null
                if (forNext && !grantStays(uri)) return null
                val held = HeldRom(HeldRom.HOST) { contentResolver.openInputStream(uri) }.also { rom = it; heldFrom = uri }
                if (forNext) return held.path
                startRead.begin(size, timed = true)
                val t0 = android.os.SystemClock.elapsedRealtime()
                if (held.fill(input, size)) {
                    JLog.i(TAG, "ROM: read into memory, ${size shr 20} MB in ${android.os.SystemClock.elapsedRealtime() - t0} ms, no copy")
                    return held.path
                }
            }
            JLog.w(TAG, "ROM: can't be held in memory, copied to the cache")
        } catch (e: GameRead.Cancelled) { rom?.forget(); throw e }
        catch (e: Exception) { JLog.w(TAG, "ROM: not read in place (${e.javaClass.simpleName}), copied to the cache") }
        rom?.forget()
        return null
    }

    /** The file the last [heldRom] is. */
    @Volatile private var heldFrom: Uri? = null

    /** Whether the next process may read [uri] too: another app's grant goes with this game screen, a picked folder's stays. */
    private fun grantStays(uri: Uri) = contentResolver.persistedUriPermissions.any { p ->
        p.isReadPermission && (p.uri == uri || (p.uri.authority == uri.authority && try {
            android.provider.DocumentsContract.getTreeDocumentId(p.uri) == android.provider.DocumentsContract.getTreeDocumentId(uri)
        } catch (e: IllegalArgumentException) { false }))
    }

    /** [next] starts [rom] in the next process: a file by its path, a [HeldRom] from the player's file again, or by a copy when that process mayn't read it. Reads and writes files. */
    private fun handRom(next: Intent, rom: String) {
        next.removeExtra(EXTRA_ROM_PATH)
        val held = HeldRom.of(rom)
        val from = heldFrom
        if (held == null || from == null) { next.putExtra(EXTRA_ROM_PATH, rom); return }
        if (!grantStays(from)) try {
            next.putExtra(EXTRA_ROM_PATH, copyOf(held).path)
            return
        } catch (e: java.io.IOException) { JLog.w(TAG, "ROM: no copy for the restart ($e), its file is asked for again") }
        next.data = from
        next.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun copyOf(held: HeldRom): File {
        val f = RestartActivity.romCache.place(cacheDir, "current", ".rom")
        try { held.open().use { i -> f.outputStream().use { i.copyTo(it, 256 * 1024) } } }
        catch (e: java.io.IOException) { f.delete(); throw e }
        return f
    }

    /**
     * A 64DD disk just unpacked to [romCache] ([name] is its file name) moves to cache/dd/<save name>.<ext>, since the
     * core names the disk's save after the disk's file: saves/<that>.disk_save, as RetroArch does (the whole disk,
     * written as the game writes it). A ROM stays where it is.
     */
    private fun placeDisk(name: String?, saveName: String): String {
        if (!RomFiles.isDiskName(name) || saveName.isEmpty()) return romCache.absolutePath
        val dir = RestartActivity.romCache.place(cacheDir, "dd").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        // The extension in lower case (settings audit 2026-12-10, DF6): "X.NDD" gave saves/X.NDD.disk_save, which the data
        // folder sync, backups and the Saves page (lower-case names only) never saw. A save made under the old name moves once.
        val ext = name!!.substringAfterLast('.')
        if (ext != ext.lowercase()) {
            val saves = File(filesDir, "saves")
            val old = File(saves, "$saveName.$ext.disk_save"); val now = File(saves, "$saveName.${ext.lowercase()}.disk_save")
            if (old.isFile && !now.exists() && old.renameTo(now)) JLog.i(TAG, "64DD: disk save ${old.name} renamed ${now.name}")
        }
        val disk = File(dir, "$saveName.${ext.lowercase()}")
        if (!romCache.renameTo(disk)) { romCache.copyTo(disk, true); romCache.delete() }
        return disk.absolutePath
    }

    /**
     * The cartridge for a 64DD disk, unpacked to cache/dd-cart.rom: EXTRA_DD_CART (a content URI), or, dev, `--es ddcart
     * <file in roms/>`. Null: the disk alone.
     */
    private fun resolveDdCart(): String? {
        val out = File(cacheDir, "dd-cart.rom")
        val given = launcherString(EXTRA_DD_CART)
        val inner = when {
            given != null -> try { Uri.parse(given).let { u -> RomFiles.extract({ contentResolver.openInputStream(u)?.let(startRead::counted) }, out) { contentResolver.openChannel(u) } } } catch (e: Exception) { JLog.e(TAG, "64DD cartridge $given: $e"); null }
            else -> devString("ddcart")?.let { name ->
                listOfNotNull(getExternalFilesDir(null), filesDir).map { File(it, "roms/$name") }.firstOrNull { it.exists() }
                    ?.let { f -> RomFiles.extract(f, out) }
            }
        } ?: return null
        JLog.i(TAG, "64DD cartridge ${inner.ifEmpty { given ?: "" }}")
        return out.absolutePath
    }
    /** The running game's cheat-list keys (CheatLogic.keys), read from its header at start. */
    private var cheatKeys: List<String> = emptyList()

    /** The cheats the user left on for this game ([Prepared.cheats], read in [prepareGame]), given to the core before it loads the game. */
    private fun applyCheats(rom: String, saveName: String, userLines: List<String>) {
        cheatKeys = headerKeys(rom) // "": a 64DD disk with no cartridge, no header
        NativeBridge.setWideCamera(com.joeysretro.joey64.video.AutoWide.cameraWords(extrasOn))
        if (saveName.isEmpty()) return
        // The codes Hardcore keeps: widescreen codes (2026-11-16, option A), also for Hardcore turned on mid-game. Since
        // 2026-12-20 a widescreen code is one the user turned on in Cheats (Video's Widescreen row picks none).
        val wideUser = userLines.filter { com.joeysretro.joey64.video.AutoWide.userHasWideCode(listOf(it), extrasOn.wideCodes) }
        NativeBridge.setHardcoreCodes(wideUser.toTypedArray())
        // A netplay room (settings audit 2026-12-10, N1/P1): every player's cheats and codes are off for the play, host and
        // guests alike, so everyone plays the same game; the host gives the core none either (applyCheats). One pop-up.
        if (roomPlay && !roomCheatsOld) {
            JLog.i(TAG, "cheats: ${userLines.size} left on, not used in a netplay room")
            if (com.joeysretro.joey64.netplay.RoomCodes.says(true, userLines, videoAtStart[com.joeysretro.joey64.video.VideoKey.Widescreen], videoAtStart[com.joeysretro.joey64.video.VideoKey.Fps]))
                hardcoreStartPops += InGamePopup("npcodes", InGamePopup.Kind.NetBlocked, getString(R.string.ingame_netplay_room_label),
                    getString(R.string.ingame_netplay_codes_off), getString(R.string.ingame_netplay_same_game))
            return
        }
        // Hardcore: no cheats (RetroAchievements' rules; the host also refuses them), 60 fps off; one pop-up says so
        // (part B mockup 2026-11-16, screen 7).
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) {
            wideUser.forEach { NativeBridge.addCheat(it) }
            val dropped = userLines - wideUser.toSet()
            if (dropped.isNotEmpty()) {
                JLog.i(TAG, "cheats: ${dropped.size} left on, not used in Hardcore (${wideUser.size} widescreen kept)")
                val n = dropped.size
                hardcoreStartPops += InGamePopup("hccheats", InGamePopup.Kind.Hardcore, getString(R.string.ingame_hardcore_label),
                    resources.getQuantityString(R.plurals.ingame_hardcore_cheats_off, n, n), getString(R.string.ingame_hardcore_cheats_casual))
            }
            return
        }
        val lines = com.joeysretro.joey64.netplay.RoomCodes.lines(false, userLines, extrasOn.codeLines)
        for (l in lines) NativeBridge.addCheat(l)
        cheatsMost = lines.size
        JLog.i(TAG, "cheats: ${lines.size} on, keys ${cheatKeys.joinToString()}")
    }

    /** The document a file:// URI is under a granted folder; null for any other URI, or in no granted folder. */
    private fun grantedDocument(uri: Uri): Uri? =
        if (uri.scheme != "file") null
        else com.joeysretro.joey64.launcher.storage.FileLaunch.documentFor(
            contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }, uri.path.orEmpty())

    /** Where this start unpacks its ROM: a file of its own ([RomCache]). Set as [resolveRom] begins. */
    private var romCache = File("")

    /**
     * Copies the ROM behind [uri] to [romCache], unpacking a zip or 7z (RomFiles). Returns the ROM's own name inside an
     * archive (logged only: saves are named after the archive, as RetroArch names them, checked on the Thor 2026-11-06:
     * "Paper Mario - TTYD64.zip" holding "Paper Mario (USA) (patched).z64" has "Paper Mario - TTYD64.srm"; the inner
     * name would also let a hack that keeps the original file name overwrite the real game's save), "" for a plain
     * ROM, or null when it holds no N64 ROM.
     */
    private fun copyToCache(uri: Uri, name: String?): String? =
        try {
            val cart = launcherString(EXTRA_DD_CART)?.let { GameRead.sizeOf(contentResolver, Uri.parse(it)) } ?: 0L
            startRead.begin((source?.bytes ?: 0L).let { if (it > 0) it + cart else 0L }, timed = !GameRead.is7z(name))
            if (com.joeysretro.joey64.patch.RomPatch.kindOf(name.orEmpty()) != null)
                "".takeIf { com.joeysretro.joey64.patch.RomPatches(this).make(uri.toString(), name!!, romCache,
                    com.joeysretro.joey64.launcher.data.LibraryDb.get(this).gameOfFile(uri.toString())?.md5, startRead) }
            else RomFiles.extract({ contentResolver.openInputStream(uri)?.let(startRead::counted) }, romCache, name) { contentResolver.openChannel(uri) }
        }
        catch (e: Exception) { JLog.e(TAG, "ROM $uri can't be read: ${e.javaClass.simpleName}: ${e.message?.take(120)}"); null }

    /** What [prepareGame] got ready off the main thread: the ROM, its save name, a 64DD disk's cartridge, Settings › Saves. */
    private class Prepared(val rom: String, val saveName: String, val ddCart: String?, val savesOpts: com.joeysretro.joey64.saves.SavesOptions,
                           val extras: com.joeysretro.joey64.video.ExtrasOn, val tpak: List<Pair<String, String>>? = null, val md5: String? = null,
                           val cheats: List<String> = emptyList(), val portraitCopy: Boolean = false, val texLook: TexLook? = null)
    /** [prepareGame] stopped because a 64DD disk's cartridge didn't unpack. */
    @Volatile private var cartFailed = false
    /** [prepareGame] is running on [gameIo]. */
    private var preparing = false
    /** Ready, waiting for a surface (it went away while the files were copied). */
    private var prepared: Prepared? = null
    private var surfaceUp = false

    /** The game screen's own surface while it is there, and its size: the game's again when the other screen goes. */
    private var ownHolder: SurfaceHolder? = null
    private var ownW = 0
    private var ownH = 0

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (!mine) return
        ownHolder = holder
        if (gameReady && gameDisplay?.on == null) surfaceIs(holder)
    }

    /** The game draws to [holder] from here on. */
    private fun surfaceIs(holder: SurfaceHolder) {
        NativeBridge.setSurface(holder.surface)
        surfaceUp = true
        swapStall.reset()
        // Paused (the pause menu, or back from a picker it opened): draw the held frame on the new surface,
        // or the game stays black behind the menu until Resume (Thor 2026-11-08). Running, the next frame does.
        if (started) { NativeBridge.showAgain(); return }
        prepared?.let { launchGame(it); return }
        if (preparing || pickingStart || lsWaiting != null) return
        if (outsideStart && !outsideChecked) { checkOutsideStart(); return }
        beginStart()
    }

    /** The start once the state to load is known: the held picture, then [prepareGame] off the main thread. */
    private fun beginStart() {
        // Not once the screen is closing: a cancelled folder picker (fileFolderPicked) finishes it, but the surface still
        // comes back as the picker goes, and starting again here asked for the folder again, round and round (Duo Lite
        // 2026-12-08, a Nano-style file:// start: Back in the picker reopened it at once).
        if (preparing || prepared != null || isFinishing || !startTurn.free(started)) return
        // The touch controls' room in portrait before the held picture is placed: set only when they came up, the held
        // picture went up centred and the game then drew near the top (2026-12-07, Fold 8 cover screen).
        if (com.joeysretro.joey64.launcher.layout.Tv.hasTouch(this))
            NativeBridge.setPortraitTop(portraitTopFor(touchAtStart ?: com.joeysretro.joey64.touch.TouchStore(this).forGame(earlySaveName())))
        showHeldPicture()
        // The file work before a game loads (unpacking the ROM, the 64DD BIOS, a picked data folder's saves, the
        // save backups: a 64DD disk save is 64.9 MB) runs off the main thread (code audit 2, finding 1).
        preparing = true
        fpsHandler.postDelayed(loadingTick, GameRead.SHOW_AFTER_MS)
        reportGameState(loading = true)
        val checkPortrait = portraitEnabled && window.decorView.height >= window.decorView.width &&
            gameDisplay?.hasOtherScreen == false && !roomPlay
        sound.ask()
        gameIo.execute {
            val p = try { prepareGame(checkPortrait) } catch (e: Exception) { JLog.e(TAG, "can't get the game ready: $e"); null }
            if (p != null && !sound.ready(com.joeysretro.joey64.audio.SoundOutputs.WAIT_MS)) JLog.w(TAG, "audio: Android hasn't listed the sound outputs yet, starting without")
            runOnUiThread {
                preparing = false
                if (destroyed || startRead.cancelled) return@runOnUiThread
                if (p == null && backToLibrary) { reportGameState(loading = false); finish(); return@runOnUiThread }
                if (p == null && fileNeedsFolder != null) { askFileFolder(fileNeedsFolder!!); return@runOnUiThread }
                if (p == null) { reportGameState(loading = false); notStarted(cart = cartFailed, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable); return@runOnUiThread }
                prepared = p
                if (surfaceUp) launchGame(p)
            }
        }
    }

    /** How far this start's file has been read, and the loading screen's watch: up when it takes long, unless the state's picture is (on the device's own screen only). */
    private val startRead = GameRead()
    private val loadingTick = object : Runnable {
        override fun run() {
            if (destroyed || isFinishing || started || !(preparing || switching)) return
            val o = overlay
            val up = o?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading
            if (up || (startRead.slow() && (held?.showing != true || onTv()) && o?.screen == null)) {
                if (!up) JLog.i(TAG, "loading screen: up")
                (o ?: newOverlay().also { overlay = it }).screen =
                    com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading(startTitle() ?: earlySaveName() ?: "", startRead.progress())
            }
            fpsHandler.postDelayed(this, 250)
        }
    }

    /** Takes the loading screen down: once the game has drawn, or at once. */
    private fun loadingDown(afterFrames: Boolean) {
        fun up() = overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading
        if (!up()) return
        if (!afterFrames) { overlay?.screen = null; nextCardSoon(); return }
        val until = NativeBridge.framesDrawn() + 1
        fpsHandler.post(object : Runnable {
            override fun run() {
                if (destroyed || !up()) return
                if (NativeBridge.framesDrawn() >= until) { overlay?.screen = null; JLog.i(TAG, "loading screen: gone, the game is up"); nextCardSoon() } else fpsHandler.postDelayed(this, 16)
            }
        })
    }

    /** The state's picture held over a start from a state ([HeldPicture]); null when this start has none. */
    private var held: HeldPicture? = null

    /**
     * A start from a state (Continue, carry on after a crash or Android ending the process, a slot): its picture goes
     * up at once, read on [gameIo] ahead of [prepareGame], and stays until the game's frames from that state are drawn.
     */
    private fun showHeldPicture() {
        val which = startLoad() ?: return
        val name = earlySaveName()?.takeIf { it.isNotEmpty() } ?: return
        val slot: Int? = when {
            which == STATE_AUTO -> StateSlots.AUTO
            which == STATE_RECOVERY -> null
            which.startsWith(STATE_SLOT) -> which.removePrefix(STATE_SLOT).toIntOrNull() ?: return
            else -> return
        }
        gameIo.execute {
            var trim: IntArray? = null
            var mark: Int? = null
            val bmp = try {
                val states = GameStates(this, name)
                states.startPicture(slot)?.let {
                    mark = com.joeysretro.joey64.states.FramePicture.shapeOf(it)
                    // Only a picture from before borders were saved borrows one: since then a picture without one is a
                    // game with no border at that moment, and a border borrowed from another slot would cut it.
                    trim = com.joeysretro.joey64.states.FramePicture.trimOf(it)
                        ?: if (slot != null && (states.savedAt(slot) ?: Long.MAX_VALUE) < BORDERS_SAVED_FROM) borrowedTrim(states, slot) else null
                    com.joeysretro.joey64.states.GameStates.decodePicture(it)
                }
            } catch (e: Exception) { JLog.w(TAG, "held picture: can't read it: $e"); null }
            if (bmp == null) return@execute
            // The game's shape before the picture goes up: prepareGame's comes after it, and the picture stretched then.
            // Outside starts may have no launcher header. Use the same remembered game for
            // both the shape and the crop before the first placement, ahead of ROM preparation.
            val start = com.joeysretro.joey64.video.HeldShape.Game(knownMd5(), launcherString(EXTRA_GAME_CODE)?.ifEmpty { null })
            val game = try { start.or(com.joeysretro.joey64.video.HeldShape.Game.of(heldGames.getString(name, null))) }
                catch (e: Exception) { JLog.w(TAG, "held picture: can't read the last game: $e"); start }
            val shape = try { heldExtras(name, mark, game) } catch (e: Exception) { JLog.w(TAG, "held picture: can't tell the game's shape: $e"); null }
            runOnUiThread {
                if (destroyed || started || held != null) return@runOnUiThread
                gameCode = game.cropKey
                if (shape != null) extrasOn = shape
                applyVideoDisplay()
                held = HeldPicture(this, bmp, trim) { com.joeysretro.joey64.video.HeldShape.flat(extrasOn, mark) }.takeIf { it.show() }
            }
        }
    }

    /** On [gameIo], ahead of [prepareGame]: the shape it will decide for this start ([com.joeysretro.joey64.video.HeldShape]). */
    private fun heldExtras(saveName: String, mark: Int?, game: com.joeysretro.joey64.video.HeldShape.Game): com.joeysretro.joey64.video.ExtrasOn {
        val cheats = com.joeysretro.joey64.cheats.GameCheats(this, saveName).read().codeLines()
        // The lists are read only with a cheat on: it may be a widescreen code.
        val lists = if (cheats.isEmpty() || game.headerKey == null) null else kotlinx.coroutines.runBlocking {
            com.joeysretro.joey64.cheats.CheatLists(this@MainActivity).sourcesForGame(com.joeysretro.joey64.cheats.CheatLogic.keys(game.headerKey), download = false) }
        return com.joeysretro.joey64.video.HeldShape.extras(videoAtStart, game, mark, cheats,
            lists?.let { com.joeysretro.joey64.video.GameExtras.from(it, game.headerKey).wideShapes } ?: emptyMap(),
            roomPlay, devString("env")?.contains("N64_WIDE=") == true, parallel)
    }

    /** What [heldExtras] needs to know of each game, by save name, as it was at its last play. */
    private val heldGames by lazy { getSharedPreferences("held_games", MODE_PRIVATE) }

    private fun keepHeldGame(saveName: String, md5: String?, rom: String) {
        if (saveName.isEmpty()) return
        val h = romHeader(rom, "held picture")
        val now = com.joeysretro.joey64.video.HeldShape.Game(md5, h?.gameCode, h?.let { com.joeysretro.joey64.cheats.CheatLogic.keyOf(it) }).text()
        if (heldGames.getString(saveName, null) != now) heldGames.edit().putString(saveName, now).apply()
    }

    /**
     * The game's border from another of its state pictures, for a picture saved before borders were kept with it
     * (066e105c, 2026-11-17): without it the picture went up uncut and zoomed in as the game took over
     * (2026-12-06, Thor, Banjo-Kazooie Slot 1 from 11-13: cut [0, 0, 0, 0], the game's own l 80 t 26 r 60 b 28).
     * A game keeps one border, so its newest quit save or any slot that has one stands for it; null when none does.
     */
    private fun borrowedTrim(states: GameStates, skip: Int?): IntArray? {
        val slots = listOf<Int?>(StateSlots.AUTO, null) + (1..StateSlots.COUNT).toList()
        for (s in slots) {
            if (s == skip) continue
            val png = try { states.startPicture(s) } catch (e: Exception) { null } ?: continue
            com.joeysretro.joey64.states.FramePicture.trimOf(png)?.let {
                JLog.i(TAG, "held picture: its picture has no border saved, using ${if (s == null) "the recovery picture" else "slot $s"}'s ${it.joinToString(" ")}")
                return it
            }
        }
        return null
    }

    /**
     * Hardcore wanted and the launcher's Continue (or carrying on after a crash) asked for the auto or recovery state:
     * the state isn't loaded and the game starts fresh in Hardcore (2026-11-04). A state the user picked
     * ([EXTRA_CASUAL_STATE], "Play from here in Casual") loads and the play is Casual.
     */
    private val hardcoreFresh: Boolean get() = run {
        val which = askedLoad()
        (which == STATE_AUTO || which == STATE_RECOVERY) && !launcherBool(EXTRA_CASUAL_STATE) &&
            com.joeysretro.joey64.achievements.RaHardcore.wanted(this) &&
            android.system.Os.getenv("N64_NETPLAY") == null && android.system.Os.getenv("N64_NETPLAY_SERVE") == null
    }

    /** The state this start asks for: the launcher's, or the one Continue on Play gave a start from another app ([outsideLoad]). */
    private fun askedLoad(): String? = launcherString(EXTRA_LOAD_STATE) ?: outsideLoad

    /** The state this start loads: the one asked for, unless Hardcore starts the game fresh ([hardcoreFresh]). */
    private fun startLoad(): String? = if (hardcoreFresh || roomPlay) null else askedLoad()

    /**
     * Continue on Play for a start from another app (2026-11-30: Always loads a state from Joey64 or any
     * frontend, Never always starts fresh from either, Ask asks in Joey64 for every start): a ROM another
     * app sent (Cocoon, ES-DE, Daijisho...), not through Joey64's own [GAME_START]. The state is always
     * this game's own, picked here, never one the other app names (its launcher extras are still dropped).
     */
    private val outsideStart: Boolean get() = intent?.getStringExtra(EXTRA_LOAD_STATE) == null &&
        ((intent?.component?.className != GAME_START && intent?.data != null) ||
            // switchGame's relaunch of a start from another app (a player report 2026-12-08, ES-DE: once a game had run
            // in this process, the next ES-DE start came back through GAME_START and Continue on Play was skipped).
            (intent?.component?.className == GAME_START && intent?.getBooleanExtra(EXTRA_OUTSIDE_START, false) == true))
    /** The state Continue on Play (or its Ask popup) picked for an [outsideStart]: STATE_AUTO, "slot:<n>" or null (fresh). */
    private var outsideLoad: String? = null
    /** "Play will always ..." after Y on the outside start's popup, shown as the game opens (as the launcher's EXTRA_PLAY_NOTE). */
    private var outsideNote: String? = null
    /** Continue on Play was looked at for this [outsideStart]. */
    private var outsideChecked = false
    /** The Ask popup is up: the game waits for its answer. */
    private var pickingStart = false

    /**
     * On an [outsideStart]: the question about a recovery state this game left (the library's), then Settings › Saves ›
     * Continue on Play, as the library's Play does (LibraryModel.playAsked).
     */
    private fun checkOutsideStart() {
        outsideChecked = true
        // A driver-trial or settings restart of this same start (0.2.11 audit): the answer given before the restart, not the popup
        // again. Kept in prefs under a one-time token, so another app can't name a state through an extra.
        val tok = intent?.getStringExtra(EXTRA_TRIAL_TOKEN)
        if (tok != null) {
            val p = getSharedPreferences(TRIAL_RESTART_PREFS, MODE_PRIVATE)
            val ok = p.getString("token", null) == tok
            val load = p.getString("load", null)
            p.edit().clear().commit()
            if (ok) {
                outsideLoad = load?.ifEmpty { null }
                JLog.i(TAG, "Continue on Play: the restart keeps ${outsideLoad ?: "start fresh"}")
                beginStart()
                return
            }
        }
        pickingStart = true
        if (com.joeysretro.joey64.achievements.RaHardcore.wanted(this)) { continueOnPlay(); return } // no state loads in Hardcore
        gameIo.execute {
            val name = earlySaveName()?.takeIf { it.isNotEmpty() }
            val r = name?.let { GameStates.Recovery.find(this, it) }?.takeIf { !it.answered }
            val title = if (r == null) null else startTitle() ?: try {
                com.joeysretro.joey64.launcher.data.LibraryDb.get(this).gameWithFile(name, GameStates::saveNameOf)?.shown
            } catch (e: Exception) { JLog.w(TAG, "recovery: can't read the library: $e"); null } ?: name
            val before = r?.let { com.joeysretro.joey64.launcher.RecoveryClose.minutesBefore(this, it.saveName, it.playedFrom) } ?: 0
            runOnUiThread {
                if (destroyed || !pickingStart) return@runOnUiThread
                if (r == null) { continueOnPlay(); return@runOnUiThread }
                JLog.i(TAG, "recovery state, start from another app: asking (${if (r.closedInBackground) "closed in the background" else "$before min before it closed"})")
                recoverAsked = r
                val o = overlay ?: newOverlay().also { overlay = it }
                o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Recover(title!!, before, if (r.closedInBackground) r.savedAt else 0L)
                session?.choosing(true, android.os.SystemClock.elapsedRealtime())
            }
        }
    }

    /** The recovery state the question is up about. */
    private var recoverAsked: GameStates.Recovery? = null

    /**
     * The recovery question's answer for an [outsideStart], as the library's: Continue (true) starts from the state, Delete it
     * (false) drops it, Not now (null) leaves it and isn't asked again; without it the start goes on to Continue on Play.
     */
    private fun recoverAnswered(carryOn: Boolean?) {
        if (!pickingStart || overlay?.screen !is com.joeysretro.joey64.launcher.ingame.PauseScreen.Recover) return
        overlay?.screen = null
        session?.choosing(false, android.os.SystemClock.elapsedRealtime())
        JLog.i(TAG, "recovery state: " + when (carryOn) { true -> "Continue"; false -> "Delete it"; null -> "Not now" })
        val r = recoverAsked ?: return continueOnPlay()
        gameIo.execute {
            if (carryOn == null) GameStates.Recovery.notNow(this, r.saveName, r.savedAt)
            else if (!carryOn) GameStates.Recovery.clear(this, r.saveName)
            // Deleted meanwhile (the library's Saves page): the start goes on without it.
            val there = carryOn == true && GameStates.Recovery.find(this, r.saveName) != null
            runOnUiThread {
                if (destroyed || !pickingStart) return@runOnUiThread
                if (!there) { continueOnPlay(); return@runOnUiThread }
                outsideLoad = STATE_RECOVERY
                pickingStart = false
                if (surfaceUp && !started) beginStart()
            }
        }
    }

    /** [checkOutsideStart]'s second step: Settings › Saves › Continue on Play. */
    private fun continueOnPlay() {
        gameIo.execute {
            val opts = com.joeysretro.joey64.saves.SavesStore(this).read()
            val how = opts.continueOnPlay
            val name = earlySaveName()?.takeIf { it.isNotEmpty() }
            val states = if (how == com.joeysretro.joey64.saves.ContinueOnPlay.Never || name == null) emptyList()
                else try { com.joeysretro.joey64.launcher.carryOnStates(GameStates(this, name).slotFiles()) }
                    catch (e: Exception) { JLog.w(TAG, "Continue on Play: can't read the states: $e"); emptyList() }
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                when {
                    states.isEmpty() -> JLog.i(TAG, "Continue on Play (${how.name}), start from another app: no state, the game starts fresh")
                    how == com.joeysretro.joey64.saves.ContinueOnPlay.Always -> {
                        outsideLoad = when (val slot = com.joeysretro.joey64.launcher.alwaysSlot(states, opts.continueFrom)) {
                            null -> null
                            StateSlots.AUTO -> STATE_AUTO
                            else -> STATE_SLOT + slot
                        }
                        JLog.i(TAG, "Continue on Play (Always, from ${opts.continueFrom.name}), start from another app: ${outsideLoad ?: "no state, fresh"}")
                    }
                    else -> {
                        JLog.i(TAG, "Continue on Play (Ask), start from another app: Pick where to start, ${states.size} states")
                        val o = overlay ?: newOverlay().also { overlay = it }
                        o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.PickStart(startTitle() ?: name!!, states)
                        session?.choosing(true, android.os.SystemClock.elapsedRealtime())
                        return@runOnUiThread
                    }
                }
                pickingStart = false
                if (surfaceUp && !started) beginStart()
            }
        }
    }

    /** The Ask popup's answer for an [outsideStart]: a slot, FRESH, or null (B: the game screen closes, back to that app). */
    private fun outsidePicked(slot: Int?, always: Boolean) {
        if (!pickingStart) return
        overlay?.screen = null
        if (slot == null) { JLog.i(TAG, "Continue on Play: Pick where to start closed, nothing starts"); pickingStart = false; finish(); return }
        session?.choosing(false, android.os.SystemClock.elapsedRealtime())
        if (always) {
            val store = com.joeysretro.joey64.saves.SavesStore(this)
            val to = if (slot == com.joeysretro.joey64.launcher.FRESH) com.joeysretro.joey64.saves.ContinueOnPlay.Never else com.joeysretro.joey64.saves.ContinueOnPlay.Always
            store.save(store.read().alwaysFromPlay(fresh = slot == com.joeysretro.joey64.launcher.FRESH))
            JLog.i(TAG, "Continue on Play set to ${to.name} from the game screen's popup")
            outsideNote = getString(if (slot == com.joeysretro.joey64.launcher.FRESH) R.string.ingame_playnote_fresh else R.string.ingame_playnote_auto)
        }
        outsideLoad = when (slot) {
            com.joeysretro.joey64.launcher.FRESH -> null
            StateSlots.AUTO -> STATE_AUTO
            else -> STATE_SLOT + slot
        }
        JLog.i(TAG, "Continue on Play: picked ${outsideLoad ?: "start fresh"}")
        pickingStart = false
        if (surfaceUp && !started) beginStart()
    }

    /** Hardcore's pop-ups for this start (cheats left off, Continue starting fresh), shown once the game is up. */
    private val hardcoreStartPops = java.util.concurrent.CopyOnWriteArrayList<InGamePopup>()

    private fun hardcoreOffPop() = InGamePopup("hardcore", InGamePopup.Kind.HardcoreOff, getString(R.string.ingame_hardcore_off_label), getString(R.string.ingame_hardcore_off_casual),
        getString(R.string.ingame_hardcore_off_restart))

    /** On [gameIo]: everything before loadGame that reads or writes files. Null: no ROM. */
    /** Back in one of Save sync's questions: this start ends without a word. */
    @Volatile private var backToLibrary = false
    /** Until when a question that replaced another by itself takes no pick, and whether the next one does that. */
    @Volatile private var syncAnswersFrom = 0L
    private var syncTurnedOver = false
    private val syncAnswer = java.util.concurrent.ArrayBlockingQueue<com.joeysretro.joey64.sync.SyncAsk.Answer>(1)

    /** Puts a question of Save sync's up before the game starts and waits for its answer, on the file thread ([prepareGame]). */
    private val syncAsker = com.joeysretro.joey64.sync.SyncAsk.Asker { q, changed ->
        syncAnswer.clear()
        // One that took another's place by itself may come up under a press meant for that one.
        syncAnswersFrom = if (syncTurnedOver) android.os.SystemClock.elapsedRealtime() + SYNC_PRESS_MS else 0L
        syncTurnedOver = false
        runOnUiThread {
            if (destroyed) return@runOnUiThread
            (overlay ?: newOverlay().also { overlay = it }).screen =
                com.joeysretro.joey64.launcher.ingame.PauseScreen.SyncQuestion(startTitle() ?: earlySaveName() ?: "", q)
            session?.choosing(true, android.os.SystemClock.elapsedRealtime())
        }
        var a: com.joeysretro.joey64.sync.SyncAsk.Answer? = null
        while (a == null) {
            a = syncAnswer.poll(3, java.util.concurrent.TimeUnit.SECONDS)
                ?: if (destroyed || isFinishing || startRead.cancelled) com.joeysretro.joey64.sync.SyncAsk.Answer.Back
                else if (changed()) { syncTurnedOver = true; com.joeysretro.joey64.sync.SyncAsk.Answer.Again } else null
        }
        runOnUiThread {
            if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.SyncQuestion) overlay?.screen = null
            session?.choosing(false, android.os.SystemClock.elapsedRealtime())
        }
        a
    }

    private fun prepareGame(checkPortrait: Boolean): Prepared? {
        // RetroAchievements Hardcore for this play, before the widescreen / 60 fps codes and cheats are picked: a start
        // from a state (Continue, a slot, carrying on after a crash) or in a netplay room plays in Casual.
        // Continue and carrying on after a crash start fresh in Hardcore instead (2026-11-04 and part B screen 5).
        val netplay = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
        com.joeysretro.joey64.achievements.RaHardcore.startPlay(this, casualState = startLoad() != null, netplay = netplay,
            asked = launcherBool(EXTRA_HARDCORE_PLAY))
        if (hardcoreFresh) {
            JLog.i(TAG, "Hardcore: ${launcherString(EXTRA_LOAD_STATE)} not loaded, the game starts fresh")
            hardcoreStartPops += InGamePopup("hcfresh", InGamePopup.Kind.Hardcore, getString(R.string.ingame_hardcore_label), getString(R.string.ingame_hardcore_continue_fresh), getString(R.string.ingame_hardcore_saves_load))
        }
        if (launcherBool(EXTRA_WAS_HARDCORE)) hardcoreStartPops += hardcoreOffPop()
        var (rom, saveName) = resolveRom() ?: run { JLog.e(TAG, "No ROM. Push one to ${getExternalFilesDir(null)}/test.z64"); return null }
        val disk = RomFiles.isDiskName(rom)
        // A 64DD disk: the IPL BIOS comes from the data folder's bios/ (the core reads its copy in files/system).
        if (disk) com.joeysretro.joey64.launcher.storage.BiosSync.refresh(this)
        val ddCart = if (disk) resolveDdCart() else null
        // A cartridge was given and didn't unpack: the disk alone would start with no word of it (code audit 2).
        if (disk && ddCart == null && (launcherString(EXTRA_DD_CART) != null || devString("ddcart") != null)) {
            JLog.e(TAG, "64DD: the cartridge didn't unpack, not starting the disk alone")
            cartFailed = true
            return null
        }
        // Settings › Saves: a copy of the save RAM before the core can write it (Back up saves).
        val opts = com.joeysretro.joey64.saves.SavesStore(this).read()
        // A picked data folder: its copy of the save RAM comes into files/saves, where the core reads it.
        // The folder's save format first: another device can have changed it.
        com.joeysretro.joey64.launcher.storage.SaveFormats.look(this)
        // In RMG's format a save is found by the ROM's MD5, and a frontend's game needn't be in the library.
        var hashed: String? = null
        if (!disk && saveName.isNotEmpty() && com.joeysretro.joey64.launcher.storage.SaveFormats.needsGame(this)) try {
            hashed = knownMd5()?.takeUnless { TrainController.matches(it) } ?: romMd5(rom)
            hashed?.let { com.joeysretro.joey64.launcher.storage.SaveFormats.started(this, saveName, it) { HeldRom.open(rom) } }
        } catch (e: Exception) { JLog.e(TAG, "saves: can't read the ROM's name: $e") }
        val goesOn = com.joeysretro.joey64.sync.SyncCenter.atStart(this, saveName, if (roomPlay) null else syncAsker)
        syncTurn = com.joeysretro.joey64.sync.SyncCenter.turn
        if (!goesOn) { backToLibrary = true; com.joeysretro.joey64.sync.SyncCenter.notPlayed(applicationContext, syncTurn); return null }
        if (saveName.isNotEmpty()) savesAtStart = com.joeysretro.joey64.saves.SavePictures.Start(File(filesDir, "saves"),
            com.joeysretro.joey64.launcher.storage.SrmSync.names(saveName))
        com.joeysretro.joey64.saves.SaveBackups.maybeBackUp(com.joeysretro.joey64.launcher.storage.DataFolders.current(this).space,
            saveName, opts.backups, opts.backupsKeep)
        // A disk whose dump doesn't run as dumped gets its per-game bytes (DiskFixes): the unpacked copy and the core's
        // disk save, after SrmSync brought the folder's save in. The disk's MD5 stays the dump's.
        // Only ever a copy in the cache: a disk read straight from a file (dev `--es rom` from files/roms) is copied there
        // first, so the user's own file is never written.
        var diskMd5: String? = null
        if (disk) try {
            val f = File(rom)
            DiskFixes.fixFor(f, knownMd5())?.let { (m, fix) ->
                diskMd5 = m
                val work = if (f.canonicalPath.startsWith(cacheDir.canonicalPath + File.separator)) f
                    else File(RestartActivity.romCache.place(cacheDir, "dd").apply { mkdirs(); listFiles()?.forEach { it.delete() } }, f.name).also { f.copyTo(it, true); rom = it.absolutePath }
                JLog.i(TAG, DiskFixes.apply(fix, work, File(File(filesDir, "saves"), "${f.name}.disk_save")))
            }
        } catch (e: Exception) { JLog.e(TAG, "64DD: disk fix failed: $e") }
        // The ROM's MD5 once, here off the main thread, for Auto pak, Controls, reports and the next restart (code audit 3, M18).
        val given = knownMd5()?.takeUnless { TrainController.matches(it) }
        // The library's MD5 is the file's when it was last read: one replaced since has another. Automatic widescreen changes
        // the picture, and some games' memory, by it, so for a game it would widen the ROM about to run is read.
        val md5 = if (!disk && com.joeysretro.joey64.video.AutoWide.readsRom(given, videoAtStart[com.joeysretro.joey64.video.VideoKey.Widescreen])) {
            val t0 = android.os.SystemClock.uptimeMillis()
            (hashed.takeIf { given == null } ?: romMd5(rom)).also {
                val ms = android.os.SystemClock.uptimeMillis() - t0
                if (it.equals(given, ignoreCase = true)) JLog.i(TAG, "automatic widescreen: the ROM is the library's, read in $ms ms")
                else JLog.w(TAG, "automatic widescreen: the ROM isn't the one the library knows ($given), its MD5 is $it, read in $ms ms")
            }
        } else given ?: diskMd5 ?: hashed ?: romMd5(rom, disk)
        // The cheats left on, here too: a picked data folder's file is a provider query and read (code audit 3, M19).
        val cheats = if (saveName.isEmpty()) emptyList() else try { com.joeysretro.joey64.cheats.GameCheats(this, saveName).read().codeLines() }
            catch (e: Exception) { JLog.e(TAG, "cheats: can't read this game's: $e"); emptyList() }
        val extras0 = gameExtras(if (disk) ddCart ?: "" else rom, cheats, if (disk) null else md5)
        // Automatic widescreen: never on top of a widescreen code, the game's own 16:9 mode or a code in Cheats.
        val wideId = if (disk) null else com.joeysretro.joey64.video.AutoWide.checkedId(md5) {
            romMd5(rom, whole = true)
        }
        val wide = com.joeysretro.joey64.video.AutoWide.decide(wideId,
            videoAtStart[com.joeysretro.joey64.video.VideoKey.Widescreen], extras0, cheats, extras0.wideCodes, roomPlay,
            devString("env")?.contains("N64_WIDE=") == true, com.joeysretro.joey64.achievements.RaHardcore.on(), parallel)
        val extras = com.joeysretro.joey64.video.ExtrasOn.withUserCode(com.joeysretro.joey64.video.AutoWide.shaped(extras0, wide), cheats)
        try { keepHeldGame(saveName, md5, if (disk) ddCart ?: "" else rom) } catch (e: Exception) { JLog.w(TAG, "held picture: can't keep the game's keys: $e") }
        lsLoaded = !devInterp && parallel && !roomPlay && lsRunsHere && videoAtStart[com.joeysretro.joey64.video.VideoKey.Interp] == Interpolation.LS &&
            com.joeysretro.joey64.video.LosslessFile(this).load()
        val texLook = if (!parallel || devString("env")?.contains("N64_RDP_TEXPACK=") == true) null
            else try { lookForTexPack(if (disk) ddCart ?: "" else rom) } catch (e: Exception) { JLog.w(TAG, "texture packs: $e"); null }
        val tpak = if (disk) null else transferPak(saveName)
        // The core's Transfer Pak start reads the cartridge from its path.
        if (tpak != null) HeldRom.of(rom)?.let { held ->
            val f = copyOf(held)
            romDone(rom); rom = f.path
            RestartActivity.romCache.use(rom); romInUse = rom
        }
        return Prepared(rom, saveName, ddCart, opts, extras, tpak, md5, cheats,
            checkPortrait && !disk && com.joeysretro.joey64.companion.GamePage.supports(this, rom) { startRead.cancelled }, texLook)
    }

    /**
     * Transfer Pak (paks mockup 2026-11-08, scratchpad build_paks2.py): each player whose pak is the Transfer
     * Pak, with a Game Boy game picked, plays their own Game Boy game (copied, unzipped, to cache/tpak/p<n>/) and save
     * (Joey64's own copy, named after the Game Boy game as RetroArch names its save: saves/transferpak/<Game Boy game>.srm,
     * or <Game Boy game>.p<n>.srm when an earlier port has the same game (GameBoyFiles.saveTags), synced with the data folder like the save RAM; GameBoyFiles.saveCopy). Four pairs by port, ("", "") for none (README work order (44),
     * core tpak-ports). Null: no player has one.
     */
    private fun transferPak(saveName: String): List<Pair<String, String>>? {
        if (saveName.isEmpty()) return null
        val set = try { controlsStore.forGame(saveName) } catch (e: Exception) { return null }
        tpakAtStart = set.players.map { com.joeysretro.joey64.controls.PakSummary.transferKey(it) }
        // The save copy's name: the Game Boy game's own, with ".p<n>" only when another port has that name; each port keeps
        // the name it was given in this game (the same notes the data folder's sync names come from).
        val gbf = com.joeysretro.joey64.controls.GameBoyFiles
        val tags = gbf.tagsFor(set.players, gbf.keptTags(this))
        gbf.keepTags(this, set.players.map { p -> p.gbGame?.name?.takeIf { p.pak == Pak.Transfer } }, tags)
        val paks = set.players.mapIndexed { i, p ->
            val game = p.gbGame
            if (p.pak != Pak.Transfer || game == null) return@mapIndexed "" to ""
            val rom = com.joeysretro.joey64.controls.GameBoyFiles.copyGame(this, game.uri, game.name, File(cacheDir, "tpak/p${i + 1}").apply { mkdirs() })
                ?: return@mapIndexed "" to ""
            val ram = com.joeysretro.joey64.controls.GameBoyFiles.saveCopy(this, saveName, game.name, p.gbSave?.uri, i + 1, tags[i]) { com.joeysretro.joey64.launcher.storage.SrmSync.retire(this, it) } ?: run {
                // Not with another save in its place (code audit 3, M8): this player's Transfer Pak is empty this play, and says so.
                val what = p.gbSave?.name ?: getString(R.string.ingame_tpak_gb_save)
                runOnUiThread { pop("tpak", InGamePopup.Kind.Problem, getString(R.string.ingame_tpak_label), getString(R.string.ingame_didnt_load, what), getString(R.string.ingame_tpak_empty, i + 1)) }
                return@mapIndexed "" to ""
            }
            JLog.i(TAG, "Transfer Pak, player ${i + 1}: ${com.joeysretro.joey64.controls.GameBoyFiles.describe(game.name, p.gbSave?.name)}, playing ${ram.name}")
            rom.absolutePath to ram.absolutePath
        }
        return paks.takeIf { l -> l.any { it.first.isNotEmpty() } }
    }

    /** On the main thread, with a surface: the rest of the start. */
    // Launch handoff (2026-12-19, CX-1219-024): a game started while the library's pipeline warm-up (:warm) runs for the
    // same setup doesn't kill it (which lost every build, the cache being written at its end). It holds loadGame, the
    // warm-up's progress on the Preparing graphics card, and waits for it to finish (CX-1219-047); one that stalls
    // (WARM_STALL_MS without a build) or runs past WARM_MAX_MS is asked to stop early (PipelineWarmup.askStop: builds in
    // flight finish, the rest are skipped, what was built is saved, and the next library kick builds the rest). The core
    // loads once the :warm process is gone, so nothing is built twice and one process at a time writes the cache file.
    // The ROM and save work (prepareGame) goes on meanwhile; the UI isn't held (a poll every WARM_POLL_MS). Quit leaves the warm-up running. A warm-up still there WARM_STOP_GRACE_MS after the ask is killed
    // (the service's stop, as before the handoff) and the game loads at the latest WARM_KILL_GRACE_MS after that.
    // Odin 3 Turnip 4x / RG477M malisx2 2x, full waits (h1t, h1m): play compiles 620-640 / 1100-1160 ms -> 11-18 ms, but a
    // start 1 s into the Mali warm-up waited 6.3 s for it, against 1.1-2.3 s of stalls it saved: hence the budget.
    private var warmWait: com.joeysretro.joey64.video.PipelineWarmup.Running? = null
    private var warmWaitFrom = 0L
    /** This start is counted as a game that is up ([PipelineWarmup.handoff]), until [onDestroy]. */
    private var warmHandedOff = false
    private var warmAskAt = 0L
    private var warmLastBuilt = -1
    private var warmLastBuildAt = 0L
    private var warmKillAt = 0L
    /** This is the first game start since Joey64 was updated (not a fresh install): the Preparing card keeps its update text. */
    private var warmAfterUpdate = false

    /**
     * The first game start on this device since an update (the install's lastUpdateTime differs from its firstInstallTime
     * and from the one the last game start noted in the `device` pref `play_install`); notes this start's.
     */
    private fun firstStartSinceUpdate(): Boolean = try {
        val pkg = packageManager.getPackageInfo(packageName, 0)
        val prefs = getSharedPreferences("device", MODE_PRIVATE)
        val noted = prefs.getLong("play_install", 0L)
        prefs.edit().putLong("play_install", pkg.lastUpdateTime).apply()
        pkg.lastUpdateTime != pkg.firstInstallTime && noted != pkg.lastUpdateTime
    } catch (_: Exception) { false }

    /** The game's renderer, driver and resolution are Global's, which the warm-up builds for, and no dev extra changes them; not for a room. */
    private fun warmSameSetup(): Boolean {
        if (devString("driver") != null || devString("renderer") != null || devFlag("nocap") || roomPlay) return false
        if (devString("opts")?.contains(UPSCALE_KEY) == true) return false
        val md5 = launcherString(EXTRA_MD5)
        if (md5 != null && GpuRules.gameRenderer(md5) != null) return false
        val game = videoAtStart
        val global = globalAtStart
        return listOf(com.joeysretro.joey64.video.VideoKey.Renderer, com.joeysretro.joey64.video.VideoKey.Driver,
            com.joeysretro.joey64.video.VideoKey.Resolution).all { game[it] == global[it] } && startStep() == global.step // not for a shader that takes the source size
    }

    /**
     * This start's setup as the warm-up can build it (PipelineWarmup.Own): the game's renderer, driver (a per-game rule's
     * when both are on Auto) and resolution, and whether it plays a texture pack. Null when nothing can be built ahead:
     * GLideN64, a driver the user added, a room (its other players don't wait), a dev start that picks for itself.
     */
    private fun ownSetup(pack: Boolean): com.joeysretro.joey64.video.PipelineWarmup.Own? {
        if (devString("driver") != null || devString("renderer") != null || devFlag("nocap") || roomPlay) return null
        if (devString("opts")?.contains(UPSCALE_KEY) == true) return null
        val md5 = launcherString(EXTRA_MD5)
        if (md5 != null && GpuRules.gameRenderer(md5) != null) return null
        val family = com.joeysretro.joey64.video.PipelineWarmup.ruleFamily(
            getSharedPreferences("device", MODE_PRIVATE).getString("gpu_family", null), com.joeysretro.joey64.video.PipelineWarmup.family(this))
        val own = com.joeysretro.joey64.video.PipelineWarmup.ownOf(video, startStep(), pack, GpuRules.gameDriverByKey(md5, family)?.id)
        return trialGameDriver?.let { own?.copy(driver = it.id) } ?: own
    }

    /** Whether this start plays a texture pack, as [setUpTexPack] will pick it; dev: one given in --es env. */
    private fun playsPack(rom: String): Boolean = try {
        if (devString("env")?.contains("N64_RDP_TEXPACK=") == true) true
        else {
            val store = com.joeysretro.joey64.video.TexPackStore(this)
            val index = store.index()
            val name = if (index.isNullOrEmpty()) null else romPackName(rom)
            name != null && com.joeysretro.joey64.video.TexPacks.pick(index!!, name, video[com.joeysretro.joey64.video.VideoKey.TexPack], store::playable) != null
        }
    } catch (e: Exception) { JLog.w(TAG, "launch handoff: texture packs: $e"); false }

    private var warmOwnLooked = false

    /**
     * After [warmGate], with the game unpacked: a start whose setup isn't Global's (the game's own renderer, driver or
     * resolution, or a texture pack) is noted for the library's warm-ups ([PipelineWarmup.noteOwn]). When one for this
     * setup is running, the start waits for it as for Global's; one for another setup is asked to end
     * ([PipelineWarmup.handoff] had left it: the pack wasn't known). True: waiting (looked at again); false: load.
     */
    private fun warmOwnGate(p: Prepared): Boolean {
        if (warmOwnLooked) return false
        warmOwnLooked = true
        if (devString("env")?.split(',')?.any { it.trim() == "N64_WARM_OWN=0" } == true) return false
        val w = com.joeysretro.joey64.video.PipelineWarmup
        val own = ownSetup(playsPack(if (RomFiles.isDiskName(p.rom)) p.ddCart ?: "" else p.rom))
        if (own != null && (own.pack || trialGameDriver != null || !warmSameSetup())) w.noteOwn(this, own)
        val r = w.running(this)?.takeIf { it.own != null } ?: return false
        // One wait a start: after one that was given up, this one isn't waited for from the beginning again.
        if (r.own != own || warmAskAt != 0L || !w.sameSetup(r.key, w.key(this, own))) { w.stopAtCheckpoint(this, r); return false }
        JLog.i(TAG, "launch handoff: this game's own setup ($own) is being built (${r.built} of ${r.queued}); waiting for it")
        // One deadline a start: what it waited before counts for this one too.
        warmWait = r; warmLastBuilt = -1; warmLastBuildAt = android.os.SystemClock.elapsedRealtime()
        launchLater(p) { fpsHandler.postDelayed(it, WARM_POLL_MS) }
        return true
    }

    /**
     * The driver a per-game rule runs for this start (GpuRules.gameDriver, as setupGpu applies it: Global's Driver and
     * Renderer on Auto, on the GPU family the last game start noted), which only the second-driver warm-up builds; null
     * when no rule applies or the family isn't known yet (then the main warm-up is this start's, as before).
     */
    private fun warmRuleDriver(): String? {
        val global = globalAtStart
        if (global[com.joeysretro.joey64.video.VideoKey.Driver] !in setOf("auto", "") ||
            global[com.joeysretro.joey64.video.VideoKey.Renderer] !in setOf("auto", "")) return null
        // The last game start's GPU family, else (the first start after an install) the warm-up's own
        val family = com.joeysretro.joey64.video.PipelineWarmup.ruleFamily(
            getSharedPreferences("device", MODE_PRIVATE).getString("gpu_family", null), com.joeysretro.joey64.video.PipelineWarmup.family(this))
        // The first start after an install, before the warm-up has probed the GPU: no family yet. A game that has a rule on
        // some GPU then looks again in warmGate once the warm-up writes it (CX-1220-023).
        warmRulePending = family == null && GpuRules.ruleGames(listOfNotNull(launcherString(EXTRA_MD5))).isNotEmpty()
        return GpuRules.gameDriverByKey(launcherString(EXTRA_MD5), family)?.id
    }

    /** Smooth start (CX-1220-027): the rule driver whose warm-up this start waits for, the main warm-up it stopped, when it was started. */
    private var warmSecondFor: String? = null
    private var warmSecondMain: com.joeysretro.joey64.video.PipelineWarmup.Running? = null
    private var warmSecondKickAt = 0L

    /**
     * The smooth start's first phases, before the second-driver warm-up's progress line exists: the main warm-up ending at its
     * checkpoint (the handoff's watcher stops it at 3 s and kills it 2 s later; given up here at [WARM2_MAIN_MS]), then
     * the second-driver warm-up started and seen ([WARM2_START_MS]). Each bound gives up to loading at once, as today.
     * True: still waiting (polled again); false: go on (warmWait set to the second warm-up, or loading).
     */
    private fun warmSecondGate(p: Prepared): Boolean {
        val rule = warmSecondFor ?: return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (warmWaitFrom == 0L) { warmWaitFrom = now; warmLastBuildAt = now; warmLastBuilt = -1 }
        val waited = now - warmWaitFrom
        val main = warmSecondMain
        fun giveUp(why: String): Boolean { JLog.w(TAG, "launch handoff: smooth start: $why after $waited ms; loading"); warmSecondFor = null; warmCardDown(); return false }
        com.joeysretro.joey64.video.PipelineWarmup.running(this, second = true)?.takeIf { com.joeysretro.joey64.video.PipelineWarmup.sameSetup(it.key, warmKey, second = true) }?.let { r ->
            JLog.i(TAG, "launch handoff: smooth start: the $rule warm-up is running after $waited ms (${r.driver}, ${r.built} of ${r.queued}); waiting for it")
            warmSecondFor = null; warmWait = r; warmLastBuildAt = now
            return false
        }
        if (warmSecondKickAt == 0L) {
            if (main != null && (OwnProcess.alive(main.pid) || warmStopping?.over(false) == false)) {
                if (waited >= WARM2_MAIN_MS) return giveUp("the main warm-up still there")
            } else {
                warmSecondKickAt = now
                JLog.i(TAG, "launch handoff: smooth start: the main warm-up ended after $waited ms; starting the $rule warm-up")
                // A start before the library's first kick: nothing has noted this rule game yet.
                com.joeysretro.joey64.video.PipelineWarmup.noteRuleGame(this, launcherString(EXTRA_MD5))
                com.joeysretro.joey64.video.PipelineWarmup.kickSecond(this)
                warmKicked(second = true)
            }
        } else if (com.joeysretro.joey64.video.PipelineWarmup.done(this, com.joeysretro.joey64.video.PipelineWarmup.secondKey(this), second = true)) {
            return giveUp("the $rule warm-up ended before it was seen")
        } else if (kickFailed(now - warmSecondKickAt, second = true)) return giveUp("the $rule warm-up didn't start in ${now - warmSecondKickAt} ms")
        val o = overlay ?: newOverlay().also { overlay = it }
        if (!menuOpen && (o.screen == null || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading))
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing(
                startTitle() ?: earlySaveName() ?: "", 0, main?.queued ?: 0, null, hotkeys.button, importWait = !warmAfterUpdate)
        launchLater(p) { fpsHandler.postDelayed(it, WARM_POLL_MS) }
        return true
    }

    /** Set by [warmRuleDriver]: this game's rule couldn't be known at the handoff (no GPU family yet). */
    private var warmRulePending = false

    /**
     * [warmGate]'s second look for [warmRulePending]: once the warm-up has written the GPU family, the game's rule driver;
     * when the warm-up being waited for doesn't build for it, it is asked to stop at its checkpoint and the game loads,
     * as the handoff does when the rule is known at once. True: no longer waiting.
     */
    private fun warmRuleLate(r: com.joeysretro.joey64.video.PipelineWarmup.Running, waited: Long): Boolean {
        if (!warmRulePending) return false
        val family = com.joeysretro.joey64.video.PipelineWarmup.family(this) ?: return false
        warmRulePending = false
        val rule = GpuRules.gameDriverByKey(launcherString(EXTRA_MD5), family)?.id
        if (com.joeysretro.joey64.video.PipelineWarmup.waitFor(true, rule, r.second, r.driver)) {
            JLog.i(TAG, "launch handoff: GPU family $family known after $waited ms; the game's rule ${rule ?: "(none)"} keeps the wait")
            return false
        }
        com.joeysretro.joey64.video.PipelineWarmup.stopAtCheckpoint(this, r)
        // As at the handoff: the smooth start waits for the rule driver's own warm-up when it hasn't run here yet.
        if (rule != null && !r.second && com.joeysretro.joey64.video.PipelineWarmup.running(this, second = true) == null &&
            !com.joeysretro.joey64.video.PipelineWarmup.done(this, com.joeysretro.joey64.video.PipelineWarmup.secondKey(this), second = true)) {
            warmSecondFor = rule; warmSecondMain = r
            JLog.i(TAG, "launch handoff: GPU family $family known after $waited ms; the game's rule runs $rule, not ${r.driver}: the warm-up stops at its checkpoint, then the $rule warm-up is waited for")
        } else JLog.i(TAG, "launch handoff: GPU family $family known after $waited ms; the game's rule runs $rule, not ${r.driver}: the warm-up stops at its checkpoint, loading")
        return true
    }

    private fun warmCardDown() {
        if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing) overlay?.screen = null
    }

    /** True while the game waits for the warm-up: [launchGame] runs again in WARM_POLL_MS. */
    @Volatile private var warmKickAt = 0L

    private var warmBound: android.content.ServiceConnection? = null
    private var warmBoundSecond = false

    /**
     * Bound to the warm-up this start waits for, so Android runs it as the foreground game's work and it builds at normal
     * priority (PipelineWarmupService.boost); let go when the wait ends. Without BIND_AUTO_CREATE: a warm-up that ends
     * isn't started again. N64_WARM_BOOST=0 in --es env: not bound, background priority as before.
     */
    private fun warmBoost(on: Boolean) {
        val second = warmWait?.second ?: (warmSecondFor != null && warmSecondKickAt != 0L)
        if (warmBound != null && (!on || warmBoundSecond != second)) {
            try { unbindService(warmBound!!) } catch (_: Exception) {}
            warmBound = null
        }
        if (!on || warmBound != null || devString("env")?.split(',')?.any { it.trim() == "N64_WARM_BOOST=0" } == true) return
        val conn = object : android.content.ServiceConnection {
            override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) {}
            override fun onServiceDisconnected(name: android.content.ComponentName?) {}
        }
        val cls = if (second) com.joeysretro.joey64.video.PipelineWarmup2Service::class.java else com.joeysretro.joey64.video.PipelineWarmupService::class.java
        val ok = try { bindService(Intent(this, cls), conn, BIND_IMPORTANT) } catch (e: Exception) { JLog.w(TAG, "launch handoff: warm-up not bound: $e"); false }
        // Kept either way: a bind that returned false still has to be let go.
        warmBound = conn; warmBoundSecond = second
        JLog.i(TAG, "launch handoff: ${if (second) "second-driver " else ""}warm-up bound for this wait: $ok")
    }

    private var warmKickRetries = 0
    /** How long a kicked warm-up without a process is waited for: shorter after a start that was refused it. */
    private var warmRefusedMs = com.joeysretro.joey64.video.PipelineWarmup.KICK_REFUSED_MS
    /** And one with a process but no progress. */
    private var warmLateMs = WARM2_START_MS

    /** A warm-up was kicked: its own tries, and less time when this one was refused at an earlier start. */
    private fun warmKicked(second: Boolean) {
        val w = com.joeysretro.joey64.video.PipelineWarmup
        val refused = w.refused(this, second)
        warmKickRetries = 0
        warmRefusedMs = if (refused) w.KICK_AGAIN_MS else w.KICK_REFUSED_MS
        warmLateMs = if (refused) w.KICK_REFUSED_MS else WARM2_START_MS
    }

    /**
     * True: the kicked warm-up isn't coming, load the game. Until then it is kicked again while it has no process: a
     * service refused before the game screen was in front may be let through now (PipelineWarmup.kickStep), the first time
     * by PipelineWarmup.knock. One refused to the end is noted, so the next start gives it less time, and stopped, so it
     * can't come up beside the game.
     */
    private fun kickFailed(ms: Long, second: Boolean): Boolean {
        val w = com.joeysretro.joey64.video.PipelineWarmup
        when (w.kickStep(ms, w.processUp(this, second), warmKickRetries, warmLateMs, warmRefusedMs)) {
            com.joeysretro.joey64.video.PipelineWarmup.KickStep.WAIT -> return false
            com.joeysretro.joey64.video.PipelineWarmup.KickStep.RETRY -> {
                warmKickRetries++
                JLog.i(TAG, "launch handoff: no warm-up process after $ms ms, asked again ($warmKickRetries)")
                if (warmKickRetries == 1) {
                    // The knock gets its time however late this first look came.
                    warmRefusedMs = maxOf(warmRefusedMs, ms + w.KICK_RETRY_MS); warmLateMs = maxOf(warmLateMs, warmRefusedMs)
                    w.knock(this, second, warmTarget) { !destroyed && !isFinishing && warmWait == null && if (second) warmSecondFor != null else warmKickAt != 0L }
                } else if (second) w.kickSecond(applicationContext) else w.kick(applicationContext, target = warmTarget)
                return false
            }
            com.joeysretro.joey64.video.PipelineWarmup.KickStep.REFUSED -> {
                JLog.w(TAG, "launch handoff: this device didn't start the warm-up service in $ms ms; the next start asks again")
                w.noteRefused(this, second)
                w.stop(this, second)
                return true
            }
            com.joeysretro.joey64.video.PipelineWarmup.KickStep.LATE -> {
                // A process the knock started, with the service still refused in it: noted too, so the next start waits less.
                if (warmKickRetries > 0) w.noteRefused(this, second)
                w.stop(this, second)
                return true
            }
        }
    }

    /** This start's setup as the warm-up's key has it, read once: what it waits for has to be for this one (PipelineWarmup.sameSetup). */
    private var warmKey = ""
    /** One for this start but for a setup that has changed since it began, asked to stop: once it is gone this start's own is built. */
    private var warmStale: com.joeysretro.joey64.video.PipelineWarmup.Running? = null
    private var warmStaleAt = 0L
    private var warmReplaced = false
    /** The old one's stop, which ends whatever runs in that service: nothing is started there before it is through. */
    private var warmStopping: com.joeysretro.joey64.video.PipelineWarmup.Stopping? = null

    /** [old] is stopping, its setup isn't this start's any more: another one is started in its place ([warmStaleGate], [warmSecondGate]), once a start. */
    private fun warmReplace(old: com.joeysretro.joey64.video.PipelineWarmup.Running, stopping: com.joeysretro.joey64.video.PipelineWarmup.Stopping, ruleDriver: String?) {
        if (warmReplaced || devString("env")?.split(',')?.any { it.trim() == "N64_WARM_KICK=0" } == true) return
        warmReplaced = true; warmStopping = stopping
        if (ruleDriver != null) { warmSecondFor = ruleDriver; warmSecondMain = old; warmSecondKickAt = 0L }
        else { warmStale = old; warmStaleAt = android.os.SystemClock.elapsedRealtime() }
    }

    /** What this start needs of the warm-up (PipelineRecords.target); null: not known yet, or nothing to choose from. */
    private var warmTarget: String? = null
    /** The kick waits for [warmTarget], which the unpacked ROM says ([warmKickGate]). */
    private var warmTargetLate = false
    /** [warmNarrow] has decided, and its read of whether this start's own part is there. */
    private var warmNarrowed = false
    private var warmOwnThere: Boolean? = null
    /** This start's own part was built before: it waits for no run of the library's. */
    private var warmOwnDone = false

    private fun warmDone() = com.joeysretro.joey64.video.PipelineWarmup.done(this) ||
        warmTarget?.let { com.joeysretro.joey64.video.PipelineWarmup.gameDone(this, it) } == true

    /** [warmWait] is the library's run with other games' lists in it: load at once, have this start's own built in its place, or wait on. */
    private fun warmNarrow() {
        val r = warmWait ?: return; val target = warmTarget ?: return
        if (warmNarrowed || warmReplaced || warmAskAt != 0L || devString("env")?.split(',')?.any { it.trim() == "N64_WARM_KICK=0" } == true) return
        val w = com.joeysretro.joey64.video.PipelineWarmup
        val there = warmOwnThere ?: w.gameDone(this, target).also { warmOwnThere = it }
        val what = w.narrow(r, target, there, System.currentTimeMillis())
        if (what == com.joeysretro.joey64.video.PipelineWarmup.Narrow.LOOK_AGAIN) return
        warmNarrowed = true
        if (what == com.joeysretro.joey64.video.PipelineWarmup.Narrow.WAIT) return
        JLog.i(TAG, "launch handoff: the library's warm-up has ${r.lists} games' lists (${r.built} of ${r.queued} built); ${if (what == com.joeysretro.joey64.video.PipelineWarmup.Narrow.LOAD) "this game's own are there, loading" else "only this game's are built first"}")
        val stopping = w.stopAtCheckpoint(this, r)
        warmWait = null; warmWaitFrom = 0L
        if (what == com.joeysretro.joey64.video.PipelineWarmup.Narrow.LOAD) { warmOwnDone = true; warmCardDown() } else warmReplace(r, stopping, null)
    }

    /** A start that didn't say its game's header: its lists are looked up once the ROM is there. */
    private fun warmTargetNow(p: Prepared) {
        if (warmTarget != null) return
        val rom = if (RomFiles.isDiskName(p.rom)) p.ddCart ?: "" else p.rom
        val h = romHeader(rom, "its shader list")?.let { com.joeysretro.joey64.cheats.CheatLogic.keyOf(it) }
        warmTarget = com.joeysretro.joey64.video.PipelineRecords.target(this, com.joeysretro.joey64.video.PipelineRecords.gameKey(h))
    }

    /** Waits for [warmStale]'s process to go (a warm-up asked for before that would be taken as the same one), then starts this start's own. */
    private fun warmStaleGate(p: Prepared): Boolean {
        val old = warmStale ?: return false
        val w = com.joeysretro.joey64.video.PipelineWarmup
        val now = android.os.SystemClock.elapsedRealtime(); val waited = now - warmStaleAt
        if (warmStopping?.over(OwnProcess.alive(old.pid)) != true) {
            if (waited < WARM2_MAIN_MS) {
                val o = overlay ?: GameOverlay(this, pauseActions).also { overlay = it }
                if (!menuOpen && (o.screen == null || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading))
                    o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing(
                        launcherString(EXTRA_TITLE) ?: earlySaveName() ?: "", 0, old.queued, null, hotkeys.button, importWait = !warmAfterUpdate)
                launchLater(p) { fpsHandler.postDelayed(it, WARM_POLL_MS) }
                return true
            }
            JLog.w(TAG, "launch handoff: the warm-up for the setup before is still there after $waited ms; loading")
            warmStale = null; warmCardDown()
            return false
        }
        warmStale = null
        if (warmDone()) { warmCardDown(); JLog.i(TAG, "launch handoff: the warm-up for the setup before ended after $waited ms, this one's is done; loading"); return false }
        JLog.i(TAG, "launch handoff: the warm-up for the setup before ended after $waited ms; started this one's")
        w.kick(applicationContext, target = warmTarget)
        warmKickAt = now
        warmKicked(second = false)
        return false
    }

    /** The warm-up this start kicked (onCreate), until its progress line shows ([WARM2_START_MS] at most): then waited for. */
    private fun warmKickGate(p: Prepared): Boolean {
        if (warmWait != null || warmStale != null || warmKickAt != 0L) warmTargetNow(p)
        if (warmWait != null) warmNarrow()
        if (warmStaleGate(p)) return true
        if (warmKickAt == 0L || warmWait != null) return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (warmTargetLate) {
            warmTargetLate = false
            if (warmDone()) { warmKickAt = 0L; return false }
            com.joeysretro.joey64.video.PipelineWarmup.kick(applicationContext, target = warmTarget)
            warmKickAt = now
        }
        com.joeysretro.joey64.video.PipelineWarmup.running(this)?.takeIf { it.own == null }?.let { r ->
            if (!com.joeysretro.joey64.video.PipelineWarmup.sameSetup(r.key, warmKey)) {
                if (warmReplaced) return@let // once a start: this one gets its time to go below, then the game loads
                // One the library asked for just before the setup changed, seen only now.
                JLog.i(TAG, "launch handoff: the warm-up that came is for the setup before (${r.key}, now $warmKey)")
                val stopping = com.joeysretro.joey64.video.PipelineWarmup.stopAtCheckpoint(this, r)
                warmKickAt = 0L; warmReplace(r, stopping, null)
                return warmKickGate(p)
            }
            JLog.i(TAG, "launch handoff: the kicked warm-up is running after ${now - warmKickAt} ms (${r.driver} ${r.scale}x, ${r.built} of ${r.queued}); waiting for it")
            warmKickAt = 0L; warmWait = r
            warmNarrow()
            return warmStaleGate(p)
        }
        if (warmDone() || kickFailed(now - warmKickAt, second = false)) {
            JLog.w(TAG, "launch handoff: the kicked warm-up ${if (warmDone()) "ended before it was seen" else "didn't start"} in ${now - warmKickAt} ms; loading")
            warmKickAt = 0L
            return false
        }
        launchLater(p) { fpsHandler.postDelayed(it, WARM_POLL_MS) }
        return true
    }

    private fun warmGate(p: Prepared): Boolean {
        if (warmKickGate(p)) return true
        if (warmWait == null && warmSecondGate(p)) return true
        val last = warmWait ?: return false
        val now = android.os.SystemClock.elapsedRealtime()
        if (warmWaitFrom == 0L) { warmWaitFrom = now; warmLastBuildAt = now; warmLastBuilt = -1 }
        val waited = now - warmWaitFrom
        // Another setup's in its place is not the one this start waits for: [warmOwnGate] decides about that one.
        val r = com.joeysretro.joey64.video.PipelineWarmup.running(this, second = last.second)?.takeIf { it.own == last.own && (it.own != null || com.joeysretro.joey64.video.PipelineWarmup.sameSetup(it.key, warmKey, it.second)) }
        if (r == null) {
            JLog.i(TAG, "launch handoff: the warm-up ended after $waited ms of waiting${if (warmAskAt != 0L) " (asked to stop at ${warmAskAt - warmWaitFrom} ms)" else ""}${if (warmKillAt != 0L) " (killed)" else ""}, ${last.built} of ${last.queued} last seen; loading")
            warmWait = null
            warmCardDown()
            return false
        }
        warmWait = r
        if (warmAskAt == 0L && warmRuleLate(r, waited)) {
            warmWait = null
            if (warmSecondFor != null) return warmSecondGate(p)
            warmCardDown(); return false
        }
        if (r.built != warmLastBuilt) { warmLastBuilt = r.built; warmLastBuildAt = now }
        if (warmAskAt == 0L) {
            // CX-1219-047: a healthy warm-up for this setup is waited out on the card, so the game starts with every
            // program it applies (Quit stays available). Recovery stays bounded: no new build for
            // WARM_STALL_MS, or WARM_MAX_MS in all, asks it to stop.
            // Debug builds only (tests of Quit and a killed warm-up on a long wait): --es warmbudget <ms> waits that long
            // at most, without the stall rule.
            val testBudget = devString("warmbudget")?.toLongOrNull()
            if (testBudget != null) {
                if (waited >= testBudget) warmAsk("still running after $waited ms at ${r.built} of ${r.queued}")
            } else when {
                now - warmLastBuildAt >= WARM_STALL_MS -> warmAsk("no new build for ${now - warmLastBuildAt} ms at ${r.built} of ${r.queued}")
                waited >= WARM_MAX_MS -> warmAsk("still running after $waited ms at ${r.built} of ${r.queued}")
            }
        } else if (warmKillAt == 0L && now - warmAskAt > WARM_STOP_GRACE_MS) {
            warmKillAt = now
            JLog.w(TAG, "launch handoff: the warm-up didn't stop ${now - warmAskAt} ms after the ask; ending its process")
            com.joeysretro.joey64.video.PipelineWarmup.stop(this, last.second)
        } else if (warmKillAt != 0L && now - warmKillAt > WARM_KILL_GRACE_MS) {
            JLog.w(TAG, "launch handoff: the warm-up process is still there ${now - warmKillAt} ms after the stop; loading")
            warmWait = null
            warmCardDown()
            return false
        }
        val o = overlay ?: newOverlay().also { overlay = it }
        if (r.queued > 0 && !menuOpen && (o.screen == null || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing || o.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Loading))
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing(
                startTitle() ?: earlySaveName() ?: "", r.built.coerceAtMost(r.queued), r.queued, null, hotkeys.button,
                importWait = !warmAfterUpdate)
        launchLater(p) { fpsHandler.postDelayed(it, WARM_POLL_MS) }
        return true
    }

    /** On a stall or timeout, the warm-up finishes what it has in flight, saves what it built and ends; then the game loads. */
    private fun warmAsk(why: String) {
        val r = warmWait ?: return
        if (warmAskAt != 0L) return
        warmAskAt = android.os.SystemClock.elapsedRealtime()
        JLog.i(TAG, "launch handoff: asking the warm-up to stop early ($why, ${r.built} of ${r.queued} built)")
        com.joeysretro.joey64.video.PipelineWarmup.askStop(this, r.second)
    }

    private var lsWaiting: Prepared? = null
    private var lsAsked = false
    private var lsReady = false
    /** The GPU driver can run Lossless Scaling's shaders ([Interpolation.lsRuns]). */
    private var lsRunsHere = false
    /** The player's kept file is loaded for this start (prepareGame). */
    @Volatile private var lsLoaded = false
    /** The dev switches pick interpolation themselves; Settings' rows are left out. */
    private val devInterp get() = devString("env")?.let { "N64_FRAMEGEN=" in it || "N64_INTERP=" in it || "N64_LS_ACTIVE=" in it } == true
    /** Interpolation in this play; null when it isn't on. */
    private var interpRun: com.joeysretro.joey64.video.InterpRun? = null
    private var interpStart: Interpolation.Start? = null
    private val interpWatch = object : Runnable {
        override fun run() {
            val run = interpRun ?: return
            if (isFinishing || quitting) return
            val off = run.sample(NativeBridge.interpolationState(), session?.seconds ?: 0)
            session?.settings(run.report())
            if (off != null) pop("interp", InGamePopup.Kind.InterpOff, "", getString(R.string.ingame_interp_off), getString(off.line)) // once a play
            fpsHandler.postDelayed(this, INTERP_POLL_MS)
        }
    }

    /** Settings › Video › Interpolation for this start: the engine it gets here, and its switches for the host and core. */
    private fun startInterpolation(gameCode: String?) {
        interpRun = null; interpStart = null
        val v = videoAtStart
        if (v[com.joeysretro.joey64.video.VideoKey.Interp] == "off") return
        fun on(k: String) = android.system.Os.getenv(k).let { it != null && it != "" && it != "0" }
        val pal = gameCode?.getOrNull(3)?.let { com.joeysretro.joey64.launcher.library.RomRegion.of(it).pal } == true
        val notHere = com.joeysretro.joey64.video.InterpList.of(this, gameMd5)
        val start = Interpolation.start(on("N64_RUNAHEAD")) { ahead ->
            Interpolation.of(v, parallel, roomPlay, ahead, on("N64_FRAMESKIP"), extrasOn.fps, pal, lsRunsHere, lsLoaded, notHere)
        }
        interpStart = start
        fun env(st: Interpolation.State) = Interpolation.env(st.engine, st.target, extrasOn.fps, audioLow = audioAtStart?.latencyMode == 1)
            .filterKeys { devString("env")?.contains("$it=") != true }.onEach { settingsEnvKeys.add(it.key) }
        for ((k, value) in env(start.now)) android.system.Os.setenv(k, value, true)
        start.without?.let { st -> NativeBridge.setWithoutRunAhead(env(st).map { "${it.key}=${it.value}" }.toTypedArray()) }
    }

    /** The game is loaded, and with it whether run-ahead runs in it: interpolation is what the host was given for that. */
    private fun interpolationLoaded() {
        val st = interpStart?.loaded(android.system.Os.getenv("N64_RUNAHEAD") != null) ?: return
        val v = videoAtStart
        val pick = v[com.joeysretro.joey64.video.VideoKey.Interp]
        if (st.engine != FrameGeneration.Engine.OFF) interpRun = com.joeysretro.joey64.video.InterpRun(pick, st.target)
        JLog.i(TAG, if (interpRun != null) "interpolation: ${st.engine} to ${st.target}" else
            "interpolation: off for this game (${st.off ?: if (pick in st.notHere) "listed as not filled by $pick" else if (!lsRunsHere) "the GPU driver can't run it" else "no file"})")
    }
    private val lsRequest = 0x4c53

    private fun importLs(uri: android.net.Uri?, scratch: Boolean = false) {
        val p = lsWaiting ?: return
        Thread({
            val ok = try {
                if (scratch) {
                    val file = java.io.File(noBackupFilesDir, "ls-pilot.bin")
                    android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                        .use { NativeBridge.importPlayerModules(it.fd) }
                } else kotlinx.coroutines.runBlocking { PlayerFile.selected(contentResolver, uri) }
            } catch (_: Exception) { false } catch (_: UnsatisfiedLinkError) { false }
            runOnUiThread {
                if (destroyed || isFinishing || lsWaiting !== p) return@runOnUiThread
                lsWaiting = null
                lsReady = ok
                if (surfaceUp) launchGame(p) else prepared = p
            }
        }, "player-import").start()
    }

    /** This start goes on by itself when the wait it is in looks again ([launchLater]). */
    private val startTurn = StartTurn()

    /** [launchGame] again when [post] runs it, or once the surface is back; nothing else starts the game until then. */
    private fun launchLater(p: Prepared, post: (() -> Unit) -> Unit) =
        post(startTurn.later { if (!destroyed && !isFinishing) { if (surfaceUp) launchGame(p) else prepared = p } })

    private fun launchGame(p: Prepared) {
        prepared = null
        if (!startTurn.free(started)) { JLog.i(TAG, "a second start of the same game ignored"); return }
        // A ROM read, shader preparation or a picker can outlive onPause too.
        if (!resumed) {
            startTurn.whenResumed(false) {
                if (!isFinishing && !destroyed && !startRead.cancelled) {
                    if (surfaceUp) launchGame(p) else prepared = p
                }
            }
            return
        }
        if (!lsAsked && devBuild && !isFinishing &&
            devString("env")?.split(',')?.any { it.trim() == "N64_FRAMEGEN=ls" } == true) {
            lsAsked = true
            lsWaiting = p
            if (devString("lsPilot") == "private") importLs(null, true)
            else try { startActivityForResult(PlayerFile.picker(), lsRequest) }
            catch (_: Exception) { importLs(null) }
            return
        }
        // Back (or Leave the room) while the game was getting ready: nothing loads, and Auto's GPU trial isn't started
        // for a start that never ran (code audit 3, p1 L7).
        if (isFinishing) { JLog.i(TAG, "closed while the game was getting ready: not loaded"); reportGameState(loading = false); return }
        if (warmGate(p) || warmOwnGate(p)) { warmBoost(true); return }
        warmBoost(false)
        // The state's picture first, on screen before loadGame holds the main thread.
        held?.let { h -> if (!h.ready) { launchLater(p) { h.whenDrawn(it) }; return } }
        val rom = p.rom; val saveName = p.saveName; val ddCart = p.ddCart
        gameMd5 = p.md5
        beginEvidence(p.md5)
        // A start the library didn't make (a frontend such as ES-DE or Daijisho, a file manager): the library never saw
        // it start, so this play is recorded here when the game screen ends (2026-12-02: games a frontend started didn't
        // show in Recently played). Library starts carry EXTRA_MD5 and are recorded by the library (LibraryModel.started).
        if (launcherString(EXTRA_MD5).isNullOrEmpty() && devString("rom") == null && p.md5 != null)
            frontendPlay = FrontendPlay(p.md5, System.currentTimeMillis(), android.os.SystemClock.uptimeMillis())
        startRom = rom; startSave = saveName
        NativeBridge.setDdCart(ddCart ?: "")
        // RetroAchievements hashes a 64DD disk as the whole file (rc_hash_n64): the dump's MD5, before any DiskFixes bytes.
        NativeBridge.setDiskHash(if (RomFiles.isDiskName(rom)) p.md5 ?: "" else "")
        NativeBridge.setTransferPak(Array(4) { p.tpak?.get(it)?.first ?: "" }, Array(4) { p.tpak?.get(it)?.second ?: "" })
        val header = romHeader(if (RomFiles.isDiskName(rom)) ddCart ?: "" else rom, "emulation")
        remixRumble = PakDb.unlistedRemix(this, p.md5, header?.gameCode, header?.packName)
        applyControls(rom, saveName)
        cheatsAtStart = p.cheats
        extrasOn = p.extras // before applyCheats, which hands the core their codes
        // Automatic widescreen: the core reads N64_WIDE once, at the game's first frames. Set for this start only (unset again
        // at the next start in the process with the other settings keys); --es env's own N64_WIDE stays as it is.
        if (devString("env")?.contains("N64_WIDE=") != true) {
            for (k in com.joeysretro.joey64.video.AutoWide.ENVS) android.system.Os.unsetenv(k)
            for ((k, v) in (if (p.extras.autoWide) com.joeysretro.joey64.video.AutoWide.envFor(p.md5, videoAtStart[com.joeysretro.joey64.video.VideoKey.HudPosition]) else emptyMap())) {
                android.system.Os.setenv(k, v, true)
                settingsEnvKeys.add(k)
            }
        }
        applyCheats(if (RomFiles.isDiskName(rom)) ddCart ?: "" else rom, saveName, p.cheats)
        applyAudio(saveName)
        savesOpts = p.savesOpts
        // Settings › Emulation: Overclock, CPU core, Expansion Pak (never Off for a game that needs it). --es opts wins.
        val code = header?.gameCode
        // A beta dumped with a blank header code gets its release's (RomCodes): the host writes it into the copy the core
        // is given, so the core and host treat it as that game (its VRU, save type, game-list entry, renderer and RSP
        // lists). Unset for other games, since a process can start more than one. --es env N64_GAME_CODE wins.
        if (devString("env")?.contains("N64_GAME_CODE=") != true) {
            if (header?.codeFromTable == true && code != null) {
                android.system.Os.setenv("N64_GAME_CODE", code, true)
                JLog.i(TAG, "game code: the header has none, $code from the table")
            } else android.system.Os.unsetenv("N64_GAME_CODE")
        }
        gameCode = com.joeysretro.joey64.video.GameCrop.keyOf(code, gameMd5) // header code, or the MD5 key of a game with none
        // Trim the game's border: one border for the whole play, the measured one when we have it (GameTrim).
        val trim = com.joeysretro.joey64.video.GameTrim.of(this, code)
        NativeBridge.setTrimFixed(trim?.get(0) ?: 0, trim?.get(1) ?: 0, trim?.get(2) ?: 0, trim?.get(3) ?: 0, trim != null)
        askMicForVoice(if (RomFiles.isDiskName(rom)) ddCart ?: "" else rom)
        com.joeysretro.joey64.video.GameCrop.edges(gameCode, video)?.let { JLog.i(TAG, "crop edges: this game's default, each edge ${it.joinToString(" ")} tenths of a line"); applyVideoDisplay() }
            ?: com.joeysretro.joey64.video.GameCrop.lines(gameCode, video)?.let { JLog.i(TAG, "crop edges: this game's default, $it lines"); applyVideoDisplay() }
        if (com.joeysretro.joey64.video.GameCrop.zoomed(video)) JLog.i(TAG, "crop edges: zoom ${com.joeysretro.joey64.video.GameCrop.zoomOf(video)}%")
        // Hardcore plays run at Normal speed whatever Overclock says (mockup hardcore-overclock A and A,
        // 2026-11-17): its own pop-up, after the cheats one.
        val hc = com.joeysretro.joey64.achievements.RaHardcore.on()
        val ocDrops = com.joeysretro.joey64.emulation.EmuApply.hardcoreDrops(emuAtStart)
        // A VI refresh set for this play is start-only in the core too (read only at start, kept by a reset), and Hardcore
        // plays use Auto: Hardcore turned on mid-game restarts fresh for it as for 2x / 4x (settings audit 2026-12-10, H1).
        val viSet = emuAtStart[com.joeysretro.joey64.emulation.EmuKey.ViRefresh].toIntOrNull() != null && !roomPlay
        // A game that hangs at boot with count per op 1 (CountPerOpOne) plays its 2x / 4x at Normal too, and gets no 60 fps speed-up.
        val ocHangs = com.joeysretro.joey64.emulation.CountPerOpOne.hangs(code)
        if (ocHangs && ocDrops && !hc) JLog.i(TAG, "Overclock ${emuAtStart[com.joeysretro.joey64.emulation.EmuKey.Overclock]} not used: this game hangs at boot with count per op 1, Normal speed for this play")
        overclockedPlay = ((ocDrops && !ocHangs) || viSet) && !hc
        overclockSetAside = ocDrops && (hc || ocHangs)
        if (overclockSetAside && hc) {
            JLog.i(TAG, "Hardcore: Overclock ${emuAtStart[com.joeysretro.joey64.emulation.EmuKey.Overclock]} not used, Normal speed for this play")
            hardcoreStartPops += InGamePopup("hcoverclock", InGamePopup.Kind.Hardcore, getString(R.string.ingame_hardcore_label), getString(R.string.ingame_hardcore_overclock_off),
                getString(R.string.ingame_hardcore_overclock_line))
        }
        // The Expansion Pak and states (settings audit 2026-12-10, E1; PakPlay): a start from a state of an 8 MB play keeps
        // 8 MB though the setting is Off; the marker follows each play's memory size. Not in a netplay room (player 1's size).
        val pakNeededNow = com.joeysretro.joey64.emulation.ExpansionPak.needed(code)
        pakNeeded = pakNeededNow
        val pakOff = emuAtStart[com.joeysretro.joey64.emulation.EmuKey.ExpansionPak] == "off" && !pakNeededNow
        val fromState = startLoad() != null
        val pakMark = com.joeysretro.joey64.emulation.PakPlay.marker(this, saveName)
        val keepEight = !oldPakRestart && !roomPlay && com.joeysretro.joey64.emulation.PakPlay.keepEight(pakOff, fromState, pakMark.exists())
        if (keepEight) JLog.i(TAG, "Expansion Pak: off for this game, but this start loads a state of an 8 MB play: 8 MB until a fresh start")
        if (!oldPakRestart && !roomPlay) try {
            when (com.joeysretro.joey64.emulation.PakPlay.markAfter(!pakOff || keepEight, fromState)) {
                true -> { pakMark.parentFile?.mkdirs(); if (!pakMark.exists()) pakMark.writeText("8") }
                false -> pakMark.delete()
                null -> {}
            }
        } catch (x: Exception) { JLog.e(TAG, "Expansion Pak marker: $x") }
        val eApply = com.joeysretro.joey64.emulation.EmuApply.of(emuAtStart, pakNeededNow || keepEight, hc, room = roomPlay, gameCode = code)
        val devOpts = devString("opts").orEmpty()
        for ((k, v) in eApply.coreOptions) if (!devOpts.contains("$k=")) NativeBridge.setOption(k, v)
        if (eApply.coreOptions.isNotEmpty()) JLog.i(TAG, "emulation ($code): ${eApply.coreOptions}")
        // A 60 fps code makes the game's CPU work harder: the CPU runs at counter factor 1 (the smoother timing's
        // CountPerOp=1), unless Overclock is set or --es opts sets it.
        if (p.extras.fps && !eApply.overclockSet && !ocHangs && !devOpts.contains("mupen64plus-CountPerOp=")) NativeBridge.setOption("mupen64plus-CountPerOp", "1")
        if (p.extras.shape != null) applyVideoDisplay()
        JLog.i(TAG, "widescreen / 60 fps: ${p.extras.log}")
        // RetroAchievements: signs in with the kept account first, so the game is identified as it loads.
        com.joeysretro.joey64.achievements.RaBridge.init(this)
        com.joeysretro.joey64.achievements.RaBridge.gameStarting()
        // The recompiler's block list, one file per game (2026-11-09): the blocks the game compiled
        // last time are compiled early on the compile thread as their code loads, so a scene's first compile doesn't
        // land in a frame (Flip, Mario Kart 64's race start: a 42-46 ms hitch without the list, none with it). The core
        // uses it only with the compile thread (Mali, Adreno 6xx, GpuRules.settings). --es env N64_DRC_LIST=<file> or =0 (off) wins.
        if (devString("env")?.contains("N64_DRC_LIST=") != true) {
            val list = File(File(filesDir, "blocklists").apply { mkdirs() }, "$saveName.txt")
            if (!list.exists()) shippedBlockList(rom, list)
            android.system.Os.setenv("N64_DRC_LIST", list.path, true)
        }
        // The N64 Mouse in port 1 for Mario Artist Paint Studio (2026-12-01); unset for other
        // games, since a process can start more than one. --es env N64_MOUSE=<port> wins.
        if (devString("env")?.contains("N64_MOUSE=") != true) {
            if (PakDb.mouse(gameMd5)) { android.system.Os.setenv("N64_MOUSE", "1", true); JLog.i(TAG, "P1: the N64 Mouse for this game (the stick moves it)") }
            else android.system.Os.unsetenv("N64_MOUSE")
        }
        // Your own RetroArch preset's compiled shaders (shader audit 2026-12-06, 4): librashader keeps them in
        // <XDG_CACHE_HOME>/librashader (platform-dirs), else <HOME>/.cache or the working folder, none of them writable
        // for an Android app, so it quietly cached nothing and compiled every pass again at every game start. --es env wins.
        if (devString("env")?.contains("XDG_CACHE_HOME=") != true)
            android.system.Os.setenv("XDG_CACHE_HOME", cacheDir.path, true)
        // Hey You, Pikachu!'s speech model (vrudl mockup 2026-12-01): the one for the game's language, when it's
        // downloaded (voice/SpeechModels.kt); vru.cpp reads it the first time the game listens. --es env N64_VRU_MODEL wins.
        if (devString("env")?.contains("N64_VRU_MODEL=") != true) {
            val speech = com.joeysretro.joey64.voice.SpeechModels.forCode(code)
            if (speech != null && com.joeysretro.joey64.voice.SpeechModels.ready(this, speech)) {
                android.system.Os.setenv("N64_VRU_MODEL", com.joeysretro.joey64.voice.SpeechModels.dir(this, speech).path, true)
                JLog.i(TAG, "voice: ${speech.name} speech model")
            } else {
                android.system.Os.unsetenv("N64_VRU_MODEL")
                if (speech != null) JLog.i(TAG, "voice: no ${speech.name} speech model, the game won't understand")
            }
        }
        micOffShown = false
        micOffPikachu = com.joeysretro.joey64.voice.SpeechModels.isPikachu(code)
        micOffWatch = speech(code) && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (speech(code) && !micOffWatch) watchMicSilenced()
        // The router's address for a hosted room's NAT-PMP (when no UPnP router answers): from the network's default
        // route, since Android's main route table that libnatpmp reads has none. --es env N64_NETPLAY_GW=<ip> wins.
        if (devString("env")?.contains("N64_NETPLAY_GW=") != true) com.joeysretro.joey64.netplay.RouterAddress.set(this)
        // Automatic rollback (2026-11-24): the core tells the room how many inputs ahead this device can guess
        // (netplay/RollbackCap.kt); the room picks rollback or its shared delay. --es env N64_NETPLAY_RB_CAP wins (0 =
        // never), N64_NETPLAY_ROLLBACK=<n> still forces it on this device without asking the room (dev).
        if (roomPlay && devString("env")?.contains("N64_NETPLAY_RB_CAP=") != true) {
            val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
            val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem shr 20
            val mhz = com.joeysretro.joey64.netplay.RollbackCap.maxCpuMhz()
            val cap = com.joeysretro.joey64.netplay.RollbackCap.of(mem, mhz, gpuFamilyKey,
                ownFiles = ddCart != null || RomFiles.isDiskName(rom) || p.tpak?.any { it.first.isNotEmpty() } == true)
            android.system.Os.setenv("N64_NETPLAY_RB_CAP", cap.toString(), true)
            JLog.i(TAG, "netplay: this device can guess $cap inputs ahead for rollback ($mem MB, ${mhz} MHz, ${gpuFamilyKey ?: "GPU unknown"})")
        }
        // State-request ring (2026-11-12; host state_ring.h): for a game on the wanted list the launcher sets
        // EXTRA_STATE_RING, and the host keeps a few recent states and meta.json in files/states/ring/<md5>/ for the
        // launcher to read after quit. The env lives on in the process, so it is cleared for every other start.
        // --es env N64_STATE_RING=<dir> wins (dev).
        if (devString("env")?.contains("N64_STATE_RING=") != true) {
            val md5 = gameMd5 ?: knownMd5()
            if (launcherBool(EXTRA_STATE_RING) && md5 != null && !roomPlay) android.system.Os.setenv("N64_STATE_RING", stateRingDir(this, md5).path, true)
            else android.system.Os.unsetenv("N64_STATE_RING")
        }
        // A texture pack converting in the background waits while a game is played (mockup texpacks4).
        com.joeysretro.joey64.video.TexConvert.playing(this, startTitle() ?: saveName.ifEmpty { getString(R.string.texpack_playing_a_game) })
        // Texture packs (mockup 2026-11-15; video/TexturePacks.kt): parallel-RDP reads the game's pack from the folder
        // set here. The env lives on in the process, so it's cleared for every other start; --es env N64_RDP_TEXPACK wins.
        if (devString("env")?.contains("N64_RDP_TEXPACK=") != true) {
            android.system.Os.unsetenv("N64_RDP_TEXPACK")
            if (devString("env")?.contains("N64_RDP_TEXPACK_WARM=") != true) android.system.Os.unsetenv("N64_RDP_TEXPACK_WARM")
            if (parallel) setUpTexPack(p.texLook)
        }
        NativeBridge.setWithoutRunAhead(emptyArray())
        if (!devInterp) startInterpolation(code)
        else if (devBuild) {
            val engine = FrameGeneration.route(true, devString("env"), p.md5, parallel, roomPlay,
                extrasOn.fps, lsReady = lsReady,
                targetHz = if (android.system.Os.getenv("N64_INTERP_TARGET") == "120") 120 else 60)
            android.system.Os.setenv("N64_LS_ACTIVE", if (engine == FrameGeneration.Engine.LS) "1" else "0", true)
            android.system.Os.setenv("N64_INTERP", if (engine == FrameGeneration.Engine.P2) "1" else "0", true)
            JLog.i(TAG, "framegen requested route resolved to $engine")
        }
        trial?.begin()
        if (speedTry != null) speed?.begin()
        NativeBridge.workTotals(workBase)
        session?.action("startup")
        val exact = rg353pEligible.getAndSet(false) && playUpscale == "1x"
        val held = HeldRom.of(rom)
        if (if (held != null) held.kept { NativeBridge.loadGame(rom, saveName, exact) } else NativeBridge.loadGame(rom, saveName, exact)) {
            // The core has its own copy; the page on another screen reads the ROM in the first seconds.
            held?.let { fpsHandler.postDelayed(it::drop, HELD_ROM_MS) }
            pageLoadingState = fromState && saveName.isNotEmpty()
            drawnAtStart = NativeBridge.framesDrawn()
            if (p.portraitCopy && canUsePortrait(starting = true)) {
                portraitReserved = true
                NativeBridge.setPortraitTop(0)
                updateSafeArea()
            }
            NativeBridge.start(); started = true; owner = this; gameLoaded = true
            touchAtStart = null
            OldDrivers.tidyLater(this)   // players who start games from a frontend may never open the library
            fpsHandler.post(pictureWatch)
            RestartActivity.gameStarted(this)
            startPage()
            for (line in RumbleTo.sayAll(this)) JLog.i(TAG, "motors: $line")
            if (notStartedYet === this) notStartedYet = null
            // No Vulkan GPU: the reports name the chip by the GL context's renderer (Android 10-11 has no SoC name).
            val gl = if (!parallel && gpuName.isEmpty()) NativeBridge.glInfo().split('|', limit = 2) else emptyList()
            getSharedPreferences("device", MODE_PRIVATE).edit().putString("report_gl", gl.getOrNull(0).orEmpty())
                .putString("report_glver", gl.getOrNull(1).orEmpty()).apply()
            if (trial != null) fpsHandler.postDelayed(trialWatch, TRIAL_POLL_MS)
            prepStartedAt = android.os.SystemClock.elapsedRealtime(); fpsHandler.postDelayed(prepareWatch, PREP_POLL_MS)
            swapAuto = swapPickFailed == null && trial != null && customDriverInUse && !roomPlay && trialInfo?.let { speedTry != null || (!it.good && it.level < trialChain.size) } == true
            swapStall = if (swapAuto) SwapStall(SWAP_AUTO_MS, SWAP_AUTO_RISES) else SwapStall(SWAP_PICK_MS, SWAP_PICK_RISES)
            if (swapPickFailed != null || swapAuto) fpsHandler.postDelayed(swapWatch, SWAP_POLL_MS)
            if (micOffWatch) fpsHandler.postDelayed(micOffCheck, MIC_POLL_MS)
            interpolationLoaded()
            if (interpRun != null) fpsHandler.postDelayed(interpWatch, INTERP_POLL_MS)
            if (speed != null && android.system.Os.getenv("N64_NETPLAY") == null && android.system.Os.getenv("N64_NETPLAY_SERVE") == null) {
                speedFlushAt = android.os.SystemClock.elapsedRealtime(); fpsHandler.postDelayed(speedSample, SPEED_POLL_MS)
            } else { if (speedTry != null) speed?.cancel(); speed = null } // netplay: not measured, and the try's start doesn't count
            startLivePack(if (RomFiles.isDiskName(rom)) ddCart ?: "" else rom, saveName)
            startStates(saveName, rom)
            if (portraitEnabled) syncPortrait()
            startSession(rom, saveName)
            // Android's compositor deadline: logged every game, used by the dev switch N64_PACE_DEADLINE=1 (video/PaceDeadline).
            paceDeadline.start()
            voteFrameRate() // the game's own rate now that the core has said it
            startFreezeCheck(disk = RomFiles.isDiskName(rom))
            fpsHandler.postDelayed(shutdownWatch, SHUTDOWN_POLL_MS)
            fpsHandler.postDelayed(saveRamWatch, SAVE_RAM_POLL_MS)
            if (NativeBridge.saveHeld()) pop("save", InGamePopup.Kind.Problem, getString(R.string.saves_page_in_game_save),
                getString(R.string.ingame_didnt_load, getString(R.string.saves_page_in_game_save)), getString(R.string.ingame_log_details))
            if (android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null)
                fpsHandler.postDelayed(netWatch, NET_POLL_MS)
            getSystemService(android.hardware.input.InputManager::class.java)?.registerInputDeviceListener(padListener, fpsHandler)
            sound.watch()
            fpsHandler.post { connectAtStart() }
            reportGameState(loading = false)
        } else {
            cancelTrial()
            reportGameState(loading = false)
            notStarted(cart = false, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Refused)
        }
    }

    /** The game couldn't start (no ROM, a cartridge that didn't unpack, the core refused it): back to what started it, not a black screen. */
    private fun notStarted(cart: Boolean, why: com.joeysretro.joey64.launcher.GameStartFailed.Why) {
        session?.note("reason", "refused")
        JLog.e(TAG, "the game didn't start (${why.name}), closing the game screen")
        held?.hide(); loadingDown(afterFrames = false)
        if (cart) intent?.let { com.joeysretro.joey64.launcher.GameStartFailed.diskNeedsCart(it) }
        // Started from the library (it passes the MD5): it says "<game> won't start" (problem screens 2026-11-08).
        else intent?.takeIf { launcherString(EXTRA_MD5) != null }?.let { com.joeysretro.joey64.launcher.GameStartFailed.romFailed(it, why) }
        if (!cart) keepStartFail(why)
        finish()
    }

    /** A game that didn't start, for reports (StartFailRecords, 2026-11-30): its ID, why, and the file's format. */
    private fun keepStartFail(why: com.joeysretro.joey64.launcher.GameStartFailed.Why) {
        val file = launcherString(EXTRA_SOURCE_NAME) ?: source?.name
        com.joeysretro.joey64.reports.StartFailRecords.keep(this, knownMd5() ?: gameMd5, why.name.lowercase(), file)
    }

    /**
     * The core shut down (a 64DD disk whose region has no IPL BIOS: code audit 2, finding 2): no frames come, so the game
     * screen closes instead of staying black, and the library asks for the BIOS again ([GameStartFailed]).
     */
    private var drawnAtStart = 0

    private fun gpuGone() {
        keepRecovery = true
        // Its own ending, with its log (crash capture audit 2026-12-09, gap 6; it was a plain quit).
        sessionEnd = "gpu"
        session?.let { s -> s.gpuLost(); stateHandler.post { s.writeOpen() } }
        pop("gpu", InGamePopup.Kind.Problem, getString(R.string.ingame_gpu_lost_label), getString(R.string.ingame_gpu_lost), getString(R.string.ingame_gpu_lost_line))
        fpsHandler.postDelayed({ if (!destroyed && !isFinishing) finish() }, GPU_LOST_CLOSE_MS)
    }

    private val presentHang = com.joeysretro.joey64.video.PresentHang()
    private val screenCalls = LongArray(2)
    /** The game's thread was left in the driver ([screenHangs]): this process runs no other game and writes no more saves. */
    @Volatile private var leftInDriver = false
    /** Its save RAM's write on a thread of its own ([screenHangs]). */
    @Volatile private var stuckSave: Thread? = null
    /** This game screen, to [lateClose]. */
    private val lateKey = Any()

    /**
     * The GPU driver never came back from showing a picture ([com.joeysretro.joey64.video.PresentHang]): the GPU stopped
     * answering in the one place nothing else watches. Its thread can't write the save RAM as it does for a lost GPU, so
     * that goes out here on a thread of its own: a storage that hangs too doesn't keep the game open. No state can be
     * taken; the recovery state stays. Also while quitting: the quit's own save can wait for the same call. Dev N64_PRESENT_WATCH=0: off.
     */
    private fun screenHangs(): Boolean {
        NativeBridge.screenCalls(screenCalls)
        val thread = presentHang.tick(android.os.SystemClock.uptimeMillis(), screenCalls, resumed && surfaceUp)
        if (thread < 0 || android.system.Os.getenv("N64_PRESENT_WATCH") == "0") return false
        JLog.e(TAG, "the GPU driver didn't come back from showing a picture: closing the game screen")
        leftInDriver = true
        quitting = true
        NativeBridge.screenLost(thread)
        stuckSave = Thread({ NativeBridge.stuckFlush() }, "joey64-stuck-save").also { it.start() }
        gpuGone()
        return true
    }

    private val shutdownWatch = object : Runnable {
        override fun run() {
            if (destroyed || isFinishing) return
            val why = NativeBridge.coreShutDown()
            if (why == 0 && screenHangs()) return
            if (why == 0) { fpsHandler.postDelayed(this, SHUTDOWN_POLL_MS); return }
            if (why == 7) {
                // The GPU stopped answering mid-game (code audit 3, M12: the game thread waited for it for good, and the
                // app then hung on quit). The save RAM is written; a pop-up says why, then the screen closes. The recovery
                // state stays, so the library offers to carry on from it.
                JLog.e(TAG, "the GPU stopped answering: closing the game screen")
                gpuGone()
                return
            }
            val noIpl = why == 2 || why == 9
            val why2 = when (why) { 2 -> " (no 64DD IPL BIOS for the disk's region)"; 9 -> " (no 64DD IPL BIOS for a development disk: IPL_DEV.n64 or IPL.n64)"; 3 -> " (netplay: lost the connection to the room)"
                4 -> " (netplay: can't reach the room)"; 5 -> " (netplay: the room turned this player down)"
                6 -> " (netplay: this ROM isn't the host's)"; 8 -> " (netplay: the host closed the room)"; else -> "" }
            JLog.e(TAG, "the core shut down: the game stopped$why2, closing the game screen")
            // Not the GPU's doing: the start doesn't count against Auto's trial (a no-op once a frame was drawn).
            cancelTrial()
            // Only a missing IPL is asked for; a damaged disk or disk save just goes back.
            if (noIpl) intent?.let { com.joeysretro.joey64.launcher.GameStartFailed.diskNeedsBios(it, development = why == 9) }
            // Netplay: the room was lost, couldn't be reached, turned this player down, or has another copy (netplay screens).
            // A quit the player asked for stops the room's wait (joey64_netplay_abort), and the core then says the
            // connection was lost or the room can't be reached: no problem screen for that.
            else if (why in 3..6 || why == 8) { com.joeysretro.joey64.reports.NetStats.endOf(why)?.let { if (!quitting) netStats.end = it }; if (!quitting) intent?.takeIf { launcherString(EXTRA_MD5) != null }?.let { com.joeysretro.joey64.launcher.GameStartFailed.netEnded(it, why) } }
            else {
                intent?.takeIf { launcherString(EXTRA_MD5) != null }?.let { com.joeysretro.joey64.launcher.GameStartFailed.romFailed(it,
                    com.joeysretro.joey64.launcher.GameStartFailed.stopped(drawnAtStart, NativeBridge.framesDrawn())) }
                // Keep the existing reporting reason unchanged. Only the on-device message differs.
                keepStartFail(com.joeysretro.joey64.launcher.GameStartFailed.Why.Stopped)
            }
            finish()
        }
    }

    // ---- save states (plan, Phase 3) ---------------------------------------------------------------
    // Saving and loading block for a while (the core's data is ~10-20 MB, packed like RetroArch's), so
    // they run on their own thread, one at a time, in order.
    private var states: GameStates? = null
    private val stateThread by lazy { android.os.HandlerThread("joey64-states").apply { start() } }
    private val stateHandler by lazy { Handler(stateThread.looper) }
    @Volatile private var quitting = false
    /** Restart now's state is the recovery state the next start loads: closing mustn't remove it. */
    @Volatile private var keepRecovery = false
    /**
     * Continue's state didn't load, so the game started from power-on: quitting then leaves the auto
     * slot as it was, or the place Continue would have gone back to is lost. The same again once a load by hand is undone.
     */
    private val startLoadFailed get() = states?.withoutItsState == true

    /** Settings › Saves, read when the game starts (Saves mockup 2026-11-07). */
    private var savesOpts = com.joeysretro.joey64.saves.SavesOptions()
    private val recoveryEveryMs get() = savesOpts.recoveryMinutes * 60_000L

    private var saveWaits: ((String, Int, Long) -> Unit)? = null
    private var saveMoved: ((String, Int) -> Unit)? = null

    @Volatile private var pageLoadingState = false

    /** On [stateThread]: the state this start asks for, waited for as long as the first frame takes ([StartLoad]). */
    private fun loadAtStart(load: () -> Boolean): Boolean = com.joeysretro.joey64.states.StartLoad.run(
        ran = { NativeBridge.framesRun() > 0 },
        stop = { quitting || isFinishing || destroyed || menuOpen || hotkeyPaused || NativeBridge.coreShutDown() != 0 },
        away = { !resumed }, unseen = { states?.loadUnseen == true },
        clock = android.os.SystemClock::elapsedRealtime, sleep = Thread::sleep) { stateAction("stateLoad", load) }.also { pageLoadingState = false; if (!it) { states?.startLoadFailed(); states?.let(::tellMissingDisk) } }

    /** The game is up: load the state the launcher asked for (Continue), and start the recovery state's timer. */
    private fun startStates(saveName: String, rom: String) {
        if (saveName.isEmpty()) { JLog.i(TAG, "states: off for a ROM without a name (the dev path)"); return }
        val st = GameStates(this, saveName)
        states = st
        if (RomFiles.isDiskName(rom)) st.drive = com.joeysretro.joey64.disks.DiskDrive(this, rom, saveName, startTitle() ?: saveName,
            launcherString(EXTRA_MD5), RestartActivity.romCache.driveDir(cacheDir)).also { drive = it }
        st.opened()
        // A save the data folder couldn't take: it's kept and tried again, and the player hears it once.
        saveWaits = { game, slot, need -> if (game == saveName) {
            val lost = com.joeysretro.joey64.launcher.storage.DataFolderLost.now(this) != null
            runOnUiThread { if (!destroyed && states === st) { if (lost) popKept(slot) else popSaved(slot, false, need = need) } }
        } }
        GameStates.onSaveWaits = saveWaits
        // An incremented save whose number was taken in the data folder: the pop-up again, with the slot it went to.
        saveMoved = { game, slot -> if (game == saveName) runOnUiThread { if (!destroyed && states === st) { showSaveSlot(); popSaved(slot, true, twoLines = true) } } }
        GameStates.onSaveMoved = saveMoved
        val givenTitle = launcherString(EXTRA_TITLE)
        overlay = (overlay ?: newOverlay()).also {
            it.title = startTitle() ?: saveName
            it.onScreen = onScreen
            for (p in earlyPops) it.show(p)
            earlyPops.clear()
        }
        trialCardAtStart()
        // Hardcore's pop-ups for this start (cheats left off, Continue starting fresh, Hardcore off after a restart).
        for (p in hardcoreStartPops) overlay?.show(p)
        hardcoreStartPops.clear()
        // "Play will always ... Change it in Settings › Saves." (E4 screens 5-6), once, as the game opens.
        (launcherString(EXTRA_PLAY_NOTE) ?: outsideNote)?.let { pop("playnote", InGamePopup.Kind.PlayNote, getString(R.string.ingame_playnote_label), it, getString(R.string.ingame_playnote_line)) }
        noSticksNote()
        // No touchscreen (a TV): no touch controls (Android TV mockup 2026-11-09, screen 7).
        if (com.joeysretro.joey64.launcher.layout.Tv.hasTouch(this)) touch = com.joeysretro.joey64.touch.TouchLayer(this, touchHost)
        applyTouch(fresh = true)
        // RetroAchievements no longer takes the kept sign-in (the password changed on the website): say so
        // once the game is up (sign-in mockup g). Signing in again is in Settings › RetroAchievements.
        uiScope.launch {
            com.joeysretro.joey64.achievements.RaBridge.expired.collect { gone ->
                if (gone) pop("ra", InGamePopup.Kind.Account, getString(R.string.ingame_ra_expired_label), getString(R.string.ingame_ra_expired), "")
            }
        }
        // Achievement pop-ups (toast.html / toast2.html), the challenge badges, Screenshot on unlock.
        raPopups = com.joeysretro.joey64.achievements.RaPopups(this,
            show = { p -> runOnUiThread { if (!destroyed) overlay?.show(p) } },
            hide = { key -> runOnUiThread { if (!destroyed) overlay?.hide(key) } },
            badges = { ids, files, timers -> runOnUiThread { if (!destroyed) overlay?.setChallengeBadges(ids, files, timers) } },
            screenshot = { stateHandler.post { if (st.screenshot() == null) JLog.w(TAG, "screenshot on unlock: not saved") } },
        ).also { com.joeysretro.joey64.achievements.RaBridge.listeners += it }
        // Offline unlocks: RAOfflineProxy picked and not running, so no achievements this game (in place of the summary).
        if (com.joeysretro.joey64.achievements.RaBridge.offThisGame) uiScope.launch {
            pop("ra", InGamePopup.Kind.AchievementsOff, "", getString(R.string.ingame_ra_off), getString(R.string.ingame_ra_off_line))
        }
        // The progress cache (decided 2026-11-04): the set and its progress, for the Achievements pages.
        raCache = com.joeysretro.joey64.achievements.RaCache(this).also { com.joeysretro.joey64.achievements.RaBridge.listeners += it }
        // The pause menu's title: the game's name in the library, else the ROM's (a frontend's game).
        stateHandler.post {
            var shown: String? = null
            val title = givenTitle ?: try {
                com.joeysretro.joey64.launcher.data.LibraryDb.get(this).gameWithFile(saveName, GameStates::saveNameOf)?.also { shown = it.shown }?.title
            } catch (e: Exception) { JLog.e(TAG, "pause menu: can't read the library: $e"); null }
            if (title != null && givenTitle == null) runOnUiThread { overlay?.title = shown ?: title }
            recent = recentEntry(saveName, title)
            recent?.let { RecentlyPlayed.record(this, it) }
        }
        val loads = startLoad()
        if (!roomPlay) stateHandler.post { st.recoveryPlayStarts(loads == STATE_RECOVERY, askedLoad() == STATE_RECOVERY) }
        when (val which = loads) {
            null -> {}
            STATE_AUTO -> stateHandler.post { loadAtStart { st.load(StateSlots.AUTO, atStart = true) } }
            STATE_RECOVERY -> stateHandler.post { loadAtStart { st.loadRecovery() } }
            // The Saves page's Play from here: "slot:<n>", StateSlots' number.
            else -> which.removePrefix(STATE_SLOT).toIntOrNull()?.takeIf { which.startsWith(STATE_SLOT) }
                ?.let { n -> stateHandler.post { loadAtStart { st.load(n, atStart = true) } } }
                ?: run {
                    pageLoadingState = false
                    JLog.e(TAG, "states: unknown state to load: $which")
                }
        }
        loadingDown(afterFrames = true)
        // The held picture goes once the loaded state's own frames are drawn (after the load on the same thread), or
        // at once if the load failed.
        held?.let { h -> stateHandler.post { val ok = !startLoadFailed; runOnUiThread { if (ok) h.hideAfterFrames() else h.hide() } } }
        // A picked data folder gets the save RAM the core wrote, every 30 s when it changed (and on exit).
        stateHandler.postDelayed(srmTick, SRM_PUSH_MS)
        if (!roomPlay && savesOpts.timedMinutes > 0) {
            val timer = com.joeysretro.joey64.states.TimedAuto(st, savesOpts)
            val tick = object : Runnable {
                fun allowed() = mine && !quitting && !startLoadFailed && !inNetRoom() &&
                    !com.joeysretro.joey64.achievements.RaHardcore.on()
                fun playing() = resumed && !menuOpen && !hotkeyPaused && !rewindHeld
                override fun run() {
                    if (!mine || quitting || states !== st) return
                    timer.tick(android.os.SystemClock.elapsedRealtime(), playing(), allowed(),
                        recoverySpacing.near(android.os.SystemClock.elapsedRealtime()) || freezeHoldsRecovery()) {
                        allowed() && playing() && NativeBridge.coreStuckMs() <= STUCK_MS && !freezeHoldsRecovery()
                    }
                    if (mine && !quitting) stateHandler.postDelayed(this, 1000L)
                }
            }
            playSaves.start(tick) { stateHandler.post(tick) }
        }
        // Settings › Saves › Recovery state Off: none is written; one from an earlier play stays on the Saves page.
        if (!roomPlay && recoveryEveryMs > 0) playSaves.start(recoveryTick) { scheduleRecovery() }
        // Dev (--es env N64_POPUP_TEST=1): a pop-up kept on screen the whole time, renewed every 4 s,
        // to measure what one costs (plan, Phase 3: the measure).
        if (android.system.Os.getenv("N64_POPUP_TEST") == "1") fpsHandler.post(popupTest)
    }

    private val popupTest = object : Runnable {
        override fun run() {
            if (destroyed) return
            pop("state", InGamePopup.Kind.Saved, getString(R.string.ingame_save_state_label), getString(R.string.ingame_state_saved, slotName(3)), overlay?.title ?: "")
            fpsHandler.postDelayed(this, 4_000)
        }
    }

    /** This game's line in recently played (JoeyOS reads it); null for a dev start. Only touched on [stateThread]. */
    private var recent: RecentlyPlayed.Entry? = null

    /** The game's name as the launcher shows it: the user's own for it, else the file's. */
    private fun startTitle(): String? = (launcherString(EXTRA_OWN_NAME) ?: nameHere())?.also { com.joeysretro.joey64.launcher.library.OwnNames.add(it) } ?: launcherString(EXTRA_TITLE)

    /**
     * The user's own name for a game another launcher started, by its file's name; the library's starts bring theirs along. Read on
     * a thread of its own, as the file's provider and the library can take their time: the main thread has it once it's there.
     */
    private val nameRead by lazy {
        val from = if (launcherString(EXTRA_TITLE) == null) intent?.data else null
        java.util.concurrent.FutureTask<String?> {
            try { from?.let { source?.name }?.let { com.joeysretro.joey64.launcher.data.LibraryDb.get(this).ownNameOf(it) } }
            catch (e: Exception) { JLog.w(TAG, "own name: $e"); null }
        }.also { if (from == null) it.run() else kotlin.concurrent.thread(name = "own-name") {
            it.run()
            if (it.get() != null) runOnUiThread { if (!destroyed && states != null) startTitle()?.let { t -> overlay?.title = t } }
        } }
    }
    private fun nameHere(): String? = if (nameRead.isDone || Looper.myLooper() != Looper.getMainLooper()) nameRead.get() else null

    private fun recentEntry(saveName: String, title: String?): RecentlyPlayed.Entry? {
        val i = intent ?: return null
        val uri = launcherString(EXTRA_SOURCE_URI) ?: i.data?.toString() ?: return null
        val file = launcherString(EXTRA_SOURCE_NAME) ?: source?.name ?: saveName
        val path = try { RecentlyPlayed.pathOf(Uri.parse(uri)) } catch (e: Exception) { "" }
        return RecentlyPlayed.Entry(title ?: saveName, file, uri, path, saveName, System.currentTimeMillis())
    }

    /** The game's saves into a picked data folder: its own ([save]) and those of the other 64DD disks that were in the drive. */
    private fun pushSaves(context: Context, save: String, disks: List<String> = drive?.saveNames.orEmpty()) {
        for (name in listOf(save) + disks) com.joeysretro.joey64.launcher.storage.SrmSync.push(context, name)
    }

    /** The game's saves before this play; what changed in it gets [lastPicture] ([com.joeysretro.joey64.saves.SavePictures]). */
    @Volatile private var savesAtStart: com.joeysretro.joey64.saves.SavePictures.Start? = null
    private val lastPicture = java.util.concurrent.atomic.AtomicReference<ByteArray?>()

    /** The game as it is now, for its save's picture. Not from a core that stands still in a frame. */
    private fun takeLastPicture(timeoutMs: Int) {
        if (!started || savesAtStart == null || leftInDriver || NativeBridge.coreStuckMs() > STUCK_MS) return
        com.joeysretro.joey64.saves.SavePictures.take(timeoutMs)?.let { lastPicture.set(it) }
    }

    /** After [pushSaves]: the picture taken as the player left goes with the saves this play changed. */
    private fun keepLastPicture(context: Context) {
        val jpeg = lastPicture.getAndSet(null) ?: return
        val space = com.joeysretro.joey64.launcher.storage.DataFolders.current(context).space
        for (f in savesAtStart?.changed().orEmpty()) if (com.joeysretro.joey64.saves.SavePictures.keep(space, f, jpeg)) JLog.i(TAG, "$f: its picture kept (${jpeg.size} bytes)")
    }

    // ---- The 64DD's drive (disk-swap mockup 2026-12-27) ----

    /** The running 64DD game's drive; null for every other game. */
    @Volatile private var drive: com.joeysretro.joey64.disks.DiskDrive? = null
    /** A disk is on its way in or out (the states' thread). */
    private var diskChanging = false

    /** [disk] into the drive (null: the disk comes out), while the game goes on; a line says how it went. */
    private fun changeDisk(disk: com.joeysretro.joey64.disks.DiskDrive.Disk?) {
        val d = drive ?: return
        stateHandler.post {
            if (diskChanging) { runOnUiThread { popDisk(disk, com.joeysretro.joey64.disks.DiskDrive.Result.Busy) }; return@post }
            diskChanging = true
            val refused = d.begin(disk)
            fun end(r: com.joeysretro.joey64.disks.DiskDrive.Result) {
                diskChanging = false
                if (r != com.joeysretro.joey64.disks.DiskDrive.Result.Dropped) runOnUiThread { popDisk(disk, r) }
            }
            // Not waited for here: a state can be saved or loaded meanwhile, and the game may be paused again.
            fun look() {
                if (destroyed || quitting) return
                d.finished()?.let { end(it) } ?: stateHandler.postDelayed({ look() }, DISK_LOOK_MS)
            }
            if (refused != null) end(refused) else look()
        }
    }

    private fun popDisk(disk: com.joeysretro.joey64.disks.DiskDrive.Disk?, r: com.joeysretro.joey64.disks.DiskDrive.Result) {
        val label = getString(R.string.pause_change_disk)
        val (name, line) = when (r) {
            com.joeysretro.joey64.disks.DiskDrive.Result.Done -> (if (disk == null) getString(R.string.disk_is_out) else getString(R.string.disk_is_in, disk.title)) to ""
            com.joeysretro.joey64.disks.DiskDrive.Result.NotOpened -> getString(R.string.disk_not_changed) to getString(R.string.disk_not_read, disk?.title.orEmpty())
            com.joeysretro.joey64.disks.DiskDrive.Result.NotSaved -> getString(R.string.disk_not_changed) to getString(R.string.disk_not_saved)
            else -> getString(R.string.disk_not_changed) to getString(R.string.disk_busy)
        }
        pop("disk", if (r == com.joeysretro.joey64.disks.DiskDrive.Result.Done) InGamePopup.Kind.Disk else InGamePopup.Kind.Problem, label, name, line)
    }

    /** A state that needs a disk the library doesn't have: the popup says which, and nothing was loaded. */
    private fun tellMissingDisk(st: GameStates): Boolean {
        val title = st.missingDisk ?: return false
        runOnUiThread {
            if (destroyed || quitting) return@runOnUiThread
            if (!menuOpen) openMenu(force = true)
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.DiskMissing(title)
        }
        return true
    }

    private var syncSentAt = 0L
    private val srmTick = object : Runnable {
        override fun run() {
            val st = states ?: return
            pushSaves(this@MainActivity, st.saveName)
            val t = android.os.SystemClock.elapsedRealtime()
            if (!roomPlay && t - syncSentAt >= com.joeysretro.joey64.sync.SyncCenter.SEND_MS) {
                if (syncSentAt > 0) com.joeysretro.joey64.sync.SyncCenter.duringPlay(this@MainActivity, st.saveName)
                syncSentAt = t
            }
            stateHandler.postDelayed(this, SRM_PUSH_MS)
        }
    }

    // ---- reports (reports mockup, version A, 2026-11-08) ----------------------------------
    // Send reports on: this play session (time at normal speed, frames run and drawn) goes to files/reports,
    // and the library sends it with the next report. Off: nothing is recorded. Dev starts (--es env/opts,
    // renderer or driver overrides) are tests, not play: not recorded either.
    @Volatile private var session: com.joeysretro.joey64.reports.SessionTracker? = null
    /** How this play ends for its report: "quit", or "next" when Joey64 restarts the process for another game or settings. */
    private var sessionEnd = "quit"
    /** The most cheat codes on at once this session (reports: a game that misbehaves with cheats on). */
    private var cheatsMost = 0
    private val sessionStats = DoubleArray(32)

    private val paceDeadline by lazy { com.joeysretro.joey64.video.PaceDeadline(this) }

    // The first snapshot precedes the risky loads. A handed-over game may only get its MD5 in prepareGame.
    private fun beginEvidence(md5: String?) {
        if (session != null || !com.joeysretro.joey64.reports.ReportPrefs.recording(this)) return
        if (listOf("env", "opts", "renderer", "driver").any { intent?.hasExtra(it) == true }) return
        val key = com.joeysretro.joey64.reports.ReportJson.md5(md5) ?: return
        val pid = android.os.Process.myPid()
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        val app = applicationContext
        val version = com.joeysretro.joey64.launcher.update.AppUpdates.installedVersion(this)
        val fields = org.json.JSONObject().put("md5", key).put("eventId", id).put("appVersion", version)
            .put("pid", pid).put("process", packageName).put("logName", LogFiles.session)
            .put("onceOnly", !com.joeysretro.joey64.reports.ReportPrefs.on(app))
        val tracker = com.joeysretro.joey64.reports.SessionTracker(
            File(com.joeysretro.joey64.reports.ReportFiles.open(app), "$pid-$id.json"),
            com.joeysretro.joey64.reports.ReportFiles.pending(app), fields
        ) { com.joeysretro.joey64.reports.ReportPrefs.recording(app) }
        session = tracker
        tracker.note("appVersion", version.takeIf { it.matches(Regex("[0-9][0-9.]{0,31}")) })
        tracker.note("appBuild", BuildConfig.GIT_COMMIT.takeIf { it.matches(Regex("[a-f0-9]{7,40}")) })
        tracker.note("core", try {
            assets.open("core-version.txt").bufferedReader().useLines { lines ->
                lines.firstOrNull { it.startsWith("commit: ") }?.split(" ")?.getOrNull(1)?.takeIf { it.matches(Regex("[a-f0-9]{7,64}")) }
            }
        } catch (_: java.io.IOException) { null })
        tracker.foreground()
        tracker.action("startup")
        selectedDriver?.let { driverEvidence(driverIdNow, it) }
    }

    private var selectedDriver: File? = null
    private fun driverEvidence(id: String, lib: File?) {
        selectedDriver = lib
        val tracker = session ?: return
        tracker.put("driverId", id)
        tracker.note("driverId", id)
        // Identify the file actually selected, including a stale copy after a failed asset replacement.
        tracker.note("driverHash", lib?.let { com.joeysretro.joey64.reports.CrashEvidence.driverHash(it) })
        tracker.writeOpen()
    }

    /**
     * Ends the play's session as "next" with the restart's [kind] and [why] before the process is restarted (onDestroy
     * skips endSession while trialRestarting). The session tick goes too, so no sample is queued after the end.
     */
    private fun plannedRestart(kind: String, why: String) {
        fpsHandler.removeCallbacks(sessionTick)
        sessionEnd = "next"
        session?.planned(kind, why)
        endSession()
    }

    private val evidenceFrames = FloatArray(60)
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        session?.pressure(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            com.joeysretro.joey64.launcher.boxart.CoverImages.releaseCachedCovers()
    }

    private inline fun <T> stateAction(name: String, block: () -> T): T {
        val tracker = session
        tracker?.action(name)
        val loading = name == "stateLoad"
        if (loading) pageLoadingState = true
        val result = try { block() } finally {
            if (loading) pageLoadingState = false
        }
        tracker?.action(if (resumed) "render" else "background")
        return result
    }

    /** The settings of this play that differ from the defaults, for a report. */
    private fun changedSettings(saveName: String, modes: Map<String, Any>): org.json.JSONObject {
        // Settings that differ from the defaults: Video's for this game (all of them count for speed), Audio's.
        val v = com.joeysretro.joey64.video.VideoStore(this).forGame(saveName.ifEmpty { null })
        val a = com.joeysretro.joey64.audio.AudioStore(this).forGame(saveName.ifEmpty { null })
        val settings = org.json.JSONObject()
        for (k in com.joeysretro.joey64.video.VideoKey.entries) if (v[k] != k.default) settings.put("video." + k.key, v[k])
        for (k in com.joeysretro.joey64.audio.AudioKey.entries) if (a[k] != k.default) settings.put("audio." + k.key, a[k])
        for (k in com.joeysretro.joey64.emulation.EmuKey.entries) if (emuAtStart[k] != k.default) settings.put("emulation." + k.key, emuAtStart[k])
        // The widescreen / 60 fps versions actually on (the rows above say what was asked for).
        if (extrasOn.autoWide) settings.put("on.widescreen", "automatic")
        extrasOn.fpsName?.let { settings.put("on.fps", it) }
        for ((k, v) in modes) settings.put("device.$k", v)
        interpRun?.report()?.forEach { (k, v) -> settings.put(k, v) }
        return settings
    }

    private fun playScale(): Number = if (parallel) com.joeysretro.joey64.video.ResStep.of(playUpscale)?.number ?: 1
            else statsRenderer.substringAfter("GLideN64 ").removeSuffix("x").trim().toIntOrNull() ?: 1

    /** The paused game's picture for Report a problem, while its card is up. */
    private var problemPicture: ByteArray? = null

    /** Report a problem's Send: kept, sent in the background, and a pop-up in the game says how it went. */
    private fun sendProblem(what: com.joeysretro.joey64.reports.ProblemReports.What, picture: ByteArray?) {
        val saveName = states?.saveName ?: return
        val md5 = gameMd5 ?: return
        val app = applicationContext
        val play = LogFiles.play
        val settings = changedSettings(saveName, com.joeysretro.joey64.reports.DeviceModes.read(this))
        val device = com.joeysretro.joey64.reports.ReportJson.Device(Build.MANUFACTURER, Build.MODEL, if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
            gpuName.replace("(TM) ", ""), if (driverIdNow == "user") "User driver" else statsDriver, Build.VERSION.SDK_INT, board = Build.BOARD, hardware = Build.HARDWARE)
        val renderer = if (parallel) "parallel" else "gliden64"
        val scale = playScale()
        val driverId = driverIdNow
        Thread({
            val outcome = try {
                val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(app)
                val known = db.titleAndHeader(md5)
                val title = known?.first ?: saveName
                val facts = com.joeysretro.joey64.reports.ProblemReports.facts(what, com.joeysretro.joey64.launcher.update.AppUpdates.installedVersion(app),
                    com.joeysretro.joey64.reports.ReportSender.core(app), device, md5, known?.second, title, renderer, scale, driverId, settings)
                facts?.let { com.joeysretro.joey64.reports.ProblemReports.queue(app, it, picture, play, listOf(title, saveName), db.namesToHide(md5)) }
                    ?.let { com.joeysretro.joey64.reports.ProblemReports.send(app, it) }
            } catch (e: Exception) { JLog.w(TAG, "problem: not sent ($e)"); null } ?: com.joeysretro.joey64.reports.ProblemReports.Outcome.Refused
            runOnUiThread {
                val (name, line) = when (outcome) {
                    com.joeysretro.joey64.reports.ProblemReports.Outcome.Sent -> R.string.problem_pop_sent to null
                    com.joeysretro.joey64.reports.ProblemReports.Outcome.Offline -> R.string.problem_pop_offline to R.string.problem_pop_offline_line
                    com.joeysretro.joey64.reports.ProblemReports.Outcome.Later -> R.string.problem_pop_later to R.string.problem_pop_later_line
                    com.joeysretro.joey64.reports.ProblemReports.Outcome.Refused -> R.string.problem_pop_refused to null
                }
                pop("problem", InGamePopup.Kind.Reported, getString(R.string.pause_report), getString(name), line?.let { getString(it) }.orEmpty())
            }
        }, "joey64-problem").start()
    }

    private fun startSession(rom: String, saveName: String) {
        // The device's own speed and fan modes (performance mode and the like), for the log and the report.
        val modes = com.joeysretro.joey64.reports.DeviceModes.read(this)
        JLog.i(TAG, "device modes: " + com.joeysretro.joey64.reports.DeviceModes.line(modes))
        if (!com.joeysretro.joey64.reports.ReportPrefs.recording(this)) return
        if (listOf("env", "opts", "renderer", "driver").any { intent?.hasExtra(it) == true }) { JLog.i(TAG, "reports: a dev start, not recorded"); return }
        val md5 = gameMd5 ?: return
        val settings = changedSettings(saveName, modes)
        val scale = playScale()
        val base = org.json.JSONObject().apply {
            put("md5", md5.lowercase())
            // The version this play ran on: the report says the sender's, so a play sent after an update counted as the
            // new version (the Conker black plays, 2026-12-05).
            put("appVersion", com.joeysretro.joey64.launcher.update.AppUpdates.installedVersion(this@MainActivity))
            put("renderer", if (parallel) "parallel" else "gliden64")
            put("scale", scale)
            put("settings", settings)
            put("gpu", gpuName.replace("(TM) ", ""))
            put("driver", if (driverIdNow == "user") "User driver" else statsDriver)
            put("driverId", driverIdNow)
            @Suppress("DEPRECATION") val shown = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
            shown?.refreshRate?.takeIf { it > 0 }?.let { put("refreshHz", Math.round(it)) }
            put("fromState", startLoad() != null)
            put("cheats", cheatsMost)
            gpuWhy?.let { w ->
                put("driverRule", w.driverRule)
                put("rendererRule", w.rendererRule)
                w.trialLevel?.let { put("trialLevel", it) }
                put("pickedBy", w.pickedBy)
            }
        }
        // The library's report with no session yet names the GPU and driver from here.
        getSharedPreferences("device", MODE_PRIVATE).edit().putString("report_gpu", gpuName.replace("(TM) ", "")).putString("report_driver", if (driverIdNow == "user") "User driver" else statsDriver).apply()
        beginEvidence(md5)
        session?.merge(base)
        session?.note("driverId", driverIdNow)
        session?.writeOpen()
        sessionMark()
        fpsHandler.postDelayed(sessionTick, SESSION_TICK_MS)
    }

    /** Playing at normal speed right now: not paused, no menu, no fast-forward. */
    private val sessionCounting get() = resumed && !menuOpen && !hotkeyPaused && !fastForward && !quitting

    /** Closes the stretch since the last mark, counted if play was counting through it. */
    private fun sessionMark() {
        val s = session ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        val ran = NativeBridge.framesRun()
        s.tick(sessionCounting, ran, NativeBridge.framesDrawn(), now)
        val n = NativeBridge.sessionStats(sessionStats)
        s.native(sessionStats, n)
        val normal = started && sessionCounting && !slowMotion && !rewindHeld && n > 0
        s.samplePlay(now, ran, if (n >= 16) sessionStats[14] else sessionStats[0],
            if (normal) NativeBridge.contentFps() else 0.0,
            if (normal && n >= 16) sessionStats[15] else 0.0,
            if (normal) NativeBridge.coreCompiling() else -1L)
        val fc = freezeCheck
        s.live(if (gameLoaded) NativeBridge.coreStuckMs() else 0L, fc?.frozen == true, fc?.stillMaxMs ?: 0L, fc?.frozenMaxMs ?: 0L)
    }

    // ---- freeze check (crash capture audit 2026-12-09, gap 1; reports/FreezeCheck.kt) ---------------------------------
    // Once a second the host's counts go to FreezeCheck, which logs FREEZE? (the same picture for 20 s at speed) and
    // FROZEN (sure: no controller read, the CPU in one loop, presses ignored). A frozen play quits with no Auto save state
    // (the last good one and the recovery state from before stay) and ends "frozen"; the session carries the numbers.
    private var freezeCheck: com.joeysretro.joey64.reports.FreezeCheck? = null
    private val freezeBuf = LongArray(48)
    private var freezeLastAt = 0L

    private fun startFreezeCheck(disk: Boolean) {
        if (android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null) return
        if (android.system.Os.getenv("N64_FREEZE_CHECK") == "0") { JLog.i(TAG, "freeze check: off (N64_FREEZE_CHECK=0)"); return }
        val fps = NativeBridge.contentFps().takeIf { it > 1.0 } ?: 60.0
        freezeCheck = com.joeysretro.joey64.reports.FreezeCheck(fps, certainAllowed = !disk)
        NativeBridge.freezeProbe(freezeBuf) // counts from here
        freezeLastAt = android.os.SystemClock.elapsedRealtime()
        fpsHandler.postDelayed(freezeTick, FREEZE_POLL_MS)
    }

    private val freezeTick = object : Runnable {
        override fun run() {
            val fc = freezeCheck ?: return
            if (destroyed) return
            val now = android.os.SystemClock.elapsedRealtime()
            val n = NativeBridge.freezeProbe(freezeBuf)
            val wasFrozen = fc.frozen
            fc.feed(com.joeysretro.joey64.reports.FreezeCheck.sample(freezeBuf, n), now - freezeLastAt, sessionCounting && !slowMotion && !rewindHeld)?.let { e ->
                if (e is com.joeysretro.joey64.reports.FreezeCheck.Event.Frozen) JLog.e(TAG, e.line) else JLog.w(TAG, e.line)
            }
            freezeLastAt = now
            // Frozen or back: written at once, so a swipe straight after still reads it (ReportSender's sweep).
            if (fc.frozen != wasFrozen) session?.let { s -> sessionMark(); stateHandler.post { s.writeOpen() } }
            fpsHandler.postDelayed(this, FREEZE_POLL_MS)
        }
    }

    /** No recovery state now: the picture has been still with no controller read for a while (it may be a freeze). */
    private fun freezeHoldsRecovery(): Boolean {
        val fc = freezeCheck ?: return false
        return fc.frozen || fc.quietNowMs >= FREEZE_RECOVERY_HOLD_MS
    }

    private val sessionTick = object : Runnable {
        override fun run() {
            val s = session ?: return
            sessionMark()
            val count = NativeBridge.frameTimes(evidenceFrames)
            val mean = if (count > 0) evidenceFrames.take(count).average() else -1.0
            stateHandler.post {
                val rss = try { File("/proc/self/status").useLines { lines ->
                    lines.firstOrNull { it.startsWith("VmRSS:") }?.filter { it.isDigit() }?.toLongOrNull()?.div(1024)
                } } catch (_: java.io.IOException) { null }
                s.sample(mean, rss ?: -1)
                s.writeOpen()
            }
            fpsHandler.postDelayed(this, SESSION_TICK_MS)
        }
    }

    /** Every few minutes while playing (not while paused or quitting), the recovery state. */
    private val recoveryTick = object : Runnable {
        override fun run() {
            val st = states ?: return
            if (resumed && !quitting && !menuOpen && !hotkeyPaused) {
                if (freezeHoldsRecovery()) {
                    // A still picture with no controller read may be a freeze: not written over the last good one; tried again soon.
                    JLog.i(TAG, "recovery state: not written, the picture has been still with no controller read (freeze check)")
                    recoverySpacing.next(android.os.SystemClock.elapsedRealtime() + FREEZE_RECOVERY_RETRY_MS)
                    stateHandler.postDelayed(this, FREEZE_RECOVERY_RETRY_MS)
                    return
                }
                stateAction("recovery") { st.saveRecovery("periodic") }
                recoverySpacing.done(android.os.SystemClock.elapsedRealtime())
            }
            scheduleRecovery()
        }
    }

    /** Used on the state thread, where the recovery state and the timed save both run. */
    private val recoverySpacing = com.joeysretro.joey64.saves.RecoverySpacing()

    /** The saves a play makes by itself (recovery state, timed auto save): a refused restart starts them again. */
    private val playSaves = com.joeysretro.joey64.states.PlaySaves { stateHandler.removeCallbacks(it) }

    private fun scheduleRecovery() {
        val at = android.os.SystemClock.elapsedRealtime() + recoveryEveryMs
        stateHandler.post { recoverySpacing.next(at) }
        stateHandler.postDelayed(recoveryTick, recoveryEveryMs)
    }

    // ---- pause menu (plan, Phase 3) ------------------------------------------------------------------
    // Back pauses the game and opens the menu over it. The game stays paused until the menu closes,
    // and through a save, load or reset picked from it (they run on the state thread, then it resumes).
    private var overlay: GameOverlay? = null
    private var raPopups: com.joeysretro.joey64.achievements.RaPopups? = null
    private var raCache: com.joeysretro.joey64.achievements.RaCache? = null
    @Volatile private var menuOpen = false
    private val slotPrefs by lazy { getSharedPreferences(GameStates.SLOT_PREFS, Context.MODE_PRIVATE) }

    /** The slot Save state saves to: the last one saved to or loaded, per game; Slot 1 at first. */
    private fun currentSlot(): Int = states?.let { slotPrefs.getInt(GameStates.SLOT_KEY + it.saveName, 1) }?.coerceIn(1, StateSlots.SLOT_MAX) ?: 1
    private fun setCurrentSlot(slot: Int) {
        val st = states ?: return
        if (slot !in 1..StateSlots.SLOT_MAX) return
        slotPrefs.edit().putInt(GameStates.SLOT_KEY + st.saveName, slot).apply()
        showSaveSlot()
    }
    /**
     * The slot on the pause menu's Save state: where it saves. With Increment save state automatically on, the one after
     * the newest; until the folder's numbers are read, none.
     */
    private fun showSaveSlot() {
        if (!savesOpts.increment) { overlay?.saveSlotName = slotName(currentSlot()); return }
        val st = states ?: return
        val next = st.nextSlot()
        overlay?.saveSlotName = next?.let { slotName(it) }.orEmpty()
        if (next == null) stateHandler.post { st.findNumbers(); val n = st.nextSlot(); runOnUiThread { if (states === st && n != null) overlay?.saveSlotName = slotName(n) } }
    }
    private fun slotName(slot: Int) = StateSlots.label(com.joeysretro.joey64.launcher.text.ContextWords(this), slot)

    /**
     * Pauses and opens the menu; false when it didn't (no overlay, or Hardcore's pause limit held it: then [retry], or
     * the menu, runs once it's allowed, as drawn 2026-11-04).
     */
    private fun openMenu(retry: (() -> Unit)? = null, force: Boolean = false): Boolean {
        val o = overlay ?: return false
        // [force]: Joey64's own pauses (a controller gone, no space, netplay) aren't the player's, so aren't held.
        if (!force && !menuOpen && pauseHeldBack { if (!quitting && !menuOpen) (retry ?: { openMenu() })() }) return false
        sessionMark(); menuOpen = true
        achievementsDirect = false
        NativeBridge.pause(true)
        // Held buttons and sticks are let go: the menu's window takes the pad from here.
        gameSharkButton(false)
        // Held fast-forward, slow motion and rewind end too (settings audit 2026-12-10: their release went to the menu's
        // window, so after Resume they ran on until the hotkey button was pressed again). Toggle modes stay as they are.
        letGoHotkeys()
        // The motors stop with the game (settings audit 2026-12-10: a rumble's 10 s one-shot ran on over the menu).
        setRumbling(0)
        releaseAll()
        showSaveSlot()
        o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu()
        touch?.setActive(false)
        return true
    }

    /**
     * Tap to open (plan, Phase 7): tapping an achievement pop-up or the challenge badges opens the
     * pause menu's Achievements at that achievement; tapping Sign-in expired opens the sign-in popup
     * over the paused game. The pop-up windows can't be touched (the game keeps the pad), so the
     * game's window checks where a tap lands. Other pop-ups do nothing.
     */
    private var tapDown: GameOverlay.Tap? = null
    private val lidTouch = com.joeysretro.joey64.controls.LidTouch()
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            pageKeyUps.touch(false, ev.eventTime)
            lastPress = Press.Touch; playedBy(com.joeysretro.joey64.video.OtherScreen.OWN)
            // The menu is on a TV, which can't be touched: a finger here asks for it here (the controller may be gone).
            if (overlay?.farOpen != null && onTv()) { overlay?.bringHere(); return true }
        }
        lidTouch.filter(ev) { tapDown = null; super.dispatchTouchEvent(it) }?.let { return it }
        val o = overlay
        if (o == null || menuOpen) return super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> tapDown = o.tapAt(ev.rawX, ev.rawY)?.takeIf { opensAchievements(it) }
            MotionEvent.ACTION_UP -> {
                val down = tapDown
                tapDown = null
                if (down != null && o.tapAt(ev.rawX, ev.rawY) == down) { openAchievementsAt(down); return true }
            }
            MotionEvent.ACTION_CANCEL -> tapDown = null
        }
        if (tapDown != null) return true
        if (touch?.touchedWhileHidden(ev) == true) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun opensAchievements(t: GameOverlay.Tap) = when (t) {
        is GameOverlay.Tap.Badges, GameOverlay.Tap.Timer -> true
        is GameOverlay.Tap.Popup -> t.popup.kind in setOf(InGamePopup.Kind.Achievement, InGamePopup.Kind.Progress,
            InGamePopup.Kind.Leaderboard, InGamePopup.Kind.LeaderboardResult,
            InGamePopup.Kind.ChallengeFailed, InGamePopup.Kind.Game) || signsIn(t)
    }

    private fun signsIn(t: GameOverlay.Tap) = t is GameOverlay.Tap.Popup && t.popup.key == "ra" && t.popup.kind == InGamePopup.Kind.Account

    private fun openAchievementsAt(t: GameOverlay.Tap) {
        if (signsIn(t)) {
            overlay?.hide("ra")
            if (!openMenu(retry = { openAchievementsAt(t) })) return
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.SignIn
            return
        }
        // A leaderboard pop-up opens the Leaderboards tab on its board, the timer on the board running (2026-11-04).
        val board = when {
            t is GameOverlay.Tap.Timer -> com.joeysretro.joey64.launcher.ingame.PauseScreen.RUNNING_BOARD
            t is GameOverlay.Tap.Popup && t.popup.kind in setOf(InGamePopup.Kind.Leaderboard, InGamePopup.Kind.LeaderboardResult) ->
                t.popup.key.substringAfter('-', "").toIntOrNull()
            else -> null
        }
        val id = when (t) {
            is GameOverlay.Tap.Badges -> t.newest
            is GameOverlay.Tap.Popup -> if (board != null) null else t.popup.key.substringAfter('-', "").toIntOrNull()
            GameOverlay.Tap.Timer -> null
        }
        if (!openMenu(retry = { openAchievementsAt(t) })) return
        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Achievements(id, board = board)
    }

    /** The menu is done: the game carries on (unless the screen is in the background). */
    /** The cheats the Cheats page left on, to the core (between frames). */
    private fun sendCheats() {
        val st = states ?: return
        stateHandler.post {
            // The page's last change written first (code audit 3, M7), then read.
            com.joeysretro.joey64.cheats.GameCheats.awaitWrites()
            // The widescreen / 60 fps codes the game started with stay with the cheats.
            if (com.joeysretro.joey64.achievements.RaHardcore.on()) { JLog.i(TAG, "cheats: not changed in Hardcore"); return@post }
            val userLines = com.joeysretro.joey64.cheats.GameCheats(this@MainActivity, st.saveName).read().codeLines()
            val lines = userLines + extrasOn.codeLines
            // A widescreen code turned on mid-game while widened automatically: the code is kept (the user's pick), the core
            // stands down on its projection for the rest of this play, and the next start leaves automatic widescreen off.
            if (com.joeysretro.joey64.video.AutoWide.cheatsStackNow(extrasOn.autoWide, userLines, extrasOn.wideCodes))
                JLog.i(TAG, "automatic widescreen: a widescreen code is on in Cheats; the core stands down on its projection (no stacking), off from the next start")
            NativeBridge.setCheats(lines.toTypedArray())
            JLog.i(TAG, "cheats: ${lines.size} on")
            wideCodeChanged(userLines)
            if (lines.size > cheatsMost) { cheatsMost = lines.size; session?.put("cheats", cheatsMost) }
        }
    }

    /**
     * A widescreen code turned on in Cheats mid-game: the picture takes its shape at once, and turned off the one it had
     * without the code (the core puts the game's memory back). Off the main thread.
     */
    private fun wideCodeChanged(userLines: List<String>) {
        val was = extrasOn
        if (userLines.isEmpty() && was.without == null || roomPlay) return
        // Not read at the start when Widescreen, 60 fps and Cheats were all off.
        val shapes = was.wideShapes.ifEmpty {
            if (cheatKeys.isEmpty()) return
            val lists = kotlinx.coroutines.runBlocking { com.joeysretro.joey64.cheats.CheatLists(this@MainActivity).sourcesForGame(cheatKeys, download = false) } ?: return
            com.joeysretro.joey64.video.GameExtras.from(lists, cheatKeys.first()).wideShapes
        }
        val now = com.joeysretro.joey64.video.ExtrasOn.withCheats(was.copy(wideShapes = shapes, wideCodes = shapes.keys.toList()), userLines)
        if (now.shape == was.shape) return
        JLog.i(TAG, "widescreen code ${if (now.without != null) "on" else "off"} in Cheats: ${now.shape} picture for Aspect ratio's Auto")
        runOnUiThread { if (!destroyed) { extrasOn = now; applyVideoDisplay() } }
    }

    // The GameShark cartridge's button (2026-11-07): held with its hotkey (Not set by default since
    // 2026-11-13, was hotkey button + L3) for as long as both are, or for a second from the pause menu's Cheats.
    private var gameSharkDown = false
    private var gameSharkSince = 0L
    private val gameSharkUp = Runnable { gameSharkButton(false) }
    private fun gameSharkButton(down: Boolean) {
        if (down == gameSharkDown) return
        if (down && com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_gameshark); return }
        gameSharkDown = down
        if (down) gameSharkSince = android.os.SystemClock.uptimeMillis()
        NativeBridge.setGameShark(down)
    }
    /** The hotkey let go: a tap shorter than [GAMESHARK_MIN_MS] still holds the button that long, so the game sees it. */
    private fun gameSharkRelease() {
        val left = GAMESHARK_MIN_MS - (android.os.SystemClock.uptimeMillis() - gameSharkSince)
        fpsHandler.removeCallbacks(gameSharkUp)
        if (gameSharkDown && left > 0) fpsHandler.postDelayed(gameSharkUp, left) else gameSharkButton(false)
    }

    /** The game goes on from the menu (Resume, a state saved or loaded, Reset), after the restart question when one is due. */
    private fun resumeOrAsk() { if (!askRestart()) closeMenu() }

    private fun closeMenu() {
        lostPause.closed(seen = overlay?.screen != null)
        overlay?.screen = null; restartBehind = null
        sessionMark(); menuOpen = false
        achievementsDirect = false
        // Resume goes on after the Pause hotkey too (hotkeys mockup 2026-11-07).
        if (hotkeyPaused) { sessionMark(); hotkeyPaused = false; overlay?.hide("paused", waiting = true) }
        if (pauseIfLost()) return // the other screen went during a save or load: still paused
        if (resumed && !quitting) NativeBridge.pause(false)
        if (resumed && !quitting && !hotkeyPaused) setRumbling(NativeBridge.rumble())
        touch?.setActive(touchActive())
        followStats()
        showActionsOn()
        nextCardSoon()
    }

    /** The next controller card waiting (newpad3 mockup): never over another card, so after the one that went. */
    private fun nextCardSoon() {
        if (lostPause.owed || goneQueue.isNotEmpty() || missingAtStart.isNotEmpty() || newPadQueue.isNotEmpty() || ownWideWaiting) fpsHandler.post { showNextCard() }
    }

    /** The picker's cells: each slot's date and its picture, shrunk for a 100 x 75 dp cell. */
    private fun slotViews(st: GameStates): List<com.joeysretro.joey64.launcher.ingame.SlotView> =
        st.slotFiles().let { all ->
            // Increment save state automatically (slotinc mockup 2026-12-14): the numbered slots newest first.
            if (!savesOpts.increment) all
            else all.filter { it.slot == StateSlots.AUTO } + all.filter { !StateSlots.isAuto(it.slot) }.sortedByDescending { it.slot } +
                all.filter { it.slot != StateSlots.AUTO && StateSlots.isAuto(it.slot) }
        }.map { f ->
            val bmp = f.picture?.let {
                com.joeysretro.joey64.states.GameStates.decodePreview(it, 2)
            }
            com.joeysretro.joey64.launcher.ingame.SlotView(f.slot, slotName(f.slot), f.savedAt,
                bmp?.asImageBitmap(), f.label ?: com.joeysretro.joey64.states.StateLabels.Label(""))
        }

    private val pauseActions = object : com.joeysretro.joey64.launcher.ingame.PauseActions {
        override fun pickStartAnswered(slot: Int?, always: Boolean) = outsidePicked(slot, always)
        override fun syncAnswered(answer: com.joeysretro.joey64.sync.SyncAsk.Answer) {
            if (answer == com.joeysretro.joey64.sync.SyncAsk.Answer.Back || android.os.SystemClock.elapsedRealtime() >= syncAnswersFrom) syncAnswer.offer(answer)
        }
        override fun recoverAnswered(carryOn: Boolean?) = this@MainActivity.recoverAnswered(carryOn)
        override fun resume() = resumeOrAsk()
        override val savePicks: Boolean get() = !savesOpts.increment
        override fun openGameSettings() {
            val st = states ?: return
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.GameSettings(st.saveName)
        }
        override fun pictureChanged() {
            // The in-game Picture panel: its pick replaces this play's Next shader / Shader on/off.
            val name = states?.saveName ?: return
            playShader = null; shaderOff = false
            applyPicture(com.joeysretro.joey64.video.VideoStore(this@MainActivity).forGame(name))
        }
        override val videoPanelRows: Set<String> get() = com.joeysretro.joey64.launcher.screens.PANEL_ROWS -
            (if (liveVideoKeys().isEmpty()) setOf("res") else emptySet()) - (if (parallel) emptySet() else setOf("filt"))
        override fun videoChanged(k: com.joeysretro.joey64.video.VideoKey?) {
            val name = states?.saveName ?: return
            applyGameSettings(name, k)
            NativeBridge.showAgain()
        }
        override fun closeGameSettings() {
            states?.let { applyGameSettings(it.saveName) }
            reloadControls()
            if (menuOpen) overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(com.joeysretro.joey64.launcher.ingame.MenuRow.GameSettings)
        }
        override val gameSettingsLabel: String get() = states?.let {
            com.joeysretro.joey64.launcher.gamesettings.GameSettingsModel(this@MainActivity).summary(it.saveName).label
        } ?: ""
        override fun restartNow() = restartForSettings()
        override fun restartFresh() = restartForSettings(fresh = true)
        override fun restartLater() = closeMenu()
        // With Increment save state automatically on, Save state makes a new slot, as the hotkey does (no picker).
        override fun openSave() {
            val st = states
            if (savesOpts.increment && st != null) {
                overlay?.screen = null
                var closed = false
                saveIncrement(st) { closed = true; runOnUiThread { resumeOrAsk() } }
                stateHandler.post { runOnUiThread { if (!closed) resumeOrAsk() } }
            } else openPicker(save = true)
        }
        override fun openLoad() = openPicker(save = false)
        override fun openCheats() {
            val st = states ?: return
            val gsKeys = hotkeys.keys[HotkeyAction.GameShark]?.let {
                val w = com.joeysretro.joey64.launcher.text.ContextWords(this@MainActivity)
                com.joeysretro.joey64.launcher.screens.hotkeyKey(w, hotkeys.button, hotkeysXbox()) + " + " + com.joeysretro.joey64.launcher.screens.hotkeyKey(w, it, hotkeysXbox())
            }
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Cheats(
                com.joeysretro.joey64.launcher.screens.CheatsGame(overlay?.title ?: st.saveName, st.saveName, cheatKeys), gsKeys)
        }
        override fun closeCheats() {
            sendCheats()
            if (menuOpen) overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(com.joeysretro.joey64.launcher.ingame.MenuRow.Cheats)
        }
        override fun openAchievements() {
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Achievements()
        }
        override fun closeSignIn() { closeMenu() }
        override fun closeAchievements() {
            // Opened by the Achievements hotkey: B goes back to the game, not the menu.
            if (achievementsDirect) { closeMenu(); return }
            if (menuOpen) overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(com.joeysretro.joey64.launcher.ingame.MenuRow.Achievements)
        }
        override fun pressGameShark() {
            sendCheats()
            closeMenu()
            gameSharkButton(true)
            fpsHandler.removeCallbacks(gameSharkUp)
            fpsHandler.postDelayed(gameSharkUp, GAMESHARK_PRESS_MS)
        }
        override val canReport: Boolean get() = com.joeysretro.joey64.reports.ProblemReports.canReport(states != null, gameMd5)
        override fun openReport() {
            problemPicture = null
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Report()
            // Read while the first list is up; the menu is a window of its own, so it isn't in it.
            stateHandler.post {
                val png = com.joeysretro.joey64.reports.ProblemPicture.take()
                val shown = png?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
                runOnUiThread {
                    val o = overlay
                    if (shown != null && o?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Report) {
                        problemPicture = png; o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Report(shown)
                    }
                }
            }
        }
        override fun sendReport(what: com.joeysretro.joey64.reports.ProblemReports.What, picture: Boolean) {
            sendProblem(what, if (picture) problemPicture else null)
            problemPicture = null
            resume()
        }
        override fun openPaks() {
            val st = states ?: return
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Paks(st.saveName)
        }
        override val diskNow: String? get() = drive?.let { it.now?.title ?: "" }
        override fun openDisks() {
            val d = drive ?: return
            val menu = overlay?.screen as? com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu ?: return
            // The library's disks are looked at the first time: a moment, off the main thread.
            stateHandler.post {
                val rows = d.rows().map { r -> com.joeysretro.joey64.launcher.ingame.DiskRow(r.disk?.title, r.mark) { overlay?.screen = null; resumeOrAsk(); changeDisk(r.disk) } }
                runOnUiThread {
                    if (menuOpen && drive === d && menu.stillShowing(overlay?.screen)) {
                        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Disks(d.now?.title, rows)
                    }
                }
            }
        }
        override fun closePaks() {
            reloadControls()
            if (menuOpen) overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(com.joeysretro.joey64.launcher.ingame.MenuRow.Paks)
        }
        // What each player's pak is now (reloadControls keeps [paks] resolved), null for a player with no controller.
        override val paksLabel: String get() = com.joeysretro.joey64.controls.PakSummary.label(com.joeysretro.joey64.launcher.text.ContextWords(this@MainActivity),
            controls.players.mapIndexed { i, p -> if (p.plugged) paks[i] else null })
        override fun backToMenu(from: com.joeysretro.joey64.launcher.ingame.MenuRow) {
            showSaveSlot() // a state deleted or kept there changes the next one
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(from)
        }
        override fun clock() = com.joeysretro.joey64.onscreen.clockNow(this@MainActivity)
        override fun battery() = batteryWatch.now()
        // On: always (its locks, and the row to turn it off). Off: the row only where it can be turned on, signed in.
        override val hardcore: Boolean? get() = when {
            com.joeysretro.joey64.achievements.RaHardcore.on() -> true
            net.inRoom || !com.joeysretro.joey64.achievements.RaHardcore.available(this@MainActivity) ||
                com.joeysretro.joey64.achievements.RaBridge.account.value == null -> null
            else -> false
        }
        override fun hardcoreRow() {
            if (com.joeysretro.joey64.achievements.RaHardcore.on()) { closeMenu(); hardcoreMidGame(false) }
            else overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.HardcoreOn
        }
        override fun hardcoreOn(restart: Boolean) {
            if (!restart) { overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu(com.joeysretro.joey64.launcher.ingame.MenuRow.Hardcore); return }
            closeMenu(); hardcoreMidGame(true)
        }
        override fun reset() {
            overlay?.screen = null
            stateHandler.post {
                val ok = resetNow()
                runOnUiThread { resumeOrAsk(); popReset(ok) }
            }
        }
        override fun quit() {
            overlay?.screen = null
            quitToLibrary()
        }
        // The trial card's B: the start doesn't count against the driver (it wasn't given its time).
        override fun gpuQuit() { cancelTrial(); trial = null; quit() }
        override fun prepareQuit() = quitWhilePreparing()
        override fun loadingBack() {
            // The game already runs, its first picture just isn't there yet: quit as Preparing graphics does.
            if (started) { quitWhilePreparing(); return }
            JLog.i(TAG, "loading screen: Back, the start is given up")
            startRead.cancel()
            loadingDown(afterFrames = false)
            finish()
        }
        override fun gpuStart(send: Boolean) {
            GpuTrial(trialStore(), packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString(), trialKey, trialChain.size).told()
            if (send) {
                com.joeysretro.joey64.reports.ReportPrefs.setOnce(this@MainActivity, true)
                val rom = startRom; val save = startSave
                if (session == null && rom != null && save != null) startSession(rom, save)
                JLog.i(TAG, "GPU trial: this play is recorded and sent once (Send reports off)")
            }
            closeMenu()
        }
        override fun disconnectChoice(choice: com.joeysretro.joey64.launcher.ingame.DisconnectChoice) = disconnected(choice)
        override fun newPadPick(player: Int) = newPadAnswer(player)
        override fun newPadSettings(settings: com.joeysretro.joey64.controls.ConnectSettings) = controlsStore.saveConnecting(settings)
        override fun closeNoSpace() { restartBehind?.let { overlay?.screen = it; restartBehind = null } ?: closeMenu() }
        override fun ownWideAnswered(never: Boolean) {
            if (never) com.joeysretro.joey64.video.OwnWideNote.hide(this@MainActivity, ownWideKey())
            JLog.i(TAG, "own widescreen option popup: " + if (never) "not again for this game" else "OK")
            closeMenu()
        }
        // A play started in a room stays one for the menu (also before the room has connected).
        override val inRoom: Boolean get() = net.inRoom || roomPlay
        override val netLine: String? get() = if (!net.inRoom) null
            else com.joeysretro.joey64.netplay.NetplayWords.waitingForYou(com.joeysretro.joey64.launcher.text.ContextWords(this@MainActivity),
                (netPlayers.map { it.player }.ifEmpty { net.playersIn(net.joined) }).filter { it != netMe })
        override fun netMenu() { openMenu() }
        override fun netCarryOn() { closeMenu() }
        override fun netLeave() { JLog.i(TAG, "netplay: leaving the room"); overlay?.screen = null; quitToLibrary() }
        override val quitLabel: String get() = getString(hotkeys.quitTo.menuRow)
        override fun pick(save: Boolean, slot: Int) {
            val st = states ?: return
            if (!save && com.joeysretro.joey64.achievements.RaHardcore.on()) { overlay?.screen = null; closeMenu(); popHardcore(R.string.ingame_hardcore_off_load); return }
            overlay?.screen = null
            stateHandler.post {
                val savedAt = if (save) null else st.savedAt(slot)
                // A save closes the menu as soon as the moment is taken; writing it goes on behind the game
                // (2026-11-14, : the menu stayed 1-4 s on the Thor).
                var closed = false
                val ok = if (save) stateAction("stateSave") { st.save(slot) { closed = true; runOnUiThread { resumeOrAsk() } } } else stateAction("stateLoad") { st.load(slot, undoable = true) }
                if (ok && !save) loadedThisPlay = true
                if (ok && save) savedThisPlay = true
                if (!ok && !save && tellMissingDisk(st)) return@post
                runOnUiThread {
                    if (ok && slot != StateSlots.AUTO) setCurrentSlot(slot)
                    if (!closed) resumeOrAsk()
                    if (save) popSaved(slot, ok) else popLoaded(slot, ok, savedAt)
                }
            }
        }
        // Start on a state in the picker (save-states mockup 2026-12-26). The picker is read again after each, focus on the same slot.
        override fun labelState(save: Boolean, slot: Int, label: com.joeysretro.joey64.states.StateLabels.Label) =
            onState(save, slot) { it.setLabel(slot, label.name, label.pinned) }
        override fun keepState(save: Boolean, slot: Int) = onState(save, slot) { st ->
            val into = st.keepAutoIn(savesOpts.increment)
            val ok = into != null && st.keepAuto(slot, into)
            if (into != null && !ok) runOnUiThread { popSaved(into, false) }
        }
        override fun deleteState(save: Boolean, slot: Int) = onState(save, slot) { it.deleteSlot(slot) }
        private fun onState(save: Boolean, slot: Int, job: (GameStates) -> Unit) {
            val st = states ?: return
            stateHandler.post { try { job(st) } catch (e: Exception) { JLog.e(TAG, "save state options: $e") }; runOnUiThread { openPicker(save, slot) } }
        }
        // The Save state / Load state window's undo row: closes the menu, then does what the hotkey does (its pop-up too).
        override fun undo(save: Boolean) {
            overlay?.screen = null
            closeMenu()
            if (save) hotkeyUndoSave() else hotkeyUndoLoad()
        }
    }

    /** [on]: the slot focus comes back to, after its options. */
    private fun openPicker(save: Boolean, on: Int? = null) {
        val st = states ?: return
        stateHandler.post {
            val views = slotViews(st)
            // Save: the slot it saves to. Load: the newest state (the one most likely wanted), else that slot.
            val focus = if (on != null && views.any { it.slot == on }) on else if (save) currentSlot()
                else views.filter { it.savedAt != null }.maxByOrNull { it.savedAt!! }?.slot ?: currentSlot()
            // The window's undo row (undomenu2 mockup 2026-11-23): only with something to undo; no Undo load
            // state in Hardcore (its window is locked there anyway).
            val undo = if (save) st.undoSavePending()?.let { u -> slotName(u.slot) + getString(R.string.common_separator) + (u.savedAt?.let { slotDate(it) } ?: getString(R.string.ingame_undo_row_empty)) }
                else if (com.joeysretro.joey64.achievements.RaHardcore.on()) null
                else st.undoLoadSlot()?.let { getString(R.string.ingame_undo_row_before, slotName(it).lowercase()) }
            // The slot the undo is about: the header names it while the undo row has focus (2026-11-29).
            val undoSlot = if (undo == null) null else if (save) st.undoSavePending()?.slot else st.undoLoadSlot()
            val keepIn = st.keepAutoIn(savesOpts.increment)?.let { slotName(it) }
            runOnUiThread {
                if (menuOpen && overlay?.screen != null) overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Picker(save, views, focus, undo, undoSlot, keepIn)
            }
        }
    }

    // ---- hotkeys (Hotkeys design, 2026-11-05; Controls > Hotkeys, Phase 4) -----------------
    // Hold the hotkey button (Select by default, the N64 has none; not Back, 2026-11-06) + R1 save
    // state, L1 load state (both the current slot), Right / Left change the slot, R2 fast-forward, Y screenshot,
    // Start quit to library; Reset not set. On its own: Back the pause menu. All of them are the user's
    // (`files/controls/hotkeys.json`). The game never sees the hotkey button or a hotkey.
    // Each controller has its own (2026-12-25): what's held on one makes nothing a hotkey on another.
    /** Every button down as a hotkey now, with its controller and what it started. */
    private val hotkeyPresses = HotkeyPresses()
    private val hats = HatKeys()
    /** By whose they are ([PadDevices.hotkeysId]); read when the game starts (Controls are changed in the launcher, or in
     *  the pause menu with the game paused). */
    private val hotkeyPads = HashMap<String, HotkeyPad>()
    /** Device id to [hotkeyPads]' key. */
    private val hotkeyPadOf = HashMap<Int, String>()
    /** The one last used: its event is being handled, or it's the one the game's texts name. */
    private var hotkeyPad = HotkeyPad(Hotkeys())
    /** Its device id. */
    private var hotkeyDevice = -1
    private val hotkeys get() = hotkeyPad.keys
    private val hotkeyHeld get() = hotkeyPad.heldOn != HotkeyPad.NONE

    /** The hotkeys of the controller that sent this event. */
    private fun useHotkeys(dev: InputDevice?, id: Int) {
        val whose = hotkeyPadOf[id] ?: PadDevices.hotkeysId(dev).also { if (dev != null) hotkeyPadOf[id] = it }
        hotkeyPad = hotkeyPads.getOrPut(whose) { HotkeyPad(controlsStore.hotkeysFor(whose)) }
        hotkeyDevice = id
        // It held the hotkey button under another number (an identical controller went): pressed again, it counts again.
        for (h in hotkeyPads.values) if (h !== hotkeyPad && h.heldOn == id) h.heldOn = HotkeyPad.NONE
    }

    /** [code] on the controller in use went down as [action]'s hotkey. */
    private fun hotkeyDown(code: Int, action: HotkeyAction, withButton: Boolean, byAxis: Boolean = false) {
        hotkeyPresses.press(HotkeyPress(hotkeyDevice, code, action, hotkeyPad, withButton, byAxis))
        hotkeyEdge(action, KeyEvent(KeyEvent.ACTION_DOWN, code), true)
    }

    /** A hotkey's button is up: what its press started ends, unless another controller holds the same. */
    private fun hotkeyUp(x: HotkeyPress) {
        if (!hotkeyPresses.ends(x)) return
        val pad = hotkeyPad; val dev = hotkeyDevice
        hotkeyPad = x.pad; hotkeyDevice = x.device
        hotkeyEdge(x.action, KeyEvent(KeyEvent.ACTION_UP, x.code), false)
        hotkeyPad = pad; hotkeyDevice = dev
    }

    /** These end without their buttons' release: their controller went, or their hotkey button was let go. Fast-forward's are [ff]'s. */
    private fun hotkeysEnd(list: List<HotkeyPress>) {
        for (x in list) if (HotkeyPresses.isFastForward(x)) x.over = true else hotkeyUp(x)
    }

    /** Every held hotkey ends: the releases may go to another window. */
    private fun letGoHotkeys() {
        hotkeyPresses.clear(); hats.clear()
        for (h in hotkeyPads.values) h.heldOn = HotkeyPad.NONE
        volumeKey(0, false); fastForwardRelease(); slowMotionRelease(); rewindRelease()
    }

    /** The face buttons of the controller last used go by their Xbox letters. */
    private fun hotkeysXbox() = if (hotkeyPads[com.joeysretro.joey64.controls.ControlsStore.BUILT_IN] === hotkeyPad) com.joeysretro.joey64.launcher.screens.builtInXbox()
        else Controllers.xboxLetters(com.joeysretro.joey64.controls.LastPad.device())

    /** Reads the hotkeys again; until a button is pressed, the ones of Player 1's controller. */
    private fun loadHotkeys() {
        hotkeyPads.clear(); hotkeyPadOf.clear()
        val dev = controls.players[0].device.takeIf { it is DeviceChoice.Pad }?.let { PadDevices.deviceFor(it) }
        useHotkeys(dev, dev?.id ?: -1)
        ff.reload(hotkeys)
    }

    private fun hotkey(action: HotkeyAction) {
        if (netBlocked(action)) return
        when (action) {
            HotkeyAction.Save -> hotkeySave()
            HotkeyAction.Load -> hotkeyLoad()
            HotkeyAction.NextSlot -> stepSlot(1)
            HotkeyAction.PrevSlot -> stepSlot(-1)
            HotkeyAction.Screenshot -> hotkeyScreenshot()
            HotkeyAction.Stats -> stepStats()
            HotkeyAction.Reset -> stateHandler.post { val ok = resetNow(); runOnUiThread { popReset(ok) } }
            HotkeyAction.Quit -> if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Preparing) quitWhilePreparing() else quitToLibrary()
            HotkeyAction.PauseMenu -> if (!menuOpen) openMenu()
            HotkeyAction.FastForward -> toggleFastForward()
            HotkeyAction.FastForwardHold -> {}  // both edges, in hotkeyEdge
            HotkeyAction.SlowMotion -> setSlowMotion(!slowMotion)
            HotkeyAction.Rewind -> {}  // both edges, in hotkeyEdge
            HotkeyAction.GameShark -> {}  // both edges, in dispatchKeyEvent
            HotkeyAction.VolumeUp -> stepVolume(true)
            HotkeyAction.VolumeDown -> stepVolume(false)
            HotkeyAction.Mute -> toggleMute()
            HotkeyAction.UpscaleUp -> stepUpscale(1)
            HotkeyAction.UpscaleDown -> stepUpscale(-1)
            HotkeyAction.Pause -> togglePause()
            HotkeyAction.FrameAdvance -> frameAdvance()
            HotkeyAction.Achievements -> openAchievementsHotkey()
            HotkeyAction.UndoLoad -> hotkeyUndoLoad()
            HotkeyAction.UndoSave -> hotkeyUndoSave()
            HotkeyAction.Turbo -> toggleTurbo()
            HotkeyAction.DPadSwap -> swapDPad()
            HotkeyAction.NextShader -> nextShader()
            HotkeyAction.ShaderToggle -> toggleShader()
            HotkeyAction.HdrToggle -> toggleHdr()
            HotkeyAction.TexPackToggle -> livePack?.toggle() ?: if (parallel) popNoTexPack() else pop("texpack", InGamePopup.Kind.Problem,
                getString(R.string.ingame_texpack_label), getString(R.string.ingame_resolution_cant_change), getString(R.string.ingame_texpack_gliden64))
        }
    }

    /**
     * A hotkey's press or release (with the hotkey button, or on its own): fast-forward, GameShark and
     * the volume use both edges, the rest fire on the press, the pause menu too (queue "After 0.2.9: menus act only on a
     * release whose press they saw": its window gets the release and ignores it, as every popup ignores a release whose
     * press it didn't see). The game sees neither edge.
     */
    private fun hotkeyEdge(action: HotkeyAction, event: KeyEvent, down: Boolean) {
        if (down) train.cancelPrefix()
        val up = event.action == KeyEvent.ACTION_UP
        if (quitting) return
        if ((net.inRoom || roomPlay) && com.joeysretro.joey64.netplay.NetplayWords.blockedLine(action) != null) { if (down) netBlocked(action); return }
        when (action) {
            HotkeyAction.GameShark -> if (down) { fpsHandler.removeCallbacks(gameSharkUp); gameSharkButton(true) } else if (up) gameSharkRelease()
            HotkeyAction.FastForward -> if (down || up) fastForwardKey(down)
            HotkeyAction.FastForwardHold -> if (down || up) fastForwardHoldKey(down)
            HotkeyAction.SlowMotion -> if (down || up) slowMotionKey(down)
            HotkeyAction.Rewind -> if (down || up) rewindKey(down)
            HotkeyAction.VolumeUp, HotkeyAction.VolumeDown -> {
                val step = if (action == HotkeyAction.VolumeUp) 5 else -5
                if (down || up && volumeHeld == step) volumeKey(step, down)
            }
            HotkeyAction.PauseMenu -> if (down && !menuOpen) openMenu()
            else -> if (down) hotkey(action)
        }
    }

    // ---- Sound, Picture, Pause and Achievements hotkeys (hotkeys mockup, 2026-11-07) ----------
    /** The volume hotkey held: 5% now, then every [VOLUME_REPEAT_MS] after [VOLUME_FIRST_REPEAT_MS], up to 100% (the next press goes past it). 0: none held. */
    private var volumeHeld = 0
    private val volumeRepeat = object : Runnable {
        override fun run() {
            if (volumeHeld == 0 || destroyed) return
            if (stepVolume(volumeHeld > 0)) fpsHandler.postDelayed(this, VOLUME_REPEAT_MS)
        }
    }
    private fun volumeKey(step: Int, down: Boolean) {
        fpsHandler.removeCallbacks(volumeRepeat)
        if (!down) { volumeHeld = 0; return }
        if (volumeHeld == step) return
        volumeHeld = step
        if (stepVolume(step > 0)) fpsHandler.postDelayed(volumeRepeat, VOLUME_FIRST_REPEAT_MS)
    }

    /** Settings › Audio's sound for this game, now (volume, mute, mono, fast-forward sound; latency stays as started). */
    private fun applyAudioNow(saveName: String): com.joeysretro.joey64.audio.AudioSettings {
        val a = com.joeysretro.joey64.audio.AudioStore(this).forGame(saveName)
        val start = audioAtStart ?: a
        muted = a.on(com.joeysretro.joey64.audio.AudioKey.Mute)
        showActionsOn()
        NativeBridge.setAudio(a.volume, a.on(com.joeysretro.joey64.audio.AudioKey.Mute), a.on(com.joeysretro.joey64.audio.AudioKey.Mono), a.ffMode, a.on(com.joeysretro.joey64.audio.AudioKey.KeepPitch), start.latencyMode)
        return a
    }

    /** 5% louder or quieter, saved where Settings › Audio would: the game's own Volume if it has one, else All games'. True: goes on while held. */
    private fun stepVolume(up: Boolean): Boolean {
        val save = states?.saveName ?: return false
        val store = com.joeysretro.joey64.audio.AudioStore(this)
        val own = store.game(save)
        val gameHas = own?.containsKey(com.joeysretro.joey64.audio.AudioKey.Volume) == true
        val now = store.forGame(save).volume
        val (next, goesOn) = com.joeysretro.joey64.audio.AudioSettings.volumeStep(now, up)
        if (next != now) {
            if (gameHas) store.saveGame(save, own!! + (com.joeysretro.joey64.audio.AudioKey.Volume to next.toString()))
            else store.saveAll(store.all() + (com.joeysretro.joey64.audio.AudioKey.Volume to next.toString()))
            applyAudioNow(save)
        }
        JLog.i(TAG, "volume hotkey: $now -> $next (${if (gameHas) "this game" else "All games"})")
        pop("volume", InGamePopup.Kind.Volume, getString(R.string.ingame_volume_label), getString(R.string.ingame_percent, next),
            getString(if (gameHas) R.string.ingame_volume_this_game else R.string.ingame_volume_global), bar = next.toFloat() / com.joeysretro.joey64.audio.AudioSettings.VOLUME_TOP,
            barMark = 100f / com.joeysretro.joey64.audio.AudioSettings.VOLUME_TOP)
        return goesOn
    }

    /** Settings › Audio's Mute (All games), off or on. */
    private fun toggleMute() {
        val save = states?.saveName ?: return
        val store = com.joeysretro.joey64.audio.AudioStore(this)
        val muted = !store.forGame(save).on(com.joeysretro.joey64.audio.AudioKey.Mute)
        store.saveAll(store.all() + (com.joeysretro.joey64.audio.AudioKey.Mute to if (muted) "on" else "off"))
        applyAudioNow(save)
        JLog.i(TAG, "mute hotkey: ${if (muted) "sound off" else "sound on"}")
        pop("mute", InGamePopup.Kind.Mute, getString(R.string.ingame_mute_label), getString(if (muted) R.string.ingame_sound_off else R.string.ingame_sound_on),
            if (muted) getString(R.string.ingame_mute_stays_off) else "", off = muted)
    }

    /** parallel-RDP's Resolution in this play (Settings › Video's at the start, after the Duo's cap); null on GLideN64. */
    private var playUpscale: String? = null
        set(v) { if (v != field) speedMeter.cut(); field = v } // Auto's speed check counts the start's resolution only
    /** The resolution drawn when it isn't [playUpscale]: that one waits for its shaders, or didn't fit the memory. Shader's Auto goes by it. */
    private var lookUpscale: String? = null
    private val lookPoll = object : Runnable {
        override fun run() {
            if (destroyed) return
            val drawn = com.joeysretro.joey64.video.ResStep.drawn(NativeBridge.resolutionSettled())
            if (drawn == null) { fpsHandler.postDelayed(this, LOOK_POLL_MS); return }
            lookUpscale = drawn.option.takeIf { it != playUpscale }
            applyPicture()
            resolutionReady?.let { resolutionReady = null; it(drawn) }
        }
    }
    /** The Resolution pop-up for when the new one is drawn: with the step drawn, a lower one than asked for where the memory was short. */
    private var resolutionReady: ((com.joeysretro.joey64.video.ResStep) -> Unit)? = null

    /** The play's resolution was changed to [option] (the Upscale hotkeys, Game settings). */
    private fun upscaleChanged(option: String) {
        if (lookUpscale == null) lookUpscale = playUpscale
        playUpscale = option
        fpsHandler.removeCallbacks(lookPoll)
        fpsHandler.postDelayed(lookPoll, LOOK_POLL_MS) // Shader's Auto follows the resolution once it's drawn
        statsRenderer = "parallel-RDP ${upscaleLabel(option)}"
        stats?.renderer = statsRenderer
    }

    /** Resolution one step up or down for this play only: parallel-RDP reads it between frames; GLideN64 only at start. */
    private fun stepUpscale(step: Int) {
        val now = playUpscale
        if (!parallel || now == null) {
            pop("upscale", InGamePopup.Kind.Problem, getString(R.string.ingame_resolution_label), getString(R.string.ingame_resolution_cant_change), getString(R.string.ingame_resolution_gliden64))
            return
        }
        val steps = upscaleSteps()
        val at = com.joeysretro.joey64.video.ResStep.of(now) ?: com.joeysretro.joey64.video.ResStep.NATIVE
        // From a step that isn't in the list (a dev start's), the next one in the pressed direction.
        val i = if (step > 0) steps.indexOfFirst { it.samples > at.samples }.let { if (it < 0) steps.size else it } else steps.indexOfLast { it.samples < at.samples }
        if (i > steps.lastIndex) {
            // Steps above it that this GPU can't draw: said, with the one it stays at.
            val more = com.joeysretro.joey64.video.ResStep.ALL.last().samples > at.samples
            pop("upscale", InGamePopup.Kind.Resolution, getString(R.string.ingame_resolution_label), if (more) at.label else getString(R.string.ingame_resolution_highest),
                if (more) getString(if (driverStops) R.string.restop_highest_driver else R.string.restop_highest) else "")
            return
        }
        if (i < 0) { pop("upscale", InGamePopup.Kind.Resolution, getString(R.string.ingame_resolution_label), getString(R.string.ingame_resolution_lowest), ""); return }
        val next = steps[i].label
        NativeBridge.setOptionsLive(arrayOf(UPSCALE_KEY), arrayOf(steps[i].option))
        upscaleChanged(steps[i].option)
        val kept = com.joeysretro.joey64.video.VideoChoices.label(com.joeysretro.joey64.launcher.text.ContextWords(this), com.joeysretro.joey64.video.VideoKey.Resolution,
            videoAtStart[com.joeysretro.joey64.video.VideoKey.Resolution])
        JLog.i(TAG, "upscale hotkey: ${at.label} -> $next for this play")
        val native = getString(R.string.ingame_resolution_native)
        // Its shaders are built while the game goes on at the one before, for up to 8 s: until then it says so.
        pop("upscale", InGamePopup.Kind.Resolution, getString(R.string.ingame_resolution_label), steps[i].shown(native), getString(R.string.ingame_resolution_getting_ready), stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN)
        resolutionReady = { drawn ->
            statsRenderer = "parallel-RDP ${drawn.label}"
            stats?.renderer = statsRenderer
            pop("upscale", InGamePopup.Kind.Resolution, getString(R.string.ingame_resolution_label), drawn.shown(native), getString(R.string.ingame_resolution_this_play, kept))
        }
    }

    /** Stopped by the Pause hotkey: no menu, the pop-up stays until it's pressed again (or the menu's Resume). */
    @Volatile private var hotkeyPaused = false
    private fun togglePause() {
        if (menuOpen) return
        if (!hotkeyPaused && pauseHeldBack { if (!menuOpen && !hotkeyPaused) togglePause() }) return
        sessionMark(); hotkeyPaused = !hotkeyPaused
        if (hotkeyPaused) {
            NativeBridge.pause(true)
            setRumbling(0)
            releaseAll()
            touch?.letGo() // a Reset or Quit held since before doesn't go off over the paused game
            overlay?.show(InGamePopup("paused", InGamePopup.Kind.Paused, getString(R.string.ingame_paused_label), pausedLine(), "", stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN))
        } else {
            overlay?.hide("paused", waiting = true)
            if (resumed) { NativeBridge.pause(false); setRumbling(NativeBridge.rumble()) }
        }
        JLog.i(TAG, "pause hotkey: ${if (hotkeyPaused) "paused" else "going on"}")
        showActionsOn()
    }

    /** The Paused pop-up's line: how to go on (Pause has no button by default: then the pause menu's Resume), and Frame advance when it has one. */
    private fun pausedLine(): String {
        val pause = hotkeys.keys[HotkeyAction.Pause] != null
        // Short enough for the pop-up's one line.
        return getString(if (hotkeys.keys[HotkeyAction.FrameAdvance] == null) (if (pause) R.string.ingame_paused_press_pause else R.string.ingame_paused_resume)
            else if (pause) R.string.ingame_paused_pause_frame else R.string.ingame_paused_menu_frame)
    }

    /** Frame advance: running, it pauses (as Pause); paused by a hotkey, one more frame each press. */
    private fun frameAdvance() {
        if (menuOpen) return
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_frame_advance); return }
        if (!hotkeyPaused) { togglePause(); return }
        NativeBridge.stepFrame()
    }

    /** The Achievements hotkey opened the page (B goes back to the game). */
    private var achievementsDirect = false
    private fun openAchievementsHotkey() {
        if (menuOpen) return
        val ra = com.joeysretro.joey64.achievements.RaBridge
        if (ra.gameInfo() == "null" && ra.debugCache == null) {
            if (ra.account.value == null) pop("achievements", InGamePopup.Kind.NoAchievements, getString(R.string.ingame_ach_label), getString(R.string.ingame_ach_signed_out), getString(R.string.ingame_ach_sign_in))
            else pop("achievements", InGamePopup.Kind.NoAchievements, getString(R.string.ingame_ach_label), getString(R.string.ingame_ach_none), getString(R.string.ingame_ach_no_set))
            return
        }
        if (!openMenu(retry = { openAchievementsHotkey() })) return
        achievementsDirect = true
        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Achievements(toGame = true)
    }

    /** A D-pad that reports only a hat: its directions are the D-pad keys' hotkeys, pressed and let go as those. */
    private fun hotkeyHat(event: MotionEvent) {
        for ((code, down) in hats.moved(event.deviceId, event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))) {
            if (down && hotkeyHeld) train.cancelPrefix()
            axisKey(code, down)
        }
    }

    /** A trigger or D-pad direction of the controller in use went down or up by its axis. */
    private fun axisKey(code: Int, down: Boolean) {
        if (!down) { hotkeyPresses.take(hotkeyDevice, code)?.let { hotkeyUp(it) }; return }
        // Its key was there first (a pad that sends both), or no game is being played.
        if (hotkeyPresses[hotkeyDevice, code] != null || states == null || overlay == null || !mine || menuOpen || quitting) return
        val withButton = if (hotkeyHeld) hotkeys.actionFor(code, alone = false) else null
        (withButton ?: hotkeys.actionFor(code, alone = true))?.let { hotkeyDown(code, it, withButton = withButton != null, byAxis = true) }
    }

    private fun hotkeySave() {
        val st = states ?: return
        letGoHeld()
        if (savesOpts.increment) { saveIncrement(st) { }; return }
        stateHandler.post {
            val inUse = currentSlot()
            // A pinned slot is never saved over: the next empty one is the slot in use from then on.
            val pinned = st.pinned(inUse)
            val slot = if (pinned) st.nextEmpty(inUse) else inUse
            if (slot == null) {
                runOnUiThread { pop("state", InGamePopup.Kind.Problem, getString(R.string.ingame_save_state_label), getString(R.string.state_pinned_not_saved, slotName(inUse)),
                    getString(R.string.state_pinned_no_empty)) }
                return@post
            }
            val ok = stateAction("stateSave") { st.save(slot) }
            if (ok) savedThisPlay = true
            if (ok && pinned) setCurrentSlot(slot)
            runOnUiThread { popSaved(slot, ok, line = if (pinned) getString(R.string.state_is_pinned, slotName(inUse)) else null) }
        }
    }

    /**
     * Increment save state automatically (slotinc mockup 2026-12-14): the save goes to the slot after the newest,
     * which becomes the slot in use; past Save states to keep the oldest slots are deleted. The pop-up is the usual two
     * lines. [taken]: the moment is taken (the pause menu closes then).
     */
    private fun saveIncrement(st: GameStates, taken: () -> Unit) {
        stateHandler.post {
            // The slot in use and the pop-up before the save starts for the data folder, so a move there comes after both.
            val done = stateAction("stateSave") { st.saveNext(taken) { slot ->
                savedThisPlay = true
                setCurrentSlot(slot)
                runOnUiThread { popSaved(slot, true, twoLines = true) }
            } }
            if (done?.slot == null) {
                runOnUiThread {
                    pop("state", InGamePopup.Kind.Problem, getString(R.string.ingame_save_state_label),
                        getString(R.string.ingame_screenshot_not_saved), getString(R.string.ingame_log_details))
                }
                return@post
            }
            if (done.ok) st.trimLater(savesOpts.incrementKeep)
            else runOnUiThread { popSaved(done.slot, false, twoLines = true) }
        }
    }

    private fun hotkeyLoad() {
        val st = states ?: return
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_load); return }
        letGoHeld()
        stateHandler.post {
            // Read here: a save asked for just before may still be giving the slot in use its number.
            val slot = currentSlot()
            val savedAt = st.savedAt(slot)
            if (savedAt == null) { runOnUiThread { popEmpty(slot) }; return@post }
            val ok = stateAction("stateLoad") { st.load(slot, undoable = true) }
            if (ok) loadedThisPlay = true
            if (!ok && tellMissingDisk(st)) return@post
            runOnUiThread { popLoaded(slot, ok, savedAt) }
        }
    }

    // ---- Undo load state / Undo save state (mockup 2026-11-08, scratchpad build_undo.py) ----

    /** Whether a load / save by hand happened this play, for Nothing to undo's line. */
    @Volatile private var loadedThisPlay = false
    @Volatile private var savedThisPlay = false

    private fun hotkeyUndoLoad() {
        val st = states ?: return
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_undo_load); return }
        letGoHeld()
        stateHandler.post {
            val slot = st.undoLoad()
            runOnUiThread {
                if (slot != null) pop("state", InGamePopup.Kind.Undo, getString(R.string.ingame_undo_load_label), getString(R.string.ingame_undo_load_back, slotName(slot).lowercase()), "")
                else pop("state", InGamePopup.Kind.Undo, getString(R.string.ingame_undo_load_label), getString(R.string.ingame_nothing_to_undo),
                    getString(if (loadedThisPlay) R.string.ingame_already_undone else R.string.ingame_undo_load_none), answer = true)
            }
        }
    }

    private fun hotkeyUndoSave() {
        val st = states ?: return
        stateHandler.post {
            val u = st.undoSave()
            runOnUiThread {
                if (u != null) pop("state", InGamePopup.Kind.Undo, getString(R.string.ingame_undo_save_label),
                    u.savedAt?.let { getString(R.string.ingame_undo_save_back, slotName(u.slot), slotDate(it)) } ?: getString(R.string.ingame_undo_save_empty, slotName(u.slot)), "")
                else pop("state", InGamePopup.Kind.Undo, getString(R.string.ingame_undo_save_label), getString(R.string.ingame_nothing_to_undo),
                    getString(if (savedThisPlay) R.string.ingame_already_undone else R.string.ingame_undo_save_none), answer = true)
            }
        }
    }

    // ---- Turbo (mockup 2026-11-08, scratchpad build_turbo.py) ----

    /** The Turbo hotkey's switch, for this play only: the next game starts with it on. */
    private var turboOn = true

    /** Each player's turbo buttons and speed to the host (a button held by a tap doesn't repeat). */
    private fun applyTurbo() {
        for (i in 0..3) {
            val s = players[i].setup
            NativeBridge.setTurbo(i, if (i == 2 && train.active) 0 else com.joeysretro.joey64.controls.turboMask(s.turbo, s.latch), s.turboSpeed)
        }
        NativeBridge.setTurboOn(turboOn)
    }

    private fun toggleTurbo() {
        val all = (0..3).filter { controls.players[it].device != DeviceChoice.None }
            .flatMap { players[it].setup.let { s -> s.turbo - s.latch } }.toSet()
        if (all.isEmpty()) { pop("turbo", InGamePopup.Kind.Turbo, "", getString(R.string.ingame_turbo_none), getString(R.string.ingame_turbo_none_line), answer = true); return }
        turboOn = !turboOn
        NativeBridge.setTurboOn(turboOn)
        JLog.i(TAG, "turbo " + if (turboOn) "on" else "off")
        showActionsOn()
        if (turboOn) pop("turbo", InGamePopup.Kind.Turbo, "", getString(R.string.ingame_turbo_on), com.joeysretro.joey64.controls.turboNames(com.joeysretro.joey64.launcher.text.ContextWords(this), all))
        else pop("turbo", InGamePopup.Kind.TurboOff, "", getString(R.string.ingame_turbo_off),
            resources.getQuantityString(R.plurals.ingame_turbo_press_normally, all.size, com.joeysretro.joey64.controls.turboNames(com.joeysretro.joey64.launcher.text.ContextWords(this), all, and = true)))
    }

    // ---- Swap D-pad (2026-11-13) ----

    /** The Swap D-pad hotkey's switch, for this play only: the next game starts with the D-pad as set in Controls. */
    private var dpadSwapped = false

    private fun applyDPadSwap() { for (i in 0..3) players[i].dpadSwapped = dpadSwapped }

    private fun swapDPad() {
        val who = (0..3).filter { controls.players[it].device != DeviceChoice.None && players[it].setup.stick.usesDPad }
        if (who.isEmpty()) { pop("dpadswap", InGamePopup.Kind.DPadSwap, "", getString(R.string.ingame_dpad_is_n64), getString(R.string.ingame_dpad_no_stick), answer = true); return }
        dpadSwapped = !dpadSwapped
        // Let go first, so a direction held across the swap doesn't stay pressed on the other side.
        for (i in who) players[i].release()
        applyDPadSwap()
        for (i in who) push(i)
        JLog.i(TAG, "swap D-pad: " + if (dpadSwapped) "N64 D-pad" else "stick")
        showActionsOn()
        if (dpadSwapped) pop("dpadswap", InGamePopup.Kind.DPadSwap, "", getString(R.string.ingame_dpad_n64), getString(R.string.ingame_dpad_again_stick))
        else pop("dpadswap", InGamePopup.Kind.DPadSwap, "", getString(R.string.ingame_dpad_stick), getString(R.string.ingame_dpad_again_n64))
    }

    private fun stepSlot(by: Int) {
        val st = states ?: return
        val from = currentSlot()
        stateHandler.post {
            // Slots 1-10, and on to the newest past 10 when Increment save state automatically made some (2026-12-14).
            val top = maxOf(StateSlots.COUNT, st.usedSlots().lastOrNull() ?: 0, from)
            val slot = (from - 1 + by).mod(top) + 1
            val savedAt = st.savedAt(slot)
            runOnUiThread {
                setCurrentSlot(slot)
                pop("state", InGamePopup.Kind.Slot, getString(R.string.ingame_save_state_label), slotName(slot),
                    savedAt?.let { getString(R.string.ingame_saved_at, slotDate(it)) } ?: getString(R.string.ingame_slot_empty))
            }
        }
    }

    private fun hotkeyScreenshot() {
        val st = states ?: return
        stateHandler.post {
            val name = st.screenshot()
            runOnUiThread {
                if (name != null) pop("screenshot", InGamePopup.Kind.Screenshot, getString(R.string.ingame_screenshot_label), getString(R.string.ingame_screenshot_saved), getString(R.string.ingame_screenshot_folder))
                else noSpace(com.joeysretro.joey64.saves.NoSpace.What.Screenshot, st.failedNeed) { pop("screenshot", InGamePopup.Kind.Problem, getString(R.string.ingame_screenshot_label), getString(R.string.ingame_screenshot_not_saved), getString(R.string.ingame_log_details)) }
            }
        }
    }

    /** The console's reset button, between frames. On the state thread. */
    private fun resetNow(): Boolean {
        val ok = NativeBridge.resetGame(STATE_TIMEOUT_MS)
        if (!ok) JLog.e(TAG, "reset wasn't served")
        return ok
    }

    private fun slotDate(at: Long) = com.joeysretro.joey64.launcher.ingame.SlotDates.label(com.joeysretro.joey64.launcher.text.ContextWords(this), at, System.currentTimeMillis())

    // Every state pop-up (slot, saved, loaded, empty) has the key "state": the newest takes the place
    // of the one showing, so "Slot 3 saved" doesn't wait behind "Slot 3, Empty".
    /**
     * The first game on a device with no sticks (stickless mockup 2026-11-13, screen 7): what the D-pad and the
     * hold button do, top left for 8 s, once on this device, when player 1 plays on the stickless setup.
     */
    private fun noSticksNote() {
        val p = controls.players[0]
        val hold = p.cHold ?: return
        if (p.device != DeviceChoice.BuiltIn || !p.stick.usesDPad || !PadDevices.noSticks(PadDevices.builtIn())) return
        val prefs = getSharedPreferences("device", MODE_PRIVATE)
        if (prefs.getBoolean("nosticks_note", false)) return
        prefs.edit().putBoolean("nosticks_note", true).apply()
        val words = com.joeysretro.joey64.launcher.text.ContextWords(this)
        val h = com.joeysretro.joey64.controls.InputNames.key(words, hold.code, null)
        val keys = com.joeysretro.joey64.controls.N64Button.C.mapNotNull { (p.buttons[it] as? com.joeysretro.joey64.controls.PadInput.Key)?.code }
            .map { com.joeysretro.joey64.controls.InputNames.key(words, it, null) }.sorted().joinToString(" ")
        // The shared pop-up's lines: the title in gold, then the words (the name line is one line long).
        val pp = InGamePopup("nosticks", InGamePopup.Kind.NoSticks, getString(R.string.ingame_nosticks_title), getString(R.string.ingame_nosticks_dpad),
            getString(R.string.ingame_nosticks_line, h, keys), stayMs = 8_000)
        overlay?.show(pp) ?: earlyPops.add(pp)
    }

    /** [answer]: it answers a press with nothing done (Nothing to undo), shown with its On screen switch off. */
    private fun pop(key: String, kind: InGamePopup.Kind, label: String, name: String, line: String, bar: Float? = null, answer: Boolean = false, off: Boolean = false, barMark: Float? = null, stayMs: Long? = null) {
        if (destroyed) return
        // Settings › On screen › Pop-ups: read in GameOverlay.show (OnScreen.shows), and here for the ones held until it's up.
        val p = InGamePopup(key, kind, label, name, line, bar = bar, answer = answer, off = off, barMark = barMark, stayMs = stayMs)
        if (!onScreen.shows(p)) return
        // Before the game is up (a RetroArch preset that didn't load at start): shown once the overlay is there.
        overlay?.show(p) ?: earlyPops.add(p)
    }

    private val earlyPops = ArrayList<InGamePopup>()

    private fun popSaved(slot: Int, ok: Boolean, twoLines: Boolean = false, need: Long = states?.failedNeed ?: 0, line: String? = null) {
        // Increment save state automatically: two lines, without the game's name (slotinc mockup 2026-12-14).
        if (ok) pop("state", InGamePopup.Kind.Saved, getString(R.string.ingame_save_state_label), getString(R.string.ingame_state_saved, slotName(slot)), line ?: if (twoLines) "" else overlay?.title ?: "")
        else noSpace(com.joeysretro.joey64.saves.NoSpace.What.State, need, slotName(slot)) {
            pop("state", InGamePopup.Kind.Problem, getString(R.string.ingame_save_state_label), getString(R.string.ingame_state_not_saved, slotName(slot)), getString(R.string.ingame_log_details))
        }
    }

    /** Saved, and waiting in Joey64: the data folder can't be reached. */
    private fun popKept(slot: Int) = pop("state", InGamePopup.Kind.Saved, getString(R.string.ingame_save_state_label),
        getString(R.string.data_lost_state_kept, slotName(slot)), getString(R.string.data_lost_state_kept_line))

    private fun popLoaded(slot: Int, ok: Boolean, savedAt: Long?) {
        if (ok) pop("state", InGamePopup.Kind.Loaded, getString(R.string.ingame_load_state_label), getString(R.string.ingame_state_loaded, slotName(slot)),
            savedAt?.let { getString(R.string.ingame_saved_at, slotDate(it)) } ?: "")
        else pop("state", InGamePopup.Kind.Problem, getString(R.string.ingame_load_state_label), getString(R.string.ingame_didnt_load, slotName(slot)), getString(R.string.ingame_log_details))
    }

    private fun popEmpty(slot: Int) =
        pop("state", InGamePopup.Kind.Problem, getString(R.string.ingame_load_state_label), getString(R.string.ingame_state_empty, slotName(slot)), getString(R.string.ingame_state_nothing_loaded))

    private fun popReset(ok: Boolean) {
        if (ok) pop("reset", InGamePopup.Kind.Reset, getString(R.string.ingame_reset_label), getString(R.string.ingame_reset_done), overlay?.title ?: "")
        else pop("reset", InGamePopup.Kind.Problem, getString(R.string.ingame_reset_label), getString(R.string.ingame_reset_failed), getString(R.string.ingame_log_details))
    }

    /** Back opens the pause menu over the paused game (Back again, or B, resumes). */
    @Deprecated("Activity's own Back, kept for the controller's Back key")
    override fun onBackPressed() {
        if (states == null || overlay == null || !mine) { @Suppress("DEPRECATION") super.onBackPressed(); return }
        if (quitting || menuOpen) return
        openMenu()
    }

    /**
     * RetroAchievements' pause limit in Hardcore (rc_client_can_pause; 2026-11-04: a pause asked for too soon
     * is held until it's allowed, with no message). True: held, [retry] runs once the frames have run.
     */
    private fun pauseHeldBack(retry: () -> Unit): Boolean {
        if (!com.joeysretro.joey64.achievements.RaHardcore.on()) return false
        val wait = com.joeysretro.joey64.achievements.RaBridge.pauseWait()
        if (wait <= 0) return false
        if (pauseHeld != null) return true
        JLog.i(TAG, "Hardcore: pause held for $wait frames")
        val r = Runnable { pauseHeld = null; if (!destroyed && !pauseHeldBack(retry)) retry() }
        pauseHeld = r
        // Those frames counted as the host runs them (HostEvents Frame), not guessed as 17 ms each; 10 s at most, for
        // a game that stops running frames (then rc_client is asked again).
        val until = NativeBridge.hostEvent(NativeBridge.EVENT_FRAME) + wait
        pauseHoldThread.execute { NativeBridge.waitHostEvent(NativeBridge.EVENT_FRAME, until, 10_000); fpsHandler.post(r) }
        return true
    }
    private var pauseHeld: Runnable? = null
    /** One thread for every held pause (audit 0.2.9 low: a game that stopped running frames started a new one each 10 s). */
    private val pauseHoldLazy = lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "joey64-pausehold").apply { isDaemon = true } } }
    private val pauseHoldThread by pauseHoldLazy

    /**
     * Quit to library: the game is paused, the auto slot written (Continue starts from it) and the
     * recovery state dropped, then the screen closes.
     */
    // ---- Netplay in game (mockup 2026-11-10, scratchpad build_netplay3.py / netplay3_mock.png) ----
    // The room is read four times a second while the game is in one (dev env N64_NETPLAY / N64_NETPLAY_SERVE until the
    // Play together screens). Screens: (1) another player paused, (2) the pauser's menu line (PauseScreens), (3) waiting for a
    // slow player, (5) out of step, (6) a hotkey that waits until you leave; the player-left popup (2026-11-05).
    // Room lost (4) is the library's (GameStartFailed.netEnded).
    @Volatile private var net = com.joeysretro.joey64.netplay.NetInfo.OFF
    /** This device's player (1-4), 0 until known. */
    private var netMe = 0
    /** The room's figures for this play's report (Send reports): see reports/NetStats. */
    private val netStats = com.joeysretro.joey64.reports.NetStats()
    private var netStatsPolls = 0
    /** Out of step shows once a play; players who left are said once. */
    private var netOutShown = false
    private var netLeftSaid = 0
    /** The player the Waiting pop-up names, 0 for none. */
    private var netWaitShown = 0
    /** The room's players (names, pings), and every name seen this play (a player who left isn't listed any more). */
    private var netPlayers = emptyList<com.joeysretro.joey64.netplay.NetPlayer>()
    private val netNames = HashMap<Int, String>()
    private var netChip: com.joeysretro.joey64.netplay.NetChip? = null
    /** Theme is OLED black, for the chip; null until read, and the chip waits for it. */
    private var netChipOled: Boolean? = null
    private fun netName(p: Int) = netNames[p]

    private val netWatch = object : Runnable {
        override fun run() {
            if (destroyed || isFinishing) return
            val n = com.joeysretro.joey64.netplay.NetInfo.of(NativeBridge.netplayInfo())
            net = n
            if (n.inRoom && netMe == 0) {
                netMe = com.joeysretro.joey64.netplay.NetplayWords.myPlayer(n.hosting, android.system.Os.getenv("N64_NETPLAY"), n.me)
                if (netMe != 0) JLog.i(TAG, "netplay: in the room as player $netMe" + if (n.hosting) " (hosting)" else "")
            }
            netPlayers = if (n.inRoom) com.joeysretro.joey64.netplay.NetPlayers.parse(NativeBridge.netplayPlayers()) else emptyList()
            for (p in netPlayers) netNames[p.player] = p.name
            // Reports: the room's figures go with the session every 2 s, and the names seen so the log excerpt can
            // leave them out (ReportJson.session never sends them).
            if (n.inRoom) {
                netStats.sample(n, netPlayers, android.os.SystemClock.elapsedRealtime())
                if (netStatsPolls++ % 8 == 0) session?.let { s ->
                    netStats.json()?.let { s.put("netplay", it) }
                    s.put("maskNames", org.json.JSONArray(netNames.values.toList()))
                }
            }
            if (n.inRoom && !quitting) netShow(n)
            // The players chip, top right; at the bottom right when the stats are top right.
            if (netChip == null && netPlayers.isNotEmpty()) {
                netChip = com.joeysretro.joey64.netplay.NetChip(this@MainActivity, windowManager)
                uiScope.launch {
                    com.joeysretro.joey64.launcher.settings.SettingsStore(this@MainActivity).settings.catch { netChipOled = false }
                        .collect { netChipOled = it.theme == com.joeysretro.joey64.launcher.theme.ThemeChoice.Oled }
                }
            }
            netChip?.show(if (quitting || netChipOled == null) emptyList() else netPlayers,
                onScreen.stats != com.joeysretro.joey64.onscreen.StatsMode.Off && onScreen.corner.top && !onScreen.corner.left,
                oled = netChipOled == true)
            fpsHandler.postDelayed(this, NET_POLL_MS)
        }
    }

    private fun netShow(n: com.joeysretro.joey64.netplay.NetInfo) {
        val o = overlay ?: return
        val w = com.joeysretro.joey64.netplay.NetplayWords
        // (5) Out of step: over the paused game (pausing tells the room, so everyone stops), once a play.
        if (n.outOfStep && !netOutShown) {
            netOutShown = true
            JLog.i(TAG, "netplay: the games are out of step, asking")
            if (!menuOpen) openMenu()
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetOutOfStep(n.hosting)
            return
        }
        // Player left: the game paused for everyone while the popup is up.
        val newLeft = n.left and netLeftSaid.inv()
        if (newLeft != 0) {
            netLeftSaid = netLeftSaid or n.left
            val p = n.playersIn(newLeft).first()
            // Player 1 is the host: its room closes with it, so there's nothing to carry on in. Back to the library,
            // which says "The host closed the room" (2026-11-12).
            if (p == 1 && !n.hosting && netMe != 1) {
                JLog.i(TAG, "netplay: the host closed the room, back to the library")
                netStats.end = "hostclosed"
                intent?.takeIf { launcherString(EXTRA_MD5) != null }?.let { com.joeysretro.joey64.launcher.GameStartFailed.netEnded(it, 8) }
                quitToLibrary()
                return
            }
            JLog.i(TAG, "netplay: player $p left, asking")
            if (!menuOpen) openMenu()
            if (o.screen !is com.joeysretro.joey64.launcher.ingame.PauseScreen.NetOutOfStep) o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetLeft(p, netName(p))
            return
        }
        // (1) Another player's menu has the game stopped: shown while it's open, unless this player's own menu is.
        val other = n.pausedBy != 0 && n.pausedBy != netMe
        val scr = o.screen
        if (other && !menuOpen && (scr == null || (scr is com.joeysretro.joey64.launcher.ingame.PauseScreen.NetPaused && (scr.player != n.pausedBy || scr.name != netName(n.pausedBy))))) {
            if (scr == null) JLog.i(TAG, "netplay: player ${n.pausedBy} paused the game")
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetPaused(n.pausedBy, netName(n.pausedBy))
            touch?.setActive(false)
        } else if (!other && scr is com.joeysretro.joey64.launcher.ingame.PauseScreen.NetPaused) {
            JLog.i(TAG, "netplay: player ${scr.player} is back")
            o.screen = null
            touch?.setActive(touchActive())
        }
        // (3) Waiting for a slow player (the core says so after a second's wait), while nobody has paused.
        val waitFor = if (n.pausedBy == 0 && n.waitingFor != netMe) n.waitingFor else 0
        if (waitFor != netWaitShown) {
            netWaitShown = waitFor
            if (waitFor == 0) o.hide("npwait")
            else o.show(InGamePopup("npwait", InGamePopup.Kind.NetWait, getString(R.string.ingame_netplay_label), w.waitingTitle(com.joeysretro.joey64.launcher.text.ContextWords(this), waitFor),
                w.slowLine(com.joeysretro.joey64.launcher.text.ContextWords(this), waitFor, netName(waitFor)),
                stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN))
        }
    }

    /** (6) In a room, a hotkey for something that changes the game's course says it waits until you leave (3 s). True if it's blocked. */
    private fun netBlocked(action: HotkeyAction): Boolean {
        if (!net.inRoom && !roomPlay) return false
        val line = com.joeysretro.joey64.netplay.NetplayWords.blockedLine(action) ?: return false
        JLog.i(TAG, "netplay: ${action.name} refused in a room")
        overlay?.show(InGamePopup("npblock", InGamePopup.Kind.NetBlocked, getString(R.string.ingame_netplay_label),
            com.joeysretro.joey64.netplay.NetplayWords.blocked(com.joeysretro.joey64.launcher.text.ContextWords(this)), getString(line), stayMs = NET_BLOCKED_MS))
        return true
    }

    /**
     * Quit from Preparing graphics (prepquit mockup B, 2026-12-11): the game hasn't drawn a frame, so no quit save (it would
     * replace the auto save state with a game that never ran) and the recovery state stays as it was. The core stops
     * waiting first so the thread can end.
     */
    private fun quitWhilePreparing() {
        if (quitting) return
        letGoToQuit()
        quitting = true
        keepRecovery = true
        prepSkipped = true
        NativeBridge.corePrepareSkip()
        NativeBridge.pause(true)
        releaseAll()
        stateHandler.removeCallbacks(recoveryTick)
        overlay?.screen = null
        JLog.i(TAG, "Preparing graphics: quit, nothing saved")
        if (hotkeys.quitTo == QuitTo.Exit) finishAffinity() else finish()
    }

    /** What's held ends before quitting: its release isn't heard after that, and a held volume would go on through the quit save. */
    private fun letGoToQuit() { touch?.letGo(); volumeKey(0, false); rewindRelease(); gameSharkRelease() }

    private fun quitToLibrary() {
        val st = states ?: run { finish(); return }
        if (quitting) return
        letGoToQuit()
        quitting = true
        NativeBridge.pause(true)
        releaseAll()
        stateHandler.removeCallbacks(recoveryTick)
        stateHandler.post {
            val stuckMs = NativeBridge.coreStuckMs()
            takeLastPicture(1000)
            val shot = if (roomPlay) null.also { keepRecovery = true; JLog.i(TAG, "states: a netplay room, no quit save") }
                else if (stuckMs > STUCK_MS) null.also {
                    // Its state can't be taken (that waits 10 s for the next frame, which never comes) and the recovery
                    // state from before is the last good moment: kept, so the library offers it.
                    keepRecovery = true
                    JLog.e(TAG, "states: the core has been in one frame for $stuckMs ms: no quit save, the recovery state is kept")
                }
                else if (freezeCheck?.frozen == true) null.also {
                    // Sure the game locked up (FROZEN in the log): Continue would resume into the freeze. The Auto save
                    // states stay as they were and the recovery state from before the freeze is kept, so the library offers it.
                    keepRecovery = true
                    JLog.e(TAG, "states: the game is frozen (FROZEN above): no quit save, the Auto save states and the recovery state are kept")
                }
                else if (startLoadFailed) null.also { JLog.e(TAG, "states: the state asked for at start didn't load, so the auto slot is kept as it was") }
                else if (!savesOpts.saveOnQuit) null.also { JLog.i(TAG, "states: Save on quit is off, no quit save written") }
                else st.takeQuit()
            // It got stuck in the meantime (takeQuit waited for a frame that never came): the recovery state is all there is.
            val stuckNow = shot == null && stuckMs <= STUCK_MS && NativeBridge.coreStuckMs() > STUCK_MS
            if (stuckNow) { keepRecovery = true; JLog.e(TAG, "states: the core is stuck: no quit save, the recovery state is kept") }
            if (shot != null) {
                // Written once the library is back (2026-11-13: 8 s on
                // the Thor's SD card, all of it this write; taking it is 0.15 s). The recovery state stays until the
                // quit save is in, so a write that doesn't finish loses nothing; the next game's start waits for it.
                keepRecovery = true
                val keep = savesOpts.quitSaves
                GameStates.writeLater(st.saveName) { if (st.writeQuit(shot, keep)) st.endRecovery() }
            } else if (stuckMs <= STUCK_MS && !stuckNow && !leftInDriver && !roomPlay && freezeCheck?.frozen != true) st.endRecovery()
            recent?.let { RecentlyPlayed.record(this, it.copy(lastPlayed = System.currentTimeMillis())) }
            // Quit to: the library (or the frontend that started the game), or out of Joey64 altogether:
            // every screen of ours in this task closes, so Android shows the frontend or home screen.
            runOnUiThread { if (hotkeys.quitTo == QuitTo.Exit) finishAffinity() else finish() }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
        if (!mine) return
        ownW = w; ownH = h
        if (!gameReady) return
        if (started && touch != null && !portraitAtTop) NativeBridge.setPortraitTop(portraitTopFor(touchSettings))
        // The panel follows the native edge. Repeated size events must not restart its artwork.
        if (portraitEnabled) window.decorView.post { syncPortrait() }
        if (gameDisplay?.on == null) surfaceSize(holder, w, h)
    }

    private fun surfaceSize(holder: SurfaceHolder, w: Int, h: Int) {
        surfaceW = w; surfaceH = h
        swapStall.reset()
        presentHang.reset()
        updateSafeArea()
        NativeBridge.surfaceResized(w, h)
        if (started) NativeBridge.showAgain()
        voteFrameRate(holder)
    }

    private var votedHolder: SurfaceHolder? = null
    private var votedHz = 0f
    /**
     * Tells SurfaceFlinger the game surface's own rate (the game's refresh, else 60). Without a vote Android 14 lowers
     * a layer that presents ~30 distinct frames a second to a 30 Hz render rate (GNL: activeMode 30.00 Hz (60.00 Hz),
     * FrameRateOverrides none): GoldenEye 51 -> 42 fps and poll->display 65 -> 118 ms, 12-10. N64_FRAME_RATE_VOTE=0 off.
     */
    private fun voteFrameRate(holder: SurfaceHolder? = votedHolder) {
        if (holder == null || Build.VERSION.SDK_INT < 30 || android.system.Os.getenv("N64_FRAME_RATE_VOTE") == "0") return
        val game = if (started) NativeBridge.contentFps().takeIf { it in 20.0..120.0 } else null
        val hz = voteRate((game ?: 60.0).toFloat())
        if (holder === votedHolder && hz == votedHz) return
        try {
            holder.surface.setFrameRate(hz, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            votedHolder = holder; votedHz = hz
            JLog.i(TAG, "frame rate vote: %.2f Hz (fixed source)".format(hz))
        } catch (e: Exception) { JLog.e(TAG, "frame rate vote failed: $e") }
    }
    /**
     * The rate to vote: the fastest mode at the current size that is a whole multiple of the game's rate (a 120 Hz mode
     * for a 60 fps game), else the game's own rate. A vote of the game's 60 on a 120 Hz screen let SurfaceFlinger drop the
     * whole panel to 60 Hz on the RG477M (120.5 -> 60.5 Hz) and the RG 47G1 (119.7 -> 59.9), so Auto's 120 Hz pacing never
     * ran there and the 60 Hz adaptive lead did (2026-12-17); the Odin 3 and RG 476H stayed at 120. A 60 Hz screen still
     * votes 60, which is what kept the GammaOS Next Lite off a 30 Hz render rate. `N64_FRAME_RATE_VOTE=game` (dev) votes
     * the game's rate as before.
     */
    private fun voteRate(game: Float): Float {
        if (devString("env")?.contains("N64_FRAME_RATE_VOTE=game") == true) return game
        @Suppress("DEPRECATION") val d = gameDisplay?.on ?: windowManager.defaultDisplay ?: return game
        val now = d.mode
        val multiple = d.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .map { it.refreshRate }
            .filter { r -> val k = Math.round(r / game); k >= 1 && kotlin.math.abs(r - game * k) < 1f }
            .maxOrNull()
        return multiple ?: game
    }
    // The vote belongs to the surface's layer, which is new when the surface comes back (Home and back): vote again then.
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopPortrait()
        ownHolder = null
        if (!gameReady) { ownW = 0; ownH = 0; return }
        if (gameDisplay?.on == null) surfaceGone()
    }

    private fun surfaceGone() { surfaceUp = false; swapStall.reset(); presentHang.reset(); votedHolder = null; if (mine) NativeBridge.setSurface(null) }

    // The game on another screen (video/GameDisplay).
    private var gameDisplay: com.joeysretro.joey64.video.GameDisplay? = null

    /** Settings › Video › Screens, for this play's start. A TV itself has no other screen. */
    private fun startOtherScreen() {
        if (com.joeysretro.joey64.launcher.layout.Tv.isTv(this)) return
        gameDisplay = com.joeysretro.joey64.video.GameDisplay(this, gameDisplayHost).also {
            it.want = devString("screen")?.let { s -> com.joeysretro.joey64.video.ScreenWants.dev(s) } ?: com.joeysretro.joey64.video.ScreenWants.of(video)
            it.front(resumed)
        }
    }

    /** The window the game has on another screen while it is up, for the pop-ups, the menu and the stats. */
    private var otherWindow: com.joeysretro.joey64.video.OtherWindow? = null

    private fun onTv() = otherWindow?.builtIn == false

    private fun newOverlay() = GameOverlay(this, pauseActions).also {
        it.menuThere = { com.joeysretro.joey64.video.OtherScreen.menuThere(away = otherWindow != null, tv = onTv(), touch = lastPress == Press.Touch, farPad = lastPress == Press.FarPad,
            pad = lastPad, players = farPlayers(), about = goingPad ?: newPadShown?.first) }
        it.otherScreen(otherWindow)
        it.noteAway(gameDisplay?.on != null && touch?.inUse != true)
        it.noteGone = ::placeOwnPage
    }

    /** What the player pressed last: the device's own controls, a controller that isn't part of it, or the touchscreen. */
    private enum class Press { Own, FarPad, Touch }
    private var lastPress = Press.Own
    /** The controller of the last press, for one that goes ([padGone]). */
    private var lastPad = com.joeysretro.joey64.video.OtherScreen.NOBODY
    /** The controller that is going, while [padWent] puts its card up. */
    private var goingPad: Int? = null
    /** The id of the controller [d], [OtherScreen.OWN] for the device's own controls, null for no controller. */
    private fun pressedOn(d: InputDevice?): Int? {
        if (d == null) return null
        // A button of the device beside its pad (Back on some): not a finger. Android's own Back gesture comes from no real device.
        if (!PadDevices.isPad(d)) { if (lastPress == Press.Touch && !d.isVirtual) lastPress = Press.Own; return null }
        val own = PadDevices.isBuiltIn(d)
        lastPress = if (own) Press.Own else Press.FarPad
        lastPad = d.id
        return if (own) com.joeysretro.joey64.video.OtherScreen.OWN else d.id
    }
    /** Input for the game itself, by a finger or a player's controller: the stats go where it is played ([followStats]). */
    private fun playedBy(id: Int?) {
        gameBy = id ?: return
        statsPlace.press(id != com.joeysretro.joey64.video.OtherScreen.OWN, android.os.SystemClock.uptimeMillis()); followStats()
    }

    /** The connected controllers that aren't part of the device and have a player; one left out (-1) has none. */
    private fun farPlayers(): List<Int> = PadDevices.pads().filter { !PadDevices.isBuiltIn(it) && (playerOfDevice[it.id] ?: -1) >= 0 }.map { it.id }
    /** What played the game itself last, not its menus. */
    private var gameBy = com.joeysretro.joey64.video.OtherScreen.NOBODY

    private var portraitReserved = false
    private val portraitAtTop get() = portraitReserved || portraitPage?.placed == true

    private var portraitPage: com.joeysretro.joey64.video.PortraitPage? = null
    private val portraitEnabled get() = com.joeysretro.joey64.video.OtherScreen.PAGES &&
        video.on(com.joeysretro.joey64.video.VideoKey.PortraitPage)

    private fun canUsePortrait(starting: Boolean = false): Boolean {
        val display = gameDisplay ?: return false
        val decor = window.decorView
        return com.joeysretro.joey64.video.PortraitLayout.wanted(
            portraitEnabled,
            !display.hasOtherScreen && !display.pageWanted && display.on == null && gamePage == null,
            resumed, (started || starting) && ownHolder != null && decor.isAttachedToWindow,
            quitting || destroyed, decor.width, decor.height
        ) && video[com.joeysretro.joey64.video.VideoKey.Aspect] != "stretch" &&
            com.joeysretro.joey64.companion.GamePage.may(true, gameLoaded || starting, roomPlay,
                com.joeysretro.joey64.achievements.RaHardcore.on(), RomFiles.isDiskName(startRom ?: return false))
    }

    private fun stopPortrait() {
        portraitPage?.close()
        portraitPage = null
        if (portraitReserved) placePortrait(false)
    }

    private fun syncPortrait() {
        if (!canUsePortrait()) { stopPortrait(); return }
        if (portraitPage != null) return
        portraitPage = com.joeysretro.joey64.video.PortraitPage(this, startRom ?: return,
            { canUsePortrait() }, { pageLoadingState }, { video.on(com.joeysretro.joey64.video.VideoKey.Hints) }, portraitReserved, { touch?.let { touchSettings } }, ::placePortrait) {
            // Both panels share a window token. The page can finish loading after the buttons.
            touch?.takeIf { it.showing }?.raise()
            overlay?.raisePopups()
        }
    }

    private fun placePortrait(on: Boolean) {
        portraitReserved = false
        if (!on) portraitPage = null
        NativeBridge.setPortraitTop(if (on) 0 else if (touch == null) -1 else portraitTopFor(touchSettings))
        updateSafeArea()
        if (started && !destroyed && !quitting) NativeBridge.showAgain()
    }

    private val gameDisplayHost = object : com.joeysretro.joey64.video.GameDisplay.Host {
        override fun gameMoved(holder: SurfaceHolder, display: android.view.Display, window: android.view.Window, builtIn: Boolean) {
            if (!mine) return
            if (ownHolder != null) NativeBridge.surfaceBlack() // or the last picture stays up on the screen it leaves
            moveHdr(away = true, tv = window.takeUnless { builtIn }, display = display)
            placeForTouch()
            surfaceIs(holder)
            applyVideoDisplay() // no black frames there
            paceDeadline.other = display
            gameAway(true)
            overlay?.noteAway(touch?.inUse != true)
        }
        override fun modeChanged(display: android.view.Display) {
            val tv = hdrTv ?: return
            if (!mine || !parallel || !display.isValid || Hdr.readTv(display, tvPick) == hdrRoute?.screen) return
            moveHdr(away = true, tv = tv, display = display)
            NativeBridge.showAgain()
        }
        override fun gameMovedSize(holder: SurfaceHolder, w: Int, h: Int) { if (mine) surfaceSize(holder, w, h) }
        override fun windowsOn(w: com.joeysretro.joey64.video.OtherWindow?) {
            otherWindow = w
            val far = farPlayers()
            statsPlace.reset(com.joeysretro.joey64.video.OtherScreen.farPlays(gameBy, far), far.isNotEmpty(), android.os.SystemClock.uptimeMillis()); statsRefused = null
            overlay?.otherScreen(w)
            if (stats != null && !destroyed) makeStats()
        }
        override fun gameScreenLost() {
            if (!mine || quitting || destroyed) return
            JLog.i(TAG, "the other screen is gone: the game is back here, paused")
            // Or once it can: the game still loads, or a save or load picked in the menu runs behind it.
            lostPause.lost(menuThere = menuOpen && overlay?.screen != null)
            pauseIfLost()
        }
        override fun connected(d: android.view.Display) {
            if (!com.joeysretro.joey64.video.OtherScreen.builtIn(d)) com.joeysretro.joey64.video.OtherScreen.noteTv(this@MainActivity)
        }
        override fun gameCameBack() {
            if (!mine) return // another game screen has the window now
            overlay?.noteAway(false)
            gameAway(false)
            surfaceGone()
            paceDeadline.other = null
            moveHdr(away = false)
            placeForTouch()
            applyVideoDisplay()
            val h = ownHolder ?: return // the game screen's surface comes later (surfaceCreated)
            surfaceIs(h)
            if (ownW > 0) surfaceSize(h, ownW, ownH)
        }
        override fun veiled(on: Boolean) { overlay?.veil(on); stats?.veil(on) }
        override fun modeFor(d: android.view.Display) = topRefreshMode(d)?.modeId ?: 0
        override fun pageTouched(time: Long) = pageKeyUps.touch(true, time)
        override fun otherScreensChanged() {
            if (portraitPage != null) stopPortrait()
            if (portraitEnabled) window.decorView.post { syncPortrait() }
        }
        override fun pageAsked(on: Boolean) {
            if (on) startPage() else endPage()
            if (portraitEnabled) syncPortrait()
        }
        override fun pageOn(context: android.content.Context) = gamePage?.attach(context)
        override fun pageOff(v: android.view.View) { gamePage?.detach(v) }
        override fun pageHere(on: Boolean) { ownPageWanted = on; placeOwnPage() }
    }

    // The page from the game (companion/GamePage): made once a screen has a use for it, for a cartridge played alone in Casual.
    private var gamePage: com.joeysretro.joey64.companion.GamePage? = null
    private fun startPage() {
        val rom = startRom ?: return
        if (gameDisplay?.pageWanted != true || gamePage != null || quitting || destroyed || !com.joeysretro.joey64.companion.GamePage.may(wanted = true,
                playing = gameLoaded, room = roomPlay, hardcore = com.joeysretro.joey64.achievements.RaHardcore.on(), disk = RomFiles.isDiskName(rom))) return
        stopPortrait()
        gamePage = com.joeysretro.joey64.companion.GamePage(this, rom, loadingState = { pageLoadingState },
            hints = { video.on(com.joeysretro.joey64.video.VideoKey.Hints) }) { gameDisplay?.page = gamePage?.ready == true }
    }
    private fun endPage() {
        ownPageWanted = false; placeOwnPage()
        gameDisplay?.page = false
        gamePage?.close()
        gamePage = null
    }

    /** Over the game screen while the game is on another one; the page is put on it once the words about that are gone. */
    private var away: com.joeysretro.joey64.video.AwayWindow? = null
    private fun gameAway(on: Boolean) {
        if (!on) { val w = away ?: return; away = null; w.page?.let { gamePage?.detach(it) }; w.hide(); return }
        if (away != null || destroyed || gameDisplay?.on == null) return
        // A start on the other screen comes before this window is attached.
        if (window.decorView.windowToken == null) { attachSoon(); return }
        val w = com.joeysretro.joey64.video.AwayWindow(this).takeIf { it.show() } ?: return
        // The touch controls, the words, the pop-ups and the stats go over it, those that couldn't be placed before it too.
        touch?.raise()
        overlay?.let { it.noteAway(false); it.noteAway(touch?.inUse != true) }
        away = w // after the words: the page waits for them to go
        overlay?.raisePopups()
        if (stats != null && statsOn == null) makeStats()
    }
    private fun attachSoon() = window.decorView.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: android.view.View) { v.removeOnAttachStateChangeListener(this); gameAway(true); placeOwnPage() }
        override fun onViewDetachedFromWindow(v: android.view.View) {}
    })
    private var ownPageWanted = false
    private fun placeOwnPage() {
        val w = away ?: return
        if (!ownPageWanted) { w.page?.let { w.page = null; gamePage?.detach(it) }; return }
        if (w.page == null && !destroyed && overlay?.noteUp != true) w.page = gamePage?.attach(this)
    }

    private val lostPause = com.joeysretro.joey64.video.LostPause()
    private fun pauseIfLost(): Boolean {
        if (!lostPause.owed || !gameLoaded || quitting || destroyed || menuOpen || overlay?.let { it.screen == null } != true) return false
        if (!openMenu(force = true)) return false
        lostPause.shown()
        // The surface came while the game still ran, so nothing was drawn on it before the pause: black behind the menu.
        NativeBridge.showAgain()
        return true
    }

    /** Change calibration and output together. Built-in swaps retain the old SDR-only path. */
    private fun moveHdr(away: Boolean, tv: android.view.Window? = null, display: android.view.Display? = null) {
        window.decorView.removeCallbacks(hdrLook)
        cancelHdrLight()
        hdrEnabled = false
        hdrShown = false
        hdrFailed = false
        com.joeysretro.joey64.video.HdrGame.now = null
        com.joeysretro.joey64.video.HdrDim.set(1f)
        if (hdrTv !== tv) {
            // Do not change an outgoing presentation. A color mode change can recreate its surface.
            if (tv != null && hdrTv == null && Hdr.screen != null) Hdr.window(window, null, false, 0, 0)
            tvPick = SessionPick()
        }
        hdrTv = tv
        hdrRoute = if (tv == null) null else TvHdr(if (parallel) Hdr.readTv(requireNotNull(display), tvPick) else null)
        Hdr.tv = hdrRoute
        hdrScreen = Hdr.active
        if (hdrScreen == null || away && tv == null) {
            if (tv != null) Hdr.window(tv, null, false, 0, 0)
            NativeBridge.setHdr(hdrScreen != null, false, 0, 0, 0)
        } else applyHdr()
    }

    /**
     * A ROM arrived while a game is loaded in this process (a frontend sending a second game). The core cannot load
     * another one, so: stop the running game (its save is written on exit), unpack the new ROM here, and start the
     * game screen again in a fresh process (RestartActivity), passing the unpacked path and save name so no URI grant
     * has to survive the restart. The intent's other extras (env, opts, renderer, ...) go along.
     */
    /**
     * Runs [then] once the library (LauncherActivity, in this process) has had its state saved, so the process restart
     * in [switchGame] doesn't drop it: Android removes an activity whose process dies before its state was saved
     * ("app died, no saved state", Thor 2026-11-07), and Quit to library then went to the home screen. Right away when
     * the library isn't showing; after 2 s at the latest.
     */
    private fun afterLauncherSaved(then: () -> Unit) {
        if (!com.joeysretro.joey64.launcher.LauncherActivity.started) { then(); return }
        val app = application
        val handler = android.os.Handler(mainLooper)
        var done = false
        lateinit var watch: android.app.Application.ActivityLifecycleCallbacks
        val go = { if (!done) { done = true; app.unregisterActivityLifecycleCallbacks(watch); then() } }
        watch = object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivitySaveInstanceState(a: android.app.Activity, out: Bundle) {
                if (a is com.joeysretro.joey64.launcher.LauncherActivity) handler.post { go() }
            }
            override fun onActivityCreated(a: android.app.Activity, b: Bundle?) {}
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        }
        app.registerActivityLifecycleCallbacks(watch)
        handler.postDelayed({ go() }, 2000)
    }

    /**
     * This game's [NativeBridge.stop] returned false, or its thread was left in the driver. Closing (a shader compile holds
     * the core, seconds on a slow GPU, with the library already up): waited for off the main thread, and the library stays as it
     * is. Stuck: the process ends ([endStuckProcess]). Either way the save goes to the data folder once, after the core's last
     * write, and what ends the process waits for that ([LateClose]).
     */
    private fun closeLate(save: String?) {
        val app = applicationContext
        val disks = drive?.saveNames.orEmpty()
        val from = android.os.SystemClock.uptimeMillis()
        lateClose.begin(lateKey, leftInDriver,
            // The driver's watch has the save RAM's write under way already ([screenHangs]): that one is waited for, but not for
            // good, so a storage that hangs too doesn't keep the process.
            flush = { stuckSave?.join(STUCK_SAVE_WAIT_MS) ?: NativeBridge.stuckFlush() },
            push = {
                JLog.i(TAG, "late close: the core is done after ${android.os.SystemClock.uptimeMillis() - from} ms, its save goes to the data folder")
                if (save != null) pushSaves(app, save, disks)
                keepLastPicture(app)
                com.joeysretro.joey64.sync.SyncCenter.afterPlay(app, save.orEmpty())
            },
            closed = {
                JLog.i(TAG, "late close: done after ${android.os.SystemClock.uptimeMillis() - from} ms")
                Handler(app.mainLooper).post { if (owner == null && !switching) com.joeysretro.joey64.achievements.RaBridge.localGameEnded() }
            },
            end = ::endStuckProcess)
    }

    /** Stops this game's core; false when its save goes out late ([closeLate]). */
    private fun stopCore(save: String?): Boolean {
        if (lastPicture.get() == null) takeLastPicture(300)
        val stopped = NativeBridge.stop()
        if (stopped && !leftInDriver) return true
        closeLate(save)
        return false
    }

    /**
     * A restart of this game in a fresh process: right away, or once a core that's still closing has written its save. A start
     * from a frontend that comes meanwhile takes over ([switchTurn]): its file goes into the ROM cache this one's is in.
     */
    private fun stopThenRestart(next: Intent) {
        if (owner !== this) { JLog.i(TAG, "a newer start closed this game: not restarted"); return }
        // One came first and closes this game in a moment, unless it is given up.
        val over = { s: MainActivity -> s.isFinishing || s.isDestroyed }
        if (!switchTurn.free(over)) { fpsHandler.postDelayed({ stopThenRestart(next) }, 50); return }
        lateClose.claim()
        switchTurn.begin(this, waits = true, over = over)
        val late = !stopCore(startSave); owner = null; handedOver = true
        switchTurn.closed = ClosedGame(startSave, states, late)
        lateClose.whenClosed { runOnUiThread {
            if (switchTurn.replaced(this)) { JLog.i(TAG, "a newer start came: not restarted"); lateClose.release() }
            else { finish(); RestartActivity.restart(this, next) }
        } }
    }

    /**
     * The core didn't stop (stuck in a frame, NativeBridge.stop): its thread would spin on a core until the process
     * ends, heating the device and draining the battery while the library or another app is up. So the process ends
     * once quit saves still being written are in: the library, when it's there, comes back in a fresh process
     * (RestartActivity, as switchGame); with no library up the process just ends.
     */
    private fun endStuckProcess() {
        JLog.e(TAG, "the core is stuck: this process ends once the library is saved (a fresh one shows it)")
        val app = applicationContext
        val main = Handler(mainLooper)
        Thread({
            GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)
            GameStates.stopCommits()
            main.post {
                // A start has come meanwhile: it ends this process itself, or gives it back (LateClose.release).
                if (lateClose.yields()) return@post
                if (com.joeysretro.joey64.launcher.LauncherActivity.started) afterLauncherSaved {
                    if (lateClose.yields()) return@afterLauncherSaved
                    // CLEAR_TASK: without it Android gave the start to the library screen of the process just killed
                    // (delivered to top) and then dropped both, which left the home screen.
                    RestartActivity.restart(app, Intent(app, com.joeysretro.joey64.launcher.LauncherActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        .also { com.joeysretro.joey64.launcher.GameStartFailed.carry(it) })
                } else { JLog.flush(); android.os.Process.killProcess(android.os.Process.myPid()) }
            }
        }, "joey64-stuck-end").start()
    }

    private fun switchGame() {
        JLog.i(TAG, "new ROM while a game is loaded: restarting the process for it")
        // A game screen still open (a frontend sent a ROM mid-game): the new one replaces the task. None open (the
        // library's Play after Quit to library): the task keeps the library under the new game screen, so its Quit to
        // library goes back there (2026-11-07: CLEAR_TASK here sent every second game's quit to the home screen).
        // A start this one took over from has closed the game already: what it knew of that game holds here.
        owner?.endClosedOnes()
        val before = switchTurn.closed.takeIf { owner == null }
        val clearTask = owner != null || before != null
        // A start from another app stays one through the relaunch, so Continue on Play is looked at there.
        val fromOutside = outsideStart
        // The game before is closed on purpose: nothing to recover of that play (only its own; another game's stays, F3).
        val closing = if (before != null) before.save else owner?.states?.saveName ?: owner?.startSave
        val closingStates = if (before != null) before.states else owner?.states
        // The same game again from another app (left with Home, then its tile in a frontend): the state from when it was left
        // stays, and this start asks about it, as after Android closed it there.
        val again = fromOutside && closing != null && earlySaveName() == closing
        if (again) JLog.i(TAG, "the same game again from another app: its recovery state stays")
        // Its screen's onDestroy can come before the new game's file was read, and must not decide this: below does.
        owner?.keepRecovery = true; owner?.handedOver = true
        // The process is ended for the new game before the old screen's onDestroy runs: a start that hadn't shown a
        // picture yet is let off here (it was counted as one that died, and the trial stepped down).
        // Its core may not have stopped yet: then its save goes out once it has (closeLate), not below.
        var late = before?.late ?: false
        owner?.let { it.sessionEnd = "next"; it.cancelTrial(); it.endSession(); late = !it.stopCore(closing); it.trialClosed(); it.finish() }
        if (owner != null) switchTurn.closed = ClosedGame(closing, closingStates, late)
        owner = null
        // From a slow card the file's read here is all of the wait: the next process finds the ROM in the cache.
        fpsHandler.postDelayed(loadingTick, GameRead.SHOW_AFTER_MS)
        // Unpacking the new ROM (up to 64 MB, or a zip / 7z) runs on gameIo, as prepareGame does for the first game: on
        // the main thread it risked an ANR, and a missing file or a full disk crashed the app (code audit 3, H2).
        // [asked]: its folder was asked for and picked, so a file still in no folder is one that can't be read.
        fun readNew(asked: Boolean): Unit = gameIo.execute {
            // The process restarts for the new game: a quit save still being written ([quitToLibrary]) is finished first.
            GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)
            // RestartActivity can kill this process before onDestroy's asynchronous push runs.
            if (!late) closing?.let { save ->
                try { pushSaves(this, save); keepLastPicture(this); com.joeysretro.joey64.sync.SyncCenter.afterPlay(this, save) }
                catch (e: Exception) { JLog.e(TAG, "switch: cannot push the closing game's saves: $e") }
            }
            if (startRead.cancelled) { runOnUiThread { lateClose.release() }; return@execute }
            val got = try { resolveRom(forNext = true) } catch (e: Exception) { JLog.e(TAG, "can't get the new game ready: $e"); null }
            // Its MD5 here too, so the next process's onCreate doesn't hash it (code audit 3, M18).
            val md5 = got?.let { knownMd5() ?: if (HeldRom.isHeld(it.first)) null else romMd5(it.first) }
            // A core still closing (this game's, or one quit just before) writes its save first: the restart ends the process.
            lateClose.whenClosed { runOnUiThread {
                if (isDestroyed || isFinishing || startRead.cancelled) { lateClose.release(); return@runOnUiThread }
                if (got == null && fileNeedsFolder != null && !asked) {
                    // As for a first game. A stuck core's own end still leaves the process to this start while the picker is up.
                    folderPickedInSwitch = { readNew(asked = true) }
                    fpsHandler.removeCallbacks(loadingTick); loadingDown(afterFrames = false)
                    askFileFolder(fileNeedsFolder!!)
                    return@runOnUiThread
                }
                val (rom, saveName) = got ?: run {
                    JLog.e(TAG, "No N64 ROM in the new intent")
                    // Started from the library: it says "<game> won't start", as for a first game.
                    intent?.takeIf { launcherString(EXTRA_MD5) != null }?.let {
                        com.joeysretro.joey64.launcher.GameStartFailed.romFailed(it, com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
                    }
                    keepStartFail(com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
                    endsAtPicture.drop()
                    finish(); lateClose.release(); return@runOnUiThread
                }
                // Only once the new game shows a picture ([endClosedOnes], in the next process): a file that won't open or
                // is no game, or a start given up, keeps the closed game's recovery state, so its play isn't lost with it.
                if (!again && closingStates != null && closing != null) {
                    if (closing == saveName) closingStates.endRecovery()
                    else endsAtPicture.add(closing, closingStates.recoveryEnd(), System.currentTimeMillis())
                }
                handedOver = true
                val next = gameStart(this).apply {
                    carriedExtras()?.let { putExtras(it) }
                    removeExtra("rom")
                    // The URI isn't carried over (the ROM is), so recently played gets the source as extras.
                    intent.data?.let { d ->
                        if (!hasExtra(EXTRA_SOURCE_URI)) putExtra(EXTRA_SOURCE_URI, d.toString())
                        if (!hasExtra(EXTRA_SOURCE_NAME)) source?.name?.let { putExtra(EXTRA_SOURCE_NAME, it) }
                    }
                    handRom(this, rom)   // held only when the next process may read it: no copy here
                    putExtra(EXTRA_SAVE_NAME, saveName)
                    if (fromOutside) putExtra(EXTRA_OUTSIDE_START, true) else removeExtra(EXTRA_OUTSIDE_START)
                    md5?.let { putExtra(EXTRA_KNOWN_MD5, it) } ?: removeExtra(EXTRA_KNOWN_MD5)
                    if (endsAtPicture.any) putExtra(EXTRA_ENDS_AT_PICTURE, endsAtPicture.packed()) else removeExtra(EXTRA_ENDS_AT_PICTURE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (clearTask) addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                // This screen only hands over: gone before the new one comes, so Back from it doesn't land here.
                if (!clearTask) finish()
                // A staged quit save going into the data folder waits for the new process (GameStates.commitAllLater).
                GameStates.stopCommits()
                RestartActivity.restart(this, next)
            } }
        }
        readNew(asked = false)
    }

    /** This screen's game made way for another start, or this start went to a new process: what it closed goes on there. */
    private var handedOver = false

    private fun pictureShown() = gameLoaded && started && NativeBridge.framesDrawn() > drawnAtStart

    /** The game's first picture is there: the recovery states of the games closed for it end. False: not yet. */
    private fun endClosedOnes(): Boolean {
        if (!endsAtPicture.any) return true
        if (!pictureShown()) return false
        val root = GameStates.Recovery.rootOf(applicationContext)
        for (c in endsAtPicture.shown(startSave)) {
            val ended = com.joeysretro.joey64.states.EndsAtPicture.end(root, c)
            JLog.i(TAG, "the new game shows its picture: the recovery state of the one closed for it ${if (ended) "ends" else "is gone or newer"}")
        }
        return true
    }
    private val pictureWatch = object : Runnable {
        override fun run() {
            if (destroyed || quitting) return
            // Frontends may never visit the library. Leave its own launches, rooms, and
            // dev measurements alone, and wait until this game has presented a frame.
            val frontend = !roomPlay && intent?.run {
                component?.className != GAME_START && !hasExtra("env") && !hasExtra("opts") &&
                    !hasExtra("driver") && !hasExtra("renderer") && !hasExtra("nocap")
            } == true && com.joeysretro.joey64.reports.ReportPrefs.on(applicationContext)
            if (!endClosedOnes() || (frontend && !pictureShown())) {
                fpsHandler.postDelayed(this, PICTURE_POLL_MS)
                return
            }
            if (frontend && android.system.Os.getenv("N64_BENCH") == null)
                com.joeysretro.joey64.reports.ReportSender.startCrashDelivery(applicationContext)
        }
    }
    override fun surfaceRedrawNeeded(holder: SurfaceHolder) {}

    // Immersive: hide status + nav bars so the surface is the whole screen. Re-applied on focus
    // because the system shows the bars again after dialogs / swipes.
    /** The way the screen was last held, for [onConfigurationChanged]. */
    private var heldPortrait: Boolean? = null

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // A RetroArch overlay has its own image and hole for each way up ([raOverlayFor]).
        val portrait = newConfig.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        if (heldPortrait == portrait) return
        heldPortrait = portrait
        if (raKey != null && !destroyed) applyPicture(lastPictureV)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The hotkey button's release goes to whichever window has focus (the menu, the notification
        // shade): let go of it here, or B alone would quit to the library afterwards.
        if (!hasFocus) { letGoHotkeys(); if (!menuOpen) gameSharkButton(false); return }
        requestUnbufferedJoystick()
        hideSystemBars()
    }

    /**
     * Hides the status and navigation bars. Also in onCreate, before the window first shows: started by another
     * launcher (JoeyOS), the navigation bar showed while the game loaded, since focus (above) only comes once it has
     * (2026-11-11). From Joey64's own library the bars were already hidden, so it didn't show there.
     */
    private fun hideSystemBars() {
        // Install the decor first: called from onCreate (before any setContentView), PhoneWindow.getInsetsController()
        // reads a null decor and throws (crashed every game start on 6cc2c6f, Duo + Odin 2 Portal).
        window.decorView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        }
    }

    // ---- Controls: controllers to N64 ports (plan, Phase 4) ------------------------------------------
    // Each player has a controller (Controls' Controller row) and its own buttons, stick, dead zone and
    // pak, from `files/controls/` (All games, or the game's own). Every event goes to the player whose
    // controller sent it; a new controller nobody has goes to the first player with None, mapped by Auto
    // map, and is kept there. The core runs with independent C buttons (alt-map), so each N64 button is
    // its own RetroPad bit; the N64 stick goes to the core's left analog, its right analog stays still
    // (C buttons on a stick are bindings). Stick reach is calibrated per device (Controllers.StickCal).
    private val controlsStore by lazy { ControlsStore(this) }
    private var controls = ControlsSet.defaults()
    private val players = Array(4) { PlayerInput(controls.players[it]) }
    /** deviceId to player (-1: no player has it). */
    private val playerOfDevice = HashMap<Int, Int>()
    /** The devices that sent something in this play: two connected ones of a name are two controllers ([PadDevices.keepApart]). */
    private val playedDevices = HashSet<Int>()
    private val stickCals = HashMap<Int, Controllers.StickCal>()
    private val stickPrefs by lazy { getSharedPreferences("sticks", Context.MODE_PRIVATE) }
    /** Players whose port is plugged in this session (the core's ports are set as the game loads). */
    private val train = TrainController()

    private fun configureTrain() {
        val wasActive = train.active
        train.configure(gameMd5, controls, inNetRoom())
        if (wasActive != train.active) {
            NativeBridge.forgetTaps(2, 0xffff)
            NativeBridge.setAnalog(2, 0, 0, 0)
            NativeBridge.setAnalog(2, 1, 0, 0)
            if (train.active) NativeBridge.setTrainButtons(train.mask) else NativeBridge.setButtons(2, 0)
        }
    }

    private var portsPresent = 1

    /** [saved] as it plays: Player 1's second N64 controller in port 2, unless that port is someone else's (a netplay room). */
    private fun asPlayed(saved: ControlsSet) = saved.playing(alone = !inNetRoom() && PadDevices.twoSticks(saved.players[0].device))
    /** Player 1's controller plays port 2 too. */
    private val secondOn get() = controls.players[1].device == DeviceChoice.Second
    /** The live inputs of the controller that plays as player [p]: Player 1's may be two N64 controllers. */
    private fun inputsOf(p: Int): List<PlayerInput> = if (p == 0 && secondOn) players.slice(0..1) else listOf(players[p])
    private fun letGo(p: Int) { inputsOf(p).forEach { it.release() }; pushAll(p) }
    private fun pushAll(p: Int) { push(p); if (p == 0 && secondOn) push(1) }
    /** [setup] for player [p] for now (another controller stands in), with their second N64 controller when that's on. */
    private fun playFor(p: Int, setup: PlayerSetup) {
        if (p != 0 || !secondOn) { players[p].setup = setup; return }
        val second = controlsStore.forGame(currentSaveName.ifEmpty { null }).players[0].second
        players[0].setup = second.first(setup)
        players[1].setup = second.second(setup, controls.players[1])
    }

    // ---- Touch controls (mockup 2026-11-09, scratchpad build_touch3.py): Player 1's, in a window over the game ----
    private var touch: com.joeysretro.joey64.touch.TouchLayer? = null
    private var touchSettings = com.joeysretro.joey64.touch.TouchSettings()
    private var touchFfDown = 0L
    private var touchFfWasOn = false
    /**
     * A touch button for a hotkey's action: what the hotkey does, with its notes (Hardcore, a room). Rewind, the cheat
     * device's button and the volume follow the finger; Reset and Quit come here once held long enough ([down]); the rest on release.
     */
    private fun touchHotkey(a: HotkeyAction, down: Boolean) {
        if (touchFollowsFinger(a)) {
            // A room that opened under a held button blocks the next press, never the release.
            if (down && netBlocked(a)) return
            when (a) {
                HotkeyAction.Rewind -> rewindKey(down)
                HotkeyAction.SlowMotion -> slowMotionKey(down)
                HotkeyAction.GameShark -> if (down) { fpsHandler.removeCallbacks(gameSharkUp); gameSharkButton(true) } else gameSharkRelease()
                else -> volumeKey(if (a == HotkeyAction.VolumeUp) 5 else -5, down)
            }
        } else if (down == com.joeysretro.joey64.touch.TouchActions.held(a)) hotkey(a)
    }

    /** Slow motion too when its hotkey is set to Hold. */
    private fun touchFollowsFinger(a: HotkeyAction?) =
        com.joeysretro.joey64.touch.TouchActions.edges(a) || a == HotkeyAction.SlowMotion && hotkeys.slowMode == SlowMode.Hold

    /** What the touch buttons draw as on ([com.joeysretro.joey64.touch.TouchLayer.Host.touchActionsOn]). */
    private fun actionsOn(): Set<HotkeyAction> = buildSet {
        if (slowMotion) add(HotkeyAction.SlowMotion)
        if (muted) add(HotkeyAction.Mute)
        if (hotkeyPaused) add(HotkeyAction.Pause)
        if (shaderShown) add(HotkeyAction.ShaderToggle)
        if (hdrEnabled) add(HotkeyAction.HdrToggle)
        if (livePack?.pack != null) add(HotkeyAction.TexPackToggle)
        if (turboOn && (0..3).any { controls.players[it].device != DeviceChoice.None && players[it].setup.let { s -> s.turbo - s.latch }.isNotEmpty() }) add(HotkeyAction.Turbo)
        if (dpadSwapped) add(HotkeyAction.DPadSwap)
        if (onScreen.stats != com.joeysretro.joey64.onscreen.StatsMode.Off) add(HotkeyAction.Stats)
    }
    /** The sound is off, as last given to the host. */
    private var muted = false
    /** A shader is on the picture now. */
    private var shaderShown = false
    /** After anything [actionsOn] tells about. */
    private fun showActionsOn() { touch?.actionsChanged() }

    private val touchHost = object : com.joeysretro.joey64.touch.TouchLayer.Host {
        override fun onTouchInput(bits: Int, stick: Pair<Float, Float>?) {
            players[0].touchBits = bits; players[0].touchStick = stick
            if (bits != 0 || stick != null) rumbleFollows(0, -1)
            push(0)
        }
        override fun onTouchTakenBack(bits: Int) = NativeBridge.forgetTaps(0, bits)
        override fun touchActionsOn() = actionsOn()
        override fun touchFollows(a: HotkeyAction?) = touchFollowsFinger(a)
        override fun onTouchAction(c: com.joeysretro.joey64.touch.TouchControl, down: Boolean) {
            if (quitting) return
            when (c.kind) {
                com.joeysretro.joey64.touch.TouchKind.Menu -> if (!down && !menuOpen) { lastPress = Press.Touch; openMenu() }
                com.joeysretro.joey64.touch.TouchKind.FastForward -> if (!net.inRoom && !roomPlay) touchFastForward(down) else if (down) netBlocked(HotkeyAction.FastForward)
                com.joeysretro.joey64.touch.TouchKind.SaveState -> if (!down) hotkey(HotkeyAction.Save)
                com.joeysretro.joey64.touch.TouchKind.LoadState -> if (!down) hotkey(HotkeyAction.Load)
                com.joeysretro.joey64.touch.TouchKind.Screenshot -> if (down) hotkey(HotkeyAction.Screenshot)
                com.joeysretro.joey64.touch.TouchKind.Macro -> touchMacro(c, down)
                com.joeysretro.joey64.touch.TouchKind.Action -> c.action?.let { touchHotkey(it, down) }
                else -> {}
            }
        }
        // A press taken away (settings audit 2026-12-10, T3): the menu doesn't open, a fast-forward press goes back to
        // what it was, a macro stops; save and load wait for release. Screenshot acts on press.
        override fun onTouchCancelled(c: com.joeysretro.joey64.touch.TouchControl) {
            if (quitting) return
            when (c.kind) {
                com.joeysretro.joey64.touch.TouchKind.Menu -> {}
                com.joeysretro.joey64.touch.TouchKind.FastForward -> if (!net.inRoom && !roomPlay && ff.switched != touchFfWasOn) { ff.switch(touchFfWasOn, hotkeys); applyFastForward() }
                com.joeysretro.joey64.touch.TouchKind.Macro -> touchMacro(c, false)
                // Rewind, the cheat device's button and a held volume are let go; the rest act on a whole tap.
                com.joeysretro.joey64.touch.TouchKind.Action -> c.action?.takeIf { touchFollowsFinger(it) }?.let { touchHotkey(it, false) }
                else -> {}
            }
        }
        override fun onEmptyTap(downX: Float, downY: Float, upX: Float, upY: Float) {
            // A tap on an achievement pop-up under the controls opens it, as on the game's own window.
            val o = overlay ?: return
            val d = o.tapAt(downX, downY)?.takeIf { opensAchievements(it) } ?: return
            if (o.tapAt(upX, upY) == d) openAchievementsAt(d)
        }
    }

    /** Where a portrait picture sits: near the top, room for the touch controls under it, unless they're never shown. */
    private fun portraitTopFor(s: com.joeysretro.joey64.touch.TouchSettings) =
        if (portraitAtTop) 0
        else if (s.show == com.joeysretro.joey64.touch.TouchShow.Never || gameDisplay?.on != null) -1
        else if (s.preset(true) == com.joeysretro.joey64.touch.TouchPreset.Automatic)
            com.joeysretro.joey64.touch.TouchLayouts.gameTop(ownW.toFloat(), ownH.toFloat())
        else PORTRAIT_TOP_PER_MILLE

    /** The touch controls take no room from the picture while it is on another screen. */
    private fun placeForTouch() {
        if (com.joeysretro.joey64.launcher.layout.Tv.hasTouch(this))
            NativeBridge.setPortraitTop(portraitTopFor(touchAtStart ?: com.joeysretro.joey64.touch.TouchStore(this).forGame(earlySaveName())))
    }

    /** The touch controls for this game (All games, or its own): at the start ([fresh]), or after a change in the pause menu. */
    private fun applyTouch(fresh: Boolean) {
        val t = touch ?: return
        val s = com.joeysretro.joey64.touch.TouchStore(this).forGame(currentSaveName.ifEmpty { null })
        touchSettings = s
        if (fresh) t.apply(s, controllerConnected = PadDevices.pads().isNotEmpty()) else t.reapply(s)
        NativeBridge.setPortraitTop(portraitTopFor(s))
        if (portraitEnabled) syncPortrait()
        t.setActive(touchActive())
    }

    /** The touch controls take touches only while the game plays with nothing over it. */
    private fun touchActive() = resumed && !menuOpen && !quitting && overlay?.screen == null

    /** Fast-forward on the screen: a tap turns it on or off, a hold is for while held ("Tap to turn on or off, hold for while held"). */
    private fun touchFastForward(down: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        if (down) { touchFfWasOn = ff.switched; touchFfDown = now; toggleFastForward(); return }
        if (!touchFfWasOn && now - touchFfDown >= TOUCH_HOLD_MS) { ff.switch(false, hotkeys); applyFastForward() }
    }

    /** A macro button: one of Player 1's macros by name, played as its own button would (held, a repeating one repeats). */
    private fun touchMacro(c: com.joeysretro.joey64.touch.TouchControl, down: Boolean) {
        val m = players[0].setup.macros.firstOrNull { it.name == c.macro }
        if (m == null) { if (down) JLog.i(TAG, "touch: Player 1 doesn't have this button's macro"); return }
        if (down) playMacro(0, m) else if (m.repeat) NativeBridge.stopMacro(0, false)
    }

    /** Reads the controls for [saveName] and sets the core's ports, paks and input options. Before loadGame. */
    private fun applyControls(rom: String, saveName: String) {
        if (!controlsStore.hasAll()) controlsStore.saveAll(PadDevices.firstSet(com.joeysretro.joey64.launcher.layout.Tv.isTv(this)))
        // Players saved without buttons (a file with only some settings) get this device's own first-run buttons.
        else if (controlsStore.fillButtonsFrom(PadDevices.firstSet(com.joeysretro.joey64.launcher.layout.Tv.isTv(this)))) Unit
        // A set made before stickless pads were known: moved to the stickless setup once (mockup 2026-11-13).
        else PadDevices.fixStickless(controlsStore.all())?.let { controlsStore.saveAll(it); JLog.i(TAG, "controls: this device has no sticks, moved to the stickless setup") }
        // A set Auto map made before this pad's Xbox/Nintendo toggle was known: moved once (Controllers.faceKey).
        PadDevices.fixToggleFaceOnce(controlsStore) { JLog.i(TAG, it) }
        PadDevices.samePads(controlsStore)
        controls = asPlayed(controlsStore.forGame(saveName.ifEmpty { null }))
        loadHotkeys()
        applyRewind()
        for (i in 0..3) players[i].setup = controls.players[i]
        turboOn = true
        // Native button state outlives an Activity. Clear the previous session before assigning port 3.
        NativeBridge.setButtons(2, 0)
        NativeBridge.forgetTaps(2, 0xffff)
        configureTrain()
        applyTurbo()
        dpadSwapped = false
        applyDPadSwap()
        playerOfDevice.clear()
        portsPresent = 1
        for (i in 1..3) if (controls.players[i].plugged || (i == 2 && train.active)) portsPresent = portsPresent or (1 shl i)
        NativeBridge.setPortsPresent(portsPresent)
        NativeBridge.setOption("mupen64plus-alt-map", "True")
        NativeBridge.setOption("mupen64plus-astick-deadzone", "0") // PlayerInput applies the player's own
        // Stick feel's Range and octagon gate reach past 80: the core maps 32767 to 120 (PlayerInput.toRetroStick).
        NativeBridge.setOption("mupen64plus-astick-sensitivity", "150")
        val md5 = gameMd5
        val rumbleGames by lazy { PakDb.load(this) }
        val cpOnlyGames by lazy { PakDb.loadControllerOnly(this) }
        val transferGames by lazy { PakDb.loadTransferAuto(this) }
        for (i in 0..3) {
            val p = controls.players[i]
            // The Bio Sensor (Tetris 64) takes the pak slot on Auto: no Rumble or Controller Pak there.
            if (PakDb.bioSensor(i, p.pak, md5)) {
                JLog.i(TAG, "P${i + 1}: Auto pak for this game: the Bio Sensor")
                paks[i] = Pak.None
                NativeBridge.setOption("mupen64plus-pak${i + 1}", "bio")
                continue
            }
            val pak = if (i == 2 && train.active) Pak.None else PakDb.resolve(p.pak, rumbleGames, transferGames, cpOnlyGames, md5, remixRumble)
            if (p.pak == Pak.Rumble && pak == Pak.Controller)
                JLog.i(TAG, "P${i + 1}: Rumble Pak picked, this game knows only the Controller Pak: Controller Pak")
            paks[i] = pak
            NativeBridge.setOption("mupen64plus-pak${i + 1}", pak.core!!)
        }
        lastRom = rom
        JLog.i(TAG, "controls: " + controls.players.mapIndexed { i, p ->
            "P${i + 1} ${deviceLabel(p.device)}" + if (p.plugged) " (${p.pak.name})" else ""
        }.joinToString(", ") + if (saveName.isNotEmpty() && controlsStore.game(saveName) != null) ", the game's own" else "")
    }

    private fun deviceLabel(d: DeviceChoice) = when (d) {
        DeviceChoice.BuiltIn -> "built in"; DeviceChoice.None -> "none"; DeviceChoice.Second -> "player 1's second"; is DeviceChoice.Pad -> d.name
    }

    /** The ROM's MD5 in .z64 order (as the library keys games), when the start didn't say it. Reads the whole ROM: off the main thread. */
    // A disk by the whole file, as the library reads it (a start without the library's MD5 got none for a disk: Paint
    // Studio's N64 Mouse, 2026-12-01).
    private fun romMd5(rom: String, disk: Boolean = false, whole: Boolean = false): String? = try {
        HeldRom.open(rom).buffered(256 * 1024).use {
            val reader = com.joeysretro.joey64.launcher.library.RomReader
            when {
                disk -> reader.readDisk(it)
                whole -> reader.read(it, Long.MAX_VALUE)
                else -> reader.read(it)
            }?.md5
        }
    } catch (e: Exception) { JLog.e(TAG, "controls: can't hash the ROM for Auto pak: $e"); null }

    /**
     * The player [dev] plays as, or -1. A controller seen for the first time may be given to a free player. [event]: it sent
     * something, not only connected (a handheld's copy may connect just before the controller itself goes).
     */
    private fun playerFor(dev: InputDevice?, id: Int, event: Boolean = true): Int {
        playerOfDevice[id]?.let { if (event && playedDevices.add(id)) playedTogether(); return it }
        // Keyboards and adb's virtual keys play as player 1 (a key nobody binds still goes on to Android).
        if (dev == null || !PadDevices.isPad(dev)) return 0
        // Use built-in controls is on: a built-in pad under a new device id (its Xbox / Nintendo switch flipped) is them too.
        if (builtInFor in onBuiltIn && PadDevices.isBuiltIn(dev)) { playerOfDevice[id] = builtInFor; return builtInFor }
        // Not now on the new controller card for one seen before: unused until it connects again.
        if (PadIds.of(dev) in notNowThisPlay) { playerOfDevice[id] = -1; return -1 }
        samePads()
        var p = controls.players.indexOfFirst { it.device is DeviceChoice.Pad && PadDevices.matches(it.device, dev) }
        val builtIn = PadDevices.isBuiltIn(dev)
        // This device's own controls play only as the player set to Built-in controls: with none, they play as no one.
        if (p < 0 && builtIn) p = controls.players.indexOfFirst { it.device == DeviceChoice.BuiltIn }
        else if (p < 0) p = claimFreePlayer(dev)
        playerOfDevice[id] = p
        // One waiting for the new controller card is marked seen by its answer.
        if (!builtIn) { val pad = PadDevices.pad(dev, controlsStore.padNames())
            padNames[id] = pad.name; if (!newPadPending(id)) controlsStore.markPadSeen(pad.descriptor, pad.name)
            if (event && playedDevices.add(id)) playedTogether() }
        val ids = "%04x:%04x".format(dev.vendorId, dev.productId)
        if (p >= 0) JLog.i(TAG, "controls: ${dev.name} ($ids) is player ${p + 1}")
        else JLog.i(TAG, "controls: ${dev.name} ($ids) is no player's" + if (builtIn) " (no player has Built-in controls)" else "")
        return p
    }

    private fun playedTogether() {
        if (playedDevices.size > 1) PadDevices.keepApart(controlsStore) { it.id in playedDevices }
    }

    /**
     * A controller saved under its other id has its player and buttons in this game too ([PadDevices.samePads]). Not under a
     * page or card that holds the controls and may still write them.
     */
    private fun samePads() {
        if (holdsControls(overlay?.screen) || !PadDevices.samePads(controlsStore)) return
        if (gameLoaded) { reloadControls(); return }
        controls = asPlayed(controlsStore.forGame(currentSaveName.ifEmpty { null }))
        if (secondOn && portsPresent and 2 == 0) { portsPresent = portsPresent or 2; NativeBridge.setPortsPresent(portsPresent) }
        loadHotkeys()
        for (i in 0..3) players[i].setup = controls.players[i]
        playerOfDevice.clear()
    }

    /** Whether [scr] may still write the controls. The pause menu itself and the pages that never do let a controller back in. */
    private fun holdsControls(scr: com.joeysretro.joey64.launcher.ingame.PauseScreen?): Boolean = when (scr) {
        null, is com.joeysretro.joey64.launcher.ingame.PauseScreen.Disconnected, is com.joeysretro.joey64.launcher.ingame.PauseScreen.Menu,
        is com.joeysretro.joey64.launcher.ingame.PauseScreen.Picker, is com.joeysretro.joey64.launcher.ingame.PauseScreen.Report -> false
        else -> true
    }

    /**
     * A controller no player has: with no built-in pad here (a phone), it plays as the built-in player;
     * else, the first time Joey64 sees it, the first player with None gets it, with Auto map's buttons, saved to All games so it stays
     * theirs. One seen before ([ControlsStore.padSeen]) whose player was set to None stays unused.
     */
    private fun claimFreePlayer(dev: InputDevice): Int {
        val builtInPlayer = controls.players.indexOfFirst { it.device == DeviceChoice.BuiltIn }
        if (builtInPlayer >= 0 && PadDevices.builtIn() == null &&
            playerOfDevice.values.none { it == builtInPlayer }) return builtInPlayer
        if (controlsStore.padSeen(PadIds.of(dev))) return -1
        // Ask once / Ask every time (newpad3 mockup 2026-11-17): the card asks which player it is. Not in a
        // netplay room: the card pauses the game, which stops the room for everyone (release audit 2026-11-22), so
        // there a new pad takes the first free player as with Don't ask.
        if (gameLoaded && overlay != null && !inNetRoom() && controlsStore.connecting().ask != com.joeysretro.joey64.controls.AskWhen.Never) {
            offerNewPad(dev.id, event = false); fpsHandler.post { showNextCard() }
            return -1
        }
        // Pressed while the game loads: the card comes up with the game (connectAtStart), as it would a moment later,
        // instead of taking the first free player unasked (settings audit round 2, P6). Not for dev starts or a room.
        if (!gameLoaded && !quitting && !inNetRoom() && !cardsOffAtStart() && controlsStore.connecting().ask != com.joeysretro.joey64.controls.AskWhen.Never) {
            offerNewPad(dev.id, event = false)
            return -1
        }
        // Nobody is asked from here on: one that may be in the list from before by its old id stays unused, as it was.
        if (controlsStore.padMaybeSeen(PadIds.of(dev))) return -1
        val free = controls.players.indexOfFirst { it.device == DeviceChoice.None }
        if (free < 0) return -1
        val choice = PadDevices.choiceFor(dev, controlsStore.padNames())
        val all = controlsStore.all()
        val setup = (controlsStore.ownSetup(choice) ?: PadDevices.autoSetup(dev, choice)).withPlayersOwn(all.players[free]).copy(device = choice)
        controlsStore.saveAll(all.with(free, setup))
        controls = controlsStore.forGame(currentSaveName.ifEmpty { null }).let { if (free == 0) asPlayed(it) else controls.with(free, it.players[free]) }
        players[free].setup = controls.players[free]
        // Controller 2 may be this one's too: its port, and whose controllers play what, are worked out again.
        if (secondOn && gameLoaded) reloadControls()
        else if (free == 0) players[1].setup = controls.players[1]
        configureTrain()
        applyTurbo()
        val ports = (1 shl free) or (if (secondOn) 2 else 0)
        if (portsPresent and ports != ports) {
            portsPresent = portsPresent or ports
            NativeBridge.setPortsPresent(portsPresent)
        }
        JLog.i(TAG, "controls: new controller ${dev.name} given to player ${free + 1}")
        return free
    }

    private val currentSaveName get() = states?.saveName ?: ""

    /**
     * Controls changed over the paused game: the players, hotkeys and ports follow at once, and a pak
     * change reaches the core with the next frame (it reads the pak options again when they change).
     */
    private fun reloadControls() {
        val save = currentSaveName
        controls = asPlayed(controlsStore.forGame(save.ifEmpty { null }))
        loadHotkeys()
        applyRewind()
        if (slowMotion) NativeBridge.setSlowMotion(hotkeys.slowSpeed)
        if (fastForward) applyFastForward()
        // Player 1 has controller 2 now: whoever played on it with the built-in controls for now is left out until it's given back.
        if (secondOn && onBuiltIn.remove(1)) {
            if (builtInFor == 1) builtInFor = -1
            leftOut += 1; unplugged += 1
        }
        val connected = PadDevices.pads()
        val builtIn = connected.firstOrNull { PadDevices.isBuiltIn(it) }
        for (i in 0..3) {
            val saved = controls.players[i]
            players[i].setup = saved
            players[i].release()
            push(i)
        }
        if (builtInFor in onBuiltIn && builtIn != null) playFor(builtInFor, builtInSetup(builtInFor, builtIn))
        configureTrain()
        applyTurbo()
        playerOfDevice.clear()
        // Rebuild explicit assignments, including a just-answered card before its first press.
        // A second card also reloads controls, so restore every connected player's mapping.
        for (dev in connected) {
            if (PadDevices.isBuiltIn(dev)) {
                if (builtInFor in onBuiltIn) playerOfDevice[dev.id] = builtInFor
                continue
            }
            val pad = PadDevices.pad(dev, controlsStore.padNames())
            if (pad.descriptor in notNowThisPlay) continue
            com.joeysretro.joey64.controls.NewPads.trackAssigned(
                controls, dev.id, pad.descriptor, pad.name, playerOfDevice, padNames)
        }
        // Someone left out whose controller came back while player 1 had theirs plays again, and so does one given the built-in controls.
        for (p in com.joeysretro.joey64.controls.NewPads.backIn(controls, leftOut, playerOfDevice.values, builtIn != null && builtInFor !in onBuiltIn)) {
            leftOut.remove(p); unplugged.remove(p)
        }
        if (farPlayers().isEmpty()) { statsPlace.farGone(); followStats() }
        val ports = com.joeysretro.joey64.controls.NewPads.reloadedPorts(controls, leftOut) or (if (train.active) 1 shl 2 else 0)
        if (ports != portsPresent) { portsPresent = ports; NativeBridge.setPortsPresent(ports) }
        val md5 = gameMd5
        val rumbleGames by lazy { PakDb.load(this) }
        val cpOnlyGames by lazy { PakDb.loadControllerOnly(this) }
        val transferGames by lazy { PakDb.loadTransferAuto(this) }
        for (i in 0..3) {
            val p = controls.players[i]
            if (PakDb.bioSensor(i, p.pak, md5)) continue // still the Bio Sensor, set at start
            val pak = if (i == 2 && train.active) Pak.None else PakDb.resolve(p.pak, rumbleGames, transferGames, cpOnlyGames, md5, remixRumble)
            // Live: the game is loaded, and setOption writes the option table the emulation thread reads unlocked.
            if (pak != paks[i]) { paks[i] = pak; NativeBridge.setOptionsLive(arrayOf("mupen64plus-pak${i + 1}"), arrayOf(pak.core!!)) }
        }
        applyTouch(fresh = false)
        JLog.i(TAG, "controls: changed in game, " + controls.players.mapIndexed { i, p -> "P${i + 1} ${deviceLabel(p.device)} (${paks[i].name})" }.joinToString(", "))
    }
    /** Player [p]'s setup while they play on the built-in controls for now: those controls' own buttons. */
    private fun builtInSetup(p: Int, dev: InputDevice) = controlsStore.playing(currentSaveName.ifEmpty { null }, p, DeviceChoice.BuiltIn,
        PadDevices.autoSetup(dev, DeviceChoice.BuiltIn))
    private val paks = Array(4) { Pak.Controller }
    /** Each player's Transfer Pak as the game started with it (PakSummary.transferKey); null before the start read it. */
    @Volatile private var tpakAtStart: List<String>? = null
    private var lastRom: String? = null

    // ---- Controller disconnected (problem screens, scratchpad build_problems2.py, 2026-11-08, screen 4) ------
    // A controller a player was playing on goes (its battery, out of range, unplugged): the game pauses with a popup and
    // carries on by itself when it comes back. Built-in controls never "go". Use built-in controls puts the device's own
    // controls on that player for now (with their own buttons, nothing saved); Carry on without them (players 2-4) unplugs their port
    // for now. Either way the player's own controller, when it comes back, has them again.
    /** External controllers' names by device id, as they last sent input (the device is gone by the time it's removed). */
    private val padNames = HashMap<Int, String>()
    /** The player the game waits for (Controller disconnected is up), or -1. */
    private var waitingPlayer = -1
    /** Players on the built-in controls for now (Use built-in controls) and players left out for now (Carry on without them). */
    private val onBuiltIn = HashSet<Int>()
    private val leftOut = HashSet<Int>()
    /** The player Use built-in controls was last picked for: a built-in pad that comes under a new device id while on it
     *  (the Retroid / AYN Xbox-Nintendo switch) plays as them too (settings audit round 2, W3). -1: none. */
    private var builtInFor = -1
    /** Players on the touch controls for now (Use touch controls): their controller coming back is them again (W2). */
    private val onTouch = HashSet<Int>()
    /** Players whose controller went while another's Controller disconnected card was up, each asked about in turn (P5). */
    private val goneQueue = ArrayList<Pair<Int, String>>()
    /** Of [leftOut], the players whose port this unplugged (only those are plugged back in). */
    private val unplugged = HashSet<Int>()

    private val sound by lazy { com.joeysretro.joey64.audio.SoundOutputs(this) }

    private val padListener = object : android.hardware.input.InputManager.InputDeviceListener {
        // Settled first, as on the launcher: AYN's short-lived copy of a pad is gone before this runs (2026-11-26).
        override fun onInputDeviceAdded(id: Int) {
            fpsHandler.postDelayed({ if (InputDevice.getDevice(id) != null && !destroyed) {
                padConnected(id)
            } },
                com.joeysretro.joey64.controls.NewPads.SETTLE_MS)
        }
        override fun onInputDeviceRemoved(id: Int) { PadIds.gone(id); padGone(id) }
        override fun onInputDeviceChanged(id: Int) {}
    }

    private fun padGone(id: Int) {
        pageKeyUps.unplug(id)
        goingPad = id
        try { padWent(id) } finally { goingPad = null }
        // After its card, which is where its player looks: from now on it isn't what was pressed last.
        if (lastPad == id) { lastPad = com.joeysretro.joey64.video.OtherScreen.NOBODY; lastPress = Press.Own }
        if (gameBy == id) gameBy = com.joeysretro.joey64.video.OtherScreen.NOBODY
        if (farPlayers().isEmpty()) { statsPlace.farGone(); followStats() }
    }

    private fun padWent(id: Int) {
        if (ff.held || ff.hold) { ff.gone(id); applyFastForward() }
        hotkeysEnd(hotkeyPresses.gone(id)); hats.gone(id)
        for (h in hotkeyPads.values) if (h.heldOn == id) h.heldOn = HotkeyPad.NONE
        for (k in macroKeys.keys.filter { it.first == id }) macroKeyUp(k.first, k.second)
        hotkeyPadOf.clear()  // an identical one may have a lower number now, if it had only just connected
        newPadQueue.removeAll { it.first == id }
        if (newPadShown?.first == id) {
            JLog.i(TAG, "controls: ${newPadShown?.second?.pad?.name} went while its card was up")
            newPadShown = null
            if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.NewPad) closeMenu()
        }
        val p = playerOfDevice.remove(id)
        rumbleAgain()  // even one nobody played on: a passed-on controller may have used its motor
        if (p == null) return
        val name = padNames.remove(id) ?: return
        if (p < 0 || playerOfDevice.values.any { it == p }) { JLog.i(TAG, "controls: $name went, player ${p + 1} still has a controller"); return }
        if (!gameLoaded || quitting || destroyed || overlay == null || p in leftOut) {
            JLog.i(TAG, "controls: $name went (player ${p + 1}), no game to pause (loaded $gameLoaded, overlay ${overlay != null})"); return
        }
        requeueNewPad()
        letGo(p)
        // Two at once (Bluetooth off, a two-pad dongle pulled): the second waits for the first card's answer (P5).
        if (waitingPlayer >= 0 && waitingPlayer != p) {
            if (goneQueue.none { it.first == p }) goneQueue += p to name
            JLog.i(TAG, "controls: $name (player ${p + 1}) disconnected too, asked about after player ${waitingPlayer + 1}")
            return
        }
        JLog.i(TAG, "controls: $name (player ${p + 1}) disconnected, the game waits for it")
        waitingPlayer = p
        if (!menuOpen) openMenu(force = true)
        val builtIn = PadDevices.builtIn() != null
        overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Disconnected(p, name, builtIn,
            touch = !builtIn && p == 0 && touch != null && touchSettings.show != com.joeysretro.joey64.touch.TouchShow.Never)
    }

    /** The player whose own controller [dev] is (Controls' Controller row), without giving it to a free player. */
    private fun ownerOf(dev: InputDevice): Int {
        val p = controls.players.indexOfFirst { it.device is DeviceChoice.Pad && PadDevices.matches(it.device, dev) }
        if (p >= 0) return p
        // A phone: a controller plays as the built-in player (claimFreePlayer).
        val b = controls.players.indexOfFirst { it.device == DeviceChoice.BuiltIn }
        return if (b >= 0 && PadDevices.builtIn() == null && (b == waitingPlayer || forNow(b))) b else -1
    }

    /** [p] plays on something else for now, or waits behind another disconnect card, until their controller is back. */
    private fun forNow(p: Int) = p in onBuiltIn || p in leftOut || p in onTouch || goneQueue.any { it.first == p }

    /** True when [id] is a player's own controller coming back (Controller disconnected, or one they're without for now). */
    private fun padBack(id: Int): Boolean {
        val dev = InputDevice.getDevice(id) ?: return false
        if (!PadDevices.isPad(dev) || PadDevices.isBuiltIn(dev)) return false
        val p = ownerOf(dev)
        if (p < 0 || (p != waitingPlayer && !forNow(p))) return false
        goneQueue.removeAll { it.first == p }
        JLog.i(TAG, "controls: ${dev.name} is back, player ${p + 1} plays on it again")
        playerOfDevice[id] = p; padNames[id] = controlsStore.padName(PadIds.of(dev), dev.name ?: "")
        playerBack(p, id)
        return true
    }

    // ---- New controller (newpad3 mockup 2026-11-17, joey64-notes docs/img/newpad3.png) ----
    // A controller that connects during a game: the new controller card over the paused game (screen 4), as Controls ›
    // Connecting says; one seen before with Ask once or Don't ask gets the pop-up (screen 7). A player's controller that
    // isn't there when the game starts: Controller disconnected's card, "<name> isn't connected" (screen 8).
    /** Controllers waiting for the card, with whether each connected during the game. */
    private val newPadQueue = ArrayList<Pair<Int, Boolean>>()
    /** The card up now: its device id and card. */
    private var newPadShown: Pair<Int, com.joeysretro.joey64.controls.NewPadCard>? = null
    /** Descriptors left unused this time (Not now on a controller seen before), until they connect again. */
    private val notNowThisPlay = HashSet<String>()
    /** Players whose controller wasn't connected at the start, still to ask about. */
    private val missingAtStart = ArrayList<Int>()
    /** The game's own widescreen option popup ([com.joeysretro.joey64.video.OwnWideNote]) is still to show at this start, after the controller cards. */
    private var ownWideWaiting = false
    private fun ownWideKey(): String? = com.joeysretro.joey64.video.OwnWideNote.key(gameMd5, startSave ?: "")

    /**
     * Another card takes the new controller card's place (Controller disconnected, Not enough space): the card goes back to
     * the front of the queue and comes up again after (settings audit 2026-12-10, P1: it was lost, and [newPadShown] left
     * set kept every later card away for the rest of the play).
     */
    private fun requeueNewPad() {
        val (id, _) = newPadShown ?: return
        newPadShown = null
        newPadQueue.removeAll { it.first == id }
        newPadQueue.add(0, id to true)
        JLog.i(TAG, "controls: the new controller card waits behind another card")
    }

    private fun newPadPending(id: Int) = newPadShown?.first == id || newPadQueue.any { it.first == id }

    /** In a netplay room (joined or hosted this play): no card may pause the game. */
    private fun inNetRoom() = net.inRoom || roomPlay

    private fun offerNewPad(id: Int, event: Boolean) {
        if (!newPadPending(id)) newPadQueue += id to event
    }

    private fun padConnected(id: Int) {
        InputDevice.getDevice(id)?.takeIf { gameLoaded && PadDevices.isPad(it) }?.let {
            preparePad(it)
            JLog.i(TAG, "motors: ${RumbleTo.say(this, it)}")
        }
        samePads()
        if (padBack(id)) return
        if (!gameLoaded || quitting || destroyed || overlay == null) return
        val d = InputDevice.getDevice(id) ?: return
        if (!PadDevices.isPad(d) || PadDevices.isBuiltIn(d)) return
        notNowThisPlay.remove(PadIds.of(d))
        if (!inNetRoom() && com.joeysretro.joey64.controls.NewPads.cardFor(controlsStore, d, event = true, second = secondOn) != null) {
            offerNewPad(id, event = true); showNextCard(); return
        }
        playerOfDevice.remove(id)
        val p = playerFor(d, id, event = false)
        if (newPadPending(id)) return
        pop("pad", InGamePopup.Kind.PadConnected, getString(R.string.ingame_pad_connected), d.name?.let { controlsStore.padName(PadIds.of(d), it) } ?: getString(R.string.ingame_pad_default_name),
            if (p >= 0) getString(R.string.ingame_pad_player, p + 1) else getString(R.string.ingame_pad_not_playing))
    }

    /** Dev starts and netplay starts: no controller cards at the start. */
    private fun cardsOffAtStart(): Boolean = listOf("env", "opts", "renderer", "driver").any { intent?.hasExtra(it) == true } ||
        android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null

    /** The game is up: players whose controller isn't connected, and new controllers already connected. Not for dev starts. */
    private fun connectAtStart() {
        if (!gameLoaded || quitting || destroyed || overlay == null) return
        val pads = PadDevices.pads()
        pads.forEach(::preparePad)
        if (cardsOffAtStart()) { pauseIfLost(); return }
        for (p in 0..3) {
            val d = controls.players[p].device
            if (d is DeviceChoice.Pad && pads.none { PadDevices.matches(d, it) }) missingAtStart += p
        }
        for (d in pads) if (!PadDevices.isBuiltIn(d) && playerOfDevice[d.id] == null) offerNewPad(d.id, event = false)
        ownWideWaiting = com.joeysretro.joey64.video.OwnWideNote.due(extrasOn, videoAtStart, cheatsAtStart, inNetRoom(),
            com.joeysretro.joey64.video.OwnWideNote.hidden(this, ownWideKey()))
        showNextCard()
    }

    /** The next card waiting (a missing controller first, then a new one), when no other card or menu is up. */
    private fun showNextCard(): Boolean {
        val o = overlay ?: return false
        if (!gameLoaded || quitting || destroyed || newPadShown != null || waitingPlayer >= 0 || menuOpen || o.screen != null) return false
        if (pauseIfLost()) return true
        samePads()
        while (goneQueue.isNotEmpty()) {
            val (p, name) = goneQueue.removeAt(0)
            if (p in onBuiltIn || p in leftOut || p in onTouch || playerOfDevice.values.any { it == p }) continue
            JLog.i(TAG, "controls: $name (player ${p + 1}) disconnected, the game waits for it")
            waitingPlayer = p
            openMenu(force = true)
            val builtIn = PadDevices.builtIn() != null
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Disconnected(p, name, builtIn,
                touch = !builtIn && p == 0 && touch != null && touchSettings.show != com.joeysretro.joey64.touch.TouchShow.Never)
            return true
        }
        while (missingAtStart.isNotEmpty()) {
            val p = missingAtStart.removeAt(0)
            val d = controls.players[p].device as? DeviceChoice.Pad ?: continue
            if (PadDevices.pads().any { PadDevices.matches(d, it) }) continue
            JLog.i(TAG, "controls: ${d.name} (player ${p + 1}) isn't connected at the start, the game waits for it")
            letGo(p)
            waitingPlayer = p
            openMenu(force = true)
            val builtIn = PadDevices.builtIn() != null
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.Disconnected(p, d.name, builtIn,
                touch = !builtIn && p == 0 && touch != null && touchSettings.show != com.joeysretro.joey64.touch.TouchShow.Never, atStart = true)
            return true
        }
        while (newPadQueue.isNotEmpty() && !inNetRoom()) {
            val (id, event) = newPadQueue.removeAt(0)
            val d = InputDevice.getDevice(id) ?: continue
            if (PadIds.of(d) in notNowThisPlay) continue
            val card = com.joeysretro.joey64.controls.NewPads.cardFor(controlsStore, d, event, second = secondOn) ?: continue
            JLog.i(TAG, "controls: ${card.logTitle}, asking which player (focus Player ${card.focus + 1})")
            newPadShown = id to card
            openMenu(force = true)
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NewPad(card)
            return true
        }
        if (ownWideWaiting) {
            ownWideWaiting = false
            JLog.i(TAG, "own widescreen option popup: the game has one and Widescreen stretches its picture")
            openMenu(force = true)
            o.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.OwnWide
            return true
        }
        return false
    }

    /** The card's answer: a player (0-3), or -1 for Not now (B too). */
    private fun newPadAnswer(player: Int) {
        val (id, card) = newPadShown ?: return
        newPadShown = null
        com.joeysretro.joey64.controls.NewPads.answer(controlsStore, card, InputDevice.getDevice(id), player)
        if (player < 0) {
            if (card.seen) notNowThisPlay += card.pad.descriptor
            playerOfDevice.remove(id)
            JLog.i(TAG, "controls: ${card.pad.name} not now")
        } else {
            JLog.i(TAG, "controls: ${card.pad.name} is player ${player + 1}")
            reloadControls()
        }
        closeMenu()
    }

    /** [p]'s own controller ([id]; null from the debug broadcast) is back: they play on it again. */
    private fun playerBack(p: Int, id: Int?) {
        if (onBuiltIn.remove(p)) {
            // The built-in controls go back to whoever they belong to.
            playerOfDevice.entries.removeAll { (d, q) -> q == p && d != id }
            letGo(p); players[p].setup = controls.players[p]
            if (p == 0) players[1].setup = controls.players[1]
        }
        if (p == builtInFor) builtInFor = -1
        leftOut.remove(p); onTouch.remove(p)
        rumbleAgain()
        if (unplugged.remove(p) && portsPresent and (1 shl p) == 0) { portsPresent = portsPresent or (1 shl p); NativeBridge.setPortsPresent(portsPresent) }
        if (p == waitingPlayer) {
            waitingPlayer = -1
            if (overlay?.screen is com.joeysretro.joey64.launcher.ingame.PauseScreen.Disconnected) closeMenu()
        }
    }

    private fun disconnected(choice: com.joeysretro.joey64.launcher.ingame.DisconnectChoice) {
        val p = waitingPlayer
        if (choice == com.joeysretro.joey64.launcher.ingame.DisconnectChoice.Quit) { waitingPlayer = -1; pauseActions.quit(); return }
        if (p < 0) { closeMenu(); return }
        when (choice) {
            com.joeysretro.joey64.launcher.ingame.DisconnectChoice.BuiltIn -> {
                val own = PadDevices.pads().filter { PadDevices.isBuiltIn(it) }
                if (own.isEmpty()) return
                for (d in own) playerOfDevice[d.id] = p
                letGo(p); playFor(p, builtInSetup(p, own.first()))
                onBuiltIn += p; builtInFor = p
                JLog.i(TAG, "controls: player ${p + 1} on the built-in controls until their controller is back")
            }
            com.joeysretro.joey64.launcher.ingame.DisconnectChoice.Touch -> {
                touch?.showNow()
                onTouch += p
                JLog.i(TAG, "controls: player 1 on the touch controls until their controller is back")
            }
            com.joeysretro.joey64.launcher.ingame.DisconnectChoice.WithoutThem -> {
                leftOut += p
                letGo(p)
                if (portsPresent and (1 shl p) != 0) { unplugged += p; portsPresent = portsPresent and (1 shl p).inv(); NativeBridge.setPortsPresent(portsPresent) }
                JLog.i(TAG, "controls: carrying on without player ${p + 1} until their controller is back")
            }
            else -> {}
        }
        waitingPlayer = -1
        closeMenu()
    }

    // ---- Not enough space to save (problem screens, screen 5) ------------------------------------------
    /**
     * A state, a screenshot or the game's own save that couldn't be written ([need] bytes) on a full disk: the popup over
     * the paused game says so. False (nothing shown) when there's room, so the failure was something else.
     */
    private fun noSpace(what: com.joeysretro.joey64.saves.NoSpace.What, need: Long, slot: String? = null, devFree: Long? = null, otherwise: () -> Unit = {}) {
        fun out() = overlay == null || quitting || destroyed
        if (need <= 0 || out()) { otherwise(); return }
        // The game's own save is written to Joey64's own files first (a picked data folder gets a copy).
        val tree = if (what == com.joeysretro.joey64.saves.NoSpace.What.GameSave) null
            else com.joeysretro.joey64.launcher.storage.DataFolders.current(this).treeUri
        uiScope.launch {
            // The folder's storage can be slow to answer, the more so when a write to it just failed.
            val place = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.joeysretro.joey64.saves.NoSpace.placeOf(this@MainActivity, tree) }
            val free = devFree ?: place.free
            if (free == null || !com.joeysretro.joey64.saves.NoSpace.isFull(free, need) || out()) { otherwise(); return@launch }
            JLog.e(TAG, "not enough space: ${what.name} needs $need bytes, ${place.kind} storage has $free free")
            requeueNewPad()
            if (!menuOpen) openMenu(force = true)
            (overlay?.screen as? com.joeysretro.joey64.launcher.ingame.PauseScreen.Restart)?.let { restartBehind = it }
            overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NoSpace(com.joeysretro.joey64.saves.NoSpace.text(com.joeysretro.joey64.launcher.text.ContextWords(this@MainActivity), what, slot, place.name, place.kind, free, need))
        }
    }

    /** The restart question the popup above took the place of, not answered yet: it comes back when the popup is closed. */
    private var restartBehind: com.joeysretro.joey64.launcher.ingame.PauseScreen.Restart? = null

    /** The game's own save couldn't be written: says so once, until a write works again. */
    private var saveRamWarned = false
    private val saveRamWatch = object : Runnable {
        override fun run() {
            if (destroyed) return
            val failed = NativeBridge.saveRamFailed()
            if (failed == 0L) saveRamWarned = false
            else if (!saveRamWarned && !menuOpen) {
                saveRamWarned = true
                noSpace(com.joeysretro.joey64.saves.NoSpace.What.GameSave, failed) { saveRamWarned = false }
            }
            fpsHandler.postDelayed(this, SAVE_RAM_POLL_MS)
        }
    }

    /** Load per-pad settings without claiming a player, changing the active pad or counting a press. */
    private fun preparePad(dev: InputDevice) {
        val key = PadDevices.hotkeysId(dev)
        hotkeyPads.getOrPut(key) { HotkeyPad(controlsStore.hotkeysFor(key)) }
        calibrationFor(dev, dev.id)
    }

    /** Switches the rumble and stick calibration to the pad that sent the last input. */
    private fun usePad(dev: InputDevice?, id: Int): Controllers.StickCal {
        padDeviceId = id
        return calibrationFor(dev, id)
    }

    private fun calibrationFor(dev: InputDevice?, id: Int): Controllers.StickCal {
        stickCals[id]?.let { return it }
        val profile = Controllers.profile(dev)
        // Read the live layout here. The settings scan is only for the log and can take a whole input frame.
        val layout = profile.toggle?.let { ", layout toggle " + (if (Controllers.toggleXbox(profile)) "Xbox" else "Nintendo") + " (${it.first})" }.orEmpty()
        gameIo.execute {
            JLog.i(TAG, "Pad: ${dev?.name} (" + "%04x:%04x".format(dev?.vendorId ?: 0, dev?.productId ?: 0) + "), profile ${profile.name}" +
                layout + Controllers.padDetails(dev))
        }
        return Controllers.stickCal(dev, stickPrefs).also { stickCals[id] = it }
    }

    private fun push(p: Int) {
        if (p == 2 && train.active) {
            NativeBridge.setTrainButtons(train.mask)
            return
        }
        val input = players[p]
        NativeBridge.setButtons(p, input.buttons())
        val (x, y) = input.stick()
        NativeBridge.setAnalog(p, 0, PlayerInput.toRetroStick(x), PlayerInput.toRetroStick(y))
        showHeld()
    }

    private val pageKeyHandler = Handler(Looper.getMainLooper())
    private val pageKeyUps = com.joeysretro.joey64.controls.PageKeyUps(
        post = { delay, action -> pageKeyHandler.postDelayed({ action() }, delay) },
        release = { p, code -> inputsOf(p).forEach { it.key(code, false) }; pushAll(p) }
    )

    private fun releaseAll() {
        pageKeyUps.reset()
        train.release()
        setRumbling(0)
        stopMacros()
        for (p in 0..3) { players[p].release(); push(p); NativeBridge.setAnalog(p, 1, 0, 0); NativeBridge.forgetTaps(p, 0xffff) }
    }

    /** The game goes off screen: a button or stick let go meanwhile isn't seen here. Tap to hold's buttons stay. */
    private fun letGoPads() {
        pageKeyUps.reset()
        train.release()
        stopMacros()
        for (p in 0..3) { players[p].releasePad(); push(p); NativeBridge.forgetTaps(p, 0xffff) }
    }

    /** A save state or load: buttons held by a tap and macros playing stop; buttons pressed now stay pressed. */
    private fun letGoHeld() {
        stopMacros()
        for (p in 0..3) { players[p].releaseLatches(); push(p) }
    }

    // Controls extras' Tap to hold (mockup 2026-11-08): a pop-up at the top left while a button is held by a tap.
    private var heldShown = ""
    private fun showHeld() {
        val parts = (0..3).mapNotNull { p -> players[p].latched().takeIf { it.isNotEmpty() }?.let { p to it } }
        val text = when (parts.size) {
            0 -> ""
            1 -> com.joeysretro.joey64.controls.heldLine(com.joeysretro.joey64.launcher.text.ContextWords(this), parts[0].second)
            else -> getString(R.string.ingame_held_many, parts.joinToString(getString(R.string.common_separator)) { (p, held) ->
                getString(R.string.ingame_held_player, p + 1, com.joeysretro.joey64.controls.latchLabel(com.joeysretro.joey64.launcher.text.ContextWords(this), held)) })
        }
        if (text == heldShown) return
        heldShown = text
        if (text.isEmpty()) overlay?.hide("held", waiting = true)
        else overlay?.show(InGamePopup("held", InGamePopup.Kind.Held, "", text, "", compact = true,
            stayMs = com.joeysretro.joey64.launcher.ingame.PopupQueue.UNTIL_HIDDEN))
    }

    // Controls extras' macros: the controller and key that started one, with its player, until it's let go.
    private val macroKeys = HashMap<Pair<Int, Int>, Pair<Int, com.joeysretro.joey64.controls.Macro>>()

    /** A macro's button for player [p] ([withHotkey]: the hotkey button is held): it plays, and the game never sees the button. */
    private fun macroKey(p: Int, code: Int, event: KeyEvent, withHotkey: Boolean): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        // Triggers that move the stick play no macro on their own (with the hotkey button they still do).
        if (!withHotkey && players[p].setup.stick.usesTriggers && com.joeysretro.joey64.controls.PadInput.Key(code) in com.joeysretro.joey64.controls.PadInput.TRIGGERS) return false
        val m = com.joeysretro.joey64.controls.Macro.forKey(players[p].setup.macros, code, withHotkey) ?: return false
        if (event.repeatCount == 0) {
            playMacro(p, m)
            macroKeys[event.deviceId to code] = p to m
        }
        return true
    }

    private fun playMacro(p: Int, m: com.joeysretro.joey64.controls.Macro) {
        if (com.joeysretro.joey64.achievements.RaHardcore.on()) { popHardcore(R.string.ingame_hardcore_off_macros); return } // 2026-11-16: no macros in Hardcore
        val steps = m.steps
        NativeBridge.playMacro(p, IntArray(steps.size) { steps[it].mask() },
            IntArray(steps.size) { PlayerInput.toRetroStick(steps[it].stickXY().first) },
            IntArray(steps.size) { PlayerInput.toRetroStick(steps[it].stickXY().second) },
            IntArray(steps.size) { steps[it].frames }, m.repeat)
        JLog.i(TAG, "macro: P${p + 1}, ${steps.size} steps${if (m.repeat) ", repeating" else ""}")
    }

    /** A macro's button let go: a repeating one stops after its pass; a Once one plays to its end. */
    private fun macroKeyUp(device: Int, code: Int): Boolean {
        val (p, m) = macroKeys.remove(device to code) ?: return false
        if (m.repeat) NativeBridge.stopMacro(p, false)
        return true
    }

    private fun stopMacros() {
        for (p in 0..3) NativeBridge.stopMacro(p, true)
        macroKeys.clear()
    }

    /** Pads already logged by [pauseByY], by their id. */
    private val noBackLogged = HashSet<String>()

    /** Pads whose Back button was pressed in this game screen, by their id ([AutoMap.hasBackButton]). */
    private val backPressed = HashSet<String>()

    /**
     * Whether hotkey button + Y opens the pause menu on [device] (queue 5n): it has no Back key ([AutoMap.hasBackButton]),
     * the Pause menu hotkey is still its default (Back on its own), and no hotkey is on hotkey button + Y.
     */
    private fun pauseByY(device: InputDevice?): Boolean {
        if (device == null || com.joeysretro.joey64.controls.AutoMap.hasBackButton(device.vendorId, device.productId, device.name ?: "",
                device.hasKeys(KeyEvent.KEYCODE_BACK)[0], PadIds.of(device) in backPressed)) return false
        if (!hotkeys.isAlone(HotkeyAction.PauseMenu) || hotkeys.keys[HotkeyAction.PauseMenu] != KeyEvent.KEYCODE_BACK) return false
        if (hotkeys.actionFor(KeyEvent.KEYCODE_BUTTON_Y, alone = false) != null) return false
        if (noBackLogged.add(PadIds.of(device))) JLog.i(TAG, "pad ${device.name}: no Back key, hotkey button + Y opens the pause menu")
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) event.device?.let { backPressed.add(PadIds.of(it)) }
        // The release of a button the Controls remap popup took (it closed on the press).
        if (com.joeysretro.joey64.launcher.controls.PadCapture.swallowRelease(event)) return true
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) pressedOn(event.device)
        // The menu is on the other screen, whose window never has the focus: its keys come through here.
        overlay?.farOpen?.let { return it.key(event) || super.dispatchKeyEvent(event) }
        val inGame = states != null && overlay != null && mine
        // A pad with an Xbox/Nintendo toggle (the RG477M): its Xbox position's codes as its Nintendo position sends them.
        Controllers.faceSeenLine(event)?.let { JLog.i(TAG, it) }
        val code = Controllers.faceKey(event.device, event.keyCode)
        val down = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        if (down) com.joeysretro.joey64.controls.TriggerDepth.ui.key(event.deviceId, code)
        if (down) com.joeysretro.joey64.controls.LastPad.note(event.deviceId)
        useHotkeys(event.device, event.deviceId)
        triggerKeys.key(event.deviceId, code)
        hotkeyPresses[event.deviceId, code]?.let { press ->
            // Its release ends what the press started. The game sees neither, also when the hotkey button was let go first.
            if (event.action == KeyEvent.ACTION_UP) { hotkeyPresses.take(event.deviceId, code); hotkeyUp(press); return true }
            // A pad that sends an axis and a key whose axis came first: the key's press is that same press, its release ends it.
            if (press.byAxis || event.repeatCount > 0) { press.byAxis = false; return true }
            // Pressed again: the release before never came here.
            hotkeyPresses.take(event.deviceId, code); hotkeyUp(press)
        }
        // The pause menu's button on its own (Back by default) opens it on the press (queue "After 0.2.9: menus act only on
        // a release whose press they saw"); its release, here or in the menu's window, does nothing.
        if (inGame && hotkeys.isAlone(HotkeyAction.PauseMenu) && code == hotkeys.keys[HotkeyAction.PauseMenu]) {
            if (down && !quitting && !menuOpen) openMenu()
            return true
        }
        // A macro's button let go (the hotkey button may already be up).
        if (event.action == KeyEvent.ACTION_UP && macroKeyUp(event.deviceId, code)) return true
        // The hotkey button held makes the next button a hotkey.
        val trainKey = train.active && inGame && event.device?.let { PadDevices.isBuiltIn(it) && playerFor(it, event.deviceId) == 0 } == true
        if (hotkeyHeld && down && code != hotkeys.button) train.cancelPrefix()
        if (inGame && code == hotkeys.button) {
            if (trainKey && down) train.beginPrefix(code)
            if (trainKey && event.action == KeyEvent.ACTION_UP) {
                val tap = train.finishPrefix()
                if (!event.isCanceled && tap != 0) {
                    NativeBridge.setTrainButtons(train.mask or tap)
                    NativeBridge.setTrainButtons(train.mask)
                }
            }
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) hotkeyPad.heldOn = event.deviceId
                // What this controller held with it ends; its hotkeys on their own, and another controller's, go on.
                KeyEvent.ACTION_UP -> { hotkeyPad.heldOn = HotkeyPad.NONE; hotkeysEnd(hotkeyPresses.withButtonOf(hotkeyPad, event.deviceId)); fastForwardHotkeyUp() }
            }
            return true
        }
        if (hotkeyHeld && inGame) {
            // Both edges are the hotkey's: the game never sees them. A release whose press went to the game (the button was
            // already down when the hotkey button came: L2 held as Z, then Select) is the game's (settings audit 2026-12-10:
            // it was taken here and Z stayed held); one whose press was a hotkey ended above.
            if (event.action == KeyEvent.ACTION_DOWN) hotkeys.actionFor(code, alone = false)?.let { action ->
                if (down) hotkeyDown(code, action, withButton = true)
                return true
            }
            // Then a macro on hotkey button + this button.
            val hp = playerFor(event.device, event.deviceId)
            if (hp >= 0 && macroKey(hp, code, event, withHotkey = true)) return true
            // A pad with no Back key: hotkey button + Y opens the pause menu (2026-11-27, queue 5n; + X is
            // the stats overlay), while the Pause menu hotkey is still Back on its own and no hotkey has +
            // Y. It opens on Y's press, as the pause menu hotkey does; nothing waits on Y's release (audit
            // 0.2.9 item 10: a lost release left Y held in the game and opened the menu on the next Y).
            if (code == KeyEvent.KEYCODE_BUTTON_Y && down && pauseByY(event.device)) { if (!quitting && !menuOpen) openMenu(); return true }
        }
        val p = playerFor(event.device, event.deviceId)
        if (down && p >= 0) playedBy(pressedOn(event.device))
        if (event.action == KeyEvent.ACTION_DOWN && (KeyEvent.isGamepadButton(event.keyCode) ||
                event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD)) { rumbleFollows(p, event.deviceId); if (p == 0) touch?.controllerUsed() }
        if (KeyEvent.isGamepadButton(code) || p >= 0) usePad(event.device, event.deviceId)
        // A hotkey on its own wins over the game's use of the button (the Hotkeys popup says so).
        if (inGame) hotkeys.actionFor(code, alone = true)?.let { action -> if (down) hotkeyDown(code, action, withButton = false); return true }
        // A macro consumes the release too. Claim its press before mirroring anything to the train.
        if (inGame && p >= 0 && macroKey(p, code, event, withHotkey = false)) return true
        if (trainKey && TrainController.button(code) != 0) {
            train.key(code, event.action == KeyEvent.ACTION_DOWN)
            NativeBridge.setTrainButtons(train.mask)
        }
        // In game, a pad button no player uses goes nowhere: handed to super, Android's fallback turns an unhandled
        // BUTTON_B into BACK, the pause menu (Xbox-layout pads: Auto map leaves B and Y unused; tester's Mini V2,
        // 2026-11-12). BACK itself isn't a gamepad button, so the menu still opens on Back.
        if (inGame && KeyEvent.isGamepadButton(code) && (p < 0 || inputsOf(p).none { it.uses(code) })) return true
        if (p < 0 || inputsOf(p).none { it.uses(code) }) return super.dispatchKeyEvent(event)
        if (inputLat && event.action == KeyEvent.ACTION_DOWN) noteInputLat(event.eventTime, true, 0)
        // A trigger whose axis has moved on this pad gives the game its axis only (past Stick feel's threshold): its
        // key copy, which many pads send at the first touch, would press L2 / R2 on a light squeeze (ARMSX2
        // 00c63a3b54, 2026-11-21). A release always goes through.
        val axisTrigger = (code == KeyEvent.KEYCODE_BUTTON_L2 && analogTriggers[event.deviceId]?.and(1) == 1) ||
            (code == KeyEvent.KEYCODE_BUTTON_R2 && analogTriggers[event.deviceId]?.and(2) == 2)
        if (event.action == KeyEvent.ACTION_UP && event.isCanceled && inGame && resumed && !menuOpen &&
            !quitting && !axisTrigger && hasWindowFocus() && gameDisplay?.pageTakesKeys() == true) {
            pageKeyUps.cancel(event.deviceId, code, p, gameDisplay?.keyFromPage == true, event.eventTime)
            return true
        }
        pageKeyUps.key(event.deviceId, code)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (!axisTrigger) inputsOf(p).forEach { it.key(code, true) }
            KeyEvent.ACTION_UP -> inputsOf(p).forEach { it.key(code, false) }
        }
        pushAll(p)
        return true
    }

    /** Per input device: bit 1 its left trigger's axis has moved, bit 2 its right one's (a pad's key copies are then left out). */
    private val analogTriggers = HashMap<Int, Int>()
    /** Triggers as L2 / R2 presses for the hotkeys on pads that send no trigger keys. */
    private val triggerKeys = com.joeysretro.joey64.controls.TriggerKeys()

    private val PUSHED_AXES = intArrayOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_X,
        MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK ||
            event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        // Not taken there, Android makes D-pad presses of it for this window, and those go the same way.
        overlay?.farOpen?.let { return it.motion(event) || super.dispatchGenericMotionEvent(event) }
        if (kotlin.math.abs(event.getAxisValue(MotionEvent.AXIS_X)) > 0.5f || kotlin.math.abs(event.getAxisValue(MotionEvent.AXIS_Y)) > 0.5f) pressedOn(event.device)
        val cal = usePad(event.device, event.deviceId)
        useHotkeys(event.device, event.deviceId)
        com.joeysretro.joey64.launcher.controls.PadCapture.note(event) // a remap capture over the paused game starts from these
        hotkeyHat(event)
        if (inputLat) noteInputLat(if (event.historySize > 0) event.getHistoricalEventTime(0) else event.eventTime, false, event.historySize)
        val p = playerFor(event.device, event.deviceId)
        // A stick pushed on purpose (not a resting stick's jitter) hides When no controller's touch controls.
        val pushed = p >= 0 && PUSHED_AXES.any { kotlin.math.abs(event.getAxisValue(it)) > 0.5f }
        if (pushed && p == 0) touch?.controllerUsed()
        // Pads whose triggers come only as BRAKE and GAS too.
        if (pushed || p >= 0 && (event.getAxisValue(MotionEvent.AXIS_BRAKE) > 0.5f || event.getAxisValue(MotionEvent.AXIS_GAS) > 0.5f)) { rumbleFollows(p, event.deviceId); playedBy(pressedOn(event.device)) }
        if (p < 0) return super.dispatchGenericMotionEvent(event)
        val inputs = inputsOf(p)
        val (lx, ly) = cal.apply(0, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        val (rx, ry) = cal.apply(1, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
        if (train.active && p == 0 && event.device?.let { PadDevices.isBuiltIn(it) } == true) {
            train.axes(ly, rx)
            NativeBridge.setTrainButtons(train.mask)
        }
        for (input in inputs) input.setAxes(lx, ly, rx, ry)
        // With the hotkey button held, left / right change the slot and don't reach the game (as the D-pad keys).
        // Nor does a direction that's a hotkey on its own.
        fun hot(code: Int) = hotkeyPresses[event.deviceId, code] != null || hotkeys.actionFor(code, alone = true) != null
        fun hat(axis: Int, low: Int, high: Int): Float {
            val v = event.getAxisValue(axis)
            return if (v == 0f || hotkeyHeld || hot(if (v < 0) low else high)) 0f else v
        }
        val hatX = hat(MotionEvent.AXIS_HAT_X, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT); val hatY = hat(MotionEvent.AXIS_HAT_Y, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
        for (input in inputs) input.setHat(hatX, hatY)
        // Analog triggers (Thor reports both keys and BRAKE/GAS axes).
        val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        triggerDepth.getOrPut(event.deviceId) { FloatArray(2) }.let { it[0] = lt; it[1] = rt }
        com.joeysretro.joey64.controls.TriggerDepth.ui.axes(event)
        // A pad whose triggers come only as axes (AYN and Retroid's trigger setting on Analog; a tester's Nova, 2026-11-30)
        // presses hotkey button + R2 / L2 through them (TriggerKeys); while one is a hotkey the game doesn't see it.
        for ((tcode, tdown) in triggerKeys.axes(event.deviceId, lt, rt)) axisKey(tcode, tdown)
        val moved = (if (lt > 0.05f) 1 else 0) or (if (rt > 0.05f) 2 else 0)
        val was = analogTriggers[event.deviceId] ?: 0
        if (moved and was.inv() != 0) {
            analogTriggers[event.deviceId] = was or moved
            JLog.i(TAG, "pad ${event.deviceId}: ${if (moved and 1 != 0 && was and 1 == 0) "L2" else "R2"} has an axis: its key copy left out")
            // A key copy pressed before its axis moved: let go of it, the axis holds the trigger from now on.
            for (input in inputs) {
                if (moved and 1 != 0) input.key(KeyEvent.KEYCODE_BUTTON_L2, false)
                if (moved and 2 != 0) input.key(KeyEvent.KEYCODE_BUTTON_R2, false)
            }
        }
        // Adaptive fast-forward: the speed follows the trigger, which the game doesn't see while it's the hotkey.
        val ffAdaptive = ff.heldBy(event.deviceId) && hotkeys.ffAdaptive
        if (ffAdaptive) {
            ff.trigger(event.deviceId, ffDepth(event.deviceId))
            NativeBridge.setFastForwardSpeed(ff.percent)
        }
        val lHot = hotkeyPresses[event.deviceId, KeyEvent.KEYCODE_BUTTON_L2] != null; val rHot = hotkeyPresses[event.deviceId, KeyEvent.KEYCODE_BUTTON_R2] != null
        val l = if (lHot || ffAdaptive && ffTrigger() == 0) 0f else lt; val r = if (rHot || ffAdaptive && ffTrigger() == 1) 0f else rt
        // On a pad that sends keys too, a trigger pressed as a hotkey is one by its key: the stick doesn't move with it.
        for (input in inputs) input.setTriggers(l, r, if (hot(KeyEvent.KEYCODE_BUTTON_L2)) 0f else l, if (hot(KeyEvent.KEYCODE_BUTTON_R2)) 0f else r)
        pushAll(p)
        return true
    }

    /** Settings › Audio for this game (All games, then its own Volume and Latency), before the stream opens. */
    private fun applyAudio(saveName: String?) {
        val a = com.joeysretro.joey64.audio.AudioStore(this).forGame(saveName)
        audioAtStart = a
        muted = a.on(com.joeysretro.joey64.audio.AudioKey.Mute)
        audioApps = a.on(com.joeysretro.joey64.audio.AudioKey.Apps)
        NativeBridge.setAudio(a.volume, a.on(com.joeysretro.joey64.audio.AudioKey.Mute), a.on(com.joeysretro.joey64.audio.AudioKey.Mono), a.ffMode, a.on(com.joeysretro.joey64.audio.AudioKey.KeepPitch), a.latencyMode)
        JLog.i(TAG, "audio settings: volume ${a.volume}, ff sound ${a.ffMode}, latency ${a.latencyMode}, play alongside other apps $audioApps")
        requestAudioFocus()
    }

    // Play alongside other apps Off (the default): the game takes audio focus while it runs, so other apps'
    // music or video pauses; given back on pause. On: no request, both mix.
    private var audioApps = false
    private var focusRequest: android.media.AudioFocusRequest? = null
    private fun requestAudioFocus() {
        if (audioApps || focusRequest != null) return
        val req = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_GAME)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setOnAudioFocusChangeListener { JLog.i(TAG, "audio focus change $it") }
            .build()
        focusRequest = req
        sound.run("focus") { JLog.i(TAG, "audio focus requested: ${it.requestAudioFocus(req)}") }
    }
    private fun abandonAudioFocus() {
        val req = focusRequest ?: return
        focusRequest = null
        sound.run("focus") { it.abandonAudioFocusRequest(req) }
    }

    /** A file:// game in no granted folder (set on [gameIo] by [resolveRom]). */
    @Volatile private var fileNeedsFolder: String? = null
    /** [switchGame] asked for that folder: how it goes on with it. It has [lateClose]'s claim, given back when this screen goes without that. */
    private var folderPickedInSwitch: (() -> Unit)? = null

    /**
     * Asks once for the folder of a file:// game (GammaOS Nano; 2026-11-30): Android's folder
     * picker opens at that folder; a grant that holds the file starts the game again through it, anything else closes
     * the game screen as a start that couldn't read its ROM.
     */
    private fun askFileFolder(path: String) {
        if (isFinishing) { reportGameState(loading = false); return }
        val pick = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE)
        com.joeysretro.joey64.launcher.storage.FileLaunch.pickerStart(path)?.let { pick.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, it) }
        try { @Suppress("DEPRECATION") startActivityForResult(pick, REQ_FILE_FOLDER) }
        catch (e: Exception) {
            JLog.e(TAG, "no folder picker for the ROM's folder: $e")
            reportGameState(loading = false); notStarted(cart = false, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
        }
    }

    private fun fileFolderPicked(resultCode: Int, data: android.content.Intent?) {
        val path = fileNeedsFolder.orEmpty()
        val tree = data?.data?.takeIf { resultCode == RESULT_OK }
        if (tree != null) {
            val launch = com.joeysretro.joey64.launcher.storage.FileLaunch
            gameIo.execute {
                val retained = launch.retainRead(launch.documentFor(listOf(tree), path) != null,
                    held = { contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission } },
                    take = { contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                runOnUiThread { if (!isFinishing && !isDestroyed) finishFolderPick(retained) }
            }
        } else {
            JLog.w(TAG, "no folder picked for the ROM")
            finishFolderPick(false)
        }
    }

    private fun finishFolderPick(retained: Boolean) {
        if (retained) {
            folderPickedInSwitch?.let { goOn ->
                JLog.i(TAG, "ROM folder granted: going on with the new game")
                folderPickedInSwitch = null; fileNeedsFolder = null
                fpsHandler.postDelayed(loadingTick, GameRead.SHOW_AFTER_MS)
                goOn(); return
            }
            JLog.i(TAG, "ROM folder granted: starting the game again")
            sessionEnd = "next"; endSession()
            finish()
            // Explicit, so the file:// data never counts as leaving the app (FileUriExposedException).
            RestartActivity.restart(this, android.content.Intent(intent).setClass(this, MainActivity::class.java).also { keepOutsideAnswer(it) })
            return
        }
        JLog.w(TAG, "the picked folder does not cover the ROM or its read permission was not retained")
        reportGameState(loading = false)
        notStarted(cart = false, why = com.joeysretro.joey64.launcher.GameStartFailed.Why.Unreadable)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        if (devBuild && requestCode == lsRequest && lsWaiting != null) {
            importLs(if (resultCode == RESULT_OK) data?.data else null)
            return
        }
        if (requestCode == REQ_FILE_FOLDER) { fileFolderPicked(resultCode, data); return }
        // A picker opened from the pause menu (GameOverlay.results).
        if (overlay?.results?.dispatchResult(requestCode, resultCode, data) != true) super.onActivityResult(requestCode, resultCode, data)
    }

    // In a netplay room (2026-11-10): a low-latency Wi-Fi lock while the game is on screen,
    // so Wi-Fi power saving doesn't hold packets back (Android applies it only in the foreground with the screen on).
    // Dev: --es env N64_NETPLAY_WIFILOCK=0 leaves it off, for the before/after.
    private var netWifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private fun netWifiLockSet(on: Boolean) {
        val inRoom = android.system.Os.getenv("N64_NETPLAY") != null || android.system.Os.getenv("N64_NETPLAY_SERVE") != null
        if (on && (!inRoom || android.system.Os.getenv("N64_NETPLAY_WIFILOCK") == "0")) return
        runCatching {
            if (on && netWifiLock == null) {
                val wm = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java) ?: return
                netWifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "joey64:netplay").apply {
                    setReferenceCounted(false)
                }
            }
            val l = netWifiLock ?: return
            if (on && !l.isHeld) {
                l.acquire()
                JLog.i(TAG, "netplay: low-latency Wi-Fi lock on (held ${l.isHeld})")
            } else if (!on && l.isHeld) {
                l.release()
                JLog.i(TAG, "netplay: low-latency Wi-Fi lock off")
            }
        }.onFailure { JLog.e(TAG, "netplay: Wi-Fi lock: $it") }
    }

    override fun onPause() {
        super.onPause()
        com.joeysretro.joey64.launcher.library.GameInFront.set(false)
        if (!mine) return
        if (!gameReady) { resumed = false; return }
        netWifiLockSet(false)
        batteryWatch.stop()
        session?.note("lifecycle", "paused")
        sessionMark()
        session?.interruptPlay()
        session?.writeOpen()
        // Before the game thread stops: a state load it turns down for that is then known to be for being off screen.
        resumed = false
        stopPortrait()
        NativeBridge.pause(true)
        abandonAudioFocus()
        // Leaving the game (quit, home, another app): its progress is kept while rc_client still has it.
        raCache?.keepNow()
        reportGameState(loading = false, playing = false)
        stats?.stop()
        touch?.setActive(false)
        letGoHotkeys()
        letGoPads()
        fpsHandler.removeCallbacks(gameSharkUp)
        gameSharkButton(false)
        setRumbling(0)
        stickCals.values.forEach { it.save(stickPrefs) }
        // A TV shows what is over the game screen now only without the game's window on it, and some of it (a permission) never stops this screen.
        if (onTv()) gameDisplay?.covered(keep = overlay?.farOpen != null && !isFinishing)
    }
    /**
     * Gone to the background (home, another app, the screen off): Android may end the process there without a word,
     * so the recovery state is written now (Settings › Saves › Recovery state's rules, as [recoveryTick]) and a picked
     * data folder gets the save RAM: coming back to Joey64 after that offers to carry on from here, not from the last
     * timed recovery state minutes before (queue "Never lose progress when Android kills the app", 2026-11-13).
     */
    override fun onStop() {
        warmBoost(false) // off screen: nobody watches the wait (launchGame binds again when the surface is back)
        super.onStop()
        if (gameDisplay?.veiled != true) gameDisplay?.front(false)
        held?.hide()
        if (mine && started && speed != null) { speedMeter.cut(); speedFlush(false); speed?.ended() }
        // Problems sent without a connection: the library sends them too, but someone who starts games from a frontend never sees it.
        if (mine) { val app = applicationContext; Thread({ com.joeysretro.joey64.reports.ProblemReports.sendWaiting(app) }, "joey64-problems").start() }
        if (!mine || isFinishing || quitting || !started) return
        session?.let { s -> s.background(System.currentTimeMillis()); s.action("background"); s.writeOpen() }
        val st = states ?: return
        if (recoveryEveryMs > 0 && !roomPlay && !freezeHoldsRecovery()) stateHandler.post {
            if (stateAction("recovery") { st.saveRecovery(GameStates.Recovery.BACKGROUND) }) JLog.i(TAG, "recovery state: written on going to the background")
            recoverySpacing.done(android.os.SystemClock.elapsedRealtime())
        }
        stateHandler.post { takeLastPicture(1000); pushSaves(this, st.saveName); if (!quitting) { keepLastPicture(this); if (!roomPlay) com.joeysretro.joey64.sync.SyncCenter.duringPlay(this, st.saveName) } }
    }
    override fun onResume() {
        super.onResume()
        com.joeysretro.joey64.launcher.library.GameInFront.set(true)
        if (!mine) return
        if (gameReady) resumeGame() else resumed = true
        startTurn.resume()
    }

    private fun resumeGame() {
        // Quitting: the game stands still until its quit save is taken, which can wait behind another save.
        if (!menuOpen && !hotkeyPaused && !quitting) NativeBridge.pause(false)
        if (started) { reportGameState(loading = false); requestAudioFocus() }
        // The folder may have changed meanwhile (a sync, a file manager, another card).
        if (started && savesOpts.increment) states?.lookAgain()
        // After the write onStop asked for, on the same thread: a crash from here on is one while playing.
        if (started && !roomPlay) states?.let { st -> stateHandler.post { st.recoveryCameBack() } }
        if (started && speedTry != null && speedDrew) speed?.again()
        // Written now, not at the next tick: an end within 5 s of coming back read the old bgSince and was filed as a
        // background kill with no log excerpt (code review 2026-12-05 of a68a0762).
        session?.let { s -> s.foreground(); if (started) s.action("resume"); s.writeOpen() }
        session?.tick(false, NativeBridge.framesRun(), NativeBridge.framesDrawn(), android.os.SystemClock.elapsedRealtime())
        resumed = true
        gameDisplay?.front(true)
        touch?.setActive(touchActive())
        if (portraitEnabled) syncPortrait()
        netWifiLockSet(true)
        batteryWatch.start()
        stats?.start()
        if (!menuOpen && !hotkeyPaused && !quitting) setRumbling(NativeBridge.rumble())
        if (!rumbleWatcher.isAlive) rumbleWatcher.start()
    }
    // Item 31 (dev, --es env N64_GAME_STATE=1, Android 13+): tell the system a game is being played
    // (GameManager.setGameState, as ARMSX2 and DroidDeck do), so OEM game modes and the thermal/power
    // policy know. Interruptible gameplay while running, loading during the ROM load, none while paused.
    private fun reportGameState(loading: Boolean, playing: Boolean = true) {
        if (Build.VERSION.SDK_INT < 33 || android.system.Os.getenv("N64_GAME_STATE") != "1") return
        val gm = getSystemService(android.app.GameManager::class.java) ?: return
        val mode = if (playing) android.app.GameState.MODE_GAMEPLAY_INTERRUPTIBLE else android.app.GameState.MODE_NONE
        try {
            gm.setGameState(android.app.GameState(loading, mode))
            JLog.e(TAG, "game state: loading $loading, mode $mode")
        } catch (e: Exception) {
            JLog.e(TAG, "setGameState: $e")
        }
    }

    /**
     * The play's session written with its ending ([sessionEnd]), once. onDestroy calls it, and so does each restart right
     * before [RestartActivity.restart]: RestartActivity ends this process before onDestroy runs, so a planned restart's
     * session was left open and the next start sent it as Android's "signal" (player reports 157, 170, 171, 186, 187,
     * 2026-11-30: settings and GPU trial restarts shown as problems).
     */
    /** A play started outside the library ([launchGame]), recorded in the library when the game screen ends. */
    private data class FrontendPlay(val md5: String, val wall: Long, val uptime: Long)
    private var frontendPlay: FrontendPlay? = null

    /**
     * Adds [frontendPlay] to the library (play time, last played, so Recently played and Continue see it), when the
     * ROM is a library game. Uptime, as the library counts plays: time asleep isn't played. Once per game screen.
     */
    private fun recordFrontendPlay() {
        val fp = frontendPlay ?: return
        frontendPlay = null
        val seconds = (android.os.SystemClock.uptimeMillis() - fp.uptime) / 1000
        if (seconds <= 0) return
        val app = applicationContext
        gameIo.execute {
            try {
                val db = com.joeysretro.joey64.launcher.data.LibraryDb.get(app)
                val id = db.gameIdByMd5(fp.md5)
                if (id == null) JLog.i(TAG, "play from outside the library: not a library game, not recorded")
                else { db.recordPlay(id, fp.wall, seconds); JLog.i(TAG, "play from outside the library: game $id, $seconds s recorded") }
            } catch (e: Exception) { JLog.w(TAG, "play from outside the library: not recorded ($e)") }
        }
    }

    private fun endSession() {
        recordFrontendPlay()
        session?.let { s ->
            netStats.json()?.let { s.put("netplay", it) }
            if (netNames.isNotEmpty()) s.put("maskNames", org.json.JSONArray(netNames.values.toList()))
            // The mean work a frame (not fast-forward) for the reports' driver ranking (drvspeed, screen 4)
            if (gameLoaded) NativeBridge.workTotals(speedBuf)
            val wf = speedBuf[1] - workBase[1]
            if (gameLoaded && wf > 0) s.put("workMs", Math.round((speedBuf[0] - workBase[0]) / wf * 100) / 100.0)
            // A core stuck in a frame (endStuckProcess follows): its own ending, not a quit. A host alone in its room
            // is waiting for the other players, not stuck (report 3037). The GPU lost keeps its own.
            if (sessionEnd != "gpu" && gameLoaded && NativeBridge.coreStuckMs() > STUCK_MS && !netStats.hostAlone) sessionEnd = "stuck"
            // A quit while the freeze check is sure the game locked up (FROZEN in the log).
            else if (sessionEnd == "quit" && freezeCheck?.frozen == true) sessionEnd = "frozen"
            sessionMark()
            s.finish(sessionEnd)
        }
        session = null
    }

    override fun onDestroy() {
        fpsHandler.removeCallbacks(waitingForSource)
        lookup?.cancel()

        stopPortrait()
        endPage()
        gameAway(false)
        if (folderPickedInSwitch != null) { folderPickedInSwitch = null; lateClose.release() }
        val hadTurn = switchTurn.end(this)
        lookupClaim.cancel()
        lookup = null
        // Closed before its picture, with no newer start to take them on: the games closed for it keep their places.
        if (isFinishing && !(owner === this && endClosedOnes()) && !handedOver && (hadTurn || !switching) && (owner == null || owner === this)) endsAtPicture.drop()
        startRead.cancel() // a start left while its file is read: the next one doesn't wait for the rest of it
        warmBoost(false)
        if (warmHandedOff) { warmHandedOff = false; com.joeysretro.joey64.video.PipelineWarmup.gameEnded(applicationContext) }
        rg353pEligible.set(false)
        paceDeadline.stop()
        gameDisplay?.destroy()
        stopHdr()
        micSilencedCb?.let { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).unregisterAudioRecordingCallback(it) }
        micSilencedCb = null
        // The Hardcore pause-hold thread, if one was made (audit 0.2.10 Low 2: one idle thread per game screen otherwise).
        if (pauseHoldLazy.isInitialized()) pauseHoldThread.shutdownNow()
        if (notStartedYet === this) notStartedYet = null
        if (!folderReserved) { uiScope.cancel(); super.onDestroy(); return }
        if (trialRestarting) {
            gameIo.execute { com.joeysretro.joey64.launcher.storage.DataFolderMove.closeGame() }
            super.onDestroy()
            return
        }
        held?.hide(); held = null
        if (isFinishing) {
            com.joeysretro.joey64.video.TexConvert.playing(this, null)
            fpsHandler.removeCallbacks(sessionTick)
            endSession()
        }
        fpsHandler.removeCallbacks(saveRamWatch)
        getSystemService(android.hardware.input.InputManager::class.java)?.unregisterInputDeviceListener(padListener)
        sound.unwatch()
        uiScope.cancel()
        debugStick?.let { unregisterReceiver(it) }
        debugButtons?.let { unregisterReceiver(it) }
        debugDump?.let { unregisterReceiver(it) }
        debugLogs?.let { unregisterReceiver(it) }
        debugProblem?.let { unregisterReceiver(it) }
        debugRaEvent?.let { unregisterReceiver(it) }
        debugHardcore?.let { unregisterReceiver(it) }
        debugEnv?.let { unregisterReceiver(it) }
        debugDisplay?.let { unregisterReceiver(it) }
        destroyed = true
        livePack?.end(); livePack = null
        stats?.destroy()
        netChip?.remove()
        raPopups?.stop()
        raCache?.stop()
        touch?.destroy()
        overlay?.destroy()
        // Quit before the trial saw a picture: not the GPU's doing, so the start doesn't count against Auto's trial (code
        // audit 3, p1 L7). Since the one-try trial (2026-11-15) a counted start steps the driver down at once, and a black
        // screen is the watch's to fail (trialNoPicture), so every quit is let off, not only one in the first 5 s:
        // 2026-11-15 night, Odin 2 Portal, a start ended 1 s in (frames drawn, not yet lit) moved ARMSX2 to Gen8.
        if (isFinishing && gameLoaded && trial != null) cancelTrial()
        if (owner === this && lastPicture.get() == null) takeLastPicture(300)
        val stopped = if (owner === this) NativeBridge.stop().also { owner = null } else if (owner == null && !switching) NativeBridge.stop() else true
        trialClosed()
        if (owner == null && !switching) {
            com.joeysretro.joey64.achievements.RaHardcore.gameEnded()
            if (stopped) com.joeysretro.joey64.achievements.RaBridge.localGameEnded()
        }
        // Also a game a switch has stopped already ([stopCore]), its close over or not: the save is that one's.
        val late = !stopped || leftInDriver || lateClose.took(lateKey)
        if (late) closeLate(startSave)
        // The save RAM and a 64DD disk save written as the core stopped, into a picked data folder: on [gameIo], after
        // any start still copying and before the next one (a disk save is 64.9 MB; code audit 2, finding 1).
        // A core that hasn't stopped yet writes them later: closeLate has the push then.
        if (!late) startSave?.let { save -> val app = applicationContext; val disks = drive?.saveNames.orEmpty(); gameIo.execute { pushSaves(app, save, disks); keepLastPicture(app); com.joeysretro.joey64.sync.SyncCenter.afterPlay(app, save) } }
        // Never got as far as a game. On [gameIo], so a start still being prepared has its turn by then.
        if (startSave == null) applicationContext.let { app -> gameIo.execute { if (syncTurn != 0) com.joeysretro.joey64.sync.SyncCenter.notPlayed(app, syncTurn) } }
        // Closed on purpose (Back, or a frontend sending the next game): no recovery state is due.
        if (isFinishing && states != null) { stateHandler.removeCallbacks(recoveryTick); if (!keepRecovery && !roomPlay) states?.endRecovery() }
        if (saveWaits != null && GameStates.onSaveWaits === saveWaits) GameStates.onSaveWaits = null
        if (saveMoved != null && GameStates.onSaveMoved === saveMoved) GameStates.onSaveMoved = null
        if (states != null) {
            val st = states
            stateHandler.post {
                st?.closed()
                // After the last disk change and only once the core has stopped.
                if (!late) drive?.let { RestartActivity.romCache.done(it.dir.path) }
            }
            stateThread.quitSafely()
        }
        // After a start still being read. A core that hasn't stopped may still have its disk open: the next tidying takes that.
        val restartPath = if (isFinishing) null else launcherString(EXTRA_ROM_PATH)
        gameIo.execute { romInUse?.let { if (!late || HeldRom.isHeld(it)) romDone(it, restartPath) } }
        // Wait for the final save push on this same serial executor, or for the late one.
        if (!late) gameIo.execute { com.joeysretro.joey64.launcher.storage.DataFolderMove.closeGame() }
        else lateClose.whenClosed { com.joeysretro.joey64.launcher.storage.DataFolderMove.closeGame() }
        super.onDestroy()
    }

    /**
     * Debug builds only: lets adb move the analog sticks, which `input keyevent` cannot, for
     * scripted testing. Example (left stick down for 200 ms):
     *   adb shell am broadcast -a com.joeysretro.joey64.STICK --ei x 0 --ei y 32767 --ei ms 200
     * --ei stick 1 targets the right stick (C buttons).
     */
    private var debugStick: BroadcastReceiver? = null
    /**
     * Debug builds: presses player 1's N64 buttons from adb (2026-11-14: adb's key presses come from a device that's no
     * player's, so scripted checks couldn't play; the Paper Mario glitch). Through the touch controls' path, so the
     * game sees them as player 1's:
     *   adb shell am broadcast -a com.joeysretro.joey64.BUTTONS --es press A,DRight --ei ms 300
     * Names: A B Z Start L R DUp DDown DLeft DRight CUp CDown CLeft CRight. Held for ms (default 150), then let go;
     * a new press replaces the one held. With the STICK broadcast, enough to walk and fight.
     */
    private var debugButtons: BroadcastReceiver? = null
    private var debugDump: BroadcastReceiver? = null
    private var debugLogs: BroadcastReceiver? = null
    private var debugProblem: BroadcastReceiver? = null
    private var debugRaEvent: BroadcastReceiver? = null
    private var debugHardcore: BroadcastReceiver? = null
    private var debugEnv: BroadcastReceiver? = null
    private var debugDisplay: BroadcastReceiver? = null

    private fun registerDebugStick() {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val handler = Handler(Looper.getMainLooper())
        debugStick = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val stick = i.getIntExtra("stick", 0)
                NativeBridge.setAnalog(0, stick, i.getIntExtra("x", 0), i.getIntExtra("y", 0))
                handler.postDelayed({ NativeBridge.setAnalog(0, stick, 0, 0) }, i.getIntExtra("ms", 150).toLong())
            }
        }
        var buttonsOff: Runnable? = null
        debugButtons = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val names = (i.getStringExtra("press") ?: "").split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                var bits = 0
                for (n in names) {
                    val b = com.joeysretro.joey64.controls.N64Button.entries.firstOrNull { it.name.equals(n, ignoreCase = true) }
                    if (b == null) { JLog.e(TAG, "debug BUTTONS: no N64 button $n"); return }
                    bits = bits or (1 shl b.retroBit)
                }
                buttonsOff?.let { handler.removeCallbacks(it) }
                players[0].touchBits = bits; push(0)
                buttonsOff = Runnable { players[0].touchBits = 0; push(0) }.also { handler.postDelayed(it, i.getIntExtra("ms", 150).toLong()) }
            }
        }
        // Problem screens (2026-11-08), checks without pulling a controller or filling the disk:
        // adb shell am broadcast -a com.joeysretro.joey64.PROBLEM --es what disconnect [--ei player 1] [--es name "8BitDo Pro 2"]
        //   (the player's controller went), back (it came back), nospace | nospace-shot | nospace-save (a full disk: 1 MB free),
        //   net-paused | net-outofstep | net-left [--es name Sam] (the netplay cards, no room needed), screenshot (the hotkey's).
        debugProblem = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                JLog.i(TAG, "debug PROBLEM: ${i.getStringExtra("what")}")
                val mb = 1024L * 1024
                when (i.getStringExtra("what")) {
                    "disconnect" -> {
                        val p = i.getIntExtra("player", 0).coerceIn(0, 3)
                        // As if this were the player's only controller (on the Thor, player 1 also has the built-in one).
                        playerOfDevice.entries.removeAll { it.value == p }
                        playerOfDevice[-99] = p; padNames[-99] = i.getStringExtra("name") ?: "8BitDo Pro 2"
                        padGone(-99)
                    }
                    "back" -> if (waitingPlayer >= 0) playerBack(waitingPlayer, null) else (onBuiltIn + leftOut + onTouch).firstOrNull()?.let { playerBack(it, null) }
                    // The screenshot hotkey without the chord (taking the stock preview pictures, 2026-11-12).
                    "screenshot" -> hotkeyScreenshot()
                    // Any hotkey by its name: --es what hotkey --es name TexPackToggle
                    "hotkey" -> HotkeyAction.entries.firstOrNull { it.name == i.getStringExtra("name") }?.let { hotkey(it) }
                    "nospace" -> noSpace(com.joeysretro.joey64.saves.NoSpace.What.State, 4 * mb, slotName(currentSlot()), devFree = mb)
                    "nospace-shot" -> noSpace(com.joeysretro.joey64.saves.NoSpace.What.Screenshot, 900 * 1024L, devFree = mb / 2)
                    "nospace-save" -> noSpace(com.joeysretro.joey64.saves.NoSpace.What.GameSave, 290 * 1024L, devFree = 100 * 1024L)
                    "resolution" -> stepUpscale(i.getIntExtra("step", 1))
                    "restart-fails" -> { devRestartFails = true; restartForSettings(); stateHandler.post { devRestartFails = false } }
                    // The crash flush's Java path: an uncaught exception on the main thread (the log shows the flush).
                    "crash-java" -> throw RuntimeException("PROBLEM crash-java (debug)")
                    // Black frame insertion turned on / off mid-game, as Game settings › Video does (5j), nothing saved.
                    "bfi-on", "bfi-off" -> {
                        val (aw, ah) = com.joeysretro.joey64.video.VideoApply.aspect(video, extrasOn.shape)
                        NativeBridge.setDisplay(aw, ah, video.integerMode, i.getStringExtra("what") == "bfi-on")
                    }
                    // A live pak swap as the Paks card makes one (5a): --ei player 1-4 --es pak memory|rumble|none, nothing saved.
                    "pak" -> NativeBridge.setOptionsLive(arrayOf("mupen64plus-pak${i.getIntExtra("player", 1)}"), arrayOf(i.getStringExtra("pak") ?: "memory"))
                    // The netplay cards without a room (F2 step 2 checks): another player's menu is open, the games are
                    // out of step, a player left. Their room-only buttons (Leave) quit to the library as in a room.
                    "net-paused" -> overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetPaused(2, i.getStringExtra("name") ?: "Sam")
                    "net-outofstep" -> { if (!menuOpen) openMenu(); overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetOutOfStep(true) }
                    "net-left" -> { if (!menuOpen) openMenu(); overlay?.screen = com.joeysretro.joey64.launcher.ingame.PauseScreen.NetLeft(2, i.getStringExtra("name") ?: "Sam") }
                }
            }
        }
        // adb shell am broadcast -a com.joeysretro.joey64.DUMP --es name snap1  -> files/dumps/snap1.bin
        debugDump = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                // Internal storage: adb and run-as can't read the external files folder on the Flip.
                val dir = File(filesDir, "dumps").apply { mkdirs() }
                NativeBridge.dumpRam(File(dir, "${i.getStringExtra("name") ?: "ram"}.bin").absolutePath)
            }
        }
        // adb shell am broadcast -a com.joeysretro.joey64.LOGS  -> cache/share/joey64-logs-<time>.zip (what Settings › About › Share logs sends; the log line names it)
        debugLogs = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                JLog.i(TAG, "log: zipped to ${LogFiles.zip(ctx)}")
            }
        }
        // adb push ev.json /sdcard/Android/data/com.joeysretro.joey64/files/ra_event.json
        // adb shell am broadcast -a com.joeysretro.joey64.RA_EVENT  -> hands that rcheevos event JSON to the
        // listeners as if the core had sent it (pop-up checks without a real unlock); --es file x.json for another file;
        // --ez expired true puts up the Sign-in expired pop-up as a refused kept sign-in would (false takes it back)
        debugRaEvent = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                if (i.hasExtra("expired")) { com.joeysretro.joey64.achievements.RaBridge.debugExpired(i.getBooleanExtra("expired", true)); return }
                // --ez fake true|false: RA_FAKE's made-up account and sets (and leaderboards) in the game's process, whose
                // launcher (RA_FAKE's receiver) may be gone.
                if (i.hasExtra("fake")) { com.joeysretro.joey64.achievements.RaBridge.debugFakeAccount(i.getBooleanExtra("fake", true)); return }
                val f = File(getExternalFilesDir(null), i.getStringExtra("file") ?: "ra_event.json")
                val text = try { f.readText() } catch (e: Exception) { JLog.e(TAG, "RA_EVENT: can't read $f: $e"); return }
                // One event per line, sent a second apart (an unlock, then what follows it).
                val lines = text.lines().filter { it.isNotBlank() }
                lines.forEachIndexed { n, line -> handler.postDelayed({ Thread { com.joeysretro.joey64.achievements.RaBridge.onEvent(line) }.start() }, n * i.getLongExtra("gap", 1000L)) }
            }
        }
        // adb shell am broadcast -a com.joeysretro.joey64.HARDCORE --ez on true|false  -> RetroAchievements Hardcore on or off
        // for the running game (on restarts it; RaHardcore). The Settings row and its pop-ups come with their mockups.
        debugHardcore = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                if (owner == null) { JLog.w(TAG, "HARDCORE: no game running"); return }
                val on = i.getBooleanExtra("on", true)
                runOnUiThread { hardcoreMidGame(on) }
            }
        }
        // adb shell am broadcast -a com.joeysretro.joey64.ENV --es set "N64_PACE_GRID=0,N64_PACE_LOG=1"  -> dev switches changed
        // mid-game, for A/B runs without a relaunch ("KEY=" unsets; only the switches dev_env.h lists change live).
        debugEnv = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val kvs = i.getStringExtra("set") ?: run { JLog.w(TAG, "ENV: no --es set"); return }
                NativeBridge.setDevEnv(kvs)
            }
        }
        // adb shell am broadcast -a com.joeysretro.joey64.DISPLAY --es show off|game|menu -> Other screen for this play; --es press far|own: as if that controller was pressed last
        debugDisplay = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                i.getStringExtra("press")?.let { lastPress = if (it == "far") Press.FarPad else Press.Own; playedBy(if (it == "far") -99 else com.joeysretro.joey64.video.OtherScreen.OWN) }
                i.getStringExtra("show")?.let { gameDisplay?.want = com.joeysretro.joey64.video.ScreenWants.dev(it) }
            }
        }
        for ((receiver, action) in listOf(debugStick to "com.joeysretro.joey64.STICK", debugButtons to "com.joeysretro.joey64.BUTTONS", debugDump to "com.joeysretro.joey64.DUMP",
                debugLogs to "com.joeysretro.joey64.LOGS", debugRaEvent to "com.joeysretro.joey64.RA_EVENT",
                debugProblem to "com.joeysretro.joey64.PROBLEM", debugHardcore to "com.joeysretro.joey64.HARDCORE",
                debugEnv to "com.joeysretro.joey64.ENV", debugDisplay to "com.joeysretro.joey64.DISPLAY")) {
            val filter = IntentFilter(action)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else registerReceiver(receiver, filter)
        }
    }

    private val rg353pEligible = java.util.concurrent.atomic.AtomicBoolean()
    companion object {
        private val rg353pRenderer = Rg353pRenderer()
        private const val MIC_POLL_MS = 250L
        private const val SYNC_PRESS_MS = 800L
        private const val REQUEST_MIC = 6401 // the Voice Recognition Unit's microphone (askMicForVoice)
        /** The environment keys Settings set at the last game start (not --es env's), cleared at the next one. */
        private val settingsEnvKeys = HashSet<String>()
        /** A core in one frame this long is stuck (a frame takes ms): no quit save is taken from it. */
        private const val STUCK_MS = 2000L
        private const val STUCK_SAVE_WAIT_MS = 10_000L
        /** The folder picker for a file:// game ([askFileFolder]); GameOverlay's registry codes start at 0x10000. */
        private const val REQ_FILE_FOLDER = 4201
        /**
         * The instance whose surface, pause and stop calls reach the native side: the one that loaded the game. A ROM
         * handed over while the game screen is already open makes a second instance; the first one's surfaceDestroyed,
         * onPause and onDestroy used to take the surface and the game away from it (black screen at 0 fps, Thor
         * 2026-11-06). Null while no game is loaded, when any instance may set the surface.
         */
        private var owner: MainActivity? = null
        /** The game [switchGame] closed: its save name, its states, and whether its core hadn't stopped yet. */
        private class ClosedGame(val save: String?, val states: GameStates?, val late: Boolean)
        private val switchTurn = SwitchTurn<MainActivity, ClosedGame>()
        /** The games closed for a start that hasn't shown its picture yet. */
        private val endsAtPicture = com.joeysretro.joey64.states.EndsAtPicture()
        private const val PICTURE_POLL_MS = 100L
        /** A game is being played in a netplay room (its Settings pages grey what a room can't have). */
        val playingInRoom: Boolean get() = owner?.roomPlay == true
        private const val INTERP_POLL_MS = 1_000L
        /** A game is up in this process (the launcher offers no recovery while one is). */
        val gameRunning get() = owner != null
        /** A game was loaded in this process; the core cannot load a second one, so a new ROM restarts the process. */
        private var gameLoaded = false
        /** The newest game screen given a ROM, until its game starts or it closes: the next start replaces it. */
        private var notStartedYet: MainActivity? = null
        private const val SHUTDOWN_POLL_MS = 500L
        /** The driver trial's watch (gputry mockup 2026-11-15): how often, and how long a start gets. */
        private const val TRIAL_POLL_MS = 500L
        private const val PREP_POLL_MS = 200L
        private const val WARM_POLL_MS = 100L
        /** Smooth start: the most it waits for the main warm-up to end, then for the second-driver one to start. */
        private const val WARM2_MAIN_MS = 7_000L
        private const val WARM2_START_MS = 5_000L
        /** A warm-up with no new build for this long is stalled: it's asked to stop and the game loads (CX-1219-047). */
        private const val WARM_STALL_MS = 15_000L
        /** The longest a game start waits for a healthy warm-up. */
        private const val WARM_MAX_MS = 90_000L
        private const val WARM_STOP_GRACE_MS = 3_000L
        private const val WARM_KILL_GRACE_MS = 2_000L
        private const val PREP_SHOW_AFTER_MS = 500L
        /** The watch gives up after this long without a picture, skipping the core's wait if it still runs (a stuck
         *  start is the trial's and the hang monitor's). */
        private const val PREP_WATCH_MAX_MS = 300_000L
        private const val PREP_RATE_MS = 8_000L
        /** [swapWatch] looks as often as the run loop tries (every 250 ms). */
        private const val SWAP_POLL_MS = 250L
        /** [SwapStall]: 5 s of failed creates make a picked driver a failed load, 2 s one that Auto tries. */
        private const val SWAP_PICK_MS = 5_000L
        private const val SWAP_PICK_RISES = 14
        private const val SWAP_AUTO_MS = 2_000L
        private const val SWAP_AUTO_RISES = 6
        /** When in a play with a texture pack its picture is taken (2026-11-15): past the title screens in most games. */
        private const val TEXPACK_SHOT_MS = 60_000L
        private const val SPEED_POLL_MS = 1_000L
        private const val LOOK_POLL_MS = 50L
        private const val SPEED_FLUSH_MS = 30_000L
        private const val TRIAL_NO_FRAME_MS = 10_000L
        private const val TRIAL_BLACK_MS = 20_000L
        private const val TRIAL_BLACK_MAX_MS = 60_000L
        /** How long the card says which driver comes next before the game screen restarts. */
        private const val TRIAL_CARD_MS = 1_500L
        private const val NET_POLL_MS = 250L
        private const val NET_BLOCKED_MS = 3_000L
        /** How often the game screen checks whether the game's own save was written (Not enough space to save). */
        private const val SAVE_RAM_POLL_MS = 3_000L
        /** Game start and quit file work, one job at a time in order, for every instance (they share cache/current.rom and saves/). */
        private val gameIo = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "joey64-gameio") }
        /** A game whose core didn't stop in time, until its save is in the data folder ([closeLate]). */
        private val lateClose = LateClose(NativeBridge::stopLeft, watch = { Thread(it, "joey64-late-stop").start() }, io = { gameIo.execute(it) },
            failed = { what, e -> JLog.e(TAG, "late close: $what failed: $e") })
        /** The non-exported alias Joey64's own game starts go through (manifest; [fromJoey64]). */
        const val GAME_START = "com.joeysretro.joey64.GameStart"
        /** An intent for the game screen through [GAME_START]: use it for every start from inside Joey64. */
        fun gameStart(context: Context): Intent = Intent().setClassName(context, GAME_START)
        /** switchGame -> the next process: the ROM already unpacked, and its save name. */
        const val EXTRA_ROM_PATH = "com.joeysretro.joey64.ROM_PATH"
        private const val HELD_ROM_MS = 30_000L
        const val EXTRA_SAVE_NAME = "com.joeysretro.joey64.SAVE_NAME"
        /** switchGame -> the next process: this game was sent by another app, so Continue on Play applies ([outsideStart]). */
        const val EXTRA_OUTSIDE_START = "com.joeysretro.joey64.OUTSIDE_START"
        /** The launcher: load this state once the game is up, [STATE_AUTO] (Continue) or [STATE_RECOVERY] (after a crash). */
        const val EXTRA_LOAD_STATE = "com.joeysretro.joey64.LOAD_STATE"
        /** The launcher: [EXTRA_LOAD_STATE] is a state the user chose to play in Casual with Hardcore wanted ("Play from this state?"). */
        const val EXTRA_CASUAL_STATE = "com.joeysretro.joey64.CASUAL_STATE"
        /** A Restart now from a Hardcore play: the restarted play is Casual (it loads a state) and says so. */
        const val EXTRA_WAS_HARDCORE = "com.joeysretro.joey64.WAS_HARDCORE"
        /** Hardcore turned on mid-game in an overclocked play ([restartInHardcore]): this start plays in Hardcore. */
        const val EXTRA_HARDCORE_PLAY = "com.joeysretro.joey64.HARDCORE_PLAY"
        /** The ROM as the user has it (the archive in the ROMs folder), for recently played. */
        const val EXTRA_SOURCE_URI = "com.joeysretro.joey64.SOURCE_URI"
        const val EXTRA_SOURCE_NAME = "com.joeysretro.joey64.SOURCE_NAME"
        /** The library's title (pause menu, recently played). */
        const val EXTRA_TITLE = "com.joeysretro.joey64.TITLE"
        /** The name the user gave the game (Rename); [EXTRA_TITLE] stays the file's. */
        const val EXTRA_OWN_NAME = "com.joeysretro.joey64.OWN_NAME"
        /** The ROM's MD5 (.z64 order), from the launcher: Auto pak looks it up without hashing the ROM again. */
        const val EXTRA_MD5 = "com.joeysretro.joey64.MD5"
        /** The library's header game code ("NALE"): a game's default Crop edges known before the held picture goes up. */
        const val EXTRA_GAME_CODE = "com.joeysretro.joey64.GAME_CODE"
        /** The library's "CRC1-CRC2-CC": the game's own shader list is known before the ROM is unpacked (PipelineRecords). */
        const val EXTRA_HEADER_KEY = "com.joeysretro.joey64.HEADER_KEY"
        /**
         * Joey64's own restarts and switches (switchGame, Restart now): the ROM's MD5 as it was hashed off the main thread
         * for the start before, so the next start's Auto renderer needn't hash it in onCreate (code audit 3, M18). Unlike
         * [EXTRA_MD5] it doesn't mean the library started the game.
         */
        const val EXTRA_KNOWN_MD5 = "com.joeysretro.joey64.KNOWN_MD5"
        /** [EndsAtPicture][com.joeysretro.joey64.states.EndsAtPicture]'s games, from the process that closed them. */
        const val EXTRA_ENDS_AT_PICTURE = "com.joeysretro.joey64.ENDS_AT_PICTURE"
        /**
         * The launcher's mark for a game on the state-request wanted list (boolean): the host keeps the state ring in
         * [stateRingDir] this play. Read after quit: meta.json there, {"version":1,"playSeconds":N,"entries":[{"path",
         * "takenAt" (ms since 1970),"playAt" (s of play),"drew3d"}]}, oldest first; a new play of the game starts it over.
         */
        const val EXTRA_STATE_RING = "com.joeysretro.joey64.STATE_RING"
        /** Where the host keeps a game's state ring (EXTRA_STATE_RING). */
        fun stateRingDir(ctx: android.content.Context, md5: String): File = File(ctx.filesDir, "states/ring/$md5")
        private const val SESSION_TICK_MS = 5_000L
        private const val FREEZE_POLL_MS = 1_000L
        /** A still picture with no controller read this long holds the recovery state back (FreezeCheck); tried again after RETRY. */
        private const val FREEZE_RECOVERY_HOLD_MS = 2_000L
        private const val FREEZE_RECOVERY_RETRY_MS = 10_000L
        /** A 64DD disk's cartridge, as a content URI (F-Zero X Expansion Kit: F-Zero X (Japan)); without it a disk boots alone. */
        const val EXTRA_DD_CART = "com.joeysretro.joey64.DD_CART"
        /** Play together: host a room, "port:players:auto" (N64_NETPLAY_SERVE); with [EXTRA_NETPLAY_JOIN] "127.0.0.1:port:own player". */
        const val EXTRA_NETPLAY_HOST = "com.joeysretro.joey64.NETPLAY_HOST"
        /** Play together: join the room at "host:port:player" (N64_NETPLAY). */
        const val EXTRA_NETPLAY_JOIN = "com.joeysretro.joey64.NETPLAY_JOIN"
        /** Play together: this player's name in the room (N64_NETPLAY_NAME). */
        const val EXTRA_NETPLAY_NAME = "com.joeysretro.joey64.NETPLAY_NAME"
        /** Play together, the host: the joiners' one-time keys by place, "k1,k2,k3,k4" (N64_NETPLAY_KEYS, read by the room). */
        const val EXTRA_NETPLAY_KEYS = "com.joeysretro.joey64.NETPLAY_KEYS"
        /** Play together, a joiner: its one-time key (N64_NETPLAY_KEY: the core registers with it). */
        const val EXTRA_NETPLAY_KEY = "com.joeysretro.joey64.NETPLAY_KEY"
        private val NETPLAY_ENV = listOf("N64_NETPLAY", "N64_NETPLAY_SERVE", "N64_NETPLAY_NAME", "N64_NETPLAY_KEYS", "N64_NETPLAY_KEY", "N64_NETPLAY_RB_CAP")
        /** Extras only Joey64's own starts may carry ([fromJoey64]); a start from another app has them dropped. */
        private val LAUNCHER_EXTRAS = listOf(EXTRA_ROM_PATH, EXTRA_SAVE_NAME, EXTRA_LOAD_STATE, EXTRA_SOURCE_URI, EXTRA_SOURCE_NAME,
            EXTRA_TITLE, EXTRA_OWN_NAME, EXTRA_MD5, EXTRA_GAME_CODE, EXTRA_HEADER_KEY, EXTRA_KNOWN_MD5, EXTRA_ENDS_AT_PICTURE, EXTRA_DD_CART, EXTRA_NETPLAY_HOST, EXTRA_NETPLAY_JOIN, EXTRA_NETPLAY_NAME,
            EXTRA_NETPLAY_KEYS, EXTRA_NETPLAY_KEY, EXTRA_PLAY_NOTE, EXTRA_CASUAL_STATE, EXTRA_WAS_HARDCORE, EXTRA_HARDCORE_PLAY, EXTRA_OUTSIDE_START,
            com.joeysretro.joey64.launcher.library.GameLauncher.EXTRA_IS_DISK, com.joeysretro.joey64.launcher.library.GameLauncher.EXTRA_NEEDS_CART)
        const val STATE_AUTO = "auto"
        /** Play's popup set Continue on Play (Y, Always do this; E4 2026-11-11): the line shown as the game opens. */
        const val EXTRA_PLAY_NOTE = "com.joeysretro.joey64.PLAY_NOTE"
        /** A driver-trial restart's one-time token for the outside start's Continue on Play answer (prefs [TRIAL_RESTART_PREFS]). */
        const val EXTRA_TRIAL_TOKEN = "com.joeysretro.joey64.TRIAL_TOKEN"
        const val TRIAL_RESTART_PREFS = "trial_restart"
        const val STATE_RECOVERY = "recovery"
        /** How long the GPU-lost pop-up shows before the game screen closes. */
        private const val GPU_LOST_CLOSE_MS = 3_000L
        /** "slot:<n>": the state in StateSlots' slot n (the Saves page's Play from here). */
        const val STATE_SLOT = "slot:"
        /** The first release that saved the game's border with a state's picture (0.2.6, 2026-11-22 10:50 -0600; 066e105c). */
        const val BORDERS_SAVED_FROM = 1_795_366_227_000L
        /** How often a disk change is looked at. */
        private const val DISK_LOOK_MS = 100L
        private const val SRM_PUSH_MS = 30_000L
        /** "Every few minutes" (2026-11-05). */
        /** The pause menu's "Press GameShark button": how long it holds it (2026-11-07: a second). */
        private const val GAMESHARK_PRESS_MS = 1_000L
        /** The hotkey's shortest hold: a few frames, so a quick tap reaches the game. */
        private const val GAMESHARK_MIN_MS = 200L
        /** Touch controls in portrait: the picture's top, 115 px of a 2400 px phone (mockup screen 6). */
        private const val PORTRAIT_TOP_PER_MILLE = 48
        /** A touch fast-forward held this long is "while held"; shorter is a tap. */
        private const val TOUCH_HOLD_MS = 400L
        /** ffShown with No limit: the pop-up shows the speed reached. */
        private const val FF_REAL = -1
        private const val UPSCALE_KEY = "mupen64plus-parallel-rdp-upscaling"
        private const val VOLUME_FIRST_REPEAT_MS = 400L
        private const val VOLUME_REPEAT_MS = 150L
        private const val STATE_TIMEOUT_MS = 10_000
        const val TAG = "Joey64"
        // Bundled in assets/drivers/ (see assets/licenses/): Turnip (Mesa freedreno).
        const val TURNIP = "libvulkan_freedreno.so"
        // Same file name in its own folder: the driver is loaded by that name
    }
}
