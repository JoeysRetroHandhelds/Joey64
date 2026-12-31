package com.joeysretro.joey64.launcher.components

import com.joeysretro.joey64.JLog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.launch

/**
 * Focus building blocks, carried over from JoeyOS (ui/components/Focusables.kt) with its rules
 * (JoeyOS/docs/input-rewrite.md, launcher/docs/dpad-nav-rewrite.md):
 *  - The highlight is real Compose focus, never a remembered index.
 *  - One focus target per element: `clickable` already is one, so it is never paired with a
 *    separate `focusable` (that made the D-pad "stop twice" in Chameleon).
 *  - No timers in focus code: no delay, frame wait or retry before a request. A target that may
 *    not exist yet uses a [FocusLanding].
 *  - Containers remember where you were (`focusRestorer`); the app doesn't.
 */

private const val TAG = "Joey64Focus"

/**
 * An interaction source plus whether it currently holds focus: the highlight for one element.
 *
 * The focus state is kept as the source emits, not by collecting it. A collector starts only in
 * an effect, after the frame that composed the element, and an interaction source replays
 * nothing. So an element Compose focused in that same frame (new contents in a popup that stays
 * open, where focus moves to the first new item at once) stayed unlit: found on the Thor
 * 2026-11-06 in Details' cover and the update popup's Cancel.
 */
@Composable
fun rememberFocusState(): Pair<MutableInteractionSource, Boolean> {
    val source = remember { FocusTrackingSource() }
    return source to source.focused
}

private class FocusTrackingSource(private val inner: MutableInteractionSource = MutableInteractionSource()) :
    MutableInteractionSource by inner {
    private val held = HashSet<androidx.compose.foundation.interaction.FocusInteraction.Focus>()
    var focused by androidx.compose.runtime.mutableStateOf(false)
        private set

    private fun track(i: androidx.compose.foundation.interaction.Interaction) {
        when (i) {
            is androidx.compose.foundation.interaction.FocusInteraction.Focus -> held += i
            is androidx.compose.foundation.interaction.FocusInteraction.Unfocus -> held -= i.focus
            else -> return
        }
        focused = held.isNotEmpty()
    }

    override suspend fun emit(interaction: androidx.compose.foundation.interaction.Interaction) {
        track(interaction)
        inner.emit(interaction)
    }

    override fun tryEmit(interaction: androidx.compose.foundation.interaction.Interaction): Boolean {
        track(interaction)
        return inner.tryEmit(interaction)
    }
}

/**
 * A row or grid of items with focus memory: coming back into it lands on the item you left, the
 * first time on [first]. Without it Android picks the item nearest the one you came from, which in
 * rows of different widths is rarely the one you expect (found on device in JoeyOS).
 */
fun Modifier.focusRow(first: FocusRequester): Modifier = this.focusRestorer(first).focusGroup()

/**
 * A one-shot "focus lands here next" hand-off, for when focus has to go to an element that may
 * not exist yet (rows still loading, a lazy item composed at the next layout, a button a run is
 * about to show). The element asks for focus itself ([landFocus]) from an effect that only runs
 * once it is in the tree, so there is no frame wait and no "not attached" error to swallow; a
 * refused request tries again only on a window focus or input mode change. [arm] it in the event that makes the change.
 */
@Stable
class FocusLanding(armed: Boolean = true) {
    internal var armedAt by mutableIntStateOf(if (armed) 1 else 0)
    internal var landedAt by mutableIntStateOf(0)
    val pending: Boolean get() = armedAt != landedAt
    /**
     * The marked element that's attached now, while the landing is pending: where focus goes when it first enters the
     * popup ([JoeyDialog]'s onEnter). Android moves focus into a window's first item the moment the window gets focus,
     * before any effect runs, so the first row lit for a few frames and then focus jumped to the marked one (A7, Thor
     * 2026-11-12: Player 2 › Controller lit Built-in controls for 25 ms, then None).
     */
    internal var target: FocusRequester? = null
    /** Land again, on the next marked element that is attached (at once if one already is). */
    fun arm() { armedAt = maxOf(armedAt, landedAt) + 1 }
    /**
     * Focus was placed on purpose (a searched-for row, [RowSeek]): drop a landing still waiting for the window. A page
     * opened from a popup takes the row's focus while the popup still closes; the landing came after it and moved
     * focus to the page's first row, off screen. The same when the player tapped another element first (a tab opened by
     * a tap keeps its landing waiting for the first key).
     */
    fun settle() { landedAt = armedAt }
}

