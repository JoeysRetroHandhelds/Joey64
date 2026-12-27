package com.joeysretro.joey64.launcher.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.basicMarquee
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import com.joeysretro.joey64.launcher.components.landFocus
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.boxart.rememberCover
import com.joeysretro.joey64.launcher.components.ControllerTextField
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.IconRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PageHeader
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.TabChip
import com.joeysretro.joey64.launcher.components.TwoColumns
import com.joeysretro.joey64.launcher.components.coverSelection
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.pressable
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.components.rowSelection
import com.joeysretro.joey64.launcher.components.rowTextColor
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.netplay.PlayTogether
import com.joeysretro.joey64.netplay.RoomCode
import com.joeysretro.joey64.netplay.RoomList
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords

/*
 * Netplay (the old Play together; 2026-11-10). Mockups: the v2 screens (2026-11-06,
 * build_netplay2.py), the netplay5 mockup (2026-11-10: 8-character code, router lines, X moves a player, a mistyped
 * code, the joiner's room, the host closed the room) and the netplay6 mockup (2026-11-10: the Netplay page on the rail,
 * public rooms, Who can join, Host a room's game picker). Later the same day: no Private rooms section anywhere
 * (private rooms aren't shown at all), this Wi-Fi's rooms as drawn, and a Join by code row on the page.
 */

/** "Mario Kart 64 · 1 of 4 players"; [places] is the game's most players. */
private fun roomLine(words: Words, game: String, players: Int, places: Int) = words.get(R.string.netplay_room_line, LibraryArrange.shortTitle(game), players, places)

/** A ping as shown: "42 ms". */
private fun pingText(words: Words, ms: Int) = words.get(R.string.netplay_ping, ms)

private fun shortGame(title: String) = LibraryArrange.shortTitle(title)

/**
 * The Netplay page as rows (netrows_mock.png, 2026-11-11; Google TV's "categories on the vertical axis,
 * items on the horizontal"): the actions (Host a room, Join by code, Your name), then the rooms on this Wi-Fi (private
 * ones only here, with a lock), then the public rooms with All games / Games I have in the row's heading line. Up and
 * Down move between rows, Left and Right along one. Focus opens on Host a room. B from any row: the page goes back to
 * the top and focus moves onto Netplay on the bar (the Back order).
 */
/**
 * Android 17 (SDK 37) and up: asks once per install for ACCESS_LOCAL_NETWORK, which rooms On this Wi-Fi need there
 * (Azahar 3e4c09de5a; 2026-11-21). Android's own dialog; a grant starts the room search again.
 */
@Composable
private fun LanPermission(model: LibraryModel) {
    if (android.os.Build.VERSION.SDK_INT < 37) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val perm = "android.permission.ACCESS_LOCAL_NETWORK"
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        com.joeysretro.joey64.JLog.i("Netplay", "local network permission: ${if (granted) "granted" else "refused"}")
        if (granted) model.netplayLanGranted()
    }
    LaunchedEffect(Unit) {
        if (ctx.checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED && !model.netplayLanAsked()) {
            model.netplayLanAskedNow()
            ask.launch(perm)
        }
    }
}

