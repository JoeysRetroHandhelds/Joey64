package com.joeysretro.joey64.controls

import org.json.JSONObject

val layoutRows = setOf("Stick", "Second", "CHold") + N64Button.C.map { it.name }

enum class StickLayout { Standard, Swapped, Shooter, Two, Custom }

/** Direction indices follow N64Button.C (up, down, left, right). */
val leftDirections = N64Button.C.map { PadInput.LEFT_STICK.getValue(it) }
val rightDirections = N64Button.C.map { PadInput.RIGHT_STICK.getValue(it) }
private val shooterStick = leftDirections.take(2) + rightDirections.drop(2)
private val shooterC = rightDirections.take(2) + leftDirections.drop(2)

val PlayerSetup.directions: List<PadInput?> get() = when (stick) {
    StickSource.Split -> split
    StickSource.RightStick -> rightDirections
    StickSource.DPad -> N64Button.DPAD.map { PadInput.DPAD_KEYS[it] }
    else -> leftDirections
}

/** Save only the rows a preset replaces. Other buttons remain live across layout changes. */
data class CustomStick(
    val stick: StickSource, val split: List<PadInput?>, val c: List<List<PadInput>>,
    val hold: PadInput.Key?, val second: SecondPad,
) {
    fun restore(player: PlayerSetup): PlayerSetup {
        var s = player.copy(stick = stick, split = split, cHold = hold, second = second)
        N64Button.C.forEachIndexed { i, b -> s = s.withInputs(b, c[i]) }
        return s
    }

    fun toJson() = JSONObject().apply {
        put("stick", stick.name)
        put("split", encodeDirections(split))
        put("cHold", hold?.encode() ?: "")
        put("second", second.toJson())
        N64Button.C.forEachIndexed { i, b -> put(b.name, encodeDirections(c[i])) }
    }

    companion object {
        fun read(o: JSONObject) = CustomStick(
            StickSource.entries.firstOrNull { it.name == o.optString("stick") } ?: StickSource.LeftStick,
            readDirections(o), N64Button.C.map { b ->
                o.optString(b.name).split(',').mapNotNull { PadInput.decode(it) }.distinct().take(PlayerSetup.MAX_INPUTS)
            }, PadInput.decode(o.optString("cHold")) as? PadInput.Key,
            o.optJSONObject("second")?.let { SecondPad.fromJson(it) } ?: SecondPad())
    }
}

internal fun encodeDirections(list: List<PadInput?>) = list.joinToString(",") { it?.encode() ?: "" }
internal fun readDirections(o: JSONObject) = o.optString("split").split(',').map { PadInput.decode(it) }
    .takeIf { it.size == 4 } ?: leftDirections

private fun PlayerSetup.snapshot() = CustomStick(stick, split, N64Button.C.map { inputs(it) }, cHold, second)

fun PlayerSetup.layout(): StickLayout {
    if (editingCustom) return StickLayout.Custom
    if (second.on) return if (second.firstOnRight && second.c == SecondPad.CButtons.DPad) StickLayout.Two else StickLayout.Custom
    if (cHold != null || N64Button.C.any { inputs(it).size != 1 }) return StickLayout.Custom
    val c = N64Button.C.map { buttons[it] }
    return when {
        stick == StickSource.LeftStick && c == rightDirections -> StickLayout.Standard
        stick == StickSource.RightStick && c == leftDirections -> StickLayout.Swapped
        stick == StickSource.Split && split == shooterStick && c == shooterC -> StickLayout.Shooter
        else -> StickLayout.Custom
    }
}

fun StickLayout.available(player: Int, twoSticks: Boolean, freePort: Boolean) =
    this == StickLayout.Custom || (twoSticks && (this != StickLayout.Two || player == 0 && freePort))

fun PlayerSetup.selectLayout(choice: StickLayout): PlayerSetup {
    val saved = if (layout() == StickLayout.Custom) snapshot() else lastCustom ?: snapshot()
    if (choice == StickLayout.Custom) return saved.restore(this).asCustom()
    val base = copy(lastCustom = saved, editingCustom = false, second = second.copy(on = false))
    // Two borrows both sticks only during play. A busy port must still have a playable single pad.
    if (choice == StickLayout.Two) return base.copy(second = second.copy(on = true, firstOnRight = true, c = SecondPad.CButtons.DPad))
    val (source, c) = when (choice) {
        StickLayout.Swapped -> StickSource.RightStick to leftDirections
        StickLayout.Shooter -> StickSource.Split to shooterC
        else -> StickSource.LeftStick to rightDirections
    }
    var s = base.copy(stick = source, split = if (source == StickSource.Split) shooterStick else leftDirections, cHold = null)
    N64Button.C.forEachIndexed { i, b -> s = s.with(b, c[i]) }
    return s
}

fun PlayerSetup.asCustom() = copy(editingCustom = true, lastCustom = null)

/** Editing a physical direction gives both sticks back to this player. */
fun PlayerSetup.editDirections() = asCustom().copy(second = second.copy(on = false))

fun PlayerSetup.withDirection(index: Int, input: PadInput?): PlayerSetup =
    copy(stick = StickSource.Split, split = directions.toMutableList().apply { this[index] = input }).editDirections()

/** A direction in the editor. A pending exchange never writes either binding until both are known. */
data class Direction(val index: Int, val cButton: Boolean = false, val slot: Int = 0) {
    val button get() = N64Button.C[index]
    /** Slots on a C row index the inputs shown while the stick uses the triggers.
     * Keep saved inputs on every other row, including through a pending swap. */
    fun editBase(saved: PlayerSetup, played: PlayerSetup): PlayerSetup =
        if (cButton) saved.withInputs(button, played.inputs(button)) else saved

    fun get(s: PlayerSetup) = if (cButton) s.inputs(button).getOrNull(slot) else s.directions[index]

    fun set(s: PlayerSetup, input: PadInput?): PlayerSetup = when {
        !cButton -> s.withDirection(index, input)
        input == null -> s.withRemoved(button, slot).editDirections()
        slot >= s.inputs(button).size -> s.withAdded(button, input).editDirections()
        else -> s.withReplaced(button, slot, input).editDirections()
    }

    fun conflict(s: PlayerSetup, input: PadInput): Direction? {
        if (input == get(s)) return null
        for (i in 0..3) {
            val d = Direction(i)
            if (d != this && d.get(s) == input) return d
            val j = s.inputs(d.button).indexOf(input)
            if (j >= 0 && !(cButton && index == i)) return Direction(i, true, j)
        }
        return null
    }
}