/**
 * The element of one popup that had focus last, for popups drawn in one window ([PopupLayers]): Android keeps each
 * window's own focus while another is over it, but not a popup's among several in the same window.
 */
internal class CardFocus {
    var last: FocusRequester? = null
    fun restore(): Boolean = runCatching { last?.requestFocus() }.getOrNull() == true
}
internal val LocalCardFocus = staticCompositionLocalOf<CardFocus?> { null }

/** The landing a popup or page provides for its content ([initialFocus]). */
val LocalFocusLanding = staticCompositionLocalOf<FocusLanding?> { null }

/**
 * Leaves touch mode, once, as soon as this window has focus: a window opened by a tap is in touch mode, where Compose
 * won't focus a clickable. Not before that: Android sends the change to every window on the screen at once, each with its
 * own time limit to answer, and a window still being set up can have none yet. Android 17 on two phones then said
 * "not responding, waited 0 ms for TouchModeEvent" as the pause menu opened, the main thread idle. A
 * window only gets focus once it is set up. Landings ([landFocus]) wait for the window's focus as well, so nothing lights
 * later; call it ahead of the content, so its effect runs before theirs.
 */
@Composable
fun KeyboardModeOnceFocused() {
    val inputMode = LocalInputModeManager.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val asked = remember { booleanArrayOf(false) }
    LaunchedEffect(focused) {
        if (!focused || asked[0]) return@LaunchedEffect
        asked[0] = true
        inputMode.requestInputMode(InputMode.Keyboard)
    }
}

/**
 * Marks where focus lands for [landing]. [enabled] picks which of several candidates is the
 * target (the row you came from, the current choice). Works in lazy lists: an item that isn't
 * composed yet takes focus when the list composes it.
 */
fun Modifier.landFocus(landing: FocusLanding?, enabled: Boolean = true): Modifier = composed {
    val requester = remember { FocusRequester() }
    if (landing != null && enabled && landing.pending) {
        val generation = landing.armedAt
        androidx.compose.runtime.SideEffect { if (landing.pending) landing.target = requester }
        androidx.compose.runtime.DisposableEffect(landing) { onDispose { if (landing.target === requester) landing.target = null } }
        // A landing still pending tries again when the window gets focus back (a system picker
        // closing) and when the first controller key leaves touch mode (the picker was tapped):
        // without that, first-run came back from the folder picker with nothing highlighted.
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val inputModes = LocalInputModeManager.current
        val keys = inputModes.inputMode == InputMode.Keyboard
        LaunchedEffect(landing, generation, windowFocused, keys) {
            if (!windowFocused) return@LaunchedEffect
            PressedFocus.awaited = requester
            // The element can still be composed while its focus node is already gone (the library
            // coming back after a game, window focus gained mid-teardown): requestFocus then throws
            // "FocusRequester is not initialized" (report 1220, Thor, 0.2.12, the launcher crashed).
            // Taken as a refusal: the next attached candidate or the next window focus lands it.
            val landed = try { requester.requestFocus(FocusDirection.Enter) } catch (e: IllegalStateException) {
                JLog.i(TAG, "A focus request found its element detached (landing $generation): ${e.message}")
                false
            }
            if (landed) { landing.landedAt = generation; PressedFocus.awaited = null }
            // Refused in touch mode (a page or popup page opened by a tap, or B back to a row that was tapped): keyboard
            // mode again; the input mode change runs this effect once more and the landing goes through. Touch and the
            // controller so light the same row, and the hints are that row's (a page opened by a tap had nothing lit, or
            // the bar's first place: Zero 40, 2026-12-30).
            else if (!keys) inputModes.requestInputMode(InputMode.Keyboard)
            // Refused (not focusable now, or in touch mode): logged, since the only symptom is
            // "nothing highlighted"; it tries again on the next window focus or input mode change.
            else JLog.i(TAG, "A focus request was refused (landing $generation)")
        }
        androidx.compose.runtime.DisposableEffect(requester) { onDispose { if (PressedFocus.awaited === requester) PressedFocus.awaited = null } }
    }
    this.focusRequester(requester)
}

