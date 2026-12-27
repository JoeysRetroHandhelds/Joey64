package com.joeysretro.joey64.video

/**
 * A Resolution step (Settings › Video): [value] as it is saved ("2", "1.5"), and how many samples parallel-RDP draws for
 * each of the N64's pixels, [across] and [down]. A half step has one more down than across: 1.5x is 1 across and 2 down
 * (320 x 480), 2.5x 2 and 3, 3.5x 3 and 4. [name]: the screen size it draws at, shown beside it.
 */
data class ResStep(val value: String, val across: Int, val down: Int, val name: String? = null) {
    val samples: Int get() = across * down
    val native: Boolean get() = samples == 1
    /** parallel-RDP's option value: "4x", or "1x2" for 1 across and 2 down. */
    val option: String get() = if (across == down) "${across}x" else "${across}x$down"
    /** As it is shown while playing: "1.5x". */
    val label: String get() = if ('x' in value) value else "${value}x"
    /** As the pop-up names it, [name1x] for native. */
    fun shown(name1x: String): String = if (native) name1x else label
    /** As the choices show it: "3x 720p". */
    val title: String get() = if (name == null) label else "$label $name"
    /** One number for the core and for what is kept per step: the factor itself, or across + 16 x down. */
    val packed: Int get() = if (across == down) across else across or (down shl 4)
    /** The whole number the GPU rules and GLideN64 take: a half step counts as the next whole one. */
    val whole: Int get() = maxOf(across, down)
    /** The reports' scale: 1.5 for a half step. */
    val number: Number get() = if (across == down) across else (across + down) / 2.0

    companion object {
        val NATIVE = ResStep("1", 1, 1)
        /** Every step on offer, smallest first. */
        val ALL = listOf(NATIVE, ResStep("1.5", 1, 2), ResStep("2", 2, 2), ResStep("2.5", 2, 3), ResStep("3", 3, 3, "720p"),
            ResStep("3.5", 3, 4), ResStep("4", 4, 4), ResStep("5", 5, 5, "1080p"), ResStep("6", 6, 6, "1440p"), ResStep("8", 8, 8),
            ResStep("9", 9, 9, "4K"))
        /** What a step that can't run here falls back to, as before the steps between them: 8x, 4x, 2x, 1x. */
        val FALLBACK = ALL.filter { it.value in setOf("1", "2", "4", "8") }.reversed()

        /**
         * The step parallel-RDP starts at, before a GPU's cap: native in a netplay room and for a RetroArch preset that takes
         * the source size ([sourceSize]), whatever is [saved]; a dev start's own ([dev]) wins over the shader. Everything
         * picked by resolution at a start (the driver, the trial's key, the switches) goes by it.
         */
        fun atStart(saved: ResStep, dev: ResStep?, room: Boolean, sourceSize: Boolean): ResStep =
            if (room) NATIVE else dev ?: if (sourceSize) NATIVE else saved

        /** The step drawn at [scale] (across, + 16 x down, as NativeBridge.resolutionSettled gives it); null for none. */
        fun drawn(scale: Int): ResStep? {
            val across = scale and 15; val down = scale shr 4 and 15
            return if (across == 0 || down == 0) null else of(if (across == down) "${across}x" else "${across}x$down")
        }

        private val FORM = Regex("([1-9])x([1-9])?")

        /** A saved value ("1.5") or a core option's ("4x", "1x2"); null for anything else. */
        fun of(text: String?): ResStep? {
            val t = text?.trim() ?: return null
            ALL.firstOrNull { it.value == t || it.label == t || it.option == t }?.let { return it }
            // Not on offer (dev starts): 7x, 3x2.
            val m = FORM.matchEntire(if (t.length == 1) t + "x" else t) ?: return null
            val across = m.groupValues[1].toInt(); val down = m.groupValues[2].toIntOrNull() ?: across
            return ResStep(if (across == down) "$across" else t, across, down)
        }
    }
}