@Composable
fun NetplayScreen(model: LibraryModel, onHints: (List<Hint>) -> Unit, onClose: () -> Unit) {
    DisposableEffect(Unit) { model.netplayLook(true); onDispose { model.netplayLook(false) } }
    LanPermission(model)
    val games = model.games.collectAsStateWithLifecycle().value.orEmpty()
    val wifi = PlayTogether.rooms.collectAsStateWithLifecycle().value
    val listed = RoomList.rooms.collectAsStateWithLifecycle().value
    val pings = PlayTogether.pings.collectAsStateWithLifecycle().value
    var onlyMine by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var focusKey by remember { mutableStateOf("host") }
    val have = remember(games) { games.map { it.md5.lowercase() }.toSet() }
    val me = remember(naming) { model.netplayMe() }
    val words = rememberWords()

    // On this Wi-Fi: every room near you, private ones included (only here). The public row: nearest first, full rooms
    // left out, a room already on this Wi-Fi's row isn't listed twice; Games I have filters it.
    val publicCodes = listed.orEmpty().map { RoomCode.clean(it.code) }.toSet()
    val wifiCodes = wifi.map { RoomCode.clean(it.code) }.toSet()
    val publicRooms = listed.orEmpty().filter { it.players < model.netPlaces(it.md5) && it.code !in wifiCodes && (!onlyMine || it.md5 in have) }
        .sortedBy { pings["${it.ip}:${it.port}"] ?: Int.MAX_VALUE }

    val scroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val currentOnClose by rememberUpdatedState(onClose)
    BackHandler { scope.launch { scroll.scrollTo(0) }; currentOnClose() }
    DisposableEffect(Unit) {
        // L1 / R1 belong to the top bar now; Start is still Join by code.
        val handler: (Control) -> Boolean = { ctl -> if (ctl == Control.Options) { joinCode = true; true } else false }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    val landing = LocalFocusLanding.current
    // The action card focus goes back to when a popup over the page closes; Host a room when the page opens.
    var cardBack by remember { mutableStateOf("host") }
    val roomState = PlayTogether.state.collectAsStateWithLifecycle().value
    val ended = model.netEnded.collectAsStateWithLifecycle().value
    val overPage = picking || joinCode || naming || ended != null || roomState !is PlayTogether.Idle
    LaunchedEffect(overPage) { if (!overPage) landing?.arm() }
    LaunchedEffect(focusKey, words) {
        val back = Hint("B", words.get(R.string.hint_back))
        val code = Hint("Start", words.get(R.string.hint_join_by_code))
        onHints(when {
            focusKey == "tabs" -> listOf(Hint("A", words.get(R.string.hint_open)), back)
            focusKey.startsWith("room ") -> listOf(Hint("A", words.get(R.string.hint_join)), code, back)
            else -> listOf(Hint("A", words.get(R.string.hint_select)), code, back)
        })
    }

    fun gameOf(md5: String) = games.firstOrNull { it.md5.equals(md5, true) }
    val margin = JoeyTheme.spacing.margin
    // A room left or cancelled lands back on its card while it's still listed, else on Host a room (Thor + Odin 3
    // Portal 2026-11-12: leaving a joined room went to Host a room).
    val roomKeys = wifi.map { "room wifi ${it.ip}:${it.port}" } + publicRooms.map { "room public ${it.ip}:${it.port}" }
    val back = if (cardBack.startsWith("room ") && cardBack !in roomKeys) "host" else cardBack

    com.joeysretro.joey64.launcher.components.OutlineRoom {
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 12.dp, bottom = 12.dp)) {
        // The actions row.
        // They share the width, two lines in a card where that's needed: nothing at the edge that could be missed.
        Row(Modifier.padding(horizontal = margin).widthIn(max = 680.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val share = Modifier.weight(1f).fillMaxHeight()
            // A popup closing lands on the card that opened it (A8, Thor 2026-11-12: Your name's Cancel went to Host a room).
            ActionCard(stringResource(R.string.netplay_page_host), stringResource(R.string.netplay_page_host_line), share.initialFocus(back == "host"), onFocused = { focusKey = "host" }) { cardBack = "host"; picking = true }
            ActionCard(stringResource(R.string.netplay_page_join_code), stringResource(R.string.netplay_page_join_code_line), share.initialFocus(back == "code"), onFocused = { focusKey = "code" }) { cardBack = "code"; joinCode = true }
            ActionCard(stringResource(R.string.netplay_page_your_name), me.name, share.initialFocus(back == "name"), onFocused = { focusKey = "name" }) { cardBack = "name"; naming = true }
        }
        RowHeading(stringResource(R.string.netplay_page_on_wifi), stringResource(R.string.netplay_page_on_wifi_line))
        // A line of text isn't a stop: with no rooms Down goes straight to the public rooms (mockup screen 5).
        if (wifi.isEmpty()) RoomsEmpty(stringResource(R.string.netplay_page_no_wifi_rooms))
        else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (r in wifi) {
                val g = gameOf(r.md5)
                val private = RoomCode.clean(r.code) !in publicCodes
                val other = r.version != PlayTogether.VERSION
                RoomCard(model, g, r.md5, r.game, words.get(R.string.netplay_room_of, r.hostName),
                    if (g == null) words.get(R.string.netplay_room_not_yours)
                    else if (other) words.get(R.string.netplay_room_other_version)
                    else words.get(R.string.netplay_room_count, r.players, model.netPlaces(r.md5)),
                    r.pingMs, lock = private && !(g != null && other), other, Modifier.initialFocus(back == "room wifi ${r.ip}:${r.port}"), onFocused = { focusKey = "room wifi ${r.ip}:${r.port}" }) {
                    if (g != null) { cardBack = "room wifi ${r.ip}:${r.port}"; if (other) model.netOtherVersion(r.hostName, r.version, PlayTogether.Target(r.ip, r.port, r.hostName)) else model.netplayJoin(PlayTogether.Target(r.ip, r.port, r.hostName)) }
                }
            }
        }
        // Public rooms, with its filter at the start of the row's heading line (the Library's rule: right above what it changes).
        Row(Modifier.padding(start = margin, end = margin, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.netplay_page_public), style = JoeyTheme.type.label, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(start = JoeyTheme.spacing.rowPadH, end = 12.dp))
            com.joeysretro.joey64.launcher.components.TabRow(2, if (onlyMine) 1 else 0, onFocused = { if (it) focusKey = "tabs" }, onPick = { onlyMine = it == 1 }) { i, m ->
                TabChip(stringResource(if (i == 0) R.string.netplay_page_all_games else R.string.netplay_page_games_i_have), (i == 1) == onlyMine, m)
            }
        }
        when {
            listed == null && publicRooms.isEmpty() -> RoomsEmpty(stringResource(R.string.netplay_page_looking))
            publicRooms.isEmpty() -> RoomsEmpty(stringResource(R.string.netplay_page_no_public))
            else -> Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (r in publicRooms) {
                    val g = gameOf(r.md5)
                    val version = r.version?.takeIf { it != PlayTogether.VERSION }
                    RoomCard(model, g, r.md5, r.game, words.get(R.string.netplay_room_of, r.name),
                        if (g == null) words.get(R.string.netplay_room_not_yours) else if (version != null) words.get(R.string.netplay_room_other_version) else words.get(R.string.netplay_room_count, r.players, model.netPlaces(r.md5)),
                        pings["${r.ip}:${r.port}"], lock = false, version != null, Modifier.initialFocus(back == "room public ${r.ip}:${r.port}"), onFocused = { focusKey = "room public ${r.ip}:${r.port}" }) {
                        if (g != null) { cardBack = "room public ${r.ip}:${r.port}"; if (version != null) model.netOtherVersion(r.name, version, PlayTogether.Target(r.ip, r.port, r.name)) else model.netplayJoin(PlayTogether.Target(r.ip, r.port, r.name)) }
                    }
                }
            }
        }
    }
    }
    if (picking) HostPickPopup(model, onDismiss = { picking = false }) { g -> picking = false; model.netplayHost(g) }
    if (joinCode) JoinByCodePopup(model, title = stringResource(R.string.netplay_join_code_title), subtitle = stringResource(R.string.netplay_join_code_subtitle)) { joinCode = false }
    if (naming) YourNamePopup(model) { naming = false }
    NetEndedPopup(model)
}

/** A row's heading with its grey line ("On this Wi-Fi · rooms near you, private ones included"). */
@Composable
private fun RowHeading(title: String, line: String) {
    Row(Modifier.padding(start = JoeyTheme.spacing.margin, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = JoeyTheme.type.label, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(start = JoeyTheme.spacing.rowPadH, end = 10.dp))
        Text(line, style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim)
    }
}

