package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.joeysretro.joey64.achievements.OfflineGame
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.achievements.AchFilter
import com.joeysretro.joey64.achievements.AchSort
import com.joeysretro.joey64.achievements.GameFilter
import com.joeysretro.joey64.achievements.GameSort
import com.joeysretro.joey64.achievements.RaAchievement
import com.joeysretro.joey64.achievements.RaBadges
import com.joeysretro.joey64.achievements.RaBridge
import com.joeysretro.joey64.achievements.RaGame
import com.joeysretro.joey64.achievements.RaLists
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.IconRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PageChip
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.RowTag
import com.joeysretro.joey64.launcher.components.ThinBar
import com.joeysretro.joey64.launcher.components.heldWaits
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rememberBadge
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.ingame.SlotDates
import com.joeysretro.joey64.launcher.ingame.boldParts
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.joeysretro.joey64.launcher.components.ListPager
import com.joeysretro.joey64.launcher.components.pagedItem
import org.json.JSONObject
import java.io.File

/**
 * Achievements (plan, Phase 7; mockups ach_dp.html, ach2.html filters, ach3.html rows,
 * 2026-11-04): the rail's page lists the games with achievements, a game's page lists its
 * achievements. Both share one header (picture, title, the line under it, the Show chip) and one
 * row ([IconRow]). Outside a game they read the progress cache ([com.joeysretro.joey64.achievements.RaCache]):
 * the game's set as it was the last time it ran. In a game the pause menu opens the game's page
 * as a panel ([InGameAchievements]) with rc_client's live list.
 */

/** A game whose achievements page is open: the library's game id and name. */
data class AchievementsGame(val gameId: Long, val title: String)

/** The rail's Achievements: the games list, and a game's page in its place (B goes back to the list). */
@Composable
fun AchievementsScreen(onHints: (List<Hint>) -> Unit, back: AchievementsBack, onWebKey: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val profile = RaBridge.account.collectAsState().value?.user
    val returning = remember { back.take() }
    var open by remember { mutableStateOf(returning?.game) }
    var lastOpen by remember { mutableStateOf<Long?>(null) }
    // The picked game's page takes the list's place once it's read, and the list's own games and scroll stay here, so
    // neither way shows an empty page in between (0.16 s and 0.07 s on the RG 47G1).
    var opening by remember { mutableStateOf<AchievementsGame?>(null) }
    var first by remember { mutableStateOf<GamePage?>(null) }
    val games = remember(profile) { mutableStateOf<List<RaGame>?>(null) }
    val gamesState = rememberLazyListState()
    val landing = LocalFocusLanding.current
    LaunchedEffect(opening) {
        val g = opening ?: return@LaunchedEffect
        first = loadGame(context, g, profile, refresh = true)
        landing?.arm()
        open = g
        opening = null
    }
    // The games list's Show and Sort, kept here so they outlast a visit to a game's page (Thor 2026-11-12: Name was
    // back to Recently played after B from a game; the list is made again when it comes back).
    val filter = remember { mutableStateOf(returning?.gameFilter ?: GameFilter.All) }
    val sort = remember { mutableStateOf(returning?.gameSort ?: GameSort.RecentlyPlayed) }
    val o = open
    if (o != null) androidx.compose.runtime.key(o) {
        GameAchievementsScreen(o, onHints, first = first, start = returning.takeIf { first == null },
            onWebKey = { spot -> back.keep(spot.copy(game = o, gameFilter = filter.value, gameSort = sort.value)); onWebKey() }) {
            lastOpen = o.gameId; landing?.arm(); open = null
        }
    } else GamesList(onHints, onClose, focusGame = lastOpen, filterState = filter, sortState = sort, gamesIn = games, gamesState = gamesState) { if (opening == null) opening = it }
}

/** Where Achievements was when its Web API key row opened Settings, so B there comes back to the same achievement. */
internal data class AchievementsSpot(
    val game: AchievementsGame?, val id: Int, val filter: AchFilter, val sort: AchSort,
    val gameFilter: GameFilter = GameFilter.All, val gameSort: GameSort = GameSort.RecentlyPlayed,
    val page: GamePage? = null,
)

/** The launcher's: kept while Settings is up, taken once by the page that comes back. */
class AchievementsBack {
    private var spot: AchievementsSpot? = null
    internal fun keep(s: AchievementsSpot) { spot = s }
    fun drop() { spot = null }
    internal fun take(): AchievementsSpot? = spot.also { spot = null }
}

/** A game's list as it's shown, with the Offline ready line that goes with it: both change in one frame. */
internal data class GamePage(val user: String?, val data: GameData, val offline: OfflineGame.Badge?)

/** [game]'s kept achievements for [user]; [refresh]: whether it's ready for offline is worked out first. */
private suspend fun loadGame(context: android.content.Context, game: AchievementsGame, user: String?, refresh: Boolean): GamePage = withContext(Dispatchers.IO) {
    if (refresh && user != null) RaBridge.refreshReadiness(game.gameId)
    val offline = OfflineGame.badge.value?.takeIf { it.libraryId == game.gameId && it.user.equals(user, true) }
    val local = offline?.let { OfflineGame.display(it) }
    val row = local?.let { Triple(it.first, it.second, System.currentTimeMillis()) }
        ?: RaBridge.debugCache?.get(game.gameId)?.let { Triple(it.first, it.second, System.currentTimeMillis() - 3_600_000) }
        ?: LibraryDb.get(context).achievementsOf(game.gameId)
    val shown = row?.let { RaBridge.withWaiting(it.first, it.second) }
    GamePage(user, if (row == null || shown == null) GameData(null, emptyList(), 0L)
        else GameData(RaGame.parse(game.gameId, JSONObject(shown.first), 0L),
            RaAchievement.forSetting(RaAchievement.parseList(shown.second), com.joeysretro.joey64.achievements.RaSettings.current(context).unofficial), row.third), offline)
}

