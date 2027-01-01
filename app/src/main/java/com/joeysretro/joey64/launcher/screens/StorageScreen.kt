package com.joeysretro.joey64.launcher.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.ListPanel
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PanelChoice
import com.joeysretro.joey64.launcher.components.PanelInfo
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import com.joeysretro.joey64.launcher.components.rememberListPanel
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.saves.StorageUse
import com.joeysretro.joey64.saves.StorageUse.Kind
import com.joeysretro.joey64.video.TexPacks
import kotlinx.coroutines.launch

/** "3.1 GB", "412 MB", "0 MB"; something under a MB is 1 MB. */
internal fun storageSize(bytes: Long): String = if (bytes <= 0) "0 MB" else TexPacks.sizeLabel(maxOf(1L shl 20, bytes))

private fun label(k: Kind) = when (k) {
    Kind.TexturePacks -> R.string.video_row_texture_packs
    Kind.States -> R.string.storage_states
    Kind.Screenshots -> R.string.shots_title
    Kind.BoxArt -> R.string.storage_box_art
    Kind.Shaders -> R.string.storage_shaders
    Kind.Badges -> R.string.storage_badges
    Kind.Backups -> R.string.storage_backups
    Kind.Saves -> R.string.storage_saves
    Kind.Other -> R.string.storage_other
}

private fun help(k: Kind) = when (k) {
    Kind.TexturePacks -> R.string.storage_texture_packs_help
    Kind.States -> R.string.storage_states_help
    Kind.Screenshots -> R.string.storage_screenshots_help
    Kind.BoxArt -> R.string.storage_box_art_help
    Kind.Shaders -> R.string.storage_shaders_help
    Kind.Badges -> R.string.storage_badges_help
    Kind.Backups -> R.string.storage_backups_help
    Kind.Saves -> R.string.storage_saves_help
    Kind.Other -> R.string.storage_other_help
}

/** The panel's lines: the three biggest, then the rest as one ("38 more games"). */
internal fun storageLines(parts: List<Pair<String, Long>>, words: Words): List<Pair<String, String>> {
    val top = if (parts.size <= 4) parts else parts.take(3)
    val rest = parts.drop(top.size)
    val rows = if (rest.isEmpty()) top else top +
        (words.plural(R.plurals.storage_more_games, rest.size, rest.size) to rest.sumOf { it.second })
    // The total drops the fractional MB only once. Give those whole MB to the largest
    // remainders, keeping the order and never showing a nonempty game as zero.
    val total = rows.sumOf { it.second }
    val mb = 1L shl 20
    val sizes = rows.map { (it.second / mb).coerceAtLeast(if (it.second > 0) 1L else 0L) }.toMutableList()
    if (total < 1L shl 30) {
        var remaining = total / mb - sizes.sum()
        val order = rows.indices.sortedByDescending { rows[it].second % mb }
        for (i in order) {
            if (remaining <= 0) break
            if (rows[i].second >= mb) { sizes[i]++; remaining-- }
        }
        for (i in order.asReversed()) {
            if (remaining >= 0) break
            val take = minOf(-remaining, (sizes[i] - 1).coerceAtLeast(0))
            sizes[i] -= take
            remaining += take
        }
    }
    return rows.mapIndexed { i, (name, bytes) -> name to storageSize(if (total < 1L shl 30) sizes[i] * mb else bytes) }
}

/**
 * Settings › Saves › Storage (storage mockup 2026-12-26): the kinds, the biggest first, with a panel on what each is. Nothing of
 * the player's own can be deleted here; Texture packs opens the page that manages them, and Prepared shaders can be cleared.
 * The order is settled when the count is whole, so rows don't move under the focus while it goes on.
 */
