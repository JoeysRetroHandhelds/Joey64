package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.HintRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.Hdr
import com.joeysretro.joey64.video.HdrPick
import com.joeysretro.joey64.video.HdrGame
import com.joeysretro.joey64.video.HdrPreview
import com.joeysretro.joey64.video.HdrStore
import kotlinx.coroutines.delay

internal val LocalTvControls = androidx.compose.runtime.staticCompositionLocalOf<(((@Composable () -> Unit)?) -> Boolean)?> { null }

private enum class HdrStage { Sun, White, Ask, Ready }

/**
 * HDR's two steps (hdr-calibrate mockup 2026-12-25): a sun in a patch at the reported peak,
 * then normal white on the picture. Then one question, once, and the card with the numbers.
 * Over the paused game when it can show HDR ([HdrGame.now]), else on Joey64's own test picture. [onPicked] runs when both
 * steps are done (HDR goes on); leaving before that changes nothing.
 */
@Composable
internal fun HdrCalibration(onPicked: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    // Capture the connection, including an SDR refusal. Never restart a TV step on the handheld.
    val route = remember { Hdr.tv }
    val screen = remember { Hdr.active }
    val elsewhere = com.joeysretro.joey64.launcher.components.LocalPopupLayers.current
    if (route !== Hdr.tv || route != null && (!route.accepts(Hdr.tv) || HdrGame.now == null)) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    if (route != null && elsewhere?.tv != true) {
        val host = LocalTvControls.current
        val picked by rememberUpdatedState(onPicked)
        val done by rememberUpdatedState(onDone)
        DisposableEffect(route) {
            val up = host?.invoke {
                if (route.accepts(Hdr.tv)) HdrCalibration({ picked() }) { done() }
            } == true
            if (!up) done()
            onDispose { if (up) host?.invoke(null) }
        }
        return
    }
    if (screen == null) { LaunchedEffect(Unit) { onDone() }; return }
    val store = remember { HdrStore(context) }
    var setting by remember { mutableFloatStateOf(Hdr.gameSetting(context)) }
    var pick by remember { mutableStateOf(store.of(screen)) }
    var stage by remember { mutableStateOf(HdrStage.Sun) }
    var sun by remember { mutableIntStateOf(Hdr.reference(screen, pick)) }
    var white by remember { mutableIntStateOf(Hdr.white(screen, pick, setting)) }
    // [white] as a factor on the brightness setting, from its last step: a setting that moves meanwhile moves it along.
    var factor by remember { mutableStateOf(pick) }
    fun whiteTo(nits: Int) { white = nits; factor = Hdr.withWhite(screen, factor.copy(peak = Hdr.HIGH), setting, nits) }
    if (route == null) DisposableEffect(Unit) {
        val watch = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val now = Hdr.gameSetting(context)
                if (now != setting) { setting = now; white = Hdr.follow(screen, factor, now) }
            }
        }
        context.contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), false, watch)
        onDispose { context.contentResolver.unregisterContentObserver(watch) }
    }
    var plain by remember { mutableStateOf(false) }
    // -1 / 1 while ◀ / ▶ is down.
    var dir by remember { mutableIntStateOf(0) }
    val game = remember { HdrGame.now }
    // Its own test picture is a picture for the device's screen: with the menu on another one it can't be set there.
    if (game == null && elsewhere != null) { LaunchedEffect(Unit) { elsewhere.bringHere() }; return }
    var preview by remember { mutableStateOf<HdrPreview?>(null) }
    val reported = Hdr.reported(screen)
    // At the limit both patches are equal by construction. This tells us nothing about clipping.
    val atLimit = sun >= reported
    val peak = if (stage == HdrStage.Ready) Hdr.peak(screen, pick) else sun
    val whiteNow = if (stage == HdrStage.Ready) Hdr.white(screen, pick, setting) else white.coerceAtMost(peak)

    val shown = game ?: preview
    LaunchedEffect(shown, setting, stage, sun, whiteNow, peak, plain) {
        if (route === Hdr.tv) shown?.show(!(plain && stage == HdrStage.White), if (stage == HdrStage.Sun) Hdr.white(screen, HdrPick(), setting) else whiteNow,
            if (stage == HdrStage.Sun) reported else peak, if (stage == HdrStage.Sun) sun else 0)
    }
    DisposableEffect(Unit) { onDispose { if (route === Hdr.tv) game?.saved(); preview?.close() } }

    fun failed() {
        store.save(screen, store.of(screen).copy(failed = true))
        onDone()
    }
    // HDR10 that couldn't be started over the game: MainActivity noticed and saved it.
    if (game != null) LaunchedEffect(Unit) { while (true) { delay(500); if (game.failed) { onDone(); break } } }

    fun save(p: HdrPick) { if (route !== Hdr.tv) return; pick = p; store.save(screen, p) }
    fun answer(a: String) { save(pick.copy(answer = a, asked = true)); stage = HdrStage.Ready }
    fun next() {
        if (route !== Hdr.tv) return
        if (route != null && (plain || game?.running != true)) { plain = false; return }
        dir = 0
        when (stage) {
            HdrStage.Sun -> { if (white != whiteNow) whiteTo(whiteNow); plain = false; stage = HdrStage.White }
            HdrStage.White -> {
                save(Hdr.calibrated(screen, pick, setting, if (atLimit) 0 else sun, whiteNow).copy(gone = if (atLimit) null else true, done = true, failed = false))
                JLog.i("Joey64Video", "HDR calibrated: peak $peak nits (${if (atLimit) "screen report" else "the sun went"}), normal white $whiteNow, the screen reports $reported")
                onPicked()
                plain = false
                stage = if (!pick.asked && com.joeysretro.joey64.reports.ReportPrefs.on(context)) HdrStage.Ask else HdrStage.Ready
            }
            else -> {}
        }
    }
    fun other() {
        if (stage == HdrStage.Sun) sun = reported
        if (stage == HdrStage.White) plain = !plain
    }
    fun back(): Boolean = when (stage) {
        HdrStage.White -> { dir = 0; plain = false; stage = HdrStage.Sun; true }
        HdrStage.Ask -> { answer(""); true }
        else -> false
    }
    fun step(d: Int, times: Int) {
        if (stage == HdrStage.Sun) sun = Hdr.peakStep(sun, d, times, reported)
        else if (stage == HdrStage.White && !plain) whiteTo(Hdr.whiteStep(whiteNow, d, times, peak))
    }
    // Pressed: one step at once, so a press shorter than a frame counts too.
    fun hold(d: Int) { if (d != 0 && d != dir) step(d, 1); dir = d }
    // Held: after a moment again and again, faster after a second and a half.
    val stepNow by rememberUpdatedState { d: Int, times: Int -> step(d, times) }
    LaunchedEffect(dir) {
        if (dir == 0) return@LaunchedEffect
        delay(400)
        var n = 0
        while (true) { stepNow(dir, if (n++ > 12) 5 else 1); delay(90) }
    }

    var asDismiss by remember { mutableStateOf(false) }
    val steps = stage == HdrStage.Sun || stage == HdrStage.White
    JoeyDialog(onDismiss = { if (!asDismiss) { asDismiss = true; onDone() } }, hints = emptyList(), bare = true, interceptBack = { back() },
        onPadButton = { code -> if (code == android.view.KeyEvent.KEYCODE_BUTTON_X) other() }) {
        // The dialog's landing is used up by the first step: the steps, the question and the card each land anew.
        val landing = remember(if (steps) HdrStage.Sun else stage) { com.joeysretro.joey64.launcher.components.FocusLanding() }
        androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalFocusLanding provides landing) { BoxWithConstraints(Modifier.fillMaxSize()) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            if (game == null && window != null) AndroidView({ c -> HdrPreview(c, window, screen) { failed() }.also { preview = it } }, Modifier.fillMaxSize())
            val narrow = maxWidth < 700.dp
            val h = maxHeight
            if (steps) Box(Modifier.fillMaxSize().initialFocus().focusable().onKeyEvent { e ->
                val down = e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN
                when (e.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { if (!down) hold(0) else if (e.nativeKeyEvent.repeatCount == 0) hold(-1); true }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { if (!down) hold(0) else if (e.nativeKeyEvent.repeatCount == 0) hold(1); true }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> { if (down && e.nativeKeyEvent.repeatCount == 0) next(); true }
                    android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN -> true
                    else -> false
                }
            }) {
                fun tap(key: String) { when (key) { "A" -> next(); "X" -> other(); "B" -> if (!back()) { asDismiss = true; onDone() } } }
                if (stage == HdrStage.Sun) {
                    Column(Modifier.align(Alignment.TopCenter).padding(top = h * 0.06f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.hdr_step1_title), style = JoeyTheme.type.popupTitle, color = Color.White)
                        Text(stringResource(R.string.hdr_step1_of), style = JoeyTheme.type.note, color = STEP_DIM)
                    }
                    // The patch ends at 0.58 of the height.
                    Column(Modifier.align(Alignment.TopCenter).offset(y = h * 0.61f).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(if (atLimit) R.string.hdr_step1_still else R.string.hdr_step1_help), style = JoeyTheme.type.row, color = Color.White, textAlign = TextAlign.Center)
                        Text(if (atLimit) stringResource(R.string.hdr_step1_goes_on, reported) else stringResource(R.string.hdr_step1_back),
                            style = JoeyTheme.type.note, color = STEP_DIM, textAlign = TextAlign.Center)
                        Stepper(stringResource(R.string.video_hdr_nits, sun), Modifier.padding(top = 10.dp).widthIn(min = 240.dp)) { hold(it) }
                    }
                    HintRow(listOfNotNull(Hint("◀ ▶", stringResource(R.string.hint_change)), Hint("A", stringResource(R.string.hint_next)),
                        if (atLimit) null else Hint("X", stringResource(if (narrow) R.string.hdr_reported_short else R.string.hdr_reported)),
                        Hint("B", stringResource(R.string.hint_back))), Modifier.align(Alignment.BottomCenter), onTap = ::tap)
                } else {
                    if (plain) Row(Modifier.align(Alignment.TopStart).padding(16.dp).background(BAR, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(stringResource(R.string.hdr_normal_picture), style = JoeyTheme.type.note, color = JoeyTheme.colors.gold)
                        Text(" · " + stringResource(R.string.hdr_for_hdr), style = JoeyTheme.type.note, color = Color.White)
                    }
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        val words: @Composable (Modifier) -> Unit = { m ->
                            Column(m) {
                                Text(stringResource(if (whiteNow == peak) R.string.hdr_no_room else R.string.hdr_step2_help), style = JoeyTheme.type.row, color = Color.White)
                                Text(stringResource(R.string.hdr_step2_of), style = JoeyTheme.type.note, color = STEP_DIM)
                            }
                        }
                        val stepper: @Composable () -> Unit = { Stepper(stringResource(R.string.video_hdr_nits, whiteNow), Modifier.widthIn(min = 170.dp)) { hold(it) } }
                        Box(Modifier.fillMaxWidth().background(BAR).padding(horizontal = 20.dp, vertical = 8.dp)) {
                            if (narrow) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { words(Modifier.fillMaxWidth()); stepper() }
                            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { words(Modifier.weight(1f)); stepper() }
                        }
                        HintRow(listOf(Hint("◀ ▶", stringResource(R.string.hint_change)), Hint("A", stringResource(R.string.hint_next)),
                            Hint("X", if (plain) "HDR" else stringResource(R.string.hdr_normal_picture)), Hint("B", stringResource(R.string.hint_back))), onTap = ::tap)
                    }
                }
            } else Box(Modifier.fillMaxSize()) {
                val c = JoeyTheme.colors
                Column(Modifier.align(Alignment.Center).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 40.dp).widthIn(max = 470.dp).background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 12.dp).verticalScroll(rememberScrollState())) {
                    if (stage == HdrStage.Ask) androidx.compose.runtime.key("ask") {
                        PopupTitle(stringResource(R.string.hdr_ask_title), stringResource(R.string.hdr_ask_sub))
                        JoeyRow(stringResource(R.string.hdr_ask_right), Modifier.initialFocus()) { answer("right") }
                        JoeyRow(stringResource(R.string.hdr_ask_bright)) { answer("bright") }
                        JoeyRow(stringResource(R.string.hdr_ask_dark)) { answer("dark") }
                        JoeyRow(stringResource(R.string.hdr_ask_washed), detail = stringResource(R.string.hdr_ask_washed_d)) { answer("washed") }
                        JoeyRow(stringResource(R.string.hdr_ask_same), detail = stringResource(R.string.hdr_ask_same_d)) { answer("same") }
                        JoeyRow(stringResource(R.string.hint_skip)) { answer("") }
                    } else androidx.compose.runtime.key("ready") {
                        PopupTitle(stringResource(R.string.hdr_ready_title), stringResource(R.string.hdr_ready_sub))
                        for ((name, n) in listOf(R.string.video_row_hdr_peak to peak, R.string.video_row_hdr_white to whiteNow))
                            Row(Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 3.dp)) {
                                Text(stringResource(name), style = JoeyTheme.type.row, color = c.text, modifier = Modifier.weight(1f))
                                Text(stringResource(R.string.video_hdr_nits, n), style = JoeyTheme.type.row, color = c.value)
                            }
                        JoeyRow(stringResource(R.string.hdr_done), Modifier.initialFocus()) { asDismiss = true; onDone() }
                        JoeyRow(stringResource(R.string.hdr_again)) { sun = Hdr.reference(screen, pick); white = Hdr.white(screen, pick, setting); factor = pick; stage = HdrStage.Sun }
                        JoeyRow(stringResource(R.string.hdr_reset), detail = stringResource(R.string.hdr_reset_d, reported)) { save(pick.copy(peak = 0, white = 1f, gone = null)) }
                    }
                }
                HintRow(if (stage == HdrStage.Ask) listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_skip)))
                    else listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), Modifier.align(Alignment.BottomCenter))
            }
        } }
    }
}

private val STEP_DIM = com.joeysretro.joey64.launcher.theme.HdrStepDim
private val BAR = com.joeysretro.joey64.launcher.theme.HdrStepBar

/** ‹ 420 nits ›: a finger down on an arrow counts as its button held. */
@Composable
private fun Stepper(value: String, modifier: Modifier, onHold: (Int) -> Unit) {
    val hold by rememberUpdatedState(onHold)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        for (d in listOf(-1, 0, 1)) {
            if (d == 0) Text(value, style = JoeyTheme.type.popupTitle, color = JoeyTheme.colors.gold)
            else Text(if (d < 0) "‹" else "›", style = JoeyTheme.type.popupTitle, color = Color.White, modifier = Modifier
                .pointerInput(d) { detectTapGestures(onPress = { hold(d); tryAwaitRelease(); hold(0) }) }.padding(horizontal = 18.dp, vertical = 6.dp))
        }
    }
}
