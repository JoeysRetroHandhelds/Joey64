package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.VideoKey

/**
 * Confirm before leaving Auto's driver or parallel-RDP (approved drvconfirm mockup 2026-12-06, joey64-notes
 * docs/img/drvconfirm.png). It asks every time the pick is made; focus starts on keeping Auto / parallel-RDP, and B keeps it too.
 */
object DriverConfirm {
    /** Whether picking [value] for [key] (now [current]) asks first: any driver but Auto, or GLideN64. */
    fun asks(key: VideoKey, value: String, current: String): Boolean = value != current && when (key) {
        VideoKey.Driver -> value != "auto"
        VideoKey.Renderer -> value == "gliden64"
        else -> false
    }
}

/** [forGame]: a game's own Settings, which say "this game" instead of "this device". */
@Composable
internal fun DriverConfirmPopup(key: VideoKey, forGame: Boolean, onKeep: () -> Unit, onChange: () -> Unit) {
    val driver = key == VideoKey.Driver
    val keep = if (driver) "Keep Auto" else "Keep parallel-RDP"
    val change = if (driver) "Change driver" else "Use GLideN64"
    val where = if (forGame) "this game" else "this device"
    val strong = JoeyTheme.colors.text
    fun para(vararg parts: Pair<String, Boolean>): AnnotatedString = buildAnnotatedString {
        for ((t, bold) in parts) if (bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strong)) { append(t) } else append(t)
    }
    val paras = if (driver) listOf(
        para("Joey64 already uses the " to false, "best driver for $where" to true, ": the fastest we have measured on this GPU." to false),
        para("Picking another driver can " to false, "lower performance" to true, " or cause glitches." to false))
    else listOf(
        para("Joey64 is built around " to false, "parallel-RDP" to true, ": it draws like a real N64, and it is the renderer we test and make faster." to false),
        para("GLideN64 can run faster and upscale higher on weak GPUs, but it has " to false, "texture glitches and other errors" to true,
            ", and it is " to false, "not supported" to true, ": problems in it won't be fixed." to false))
    JoeyDialog(onDismiss = onKeep, hints = listOf(Hint("A", "Select"), Hint("B", keep)), width = 470.dp) {
        Column {
            PopupTitle(if (driver) "Change the GPU driver?" else "Switch to GLideN64?")
            for (p in paras) Text(p, style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp))
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 6.dp, bottom = 2.dp)) {
                JoeyButton(keep, primary = true, modifier = Modifier.initialFocus(), onClick = onKeep)
                JoeyButton(change, primary = false, onClick = onChange)
            }
        }
    }
}
