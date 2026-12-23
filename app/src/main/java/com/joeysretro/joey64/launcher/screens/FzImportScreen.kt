package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.text.Words
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.FzImportModel
import com.joeysretro.joey64.launcher.FzStep
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.FolderBox
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.ProgressLine
import com.joeysretro.joey64.launcher.components.SetupBody
import com.joeysretro.joey64.launcher.components.SetupButtonsTop
import com.joeysretro.joey64.launcher.components.SetupHeading
import com.joeysretro.joey64.launcher.components.SetupPage
import com.joeysretro.joey64.launcher.components.SetupSmall
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rowTextColor
import com.joeysretro.joey64.launcher.components.rowValueColor
import com.joeysretro.joey64.launcher.library.FzClash
import com.joeysretro.joey64.launcher.library.FzGame
import com.joeysretro.joey64.launcher.library.FzItem
import com.joeysretro.joey64.launcher.library.FzPlan
import com.joeysretro.joey64.launcher.library.ImportText
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.time.ZoneId

/**
 * Import from M64Plus FZ (approved mockup 2026-11-13, scratchpad build_fzimport.py / fzimport_all.png, "Approve as
 * drawn"): 2. where FZ keeps its data and Choose FZ folder; 3. Found, by game; 4. the clash popup with M64Plus FZ's;
 * 5. Done; 6. Nothing found. The mockup's Choose exported file isn't here: FZ's Export Game Data writes a folder
 * (its CopyToSdService copies GameData into the folder picked), so Choose FZ folder covers it.
 *
 * [firstRun]: Done says Next (on to RetroAchievements) and offers [onRetroArch] (Also from RetroArch); [onBack]: B or
 * Back on page 2. [onDone]: Next, or Done from Settings.
 */
