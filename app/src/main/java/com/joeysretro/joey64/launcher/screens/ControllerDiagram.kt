package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.TransformOrigin
import com.joeysretro.joey64.launcher.layout.LocalScreenLayout
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.AutoMap
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PadInput
import com.joeysretro.joey64.controls.PadTry
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.fullLabel
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.joeysretro.joey64.controls.StickSource
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * View controller (Controls mockup): an N64 controller drawn flat, each button with what
 * it's mapped to under it in yellow. L, Z (on the back, dashed) and R along the top; the D-pad on
 * the left, Start in the middle, the stick below it; B, A and the four C buttons on the right.
 *
 * Live (controller-test mockup 2026-12-26): with [state] what's held lights up, the stick follows, and the line under the
 * drawing says what was pressed and what the game gets ([com.joeysretro.joey64.controls.PadTry]).
 */
@Composable
fun ControllerDiagram(player: Int, name: String, setup: PlayerSetup, face: AutoMap.FaceCodes?,
                      cn: Map<PadInput, N64Button>? = null, xbox: Boolean = false,
                      state: PadTry.State = PadTry.State()) {
    val c = JoeyTheme.colors
    // Hold for C buttons (stickless pads, 2026-11-13): the C buttons read as the Controls rows do, "R2 + Y".
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val hold = setup.cHoldPlayed()?.let { InputNames.key(words, it.code, face, xbox) + " + " } ?: ""
    fun v(b: N64Button) = (if (b in N64Button.C && setup.buttons[b] != null) hold else "") + InputNames.list(words, setup.inputs(b), face, cn, xbox)
    val screen = LocalScreenLayout.current
    Column {
        PopupTitle(stringResource(R.string.diagram_title, player + 1, name), stringResource(R.string.diagram_subtitle))
        // Drawn at DRAW_W x DRAW_H and scaled down, whole, when the window is smaller (2026-11-13: the KONKR Pocket
        // Block's 548 x 411 dp cut off the C buttons and the bottom line). The height left for it: the window less the
        // card's margins, its title and the hint row.
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            // The line under it gets the height of two where its longest text doesn't fit in one (a narrow screen, large text).
            val longest = words.get(R.string.diagram_try_second, n64Wide(words), n64Wide(words))
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val style = JoeyTheme.type.row
            val density = androidx.compose.ui.platform.LocalDensity.current
            val one = remember(longest, style, density) {
                measurer.measure(com.joeysretro.joey64.launcher.ingame.boldParts(longest, SpanStyle(fontWeight = FontWeight.Bold)), style, maxLines = 1, softWrap = false).size
            }
            val two = with(density) { one.width > (maxWidth - 24.dp).toPx() }
            val lineH = if (two) with(density) { maxOf(LINE_H, (one.height * 2 + 2).toDp()) } else LINE_H
            // A title of more lines (large text) leaves less than that.
            val room = minOf(screen.heightDp.dp - 120.dp, maxHeight) - lineH
            val k = minOf(1f, maxWidth / DRAW_W, room / DRAW_H).coerceAtLeast(0.4f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.scaledTo(k)) { Drawing(setup, ::v, state) }
                TryLine(state.line, cn, xbox, lineH, if (two) 2 else 1)
            }
        }
    }
}

private val LINE_H = 30.dp

/** Two C buttons, the longest names a line has: "C-down + C-right". */
private fun n64Wide(words: com.joeysretro.joey64.launcher.text.Words) = N64Button.CDown.fullLabel(words) + " + " + N64Button.CRight.fullLabel(words)