@Composable
fun StorageScreen(startOn: Kind?, onHints: (List<Hint>) -> Unit, onTexturePacks: () -> Unit,
                  /** Another of Settings' tabs, or Saves itself. */ onTab: (SettingsTab) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    val landing = LocalFocusLanding.current
    val scope = rememberCoroutineScope()
    val use by StorageUse.use.collectAsStateWithLifecycle()
    var focused by remember { mutableStateOf(startOn) }
    var asking by remember { mutableStateOf(false) }
    // The bytes the last Clear freed; null before one.
    var cleared by remember { mutableStateOf<Long?>(null) }
    var refused by remember { mutableStateOf<StorageUse.Clear?>(null) }
    LaunchedEffect(Unit) { StorageUse.count(context); landing?.arm() }
    BackHandler { onClose() }
    // The tabs' keys, as on every other page of Settings.
    val toTab by rememberUpdatedState(onTab)
    DisposableEffect(Unit) {
        val tabs = SettingsTab.entries
        val handler: (Control) -> Boolean = { ctl ->
            when (ctl) {
                Control.TabPrev, Control.PagePrev -> { toTab(tabs[SettingsTab.Saves.ordinal - 1]); true }
                Control.TabNext, Control.PageNext -> { toTab(tabs[SettingsTab.Saves.ordinal + 1]); true }
                else -> false
            }
        }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    var onTabs by remember { mutableStateOf(false) }
    var focusedTab by remember { mutableIntStateOf(SettingsTab.Saves.ordinal) }

    val order = remember(use?.done) { use?.let { u -> Kind.entries.sortedByDescending { if (it == Kind.Other) -1L else u.sizes[it] ?: 0L } } ?: Kind.entries }
    val at = focused ?: order.first()
    val panel = rememberListPanel()
    var details by remember { mutableStateOf<Kind?>(null) }
    val title = words.get(label(at))
    val refusal = when (refused) {
        StorageUse.Clear.InPlay -> words.get(R.string.saves_move_in_play)
        StorageUse.Clear.Preparing -> words.get(R.string.storage_preparing)
        else -> null
    }
    val text = when {
        at == Kind.Shaders && refusal != null && !panel.isWide -> refusal
        use?.incomplete == true -> words.get(R.string.storage_count_incomplete)
        else -> words.get(help(at))
    }
    fun canRead(k: Kind) = !panel.isWide && k != Kind.TexturePacks && k != Kind.Shaders && !use?.parts?.get(k).isNullOrEmpty()
    val size = use?.sizes?.get(Kind.Shaders) ?: 0L
    val info = when {
        at != Kind.Shaders -> PanelInfo(title, text, lines = storageLines(use?.parts?.get(at).orEmpty(), words))
        cleared != null -> PanelInfo(title, text, lines = listOf(words.get(R.string.storage_cleared) to storageSize(cleared!!)))
        size == 0L -> PanelInfo(title, text)
        else -> PanelInfo(title, text, listOf(PanelChoice(words.get(R.string.storage_clear), refusal ?: words.get(R.string.storage_clear_detail), detailWarn = refused != null))) { asking = true }
    }
    val back = Hint("B", stringResource(R.string.hint_back))
    val hints = when (at) {
        Kind.TexturePacks -> listOf(Hint("A", stringResource(R.string.hint_open)), back)
        Kind.Shaders -> if (info.choices.isNotEmpty()) listOf(Hint("A", stringResource(R.string.hint_select)), back) else listOf(back)
        else -> if (canRead(at)) listOf(Hint("A", stringResource(R.string.hint_open)), back) else listOf(back)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = JoeyTheme.spacing.margin).padding(top = 2.dp, bottom = 8.dp)) {
        SettingsTabs(SettingsTab.entries.map { stringResource(it.label) }, SettingsTab.Saves.ordinal, onFocused = { onTabs = it }, onTabFocused = { focusedTab = it }) { onTab(SettingsTab.entries[it]) }
        PageHeading(stringResource(R.string.storage_title))
        val tabInfo = SettingsTab.entries[focusedTab].let { PanelInfo(stringResource(it.label), stringResource(R.string.settings_help_and_tab_row, stringResource(it.help), stringResource(TAB_ROW_HELP))) }
        ListPanel(panel, if (onTabs) tabInfo else info, if (onTabs) listOf(Hint("A", stringResource(R.string.hint_open)), back) else hints, onHints, Modifier.weight(1f)) {
            for (k in order) androidx.compose.runtime.key(k) {
                val bytes = use?.sizes?.get(k)
                val value = if (bytes == null) "" else storageSize(bytes)
                JoeyRow(words.get(label(k)), Modifier.initialFocus(k == at), value = if (k == Kind.TexturePacks) words.get(R.string.saves_value_more, value).trim() else if (canRead(k)) "$value  ▾" else value,
                    sideways = true, choices = k == Kind.Shaders && size > 0, onFocused = { if (it) { focused = k; if (k != Kind.Shaders) { refused = null } } }) {
                    if (k == Kind.TexturePacks) onTexturePacks()
                    else if (canRead(k)) details = k
                    else if (k == Kind.Shaders && info.pickable && !panel.enter()) asking = true
                }
            }
        }
    }
    details?.let { k ->
        val lines = storageLines(use?.parts?.get(k).orEmpty(), words)
        if (lines.isNotEmpty()) ReadListPopup(words.get(label(k)), lines) { details = null }
        else LaunchedEffect(k) { details = null }
    }
    if (asking) JoeyDialog(onDismiss = { asking = false }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 460.dp) {
        Column {
            PopupTitle(stringResource(R.string.storage_clear_title), stringResource(R.string.storage_clear_sub, storageSize(size)))
            JoeyOption(stringResource(R.string.storage_keep), Modifier.initialFocus()) { asking = false }
            JoeyOption(stringResource(R.string.storage_clear)) {
                asking = false
                scope.launch {
                    val (how, freed) = StorageUse.clearShaders(context)
                    if (how == StorageUse.Clear.Done) { cleared = freed; refused = null } else refused = how
                    if (how == StorageUse.Clear.Done) { panel.leave(); landing?.arm() }
                }
            }
        }
    }
}