/** An action at the top of the page: its name and a grey line, as one stop. */
@Composable
private fun ActionCard(title: String, line: String, modifier: Modifier = Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.then(if (focused) Modifier else Modifier.joeyFill(c.surface, shape)).rowSelection(focused, shape).pressable(source, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(title, style = JoeyTheme.type.row, color = rowTextColor(c, focused, c.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = JoeyTheme.type.small, color = rowTextColor(c, focused, c.textDim), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A room card (netrows_mock screen 2): the game's cover, the room's name, the game, players and ping (orange from
 * 100 ms). A room for a game you don't have is grey and says so, and so is one with another version of Joey64
 * ([otherVersion]), where A says who has to update; A on any other card joins.
 */
@Composable
private fun RoomCard(model: LibraryModel, game: LibraryGame?, md5: String, gameTitle: String, title: String, line: String, ping: Int?,
                     lock: Boolean, otherVersion: Boolean, modifier: Modifier = Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val notYours = stringResource(R.string.netplay_room_not_yours_spoken)
    val roomLine = if (lock) stringResource(R.string.netplay_who_private) + stringResource(R.string.netplay_separator) + line else line
    val spokenSep = stringResource(R.string.netplay_spoken_separator)
    val grey = game == null || otherVersion
    val (source, focused) = rememberFocusState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val roomCovers = model.roomCovers.collectAsStateWithLifecycle().value
    if (game == null) LaunchedEffect(md5) { model.lookUpRoomCover(md5, gameTitle) }
    val cover by rememberCover(if (game != null) model.cover(game) else roomCovers[md5.lowercase()])
    Column(Modifier.width(150.dp)) {
        Box(modifier.fillMaxWidth().aspectRatio(1.45f).coverSelection(focused).joeyFill(c.chip, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp)).pressable(source, onClick = onClick)
            // TalkBack reads the card as the room it joins (code audit 4, E2-M3).
            .semantics {
                contentDescription = listOfNotNull(title, shortGame(gameTitle), if (lock) words.get(R.string.netplay_who_private) else null, line, ping?.takeIf { !grey }?.let { pingText(words, it) }).joinToString(spokenSep)
                if (game == null) stateDescription = notYours
            }, contentAlignment = Alignment.Center) {
            val pic = cover
            if (pic != null) androidx.compose.foundation.Image(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                colorFilter = if (grey) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
                alpha = if (grey) 0.45f else 1f)
            else Icon(painterResource(R.drawable.ic_rail_controls), null, tint = c.textDim, modifier = Modifier.size(24.dp))
        }
        Text(title, style = JoeyTheme.type.small, color = if (focused) c.focusedName else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = JoeyTheme.spacing.coverNameGap))
        Text(shortGame(gameTitle), style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(androidx.compose.ui.text.buildAnnotatedString {
            append(roomLine)
            if (ping != null && !grey) {
                append(words.get(R.string.netplay_separator))
                pushStyle(androidx.compose.ui.text.SpanStyle(color = if (ping >= com.joeysretro.joey64.netplay.NetPlayers.SLOW_MS) c.warn else c.good))
                append(pingText(words, ping)); pop()
            }
        }, style = JoeyTheme.type.small, color = if (grey) c.textFaint else c.good, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Your name (feedback1 screens 8-9): the name other players see in your room and on the rooms list. The text
 * field popup Search uses (highlight first, A to type), up to 16 letters; "Use my RetroAchievements name" (or the
 * device's name when not signed in) puts the default back.
 */
@Composable
private fun YourNamePopup(model: LibraryModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(model.netplayMe().name) }
    val fallback = remember { model.netplayDefaultName() }
    val signedIn = com.joeysretro.joey64.achievements.RaBridge.account.collectAsStateWithLifecycle().value != null
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.netplay_name_title), stringResource(R.string.netplay_name_subtitle))
            ControllerTextField(text, { text = it.take(16) }, stringResource(R.string.netplay_name_field), Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp).initialFocus(), name = true)
            JoeyRow(stringResource(R.string.netplay_name_save), enabled = text.isNotBlank()) { model.setNetplayName(text.trim()); onDismiss() }
            JoeyRow(stringResource(if (signedIn) R.string.netplay_name_use_ra else R.string.netplay_name_use_device), value = fallback) {
                model.setNetplayName(null); onDismiss()
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") context
}

@Composable
private fun RoomsEmpty(text: String, onPage: Boolean = true) {
    // On the page it lines up with the headings above it (it started a margin left of them, Thor 2026-11-12).
    val start = JoeyTheme.spacing.rowPadH + if (onPage) JoeyTheme.spacing.margin else 0.dp
    Text(text, style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim,
        modifier = Modifier.padding(start = start, end = JoeyTheme.spacing.rowPadH, top = 6.dp, bottom = 6.dp))
}

/** A room on the Netplay page: its game's cover (greyed when it isn't in this library), host, game, players, ping. */
@Composable
private fun RoomRow(model: LibraryModel, game: LibraryGame?, md5: String, gameTitle: String, title: String, line: String, ping: Int?, onFocused: () -> Unit, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    // A game this library doesn't have: its cover looked up by the room's MD5, greyed (the icon until one is found).
    val roomCovers = model.roomCovers.collectAsStateWithLifecycle().value
    if (game == null) LaunchedEffect(md5) { model.lookUpRoomCover(md5, gameTitle) }
    val cover by rememberCover(if (game != null) model.cover(game) else roomCovers[md5.lowercase()])
    IconRow(title, line, Modifier.alpha(if (game == null) 0.5f else 1f), dim = game == null, sideways = true, onFocused = { if (it) onFocused() },
        // Green, orange from 100 ms (as the players chip and the room's players).
        rightText = ping?.let {
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(color = if (it >= com.joeysretro.joey64.netplay.NetPlayers.SLOW_MS) c.warn else c.good))
                append(pingText(words, it)); pop()
            }
        },
        picture = {
            Box(Modifier.width(44.dp).aspectRatio(1.45f).clip(RoundedCornerShape(4.dp)).joeyFill(c.chip, RoundedCornerShape(4.dp))) {
                if (game == null && cover == null) Icon(painterResource(R.drawable.ic_rail_controls), null, tint = c.textDim,
                    modifier = Modifier.size(20.dp).align(Alignment.Center))
                cover?.let {
                    androidx.compose.foundation.Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        colorFilter = if (game == null) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
                        alpha = if (game == null) 0.45f else 1f)
                }
            }
        }, onClick = onClick)
}

/** Host a room's game picker (netplay6 screen 3): recently played first, then A to Z; Y searches. */
@Composable
private fun HostPickPopup(model: LibraryModel, onDismiss: () -> Unit, onPick: (LibraryGame) -> Unit) {
    // The games the library shows: one per game when One version per game is on, in the ticked Regions. Every copy
    // (model.games) listed Conker's Bad Fur Day twice (2026-11-11).
    val games = model.shown.collectAsStateWithLifecycle().value.orEmpty()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val facts = model.facts.collectAsStateWithLifecycle().value
    val sorted = remember(games, query, facts) {
        // 1-player games can't be hosted (2026-11-10); a game whose count isn't known stays.
        val hostable = games.filter { !model.onePlayerOnly(it) }
        val played = hostable.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }
        val rest = hostable.filter { it.lastPlayedAt == null }.sortedBy { it.shown.lowercase() }
        (played + rest).filter { query.isBlank() || it.shown.contains(query.trim(), ignoreCase = true) }
    }
    // A4: L2 / R2 go a page of the grid up or down; the game there takes focus as it's composed (FocusLanding, no frame wait).
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val pageLanding = remember { com.joeysretro.joey64.launcher.components.FocusLanding(armed = false) }
    var pageTo by remember { mutableIntStateOf(-1) }
    var focusedAt by remember { mutableIntStateOf(-1) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 3 on a narrow window: 4 cut most names ("Diddy Kong Ra..."; 2026-12-07, a 475 x 751 dp sweep).
    val hostCols = if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.widthDp < 600f) 3 else 4
    fun page(dir: Int) {
        if (focusedAt !in sorted.indices || pageLanding.pending) return
        val per = hostCols * maxOf(1, gridState.layoutInfo.visibleItemsInfo.size / hostCols - 1)
        val to = (focusedAt + dir * per).coerceIn(0, sorted.lastIndex)
        if (to == focusedAt) return
        pageTo = to
        pageLanding.arm()
        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == to })
            scope.launch { gridState.scrollToItem(if (dir < 0) to else maxOf(0, to - per)) }
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_host)), Hint("Y", stringResource(R.string.hint_search), search = true), Hint("B", stringResource(R.string.hint_close))), width = 640.dp,
        onPadButton = { k -> when (k) {
            KeyEvent.KEYCODE_BUTTON_Y -> searching = true
            KeyEvent.KEYCODE_BUTTON_L2 -> page(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> page(1)
        } }) {
        Column {
            LandAgain()
            PopupTitle(stringResource(R.string.netplay_host_title), stringResource(R.string.netplay_host_subtitle))
            if (searching) ControllerTextField(query, { query = it }, stringResource(R.string.netplay_host_search_field), Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp), startTyping = true)
            // C2: focus is on the cover, so scrolling to it left the name under the bottom row cut off; the grid scrolls
            // a name's height more so the whole tile shows.
            val nameRoom = with(androidx.compose.ui.platform.LocalDensity.current) { 31.dp.toPx() }
            @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides
                remember(nameRoom) { TileNameSpec(nameRoom) }) {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(hostCols), state = gridState,
                modifier = Modifier.heightIn(max = 380.dp).padding(horizontal = 8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, top = 11.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(sorted.size, key = { sorted[it].id }) { i ->
                    val g = sorted[i]
                    PickTile(model, g, Modifier.onFocusChanged { if (it.hasFocus) focusedAt = i }
                        .landFocus(pageLanding, enabled = i == pageTo)
                        .then(if (i == 0 && !searching) Modifier.initialFocus() else Modifier)) { onPick(g) }
                }
            }
            }
            if (sorted.isEmpty()) RoomsEmpty(stringResource(R.string.netplay_host_no_match), onPage = false)
        }
    }
}