/** Where focus lands when the popup ([JoeyDialog]) or page ([JoeyPage]) around it opens. */
fun Modifier.initialFocus(enabled: Boolean = true): Modifier = composed {
    this.landFocus(LocalFocusLanding.current, enabled)
}

/**
 * A pressable element the controller and touch both reach: A (DPAD centre after the input
 * layer) and a tap call [onClick]; a long-press calls [onLongClick] (touch's way to Options, since
 * a pad opens Options with Start). One focus target; [source] lights the highlight.
 */
fun Modifier.pressable(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    // Noted for [PressedFocus]: the element a popup opened from, even when a tap left it unfocused.
    val view = androidx.compose.ui.platform.LocalView.current
    val self = remember { FocusRequester() }
    val card = LocalCardFocus.current
    val note = { PressedFocus.note(view, self); card?.last = self }
    val click = { note(); onClick() }
    val long = onLongClick?.let { l -> { note(); l() } }
    this.focusRequester(self).then(if (card == null) Modifier else Modifier.onFocusChanged { if (it.isFocused) card.last = self }).then(
        if (long == null) Modifier.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = click)
        else Modifier.combinedClickable(interactionSource = source, indication = null, enabled = enabled,
            onLongClick = long, onClick = click))
}

/**
 * Where focus goes in a window under a popup (2026-12-07, Fold 8: Global flashed when Advanced was opened
 * in the Shader window and when the Shader window closed). A tap puts Android in touch mode, where the
 * tapped row gives up focus; every popup window then asks for keyboard mode ([JoeyDialog]), which reaches
 * the windows under it too, and a window with nothing focused hands focus to its first item: the page's
 * Global chip lit under the dim at each popup open, swap and close, and stayed lit after. Each [pressable]
 * notes itself here when pressed (a tap, A or a long press), per window; while a popup window is up, focus
 * coming into a window ([keepPressedFocus] at the launcher's root, a popup card's onEnter) goes to that
 * window's pressed element instead, as with the D-pad, so B comes back to the row the popup came from.
 */
internal object PressedFocus {
    private val pressed = java.util.WeakHashMap<android.view.View, FocusRequester>()
    /**
     * The element a landing waits to focus: a window that leaves touch mode with nothing focused gives focus to its first
     * item, and this one takes it instead.
     */
    internal var awaited: FocusRequester? = null
    /** A popup just closed and focus is on its way back to the element it came from. */
    internal var returning = false
    /** Popup windows up now (JoeyDialog's PopupWindowSetup). */
    var popupWindows = 0
        internal set
    fun note(view: android.view.View, element: FocusRequester) { pressed[view] = element }
    /**
     * Popup windows closed, by a key or a touch: the launcher's root ([keepPressedFocus]) lands focus again on each. A tap
     * puts Android in touch mode, where no button takes focus, so the row a popup came from stayed unlit and the first
     * D-pad press went to the first item.
     */
    var closes by mutableIntStateOf(0)
        internal set
    /** Focus to [view]'s last pressed element; false when there is none or it's gone. */
    fun restore(view: android.view.View): Boolean {
        val element = pressed[view] ?: return false
        return runCatching { element.requestFocus() }.getOrDefault(false)
    }
}

/**
 * Out of touch mode, and only then on: after a tap Android answers some frames later, and until it does no button takes
 * focus. Half a second at most, for a window that never gets the answer.
 */
