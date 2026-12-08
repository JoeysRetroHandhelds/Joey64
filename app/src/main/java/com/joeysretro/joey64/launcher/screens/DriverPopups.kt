package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.UserDriver
import com.joeysretro.joey64.video.UserDrivers

/** Queue 5k (approved mockup drivers5k 2026-11-28): the Add a driver… row's line, greyed with the reason off Adreno and Mali. */
internal val ADD_DRIVER = R.string.driver_add
internal val ADD_DRIVER_LINE = R.string.driver_add_line
internal fun addDriverOff(words: com.joeysretro.joey64.launcher.text.Words, gpu: String?) =
    words.get(R.string.driver_add_off, gpu ?: words.get(R.string.driver_another_gpu))

/** The card's line with its <b>file name</b> in bold (the words in screens 4-5). */
private fun bold(s: String): AnnotatedString = buildAnnotatedString {
    var rest = s
    while (true) {
        val a = rest.indexOf("<b>"); val b = rest.indexOf("</b>")
        if (a < 0 || b < a) { append(rest); break }
        append(rest.substring(0, a))
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(rest.substring(a + 3, b)); pop()
        rest = rest.substring(b + 4)
    }
}

/** Screen 2: A on an added driver. What its meta.json says, then Use it and Remove. */
@Composable
fun UserDriverCard(d: UserDriver, onUse: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    val added = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(d.addedAt))
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
        Column {
            PopupTitle(d.name)
            Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
                for ((k, v) in listOfNotNull(stringResource(R.string.driver_card_from) to d.from, stringResource(R.string.driver_card_file) to d.library,
                    stringResource(R.string.driver_card_version) to listOf(d.version, d.author).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "—" },
                    UserDrivers.needs(com.joeysretro.joey64.launcher.text.rememberWords(), d.minApi)?.let { stringResource(R.string.driver_card_needs) to it }, stringResource(R.string.driver_card_added) to added)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(k, style = JoeyTheme.type.note, color = c.textDim, modifier = Modifier.width(110.dp))
                        Text(v, style = JoeyTheme.type.note, color = c.text)
                    }
                }
            }
            JoeyRow(stringResource(R.string.driver_use_it), Modifier.initialFocus(true), detail = stringResource(R.string.driver_use_it_detail)) { onUse() }
            JoeyRow(stringResource(R.string.driver_remove), detail = stringResource(R.string.driver_remove_detail)) { onRemove() }
        }
    }
}

/** Screen 4: the zip isn't a driver. Nothing was copied. */
@Composable
fun NotADriverCard(why: String, onAgain: () -> Unit, onDismiss: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 520.dp) {
        Column {
            PopupTitle(stringResource(R.string.driver_not_a_driver))
            Text(bold(why), style = JoeyTheme.type.note, color = JoeyTheme.colors.text,
                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp))
            JoeyRow(stringResource(R.string.driver_pick_another), Modifier.initialFocus(true), detail = stringResource(R.string.driver_pick_another_detail)) { onAgain() }
            JoeyRow(stringResource(R.string.driver_close), detail = stringResource(R.string.driver_close_detail)) { onDismiss() }
        }
    }
}
