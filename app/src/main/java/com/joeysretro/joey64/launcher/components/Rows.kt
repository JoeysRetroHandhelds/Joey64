package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * The shared rows every list, page and popup is built from, so type, colour and spacing can't
 * drift a margin at a time (Chameleon's windows rewrite: one typography owned by the shell; no
 * screen sets its own font size). Add to these rather than styling a one-off on a screen.
 */

/** The small grey heading above a group of rows ("Account", "Pop-ups"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = JoeyTheme.type.label, color = JoeyTheme.colors.textDim,
        modifier = modifier.padding(start = JoeyTheme.spacing.rowPadH, top = 8.dp, bottom = 3.dp)
            // TalkBack moves by headings (code audit 3, M33); a blank one only makes room.
            .then(if (text.isNotBlank()) Modifier.semantics { heading() } else Modifier))
}

/**
 * A full-width row: label on the left, an optional value on the right. One focus target. A
 * full-width row has nothing beside it, so left and right are cancelled ([sideways] = false):
 * an unanswered sideways press jumped elsewhere in Chameleon.
 *
 * [enabled] = false is a locked row (Hardcore "Not approved yet"): still a focus stop so its
 * description can show, dimmed, and A does nothing.
 */
@Composable
fun JoeyRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    sideways: Boolean = false,
    /** A grey line under the label (a popup option's "This device's own buttons and sticks"). */
    detail: String? = null,
    /** The yellow dot after the label: a game's row that differs from All games (Controls). */
    dot: Boolean = false,
    /** A padlock after the label: locked until something else allows it (Hardcore "Not approved yet"). */
    lock: Boolean = false,
    /** A pin after the label (a pinned save state). */
    pin: Boolean = false,
    /** The gold Experimental tag after the label (2026-11-08): a setting or choice that may misbehave. */
    experimental: Boolean = false,
    /** The detail line in gold: a warning about the row ("Didn't load", RetroArch preset mockup screen 5). */
    detailWarn: Boolean = false,
    /** Gold words that start the detail line, after [detailLeadIcon] (Versions' "Has achievements", vertrophy
     *  mockup C, 2026-12-10); [detail] follows them after " · ". */
    detailLead: String? = null,
    detailLeadIcon: Int? = null,
    onLongClick: (() -> Unit)? = null,
    onFocused: ((Boolean) -> Unit)? = null,
    leading: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
    trailing: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
    /** The part of [label] / [detail] lit in the value's colour: the words a search matched (setsearch mockup). */
    labelMatch: IntRange? = null,
    detailMatch: IntRange? = null,
    detailMaxLines: Int = 2,
    /** The popup already shows this label as its title. Reserve both chips before measuring the value. */
    centeredStepper: Boolean = false,
    /** The gold New tag after the label (triggers mockup 2026-12-22): a choice an update added. */
    isNew: Boolean = false,
    /** A bar between the label and [detail] (which it needs), 0 to 1: how far what the row runs is. */
    progress: Float? = null,
    onClick: () -> Unit = {},
) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    if (onFocused != null) androidx.compose.runtime.LaunchedEffect(focused) { onFocused(focused) }
    val shape = RoundedCornerShape(JoeyTheme.spacing.rowCorner)
    // The row's own requester: a tap on its ◀ ▶ or a long press focuses it first, so the key goes to this row.
    val self = androidx.compose.runtime.remember { FocusRequester() }
    // A long press: the caller's own, else the row's key-only actions (review sheet M30), else a tap as before.
    val panel = LocalListPanel.current
    val pageLanding = LocalFocusLanding.current
    val press = androidx.compose.runtime.remember { RowPress() }
    val run = { if (enabled) onClick() }
    val tap = { press.press(panel, focused, self, onFocused, pageLanding, run) }
    if (press.waiting) androidx.compose.runtime.LaunchedEffect(press) { press.redrawn(run) }
    val actions = rememberRowLongPress(label, self, tap)
    ReportFocusedRow(focused, label, self, tap)
    // In a ListPanel's list: ◀ / B from the panel come back to this row.
    if (panel != null && focused) androidx.compose.runtime.SideEffect { panel.lastRow = self }
    // Settings search (setsearch mockup screen 5): the row it went to takes focus after the tab's own landing
    // (two frames), then is lit for a second.
    val seek = LocalRowSeek.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    if (panel != null && seek != null && seek.wants(label)) androidx.compose.runtime.LaunchedEffect(seek, label) {
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        // A result picked with a tap leaves the window in touch mode, where the row couldn't take focus (RG477M
        // 2026-12-06: the tab opened with nothing focused); leave touch mode first, as a key press would.
        if (hostView.isInTouchMode) hostView.requestFocusFromTouch()
        // Bound retries to the opening transition so later controller movement wins.
        repeat(4) { attempt ->
            if (!seek.wants(label)) return@LaunchedEffect
            if (seek.tryFocus(label) { self.requestFocus() }) { pageLanding?.settle(); return@LaunchedEffect }
            if (attempt < 3) androidx.compose.runtime.withFrameNanos { }
        }
    }
    val ownSetting = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_game_own_setting)
    val lit = panel != null && seek != null && seek.lit == label
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (sideways) Modifier else Modifier.focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel })
            .focusRequester(self)
            .then(if (panel != null && panel.tappedRow === self) Modifier.landFocus(panel.rowLanding) else Modifier)
            .then(if (lit) Modifier.background(c.accent.copy(alpha = 0.22f), shape) else Modifier)
            .rowSelection(focused, shape)
            // Locked rows stay a focus stop (enabled = true) but ignore the press.
            .pressable(source, onLongClick = if (onLongClick != null) { if (enabled) onLongClick else null } else actions, onClick = tap)
            // TalkBack (code audit 3, M33): a locked row is read as disabled, the yellow dot as the row's state.
            .semantics { if (!enabled) disabled(); if (dot) stateDescription = ownSetting }
            .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = JoeyTheme.spacing.rowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val labelColor = when {
            !enabled -> if (!focused) c.textFaint else if (c.isDark) c.textDim else c.greyedFocused
            else -> rowTextColor(c, focused, c.text)
        }
        leading?.invoke(this, focused)
        val lit = rowValueColor(c, focused)
        fun marked(text: String, at: IntRange?) = androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            if (at != null && at.first >= 0 && at.last < text.length)
                addStyle(androidx.compose.ui.text.SpanStyle(color = lit, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), at.first, at.last + 1)
        }
        val centered = if (centeredStepper && enabled && value != null) SteppedValue.parse(value) else null
        if (centered != null) {
            StepButton(-1, focused, self, fixedGlyph = true)
            Text(centered, style = JoeyTheme.type.rowValue, color = lit,
                modifier = Modifier.weight(1f).semantics { contentDescription = label; stateDescription = centered },
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepButton(1, focused, self, fixedGlyph = true)
        } else if (!lock && !pin && !dot && !experimental && !isNew && detail == null && detailLead == null) Text(marked(label, labelMatch), style = JoeyTheme.type.row, color = labelColor, modifier = Modifier.weight(1f),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        else androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            // The label, then its marks: padlock, Experimental, the yellow dot.
            // Experimental goes under a name it doesn't fit beside (a long value at a large text size): the badge is
            // measured before a weighted name, which left the name no room at all.
            if (experimental) androidx.compose.foundation.layout.FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                Text(marked(label, labelMatch), style = JoeyTheme.type.row, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (lock) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.joeysretro.joey64.R.drawable.ic_lock), contentDescription = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_locked),
                    tint = labelColor, modifier = Modifier.padding(start = 8.dp).size(14.dp))
                ExperimentalTag()
                if (isNew) NewTag(enabled)
                if (dot) Box(Modifier.padding(start = 8.dp).size(6.dp).background(c.gold, androidx.compose.foundation.shape.CircleShape))
            }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(marked(label, labelMatch), style = JoeyTheme.type.row, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (lock) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.joeysretro.joey64.R.drawable.ic_lock), contentDescription = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_locked),
                    tint = labelColor, modifier = Modifier.padding(start = 8.dp).size(14.dp))
                if (pin) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.joeysretro.joey64.R.drawable.ic_pin), contentDescription = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.state_pinned),
                    tint = labelColor, modifier = Modifier.padding(start = 8.dp).size(14.dp))
                if (isNew) NewTag(enabled)
                if (dot) Box(Modifier.padding(start = 8.dp).size(6.dp).background(c.gold, androidx.compose.foundation.shape.CircleShape))
            }
            if (progress != null) Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(4.dp).background(c.track, RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(c.value, RoundedCornerShape(2.dp)))
            }
            if (detailLead != null) Row(verticalAlignment = Alignment.CenterVertically) {
                val gold = if (!enabled) rowTextColor(c, focused, c.textDim) else rowValueColor(c, focused)
                if (detailLeadIcon != null) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(detailLeadIcon), contentDescription = null,
                    tint = gold, modifier = Modifier.padding(end = 4.dp).size(12.dp))
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = gold)) { append(detailLead) }
                    if (detail != null) append(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.common_separator) + detail)
                }, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            else if (detail != null) Text(marked(detail, detailMatch), style = JoeyTheme.type.small,
                // A greyed row's reason reads in textDim (review sheet M34); only its label is faint.
                color = if (!enabled) rowTextColor(c, focused, c.textDim) else if (detailWarn) rowValueColor(c, focused) else rowTextColor(c, focused, c.textDim),
                maxLines = detailMaxLines, overflow = TextOverflow.Ellipsis)
        }
        if (centered == null && value != null) {
            val valueColor = if (!enabled) rowTextColor(c, focused, c.textDim) else rowValueColor(c, focused)
            val stepped = SteppedValue.parse(value)
            if (stepped == null) Text(value, style = JoeyTheme.type.rowValue, color = valueColor,
                modifier = (if (experimental) Modifier.leaveRoomFor(label) else Modifier).widthIn(max = 220.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // A value that steps with Left / Right: ◀ and ▶ are buttons of their own (review sheet M29); a greyed row
            // can't step, so it shows the value alone.
            else if (!enabled) Text(stepped, style = JoeyTheme.type.rowValue, color = valueColor,
                modifier = Modifier.widthIn(max = 220.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StepButton(-1, focused, self)
                Text(stepped, style = JoeyTheme.type.rowValue, color = valueColor,
                    modifier = Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                StepButton(1, focused, self)
            }
        }
        trailing?.invoke(this, focused)
    }
}

/**
 * A row measures its value before its weighted name, so a long value at a large text size cut the name. The value gives
 * up that room instead, down to [MIN_VALUE]: a greyed row's reason is in the panel or its help too, the name isn't.
 */
@Composable
private fun Modifier.leaveRoomFor(name: String): Modifier {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = JoeyTheme.type.row
    return layout { value, limits ->
        val wanted = measurer.measure(name, style, maxLines = 1, softWrap = false).size.width + 12.dp.roundToPx()
        val room = if (limits.hasBoundedWidth) RowRoom.value(limits.maxWidth, wanted, MIN_VALUE.roundToPx()) else limits.maxWidth
        val placed = value.measure(limits.copy(minWidth = 0, maxWidth = room))
        layout(placed.width, placed.height) { placed.placeRelative(0, 0) }
    }
}

private val MIN_VALUE = 48.dp

internal object RowRoom {
    /** The widest a value may be in [row] once the name and its gap ([name]) are in, never under [least] (or the row). */
    fun value(row: Int, name: Int, least: Int): Int = (row - name).coerceAtLeast(least).coerceAtMost(row)
}

/** A value written "◀ x ▶" (the rows Left / Right change): x, or null for any other value. */
internal object SteppedValue {
    fun parse(value: String): String? {
        val t = value.trim()
        if (t.length < 3 || !t.startsWith("◀") || !t.endsWith("▶")) return null
        return t.substring(1, t.length - 1).trim().takeIf { it.isNotEmpty() }
    }
}

/**
 * A ◀ or ▶ in a value (review sheet M29, 2026-11-11): a small chip that steps the row as Left / Right would.
 * A tap is one step; held, it repeats (after 400 ms, then every 90 ms). It focuses its row first, then sends the row
 * the key, so every row keeps its one Left / Right handler. Touch only: the D-pad changes the value as before.
 */
@Composable
private fun StepButton(step: Int, rowFocused: Boolean, row: FocusRequester, fixedGlyph: Boolean = false) {
    val c = JoeyTheme.colors
    val view = androidx.compose.ui.platform.LocalView.current
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val code = if (step < 0) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT
    fun send() {
        val now = android.os.SystemClock.uptimeMillis()
        view.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, code, 0))
        view.dispatchKeyEvent(android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, code, 0))
    }
    suspend fun focusRow() {
        inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
        // Focus moves at once, and the row's Left / Right handler is on the row itself: the key can follow
        // straight away (TV audit 4: it waited a frame).
        row.requestFocus()
    }
    val glyph = if (step < 0) "◀" else "▶"
    val stepWord = androidx.compose.ui.res.stringResource(if (step < 0) com.joeysretro.joey64.R.string.row_less else com.joeysretro.joey64.R.string.row_more)
    Box(
        Modifier
            // The touch area is a little wider than the chip.
            .padding(horizontal = 2.dp)
            .semantics {
                contentDescription = stepWord
                role = androidx.compose.ui.semantics.Role.Button
                onClick { scope.launch { focusRow(); send() }; true }
            }
            .pointerInput(code) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // The first step always goes (a quick tap lifts before the row has focus); the lift stops the repeat only.
                    val first = scope.launch { focusRow(); send() }
                    val repeat = scope.launch {
                        first.join()
                        kotlinx.coroutines.delay(400)
                        while (true) { send(); kotlinx.coroutines.delay(90) }
                    }
                    // Held until it lifts (or leaves); the row's own press never sees it.
                    while (true) {
                        val ev = awaitPointerEvent()
                        ev.changes.forEach { it.consume() }
                        if (ev.changes.none { it.pressed }) break
                    }
                    repeat.cancel()
                }
            }
            .size(width = 24.dp, height = 18.dp) // no taller than the value, so a stepped row is as tall as the rest
            .joeyFill(if (rowFocused && !c.isDark) c.navy.copy(alpha = 0.12f) else if (c.isDark && !c.oled) c.border else c.chip,
                RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val tint = rowValueColor(c, rowFocused)
        if (fixedGlyph) {
            // The chip is fixed in dp. Draw the direction as an icon so enlarged text cannot crop it.
            androidx.compose.foundation.Canvas(Modifier.size(10.dp)) {
                val tip = if (step < 0) 0f else size.width
                val base = size.width - tip
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(tip, size.height / 2)
                    lineTo(base, 0f)
                    lineTo(base, size.height)
                    close()
                }, tint)
            }
        } else Text(glyph, style = JoeyTheme.type.small, color = tint, maxLines = 1)
    }
}

