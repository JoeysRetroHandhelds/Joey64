package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.layout.isImeVisible
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.text.Words
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.achievements.OfflineBy
import com.joeysretro.joey64.achievements.OfflineRoute
import com.joeysretro.joey64.achievements.PopupSpot
import com.joeysretro.joey64.achievements.RaBridge
import com.joeysretro.joey64.achievements.RaOptions
import com.joeysretro.joey64.achievements.RaSettings
import com.joeysretro.joey64.achievements.UnlockSound
import com.joeysretro.joey64.achievements.UnlockSoundChoice
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.landFocus
import com.joeysretro.joey64.launcher.components.TwoColumns
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.PromptHeader
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.landFocus
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rowTextColor
import com.joeysretro.joey64.launcher.components.rowValueColor
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.launcher.theme.PictureColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/**
 * Settings › RetroAchievements (2026-11-05: sign-in, scratchpad build_signin.py; the tab,
 * build_ratab.py; the pop-up rows and pickers, build_rapop.py).
 *
 * Signed out: a trophy, "Sign in to RetroAchievements", a line on what it does, [Sign in], which
 * opens the sign-in popup. Signed in: two columns that scroll together. Left: Account (picture,
 * name, points), Achievements, Sign out; Play: Hardcore (locked, "Not approved yet"), Encore mode,
 * Spectator mode, Unofficial achievements; More: Screenshot on unlock, Save badges for offline,
 * Rich presence. Right: Pop-ups: Unlocks, Progress, Challenge badges, Leaderboards (locked, "Needs
 * Hardcore"), Game start summary, Pop-up place, Badge place, Pop-ups stay for; Sound: Unlock sound
 * (a picker that plays each as focus reaches it, and Your own sound, a file Joey64 keeps a copy
 * of), Volume (Left / Right in 10% steps, playing the sound at each). Sign out asks first only when unlocks are still unsent (the offline queue,
 * RaUnlockQueue): Stay signed in, or Sign out anyway, which drops them.
 */
@Composable
fun RaTab(onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier, nav: PageNav = PageNav.none) {
    val account by RaBridge.account.collectAsStateWithLifecycle()
    var signingIn by remember { mutableStateOf(false) }
    val signedIn = account != null
    val landing = com.joeysretro.joey64.launcher.components.LocalFocusLanding.current
    // Signed in from the popup: it closes by itself. Signed in or out, the button or rows that had
    // focus are gone, so focus lands on the new screen's first stop (not the rail).
    // Only on a change, not when the tab opens (A8 2026-11-12: A on the tab dropped focus into the list).
    val wasSignedIn = remember { mutableStateOf(signedIn) }
    LaunchedEffect(signedIn) {
        if (signedIn) signingIn = false
        if (signedIn != wasSignedIn.value) { wasSignedIn.value = signedIn; landing?.arm() }
    }

    // Signed out there are no pages: signing out on one, or a search result inside one, comes back to the tab.
    LaunchedEffect(signedIn, nav.page) { if (!signedIn && nav.page != null) { landing?.arm(); nav.close() } }
    if (account == null) SignedOut(onHints, modifier) { signingIn = true }
    else SignedIn(account!!, onHints, modifier, nav)

    if (signingIn) SignInPopup(onDismiss = { signingIn = false })
}

/** The tab's own hints after a row's: B Back. */
@Composable
private fun tabHints() = listOf(Hint("B", stringResource(R.string.hint_back)))

@Composable
private fun SignedOut(onHints: (List<Hint>) -> Unit, modifier: Modifier, onSignIn: () -> Unit) {
    val c = JoeyTheme.colors
    val signedOutHints = listOf(Hint("A", stringResource(R.string.hint_sign_in))) + tabHints()
    LaunchedEffect(Unit) { onHints(signedOutHints) }
    Column(modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(56.dp).joeyFill(c.chip, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_trophy), contentDescription = null, tint = c.gold, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.ra_sign_in_title), style = JoeyTheme.type.heading, color = c.text)
        Text(stringResource(R.string.ra_signed_out_text),
            style = JoeyTheme.type.body, color = c.textDim, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp).padding(top = 7.dp))
        Spacer(Modifier.height(20.dp))
        JoeyButton(stringResource(R.string.ra_sign_in), primary = true, modifier = Modifier.initialFocus(), onClick = onSignIn)
    }
}

/**
 * Username, Password, Sign in. The keyboard's Enter on the password signs in. While signing in the
 * fields are dimmed, the button spins and B cancels. A refused password is cleared and focused,
 * with "Wrong username or password" under it.
 */