/** Brings a focused cover in with room under it for its name ([below] px) and a little above. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class TileNameSpec(private val below: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = offset - below / 3
        val end = offset + size + below
        return when {
            start < 0f -> start
            end > containerSize -> minOf(end - containerSize, start)
            else -> 0f
        }
    }
}

@Composable
private fun PickTile(model: LibraryModel, game: LibraryGame, modifier: Modifier, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    val cover by rememberCover(model.cover(game))
    val spoken = shortGame(com.joeysretro.joey64.launcher.components.gameName(game.shown))
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.45f).coverSelection(focused).joeyFill(c.chip, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp)).pressable(source, onClick = onClick)
            .semantics { contentDescription = spoken }, // TalkBack names the game (code audit 4, E2-M3)
            contentAlignment = Alignment.Center) {
            val pic = cover
            if (pic != null) androidx.compose.foundation.Image(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(shortGame(com.joeysretro.joey64.launcher.components.gameName(game.shown)), style = JoeyTheme.type.small, color = c.textSecondary, modifier = Modifier.padding(6.dp))
        }
        // Like the library's tiles (2026-11-10): the focused game's name is gold and scrolls when it doesn't fit.
        Text(shortGame(com.joeysretro.joey64.launcher.components.gameName(game.shown)), style = JoeyTheme.type.small, color = if (focused) c.focusedName else c.textSecondary, maxLines = 1,
            overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
            // Clear of the focus ring, which ran through the name's top at 3 (Thor 2026-11-12), and of light mode's ring.
            modifier = Modifier.padding(top = JoeyTheme.spacing.coverNameGap)
                .then(if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE,
                    animationMode = androidx.compose.foundation.MarqueeAnimationMode.Immediately,
                    initialDelayMillis = 900, repeatDelayMillis = 1_500) else Modifier))
    }
}

/**
 * A game's options › Netplay (v2 screen a, renamed; netplay6 screen 8): Host a room, this Wi-Fi's rooms, the
 * public rooms for this game, Join by code. Servers (Advanced) isn't built yet.
 */
