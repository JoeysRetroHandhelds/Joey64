package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.text.Words
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.staterequest.StateRequests
import com.joeysretro.joey64.staterequest.StateRequests.Answer

/**
 * Asks for a save state of a game on the wanted list (mockup 2026-11-12, scratchpad build_staterq.py /
 * staterq_mock.png), over the library after a play that [StateRequests.decide] picked a state from.
 * One list with the panel at the right: Yes, send it (focused), Not now (B too), Don't ask for this game, Don't ask
 * again. The panel says why we want it and what's sent, or what the focused answer does.
 */
@Composable
internal fun StateRequestPopup(ask: StateRequests.Ask, model: LibraryModel, onAnswer: (Answer) -> Unit) {
    val c = JoeyTheme.colors
    val game = remember(ask) { model.gameByMd5(ask.wanted.md5) }
    // The Short name, as the drawing and the library tiles have it: it sits in sentences ("Help Joey64 with ...").
    val title = com.joeysretro.joey64.launcher.components.gameName(game?.shown ?: ask.wanted.title).let { t -> if (t in com.joeysretro.joey64.launcher.library.OwnNames) t else t.substringBefore(" (").substringBefore(" [").ifBlank { t } }
    val cover by com.joeysretro.joey64.launcher.boxart.rememberCover(game?.let { model.cover(it) })
    val narrow = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
    var focused by remember { mutableStateOf(Answer.Yes) }
    val words = rememberWords()
    JoeyDialog(
        onDismiss = { onAnswer(Answer.No) },
        hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_not_now))),
        width = if (narrow) 440.dp else 760.dp,
    ) {
        Column {
            PopupTitle(stringResource(R.string.staterq_title), stringResource(R.string.staterq_sub, title))
            // The answers give way first (they scroll as focus moves), so the lines under them keep their room on a short screen.
            Row(Modifier.weight(1f, fill = false).padding(horizontal = 10.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(if (narrow) 1f else 0.42f).verticalScroll(rememberScrollState())) {
                    for ((a, icon, label, detail) in ROWS) {
                        JoeyRow(stringResource(label), Modifier.initialFocus(a == Answer.Yes).onFocusChanged { if (it.hasFocus) focused = a },
                            detail = detail?.let { stringResource(it) }, leading = {
                                val yes = a == Answer.Yes
                                Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(if (yes) c.buttonPrimary else c.chip),
                                    contentAlignment = Alignment.Center) {
                                    Icon(painterResource(icon), contentDescription = null, tint = if (yes) c.onButtonPrimary else c.textDim,
                                        modifier = Modifier.size(20.dp))
                                }
                            }) { onAnswer(a) }
                    }
                }
                if (!narrow) Column(Modifier.weight(0.58f).padding(top = 4.dp)) { Panel(words, focused, ask, title, cover) }
            }
            // Narrow (one column): the focused answer's line under the list, and on Yes what's sent, as the wide panel
            // has it; it scrolls instead of being cut at 3 lines (code audit 4, E1-M5).
            if (narrow) Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp).heightIn(max = 132.dp)
                .verticalScroll(rememberScrollState())) {
                Text(panelText(words, focused, ask, title), style = JoeyTheme.type.small, color = c.textDim)
                if (focused == Answer.Yes) SentLines(words, ask)
            }
        }
    }
}

private data class AnswerRow(val answer: Answer, val icon: Int, @androidx.annotation.StringRes val label: Int, @androidx.annotation.StringRes val detail: Int?)

private val ROWS = listOf(
    AnswerRow(Answer.Yes, R.drawable.ic_send, R.string.staterq_yes, R.string.staterq_yes_detail),
    AnswerRow(Answer.No, R.drawable.ic_x, R.string.staterq_no, R.string.staterq_no_detail),
    AnswerRow(Answer.NotThisGame, R.drawable.ic_eye_off, R.string.staterq_not_this_game, null),
    AnswerRow(Answer.Never, R.drawable.ic_bell_off, R.string.staterq_never, R.string.staterq_never_detail),
)

/** Why we want [ask]'s state: the wanted list's why (a widescreen or 60 fps code), or its need line for a problem. */
internal fun whyLine(words: Words, ask: StateRequests.Ask): String = when {
    // The need line comes from the wanted list as it is (data, in English).
    ask.wanted.kind == StateRequests.Kind.Problem -> words.get(R.string.staterq_why_problem, ask.wanted.need.trimEnd('.'))
    ask.wanted.why.contains("60") -> words.get(R.string.staterq_why_60fps)
    // 2026-11-12: a compat check (a Starts game not yet seen past its start).
    ask.wanted.why == "compat" -> words.get(R.string.staterq_why_compat)
    ask.wanted.why.contains("widescreen") -> words.get(R.string.staterq_why_widescreen)
    else -> words.get(R.string.staterq_why_other)
}

/** "A save state from 12 minutes into this play". */
internal fun fromLine(words: Words, ask: StateRequests.Ask): String? {
    if (ask.state.playAt <= 0) return null
    val m = (ask.state.playAt / 60).coerceAtLeast(1).toInt()
    return words.plural(R.plurals.staterq_from, m, m)
}

private fun panelText(words: Words, a: Answer, ask: StateRequests.Ask, title: String) = when (a) {
    Answer.Yes -> whyLine(words, ask)
    Answer.No -> words.get(R.string.staterq_no_panel)
    Answer.NotThisGame -> words.get(R.string.staterq_not_this_game_panel, title)
    Answer.Never -> words.get(R.string.staterq_never_panel)
}

/** WHAT'S SENT and its three lines: the wide panel's, and under the list on a narrow screen. */
@Composable
private fun SentLines(words: Words, ask: StateRequests.Ask) {
    val c = JoeyTheme.colors
    com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.staterq_whats_sent), Modifier.padding(top = 6.dp))
    for (line in listOfNotNull(fromLine(words, ask), stringResource(R.string.staterq_sent_save), stringResource(R.string.staterq_sent_version)))
        Text(stringResource(R.string.staterq_bullet, line), style = JoeyTheme.type.small, color = c.textSecondary, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
}

@Composable
private fun Panel(words: Words, a: Answer, ask: StateRequests.Ask, title: String, cover: androidx.compose.ui.graphics.ImageBitmap?) {
    val c = JoeyTheme.colors
    if (a == Answer.Yes) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(92.dp).clip(RoundedCornerShape(6.dp))) {
                if (cover != null) Image(cover, contentDescription = null, contentScale = ContentScale.FillWidth, modifier = Modifier.width(92.dp))
            }
            Column {
                Text(stringResource(R.string.staterq_help_with, title), style = JoeyTheme.type.rowBold, color = c.text)
                Text(whyLine(words, ask), style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.padding(top = 2.dp))
            }
        }
        SentLines(words, ask)
    } else {
        Text(stringResource(ROWS.first { it.answer == a }.label), style = JoeyTheme.type.rowBold, color = c.text)
        Text(panelText(words, a, ask, title), style = JoeyTheme.type.small, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
    }
}
