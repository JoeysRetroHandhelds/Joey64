package com.joeysretro.joey64.launcher.components

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.focus.focusRequester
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
    /** Locked until something else allows it (Hardcore "Not approved yet"): greyed by [enabled], and read out as locked. */
    lock: Boolean = false,
    /** A pin after the label (a pinned save state). */
    pin: Boolean = false,
    /** The gold Experimental tag after the label (2026-11-08): a setting or choice that may misbehave. */
    experimental: Boolean = false,
    /** The detail line in gold: a warning about the row ("Didn't load", RetroArch preset mockup screen 5). */
    detailWarn: Boolean = false,
    /** Gold words that start the detail line (Versions' "Has achievements", vertrophy
     *  mockup C, 2026-12-10); [detail] follows them after " · ". */
    detailLead: String? = null,
    onLongClick: (() -> Unit)? = null,
    onFocused: ((Boolean) -> Unit)? = null,
    leading: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
    trailing: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
    /** The part of [label] / [detail] lit in the value's colour: the words a search matched (setsearch mockup). */
    labelMatch: IntRange? = null,
    detailMatch: IntRange? = null,
    detailMaxLines: Int = 2,
    wrapLabel: Boolean = false,
    /** One choice of several, and whether it's the one that is set: that row filled, its name bold in the value's colour. Null: not a choice. */
    set: Boolean? = null,
    /** The gold New tag after the label (triggers mockup 2026-12-22): a choice an update added. */
    isNew: Boolean = false,
    /** A bar between the label and [detail] (which it needs), 0 to 1: how far what the row runs is. */
    progress: Float? = null,
    /**
     * A goes into the panel's choices beside the list, or opens them as a pop-up where there's no panel. [value] has its ▾
     * only there: the arrow says that something opens over the page or in its place.
     */
    choices: Boolean = false,
    /** Under the whole row (a number's bar); touched: a finger works it, so the page is on this row. */
    below: (@Composable (focused: Boolean, touched: () -> Unit) -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    if (onFocused != null) androidx.compose.runtime.LaunchedEffect(focused) { onFocused(focused) }
    val shape = RoundedCornerShape(JoeyTheme.spacing.rowCorner)
    // The row's own requester: a finger on its bar or a long press focuses it first, so the key goes to this row.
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
    if (panel != null && focused) androidx.compose.runtime.SideEffect { panel.lastRow = self; panel.lastLabel = label }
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
    if (panel != null && panel.returnTo == label) androidx.compose.runtime.LaunchedEffect(panel, label) {
        if (hostView.isInTouchMode) { panel.lastRow = self; panel.tappedRow = self; panel.rowLanding.arm() }
        else for (attempt in 0 until 4) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { self.requestFocus() }.getOrDefault(false)) { pageLanding?.settle(); break }
        }
        panel.returnTo = null
    }
    val lockedWord = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_locked)
    val ownSetting = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_game_own_setting)
    val lit = panel != null && seek != null && seek.lit == label
    val frame = modifier
            .fillMaxWidth()
            .then(if (sideways) Modifier else Modifier.focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel })
            .focusRequester(self)
            // Always in the chain: added at the first tap, it made [pressable] anew, and the element just noted was gone.
            .landFocus(panel?.rowLanding, panel != null && panel.tappedRow === self)
            .then(if (lit) Modifier.background(c.accent.copy(alpha = 0.22f), shape) else Modifier)
            .rowSet(set == true, focused, shape)
            .rowSelection(focused, shape, set == true)
            // Locked rows stay a focus stop (enabled = true) but ignore the press.
            .pressable(source, onLongClick = if (onLongClick != null) { if (enabled) onLongClick else null } else actions, onClick = tap)
            // TalkBack (code audit 3, M33): a locked row is read as disabled, the yellow dot as the row's state.
            .semantics { if (!enabled) disabled(); if (set != null) { role = Role.RadioButton; selected = set }
                if (progress != null) progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                if (lock) stateDescription = lockedWord else if (dot) stateDescription = ownSetting }
            .then(if (androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Touch)
                Modifier.heightIn(min = 48.dp) else Modifier)
            .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = JoeyTheme.spacing.rowPadV)
    val line: @Composable RowScope.() -> Unit = {
        val labelColor = when {
            !enabled -> if (!focused) c.textFaint else if (c.isDark) c.textDim else c.greyedFocused
            set == true -> rowSetColor(c, focused)
            else -> rowTextColor(c, focused, c.text)
        }
        val labelType = if (set == true) JoeyTheme.type.row.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else JoeyTheme.type.row
        leading?.invoke(this, focused)
        val lit = rowValueColor(c, focused)
        fun marked(text: String, at: IntRange?) = androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            if (at != null && at.first >= 0 && at.last < text.length)
                addStyle(androidx.compose.ui.text.SpanStyle(color = lit, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), at.first, at.last + 1)
        }
        if (!pin && !dot && !experimental && !isNew && detail == null && detailLead == null) Text(marked(label, labelMatch), style = labelType, color = labelColor, modifier = Modifier.weight(1f),
            maxLines = if (wrapLabel) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        else androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            // The label, then its marks: Experimental, the yellow dot.
            // Experimental goes under a name it doesn't fit beside (a long value at a large text size): the badge is
            // measured before a weighted name, which left the name no room at all.
            // The gap is the row's, not the badge's: under the name, the badge starts where the name does.
            // So does NEW, under a name that isn't cut.
            if (experimental || isNew && !pin) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(marked(label, labelMatch), style = labelType, color = labelColor, maxLines = if (wrapLabel) Int.MAX_VALUE else if (isNew) 2 else 1, overflow = TextOverflow.Ellipsis)
                if (experimental) ExperimentalTag(gap = 0.dp)
                if (isNew) NewTag(enabled, gap = 0.dp)
                if (dot) Box(Modifier.size(6.dp).background(c.gold, androidx.compose.foundation.shape.CircleShape))
            }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(marked(label, labelMatch), style = labelType, color = labelColor,
                    maxLines = if (wrapLabel) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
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
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = gold)) { append(detailLead) }
                    if (detail != null) append(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.common_separator) + detail)
                }, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            else if (detail != null) Text(marked(detail, detailMatch), style = JoeyTheme.type.small,
                // A greyed row's reason reads in textDim (review sheet M34); only its label is faint.
                color = if (set == true) (if (enabled && detailWarn) rowSetColor(c, focused) else rowTextColor(c, focused, c.setDetail)) else if (!enabled) rowTextColor(c, focused, c.textDim) else if (detailWarn) rowValueColor(c, focused) else rowTextColor(c, focused, c.textDim),
                maxLines = detailMaxLines, overflow = TextOverflow.Ellipsis)
        }
        val shown = if (choices && panel != null) RowArrow.of(value.orEmpty(), !panel.isWide && enabled) else value
        val larger = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1f
        // The arrow stays with the value's last word on a second line.
        if (shown != null) Text(if (larger) shown.replace("  ▾", "\u00A0\u00A0▾").replace("  ›", "\u00A0\u00A0›") else shown, style = JoeyTheme.type.rowValue, color = if (!enabled) rowTextColor(c, focused, c.textDim) else if (set == true) rowSetColor(c, focused) else rowValueColor(c, focused),
            modifier = (if (experimental) Modifier.leaveRoomFor(label) else Modifier).widthIn(max = 220.dp),
            // At a larger text size a value that no longer fits goes on a second line.
            maxLines = if (larger) 2 else 1, textAlign = androidx.compose.ui.text.style.TextAlign.End, overflow = TextOverflow.Ellipsis)
        trailing?.invoke(this, focused)
    }
    if (below == null) Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = line)
    else androidx.compose.foundation.layout.Column(frame) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = line)
        val keys = androidx.compose.ui.platform.LocalInputModeManager.current
        // A finger on it leaves the row without focus (touch mode): it takes it as a press on the row would.
        below(focused) { if (!focused) { keys.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard); runCatching { self.requestFocus() } } }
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

