package com.joeysretro.joey64.companion

/** HUD slots are 132 bytes apart, character records 496. Empty HUD slots contain -1.
 * Choose the first occupied controller, keeping all values on that same controller. */
internal object DungeonPlayers {
    private val stats = listOf("strength", "speed", "magic", "armour")
    private val playerFields = stats + listOf("health", "exp", "keys", "potions", "turbo",
        "color0", "color1", "color2", "color3")

    fun select(row: MutableMap<String,Int>) = with(row) {
        val slot = (0..3).first { getValue("health_$it") != -1 }
        for (key in playerFields) this[key] = getValue("${key}_$slot")
        require(getValue("health") in 0..99999 && getValue("turbo") in 0..100)
        require(getValue("keys") in 0..99 && getValue("potions") in 0..99)
        require(getValue("exp") >= 0 && stats.all { getValue(it) in 1..9999 })

        // The optional maximum lives in a variable-length inventory. Its order
        // can reverse entering the shop. Never use another hero's health bar.
        val inventory = mutableMapOf<Int,Int>()
        for (i in 0 until 44) {
            val tag = getValue("tag$i")
            if ((tag and 65535) == 0 && (tag ushr 16) in 1..13)
                inventory[tag ushr 16] = getValue("value$i")
        }
        val maximum = inventory[13] ?: return@with
        if (maximum in 1..99999 && inventory[1] == getValue("health") &&
            inventory[9] == getValue("exp") && inventory[2] == getValue("strength") &&
            inventory[3] == getValue("speed") && inventory[4] == getValue("armour") &&
            inventory[5] == getValue("magic")) this["max"] = maximum
    }
}
