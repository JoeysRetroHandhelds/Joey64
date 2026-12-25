package com.joeysretro.joey64.launcher.screens

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.achievements.*
import com.joeysretro.joey64.launcher.components.*
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Down held in a comment longer than the page: 0.8 of the page in this long, about the pace of a held list. */
private const val HELD_STEP_MS = 220
/** How far past a line's end a tap still counts as on its link, in pixels. */
private const val LINK_SLOP = 12f

/**
 * L2 / R2 in the comments, a page by what fits: they are of every length, so a page of so many rows ([ListPager.page])
 * went past a long one, or to a row that never came on screen. One longer than the page is read through first.
 */
private suspend fun pageComments(list: LazyListState, pager: ListPager, dir: Int, count: Int) {
    val from = pager.focused
    if (from !in 0 until count || pager.landing.pending) return
    fun start() = list.layoutInfo.viewportStartOffset
    fun end() = list.layoutInfo.viewportEndOffset
    val view = end() - start()
    list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == from && it.size > view }?.let {
        val rest = if (dir > 0) it.offset + it.size - end() else start() - it.offset
        if (rest > 1) { list.animateScrollBy(dir * minOf(rest.toFloat(), view * 0.8f)); return }
    }
    // The furthest whole one on the page that way.
    fun whole() = list.layoutInfo.visibleItemsInfo.filter { it.index < count && (it.index - from) * dir > 0 && it.offset >= start() && it.offset + it.size <= end() }
        .let { v -> if (dir > 0) v.lastOrNull() else v.firstOrNull() }?.index
    val to = whole() ?: run {
        if (from + dir !in 0 until count) return
        if (dir > 0) list.scrollToItem(from + 1) else { list.scrollToItem(from); list.scrollBy(-view.toFloat()) }
        whole() ?: (from + dir)
    }
    pager.land(to)
}

/**
 * One achievement: across the top as the list's rows show it (picture, title and description, points and unlock at the
 * right), its comments under it in the full width. It takes the list's place under the game's header, on the library's
 * page and in the pause menu's panel ([inPanel]) alike, so it says its hints and hands over its L2 / R2 ([setPager]).
 * The comments need the account's own Web API key (Settings › RetroAchievements): without one a row leads there.
 * [onWebKey] goes to that row; null in a game, which has no Settings, so the key's popup opens over this page.
 */