/** A game's page in the launcher (from the games list, or a game's options › Achievements). */
@Composable
internal fun GameAchievementsScreen(game: AchievementsGame, onHints: (List<Hint>) -> Unit, first: GamePage? = null, start: AchievementsSpot? = null,
                                    onWebKey: (AchievementsSpot) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val profile = RaBridge.account.collectAsState().value?.user
    val localRevision = RaBridge.localRevision.collectAsState().value
    // An unlock sent (or refused), and a look-up's answer: the page takes them while it's open.
    val sent = com.joeysretro.joey64.achievements.RaUnlockQueue.changes.collectAsState().value
    val answered = RaBridge.progress.collectAsState().value
    val offline = com.joeysretro.joey64.achievements.OfflineGame.badge.collectAsState().value?.takeIf {
        it.libraryId == game.gameId && it.user.equals(profile,true)
    }
    // What's up stays until the new list is read: opening the game changes offline a moment later, and an empty page
    // showed in between.
    var page by remember(game,profile) { mutableStateOf((first ?: start?.page)?.takeIf { it.user == profile }) }
    // Read in one go with its Offline ready line; again when that line changed under it.
    val behind = page != null && page?.offline != offline
    val one = remember { kotlinx.coroutines.sync.Mutex() } // the later read is the one that stays
    suspend fun read() = one.withLock { page = loadGame(context, game, profile, refresh = true) }
    LaunchedEffect(game,profile,localRevision,sent,answered) { read() }
    LaunchedEffect(behind) { if (behind) read() }
    LaunchedEffect(game,profile,localRevision,sent) { if (profile != null) RaBridge.lookAgain(game.gameId) }
    // Save badges for offline: this game's whole set, both versions, and it goes first in the background download.
    val again = RaBadges.again.collectAsState().value
    val here = page?.data?.game != null
    LaunchedEffect(game,profile,here,again) {
        if (here && profile != null && RaBridge.debugCache == null && com.joeysretro.joey64.achievements.RaSettings.current(context).saveBadges) withContext(Dispatchers.IO) {
            val d = page?.data ?: return@withContext
            RaBadges.fetchSet(context, (listOf(d.game?.badge.orEmpty()) + d.list.flatMap { listOf(it.badge, it.badgeLocked) }).filter { it.isNotEmpty() })
            com.joeysretro.joey64.achievements.RaBadgeSaver.opened(context, game.gameId)
        }
    }
    var showing by remember { mutableStateOf(false) }
    val tabs = remember { SetTabStep() }
    PageShell(onClose = { if (showing) showing = false else if (!tabs.back()) onClose() }, onTab = { tabs.step(it) }, onPage = { tabs.page(it) })
    GameAchievementsContent(com.joeysretro.joey64.launcher.components.gameName(game.title), page?.data, live = false, offline = page?.offline, onHints = onHints, showing = showing, onShow = { showing = it }, focusId = start?.id, tabs = tabs, tabHint = stringResource(R.string.hint_set),
        start = start, onWebKey = { onWebKey(it.copy(page = page)) })
}

@Composable
internal fun activeCasualGame(): OfflineGame.Active? {
    val user = RaBridge.account.collectAsState().value?.user
    return OfflineGame.active.collectAsState().value?.forProfile(user)
}

/** The pause menu's Achievements: the same page as a panel over the paused game, rc_client's live list. */
@Composable
fun InGameAchievements(title: String, focusId: Int? = null, focusBoard: Int? = null, backLabel: String? = null, onClose: () -> Unit) {
    val back = backLabel ?: stringResource(R.string.pause_ach_back_to_menu)
    var hints by remember { mutableStateOf(emptyList<Hint>()) }
    var showing by remember { mutableStateOf(false) }
    // The Leaderboards tab (2026-11-04, after the sets): only Hardcore plays have leaderboards (made-up ones
    // with RA_FAKE). A on a board opens its Top scores in the panel's place; B comes back to that board.
    val boards = remember { if (com.joeysretro.joey64.achievements.RaHardcore.on() || RaBridge.debugCache != null)
        com.joeysretro.joey64.achievements.RaLeaderboards.list() else emptyList() }
    var detail by remember { mutableStateOf<com.joeysretro.joey64.achievements.RaBoard?>(null) }
    var backTo by remember { mutableStateOf(focusBoard) }
    // The panel's focus landing, armed as the list and Top scores swap, so focus lands on the new content (it was left
    // on nothing, and then L1/R1 went nowhere: Odin 2 Portal 2026-11-16).
    val landing = remember { arrayOfNulls<com.joeysretro.joey64.launcher.components.FocusLanding>(1) }
    val casual = activeCasualGame()
    val sent = com.joeysretro.joey64.achievements.RaUnlockQueue.changes.collectAsState().value
    val data = if (casual != null) {
        var local by remember(casual.play) { mutableStateOf<GameData?>(null) }
        LaunchedEffect(casual, sent) {
            val loaded = withContext(Dispatchers.IO) {
                val row = OfflineGame.pauseDisplay(casual, RaBridge.account.value?.user)?.let { RaBridge.withWaiting(it.first, it.second) }
                if (row == null) GameData(null, emptyList(), 0L)
                else GameData(RaGame.parse(casual.badge.libraryId, JSONObject(row.first), 0L),
                    RaAchievement.forSetting(RaAchievement.parseList(row.second), false), System.currentTimeMillis())
            }
            if (local == null) landing[0]?.arm()
            local = loaded
        }
        local
    } else remember(sent) {
        val info = RaBridge.gameInfo().takeIf { it != "null" }
        val fake = if (info == null) RaBridge.debugCache?.values?.firstOrNull() else null
        val row = (info ?: fake?.first)?.let { RaBridge.withWaiting(it, fake?.second ?: RaBridge.achievementList()) }
        GameData(row?.let { RaGame.parse(0, JSONObject(it.first), 0L) }, RaAchievement.parseList(row?.second), System.currentTimeMillis())
    }
    val tabs = remember { SetTabStep() }
    JoeyDialog(onDismiss = { if (detail != null) { landing[0]?.arm(); detail = null } else if (!tabs.back()) onClose() }, hints = hints, width = 780.dp, onPadButton = { key ->
        if (detail == null) when (key) {
            android.view.KeyEvent.KEYCODE_BUTTON_L1 -> tabs.step(-1)
            android.view.KeyEvent.KEYCODE_BUTTON_R1 -> tabs.step(1)
            android.view.KeyEvent.KEYCODE_BUTTON_L2 -> tabs.page(-1)
            android.view.KeyEvent.KEYCODE_BUTTON_R2 -> tabs.page(1)
        }
    }) {
        Box(Modifier.heightIn(max = 520.dp)) {
            landing[0] = LocalFocusLanding.current
            val d = detail
            if (data == null) Empty(stringResource(R.string.pause_achievements), holdFocus = true)
            else if (d != null) LeaderboardDetail(d, data.game?.title?.ifEmpty { null } ?: title) { hints = it }
            else GameAchievementsContent(title, data, live = true, offline = casual?.badge, onHints = { hints = if (tabs.onBack != null) it else it.map { h -> if (h.key == "B") Hint("B", back) else h } },
                showing = showing, onShow = { showing = it }, focusId = focusId, inPanel = true, tabs = tabs, tabHint = stringResource(R.string.hint_tab),
                boards = boards, focusBoard = backTo) { b -> backTo = b.id; landing[0]?.arm(); detail = b }
        }
    }
}