/** A popup option (popups use slightly tighter rows than pages). */
@Composable
fun JoeyOption(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = JoeyRow(label = label, modifier = modifier, value = value, enabled = enabled, onClick = onClick)

/** The letter badge used in the hint row ("A", "B", "L/R"). */
@Composable
fun KeyBadge(key: String) {
    val c = JoeyTheme.colors
    val arrows = badgeArrows(key)
    Box(
        modifier = Modifier
            .joeyFill(c.bars.key, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (arrows == null) Text(key, style = JoeyTheme.type.hintKey, color = c.bars.keyText)
        else {
            // ◀ ▶ ▲ ▼ drawn as triangles: Rubik has no such glyphs, so the fallback font's sat off centre in the badge.
            // An invisible letter keeps a letter badge's height; the triangles are centred on the line's middle.
            val arrowSize = 7.dp
            val gap = 3.dp
            Text("A", style = JoeyTheme.type.hintKey, color = androidx.compose.ui.graphics.Color.Transparent,
                modifier = Modifier.widthIn(min = arrowSize * arrows.size + gap * (arrows.size - 1)))
            val ink = c.bars.keyText
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val s = arrowSize.toPx()
                val g = gap.toPx()
                var x = (this.size.width - (s * arrows.size + g * (arrows.size - 1))) / 2f
                val cy = this.size.height / 2f
                for (a in arrows) {
                    drawPath(arrowPath(a, x, cy, s), ink)
                    x += s + g
                }
            }
        }
    }
}

/** The arrows a badge key is made of ("▶", "◀ ▶", "▲▼"), or null when it has anything else in it. */
internal fun badgeArrows(key: String): List<Char>? {
    val keys = key.filter { it != ' ' }
    return if (keys.isNotEmpty() && keys.all { it in "◀▶▲▼" }) keys.toList() else null
}

/** One arrow in an [s] square from [x], centred on [cy]: a sideways one is [s] tall and 0.87 [s] wide, nudged towards
 *  its point by a tenth so it looks centred (its weight is at the flat side). */
private fun arrowPath(a: Char, x: Float, cy: Float, s: Float) = androidx.compose.ui.graphics.Path().apply {
    val h = s / 2f
    val w = s * 0.87f
    val cx = x + h
    when (a) {
        '▶' -> { val l = cx - w / 2f + w * 0.1f; moveTo(l, cy - h); lineTo(l + w, cy); lineTo(l, cy + h) }
        '◀' -> { val r = cx + w / 2f - w * 0.1f; moveTo(r, cy - h); lineTo(r - w, cy); lineTo(r, cy + h) }
        '▲' -> { val b = cy + w / 2f - w * 0.1f; moveTo(cx - h, b); lineTo(cx, b - w); lineTo(cx + h, b) }
        else -> { val t = cy - w / 2f + w * 0.1f; moveTo(cx - h, t); lineTo(cx, t + w); lineTo(cx + h, t) }
    }
    close()
}

/**
 * A row that's read, not chosen: never a controller stop, laid out like [JoeyRow]. Settings ›
 * About's Version is one (seven taps on it switch testing builds, touch only, so nobody finds it
 * by accident). [valueColor] overrides the value's colour (the tap count in gold).
 */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color? = null,
    /** Details: grey labels with plain values, as the Details popup draws them. */
    labelColor: androidx.compose.ui.graphics.Color? = null,
    valueStyle: androidx.compose.ui.text.TextStyle? = null,
    /** More than 1: a long value wraps onto up to that many lines, the label at the top (code audit 4, E1-M4). */
    valueLines: Int = 1,
    onTap: (() -> Unit)? = null,
) {
    val c = JoeyTheme.colors
    // Label and value side by side (code audit 3, p8 L7): when both fit, the value takes the rest of the row, end aligned,
    // as before; when not, the label keeps what it needs up to 60% of the row (more when the value is short) and the one
    // cut ends in "…". A long label at a large font squeezed the value to nothing.
    Layout(
        content = {
            Text(label, style = JoeyTheme.type.row, color = labelColor ?: c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = valueStyle ?: JoeyTheme.type.rowValue, color = valueColor ?: c.value, maxLines = valueLines, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        },
        modifier = modifier
            .fillMaxWidth()
            .then(if (onTap == null) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { onTap() } })
            .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = JoeyTheme.spacing.rowPadV),
    ) { measurables, constraints ->
        val (l, v) = measurables
        val gap = 12.dp.roundToPx()
        val lw = l.maxIntrinsicWidth(Constraints.Infinity)
        val vw = v.maxIntrinsicWidth(Constraints.Infinity)
        val w = (if (constraints.hasBoundedWidth) constraints.maxWidth else lw + gap + vw).coerceAtLeast(constraints.minWidth)
        val avail = (w - gap).coerceAtLeast(0)
        val labelW = if (lw + vw <= avail) lw else minOf(lw, maxOf(avail * 3 / 5, avail - vw))
        val lp = l.measure(Constraints.fixedWidth(labelW))
        val vp = v.measure(Constraints.fixedWidth(avail - labelW))
        val h = maxOf(lp.height, vp.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(w, h) {
            lp.placeRelative(0, if (valueLines > 1 && vp.height > lp.height) 0 else (h - lp.height) / 2)
            vp.placeRelative(labelW + gap, (h - vp.height) / 2)
        }
    }
}

