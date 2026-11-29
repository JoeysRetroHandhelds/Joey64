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
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.UserDriver
import com.joeysretro.joey64.video.UserDrivers

/** Queue 5k (approved mockup drivers5k 2026-11-28): the Add a driver… row's line, greyed with the reason off Adreno. */
internal const val ADD_DRIVER = "Add a driver…"
internal const val ADD_DRIVER_LINE = "A driver .zip from this device (meta.json + .so)"
internal fun addDriverOff(gpu: String?) = "Adreno GPUs only. This device has ${gpu ?: "another GPU"}."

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
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 520.dp) {
        Column {
            PopupTitle(d.name)
            Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp)) {
                for ((k, v) in listOfNotNull("From" to d.from, "Driver file" to d.library,
                    "Version" to listOf(d.version, d.author).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "—" },
                    UserDrivers.needs(d.minApi)?.let { "Needs" to it }, "Added" to added)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(k, style = JoeyTheme.type.note, color = c.textDim, modifier = Modifier.width(110.dp))
                        Text(v, style = JoeyTheme.type.note, color = c.text)
                    }
                }
            }
            JoeyRow("Use it", Modifier.initialFocus(true), detail = "Starts with it next time, with the same driver trial as the others") { onUse() }
            JoeyRow("Remove", detail = "Deletes Joey64's copy · games set to it go back to Auto") { onRemove() }
        }
    }
}

/** Screen 4: the zip isn't a driver. Nothing was copied. */
@Composable
fun NotADriverCard(why: String, onAgain: () -> Unit, onDismiss: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 520.dp) {
        Column {
            PopupTitle("That file isn't a GPU driver")
            Text(bold(why), style = JoeyTheme.type.note, color = JoeyTheme.colors.text,
                modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp))
            JoeyRow("Pick another file", Modifier.initialFocus(true), detail = "Opens the file picker again") { onAgain() }
            JoeyRow("Close", detail = "Back to GPU driver") { onDismiss() }
        }
    }
}