internal data class GameData(val game: RaGame?, val list: List<RaAchievement>, val keptAt: Long)

/** L1/R1 from the page or the panel, to the set tabs (mockup 2026-11-08, subsets_mock.png); L2/R2 a page of the list. */
private class SetTabStep {
    var onStep: ((Int) -> Unit)? = null
    var onPage: ((Int) -> Unit)? = null
    /** Set while an achievement's own page is up in the list's place: B goes back to the list. */
    var onBack: (() -> Unit)? = null
    fun back(): Boolean = onBack?.let { it(); true } ?: false
    fun step(delta: Int) { onStep?.invoke(delta) }
    fun page(dir: Int) { onPage?.invoke(dir) }
}

/** B / Back and the launcher's buttons while a page is up (as Cheats does): the page takes them. */
@Composable
private fun PageShell(onClose: () -> Unit, onTab: ((Int) -> Unit)? = null, onPage: ((Int) -> Unit)? = null) {
    BackHandler(onBack = onClose)
    DisposableEffect(Unit) {
        val handler: (Control) -> Boolean = { ctl ->
            when (ctl) {
                Control.TabPrev -> onTab?.invoke(-1)
                Control.TabNext -> onTab?.invoke(1)
                // L2 / R2: a page of the list (2026-11-11).
                Control.PagePrev -> onPage?.invoke(-1)
                Control.PageNext -> onPage?.invoke(1)
                else -> {}
            }
            true
        }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    val landing = LocalFocusLanding.current
    LaunchedEffect(Unit) { landing?.arm() }
}

@Composable
private fun GamesList(onHints: (List<Hint>) -> Unit, onClose: () -> Unit, focusGame: Long?,
                      filterState: androidx.compose.runtime.MutableState<GameFilter>, sortState: androidx.compose.runtime.MutableState<GameSort>,
                      gamesIn: androidx.compose.runtime.MutableState<List<RaGame>?>, gamesState: androidx.compose.foundation.lazy.LazyListState,
                      onOpen: (AchievementsGame) -> Unit) {
    val context = LocalContext.current
    val c = JoeyTheme.colors
    val account by RaBridge.account.collectAsState()
    var games by gamesIn
    var filter by filterState
    var sort by sortState
    var showing by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    val pager = remember { ListPager() }
    val scope = rememberCoroutineScope()
    var count by remember { mutableStateOf(0) }
    val words = rememberWords()
    PageShell(onClose = { if (showing) showing = false else onClose() }, onPage = { dir -> scope.launch { pager.page(gamesState, dir, count) } })
    LaunchedEffect(RaBridge.progress.collectAsState().value, com.joeysretro.joey64.achievements.RaUnlockQueue.changes.collectAsState().value) {
        games = withContext(Dispatchers.IO) {
            val rows = RaBridge.debugCache?.map { (id, p) -> Triple(id, p.first, 0L) } ?: LibraryDb.get(context).achievementGames()
            rows.mapNotNull { (id, json, played) ->
                try { RaGame.parse(id, JSONObject(json), played) } catch (e: Exception) { null }
            }.filter { it.achievements > 0 }
        }
    }
    var onChip by remember { mutableStateOf(false) }
    var onSortChip by remember { mutableStateOf(false) }
    val hChange = stringResource(R.string.hint_change)
    val hShow = stringResource(R.string.hint_show)
    val hOpen = stringResource(R.string.hint_open)
    val hBack = stringResource(R.string.hint_back)
    LaunchedEffect(onChip, onSortChip, hChange, hShow, hOpen, hBack) { onHints(listOf(Hint("A", if (onSortChip) hChange else if (onChip) hShow else hOpen), Hint("B", hBack))) }
    val all = games ?: return
    val shown = remember(all, filter, sort) { RaLists.games(all, filter, sort) }
    count = shown.size
    ToTopOnChange(gamesState, filter, sort)
    val now = System.currentTimeMillis()
    val chips = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().padding(horizontal = JoeyTheme.spacing.margin).padding(top = 14.dp, bottom = 6.dp)) {
        val a = account
        // A place on the top bar: no title, and the filter chip is the first thing on the page (2026-11-11).
        Header(
            title = null,
            line = RaLists.pageSummary(words, a?.display ?: "", a?.softcore, filter, shown.size, all.size),
            picture = { Picture(a?.avatar, 34.dp) },
            chip = stringResource(filter.label), chipOn = filter != GameFilter.All, onChip = { showing = true }, onChipFocused = { onChip = it },
            chipFirst = all.isNotEmpty() && shown.isEmpty(),
            sortChip = stringResource(sort.label), onSort = { sorting = true }, onSortFocused = { onSortChip = it }, chipsEntry = chips,
        )
        if (all.isEmpty()) Empty(stringResource(R.string.ach_empty_games), holdFocus = true)
        else if (shown.isEmpty()) Empty(stringResource(R.string.ach_empty_no_games))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).heldWaits(pager, gamesState), state = gamesState) {
            itemsIndexed(shown, key = { _, g -> g.gameId }) { i, g ->
                val first = if (focusGame != null && shown.any { it.gameId == focusGame }) g.gameId == focusGame else g === shown.first()
                IconRow(g.title, RaLists.gameLine(words, g), Modifier.upTo(i == 0, chips).initialFocus(first).pagedItem(pager, i), bar = g.fraction,
                    rightText = if (g.mastered) gold(stringResource(R.string.ach_mastered)) else if (g.lastPlayed > 0) AnnotatedString(SlotDates.label(words, g.lastPlayed, now)) else null,
                    picture = { GameIcon(g.badge, 40.dp) }) { onOpen(AchievementsGame(g.gameId, g.title)) }
            }
        }
    }
    if (showing) AchPickPopup(stringResource(R.string.ach_show), GameFilter.entries.map { stringResource(it.label) }, RaLists.counts(all).let { m -> GameFilter.entries.map { m[it] } },
        filter.ordinal, { filter = GameFilter.entries[it] }) { showing = false }
    if (sorting) AchPickPopup(stringResource(R.string.ach_sort), GameSort.entries.map { stringResource(it.label) }, null, sort.ordinal, { sort = GameSort.entries[it] }) { sorting = false }
}

