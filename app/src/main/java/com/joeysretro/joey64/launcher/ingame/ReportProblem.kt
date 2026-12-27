package com.joeysretro.joey64.launcher.ingame

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.reports.ProblemReports.What

/** The problems to pick from: the row, its line, and the send card's title. */
private enum class Problem(val what: What, val row: Int, val detail: Int?, val title: Int) {
    Picture(What.Picture, R.string.problem_picture, R.string.problem_picture_line, R.string.problem_picture_title),
    Sound(What.Sound, R.string.problem_sound, R.string.problem_sound_line, R.string.problem_sound_title),
    Slow(What.Slow, R.string.problem_slow, null, R.string.problem_slow),
    Frozen(What.Frozen, R.string.problem_frozen, null, R.string.problem_frozen),
    Controls(What.Controls, R.string.problem_controls, null, R.string.problem_controls),
    Other(What.Other, R.string.problem_other, null, R.string.problem_other),
}

/**
 * Report a problem over the paused game (report-problem mockup 2026-12-26, screens 2-4): what is wrong, picked from a list
 * with nothing to type; then the game's [picture] as it was when paused (null: none could be read), which can be left out;
 * What's sent; Send. One window whose contents change. B goes one step back.
 */
@Composable
fun ReportProblemPopup(game: String, picture: ImageBitmap?, onSend: (What, Boolean) -> Unit, onBack: () -> Unit) {
    var picked by remember { mutableStateOf<Problem?>(null) }
    var sending by remember { mutableStateOf(false) }
    var whatsSent by remember { mutableStateOf(false) }
    var fromSent by remember { mutableStateOf(false) }
    var withPicture by remember { mutableStateOf(true) }
    fun back() { if (whatsSent) { whatsSent = false; fromSent = true } else { sending = false; fromSent = false } }
    JoeyDialog(onDismiss = onBack, interceptBack = { if (sending) { back(); true } else false },
        hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
        val landing = LocalFocusLanding.current
        LaunchedEffect(sending, whatsSent) { landing?.arm() }
        val p = picked
        Column {
            when {
                whatsSent -> {
                    PopupTitle(stringResource(R.string.reports_whats_sent_title))
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp)) {
                            Heading(R.string.problem_sent_this)
                            Line(R.string.problem_sent_pick); Line(R.string.problem_sent_game); Line(R.string.problem_sent_device); Line(R.string.problem_sent_log)
                            Heading(R.string.problem_sent_never, above = true)
                            Line(R.string.problem_sent_never_line)
                            Heading(R.string.problem_sent_kept, above = true)
                        }
                        JoeyOption(stringResource(R.string.hint_close), Modifier.initialFocus()) { back() }
                    }
                }
                sending && p != null -> {
                    PopupTitle(stringResource(p.title))
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        if (picture != null) {
                            Box(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 8.dp).fillMaxWidth().height(150.dp)
                                .clip(RoundedCornerShape(8.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                                Image(picture, null, Modifier.height(150.dp).alpha(if (withPicture) 1f else 0.25f), contentScale = ContentScale.FillHeight)
                            }
                            JoeyOption(stringResource(R.string.problem_send_picture), value = stringResource(if (withPicture) R.string.common_on else R.string.common_off)) { withPicture = !withPicture }
                        }
                        JoeyOption(stringResource(R.string.reports_whats_sent_title), Modifier.initialFocus(fromSent), value = "›") { whatsSent = true }
                        JoeyOption(stringResource(R.string.problem_send), Modifier.initialFocus(!fromSent)) { onSend(p.what, withPicture && picture != null) }
                        JoeyOption(stringResource(R.string.hint_cancel)) { onBack() }
                    }
                }
                else -> {
                    PopupTitle(stringResource(R.string.pause_report), stringResource(R.string.problem_which, game))
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        for (x in Problem.entries) JoeyRow(stringResource(x.row), Modifier.initialFocus(x == (p ?: Problem.Picture)),
                            detail = x.detail?.let { stringResource(it) }) { picked = x; fromSent = false; sending = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: Int, above: Boolean = false) =
    Text(stringResource(text), style = JoeyTheme.type.note, color = JoeyTheme.colors.text, modifier = Modifier.padding(top = if (above) 10.dp else 0.dp))

@Composable
private fun Line(text: Int) = Text(stringResource(text), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