/** The line under a page's rows that says what the focused one does: "**Check for updates** · Also checked when ...". */
@Composable
fun DescriptionLine(title: String, text: String, modifier: Modifier = Modifier, /** More lines than the layout's, for a long help text. */ lines: Int? = null,
                    /** Said before [text], in the value colour (a game with its own setting). */ lead: String? = null) {
    val c = JoeyTheme.colors
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(title) }
            if (lead != null) { append(" · "); withStyle(androidx.compose.ui.text.SpanStyle(color = c.value)) { append(lead) } }
            if (text.isNotEmpty()) append(" · $text")
        },
        style = JoeyTheme.type.small, color = c.textDim, overflow = TextOverflow.Ellipsis,
        maxLines = lines ?: com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.descriptionLines,
        modifier = modifier.padding(horizontal = JoeyTheme.spacing.rowPadH),
    )
}

/**
 * A page's two columns (the Settings layout), or one when the screen is narrow
 * ([com.joeysretro.joey64.launcher.layout.ScreenLayout.singleColumnSettings]): [left]'s rows,
 * then [right]'s. Each column scrolls (one column scrolls as a whole) and follows the focus.
 * Popups with two columns pass [gap] 18 and [scroll] false.
 */
@Composable
fun TwoColumns(
    modifier: Modifier = Modifier,
    gap: androidx.compose.ui.unit.Dp = 28.dp,
    scroll: Boolean = true,
    left: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    right: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    @Composable
    fun scrolls(): Modifier = if (scroll) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier
    if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings) {
        androidx.compose.foundation.layout.Column(modifier.fillMaxWidth().focusRestorer().focusGroup().then(scrolls())) {
            left()
            right()
        }
    } else Row(modifier.fillMaxWidth().focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).then(scrolls())) { left() }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).then(scrolls())) { right() }
    }
}