@Composable
private fun SignInPopup(onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    val state by RaBridge.signInState.collectAsStateWithLifecycle()
    var user by remember { mutableStateOf(RaBridge.account.value?.user ?: "") }
    var password by remember { mutableStateOf("") }
    // Issue #16 (showpw mockup A): hidden each time the popup opens; Y on Password or a tap on the eye.
    var shown by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf("user") }
    val passwordFocus = remember { FocusRequester() }
    val busy = state == RaBridge.SignInState.Busy
    LaunchedEffect(Unit) { RaBridge.clearSignInError() }
    fun submit() { if (!busy && user.isNotBlank() && password.isNotEmpty()) RaBridge.signIn(user, password) }
    fun close() { RaBridge.cancelSignIn(); onDismiss() }
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboardUp = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    LaunchedEffect(state) {
        if (state == RaBridge.SignInState.Wrong) { password = ""; runCatching { passwordFocus.requestFocus() } }
    }

    JoeyDialog(
        onDismiss = ::close,
        hints = when {
            busy -> listOf(Hint("B", stringResource(R.string.hint_cancel)))
            keyboardUp && focus == "password" -> listOf(Hint("⏎", stringResource(R.string.hint_sign_in)), Hint("B", stringResource(R.string.hint_cancel)))
            keyboardUp -> listOf(Hint("⏎", stringResource(R.string.hint_next)), Hint("B", stringResource(R.string.hint_cancel)))
            focus == "button" -> listOf(Hint("A", stringResource(R.string.hint_sign_in)), Hint("B", stringResource(R.string.hint_cancel)))
            focus == "password" -> listOf(Hint("A", stringResource(R.string.hint_type)), Hint("Y", if (shown) stringResource(R.string.hint_hide_password) else stringResource(R.string.hint_show_password)), Hint("B", stringResource(R.string.hint_cancel)))
            else -> listOf(Hint("A", stringResource(R.string.hint_type)), Hint("B", stringResource(R.string.hint_cancel)))
        },
        onPadButton = { k -> if (k == android.view.KeyEvent.KEYCODE_BUTTON_Y && focus == "password" && !busy && !keyboardUp) shown = !shown },
        width = 420.dp,
        riseWithKeyboard = true,
    ) {
        Column {
            PopupTitle(stringResource(R.string.ra_sign_in_title))
          Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
            FieldLabel(stringResource(R.string.ra_username))
            if (busy) StaticField(user)
            else ControllerTextField(user, { user = it; RaBridge.clearSignInError() }, placeholder = "",
                modifier = (if (user.isEmpty()) Modifier.initialFocus() else Modifier).onFocusChanged { if (it.hasFocus) focus = "user" })
            FieldLabel(stringResource(R.string.ra_password))
            if (busy) StaticField("•".repeat(password.length))
            else ControllerTextField(password, { password = it; RaBridge.clearSignInError() }, placeholder = "", isPassword = true,
                showPassword = shown, onToggleShow = { shown = !shown },
                onSubmit = ::submit, doneWord = R.string.hint_sign_in,
                modifier = Modifier.focusRequester(passwordFocus).then(if (user.isNotEmpty()) Modifier.initialFocus() else Modifier)
                    .onFocusChanged { if (it.hasFocus) focus = "password" })
            val problem = when (val s = state) {
                RaBridge.SignInState.Wrong -> stringResource(R.string.ra_wrong_password)
                is RaBridge.SignInState.Failed -> s.message
                else -> null
            }
            if (problem != null) Row(Modifier.padding(start = 2.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = c.error, modifier = Modifier.size(15.dp))
                Text(problem, style = JoeyTheme.type.note, color = c.error, modifier = Modifier.padding(start = 7.dp))
            }
            // Drawn with the keyboard up too (Fold 8, 2026-12-07: on a touch phone the button vanished with nothing
            // else to tap); the busy row owns a fresh focus landing each time it enters composition.
            run {
                Row(Modifier.padding(top = 12.dp)) {
                    // The focus stop while signing in, so B still reaches the popup.
                    if (busy) Row(
                        Modifier.landFocus(remember { FocusLanding() }).focusable()
                            .background(c.buttonPrimary, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), color = c.onButtonPrimary, strokeWidth = 2.dp)
                        Text(stringResource(R.string.ra_signing_in), style = JoeyTheme.type.button, color = c.onButtonPrimary, modifier = Modifier.padding(start = 8.dp))
                    }
                    else JoeyButton(stringResource(R.string.ra_sign_in), primary = true, modifier = Modifier.onFocusChanged { if (it.hasFocus) focus = "button" }, onClick = ::submit)
                }
                if (busy || problem != null) Text(stringResource(R.string.ra_key_note),
                    style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.padding(start = 2.dp, top = 10.dp))
            }
          }
        }
    }
}

/**
 * First run's last page (D3 2026-11-11, rasetup1_mock.png): Username,
 * Password, Sign in and Skip on one page. Focus starts on Username; A types, Down goes on. Skip or B goes on to
 * the library; a right sign-in goes straight there too (the library's scan then looks every game's achievements
 * up with the box art and cheats, no progress page of its own); a wrong one says so under the fields with focus
 * back on Password. Someone already signed in never sees it. [debugOnly]: the SHOW broadcast's copy, which signs
 * nobody in (Sign in shows the wrong-password line).
 */