internal object RowArrow {
    /** [value] with the ▾ of a row that [opens] a popup, or without it. */
    fun of(value: String, opens: Boolean): String = value.removeSuffix("›").removeSuffix("▾").trimEnd().let { if (opens) "$it  ▾" else it }
}

internal object RowRoom {
    /** The widest a value may be in [row] once the name and its gap ([name]) are in, never under [least] (or the row). */
    fun value(row: Int, name: Int, least: Int): Int = (row - name).coerceAtLeast(least).coerceAtMost(row)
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

/** [one] when it fits the width without being cut, else [two]; as tall as [two] either way, so nothing moves as it changes. */
@Composable
fun FirstThatFits(one: @Composable () -> Unit, two: @Composable () -> Unit) =
    androidx.compose.ui.layout.Layout(contents = listOf(one, two)) { (a, b), c ->
        val free = androidx.compose.ui.unit.Constraints.Infinity
        val fits = !c.hasBoundedWidth || a.all { it.maxIntrinsicWidth(free) <= c.maxWidth }
        val p = (if (fits) a else b).map { it.measure(c.copy(minWidth = 0, minHeight = 0)) }
        val w = p.maxOfOrNull { it.width } ?: 0
        val h = maxOf(p.maxOfOrNull { it.height } ?: 0, if (fits) b.maxOfOrNull { it.maxIntrinsicHeight(c.maxWidth) } ?: 0 else 0)
        layout(w, h) { p.forEach { it.placeRelative(0, h - it.height) } }
    }

/** The line under a page's rows that says what the focused one does: "**Check for updates** · Also checked when ...". */
@Composable
fun DescriptionLine(title: String, text: String, modifier: Modifier = Modifier, /** More lines than the layout's, for a long help text. */ lines: Int? = null,
                    /** Said before [text], in the value colour (a game with its own setting). */ lead: String? = null) {
    val c = JoeyTheme.colors
    val most = lines ?: com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current
        .helpLines(androidx.compose.ui.platform.LocalDensity.current.fontScale)
    // More than fits (a long help, a large text size, Chinese): it moves up a line at a time once there was time to read it.
    val scroll = androidx.compose.foundation.rememberScrollState()
    var step by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var tall by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(title, text, lead, scroll.maxValue) {
        scroll.scrollTo(0)
        // Once through, then its start again: nothing goes on moving.
        if (scroll.maxValue > 0 && step > 0) {
            kotlinx.coroutines.delay(HELP_READ)
            while (scroll.canScrollForward) { scroll.animateScrollTo((scroll.value + step).coerceAtMost(scroll.maxValue)); kotlinx.coroutines.delay(HELP_LINE) }
            kotlinx.coroutines.delay(HELP_LINE)
            scroll.animateScrollTo(0)
        }
    }
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(title) }
            if (lead != null) { append(" · "); withStyle(androidx.compose.ui.text.SpanStyle(color = c.value)) { append(lead) } }
            if (text.isNotEmpty()) append(if (title.isEmpty() && lead == null) text else " · $text")
        },
        style = JoeyTheme.type.small, color = c.textDim,
        onTextLayout = { t ->
            step = if (t.lineCount > 1) (t.getLineTop(1) - t.getLineTop(0)).toInt() else t.size.height
            tall = if (t.lineCount >= most) kotlin.math.ceil(t.getLineBottom(most - 1)).toInt() else 0
        },
        modifier = modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)
            // Bounded before the lines are counted too: the scroll needs it inside a page that scrolls.
            .heightIn(max = with(androidx.compose.ui.platform.LocalDensity.current) { if (tall > 0) tall.toDp() else HELP_LINE_HEIGHT.sp.toDp() * most })
            .clipToBounds().verticalScroll(scroll, enabled = false),
    )
}