@Composable
internal fun AchievementPage(a: RaAchievement, now: Long, inPanel: Boolean, onHints: (List<Hint>) -> Unit, setPager: ((Int) -> Unit) -> Unit,
                             onWebKey: (() -> Unit)?) {
    val context = LocalContext.current
    val c = JoeyTheme.colors
    val user = RaBridge.account.collectAsState().value?.user.orEmpty()
    val session = RaComments.state.collectAsState().value?.takeIf { user.isNotBlank() && it.owner == user }
    var askKey by remember { mutableStateOf(false) }
    var browserError by remember { mutableStateOf(false) }
    var onComment by remember { mutableStateOf(false) }
    // The links of the comment focus is on; its choices while the list of them is up; the address being asked about.
    var links by remember { mutableStateOf(emptyList<CommentLink>()) }
    var picking by remember { mutableStateOf<List<CommentLink>?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    fun browse(url: String) {
        browserError = try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); false }
            catch (_: android.content.ActivityNotFoundException) { true }
            catch (_: SecurityException) { true }
    }
    // The comment a pop-up was opened from: focus goes back there (over a game it went to the first one).
    var from by remember { mutableIntStateOf(-1) }
    var backTo by remember { mutableIntStateOf(-1) }
    // A video opens at once; strangers write these, so any other address is shown whole first.
    fun open(link: CommentLink) = if (link.video) browse(link.url) else asking = link.url

    var credit by remember(session, a.id) { mutableStateOf<RaCredit?>(null) }
    var rows by remember(session, a.id) { mutableStateOf(emptyList<RaComment>()) }
    var next by remember(session, a.id) { mutableIntStateOf(0) }
    var loading by remember(session, a.id) { mutableStateOf(session != null && a.id > 0) }
    var error by remember(session, a.id) { mutableIntStateOf(0) }
    var tries by remember(session, a.id) { mutableIntStateOf(0) }
    LaunchedEffect(session, a.id, tries) {
        if (session == null || a.id <= 0) return@LaunchedEffect
        loading = true
        error = 0
        try {
            RaComments.all(session, a.id, next) { page ->
                rows = (rows + page.comments).distinct()
                page.next?.let { next = it }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = when ((e as? RaComments.Failure)?.status) {
                429 -> R.string.ach_detail_limit
                401, 403 -> R.string.ach_detail_key_refused
                else -> R.string.ach_detail_error
            }
        } finally { loading = false }
    }
    // Who made it: optional, so a failure says nothing. After the first comments, which matter more.
    LaunchedEffect(session, a.id, rows.isNotEmpty() || !loading) {
        if (session == null || a.id <= 0 || credit != null || (rows.isEmpty() && loading)) return@LaunchedEffect
        credit = try { RaComments.details(session, a.id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    val list = rememberLazyListState()
    val pager = remember { ListPager() }
    var reading by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope = rememberCoroutineScope()
    val hSelect = stringResource(R.string.hint_select)
    val hBack = stringResource(R.string.hint_back)
    val hOpen = links.takeIf { onComment && it.isNotEmpty() }?.let { stringResource(if (allVideos(it)) R.string.ach_detail_open_video else R.string.ach_detail_open_link) }
    LaunchedEffect(onComment, hOpen, hSelect, hBack) { onHints(if (onComment) listOfNotNull(hOpen?.let { Hint("A", it) }, Hint("B", hBack)) else listOf(Hint("A", hSelect), Hint("B", hBack))) }
    setPager { dir -> scope.launch { pageComments(list, pager, dir, rows.size) } }
    val landing = LocalFocusLanding.current
    // The key came or went: focus lands as it does when the page opens.
    LaunchedEffect(session) { backTo = -1; landing?.arm() }
    // Focus waits on the page's button and goes to the first comment as it comes, unless it was moved since.
    val firstRow = remember(session) { FocusLanding(armed = session != null) }
    val lastRow = remember(session) { FocusLanding(armed = false) }
    var lastAt by remember { mutableIntStateOf(-1) }
    var onWeb by remember { mutableStateOf(false) }
    LaunchedEffect(rows.isNotEmpty()) { if (rows.isNotEmpty() && onWeb) firstRow.arm() }
    // One height while comments come in, so the pause menu's card doesn't grow under them.
    Column(if (inPanel && session == null) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 6.dp + JoeyTheme.spacing.rowPadV)) {
            TopRow(a, now, credit, waiting = session != null)
            FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ach_detail_comments), style = JoeyTheme.type.heading, color = c.text)
                    // Only once they're all here: the site's own count has its automatic comments in it.
                    if (!loading && error == 0 && rows.isNotEmpty()) Text(stringResource(R.string.ach_detail_summary, rows.size),
                        style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.padding(start = 10.dp))
                }
                if (a.id > 0) PageChip(stringResource(R.string.ach_detail_web), null,
                    Modifier.initialFocus((session != null || user.isBlank()) && backTo !in rows.indices), onFocused = { onWeb = it; if (it) onComment = false }) {
                    browse("https://retroachievements.org/achievement/${a.id}")
                }
            }
            if (browserError) Text(stringResource(R.string.ach_detail_browser), style = JoeyTheme.type.note, color = c.textSecondary)
        }
        val keyRow = @Composable { m: Modifier ->
            JoeyRow(stringResource(R.string.ra_row_web_key), m, value = stringResource(if (session == null) R.string.ra_web_key_none else R.string.ra_web_key_set) + "  ›",
                detail = stringResource(when { session != null -> R.string.ach_detail_key_refused; onWebKey != null -> R.string.ach_detail_key_add; else -> R.string.ach_detail_key_add_game }), onFocused = { if (it) onComment = false }) {
                if (onWebKey != null) onWebKey() else askKey = true
            }
        }
        if (session == null) { if (user.isNotBlank() && a.id > 0) keyRow(Modifier.initialFocus()) }
        else LazyColumn(Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { ev ->
                // A comment longer than the list scrolls on inside itself before focus leaves it.
                val dir = when (ev.nativeKeyEvent.keyCode) { KeyEvent.KEYCODE_DPAD_DOWN -> 1; KeyEvent.KEYCODE_DPAD_UP -> -1; else -> 0 }
                val info = list.layoutInfo
                val view = info.viewportEndOffset - info.viewportStartOffset
                val at = if (dir == 0) null else info.visibleItemsInfo.firstOrNull { it.index == pager.focused }
                val held = ev.nativeKeyEvent.repeatCount > 0
                // Held faster than the pages are drawn: focus waits for its comment, or it finds its way back up from there.
                if (held && dir != 0 && at == null && pager.focused in rows.indices && onComment) return@onPreviewKeyEvent true
                // Only a longer one: any other is still on its way into view here, and focus goes on as in every list.
                val item = at?.takeIf { it.size > view }
                val rest = when { item == null -> 0
                    dir > 0 -> item.offset + item.size - info.viewportEndOffset
                    else -> info.viewportStartOffset - item.offset }
                if (rest <= 1) false else {
                    // Held, one step runs into the next at an even pace: starting over at every repeat kept it slow.
                    if (ev.type == KeyEventType.KeyDown && !(held && reading?.isActive == true)) {
                        val by = dir * minOf(rest.toFloat(), view * 0.8f)
                        reading = scope.launch { if (held) list.animateScrollBy(by, tween(HELD_STEP_MS, easing = LinearEasing)) else list.animateScrollBy(by) }
                    }
                    true
                }
            }, state = list) {
            itemsIndexed(rows) { i, row -> CommentRow(row, Modifier.landFocus(firstRow, i == 0 && onWeb).landFocus(lastRow, i == lastAt).landFocus(landing, i == backTo).pagedItem(pager, i),
                onFocused = { onComment = true; links = it }, onLink = { from = i; open(it) }, onOpen = { from = i; if (it.size == 1) open(it[0]) else picking = it }) }
            item {
                Column(Modifier.fillMaxWidth()) {
                    if (loading) Note(R.string.ach_detail_loading)
                    else if (error == R.string.ach_detail_key_refused) keyRow(Modifier.landFocus(firstRow, rows.isEmpty()))
                    else if (error != 0) {
                        Note(error)
                        JoeyRow(stringResource(R.string.ach_detail_retry), Modifier.landFocus(firstRow, rows.isEmpty()), onFocused = { if (it) onComment = false }) {
                            // This row goes away: to the last comment, or the page's button until there are any.
                            if (rows.isEmpty()) { backTo = -1; landing?.arm() } else { lastAt = rows.lastIndex; lastRow.arm() }
                            tries++
                        }
                    } else if (rows.isEmpty()) Note(R.string.ach_detail_empty)
                }
            }
        }
    }
    if (askKey) WebKeyPopup(user) { askKey = false }
    // The page's own landing, not the list's: in the pause menu both cards share a window, and a row asking for focus while
    // the pop-up is still on top is refused; the card under it lands on its marked row once it's on top again.
    val back = { if (from in rows.indices) { backTo = from; if (landing != null) landing.arm() else pager.land(from) } }
    picking?.let { l -> LinksPopup(l, onClose = { picking = null; back() }) { picking = null; if (it.video) back(); open(it) } }
    asking?.let { url -> LinkPopup(url, onClose = { asking = null; back() }) { asking = null; back(); browse(url) } }
}

