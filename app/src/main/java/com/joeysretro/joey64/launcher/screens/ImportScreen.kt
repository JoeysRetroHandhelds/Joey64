package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.joeysretro.joey64.launcher.text.rememberWords
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.ImportModel
import com.joeysretro.joey64.launcher.ImportStep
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
import com.joeysretro.joey64.launcher.library.ImportText
import com.joeysretro.joey64.launcher.library.RaClash
import com.joeysretro.joey64.launcher.library.RaFile
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.time.ZoneId

/**
 * Import from RetroArch (first-run screens 5-7 and the clash popups, approved 2026-11-05):
 *  5. "Copy your saves from RetroArch?": Choose RetroArch folder (the picker opens at RetroArch's
 *     folder) or Skip.
 *  6. "Found N saves and N states" in that folder: Copy to Joey64, or Choose another folder.
 *  7. "Copied N saves and N states", Continue.
 * A file Joey64 already has under the same name, with different contents, is asked about one at a
 * time before anything is copied (Keep Joey64's or Use RetroArch's, with dates, and "Do the same
 * for the other N"); Back in that popup cancels the copy, nothing written. [onDone]: Skip or Continue.
 *
 * [firstRun]: the first screen's "You can do this later in Settings › Saves." (the mockup said Settings ›
 * Library; Import from RetroArch is in Saves). Not when it was opened from there.
 *
 * [onFz] (first run only, approved FZ import mockup 2026-11-13 screen 1): the first page offers both emulators, "Copy your
 * saves from another emulator?" with From RetroArch (the folder picker, as Choose RetroArch folder did), From M64Plus FZ
 * and Skip; Done adds Also from M64Plus FZ.
 */
