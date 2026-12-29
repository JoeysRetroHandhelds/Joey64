package com.joeysretro.joey64.companion

/** GoldenEye has no objective list during multiplayer. Use fixed addresses
 * until there is a mission to follow. Never relax the solo pointer checks. */
internal class ScorePlans(private val solo: PagePlan) {
    val scores: PagePlan
    private var missingSince: Long? = null
    private var current: PagePlan

    init {
        val fields = linkedMapOf<String, Int>()
        fields["objectiveList"] = 0x75d30
        fields["stage"] = 0x2a8f4
        fields["difficulty"] = 0x2a8fc
        fields["ticks"] = 0x79a20
        fields["multiFlag"] = 0x7a0a8
        fields["scenario"] = 0x2b540
        for (i in 0..3) {
            fields["slot$i"] = 0x79ee0 + i*4
            for (j in 0..3) fields["kill$i$j"] = 0x79ef0 + i*0x70 + 0x24 + 4*j
        }
        scores = PagePlan(fields.keys.toList(), fields.values.flatMap { Versus.word(it) }.toIntArray())
        current = scores
    }

    fun change(sample: IntArray?, time: Long): PagePlan? {
        if (sample != null && sample.size != current.names.size + 2) return null
        if (current === scores) {
            if (sample == null || sample[0] ushr 23 != 0x100 || sample[2] !in 0..3) return null
            current = solo
        } else {
            if (sample != null) {
                missingSince = null
                return null
            }
            val since = missingSince ?: time.also { missingSince = it }
            if (time - since < 375L) return null
            current = scores
        }
        missingSince = null
        return current
    }
}