private fun allVideos(links: List<CommentLink>) = links.all { it.video }

/** Which of a comment's links to open. */
@Composable
private fun LinksPopup(links: List<CommentLink>, onClose: () -> Unit, onPick: (CommentLink) -> Unit) {
    JoeyDialog(onDismiss = onClose, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        Column {
            PopupTitle(stringResource(R.string.ach_detail_links_title))
            links.forEachIndexed { i, l ->
                JoeyOption(CommentLinks.short(l.url), Modifier.initialFocus(i == 0), value = stringResource(if (l.video) R.string.ach_detail_video else R.string.ach_detail_link)) { onPick(l) }
            }
        }
    }
}

/** An address that isn't a video site's, whole, before it is opened. */
@Composable
private fun LinkPopup(url: String, onClose: () -> Unit, onOpen: () -> Unit) {
    JoeyDialog(onDismiss = onClose, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.ach_detail_not_now))), width = 440.dp) {
        Column {
            PopupTitle(stringResource(R.string.ach_detail_link_title))
            PromptText(androidx.compose.ui.text.AnnotatedString(url))
            JoeyOption(stringResource(R.string.ach_detail_open), Modifier.initialFocus()) { onOpen() }
            JoeyOption(stringResource(R.string.ach_detail_not_now)) { onClose() }
        }
    }
}

@Composable
private fun Note(text: Int) = Text(stringResource(text), style = JoeyTheme.type.note, color = JoeyTheme.colors.textSecondary,
    modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 8.dp))

