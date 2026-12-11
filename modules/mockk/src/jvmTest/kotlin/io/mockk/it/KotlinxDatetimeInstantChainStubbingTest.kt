package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A relaxed mock hands back a real epoch `kotlinx.datetime.Instant` (#1220). While a block is
 * recorded, a call that returns an instant must still get a temporary mock, as one returning a
 * collection or an Optional does (#565, #1667), so that a call chained on the instant is recorded too.
 */
class KotlinxDatetimeInstantChainStubbingTest {
    interface Clock {
        fun now(): Instant
    }

    private fun Clock.nowMillis(): Long = now().toEpochMilliseconds()

    @Test
    fun stubCallChainedOnInstant() {
        val clock = mockk<Clock>()

        every { clock.now().toEpochMilliseconds() } returns 1_000L

        assertEquals(1_000L, clock.now().toEpochMilliseconds())
    }

    @Test
    fun stubExtensionGoingThroughInstant() {
        val clock = mockk<Clock>()

        every { clock.nowMillis() } returns 1_000L

        assertEquals(1_000L, clock.nowMillis())
    }

    @Test
    fun verifyCallChainedOnInstant() {
        val clock = mockk<Clock>()
        every { clock.now().toEpochMilliseconds() } returns 1_000L

        clock.now().toEpochMilliseconds()

        verify(exactly = 1) { clock.now().toEpochMilliseconds() }
    }

    @Test
    fun relaxedMockStillReturnsRealEpochInstant() {
        val clock = mockk<Clock>(relaxed = true)

        assertEquals(Instant.fromEpochMilliseconds(0), clock.now())
    }
}
