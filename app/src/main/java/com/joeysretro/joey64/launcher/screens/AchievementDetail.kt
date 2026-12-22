package com.joeysretro.joey64.launcher.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.achievements.*
import com.joeysretro.joey64.launcher.components.*
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.CancellationException

@Composable
internal fun AchievementDetail(a: RaAchievement, game: String, now: Long, close: () -> Unit) {
    val account by RaBridge.account.collectAsState()
    val user = account?.user.orEmpty()
    val c = JoeyTheme.colors
    val words = rememberWords()
    JoeyDialog(onDismiss = close, width = 780.dp, hints = listOf(
        Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close)))) {
        key(user, a.id) {
            var session by remember { mutableStateOf(RaComments.session(user)) }
            var credit by remember(session) { mutableStateOf<RaCredit?>(null) }
            Column(Modifier.heightIn(max = 520.dp)) {
                PopupTitle(a.title, game)
                PopupRows {
                    val info = @Composable {
                        Column(Modifier.fillMaxWidth().background(c.chip, RoundedCornerShape(12.dp)).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val image = if (a.isUnlocked) a.badge else a.badgeLocked
                                if (image.isBlank()) LockTile() else Picture(badgeFile(image), 72.dp)
                                Column {
                                    Text(stringResource(R.string.ach_detail_points, a.points), style = JoeyTheme.type.heading, color = c.gold)
                                    Text(when {
                                        a.isUnlocked -> stringResource(R.string.ach_detail_unlock, RaLists.mode(words, a))
                                        a.progress.isNotEmpty() -> RaLists.progress(a)
                                        else -> stringResource(R.string.ach_locked)
                                    }, style = JoeyTheme.type.note, color = c.text)
                                    RaLists.unlockDate(words, a, now)?.let { Text(it, style = JoeyTheme.type.small, color = c.textSecondary) }
                                }
                            }
                            Text(a.description, style = JoeyTheme.type.row, color = c.text)
                            if (a.missable) Text(stringResource(R.string.ach_missable), color = c.gold, style = JoeyTheme.type.note)
                            RaLists.rarity(words, a)?.let { Text(it, color = c.textSecondary, style = JoeyTheme.type.note) }
                            credit?.let {
                                if (it.author.isNotBlank()) Text(stringResource(R.string.ach_detail_author, it.author) +
                                    if (it.created.isBlank()) "" else " · " + it.created, color = c.textSecondary, style = JoeyTheme.type.small)
                            }
                        }
                    }
                    val comments = @Composable {
                        CommentPanel(a.id, user, session, { session = it }, { credit = it })
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= 560.dp) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.weight(0.43f)) { info() }
                            Box(Modifier.weight(0.57f)) { comments() }
                        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { info(); comments() }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentPanel(id: Int, user: String, session: RaComments.Session?,
                         change: (RaComments.Session?) -> Unit, credit: (RaCredit) -> Unit) {
    val c = JoeyTheme.colors
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var entering by remember { mutableStateOf(false) }
    var browserError by remember { mutableStateOf(false) }
    var rows by remember(session) { mutableStateOf(emptyList<RaComment>()) }
    var offset by remember(session) { mutableIntStateOf(0) }
    var retry by remember(session) { mutableIntStateOf(0) }
    var page by remember(session) { mutableStateOf<RaPage?>(null) }
    var error by remember(session) { mutableIntStateOf(0) }
    var busy by remember(session) { mutableStateOf(session != null) }
    // The row pressed goes away while comments load, so focus lands on what the press brought: the first new comment,
    // else Retry, else the row left. Without it A pressed whatever row Android picked (View on RetroAchievements).
    val land = remember { FocusLanding(armed = session != null) }
    var landAt by remember { mutableIntStateOf(0) }
    fun landOn(comment: Int) { landAt = comment; land.arm() }
    LaunchedEffect(session, offset, retry) {
        if (session == null || id <= 0) return@LaunchedEffect
        busy = true
        error = 0
        try {
            val result = RaComments.page(session, id, offset)
            rows = (rows + result.comments).distinct()
            page = result
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = if ((e as? RaComments.Failure)?.status == 429) R.string.ach_detail_limit else R.string.ach_detail_error
        } finally { busy = false }
        if (error == 0 && offset == 0) {
            try { credit(RaComments.details(session, id)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Credits are optional. Keep comments usable. */ }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.ach_detail_comments), style = JoeyTheme.type.heading, color = c.text)
        if (session == null && user.isNotBlank() && id > 0) {
            if (!entering) JoeyRow(stringResource(R.string.ach_detail_connect), Modifier.initialFocus().landFocus(land)) { entering = true }
            else {
                // First: the on-screen keyboard covers whatever is lower on a 4:3 screen.
                ControllerTextField(draft, { if (it.length <= 128) draft = it.trim() },
                    stringResource(R.string.ach_detail_key), Modifier.initialFocus(), isPassword = true, startTyping = true)
                Text(stringResource(R.string.ach_detail_help), style = JoeyTheme.type.note, color = c.textSecondary)
                JoeyRow(stringResource(R.string.ach_detail_load), enabled = RaComments.valid(draft)) {
                    if (RaComments.valid(draft)) {
                        landOn(0)
                        change(RaComments.connect(user, draft))
                        draft = ""
                        entering = false
                    }
                }
            }
        }
        if (session != null) {
            page?.let { p ->
                if (p.total == 0) Text(stringResource(R.string.ach_detail_empty), style = JoeyTheme.type.note, color = c.textSecondary)
                else {
                    Text(stringResource(R.string.ach_detail_summary, rows.size, p.total), style = JoeyTheme.type.small, color = c.textSecondary)
                }
            }
            rows.forEachIndexed { i, row ->
                var focused by remember(session, row) { mutableStateOf(false) }
                val shape = RoundedCornerShape(10.dp)
                Column(
                    Modifier.fillMaxWidth()
                        .then(if (focused) Modifier.border(2.dp, c.gold, shape) else Modifier)
                        .initialFocus(i == 0)
                        .landFocus(land, i == landAt)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics(mergeDescendants = true) {}
                        .focusable()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.user, Modifier.weight(1f), color = c.gold, style = JoeyTheme.type.row, fontWeight = FontWeight.Bold)
                        Text(row.date.take(10), color = c.textSecondary, style = JoeyTheme.type.small)
                    }
                    Text(row.body, color = c.text, style = JoeyTheme.type.row)
                }
            }
            if (busy) Text(stringResource(R.string.ach_detail_loading), style = JoeyTheme.type.note, color = c.textSecondary)
            else if (error != 0) {
                Text(stringResource(error), style = JoeyTheme.type.note, color = c.textSecondary)
                JoeyRow(stringResource(R.string.ach_detail_retry), Modifier.initialFocus(rows.isEmpty()).landFocus(land)) {
                    landOn(rows.size)
                    busy = true
                    retry++
                }
            } else page?.next?.let { next ->
                JoeyRow(stringResource(R.string.ach_detail_more)) {
                    landOn(rows.size)
                    busy = true
                    offset = next
                }
            }
            JoeyRow(stringResource(R.string.ach_detail_forget),
                Modifier.landFocus(land, !busy && error == 0 && landAt >= rows.size)) {
                landOn(0)
                RaComments.clear()
                change(null)
            }
        }
        if (id > 0) JoeyRow(stringResource(R.string.ach_detail_web), Modifier.initialFocus(user.isBlank() || (session != null && !busy && error == 0 && rows.isEmpty()))) {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://retroachievements.org/achievement/$id"))) }
            catch (_: android.content.ActivityNotFoundException) { browserError = true }
            catch (_: SecurityException) { browserError = true }
        }
        if (browserError) Text(stringResource(R.string.ach_detail_browser), style = JoeyTheme.type.note, color = c.textSecondary)
    }
}