@Composable
fun ImportScreen(model: ImportModel, dataFolder: String?, debugOnly: Boolean = false, firstRun: Boolean = false, onFz: (() -> Unit)? = null,
                 fromFz: Boolean = false, onBack: (() -> Unit)? = null, onDone: () -> Unit) {
    val step by model.step.collectAsStateWithLifecycle()
    val words = rememberWords()
    val landing = LocalFocusLanding.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) landing?.arm() else model.look(uri, dataFolder)
    }
    // The SHOW broadcast's copy (debug builds): looks only, so choosing a folder just closes it.
    // The offer lands on the button pressed last: From M64Plus FZ when back from its pages ([fromFz]), else From RetroArch.
    var lastFz by remember { mutableStateOf(fromFz) }
    val choose = { lastFz = false; if (debugOnly) onDone() else picker.launch(model.pickerUri()) }
    // Only the explicit "Also from RetroArch" action requests a picker. Consume before
    // launching so cancellation, Back or activity recreation cannot open it again.
    LaunchedEffect(model) {
        if (model.takePickerRequest() && step is ImportStep.Offer) choose()
    }
    BackHandler(enabled = step is ImportStep.Found || step is ImportStep.SavesWaiting) { model.back() }
    // First run (2026-11-29): Back on the offer goes to the data folder step ([onBack]); on Looking or
    // Done back to the offer; Copying ignores it (the copy goes on).
    BackHandler(enabled = onBack != null && step !is ImportStep.Found && step !is ImportStep.SavesWaiting) {
        when (step) {
            ImportStep.Offer -> onBack?.invoke()
            is ImportStep.Copying -> {}
            else -> model.restart()
        }
    }

    // The clash being asked about, and the answers so far; null while no popup is up.
    var asking by remember(step) { mutableStateOf<Asking?>(null) }
    // A saves or states folder picked: "Use this folder" goes on to what it holds.
    var useAnyway by remember(step) { mutableStateOf(false) }
    // Focus lands on each new screen's first button, also the Found screen after the warning.
    LaunchedEffect(step, useAnyway) { landing?.arm() }

    SetupPage {
        when (val s = step) {
            ImportStep.Offer -> if (onFz != null) {
                SetupHeading(stringResource(R.string.import_offer_any_title))
                SetupBody(stringResource(R.string.import_offer_any_body))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    // Back from FZ's pages lands on its button, where the user came from (TV audit 2026-11-29).
                    JoeyButton(stringResource(R.string.import_from_ra), primary = true, modifier = Modifier.initialFocus(!lastFz), onClick = choose)
                    JoeyButton(stringResource(R.string.import_from_fz), primary = false, modifier = Modifier.initialFocus(lastFz), onClick = onFz)
                    JoeyButton(stringResource(R.string.import_skip), primary = false, onClick = onDone)
                }
                if (firstRun) SetupSmall(stringResource(R.string.import_later))
            } else {
                SetupHeading(stringResource(R.string.import_offer_ra_title))
                SetupBody(stringResource(R.string.import_offer_ra_body))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_choose_ra), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                    JoeyButton(stringResource(R.string.import_skip), primary = false, onClick = onDone)
                }
                if (firstRun) SetupSmall(stringResource(R.string.import_later))
            }
            ImportStep.Looking -> SetupHeading(stringResource(R.string.import_looking))
            is ImportStep.SavesWaiting -> {
                SetupHeading(stringResource(R.string.import_nothing_copied))
                s.hold.text(com.joeysretro.joey64.launcher.text.ContextWords(androidx.compose.ui.platform.LocalContext.current))?.let { SetupBody(it) }
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_try_again), primary = true, modifier = Modifier.initialFocus()) { model.look(s.tree, dataFolder) }
                    JoeyButton(stringResource(R.string.import_skip), primary = false, onClick = onDone)
                }
            }
            is ImportStep.Found -> if (s.onlyKind != null && !useAnyway) {
                // Picked RetroArch's saves or states folder, likely by mistake: the RetroArch folder has both.
                // RetroArch's own folder names, compared with the picked folder's name.
                val saves = s.onlyKind == DataKind.Saves
                val mine = if (saves) "saves" else "states"
                val isIt = s.folders.lastOrNull()?.lowercase() == mine
                SetupHeading(stringResource(when {
                    isIt && saves -> R.string.import_is_ra_saves
                    isIt -> R.string.import_is_ra_states
                    saves -> R.string.import_inside_ra_saves
                    else -> R.string.import_inside_ra_states
                }))
                SetupBody(stringResource(if (saves) R.string.import_pick_ra_for_states else R.string.import_pick_ra_for_saves))
                FolderBox(s.place, s.folders, Modifier.padding(top = 16.dp))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_choose_ra), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                    JoeyButton(stringResource(R.string.import_use_this_folder), primary = false) { useAnyway = true }
                }
            } else if (s.total == 0) {
                SetupHeading(stringResource(R.string.import_none_found))
                FolderBox(s.place, s.folders, Modifier.padding(top = 16.dp), subs = s.subs)
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_choose_another), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                    JoeyButton(stringResource(R.string.import_skip), primary = false, onClick = onDone)
                }
            } else {
                SetupHeading(stringResource(R.string.import_found, ImportText.counts(words, s.found.saves.size, s.found.states.size)))
                FolderBox(s.place, s.folders, Modifier.padding(top = 16.dp), subs = s.subs)
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_copy), primary = true, modifier = Modifier.initialFocus()) {
                        if (s.plan.clashes.isEmpty()) model.copy(s, emptySet(), dataFolder) else asking = Asking(0, emptySet())
                    }
                    JoeyButton(stringResource(R.string.import_choose_another), primary = false, onClick = choose)
                }
                SetupSmall(stringResource(R.string.import_copies_only_ra))
            }
            is ImportStep.Copying -> {
                SetupHeading(stringResource(R.string.import_copying, ImportText.counts(words, s.saves, s.states)))
                ProgressLine(s.progress, Modifier.padding(top = 20.dp))
            }
            is ImportStep.Done -> {
                val total = s.saves + s.states
                SetupHeading(if (total == 0) stringResource(R.string.import_nothing_copied) else stringResource(R.string.import_copied, ImportText.counts(words, s.saves, s.states)))
                SetupBody(when {
                    s.failed > 0 -> pluralStringResource(R.plurals.import_failed_ra, s.failed, s.failed)
                    total == 0 -> stringResource(R.string.import_kept_own)
                    else -> stringResource(R.string.import_continue_from)
                })
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.import_continue), primary = true, modifier = Modifier.initialFocus(), onClick = onDone)
                    if (onFz != null) JoeyButton(stringResource(R.string.import_also_fz), primary = false, onClick = onFz)
                }
            }
        }
    }

    val found = step as? ImportStep.Found
    val a = asking
    if (found != null && a != null) {
        val clashes = found.plan.clashes
        // A new popup for each clash, so focus starts on its first option.
        key(a.index) {
            ClashPopup(clashes[a.index], a.index, clashes.size, onCancel = { asking = null }) { useTheirs, forRest ->
                val picked = clashes.drop(a.index).let { if (forRest) it else it.take(1) }.map { it.file }
                val answers = if (useTheirs) a.useTheirs + picked else a.useTheirs
                val next = a.index + picked.size
                if (next >= clashes.size) {
                    asking = null
                    model.copy(found, answers, dataFolder)
                } else asking = Asking(next, answers)
            }
        }
    }
}

private data class Asking(val index: Int, val useTheirs: Set<RaFile>)

/** "Super Mario 64 (USA) already has a save in Joey64": keep which, one clash at a time. */
@Composable
private fun ClashPopup(clash: RaClash, index: Int, total: Int, onCancel: () -> Unit, onAnswer: (useTheirs: Boolean, forRest: Boolean) -> Unit) {
    val context = LocalContext.current
    val kind = clash.file.kind
    val others = total - index - 1
    var forRest by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val h24 = DateFormat.is24HourFormat(context)
    val theirsNewer = clash.file.modified > clash.ours.modified
    val oursNewer = clash.ours.modified > clash.file.modified
    val words = rememberWords()
    JoeyDialog(onDismiss = onCancel, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        Column {
            PopupTitle(ImportText.clashTitle(words, kind, clash.file.name), ImportText.clashQuestion(words, kind, index + 1, total))
            JoeyOption(ImportText.keepOurs(words, kind), modifier = Modifier.initialFocus(),
                value = ImportText.date(words, clash.ours.modified, now, zone, h24, oursNewer)) { onAnswer(false, forRest) }
            JoeyOption(ImportText.useTheirs(words, kind),
                value = ImportText.date(words, clash.file.modified, now, zone, h24, theirsNewer)) { onAnswer(true, forRest) }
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