@Composable
private fun GameAchievementsContent(
    title: String, data: GameData?, live: Boolean, offline: com.joeysretro.joey64.achievements.OfflineGame.Badge? = null, onHints: (List<Hint>) -> Unit,
    showing: Boolean, onShow: (Boolean) -> Unit, focusId: Int? = null, inPanel: Boolean = false,
    tabs: SetTabStep? = null, tabHint: String? = null,
    /** Back from Settings: the filter, sort and open achievement it left with. */
    start: AchievementsSpot? = null,
    /** Opens the Web API key's row in Settings; null in a game, where its popup opens over the page. */
    onWebKey: ((AchievementsSpot) -> Unit)? = null,
    boards: List<com.joeysretro.joey64.achievements.RaBoard> = emptyList(), focusBoard: Int? = null,
    onBoard: (com.joeysretro.joey64.achievements.RaBoard) -> Unit = {},
) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val setWord = tabHint ?: stringResource(R.string.hint_set)
    val hChange = stringResource(R.string.hint_change)
    val hShow = stringResource(R.string.hint_show)
    val hOpen = stringResource(R.string.hint_open)
    val hTop = stringResource(R.string.hint_top_scores)
    val hBack = stringResource(R.string.hint_back)
    var filter by remember { mutableStateOf(start?.filter ?: AchFilter.All) }
    var sort by remember { mutableStateOf(start?.sort ?: AchSort.RaOrder) }
    var onChip by remember { mutableStateOf(false) }
    var onSortChip by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    // The set tabs (mockup 2026-11-08): only for a game with more than one set. The filter
    // and sort stay when the tab changes; in game, the panel opens on the tab of [focusId]'s set.
    val sets = data?.game?.sets.orEmpty()
    val tabbed = sets.size > 1
    // Leaderboards is the last tab (2026-11-04); a game with one set then gets an Achievements tab before it.
    val lbTab = boards.isNotEmpty()
    val tabCount = (if (tabbed) sets.size else 1) + (if (lbTab) 1 else 0)
    val showTabs = tabCount > 1
    val lbIdx = if (lbTab) tabCount - 1 else -1
    var setPicked by remember { mutableStateOf(-1) }
    val tabIdx = if (setPicked in 0 until tabCount) setPicked
        else if (lbTab && focusBoard != null) lbIdx
        else focusId?.let { id -> data?.list?.firstOrNull { it.id == id } }?.let { a -> sets.indexOfFirst { it.id == a.set } }?.takeIf { it >= 0 } ?: 0
    val onLb = tabIdx == lbIdx
    val setIdx = if (onLb) 0 else tabIdx
    val landing = LocalFocusLanding.current
    // The set tabs have focus (2026-11-09, D-pad tabs): a set opened there keeps focus on the row.
    var onTabs by remember { mutableStateOf(false) }
    // A new tab: focus lands on its first row, as when the page opens. Armed in the event that changes the tab
    // (JoeyOS docs/input-rewrite.md): it was armed from an effect a frame later, and for that frame the old rows were
    // gone and focus fell out of the page to the rail (2026-11-11).
    // The achievement opened last: closing its page lands on it, not on the first row.
    var openedId by remember { mutableStateOf(start?.id) }
    fun pickSet(i: Int) { setPicked = i; openedId = null; if (!onTabs) landing?.arm() }
    tabs?.onStep = { delta -> if (showTabs) pickSet((tabIdx + delta + tabCount) % tabCount) }
    // L/R changes the set only in game: in the launcher L1/R1 move along the top bar (2026-11-11, option 1),
    // so the hint said "L/R Set" while R1 opened Search (Thor 2026-11-12); the sets are D-pad tabs there.
    // Read through snapshotFlow, not effect keys: R1 from the Leaderboards tab gives the tab row focus for a frame and
    // its "false" came after the keyed effect had run, so "A Open" stayed over achievement rows (Portal 2026-11-16).
    val showTabsNow = androidx.compose.runtime.rememberUpdatedState(showTabs)
    val onLbNow = androidx.compose.runtime.rememberUpdatedState(onLb)
    val hintsTo = androidx.compose.runtime.rememberUpdatedState(onHints)
    // Keyed on the words: the game screen keeps its activity on a language change (configChanges locale), so a
    // collector started once kept the old language's hints (batch 6 review).
    var pageHints by remember { mutableStateOf<List<Hint>?>(null) }
    LaunchedEffect(hChange, hShow, hOpen, hTop, setWord, hBack) {
        androidx.compose.runtime.snapshotFlow {
            pageHints ?: listOfNotNull(if (onSortChip) Hint("A", hChange) else if (onChip) Hint("A", hShow) else if (onTabs) Hint("A", hOpen)
                else if (onLbNow.value) Hint("A", hTop) else Hint("A", hOpen),
                if (showTabsNow.value && live) Hint("L/R", setWord) else null, Hint("B", hBack))
        }.collect { hintsTo.value(it) }
    }
    val d = data ?: return
    var selected by remember(title, live) { mutableStateOf(start?.let { s -> d.list.firstOrNull { it.id == s.id } }) }
    val g = d.game
    val set = sets.getOrNull(setIdx)?.takeIf { tabbed && !onLb }
    // Unknown emulator warning Off takes it off these pages too (2026-12-14, the rawarn mockup's row).
    val warningShown = com.joeysretro.joey64.achievements.RaSettings.options(LocalContext.current).collectAsStateWithLifecycle().value?.popWarning ?: true
    val inSet = remember(d, set, warningShown) { RaLists.inSet(d.list, set?.id).let { l -> if (warningShown) l else l.filterNot { it.isWarning } } }
    val shown = remember(inSet, filter, sort) { RaLists.achievements(inSet, filter, sort, live) }
    val now = System.currentTimeMillis()
    val listState = rememberLazyListState()
    ToTopOnChange(listState, filter, sort)
    val pager = remember { ListPager() }
    val scope = rememberCoroutineScope()
    // An open achievement's page has handed over its own.
    if (selected == null) tabs?.onPage = { dir -> scope.launch { pager.page(listState, dir, shown.size) } }
    val chips = remember { FocusRequester() }
    val setTab = remember { FocusRequester() }
    val place = if (inPanel) Modifier.fillMaxWidth() else Modifier.fillMaxSize().padding(horizontal = JoeyTheme.spacing.margin).padding(top = 14.dp, bottom = 6.dp)
    // Not over an open one: the list's own keys come back with the list.
    androidx.compose.runtime.SideEffect { if (selected == null) tabs?.onBack = null }
    // An achievement's own page, in the list's place under the same header; B comes back to its row.
    selected?.let { picked ->
        val close = {
            val at = maxOf(0, shown.indexOfFirst { it.id == picked.id })
            // A look-up may have moved its row since: the list opens where it is now.
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == at }) listState.requestScrollToItem(maxOf(0, at - 2))
            landing?.arm(); tabs?.onBack = null; pageHints = null; selected = null
        }
        tabs?.onBack = close
        tabs?.onStep = null
        Column(place) {
            Header(title = g?.title?.ifEmpty { null } ?: title, ready = offline != null,
                line = g?.let { if (set != null) RaLists.setSummary(words, RaLists.setLabel(words, setIdx, set), set, filter, RaLists.counted(shown)) else RaLists.gameSummary(words, it, filter, RaLists.counted(shown)) } ?: "",
                picture = { GameIcon(g?.badge.orEmpty(), 34.dp) }, chip = "", chipOn = false, onChip = {}, chipShown = false)
            if (g != null) ThinBar(set?.fraction ?: g.fraction, Modifier.fillMaxWidth().padding(top = 10.dp))
            // The row as it is now: its unlock may be sent, or reset on the website, while this is open.
            AchievementPage(d.list.firstOrNull { it.id == picked.id } ?: picked, now, inPanel, onHints = { pageHints = it }, setPager = { tabs?.onPage = it },
                onWebKey = onWebKey?.let { go -> { go(AchievementsSpot(null, picked.id, filter, sort)) } })
        }
        return
    }
    Column(place) {
        Header(
            title = g?.title?.ifEmpty { null } ?: title, ready = offline != null,
            line = if (onLb) lbSummary(words, boards) else g?.let { if (set != null) RaLists.setSummary(words, RaLists.setLabel(words, setIdx, set), set, filter, RaLists.counted(shown)) else RaLists.gameSummary(words, it, filter, RaLists.counted(shown)) } ?: "",
            picture = { GameIcon(g?.badge.orEmpty(), 34.dp) },
            chip = stringResource(filter.label), chipOn = filter != AchFilter.All, onChip = { onShow(true) }, chipShown = g != null && !onLb, onChipFocused = { onChip = it },
            chipFirst = g != null && !onLb && shown.isEmpty(),
            sortChip = stringResource(sort.label), onSort = { sorting = true }, onSortFocused = { onSortChip = it }, chipsEntry = chips,
        )
        if (g != null && !onLb) ThinBar(set?.fraction ?: g.fraction, Modifier.fillMaxWidth().padding(top = 10.dp))
        if (offline != null) {
            val help = when (offline.pending) {
                0 -> stringResource(R.string.ra_ready_help)
                1 -> stringResource(R.string.ra_ready_one)
                else -> stringResource(R.string.ra_ready_waiting,offline.pending)
            }
            Text(help, Modifier.padding(vertical=6.dp),color=c.good,style=JoeyTheme.type.small)
        }
        if (showTabs) SettingsTabs(
            (if (tabbed) sets.mapIndexed { i, s -> RaLists.setLabel(words, i, s) } else listOf(stringResource(R.string.ach_tab_achievements))) + (if (lbTab) listOf(stringResource(R.string.ach_tab_leaderboards)) else emptyList()),
            tabIdx, counts = (if (tabbed) sets.map { it.achievements } else listOf(g?.achievements)) + (if (lbTab) listOf(boards.size) else emptyList()),
            // In game, a dot on a set with an active challenge, so it isn't missed on another tab; on Leaderboards while one runs.
            dots = if (!live) emptySet() else (if (tabbed) sets.indices.filter { i -> d.list.any { it.set == sets[i].id && it.section == RaAchievement.ACTIVE_CHALLENGE } }.toSet() else emptySet()) +
                (if (lbTab && boards.any { it.running }) setOf(lbIdx) else emptySet()),
            onFocused = { onTabs = it }, entry = setTab, up = if (g != null && !onLb) chips else null,
        ) { pickSet(it) }
        if (onLb) {
            // Focus in the list clears the tab row's (it stayed on after R1 onto this tab: "A Open" over a board, Portal 2026-11-16).
            LeaderboardRows(boards, focusBoard, setTab, Modifier.onFocusChanged { if (it.hasFocus) onTabs = false }, onBoard)
            return@Column
        }
        if (g == null) Empty(stringResource(if (live) R.string.ach_empty_no_set else R.string.ach_empty_play_once), holdFocus = true)
        else if (!live && d.list.any { !it.isUnlocked && it.progress.isNotEmpty() })
            Text(stringResource(R.string.ach_kept_progress, SlotDates.label(words, d.keptAt, now)), style = JoeyTheme.type.small, color = c.textDim,
                modifier = Modifier.padding(start = JoeyTheme.spacing.rowPadH, top = 6.dp))
        if (g != null && shown.isEmpty()) Empty(stringResource(R.string.ach_empty_no_achievements))
        LaunchedEffect(shown, focusId) {
            // Not once an achievement was opened: the list comes back on that one.
            val i = focusId?.takeIf { openedId == null }?.let { id -> shown.indexOfFirst { it.id == id } } ?: -1
            if (i > 0) listState.scrollToItem(maxOf(0, i - 2))
        }
        LazyColumn(Modifier.then(if (inPanel) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxWidth()).padding(top = 6.dp)
            .onFocusChanged { if (it.hasFocus) onTabs = false }.heldWaits(pager, listState), state = listState) {
            itemsIndexed(shown, key = { _, a -> a.id }) { i, a ->
                val landOn = listOf(openedId, focusId).firstOrNull { id -> id != null && shown.any { it.id == id } }
                val first = if (landOn != null) a.id == landOn else a === shown.first()
                AchievementRow(a, now, live, Modifier.upTo(i == 0 && (showTabs || g != null), if (showTabs) setTab else chips)
                    .initialFocus(first).pagedItem(pager, i)) { openedId = a.id; landing?.arm(); selected = a }
            }
        }
    }
    if (showing) AchPickPopup(stringResource(R.string.ach_show), AchFilter.entries.map { stringResource(it.label) }, RaLists.achCounts(inSet).let { m -> AchFilter.entries.map { m[it] } },
        filter.ordinal, { filter = AchFilter.entries[it] }) { onShow(false) }
    if (sorting) AchPickPopup(stringResource(R.string.ach_sort), AchSort.entries.map { stringResource(it.label) }, null, sort.ordinal, { sort = AchSort.entries[it] }) { sorting = false }
}

