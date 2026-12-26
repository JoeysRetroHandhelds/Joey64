package com.joeysretro.joey64.controls

import com.joeysretro.joey64.controls.RumbleTo.Dev
import com.joeysretro.joey64.controls.RumbleTo.Target
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which motor a player's Rumble Pak shakes. */
class RumbleTest {
    private val pad = DeviceChoice.Pad("8bitdo", "8BitDo Pro 2")
    private val builtIn = Dev(1, "Retroid Pocket Controller", builtIn = true, passedOn = false, motors = 0)
    private fun outside(id: Int, motors: Int, name: String = "8BitDo Pro 2", passedOn: Boolean = false) = Dev(id, name, false, passedOn, motors)
    private fun pick(choice: DeviceChoice, playing: List<Int> = emptyList(), theirs: List<Int> = emptyList(), touch: Boolean = false,
                     devs: List<Dev> = listOf(builtIn), others: Set<Int> = emptySet(), on: RumbleOn = RumbleOn.Controller) =
        RumbleTo.pick(on, choice, playing, theirs, touch, devs, others)

    @Test fun anOutsideControllerShakesItself() {
        val devs = listOf(builtIn, outside(7, 2))
        assertEquals(Target.Pad(7), pick(pad, listOf(7), devs = devs))
        // Not pressed yet.
        assertEquals(Target.Pad(7), pick(pad, theirs = listOf(7), devs = devs))
    }

    @Test fun anOutsideControllerWithoutAMotorShakesNothing() {
        assertEquals(Target.Nothing, pick(pad, listOf(7), devs = listOf(builtIn, outside(7, 0))))
        assertEquals(Target.Nothing, pick(pad, theirs = listOf(7), devs = listOf(builtIn, outside(7, 0, passedOn = true))))
        // Not even on a phone, where it plays as the player with the built-in controls.
        assertEquals(Target.Nothing, pick(DeviceChoice.BuiltIn, listOf(7), devs = listOf(outside(7, 0))))
        // Nor when it isn't connected.
        assertEquals(Target.Nothing, pick(pad))
    }

    @Test fun theBuiltInControlsShakeThisDevice() {
        assertEquals(Target.Handheld, pick(DeviceChoice.BuiltIn, listOf(1)))
        assertEquals(Target.Handheld, pick(DeviceChoice.BuiltIn, theirs = listOf(1)))
        // An AYN's own pad reports this device's motor as its own.
        assertEquals(Target.Pad(1), pick(DeviceChoice.BuiltIn, listOf(1), devs = listOf(builtIn.copy(motors = 1))))
        // Beside a controller another player has.
        assertEquals(Target.Handheld, pick(DeviceChoice.BuiltIn, listOf(1), devs = listOf(builtIn, outside(7, 2)), others = setOf(1, 7)))
    }

    @Test fun touchOnlyShakesThePhone() {
        assertEquals(Target.Handheld, pick(DeviceChoice.BuiltIn, devs = emptyList()))
        assertEquals(Target.Handheld, pick(DeviceChoice.BuiltIn, touch = true, devs = emptyList()))
        // The touch controls taken up with a controller connected, and after it went.
        assertEquals(Target.Handheld, pick(pad, listOf(7), touch = true, devs = listOf(outside(7, 2))))
        assertEquals(Target.Handheld, pick(pad, touch = true, devs = emptyList()))
        assertEquals(Target.Nothing, pick(pad, touch = true, devs = emptyList(), on = RumbleOn.Off))
    }

    @Test fun aTvsPlayersShakeTheirOwn() {
        val devs = listOf(outside(3, 1, "Xbox Wireless Controller"), outside(4, 0))
        assertEquals(Target.Pad(3), pick(DeviceChoice.Pad("x", "Xbox Wireless Controller"), listOf(3), devs = devs))
        assertEquals(Target.Nothing, pick(pad, listOf(4), devs = devs, others = setOf(3, 4)))
        assertEquals(Target.Nothing, pick(DeviceChoice.None, devs = devs))
    }

    @Test fun aControllerThatWentAndBackToTheBuiltInControls() {
        // Use built-in controls: the player presses the built-in pad while the row still has the controller.
        assertEquals(Target.Handheld, pick(pad, listOf(1)))
        // Both pressed: the last one used.
        val devs = listOf(builtIn, outside(7, 2))
        assertEquals(Target.Handheld, pick(pad, listOf(1, 7), devs = devs))
        assertEquals(Target.Pad(7), pick(pad, listOf(7, 1), devs = devs))
        // A device id that went doesn't count.
        assertEquals(Target.Pad(7), pick(pad, listOf(9, 7), devs = devs))
    }

    @Test fun thisDeviceAndOff() {
        val devs = listOf(builtIn, outside(7, 2))
        assertEquals(Target.Handheld, pick(pad, listOf(7), devs = devs, on = RumbleOn.Device))
        assertEquals(Target.Nothing, pick(pad, listOf(7), devs = devs, on = RumbleOn.Off))
        assertEquals(Target.Nothing, pick(DeviceChoice.BuiltIn, listOf(1), on = RumbleOn.Off))
    }

