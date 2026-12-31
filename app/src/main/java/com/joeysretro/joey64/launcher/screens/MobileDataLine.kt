package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** "This connection is limited. This uses about [mb] MB of it.", in a question about a download; without a size, the first half. */
@Composable
internal fun MobileDataLine(mb: Int) = Text(buildAnnotatedString {
    withStyle(SpanStyle(color = JoeyTheme.colors.value, fontWeight = FontWeight.Bold)) { append(stringResource(R.string.slangpack_mobile)) }
    if (mb > 0) append(" " + stringResource(R.string.slangpack_mobile_text, mb))
}, style = JoeyTheme.type.small, color = JoeyTheme.colors.text,
    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp).fillMaxWidth().background(JoeyTheme.colors.chip, RoundedCornerShape(8.dp))
        .padding(horizontal = 10.dp, vertical = 8.dp))
