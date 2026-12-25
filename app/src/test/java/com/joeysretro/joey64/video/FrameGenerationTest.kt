package com.joeysretro.joey64.video

import com.joeysretro.joey64.video.FrameGeneration.Engine
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameGenerationTest {
    private val us = "20b854b239203baf6c961b850a4a51a2"
    @Test fun isolatedTwentyHzProbe() {
        val id = "5bd1fe107bf8106b2ab6650abecd54d6"
        val probe = "N64_FRAMEGEN=probe20"
        assertEquals(Engine.P2, pick(probe, id))
        assertEquals(Engine.OFF, pick(probe, id, dev=false))
        assertEquals(Engine.OFF, pick(probe, id, code=true))
        assertEquals(Engine.OFF, pick(probe, id, room=true))
        assertEquals(Engine.OFF, pick(probe, id, parallel=false))
        assertEquals(Engine.OFF, pick(probe, us))
        assertEquals(Engine.OFF, pick(probe, "3A67D9986F54EB282924FCA4CD5F6DFF"))
        assertEquals(Engine.OFF, pick("$probe,N64_INTERP_IDENT=1", id))
        assertEquals(Engine.OFF, pick("$probe,N64_FRAMEGEN=ls", id, ready=true))
        assertEquals(Engine.OFF, FrameGeneration.route(true, probe, id, true, false, false, false, 120))
    }
    @Test fun isolatedKartProbe() {
        val id = "3a67d9986f54eb282924fca4cd5f6dff"
        val probe = "N64_FRAMEGEN=probe30"
        assertEquals(Engine.P2, pick(probe, id))
        assertEquals(Engine.OFF, pick(probe, id, dev=false))
        assertEquals(Engine.OFF, pick(probe, id, code=true))
        assertEquals(Engine.OFF, pick(probe, id, room=true))
        assertEquals(Engine.OFF, pick(probe, id, parallel=false))
        assertEquals(Engine.OFF, pick(probe, us))
        assertEquals(Engine.OFF, pick(probe, "5BD1FE107BF8106B2AB6650ABECD54D6"))
        assertEquals(Engine.OFF, pick("$probe,N64_INTERP_IDENT=1", id))
        assertEquals(Engine.OFF, pick("$probe,N64_FRAMEGEN=ls", id, ready=true))
        assertEquals(Engine.OFF, FrameGeneration.route(true, probe, id, true, false, false, false, 120))
    }
    @Test fun surveyTakesAnyGameInDevOnly() {
        val s = "N64_FRAMEGEN=survey"
        for (id in listOf(us, "00000000000000000000000000000000")) {
            assertEquals(Engine.P2, pick(s, id))
            assertEquals(Engine.OFF, pick(s, id, dev=false))
            assertEquals(Engine.OFF, pick(s, id, room=true))
            assertEquals(Engine.OFF, pick(s, id, code=true))
            assertEquals(Engine.OFF, pick(s, id, parallel=false))
            assertEquals(Engine.OFF, pick("$s,N64_FRAMEGEN=ls", id, ready=true))
        }
    }
    @Test fun candidateOnlyWithUniqueIdentityRequest() {
        val validate = "N64_FRAMEGEN=validate,N64_INTERP_IDENT=1"
        for (id in listOf("753437D0D8ADA1D12F3F9CF0F0A5171F", "5BD1FE107BF8106B2AB6650ABECD54D6",
                          "3A67D9986F54EB282924FCA4CD5F6DFF")) {
            assertEquals(Engine.P2, pick(validate, id.lowercase()))
            for (request in listOf("N64_FRAMEGEN=p2", "N64_INTERP=1", "N64_FRAMEGEN=validate",
                                   "$validate,N64_INTERP_IDENT=0", "$validate,N64_FRAMEGEN=ls"))
                assertEquals(Engine.OFF, pick(request, id))
            assertEquals(Engine.OFF, pick(validate, id, room=true))
        }
    }
    private fun pick(env: String?, game: String? = us, dev: Boolean = true, parallel: Boolean = true,
                     room: Boolean = false, code: Boolean = false, ready: Boolean = false) =
        FrameGeneration.route(dev, env, game, parallel, room, code, ready)

    @Test fun exactPilotOnly() {
        assertEquals(Engine.P2, pick("N64_INTERP=1"))
        assertEquals(Engine.P2, pick("X=1,N64_FRAMEGEN=p2"))
        assertEquals(Engine.OFF, pick("N64_FRAMEGEN=p2", us.dropLast(1)+"3"))
        assertEquals(Engine.OFF, pick(null))
    }

    @Test fun oneEngineOnly() {
        assertEquals(Engine.OFF, pick("N64_FRAMEGEN=ls"))
        assertEquals(Engine.LS, pick("N64_FRAMEGEN=ls", ready=true))
        assertEquals(Engine.OFF, pick("N64_FRAMEGEN=ls,N64_INTERP=1", ready=true))
        assertEquals(Engine.OFF, pick("N64_FRAMEGEN=p2,N64_FRAMEGEN=ls", ready=true))
    }

    @Test fun p2UsesMeasuredCadenceEvenWithCodes() {
        assertEquals(Engine.P2, pick("N64_FRAMEGEN=p2", code=true))
        assertEquals(Engine.P2, pick("N64_INTERP=1", code=true))
        assertEquals(Engine.OFF, pick("N64_FRAMEGEN=ls", code=true, ready=true))
    }

    @Test fun unsupportedSessionsStayOff() {
        for (request in listOf("N64_INTERP=1", "N64_FRAMEGEN=p2", "N64_FRAMEGEN=ls")) {
            assertEquals(Engine.OFF, pick(request, parallel=false, ready=true))
            assertEquals(Engine.OFF, pick(request, dev=false, ready=true))
            assertEquals(Engine.OFF, pick(request, room=true, ready=true))
            assertEquals(Engine.OFF, pick(request, game=null, ready=true))
        }
    }
    @Test fun targetAndBudget() {
        fun p(real: Int, target: Int, display: Int = target, budget: Int = 5) =
            FrameGeneration.fractions(real, target, display, budget, Engine.P2)
        assertEquals(listOf(.25f,.5f,.75f), p(30,120))
        assertEquals(5, p(20,120).size)
        assertEquals(listOf(.5f), p(60,120))
        assertEquals(0, p(60,60).size)
        assertEquals(0, p(30,120,60).size)
        assertEquals(0, p(30,120,budget=0).size)
        assertEquals(listOf(.5f), p(30,120,budget=1))
        assertEquals(3, FrameGeneration.fractions(20,120,120,5,Engine.LS).size)
        assertEquals(Engine.LS, FrameGeneration.route(true,"N64_FRAMEGEN=ls",us,true,false,true,true,120))
    }
}