/** The achievement as the list's rows show it ([AchievementRow]), its words in full. [waiting]: room for who made it, which comes later. */
@Composable
private fun TopRow(a: RaAchievement, now: Long, credit: RaCredit?, waiting: Boolean) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val tracked = !a.isUnlocked && a.progress.isNotEmpty()
    val points = @Composable { Text(stringResource(R.string.ach_detail_points, a.points), style = JoeyTheme.type.rowBold, color = c.gold) }
    val unlock = @Composable {
        val line = unlockLine(words, a, now)
        if (line != null) Text(line, style = JoeyTheme.type.small, color = c.textSecondary)
        else Text(stringResource(R.string.ach_locked), style = JoeyTheme.type.small, color = c.textSecondary)
        RaLists.rarity(words, a)?.let { Text(it, style = JoeyTheme.type.small, color = c.textDim) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Too narrow for a right side (portrait, large text): its lines go under the description.
        val wide = maxWidth >= 420.dp * LocalDensity.current.fontScale
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = if (wide) Alignment.CenterVertically else Alignment.Top) {
            AchievementBadge(a, 40.dp)
            Column(Modifier.weight(1f)) {
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(a.title, style = JoeyTheme.type.rowBold, color = c.text)
                    if (a.missable) RowTag(stringResource(R.string.ach_missable), c.tagMissable, c.tagMissableBg, R.drawable.ic_alert_triangle)
                }
                Text(a.description, style = JoeyTheme.type.small, color = c.textSecondary)
                if (tracked) ThinBar(a.percent / 100f, Modifier.padding(top = 5.dp).widthIn(max = 320.dp).fillMaxWidth())
                if (!wide) FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) { points(); unlock() }
                if (waiting || credit != null) Text(credit?.takeIf { it.author.isNotBlank() }?.let {
                    stringResource(R.string.ach_detail_author, it.author) + if (it.created.isBlank()) "" else " · " + it.created } ?: "",
                    style = JoeyTheme.type.small, color = c.textDim)
            }
            if (wide) Column(horizontalAlignment = Alignment.End) { points(); unlock() }
        }
    }
}

@Composable
private fun CommentRow(row: RaComment, modifier: Modifier, onFocused: (List<CommentLink>) -> Unit, onLink: (CommentLink) -> Unit, onOpen: (List<CommentLink>) -> Unit) {
    val c = JoeyTheme.colors
    var focused by remember { mutableStateOf(false) }
    val links = remember(row.body) { CommentLinks.find(row.body) }
    val choices = remember(links) { CommentLinks.choices(links) }
    val openLabel = if (links.isEmpty()) null else stringResource(if (allVideos(choices)) R.string.ach_detail_open_video else R.string.ach_detail_open_link)
    // A press that began on this comment: the one that opened the page ends here.
    var pressed by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()
        .then(if (focused) Modifier.border(2.dp, c.focusedName, RoundedCornerShape(10.dp)) else Modifier)
        .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused(choices) else pressed = false }
        .semantics(mergeDescendants = true) { if (openLabel != null) onClick(openLabel) { onOpen(choices); true } }
        .then(if (links.isEmpty()) Modifier else Modifier.onKeyEvent { ev ->
            when (ev.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (ev.type == KeyEventType.KeyDown) { if (ev.nativeKeyEvent.repeatCount == 0) pressed = true }
                    else if (pressed) { pressed = false; if (!ev.nativeKeyEvent.isCanceled) onOpen(choices) }
                    true
                }
                else -> false
            }
        })
        .focusable()
        .padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(row.user, Modifier.weight(1f), color = c.gold, style = JoeyTheme.type.row, fontWeight = FontWeight.Bold)
            if (links.isNotEmpty()) RowTag(stringResource(if (allVideos(choices)) R.string.ach_detail_video else R.string.ach_detail_link), c.value, c.chip)
            Text(row.date.take(10), color = c.textSecondary, style = JoeyTheme.type.small)
        }
        if (links.isEmpty()) Text(row.body, color = c.text, style = JoeyTheme.type.row)
        else {
            val text = remember(row.body, links, c.value) {
                androidx.compose.ui.text.buildAnnotatedString { append(row.body); links.forEach { addStyle(androidx.compose.ui.text.SpanStyle(color = c.value), it.start, it.end) } }
            }
            var laid by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            val tapped by rememberUpdatedState(onLink)
            // A tap on the link itself, not beside it: the rest of the comment stays for scrolling and reading.
            Text(text, Modifier.pointerInput(links) {
                detectTapGestures { p ->
                    val l = laid ?: return@detectTapGestures
                    links.firstOrNull { k -> l.getLineForVerticalPosition(p.y).let { line -> p.x <= l.getLineRight(line) + LINK_SLOP && l.getOffsetForPosition(p) in k.start..k.end } }?.let { tapped(it) }
                }
            }, color = c.text, style = JoeyTheme.type.row, onTextLayout = { laid = it })
        }
    }
}
