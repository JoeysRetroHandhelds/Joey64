package com.joeysretro.joey64.controls

/**
 * What the Controls page edits (mockups 1-11): All games, or one game's own controls.
 * Pure, over a [ControlsStore], so the rules are tested on the JVM.
 *
 *  - A game's page shows its own controls, or All games' until the first change, which saves a whole
 *    copy as the game's own (mockups 9 and 11).
 *  - Which controller a player has is always All games' (the game page's Controller row changes it there).
 *  - Reset to default ([resetRow]) on All games is what Auto map gives that player's controller; on a
 *    game it's Use All games, the All games value.
 *
 * [defaultsFor] gives Auto map's setup for a player's controller (the Android side reads the device).
 */
class ControlsEditor(
    private val store: ControlsStore,
    /** The game's save name, or null for All games. */
    val game: String?,
    private val defaultsFor: (PlayerSetup) -> PlayerSetup,
) {
    var all: ControlsSet = store.all(); private set
    var own: ControlsSet? = game?.let { store.game(it) }; private set
    /** The game's own rows, by player ([ControlsStore.ownRows]). */
    private var rows: List<Set<String>> = readRows()
    private fun readRows() = game?.let { store.ownRows(it) } ?: List(4) { emptySet() }
    /** Whose hotkeys the Hotkeys page shows: [ControlsStore.BUILT_IN] or a controller's id. */
    var hotkeysOf: String = ControlsStore.BUILT_IN; private set
    private var hotkeysName = ""
    var hotkeys: Hotkeys = store.hotkeys(); private set

    /** The files changed under the page: a controller took over what its other id had ([ControlsStore.samePad]). */
    fun reload() {
        all = store.all(); own = game?.let { store.game(it) }; rows = readRows()
        // The hotkeys shown were the other id's.
        val known = store.knownPads()
        val now = if (known.any { it.descriptor == hotkeysOf }) null else known.firstOrNull { PadIds.plain(it.name) == PadIds.plain(hotkeysName) }
        if (hotkeysOf != ControlsStore.BUILT_IN && now != null) showHotkeysOf(now) else hotkeys = store.hotkeysFor(hotkeysOf)
    }

    fun showHotkeysOf(d: DeviceChoice) {
        hotkeysOf = ControlsStore.idOf(d) ?: ControlsStore.BUILT_IN
        hotkeysName = (d as? DeviceChoice.Pad)?.name ?: ""
        hotkeys = store.hotkeysFor(hotkeysOf)
    }
    /** The controllers Hotkeys lists besides the built-in controls: the ones Joey64 knows, then [connected] new ones. */
    fun hotkeyPads(connected: List<DeviceChoice.Pad>): List<DeviceChoice.Pad> = store.knownPads().let { k -> k + connected.filter { it !in k } }
    fun hotkeysFor(d: DeviceChoice): Hotkeys = ControlsStore.idOf(d).let { if (it == null || it == hotkeysOf) hotkeys else store.hotkeysFor(it) }
    /** The buttons and sticks [d] brings to a player, or null for a controller that never had one. */
    fun ownSetup(d: DeviceChoice): PlayerSetup? = store.ownSetup(d)
    fun padNames() = store.padNames()

    /** What the page shows: the game's own (or All games') with All games' controllers. */
    val shown: ControlsSet get() {
        val g = own ?: return all
        return ControlsSet(List(4) { i -> g.players[i].copy(device = all.players[i].device) })
    }

    /** The rows of [player] the game has of its own (yellow dots), the same as All games' now or not; empty on All games. */
    fun changed(player: Int): Set<String> = rows[player]

    /** How many rows a game's own controls change, over all players ("3 changes"). */
    fun changeCount(saveName: String): Int = store.ownRows(saveName).sumOf { it.size }

    /**
     * Saves [setup]'s buttons, stick, dead zone and pak for [player]: to All games, or the game's own
     * (made from All games on its first change). The controller is [setDevice]'s. [drop]: rows that go back to All
     * games', also where the game's value is the same.
     */
    fun set(player: Int, setup: PlayerSetup, drop: Set<String> = emptySet()) {
        if (game == null) {
            all = all.with(player, setup.copy(device = all.players[player].device)); store.saveAll(all)
        } else {
            val base = own ?: all
            val o = base.with(player, setup.copy(device = all.players[player].device))
            own = o; store.saveGame(game, o, mapOf(player to drop)); rows = readRows()
        }
    }

    /**
     * Gives [player] the controller [choice] with its own buttons and sticks, or [setup] (Auto map's) for one that never
     * had a player; a player who had it gets [player]'s old one, with its own too. The paks stay the players'. Always All games'.
     */
    fun setDevice(player: Int, choice: DeviceChoice, setup: PlayerSetup? = null) {
        val other = if (choice == DeviceChoice.None) -1 else all.players.indexOfFirst { it.device == choice }
        var a = all
        if (other >= 0 && other != player) {
            val mine = a.players[player]; val theirs = a.players[other]
            a = a.with(player, theirs.withPlayersOwn(mine)).with(other, mine.withPlayersOwn(theirs))
        } else {
            val mine = a.players[player]
            a = a.with(player, (store.ownSetup(choice) ?: setup ?: mine).withPlayersOwn(mine).copy(device = choice))
        }
        all = a; store.saveAll(a)
    }

    /** The value [row] has by default: Auto map's on All games, All games' on a game. */
    private fun baseFor(player: Int): PlayerSetup =
        if (game != null) all.players[player] else defaultsFor(all.players[player])

    /** X: Reset to default (All games) / Use All games (a game) for one row: an N64 button's name, "Stick", "DeadZone", "Pak", "StickFeel" or one of [StickFeel.ROWS]. */
    fun resetRow(player: Int, row: String) {
        set(player, resetOf(player, row) ?: return, dropped(row))
    }

    /** The own rows [resetRow] puts back for [row]. */
    private fun dropped(row: String): Set<String> = if (row == "Layout") layoutRows else if (row == "StickFeel") StickFeel.ROWS.toSet() else setOf(row)
    private fun dropped(group: List<N64Button>): Set<String> = group.map { it.name }.toSet() + if (group == N64Button.C) setOf("CHold") else emptySet()

    /** Whether [row] already has its default (Auto map's on All games, All games' on a game): X then clears it (queue 39). */
    fun rowAtBase(player: Int, row: String): Boolean = rows[player].none { it in dropped(row) } && (resetOf(player, row)?.let { it == shown.players[player] } ?: true)

    /** [resetGroup]'s check: the whole group (with Hold for C buttons on the C row) has its default. */
    fun groupAtBase(player: Int, group: List<N64Button>): Boolean = rows[player].none { it in dropped(group) } && groupReset(player, group) == shown.players[player]

    /** [player]'s setup with [row] put back on its default, or null for a row that has none. */
    private fun resetOf(player: Int, row: String): PlayerSetup? {
        val cur = shown.players[player]
        val base = baseFor(player)
        return when (row) {
            "Layout" -> cur.withRowsFrom(base, layoutRows)
            "Stick" -> cur.withRowsFrom(base, listOf("Stick"))
            "DeadZone" -> cur.copy(deadZone = base.deadZone)
            "Pak" -> cur.copy(pak = base.pak, gbGame = base.gbGame, gbSave = base.gbSave)
            "RumbleOn" -> cur.copy(rumbleOn = base.rumbleOn)
            "RumbleStrength" -> cur.copy(rumbleStrength = base.rumbleStrength)
            "Tap" -> cur.copy(latch = base.latch)
            "Macros" -> cur.copy(macros = base.macros)
            "Turbo" -> cur.copy(turbo = base.turbo, turboSpeed = base.turboSpeed)
            "CHold" -> cur.copy(cHold = base.cHold)
            "Second" -> cur.copy(second = base.second)
            // The page's Stick feel row: all of it; a row inside its popup: that one.
            "StickFeel" -> cur.copy(feel = base.feel)
            in StickFeel.ROWS -> cur.copy(feel = cur.feel.withRow(row, base.feel))
            else -> N64Button.entries.firstOrNull { it.name == row }?.let { cur.withInputs(it, base.inputs(it)) }
        }
    }

    /** Resets a whole group of buttons (the D-pad or C buttons row). */
    fun resetGroup(player: Int, group: List<N64Button>) {
        set(player, groupReset(player, group), dropped(group))
    }

    private fun groupReset(player: Int, group: List<N64Button>): PlayerSetup {
        val base = baseFor(player)
        var s = shown.players[player]
        for (b in group) s = s.withInputs(b, base.inputs(b))
        if (group == N64Button.C) s = s.copy(cHold = base.cHold)
        return s
    }

    /** Puts every row of [player]'s buttons on what Auto map gives (the Auto map button), stick/dead zone/pak kept. */
    fun autoMap(player: Int, mapped: PlayerSetup) {
        val cur = shown.players[player]
        // A stickless pad's map has the stick on the D-pad and Hold for C buttons (stickless mockup 2026-11-13).
        set(player, cur.copy(buttons = mapped.buttons, cHold = mapped.cHold, stick = if (mapped.cHold != null) mapped.stick else cur.stick))
    }

    /**
     * Start: Reset tab for [player] (mockup B, 2026-11-07): on All games every row goes back to what Auto
     * map gives the player's controller; on a game the player uses All games' again (the game's file goes once no
     * player differs). The controller stays. Hotkeys aren't a player's.
     */
    fun resetPlayer(player: Int) {
        // Tap to hold and macros stay: the popup names the rows it resets, and they aren't among them.
        if (game == null) { val cur = all.players[player]; set(player, defaultsFor(cur).copy(latch = cur.latch, macros = cur.macros, turbo = cur.turbo, turboSpeed = cur.turboSpeed, second = cur.second)); return }
        val o = own ?: return
        val next = o.with(player, all.players[player])
        store.saveGame(game, next, mapOf(player to rows[player])); rows = readRows()
        own = if (rows.all { it.isEmpty() }) null else next
    }

    /** X on the game chooser: the game goes back to All games. */
    fun removeGame(saveName: String) {
        store.removeGame(saveName)
        if (saveName == game) { own = null; rows = readRows() }
    }

    fun gamesWithOwn(): List<String> = store.gamesWithOwn()

    /**
     * Loads [profile] into [player] (Controls extras' Profiles): to All games, or with a game in the
     * chip that game's own only. The controller and pak stay. Not linked afterwards.
     */
    fun loadProfile(player: Int, profile: Profile) = set(player, Profile.applyTo(shown.players[player], profile))

    fun profiles(): List<Profile> = store.profiles()

    /** Saves what [player] plays with now (on this page: All games or the game's) as [name], replacing one of that name. */
    fun saveProfile(player: Int, name: String, deviceName: String, now: Long) =
        store.saveProfile(Profile(name.trim(), now, deviceName, shown.players[player]))

    fun renameProfile(old: String, new: String) = store.renameProfile(old, new.trim())

    fun removeProfile(name: String) = store.removeProfile(name)

    fun setHotkeys(h: Hotkeys) { hotkeys = h; store.saveHotkeysFor(hotkeysOf, h, hotkeysName) }
}
