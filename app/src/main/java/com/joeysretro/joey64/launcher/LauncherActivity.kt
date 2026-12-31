package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.theme.ConsoleColour
import com.joeysretro.joey64.launcher.theme.shellPage
import com.joeysretro.joey64.launcher.settings.lastSettings
import com.joeysretro.joey64.LogFiles
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.JoeyToast
import com.joeysretro.joey64.launcher.screens.SettingsScreen
import com.joeysretro.joey64.launcher.screens.ControlsScreen
import com.joeysretro.joey64.launcher.screens.UpdatePopup
import com.joeysretro.joey64.launcher.update.UpdateModel
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.keepPressedFocus
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.HintRow
import com.joeysretro.joey64.launcher.components.abovePadKeyboard
import com.joeysretro.joey64.launcher.components.LauncherRail
import androidx.compose.runtime.DisposableEffect
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.RailPlace
import com.joeysretro.joey64.launcher.controls.KeyNormaliser
import com.joeysretro.joey64.launcher.layout.ProvideScreenLayout
import com.joeysretro.joey64.launcher.screens.FirstRunScreen
import com.joeysretro.joey64.launcher.screens.ImportScreen
import com.joeysretro.joey64.launcher.screens.LibraryScreen
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer

/**
 * The app's home (plan, decision 2): first run (a ROMs folder, then Import from RetroArch) until
 * it's finished, then the library.
 * Opening Joey64 from its icon lands here; a frontend or file manager that hands over a ROM goes
 * straight to the game screen (MainActivity), as before.
 */
// RestrictedApi: androidx.core's ComponentActivity marks its override of the public
// Activity.dispatchKeyEvent as library-internal, so lint flags the override and the super call.
@SuppressLint("RestrictedApi")
class LauncherActivity : ComponentActivity() {
    companion object {
        /**
         * Between onStart and onStop: the game screen's process restart waits until Android has saved the library's
         * state (MainActivity.afterLauncherSaved), or the library is dropped from the task when the process goes.
         */
        @Volatile var started = false
    }

