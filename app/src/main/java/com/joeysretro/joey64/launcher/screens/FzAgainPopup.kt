package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.library.ImportText
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.time.ZoneId

/**
 * The import-again card (approved fzagain mockup 2026-11-30, joey64-notes docs/img/fzagain.png, "approve as drawn"):
 * once, over the library, for an install whose last M64Plus FZ import ran before the import read FZ's flat layout
 * ([com.joeysretro.joey64.launcher.FzImportModel.askAgainAt]). [lastImport]: when that import ran. [onAnswer] true:
 * Choose FZ folder (the picker, then the import's pages); false: Not now or B. Either answer is the last time it shows.
 */
@Composable
fun FzAgainPopup(lastImport: Long, onAnswer: (Boolean) -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    JoeyDialog(onDismiss = { onAnswer(false) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_not_now))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.fzagain_title))
            PromptText(AnnotatedString(ImportText.fzAgain(words, ImportText.day(lastImport, ZoneId.systemDefault()))))
            Text(stringResource(R.string.import_fz_again_later), style = JoeyTheme.type.small, color = c.textDim,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 8.dp))
            JoeyOption(stringResource(R.string.fzimport_choose), modifier = Modifier.initialFocus()) { onAnswer(true) }
            JoeyOption(stringResource(R.string.fzagain_not_now)) { onAnswer(false) }
        }
    }
}
