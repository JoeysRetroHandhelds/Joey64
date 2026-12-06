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
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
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
    val keep = stringResource(if (driver) R.string.driver_confirm_keep_auto else R.string.driver_confirm_keep_parallel)
    val change = stringResource(if (driver) R.string.driver_confirm_change else R.string.driver_confirm_use_gliden)
    val where = stringResource(if (forGame) R.string.driver_confirm_this_game else R.string.driver_confirm_this_device)
    val strong = JoeyTheme.colors.text
    /** A paragraph from strings.xml with its <b>...</b> parts in the strong style. */
    fun para(s: String): AnnotatedString = buildAnnotatedString {
        var rest = s
        while (true) {
            val a = rest.indexOf("<b>"); val b = rest.indexOf("</b>")
            if (a < 0 || b < a) { append(rest); break }
            append(rest.substring(0, a))
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strong)) { append(rest.substring(a + 3, b)) }
            rest = rest.substring(b + 4)
        }
    }
    val paras = if (driver) listOf(
        para(stringResource(R.string.driver_confirm_driver_p1, where)),
        para(stringResource(R.string.driver_confirm_driver_p2)))
    else listOf(
        para(stringResource(R.string.driver_confirm_gliden_p1)),
        para(stringResource(R.string.driver_confirm_gliden_p2)))
    JoeyDialog(onDismiss = onKeep, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", keep)), width = 470.dp) {
        Column {
            PopupTitle(stringResource(if (driver) R.string.driver_confirm_title_driver else R.string.driver_confirm_title_gliden))
            for (p in paras) Text(p, style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp))
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 6.dp, bottom = 2.dp)) {
                JoeyButton(keep, primary = true, modifier = Modifier.initialFocus(), onClick = onKeep)
                JoeyButton(change, primary = false, onClick = onChange)
            }
        }
    }
}