    private val isTv by lazy { com.joeysretro.joey64.launcher.layout.Tv.isTv(this) }
    private val keys = KeyNormaliser(tv = { isTv }, leaveTouchMode = {
        val v = window.decorView
        if (v.isInTouchMode) (v.findFocus() ?: v).requestFocusFromTouch()
    }) { super.dispatchKeyEvent(it) }
    private val model: LibraryModel by viewModels()
    private val importModel: ImportModel by viewModels()
    private val fzModel: FzImportModel by viewModels()
    private val updates: UpdateModel by viewModels()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Joey64's keyboard first, and nothing of what's pressed on it is noted: its keys spell what's typed.
        if (com.joeysretro.joey64.launcher.components.PadKeyboard.key(event, isTv, window.decorView)) return true
        if (com.joeysretro.joey64.launcher.components.PadKeyboard.session == null) InputTrace.key(event)
        return keys.dispatch(event)
    }

    private val lidTouch = com.joeysretro.joey64.controls.LidTouch()
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) com.joeysretro.joey64.launcher.components.PadKeyboard.tapped = true
        if (com.joeysretro.joey64.launcher.components.PadKeyboard.session == null) InputTrace.touch(ev)
        return lidTouch.filter(ev) { super.dispatchTouchEvent(it) } ?: super.dispatchTouchEvent(ev)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        InputTrace.mark("window focus ${if (hasFocus) "gained" else "lost"}")
        // Again on every return: Android's folder picker (first run, Add folder) and other apps' screens bring the
        // status and navigation bars back, and they stayed over the launcher (portrait check 2026-12-05 on the PC
        // emulator: the bottom bar's names were under the navigation bar after the first-run folder pick).
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onPause() {
        InputTrace.mark("pause")
        super.onPause()
    }

    // Input trace (InputTrace): the screen going off and on, and controllers coming and going, around a lid close.
    private val screenEvents = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            InputTrace.mark(when (i.action) { android.content.Intent.ACTION_SCREEN_OFF -> "screen off"
                android.content.Intent.ACTION_SCREEN_ON -> "screen on"; else -> "unlocked" })
        }
    }
    private val padEvents = object : android.hardware.input.InputManager.InputDeviceListener {
        private fun name(id: Int) = android.view.InputDevice.getDevice(id)?.let { "'${it.name}' id $id" } ?: "id $id"
        override fun onInputDeviceAdded(id: Int) = InputTrace.mark("input device added ${name(id)}")
        override fun onInputDeviceRemoved(id: Int) { com.joeysretro.joey64.controls.PadIds.gone(id); InputTrace.mark("input device removed id $id") }
        override fun onInputDeviceChanged(id: Int) = InputTrace.mark("input device changed ${name(id)}")
    }

    // A controller's stick moved: its hints again (a TV remote has no stick).
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        if (isTv && event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)) com.joeysretro.joey64.launcher.layout.RemoteKeys.padMoved()
        return super.dispatchGenericMotionEvent(event)
    }

    private var raFake: android.content.BroadcastReceiver? = null
    private var debugShow: android.content.BroadcastReceiver? = null

    // A picked data folder holds a copy of the settings (SettingsMirror): a changed copy comes in
    // when the launcher comes up, and changes (Settings, a game's pause menu or hotkeys) go out.
    /** A TV connected while the library is up brings Settings' TV output row. Android repeats the library on it by itself. */
    private val tvWatch = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = note()
        override fun onDisplayChanged(id: Int) = note()
        override fun onDisplayRemoved(id: Int) {}
        fun note() { if (com.joeysretro.joey64.video.OtherScreen.tv(this@LauncherActivity) != null) com.joeysretro.joey64.video.OtherScreen.noteTv(this@LauncherActivity) }
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (!isTv) {
            getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(tvWatch, android.os.Handler(android.os.Looper.getMainLooper()))
            tvWatch.note()
        }
        // Settings that came in: every screen starts again, so none keeps (and later saves) the old ones.
        com.joeysretro.joey64.saves.SettingsMirror.sync(this) { runOnUiThread { if (!isFinishing && !isDestroyed) recreate() } }
        com.joeysretro.joey64.video.DriverMirror.syncSoon(this)
    }

    // Texture packs (mockup texpacks4): with the launcher up no game is played, so a conversion waiting on one
    // goes on, and PNG packs still to convert start (a pack that waited for room is tried again).
    /** Screen orientation's Use it for (orient mockup 2026-12-07): the library held one way, or turning with the device. */
    fun applyTurn() {
        requestedOrientation = com.joeysretro.joey64.video.ScreenTurn.library(com.joeysretro.joey64.video.VideoStore(this).all())
    }

    override fun onResume() {
        super.onResume()
        com.joeysretro.joey64.launcher.gamesettings.OwnSettings.changes++ // a play may have changed its game's own
        applyTurn()
        // Again on every resume (2026-11-29: devices with a 60/120 Hz switch): a rate changed in the system's settings
        // while Joey64 was in the background reaches Frame pacing's Auto and Black frame insertion's greying.
        com.joeysretro.joey64.video.ScreenRefresh.update(this)
        InputTrace.mark("resume")
        val app = applicationContext
        Thread {
            try { com.joeysretro.joey64.launcher.storage.FolderNames.warm(app) } catch (e: Exception) { com.joeysretro.joey64.JLog.w("Joey64Folders", "storage names: $e") }
            com.joeysretro.joey64.video.TexConvert.playing(app, null)
            // A picked pack can remain playable by URI while the converter
            // copies it. Do not change the index during a data-folder move.
            try {
                com.joeysretro.joey64.launcher.storage.TextureDestination.acquire(app.noBackupFilesDir)?.use {
                    com.joeysretro.joey64.video.TexPackStore(app).queueLegacy()
                }
            } catch (e: Exception) {
                com.joeysretro.joey64.JLog.w("Joey64TexPacks", "Older pack copy deferred: ${e.javaClass.simpleName}")
            }
            com.joeysretro.joey64.video.TexConvert.kick(app)
        }.start()
    }

    // A conversion notification tapped: Settings › Video with that game's chip, on its Texture pack row.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        texOpen(intent)
    }

    private fun texOpen(i: android.content.Intent?) {
        val save = i?.getStringExtra(com.joeysretro.joey64.video.TexConvert.EXTRA_SAVE) ?: return
        com.joeysretro.joey64.video.TexConvert.openPanel.value = save to (i.getStringExtra(com.joeysretro.joey64.video.TexConvert.EXTRA_TITLE) ?: save)
        i.removeExtra(com.joeysretro.joey64.video.TexConvert.EXTRA_SAVE)
    }

    override fun onStop() {
        com.joeysretro.joey64.saves.SettingsMirror.pushSoon(this)
        // A game it started covers it now: the game takes its new place in the list while hidden, from Search too.
        model.hiddenBehindGame()
        model.loadingCovered()
        super.onStop()
        started = false
        getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(tvWatch)
    }

    override fun onDestroy() {
        try { unregisterReceiver(screenEvents) } catch (_: IllegalArgumentException) {}
        getSystemService(android.hardware.input.InputManager::class.java)?.unregisterInputDeviceListener(padEvents)
        raFake?.let { unregisterReceiver(it) }
        debugShow?.let { unregisterReceiver(it) }
        super.onDestroy()
    }

    // English plurals and digits where the app has no translation for the device's language (AppLanguage, issue #10).
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.joeysretro.joey64.launcher.text.AppLanguage.apply(this, base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.joeysretro.joey64.video.ScreenRefresh.update(this)
        super.onCreate(savedInstanceState)
        com.joeysretro.joey64.video.HdrUpgrade.start(this)
        com.joeysretro.joey64.Controllers.init(this)
        applyTurn()
        // Settings' GPU driver lists only this GPU family's drivers (VideoChoices.driversFor).
        com.joeysretro.joey64.video.VideoChoices.gpuFamily = com.joeysretro.joey64.video.VideoChoices.familyOf(this)
        // Analog-only triggers press L2 / R2 for the library's pages (TriggerKeys.Callback).
        window.callback = com.joeysretro.joey64.controls.TriggerKeys.Callback(window.callback)
        // The session log (files/logs) starts here when the app opens to the launcher, so first run, the
        // import and library reads are in what a tester sends, not only what happens once a game is up.
        LogFiles.start(this, intent)
        com.joeysretro.joey64.reports.ReportSender.startCrashDelivery(applicationContext)
        com.joeysretro.joey64.JLog.i("Joey64", com.joeysretro.joey64.launcher.text.AppLanguage.logLine(this, baseContext))
        // GammaOS Nano still holds the screens: nothing drawn here would show (2026-12-06).
        if (com.joeysretro.joey64.GammaOsNano.holdsScreens()) { com.joeysretro.joey64.JLog.w("Joey64", com.joeysretro.joey64.GammaOsNano.WHY); finish(); return }
        InputTrace.mark("library opened")
        // system broadcasts only (screen on / off, unlocked), so not exported
        val screenFilter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_SCREEN_OFF); addAction(android.content.Intent.ACTION_SCREEN_ON)
            addAction(android.content.Intent.ACTION_USER_PRESENT)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenEvents, screenFilter, android.content.Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenEvents, screenFilter)
        getSystemService(android.hardware.input.InputManager::class.java)?.registerInputDeviceListener(padEvents, null)
        texOpen(intent)
        // Not on a recreated screen: that one said it already.
        if (savedInstanceState == null) GameStartFailed.carried(intent)
        // Thermal fallback moved from Video to Emulation (2026-11-08): the store moves an older Video file's
        // value over as it opens, before Video can write that file again without it.
        com.joeysretro.joey64.emulation.EmuStore(this)
        // Quit saves staged in Joey64's own storage that a process ended before they were in the data folder.
        com.joeysretro.joey64.states.GameStates.commitAllLater(this)
        // Unpacked games that earlier plays left in the cache.
        cacheDir.let { dir -> Thread({ com.joeysretro.joey64.RestartActivity.romCache.tidyOld(dir) }, "joey64-tidy").start() }
        com.joeysretro.joey64.OldDrivers.tidyLater(this)
        // RetroAchievements: the kept account signs in now, so Settings shows it with its points.
        com.joeysretro.joey64.achievements.RaBridge.init(this)
        // Debug builds: adb shell am broadcast -a com.joeysretro.joey64.RA_FAKE --ez on true shows the
        // signed-in RetroAchievements tab with a made-up account (no sign-in, nothing sent).
        if (com.joeysretro.joey64.BuildConfig.DEBUG) {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    // --ez hold true|false alone: sign-in waits at "Signing in…" and sends nothing.
                    if (i.hasExtra("hold")) com.joeysretro.joey64.achievements.RaBridge.debugHoldSignIn = i.getBooleanExtra("hold", false)
                    else com.joeysretro.joey64.achievements.RaBridge.debugFakeAccount(i.getBooleanExtra("on", true))
                }
            }
            val filter = android.content.IntentFilter("com.joeysretro.joey64.RA_FAKE")
            androidx.core.content.ContextCompat.registerReceiver(this, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            raFake = receiver
            // adb shell am broadcast -a com.joeysretro.joey64.SHOW --es what <screen>: a screen that can't
            // otherwise be reached without changing the device's setup, with made-up data, for checks (light
            // mode). update, update-downloading, update-permission, update-failed (add -testing for a
            // testing build): the updater's prompts, whose buttons only close them. first-run, data, import:
            // the setup pages, shown over the library (nothing on them is kept); none goes back.
            // art-line, art-busy, art-offline, art-off: the Library's box art line with made-up state (nothing fetched).
            // boxart-reset: every downloaded or not-found cover is looked up again now (custom and
            // hidden ones stay), for checking the box-art source; the old files are overwritten as found.
            // size: the launcher laid out at another screen's size, `--es size 512x384` (dp; off goes back).
            // lost-folder: the first ROM folder counts as one that can't be reached (its games greyed, the popup asks
            // again); Try again or lost-folder-off brings it back.
            // reports-ask: the reports question over the library; reports-send: a report now, even if one
            // went today (to files/dev_reports_base when it exists, e.g. a local wrangler dev through adb reverse).
            // net-reach-<n>: the next rooms take UPnP state n (upnp.h: 3 no router, 4 refused, 5 shared address,
            // 6 every outside port taken) instead of the router's; net-reach-off goes back.
            // net-room: Your room for the first game with a made-up second player, nothing hosted (Close the room ends it);
            // net-joining: "Joining Sam's room…" with nothing behind it (B cancels).
            // turn-portrait, turn-landscape: the launcher asks Android for that orientation, the same configuration
            // change as turning the device (GitHub issue 15), without touching the device's rotation settings; turn-off
            // gives it back to the sensor.
            val show = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    val what = i.getStringExtra("what") ?: return
                    if (what.startsWith("turn-")) requestedOrientation = when (what) {
                        "turn-portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        "turn-landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    else if (what == "size") com.joeysretro.joey64.launcher.layout.DevScreen.size = com.joeysretro.joey64.launcher.layout.DevScreen.parse(i.getStringExtra("size"))
                    else if (what == "boxart-reset") model.debugResetArt()
                    else if (what == "warmup") com.joeysretro.joey64.video.PipelineWarmup.kick(applicationContext, i.getStringExtra("md5s")?.split(',')?.filter { it.isNotBlank() })
                    // The library's import step for these header keys (CRC1-CRC2-CC), as if they were its games, then the warm-up.
                    else if (what == "pipes") {
                        val keys = i.getStringExtra("keys")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
                        Thread {
                            try {
                                val n = com.joeysretro.joey64.video.PipelineRecords.prefetch(applicationContext, keys)
                                com.joeysretro.joey64.JLog.i("Joey64Warm", "pipeline records (dev): $n of ${keys.size} games have lists")
                            } catch (e: Exception) { com.joeysretro.joey64.JLog.w("Joey64Warm", "pipeline records (dev): $e") }
                            com.joeysretro.joey64.video.PipelineWarmup.kick(applicationContext, null)
                        }.start()
                    }
                    else if (what.startsWith("art-")) model.debugArtLine(what)
                    else if (what == "reports-ask") model.debugAskReports()
                    else if (what == "state-ask" || what == "state-ask-problem") model.debugAskState(what.endsWith("problem"))
                    else if (what == "reports-send") model.debugSendReports()
                    else if (what == "folder-refused") model.folderWasRefused()
                    else if (what == "lost-folder" || what == "lost-folder-off") model.debugLostFolder(what == "lost-folder")
                    else if (what.startsWith("net-reach-")) com.joeysretro.joey64.netplay.PlayTogether.debugRouterState = what.removePrefix("net-reach-").toIntOrNull()
                    else if (what == "net-room") model.debugRoom()
                    else if (what.startsWith("net-turned")) model.debugRoom(com.joeysretro.joey64.netplay.PlayTogether.Turned("Taylor", what.removePrefix("net-turned").removePrefix("-")))
                    else if (what.startsWith("net-version")) model.netOtherVersion("Alex", what.removePrefix("net-version").removePrefix("-").removePrefix("older"))
                    else if (what == "net-joining") com.joeysretro.joey64.netplay.PlayTogether.debugJoining()
                    else if (what.startsWith("net-")) model.debugNetEnded(what)
                    else if (what.startsWith("update")) updates.debugShow(what) else model.debugSetupPage(what.takeIf { it == "first-run" || it == "data" || it == "import" || it == "ra-setup" })
                }
            }
            val showFilter = android.content.IntentFilter("com.joeysretro.joey64.SHOW")
            androidx.core.content.ContextCompat.registerReceiver(this, show, showFilter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            debugShow = show
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Android 15 enforces edge-to-edge. On older devices a focused popup can otherwise
        // leave the navigation bar's black background across the bottom tabs.
        if (android.os.Build.VERSION.SDK_INT < 35) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        hideSystemBars()
        // Inside a FocusSafeFrame: a focus request from the view tree that finds a Compose element gone is refused there.
        setContentView(com.joeysretro.joey64.launcher.components.FocusSafeFrame(this).apply {
            addView(androidx.compose.ui.platform.ComposeView(this@LauncherActivity).apply {
                setContent { androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.update.LocalUpdates provides updates) { LauncherApp(model, importModel, fzModel, updates) } }
            })
        })
    }
}