@Composable
fun RaSetupStep(debugOnly: Boolean = false, onDone: () -> Unit) {
    val c = JoeyTheme.colors
    val account by RaBridge.account.collectAsStateWithLifecycle()
    val state by RaBridge.signInState.collectAsStateWithLifecycle()
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fakeWrong by remember { mutableStateOf(false) }
    // Issue #16: the same eye as the Settings popup; Y while Password has focus (the page's Y is Control.Search).
    var shown by remember { mutableStateOf(false) }
    var onPassword by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    val busy = state == RaBridge.SignInState.Busy
    // The page lands on Username: the step before it (Import) had already landed, so nothing was pending and the real
    // first run showed no highlight until a D-pad press (Odin 3 Portal 2026-11-12).
    val landing = com.joeysretro.joey64.launcher.components.LocalFocusLanding.current
    LaunchedEffect(Unit) { RaBridge.clearSignInError(); landing?.arm() }
    LaunchedEffect(account) { if (account != null && !debugOnly) onDone() }
    LaunchedEffect(state, fakeWrong) {
        if (state == RaBridge.SignInState.Wrong || fakeWrong) { password = ""; runCatching { passwordFocus.requestFocus() } }
    }
    fun submit() {
        if (busy || user.isBlank() || password.isEmpty()) return
        if (debugOnly) fakeWrong = true else RaBridge.signIn(user, password)
    }
    fun skip() { RaBridge.cancelSignIn(); onDone() }
    // Cancelling stays here. Only arm the retry button on that path, leaving the
    // initial Username landing and wrong-password recovery alone.
    val retry = remember { FocusLanding(armed = false) }
    androidx.activity.compose.BackHandler {
        if (busy) {
            retry.arm()
            RaBridge.cancelSignIn()
        } else skip()
    }
    val yHandler: (com.joeysretro.joey64.launcher.controls.Control) -> Boolean = remember {
        { ctl -> if (ctl == com.joeysretro.joey64.launcher.controls.Control.Search && onPassword) { shown = !shown; true } else false }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.joeysretro.joey64.launcher.controls.ControlBus.push(yHandler)
        onDispose { com.joeysretro.joey64.launcher.controls.ControlBus.pop(yHandler) }
    }

    com.joeysretro.joey64.launcher.components.SetupPage {
        com.joeysretro.joey64.launcher.components.SetupHeading(stringResource(R.string.ra_sign_in_title))
        com.joeysretro.joey64.launcher.components.SetupBody(stringResource(R.string.ra_setup_body))
        Column(Modifier.padding(top = 14.dp).widthIn(max = 360.dp).fillMaxWidth()) {
            FieldLabel(stringResource(R.string.ra_username))
            if (busy) StaticField(user)
            else ControllerTextField(user, { user = it; fakeWrong = false; RaBridge.clearSignInError() }, placeholder = stringResource(R.string.ra_username),
                modifier = Modifier.initialFocus())
            FieldLabel(stringResource(R.string.ra_password))
            if (busy) StaticField("•".repeat(password.length))
            else ControllerTextField(password, { password = it; fakeWrong = false; RaBridge.clearSignInError() }, placeholder = stringResource(R.string.ra_password),
                isPassword = true, showPassword = shown, onToggleShow = { shown = !shown }, onSubmit = ::submit, doneWord = R.string.hint_sign_in,
                modifier = Modifier.focusRequester(passwordFocus).onFocusChanged { onPassword = it.hasFocus })
            val wrong = stringResource(R.string.ra_setup_wrong_password)
            val problem = when (val s = state) {
                RaBridge.SignInState.Wrong -> wrong
                is RaBridge.SignInState.Failed -> s.message
                else -> if (fakeWrong) wrong else null
            }
            if (problem != null) Text(problem, style = JoeyTheme.type.note, color = c.error, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        // As the Settings popup: Sign in and Skip stay with the keyboard up (Fold 8, 2026-12-07).
        run {
            com.joeysretro.joey64.launcher.components.ButtonRow(Modifier.padding(top = com.joeysretro.joey64.launcher.components.SetupButtonsTop)) {
                // The focus stop while signing in, so B still reaches the page.
                if (busy) Row(
                    Modifier.landFocus(remember { FocusLanding() }).focusable()
                        .background(c.buttonPrimary, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), color = c.onButtonPrimary, strokeWidth = 2.dp)
                    Text(stringResource(R.string.ra_signing_in), style = JoeyTheme.type.button, color = c.onButtonPrimary, modifier = Modifier.padding(start = 8.dp))
                }
                else JoeyButton(stringResource(R.string.ra_sign_in), primary = true, modifier = Modifier.landFocus(retry), onClick = ::submit)
                JoeyButton(stringResource(R.string.ra_setup_skip), primary = false, onClick = ::skip)
            }
            com.joeysretro.joey64.launcher.components.SetupSmall(stringResource(R.string.ra_setup_later))
        }
    }
}

/**
 * The same sign-in popup over the paused game (a tap on the Sign-in expired pop-up). It closes by
 * itself once signed in; the game's achievements then load (the host's loginDone).
 */
@Composable
fun InGameSignIn(onDone: () -> Unit) {
    val account by RaBridge.account.collectAsStateWithLifecycle()
    LaunchedEffect(account) { if (account != null) onDone() }
    SignInPopup(onDismiss = onDone)
}

/** A field while the sign-in is under way: its text, dimmed, nothing to press. */
@Composable
private fun StaticField(text: String) {
    val c = JoeyTheme.colors
    val shape = RoundedCornerShape(JoeyTheme.spacing.rowCorner)
    Box(Modifier.fillMaxWidth().joeyFill(c.chip, shape).border(1.dp, c.border, shape).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text, style = JoeyTheme.type.row, color = c.textDim, maxLines = 1)
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 4.dp))
}