    @Test fun aPassedOnControllerUsesTheRealOnesMotor() {
        val copy = outside(8, 1, passedOn = true)
        assertEquals(Target.Pad(7), pick(pad, listOf(8), devs = listOf(builtIn, outside(7, 2), copy), others = setOf(8)))
        assertEquals(Target.Pad(7), pick(pad, listOf(8), devs = listOf(outside(7, 2, "8bitdo pro 2"), copy.copy(motors = 0))))
        // Not one that plays by itself, has another name, has no motor, or two that could be it.
        assertEquals(Target.Pad(8), pick(pad, listOf(8), devs = listOf(outside(7, 2), copy), others = setOf(7, 8)))
        assertEquals(Target.Pad(8), pick(pad, listOf(8), devs = listOf(outside(7, 2, "Xbox Wireless Controller"), copy)))
        assertEquals(Target.Nothing, pick(pad, listOf(8), devs = listOf(outside(7, 0), copy.copy(motors = 0))))
        assertEquals(Target.Pad(8), pick(pad, listOf(8), devs = listOf(outside(6, 2), outside(7, 2), copy)))
        // Nor with two copies of that name: no telling whose it is.
        val two = listOf(outside(9, 1), copy.copy(id = 7, motors = 0), copy.copy(motors = 0))
        for (id in listOf(7, 8)) assertEquals(Target.Nothing, pick(pad, listOf(id), devs = two, others = setOf(7, 8)))
        // A real one never takes the copy's.
        assertEquals(Target.Nothing, pick(pad, listOf(7), devs = listOf(outside(7, 0), copy)))
    }

    @Test fun aHandheldsOwnPadUnderAWiredXboxPadsId() {
        assertEquals(true, RumbleTo.ownUnderWiredId(0x045e, 0x028e, emptyList()))
        assertEquals(true, RumbleTo.ownUnderWiredId(0x045e, 0x028e, listOf(0x0bda to 0x8153)))
        // One plugged in, another controller, and Android not saying.
        assertEquals(false, RumbleTo.ownUnderWiredId(0x045e, 0x028e, listOf(0x045e to 0x028e)))
        assertEquals(false, RumbleTo.ownUnderWiredId(0x045e, 0x0b13, emptyList()))
        assertEquals(false, RumbleTo.ownUnderWiredId(0x045e, 0x028e, null))
    }

    @Test fun runningMotorsFollowThePlayers() {
        val log = ArrayList<String>()
        fun next(m: RumbleMix<String>, vararg p: Pair<Int, Pair<String, Int>>): List<String> { log.clear(); m.set(mapOf(*p)); return log.toList() }
        val m = RumbleMix<String>({ t, pct -> log += "$t $pct" }, { log += "$it off" })
        assertEquals(listOf("pad 100"), next(m, 0 to ("pad" to 100)))
        assertEquals(emptyList<String>(), next(m, 0 to ("pad" to 100)))
        // Taken up on the touch controls in the middle of a rumble, and back.
        assertEquals(listOf("pad off", "device 100"), next(m, 0 to ("device" to 100)))
        assertEquals(listOf("device off", "pad 100"), next(m, 0 to ("pad" to 100)))
        // Two players on this device: the stronger, and it goes on for the one who's left.
        assertEquals(listOf("pad off", "device 100"), next(m, 0 to ("device" to 100), 1 to ("device" to 30)))
        assertEquals(listOf("device 30"), next(m, 1 to ("device" to 30)))
        assertEquals(listOf("device 30"), next(m, 0 to ("device" to 30), 1 to ("device" to 30)))
        assertEquals(emptyList<String>(), next(m, 1 to ("device" to 30)))
        assertEquals(listOf("device off"), next(m))
        assertEquals(emptyList<String>(), next(m))
    }

    /** Android's input service: what vibrates on each device, by the token that started it. Another token's cancel does nothing. */
    private class InputService {
        val running = HashMap<Int, Pair<Any, Int>>()
        fun handle(device: Int) = object : Shaker {
            override fun start(ms: Long, amplitude: Int) { running[device] = this to amplitude }
            override fun stop() { if (running[device]?.first === this) running.remove(device) }
        }
        /** A controller as Android gives it: a Vibrator for each motor, each with its own token, that shakes them all. */
        fun pad(device: Int, motors: Int) = Motors((0 until motors).toList(), true, List(motors) { handle(device) })
    }

    @Test fun everyOffStopsTheMotors() {
        for (motors in 1..3) {
            val service = InputService()
            val pad = service.pad(7, motors)
            val mix = RumbleMix<Motors>({ m, pct -> m.shake(pct) }, { it.stop() })
            fun vibrating() = service.running.mapValues { it.value.second }
            // On and off again and again, as a game that pulses it.
            repeat(3) {
                mix.set(mapOf(0 to (pad to 50)))
                assertEquals(mapOf(7 to 127), vibrating())
                mix.set(emptyMap())
                assertEquals("$motors motors", emptyMap<Int, Int>(), vibrating())
            }
            // The strength changed while it runs, then off.
            mix.set(mapOf(0 to (pad to 50))); mix.set(mapOf(0 to (pad to 20)))
            assertEquals(mapOf(7 to 51), vibrating())
            mix.set(emptyMap())
            assertEquals(emptyMap<Int, Int>(), vibrating())
            // Android describes the controller anew while it runs, or another one takes over: the old one stops.
            val anew = service.pad(7, motors); val other = service.pad(8, 1)
            mix.set(mapOf(0 to (pad to 50))); mix.set(mapOf(0 to (anew to 50)))
            assertEquals(mapOf(7 to 127), vibrating())
            mix.set(mapOf(0 to (other to 50)))
            assertEquals(mapOf(8 to 127), vibrating())
            mix.set(emptyMap())
            assertEquals(emptyMap<Int, Int>(), vibrating())
        }
    }

    @Test fun noMotorNothingToShake() {
        Motors(emptyList(), false, emptyList()).run { shake(100); stop() }
    }
}