/** What was pressed last. Its height stays the same, so nothing moves as it changes. */
@Composable
private fun TryLine(line: PadTry.Line, cn: Map<PadInput, N64Button>?, xbox: Boolean, height: Dp, lines: Int) {
    val c = JoeyTheme.colors
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun n(i: PadInput) = InputNames.of(words, i, null, cn, xbox)
    fun b(l: List<N64Button>) = l.joinToString(" + ") { it.fullLabel(words) }
    /** With the hotkey button held: "Select + R1". */
    fun with(i: PadInput, button: Int?) = (button?.let { InputNames.key(words, it, null, xbox) + " + " } ?: "") + n(i)
    var orange = false
    val text = when (line) {
        PadTry.Line.Idle -> words.get(R.string.diagram_try_idle)
        is PadTry.Line.Gets -> if (line.stick) words.get(R.string.diagram_try_does, n(line.input), words.get(R.string.diagram_moves_stick))
            else words.get(R.string.diagram_try_gets, n(line.input), b(line.buttons))
        is PadTry.Line.SecondGets -> words.get(R.string.diagram_try_second, n(line.input), b(line.buttons))
        is PadTry.Line.Nothing -> { orange = true; words.get(R.string.diagram_try_nothing, n(line.input)) }
        is PadTry.Line.HotkeyButton -> words.get(R.string.diagram_try_hotkey, n(line.input))
        is PadTry.Line.Action -> words.get(R.string.diagram_try_does, with(line.input, line.with), words.get(line.action.label))
        is PadTry.Line.PlaysMacro -> words.get(R.string.diagram_try_does, with(line.input, line.with), line.name)
        is PadTry.Line.OtherPad -> {
            orange = true
            val name = line.name.ifEmpty { words.get(R.string.controls_device_built_in) }
            line.player?.let { words.get(R.string.diagram_try_other, name, it + 1) } ?: words.get(R.string.diagram_try_no_player, name)
        }
    }
    Box(Modifier.fillMaxWidth().height(height).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(com.joeysretro.joey64.launcher.ingame.boldParts(text, SpanStyle(color = if (orange) c.tagMissable else c.value, fontWeight = FontWeight.Bold)),
            style = JoeyTheme.type.row, color = c.text, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/** Measured at DRAW_W x DRAW_H, shown at [k] times that, from the top left. */
private fun Modifier.scaledTo(k: Float) = layout { m, _ ->
    val p = m.measure(Constraints.fixed(DRAW_W.roundToPx(), DRAW_H.roundToPx()))
    layout((p.width * k).roundToInt(), (p.height * k).roundToInt()) {
        p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

private val DRAW_W = 740.dp
private val DRAW_H = 340.dp

@Composable
private fun Drawing(setup: PlayerSetup, v: (N64Button) -> String, state: PadTry.State) {
    val c = JoeyTheme.colors
    fun on(b: N64Button) = b in state.lit
    Box(Modifier.fillMaxSize()) {
        // Shoulders
        Pill("L", 90.dp, 10.dp, dashed = false, on = on(N64Button.L)); Value(v(N64Button.L), 90.dp, 46.dp, on = on(N64Button.L))
        Pill(stringResource(R.string.diagram_z_back), 360.dp, 10.dp, dashed = true, on = on(N64Button.Z)); Value(v(N64Button.Z), 360.dp, 46.dp, on = on(N64Button.Z))
        Pill("R", 620.dp, 10.dp, dashed = false, on = on(N64Button.R)); Value(v(N64Button.R), 620.dp, 46.dp, on = on(N64Button.R))
        // D-pad
        Cross(150.dp, 150.dp, state.lit)
        if (setup.stick.usesDPad) {
            // The D-pad moves the stick, so it presses no N64 D-pad button (as the Controls page's D-pad group says).
            Caption(stringResource(R.string.diagram_dpad), 150.dp, 226.dp); Note(stringResource(R.string.diagram_moves_stick), 150.dp, 248.dp)
        } else {
            Value(v(N64Button.DUp), 150.dp, 96.dp, on = on(N64Button.DUp))
            Value(v(N64Button.DDown), 150.dp, 196.dp, on = on(N64Button.DDown))
            Value(v(N64Button.DLeft), 62.dp, 140.dp, width = 90.dp, on = on(N64Button.DLeft))
            Value(v(N64Button.DRight), 238.dp, 140.dp, width = 90.dp, on = on(N64Button.DRight))
            Caption(stringResource(R.string.diagram_dpad), 150.dp, 226.dp)
        }
        // Start and the stick
        val moved = state.x != 0f || state.y != 0f
        Dot(c.error, 360.dp, 116.dp, 22.dp, null, on = on(N64Button.Start))
        Caption(stringResource(R.string.diagram_start), 360.dp, 144.dp); Value(v(N64Button.Start), 360.dp, 164.dp, on = on(N64Button.Start))
        Box(Modifier.offset(360.dp - 34.dp, 196.dp).size(68.dp).joeyFill(c.chip, CircleShape).border(2.dp, if (moved) c.text else c.border, CircleShape),
            contentAlignment = Alignment.Center) {
            Box(Modifier.offset(knob(state.x), knob(state.y)).size(30.dp).background(if (moved) c.gold else c.textDim, CircleShape))
        }
        Caption(stringResource(R.string.diagram_stick), 360.dp, 270.dp); Value(stringResource(setup.stick.label), 360.dp, 290.dp, width = 200.dp)
        if (moved) Note(stringResource(R.string.stickfeel_preview_n64, (state.x * 80).roundToInt(), (-state.y * 80).roundToInt()), 360.dp, 312.dp, c.text)
        else if (setup.stick.usesDPad) Note(stringResource(R.string.diagram_dpad_full_tilt), 360.dp, 312.dp)
        // B, A and the C buttons
        Dot(c.good, 470.dp, 118.dp, 36.dp, "B", on = on(N64Button.B)); Value(v(N64Button.B), 470.dp, 158.dp, on = on(N64Button.B))
        Dot(c.buttonPrimary, 535.dp, 186.dp, 40.dp, "A", on = on(N64Button.A)); Value(v(N64Button.A), 535.dp, 230.dp, on = on(N64Button.A))
        val cx = 625.dp; val cy = 134.dp
        // C4 (2026-11-11 sat behind the yellow circle): C up's value ends 4 dp above its button, growing
        // upward with the font size; C left's and right's keep 4 dp from theirs.
        Dot(c.gold, cx, cy - 26.dp, 26.dp, null, on = on(N64Button.CUp)); ValueAbove(v(N64Button.CUp), cx, cy - 26.dp - 13.dp - 4.dp, on = on(N64Button.CUp))
        Dot(c.gold, cx, cy + 26.dp, 26.dp, null, on = on(N64Button.CDown)); Value(v(N64Button.CDown), cx, cy + 54.dp, on = on(N64Button.CDown))
        Dot(c.gold, cx - 26.dp, cy, 26.dp, null, on = on(N64Button.CLeft)); Value(v(N64Button.CLeft), cx - 85.dp, cy - 10.dp, width = 88.dp, on = on(N64Button.CLeft))
        Dot(c.gold, cx + 26.dp, cy, 26.dp, null, on = on(N64Button.CRight)); Value(v(N64Button.CRight), cx + 85.dp, cy - 10.dp, width = 88.dp, on = on(N64Button.CRight))
        Caption(stringResource(R.string.diagram_c_buttons), cx, cy + 80.dp)
    }
}

private val W = 130.dp

/** How far the stick's knob is drawn from the middle; past full tilt it stays at the edge. */
private fun knob(v: Float): Dp = 22.dp * v.coerceIn(-1f, 1f)

/** A label centred on [x], with its top at [y]. */
@Composable
private fun Centered(x: Dp, y: Dp, width: Dp, content: @Composable () -> Unit) {
    Box(Modifier.offset(x - width / 2, y).width(width), contentAlignment = Alignment.TopCenter) { content() }
}

@Composable
private fun Value(text: String, x: Dp, y: Dp, width: Dp = W, on: Boolean = false) = Centered(x, y, width) {
    Text(text, style = JoeyTheme.type.rowValue, color = if (on) JoeyTheme.colors.text else JoeyTheme.colors.value, textAlign = TextAlign.Center, maxLines = 1)
}

/** A value centred on [x] whose bottom is at [bottom]. */
@Composable
private fun ValueAbove(text: String, x: Dp, bottom: Dp, width: Dp = W, on: Boolean = false) =
    Box(Modifier.offset(x - width / 2, 0.dp).width(width).height(bottom), contentAlignment = Alignment.BottomCenter) {
        Text(text, style = JoeyTheme.type.rowValue, color = if (on) JoeyTheme.colors.text else JoeyTheme.colors.value, textAlign = TextAlign.Center, maxLines = 1)
    }

@Composable
private fun Caption(text: String, x: Dp, y: Dp) = Centered(x, y, W) {
    Text(text, style = JoeyTheme.type.row, color = JoeyTheme.colors.text, textAlign = TextAlign.Center, maxLines = 1)
}

@Composable
private fun Note(text: String, x: Dp, y: Dp, color: Color = JoeyTheme.colors.textDim) = Centered(x, y, 200.dp) {
    Text(text, style = JoeyTheme.type.small, color = color, textAlign = TextAlign.Center, maxLines = 1)
}

@Composable
private fun Pill(text: String, x: Dp, y: Dp, dashed: Boolean, on: Boolean) {
    val c = JoeyTheme.colors
    val shape = RoundedCornerShape(50)
    // Grows with its words (review sheet L8, 2026-11-11): at least 118 x 30 dp, centred where it was.
    Box(Modifier.offset(x - 118.dp / 2, y).width(118.dp).wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)) {
        Box(Modifier.widthIn(min = 118.dp).heightIn(min = 30.dp).then(if (on) Modifier.background(c.gold, shape) else if (dashed) Modifier.border(1.dp, c.textDim, shape) else Modifier.joeyFill(c.chip, shape))
            .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center) {
            Text(text, style = JoeyTheme.type.tab, color = if (on) c.onGold else c.text, maxLines = 1, softWrap = false)
        }
    }
}

/** A round button centred on [x], [y]. */
@Composable
private fun Dot(color: Color, x: Dp, y: Dp, size: Dp, label: String?, on: Boolean) {
    val ring = JoeyTheme.colors.text
    if (on) Box(Modifier.offset(x - size / 2 - 4.dp, y - size / 2 - 4.dp).size(size + 8.dp).border(3.dp, ring, CircleShape))
    Box(Modifier.offset(x - size / 2, y - size / 2).size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
        if (label != null) Text(label, style = JoeyTheme.type.tab, color = JoeyTheme.colors.onButtonPrimary)
    }
}

@Composable
private fun Cross(x: Dp, y: Dp, lit: Set<N64Button>) {
    val c = JoeyTheme.colors
    val arm = 22.dp; val len = 66.dp
    Box(Modifier.offset(x - len / 2, y - arm / 2).width(len).height(arm).background(c.border, RoundedCornerShape(4.dp)))
    Box(Modifier.offset(x - arm / 2, y - len / 2).width(arm).height(len).background(c.border, RoundedCornerShape(4.dp)))
    for (b in lit) {
        val (dx, dy) = when (b) {
            N64Button.DUp -> 0 to -1; N64Button.DDown -> 0 to 1; N64Button.DLeft -> -1 to 0; N64Button.DRight -> 1 to 0; else -> continue
        }
        Box(Modifier.offset(x + arm * dx - arm / 2, y + arm * dy - arm / 2).size(arm).background(c.gold, RoundedCornerShape(4.dp)))
    }
}