@Composable
fun NetplayGamePopup(model: LibraryModel) {
    val game = model.netplayFor.collectAsStateWithLifecycle().value ?: return
    val state = PlayTogether.state.collectAsStateWithLifecycle().value
    DisposableEffect(Unit) { model.netplayLook(true); onDispose { model.netplayLook(false) } }
    LanPermission(model)
    val wifi = PlayTogether.rooms.collectAsStateWithLifecycle().value
    val listed = RoomList.rooms.collectAsStateWithLifecycle().value.orEmpty()
    val pings = PlayTogether.pings.collectAsStateWithLifecycle().value
    val games = model.games.collectAsStateWithLifecycle().value.orEmpty()
    val words = rememberWords()
    var joinCode by remember { mutableStateOf(false) }
    // Back from Join by code, focus lands on its row (F2 audit 7).
    var backToCode by remember { mutableStateOf(false) }
    // A join that starts from Join by code: the code popup is done; the card comes back on its row.
    LaunchedEffect(state) { if (state is PlayTogether.Connecting && joinCode) { joinCode = false; backToCode = true } }
    // The room screens take over while there's a room, and so do Joining… and the popups that say why a join ended
    // (F2 audit 8, 2026-11-12: one card at a time); this card comes back after them.
    val ended = model.netEnded.collectAsStateWithLifecycle().value
    if (state is PlayTogether.Hosting || state is PlayTogether.InRoom || state is PlayTogether.Connecting || state is PlayTogether.Closed || state is PlayTogether.Removed || ended != null) return
    // Join by code takes this card's place (F2 audit 7).
    if (joinCode) {
        JoinByCodePopup(model, title = stringResource(R.string.netplay_join_code_title), subtitle = stringResource(R.string.netplay_join_code_subtitle)) { joinCode = false; backToCode = true }
        return
    }
    val wifiCodes = wifi.map { RoomCode.clean(it.code) }.toSet()
    val publicHere = listed.filter { it.players < model.netPlaces(it.md5) && it.code !in wifiCodes && it.md5.equals(game.md5, true) }
        .sortedBy { pings["${it.ip}:${it.port}"] ?: Int.MAX_VALUE }.take(3)
    JoeyDialog(onDismiss = { model.closeNetplay(back = true) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 620.dp) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            LandAgain()
            PopupTitle(stringResource(R.string.netplay_game_title), shortGame(com.joeysretro.joey64.launcher.components.gameName(game.shown)))
            // The game's real count (the 4 players filter's table); 4 when it isn't known.
            val most = model.netPlaces(game)
            Text(stringResource(R.string.netplay_game_up_to, most), style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp))
            NetOption(stringResource(R.string.netplay_game_host), Modifier.initialFocus(!backToCode), detail = stringResource(R.string.netplay_game_host_detail)) { model.netplayHost(game) }
            SectionLabel(stringResource(R.string.netplay_game_wifi_rooms))
            if (wifi.isEmpty()) RoomsEmpty(stringResource(R.string.netplay_game_no_wifi_rooms), onPage = false)
            for (r in wifi) {
                val have = games.any { it.md5.equals(r.md5, true) }
                val other = r.version != PlayTogether.VERSION
                NetOption(words.get(R.string.netplay_room_of, r.hostName), detail = if (!have) words.get(R.string.netplay_room_line_not_yours, shortGame(r.game))
                    else if (other) words.get(R.string.netplay_room_line_other_version, shortGame(r.game)) else roomLine(words, r.game, r.players, model.netPlaces(r.md5)),
                    pingMs = r.pingMs.takeUnless { have && other }, enabled = have) { if (other) model.netOtherVersion(r.hostName, r.version, PlayTogether.Target(r.ip, r.port, r.hostName)) else model.netplayJoin(PlayTogether.Target(r.ip, r.port, r.hostName)) }
            }
            SectionLabel(stringResource(R.string.netplay_game_public))
            if (publicHere.isEmpty()) RoomsEmpty(stringResource(R.string.netplay_game_no_public), onPage = false)
            for (r in publicHere) {
                val version = r.version?.takeIf { it != PlayTogether.VERSION }
                NetOption(words.get(R.string.netplay_room_of, r.name), detail = if (version != null) words.get(R.string.netplay_room_line_other_version, shortGame(r.game)) else roomLine(words, r.game, r.players, model.netPlaces(r.md5)),
                    pingMs = pings["${r.ip}:${r.port}"].takeIf { version == null }) {
                    if (version != null) model.netOtherVersion(r.name, version, PlayTogether.Target(r.ip, r.port, r.name)) else model.netplayJoin(PlayTogether.Target(r.ip, r.port, r.name))
                }
            }
            NetOption(stringResource(R.string.netplay_game_join_code), Modifier.initialFocus(backToCode), detail = stringResource(R.string.netplay_game_join_code_detail), value = "›") { joinCode = true }
        }
    }
}

/** [JoeyOption] with a grey line under it. */
@Composable
private fun NetOption(label: String, modifier: Modifier = Modifier, detail: String? = null, value: String? = null, pingMs: Int? = null, enabled: Boolean = true, onClick: () -> Unit) =
    // The ping as on the Netplay page's rooms and the players: green, orange from NetPlayers.SLOW_MS (not the row's yellow value).
    JoeyRow(label = label, modifier = modifier, value = value, enabled = enabled, detail = detail, onClick = onClick,
        trailing = { _ -> pingMs?.let { Text(stringResource(R.string.netplay_ping, it), style = JoeyTheme.type.small,
            color = if (it >= com.joeysretro.joey64.netplay.NetPlayers.SLOW_MS) JoeyTheme.colors.warn else JoeyTheme.colors.good) } })

