package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.DeviceNote
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PanelChoice
import com.joeysretro.joey64.launcher.components.PanelInfo
import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.video.Interpolation
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Settings › Video's three interpolation rows (menu-draft drawing 2026-12-22): what each row shows, when it's
 * greyed and its panel. The rows themselves are on VideoTab, under 60 fps. [fpsName] is the 60 fps row's name here.
 */
internal class InterpolationPanel(private val words: Words, private val v: VideoSettings, private val st: Interpolation.State,
                         private val fpsName: String, private val addedAt: Long, private val badFile: Boolean) {
    private val pick = v[VideoKey.Interp]
    private val ls = pick == Interpolation.LS

    /** With the 60 fps setting on and 60 picked nothing runs, but the rows stay open: 120 can be picked. */
    private val open = st.off == null || st.fps120

    /** Our engine beside the 60 fps setting: what it can do to the game (text 2026-12-23). */
    val note: String? = words.get(R.string.video_interp_note_fps).takeIf { open && st.fps && cant(VideoKey.Interp, Interpolation.OWN) == null && pick == Interpolation.OWN }

    fun enabled(row: String): Boolean = when (row) {
        "interp" -> open
        "interpto" -> open && pick != "off" && pick !in st.notHere && !(ls && !st.lsRuns)
        else -> st.off == null && ls
    }

    fun value(row: String): String = when (row) {
        "interp" -> when {
            st.off != null && !(st.fps120 && pick == "off") -> words.get(st.off.value, fpsName)
            ls && !st.lsRuns -> words.get(R.string.video_interp_ls_driver)
            pick in st.notHere -> words.get(R.string.video_interp_not_here, VideoChoices.label(words, VideoKey.Interp, pick))
            ls && !st.lsFile -> words.get(R.string.video_interp_ls_no_file)
            else -> VideoChoices.label(words, VideoKey.Interp, pick)
        }
        "interpto" -> st.target.toString()
        else -> words.get(when { st.lsFile -> R.string.video_ls_file_added; enabled(row) -> R.string.video_ls_file_choose; else -> R.string.video_ls_file_none }) + " ›"
    }

    /** A's hint; null on a greyed row. */
    fun hint(row: String): Int? = when {
        !enabled(row) -> null
        row != "lsfile" -> R.string.hint_change
        st.lsFile -> R.string.hint_open
        else -> R.string.video_hint_choose
    }

    fun help(row: String): String = when (row) {
        "interp" -> st.off?.takeIf { !open }?.let { words.get(it.help, fpsName) } ?: words.get(R.string.video_help_interp, words.get(R.string.video_interp_delay))
        "interpto" -> words.get(R.string.video_help_interp_to)
        else -> if (st.lsFile) words.get(R.string.video_ls_file_line, day(words, addedAt)) else words.get(R.string.video_help_ls_file)
    }

    /** [help]: the row's help as the tab says it (a game's own row names Global's value first). */
    fun panel(row: String, title: String, help: String, onSet: (VideoKey, String) -> Unit, onChoose: () -> Unit, onRemove: () -> Unit): PanelInfo {
        if (!enabled(row)) return PanelInfo(title, help(row))
        if (row == "lsfile") return PanelInfo(title, help(row),
            if (st.lsFile) listOf(PanelChoice(words.get(R.string.video_ls_file_another)),
                PanelChoice(words.get(R.string.video_ls_file_remove), words.get(R.string.video_ls_file_remove_detail)))
            else listOf(PanelChoice(words.get(R.string.video_ls_file_choose_long))),
            bottom = if (badFile) { { BadFile() } } else null) { i -> if (i == 0) onChoose() else onRemove() }
        val key = if (row == "interp") VideoKey.Interp else VideoKey.InterpTo
        val now = if (row == "interp") pick else st.target.toString()
        val choices = VideoChoices.of(key)
        val cant = choices.map { cant(key, it.value) }
        return PanelInfo(title, help, note = note.takeIf { row == "interp" }, choices = choices.mapIndexed { i, ch ->
            PanelChoice(ch.label(words), cant[i] ?: ch.detail(words), ch.value == now, enabled = cant[i] == null, detailMaxLines = Int.MAX_VALUE)
        }) { i -> if (cant[i] == null) onSet(key, choices[i].value) }
    }

    /** Why a choice can't be picked; null when it can. */
    fun cant(key: VideoKey, value: String): String? = when {
        // With the 60 fps setting on only 120 runs: what would end that isn't offered.
        st.fps && (value == "60" || (value == Interpolation.OWN && Interpolation.OWN_120 in st.notHere)) -> words.get(R.string.video_interp_off_fps, fpsName)
        key == VideoKey.Interp && value == Interpolation.LS && !st.lsRuns -> words.get(R.string.video_interp_ls_driver)
        key == VideoKey.Interp && value in st.notHere -> words.get(R.string.video_interp_not_here_why)
        key == VideoKey.InterpTo && value == "120" -> st.no120?.let { words.get(it.text) }
        else -> null
    }

    companion object {
        val ROWS = setOf("interp", "interpto", "lsfile")

        fun day(words: Words, at: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String =
            if (Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == today) words.get(R.string.video_ls_file_today)
            else java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(at))
    }
}

@Composable
private fun BadFile() = Text(stringResource(R.string.video_ls_file_bad), style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim,
    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 8.dp))

/** A narrow screen has no panel: a row's [info] as a popup. [onDismiss] also follows a pick. */
@Composable
fun InterpolationPopup(info: PanelInfo, onDismiss: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(info.title, info.help)
            PopupRows {
                info.note?.let { DeviceNote(it) }
                val land = info.choices.indexOfFirst { it.on && it.enabled }.takeIf { it >= 0 } ?: info.choices.indexOfFirst { it.enabled }
                for ((i, ch) in info.choices.withIndex())
                    JoeyRow(ch.label, Modifier.initialFocus(i == land), detail = ch.detail, detailMaxLines = Int.MAX_VALUE, enabled = ch.enabled,
                        trailing = if (ch.on) { _ -> PickerTick() } else null) { if (ch.enabled) { onDismiss(); info.onPick?.invoke(i) } }
                info.bottom?.invoke()
            }
        }
    }
}