@Composable
private fun SignedIn(account: RaBridge.Account, onHints: (List<Hint>) -> Unit, modifier: Modifier, nav: PageNav) {
    val context = LocalContext.current
    val o = RaSettings.options(context).collectAsStateWithLifecycle().value ?: RaOptions()
    val landId = remember(nav.page, nav.from) { nav.start(when (nav.page) { null -> "ach"; SettingsPage.RaNotifications -> "pun"; else -> "off" }) }
    var focused by remember(nav.page) { mutableStateOf(landId) }
    var picker by remember { mutableStateOf<String?>(null) }
    var volumeFocused by remember { mutableStateOf(false) }
    fun set(change: (RaOptions) -> RaOptions) = RaSettings.update(context, change)
    // Offline unlocks: RAOfflineProxy running or not, and Joey64's waiting unlocks, kept current while the tab is open.
    val webKeySet = com.joeysretro.joey64.achievements.RaComments.state.collectAsStateWithLifecycle().value?.owner == account.user
    val proxyRunning = RaBridge.proxyHost.collectAsStateWithLifecycle().value != null
    // The running line is RAOfflineProxy's own provider's answer, asked again every 2 s (a killed proxy says nothing).
    val waiting by produceState(RaBridge.unsentCount()) {
        while (true) { RaBridge.recheckProxy(); value = RaBridge.unsentCount(); kotlinx.coroutines.delay(2_000L) }
    }

    // Hardcore (part B mockup 2026-11-16, screen 1): a choice once RetroAchievements approves Joey64 (until
    // then debug builds with files/dev_hardcore), else locked "Not approved yet" as before.
    val hcAvailable = remember { com.joeysretro.joey64.achievements.RaHardcore.available(context) }
    val backHints = tabHints()
    val changeHint = listOf(Hint("A", stringResource(R.string.hint_change)))
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val hints = if (navRow(focused)) navHints(words, focused)!! else when (focused) {
        "lb" -> if (hcAvailable) changeHint + backHints else backHints
        "hc" -> if (hcAvailable) changeHint + backHints else backHints
        "out" -> listOf(Hint("A", words.get(R.string.hint_sign_out))) + backHints
        else -> changeHint + backHints
    }
    val onText = stringResource(R.string.common_on)
    val offText = stringResource(R.string.common_off)

    @Composable
    fun Toggle(key: String, label: String, on: Boolean, change: (RaOptions, Boolean) -> RaOptions) =
        JoeyRow(label, value = if (on) onText else offText, sideways = true,
            // Up from a column's top row goes to the tab row (2026-11-09, D-pad tabs; it was kept from the other column's).
            modifier = Modifier.initialFocus(landId == key),
            onFocused = { if (it) focused = key }) { set { change(it, !on) } }

    // One list with the panel beside it (2026-11-11). The pickers here (places, how long, sounds, offline
    // unlocks) have pictures or previews of their own, so A opens them; the panel shows what's set.
    val panel = remember(nav.page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    val (title, text) = if (focused == "off") stringResource(R.string.ra_row_offline) to OfflineRoute.describe(o.offlineBy, proxyRunning, waiting)
        else describe(words, focused, account, hcAvailable, hcAvailable && o.hardcore, o.popWarning)
    val seconds = pluralStringResource(R.plurals.ra_seconds, o.popSeconds, o.popSeconds)
    val now = when (focused) {
        "bplace" -> words.get(o.badgePlace.label); "dur" -> seconds
        "snd" -> words.get(o.unlockSound.label); "off" -> OfflineRoute.rowValue(o.offlineBy, proxyRunning, waiting); else -> null
    }
    /** A page's rows with their values, for the panel of the row that opens it. */
    fun inside(page: SettingsPage): List<Pair<String, String>> {
        fun w(id: Int) = words.get(id)
        fun on(v: Boolean) = if (v) onText else offText
        return if (page == SettingsPage.RaNotifications) listOf(w(R.string.ra_row_unlocks) to on(o.popUnlocks), w(R.string.ra_row_progress) to on(o.popProgress), w(R.string.ra_row_challenge) to on(o.popChallenges),
            w(R.string.ra_row_leaderboards) to (if (hcAvailable) on(o.popLeaderboards) else w(R.string.ra_needs_hardcore)), w(R.string.ra_row_start_summary) to on(o.popSummary), w(R.string.ra_row_warning) to on(o.popWarning),
            w(R.string.ra_row_badge_place) to w(o.badgePlace.label), w(R.string.ra_row_stay) to seconds, w(R.string.ra_row_unlock_sound) to w(o.unlockSound.label), w(R.string.ra_row_volume) to "${o.soundVolume}%")
        else listOf(w(R.string.ra_section_account) to account.display, w(R.string.ra_row_offline) to OfflineRoute.rowValue(o.offlineBy, proxyRunning, waiting), w(R.string.ra_row_badges) to on(o.saveBadges),
            w(R.string.ra_row_web_key) to w(if (webKeySet) R.string.ra_web_key_set else R.string.ra_web_key_none))
    }
    val info = if (navRow(focused)) navPanel(words, nav, focused, ::inside)!! else if (focused == "hc" && hcAvailable) com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.ra_row_hardcore), words.get(R.string.ra_hardcore_text),
        listOf(com.joeysretro.joey64.launcher.components.PanelChoice(onText, words.get(R.string.ra_hardcore_on_detail), on = o.hardcore),
            com.joeysretro.joey64.launcher.components.PanelChoice(offText, words.get(R.string.ra_hardcore_off_detail), on = !o.hardcore))) { i ->
        RaSettings.setHardcore(context, i == 0)
    } else com.joeysretro.joey64.launcher.components.PanelInfo(title, text, lines = listOfNotNull(now?.let { words.get(R.string.ra_now) to it }))
    key(nav.page) {
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        run {
            when (nav.page) {
                null -> {
                    SectionLabel(stringResource(R.string.ra_section_play))
                    Toggle("ach", stringResource(R.string.ra_row_achievements), o.achievements) { x, v -> x.copy(achievements = v) }
                    if (hcAvailable) JoeyRow(stringResource(R.string.ra_row_hardcore), sideways = true, value = if (o.hardcore) onText else offText,
                        onFocused = { if (it) focused = "hc" }) { if (!panel.enter()) picker = "hc" }
                    else JoeyRow(stringResource(R.string.ra_row_hardcore), sideways = true, value = stringResource(R.string.ra_not_approved_yet), enabled = false, lock = true, onFocused = { if (it) focused = "hc" })
                    Toggle("enc", stringResource(R.string.ra_row_encore), o.encore) { x, v -> x.copy(encore = v) }
                    Toggle("spec", stringResource(R.string.ra_row_spectator), o.spectator) { x, v -> x.copy(spectator = v) }
                    Toggle("unof", stringResource(R.string.ra_row_unofficial), o.unofficial) { x, v -> x.copy(unofficial = v) }
                    Toggle("shot", stringResource(R.string.ra_row_screenshot), o.screenshotOnUnlock) { x, v -> x.copy(screenshotOnUnlock = v) }
                    // Always on in Hardcore (RetroAchievements' rule B5), as Overclock's "Normal in Hardcore"
                    if (hcAvailable && o.hardcore) JoeyRow(stringResource(R.string.ra_row_rich_presence), sideways = true, value = stringResource(R.string.ra_always_on_in_hardcore), enabled = false, lock = true, onFocused = { if (it) focused = "rp" })
                    else Toggle("rp", stringResource(R.string.ra_row_rich_presence), o.richPresence) { x, v -> x.copy(richPresence = v) }
                    SectionLabel(stringResource(R.string.settings_section_more))
                    PageRow(SettingsPage.RaNotifications, nav, landId) { focused = it }
                    PageRow(SettingsPage.RaAccount, nav, landId) { focused = it }
                }
                SettingsPage.RaNotifications -> {
                    Toggle("pun", stringResource(R.string.ra_row_unlocks), o.popUnlocks) { x, v -> x.copy(popUnlocks = v) }
                    Toggle("ppr", stringResource(R.string.ra_row_progress), o.popProgress) { x, v -> x.copy(popProgress = v) }
                    Toggle("pch", stringResource(R.string.ra_row_challenge), o.popChallenges) { x, v -> x.copy(popChallenges = v) }
                    if (hcAvailable) Toggle("lb", stringResource(R.string.ra_row_leaderboards), o.popLeaderboards) { x, v -> x.copy(popLeaderboards = v) }
                    else JoeyRow(stringResource(R.string.ra_row_leaderboards), sideways = true, value = stringResource(R.string.ra_needs_hardcore), enabled = false, lock = true, onFocused = { if (it) focused = "lb" })
                    Toggle("psum", stringResource(R.string.ra_row_start_summary), o.popSummary) { x, v -> x.copy(popSummary = v) }
                    Toggle("pwarn", stringResource(R.string.ra_row_warning), o.popWarning) { x, v -> x.copy(popWarning = v) }
                    JoeyRow(stringResource(R.string.ra_row_badge_place), sideways = true, value = words.get(o.badgePlace.label), onFocused = { if (it) focused = "bplace" }) { picker = "bplace" }
                    JoeyRow(stringResource(R.string.ra_row_stay), sideways = true, value = seconds, onFocused = { if (it) focused = "dur" }) { picker = "dur" }
                    JoeyRow(stringResource(R.string.ra_row_unlock_sound), sideways = true, value = words.get(o.unlockSound.label), onFocused = { if (it) focused = "snd" }) { picker = "snd" }
                    StepRow(stringResource(R.string.ra_row_volume), "${o.soundVolume}%", UnlockSound.VOLUME_STEPS, o.soundVolume, volumeFocused, first = false,
                        enabled = o.unlockSound != UnlockSoundChoice.None,
                        onFocused = { volumeFocused = it; if (it) focused = "vol" }) { v ->
                        set { it.copy(soundVolume = v) }
                        UnlockSound.play(context, o.unlockSound, v)
                    }
                }
                else -> {
                    AccountBlock(account)
                    JoeyRow(stringResource(R.string.ra_row_offline), Modifier.initialFocus(landId == "off"), sideways = true, value = OfflineRoute.rowValue(o.offlineBy, proxyRunning, waiting) + "  ›",
                        onFocused = { if (it) focused = "off" }) { picker = "off" }
                    Toggle("badge", stringResource(R.string.ra_row_badges), o.saveBadges) { x, v -> x.copy(saveBadges = v) }
                    JoeyRow(stringResource(R.string.ra_row_web_key), sideways = true, value = stringResource(if (webKeySet) R.string.ra_web_key_set else R.string.ra_web_key_none) + "  ›",
                        onFocused = { if (it) focused = "web" }) { picker = "web" }
                    JoeyRow(stringResource(R.string.ra_row_sign_out), sideways = true, onFocused = { if (it) focused = "out" }) {
                        if (RaBridge.unsentCount() > 0) picker = "out" else RaBridge.signOut()
                    }
                }
            }
        }
    }
    }

    when (picker) {
        "bplace" -> PlacePicker(stringResource(R.string.ra_row_badge_place), stringResource(R.string.ra_badge_place_subtitle), o.badgePlace, taken = o.popPlace, takenBy = stringResource(R.string.ra_taken_by_popups),
            badges = true, onDismiss = { picker = null }) { spot -> set { it.copy(badgePlace = spot) }; picker = null }
        "dur" -> StayPicker(o.popSeconds, onDismiss = { picker = null }) { s -> set { it.copy(popSeconds = s) }; picker = null }
        "snd" -> SoundPicker(o.unlockSound, o.soundVolume, onDismiss = { UnlockSound.stop(); picker = null }) { s ->
            set { it.copy(unlockSound = s) }; picker = null
        }
        "hc" -> com.joeysretro.joey64.launcher.components.JoeyDialog(onDismiss = { picker = null },
            hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
            // A narrow screen has no panel: the same two choices as a popup.
            androidx.compose.foundation.layout.Column {
                com.joeysretro.joey64.launcher.components.PopupTitle(stringResource(R.string.ra_row_hardcore), stringResource(R.string.ra_hardcore_text))
                for (on in listOf(true, false)) com.joeysretro.joey64.launcher.components.JoeyRow(if (on) onText else offText,
                    if (on == o.hardcore) Modifier.initialFocus() else Modifier,
                    detail = if (on) stringResource(R.string.ra_hardcore_on_detail) else stringResource(R.string.ra_hardcore_off_detail)) {
                    RaSettings.setHardcore(context, on); picker = null
                }
            }
        }
        "web" -> WebKeyPopup(account.user) { picker = null }
        "out" -> SignOutPrompt(RaBridge.unsentCount(), onDismiss = { picker = null }) { picker = null; RaBridge.signOut() }
        "off" -> OfflinePicker(o.offlineBy, proxyRunning, onDismiss = { picker = null }) { by -> set { it.copy(offlineBy = by) }; picker = null }
    }
}

