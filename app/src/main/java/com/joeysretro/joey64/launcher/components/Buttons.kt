package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * A button on a page (first run: "Choose ROMs folder", "Use this folder" / "Choose another
 * folder"). [primary] is the blue one; the other is a chip. Selected like a cover: the yellow
 * outline outside it (first-run mockups).
 */
@Composable
fun JoeyButton(text: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .coverSelection(focused, corner = 8.dp)
            .joeyFill(if (primary) c.buttonPrimary else c.chip, shape)
            .pressable(source, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = JoeyTheme.type.button, color = if (primary) c.onButtonPrimary else c.text)
    }
}

/** Buttons side by side, centred, as on the first-run screens; on a screen too narrow for them, the rest go on the next line. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        itemVerticalAlignment = Alignment.CenterVertically) { content() }
}

/**
 * Where a folder is, in a box: "Internal storage › ROMs › n64" (first run's Found screen). The
 * place is grey, the folders in text colour.
 */
@Composable
fun FolderBox(place: String, folders: List<String>, modifier: Modifier = Modifier, subs: String? = null) {
    val c = JoeyTheme.colors
    val shape = RoundedCornerShape(8.dp)
    // As wide as its text, at least 420; the folders inside that were used ("saves · states")
    // sit at the right end.
    Row(
        modifier = modifier
            .widthIn(min = 420.dp)
            .background(c.surface, shape)
            .border(1.dp, c.border, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // The path gives way when the box is narrow (portrait first run, issue 15: "2 games" wrapped as "2 / gam / es"):
        // it wraps, and the count at the right end keeps its one line.
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val text = buildAnnotatedString {
                withStyle(SpanStyle(color = c.textDim)) { append(place) }
                for (f in folders) {
                    withStyle(SpanStyle(color = c.textDim)) { append(" › ") }
                    withStyle(SpanStyle(color = c.text)) { append(f) }
                }
            }
            Text(text, style = JoeyTheme.type.path)
        }
        if (subs != null) Text(subs, style = JoeyTheme.type.small, color = c.textDim, softWrap = false, maxLines = 1, modifier = Modifier.padding(start = 16.dp))
    }
}

/**
 * The line under a list of folders that adds one more ("Add another folder"): the folder box's
 * size and shape, selected like a row.
 */
@Composable
fun AddLine(text: String, modifier: Modifier = Modifier, /** What happens without it, at the right end; under it on a phone. */ note: String? = null, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .widthIn(min = 420.dp)
            .rowSelection(focused, shape)
            .border(1.dp, c.border, shape)
            .pressable(source, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val said: @Composable (Modifier) -> Unit = { m -> if (note != null) Text(note, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), modifier = m) }
        if (note != null && com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp < 480f) Column {
            Text(text, style = JoeyTheme.type.path, color = rowTextColor(c, focused, c.textDim)); said(Modifier)
        } else {
            Text(text, style = JoeyTheme.type.path, color = rowTextColor(c, focused, c.textDim), modifier = if (note != null) Modifier.weight(1f) else Modifier)
            said(Modifier)
        }
    }
}