internal suspend fun androidx.compose.ui.input.InputModeManager.leaveTouch() {
    if (inputMode == InputMode.Touch) {
        requestInputMode(InputMode.Keyboard)
        kotlinx.coroutines.withTimeoutOrNull(500) { while (inputMode == InputMode.Touch) androidx.compose.runtime.withFrameNanos { } }
    }
    androidx.compose.runtime.withFrameNanos { }
}

/** A window's root: focus coming in while a popup is up goes to the element pressed last ([PressedFocus]). */
fun Modifier.keepPressedFocus(): Modifier = composed {
    val view = androidx.compose.ui.platform.LocalView.current
    // A popup closed, by a key or a touch: focus back on the element pressed last, the row or chip the popup
    // came from (TV focus guidance: Back returns focus to where it was). Opened by a tap, that element never had focus
    // (touch mode), so the window gave focus to its first item, the top bar, when the popup went (Flip dev_tv
    // 2026-12-21: the Show chip tapped, B, Library lit). Only while Android is still in touch mode.
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val closes = PressedFocus.closes
    val handled = remember { intArrayOf(closes) }
    // This window's input mode while a popup was up: the B that closes it can reach this window as it goes and leave
    // touch mode before the effect below runs (Flip: the Show chip tapped, B, Library lit), so the mode now can't tell.
    val modeNow = inputMode.inputMode
    val touchWhileUp = remember { booleanArrayOf(false) }
    androidx.compose.runtime.SideEffect { if (PressedFocus.popupWindows > 0) touchWhileUp[0] = modeNow == InputMode.Touch }
    LaunchedEffect(closes, windowFocused) {
        if (closes == handled[0] || !windowFocused || PressedFocus.popupWindows > 0) return@LaunchedEffect
        handled[0] = closes
        // Only after a tap (touch mode): with keys alone the window keeps its own focus, the element focus was on
        // (Down to a game, Start, B: back on the game, not the chip pressed before).
        if (!touchWhileUp[0] && inputMode.inputMode != InputMode.Touch) return@LaunchedEffect
        touchWhileUp[0] = false
        // The popup's row opened a page, whose own landing is on its way: that one lights its row.
        if (PressedFocus.awaited != null) return@LaunchedEffect
        // Focus the window hands to its first item as it leaves touch mode goes to that element too (onEnter below).
        PressedFocus.returning = true
        try {
        inputMode.leaveTouch()
        val back = PressedFocus.restore(view)
        // A landing left pending from the touch time tries again once the input mode changes and can take focus
        // after this; once more when that has run.
        kotlinx.coroutines.delay(120)
        if (!PressedFocus.restore(view) && !back) JLog.i(TAG, "A popup closed: no pressed element to land on")
        } finally { PressedFocus.returning = false }
    }
    this.focusProperties { onEnter = {
        if (PressedFocus.popupWindows > 0 || PressedFocus.returning) PressedFocus.restore(view)
        else PressedFocus.awaited?.let { runCatching { it.requestFocus() } }
    } }.focusGroup()
}

/**
 * Makes a read-only row a focus stop. Android only scrolls a list to follow focus, so a row with
 * nothing to press needs a stop of its own for the D-pad to reach it.
 */
fun Modifier.readOnlyFocus(source: MutableInteractionSource): Modifier = this.focusable(interactionSource = source)

/**
 * For a panel drawn over a page (not a popup window): focus moves into it when it opens, and the
 * D-pad can't leave it for the page underneath. The request is made from an effect of the panel
 * itself, so its group is attached when it runs.
 */
fun Modifier.overlayFocus(): Modifier = composed {
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus(FocusDirection.Enter) }
    this
        .focusRequester(requester)
        .focusProperties { onExit = { cancelFocusChange() } }
        .focusGroup()
}

/**
 * Lets a text field inside a [JoeyDialog] claim B / Back while it's being typed in, so cancel
 * steps back one level (stop typing) before it closes the popup.
 */
class DialogBackRegistry {
    private val handlers = mutableListOf<() -> Boolean>()
    fun add(handler: () -> Boolean) { handlers += handler }
    fun remove(handler: () -> Boolean) { handlers -= handler }
    /** True when a registered handler consumed the press. */
    fun handle(): Boolean = handlers.asReversed().any { it() }
}

