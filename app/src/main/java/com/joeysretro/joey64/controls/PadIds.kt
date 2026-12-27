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
        held[id]?.takeIf { it.descriptor == descriptor && it.number > 0 && settled(it) }?.let { return it.number }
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

    /**
     * Device [id] disconnected. A copy that goes within [settleMs] never counted: whichever was numbered beside it in that
     * time is numbered again, or a controller with a short-lived double kept "2". Any other's number stays.
     */
    @Synchronized fun gone(id: Int) {
        val h = held.remove(id) ?: return
        if (settled(h)) return
        for (o in held.values) if (o.descriptor == h.descriptor && !settled(o)) o.number = 0
    }

    private fun settled(h: Held) = now() - h.since >= settleMs
}

/**
 * What Joey64 knows a controller by: its descriptor, with "#2" and up for the further ones of an identical pair. A
 * Bluetooth controller an AYN or Retroid handheld passes on ([AutoMap.passedOn]) goes by its name (2026-12-26): the copy
 * has the handheld's IDs and no unique ID, so Android's descriptor is a hash of those and of how many are connected, the
 * same for every controller (an 8BitDo 64 and a DualSense in players' logs). One then had the other's player, buttons,
 * hotkeys and name; so had one pad switched to another mode.
 */
object PadIds {
    private val numbers = PadNumbers()
    /** Starts the id of a controller that goes by its name. */
    const val BY_NAME = "name:"
    /** '#' starts the number, and seen.txt has an id a line: written as %23 and so on, so two names never become one. */
    private val NOT_IN_IDS = Regex("""[#%\p{Cntrl}]""")
    private val NUMBERED = Regex(""" \(\d+\)$""")

    /** Device [id] disconnected; from every screen that hears it, before anything looks a controller up. */
    fun gone(id: Int) = numbers.gone(id)

    fun id(descriptor: String, number: Int) = if (number <= 1) descriptor else "$descriptor#$number"

    fun of(d: InputDevice): String {
        val desc = d.descriptor ?: ""
        if (desc.isEmpty() || !PadDevices.isPad(d) || PadDevices.isBuiltIn(d)) return desc
        val key = keyOf(d)
        return id(key, numbers.number(d.id, key) {
            PadDevices.pads().filter { !PadDevices.isBuiltIn(it) }.map { it.id to keyOf(it) }
        })
    }

    private fun keyOf(d: InputDevice): String = key(d.vendorId, d.productId, d.name ?: "", d.descriptor ?: "")

    /** A controller's id before its number: its descriptor, or its name when a handheld passed it on. */
    internal fun key(vendor: Int, product: Int, name: String, descriptor: String): String =
        if (name.isNotBlank() && AutoMap.passedOn(vendor, product, name)) BY_NAME + name.trim().replace(NOT_IN_IDS) { "%%%02x".format(it.value[0].code) } else descriptor

    /** The descriptors Android gives an AYN or Retroid pad's IDs without a unique ID, alone and as the 1st to 15th more of them. */
    private val HANDHELD: Map<String, Pair<Int, Int>> by lazy {
        val sha = java.security.MessageDigest.getInstance("SHA-1")
        val out = LinkedHashMap<String, Pair<Int, Int>>()
        for ((v, p) in listOf(0x2020 to 0x0111, 0x2020 to 0x0112, 0x2022 to 0x3001, 0x2022 to 0x3002))
            for (n in 0..15) out[sha.digest((":%04x:%04x:".format(v, p) + if (n == 0) "" else "nonce:%04x".format(n)).toByteArray())
                .joinToString("") { "%02x".format(it) }] = v to p
        out
    }

    /** Whether [id] is one of the descriptors every passed-on controller shares. */
    fun shared(id: String): Boolean = id.substringBefore('#') in HANDHELD

    /**
     * [id] as saved, as controllers go by now: one saved under a shared descriptor goes by the [name] it was saved with, so
     * it keeps its player, buttons and hotkeys, and another controller doesn't get them. Any other is as it was.
     */
    fun current(id: String, name: String): String {
        val (v, p) = HANDHELD[id.substringBefore('#')] ?: return id
        return key(v, p, name.replace(NUMBERED, ""), "").ifEmpty { id }
    }

    /**
     * The same for all of an install's files at once, [files]: each one's controllers (id and name). Two ids of one name
     * are two controllers when a file has both at once, numbered in the order Android met them; else they are one that was
     * connected second at some time. By id and name: what each goes by now.
     */
    fun moves(files: List<List<Pair<String, String>>>): Map<Pair<String, String>, String> {
        val order = HANDHELD.keys.withIndex().associate { it.value to it.index }
        val old = files.flatten().distinct().filter { (id, name) -> current(id, name) != id }
        val out = HashMap<Pair<String, String>, String>()
        for ((now, those) in old.groupBy { (id, name) -> current(id, name) }) {
            val pair = files.any { f -> f.filter { it in those }.map { it.first }.distinct().size > 1 }
            val ids = those.map { it.first }.distinct().sortedWith(compareBy({ order[it.substringBefore('#')] }, { it.substringAfter('#', "1").toIntOrNull() ?: 1 }))
            for (p in those) out[p] = if (pair) id(now, ids.indexOf(p.first) + 1) else now
        }
        return out
    }

    /** [current] for one file's controllers, where the others aren't there (a copy from another device): a further one of the same name (two of a kind had two descriptors) gets "#2" and up. */
    class Moving {
        private val was = HashMap<String, String>()
        fun current(id: String, name: String): String {
            val now = PadIds.current(id, name)
            if (now == id) return id
            return generateSequence(1) { it + 1 }.map { id(now, it) }.first { was.getOrPut(it) { id } == id }
        }
    }

    /** [name] without the "(2)" a list gave it. */
    fun plain(name: String): String = name.replace(NUMBERED, "").trim()

    /** Whether [a] and [b] are of two kinds: a handheld's copy of a controller, by its name, and a controller itself. */
    fun twoKinds(a: String, b: String): Boolean = a.startsWith(BY_NAME) != b.startsWith(BY_NAME)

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