/**
 * The achievements row (template, 2026-11-04; ach3.html):
 * a 40 dp picture | bold title (a tag after it), a grey line, an optional thin bar | one or two
 * lines on the right. One focus target. Game rows and achievement rows are both this.
 */
@Composable
fun IconRow(
    title: String,
    line: String,
    modifier: Modifier = Modifier,
    /** 0..1 for the thin bar under the line; null for none. */
    bar: Float? = null,
    /** The right side's first line, and the grey one under it ("8.4% of players"). */
    rightText: androidx.compose.ui.text.AnnotatedString? = null,
    rightNote: String? = null,
    /** Lighter title (a locked achievement). */
    dim: Boolean = false,
    /** Left / Right leave the row for the next column, as [JoeyRow]'s (the Netplay page's two lists). */
    sideways: Boolean = false,
    onFocused: ((Boolean) -> Unit)? = null,
    picture: @Composable (focused: Boolean) -> Unit,
    tag: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    if (onFocused != null) androidx.compose.runtime.LaunchedEffect(focused) { onFocused(focused) }
    // A long press: the row's key-only actions, as on [JoeyRow] (review sheet M30).
    val self = androidx.compose.runtime.remember { FocusRequester() }
    val actions = rememberRowLongPress(title, self, onClick)
    ReportFocusedRow(focused, title, self, onClick)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (sideways) Modifier else Modifier.focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel })
            .focusRequester(self)
            .rowSelection(focused, RoundedCornerShape(JoeyTheme.spacing.rowCorner))
            .pressable(source, onLongClick = actions, onClick = onClick)
            .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = JoeyTheme.spacing.rowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        picture(focused)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = JoeyTheme.type.rowBold,
                    color = rowTextColor(c, focused, if (dim) c.textSecondary else c.text), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                tag?.invoke()
            }
            Text(line, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (bar != null) ThinBar(bar, Modifier.padding(top = 5.dp).widthIn(max = 320.dp).fillMaxWidth())
        }
        if (rightText != null || rightNote != null) androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.End) {
            if (rightText != null) Text(rightText, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textSecondary), maxLines = 1)
            if (rightNote != null) Text(rightNote, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), maxLines = 1)
        }
    }
}

