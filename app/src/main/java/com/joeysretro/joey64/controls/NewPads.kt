package com.joeysretro.joey64.controls

import android.view.InputDevice

/**
 * When the new controller card shows, and what its answer saves (newpad3 mockup 2026-11-17). Shared by the launcher
 * ([com.joeysretro.joey64.launcher.screens.NewControllerHost]) and the game screen (MainActivity), which both read and
 * write `files/controls/` ([ControlsStore]).
 */
object NewPads {
    /**
     * The card for [d], or null when nothing is asked: not a controller, this device's own, Don't ask, a controller seen before
     * (unless Ask every time and it connected just now, [event]), or a phone's first controller (no built-in controls here:
     * it plays as the built-in player, as before). [second]: whether player 1 plays with two N64 controllers in the game that runs; null: as All games has it.
     */
    /** How long a controller that just connected is left to settle before it's asked about (AYN adds a short-lived copy). */
    const val SETTLE_MS = 400L

    /** Keep Carry on without them until reconnect, even when a settings edit reloads all players. Not of player 1's second controller. */
    internal fun reloadedPorts(set: ControlsSet, leftOut: Set<Int>): Int {
        var ports = 1
        for (i in 1..3) if ((i !in leftOut || set.players[i].device == DeviceChoice.Second) && set.players[i].plugged) ports = ports or (1 shl i)
        return ports
    }

    /**
     * Of [leftOut], who plays again after a settings edit: a controller of theirs is here ([owners]), or they were given the built-in
     * controls ([builtIn]: this device has them, and nobody uses them for now).
     */
    internal fun backIn(set: ControlsSet, leftOut: Set<Int>, owners: Collection<Int>, builtIn: Boolean): Set<Int> =
        leftOut.filterTo(HashSet()) { it in owners || builtIn && set.players[it].device == DeviceChoice.BuiltIn }

    /** Use the effective game settings. A per-game override can differ from the card's global pick. */
    internal fun trackAssigned(set: ControlsSet, id: Int, descriptor: String, name: String,
                              owners: MutableMap<Int, Int>, names: MutableMap<Int, String>) {
        val player = set.players.indexOfFirst { (it.device as? DeviceChoice.Pad)?.descriptor == descriptor }
        if (player < 0) return
        owners[id] = player
        names[id] = name
    }

    fun cardFor(store: ControlsStore, d: InputDevice, event: Boolean, second: Boolean? = null): NewPadCard? {
        if (!PadDevices.isPad(d) || PadDevices.isBuiltIn(d)) return null
        val s = store.connecting()
        if (s.ask == AskWhen.Never) return null
        val pad = PadDevices.pad(d, store.padNames())
        val seen = store.padSeen(pad.descriptor)
        if (seen && !(s.ask == AskWhen.Every && event)) return null
        val all = store.all()
        if (PadDevices.builtIn() == null && all.players.any { it.device == DeviceChoice.BuiltIn }) return null
        return NewPadCard(all, pad, seen, PadDevices.layouts(d).firstOrNull()?.name, s, own = store.ownSetup(pad) != null,
            second = second ?: (all.playing(PadDevices.twoSticks(all.players[0].device)) !== all))
    }

    /**
     * Saves the card's answer: [player] 0-3 gives it that player (its own setup, or Auto map's for a new one: a stick setting
     * from the built-in controls, such as a stickless device's D-pad, isn't the controller's), -1 is Not now (seen, so Ask once
     * doesn't ask again). Returns All games after a pick, or null.
     */
    fun answer(store: ControlsStore, shown: NewPadCard, d: InputDevice?, player: Int): ControlsSet? {
        if (player < 0) { store.markPadSeen(shown.pad.descriptor, shown.pad.name); PadDevices.keepApart(store); return null }
        // The rows at the card's foot may have changed while it was up (saved at once): pick by them.
        val card = NewPadCard(shown.set, shown.pad, shown.seen, shown.layout, store.connecting(), shown.own, shown.second)
        val out = card.pick(player, store.ownSetup(card.pad) ?: PadDevices.autoSetup(d, card.pad))
        store.saveAll(out)
        PadDevices.keepApart(store)
        return out
    }
}