/**
 * Offline unlocks (mockup 2026-11-08, scratchpad build_proxy2.py): Joey64 or RAOfflineProxy, one at
 * a time; RAOfflineProxy's line says whether it's running right now. Applies from the next game.
 */
@Composable
private fun OfflinePicker(current: OfflineBy, proxyRunning: Boolean, onDismiss: () -> Unit, onPick: (OfflineBy) -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
        Column {
            PopupTitle(stringResource(R.string.ra_row_offline), stringResource(R.string.ra_offline_subtitle))
            for (by in OfflineBy.entries) {
                val on = by == current
                JoeyRow(by.label,
                    modifier = if (on) Modifier.initialFocus() else Modifier,
                    detail = when (by) {
                        OfflineBy.Joey64 -> stringResource(R.string.ra_offline_joey64)
                        OfflineBy.Proxy -> stringResource(R.string.ra_offline_proxy)
                    },
                    value = if (by == OfflineBy.Proxy) (if (proxyRunning) stringResource(R.string.ra_offline_running) else stringResource(R.string.ra_offline_not_running)) else null,
                    trailing = { f ->
                        if (on) Icon(painterResource(R.drawable.ic_tick), contentDescription = stringResource(R.string.collection_chosen), tint = rowValueColor(c, f), modifier = Modifier.size(16.dp))
                    }) { onPick(by) }
            }
            PopupNote(stringResource(R.string.ra_offline_note))
        }
    }
}

