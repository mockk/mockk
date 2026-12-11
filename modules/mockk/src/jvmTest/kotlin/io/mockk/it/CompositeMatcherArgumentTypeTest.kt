package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/**
 * A typed matcher inside `or`, `and` or `not` must not match an argument of another type,
 * the same as a top-level typed matcher, instead of throwing a ClassCastException.
 */
class CompositeMatcherArgumentTypeTest {
    interface Sink {
        fun take(value: Any): Int
    }

    private val sink =
        mockk<Sink> {
            every { take(any()) } returns 0
        }

    @Test
    fun orMatchesItsOtherOperandWhenTheArgumentHasAnotherType() {
        every { sink.take(or(more(5), eq("text"))) } returns 1

        assertEquals(1, sink.take("text"))
        assertEquals(1, sink.take(7))
        assertEquals(0, sink.take(3))
        assertEquals(0, sink.take("other"))
    }

    @Test
    fun andDoesNotMatchAnArgumentOfAnotherType() {
        every { sink.take(and(more(5), less(10))) } returns 1

        assertEquals(1, sink.take(7))
        assertEquals(0, sink.take("text"))
    }

    @Test
    fun notMatchesAnArgumentOfAnotherType() {
        every { sink.take(not(more(5))) } returns 1

        assertEquals(1, sink.take("text"))
        assertEquals(1, sink.take(3))
        assertEquals(0, sink.take(7))
    }

    @Test
    fun orDoesNotPassAnArgumentOfAnotherTypeToATypedLambda() {
        every { sink.take(or(match<Int> { it > 5 }, eq("text"))) } returns 1

        assertEquals(1, sink.take("text"))
        assertEquals(1, sink.take(7))
        assertEquals(0, sink.take("other"))
    }

    @Test
    fun notDoesNotCaptureAnArgumentOfAnotherTypeIntoASlot() {
        val captured = slot<Int>()
        every { sink.take(not(capture(captured))) } returns 1

        assertEquals(1, sink.take("text"))
        assertFalse(captured.isCaptured)
    }

    @Test
    fun orCapturesOnlyArgumentsOfTheSlotType() {
        val captured = slot<Int>()
        every { sink.take(or(capture(captured), eq("text"))) } returns 1

        assertEquals(1, sink.take("text"))
        assertFalse(captured.isCaptured)
        assertEquals(1, sink.take(7))
        assertEquals(7, captured.captured)
    }

    @Test
    fun orCapturesOnlyArgumentsOfTheListType() {
        val captured = mutableListOf<Int>()
        every { sink.take(or(capture(captured), eq("text"))) } returns 1

        assertEquals(1, sink.take("text"))
        assertEquals(1, sink.take(7))
        assertEquals(listOf(7), captured)
    }

    @Test
    fun verificationWithAnArgumentOfAnotherTypeFails() {
        sink.take("other")

        assertFailsWith<AssertionError> {
            verify { sink.take(or(more(5), eq("text"))) }
        }
    }
}