/** The right side's first line: "Hardcore · 2 Nov", how far a counted one is, or nothing yet. */
@Composable
internal fun unlockLine(words: Words, a: RaAchievement, now: Long): AnnotatedString? {
    val c = JoeyTheme.colors
    return when {
        a.isUnlocked -> {
            val mode = RaLists.mode(words, a)
            val style = SpanStyle(color = if (a.unlocked and 2 != 0) c.gold else c.textSecondary, fontWeight = FontWeight.Bold)
            // In the date's place until RetroAchievements has it.
            val date = if (a.waiting) words.get(R.string.ach_waiting) else RaLists.unlockDate(words, a, now)
            if (date == null) AnnotatedString(mode, listOf(AnnotatedString.Range(style, 0, mode.length)))
            else boldParts(words.get(R.string.ach_unlocked_when, mode, date), style)
        }
        a.progress.isNotEmpty() -> AnnotatedString(RaLists.progress(a))
        else -> null
    }
}

/** One achievement (ach3.html): badge or padlock, name and Missable tag, description, progress bar; the right side says when, or how far, and how rare. */
@Composable
private fun AchievementRow(a: RaAchievement, now: Long, live: Boolean, modifier: Modifier, open: () -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val tracked = !a.isUnlocked && a.progress.isNotEmpty()
    val right = unlockLine(words, a, now)
    val challenge = live && a.section == RaAchievement.ACTIVE_CHALLENGE
    IconRow(a.title, a.description, modifier, bar = if (tracked) a.percent / 100f else null, rightText = right, rightNote = RaLists.rarity(words, a),
        dim = !a.isUnlocked, onClick = open,
        picture = { AchievementBadge(a, 40.dp) },
        tag = if (challenge || a.missable) ({
            if (challenge) RowTag(stringResource(R.string.ach_challenge_active), c.tagChallenge, c.tagChallengeBg)
            if (a.missable) RowTag(stringResource(R.string.ach_missable), c.tagMissable, c.tagMissableBg, R.drawable.ic_alert_triangle)
        }) else null)
}