@Composable
private fun LauncherApp(model: LibraryModel, importModel: ImportModel, fzModel: FzImportModel, updates: UpdateModel) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = lastSettings)
    val scope = rememberCoroutineScope()
    val s = settings
    // Until the settings are read the page is black, as the window is: OLED black mustn't flash navy at start.
    JoeyTheme(s?.theme ?: com.joeysretro.joey64.launcher.theme.ThemeChoice.Oled, s?.consoleColour ?: ConsoleColour.Joey64) {
    // The launcher's one popup window (2026-11-12, F2): every card popup draws in it.
    val popupHost = remember { com.joeysretro.joey64.launcher.components.PopupHost() }
    CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalPopupHost provides popupHost,
        com.joeysretro.joey64.launcher.components.LocalTidyNames provides (s?.tidyNames ?: true)) {
    // A long press on a page's row offers its key-only actions (review sheet M30).
    com.joeysretro.joey64.launcher.components.ProvidePageRowActions {
        val landing = remember { FocusLanding() }
        // A controller screen first: focus shows at once, even after a tap opened the app.
        com.joeysretro.joey64.launcher.components.KeyboardModeOnceFocused()

        // The whole window's shape decides the layout (one column, the bottom bar); debug builds can set another size.
        com.joeysretro.joey64.launcher.layout.DevFrame { com.joeysretro.joey64.launcher.layout.TvSafeArea(JoeyTheme.colors.page) { ProvideScreenLayout(Modifier.fillMaxSize()) {
        // The library keeps out of the camera cutout (Fold 8, 2026-12-07: the cover screen's camera sat over the UI;
        // from Android 15 the window is laid out behind it whatever it asks). The page colour still fills behind it.
        Box(Modifier.fillMaxSize().background(JoeyTheme.colors.page)
            .windowInsetsPadding(if (android.os.Build.VERSION.SDK_INT >= 35) WindowInsets.systemBars.union(WindowInsets.displayCutout) else WindowInsets.displayCutout)
            // Under a popup, focus stays on the row the popup came from (Global chip flash, Fold 8 2026-12-07).
            .keepPressedFocus()) {
        Column(Modifier.fillMaxSize().shellPage()) {
            if (s == null) return@Column
            val folders = s.romFolders.map { it.toUri() }
            if (folders.isNotEmpty()) {
                LifecycleResumeEffect(folders) {
                    model.resumed()
                    model.checkFolders(folders)
                    model.autoRefresh(folders)
                    onPauseOrDispose { }
                }
            }
            val home = folders.isNotEmpty() && s.setupDone
            // After a Language pick the launcher starts again in that language: back on Settings › Appearance, not the Library.
            var place by remember {
                mutableStateOf(if (com.joeysretro.joey64.launcher.text.AppLanguage.takeReopen(context)) RailPlace.Settings else RailPlace.Library)
            }
            val backHint = androidx.compose.ui.res.stringResource(R.string.hint_back)
            var settingsHints by remember { mutableStateOf(listOf(Hint("B", backHint))) }
            var onRail by remember { mutableStateOf(false) }
            // Settings › Saves › Import from RetroArch: the first-run import pages again, then back to that tab.
            var importAgain by remember { mutableStateOf(false) }
            // Settings › Saves › Import from M64Plus FZ (mockup 2026-11-13 screen 7), and the first run's FZ pages.
            var fzAgain by remember { mutableStateOf(false) }
            var fzPickNow by remember { mutableStateOf(false) }
            var fzFirst by remember { mutableStateOf(false) }
            var fromFz by remember { mutableStateOf(false) }
            // First run, Back on the data folder step: the ROMs step again with the folders in use.
            var backToRoms by remember { mutableStateOf(false) }
            var importRow by remember { mutableStateOf("import") }
            var settingsTab by remember { mutableStateOf(com.joeysretro.joey64.launcher.screens.SettingsTab.entries.first()) }
            // Controls' Search settings (queue 39): Settings opens at the picked row, and B there goes back to Controls.
            val words = com.joeysretro.joey64.launcher.text.rememberWords()
            var settingsSeek by remember { mutableStateOf<String?>(null) }
            var settingsPage by remember { mutableStateOf<com.joeysretro.joey64.launcher.screens.SettingsPage?>(null) }
            var settingsFromControls by remember { mutableStateOf(false) }
            val controlsBack = remember { com.joeysretro.joey64.launcher.screens.ControlsBack() }
            // An achievement's Web API key row: Settings at that row in the achievement's place, and B there goes back to it.
            var webKey by remember { mutableStateOf(false) }
            val achievementsBack = remember { com.joeysretro.joey64.launcher.screens.AchievementsBack() }
            LaunchedEffect(place) { if (place != RailPlace.Settings) { settingsSeek = null; settingsPage = null; settingsFromControls = false } }
            LaunchedEffect(place) { if (webKey) { webKey = false; achievementsBack.drop() } }
            // A texture pack notification tapped (mockup texpacks4): its game's Texture pack row in Settings › Video.
            val texOpen by com.joeysretro.joey64.video.TexConvert.openPanel
            var texGame by remember { mutableStateOf<Pair<String, String>?>(null) }
            LaunchedEffect(texOpen) {
                texOpen?.let { g ->
                    texGame = g
                    settingsTab = com.joeysretro.joey64.launcher.screens.SettingsTab.Video
                    place = RailPlace.Settings
                    com.joeysretro.joey64.video.TexConvert.openPanel.value = null
                }
            }
            val cheatsFor by model.cheatsFor.collectAsStateWithLifecycle()
            val gameSettingsFor by model.gameSettingsFor.collectAsStateWithLifecycle()
            val achievementsFor by model.achievementsFor.collectAsStateWithLifecycle()
            val savesFor by model.savesFor.collectAsStateWithLifecycle()
            val screenshotsFor by model.screenshotsFor.collectAsStateWithLifecycle()
            val raAccount by com.joeysretro.joey64.achievements.RaBridge.account.collectAsStateWithLifecycle()
            // Signed out with the Achievements page up: back to the library.
            LaunchedEffect(raAccount == null) { if (raAccount == null && place == RailPlace.Achievements) place = RailPlace.Library }
            // Signed in: the Has achievements filter's list, fetched again when a day old.
            LaunchedEffect(raAccount != null) { if (raAccount != null) model.refreshSetList() }
            // The top bar's tabs (Back order, 2026-11-11): B on a page's content focuses its tab, B on a
            // tab other than Library opens the Library with focus still on the bar, B on Library leaves Joey64.
            val bar = remember { com.joeysretro.joey64.launcher.components.BarFocus() }
            val barFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
            // The Library tab is focused once the Library is up (B on another tab).
            var barToLibrary by remember { mutableStateOf(false) }
            // After the Library's own landing (its LaunchedEffect arms one onto the first game, launched after this one), which is
            // dropped: B on a tab left focus on the grid's first game, not the Library tab (A8 2026-11-12, Thor).
            LaunchedEffect(barToLibrary, place) { if (barToLibrary && place == RailPlace.Library) {
                kotlinx.coroutines.yield()
                landing.landedAt = landing.armedAt
                bar.focus(RailPlace.Library); barToLibrary = false
            } }
            /** B on a page under the bar: its content → its tab; its tab → the Library (still on the bar), or out from the Library. */
            fun backFromPage() {
                when {
                    !onRail && bar.focus(place) -> {}
                    place == RailPlace.Library -> (context as? android.app.Activity)?.finish()
                    else -> { place = RailPlace.Library; barToLibrary = true }
                }
            }
            // L1 / R1 move along the bar on every page under it (2026-11-11, option 1); popups, the pause menu
            // and the picture viewer are their own windows and keep L1 / R1 for themselves.
            val barPlaces = RailPlace.entries.filter { (it != RailPlace.Achievements || raAccount != null) && it != RailPlace.Search }
            val barNow by androidx.compose.runtime.rememberUpdatedState(barPlaces)
            val barLife = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(home) {
                val h: (com.joeysretro.joey64.launcher.controls.Control) -> Boolean = h@{ ctl ->
                    // Only while the launcher is in front: a game's pause menu (another activity) keeps L1 / R1.
                    if (!barLife.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@h false
                    val step = when (ctl) { com.joeysretro.joey64.launcher.controls.Control.TabPrev -> -1
                        com.joeysretro.joey64.launcher.controls.Control.TabNext -> 1; else -> 0 }
                    if (step == 0 || !home || importAgain || fzAgain) false else {
                        val list = barNow
                        val i = list.indexOf(if (webKey) RailPlace.Settings else place).takeIf { it >= 0 } ?: 0
                        val to = list[(i + step + list.size) % list.size]
                        if (to != place) place = to else webKey = false
                        true
                    }
                }
                com.joeysretro.joey64.launcher.controls.ControlBus.bar = h
                onDispose { if (com.joeysretro.joey64.launcher.controls.ControlBus.bar === h) com.joeysretro.joey64.launcher.controls.ControlBus.bar = null }
            }
            // What the place area drew last, kept so B on a game's page can hold its picture over the library until the
            // options it goes back to have drawn their window (A8; without it the library showed undimmed for 2 frames).
            val graphics = androidx.compose.ui.platform.LocalGraphicsContext.current
            val pageLayer = remember { graphics.createGraphicsLayer() }
            DisposableEffect(Unit) { onDispose { graphics.releaseGraphicsLayer(pageLayer) } }
            var heldPage by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
            fun backFromGamePage(close: () -> Unit) {
                if (!model.backGoesToOptions()) { close(); return }
                scope.launch {
                    heldPage = runCatching { pageLayer.toImageBitmap() }.getOrNull()
                    model.onOptionsDrawn = { heldPage = null }
                    close()
                    // Let go when the options have drawn, or when the library knows they won't (the game went, nothing
                    // to reopen: LibraryScreen calls optionsDrawn then too), or when the place changes; no timer.
                }
            }
            // The place whose tab on the bar has focus, null while the bar hasn't: the page's panel shows its help (F5).
            var barPlace by remember { mutableStateOf<RailPlace?>(null) }
            // Cheats opens over the library or Search results (a game's options), and B goes back there; going anywhere on the rail closes it.
            LaunchedEffect(place) {
                if (heldPage != null && place != RailPlace.Library) { heldPage = null; model.onOptionsDrawn = null }
                model.closeCheats(); model.closeAchievements(); model.closeGameSettings(); model.closeSaves(); model.closeScreenshots()
                if (place != RailPlace.Search) model.forgetSearch()
                // Left Search another way (L1 / R1): the chip's landing is only for B.
                if (place != RailPlace.Search && place != RailPlace.Library) model.searchFromChip = false
            }
            if (home) UpdateChecks(updates)
            // The places along the top, or a bar along the bottom in portrait.
            // B on the Library's grid: its tab on the bar, the grid back at the top; B on the tab leaves Joey64.
            val libraryOpen = home && place == RailPlace.Library && !importAgain && !fzAgain && cheatsFor == null && achievementsFor == null &&
                gameSettingsFor == null && savesFor == null && screenshotsFor == null
            androidx.activity.compose.BackHandler(enabled = libraryOpen) { if (onRail) (context as? android.app.Activity)?.finish() else { model.libraryToTop(); bar.focus(RailPlace.Library) } }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            com.joeysretro.joey64.launcher.components.RailLayout(Modifier.fillMaxSize().abovePadKeyboard(), rail = { bottom ->
                // No bar during the first run (2026-11-12): its places did nothing there but looked as if they
                // would, and the setup pages get the whole screen. The debug setup pages leave it out too.
                val setupDebug by model.debugSetup.collectAsStateWithLifecycle()
                if (home && setupDebug == null) LauncherRail(if (home && webKey) RailPlace.Settings else if (home && place != RailPlace.Search) place else RailPlace.Library, bar, enabled = home,
                    showAchievements = home && raAccount != null, bottom = bottom, onFocused = { onRail = it; if (!it) barPlace = null },
                    onPlaceFocused = { barPlace = it }) {
                    // A on the tab of the page that's up goes back into it, where it lands (the row you were on), as its
                    // hint "A Open" says (A8 2026-11-12, Thor: after B onto the tab, A did nothing on every page). A page
                    // with nothing marked to land on gets Down's place.
                    if (it != place && !(webKey && it == RailPlace.Settings)) place = it
                    else if (webKey && it == place) webKey = false
                    else {
                        landing.arm()
                        scope.launch {
                            androidx.compose.runtime.withFrameNanos { }
                            androidx.compose.runtime.withFrameNanos { }
                            if (landing.pending) { landing.landedAt = landing.armedAt; barFocusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
                        }
                    }
                }
            }) {
                    Box(Modifier.fillMaxSize().drawWithContent { pageLayer.record { this@drawWithContent.drawContent() }; drawLayer(pageLayer) }) {
                        // The focused place's help in the page's panel while the bar has focus (F5).
                        CompositionLocalProvider(LocalFocusLanding provides landing,
                            com.joeysretro.joey64.launcher.components.LocalPanelHelp provides
                                barPlace?.let { com.joeysretro.joey64.launcher.components.PanelInfo(
                                    androidx.compose.ui.res.stringResource(it.label), androidx.compose.ui.res.stringResource(it.help)) }) {
                            val debugPage by model.debugSetup.collectAsStateWithLifecycle()
                            when {
                                debugPage == "first-run" -> FirstRunScreen(model) { _, _ -> model.debugSetupPage(null) }
                                debugPage == "data" -> com.joeysretro.joey64.launcher.screens.DataFolderStep(debugOnly = true) { model.debugSetupPage(null) }
                                debugPage == "import" -> ImportScreen(importModel, s.dataFolder, debugOnly = true, firstRun = true) { model.debugSetupPage(null) }
                                debugPage == "ra-setup" -> com.joeysretro.joey64.launcher.screens.RaSetupStep(debugOnly = true) { model.debugSetupPage(null) }
                                !s.setupDone && backToRoms && folders.isNotEmpty() -> FirstRunScreen(model, initial = folders, initialArt = s.artFolder?.toUri()) { trees, art ->
                                    scope.launch {
                                        if (art == null) model.stopArtFolder() else if (art.toString() != s.artFolder) model.useArtFolder(art)
                                        var refused = false
                                        for (tree in trees) if (tree !in folders) { if (RomFolders.tryKeep(context, tree)) store.addRomFolder(tree.toString()) else refused = true }
                                        // Nothing leaves the list while a picked folder couldn't take its place.
                                        if (refused) { model.folderWasRefused(); return@launch }
                                        // As Settings › Library's Remove: the read under way stops and the folder's files go, so its games
                                        // don't stay in the library (audit 0.2.9 low: first-run Back kept a removed folder's games).
                                        for (old in folders) if (old !in trees) { model.removeFolder(old.toString()); store.removeRomFolder(old.toString()); RomFolders.releaseIfUnused(context, old.toString()) }
                                        backToRoms = false
                                    }
                                }
                                folders.isEmpty() -> FirstRunScreen(model, initialArt = s.artFolder?.toUri()) { trees, art ->
                                    scope.launch {
                                        // Before the games are read: their covers come from it, and none is downloaded.
                                        if (art == null) model.stopArtFolder() else if (art.toString() != s.artFolder) model.useArtFolder(art, look = false)
                                        for (tree in trees) {
                                            if (RomFolders.tryKeep(context, tree)) store.addRomFolder(tree.toString()) else model.folderWasRefused()
                                        }
                                    }
                                }
                                // Then where saves go (screens 3-4), then Import from RetroArch, offered once; Skip or Continue finishes first run.
                                !s.setupDone && !s.dataAsked -> com.joeysretro.joey64.launcher.screens.DataFolderStep(current = s.dataFolder, onBack = { backToRoms = true }) { scope.launch { store.setDataAsked() } }
                                // One page offers RetroArch and M64Plus FZ (FZ import mockup 2026-11-13); each Done offers the other.
                                !s.setupDone && !s.importAsked && fzFirst -> com.joeysretro.joey64.launcher.screens.FzImportScreen(fzModel, s.dataFolder, firstRun = true,
                                    onBack = { fzFirst = false; fromFz = true }, onRetroArch = { importModel.restart(openPicker = true); fzFirst = false; fromFz = false }) { scope.launch { store.setImportAsked() } }
                                !s.setupDone && !s.importAsked -> ImportScreen(importModel, s.dataFolder, firstRun = true, onFz = { fzModel.restart(); fzFirst = true }, fromFz = fromFz, onBack = { scope.launch { store.clearDataAsked() } }) { scope.launch { store.setImportAsked() } }
                                // Last, Sign in to RetroAchievements (D3 2026-11-11, rasetup1_mock.png); signed in already, it goes straight on.
                                !s.setupDone -> com.joeysretro.joey64.launcher.screens.RaSetupStep { scope.launch { store.setSetupDone() } }
                                fzAgain -> {
                                    androidx.activity.compose.BackHandler { fzAgain = false }
                                    com.joeysretro.joey64.launcher.screens.FzImportScreen(fzModel, s.dataFolder, firstRun = false, pickAtOnce = fzPickNow,
                                        onBack = { fzAgain = false; fzPickNow = false }) { fzAgain = false; fzPickNow = false }
                                }
                                importAgain -> {
                                    androidx.activity.compose.BackHandler { importAgain = false }
                                    ImportScreen(importModel, s.dataFolder) { importAgain = false }
                                }
                                webKey -> androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalTabsTakePageKeys provides true) {
                                    SettingsScreen(updates, model, onHints = { settingsHints = it }, startTab = com.joeysretro.joey64.launcher.screens.SettingsTab.RetroAchievements,
                                        startSeek = androidx.compose.ui.res.stringResource(R.string.ra_row_web_key), startPage = com.joeysretro.joey64.launcher.screens.SettingsPage.RaAccount) { webKey = false }
                                }
                                gameSettingsFor != null -> androidx.compose.runtime.key(gameSettingsFor) {
                                    androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalTabsTakePageKeys provides true) {
                                        com.joeysretro.joey64.launcher.screens.GameSettingsScreen(gameSettingsFor!!, onHints = { settingsHints = it }) { backFromGamePage { model.closeGameSettings(back = true) } }
                                    }
                                }
                                // Saves | Screenshots, one page with two tabs (paksmenu mockup 2026-11-17, screen 2).
                                savesFor != null -> androidx.compose.runtime.key(savesFor) {
                                    com.joeysretro.joey64.launcher.screens.SavesTabsHost(savesFor!!, 0, { model.savesTab(it) }, { settingsHints = it }) { hints, tabs ->
                                        com.joeysretro.joey64.launcher.screens.SavesScreen(savesFor!!, onHints = hints,
                                            onPlay = { which, casual -> model.playWith(savesFor!!.game, which, casual) { intent -> context.startActivity(intent) } },
                                            tabs = tabs, games = { model.games.value.orEmpty() }, nameOf = { model.saveNameOf(it) }) { backFromGamePage { model.closeSaves(back = true) } }
                                    }
                                    com.joeysretro.joey64.launcher.screens.DataLostPopup(model, onlyGame = true)
                                }
                                screenshotsFor != null -> androidx.compose.runtime.key(screenshotsFor) {
                                    com.joeysretro.joey64.launcher.screens.SavesTabsHost(screenshotsFor!!, 1, { model.savesTab(it) }, { settingsHints = it }) { hints, tabs ->
                                        com.joeysretro.joey64.launcher.screens.ScreenshotsScreen(screenshotsFor!!, onHints = hints, tabs = tabs,
                                            onEmpty = { model.savesTab(0) }) { backFromGamePage { model.closeScreenshots(back = true) } }
                                    }
                                }
                                cheatsFor != null -> androidx.compose.runtime.key(cheatsFor) {
                                    com.joeysretro.joey64.launcher.screens.CheatsScreen(cheatsFor!!, onHints = { settingsHints = it }) { backFromGamePage { model.closeCheats(back = true) } }
                                }
                                achievementsFor != null -> androidx.compose.runtime.key(achievementsFor) {
                                    com.joeysretro.joey64.launcher.screens.GameAchievementsScreen(achievementsFor!!, onHints = { settingsHints = it }, start = remember { achievementsBack.take() },
                                        onWebKey = { achievementsBack.keep(it); webKey = true }) { backFromGamePage { model.closeAchievements(back = true) } }
                                }
                                place == RailPlace.Achievements -> com.joeysretro.joey64.launcher.screens.AchievementsScreen(onHints = { settingsHints = it }, back = achievementsBack, onWebKey = { webKey = true }) { backFromPage() }
                                place == RailPlace.Settings -> androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalTabsTakePageKeys provides true) { androidx.compose.runtime.key(texGame, settingsSeek) { SettingsScreen(updates, model, onHints = { settingsHints = it }, startTab = settingsTab, startSeek = settingsSeek, startPage = settingsPage,
                                    startRow = if (settingsTab == com.joeysretro.joey64.launcher.screens.SettingsTab.Saves) importRow else if (texGame != null) "tex" else null,
                                    startTarget = texGame,
                                    onImport = { importModel.restart(); settingsTab = com.joeysretro.joey64.launcher.screens.SettingsTab.Saves; importRow = "import"; importAgain = true },
                                    onFzImport = { fzModel.restart(); settingsTab = com.joeysretro.joey64.launcher.screens.SettingsTab.Saves; importRow = "fzimport"; fzAgain = true }) {
                                    if (settingsFromControls) { controlsBack.armed = true; place = RailPlace.Controls } else backFromPage()
                                    texGame = null
                                    if (place != RailPlace.Settings) settingsTab = com.joeysretro.joey64.launcher.screens.SettingsTab.entries.first()
                                } } }
                                place == RailPlace.Controls -> androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalTabsTakePageKeys provides true) { ControlsScreen(onHints = { settingsHints = it }, onSearchPick = { row ->
                                    com.joeysretro.joey64.JLog.i("Joey64Settings", "search from Controls: to ${row.tab?.name} › ${row.label}")
                                    settingsTab = requireNotNull(row.tab); settingsPage = row.page; settingsSeek = com.joeysretro.joey64.launcher.screens.SettingsSearch.landsOn(words, row, game = false, continueFrom = com.joeysretro.joey64.launcher.screens.continueFromShown(context)).first; place = RailPlace.Settings; settingsFromControls = true
                                }, back = controlsBack) { backFromPage() } }
                                // Search is part of the Library (2026-11-12, not on the bar): B goes back to what opened
                                // it, the Search chip or the tile Y was pressed on (A8).
                                place == RailPlace.Search -> com.joeysretro.joey64.launcher.screens.SearchScreen(model, onHints = { settingsHints = it }) {
                                    place = RailPlace.Library
                                    landing.arm()
                                }
                                place == RailPlace.Netplay -> com.joeysretro.joey64.launcher.screens.NetplayScreen(model, onHints = { settingsHints = it }) { backFromPage() }
                                else -> LibraryScreen(model, updateAsking = updates.prompt.collectAsStateWithLifecycle().value != null,
                                    onFzAgain = { fzModel.restart(); fzPickNow = true; fzAgain = true }) { place = RailPlace.Search }
                            }
                        }
                        // B on a game's page that goes back to its options (A8): the page's last picture until they've drawn.
                        // On the page colour: the place area draws none of its own (the column under it does).
                        heldPage?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize().background(JoeyTheme.colors.page),
                            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
                        // "<game> is back in the library" (D7 2026-11-11, screen 4): at the bottom for 3 s.
                        model.libraryNote.collectAsStateWithLifecycle().value?.let { note ->
                            LaunchedEffect(note) { kotlinx.coroutines.delay(3_000L); model.libraryNoteSeen() }
                            com.joeysretro.joey64.launcher.components.JoeyToast(note.label, note.text, "",
                                Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 12.dp))
                        }
                    }
            }
            com.joeysretro.joey64.launcher.components.PadKeyboardBar(Modifier.align(Alignment.BottomCenter))
            }
            val onPage = place == RailPlace.Settings || place == RailPlace.Controls || place == RailPlace.Search || place == RailPlace.Achievements ||
                place == RailPlace.Netplay || cheatsFor != null || achievementsFor != null || gameSettingsFor != null || savesFor != null || screenshotsFor != null
            // On the library's grid: what the focused tile plays, when it stands for several copies (mockup 2A).
            val tileEnd by model.tileEnd.collectAsStateWithLifecycle()
            val libraryChip by model.chipFocused.collectAsStateWithLifecycle()
            val searchChip by model.searchChipFocused.collectAsStateWithLifecycle()
            val workLine by model.workFocused.collectAsStateWithLifecycle()
            val letterRail by model.letterRailFocused.collectAsStateWithLifecycle()
            // The debug setup pages get the first run's row, not the library's under them.
            val setupShown by model.debugSetup.collectAsStateWithLifecycle()
            // First run after the ROMs step: Back goes to the previous page (2026-11-29), so the row says so
            //; not while saves are copying (Back waits) or on Sign in, where B is Skip (D3).
            val importStep by importModel.step.collectAsStateWithLifecycle()
            val fzStep by fzModel.step.collectAsStateWithLifecycle()
            val setupBack = setupShown == null && !s.setupDone && folders.isNotEmpty() && !backToRoms && when {
                !s.dataAsked -> true
                !s.importAsked && fzFirst -> (fzStep !is FzStep.Copying)
                !s.importAsked -> (importStep !is ImportStep.Copying)
                else -> false
            }
            // Sign in to RetroAchievements: B is Skip (D3), and the row says so (2026-11-29).
            val setupSkip = setupShown == null && !s.setupDone && folders.isNotEmpty() && !backToRoms && s.dataAsked && s.importAsked
            val hSelect = androidx.compose.ui.res.stringResource(R.string.hint_select)
            val hSearch = androidx.compose.ui.res.stringResource(R.string.hint_search)
            HintRow(com.joeysretro.joey64.launcher.components.padKeyboardHints() ?: when {
                setupBack -> listOf(Hint("A", hSelect), Hint("B", backHint))
                setupSkip -> listOf(Hint("A", hSelect), Hint("B", androidx.compose.ui.res.stringResource(R.string.hint_skip)))
                !home || setupShown != null -> listOf(Hint("A", hSelect))
                importAgain || fzAgain -> listOf(Hint("A", hSelect), Hint("B", backHint))
                onRail -> listOf(Hint("A", androidx.compose.ui.res.stringResource(R.string.hint_open)))
                // The held page keeps its hints too, until the options draw their own.
                onPage || heldPage != null -> settingsHints
                // The filter chip (it showed the grid's Play and Options, Thor 2026-11-12).
                libraryChip -> listOf(Hint("A", androidx.compose.ui.res.stringResource(R.string.hint_change)), Hint("Y", hSearch, search = true))
                searchChip -> listOf(Hint("A", hSearch))
                workLine -> listOf(Hint("A", androidx.compose.ui.res.stringResource(R.string.game_options_details)))
                letterRail != null -> listOf(Hint("▲▼", androidx.compose.ui.res.stringResource(letterRail!!)),
                    Hint("A", androidx.compose.ui.res.stringResource(R.string.hint_jump)),
                    Hint("◀", androidx.compose.ui.res.stringResource(R.string.hint_games)), Hint("B", backHint))
                else -> listOf(Hint("A", androidx.compose.ui.res.stringResource(R.string.hint_play)),
                    Hint("Start", androidx.compose.ui.res.stringResource(R.string.hint_options)), Hint("Y", hSearch, search = true))
            }, end = tileEnd.takeIf { home && setupShown == null && !importAgain && !fzAgain && !onRail && !onPage && heldPage == null })
            if (home) updates.prompt.collectAsStateWithLifecycle().value?.let { UpdatePopup(it, updates) }
            com.joeysretro.joey64.launcher.screens.NeedsControllerPopup(model)
            com.joeysretro.joey64.launcher.screens.FolderRefusedPopup(model)
            // A controller that connects: which player it is (newpad3 mockup 2026-11-17).
            com.joeysretro.joey64.launcher.screens.NewControllerHost(enabled = home && s?.setupDone == true && place != RailPlace.Controls && gameSettingsFor == null)
            // Netplay: a game's options › Netplay, and the room screens wherever a room was opened or joined.
            if (home) com.joeysretro.joey64.launcher.screens.NetplayGamePopup(model)
            if (home) com.joeysretro.joey64.launcher.screens.NetplayRoomPopups(model)
            // A netplay start that couldn't read its file says so on the Netplay page too (the library and Search draw their own).
            if (home && place != RailPlace.Library && place != RailPlace.Search) com.joeysretro.joey64.launcher.screens.StartFailedPopup(model)
        }
        // "Updated" in the window's top right corner, over the bar's empty
        // end (2026-11-14; it sat below the bar), on the library as before.
        if (s != null && s.romFolders.isNotEmpty() && s.setupDone) UpdatedToast(updates, Modifier.align(Alignment.TopEnd))
        }
        } } }
    }
    com.joeysretro.joey64.launcher.components.PopupHostWindow(popupHost)
    val loading by model.loading.collectAsStateWithLifecycle()
    loading?.let { com.joeysretro.joey64.launcher.components.LoadingGame(it.title, it.progress) { model.loadingBack() } }
    }
    }
}

/**
 * The updater's checks (plan, Phase 0b): on every fresh start and every 15 minutes while the
 * launcher is in front (a failed check is tried again a minute later), never while a game is up,
 * since the launcher is paused then. Coming back from Android's settings picks up a waiting install.
 */
@Composable
private fun UpdateChecks(updates: UpdateModel) {
    LifecycleResumeEffect(Unit) {
        updates.resumed()
        updates.autoCheck()
        onPauseOrDispose { }
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { delay(60_000L); updates.autoCheck() }
        }
    }
}

/** "Updated, Joey64 is now 0.3.0" on the first start after an update, for 5 seconds. */
@Composable
private fun UpdatedToast(updates: UpdateModel, modifier: Modifier) {
    val version = updates.updated.collectAsStateWithLifecycle().value ?: return
    LaunchedEffect(version) { delay(5_000L); updates.toastShown() }
    JoeyToast(androidx.compose.ui.res.stringResource(R.string.update_done), androidx.compose.ui.res.stringResource(R.string.update_done_version, version), androidx.compose.ui.res.stringResource(R.string.update_done_where), modifier)
}