/** Join by code (v2 screen d with 8 boxes, netplay5 screens 4-5): A types, X deletes, Start joins. */
@Composable
fun JoinByCodePopup(model: LibraryModel, title: String, subtitle: String, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    val state = PlayTogether.state.collectAsStateWithLifecycle().value
    // In a room, or the join ended (the library says why; its Ended state is cleared at once, so watch the popup too).
    val ended = model.netEnded.collectAsStateWithLifecycle().value
    LaunchedEffect(state, ended) { if (state is PlayTogether.InRoom || state is PlayTogether.Ended || ended != null) onDismiss() }
    fun type(ch: Char) { if (code.length < RoomCode.LENGTH) { code += ch; bad = false } }
    fun delete() { if (code.isNotEmpty()) { code = code.dropLast(1); bad = false } }
    fun join() { if (code.length == RoomCode.LENGTH) bad = !model.netplayJoinCode(code) else bad = code.isNotEmpty() }
    val c = JoeyTheme.colors
    DisposableEffect(Unit) { com.joeysretro.joey64.launcher.InputTrace.quiet++; onDispose { com.joeysretro.joey64.launcher.InputTrace.quiet-- } }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_type)), Hint("X", stringResource(R.string.hint_delete)), Hint("Start", stringResource(R.string.hint_join)), Hint("B", stringResource(R.string.hint_close))), width = 560.dp,
        onOptions = { join() },
        onPadButton = { k -> if (k == KeyEvent.KEYCODE_BUTTON_X) delete() }) {
        Column {
            LandAgain()
            PopupTitle(title, subtitle)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
                for (i in 0 until RoomCode.LENGTH) {
                    if (i == 4) Box(Modifier.width(12.dp))
                    Box(Modifier.padding(horizontal = 3.dp).size(36.dp, 46.dp).joeyFill(c.page, RoundedCornerShape(6.dp)).border(1.dp, c.border, RoundedCornerShape(6.dp))
                        .then(if (i == code.length.coerceAtMost(RoomCode.LENGTH - 1) && !bad) Modifier.rowSelection(true, RoundedCornerShape(6.dp)) else Modifier),
                        contentAlignment = Alignment.Center) {
                        Text(code.getOrNull(i)?.toString() ?: "", style = JoeyTheme.type.roomCode.copy(letterSpacing = TextUnit.Unspecified), color = c.text)
                    }
                }
            }
            if (bad) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.netplay_join_code_bad), style = JoeyTheme.type.small, color = c.warn)
            }
            val keys = RoomCode.CHARS
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                for (rowStart in 0 until keys.length step 11) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (k in keys.substring(rowStart, minOf(rowStart + 11, keys.length)))
                        KeyCap(k.toString(), Modifier.weight(1f).then(if (k == keys[0]) Modifier.initialFocus() else Modifier)) { type(k) }
                    if (rowStart + 11 > keys.length) for (pad in 0 until rowStart + 11 - keys.length) Box(Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    KeyCap(stringResource(R.string.netplay_join_code_delete), Modifier.weight(2f), word = true) { delete() }
                    KeyCap(stringResource(R.string.netplay_join_code_join), Modifier.weight(2f), word = true) { join() }
                    Box(Modifier.weight(7f))
                }
            }
        }
    }
}

/** One key; [word] a key named in words (Delete, Join), drawn smaller than a letter's (it was told by the label's length). */
@Composable
private fun KeyCap(label: String, modifier: Modifier, word: Boolean = false, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    Box(modifier.height(34.dp).then(if (focused) Modifier else Modifier.joeyFill(c.chip, RoundedCornerShape(6.dp))).rowSelection(focused, RoundedCornerShape(6.dp))
        .pressable(source, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, style = if (!word) JoeyTheme.type.rowBold else JoeyTheme.type.small, color = rowTextColor(c, focused, c.text))
    }
}

/**
 * The room screens, wherever Netplay was opened: Your room (v2 b/c, netplay5 1-3, netplay6 5-7), the joiner's
 * room (netplay5 6) and "<host> closed the room" (netplay5 7). The host's go starts this device's game.
 */
@Composable
fun NetplayRoomPopups(model: LibraryModel) {
    val context = LocalContext.current
    val state = PlayTogether.state.collectAsStateWithLifecycle().value
    val go = PlayTogether.go.collectAsStateWithLifecycle().value
    LaunchedEffect(go) { go?.let { model.netplayGo(it) { i -> context.startActivity(i) } } }
    when (state) {
        is PlayTogether.Hosting -> YourRoom(model, state)
        is PlayTogether.InRoom -> TheirRoom(state, model.netPlaces(state.game.md5))
        // 2026-11-10: a popup while a join connects (up to 5 s), B Cancel.
        is PlayTogether.Connecting -> JoeyDialog(onDismiss = { PlayTogether.leave() }, hints = listOf(Hint("B", stringResource(R.string.hint_cancel))), width = 470.dp,
            tapOutsideCloses = false) {
            Column {
                LandAgain()
                com.joeysretro.joey64.launcher.components.PromptHeader(state.hostName?.let { stringResource(R.string.netplay_joining_named, it) } ?: stringResource(R.string.netplay_joining))
                PromptText(androidx.compose.ui.text.AnnotatedString(stringResource(R.string.netplay_joining_text)))
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.netplay_joining_cancel), Modifier.initialFocus()) { PlayTogether.leave() }
            }
        }
        is PlayTogether.Closed -> JoeyDialog(onDismiss = { PlayTogether.endedSeen() }, hints = listOf(Hint("A", stringResource(R.string.hint_ok)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                LandAgain()
                PopupTitle(stringResource(R.string.netplay_closed_title, state.hostName ?: stringResource(R.string.netplay_the_host_start)))
                PromptText(androidx.compose.ui.text.AnnotatedString(stringResource(R.string.netplay_closed_text)))
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.common_ok), Modifier.initialFocus()) { PlayTogether.endedSeen() }
            }
        }
        is PlayTogether.Removed -> JoeyDialog(onDismiss = { PlayTogether.endedSeen() }, hints = listOf(Hint("A", stringResource(R.string.hint_ok)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
            Column {
                LandAgain()
                val host = state.hostName
                PopupTitle(when {
                    !state.wasIn -> host?.let { stringResource(R.string.netplay_ended_cant_join_named, it) } ?: stringResource(R.string.netplay_ended_cant_join)
                    host != null -> stringResource(R.string.netplay_removed_title, host)
                    else -> stringResource(R.string.netplay_removed_title_unnamed)
                })
                PromptText(androidx.compose.ui.text.AnnotatedString(stringResource(if (state.wasIn) R.string.netplay_removed_text else R.string.netplay_removed_again)))
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.common_ok), Modifier.initialFocus()) { PlayTogether.endedSeen() }
            }
        }
        else -> {}
    }
}

@Composable
private fun ReachLine(reach: PlayTogether.Reach) {
    val c = JoeyTheme.colors
    val (tint, text) = when (reach) {
        PlayTogether.Reach.Looking -> c.textDim to stringResource(R.string.netplay_reach_looking)
        PlayTogether.Reach.Anywhere -> c.good to stringResource(R.string.netplay_reach_anywhere)
        PlayTogether.Reach.RouterSaidNo -> c.warn to stringResource(R.string.netplay_reach_router_no)
        PlayTogether.Reach.SharedAddress -> c.warn to stringResource(R.string.netplay_reach_shared_address)
        // Not drawn in a mockup; wording from 2026-11-10.
        PlayTogether.Reach.AllPortsTaken -> c.warn to stringResource(R.string.netplay_reach_ports_taken)
    }
    Row(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = JoeyTheme.type.small, color = tint)
    }
}

