package io.mockk.it

import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Currency
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * MockK logs through the logging framework of the tested project. The handler here takes the time of
 * an event from `Clock.systemUTC()`, as Logback does.
 */
class LoggingFrameworkCallsStaticMockTest {
    private val stubbedClock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    private val eventTimes = mutableListOf<Instant>()
    private val logger = Logger.getLogger("io.mockk")
    private val handler =
        object : Handler() {
            override fun publish(record: LogRecord) {
                eventTimes.add(Clock.systemUTC().instant())
            }

            override fun flush() = Unit

            override fun close() = Unit
        }

    @BeforeTest
    fun setUp() {
        logger.level = Level.ALL
        logger.useParentHandlers = false
        logger.addHandler(handler)
        mockkStatic(Clock::class)
    }

    @AfterTest
    fun tearDown() {
        logger.removeHandler(handler)
        logger.useParentHandlers = true
        logger.level = null
        unmockkStatic(Clock::class)
    }

    @Test
    fun `static mock of a function the logging framework calls is stubbed and verified`() {
        every { Clock.systemUTC() } returns stubbedClock

        assertEquals(stubbedClock, Clock.systemUTC())

        verify(exactly = 1) { Clock.systemUTC() }
        assertTrue(eventTimes.isNotEmpty())
        assertTrue(eventTimes.all { it > Instant.EPOCH }, "log events should carry the real time: $eventTimes")
    }

    @Test
    fun `creating another mock does not use up the answers of a static mock`() {
        val otherClock = Clock.fixed(Instant.EPOCH.plusSeconds(1), ZoneOffset.UTC)
        every { Clock.systemUTC() } returnsMany listOf(stubbedClock, otherClock)
        eventTimes.clear()

        mockkStatic(Currency::class)
        unmockkStatic(Currency::class)

        assertTrue(eventTimes.isNotEmpty())
        assertEquals(stubbedClock, Clock.systemUTC())
        assertEquals(otherClock, Clock.systemUTC())
        verify(exactly = 2) { Clock.systemUTC() }
    }
}
