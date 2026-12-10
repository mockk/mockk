package io.mockk.it

import io.mockk.ConstantMatcher
import io.mockk.EqMatcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The array() matcher compares each element of an array argument with a matcher.
 * An argument that is not an array does not match it.
 */
class ArrayMatcherTest {
    interface Sink {
        fun take(value: Any): Int
    }

    private val sink =
        mockk<Sink> {
            every { take(any()) } returns 0
        }

    @Test
    fun matchesTheElementsOfAPrimitiveArray() {
        every { sink.take(array<IntArray>(EqMatcher(1), EqMatcher(2))) } returns 1

        assertEquals(1, sink.take(intArrayOf(1, 2)))
        assertEquals(0, sink.take(intArrayOf(1, 1)))
        assertEquals(0, sink.take(intArrayOf(1, 2, 3)))
    }

    @Test
    fun matchesTheElementsOfAnObjectArray() {
        every { sink.take(array<Array<String>>(EqMatcher("a"), ConstantMatcher(true))) } returns 1

        assertEquals(1, sink.take(arrayOf("a", "b")))
        assertEquals(0, sink.take(arrayOf("b", "a")))
    }

    @Test
    fun doesNotMatchAnArgumentThatIsNotAnArray() {
        every { sink.take(array<IntArray>(EqMatcher(1), EqMatcher(2))) } returns 1

        assertEquals(0, sink.take("text"))
        assertEquals(0, sink.take(listOf(1, 2)))
        assertEquals(1, sink.take(intArrayOf(1, 2)))
    }

    @Test
    fun anArgumentThatIsNotAnArrayCanMatchTheOtherSideOfAnOr() {
        every { sink.take(or(array<IntArray>(EqMatcher(1), EqMatcher(2)), eq("text"))) } returns 1

        assertEquals(1, sink.take("text"))
        assertEquals(1, sink.take(intArrayOf(1, 2)))
    }

    @Test
    fun verificationFailsInsteadOfThrowingForAnArgumentThatIsNotAnArray() {
        sink.take("text")

        assertFailsWith<AssertionError> {
            verify { sink.take(array<IntArray>(EqMatcher(1), EqMatcher(2))) }
        }
    }
}
