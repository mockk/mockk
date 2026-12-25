package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A vararg of a boxed or generic type (`vararg Boolean?`, `vararg T`) is passed as an object array.
 * Its matchers must be told apart as well as those of a `vararg Boolean`, whose elements have only two
 * possible signature values. Each case is repeated on fresh mocks, because a matcher that is tied to the
 * wrong element only fails when the random signature values of the recording collide.
 */
class BoxedVarargMatchersTest {
    interface Flags {
        fun nullableFlags(vararg flags: Boolean?): Int

        fun <T> items(vararg items: T): Int
    }

    @Test
    fun matchesAnyNullableBooleans() {
        repeat(REPEATS) {
            val mock = mockk<Flags>()
            every { mock.nullableFlags(any(), any()) } returns 1

            assertEquals(1, mock.nullableFlags(true, false))
            assertEquals(1, mock.nullableFlags(false, true))
        }
    }

    @Test
    fun matchesAnyGenericBooleans() {
        repeat(REPEATS) {
            val mock = mockk<Flags>()
            every { mock.items<Boolean>(any(), any()) } returns 1

            assertEquals(1, mock.items(true, false))
            assertEquals(1, mock.items(false, true))
        }
    }

    @Test
    fun matchesAnyGenericNullableBooleansCalledWithNulls() {
        repeat(REPEATS) {
            val mock = mockk<Flags>()
            every { mock.items<Boolean?>(any(), any()) } returns 1

            assertEquals(1, mock.items<Boolean?>(null, null))
            assertEquals(1, mock.items<Boolean?>(true, null))
        }
    }

    @Test
    fun matchesNullableBooleanNextToAnyMatcher() {
        repeat(REPEATS) {
            val mock = mockk<Flags>()
            every { mock.nullableFlags(true, any()) } returns 1
            every { mock.nullableFlags(false, any()) } returns 2

            assertEquals(1, mock.nullableFlags(true, false))
            assertEquals(1, mock.nullableFlags(true, true))
            assertEquals(2, mock.nullableFlags(false, false))
        }
    }

    @Test
    fun verifiesAnyNullableBooleans() {
        repeat(REPEATS) {
            val mock = mockk<Flags>(relaxed = true)
            mock.nullableFlags(true, false)

            verify { mock.nullableFlags(any(), any()) }
        }
    }

    private companion object {
        const val REPEATS = 50
    }
}
