package com.joeysretro.joey64.launcher.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.SaveFormat
import com.joeysretro.joey64.launcher.storage.SaveFormatWork
import com.joeysretro.joey64.launcher.storage.SaveFormats
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Save format and Save a copy as (save format mockup 2026-12-25), for Settings › Saves and a game's Saves page. */
internal val SaveFormat.label get() = if (this == SaveFormat.Rmg) R.string.save_format_rmg else R.string.save_format_ra
private val SaveFormat.detail get() = if (this == SaveFormat.Rmg) R.string.save_format_rmg_detail else R.string.save_format_ra_detail
/** The name a save has in this format, for one game everybody knows. */
internal val SaveFormat.example get() = if (this == SaveFormat.Rmg) "Paper Mario (U) [!]-A722F816.fla" else "Paper Mario (USA).srm"

/** Why a file stays: the panel's short words. */
internal fun leftLine(words: Words, l: SaveFormatWork.Left): String = words.get(when (l.why) {
    SaveFormatWork.Why.NotInLibrary -> R.string.save_format_left_library
    SaveFormatWork.Why.SameRom -> R.string.save_format_left_same
    SaveFormatWork.Why.OtherSize -> R.string.save_format_left_size
}, l.file)

private const val NAMED = 3
/** The first few of [all], then how many more. */
internal fun named(words: Words, all: List<String>): String =
    (all.take(NAMED) + listOfNotNull((all.size - NAMED).takeIf { it > 0 }?.let { words.plural(R.plurals.save_format_more, it, it) })).joinToString("\n")

/** A2: which format. */
@Composable
internal fun SaveFormatPopup(now: SaveFormat, onDismiss: () -> Unit, onPick: (SaveFormat) -> Unit) =
    ChoiceList(stringResource(R.string.save_format_row), SaveFormat.entries.map { Triple(stringResource(it.label), stringResource(it.detail), it == now) },
        onDismiss, sub = stringResource(R.string.save_format_popup_note)) { onPick(SaveFormat.entries[it]) }

/** A3: what changes and what can't, before anything does. */
@Composable
internal fun ChangeFormatPopup(to: SaveFormat, plan: SaveFormatWork.Survey, onDismiss: () -> Unit, onConvert: () -> Unit) {
    val words = rememberWords()
    val n = plan.names.size
    val from = SaveFormat.entries.first { it != to }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.save_format_change_title, words.get(to.label)),
                words.plural(R.plurals.save_format_change_sub, n, n, words.get(from.label)))
            InfoLine(words.get(R.string.save_format_can), words.plural(R.plurals.save_format_games, n, n))
            if (plan.left.isNotEmpty()) InfoLine(words.get(R.string.save_format_cant), words.plural(R.plurals.save_format_files, plan.left.size, plan.left.size),
                named(words, plan.left.map { l -> if (l.why == SaveFormatWork.Why.NotInLibrary) words.get(R.string.save_format_cant_library, l.file) else leftLine(words, l) }))
            PopupDivider()
            JoeyRow(words.plural(R.plurals.save_format_convert, n, n), Modifier.initialFocus(), onClick = onConvert)
            JoeyRow(words.get(R.string.hint_cancel), onClick = onDismiss)
        }
    }
}

/** A line of a popup that only says something: no focus stop. */
@Composable
private fun InfoLine(label: String, value: String, detail: String? = null) {
    val c = JoeyTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = JoeyTheme.type.row, color = c.text)
            if (detail != null) Text(detail, style = JoeyTheme.type.note, color = c.textDim)
        }
        Text(value, style = JoeyTheme.type.note, color = c.textDim, modifier = Modifier.padding(start = 12.dp))
    }
}

/** What came of a copy: the row's value or the pop-up's line. */
internal fun copiedText(words: Words, s: SaveFormats.State): String = when (s) {
    is SaveFormats.State.Copied -> {
        val out = s.left.size + s.done.failed.size
        if (out > 0) words.get(R.string.save_copy_done_part, s.done.names.size, out)
        else if (s.done.names.isEmpty() && s.done.kept.isNotEmpty()) words.get(R.string.save_copy_done_none)
        else words.plural(R.plurals.save_copy_done, s.done.names.size, s.done.names.size)
    }
    else -> words.get(R.string.save_copy_failed)
}