/**
 * Sign out while unlocks still wait to reach RetroAchievements (the offline queue): they belong to
 * this account, so signing out drops them. Staying is first.
 */
@Composable
private fun SignOutPrompt(count: Int, onDismiss: () -> Unit, onSignOut: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        Column {
            PromptHeader(R.drawable.ic_wifi_off, pluralStringResource(R.plurals.ra_unsent_title, count, count))
            PromptText(androidx.compose.ui.text.AnnotatedString(pluralStringResource(R.plurals.ra_unsent_text, count)))
            JoeyOption(stringResource(R.string.ra_stay_signed_in), modifier = Modifier.initialFocus()) { onDismiss() }
            JoeyOption(stringResource(R.string.ra_sign_out_anyway)) { onSignOut() }
        }
    }
}

/**
 * The account's own Web API key: type or paste it, Save; Remove when there is one. The key in use is never shown again.
 * Settings › RetroAchievements opens it, and an achievement's page over a paused game, which has no Settings.
 */
@Composable
internal fun WebKeyPopup(user: String, onDismiss: () -> Unit) {
    val has = com.joeysretro.joey64.achievements.RaComments.state.collectAsStateWithLifecycle().value?.owner == user
    // The popup keeps the look it opened with: saving and removing both close it.
    val had = remember { has }
    var key by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf("key") }
    var wrong by remember { mutableStateOf(false) }
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    val keyboardUp = androidx.compose.foundation.layout.WindowInsets.Companion.isImeVisible
    fun save() { if (com.joeysretro.joey64.achievements.RaComments.valid(key)) { RaBridge.setWebKey(key); onDismiss() } else wrong = true }
    val close = Hint("B", stringResource(R.string.hint_cancel))
    JoeyDialog(onDismiss = onDismiss, hints = when {
        focus != "key" -> listOf(Hint("A", stringResource(R.string.hint_select)), close)
        keyboardUp -> listOf(Hint("⏎", stringResource(R.string.hint_save)), close)
        else -> listOf(Hint("A", stringResource(R.string.hint_type)), Hint("Y", stringResource(if (shown) R.string.ra_web_key_hide else R.string.ra_web_key_show)), close)
    }, onPadButton = { k -> if (k == android.view.KeyEvent.KEYCODE_BUTTON_Y && focus == "key" && !keyboardUp) shown = !shown },
        width = 470.dp, riseWithKeyboard = true) {
        Column {
            PopupTitle(stringResource(R.string.ra_row_web_key))
            Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
                ControllerTextField(key, { key = it.trim().take(128); wrong = false }, placeholder = stringResource(if (had) R.string.ra_web_key_replace else R.string.ra_web_key_field),
                    isPassword = true, showPassword = shown, onToggleShow = { shown = !shown }, onSubmit = ::save, doneWord = R.string.hint_save,
                    modifier = Modifier.initialFocus().onFocusChanged { if (it.hasFocus) focus = "key" })
                if (wrong) Text(stringResource(R.string.ra_web_key_wrong), style = JoeyTheme.type.note, color = JoeyTheme.colors.error, modifier = Modifier.padding(start = 2.dp, top = 8.dp))
                Text(stringResource(R.string.ra_help_web_key), style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(start = 2.dp, top = 8.dp))
                com.joeysretro.joey64.launcher.components.ButtonRow(Modifier.padding(top = 12.dp).onFocusChanged { if (it.hasFocus) focus = "button" }) {
                    JoeyButton(stringResource(R.string.hint_save), primary = true, onClick = ::save)
                    if (had) JoeyButton(stringResource(R.string.hint_remove), primary = false) { RaBridge.setWebKey(null); onDismiss() }
                }
            }
        }
    }
}