/** The thin yellow progress bar (blue in light mode) of the achievement pages. */
@Composable
fun ThinBar(fraction: Float, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 4.dp) {
    val c = JoeyTheme.colors
    Box(modifier.height(height).background(c.separator, RoundedCornerShape(2.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).background(c.value, RoundedCornerShape(2.dp)))
    }
}



/** The Experimental tag (2026-11-08, the WIP tag's look): [JoeyRow]'s `experimental`. */
@Composable
fun ExperimentalTag() = RowTag(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_experimental), JoeyTheme.colors.gold, JoeyTheme.colors.chip)

/** The New tag: dark on gold, faded with a greyed row. */
@Composable
fun NewTag(enabled: Boolean = true) = Box(Modifier.graphicsLayer(alpha = if (enabled) 1f else 0.45f)) {
    RowTag(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_new), JoeyTheme.colors.page, JoeyTheme.colors.gold)
}

/** A small tag after an achievement's name (ach3.html): "Missable" orange with a warning sign. */
@Composable
fun RowTag(text: String, color: androidx.compose.ui.graphics.Color, background: androidx.compose.ui.graphics.Color, @androidx.annotation.DrawableRes icon: Int? = null) {
    Row(
        Modifier.padding(start = 8.dp).joeyFill(background, RoundedCornerShape(4.dp)).padding(start = 4.dp, end = 6.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(11.dp))
        Text(text, style = JoeyTheme.type.tag, color = color)
    }
}