@Composable
fun FzImportScreen(model: FzImportModel, dataFolder: String?, firstRun: Boolean, onBack: () -> Unit, onRetroArch: (() -> Unit)? = null,
                   debugOnly: Boolean = false, pickAtOnce: Boolean = false, onDone: () -> Unit) {
    val step by model.step.collectAsStateWithLifecycle()
    val landing = LocalFocusLanding.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) landing?.arm() else model.look(uri, dataFolder)
    }
    val choose = { if (debugOnly) onDone() else picker.launch(model.pickerUri()) }
    BackHandler(enabled = step is FzStep.Offer || step is FzStep.Found || step is FzStep.SavesWaiting) { if (step is FzStep.Offer) onBack() else model.back() }
    // First run (2026-11-29): Looking and Done go back to FZ's first page; Copying ignores Back.
    BackHandler(enabled = firstRun && (step is FzStep.Looking || step is FzStep.Copying || step is FzStep.Done)) {
        if (step !is FzStep.Copying) model.restart()
    }

    // From the import-again card (approved fzagain mockup 2026-11-30): its Choose FZ folder opens the picker at once; a
    // cancelled pick leaves this page's first step up.
    LaunchedEffect(Unit) { if (pickAtOnce && step is FzStep.Offer) choose() }
    var asking by remember(step) { mutableStateOf<FzAsking?>(null) }
    val words = rememberWords()
    LaunchedEffect(step) { landing?.arm() }

    SetupPage {
        when (val s = step) {
            FzStep.Offer -> {
                SetupHeading(stringResource(R.string.fzimport_title))
                SetupBody(stringResource(R.string.fzimport_where))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.fzimport_choose), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                    JoeyButton(stringResource(R.string.fzimport_back), primary = false, onClick = onBack)
                }
                SetupSmall(stringResource(R.string.fzimport_copies_only))
            }
            FzStep.Looking -> SetupHeading(stringResource(R.string.import_looking))
            is FzStep.SavesWaiting -> {
                SetupHeading(stringResource(R.string.import_nothing_copied))
                s.hold.text(com.joeysretro.joey64.launcher.text.ContextWords(androidx.compose.ui.platform.LocalContext.current))?.let { SetupBody(it) }
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_try_again), primary = true, modifier = Modifier.initialFocus()) { model.look(s.tree, dataFolder) }
                    JoeyButton(stringResource(R.string.fzimport_back), primary = false) { model.back() }
                }
            }
            is FzStep.Found -> if (s.plan.all.isEmpty()) {
                SetupHeading(stringResource(if (s.plan.notInLibrary.isEmpty()) R.string.fzimport_no_saves else R.string.fzimport_none_in_library))
                SetupBody(if (s.plan.notInLibrary.isEmpty()) stringResource(R.string.fzimport_pick_hint)
                    else stringResource(R.string.fzimport_has_saves_for, names(words, s.plan.notInLibrary)))
                FolderBox(s.place, s.folders, Modifier.padding(top = 16.dp))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.fzimport_choose), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                    JoeyButton(stringResource(R.string.fzimport_back), primary = false) { model.back() }
                }
            } else {
                // What isn't in Joey64 yet; what an earlier import already copied gets one grey line (approved fzagain
                // mockup 2026-11-30, screen 2). Everything there already: the whole list, as before.
                val fresh = s.plan.toCopy + s.plan.clashes.map { it.item }
                val listed = fresh.ifEmpty { s.plan.all }
                SetupHeading(stringResource(R.string.import_found, ImportText.counts(words, listed.count { it.kind == DataKind.Saves }, listed.count { it.kind == DataKind.States })))
                SetupBody(stringResource(R.string.fzimport_for_games, games(words, listed)))
                FolderBox(s.place, s.folders, Modifier.padding(top = 16.dp))
                GameLines(s.plan, listed, if (fresh.isEmpty()) emptyList() else s.plan.alreadyThere)
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_copy), primary = true, modifier = Modifier.initialFocus()) {
                        if (s.plan.clashes.isEmpty()) model.copy(s, emptySet(), dataFolder) else asking = FzAsking(0, emptySet())
                    }
                    JoeyButton(stringResource(R.string.import_choose_another), primary = false, onClick = choose)
                }
                SetupSmall(stringResource(R.string.fzimport_copies_only))
            }
            is FzStep.Copying -> {
                SetupHeading(stringResource(R.string.import_copying, ImportText.counts(words, s.saves, s.states)))
                ProgressLine(s.progress, Modifier.padding(top = 20.dp))
            }
            is FzStep.Done -> {
                val total = s.saves + s.states
                SetupHeading(stringResource(if (total == 0) R.string.import_nothing_copied else R.string.fzimport_copied_title))
                SetupBody(buildString {
                    append(when {
                        total == 0 -> words.get(R.string.import_kept_own)
                        else -> words.plural(R.plurals.fzimport_now_in, total, ImportText.counts(words, s.saves, s.states))
                    })
                    if (total > 0 && s.kept > 0 && s.keptItems.isEmpty()) append(" " + words.plural(R.plurals.fzimport_kept_n, s.kept, s.kept))
                    if (s.failed > 0) append(" " + words.plural(R.plurals.fzimport_failed, s.failed, s.failed))
                })
                if (s.keptItems.isNotEmpty()) KeptBox(s.keptItems, Modifier.padding(top = 14.dp))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(if (firstRun) R.string.fzimport_next else R.string.fzimport_done), primary = true, modifier = Modifier.initialFocus(), onClick = onDone)
                    if (onRetroArch != null) JoeyButton(stringResource(R.string.fzimport_also_ra), primary = false, onClick = onRetroArch)
                }
                if (firstRun) SetupSmall(stringResource(R.string.import_later))
            }
        }
    }

    val found = step as? FzStep.Found
    val a = asking
    if (found != null && a != null) {
        val clashes = found.plan.clashes
        key(a.index) {
            FzClashPopup(clashes[a.index], a.index, clashes.size, onCancel = { asking = null }) { useFz, forRest ->
                val picked = clashes.drop(a.index).let { if (forRest) it else it.take(1) }.map { it.item }
                val answers = if (useFz) a.useFz + picked else a.useFz
                val next = a.index + picked.size
                if (next >= clashes.size) {
                    asking = null
                    model.copy(found, answers, dataFolder)
                } else asking = FzAsking(next, answers)
            }
        }
    }
}

private fun names(words: Words, games: List<FzGame>) = games.map { it.folder.substringBeforeLast(' ') }.let { n ->
    val sep = words.get(R.string.common_list_separator)
    if (n.size <= 3) n.joinToString(sep) else words.plural(R.plurals.fzimport_names_more, n.size - 3, n.take(3).joinToString(sep), n.size - 3)
}

private fun games(words: Words, items: List<FzItem>): String {
    val n = items.map { it.game.md5 }.distinct().size
    return words.plural(R.plurals.fzimport_of_your_games, n, n)
}