/** The shared header (template): picture, the title in the page type, the line under it, the Show chip at the right. */
@Composable
private fun Header(title: String?, ready: Boolean = false, line: String, picture: @Composable () -> Unit, chip: String, chipOn: Boolean, onChip: () -> Unit, chipShown: Boolean = true,
                   onChipFocused: (Boolean) -> Unit = {}, chipFirst: Boolean = false,
                   sortChip: String? = null, onSort: () -> Unit = {}, onSortFocused: (Boolean) -> Unit = {},
                   chipsEntry: FocusRequester? = null) {
    val c = JoeyTheme.colors
    // [chipsEntry] focuses the chips (the one last used, else the first): Up from the list's first row (or the set tabs)
    // points here. Compose's own search went past them to the top bar: the rows are full width, so it weighs the chips
    // at the side as far off, though they're the nearest thing above (Google's TV Navigation page: the D-pad goes to
    // the nearest element that way; Restore focus page: focusRestorer with a fallback). Thor 2026-11-12.
    val firstChip = remember { FocusRequester() }
    val group = (if (chipsEntry != null) Modifier.focusRequester(chipsEntry) else Modifier).focusRestorer(firstChip).focusGroup()
    // Sort, its own chip by the filter (as drawn 2026-11-12, sortchip_mock.png).
    @Composable fun sortChipView(m: Modifier = Modifier) { if (sortChip != null && chipShown) PageChip(sortChip, R.drawable.ic_sort, m, onFocused = onSortFocused, onClick = onSort) }
    @Composable fun gameChips() {
        // [chipFirst]: the list is empty, so focus lands on the chip (else it falls to the rail).
        if (title != null && chipShown) Row(group, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sortChipView(Modifier.focusRequester(firstChip))
            PageChip(chip, R.drawable.ic_filter, modifier = if (chipFirst) Modifier.initialFocus() else Modifier,
                on = chipOn, onFocused = onChipFocused, onClick = onChip)
        }
    }
    @Composable fun heading(stacked: Boolean) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // [title] null (the Achievements place, under the top bar): the chips first, at the start of the page.
            if (title == null && chipShown) Row(group, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PageChip(chip, R.drawable.ic_filter, modifier = Modifier.focusRequester(firstChip).then(if (chipFirst) Modifier.initialFocus() else Modifier),
                    on = chipOn, onFocused = onChipFocused, onClick = onChip)
                sortChipView()
            }
            // The Achievements place: the name and points at the
            // right, the picture just before them (2026-11-12).
            if (title == null) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            picture()
            Column(if (title == null) Modifier else Modifier.weight(1f), horizontalAlignment = if (title == null) Alignment.End else Alignment.Start) {
                if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f, fill=false), style = JoeyTheme.type.pageTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (ready) Text(stringResource(R.string.ra_ready_chip),
                        Modifier.background(c.good, RoundedCornerShape(5.dp)).padding(horizontal=7.dp,vertical=2.dp),
                        color=c.page, style=JoeyTheme.type.small)
                }
                if (line.isNotEmpty()) Text(line, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!stacked) gameChips()
        }
    }
    // On a narrow panel (upright, 4:3) the sort and filter chips go under the title: beside it they left the name and the
    // count a few letters each.
    if (title != null && chipShown) {
        androidx.compose.foundation.layout.BoxWithConstraints {
            if (maxWidth < 640.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    heading(true)
                    gameChips()
                }
            } else heading(false)
        }
    } else heading(false)
}

/**
 * A new filter or sort starts the list from its top: it kept its scroll, so after Name the A to C games were above the
 * screen (Thor 2026-11-12; the Library's grid does the same, LibraryModel.gridSort). Not on the first pass, so a list
 * opened on a game (back from its page) keeps its place.
 */
@Composable
private fun ToTopOnChange(state: androidx.compose.foundation.lazy.LazyListState, vararg keys: Any?) {
    val seen = remember { mutableStateOf<List<Any?>?>(null) }
    LaunchedEffect(*keys) {
        val k = keys.toList()
        if (seen.value != null && seen.value != k) state.scrollToItem(0)
        seen.value = k
    }
}

