package com.joeysretro.joey64

import androidx.compose.foundation.layout.padding
import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.joeysretro.joey64.achievements.PopupSpot
import com.joeysretro.joey64.achievements.RaSettings
import com.joeysretro.joey64.launcher.ingame.ChallengeBadges
import com.joeysretro.joey64.launcher.ingame.InGamePopup
import com.joeysretro.joey64.launcher.ingame.InGamePopupCard
import com.joeysretro.joey64.launcher.ingame.PauseActions
import com.joeysretro.joey64.launcher.ingame.PausePopup
import com.joeysretro.joey64.launcher.ingame.PauseScreen
import com.joeysretro.joey64.launcher.ingame.PopupQueue
import com.joeysretro.joey64.launcher.settings.SettingsStore
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.launcher.theme.ThemeChoice
import java.io.File

/**
 * The game screen's Compose UI (plan, Phase 3: the pause menu, the slot picker). The game draws
 * straight into the activity's window (MainActivity: takeSurface), so its views never draw; this
 * view only hosts the composition, and what it shows opens as real popup windows ([PausePopup] is a
 * JoeyDialog) over the game. MainActivity is a plain Activity, so the view gets an owner of its own
 * for lifecycle and saved state, which Compose needs.
 *
 * Pop-ups ("Slot 3 saved") are different: they show while the game runs and must not take the pad
 * or touches, so they're drawn in a panel window of their own in the top left corner, like the FPS
 * counter (top right), that can't be focused or touched. Where they go and how long they stay is
 * Settings › RetroAchievements › Pop-up place / Pop-ups stay for. Challenge badges (the
 * achievements a player is attempting right now) get a second such window at Badge place.
 */
class GameOverlay(private val activity: Activity, private val actions: PauseActions) {
    private var shownScreen by mutableStateOf<PauseScreen?>(null)
    /**
     * What is up over the paused game. Its screen is picked as it opens ([menuThere]) and kept until it closes; one that was
     * brought from a TV to the device goes back with its next page, unless a finger asked for it.
     */
    var screen: PauseScreen?
        get() = shownScreen
        set(v) {
            if (v == null) moveMenu(false)
            else if (shownScreen == null) moveMenu(farMenuOn != null && canBeFar(v) && menuThere())
            else if (!far && onTv && menuThere()) moveMenu(true)
            shownScreen = v
        }
    /** Whether a menu opening now goes to the other screen (MainActivity: who pressed last, Settings › Video › Other screen). */
    var menuThere: () -> Boolean = { false }
    var title by mutableStateOf("")
    /** Settings › On screen: pop-ups keep out of the stats' corner. */
    var onScreen = com.joeysretro.joey64.onscreen.OnScreen()
    var saveSlotName by mutableStateOf("Slot 1")

    private val owner = OverlayOwner()

