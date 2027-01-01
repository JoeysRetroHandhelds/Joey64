package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.components.rowSelection
import com.joeysretro.joey64.launcher.components.rowTextColor
import com.joeysretro.joey64.launcher.components.rowValueColor
import com.joeysretro.joey64.launcher.theme.JoeyTheme

@Composable
internal fun ReadListPopup(title: String, lines: List<Pair<String, String>>, onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, width = 460.dp,
        hints = listOf(Hint("D-pad", stringResource(R.string.hint_scroll)), Hint("B", stringResource(R.string.hint_back)))) {
        Column {
            PopupTitle(title)
            PopupRows {
                lines.forEachIndexed { i, (name, detail) ->
                    val (source, focused) = rememberFocusState()
                    Column(Modifier.fillMaxWidth().initialFocus(i == 0)
                        .rowSelection(focused)
                        .focusable(interactionSource = source)
                        .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 6.dp)) {
                        Text(name, style = JoeyTheme.type.row, color = rowValueColor(c, focused))
                        Text(detail, style = JoeyTheme.type.note, color = rowTextColor(c, focused, c.text))
                    }
                }
            }
        }
    }
}