/** Up from this row goes to [to] when [on] (the list's first row: see [Header]'s chipsEntry). */
private fun Modifier.upTo(on: Boolean, to: FocusRequester): Modifier = if (on) focusProperties { up = to } else this

/** A badge or game icon, kept in files/ra/badges (fetched now if it isn't); a plain tile until it's here. */
@Composable
internal fun Picture(file: File?, size: Dp) {
    val c = JoeyTheme.colors
    val bmp = rememberBadge(file)
    val shape = RoundedCornerShape(6.dp)
    if (bmp != null) Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(shape))
    // An outline, so the empty square still shows on a focused row, whose fill is the same colour (found 2026-11-29).
    else Box(Modifier.size(size).joeyFill(c.chip, shape).border(1.dp, c.border, shape))
}

/**
 * An achievement's badge. Locked: RetroAchievements' own grey one, else the earned one greyed the same way, else the
 * padlock. Earned: its badge, else the locked one that's kept, else the trophy. Never an empty square.
 */
@Composable
internal fun AchievementBadge(a: RaAchievement, size: Dp) {
    val context = LocalContext.current
    if (a.isUnlocked) {
        val own = badgeFile(a.badge)
        val bmp = rememberBadge(own ?: remember(a.badgeLocked) { RaBadges.kept(context, a.badgeLocked) })
        if (bmp != null) BadgeImage(bmp, size) else BadgeTile(R.drawable.ic_trophy, size)
    } else {
        // Drawn from the earned one when that's here: nothing to ask for.
        val earned = remember(a.badge, a.badgeLocked) { if (RaBadges.kept(context, a.badgeLocked) == null) RaBadges.kept(context, a.badge) else null }
        val bmp = if (earned != null) com.joeysretro.joey64.launcher.components.rememberGreyBadge(earned) else rememberBadge(badgeFile(a.badgeLocked))
        if (bmp != null) BadgeImage(bmp, size) else BadgeTile(R.drawable.ic_lock, size, stringResource(R.string.ach_locked))
    }
}

/** A game's icon, the trophy until it's here. */
@Composable
private fun GameIcon(url: String, size: Dp) {
    val bmp = rememberBadge(badgeFile(url))
    if (bmp != null) BadgeImage(bmp, size) else BadgeTile(R.drawable.ic_trophy, size)
}

@Composable
private fun BadgeImage(bmp: androidx.compose.ui.graphics.ImageBitmap, size: Dp) =
    Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(6.dp)))

@Composable
private fun BadgeTile(icon: Int, size: Dp, words: String? = null) {
    val c = JoeyTheme.colors
    Box(Modifier.size(size).joeyFill(c.chip, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = words, tint = c.textDim, modifier = Modifier.size(size * 0.4f))
    }
}

/** The kept badge for [url], fetching it when it isn't kept yet (the row shows it once it lands), again when the connection comes back. */
@Composable
internal fun badgeFile(url: String): File? {
    val context = LocalContext.current
    var f by remember(url) { mutableStateOf(if (url.isEmpty()) null else RaBadges.kept(context, url)) }
    val again = RaBadges.again.collectAsState().value
    if (f == null && url.isNotEmpty()) LaunchedEffect(url, again) {
        for (wait in badgeRetries) {
            kotlinx.coroutines.delay(wait)
            f = withContext(badgeWaits) { RaBadges.await(context, url, 30_000) }
            if (f != null || !RaBadges.canRetry(context, url)) break
        }
    }
    return f
}

/**
 * Badge waits get four threads of their own: each row whose badge isn't kept waits up to 30 s, and a long list scrolled
 * offline held one IO thread per row, so the page's other reads waited behind them (code audit 3, p2 L13).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private val badgeWaits = Dispatchers.IO.limitedParallelism(4)

/** Before each try for a badge on screen, in ms. */
private val badgeRetries = longArrayOf(0, 3_000, 15_000, 60_000)

@Composable
private fun gold(text: String) = buildAnnotatedString {
    withStyle(SpanStyle(color = JoeyTheme.colors.gold, fontWeight = FontWeight.Bold)) { append(text) }
}

@Composable
private fun Empty(text: String, holdFocus: Boolean = false) {
    // [holdFocus]: the page has nothing else to focus, so the words hold it (else it falls to the rail, with the rail's hints).
    Text(text, style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim,
        modifier = (if (holdFocus) Modifier.initialFocus(true).focusable() else Modifier)
            .padding(start = JoeyTheme.spacing.rowPadH, top = 16.dp, bottom = 8.dp))
}

/**
 * Show (the filters, with their counts) or Sort, each one list with the one in use ticked: the Filter and Sort
 * columns of ach2.html, split into two chips (as drawn 2026-11-12, sortchip_mock.png). A picks and closes.
 */
@Composable
private fun AchPickPopup(title: String, labels: List<String>, counts: List<Int?>?, picked: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 380.dp) {
        Column {
            PopupTitle(title)
            labels.forEachIndexed { i, label ->
                JoeyRow(label, Modifier.initialFocus(i == picked),
                    trailing = { f -> TickCount(i == picked, counts?.getOrNull(i), f) }) { onPick(i); onDismiss() }
            }
        }
    }
}

// --- Leaderboards (2026-11-04: ach3.html's Leaderboards tab, build_ach3.py s6 the detail) ------------------

/** The Leaderboards tab's line: "4 leaderboards · 1 running". */
private fun lbSummary(words: Words, boards: List<com.joeysretro.joey64.achievements.RaBoard>): String {
    val running = boards.count { it.running }
    val count = words.plural(R.plurals.ach_lb_count, boards.size, boards.size)
    return if (running > 0) words.get(R.string.ach_lb_count_running, count, running) else count
}

/** "Rank 12 of 340" for [e] on a board of [total]. */
private fun rankLine(words: Words, e: com.joeysretro.joey64.achievements.RaEntry, total: Int) = words.get(R.string.ach_lb_rank, e.rank, total)

/**
 * The Leaderboards tab's rows: the board, what it asks; at the right "Running · 1:23.45" while it runs, else your best
 * and rank (asked of the server as each row shows, once per panel), "No entry yet", or nothing offline. A opens its Top scores.
 */