val LocalDialogBack = staticCompositionLocalOf<DialogBackRegistry?> { null }

/**
 * Brings this whole block into view (a heading and the rows under it) whenever focus is inside
 * it. A list on its own scrolls only far enough to show the focused control, so a heading above
 * a first row stayed hidden (found in JoeyOS). Uses BringIntoViewRequester: no scroll index and
 * no frame wait.
 */
fun Modifier.revealWholeOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    this
        .bringIntoViewRequester(requester)
        .onFocusChanged { if (it.hasFocus) scope.launch { requester.bringIntoView() } }
}

/**
 * L2 / R2 in a long lazy list (2026-11-11): focus moves a page's worth of rows
 * and the list follows. The JoeyOS way: the row a page away is marked and armed, the list scrolls to it if it isn't
 * composed, and the row asks for focus itself once it is ([landFocus]); no frame waits. Each row carries
 * [pagedItem] with its index; the page calls [page] from its PagePrev / PageNext control.
 */
@Stable
class ListPager {
    internal var focused = -1
    internal val landing = FocusLanding(armed = false)
    internal var target by mutableIntStateOf(-1)

    /** Focus goes to row [index], now or as the list composes it. */
    internal fun land(index: Int) { target = index; landing.arm() }

    /** [dir] -1 a page up, 1 a page down, in a list of [count] rows shown by [state]. False when it didn't move. */
    suspend fun page(state: androidx.compose.foundation.lazy.LazyListState, dir: Int, count: Int): Boolean {
        val from = focused
        if (from !in 0 until count || landing.pending) return false
        val per = maxOf(1, state.layoutInfo.visibleItemsInfo.size - 1)
        val to = (from + dir * per).coerceIn(0, count - 1)
        if (to == from) return false
        land(to)
        if (state.layoutInfo.visibleItemsInfo.none { it.index == to }) state.scrollToItem(if (dir < 0) to else maxOf(0, to - per + 1))
        return true
    }
}

/**
 * On a [ListPager]'s list: Up or Down held faster than the list draws waits for the focused row to be on screen. Without
 * it focus looked for the next row from one that was gone, and came back a row or went to the header's chips.
 */
fun Modifier.heldWaits(pager: ListPager, state: androidx.compose.foundation.lazy.LazyListState): Modifier = onPreviewKeyEvent { ev ->
    val key = ev.nativeKeyEvent
    key.repeatCount > 0 && (key.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN || key.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) &&
        pager.focused in 0 until state.layoutInfo.totalItemsCount && state.layoutInfo.visibleItemsInfo.none { it.index == pager.focused }
}

/** A row of a [ListPager]'s list: [index] is its place in the list. */
fun Modifier.pagedItem(pager: ListPager, index: Int): Modifier = composed {
    this.onFocusChanged { if (it.hasFocus) pager.focused = index }.landFocus(pager.landing, pager.target == index)
}

/** On a page (not in a popup window) a field being typed in takes Back first. */
@Composable
internal fun TypingBackHandler(typing: Boolean, inDialog: Boolean, stop: () -> Unit) {
    BackHandler(enabled = typing && !inDialog) { stop() }
}

/** Scrolls an item into view with [margin] around it; an item already that far inside stays put. Gives a focused item's
 *  outline room at a scroll's edge (Compose's own stops with the item flush, so the outline on that side was cut). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class RowGapSpec(private val margin: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = offset - margin
        val end = offset + size + margin
        return when {
            start < 0f -> start
            end > containerSize -> minOf(end - containerSize, start)
            else -> 0f
        }
    }
}

/** [content] with every scroll in it bringing a focused item in with [margin] (12 dp: past a focused outline's reach). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun OutlineRoom(margin: androidx.compose.ui.unit.Dp = 12.dp, content: @Composable () -> Unit) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { margin.toPx() }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides remember(px) { RowGapSpec(px) }, content = content)
}
