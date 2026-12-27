package com.joeysretro.joey64.controls

import android.content.Context
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice

/**
 * What a player's Rumble Pak shakes (2026-12-26): the game, Controls' Rumble strength row and anything else that needs a
 * player's motor ask here. With Rumble on set to Controller an outside controller shakes itself or nothing shakes; this
 * device shakes only for its own controls and for the touch controls. Before, a controller without a motor Android can
 * use shook the device its player wasn't holding.
 */
object RumbleTo {
    sealed interface Target {
        /** Nothing: Off, or an outside controller without a motor Android can use. */
        data object Nothing : Target
        /** This device's own motor. */
        data object Handheld : Target
        /** Input device [id]'s motors. */
        data class Pad(val id: Int) : Target
    }

    /** A connected controller, as the choice needs it. [motors]: how many Android offers on it. */
    data class Dev(val id: Int, val name: String, val builtIn: Boolean, val passedOn: Boolean, val motors: Int)

    /**
     * [playing]: the devices this player presses, the last one used first. [theirs]: connected controllers that are the
     * player's but weren't pressed yet. [touch]: the player's last input was on the touch controls. [others]: devices that
     * are someone else's, or play on their own.
     */
    fun pick(on: RumbleOn, choice: DeviceChoice, playing: List<Int>, theirs: List<Int>, touch: Boolean, devs: List<Dev>, others: Set<Int>): Target {
        when (on) {
            RumbleOn.Off -> return Target.Nothing
            RumbleOn.Device -> return Target.Handheld
            RumbleOn.Controller -> if (touch) return Target.Handheld
        }
        val byId = devs.associateBy { it.id }
        val d = (playing + theirs).firstNotNullOfOrNull { byId[it] }
            // Nothing pressed yet, or this device's controls aren't a controller to Android (a phone, a keyboard).
            ?: return if (choice == DeviceChoice.BuiltIn) Target.Handheld else Target.Nothing
        if (d.builtIn) return if (d.motors > 0) Target.Pad(d.id) else Target.Handheld
        // A handheld's service may leave the real controller beside the copy it passes on: that one's motor is surely the
        // controller's, the copy's may be the handheld's. One that is played on by itself is another controller, and with
        // two copies of that name there's no telling whose it is.
        if (d.passedOn && devs.none { it.passedOn && it.id != d.id && it.name.equals(d.name, ignoreCase = true) }) devs.singleOrNull { !it.builtIn && !it.passedOn && it.motors > 0 && it.id !in others && it.name.equals(d.name, ignoreCase = true) }
            ?.let { return Target.Pad(it.id) }
        return if (d.motors > 0) Target.Pad(d.id) else Target.Nothing
    }

    fun devs(context: Context): List<Dev> = PadDevices.pads().map { Dev(it.id, it.name ?: "", own(context, it), passedOn(it), Motors.of(it).ids.size) }

    /**
     * This device's own pad, also one Android calls outside and Joey64 doesn't know: some handhelds (MANGMI AIR X Pro)
     * give theirs a wired Xbox 360 pad's ID. It is theirs when no such thing is plugged in.
     */
    private fun own(context: Context, d: InputDevice): Boolean = PadDevices.isBuiltIn(d) ||
        Motors.of(d).wiredXbox(d) { runCatching { (context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager)?.deviceList?.values
            ?.map { it.vendorId to it.productId } }.getOrNull() }

    /** Whether a pad with the ID [vendor]:[product] is a handheld's own: [plugged] is what's plugged in, null when Android won't say. */
    internal fun ownUnderWiredId(vendor: Int, product: Int, plugged: List<Pair<Int, Int>>?): Boolean =
        vendor == 0x045e && product == 0x028e && plugged != null && (vendor to product) !in plugged

    private fun passedOn(d: InputDevice) = AutoMap.passedOn(d.vendorId, d.productId, d.name ?: "")

    /** [t]'s motors, or null when nothing shakes. */
    fun motors(context: Context, t: Target): Motors? = when (t) {
        Target.Nothing -> null
        Target.Handheld -> Motors.handheld(context)
        is Target.Pad -> InputDevice.getDevice(t.id)?.let { Motors.of(it) }
    }?.takeIf { it.ids.isNotEmpty() }

    /** [t] for the log: which controller, by name and ID, and its motors. */
    fun say(context: Context, t: Target): String = when (t) {
        Target.Nothing -> "nothing (Off, or a controller without a motor Android can use)"
        Target.Handheld -> "this device" + if (motors(context, t) == null) " (no motor)" else ""
        is Target.Pad -> InputDevice.getDevice(t.id)?.let { say(context, it) } ?: "a controller that went"
    }

