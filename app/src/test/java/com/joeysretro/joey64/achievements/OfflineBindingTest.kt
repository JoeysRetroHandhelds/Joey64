package com.joeysretro.joey64.achievements

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.*

class OfflineBindingTest {
    @Test fun evaluationChangeInvalidatesReadinessWithoutCreatingASecondSender() {
        var clears = 0
        val b = OfflineBinding<Any> { clears++ }
        b.optionsChanged()
        assertEquals(0, clears)
        b.bind(Any(), "Fixture", false)
        val lease = b.connected("Fixture")!!
        lease.sending.set(true)
        val before = b.revision.value
        b.optionsChanged()
        assertEquals(before + 1, b.revision.value)
        assertEquals(2, clears)
        assertSame(lease, b.connected("Fixture"))
        assertTrue(lease.sending.get())
    }

    @Test fun reconnectAndSwitchNeverReviveAnOldLease() {
        var clears=0
        val b=OfflineBinding<Any> { clears++ }
        val source=Any()
        b.bind(source,"Fixture",true)
        val first=b.acquire("fixture")!!
        assertNull(b.acquire("Other"))
        b.transition("Fixture",true)
        assertEquals(1,clears)
        b.transition("Fixture",false)
        assertNull(b.acquire("Fixture"))
        b.transition("Fixture",true)
        assertFalse(b.current(first,"Fixture"))
        val second=b.acquire("Fixture")!!
        b.transition("Other",true)
        val other=b.acquire("Other")!!
        b.transition("Fixture",true)
        assertFalse(b.current(second,"Fixture"))
        assertFalse(b.current(other,"Other"))
        b.signedOut()
        assertNull(b.acquire(null))
        assertNull(b.acquire("Fixture"))
        b.bind(null,"Fixture",true)
        b.transition("Fixture",true)
        assertNull(b.acquire("Fixture"))
    }

    @Test fun staleBackgroundLookupCannotPublishOnReturnToSameProfile() {
        val b=OfflineBinding<String> {}
        b.bind("local","Fixture",true)
        val waiting=CountDownLatch(1)
        val resume=CountDownLatch(1)
        val task=FutureTask<Boolean> {
            val lease=b.acquire("Fixture")!!
            waiting.countDown()
            check(resume.await(5,TimeUnit.SECONDS))
            b.current(lease,"Fixture")
        }
        Thread(task).start()
        try {
            assertTrue(waiting.await(5,TimeUnit.SECONDS))
            b.signedOut()
            b.transition("Fixture",true)
        } finally { resume.countDown() }
        assertFalse(task.get(5,TimeUnit.SECONDS))
    }
}
