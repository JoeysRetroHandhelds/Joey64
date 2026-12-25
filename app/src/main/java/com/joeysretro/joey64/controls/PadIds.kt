package com.joeysretro.joey64.controls

import android.view.InputDevice

/**
 * Numbers for controllers that report the same descriptor while connected together (2026-12-25). Android tells identical
 * controllers apart unless they give the same unique ID: then two share one descriptor, and Joey64 numbers them itself, in
 * the order they connected. A number stays with its controller while it's connected, whatever the others do; one that
 * connects takes the lowest number no connected controller has.
 */
class PadNumbers(private val settleMs: Long = 400L, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private class Held(val descriptor: String, val since: Long) { var number = 0 }
    private val held = HashMap<Int, Held>()

    /** Device [id]'s number, from 1. [connected]: every outside controller there now, as (device id, descriptor). */
    @Synchronized fun number(id: Int, descriptor: String, connected: () -> List<Pair<Int, String>>): Int {
        held[id]?.takeIf { it.descriptor == descriptor && settled(it) }?.let { return it.number }
        val here = connected().let { l -> if (l.any { it.first == id }) l else l + (id to descriptor) }.toMap()
        held.keys.retainAll(here.keys)
        for ((d, desc) in here) if (held[d]?.descriptor != desc) held[d] = Held(desc, now())
        for (same in held.entries.groupBy { it.value.descriptor }.values) {
            // A system's short-lived copy of a controller goes within [settleMs]: until then a number isn't kept.
            val (firm, fresh) = same.partition { settled(it.value) && it.value.number > 0 }
            val taken = firm.mapTo(HashSet()) { it.value.number }
            for (e in fresh.sortedBy { it.key }) e.value.number = generateSequence(1) { it + 1 }.first { taken.add(it) }
        }
        return held.getValue(id).number
    }

    private fun settled(h: Held) = now() - h.since >= settleMs
}

/** What Joey64 knows a controller by: its descriptor, with "#2" and up for the further ones of an identical pair. */
object PadIds {
    private val numbers = PadNumbers()
    private val NUMBERED = Regex(""" \(\d+\)$""")

    fun id(descriptor: String, number: Int) = if (number <= 1) descriptor else "$descriptor#$number"

    fun of(d: InputDevice): String {
        val desc = d.descriptor ?: ""
        if (desc.isEmpty() || !PadDevices.isPad(d) || PadDevices.isBuiltIn(d)) return desc
        return id(desc, numbers.number(d.id, desc) {
            PadDevices.pads().filter { !PadDevices.isBuiltIn(it) }.map { it.id to (it.descriptor ?: "") }
        })
    }

    /**
     * The name [id] is listed under: the one it has in [known] (id to name), else [raw], with "(2)" and up when another
     * controller there has that name.
     */
    fun name(id: String, raw: String, known: Map<String, String>): String {
        known[id]?.takeIf { it.isNotBlank() }?.let { return it }
        val others = known.filterKeys { it != id }.values.toHashSet()
        // A name already numbered (a player's, as saved) stays as it is.
        val from = if (NUMBERED.containsMatchIn(raw)) 1 else id.substringAfterLast('#', "").toIntOrNull() ?: 1
        return generateSequence(from) { it + 1 }.map { if (it == 1) raw else "$raw ($it)" }.first { it !in others }
    }
}

/** The controller last pressed, for pages that open on it (Controls › Hotkeys). */
object LastPad {
    @Volatile var deviceId: Int = -1
        private set
    fun note(id: Int) { deviceId = id }
    fun device(): InputDevice? = InputDevice.getDevice(deviceId)?.takeIf { PadDevices.isPad(it) }
}
