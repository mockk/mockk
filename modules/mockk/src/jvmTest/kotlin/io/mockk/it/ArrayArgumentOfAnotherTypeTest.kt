package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * An argument that is an array of another type than the expected array does not match it.
 * The comparison used to cast it to the type of the expected array and threw a ClassCastException.
 */
class ArrayArgumentOfAnotherTypeTest {
    interface Sink {
        fun take(value: Any): Int
    }

    private val sink =
        mockk<Sink> {
            every { take(any()) } returns 0
        }

    @Test
    fun primitiveArrayStubDoesNotMatchAnArrayOfAnotherType() {
        every { sink.take(intArrayOf(1, 2)) } returns 1

        assertEquals(1, sink.take(intArrayOf(1, 2)))
        assertEquals(0, sink.take(longArrayOf(1, 2)))
        assertEquals(0, sink.take(arrayOf(1, 2)))
    }

    @Test
    fun objectArrayStubDoesNotMatchAPrimitiveArray() {
        every { sink.take(arrayOf(1, 2)) } returns 1

        assertEquals(1, sink.take(arrayOf(1, 2)))
        assertEquals(0, sink.take(intArrayOf(1, 2)))
    }

    @Test
    fun objectArraysOfDifferentClassesStillCompareByContent() {
        every { sink.take(arrayOf<Any>("a", "b")) } returns 1

        assertEquals(1, sink.take(arrayOf("a", "b")))
    }

    @Test
    fun verificationFailsInsteadOfThrowingForAnArrayOfAnotherType() {
        sink.take(longArrayOf(1, 2))

        assertFailsWith<AssertionError> {
            verify { sink.take(intArrayOf(1, 2)) }
        }
    }
}