/** Your room's line about the last player whose Joey64 is another version: who has to update. TalkBack reads it when it comes. */
@Composable
private fun TurnedLine(t: PlayTogether.Turned) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val own = PlayTogether.VERSION
    val name = boldName(t.name); val version = boldName(t.version)
    val text = when {
        t.version.isEmpty() -> words.get(R.string.netplay_turned_older, name, own)
        com.joeysretro.joey64.netplay.LobbyLines.compareVersions(own, t.version) < 0 -> words.get(R.string.netplay_turned_you_update, name, version, own)
        else -> words.get(R.string.netplay_turned_they_update, name, version, own)
    }
    Text(com.joeysretro.joey64.launcher.ingame.boldParts(text, androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)),
        style = JoeyTheme.type.small, color = c.text,
        modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp).fillMaxWidth().joeyFill(c.chip, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
}

/** A player's row: the number in a circle, the name, the device line, the ping in green. */
@Composable
private fun PlayerRow(n: Int, p: PlayTogether.Player?, line: String?, modifier: Modifier = Modifier, onFocused: (Boolean) -> Unit, onClick: () -> Unit = {}) {
    val c = JoeyTheme.colors
    JoeyRow(p?.name ?: stringResource(R.string.netplay_player_waiting), modifier, detail = line, enabled = true, sideways = true, onFocused = onFocused,
        leading = { _ ->
            Box(Modifier.size(24.dp).joeyFill(if (p != null) c.gold else c.chip, CircleShape), contentAlignment = Alignment.Center) {
                Text("$n", style = JoeyTheme.type.playerNumber, color = if (p != null) c.onGold else c.textDim)
            }
        },
        trailing = { _ -> p?.pingMs?.let { Text(stringResource(R.string.netplay_ping, it), style = JoeyTheme.type.small, color = if (it >= com.joeysretro.joey64.netplay.NetPlayers.SLOW_MS) c.warn else c.good) } }, onClick = onClick)
}

@Composable
private fun YourRoom(model: LibraryModel, s: PlayTogether.Hosting) {
    val context = LocalContext.current
    val c = JoeyTheme.colors
    val words = rememberWords()
    // Focus follows the player X moved (2026-11-10), so X again moves the same player on.
    val slotFocus = remember { List(5) { androidx.compose.ui.focus.FocusRequester() } }
    var followTo by remember { mutableIntStateOf(0) }
    LaunchedEffect(followTo, s.players) {
        if (followTo in 1..s.game.places) { try { slotFocus[followTo].requestFocus() } catch (e: IllegalStateException) { }; followTo = 0 }
    }
    // B asks first, Cancel focused, since closing ends the room for everyone (A9, 2026-11-11); a tap outside
    // does nothing (code audit 3, M31).
    // X only on a player's row, where it works (a long press offers it there too: review sheet M30).
    var askClose by remember { mutableStateOf(false) }
    // Close the room? takes the room's place (F2 audit 9, 2026-11-12: one card at a time); Cancel comes back to
    // the row B or Close the room was pressed on ("start", "who", "close", or a player's "p<n>").
    var roomRow by remember { mutableStateOf("start") }
    var landOn by remember { mutableStateOf<String?>(null) }
    if (askClose) {
        JoeyDialog(onDismiss = { askClose = false; landOn = roomRow }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_cancel))), width = 420.dp) {
            Column {
                PopupTitle(stringResource(R.string.netplay_close_ask_title), stringResource(R.string.netplay_close_ask_subtitle))
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.netplay_close_ask_cancel), Modifier.initialFocus()) { askClose = false; landOn = roomRow }
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.netplay_close_room)) { askClose = false; PlayTogether.leave() }
            }
        }
        return
    }
    // A on another player removes them, after asking (netplay host drawing 2026-12-26). They may leave meanwhile: back to the room.
    var askRemove by remember { mutableIntStateOf(0) }
    val asked = s.players.firstOrNull { it.id != 0 && it.id == askRemove }
    LaunchedEffect(asked == null) { if (asked == null && askRemove != 0) { askRemove = 0; landOn = roomRow } }
    if (asked != null) {
        val keep = { askRemove = 0; landOn = roomRow }
        JoeyDialog(onDismiss = keep, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.netplay_remove_ask, asked.name), stringResource(R.string.netplay_remove_ask_text, asked.name))
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.netplay_remove_keep, asked.name), Modifier.initialFocus()) { keep() }
                com.joeysretro.joey64.launcher.components.JoeyOption(stringResource(R.string.netplay_remove_do, asked.name)) { keep(); PlayTogether.remove(asked.id) }
            }
        }
        return
    }
    var sharing by remember { mutableStateOf(false) }
    val code = s.code?.let { RoomCode.shown(it) }
    if (sharing && code != null) {
        ShareCodePopup(code, shortGame(com.joeysretro.joey64.launcher.components.gameName(s.game.title))) { sharing = false; landOn = "share" }
        return
    }
    fun land(row: String) = Modifier.initialFocus(if (landOn != null) landOn == row else row == "start")
    fun seen(row: String): (Boolean) -> Unit = { if (it) roomRow = row }
    // The player row focus is on, from the same row the landing uses: a second tracker cleared by the old card's rows
    // after the new card's row took focus, so the hints lost "X Move a player" for a frame (2026-11-13).
    val focusedSlot = if (roomRow.startsWith("p")) roomRow.drop(1).toIntOrNull() ?: 0 else 0
    val hSelect = Hint("A", stringResource(R.string.hint_select))
    val hClose = Hint("B", stringResource(R.string.hint_close_the_room))
    val other = s.players.any { it.slot == focusedSlot && !it.you }
    JoeyDialog(onDismiss = { askClose = true }, width = 640.dp,
        hints = if (focusedSlot in 1..s.game.places) listOfNotNull(if (other) Hint("A", stringResource(R.string.netplay_remove)) else null, Hint("X", stringResource(R.string.hint_move_a_player)), hClose)
            else listOf(hSelect, hClose),
        tapOutsideCloses = false,
        onPadButton = { k ->
            if (k == KeyEvent.KEYCODE_BUTTON_X && focusedSlot in 1..s.game.places && PlayTogether.movePlayer(focusedSlot))
                followTo = com.joeysretro.joey64.netplay.LobbyLines.nextSlot(focusedSlot, s.game.places)
        }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            LandAgain()
            PopupTitle(stringResource(R.string.netplay_your_room), shortGame(com.joeysretro.joey64.launcher.components.gameName(s.game.title)))
            Row(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp).fillMaxWidth().joeyFill(c.page, RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.code?.let { RoomCode.shown(it) } ?: stringResource(R.string.netplay_no_wifi), style = JoeyTheme.type.roomCode, color = c.text,
                    modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.netplay_room_code), style = JoeyTheme.type.small, color = c.textDim)
                    Text(stringResource(R.string.netplay_room_code_line), style = JoeyTheme.type.small, color = c.textDim)
                }
            }
            ReachLine(s.reach)
            s.turned?.let { TurnedLine(it) }
            TwoColumns(gap = 18.dp, scroll = false, left = {
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.netplay_section_players))
                for (n in 1..s.game.places) {
                    val p = s.players.firstOrNull { it.slot == n }
                    val line = when {
                        p == null -> null
                        p.you -> words.get(R.string.netplay_player_you, p.device)
                        p.thisWifi -> words.get(R.string.netplay_player_this_wifi, p.device)
                        else -> p.device
                    }
                    key(n) { PlayerRow(n, p, line, Modifier.focusRequester(slotFocus[n]).then(land("p$n")), onFocused = { if (it) roomRow = "p$n" }) { if (p != null && !p.you) { roomRow = "p$n"; askRemove = p.id } } }
                }
            }, right = {
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.netplay_section_room))
                JoeyRow(stringResource(R.string.netplay_start_game), land("start"), detail = stringResource(R.string.netplay_start_game_detail), sideways = true, onFocused = seen("start")) {
                    model.netplayStartHosted { context.startActivity(it) }
                }
                JoeyRow(stringResource(R.string.netplay_share_code), land("share"), value = "›", enabled = code != null, sideways = true, onFocused = seen("share")) {
                    if (code != null) sharing = true
                }
                val canList = s.reach == PlayTogether.Reach.Anywhere
                val who = stringResource(R.string.netplay_who_can_join)
                val whoPublic = stringResource(R.string.netplay_who_public)
                val whoPrivate = stringResource(R.string.netplay_who_private)
                when {
                    s.reach == PlayTogether.Reach.Looking -> JoeyRow(who, land("who"), detail = stringResource(R.string.netplay_who_router), value = if (s.public) whoPublic else whoPrivate, enabled = false, sideways = true, onFocused = seen("who"))
                    !canList -> JoeyRow(who, land("who"), detail = stringResource(R.string.netplay_who_wifi_only), value = stringResource(R.string.netplay_who_this_wifi), enabled = false, sideways = true, onFocused = seen("who"))
                    else -> JoeyRow(who, land("who"), detail = stringResource(if (s.public) R.string.netplay_who_public_detail else R.string.netplay_who_private_detail),
                        value = if (s.public) whoPublic else whoPrivate, sideways = true, onFocused = seen("who")) { PlayTogether.setPublic(!s.public) }
                }
                JoeyRow(stringResource(R.string.netplay_close_room), land("close"), sideways = true, onFocused = seen("close")) { askClose = true }
            })
        }
    }
}

