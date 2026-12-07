package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * A text field that behaves on a controller the TV way, carried over from JoeyOS (found on
 * device there: a plain field popped the keyboard just by being landed on, swallowed B, and
 * trapped the D-pad). Used for the search box and RetroAchievements sign-in.
 *  - Landing on it only highlights it. A, or a tap, starts typing and opens the keyboard.
 *  - While typing, B / Back stops typing and leaves it highlighted; the keyboard's Done stops
 *    typing and moves on ([onDone], or the next item down).
 *  - While the keyboard is up the D-pad belongs to the keyboard.
 */
@Composable
fun ControllerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    /** Enter: moves focus on itself, true when it did (else focus goes back to the box). */
    onDone: (() -> Boolean)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Typing (keyboard up) from the start: a name popup, where typing is the only thing to do. */
    startTyping: Boolean = false,
    /** The keyboard's Done: when set, it's handed the press instead of typing stopping and focus moving on. */
    onSubmit: (() -> Unit)? = null,
    /** GameShark codes (Add code): monospace, capitals, several lines; Enter starts a new line and B stops typing. */
    code: Boolean = false,
    /**
     * A password field's eye (issue #16, approved showpw mockup A, Joey 2026-12-06): drawn at the field's end, a tap
     * shows or hides the password ([showPassword] is the caller's, so its Y press can do the same).
     */
    onToggleShow: (() -> Unit)? = null,
) {
    val c = JoeyTheme.colors
    var typing by remember { mutableStateOf(startTyping) }
    // The text with its cursor. Given only the text, the field put the cursor before it when typing started
    // again (Search › Edit search on the Odin 3, 2026-11-11: "zelda", then X, gave "Xzelda"), so it's kept
    // here, and typing always starts at the end. A change from outside (Clear) puts the cursor at the end too.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val fieldFocus = remember { FocusRequester() }
    // The highlight-only stop comes back when typing stops; this puts focus on it as it arrives.
    val backToBox = remember { FocusLanding(armed = false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val (boxSource, boxFocused) = rememberFocusState()
    val (fieldSource, fieldFocused) = rememberFocusState()
    val lit = boxFocused || fieldFocused
    // Typing stopped and the field still has focus (it stays focusable until the box takes it, see its canFocus): the
    // box takes it, also when the landing's own request was refused (seen once on the Odin 2 Portal), so A types again.
    // The field's focus as it changes (the interaction source's flag can lag a frame, and the backstop must not pull
    // focus back from the result Down or Done moved it to). Refused (the box can't take focus in touch mode), the field
    // lets go of it, as before, instead of holding focus while not typing (audit 2026-12-06).
    val boxFocus = remember { FocusRequester() }
    var fieldHasFocus by remember { mutableStateOf(false) }
    var letGo by remember { mutableStateOf(false) }
    LaunchedEffect(typing, fieldHasFocus) {
        if (typing) letGo = false
        else if (fieldHasFocus) {
            androidx.compose.runtime.withFrameNanos { }
            if (!typing && fieldHasFocus && !runCatching { boxFocus.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) letGo = true
        }
    }
    // A B / Back press that stopped typing: its key-up is eaten as well.
    var eatBackUp by remember { mutableStateOf(false) }

    fun stopTyping(moveOn: Boolean) {
        val movedOn = moveOn && (if (onDone != null) onDone() else focusManager.moveFocus(FocusDirection.Down))
        if (!movedOn) backToBox.arm()
        keyboard?.hide()
        typing = false
    }

    val registry = LocalDialogBack.current
    val backHandler: () -> Boolean = remember { { if (typing) { stopTyping(moveOn = false); true } else false } }
    DisposableEffect(registry) {
        registry?.add(backHandler)
        onDispose { registry?.remove(backHandler) }
    }
    TypingBackHandler(typing = typing, inDialog = registry != null) { stopTyping(moveOn = false) }
    // The field is always composed (only its canFocus follows typing), so it is attached when this
    // runs, after the recomposition that turned typing on.
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    LaunchedEffect(typing) {
        if (typing) {
            field = field.copy(selection = TextRange(field.text.length))
            // A popup that opens typing (New collection): Android ignores the keyboard until the
            // popup's window has focus (found on the Thor: the field had the cursor, no keyboard).
            androidx.compose.runtime.snapshotFlow { windowInfo.isWindowFocused }.first { it }
            fieldFocus.requestFocus()
            keyboard?.show()
        }
    }

    val shape = RoundedCornerShape(JoeyTheme.spacing.rowCorner)
    val textColor = rowTextColor(c, lit, c.text)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.chip, shape)
            .border(1.dp, c.border, shape)
            .rowSelection(lit, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            BasicTextField(
                value = field,
                onValueChange = { field = it; if (it.text != value) onValueChange(it.text) },
                singleLine = !code,
                minLines = if (code) 2 else 1,
                interactionSource = fieldSource,
                visualTransformation = if (isPassword && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = if (code) KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Default,
                ) else KeyboardOptions(
                    keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (onSubmit != null) onSubmit() else stopTyping(moveOn = true) }),
                textStyle = (if (code) JoeyTheme.type.code else JoeyTheme.type.row).copy(color = textColor),
                cursorBrush = SolidColor(if (c.isDark) c.accent else c.navy),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(placeholder, style = JoeyTheme.type.row,
                        color = rowTextColor(c, lit, c.textDim))
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    // Back while the keyboard is up goes to the keyboard, which hides itself and doesn't tell us
                    // (Thor release pass 2026-11-10: typing stayed on, Down only brought the cursor back, so focus
                    // stayed here until Enter). A D-pad Up or Down while typing ends it: Down moves on as Enter
                    // does, Up stays on the box. Not in the code box, where they move between lines.
                    // B / Back while typing, taken before the keyboard sees it: typing stops and the keyboard goes in one
                    // press. Left to the keyboard it took three to close New collection (Thor 2026-11-12: the keyboard,
                    // then typing, then the popup) though its hint says B Close. Its key-up is eaten too, so the same
                    // press doesn't also close the popup or page.
                    .onInterceptKeyBeforeSoftKeyboard { e ->
                        val back = e.key == Key.Back || e.key == Key.ButtonB
                        when {
                            !back -> false
                            e.type == KeyEventType.KeyDown && typing -> { eatBackUp = true; stopTyping(moveOn = false); true }
                            e.type == KeyEventType.KeyUp && eatBackUp -> { eatBackUp = false; true }
                            else -> false
                        }
                    }
                    .onPreviewKeyEvent { e ->
                        if (!typing || code || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { stopTyping(moveOn = true); true }
                            Key.DirectionUp -> { stopTyping(moveOn = false); true }
                            else -> false
                        }
                    }
                    .focusRequester(fieldFocus)
                    // Still focusable while it has focus after typing stops, until the box below takes it: dropped at
                    // once, Android moved focus to the next item first (Search settings: B lit the first result, then
                    // the box; Joey 2026-12-06, Thor).
                    .onFocusChanged { fieldHasFocus = it.hasFocus }
                    .focusProperties { canFocus = typing || (fieldHasFocus && !letGo) },
            )
            if (!typing) {
                // The focus stop while not typing. Pressing it (A or a tap) starts typing.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .focusRequester(boxFocus)
                        .landFocus(backToBox)
                        .clickable(interactionSource = boxSource, indication = null) { typing = true },
                )
            }
        }
        if (isPassword && onToggleShow != null) {
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(if (showPassword) com.joeysretro.joey64.R.drawable.ic_eye_off else com.joeysretro.joey64.R.drawable.ic_eye),
                contentDescription = androidx.compose.ui.res.stringResource(if (showPassword) com.joeysretro.joey64.R.string.field_hide_password else com.joeysretro.joey64.R.string.field_show_password),
                tint = if (lit) c.accent else c.textDim,
                modifier = Modifier.padding(start = 8.dp).size(18.dp)
                    .clickable(interactionSource = null, indication = null) { onToggleShow() },
            )
        }
        trailing?.invoke()
    }
}
