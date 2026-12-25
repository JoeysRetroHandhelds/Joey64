package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.launcher.theme.ThemeChoice

/**
 * A game's file is being read from slow storage: its name and how far that is, on black, over the library (a first play's
 * check, an archive's unpacking) or the game screen (the file itself). Black in every theme, as the game's screen is.
 * [progress] null: the file's size isn't known, the name alone. Back gives the start up.
 */
@Composable
fun LoadingGame(title: String, progress: Progress?, onBack: () -> Unit) {
    JoeyDialog(onDismiss = onBack, hints = emptyList(), tapOutsideCloses = false, bare = true) {
        JoeyTheme(ThemeChoice.Oled) {
            Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.displayCutout).padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(gameName(title), style = JoeyTheme.type.pageTitle, color = JoeyTheme.colors.text, textAlign = TextAlign.Center,
                        maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 640.dp).semantics { heading() })
                    if (progress != null) ProgressLine(progress)
                }
                // Something has to hold focus so B reaches the dialog; nothing to press.
                Box(Modifier.size(1.dp).initialFocus().clearAndSetSemantics { }.pressable(rememberFocusState().first, onClick = {}))
            }
        }
    }
}
