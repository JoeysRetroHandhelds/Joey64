package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.*
import com.joeysretro.joey64.launcher.components.*
import com.joeysretro.joey64.launcher.theme.JoeyTheme

internal val StickLayout.titleId get() = when (this) {
    StickLayout.Standard -> R.string.stick_layout_standard
    StickLayout.Swapped -> R.string.stick_layout_swapped
    StickLayout.Shooter -> R.string.stick_layout_shooter
    StickLayout.Two -> R.string.stick_layout_two
    StickLayout.Custom -> R.string.stick_layout_custom
}

internal val stickLabels = listOf(R.string.stick_split_up, R.string.stick_split_down, R.string.stick_split_left, R.string.stick_split_right)

@Composable
internal fun StickLayoutPopup(setup: PlayerSetup, player: Int, twoSticks: Boolean, free: Boolean,
                              close: () -> Unit, choose: (StickLayout) -> Unit) {
    val choices = StickLayout.entries.filter { player == 0 || it != StickLayout.Two }
    val selected = setup.layout().takeIf { it in choices } ?: StickLayout.Custom
    val initial = if (selected.available(player, twoSticks, free)) selected else StickLayout.Custom
    var focus by remember { mutableStateOf(initial) }
    val hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))
    JoeyDialog(onDismiss = close, hints = hints, width = 630.dp) {
        BoxWithConstraints {
            val diagrams = maxWidth >= 370.dp
            val small = maxHeight < 460.dp || maxWidth < 560.dp
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    PopupTitle(stringResource(R.string.stick_layout), stringResource(
                        if (small) R.string.stick_layout_short_key else R.string.stick_layout_key))
                    if (small) Text(stringResource(R.string.stick_layout_count, choices.indexOf(focus) + 1, choices.size),
                        style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
                }
                val scroll = rememberScrollState()
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                    for (choice in choices) {
                        val enabled = choice.available(player, twoSticks, free)
                        val preview = remember(choice, setup) { setup.selectLayout(choice) }
                        val detail = when {
                            !enabled -> if (!twoSticks) R.string.second_pad_needs else R.string.stick_layout_busy
                            choice == StickLayout.Standard -> if (small) R.string.stick_layout_standard_short else R.string.stick_layout_standard_help
                            choice == StickLayout.Swapped -> if (small) R.string.stick_layout_swapped_short else R.string.stick_layout_swapped_help
                            choice == StickLayout.Shooter -> if (small) R.string.stick_layout_shooter_short else R.string.stick_layout_shooter_help
                            choice == StickLayout.Two -> R.string.stick_layout_two_help
                            else -> R.string.stick_layout_custom_help
                        }
                        JoeyRow(stringResource(choice.titleId) + (if (selected == choice) "   ✓" else ""), Modifier.initialFocus(choice == initial),
                            enabled = enabled, set = selected == choice, detail = stringResource(detail),
                            onFocused = { if (it) focus = choice },
                            trailing = { active ->
                                if (diagrams) {
                                    StickDiagram(preview, false, active, enabled)
                                    Spacer(Modifier.width(12.dp))
                                    StickDiagram(preview, true, active, enabled)
                                }
                            }) { if (enabled) choose(choice) }
                    }
                }
                if (small && scroll.maxValue > 0) Text(if (scroll.canScrollForward) "↓  " + stringResource(R.string.hint_more) else "",
                    Modifier.align(Alignment.End), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
            }
        }
    }
}

@Composable
private fun StickDiagram(s: PlayerSetup, right: Boolean, active: Boolean, enabled: Boolean) {
    val colors = JoeyTheme.colors
    val axes = if (right) rightDirections else leftDirections
    Box(Modifier.size(54.dp)) {
        Text(if (right) "R" else "L", Modifier.align(Alignment.Center).background(colors.chip, CircleShape).padding(5.dp),
            color = if (enabled) colors.text else colors.textDim, style = JoeyTheme.type.tag)
        val positions = listOf(Alignment.TopCenter, Alignment.BottomCenter, Alignment.CenterStart, Alignment.CenterEnd)
        axes.forEachIndexed { i, axis ->
            val mark = when {
                s.second.on -> if (right == s.second.firstOnRight) "1" else "2"
                axis in s.directions -> "S"
                N64Button.C.any { axis in s.inputs(it) } -> "C"
                else -> "·"
            }
            Text(mark, Modifier.align(positions[i]), style = JoeyTheme.type.tag,
                color = when {
                    !enabled -> colors.textDim
                    active && !colors.isDark -> colors.navy
                    mark == "S" -> colors.tagChallenge
                    mark == "C" -> colors.value
                    else -> colors.text
                })
        }
    }
}

@Composable
internal fun MoveDirectionPopup(name: String, other: String, from: String, to: String,
                                cancel: () -> Unit, move: () -> Unit, pick: () -> Unit) {
    JoeyDialog(onDismiss = cancel, width = 560.dp, hints = listOf(
        Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel)))) {
        Column {
            PopupTitle(stringResource(R.string.stick_split_used, other, to),
                stringResource(R.string.stick_split_ask, to, name, other))
            PopupRows {
                Column(Modifier.fillMaxWidth().background(JoeyTheme.colors.chip).padding(10.dp)) {
                    for ((label, change) in listOf(name to stringResource(R.string.stick_split_change, from, to),
                        other to stringResource(R.string.stick_split_change, to, from))) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, style = JoeyTheme.type.note, color = JoeyTheme.colors.text, modifier = Modifier.weight(1f))
                            Text(change, style = JoeyTheme.type.note, color = JoeyTheme.colors.value)
                        }
                    }
                }
                JoeyRow(stringResource(R.string.stick_split_move, other, from), Modifier.initialFocus(true)) { move() }
                JoeyRow(stringResource(R.string.stick_split_pick, other)) { pick() }
                JoeyRow(stringResource(R.string.hint_cancel)) { cancel() }
            }
        }
    }
}