    /**
     * Pickers in the pause menu's pages (the Picture panel's Your own image, Thor 2026-11-08: without an
     * owner it crashed). The game screen is a plain Activity, so a pick launches through
     * startActivityForResult and MainActivity.onActivityResult hands the answer back here.
     */
    val results = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            try {
                activity.startActivityForResult(contract.createIntent(activity, input), requestCode, options?.toBundle())
            } catch (e: ActivityNotFoundException) {
                JLog.e("Joey64", "no app to pick with: $e")
                dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
            }
        }
    }
    private val resultsOwner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry get() = results
    }
    private val popups = PopupQueue()
    /**
     * The pop-up showing. With none the window is made invisible: at 0 px high it kept its last
     * frame on screen ("Slot 1 loaded" stayed for minutes, Thor 2026-11-07).
     */
    private var popup: InGamePopup?
        get() = popupState
        set(v) { popupState = v; popupView.visibility = if (v == null || veiled) View.INVISIBLE else View.VISIBLE }
    private var popupState by mutableStateOf<InGamePopup?>(null)
    private val handler = Handler(Looper.getMainLooper())
    private val popupTick = Runnable { advancePopups() }
    private val view = ComposeView(activity).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewTreeViewModelStoreOwner(owner)
        setContent {
            if (!far) Menu()
        }
    }

    /** The pause menu and every page and card of it, in the window it is called in. */
    @Composable
    private fun Menu() {
            val context = androidx.compose.ui.platform.LocalContext.current
            val store = remember { SettingsStore(context) }
            val settings by store.settings.collectAsState(initial = null)
            val s = shownScreen
            // The game screen's card popups share one window too (F2 step 2, 2026-11-12), as in the launcher:
            // the pause menu, the slot picker, Restart, the problem and netplay cards. A card that takes another's
            // place (NetPaused's B to the menu) keeps the window and its dim; full-screen pages keep their own.
            val popupHost = remember { com.joeysretro.joey64.launcher.components.PopupHost() }
            if (s != null) JoeyTheme(settings?.theme ?: ThemeChoice.Dark) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides resultsOwner,
                    com.joeysretro.joey64.launcher.screens.LocalTvControls provides ::tvControls,
                    com.joeysretro.joey64.launcher.components.LocalPopupHost provides popupHost,
                    com.joeysretro.joey64.launcher.components.LocalTidyNames provides (settings?.tidyNames ?: true)) {
                    PausePopup(s, title, saveSlotName, System.currentTimeMillis(), actions)
                    com.joeysretro.joey64.launcher.components.PopupHostWindow(popupHost)
                }
            }
    }

    // The other screen (video/GameDisplay): the pop-ups go with the game, the menu where [menuThere] says.
    private var farMenuOn: com.joeysretro.joey64.video.OtherWindow? = null
    private var farMenu: FarMenu? = null
    private var far by mutableStateOf(false)
    /** The menu that is up is on the other screen: the game screen hands it the controller. */
    val farOpen: FarMenu? get() = if (shownScreen == null) null else if (far) farMenu else controls

    // Leave a touch-opened settings page mounted locally. Only its HDR steps use the TV.
    private var controls: FarMenu? = null
    private fun tvControls(content: (@Composable () -> Unit)?): Boolean {
        controls?.destroy()
        controls = null
        val w = farMenuOn ?: return false
        if (content == null || w.builtIn || far) return false
        val menu = FarMenu(activity, w, owner, { v ->
            v.setViewTreeLifecycleOwner(owner)
            v.setViewTreeSavedStateRegistryOwner(owner)
            v.setViewTreeViewModelStoreOwner(owner)
        }, bringHere = {}) {
            val store = remember { SettingsStore(activity) }
            val settings by store.settings.collectAsState(initial = null)
            JoeyTheme(settings?.theme ?: ThemeChoice.Dark) { content() }
        }
        if (!menu.show(true)) { menu.destroy(); return false }
        controls = menu
        return true
    }

    private fun moveMenu(on: Boolean) {
        val w = farMenuOn
        if (on && w != null && farMenu == null) farMenu = FarMenu(activity, w, owner, { v ->
            v.setViewTreeLifecycleOwner(owner)
            v.setViewTreeSavedStateRegistryOwner(owner)
            v.setViewTreeViewModelStoreOwner(owner)
        }, bringHere = { handler.post { bringHere() } }) { if (far) Menu() }
        far = on && farMenu?.show(true) == true
        if (!far) farMenu?.show(false)
    }

    /** The menu that is up comes to the device's own screen, as it was opened. */
    fun bringHere() { if (far) moveMenu(false) }

    private val onTv get() = farMenuOn?.builtIn == false

    /** What the start of a game puts up stays on the device, unless the game is on a TV. */
    private fun canBeFar(s: PauseScreen) = onTv || !(s is PauseScreen.Loading || s is PauseScreen.Preparing || s is PauseScreen.GpuTry || s is PauseScreen.GpuNone ||
        s is PauseScreen.PickStart || s is PauseScreen.Recover)

    /** The window of the screen the game went to is there ([w]) or going (null): the pop-ups go along. */
    fun otherScreen(w: com.joeysretro.joey64.video.OtherWindow?) {
        if (w !== farMenuOn) {
            tvControls(null)
            moveMenu(false)
            farMenu?.destroy(); farMenu = null
            farMenuOn = w
            // A TV that comes while something is up, as the start of a game does: it goes there.
            if (onTv && shownScreen != null && menuThere()) moveMenu(true)
        }
        if (w !== popupsOn) placePopupWindows(w)
    }

    /** What is on the other screen is hidden while its window is (GameDisplay.covered); the menu there stays as it is. */
    private var veiled = false
    fun veil(on: Boolean) {
        veiled = on
        controls?.veil(on)
        if (far) farMenu?.veil(on)
        popup = popupState
        showBadges()
    }

    /** Over a window that was put on the game's after the pop-ups'. */
    fun raisePopups() { if (popupsOn == null) placePopupWindows(null) }

    private fun placePopupWindows(w: com.joeysretro.joey64.video.OtherWindow?) {
        removePopupWindows()
        popupsOn = w
        popupView = makePopupView(w?.context ?: activity)
        badgeView = makeBadgeView(w?.context ?: activity)
        popup = popups.current
        if (popup != null) placePopup()
        setChallengeBadges(badgeIds, badgeFiles, badgeTimers)
    }

    /** The words on the device's own screen for a few seconds after the game went to the other one. */
    private var awayView: ComposeView? = null
    /** The words are up; [noteGone]: they went. */
    val noteUp get() = awayView != null
    var noteGone: (() -> Unit)? = null
    fun noteAway(on: Boolean) {
        if (on == (awayView != null)) return
        val old = awayView
        if (old != null) {
            awayView = null
            try { activity.windowManager.removeViewImmediate(old) } catch (e: Exception) {}
            noteGone?.invoke()
            return
        }
        // A window of its own: the game screen's surface is the game's, so Android draws none of its views.
        val v = ComposeView(activity)
        v.setViewTreeLifecycleOwner(owner)
        v.setViewTreeSavedStateRegistryOwner(owner)
        v.setViewTreeViewModelStoreOwner(owner)
        v.setContent { AwayNote() }
        try {
            activity.windowManager.addView(v, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.CENTER; token = activity.window.decorView.windowToken })
            awayView = v
        } catch (e: Exception) { JLog.w(MainActivity.TAG, "the other screen's note: can't place its window: $e") }
    }

    @Composable
    private fun AwayNote() {
        if (shownScreen != null && !far) return
        // Counted from when it can be seen: a game that starts there has its loading screen here first.
        androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(AWAY_NOTE_MS); handler.post { noteAway(false) } }
        JoeyTheme(ThemeChoice.Dark) {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                for (line in listOf(R.string.ingame_away_where, R.string.ingame_away_menu)) androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(line), style = com.joeysretro.joey64.launcher.theme.JoeyTheme.type.row,
                    color = com.joeysretro.joey64.launcher.theme.JoeyTheme.colors.textDim, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }

    /** The other screen's window while the pop-ups are there, null: over the game screen. */
    private var popupsOn: com.joeysretro.joey64.video.OtherWindow? = null
    private var popupView = makePopupView(activity)
    private fun makePopupView(context: android.content.Context) = ComposeView(context).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewTreeViewModelStoreOwner(owner)
        setContent {
            val store = remember { SettingsStore(context) }
            val settings by store.settings.collectAsState(initial = null)
            val p = popupState
            if (p != null) JoeyTheme(popupTheme(settings)) {
                Across(popupSpot) { Box(Modifier.onGloballyPositioned { popupBox = it.boundsInWindow() }) { InGamePopupCard(p) } }
            }
        }
    }
    private var popupAdded = false
    private var popupSpot by mutableStateOf<PopupSpot?>(null)

    private var badgeFiles by mutableStateOf<List<File?>>(emptyList())
    private var badgeTimers by mutableStateOf<List<String>>(emptyList())
    private var badgeView = makeBadgeView(activity)
    private fun makeBadgeView(context: android.content.Context) = ComposeView(context).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewTreeViewModelStoreOwner(owner)
        setContent {
            val store = remember { SettingsStore(context) }
            val settings by store.settings.collectAsState(initial = null)
            val b = badgeFiles
            val t = badgeTimers
            if (b.isNotEmpty() || t.isNotEmpty()) JoeyTheme(popupTheme(settings)) {
                Across(badgeSpot) { Box(Modifier.onGloballyPositioned { badgeBox = it.boundsInWindow() }) { ChallengeBadges(b, t) { r -> timerBox = r } } }
            }
        }
    }
    private var badgeAdded = false
    private var badgeSpot by mutableStateOf<PopupSpot?>(null)
    private var badgeIds: List<Int> = emptyList()

    // Where the card and the badge box are in their windows, for taps (the windows themselves can't be
    // touched, so the game's window gets every touch and asks [tapAt]).
    private var popupBox: Rect? = null
    private var badgeBox: Rect? = null
    private var timerBox: Rect? = null

    /** What a tap opens (plan: tap to open). */
    sealed interface Tap { data class Popup(val popup: InGamePopup) : Tap; data class Badges(val newest: Int?) : Tap
        /** The leaderboard timer: the Leaderboards tab (tap-to-open, 2026-11-04). */
        data object Timer : Tap }

    /** The pop-up or the badge box under a tap at screen [x], [y], or null. Main thread. */
    fun tapAt(x: Float, y: Float): Tap? {
        if (popupsOn != null) return null // the tap is on this screen, they are on the other
        fun hit(v: View, box: Rect?): Boolean {
            if (box == null || v.visibility != View.VISIBLE || !v.isAttachedToWindow) return false
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            return box.contains(androidx.compose.ui.geometry.Offset(x - at[0], y - at[1]))
        }
        val p = popup
        if (p != null && hit(popupView, popupBox)) return Tap.Popup(p)
        if (badgeTimers.isNotEmpty() && hit(badgeView, timerBox)) return Tap.Timer
        if (badgeFiles.isNotEmpty() && hit(badgeView, badgeBox)) return Tap.Badges(badgeIds.lastOrNull())
        if (badgeTimers.isNotEmpty() && hit(badgeView, badgeBox)) return Tap.Timer
        return null
    }

    /** Settings › Appearance › Pop-ups for the pop-up and badge windows; the pause menu follows Theme. */
    private fun popupTheme(s: com.joeysretro.joey64.launcher.settings.LauncherSettings?) =
        (s?.popupTheme ?: com.joeysretro.joey64.launcher.theme.PopupTheme.Dark).resolve(s?.theme ?: ThemeChoice.Dark)

    init {
        // Inside a FocusSafeFrame, as the launcher's: a view-tree focus request that finds a Compose element gone is refused.
        // MainActivity is a plain Activity, so the window has no view-tree owners: the frame, the window's content child, gets
        // the overlay's, or the ComposeView's window recomposer (which looks upward from the content child) finds none.
        activity.addContentView(com.joeysretro.joey64.launcher.components.FocusSafeFrame(activity).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            addView(view)
        },
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Shows [p] at Pop-up place (after the one showing, unless it's about the same thing). Main thread. */
    fun show(p: InGamePopup) {
        // Settings › On screen › Pop-ups: every pop-up goes through here (queue 5m).
        if (!onScreen.shows(p)) return
        popups.stayMs = RaSettings.current(activity).popSeconds * 1_000L
        placePopup()
        popups.add(p, SystemClock.uptimeMillis())
        announce(p)
        popup = popups.current
        handler.removeCallbacks(popupTick)
        handler.postAtTime(popupTick, popups.until)
    }

    private fun placePopup() {
        val place = onScreen.popupSpot(RaSettings.current(activity).popPlace)
        placeWindow(popupView, popupAdded, popupSpot, place)?.let { popupAdded = it; if (it) popupSpot = place }
    }

    /**
     * Ends the pop-up with [key] now if it's the one showing (rcheevos hides a progress one itself). One
     * still waiting behind an unlock stays: its count is still news when its turn comes. Main thread.
     */
    fun hide(key: String, waiting: Boolean = false) {
        if (popups.current?.key != key) {
            // [waiting]: one waiting behind newer pop-ups goes too (Paused, under a volume pop-up).
            if (waiting) popups.remove(key, SystemClock.uptimeMillis())
            return
        }
        popups.remove(key, SystemClock.uptimeMillis())
        if (key == saidKey) { handler.removeCallbacks(sayLater); toSay = null }
        popup = popups.current
        handler.removeCallbacks(popupTick)
        if (popups.current != null) handler.postAtTime(popupTick, popups.until)
    }

    // TalkBack (code audit 3, M33): Android lists no window that can't be touched for a screen reader, so the pop-up
    // window's words are never read; the game's own window says each pop-up instead (announceForAccessibility does
    // nothing while no accessibility service is on). One that changes while it shows (Rewinding, the volume) is said
    // at most once a second, its newest words last.
    private var saidKey: String? = null
    private var saidAt = 0L
    private var toSay: String? = null
    private val sayLater = Runnable { sayPending() }

    private fun announce(p: InGamePopup) {
        if (p.quiet) return
        val words = listOf(p.label.replace("*", ""), p.name, p.line, p.extra.orEmpty()).filter { it.isNotBlank() }.joinToString(", ")
        if (words.isEmpty()) return
        if (p.key != saidKey) sayPending()
        val wait = if (p.key == saidKey) saidAt + 1_000 - SystemClock.uptimeMillis() else 0L
        saidKey = p.key
        handler.removeCallbacks(sayLater)
        if (wait <= 0) { toSay = null; say(words) } else { toSay = words; handler.postDelayed(sayLater, wait) }
    }

    private fun sayPending() {
        handler.removeCallbacks(sayLater)
        toSay?.let { say(it) }
        toSay = null
    }

    private fun say(words: String) {
        saidAt = SystemClock.uptimeMillis()
        activity.window?.decorView?.announceForAccessibility(words)
    }

    /** The challenge badges at Badge place, newest last, and the leaderboard timers under them; empty lists take them away. Main thread. */
    fun setChallengeBadges(ids: List<Int>, files: List<File?>, timers: List<String> = emptyList()) {
        badgeIds = ids
        if (files.isNotEmpty() || timers.isNotEmpty()) {
            val spot = RaSettings.current(activity).badgePlace
            placeWindow(badgeView, badgeAdded, badgeSpot, spot)?.let { badgeAdded = it; if (it) badgeSpot = spot }
        }
        badgeFiles = files
        badgeTimers = timers
        if (timers.isEmpty()) timerBox = null
        showBadges()
    }
    private fun showBadges() { badgeView.visibility = if (veiled || badgeFiles.isEmpty() && badgeTimers.isEmpty()) View.INVISIBLE else View.VISIBLE }

    private fun advancePopups() {
        popups.tick(SystemClock.uptimeMillis())
        popup = popups.current
        if (popups.current != null) handler.postAtTime(popupTick, popups.until)
    }

    private fun gravityOf(spot: PopupSpot) = when (spot) {
        PopupSpot.TopLeft, PopupSpot.TopMiddle, PopupSpot.TopRight -> Gravity.TOP
        else -> Gravity.BOTTOM
    }

    /**
     * The window is the screen's width (a WRAP_CONTENT one is measured at Android's dialog width
     * first, about 300 dp, which cut the unlock label short); the card sits left, middle or right in it.
     */
    @Composable
    private fun Across(spot: PopupSpot?, content: @Composable () -> Unit) {
        val align = when (spot) {
            PopupSpot.TopMiddle, PopupSpot.BottomMiddle -> Alignment.Center
            PopupSpot.TopRight, PopupSpot.BottomRight -> Alignment.CenterEnd
            else -> Alignment.CenterStart
        }
        // On a TV, inside the safe area (TV audit 2026-11-29); the window itself spans the screen.
        val pad = if (tv || popupsOn?.builtIn == false) Modifier.padding(horizontal = com.joeysretro.joey64.launcher.layout.Tv.SAFE_SIDES, vertical = com.joeysretro.joey64.launcher.layout.Tv.SAFE_ENDS) else Modifier
        // Out of the camera cutout whatever Fill the camera cutout says (Fold 8, 2026-12-07): pop-ups are UI, not picture.
        Box(Modifier.fillMaxWidth().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout).then(pad), contentAlignment = align) { content() }
    }
    private val tv by lazy { com.joeysretro.joey64.launcher.layout.Tv.isTv(activity) }

    /**
     * Adds [v]'s panel window at [spot], or moves it there when the setting changed since. Null when
     * nothing was done, else whether the window is up.
     */
    private fun placeWindow(v: ComposeView, added: Boolean, at: PopupSpot?, spot: PopupSpot): Boolean? {
        if (added && at == spot) return null
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = gravityOf(spot)   // top left for pop-ups and bottom right for badges by default
            token = popupsOn?.token ?: activity.window.decorView.windowToken
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return try {
            val wm = popupsOn?.windows ?: activity.windowManager
            if (added) wm.updateViewLayout(v, lp) else { wm.addView(v, lp); if (popupsOn == null) com.joeysretro.joey64.video.HdrDim.attach(v) }
            true
        } catch (e: Exception) {
            JLog.e(MainActivity.TAG, "pop-ups: can't place their window: $e")
            added
        }
    }

    fun destroy() {
        screen = null
        handler.removeCallbacks(popupTick)
        popups.clear()
        popup = null
        noteAway(false)
        tvControls(null)
        farMenu?.destroy(); farMenu = null
        farMenuOn = null
        removePopupWindows()
        badgeFiles = emptyList()
        badgeTimers = emptyList()
        badgeIds = emptyList()
        owner.destroy()
    }

    // Immediate: removeView only queues it, and Android's leak check right after onDestroy still saw the
    // window (WindowLeaked on every Quit to library, 2026-11-10).
    private fun removePopupWindows() {
        val wm = popupsOn?.windows ?: activity.windowManager
        if (popupAdded) try { wm.removeViewImmediate(popupView) } catch (e: Exception) {}
        popupAdded = false
        popupSpot = null
        if (badgeAdded) try { wm.removeViewImmediate(badgeView) } catch (e: Exception) {}
        badgeAdded = false
        badgeSpot = null
    }

    private companion object { const val AWAY_NOTE_MS = 5_000L }

    private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        override val viewModelStore = ViewModelStore()

        init {
            saved.performAttach()
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }
}
