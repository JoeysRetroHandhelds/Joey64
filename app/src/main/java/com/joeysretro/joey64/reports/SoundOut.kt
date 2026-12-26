package com.joeysretro.joey64.reports

import android.media.AudioDeviceInfo
import org.json.JSONObject

/**
 * The kind of output a play's sound went to, never its name or address. [code]: soundstats::Out in sound_stats.h. A report
 * says only the four with an [id], as "What's sent" does; another one (a TV over HDMI) is left out of it.
 */
enum class SoundOut(val code: Int, val id: String) {
    Unknown(0, ""), Speaker(1, "speaker"), Wired(2, "wired"), Bluetooth(3, "bluetooth"), Usb(4, "usb"), Other(5, "");

    companion object {
        fun of(type: Int): SoundOut = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> Speaker
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_LINE_ANALOG -> Wired
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID -> Bluetooth
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> Usb
            else -> Other
        }
    }
}

/** How late a play's sound ran: the report's "sound" (server/reports/src/validate.js soundPart). A number not known is left out. */
object SoundReport {
    /** Name, index in NativeBridge.sessionStats, the largest value the server takes, decimals kept. */
    private val NUMBERS = listOf(
        Num("start", 18, 1000.0), Num("high", 19, 1000.0), Num("low", 20, 1000.0), Num("end", 21, 1000.0),
        Num("raisedSlow", 22, 1e6), Num("raisedNear", 23, 1e6), Num("raisedFull", 24, 1e6),
        Num("device", 25, 5000.0), Num("deviceMax", 26, 5000.0), Num("mode", 27, 100.0), Num("burstMs", 28, 1000.0, true),
        Num("changes", 31, 1e6))
    private class Num(val name: String, val at: Int, val max: Double, val decimal: Boolean = false)

    /** From the host's numbers; null: no sound numbers (an older host, or no stats window yet). */
    fun of(v: DoubleArray): JSONObject? {
        if (v.size < 32 || v[18].isNaN() || v[18] < 0) return null
        return JSONObject().apply {
            for (n in NUMBERS) number(n, v[n.at])?.let { put(n.name, it) }
            if (v[29] >= 0) put("exclusive", v[29] >= 1)
            SoundOut.entries.firstOrNull { it.code == v[30].toInt() && it.id.isNotEmpty() }?.let { put("out", it.id) }
        }
    }

    /** A kept one as the server takes it: known fields only, in range. */
    fun clean(o: JSONObject): JSONObject? = JSONObject().apply {
        for (n in NUMBERS) if (o.has(n.name)) number(n, o.optDouble(n.name))?.let { put(n.name, it) }
        if (o.has("exclusive")) put("exclusive", o.optBoolean("exclusive"))
        o.optString("out").takeIf { x -> x.isNotEmpty() && SoundOut.entries.any { it.id == x } }?.let { put("out", it) }
    }.takeIf { it.length() > 0 }

    private fun number(n: Num, v: Double): Number? = when {
        v.isNaN() || v < 0 -> null
        n.decimal -> Math.round(v.coerceAtMost(n.max) * 10) / 10.0
        else -> Math.round(v.coerceAtMost(n.max))
    }
}