/** The room's code on the clipboard, or in a message through Android's own share sheet. */
@Composable
private fun ShareCodePopup(code: String, game: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val words = rememberWords()
    var copied by remember { mutableStateOf(false) }
    JoeyDialog(onDismiss = onClose, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_back))), width = 470.dp) {
        Column {
            PopupTitle(stringResource(R.string.netplay_share_code), code)
            NetOption(stringResource(R.string.netplay_share_copy), Modifier.initialFocus(), detail = stringResource(R.string.netplay_share_copy_detail),
                value = if (copied) stringResource(R.string.about_copied) else null) {
                val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText(words.get(R.string.netplay_room_code), code))
                copied = true
            }
            NetOption(stringResource(R.string.netplay_share_send), detail = stringResource(R.string.netplay_share_send_detail)) {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, words.get(R.string.netplay_share_message, game, code))
                runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
            }
        }
    }
}

@Composable
private fun TheirRoom(s: PlayTogether.InRoom, places: Int) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val host = s.hostName.ifEmpty { words.get(R.string.netplay_the_host_start) }
    JoeyDialog(onDismiss = { PlayTogether.leave() }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_leave))), width = 640.dp,
        tapOutsideCloses = false) {
        Column {
            LandAgain()
            PopupTitle(words.get(R.string.netplay_room_of, host), shortGame(com.joeysretro.joey64.launcher.components.gameName(s.game.title)))
            TwoColumns(gap = 18.dp, scroll = false, left = {
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.netplay_section_players))
                for (n in 1..places) {
                    val p = s.players.firstOrNull { it.slot == n }
                    val line = when {
                        p == null -> null
                        p.you -> words.get(R.string.netplay_player_you, p.device)
                        p.host -> words.get(R.string.netplay_player_host, p.device)
                        else -> p.device
                    }
                    key(n) { PlayerRow(n, p, line, onFocused = { }) }
                }
            }, right = {
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(R.string.netplay_section_room))
                Row(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(words.get(R.string.netplay_waiting_host, host), style = JoeyTheme.type.small, color = c.textSecondary)
                }
                Text(words.get(R.string.netplay_play_with_host, host), style = JoeyTheme.type.small, color = c.textDim,
                    modifier = Modifier.padding(start = JoeyTheme.spacing.rowPadH, bottom = 6.dp))
                JoeyRow(stringResource(R.string.netplay_leave_room), Modifier.initialFocus(), sideways = true) { PlayTogether.leave() }
            })
        }
    }
}
