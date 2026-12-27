package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.util.Optional
import java.util.OptionalDouble
import java.util.OptionalInt
import java.util.OptionalLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Matchers of several `Optional` arguments of one call have to stay on their own arguments.
 */
class OptionalArgumentMatcherTest {
    interface Search {
        fun find(
            name: Optional<String>,
            city: Optional<String>,
        ): Int

        fun range(
            from: OptionalInt,
            to: OptionalInt,
        ): Int

        fun range(
            from: OptionalLong,
            to: OptionalLong,
        ): Int

        fun range(
            from: OptionalDouble,
            to: OptionalDouble,
        ): Int
    }

    private val search = mockk<Search>()

    @Test
    fun `any() matches every Optional argument`() {
        every { search.find(any(), any()) } returns 1
        every { search.range(any<OptionalInt>(), any()) } returns 2
        every { search.range(any<OptionalLong>(), any()) } returns 3
        every { search.range(any<OptionalDouble>(), any()) } returns 4

        assertEquals(1, search.find(Optional.of("a"), Optional.of("b")))
        assertEquals(2, search.range(OptionalInt.of(1), OptionalInt.of(2)))
        assertEquals(3, search.range(OptionalLong.of(1), OptionalLong.of(2)))
        assertEquals(4, search.range(OptionalDouble.of(1.0), OptionalDouble.of(2.0)))
        assertFailsWith<AssertionError> {
            verify(exactly = 0) { search.find(any(), any()) }
        }
    }

    @Test
    fun `an empty Optional next to a matcher is compared by value`() {
        every { search.find(any(), any()) } returns 0
        every { search.find(Optional.empty(), any()) } returns 1

        assertEquals(1, search.find(Optional.empty(), Optional.of("b")))
        assertEquals(0, search.find(Optional.of("a"), Optional.empty()))
    }

    @Test
    fun `Optional arguments are captured in their own slots`() {
        val name = slot<Optional<String>>()
        val city = slot<Optional<String>>()
        every { search.find(capture(name), capture(city)) } returns 1

        search.find(Optional.of("a"), Optional.of("b"))

        assertEquals(Optional.of("a"), name.captured)
        assertEquals(Optional.of("b"), city.captured)
    }
}