/**
 * B2 and B3: the format, Android's folder picker, and what to do with the saves that are there already. [only]: this game's
 * save alone. [onSay] gets what's going on where no popup shows it, and whether it's still working; the copy itself runs in
 * [SaveFormats], whose state says how it went.
 */
@Composable
internal fun SaveCopyFlow(only: String?, onSay: (String?, Boolean) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    val landing = LocalFocusLanding.current
    val scope = rememberCoroutineScope()
    var names by remember { mutableStateOf<List<String>?>(null) }
    var format by rememberSaveable { mutableStateOf<SaveFormat?>(null) }
    var plan by remember { mutableStateOf<Pair<SaveFormatWork.CopyPlan, String>?>(null) }

    suspend fun saves(): List<String> = names ?: withContext(Dispatchers.IO) { SaveFormats.saved(context, only) }.also { names = it }
    fun go(p: SaveFormatWork.CopyPlan, replace: Boolean) { onSay(null, false); SaveFormats.copy(context, p, replace); onClose() }

    LaunchedEffect(Unit) {
        // Back from the picker after Android closed this screen under it: the pick below carries on.
        if (format != null) return@LaunchedEffect
        onSay(words.get(R.string.save_format_looking), true)
        val found = try { saves() } catch (e: Exception) { JLog.e("Joey64SaveFormat", "can't look for saves to copy: $e"); null }
        onSay(if (found == null) words.get(R.string.save_copy_failed) else if (found.isEmpty()) words.get(R.string.save_copy_no_saves) else null, false)
        if (found.isNullOrEmpty()) onClose()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        landing?.arm()
        val f = format
        if (tree != null) rememberPicked(context, PickedFolder.SaveCopy, tree)
        if (tree == null || f == null) { onClose(); return@rememberLauncherForActivityResult }
        onSay(words.get(R.string.save_format_looking), true)
        scope.launch {
            val p = try {
                val all = saves()
                withContext(Dispatchers.IO) { SaveFormats.copyPlan(context, all, f, tree) to try { FolderNames.of(context, tree).let { it.folders.lastOrNull() ?: it.place } } catch (_: Exception) { "" } }
            } catch (e: Exception) { JLog.e("Joey64SaveFormat", "can't read the picked folder: $e"); null }
            when {
                p == null -> { onSay(words.get(R.string.save_copy_failed), false); onClose() }
                p.first.there.isEmpty() -> go(p.first, replace = false)
                else -> { onSay(null, false); plan = p }
            }
        }
    }

    val hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))
    val ready = plan
    val all = names
    if (ready != null) JoeyDialog(onDismiss = onClose, hints = hints, width = 470.dp) {
        val (p, folder) = ready
        val there = p.there.size
        val other = p.names.size - there
        Column {
            PopupTitle(words.plural(R.plurals.save_copy_there, there, there),
                if (other > 0) words.plural(R.plurals.save_copy_there_sub, other, folder, other) else words.get(R.string.save_copy_there_sub_all, folder))
            JoeyRow(words.get(R.string.save_copy_keep), Modifier.initialFocus()) { go(p, replace = false) }
            JoeyRow(words.get(R.string.save_copy_replace), detail = words.get(R.string.save_copy_replace_detail)) { go(p, replace = true) }
            JoeyRow(words.get(R.string.hint_cancel), onClick = onClose)
        }
    } else if (format == null && !all.isNullOrEmpty()) JoeyDialog(onDismiss = onClose, hints = hints, width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.save_copy_row), if (only == null) words.plural(R.plurals.save_copy_count, all.size, all.size) else null)
            for ((i, f) in listOf(SaveFormat.Rmg, SaveFormat.RetroArch).withIndex())
                JoeyRow(words.get(f.label), Modifier.initialFocus(i == 0), value = words.get(R.string.saves_value_opens), detail = words.get(f.detail)) { format = f; pick.launch(pickerStart(context, PickedFolder.SaveCopy)) }
        }
    }
}
