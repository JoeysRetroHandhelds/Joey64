package com.joeysretro.joey64.video

/** Private pilot. Exact game revision, never the file name or a shared save key. */
internal object FrameGeneration {
    enum class Engine { OFF, P2, LS }
    private val p2 = setOf("20B854B239203BAF6C961B850A4A51A2") // SM64 US, existing P2f pilot
    private const val oot = "5BD1FE107BF8106B2AB6650ABECD54D6"
    private const val kart = "3A67D9986F54EB282924FCA4CD5F6DFF"
    // Shadow validation does not qualify a game for normal P2.
    private val candidates = setOf(
        "753437D0D8ADA1D12F3F9CF0F0A5171F", // F-Zero X
        oot,
        kart
    )

    fun route(dev: Boolean, env: String?, md5: String?, parallel: Boolean,
              room: Boolean, fpsCode: Boolean, lsReady: Boolean, targetHz: Int = 60): Engine {
        if (!dev || !parallel || room || md5 == null) return Engine.OFF
        val fields = env.orEmpty().split(',').map { it.trim() }
        val identity = fields.filter { it.substringBefore('=').trim() == "N64_INTERP_IDENT" }
            .singleOrNull() == "N64_INTERP_IDENT=1"
        val requests = fields.filter {
            it.substringBefore('=').trim() in setOf("N64_FRAMEGEN", "N64_INTERP")
        }
        return when (requests.singleOrNull()) {
            "N64_FRAMEGEN=probe20", "N64_FRAMEGEN=probe30" -> if (!fpsCode && targetHz == 60 &&
                md5.uppercase() == (if (requests.single() == "N64_FRAMEGEN=probe20") oot else kart) &&
                fields.none { it.substringBefore('=').trim() == "N64_INTERP_IDENT" }) Engine.P2 else Engine.OFF
            "N64_FRAMEGEN=validate" -> if (identity && md5.uppercase() in candidates) Engine.P2 else Engine.OFF
            "N64_FRAMEGEN=p2", "N64_INTERP=1" -> if (md5.uppercase() in p2) Engine.P2 else Engine.OFF
            // Every game, for the family survey. Qualifies nothing for ordinary play.
            "N64_FRAMEGEN=survey" -> if (!fpsCode) Engine.P2 else Engine.OFF
            "N64_FRAMEGEN=ls" -> if (lsReady && (!fpsCode || targetHz == 120)) Engine.LS else Engine.OFF
            else -> Engine.OFF
        }
    }

    /** Planning only. A missing GPU budget or unverified display mode never grants extra slots. */
    fun fractions(realHz: Int, targetHz: Int, displayHz: Int, gpuSlots: Int, engine: Engine): List<Float> {
        if (engine == Engine.OFF || realHz <= 0 || targetHz !in setOf(60, 120) ||
            displayHz < targetHz || targetHz % realHz != 0 || gpuSlots <= 0) return emptyList()
        val cap = if (engine == Engine.LS) 3 else 5
        val count = minOf(targetHz / realHz - 1, gpuSlots, cap)
        return (1..count).map { it.toFloat() / (count + 1) }
    }
}