/** A help line's height before it is measured. */
private const val HELP_LINE_HEIGHT = 18
private const val HELP_READ = 5000L
private const val HELP_LINE = 2500L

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
    picture: (@Composable (focused: Boolean) -> Unit)? = null,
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
        picture?.invoke(focused)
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
fun ExperimentalTag(gap: androidx.compose.ui.unit.Dp = 8.dp) = RowTag(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_experimental), JoeyTheme.colors.gold, JoeyTheme.colors.chip, gap)

/** The New tag: dark on gold, faded with a greyed row. */
@Composable
fun NewTag(enabled: Boolean = true, gap: androidx.compose.ui.unit.Dp = 8.dp) = Box(Modifier.graphicsLayer(alpha = if (enabled) 1f else 0.45f)) {
    RowTag(androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.row_new), JoeyTheme.colors.page, JoeyTheme.colors.gold, gap)
}

/** A small tag after an achievement's name (ach3.html): "Missable" in orange. */
@Composable
fun RowTag(text: String, color: androidx.compose.ui.graphics.Color, background: androidx.compose.ui.graphics.Color, gap: androidx.compose.ui.unit.Dp = 8.dp) {
    Row(
        Modifier.padding(start = gap).joeyFill(background, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = JoeyTheme.type.tag, color = color)
    }
}