private fun describe(words: Words, key: String, account: RaBridge.Account, lbOpen: Boolean, hardcore: Boolean = false, warningOn: Boolean = true): Pair<String, String> {
    fun w(id: Int) = words.get(id)
    return when (key) {
        "ach" -> w(R.string.ra_row_achievements) to w(R.string.ra_help_achievements)
        "web" -> w(R.string.ra_row_web_key) to w(R.string.ra_help_web_key)
        "out" -> w(R.string.ra_row_sign_out) to words.get(R.string.ra_help_sign_out, account.display)
        "hc" -> w(R.string.ra_row_hardcore) to w(R.string.ra_help_hardcore_locked)
        "enc" -> w(R.string.ra_row_encore) to w(R.string.ra_help_encore)
        "spec" -> w(R.string.ra_row_spectator) to w(R.string.ra_help_spectator)
        "unof" -> w(R.string.ra_row_unofficial) to w(R.string.ra_help_unofficial)
        "shot" -> w(R.string.ra_row_screenshot) to w(R.string.ra_help_screenshot)
        "badge" -> w(R.string.ra_row_badges) to w(R.string.ra_help_badges)
        "rp" -> w(R.string.ra_row_rich_presence) to w(if (hardcore) R.string.ra_help_rich_presence_hardcore else R.string.ra_help_rich_presence)
        "pun" -> w(R.string.ra_row_unlocks) to w(R.string.ra_help_unlocks)
        "ppr" -> w(R.string.ra_row_progress) to w(R.string.ra_help_progress)
        "pch" -> w(R.string.ra_row_challenge) to w(R.string.ra_help_challenge)
        "lb" -> w(R.string.ra_row_leaderboards) to w(if (lbOpen) R.string.ra_help_leaderboards else R.string.ra_help_leaderboards_locked)
        "psum" -> w(R.string.ra_row_start_summary) to w(R.string.ra_help_start_summary)
        "pwarn" -> w(R.string.ra_row_warning) to w(if (warningOn) R.string.ra_help_warning_on else R.string.ra_help_warning_off)
        "bplace" -> w(R.string.ra_row_badge_place) to w(R.string.ra_help_badge_place)
        "snd" -> w(R.string.ra_row_unlock_sound) to w(R.string.ra_help_unlock_sound)
        "vol" -> w(R.string.ra_row_volume) to w(R.string.ra_help_volume)
        else -> w(R.string.ra_row_stay) to w(R.string.ra_help_stay)
    }
}

/** The account's picture, name and points (points come when the server answers). */
@Composable
private fun AccountBlock(account: RaBridge.Account) {
    val c = JoeyTheme.colors
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, account.avatar, account.avatar?.lastModified()) {
        value = account.avatar?.let { f -> withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() } }
    }
    Row(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        val shape = CircleShape
        if (picture != null) Image(picture!!, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(shape))
        else Box(Modifier.size(44.dp).background(Brush.linearGradient(listOf(PictureColors.avatarFrom, PictureColors.avatarTo)), shape))
        Column(Modifier.padding(start = 12.dp)) {
            Text(account.display, style = JoeyTheme.type.row.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = c.text)
            val n = NumberFormat.getIntegerInstance()
            if (account.score != null) Text(stringResource(R.string.ra_points, n.format(account.score), n.format(account.softcore ?: 0)),
                style = JoeyTheme.type.small, color = c.textDim)
        }
    }
}

/** A popup choice with the tick on the one in use; [note] greys it out with a word on why (the badges' spot). */
@Composable
internal fun TickOption(label: String, on: Boolean, modifier: Modifier = Modifier, note: String? = null, detail: String? = null, onFocused: ((Boolean) -> Unit)? = null, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    JoeyRow(label, modifier = modifier, detail = detail, enabled = note == null, onFocused = onFocused, trailing = { f ->
        if (note != null) Text(note, style = JoeyTheme.type.small, color = c.textFaint)
        else if (on) Icon(painterResource(R.drawable.ic_tick), contentDescription = stringResource(R.string.collection_chosen), tint = rowValueColor(c, f), modifier = Modifier.size(16.dp))
    }, onClick = onClick)
}