@Composable
private fun LeaderboardRows(boards: List<com.joeysretro.joey64.achievements.RaBoard>, focusBoard: Int?, up: FocusRequester, modifier: Modifier,
                            onOpen: (com.joeysretro.joey64.achievements.RaBoard) -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val yours = remember { androidx.compose.runtime.mutableStateMapOf<Int, com.joeysretro.joey64.achievements.RaEntries?>() }
    val state = rememberLazyListState()
    LaunchedEffect(boards, focusBoard) {
        val i = focusBoard?.let { b -> if (b == com.joeysretro.joey64.launcher.ingame.PauseScreen.RUNNING_BOARD) boards.indexOfFirst { it.running } else boards.indexOfFirst { it.id == b } } ?: -1
        if (i > 0) state.scrollToItem(maxOf(0, i - 2))
    }
    val landOn = focusBoard?.let { b -> if (b == com.joeysretro.joey64.launcher.ingame.PauseScreen.RUNNING_BOARD) boards.firstOrNull { it.running }?.id else b }
        ?.takeIf { id -> boards.any { it.id == id } } ?: boards.first().id
    LazyColumn(modifier.fillMaxWidth().padding(top = 6.dp), state = state) {
        itemsIndexed(boards, key = { _, b -> b.id }) { i, b ->
            if (!b.running && b.id !in yours) LaunchedEffect(b.id) {
                yours[b.id] = com.joeysretro.joey64.achievements.RaLeaderboards.entries(b.id, around = true, count = 1)
            }
            val got = yours[b.id]
            val right: AnnotatedString? = when {
                b.running -> boldParts(words.get(R.string.ach_lb_running_value, b.value), SpanStyle(color = c.gold, fontWeight = FontWeight.Bold))
                got?.you != null -> buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(got.you!!.display) }
                }
                got != null -> AnnotatedString(words.get(R.string.ach_lb_no_entry))
                else -> null
            }
            IconRow(b.title, b.description, Modifier.upTo(i == 0, up).initialFocus(b.id == landOn), rightText = right,
                rightNote = got?.you?.let { rankLine(words, it, got.total) },
                picture = { BoardTile(b.running) }) { onOpen(b) }
        }
    }
}

/** A board's square: the stopwatch, gold while it runs. */
@Composable
private fun BoardTile(running: Boolean) {
    val c = JoeyTheme.colors
    Box(Modifier.size(40.dp).joeyFill(c.chip, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_stopwatch), contentDescription = null, tint = if (running) c.gold else c.textDim, modifier = Modifier.size(20.dp))
    }
}

/**
 * A board's Top scores (2026-11-04, build_ach3.py s6): the board's name, "<game> · Lowest time wins · 340 entries"
 * and a Running chip while it runs; left the Top 10 (rank, picture, name, score), right Around you (your row marked) and
 * Your entry (best, Hardcore, when). Needs a connection: offline it says so.
 */
@Composable
private fun LeaderboardDetail(board: com.joeysretro.joey64.achievements.RaBoard, game: String, onHints: (List<Hint>) -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val hBack = stringResource(R.string.hint_back)
    var top by remember { mutableStateOf<com.joeysretro.joey64.achievements.RaEntries?>(null) }
    var around by remember { mutableStateOf<com.joeysretro.joey64.achievements.RaEntries?>(null) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(hBack) { onHints(listOf(Hint("B", hBack))) }
    LaunchedEffect(board.id) {
        top = com.joeysretro.joey64.achievements.RaLeaderboards.entries(board.id, around = false, first = 1, count = 10)
        around = com.joeysretro.joey64.achievements.RaLeaderboards.entries(board.id, around = true, count = 5)
        done = true
    }
    // "Getting the scores…" took the landing; once the rows are there it lands again, on Top 10's first (TV audit 2026-11-29:
    // Top scores opened with nothing focused, the first press only lit row 1).
    val landing = LocalFocusLanding.current
    LaunchedEffect(done) { if (done) landing?.arm() }
    val total = top?.total ?: around?.total
    val now = System.currentTimeMillis()
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BoardTile(board.running)
            Column(Modifier.weight(1f)) {
                Text(board.title, style = JoeyTheme.type.pageTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(game, board.rule(words), total?.let { words.plural(R.plurals.ach_lb_entries, it, it) }).joinToString(words.get(R.string.ach_separator)),
                    style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (board.running) RowTag(words.get(R.string.ach_lb_running_tag, board.value), c.gold, c.chip, R.drawable.ic_stopwatch)
        }
        if (done && top == null && around == null) {
            Empty(stringResource(R.string.ach_lb_offline), holdFocus = true)
            return@Column
        }
        if (!done) { Empty(stringResource(R.string.ach_lb_loading), holdFocus = true); return@Column }
        com.joeysretro.joey64.launcher.components.TwoColumns(Modifier.fillMaxWidth().padding(top = 10.dp), left = {
            com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.ach_lb_top_10))
            val t = top?.entries.orEmpty()
            // With no rows on either side the words hold focus (else nothing is focused).
            if (t.isEmpty()) Empty(stringResource(R.string.ach_lb_no_entries), holdFocus = around?.you == null)
            t.forEachIndexed { i, e -> EntryRow(e, you = top?.userIndex == i, now = now, first = i == 0) }
        }, right = {
            com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.ach_lb_around_you))
            val a = around
            val you = a?.you
            if (a == null || you == null) Empty(stringResource(R.string.ach_lb_no_entry_yours))
            else {
                a.entries.forEachIndexed { i, e -> EntryRow(e, you = a.userIndex == i, now = now, first = top?.entries.isNullOrEmpty() && i == 0) }
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.ach_lb_your_entry))
                JoeyRow(words.get(R.string.ach_lb_best, you.display), detail = RaLists.entryDetail(words, you.submitted, now, best = true), value = rankLine(words, you, a.total),
                    sideways = true)
            }
        })
    }
}

/** One entry: rank, the player's picture, name; the score at the right. Yours has its rank in gold and "You". */
@Composable
private fun EntryRow(e: com.joeysretro.joey64.achievements.RaEntry, you: Boolean, now: Long, first: Boolean) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    // sideways: ◀ ▶ cross between Top 10 and Around you (a plain row cancels them; TV audit 2026-11-29).
    JoeyRow(e.user, Modifier.initialFocus(first), value = e.display, sideways = true,
        detail = if (you) RaLists.entryDetail(words, e.submitted, now, best = false) else null,
        leading = {
            Text("${e.rank}", style = JoeyTheme.type.rowBold, color = if (you) c.gold else c.textDim,
                modifier = Modifier.padding(end = 8.dp).widthIn(min = 28.dp))
            Picture(if (e.avatar.isEmpty()) null else badgeFile(e.avatar), 24.dp)
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        })
}