    /** One controller for the log. */
    fun say(context: Context, d: InputDevice): String = "${d.name} (%04x:%04x) id ${d.id}, ".format(d.vendorId, d.productId) +
        (if (own(context, d)) "built in" else if (passedOn(d)) "outside, passed on by this device" else "outside") + ", " + Motors.of(d).say()

    /** Every controller there now and this device, with their motors, a line each: a report then says why nothing shook. */
    fun sayAll(context: Context): List<String> = PadDevices.pads().map { say(context, it) } + ("this device, " + Motors.handheld(context).say())
}

/**
 * The motors running now, for up to four players. Two players may share one (both on this device's): it shakes at the
 * stronger of the two, and stops with the last. [start] on a motor that runs already replaces what it does.
 */
class RumbleMix<T : Any>(private val start: (motor: T, percent: Int) -> Unit, private val stop: (motor: T) -> Unit) {
    private var now: Map<Int, Pair<T, Int>> = emptyMap()

    /** [next]: each shaking player's motor and strength. */
    fun set(next: Map<Int, Pair<T, Int>>) {
        val before = strongest(now); val after = strongest(next)
        val begun = next.filter { (p, v) -> now[p]?.first != v.first }.values.map { it.first }.toSet()
        now = next.toMap()
        for (m in before.keys - after.keys) stop(m)
        for ((m, percent) in after) if (m in begun || before[m] != percent) start(m, percent)
    }

    private fun strongest(of: Map<Int, Pair<T, Int>>) = of.values.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
}

/** One Vibrator. A controller's shakes all of its motors, whichever it is of; Android stops it only through the same one. */
interface Shaker {
    /** At [amplitude] (1-255, or VibrationEffect.DEFAULT_AMPLITUDE) for [ms], in place of what it does now. */
    fun start(ms: Long, amplitude: Int)
    fun stop()
}

/**
 * The motors [ids] of one controller, or of this device. The first Vibrator of [each] starts and stops all of them: a
 * controller's Vibrator doesn't tell Android which motor it is of, and every motor runs (InputManagerService's
 * nativeVibrate, Android 12 to 16). Its VibratorManager would do the same, but with a token of its own, and a cancel with another token than the
 * start's does nothing.
 */
class Motors internal constructor(val ids: List<Int>, /** Whether Rumble strength can do anything on them. */ val hasStrength: Boolean,
                                  each: List<Shaker>) {
    private val vibrator = each.firstOrNull()

    /** Shakes at [percent] until [stop], 10 s at most. Rumble strength sets the amplitude on a motor that has amplitude control (the others shake at full: the row says "Full only"). */
    fun shake(percent: Int) {
        vibrator?.start(10_000, if (hasStrength && percent < 100) (255 * percent / 100).coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE)
    }

    fun stop() { vibrator?.stop() }

    private var wired: Boolean? = null
    /** [RumbleTo.ownUnderWiredId] for the controller these are of, asked once a connection. */
    internal fun wiredXbox(d: InputDevice, plugged: () -> List<Pair<Int, Int>>?): Boolean =
        wired ?: (d.vendorId == 0x045e && d.productId == 0x028e && RumbleTo.ownUnderWiredId(d.vendorId, d.productId, plugged())).also { wired = it }

    fun say(): String = if (ids.isEmpty()) "no motor" else "motors $ids" + if (hasStrength) ", strength works" else ", full strength only"

    companion object {
        /** By device id, for as long as Android keeps the same device under it (each look is a call to the system). */
        private val known = HashMap<Int, Pair<InputDevice, Motors>>()

        fun of(d: InputDevice): Motors = synchronized(known) {
            known[d.id]?.takeIf { it.first === d }?.let { return it.second }
            known.keys.retainAll(InputDevice.getDeviceIds().toHashSet())
            val m = if (Build.VERSION.SDK_INT >= 31) d.vibratorManager.let { vm ->
                    val v = vm.vibratorIds.map { it to vm.getVibrator(it) }.filter { it.second.hasVibrator() }
                    Motors(v.map { it.first }, v.any { it.second.hasAmplitudeControl() }, v.map { Single(it.second) })
                } else one(@Suppress("DEPRECATION") d.vibrator)
            known[d.id] = d to m
            m
        }

        @Volatile private var own: Motors? = null

        /** Always the same one: two players on it are seen to share it. */
        fun handheld(context: Context): Motors = own ?: one(if (Build.VERSION.SDK_INT >= 31)
            (context.applicationContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).also { own = it }

        private fun one(v: Vibrator) = if (v.hasVibrator()) Motors(listOf(0), v.hasAmplitudeControl(), listOf(Single(v))) else Motors(emptyList(), false, emptyList())
    }

    private class Single(private val v: Vibrator) : Shaker {
        override fun start(ms: Long, amplitude: Int) = v.vibrate(VibrationEffect.createOneShot(ms, amplitude))
        override fun stop() = v.cancel()
    }
}