/**
 * Pop-up place / Badge place: the six spots, the other one's spot greyed ("Badges"), and a live
 * 16:9 preview with a 4:3 game showing where the focused choice puts it.
 */
@Composable
internal fun PlacePicker(
    title: String, subtitle: String, current: PopupSpot, taken: PopupSpot, takenBy: String,
    badges: Boolean = false, onDismiss: () -> Unit, onPick: (PopupSpot) -> Unit,
) {
    var shown by remember { mutableStateOf(current) }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close))), width = 600.dp) {
        Column {
            PopupTitle(title, subtitle)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.width(230.dp)) {
                    for (spot in PopupSpot.entries) {
                        TickOption(stringResource(spot.label), spot == current, note = if (spot == taken) takenBy else null,
                            modifier = if (spot == current) Modifier.initialFocus() else Modifier,
                            onFocused = { if (it) shown = spot }) { onPick(spot) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    PlacePreview(if (badges) taken else shown, if (badges) shown else taken)
                    PopupNote(stringResource(R.string.ra_place_note))
                }
            }
        }
    }
}

@Composable
private fun PlacePreview(popup: PopupSpot, badges: PopupSpot) {
    val c = JoeyTheme.colors
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(PictureColors.screen, RoundedCornerShape(4.dp)).border(1.dp, c.border, RoundedCornerShape(4.dp))) {
        // The 4:3 game in the middle.
        Box(Modifier.fillMaxHeight().aspectRatio(4f / 3f).align(Alignment.Center)
            .background(Brush.verticalGradient(listOf(PictureColors.gameSky, PictureColors.gameGround))))
        Box(Modifier.align(popup.alignment()).padding(6.dp).width(64.dp).height(16.dp)
            .background(c.surface, RoundedCornerShape(3.dp)).border(1.dp, c.gold, RoundedCornerShape(3.dp)))
        Row(Modifier.align(badges.alignment()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(11.dp).background(PictureColors.badgeBlue, RoundedCornerShape(2.dp)))
            Box(Modifier.size(11.dp).background(PictureColors.badgeGreen, RoundedCornerShape(2.dp)))
        }
    }
}

private fun PopupSpot.alignment(): Alignment = when (this) {
    PopupSpot.TopLeft -> Alignment.TopStart
    PopupSpot.TopMiddle -> Alignment.TopCenter
    PopupSpot.TopRight -> Alignment.TopEnd
    PopupSpot.BottomLeft -> Alignment.BottomStart
    PopupSpot.BottomMiddle -> Alignment.BottomCenter
    PopupSpot.BottomRight -> Alignment.BottomEnd
}

@Composable
private fun StayPicker(current: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(stringResource(R.string.ra_row_stay), stringResource(R.string.ra_stay_subtitle))
            for (s in RaOptions.STAY_SECONDS) {
                TickOption(pluralStringResource(R.plurals.ra_seconds, s, s), s == current, modifier = if (s == current) Modifier.initialFocus() else Modifier) { onPick(s) }
            }
            PopupNote(stringResource(R.string.ra_stay_note))
        }
    }
}

/**
 * Unlock sound: None, Joey64's three, Your own sound ›. Each plays as focus moves to it (not the
 * one focused when it opens). Your own sound opens Android's file picker; a file that goes in is
 * picked and played, one that doesn't says why under the list.
 */
@Composable
private fun SoundPicker(current: UnlockSoundChoice, volume: Int, onDismiss: () -> Unit, onPick: (UnlockSoundChoice) -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf(false) }
    val files = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val err = withContext(Dispatchers.IO) { UnlockSound.importOwn(context, uri) }
            problem = err
            if (err == null) { UnlockSound.play(context, UnlockSoundChoice.Own, volume); onPick(UnlockSoundChoice.Own) }
        }
    }
    fun focusedOn(s: UnlockSoundChoice, has: Boolean) {
        if (!has) return
        if (!opened) { opened = true; return }
        if (s != UnlockSoundChoice.Own || UnlockSound.ownFile(context).isFile) UnlockSound.play(context, s, volume) else UnlockSound.stop()
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_pick)), Hint("B", stringResource(R.string.hint_close)))) {
        Column {
            PopupTitle(stringResource(R.string.ra_row_unlock_sound), stringResource(R.string.ra_sound_subtitle))
            for (s in UnlockSoundChoice.entries) {
                val own = s == UnlockSoundChoice.Own
                TickOption(if (own) stringResource(R.string.ra_sound_own) else stringResource(s.label), s == current,
                    modifier = if (s == current) Modifier.initialFocus() else Modifier,
                    onFocused = { focusedOn(s, it) }) {
                    if (own) files.launch(arrayOf("audio/wav", "audio/x-wav", "audio/ogg", "audio/mpeg", "audio/*"))
                    else onPick(s)
                }
            }
            problem?.let { msg ->
                Row(Modifier.padding(start = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = JoeyTheme.colors.error, modifier = Modifier.size(15.dp))
                    Text(msg, style = JoeyTheme.type.note, color = JoeyTheme.colors.error, modifier = Modifier.padding(start = 7.dp))
                }
            }
            PopupNote(stringResource(R.string.ra_sound_note))
        }
    }
}