/** One line a game: its name in the library (the save name) and what it brings; then the games left out. */
@Composable
private fun GameLines(plan: FzPlan, items: List<FzItem>, already: List<FzItem>) {
    val byGame = items.groupBy { it.saveName }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    val words = rememberWords()
    val sep = words.get(R.string.common_list_separator)
    Column(Modifier.padding(top = 10.dp).widthIn(max = 470.dp).fillMaxWidth()) {
        val shown = byGame.entries.take(MAX_LINES)
        for ((game, items) in shown) {
            val saves = items.count { it.kind == DataKind.Saves }
            val states = items.count { it.kind == DataKind.States }
            val what = listOfNotNull(if (saves > 0) words.get(R.string.import_what_save) else null,
                if (states > 0) words.plural(R.plurals.fzimport_line_states, states, states) else null).joinToString(sep)
            Text(words.get(R.string.fzimport_game_line, game, what), style = JoeyTheme.type.small, color = JoeyTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (byGame.size > MAX_LINES) Text(words.plural(R.plurals.fzimport_more_games, byGame.size - MAX_LINES, byGame.size - MAX_LINES), style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim)
        if (already.isNotEmpty()) Text(ImportText.alreadyIn(words, already.count { it.kind == DataKind.Saves }, already.count { it.kind == DataKind.States }),
            style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(top = 2.dp))
        if (plan.notInLibrary.isNotEmpty()) Text(words.get(R.string.fzimport_left_out, names(words, plan.notInLibrary)), style = JoeyTheme.type.small,
            color = JoeyTheme.colors.textDim, modifier = Modifier.padding(top = 2.dp))
    }
}

private const val MAX_LINES = 6

/** The Done page's box (approved fzclash mockup 2026-11-30, screen 6): each game that kept Joey64's own, and how to get FZ's. */
@Composable
private fun KeptBox(items: List<FzItem>, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.widthIn(max = 470.dp).background(c.surface, shape).border(1.dp, c.border, shape).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(ImportText.keptFor(rememberWords(), items.map { it.saveName to it.kind }), style = JoeyTheme.type.small, color = c.text)
        Text(stringResource(R.string.fzimport_kept_how), style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.padding(top = 2.dp))
    }
}

private data class FzAsking(val index: Int, val useFz: Set<FzItem>)

/** "Conker's Bad Fur Day (Europe) already has a save in Joey64": keep which, one clash at a time; focus on the newer. */
@Composable
private fun FzClashPopup(clash: FzClash, index: Int, total: Int, onCancel: () -> Unit, onAnswer: (useFz: Boolean, forRest: Boolean) -> Unit) {
    val context = LocalContext.current
    val kind = clash.item.kind
    val others = total - index - 1
    var forRest by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val h24 = DateFormat.is24HourFormat(context)
    val fzNewer = clash.item.modified > clash.ours.modified
    val oursNewer = clash.ours.modified > clash.item.modified
    val played = clash.playedSeconds
    val words = rememberWords()
    JoeyDialog(onDismiss = onCancel, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        Column {
            PopupTitle(ImportText.clashTitle(words, kind, clash.item.name), ImportText.clashQuestion(words, kind, index + 1, total))
            // Joey64's line: its date, then the game's play time here in gold ("Today, 9:12 pm · 2 min played"); with no play
            // in Joey64, today's "· newer" tag instead.
            JoeyRow(ImportText.keepOurs(words, kind), modifier = Modifier.initialFocus(!clash.fzFirst), trailing = { focused ->
                val c = JoeyTheme.colors
                Text(buildAnnotatedString {
                    append(ImportText.date(words, clash.ours.modified, now, zone, h24, oursNewer && played <= 0))
                    if (played > 0) { append(words.get(R.string.common_separator)); withStyle(SpanStyle(color = c.gold)) { append(ImportText.played(words, played)) } }
                }, style = JoeyTheme.type.rowValue, color = rowValueColor(c, focused), maxLines = 1)
            }) { onAnswer(false, forRest) }
            JoeyOption(stringResource(if (kind == DataKind.States) R.string.fzimport_use_fz_state else R.string.fzimport_use_fz_save), modifier = Modifier.initialFocus(clash.fzFirst),
                value = ImportText.date(words, clash.item.modified, now, zone, h24, fzNewer)) { onAnswer(true, forRest) }
            if (others > 0) {
                PopupDivider()
                JoeyRow(ImportText.doTheSame(words, others), leading = { focused ->
                    Icon(painterResource(if (forRest) R.drawable.ic_check_on else R.drawable.ic_check_off), contentDescription = null,
                        tint = rowTextColor(JoeyTheme.colors, focused, JoeyTheme.colors.text), modifier = Modifier.size(18.dp))
                }) { forRest = !forRest }
            }
        }
    }
}
